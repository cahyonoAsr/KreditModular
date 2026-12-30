package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import android.util.Base64
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Automates all 3 required BYOB rules from the Super Admin menu directly to a target client's
 * Firebase project using official Google/Firebase REST APIs:
 *   0) Auto-discovers accessible Firebase projects (or creates a new free-tier Firebase project),
 *      enables required Google APIs, and ensures Firestore `(default)` exists.
 *   1) Android App registration + APK SHA-1 & SHA-256 certificate upload + live google-services.json
 *      fetch + Firebase Auth initialization & Google Sign-In Identity Provider activation.
 *   2) Firestore Security Rules (`assets/tenant_firestore.rules`) upload & live release.
 *   3) Returns the ready-to-push [TenantFirebaseBackendConfig] for Master Hybrid routing (`superUserLicenses`
 *      + `tenantBackendRoutes`).
 *
 * Networking reliability:
 * - Uses OkHttp with native HTTP `PATCH`, HTTP/2 pooling, and exponential-backoff retries on
 *   transient DNS/network failures and newly-enabled Google API propagation delays.
 * - Includes an automatic DNS-over-HTTPS fallback directly over IP (`8.8.8.8` / `1.1.1.1`) so
 *   carrier/ISP/Private-DNS lookup failures on `identitytoolkit.googleapis.com` or
 *   `firebaserules.googleapis.com` recover transparently while keeping full TLS certificate validation.
 *
 * Security: The caller's OAuth2 access token is held strictly in volatile memory for the duration of the
 * HTTPS request sequence and is never logged or persisted.
 */
object FirebaseTenantAutoProvisioner {

    const val ASSET_TENANT_FIRESTORE_RULES = "tenant_firestore.rules"
    private const val CONNECT_TIMEOUT_SEC = 18L
    private const val READ_TIMEOUT_SEC = 28L
    private const val WRITE_TIMEOUT_SEC = 25L
    private const val DOH_CACHE_TTL_MS = 5 * 60 * 1000L
    private const val DEFAULT_FIRESTORE_LOCATION = "asia-southeast2" // Jakarta
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val PROJECT_ID_REGEX = Regex("^[a-z][a-z0-9-]{4,30}[a-z0-9]$")
    private val DATABASE_ID_REGEX = Regex("^(\\(default\\)|[a-z][a-z0-9-]{2,62})$")
    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    data class FirebaseProjectSummary(
        val projectId: String,
        val displayName: String,
        val projectNumber: String = "",
        val state: String = "ACTIVE"
    )

    enum class ProvisionStepStatus {
        SUCCESS,
        WARNING,
        FAILED,
        SKIPPED
    }

    data class ProvisionStepOutcome(
        val ruleNumber: Int,
        val title: String,
        val status: ProvisionStepStatus,
        val detail: String
    )

    data class AutoProvisionReport(
        val overallSuccess: Boolean,
        val resolvedConfig: TenantFirebaseBackendConfig,
        val steps: List<ProvisionStepOutcome>,
        val summary: String
    )

    private data class HttpResult(
        val code: Int,
        val body: String
    ) {
        val isSuccess: Boolean get() = code in 200..299
    }

    private data class CachedDnsEntry(
        val addresses: List<InetAddress>,
        val expiresAtMillis: Long
    )

    private val dohCache = ConcurrentHashMap<String, CachedDnsEntry>()

    /**
     * Separate bare client used ONLY for literal-IP DNS-over-HTTPS queries (`8.8.8.8` and `1.1.1.1`),
     * which require zero system DNS resolution and verify Google/Cloudflare's real IP SAN TLS certs.
     */
    private val dohBootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8L, TimeUnit.SECONDS)
            .readTimeout(8L, TimeUnit.SECONDS)
            .callTimeout(10L, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * System DNS first; if Android/ISP/Private DNS throws [UnknownHostException] for a Google API
     * hostname (commonly seen on `identitytoolkit.googleapis.com` or `firebaserules.googleapis.com`
     * on mobile networks), transparently resolves IPv4 records via Google Public DoH (`8.8.8.8`)
     * or Cloudflare DoH (`1.1.1.1`) while preserving strict TLS SNI & hostname verification.
     */
    private val resilientGoogleDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val cleanHost = hostname.trim().lowercase()
            val systemResult = runCatching { Dns.SYSTEM.lookup(cleanHost) }.getOrNull()
            if (!systemResult.isNullOrEmpty()) {
                // Prefer IPv4 first on mobile networks that advertise broken IPv6 routes
                val ipv4 = systemResult.filterIsInstance<Inet4Address>()
                return if (ipv4.isNotEmpty()) ipv4 + systemResult.filter { it !is Inet4Address } else systemResult
            }

            val now = System.currentTimeMillis()
            dohCache[cleanHost]?.takeIf { it.expiresAtMillis > now && it.addresses.isNotEmpty() }?.let {
                return it.addresses
            }

            val resolved = resolveViaDirectIpDoh(cleanHost)
            if (resolved.isNotEmpty()) {
                dohCache[cleanHost] = CachedDnsEntry(
                    addresses = resolved,
                    expiresAtMillis = now + DOH_CACHE_TTL_MS
                )
                return resolved
            }

            throw UnknownHostException("Unable to resolve host \"$cleanHost\" (System DNS & DoH 8.8.8.8/1.1.1.1)")
        }
    }

    private val apiHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(resilientGoogleDns)
            .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun resolveViaDirectIpDoh(hostname: String): List<InetAddress> {
        val encoded = URLEncoder.encode(hostname, "UTF-8")
        val endpoints = listOf(
            "https://8.8.8.8/resolve?name=$encoded&type=A",
            "https://1.1.1.1/dns-query?name=$encoded&type=A"
        )
        for (url in endpoints) {
            val ips = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-json")
                    .get()
                    .build()
                dohBootstrapClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    parseDohAnswerIps(body)
                }
            }.getOrDefault(emptyList())
            if (ips.isNotEmpty()) {
                val addrs = ips.mapNotNull { ip -> runCatching { InetAddress.getByName(ip) }.getOrNull() }
                if (addrs.isNotEmpty()) return addrs
            }
        }
        return emptyList()
    }

    internal fun parseDohAnswerIps(rawJson: String): List<String> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val answers = root.optJSONArray("Answer") ?: return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until answers.length()) {
            val entry = answers.optJSONObject(i) ?: continue
            // DNS record type 1 = IPv4 A record
            if (entry.optInt("type", -1) != 1) continue
            val data = entry.optString("data").trim()
            if (IPV4_REGEX.matches(data)) {
                result += data
            }
        }
        return result.distinct()
    }

    fun loadBundledTenantRules(context: Context): String {
        return runCatching {
            context.assets.open(ASSET_TENANT_FIRESTORE_RULES).bufferedReader(StandardCharsets.UTF_8).use {
                it.readText()
            }
        }.getOrDefault("")
    }

    fun isValidProjectId(projectId: String): Boolean =
        PROJECT_ID_REGEX.matches(projectId.trim())

    /**
     * Deterministic prefix (`bk-<slug>-`) matching [suggestProjectId] so retries can locate and reuse
     * a client's already-created GCP/Firebase project instead of burning extra GCP project quota.
     */
    fun projectIdPrefixFor(clientLabelOrEmail: String): String {
        val rawBase = clientLabelOrEmail
            .substringBefore("@")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(14)
            .ifBlank { "klien" }
        return "bk-$rawBase-".replace(Regex("-+"), "-")
    }

    /**
     * Generates a clean, valid Firebase Project ID suggestion derived from the client's name/email.
     */
    fun suggestProjectId(clientLabelOrEmail: String, randomSuffix: String): String {
        val prefix = projectIdPrefixFor(clientLabelOrEmail)
        val cleanSuffix = randomSuffix.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(5).ifBlank { "01" }
        val candidate = "$prefix$cleanSuffix"
            .replace(Regex("-+"), "-")
            .trim('-')
            .take(28)
            .trimEnd('-')
        return if (isValidProjectId(candidate)) candidate else "bk-klien-$cleanSuffix"
    }

    /**
     * Sanitizes a human-readable display name to satisfy Google Cloud Resource Manager v3 rules:
     * 4 to 30 characters containing ONLY ASCII letters, digits, hyphens, single quotes, spaces,
     * and exclamation points (rejecting `#`, `•`, `@`, `_`, parentheses, emoji, etc.).
     */
    fun sanitizeProjectDisplayName(rawName: String, fallbackProjectId: String = "bukukredit"): String {
        val cleaned = rawName
            .replace(Regex("[^A-Za-z0-9' !\\-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('-')
            .trim()
            .take(30)
            .trimEnd(' ', '-')
        if (cleaned.length >= 4) return cleaned

        val fallbackSlug = fallbackProjectId
            .replace(Regex("[^A-Za-z0-9\\-]+"), "-")
            .trim('-')
            .ifBlank { "bukukredit" }
        val combined = if (cleaned.isNotBlank()) {
            "$cleaned $fallbackSlug"
        } else {
            "BukuKredit $fallbackSlug"
        }
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(30)
            .trimEnd(' ', '-')
        return if (combined.length >= 4) combined else "BukuKredit Server"
    }

    /**
     * Searches the authorized Google account for an existing ACTIVE `bk-<slug>-*` project (either
     * already attached to Firebase or a raw GCP project created on an earlier attempt before 403).
     */
    suspend fun findExistingReusableBkProject(
        accessToken: String,
        projectIdPrefix: String
    ): FirebaseProjectSummary? = withContext(Dispatchers.IO) {
        val token = accessToken.trim().removePrefix("Bearer ").trim()
        val cleanPrefix = projectIdPrefix.trim().lowercase()
        if (token.length < 20 || !cleanPrefix.startsWith("bk-")) return@withContext null

        // 1) Prefer an existing ACTIVE Firebase project matching the prefix
        listAccessibleFirebaseProjects(token).getOrNull()
            ?.firstOrNull { it.projectId.startsWith(cleanPrefix, ignoreCase = true) }
            ?.let { return@withContext it }

        // 2) Fallback: search Cloud Resource Manager v3 for a dangling ACTIVE GCP project
        val encodedQuery = URLEncoder.encode("id:$cleanPrefix*", "UTF-8")
        val searchUrl = "https://cloudresourcemanager.googleapis.com/v3/projects:search?query=$encodedQuery&pageSize=10"
        val searchRes = executeHttp("GET", searchUrl, token, maxAttempts = 2)
        if (!searchRes.isSuccess) return@withContext null
        parseCloudResourceManagerProjectsSearch(searchRes.body)
            .firstOrNull { it.projectId.startsWith(cleanPrefix, ignoreCase = true) }
    }

    internal fun parseCloudResourceManagerProjectsSearch(rawJson: String): List<FirebaseProjectSummary> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("projects") ?: return emptyList()
        val items = mutableListOf<FirebaseProjectSummary>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pid = obj.optString("projectId").trim().lowercase()
            if (pid.isBlank() || !isValidProjectId(pid)) continue
            val state = obj.optString("state", "ACTIVE").trim()
            if (!state.equals("ACTIVE", ignoreCase = true)) continue
            val displayName = obj.optString("displayName").trim().ifBlank { pid }
            val namePath = obj.optString("name").trim()
            val number = namePath.substringAfter("projects/", "").filter { it.isDigit() }
            items += FirebaseProjectSummary(
                projectId = pid,
                displayName = displayName,
                projectNumber = number,
                state = state
            )
        }
        return items.sortedBy { it.projectId }
    }

    /**
     * Reads the email address of the currently authorized Google Cloud OAuth2 token so Super Admin
     * can immediately confirm which Google account owns the target Firebase project.
     */
    suspend fun fetchAuthorizedAccountEmail(accessToken: String): String? = withContext(Dispatchers.IO) {
        val token = accessToken.trim().removePrefix("Bearer ").trim()
        if (token.length < 20) return@withContext null
        val res = executeHttp("GET", "https://www.googleapis.com/oauth2/v2/userinfo", token)
        if (!res.isSuccess) return@withContext null
        runCatching {
            JSONObject(res.body).optString("email").trim().takeIf { it.contains("@") }
        }.getOrNull()
    }

    /**
     * Lists all active Firebase projects accessible to the authorized Google account so the Super Admin
     * can simply tap a project with zero manual typing and zero 403 mismatch errors.
     */
    suspend fun listAccessibleFirebaseProjects(accessToken: String): Result<List<FirebaseProjectSummary>> =
        withContext(Dispatchers.IO) {
            val token = accessToken.trim().removePrefix("Bearer ").trim()
            if (token.length < 20) {
                return@withContext Result.failure(IllegalArgumentException("Token otorisasi Google Cloud tidak valid."))
            }
            val url = "https://firebase.googleapis.com/v1beta1/projects?pageSize=50"
            val res = executeHttp("GET", url, token)
            if (!res.isSuccess) {
                val msg = extractGoogleApiError(res.body)
                return@withContext Result.failure(
                    IllegalStateException("Gagal memuat daftar proyek Firebase (HTTP ${res.code}): $msg")
                )
            }
            Result.success(parseFirebaseProjectsResponse(res.body))
        }

    internal fun parseFirebaseProjectsResponse(rawJson: String): List<FirebaseProjectSummary> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("results") ?: return emptyList()
        val items = mutableListOf<FirebaseProjectSummary>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pid = obj.optString("projectId").trim()
            if (pid.isBlank()) continue
            val state = obj.optString("state", "ACTIVE").trim()
            if (state.equals("DELETED", ignoreCase = true)) continue
            val displayName = obj.optString("displayName").trim().ifBlank { pid }
            val number = obj.optString("projectNumber").trim()
            items += FirebaseProjectSummary(
                projectId = pid,
                displayName = displayName,
                projectNumber = number,
                state = state
            )
        }
        return items.sortedBy { it.displayName.lowercase() }
    }

    /**
     * Attaches Firebase to an existing GCP project (checking first if already attached, proactively
     * enabling `firebase.googleapis.com`, and retrying on transient newly-created-project IAM propagation 403s).
     */
    suspend fun attachFirebaseToExistingGcpProject(
        accessToken: String,
        projectId: String,
        displayName: String,
        onStatus: (String) -> Unit = {}
    ): Result<FirebaseProjectSummary> = withContext(Dispatchers.IO) {
        val token = accessToken.trim().removePrefix("Bearer ").trim()
        val cleanPid = projectId.trim().lowercase()
        val cleanName = sanitizeProjectDisplayName(displayName, cleanPid)
        if (token.length < 20) {
            return@withContext Result.failure(IllegalArgumentException("Token otorisasi Google Cloud belum siap."))
        }
        if (!isValidProjectId(cleanPid)) {
            return@withContext Result.failure(
                IllegalArgumentException("ID Proyek tidak valid (6-30 karakter, huruf kecil, angka, tanda hubung).")
            )
        }

        // 1) Fast check: if Firebase is ALREADY active on this project (e.g. client attached it in console), skip :addFirebase
        val checkUrl = "https://firebase.googleapis.com/v1beta1/projects/$cleanPid"
        val checkRes = executeHttp("GET", checkUrl, token, maxAttempts = 2)
        if (checkRes.isSuccess) {
            val existingObj = runCatching { JSONObject(checkRes.body) }.getOrNull()
            val resolvedName = existingObj?.optString("displayName").orEmpty().trim().ifBlank { cleanName }
            val resolvedNum = existingObj?.optString("projectNumber").orEmpty().trim()
            return@withContext Result.success(
                FirebaseProjectSummary(
                    projectId = cleanPid,
                    displayName = resolvedName,
                    projectNumber = resolvedNum
                )
            )
        }

        // 2) Proactively enable firebase.googleapis.com on the target GCP project before :addFirebase
        onStatus("Menyiapkan layanan Firebase Management pada '$cleanPid'...")
        val enableUrl = "https://serviceusage.googleapis.com/v1/projects/$cleanPid/services/firebase.googleapis.com:enable"
        val enableRes = executeHttp("POST", enableUrl, token, "{}", maxAttempts = 2)
        if (enableRes.isSuccess) {
            val opName = runCatching { JSONObject(enableRes.body).optString("name") }.getOrDefault("")
            val done = runCatching { JSONObject(enableRes.body).optBoolean("done", false) }.getOrDefault(false)
            if (opName.isNotBlank() && !done) {
                pollGenericOperation(
                    opUrl = "https://serviceusage.googleapis.com/v1/${opName.trimStart('/')}",
                    token = token,
                    maxAttempts = 6
                )
            }
        }

        // 3) Call :addFirebase with IAM-propagation-aware retries (fresh GCP projects take 2-8s to propagate Owner IAM)
        onStatus("Mengaktifkan Firebase pada '$cleanPid'...")
        val addUrl = "https://firebase.googleapis.com/v1beta1/projects/$cleanPid:addFirebase"
        val retryDelaysMs = longArrayOf(2_000L, 3_000L, 4_000L)
        var lastAddRes = HttpResult(-1, "")
        for (attempt in 0 until 4) {
            val useQuotaHeader = attempt == 1 || attempt == 3
            lastAddRes = executeHttp(
                method = "POST",
                urlString = addUrl,
                bearerToken = token,
                jsonBody = "{}",
                quotaProjectId = if (useQuotaHeader) cleanPid else null,
                maxAttempts = 2
            )
            if (lastAddRes.isSuccess) {
                val opName = runCatching { JSONObject(lastAddRes.body).optString("name") }.getOrDefault("")
                if (opName.isNotBlank()) {
                    pollGenericOperation(
                        opUrl = "https://firebase.googleapis.com/v1beta1/${opName.trimStart('/')}",
                        token = token,
                        maxAttempts = 15
                    )
                }
                return@withContext Result.success(
                    FirebaseProjectSummary(
                        projectId = cleanPid,
                        displayName = cleanName
                    )
                )
            }
            if (lastAddRes.code == 409) {
                val verify = executeHttp("GET", checkUrl, token, maxAttempts = 2)
                if (verify.isSuccess) {
                    return@withContext Result.success(
                        FirebaseProjectSummary(projectId = cleanPid, displayName = cleanName)
                    )
                }
            }
            val retryable = attempt < 3 && (lastAddRes.code == 403 || lastAddRes.code == 404 || lastAddRes.code >= 500 || lastAddRes.code == -1)
            if (!retryable) break
            onStatus("Menunggu izin proyek baru '$cleanPid' aktif (${attempt + 2}/4)...")
            delay(retryDelaysMs[attempt.coerceAtMost(retryDelaysMs.lastIndex)])
        }

        val err = extractGoogleApiError(lastAddRes.body)
        val friendlyMessage = if (lastAddRes.code == 403) {
            "Proyek '$cleanPid' sudah dibuat, tetapi akun Google ini belum menyetujui Syarat Layanan Firebase (HTTP 403: $err). " +
                "Ketuk 'Buka Firebase Console' di bawah 1x untuk menyetujui syarat, lalu coba lagi — atau pakai Mode Tanpa OAuth (Impor google-services.json)."
        } else {
            "Proyek cloud '$cleanPid' dibuat tetapi aktivasi Firebase gagal (HTTP ${lastAddRes.code}): $err. " +
                "Buka console.firebase.google.com sekali atau gunakan Mode Tanpa OAuth."
        }
        Result.failure(IllegalStateException(friendlyMessage))
    }

    /**
     * Creates a brand-new Google Cloud project and attaches Firebase to it in one sequence so
     * Super Admin does not even need to open a browser console when creating a new client server.
     */
    suspend fun createNewFirebaseProject(
        accessToken: String,
        projectId: String,
        displayName: String,
        onStatus: (String) -> Unit = {}
    ): Result<FirebaseProjectSummary> = withContext(Dispatchers.IO) {
        val token = accessToken.trim().removePrefix("Bearer ").trim()
        val cleanPid = projectId.trim().lowercase()
        val cleanName = sanitizeProjectDisplayName(displayName, cleanPid)
        if (token.length < 20) {
            return@withContext Result.failure(IllegalArgumentException("Token otorisasi Google Cloud belum siap."))
        }
        if (!isValidProjectId(cleanPid)) {
            return@withContext Result.failure(
                IllegalArgumentException("ID Proyek tidak valid (6-30 karakter, huruf kecil, angka, tanda hubung).")
            )
        }

        // Step A: Create GCP Project via Cloud Resource Manager v3
        onStatus("Membuat proyek Google Cloud '$cleanPid'...")
        val createProjectBody = JSONObject().apply {
            put("projectId", cleanPid)
            put("displayName", cleanName)
        }.toString()
        val crmRes = executeHttp("POST", "https://cloudresourcemanager.googleapis.com/v3/projects", token, createProjectBody)
        if (!crmRes.isSuccess && crmRes.code != 409) {
            val err = extractGoogleApiError(crmRes.body)
            return@withContext Result.failure(
                IllegalStateException(
                    "Tidak bisa membuat proyek otomatis (HTTP ${crmRes.code}): $err. " +
                        "Anda bisa membuat proyek 1x di console.firebase.google.com lalu impor google-services.json (Mode Tanpa OAuth)."
                )
            )
        }
        if (crmRes.isSuccess) {
            val opName = runCatching { JSONObject(crmRes.body).optString("name") }.getOrDefault("")
            if (opName.isNotBlank()) {
                val opError = pollGenericOperationError(
                    opUrl = "https://cloudresourcemanager.googleapis.com/v3/${opName.trimStart('/')}",
                    token = token,
                    maxAttempts = 18
                )
                if (!opError.isNullOrBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Pembuatan proyek '$cleanPid' ditolak Google Cloud: $opError. " +
                                "Coba ganti ID Proyek atau impor google-services.json (Mode Tanpa OAuth)."
                        )
                    )
                }
            }
            // Brief settle pause so Owner IAM propagates before enabling APIs / attaching Firebase
            delay(1_500L)
        }

        // Step B: Attach Firebase to the newly created GCP Project (with API enablement & IAM retry)
        attachFirebaseToExistingGcpProject(
            accessToken = token,
            projectId = cleanPid,
            displayName = cleanName,
            onStatus = onStatus
        )
    }

    suspend fun provisionTargetFirebaseProject(
        context: Context,
        accessToken: String,
        baseConfig: TenantFirebaseBackendConfig,
        applyRule1AuthAndSha: Boolean = true,
        applyRule2FirestoreRules: Boolean = true,
        onProgress: (stepIndex: Int, message: String) -> Unit = { _, _ -> }
    ): AutoProvisionReport = withContext(Dispatchers.IO) {
        val token = accessToken.trim().removePrefix("Bearer ").trim()
        val initial = baseConfig.normalized()
        val projectId = initial.projectId
        val databaseId = initial.effectiveDatabaseId()
        val steps = mutableListOf<ProvisionStepOutcome>()
        var workingConfig = initial.copy(enabled = true)

        if (token.length < 20) {
            return@withContext AutoProvisionReport(
                overallSuccess = false,
                resolvedConfig = workingConfig,
                steps = listOf(
                    ProvisionStepOutcome(
                        ruleNumber = 1,
                        title = "Otorisasi Google Cloud",
                        status = ProvisionStepStatus.FAILED,
                        detail = "Token otorisasi Google Cloud belum tersedia. Ketuk tombol 1-Klik untuk memberi izin Google."
                    )
                ),
                summary = "Token otorisasi Google Cloud belum valid."
            )
        }

        if (!isValidProjectId(projectId)) {
            return@withContext AutoProvisionReport(
                overallSuccess = false,
                resolvedConfig = workingConfig,
                steps = listOf(
                    ProvisionStepOutcome(
                        ruleNumber = 1,
                        title = "Validasi Project ID",
                        status = ProvisionStepStatus.FAILED,
                        detail = "Project ID \"$projectId\" tidak valid (gunakan huruf kecil, angka, dan tanda hubung)."
                    )
                ),
                summary = "Project ID Firebase tujuan tidak valid."
            )
        }

        if (!DATABASE_ID_REGEX.matches(databaseId)) {
            return@withContext AutoProvisionReport(
                overallSuccess = false,
                resolvedConfig = workingConfig,
                steps = listOf(
                    ProvisionStepOutcome(
                        ruleNumber = 2,
                        title = "Validasi Database ID",
                        status = ProvisionStepStatus.FAILED,
                        detail = "Database ID \"$databaseId\" tidak valid. Gunakan (default) atau nama database Firestore yang sah."
                    )
                ),
                summary = "Database ID Firestore tujuan tidak valid."
            )
        }

        val packageName = TenantFirebaseManager.readAppPackageName(context)
        val runtimeSha1 = TenantFirebaseManager.readRuntimeSigningSha1(context)
        val runtimeSha256 = TenantFirebaseManager.readRuntimeSigningSha256(context)

        // Enable required Firebase/Firestore/Auth APIs automatically on fresh projects
        onProgress(0, "Mengaktifkan layanan Firebase Auth, Firestore & Rules pada $projectId...")
        val newlyEnabledApis = ensureRequiredServicesEnabled(token, projectId)
        if (newlyEnabledApis) {
            delay(2_000L)
        }

        // =========================================================================
        // ATURAN 1: Daftar Aplikasi Android + Upload SHA-1/SHA-256 + Ambil Config + Aktifkan Google Sign-In
        // =========================================================================
        var rule1FailedWithPermission = false
        if (applyRule1AuthAndSha) {
            onProgress(1, "Aturan 1/3: Mendaftarkan APK, SHA-1/SHA-256 & Google Sign-In...")
            val rule1Result = executeRule1AndroidAppShaAndGoogleSignIn(
                token = token,
                projectId = projectId,
                packageName = packageName,
                sha1 = runtimeSha1,
                sha256 = runtimeSha256,
                currentConfig = workingConfig
            )
            workingConfig = rule1Result.first
            steps += rule1Result.second
            if (rule1Result.second.status == ProvisionStepStatus.FAILED &&
                (rule1Result.second.detail.contains("HTTP 403") || rule1Result.second.detail.contains("HTTP 404"))
            ) {
                rule1FailedWithPermission = true
            }
        } else {
            steps += ProvisionStepOutcome(
                ruleNumber = 1,
                title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
                status = ProvisionStepStatus.SKIPPED,
                detail = "Dilewati sesuai pilihan Super Admin."
            )
        }

        // =========================================================================
        // ATURAN 2: Pastikan Firestore Database ada + Deploy Security Rules (`tenant_firestore.rules`)
        // =========================================================================
        if (applyRule2FirestoreRules) {
            if (rule1FailedWithPermission) {
                steps += ProvisionStepOutcome(
                    ruleNumber = 2,
                    title = "Aturan Keamanan Database (firestore.rules)",
                    status = ProvisionStepStatus.SKIPPED,
                    detail = "Ditunda karena akun Google yang dipilih belum memiliki akses ke proyek '$projectId'. Pilih proyek dari daftar milik Anda."
                )
            } else {
                onProgress(2, "Aturan 2/3: Menyiapkan Firestore & memasang firestore.rules...")
                val ensureDbResult = ensureFirestoreDatabaseExists(token, projectId, databaseId)
                if (!ensureDbResult.ready) {
                    steps += ProvisionStepOutcome(
                        ruleNumber = 2,
                        title = "Aturan Keamanan Database (firestore.rules)",
                        status = ProvisionStepStatus.FAILED,
                        detail = ensureDbResult.detail.ifBlank {
                            "Database Firestore '$databaseId' belum berhasil dibuat di proyek '$projectId'."
                        }
                    )
                } else {
                    val rulesContent = loadBundledTenantRules(context)
                    steps += executeRule2DeployFirestoreRules(
                        token = token,
                        projectId = projectId,
                        databaseId = databaseId,
                        rulesContent = rulesContent
                    )
                }
            }
        } else {
            steps += ProvisionStepOutcome(
                ruleNumber = 2,
                title = "Aturan Keamanan Database (firestore.rules)",
                status = ProvisionStepStatus.SKIPPED,
                detail = "Dilewati sesuai pilihan Super Admin."
            )
        }

        val hasFailure = steps.any { it.status == ProvisionStepStatus.FAILED }
        val hasWarning = steps.any { it.status == ProvisionStepStatus.WARNING }
        val summary = when {
            !hasFailure && !hasWarning ->
                "Aturan 1 & 2 berhasil diterapkan otomatis ke proyek $projectId."
            !hasFailure ->
                "Penerapan otomatis selesai dengan catatan kecil — periksa detail di bawah."
            rule1FailedWithPermission ->
                "Akun Google yang diotorisasi tidak memiliki akses ke proyek '$projectId'. Pilih proyek langsung dari daftar milik Anda."
            else ->
                "Sebagian aturan gagal diterapkan otomatis. Periksa rincian di bawah."
        }

        AutoProvisionReport(
            overallSuccess = !hasFailure,
            resolvedConfig = workingConfig,
            steps = steps,
            summary = summary
        )
    }

    private suspend fun ensureRequiredServicesEnabled(token: String, projectId: String): Boolean {
        val url = "https://serviceusage.googleapis.com/v1/projects/$projectId/services:batchEnable"
        val body = JSONObject().apply {
            put(
                "serviceIds",
                JSONArray().apply {
                    put("serviceusage.googleapis.com")
                    put("firebase.googleapis.com")
                    put("firebaserules.googleapis.com")
                    put("firestore.googleapis.com")
                    put("identitytoolkit.googleapis.com")
                }
            )
        }.toString()
        // Omit X-Goog-User-Project first so freshly created projects don't fail with 403 USER_PROJECT_DENIED
        // before serviceusage.services.use propagates; executeHttp will still fall back to projectId if needed.
        val res = executeHttp("POST", url, token, body, quotaProjectId = null, fallbackQuotaProjectId = projectId)
        if (res.isSuccess) {
            val json = runCatching { JSONObject(res.body) }.getOrNull()
            val opName = json?.optString("name").orEmpty()
            val alreadyDone = json?.optBoolean("done", false) ?: false
            if (opName.isNotBlank() && !alreadyDone) {
                pollGenericOperation(
                    opUrl = "https://serviceusage.googleapis.com/v1/${opName.trimStart('/')}",
                    token = token,
                    maxAttempts = 8,
                    quotaProjectId = null
                )
                return true
            }
        }
        return false
    }

    private data class DatabaseEnsureResult(
        val ready: Boolean,
        val inDeletionCooldown: Boolean = false,
        val detail: String = ""
    )

    private suspend fun ensureFirestoreDatabaseExists(
        token: String,
        projectId: String,
        databaseId: String
    ): DatabaseEnsureResult {
        val targetDb = databaseId.ifBlank { "(default)" }
        val encodedDb = URLEncoder.encode(targetDb, "UTF-8")
        val checkUrl = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$encodedDb"
        val checkRes = executeHttp("GET", checkUrl, token, quotaProjectId = projectId)
        if (checkRes.isSuccess) {
            val deleteTime = runCatching { JSONObject(checkRes.body).optString("deleteTime") }.getOrDefault("")
            if (deleteTime.isBlank()) {
                return DatabaseEnsureResult(ready = true)
            }
        } else if (checkRes.code != 404 && !isServicePropagationError(checkRes.code, checkRes.body)) {
            val apiErr = extractGoogleApiError(checkRes.body)
            return DatabaseEnsureResult(
                ready = false,
                detail = "Tidak dapat memeriksa database '$targetDb' di proyek '$projectId' (HTTP ${checkRes.code}): $apiErr"
            )
        }

        // Auto-create Firestore Native database in Jakarta (asia-southeast2) with retry for newly deleted DB settle
        val createUrl = "https://firestore.googleapis.com/v1/projects/$projectId/databases?databaseId=$encodedDb"
        val body = JSONObject().apply {
            put("type", "FIRESTORE_NATIVE")
            put("locationId", DEFAULT_FIRESTORE_LOCATION)
        }.toString()
        var lastErrorMsg = ""
        var inCooldown = false
        for (attempt in 0 until 3) {
            val createRes = executeHttp("POST", createUrl, token, body, quotaProjectId = projectId)
            if (createRes.isSuccess) {
                val opName = runCatching { JSONObject(createRes.body).optString("name") }.getOrDefault("")
                val opOk = if (opName.isNotBlank()) {
                    pollGenericOperation(
                        opUrl = "https://firestore.googleapis.com/v1/${opName.trimStart('/')}",
                        token = token,
                        maxAttempts = 18,
                        quotaProjectId = projectId
                    )
                } else {
                    true
                }
                // Brief settle pause before binding Firestore security rules to the freshly created database
                delay(1_800L)
                val verify = executeHttp("GET", checkUrl, token, quotaProjectId = projectId, maxAttempts = 2)
                if (verify.isSuccess || opOk) {
                    return DatabaseEnsureResult(ready = true)
                }
            }
            if (createRes.code == 409) {
                // Either database already exists/finished creating, OR GCP holds the deleted DB ID in a 5-min cooldown
                val verify = executeHttp("GET", checkUrl, token, quotaProjectId = projectId, maxAttempts = 2)
                if (verify.isSuccess) {
                    val deleteTime = runCatching { JSONObject(verify.body).optString("deleteTime") }.getOrDefault("")
                    if (deleteTime.isBlank()) {
                        return DatabaseEnsureResult(ready = true)
                    }
                }
                val errDetail = extractGoogleApiError(createRes.body)
                if (errDetail.contains("deleted", ignoreCase = true) ||
                    errDetail.contains("recently", ignoreCase = true) ||
                    errDetail.contains("cooldown", ignoreCase = true) ||
                    errDetail.contains("in use", ignoreCase = true)
                ) {
                    inCooldown = true
                    lastErrorMsg = "Google Cloud masih memproses penghapusan database '$targetDb' (~2-5 menit sebelum nama yang sama dapat dipakai ulang): $errDetail"
                } else {
                    lastErrorMsg = "Database '$targetDb' sedang belum siap (HTTP 409): $errDetail"
                }
            } else if (!createRes.isSuccess) {
                val errDetail = extractGoogleApiError(createRes.body)
                lastErrorMsg = "Gagal membuat database '$targetDb' di proyek '$projectId' (HTTP ${createRes.code}): $errDetail"
                if (errDetail.contains("deleted", ignoreCase = true) || errDetail.contains("cooldown", ignoreCase = true)) {
                    inCooldown = true
                }
            }
            if (attempt < 2) {
                delay(2_500L)
            }
        }
        return DatabaseEnsureResult(
            ready = false,
            inDeletionCooldown = inCooldown,
            detail = lastErrorMsg.ifBlank { "Gagal membuat ulang database '$targetDb' di '$projectId'." }
        )
    }

    private suspend fun fetchAndroidAppConfigInto(
        token: String,
        projectId: String,
        androidAppId: String,
        packageName: String,
        current: TenantFirebaseBackendConfig
    ): Pair<TenantFirebaseBackendConfig, Boolean> {
        val configUrl = "https://firebase.googleapis.com/v1beta1/projects/$projectId/androidApps/$androidAppId/config"
        val cfgRes = executeHttp("GET", configUrl, token, quotaProjectId = projectId)
        if (!cfgRes.isSuccess) return current to false
        val base64Json = runCatching { JSONObject(cfgRes.body).optString("configFileContents") }.getOrDefault("")
        if (base64Json.isBlank()) return current to false
        val decodedJson = runCatching {
            String(Base64.decode(base64Json, Base64.DEFAULT), StandardCharsets.UTF_8)
        }.getOrDefault("")
        if (decodedJson.isBlank()) return current to false
        var updated = current
        var ok = false
        GoogleServicesJsonParser.parse(decodedJson, packageName).onSuccess { parsed ->
            val parsedCfg = parsed.config
            updated = updated.copy(
                enabled = true,
                projectId = parsedCfg.projectId.ifBlank { updated.projectId },
                apiKey = parsedCfg.apiKey.ifBlank { updated.apiKey },
                applicationId = parsedCfg.applicationId.ifBlank { updated.applicationId },
                webClientId = parsedCfg.webClientId.ifBlank { updated.webClientId },
                storageBucket = parsedCfg.storageBucket.ifBlank { updated.storageBucket },
                gcmSenderId = parsedCfg.gcmSenderId.ifBlank { updated.gcmSenderId }
            ).normalized()
            ok = true
        }
        return updated to ok
    }

    private suspend fun executeRule1AndroidAppShaAndGoogleSignIn(
        token: String,
        projectId: String,
        packageName: String,
        sha1: String,
        sha256: String,
        currentConfig: TenantFirebaseBackendConfig
    ): Pair<TenantFirebaseBackendConfig, ProvisionStepOutcome> {
        var updatedConfig = currentConfig
        val notes = mutableListOf<String>()

        // 1A. Find or create Android app for packageName in target Firebase project
        val listUrl = "https://firebase.googleapis.com/v1beta1/projects/$projectId/androidApps"
        val listRes = executeHttp("GET", listUrl, token, quotaProjectId = projectId)
        if (!listRes.isSuccess) {
            val apiMsg = extractGoogleApiError(listRes.body)
            val friendlyHint = when {
                isUserProjectDeniedError(listRes.code, listRes.body) ->
                    "Proyek baru '$projectId' sudah dibuat, tetapi propagasi izin Service Usage di Google Cloud masih berlangsung. Tunggu 15-30 detik lalu ketuk 'Ulangi Terapkan Otomatis'."
                listRes.code == 403 ->
                    "Proyek '$projectId' bukan milik akun Google yang sedang diotorisasi atau izin Owner/Editor belum diberikan."
                listRes.code == 404 ->
                    "Proyek Firebase '$projectId' belum ada di Firebase Console Anda."
                else ->
                    "Pastikan proyek '$projectId' aktif di Firebase Console."
            }
            return updatedConfig to ProvisionStepOutcome(
                ruleNumber = 1,
                title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
                status = ProvisionStepStatus.FAILED,
                detail = "$friendlyHint (HTTP ${listRes.code}: $apiMsg)"
            )
        }

        var androidAppId = findAndroidAppId(listRes.body, packageName)
        if (androidAppId.isBlank()) {
            val createBody = JSONObject().apply {
                put("packageName", packageName)
                put("displayName", "BukuKredit")
            }.toString()
            val createRes = executeHttp("POST", listUrl, token, createBody, quotaProjectId = projectId)
            if (!createRes.isSuccess) {
                val apiMsg = extractGoogleApiError(createRes.body)
                return updatedConfig to ProvisionStepOutcome(
                    ruleNumber = 1,
                    title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
                    status = ProvisionStepStatus.FAILED,
                    detail = "Gagal mendaftarkan aplikasi $packageName di $projectId (HTTP ${createRes.code}): $apiMsg"
                )
            }
            val opName = runCatching { JSONObject(createRes.body).optString("name") }.getOrDefault("")
            androidAppId = pollOperationForAppId(token, opName, projectId)
            if (androidAppId.isBlank()) {
                val retryList = executeHttp("GET", listUrl, token, quotaProjectId = projectId)
                androidAppId = findAndroidAppId(retryList.body, packageName)
            }
            if (androidAppId.isBlank()) {
                return updatedConfig to ProvisionStepOutcome(
                    ruleNumber = 1,
                    title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
                    status = ProvisionStepStatus.FAILED,
                    detail = "Aplikasi Android baru dibuat namun ID aplikasi belum selesai diproses. Coba ketuk ulang dalam beberapa detik."
                )
            }
            notes += "Aplikasi $packageName didaftarkan"
        } else {
            notes += "Aplikasi $packageName ditemukan"
        }

        // 1B. Upload runtime SHA-1 & SHA-256 certificates
        val shaUrl = "https://firebase.googleapis.com/v1beta1/projects/$projectId/androidApps/$androidAppId/sha"
        var shaOkCount = 0
        val shaWarnings = mutableListOf<String>()
        listOf("SHA_1" to sha1, "SHA_256" to sha256).forEach { (certType, rawHex) ->
            val cleanHex = rawHex.replace(":", "").trim().lowercase()
            if (cleanHex.length >= 40 && !rawHex.contains("Tidak tersedia", ignoreCase = true)) {
                val body = JSONObject().apply {
                    put("shaHash", cleanHex)
                    put("certType", certType)
                }.toString()
                val res = executeHttp("POST", shaUrl, token, body, quotaProjectId = projectId)
                if (res.isSuccess || res.code == 409 || res.body.contains("ALREADY_EXISTS", ignoreCase = true)) {
                    shaOkCount++
                } else {
                    shaWarnings += "$certType (${res.code}: ${extractGoogleApiError(res.body)})"
                }
            }
        }
        if (shaOkCount > 0) {
            notes += "SHA-1 & SHA-256 APK terpasang"
        }

        // 1C. Initialize Firebase Auth / Identity Platform on fresh projects before configuring Google Sign-In
        val initAuthUrl = "https://identitytoolkit.googleapis.com/v2/projects/$projectId/identityPlatform:initializeAuth"
        val initAuthRes = executeHttp("POST", initAuthUrl, token, "{}", quotaProjectId = projectId)
        if (initAuthRes.isSuccess) {
            // Brief settle pause so Identity Platform creates default config & OAuth client
            delay(1_200L)
        }

        // 1D. Auto-fetch live google-services.json config directly from Firebase Management API
        val (fetchedConfig, configFetchedOk) = fetchAndroidAppConfigInto(
            token = token,
            projectId = projectId,
            androidAppId = androidAppId,
            packageName = packageName,
            current = updatedConfig
        )
        updatedConfig = fetchedConfig
        if (configFetchedOk) {
            notes += "Config google-services.json ditarik otomatis"
        }

        // 1E. Enable Google Sign-In Identity Provider via Identity Toolkit Admin API v2
        var authWarning: String? = null
        val idpGetUrl =
            "https://identitytoolkit.googleapis.com/admin/v2/projects/$projectId/defaultSupportedIdpConfigs/google.com"
        val idpPatchUrl = "$idpGetUrl?updateMask=enabled"
        val idpCreateUrl =
            "https://identitytoolkit.googleapis.com/admin/v2/projects/$projectId/defaultSupportedIdpConfigs?idpId=google.com"

        val existingIdpRes = executeHttp("GET", idpGetUrl, token, quotaProjectId = projectId)
        val alreadyEnabled = existingIdpRes.isSuccess &&
            runCatching { JSONObject(existingIdpRes.body).optBoolean("enabled", false) }.getOrDefault(false)

        if (alreadyEnabled) {
            notes += "Provider Google Sign-In sudah aktif"
        } else if (existingIdpRes.isSuccess) {
            val patchPayload = JSONObject().apply { put("enabled", true) }.toString()
            val patchRes = executeHttp("PATCH", idpPatchUrl, token, patchPayload, quotaProjectId = projectId)
            if (patchRes.isSuccess) {
                notes += "Provider Google Sign-In diaktifkan"
            } else {
                authWarning =
                    "Aktifkan Google Sign-In 1x di Firebase Console -> Authentication -> Sign-in method -> Google (${extractGoogleApiError(patchRes.body)})."
            }
        } else if (existingIdpRes.code == 404) {
            val createPayload = JSONObject().apply {
                put("enabled", true)
                if (updatedConfig.webClientId.isNotBlank()) {
                    put("clientId", updatedConfig.webClientId)
                }
            }.toString()
            val createIdpRes = executeHttp("POST", idpCreateUrl, token, createPayload, quotaProjectId = projectId)
            if (createIdpRes.isSuccess) {
                notes += "Provider Google Sign-In dibuat & aktif"
                // Re-fetch google-services.json if webClientId was empty so client gets fresh OAuth client_type 3
                if (updatedConfig.webClientId.isBlank()) {
                    delay(1_000L)
                    val (refreshedCfg, _) = fetchAndroidAppConfigInto(
                        token = token,
                        projectId = projectId,
                        androidAppId = androidAppId,
                        packageName = packageName,
                        current = updatedConfig
                    )
                    updatedConfig = refreshedCfg
                }
            } else {
                val errDetail = extractGoogleApiError(createIdpRes.body)
                authWarning = if (errDetail.contains("client_secret", ignoreCase = true) ||
                    errDetail.contains("clientSecret", ignoreCase = true) ||
                    errDetail.contains("client_id", ignoreCase = true)
                ) {
                    "Proyek baru ini perlu 1x klik aktifkan Google di Firebase Console -> Authentication -> Sign-in method -> Google (agar Google menerbitkan Web Client Secret otomatis)."
                } else {
                    "Aktifkan Google Sign-In 1x di Firebase Console -> Authentication -> Sign-in method -> Google ($errDetail)."
                }
            }
        } else {
            // Fallback PATCH attempt in case GET failed with non-404
            val fallbackPayload = JSONObject().apply {
                put("enabled", true)
                if (updatedConfig.webClientId.isNotBlank()) {
                    put("clientId", updatedConfig.webClientId)
                }
            }.toString()
            val patchRes = executeHttp("PATCH", idpPatchUrl, token, fallbackPayload, quotaProjectId = projectId)
            if (patchRes.isSuccess) {
                notes += "Provider Google Sign-In diaktifkan"
            } else {
                authWarning =
                    "Pastikan Authentication -> Google aktif di Firebase Console (${extractGoogleApiError(patchRes.body)})."
            }
        }

        val allWarnings = buildList {
            if (shaWarnings.isNotEmpty()) add("Sertifikat: ${shaWarnings.joinToString("; ")}")
            if (!authWarning.isNullOrBlank()) add(authWarning)
        }

        val status = if (allWarnings.isEmpty()) ProvisionStepStatus.SUCCESS else ProvisionStepStatus.WARNING
        val detail = buildString {
            append(notes.joinToString(" • "))
            if (allWarnings.isNotEmpty()) {
                append("\nCatatan: ")
                append(allWarnings.joinToString(" "))
            }
        }

        return updatedConfig to ProvisionStepOutcome(
            ruleNumber = 1,
            title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
            status = status,
            detail = detail
        )
    }

    private suspend fun executeRule2DeployFirestoreRules(
        token: String,
        projectId: String,
        databaseId: String,
        rulesContent: String
    ): ProvisionStepOutcome {
        if (rulesContent.isBlank()) {
            return ProvisionStepOutcome(
                ruleNumber = 2,
                title = "Aturan Keamanan Database (firestore.rules)",
                status = ProvisionStepStatus.FAILED,
                detail = "Berkas bawaan tenant_firestore.rules tidak ditemukan di dalam APK."
            )
        }

        // 2A. Upload ruleset (with propagation-aware retries on fresh projects)
        val rulesetsUrl = "https://firebaserules.googleapis.com/v1/projects/$projectId/rulesets"
        val rulesetPayload = JSONObject().apply {
            put(
                "source",
                JSONObject().apply {
                    put(
                        "files",
                        JSONArray().apply {
                            put(
                                JSONObject().apply {
                                    put("name", "firestore.rules")
                                    put("content", rulesContent)
                                }
                            )
                        }
                    )
                }
            )
        }.toString()

        val createRulesetRes = executeHttp(
            method = "POST",
            urlString = rulesetsUrl,
            bearerToken = token,
            jsonBody = rulesetPayload,
            quotaProjectId = projectId
        )
        if (!createRulesetRes.isSuccess) {
            return ProvisionStepOutcome(
                ruleNumber = 2,
                title = "Aturan Keamanan Database (firestore.rules)",
                status = ProvisionStepStatus.FAILED,
                detail = "Gagal mengunggah firestore.rules ke $projectId (HTTP ${createRulesetRes.code}): ${extractGoogleApiError(createRulesetRes.body)}"
            )
        }

        val rulesetName = runCatching { JSONObject(createRulesetRes.body).optString("name") }.getOrDefault("")
        if (rulesetName.isBlank()) {
            return ProvisionStepOutcome(
                ruleNumber = 2,
                title = "Aturan Keamanan Database (firestore.rules)",
                status = ProvisionStepStatus.FAILED,
                detail = "Ruleset berhasil dibuat namun nama ruleset tidak dikembalikan oleh Google API."
            )
        }

        // 2B. Release ruleset to target Firestore database
        val releaseId = if (databaseId.isBlank() || databaseId == "(default)") {
            "cloud.firestore"
        } else {
            "cloud.firestore/$databaseId"
        }
        val releaseResourceName = "projects/$projectId/releases/$releaseId"
        val encodedReleaseId = URLEncoder.encode(releaseId, "UTF-8").replace("%2F", "/")
        val patchReleaseUrl = "https://firebaserules.googleapis.com/v1/projects/$projectId/releases/$encodedReleaseId"
        val patchBody = JSONObject().apply {
            put(
                "release",
                JSONObject().apply {
                    put("name", releaseResourceName)
                    put("rulesetName", rulesetName)
                }
            )
            put("updateMask", "rulesetName")
        }.toString()

        var lastPatchRes = HttpResult(-1, "")
        for (attempt in 0 until 3) {
            lastPatchRes = executeHttp("PATCH", patchReleaseUrl, token, patchBody, quotaProjectId = projectId)
            if (lastPatchRes.isSuccess) {
                return ProvisionStepOutcome(
                    ruleNumber = 2,
                    title = "Aturan Keamanan Database (firestore.rules)",
                    status = ProvisionStepStatus.SUCCESS,
                    detail = "Aturan keamanan firestore.rules berhasil dipasang & aktif langsung pada database $databaseId ($projectId)."
                )
            }
            if (lastPatchRes.code == 404) {
                val createReleaseUrl = "https://firebaserules.googleapis.com/v1/projects/$projectId/releases"
                val createBody = JSONObject().apply {
                    put("name", releaseResourceName)
                    put("rulesetName", rulesetName)
                }.toString()
                val createReleaseRes = executeHttp("POST", createReleaseUrl, token, createBody, quotaProjectId = projectId)
                if (createReleaseRes.isSuccess) {
                    return ProvisionStepOutcome(
                        ruleNumber = 2,
                        title = "Aturan Keamanan Database (firestore.rules)",
                        status = ProvisionStepStatus.SUCCESS,
                        detail = "Rilis firestore.rules baru berhasil dibuat & aktif pada database $databaseId ($projectId)."
                    )
                }
                if (createReleaseRes.code == 409) {
                    // Release appeared concurrently -> loop back to PATCH
                    delay(1_200L)
                    continue
                }
                if (attempt < 2 && (createReleaseRes.code == 404 || createReleaseRes.code >= 500 || createReleaseRes.code == -1)) {
                    delay(2_200L)
                    continue
                }
                return ProvisionStepOutcome(
                    ruleNumber = 2,
                    title = "Aturan Keamanan Database (firestore.rules)",
                    status = ProvisionStepStatus.FAILED,
                    detail = "Gagal mengaktifkan rilis firestore.rules (HTTP ${createReleaseRes.code}): ${extractGoogleApiError(createReleaseRes.body)}. Pastikan Firestore Database sudah aktif di $projectId."
                )
            }
            if (attempt < 2 && (lastPatchRes.code >= 500 || lastPatchRes.code == -1)) {
                delay(2_200L)
                continue
            }
            break
        }

        return ProvisionStepOutcome(
            ruleNumber = 2,
            title = "Aturan Keamanan Database (firestore.rules)",
            status = ProvisionStepStatus.FAILED,
            detail = "Gagal merilis firestore.rules (HTTP ${lastPatchRes.code}): ${extractGoogleApiError(lastPatchRes.body)}"
        )
    }

    private suspend fun pollGenericOperation(
        opUrl: String,
        token: String,
        maxAttempts: Int = 8,
        quotaProjectId: String? = null
    ): Boolean {
        repeat(maxAttempts) {
            delay(1_200L)
            val res = executeHttp("GET", opUrl, token, quotaProjectId = quotaProjectId, maxAttempts = 2)
            if (res.isSuccess) {
                val json = runCatching { JSONObject(res.body) }.getOrNull() ?: return@repeat
                if (json.optBoolean("done", false)) {
                    return json.optJSONObject("error") == null
                }
            }
        }
        return false
    }

    /**
     * Polls a Google Cloud / Firebase Long-Running Operation and returns `null` when it completes
     * cleanly (or times out without an explicit error), or returns the extracted error message if
     * the operation finished with an `"error"` object (e.g. quota exceeded, ID already in use).
     */
    private suspend fun pollGenericOperationError(
        opUrl: String,
        token: String,
        maxAttempts: Int = 15,
        quotaProjectId: String? = null
    ): String? {
        repeat(maxAttempts) {
            delay(1_200L)
            val res = executeHttp("GET", opUrl, token, quotaProjectId = quotaProjectId, maxAttempts = 2)
            if (res.isSuccess) {
                val json = runCatching { JSONObject(res.body) }.getOrNull() ?: return@repeat
                if (json.optBoolean("done", false)) {
                    val errObj = json.optJSONObject("error") ?: return null
                    val msg = errObj.optString("message").trim()
                    return msg.ifBlank { extractGoogleApiError(res.body) }
                }
            }
        }
        return null
    }

    private suspend fun pollOperationForAppId(
        token: String,
        opName: String,
        projectId: String
    ): String {
        if (opName.isBlank()) return ""
        val cleanPath = opName.trimStart('/')
        val opUrl = "https://firebase.googleapis.com/v1beta1/$cleanPath"
        repeat(8) {
            delay(1_200L)
            val res = executeHttp("GET", opUrl, token, quotaProjectId = projectId, maxAttempts = 2)
            if (res.isSuccess) {
                val json = runCatching { JSONObject(res.body) }.getOrNull() ?: return@repeat
                if (json.optBoolean("done", false)) {
                    val response = json.optJSONObject("response")
                    val appId = response?.optString("appId").orEmpty()
                    if (appId.isNotBlank()) return appId
                    return ""
                }
            }
        }
        return ""
    }

    private fun findAndroidAppId(listJsonBody: String, targetPackageName: String): String {
        val root = runCatching { JSONObject(listJsonBody) }.getOrNull() ?: return ""
        val apps = root.optJSONArray("apps") ?: return ""
        for (i in 0 until apps.length()) {
            val app = apps.optJSONObject(i) ?: continue
            if (app.optString("packageName").equals(targetPackageName, ignoreCase = true)) {
                return app.optString("appId")
            }
        }
        return ""
    }

    internal fun isServicePropagationError(code: Int, body: String): Boolean {
        if (code != 403) return false
        return body.contains("SERVICE_DISABLED", ignoreCase = true) ||
            body.contains("has not been used in project", ignoreCase = true) ||
            body.contains("is not enabled", ignoreCase = true)
    }

    internal fun isUserProjectDeniedError(code: Int, body: String): Boolean {
        if (code != 403) return false
        return body.contains("USER_PROJECT_DENIED", ignoreCase = true) ||
            body.contains("serviceusage.services.use", ignoreCase = true) ||
            body.contains("serviceUsageConsumer", ignoreCase = true)
    }

    private suspend fun executeHttp(
        method: String,
        urlString: String,
        bearerToken: String,
        jsonBody: String? = null,
        quotaProjectId: String? = null,
        maxAttempts: Int = 5,
        fallbackQuotaProjectId: String? = quotaProjectId
    ): HttpResult {
        val backoffDelaysMs = longArrayOf(1_200L, 2_500L, 4_000L, 5_000L)
        var lastResult = HttpResult(code = -1, body = "Gagal terhubung ke Google API")
        var currentQuotaProject: String? = quotaProjectId
        val altQuotaProject: String? = fallbackQuotaProjectId?.takeIf { it.isNotBlank() }

        for (attempt in 0 until maxAttempts) {
            val reqBuilder = Request.Builder()
                .url(urlString)
                .header("Authorization", "Bearer $bearerToken")
                .header("Accept", "application/json")
            if (!currentQuotaProject.isNullOrBlank()) {
                reqBuilder.header("X-Goog-User-Project", currentQuotaProject)
            }
            val bodyObj = jsonBody?.toRequestBody(JSON_MEDIA_TYPE)
            when (method.uppercase()) {
                "GET" -> reqBuilder.get()
                "POST" -> reqBuilder.post(bodyObj ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
                "PATCH" -> reqBuilder.patch(bodyObj ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
                "PUT" -> reqBuilder.put(bodyObj ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
                "DELETE" -> if (bodyObj != null) reqBuilder.delete(bodyObj) else reqBuilder.delete()
                else -> reqBuilder.method(method.uppercase(), bodyObj)
            }

            val result = try {
                apiHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    HttpResult(
                        code = resp.code,
                        body = resp.body?.string().orEmpty()
                    )
                }
            } catch (e: UnknownHostException) {
                // Evict stale DNS cache for this host so next retry queries DoH fresh
                val host = runCatching { java.net.URI(urlString).host?.lowercase() }.getOrNull()
                if (!host.isNullOrBlank()) dohCache.remove(host)
                HttpResult(code = -1, body = e.localizedMessage ?: "Gagal menyelesaikan DNS host Google API")
            } catch (e: IOException) {
                HttpResult(code = -1, body = e.localizedMessage ?: "Gangguan koneksi jaringan ke Google API")
            } catch (e: Exception) {
                HttpResult(code = -1, body = e.localizedMessage ?: "Gagal terhubung ke Google API")
            }

            lastResult = result
            val isUserProjDenied = isUserProjectDeniedError(result.code, result.body)
            val isSvcDisabled = isServicePropagationError(result.code, result.body)

            if (attempt < maxAttempts - 1) {
                // Freshly created GCP projects frequently reject X-Goog-User-Project:<newProject> with
                // 403 USER_PROJECT_DENIED while Owner IAM / Service Usage propagates. Dropping the header
                // bills to the OAuth client's own project (which already has IAM & APIs active) and succeeds immediately.
                if (isUserProjDenied && !currentQuotaProject.isNullOrBlank()) {
                    currentQuotaProject = null
                    delay(350L)
                    continue
                }
                // Conversely, if omitting X-Goog-User-Project hits SERVICE_DISABLED on the OAuth client project,
                // switch over to the target project's quota header and retry.
                if (isSvcDisabled && currentQuotaProject.isNullOrBlank() && !altQuotaProject.isNullOrBlank()) {
                    currentQuotaProject = altQuotaProject
                    delay(900L)
                    continue
                }
                val shouldRetry = result.code == -1 ||
                    result.code == 429 ||
                    result.code in 500..599 ||
                    isSvcDisabled ||
                    isUserProjDenied
                if (shouldRetry) {
                    delay(backoffDelaysMs[attempt.coerceAtMost(backoffDelaysMs.lastIndex)])
                    continue
                }
            }
            return result
        }

        return lastResult
    }

    internal fun extractGoogleApiError(rawBody: String): String {
        val parsed = runCatching {
            val root = JSONObject(rawBody)
            val err = root.optJSONObject("error") ?: return@runCatching null
            val baseMsg = err.optString("message").trim()
            val details = err.optJSONArray("details")
            val detailPieces = mutableListOf<String>()
            if (details != null) {
                for (i in 0 until details.length()) {
                    val d = details.optJSONObject(i) ?: continue
                    val issues = d.optJSONArray("issues")
                    if (issues != null && issues.length() > 0) {
                        val firstIssue = issues.optJSONObject(0)?.optString("description").orEmpty().trim()
                        if (firstIssue.isNotBlank()) detailPieces += firstIssue
                    }
                    val violations = d.optJSONArray("fieldViolations")
                    if (violations != null && violations.length() > 0) {
                        val firstDesc = violations.optJSONObject(0)?.optString("description").orEmpty().trim()
                        if (firstDesc.isNotBlank()) detailPieces += firstDesc
                    }
                    val detailMsg = d.optString("detail").trim().ifBlank { d.optString("reason").trim() }
                    if (detailMsg.isNotBlank() && detailPieces.isEmpty()) detailPieces += detailMsg
                }
            }
            when {
                baseMsg.isNotBlank() && detailPieces.isNotEmpty() -> "$baseMsg (${detailPieces.first()})"
                baseMsg.isNotBlank() -> baseMsg
                detailPieces.isNotEmpty() -> detailPieces.first()
                else -> null
            }
        }.getOrNull()
        return parsed ?: rawBody.take(200).ifBlank { "Kesalahan tidak diketahui" }
    }
}
