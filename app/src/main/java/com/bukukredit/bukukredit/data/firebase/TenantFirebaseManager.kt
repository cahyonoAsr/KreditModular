package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.bukukredit.bukukredit.BuildConfig
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.TenantBackendRoute
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class TenantConnectionTestResult(
    val reachable: Boolean,
    val title: String,
    val detail: String,
    val rulesProtected: Boolean = false,
    val authInitialized: Boolean = true,
    val authErrorCode: String = ""
)

data class CachedTenantBackendRecord(
    val masterEmail: String,
    val config: TenantFirebaseBackendConfig?,
    val updatedAtMillis: Long
)

/**
 * Thread-safe Multi-Project Firebase (BYOB) Manager.
 *
 * Architecture:
 * - Master Control Plane (default FirebaseApp) handles licenses, staff routing lookup,
 *   billing, Master chat, updates, and push notifications.
 * - Registered BYOB tenants (and all of their invited Staff/Admin/Kolektor) are automatically
 *   routed to a named secondary [FirebaseApp] + [FirebaseAuth] + [FirebaseFirestore] instance
 *   with zero manual settings on the client device.
 */
object TenantFirebaseManager {
    private const val TAG = "TenantFirebaseMgr"
    private const val PREFS_NAME = "bukukredit_byob_backend_cache_v1"
    private const val KEY_ACTIVE_EMAIL = "active_master_email"
    private const val KEY_RECORD_PREFIX = "backend_record_"
    private const val APP_NAME_PREFIX = "bukukredit_byob_"
    private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
    private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

    private val appInitLock = Any()
    private val configuredFirestoreKeys = ConcurrentHashMap.newKeySet<String>()
    private val configuredAppCheckApps = ConcurrentHashMap.newKeySet<String>()
    private val knownTenantAppNames = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var activeRuntimeConfig: TenantFirebaseBackendConfig? = null

    fun appNameFor(config: TenantFirebaseBackendConfig): String =
        "$APP_NAME_PREFIX${config.fingerprint()}"

    fun getOrCreateTenantApp(
        context: Context,
        rawConfig: TenantFirebaseBackendConfig
    ): FirebaseApp {
        val config = rawConfig.validateForSave().getOrThrow()
        val appCtx = context.applicationContext
        val appName = appNameFor(config)
        synchronized(appInitLock) {
            val existing = FirebaseApp.getApps(appCtx).firstOrNull { it.name == appName }
            val app = existing ?: run {
                val optionsBuilder = FirebaseOptions.Builder()
                    .setProjectId(config.projectId)
                    .setApiKey(config.apiKey)
                    .setApplicationId(config.applicationId)
                if (config.storageBucket.isNotBlank()) {
                    optionsBuilder.setStorageBucket(config.storageBucket)
                }
                if (config.gcmSenderId.isNotBlank()) {
                    optionsBuilder.setGcmSenderId(config.gcmSenderId)
                }
                FirebaseApp.initializeApp(appCtx, optionsBuilder.build(), appName)
            }
            knownTenantAppNames.add(appName)
            configureOptionalTenantAppCheck(appCtx, app, config)
            return app
        }
    }

    private fun configureOptionalTenantAppCheck(
        appCtx: Context,
        tenantApp: FirebaseApp,
        config: TenantFirebaseBackendConfig
    ) {
        if (!BuildConfig.DEBUG) return
        val debugToken = config.appCheckDebugToken.trim()
        if (!isValidAppCheckDebugUuid(debugToken)) return
        if (!configuredAppCheckApps.add(tenantApp.name)) return
        runCatching {
            val debugPrefs = appCtx.getSharedPreferences(
                "$DEBUG_STORE_PREFIX${tenantApp.persistenceKey}",
                Context.MODE_PRIVATE
            )
            debugPrefs.edit().putString(DEBUG_SECRET_KEY, debugToken).commit()
            val appCheck = FirebaseAppCheck.getInstance(tenantApp)
            appCheck.setTokenAutoRefreshEnabled(true)
            appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        }.onFailure { err ->
            Log.w(TAG, "Optional tenant App Check setup skipped for ${config.projectId}: ${err.message}")
        }
    }

    fun getTenantAuth(
        context: Context,
        config: TenantFirebaseBackendConfig
    ): FirebaseAuth {
        val app = getOrCreateTenantApp(context, config)
        return FirebaseAuth.getInstance(app)
    }

    fun getTenantFirestore(
        context: Context,
        config: TenantFirebaseBackendConfig
    ): FirebaseFirestore {
        val appCtx = context.applicationContext
        com.bukukredit.bukukredit.service.OfflineAiConnectivity.init(appCtx)
        val app = getOrCreateTenantApp(appCtx, config)
        val dbId = config.effectiveDatabaseId()
        val db = FirebaseFirestore.getInstance(app, dbId)
        val cacheKey = "${app.name}|$dbId"
        if (configuredFirestoreKeys.add(cacheKey)) {
            runCatching {
                db.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(
                        persistentCacheSettings {
                            setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                        }
                    )
                }
            }
            if (com.bukukredit.bukukredit.service.OfflineAiConnectivity.isManualOffline() ||
                com.bukukredit.bukukredit.service.OfflineAiConnectivity.isQuotaExhausted()
            ) {
                runCatching { db.disableNetwork() }
            }
        }
        return db
    }

    /**
     * Terminates the cached tenant Firestore instance and clears its local persistent cache so a
     * recreated database starts completely clean with empty local storage and a fresh channel.
     */
    suspend fun resetTenantDatabaseClientAfterRebuild(
        context: Context,
        config: TenantFirebaseBackendConfig
    ) {
        val appCtx = context.applicationContext
        val normalized = config.normalized()
        val appName = appNameFor(normalized)
        val app = FirebaseApp.getApps(appCtx).firstOrNull { it.name == appName } ?: return
        val dbId = normalized.effectiveDatabaseId()
        val cacheKey = "${app.name}|$dbId"
        val db = runCatching { FirebaseFirestore.getInstance(app, dbId) }.getOrNull() ?: return
        runCatching { db.terminate().await() }
        runCatching { db.clearPersistence().await() }
        configuredFirestoreKeys.remove(cacheKey)
    }

    fun setActiveRuntimeBackend(context: Context, masterEmail: String, config: TenantFirebaseBackendConfig?) {
        val cleanEmail = masterEmail.trim().lowercase()
        activeRuntimeConfig = config?.takeIf { it.isConfigured() }
        saveCachedBackend(context, cleanEmail, activeRuntimeConfig)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_EMAIL, cleanEmail)
            .apply()
    }

    fun getActiveRuntimeBackend(context: Context): TenantFirebaseBackendConfig? {
        activeRuntimeConfig?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val email = prefs.getString(KEY_ACTIVE_EMAIL, null)?.trim()?.lowercase().orEmpty()
        if (email.isBlank() || StaffAuthConstants.isMasterGoogleAccount(email)) return null
        val cached = getCachedBackend(context, email)?.config?.takeIf { it.isConfigured() }
        activeRuntimeConfig = cached
        return cached
    }

    fun getCachedBackend(context: Context, masterEmail: String): CachedTenantBackendRecord? {
        val cleanEmail = masterEmail.trim().lowercase()
        if (cleanEmail.isBlank()) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "$KEY_RECORD_PREFIX${StaffAuthConstants.sha256(cleanEmail)}"
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val hasCustom = obj.optBoolean("hasCustom", false)
            val updatedAt = obj.optLong("updatedAt", 0L)
            val config = if (hasCustom) {
                TenantFirebaseBackendConfig(
                    enabled = true,
                    label = obj.optString("label", ""),
                    projectId = obj.optString("projectId", ""),
                    apiKey = obj.optString("apiKey", ""),
                    applicationId = obj.optString("applicationId", ""),
                    databaseId = obj.optString("databaseId", TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID),
                    webClientId = obj.optString("webClientId", ""),
                    storageBucket = obj.optString("storageBucket", ""),
                    gcmSenderId = obj.optString("gcmSenderId", ""),
                    appCheckDebugToken = obj.optString("appCheckDebugToken", ""),
                    ownerEmail = obj.optString("ownerEmail", "")
                ).normalized().takeIf { it.isConfigured() }
            } else {
                null
            }
            CachedTenantBackendRecord(
                masterEmail = cleanEmail,
                config = config,
                updatedAtMillis = updatedAt
            )
        }.getOrNull()
    }

    fun saveCachedBackend(
        context: Context,
        masterEmail: String,
        config: TenantFirebaseBackendConfig?
    ) {
        val cleanEmail = masterEmail.trim().lowercase()
        if (cleanEmail.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "$KEY_RECORD_PREFIX${StaffAuthConstants.sha256(cleanEmail)}"
        val obj = JSONObject().apply {
            put("updatedAt", System.currentTimeMillis())
            val valid = config?.normalized()?.takeIf { it.isConfigured() }
            put("hasCustom", valid != null)
            if (valid != null) {
                put("label", valid.label)
                put("projectId", valid.projectId)
                put("apiKey", valid.apiKey)
                put("applicationId", valid.applicationId)
                put("databaseId", valid.databaseId)
                put("webClientId", valid.webClientId)
                put("storageBucket", valid.storageBucket)
                put("gcmSenderId", valid.gcmSenderId)
                put("appCheckDebugToken", valid.appCheckDebugToken)
                put("ownerEmail", valid.ownerEmail)
            }
        }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    fun signOutAllTenantSessions(context: Context) {
        activeRuntimeConfig = null
        val appCtx = context.applicationContext
        runCatching {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ACTIVE_EMAIL)
                .apply()
        }
        runCatching {
            FirebaseApp.getApps(appCtx).forEach { app ->
                if (app.name.startsWith(APP_NAME_PREFIX)) {
                    runCatching { FirebaseAuth.getInstance(app).signOut() }
                }
            }
        }
    }

    /**
     * Disposes and removes any cached secondary [FirebaseApp] + Auth session for [rawConfig]
     * so a subsequent connection attempt initializes cleanly against freshly repaired server settings.
     */
    fun resetTenantAppInstance(
        context: Context,
        rawConfig: TenantFirebaseBackendConfig
    ) {
        val appCtx = context.applicationContext
        val normalized = rawConfig.normalized()
        val targetAppName = appNameFor(normalized)
        synchronized(appInitLock) {
            runCatching {
                FirebaseApp.getApps(appCtx)
                    .filter { it.name == targetAppName || (it.name.startsWith(APP_NAME_PREFIX) && it.options.projectId.equals(normalized.projectId, ignoreCase = true)) }
                    .forEach { app ->
                        runCatching { FirebaseAuth.getInstance(app).signOut() }
                        configuredAppCheckApps.remove(app.name)
                        knownTenantAppNames.remove(app.name)
                        configuredFirestoreKeys.removeIf { key -> key.startsWith("${app.name}::") }
                        runCatching { app.delete() }
                    }
            }
        }
    }

    /**
     * Resolves whether [masterEmail] is registered to use a dedicated BYOB Firebase project:
     * 1. Master Owner (`saputragadel@gmail.com`) always uses the Master Control Plane project.
     * 2. Checks `superUserLicenses/{sha256(email)}` for an active BYOB backend configuration.
     * 3. Falls back to `tenantBackendRoutes/{sha256(email)}` so invited Staff/Admin/Kolektor
     *    automatically route to their Super User's dedicated Firebase project with zero settings.
     */
    suspend fun resolveBackendFromMasterCloud(
        context: Context,
        masterDb: FirebaseFirestore,
        masterEmail: String,
        timeoutMs: Long = 6_500L,
        forceServer: Boolean = false
    ): Result<TenantFirebaseBackendConfig?> {
        val cleanEmail = masterEmail.trim().lowercase()
        if (cleanEmail.isBlank() || StaffAuthConstants.isMasterGoogleAccount(cleanEmail)) {
            setActiveRuntimeBackend(context, cleanEmail, null)
            return Result.success(null)
        }
        val docId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val source = if (forceServer) Source.SERVER else Source.DEFAULT
        return try {
            val resolved: TenantFirebaseBackendConfig? = withTimeoutOrNull(timeoutMs) {
                // Step 1: Check Super User's own license doc first
                val licenseSnap = runCatching {
                    masterDb.collection("superUserLicenses").document(docId).get(source).await()
                }.getOrNull()
                val license = licenseSnap?.takeIf { it.exists() }?.toObject(SuperUserLicense::class.java)
                val licenseConfig = license?.takeIf { it.active }?.toTenantFirebaseBackendConfig()
                if (licenseConfig != null) {
                    return@withTimeoutOrNull licenseConfig
                }

                // Step 2: Check staff/collaborator auto-routing table
                val routeSnap = runCatching {
                    masterDb.collection("tenantBackendRoutes").document(docId).get(source).await()
                }.getOrNull()
                val route = routeSnap?.takeIf { it.exists() }?.toObject(TenantBackendRoute::class.java)
                route?.takeIf { it.active }?.toTenantFirebaseBackendConfig()
            } ?: run {
                // Timeout (slow/offline network): preserve previously cached backend safely
                return Result.success(getCachedBackend(context, cleanEmail)?.config)
            }

            setActiveRuntimeBackend(context, cleanEmail, resolved)
            Result.success(resolved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed resolving tenant backend for $cleanEmail: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Live connection verifier for Master Super User before saving a tenant's Firebase config.
     * Tests that the secondary FirebaseApp initializes cleanly and the target Firestore database
     * responds from Google's servers. Note that PERMISSION_DENIED on an unauthenticated probe
     * confirms that the Project ID, API Key, Database ID, and Security Rules are all active!
     */
    suspend fun testTenantConnection(
        context: Context,
        rawConfig: TenantFirebaseBackendConfig
    ): TenantConnectionTestResult {
        val validated = rawConfig.copy(enabled = true).validateForSave().getOrElse { err ->
            return TenantConnectionTestResult(
                reachable = false,
                title = "Konfigurasi Belum Valid",
                detail = err.message ?: "Periksa kembali Project ID, API Key, dan App ID."
            )
        }
        return try {
            // 1. Live Firebase Auth / Identity Platform probe (catches CONFIGURATION_NOT_FOUND immediately!)
            val authProbe = FirebaseTenantAutoProvisioner.probeAuthInitializationPublic(
                apiKey = validated.apiKey,
                projectId = validated.projectId
            )
            when (authProbe.status) {
                FirebaseTenantAutoProvisioner.AuthProbeStatus.CONFIGURATION_NOT_FOUND -> {
                    return TenantConnectionTestResult(
                        reachable = false,
                        title = "Firebase Auth Belum Aktif (CONFIGURATION_NOT_FOUND)",
                        detail = "Proyek '${validated.projectId}' belum mengaktifkan Firebase Authentication. Klien tidak akan bisa login sebelum Authentication -> Get Started & Login Google diaktifkan.",
                        rulesProtected = false,
                        authInitialized = false,
                        authErrorCode = "CONFIGURATION_NOT_FOUND"
                    )
                }
                FirebaseTenantAutoProvisioner.AuthProbeStatus.API_KEY_INVALID,
                FirebaseTenantAutoProvisioner.AuthProbeStatus.PROJECT_NOT_FOUND -> {
                    return TenantConnectionTestResult(
                        reachable = false,
                        title = "API Key / Proyek Tidak Ditemukan (${authProbe.errorCode})",
                        detail = "Proyek '${validated.projectId}' menolak API Key atau proyek sudah dihapus di Firebase Console.",
                        rulesProtected = false,
                        authInitialized = false,
                        authErrorCode = authProbe.errorCode
                    )
                }
                else -> Unit
            }

            val tenantDb = getTenantFirestore(context, validated)
            val probeResult = withTimeoutOrNull(8_000L) {
                try {
                    tenantDb.collection("_bukukredit_connectivity_probe")
                        .document("ping")
                        .get(Source.SERVER)
                        .await()
                    TenantConnectionTestResult(
                        reachable = true,
                        title = "Server Firebase Terjangkau",
                        detail = "Proyek '${validated.projectId}' (database: ${validated.effectiveDatabaseId()}) & Firebase Auth aktif. Pastikan firestore.rules sudah dipasang agar data terlindungi.",
                        rulesProtected = false,
                        authInitialized = authProbe.status != FirebaseTenantAutoProvisioner.AuthProbeStatus.OPERATION_NOT_ALLOWED,
                        authErrorCode = authProbe.errorCode
                    )
                } catch (fe: FirebaseFirestoreException) {
                    when (fe.code) {
                        FirebaseFirestoreException.Code.PERMISSION_DENIED,
                        FirebaseFirestoreException.Code.UNAUTHENTICATED -> TenantConnectionTestResult(
                            reachable = true,
                            title = if (authProbe.status == FirebaseTenantAutoProvisioner.AuthProbeStatus.OPERATION_NOT_ALLOWED) {
                                "Firestore Siap • Login Google Belum Aktif"
                            } else {
                                "Terhubung & Terlindungi Rules"
                            },
                            detail = if (authProbe.status == FirebaseTenantAutoProvisioner.AuthProbeStatus.OPERATION_NOT_ALLOWED) {
                                "Firestore '${validated.projectId}' aktif, tetapi metode login Google belum aktif (OPERATION_NOT_ALLOWED)."
                            } else {
                                "Proyek '${validated.projectId}' (database: ${validated.effectiveDatabaseId()}) aktif, Firebase Auth siap, dan aturan keamanan Firestore sudah aktif."
                            },
                            rulesProtected = true,
                            authInitialized = authProbe.status != FirebaseTenantAutoProvisioner.AuthProbeStatus.OPERATION_NOT_ALLOWED,
                            authErrorCode = authProbe.errorCode
                        )
                        FirebaseFirestoreException.Code.NOT_FOUND -> TenantConnectionTestResult(
                            reachable = false,
                            title = "Database Firestore Belum Dibuat",
                            detail = "Proyek '${validated.projectId}' ditemukan, tetapi database '${validated.effectiveDatabaseId()}' belum dibuat di Firebase Console -> Firestore Database.",
                            authInitialized = authProbe.isReady,
                            authErrorCode = authProbe.errorCode
                        )
                        FirebaseFirestoreException.Code.INVALID_ARGUMENT,
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION -> TenantConnectionTestResult(
                            reachable = false,
                            title = "Konfigurasi Proyek Tidak Cocok",
                            detail = "Firebase menolak permintaan (${fe.code.name}): ${fe.localizedMessage ?: "Periksa Project ID, API Key, dan Database ID."}",
                            authInitialized = authProbe.isReady,
                            authErrorCode = authProbe.errorCode
                        )
                        else -> TenantConnectionTestResult(
                            reachable = false,
                            title = "Gagal Menghubungi Server (${fe.code.name})",
                            detail = fe.localizedMessage ?: "Periksa koneksi internet dan konfigurasi Firebase proyek klien.",
                            authInitialized = authProbe.isReady,
                            authErrorCode = authProbe.errorCode
                        )
                    }
                }
            }
            probeResult ?: TenantConnectionTestResult(
                reachable = false,
                title = "Waktu Koneksi Habis",
                detail = "Tidak ada respons dalam 8 detik dari '${validated.projectId}'. Periksa koneksi internet atau pastikan Firestore sudah diaktifkan di Firebase Console.",
                authInitialized = authProbe.isReady,
                authErrorCode = authProbe.errorCode
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TenantConnectionTestResult(
                reachable = false,
                title = "Gagal Inisialisasi Firebase",
                detail = e.localizedMessage ?: e.javaClass.simpleName,
                authInitialized = false
            )
        }
    }

    fun readAppPackageName(context: Context): String = context.applicationContext.packageName

    @Suppress("DEPRECATION")
    fun readRuntimeSigningFingerprint(context: Context, algorithm: String): String {
        return runCatching {
            val pm = context.applicationContext.packageManager
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(
                    context.applicationContext.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(
                    context.applicationContext.packageName,
                    PackageManager.GET_SIGNATURES
                )
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return@runCatching ""
            val digest = MessageDigest.getInstance(algorithm).digest(certBytes)
            digest.joinToString(":") { b -> String.format("%02X", b) }
        }.getOrDefault("")
    }

    fun readRuntimeSigningSha1(context: Context): String =
        readRuntimeSigningFingerprint(context, "SHA-1")

    fun readRuntimeSigningSha256(context: Context): String =
        readRuntimeSigningFingerprint(context, "SHA-256")
}
