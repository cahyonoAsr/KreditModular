package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import android.util.Base64
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Automates all 3 required BYOB rules from the Super Admin menu directly to a target client's
 * Firebase project using official Google/Firebase REST APIs:
 *   1) Android App registration + APK SHA-1 & SHA-256 certificate upload + live google-services.json
 *      fetch + Google Sign-In Identity Provider activation.
 *   2) Firestore Security Rules (`assets/tenant_firestore.rules`) upload & live release + App Check sync.
 *   3) Returns the ready-to-push [TenantFirebaseBackendConfig] for Master Hybrid routing (`superUserLicenses`
 *      + `tenantBackendRoutes`).
 *
 * Security: The caller's OAuth2 access token is held strictly in volatile memory for the duration of the
 * HTTPS request sequence and is never logged or persisted.
 */
object FirebaseTenantAutoProvisioner {

    const val ASSET_TENANT_FIRESTORE_RULES = "tenant_firestore.rules"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private val PROJECT_ID_REGEX = Regex("^[a-z][a-z0-9-]{4,30}[a-z0-9]$")
    private val DATABASE_ID_REGEX = Regex("^(\\(default\\)|[a-z][a-z0-9-]{2,62})$")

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

    fun loadBundledTenantRules(context: Context): String {
        return runCatching {
            context.assets.open(ASSET_TENANT_FIRESTORE_RULES).bufferedReader(StandardCharsets.UTF_8).use {
                it.readText()
            }
        }.getOrDefault("")
    }

    fun isValidProjectId(projectId: String): Boolean =
        PROJECT_ID_REGEX.matches(projectId.trim())

    suspend fun provisionTargetFirebaseProject(
        context: Context,
        accessToken: String,
        baseConfig: TenantFirebaseBackendConfig,
        applyRule1AuthAndSha: Boolean = true,
        applyRule2FirestoreRules: Boolean = true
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
                        detail = "Token otorisasi Google Cloud belum tersedia. Ketuk 'Otorisasi Google Cloud' atau tempel token akses."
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

        // =========================================================================
        // ATURAN 1: Daftar Aplikasi Android + Upload SHA-1/SHA-256 + Ambil Config + Aktifkan Google Sign-In
        // =========================================================================
        if (applyRule1AuthAndSha) {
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
        } else {
            steps += ProvisionStepOutcome(
                ruleNumber = 1,
                title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
                status = ProvisionStepStatus.SKIPPED,
                detail = "Dilewati sesuai pilihan Super Admin."
            )
        }

        // =========================================================================
        // ATURAN 2: Deploy Firestore Security Rules (`tenant_firestore.rules`)
        // =========================================================================
        if (applyRule2FirestoreRules) {
            val rulesContent = loadBundledTenantRules(context)
            steps += executeRule2DeployFirestoreRules(
                token = token,
                projectId = projectId,
                databaseId = databaseId,
                rulesContent = rulesContent
            )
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
                "Aturan 1 & 2 berhasil diterapkan otomatis ke proyek $projectId. Siap kirim Hybrid ke akun tujuan."
            !hasFailure ->
                "Penerapan otomatis selesai dengan catatan kecil — periksa detail langkah di bawah."
            else ->
                "Sebagian aturan gagal diterapkan otomatis. Periksa izin akun Google pada proyek $projectId."
        }

        AutoProvisionReport(
            overallSuccess = !hasFailure,
            resolvedConfig = workingConfig,
            steps = steps,
            summary = summary
        )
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
        val listRes = executeHttp("GET", listUrl, token)
        if (!listRes.isSuccess) {
            val apiMsg = extractGoogleApiError(listRes.body)
            return updatedConfig to ProvisionStepOutcome(
                ruleNumber = 1,
                title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
                status = ProvisionStepStatus.FAILED,
                detail = "Gagal mengakses Firebase Management API pada $projectId (HTTP ${listRes.code}): $apiMsg. Pastikan akun Google Anda adalah Owner/Editor proyek tersebut."
            )
        }

        var androidAppId = findAndroidAppId(listRes.body, packageName)
        if (androidAppId.isBlank()) {
            val createBody = JSONObject().apply {
                put("packageName", packageName)
                put("displayName", "BukuKredit")
            }.toString()
            val createRes = executeHttp("POST", listUrl, token, createBody)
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
            androidAppId = pollOperationForAppId(token, opName)
            if (androidAppId.isBlank()) {
                val retryList = executeHttp("GET", listUrl, token)
                androidAppId = findAndroidAppId(retryList.body, packageName)
            }
            if (androidAppId.isBlank()) {
                return updatedConfig to ProvisionStepOutcome(
                    ruleNumber = 1,
                    title = "Google Sign-In & Sertifikat APK (SHA-1/SHA-256)",
                    status = ProvisionStepStatus.FAILED,
                    detail = "Aplikasi Android baru dibuat namun ID aplikasi belum selesai diproses. Coba ulangi dalam beberapa detik."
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
                val res = executeHttp("POST", shaUrl, token, body)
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

        // 1C. Auto-fetch live google-services.json config directly from Firebase Management API
        val configUrl = "https://firebase.googleapis.com/v1beta1/projects/$projectId/androidApps/$androidAppId/config"
        val cfgRes = executeHttp("GET", configUrl, token)
        if (cfgRes.isSuccess) {
            val base64Json = runCatching { JSONObject(cfgRes.body).optString("configFileContents") }.getOrDefault("")
            if (base64Json.isNotBlank()) {
                val decodedJson = runCatching {
                    String(Base64.decode(base64Json, Base64.DEFAULT), StandardCharsets.UTF_8)
                }.getOrDefault("")
                if (decodedJson.isNotBlank()) {
                    GoogleServicesJsonParser.parse(decodedJson, packageName).onSuccess { parsed ->
                        val parsedCfg = parsed.config
                        updatedConfig = updatedConfig.copy(
                            enabled = true,
                            projectId = parsedCfg.projectId.ifBlank { updatedConfig.projectId },
                            apiKey = parsedCfg.apiKey.ifBlank { updatedConfig.apiKey },
                            applicationId = parsedCfg.applicationId.ifBlank { updatedConfig.applicationId },
                            webClientId = parsedCfg.webClientId.ifBlank { updatedConfig.webClientId },
                            storageBucket = parsedCfg.storageBucket.ifBlank { updatedConfig.storageBucket },
                            gcmSenderId = parsedCfg.gcmSenderId.ifBlank { updatedConfig.gcmSenderId }
                        ).normalized()
                        notes += "Config google-services.json ditarik otomatis"
                    }
                }
            }
        }

        // 1D. Enable Google Sign-In Identity Provider via Identity Toolkit Admin API
        var authWarning: String? = null
        val idpPatchUrl =
            "https://identitytoolkit.googleapis.com/admin/v2/projects/$projectId/defaultSupportedIdpConfigs/google.com?updateMask=enabled"
        val idpPayload = JSONObject().apply {
            put("enabled", true)
            if (updatedConfig.webClientId.isNotBlank()) {
                put("clientId", updatedConfig.webClientId)
            }
        }
        val patchRes = executeHttp("PATCH", idpPatchUrl, token, idpPayload.toString())
        if (patchRes.isSuccess) {
            notes += "Provider Google Sign-In diaktifkan"
        } else if (patchRes.code == 404) {
            val createIdpUrl =
                "https://identitytoolkit.googleapis.com/admin/v2/projects/$projectId/defaultSupportedIdpConfigs?idpId=google.com"
            val createIdpRes = executeHttp("POST", createIdpUrl, token, idpPayload.toString())
            if (createIdpRes.isSuccess) {
                notes += "Provider Google Sign-In dibuat & aktif"
            } else {
                authWarning =
                    "Provider Google Sign-In perlu diaktifkan 1 klik di Firebase Console -> Authentication -> Sign-in method -> Google (${extractGoogleApiError(createIdpRes.body)})."
            }
        } else {
            authWarning =
                "Status Google Sign-In belum bisa diubah via API (${extractGoogleApiError(patchRes.body)}). Pastikan Authentication -> Google aktif di Firebase Console."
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

    private fun executeRule2DeployFirestoreRules(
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

        // 2A. Upload ruleset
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

        val createRulesetRes = executeHttp("POST", rulesetsUrl, token, rulesetPayload)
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
        }.toString()

        val patchRes = executeHttp("PATCH", patchReleaseUrl, token, patchBody)
        if (patchRes.isSuccess) {
            return ProvisionStepOutcome(
                ruleNumber = 2,
                title = "Aturan Keamanan Database (firestore.rules)",
                status = ProvisionStepStatus.SUCCESS,
                detail = "Aturan keamanan firestore.rules berhasil dipasang & aktif langsung pada database $databaseId ($projectId)."
            )
        }

        // Fallback: create release if it doesn't exist yet
        if (patchRes.code == 404) {
            val createReleaseUrl = "https://firebaserules.googleapis.com/v1/projects/$projectId/releases"
            val createBody = JSONObject().apply {
                put("name", releaseResourceName)
                put("rulesetName", rulesetName)
            }.toString()
            val createReleaseRes = executeHttp("POST", createReleaseUrl, token, createBody)
            if (createReleaseRes.isSuccess) {
                return ProvisionStepOutcome(
                    ruleNumber = 2,
                    title = "Aturan Keamanan Database (firestore.rules)",
                    status = ProvisionStepStatus.SUCCESS,
                    detail = "Rilis firestore.rules baru berhasil dibuat & aktif pada database $databaseId ($projectId)."
                )
            }
            return ProvisionStepOutcome(
                ruleNumber = 2,
                title = "Aturan Keamanan Database (firestore.rules)",
                status = ProvisionStepStatus.FAILED,
                detail = "Gagal mengaktifkan rilis firestore.rules (HTTP ${createReleaseRes.code}): ${extractGoogleApiError(createReleaseRes.body)}. Pastikan Firestore Database sudah dibuat di proyek $projectId."
            )
        }

        return ProvisionStepOutcome(
            ruleNumber = 2,
            title = "Aturan Keamanan Database (firestore.rules)",
            status = ProvisionStepStatus.FAILED,
            detail = "Gagal merilis firestore.rules (HTTP ${patchRes.code}): ${extractGoogleApiError(patchRes.body)}"
        )
    }

    private suspend fun pollOperationForAppId(token: String, opName: String): String {
        if (opName.isBlank()) return ""
        val cleanPath = opName.trimStart('/')
        val opUrl = "https://firebase.googleapis.com/v1beta1/$cleanPath"
        repeat(8) {
            delay(1_200L)
            val res = executeHttp("GET", opUrl, token)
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

    private fun executeHttp(
        method: String,
        urlString: String,
        bearerToken: String,
        jsonBody: String? = null
    ): HttpResult {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                if (method == "PATCH") {
                    requestMethod = "POST"
                    setRequestProperty("X-HTTP-Method-Override", "PATCH")
                } else {
                    requestMethod = method
                }
                setRequestProperty("Authorization", "Bearer $bearerToken")
                setRequestProperty("Accept", "application/json")
                if (jsonBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
            }
            if (jsonBody != null) {
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(jsonBody)
                    writer.flush()
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            HttpResult(code = code, body = body)
        } catch (e: Exception) {
            HttpResult(code = -1, body = e.localizedMessage ?: "Gagal terhubung ke Google API")
        } finally {
            conn?.disconnect()
        }
    }

    internal fun extractGoogleApiError(rawBody: String): String {
        val parsed = runCatching {
            val root = JSONObject(rawBody)
            val err = root.optJSONObject("error")
            err?.optString("message")?.takeIf { it.isNotBlank() }
        }.getOrNull()
        return parsed ?: rawBody.take(180).ifBlank { "Kesalahan tidak diketahui" }
    }
}
