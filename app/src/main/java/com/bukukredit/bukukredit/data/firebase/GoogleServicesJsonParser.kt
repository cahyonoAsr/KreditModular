package com.bukukredit.bukukredit.data.firebase

import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import org.json.JSONArray
import org.json.JSONObject

data class ParsedGoogleServicesResult(
    val config: TenantFirebaseBackendConfig,
    val detectedPackageName: String,
    val packageNameMatches: Boolean,
    val warnings: List<String> = emptyList()
)

/**
 * Pure Kotlin parser for standard Firebase Android `google-services.json` files.
 * Extracts project_id, api_key, mobilesdk_app_id, web_client_id (OAuth client_type == 3),
 * storage_bucket, and project_number (gcmSenderId) with zero external dependencies.
 */
object GoogleServicesJsonParser {
    const val EXPECTED_PACKAGE_NAME = "com.bukukredit.bukukredit"

    fun parse(
        rawJson: String,
        expectedPackageName: String = EXPECTED_PACKAGE_NAME,
        existingLabel: String = "",
        existingDatabaseId: String = TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
        existingOwnerEmail: String = ""
    ): Result<ParsedGoogleServicesResult> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Isi google-services.json masih kosong."))
        }
        return runCatching {
            val root = JSONObject(trimmed)
            val projectInfo = root.optJSONObject("project_info")
                ?: throw IllegalArgumentException("Objek 'project_info' tidak ditemukan. Pastikan ini file google-services.json dari Firebase Console.")

            val projectId = projectInfo.optString("project_id", "").trim()
            val projectNumber = projectInfo.optString("project_number", "").trim()
            val storageBucket = projectInfo.optString("storage_bucket", "").trim()

            if (projectId.isBlank()) {
                throw IllegalArgumentException("Field 'project_info.project_id' kosong atau tidak ditemukan.")
            }

            val clients = root.optJSONArray("client")
                ?: throw IllegalArgumentException("Array 'client' tidak ditemukan di google-services.json.")
            if (clients.length() == 0) {
                throw IllegalArgumentException("Daftar aplikasi Android ('client') di google-services.json kosong.")
            }

            val matchedClient = findBestClient(clients, expectedPackageName)
                ?: throw IllegalArgumentException("Tidak ditemukan konfigurasi Android client yang valid di google-services.json.")

            val clientInfo = matchedClient.optJSONObject("client_info")
            val androidInfo = clientInfo?.optJSONObject("android_client_info")
            val detectedPackage = androidInfo?.optString("package_name", "").orEmpty().trim()
            val appId = clientInfo?.optString("mobilesdk_app_id", "").orEmpty().trim()
            if (appId.isBlank()) {
                throw IllegalArgumentException("Field 'mobilesdk_app_id' tidak ditemukan pada client Android.")
            }

            val apiKeys = matchedClient.optJSONArray("api_key")
            val apiKey = (0 until (apiKeys?.length() ?: 0))
                .asSequence()
                .mapNotNull { idx -> apiKeys?.optJSONObject(idx)?.optString("current_key", "")?.trim() }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
            if (apiKey.isBlank()) {
                throw IllegalArgumentException("Field 'api_key[0].current_key' tidak ditemukan di google-services.json.")
            }

            val webClientId = extractWebClientId(matchedClient)
            val warnings = mutableListOf<String>()
            val packageMatches = detectedPackage.equals(expectedPackageName, ignoreCase = false)
            if (detectedPackage.isNotBlank() && !packageMatches) {
                warnings += "Package name di file ini '$detectedPackage' (seharusnya '$expectedPackageName'). Pastikan aplikasi Android di Firebase klien didaftarkan dengan package '$expectedPackageName'."
            }
            if (webClientId.isBlank()) {
                warnings += "Web Client ID (oauth_client tipe 3) belum ada di file ini. Aktifkan Google Sign-In di Firebase Console klien lalu unduh ulang google-services.json agar login Google otomatis 100% mulus."
            }

            val config = TenantFirebaseBackendConfig(
                enabled = true,
                label = existingLabel.trim().ifBlank { projectId },
                projectId = projectId,
                apiKey = apiKey,
                applicationId = appId,
                databaseId = existingDatabaseId.trim().ifBlank { TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID },
                webClientId = webClientId,
                storageBucket = storageBucket,
                gcmSenderId = projectNumber,
                ownerEmail = existingOwnerEmail.trim().lowercase()
            ).normalized()

            config.validateForSave().getOrThrow()

            ParsedGoogleServicesResult(
                config = config,
                detectedPackageName = detectedPackage,
                packageNameMatches = packageMatches,
                warnings = warnings
            )
        }
    }

    private fun findBestClient(clients: JSONArray, expectedPackageName: String): JSONObject? {
        var firstValid: JSONObject? = null
        for (i in 0 until clients.length()) {
            val client = clients.optJSONObject(i) ?: continue
            if (firstValid == null) firstValid = client
            val pkg = client.optJSONObject("client_info")
                ?.optJSONObject("android_client_info")
                ?.optString("package_name", "")
                .orEmpty()
                .trim()
            if (pkg.equals(expectedPackageName, ignoreCase = false)) {
                return client
            }
        }
        return firstValid
    }

    private fun extractWebClientId(client: JSONObject): String {
        val directOauth = client.optJSONArray("oauth_client")
        findWebClientIdInArray(directOauth)?.let { return it }

        val otherPlatformOauth = client.optJSONObject("services")
            ?.optJSONObject("appinvite_service")
            ?.optJSONArray("other_platform_oauth_client")
        findWebClientIdInArray(otherPlatformOauth)?.let { return it }

        return ""
    }

    private fun findWebClientIdInArray(arr: JSONArray?): String? {
        if (arr == null) return null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optInt("client_type", -1) == 3) {
                val id = obj.optString("client_id", "").trim()
                if (id.isNotBlank()) return id
            }
        }
        return null
    }
}
