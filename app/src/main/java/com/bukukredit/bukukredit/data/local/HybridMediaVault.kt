package com.bukukredit.bukukredit.data.local

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Mode penyimpanan media BukuKredit (Opsi 4: Mode Hybrid Zero-Media Firestore).
 */
enum class HybridMediaStorageMode(val id: String, val labelId: String) {
    /**
     * 0% media di cloud Firestore: semua foto/video disimpan lokal (.webp / .mp4)
     * di memori aplikasi + dapat dibackup/restore kapan saja via file ZIP.
     */
    LOCAL_ONLY("local_only", "Lokal HP (0% Cloud)"),

    /**
     * 0% media di cloud Firestore: foto/video disimpan lokal (.webp / .mp4) untuk akses instan,
     * sekaligus diunggah otomatis ke Google Drive pribadi (15 GB gratis) via Google Apps Script
     * agar semua HP (Super User, Kolektor, Pelanggan) bisa menampilkan foto yang sama.
     */
    HYBRID_GOOGLE_DRIVE("hybrid_google_drive", "Hybrid Google Drive (15 GB Gratis)"),

    /**
     * Mode kompatibilitas lama: menyematkan Base64 di Firestore (tidak disarankan untuk hemat kuota).
     */
    LEGACY_BASE64("legacy_base64", "Klasik Base64 Cloud");

    companion object {
        fun fromId(raw: String?): HybridMediaStorageMode {
            return entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: LOCAL_ONLY
        }
    }
}

data class HybridMediaConfig(
    val mode: HybridMediaStorageMode = HybridMediaStorageMode.LOCAL_ONLY,
    val driveAppsScriptUrl: String = "",
    val driveSecretToken: String = "",
    val vectorSignatureEnabled: Boolean = true,
    val webpQuality: Int = 75,
    val lastDriveSyncEpochMs: Long = 0L,
    val lastZipBackupEpochMs: Long = 0L,
    val isBuiltInMasterDefaultEligible: Boolean = false,
    val isSyncedFromCloud: Boolean = false,
    val workspaceScopeId: String = ""
) {
    val isZeroCloudMedia: Boolean
        get() = mode != HybridMediaStorageMode.LEGACY_BASE64

    val isDriveSyncReady: Boolean
        get() = mode == HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE &&
            HybridMediaVault.isValidAppsScriptUrl(driveAppsScriptUrl)
}

data class HybridVaultStats(
    val imageFileCount: Int = 0,
    val videoFileCount: Int = 0,
    val totalLocalBytes: Long = 0L,
    val estimatedFirestoreSavedBytes: Long = 0L,
    val pendingDriveUploads: Int = 0
) {
    val totalFileCount: Int get() = imageFileCount + videoFileCount
}

data class VaultZipTransferResult(
    val fileCount: Int,
    val totalBytes: Long
)

data class DriveFlushReport(
    val uploadedCount: Int,
    val remainingCount: Int,
    val lastError: String? = null
)

/**
 * Hybrid Zero-Media Firestore Engine (Opsi 4):
 * - Local WebP / MP4 Vault (`filesDir/media_vault/`) for instant offline display
 * - Optional automatic Google Drive 15 GB sync via user-owned Google Apps Script Web App
 * - Ultra-compact reference pointers in Firestore (`local_media://...` or `gdrive_media://...`)
 * - Offline upload queue + SAF ZIP Backup & Restore (zero broad storage permissions)
 */
object HybridMediaVault {
    private const val TAG = "HybridMediaVault"
    const val LOCAL_REF_PREFIX = LocalMediaOffloadStore.LOCAL_REF_PREFIX // "local_media://"
    const val GDRIVE_REF_PREFIX = "gdrive_media://"

    /**
     * Built-in default Google Apps Script Media Bridge URL so every collector/admin/super-user
     * installation automatically connects to the store's 15 GB Google Drive vault without manual setup.
     */
    const val DEFAULT_DRIVE_APPS_SCRIPT_URL =
        "https://script.google.com/macros/s/AKfycbxQjKhxlw6OgGerwDYjke7fauU026GqfDxuwsxmnJwTVQoKuHhD3dixkzZtFqRcNsLkNg/exec"

    private const val PREFS_NAME = "bukukredit_hybrid_media_prefs"
    private const val KEY_MODE = "storage_mode"
    private const val KEY_USER_OVERRIDDEN_MODE = "user_overridden_mode"
    private const val KEY_DRIVE_URL = "drive_apps_script_url"
    private const val KEY_DRIVE_SECRET = "drive_secret_token"
    private const val KEY_VECTOR_SIG = "vector_signature_enabled"
    private const val KEY_WEBP_QUALITY = "webp_quality"
    private const val KEY_LAST_DRIVE_SYNC = "last_drive_sync_ms"
    private const val KEY_LAST_ZIP_BACKUP = "last_zip_backup_ms"

    private const val VAULT_DIR_NAME = "media_vault"
    private const val LEGACY_OFFLOAD_DIR_NAME = "media_offload"
    private const val PENDING_QUEUE_FILE = "pending_drive_uploads.json"

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECT_HOPS = 5
    private const val MAX_DOWNLOAD_BYTES = 12 * 1024 * 1024 // 12 MB safety cap
    private const val MAX_ZIP_ENTRY_BYTES = 15 * 1024 * 1024

    private val ALLOWED_SCRIPT_HOSTS = setOf(
        "script.google.com",
        "script.googleusercontent.com"
    )

    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "script.google.com",
        "script.googleusercontent.com",
        "drive.google.com",
        "drive.usercontent.google.com",
        "lh3.googleusercontent.com"
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var activeAccountEmail: String = ""

    @Volatile
    private var activeWorkspaceId: String = ""

    @Volatile
    private var activeWorkspaceOwnerEmail: String = ""

    @Volatile
    private var activeWorkspaceUnderMasterHierarchy: Boolean = false

    private val _configFlow = MutableStateFlow(HybridMediaConfig())
    val configFlow: StateFlow<HybridMediaConfig> = _configFlow.asStateFlow()

    private val queueLock = Any()
    private val driveSyncMutex = Mutex()
    private val driveDownloadMutex = Mutex()

    private fun resolveActiveEmail(): String {
        val explicit = activeAccountEmail.trim().lowercase(Locale.ROOT)
        if (explicit.isNotEmpty()) return explicit
        return runCatching { FirebaseAuth.getInstance().currentUser?.email }
            .getOrNull()
            .orEmpty()
            .trim()
            .lowercase(Locale.ROOT)
    }

    fun isMasterSuperUserAccount(emailOverride: String? = null): Boolean {
        val candidate = emailOverride?.trim()?.lowercase(Locale.ROOT) ?: resolveActiveEmail()
        return StaffAuthConstants.isMasterGoogleAccount(candidate)
    }

    private fun isEffectiveMasterHierarchy(
        normalizedEmail: String = resolveActiveEmail(),
        normalizedOwnerEmail: String = activeWorkspaceOwnerEmail,
        explicitFlag: Boolean = activeWorkspaceUnderMasterHierarchy
    ): Boolean {
        return explicitFlag ||
            StaffAuthConstants.isMasterGoogleAccount(normalizedEmail) ||
            StaffAuthConstants.isMasterGoogleAccount(normalizedOwnerEmail)
    }

    private fun shortHash(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    private fun keyPrefixForScope(normalizedEmail: String, workspaceId: String = activeWorkspaceId): String {
        val cleanWs = workspaceId.trim()
        if (cleanWs.isNotEmpty()) {
            return if (StaffAuthConstants.isMasterGoogleAccount(normalizedEmail) &&
                !isExternalWorkspaceId(normalizedEmail, cleanWs)
            ) {
                "master_"
            } else {
                "ws_${shortHash(cleanWs)}_"
            }
        }
        if (normalizedEmail.isBlank()) return "guest_"
        if (StaffAuthConstants.isMasterGoogleAccount(normalizedEmail)) return "master_"
        return "acct_${shortHash(normalizedEmail)}_"
    }

    private fun isExternalWorkspaceId(normalizedEmail: String, workspaceId: String): Boolean {
        val owner = activeWorkspaceOwnerEmail.trim().lowercase(Locale.ROOT)
        return owner.isNotEmpty() && owner != normalizedEmail && workspaceId.isNotBlank()
    }

    fun initialize(context: Context, accountEmail: String? = null) {
        val app = context.applicationContext
        appContext = app
        vaultDir(app)
        if (accountEmail != null) {
            activeAccountEmail = accountEmail.trim().lowercase(Locale.ROOT)
            activeWorkspaceId = ""
            activeWorkspaceOwnerEmail = ""
            activeWorkspaceUnderMasterHierarchy = StaffAuthConstants.isMasterGoogleAccount(activeAccountEmail)
        }
        _configFlow.value = loadConfig(
            context = app,
            normalizedEmail = resolveActiveEmail(),
            workspaceId = activeWorkspaceId,
            underMasterHierarchy = isEffectiveMasterHierarchy()
        )
    }

    /**
     * Switches the active signed-in account scope immediately on login, logout, or account switch.
     * Built-in Drive URL is active ONLY for the Master Super User (`saputragadel@gmail.com`) and
     * all USER/COLEKTOR accounts inside the Master Super User's workspace hierarchy.
     * Every other account starts cleanly with an empty Drive URL (`""`) and `LOCAL_ONLY` mode
     * until its own Super User saves a URL (which is restored automatically from Firestore).
     */
    fun setActiveAccountEmail(context: Context, email: String?) {
        val app = context.applicationContext
        appContext = app
        vaultDir(app)
        val normalized = email.orEmpty().trim().lowercase(Locale.ROOT)
        val accountChanged = normalized != activeAccountEmail
        activeAccountEmail = normalized
        if (accountChanged || normalized.isBlank()) {
            activeWorkspaceId = ""
            activeWorkspaceOwnerEmail = ""
            activeWorkspaceUnderMasterHierarchy = StaffAuthConstants.isMasterGoogleAccount(normalized)
        }
        _configFlow.value = loadConfig(
            context = app,
            normalizedEmail = normalized,
            workspaceId = activeWorkspaceId,
            underMasterHierarchy = isEffectiveMasterHierarchy(normalizedEmail = normalized)
        )
    }

    /**
     * Applies full workspace context (Master hierarchy eligibility + cloud-persisted Firestore
     * Hybrid Media configuration). Restores saved URLs automatically after reinstall/update and
     * propagates a Super User's saved URL to all USER & COLEKTOR accounts under that Super User.
     */
    fun setActiveWorkspaceContext(
        context: Context,
        accountEmail: String?,
        workspaceId: String?,
        workspaceOwnerEmail: String?,
        isUnderMasterHierarchy: Boolean,
        cloudModeRaw: String? = null,
        cloudDriveUrl: String? = null,
        cloudDriveSecret: String? = null,
        cloudVectorSignatureEnabled: Boolean? = null
    ) {
        val app = context.applicationContext
        appContext = app
        vaultDir(app)

        val normalizedEmail = accountEmail.orEmpty().trim().lowercase(Locale.ROOT)
        val cleanWsId = workspaceId.orEmpty().trim()
        val normalizedOwner = workspaceOwnerEmail.orEmpty().trim().lowercase(Locale.ROOT)
        val effectiveMasterHierarchy = isUnderMasterHierarchy ||
            StaffAuthConstants.isMasterGoogleAccount(normalizedEmail) ||
            StaffAuthConstants.isMasterGoogleAccount(normalizedOwner)

        activeAccountEmail = normalizedEmail
        activeWorkspaceId = cleanWsId
        activeWorkspaceOwnerEmail = normalizedOwner
        activeWorkspaceUnderMasterHierarchy = effectiveMasterHierarchy

        val cleanCloudMode = cloudModeRaw.orEmpty().trim()
        val cleanCloudUrl = cloudDriveUrl.orEmpty().trim().take(512)
        val cleanCloudSecret = cloudDriveSecret.orEmpty().trim().take(128)
        val hasValidCloudUrl = cleanCloudUrl.isNotEmpty() && isValidAppsScriptUrl(cleanCloudUrl)
        val hasExplicitCloudMode = cleanCloudMode.isNotEmpty()

        val prefix = keyPrefixForScope(normalizedEmail, cleanWsId)
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        if (hasValidCloudUrl || hasExplicitCloudMode) {
            val resolvedMode = when {
                hasExplicitCloudMode -> HybridMediaStorageMode.fromId(cleanCloudMode)
                hasValidCloudUrl -> HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE
                effectiveMasterHierarchy -> HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE
                else -> HybridMediaStorageMode.LOCAL_ONLY
            }
            val resolvedUrl = when {
                hasValidCloudUrl -> cleanCloudUrl
                effectiveMasterHierarchy && resolvedMode == HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE ->
                    DEFAULT_DRIVE_APPS_SCRIPT_URL
                else -> ""
            }
            val resolvedVectorSig = cloudVectorSignatureEnabled ?: prefs.getBoolean(prefix + KEY_VECTOR_SIG, true)

            prefs.edit()
                .putString(prefix + KEY_MODE, resolvedMode.id)
                .putBoolean(prefix + KEY_USER_OVERRIDDEN_MODE, true)
                .putString(prefix + KEY_DRIVE_URL, resolvedUrl)
                .putString(prefix + KEY_DRIVE_SECRET, cleanCloudSecret)
                .putBoolean(prefix + KEY_VECTOR_SIG, resolvedVectorSig)
                .apply()

            _configFlow.value = HybridMediaConfig(
                mode = resolvedMode,
                driveAppsScriptUrl = resolvedUrl,
                driveSecretToken = cleanCloudSecret,
                vectorSignatureEnabled = resolvedVectorSig,
                webpQuality = prefs.getInt(prefix + KEY_WEBP_QUALITY, 75).coerceIn(45, 92),
                lastDriveSyncEpochMs = prefs.getLong(prefix + KEY_LAST_DRIVE_SYNC, 0L),
                lastZipBackupEpochMs = prefs.getLong(prefix + KEY_LAST_ZIP_BACKUP, 0L),
                isBuiltInMasterDefaultEligible = effectiveMasterHierarchy,
                isSyncedFromCloud = true,
                workspaceScopeId = cleanWsId.ifBlank { normalizedEmail }
            )
            return
        }

        _configFlow.value = loadConfig(
            context = app,
            normalizedEmail = normalizedEmail,
            workspaceId = cleanWsId,
            underMasterHierarchy = effectiveMasterHierarchy
        )
    }

    fun currentConfig(): HybridMediaConfig = _configFlow.value

    fun boundContextOrNull(): Context? = appContext

    fun isZeroCloudMediaActive(context: Context? = null): Boolean {
        if (context != null && appContext == null) {
            initialize(context)
        }
        return _configFlow.value.isZeroCloudMedia
    }

    fun isVectorSignatureEnabled(): Boolean = _configFlow.value.vectorSignatureEnabled

    fun isLocalMediaRef(raw: String?): Boolean {
        return !raw.isNullOrBlank() && raw.startsWith(LOCAL_REF_PREFIX)
    }

    fun isGoogleDriveMediaRef(raw: String?): Boolean {
        return !raw.isNullOrBlank() && raw.startsWith(GDRIVE_REF_PREFIX)
    }

    fun isVaultPointerRef(raw: String?): Boolean {
        return isLocalMediaRef(raw) || isGoogleDriveMediaRef(raw)
    }

    private fun vaultDir(context: Context): File {
        return File(context.filesDir, VAULT_DIR_NAME).apply { runCatching { mkdirs() } }
    }

    private fun legacyOffloadDir(context: Context): File {
        return File(context.filesDir, LEGACY_OFFLOAD_DIR_NAME)
    }

    private fun loadConfig(
        context: Context,
        normalizedEmail: String,
        workspaceId: String = activeWorkspaceId,
        underMasterHierarchy: Boolean = isEffectiveMasterHierarchy(normalizedEmail = normalizedEmail)
    ): HybridMediaConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = keyPrefixForScope(normalizedEmail, workspaceId)

        val hasUserModeOverride = prefs.getBoolean(prefix + KEY_USER_OVERRIDDEN_MODE, false)
        val savedMode = if (hasUserModeOverride) {
            HybridMediaStorageMode.fromId(prefs.getString(prefix + KEY_MODE, null))
        } else if (underMasterHierarchy) {
            HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE
        } else {
            HybridMediaStorageMode.LOCAL_ONLY
        }

        val storedUrl = prefs.getString(prefix + KEY_DRIVE_URL, "").orEmpty().trim()
        val resolvedUrl = if (storedUrl.isNotEmpty()) {
            storedUrl
        } else if (underMasterHierarchy) {
            DEFAULT_DRIVE_APPS_SCRIPT_URL
        } else {
            ""
        }

        val savedSecret = prefs.getString(prefix + KEY_DRIVE_SECRET, "").orEmpty().trim()
        val vectorSig = prefs.getBoolean(prefix + KEY_VECTOR_SIG, true)
        val webpQ = prefs.getInt(prefix + KEY_WEBP_QUALITY, 75).coerceIn(45, 92)
        val lastDriveSync = prefs.getLong(prefix + KEY_LAST_DRIVE_SYNC, 0L)
        val lastZipBackup = prefs.getLong(prefix + KEY_LAST_ZIP_BACKUP, 0L)
        return HybridMediaConfig(
            mode = savedMode,
            driveAppsScriptUrl = resolvedUrl,
            driveSecretToken = savedSecret,
            vectorSignatureEnabled = vectorSig,
            webpQuality = webpQ,
            lastDriveSyncEpochMs = lastDriveSync,
            lastZipBackupEpochMs = lastZipBackup,
            isBuiltInMasterDefaultEligible = underMasterHierarchy,
            isSyncedFromCloud = false,
            workspaceScopeId = workspaceId.ifBlank { normalizedEmail }
        )
    }

    fun saveConfig(
        context: Context,
        mode: HybridMediaStorageMode,
        driveAppsScriptUrl: String,
        driveSecretToken: String,
        vectorSignatureEnabled: Boolean,
        webpQuality: Int = 75,
        syncedFromCloud: Boolean = _configFlow.value.isSyncedFromCloud
    ): Result<HybridMediaConfig> {
        val app = context.applicationContext
        appContext = app
        val normalizedEmail = resolveActiveEmail()
        val underMasterHierarchy = isEffectiveMasterHierarchy(normalizedEmail = normalizedEmail)
        val prefix = keyPrefixForScope(normalizedEmail, activeWorkspaceId)

        val rawUrl = driveAppsScriptUrl.trim().take(512)
        val cleanUrl = if (rawUrl.isEmpty() && underMasterHierarchy && mode == HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE) {
            DEFAULT_DRIVE_APPS_SCRIPT_URL
        } else {
            rawUrl
        }
        val cleanSecret = driveSecretToken.trim().take(128)
        if (cleanUrl.isNotEmpty() && !isValidAppsScriptUrl(cleanUrl)) {
            return Result.failure(
                IllegalArgumentException("URL Google Apps Script tidak valid (harus HTTPS https://script.google.com/macros/s/.../exec)")
            )
        }
        val clampedQuality = webpQuality.coerceIn(45, 92)
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(prefix + KEY_MODE, mode.id)
            .putBoolean(prefix + KEY_USER_OVERRIDDEN_MODE, true)
            .putString(prefix + KEY_DRIVE_URL, cleanUrl)
            .putString(prefix + KEY_DRIVE_SECRET, cleanSecret)
            .putBoolean(prefix + KEY_VECTOR_SIG, vectorSignatureEnabled)
            .putInt(prefix + KEY_WEBP_QUALITY, clampedQuality)
            .apply()

        val updated = _configFlow.value.copy(
            mode = mode,
            driveAppsScriptUrl = cleanUrl,
            driveSecretToken = cleanSecret,
            vectorSignatureEnabled = vectorSignatureEnabled,
            webpQuality = clampedQuality,
            isBuiltInMasterDefaultEligible = underMasterHierarchy,
            isSyncedFromCloud = syncedFromCloud,
            workspaceScopeId = activeWorkspaceId.ifBlank { normalizedEmail }
        )
        _configFlow.value = updated
        return Result.success(updated)
    }

    fun isValidAppsScriptUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 512) return false
        return try {
            val parsed = URL(trimmed)
            val host = parsed.host.lowercase(Locale.ROOT)
            val path = parsed.path
            parsed.protocol.equals("https", ignoreCase = true) &&
                host in ALLOWED_SCRIPT_HOSTS &&
                path.contains("/macros/") &&
                path.endsWith("/exec")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Extracts the safe local filename from either `local_media://<name>` or
     * `gdrive_media://<driveId>?local=<name>`.
     */
    fun extractLocalFileName(ref: String?): String? {
        if (ref.isNullOrBlank()) return null
        val rawName = when {
            ref.startsWith(LOCAL_REF_PREFIX) -> ref.removePrefix(LOCAL_REF_PREFIX)
            ref.startsWith(GDRIVE_REF_PREFIX) -> {
                val queryIdx = ref.indexOf("?local=")
                if (queryIdx > 0) {
                    ref.substring(queryIdx + 7).substringBefore('&')
                } else {
                    val driveId = extractDriveFileId(ref) ?: return null
                    "gd_${sanitizeFileName(driveId)}.bin"
                }
            }
            else -> return null
        }
        val clean = sanitizeFileName(rawName)
        return clean.ifBlank { null }
    }

    fun extractDriveFileId(ref: String?): String? {
        if (ref.isNullOrBlank() || !ref.startsWith(GDRIVE_REF_PREFIX)) return null
        val idPart = ref.removePrefix(GDRIVE_REF_PREFIX).substringBefore('?').trim()
        val sanitized = idPart.replace(Regex("[^a-zA-Z0-9_-]"), "")
        return sanitized.takeIf { it.length >= 8 }
    }

    private fun sanitizeFileName(name: String): String {
        return name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^a-zA-Z0-9._-]"), "")
            .take(80)
    }

    private fun computeContentFileName(bytes: ByteArray, extension: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        val cleanExt = extension.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "").ifBlank { "webp" }
        return "$hex.$cleanExt"
    }

    /**
     * Stores compressed media bytes in the local vault and, when [HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE]
     * is active and configured, uploads immediately to Google Drive (falling back to offline queue if offline).
     *
     * Always returns a compact pointer string (~33–75 chars) — NEVER returns large Base64 blobs!
     */
    fun storeMediaBytes(
        context: Context,
        bytes: ByteArray,
        extension: String = "webp",
        mimeType: String = "image/webp"
    ): String {
        val app = context.applicationContext
        if (appContext == null) initialize(app)
        val fileName = computeContentFileName(bytes, extension)
        val targetFile = File(vaultDir(app), fileName)
        if (!targetFile.exists() || targetFile.length() != bytes.size.toLong()) {
            runCatching { targetFile.writeBytes(bytes) }
        }

        val cfg = _configFlow.value
        if (cfg.isDriveSyncReady) {
            val uploadRes = uploadBytesToGoogleDriveSync(
                scriptUrl = cfg.driveAppsScriptUrl,
                secret = cfg.driveSecretToken,
                fileName = fileName,
                mimeType = mimeType,
                bytes = bytes
            )
            val fileId = uploadRes.getOrNull()
            if (!fileId.isNullOrBlank()) {
                markDriveSyncedNow(app)
                return "$GDRIVE_REF_PREFIX$fileId?local=$fileName"
            } else {
                enqueuePendingDriveUpload(app, fileName, mimeType)
            }
        }
        return "$LOCAL_REF_PREFIX$fileName"
    }

    /**
     * Resolves a `local_media://` or `gdrive_media://` reference to an existing file on device
     * without hitting the network. Checks both `filesDir/media_vault` and legacy `filesDir/media_offload`.
     */
    fun resolveLocalFile(context: Context? = appContext, ref: String?): File? {
        val ctx = context?.applicationContext ?: appContext ?: return null
        val fileName = extractLocalFileName(ref) ?: return null
        val primary = File(vaultDir(ctx), fileName)
        if (primary.isFile && primary.length() > 0L) return primary
        val legacy = File(legacyOffloadDir(ctx), fileName)
        if (legacy.isFile && legacy.length() > 0L) return legacy
        return null
    }

    /**
     * Resolves a vault pointer (`local_media://` or `gdrive_media://`) into raw bytes.
     * If `gdrive_media://` is not yet cached locally (e.g., opened on another collector's phone),
     * automatically downloads it from Google Drive and caches it locally in `filesDir/media_vault/`.
     */
    fun loadMediaBytes(context: Context? = appContext, ref: String?): ByteArray? {
        if (ref.isNullOrBlank()) return null
        val ctx = context?.applicationContext ?: appContext ?: return null

        resolveLocalFile(ctx, ref)?.let { local ->
            val bytes = runCatching { local.readBytes() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) return bytes
        }

        if (isGoogleDriveMediaRef(ref)) {
            return downloadGoogleDriveRefToLocalCacheSync(ctx, ref)
        }
        return null
    }

    /**
     * Ensures a `local_media://` or `gdrive_media://` video reference exists as a playable local [File].
     */
    fun resolvePlayableVideoFile(context: Context, ref: String): File? {
        val app = context.applicationContext
        if (appContext == null) initialize(app)
        resolveLocalFile(app, ref)?.let { return it }
        if (isGoogleDriveMediaRef(ref)) {
            val bytes = downloadGoogleDriveRefToLocalCacheSync(app, ref) ?: return null
            if (bytes.isEmpty()) return null
            return resolveLocalFile(app, ref)
        }
        return null
    }

    fun computeVaultStats(context: Context): HybridVaultStats {
        val app = context.applicationContext
        if (appContext == null) initialize(app)
        val seen = HashSet<String>()
        var imgCount = 0
        var vidCount = 0
        var totalBytes = 0L

        fun scanDir(dir: File) {
            dir.listFiles()?.forEach { f ->
                if (!f.isFile || f.length() <= 0L) return@forEach
                if (!seen.add(f.name)) return@forEach
                totalBytes += f.length()
                val lower = f.name.lowercase(Locale.ROOT)
                if (lower.endsWith(".mp4") || lower.endsWith(".3gp") || lower.endsWith(".mkv")) {
                    vidCount++
                } else {
                    imgCount++
                }
            }
        }

        scanDir(vaultDir(app))
        val legacy = legacyOffloadDir(app)
        if (legacy.isDirectory) scanDir(legacy)

        val pendingCount = readPendingQueue(app).size
        // Base64 expands binary by ~33.3% (4/3), plus Firestore field overhead
        val savedFirestoreBytes = ((totalBytes * 4L) / 3L)
        return HybridVaultStats(
            imageFileCount = imgCount,
            videoFileCount = vidCount,
            totalLocalBytes = totalBytes,
            estimatedFirestoreSavedBytes = savedFirestoreBytes,
            pendingDriveUploads = pendingCount
        )
    }

    /**
     * Tests connectivity to the user's Google Drive Apps Script Media Bridge via `action=ping`.
     */
    suspend fun testGoogleDriveConnection(
        scriptUrl: String,
        secret: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanUrl = scriptUrl.trim()
        if (!isValidAppsScriptUrl(cleanUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("URL Google Apps Script tidak valid (harus berakhiran /exec)")
            )
        }
        val payload = JSONObject().apply {
            put("action", "ping")
            if (secret.isNotBlank()) put("secret", secret.trim())
        }.toString()

        executePostJsonWithRedirects(cleanUrl, payload).mapCatching { body ->
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (json != null && json.optBoolean("ok", false)) {
                val folder = json.optString("folderName", "BukuKredit_Media_Vault")
                "Terhubung ke Google Drive • Folder: $folder"
            } else {
                val err = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: "Respon Apps Script tidak valid. Pastikan akses Web App = Anyone."
                throw IllegalStateException(err)
            }
        }
    }

    /**
     * Flushes any local media files queued while offline up to Google Drive.
     */
    suspend fun flushPendingDriveUploads(context: Context): DriveFlushReport = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        if (appContext == null) initialize(app)
        val cfg = _configFlow.value
        if (!cfg.isDriveSyncReady) {
            return@withContext DriveFlushReport(
                uploadedCount = 0,
                remainingCount = readPendingQueue(app).size,
                lastError = "Mode Hybrid Google Drive belum dikonfigurasi."
            )
        }

        driveSyncMutex.withLock {
            val queue = readPendingQueue(app)
            if (queue.isEmpty()) {
                return@withLock DriveFlushReport(0, 0, null)
            }
            var uploaded = 0
            var lastErr: String? = null
            val remaining = ArrayList<PendingDriveItem>()

            for (item in queue) {
                val file = File(vaultDir(app), item.fileName)
                if (!file.isFile || file.length() <= 0L) continue
                val bytes = runCatching { file.readBytes() }.getOrNull() ?: continue
                val res = uploadBytesToGoogleDriveSync(
                    scriptUrl = cfg.driveAppsScriptUrl,
                    secret = cfg.driveSecretToken,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    bytes = bytes
                )
                if (res.isSuccess && !res.getOrNull().isNullOrBlank()) {
                    uploaded++
                } else {
                    lastErr = res.exceptionOrNull()?.localizedMessage ?: "Gagal unggah ke Drive"
                    remaining.add(item)
                }
            }
            writePendingQueue(app, remaining)
            if (uploaded > 0) {
                markDriveSyncedNow(app)
            }
            DriveFlushReport(
                uploadedCount = uploaded,
                remainingCount = remaining.size,
                lastError = lastErr
            )
        }
    }

    /**
     * Exports all local media vault files into a user-chosen ZIP file via Android SAF
     * (zero storage permissions required).
     */
    suspend fun exportVaultToZip(context: Context, outputUri: Uri): Result<VaultZipTransferResult> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            if (appContext == null) initialize(app)
            runCatching {
                val files = collectAllLocalVaultFiles(app)
                if (files.isEmpty()) {
                    throw IllegalStateException("Belum ada file media lokal di HP untuk dicadangkan.")
                }
                var exportedCount = 0
                var totalBytes = 0L
                val outStream = app.contentResolver.openOutputStream(outputUri)
                    ?: throw IllegalStateException("Gagal membuka lokasi tujuan file ZIP.")
                ZipOutputStream(outStream.buffered()).use { zos ->
                    for (file in files) {
                        val safeName = sanitizeFileName(file.name)
                        if (safeName.isBlank()) continue
                        val data = file.readBytes()
                        if (data.isEmpty()) continue
                        zos.putNextEntry(ZipEntry(safeName))
                        zos.write(data)
                        zos.closeEntry()
                        exportedCount++
                        totalBytes += data.size.toLong()
                    }
                }
                markZipBackedUpNow(app)
                VaultZipTransferResult(exportedCount, totalBytes)
            }
        }

    /**
     * Restores media files from a backup ZIP into `filesDir/media_vault/` via Android SAF
     * with Zip-Slip path traversal protection.
     */
    suspend fun importVaultFromZip(context: Context, inputUri: Uri): Result<VaultZipTransferResult> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            if (appContext == null) initialize(app)
            runCatching {
                val targetDir = vaultDir(app)
                var restoredCount = 0
                var totalBytes = 0L
                val inStream = app.contentResolver.openInputStream(inputUri)
                    ?: throw IllegalStateException("Gagal membaca file ZIP cadangan.")
                ZipInputStream(inStream.buffered()).use { zis ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (entry.isDirectory) {
                            zis.closeEntry()
                            continue
                        }
                        val rawName = entry.name.orEmpty()
                        if (rawName.contains("..")) {
                            zis.closeEntry()
                            continue
                        }
                        val safeName = sanitizeFileName(rawName)
                        val lower = safeName.lowercase(Locale.ROOT)
                        val allowedExt = lower.endsWith(".webp") || lower.endsWith(".jpg") ||
                            lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".mp4")
                        if (!allowedExt) {
                            zis.closeEntry()
                            continue
                        }

                        val out = ByteArrayOutputStream()
                        var entryBytes = 0
                        var exceeded = false
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            entryBytes += read
                            if (entryBytes > MAX_ZIP_ENTRY_BYTES) {
                                exceeded = true
                                break
                            }
                            out.write(buffer, 0, read)
                        }
                        zis.closeEntry()
                        if (exceeded || entryBytes <= 0) continue

                        val destFile = File(targetDir, safeName)
                        if (!destFile.canonicalPath.startsWith(targetDir.canonicalPath)) continue
                        destFile.writeBytes(out.toByteArray())
                        restoredCount++
                        totalBytes += entryBytes.toLong()
                    }
                }
                if (restoredCount == 0) {
                    throw IllegalStateException("Tidak ditemukan file media (.webp/.jpg/.png/.mp4) valid di dalam ZIP.")
                }
                VaultZipTransferResult(restoredCount, totalBytes)
            }
        }

    private fun collectAllLocalVaultFiles(context: Context): List<File> {
        val result = ArrayList<File>()
        val seen = HashSet<String>()
        for (dir in listOf(vaultDir(context), legacyOffloadDir(context))) {
            if (!dir.isDirectory) continue
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.length() > 0L && seen.add(f.name)) {
                    result.add(f)
                }
            }
        }
        return result
    }

    private fun uploadBytesToGoogleDriveSync(
        scriptUrl: String,
        secret: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Result<String> {
        if (!isValidAppsScriptUrl(scriptUrl)) {
            return Result.failure(IllegalArgumentException("URL Apps Script Google Drive belum valid"))
        }
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("action", "upload")
            put("fileName", fileName)
            put("mimeType", mimeType)
            put("base64", b64)
            if (secret.isNotBlank()) put("secret", secret)
        }.toString()

        return executePostJsonWithRedirects(scriptUrl, payload).mapCatching { body ->
            val json = JSONObject(body)
            if (!json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", "Upload ke Google Drive ditolak"))
            }
            val fileId = json.optString("fileId", "").trim()
            if (fileId.length < 8) {
                throw IllegalStateException("fileId Google Drive tidak diterima dari Apps Script")
            }
            fileId
        }
    }

    private fun downloadGoogleDriveRefToLocalCacheSync(context: Context, ref: String): ByteArray? {
        val fileId = extractDriveFileId(ref) ?: return null
        val localName = extractLocalFileName(ref) ?: "gd_$fileId.webp"
        val cfg = _configFlow.value

        var bytes: ByteArray? = null

        // Strategy 1: Fetch via user's Google Apps Script Media Bridge (`GET ?action=get&id=...`)
        if (isValidAppsScriptUrl(cfg.driveAppsScriptUrl)) {
            val encodedId = URLEncoder.encode(fileId, "UTF-8")
            val sep = if (cfg.driveAppsScriptUrl.contains('?')) "&" else "?"
            val secretPart = if (cfg.driveSecretToken.isNotBlank()) {
                "&secret=" + URLEncoder.encode(cfg.driveSecretToken, "UTF-8")
            } else {
                ""
            }
            val getUrl = "${cfg.driveAppsScriptUrl}${sep}action=get&id=$encodedId$secretPart"
            val resp = executeGetBytesWithRedirects(getUrl).getOrNull()
            if (resp != null && resp.isNotEmpty()) {
                val textHead = runCatching { String(resp, 0, minOf(resp.size, 64), Charsets.UTF_8).trim() }.getOrDefault("")
                bytes = if (textHead.startsWith("{")) {
                    runCatching {
                        val json = JSONObject(String(resp, Charsets.UTF_8))
                        if (json.optBoolean("ok", false)) {
                            val b64 = json.optString("base64", "")
                            if (b64.isNotBlank()) Base64.decode(b64, Base64.DEFAULT) else null
                        } else {
                            null
                        }
                    }.getOrNull()
                } else {
                    resp
                }
            }
        }

        // Strategy 2: Fallback direct Google Drive download URL (when file is shared with link)
        if (bytes == null || bytes.isEmpty()) {
            val directUrl = "https://drive.google.com/uc?export=download&id=$fileId"
            val directBytes = executeGetBytesWithRedirects(directUrl).getOrNull()
            if (directBytes != null && directBytes.isNotEmpty() && !looksLikeHtml(directBytes)) {
                bytes = directBytes
            }
        }

        if (bytes != null && bytes.isNotEmpty()) {
            runCatching {
                val target = File(vaultDir(context), localName)
                target.writeBytes(bytes)
            }
        }
        return bytes
    }

    private fun looksLikeHtml(bytes: ByteArray): Boolean {
        val sample = runCatching {
            String(bytes, 0, minOf(bytes.size, 128), Charsets.UTF_8).trim().lowercase(Locale.ROOT)
        }.getOrDefault("")
        return sample.startsWith("<!doctype html") || sample.startsWith("<html")
    }

    private fun executePostJsonWithRedirects(initialUrl: String, jsonBody: String): Result<String> {
        return runCatching {
            var currentUrl = initialUrl
            var method = "POST"
            for (hop in 0..MAX_REDIRECT_HOPS) {
                val parsed = URL(currentUrl)
                val host = parsed.host.lowercase(Locale.ROOT)
                if (!parsed.protocol.equals("https", ignoreCase = true) || host !in ALLOWED_SCRIPT_HOSTS) {
                    throw SecurityException("Host tidak diizinkan: $host")
                }
                val conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = method
                    setRequestProperty("Accept", "application/json")
                    if (method == "POST") {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    }
                }
                try {
                    if (method == "POST") {
                        conn.outputStream.use { os ->
                            os.write(jsonBody.toByteArray(Charsets.UTF_8))
                            os.flush()
                        }
                    }
                    val code = conn.responseCode
                    if (code in 301..308) {
                        val location = conn.getHeaderField("Location")
                            ?: throw IllegalStateException("Redirect tanpa header Location")
                        currentUrl = URL(parsed, location).toString()
                        // Google Apps Script redirects POST 302 to GET script.googleusercontent.com
                        method = if (code == 307 || code == 308) "POST" else "GET"
                        continue
                    }
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                    if (code !in 200..299) {
                        throw IllegalStateException("HTTP $code dari Google Apps Script: ${body.take(160)}")
                    }
                    return@runCatching body
                } finally {
                    conn.disconnect()
                }
            }
            throw IllegalStateException("Terlalu banyak redirect dari Google Apps Script")
        }.onFailure { err ->
            Log.w(TAG, "Drive Apps Script POST failed: ${err.message}")
        }
    }

    private fun executeGetBytesWithRedirects(initialUrl: String): Result<ByteArray> {
        return runCatching {
            var currentUrl = initialUrl
            for (hop in 0..MAX_REDIRECT_HOPS) {
                val parsed = URL(currentUrl)
                val host = parsed.host.lowercase(Locale.ROOT)
                if (!parsed.protocol.equals("https", ignoreCase = true) || host !in ALLOWED_DOWNLOAD_HOSTS) {
                    throw SecurityException("Host unduhan tidak diizinkan: $host")
                }
                val conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                }
                try {
                    val code = conn.responseCode
                    if (code in 301..308) {
                        val location = conn.getHeaderField("Location")
                            ?: throw IllegalStateException("Redirect tanpa Location")
                        currentUrl = URL(parsed, location).toString()
                        continue
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("HTTP $code saat mengunduh media dari Drive")
                    }
                    val out = ByteArrayOutputStream()
                    conn.inputStream.use { input ->
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            total += r
                            if (total > MAX_DOWNLOAD_BYTES) {
                                throw IllegalStateException("Ukuran file media melebihi batas aman 12 MB")
                            }
                            out.write(buf, 0, r)
                        }
                    }
                    return@runCatching out.toByteArray()
                } finally {
                    conn.disconnect()
                }
            }
            throw IllegalStateException("Terlalu banyak redirect saat mengunduh media")
        }
    }

    private data class PendingDriveItem(
        val fileName: String,
        val mimeType: String,
        val queuedAtMs: Long
    )

    private fun enqueuePendingDriveUpload(context: Context, fileName: String, mimeType: String) {
        synchronized(queueLock) {
            val list = readPendingQueue(context).toMutableList()
            if (list.none { it.fileName == fileName }) {
                list.add(PendingDriveItem(fileName, mimeType, System.currentTimeMillis()))
                writePendingQueue(context, list.takeLast(200))
            }
        }
    }

    private fun readPendingQueue(context: Context): List<PendingDriveItem> {
        synchronized(queueLock) {
            val f = File(context.filesDir, PENDING_QUEUE_FILE)
            if (!f.isFile) return emptyList()
            return runCatching {
                val arr = JSONArray(f.readText(Charsets.UTF_8))
                val out = ArrayList<PendingDriveItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = sanitizeFileName(o.optString("fileName", ""))
                    if (name.isBlank()) continue
                    out.add(
                        PendingDriveItem(
                            fileName = name,
                            mimeType = o.optString("mimeType", "image/webp"),
                            queuedAtMs = o.optLong("queuedAtMs", 0L)
                        )
                    )
                }
                out
            }.getOrDefault(emptyList())
        }
    }

    private fun writePendingQueue(context: Context, items: List<PendingDriveItem>) {
        synchronized(queueLock) {
            val f = File(context.filesDir, PENDING_QUEUE_FILE)
            if (items.isEmpty()) {
                runCatching { f.delete() }
                return
            }
            runCatching {
                val arr = JSONArray()
                for (item in items) {
                    arr.put(
                        JSONObject().apply {
                            put("fileName", item.fileName)
                            put("mimeType", item.mimeType)
                            put("queuedAtMs", item.queuedAtMs)
                        }
                    )
                }
                f.writeText(arr.toString(), Charsets.UTF_8)
            }
        }
    }

    private fun markDriveSyncedNow(context: Context) {
        val now = System.currentTimeMillis()
        val prefix = keyPrefixForScope(resolveActiveEmail(), activeWorkspaceId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(prefix + KEY_LAST_DRIVE_SYNC, now)
            .apply()
        _configFlow.value = _configFlow.value.copy(lastDriveSyncEpochMs = now)
    }

    private fun markZipBackedUpNow(context: Context) {
        val now = System.currentTimeMillis()
        val prefix = keyPrefixForScope(resolveActiveEmail(), activeWorkspaceId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(prefix + KEY_LAST_ZIP_BACKUP, now)
            .apply()
        _configFlow.value = _configFlow.value.copy(lastZipBackupEpochMs = now)
    }

    /**
     * Ready-to-deploy free Google Apps Script Media Bridge for 15 GB personal Google Drive.
     * Supports `ping`, `upload` (deduplicated by filename), and `get` (serves Base64 JSON back).
     */
    const val GOOGLE_DRIVE_MEDIA_APPS_SCRIPT_TEMPLATE: String = """// BukuKredit Hybrid Media Bridge (Google Drive 15 GB Gratis — 0% Media di Firestore)
// 1. Buka https://script.google.com -> Project Baru -> tempel seluruh kode ini.
// 2. (Opsional) Isi SHARED_SECRET dengan kata sandi pendek, lalu samakan di aplikasi.
// 3. Klik Deploy -> New deployment -> Web app -> Execute as: Me -> Who has access: Anyone.
// 4. Salin URL Web App (/exec) dan tempel di Pengaturan -> Brankas Media Hybrid BukuKredit.

const FOLDER_NAME = "BukuKredit_Media_Vault";
const SHARED_SECRET = ""; // Opsional, kosongkan jika tidak pakai token rahasia

function getOrCreateVaultFolder_() {
  const it = DriveApp.getFoldersByName(FOLDER_NAME);
  if (it.hasNext()) return it.next();
  return DriveApp.createFolder(FOLDER_NAME);
}

function jsonOut_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function doPost(e) {
  try {
    const body = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    if (SHARED_SECRET && body.secret !== SHARED_SECRET) {
      return jsonOut_({ ok: false, error: "Token rahasia tidak cocok" });
    }
    const folder = getOrCreateVaultFolder_();
    const action = body.action || "upload";
    if (action === "ping") {
      return jsonOut_({ ok: true, folderName: folder.getName(), folderId: folder.getId() });
    }
    if (action === "upload") {
      const fileName = String(body.fileName || ("media_" + Date.now() + ".webp")).replace(/[^a-zA-Z0-9._-]/g, "");
      const mimeType = String(body.mimeType || "image/webp");
      const base64 = String(body.base64 || "");
      if (!base64) return jsonOut_({ ok: false, error: "Data media kosong" });

      // Deduplikasi otomatis: jika file dengan hash nama yang sama sudah ada, kembalikan ID-nya
      const existing = folder.getFilesByName(fileName);
      if (existing.hasNext()) {
        return jsonOut_({ ok: true, fileId: existing.next().getId(), deduplicated: true });
      }
      const bytes = Utilities.base64Decode(base64);
      const blob = Utilities.newBlob(bytes, mimeType, fileName);
      const created = folder.createFile(blob);
      return jsonOut_({ ok: true, fileId: created.getId(), fileName: created.getName() });
    }
    return jsonOut_({ ok: false, error: "Action tidak dikenal: " + action });
  } catch (err) {
    return jsonOut_({ ok: false, error: String(err) });
  }
}

function doGet(e) {
  try {
    const p = (e && e.parameter) || {};
    if (SHARED_SECRET && p.secret !== SHARED_SECRET) {
      return jsonOut_({ ok: false, error: "Token rahasia tidak cocok" });
    }
    if (p.action === "get" && p.id) {
      const file = DriveApp.getFileById(String(p.id));
      const blob = file.getBlob();
      const b64 = Utilities.base64Encode(blob.getBytes());
      return jsonOut_({
        ok: true,
        fileId: file.getId(),
        mimeType: blob.getContentType(),
        base64: b64
      });
    }
    return jsonOut_({ ok: true, service: "BukuKredit Hybrid Media Bridge" });
  } catch (err) {
    return jsonOut_({ ok: false, error: String(err) });
  }
}
"""
}
