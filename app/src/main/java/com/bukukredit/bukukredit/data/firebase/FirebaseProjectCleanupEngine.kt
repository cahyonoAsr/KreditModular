package com.bukukredit.bukukredit.data.firebase

import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Deep Cloud Cleanup Engine for Super Admin Tahap 1 & Tahap 2:
 *
 * - Tahap 1 (Delete Super User):
 *   * Wipes 100% of a Super User's Firestore workspace (root doc + all 15 subcollections +
 *     onlineStoreDirectory + authorizedOperators + workspaceInvites) inside either a shared Pool
 *     server (via Firestore REST API without touching other tenants) or Master Firestore.
 *   * If the Super User owns an exclusive dedicated BYOB project (non-Pool, non-Master, unshared),
 *     deletes both the Firestore database and the Firebase/GCP project permanently.
 *
 * - Tahap 2 (Delete Pool Server):
 *   * Permanently deletes the Pool server's Firestore database AND Google Cloud / Firebase project
 *     via Cloud Resource Manager API (`projects.delete`), while hard-blocking the Master project
 *     (`imperial-signer-281009`) from ever being deleted.
 *
 * Security: Caller's OAuth2 access token is kept strictly in volatile memory and never persisted.
 */
object FirebaseProjectCleanupEngine {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /**
     * Authoritative list of all 15 subcollections under `users/{workspaceId}` matching `firestore.rules`.
     */
    val USER_WORKSPACE_SUBCOLLECTIONS: List<String> = listOf(
        "storeConfig",
        "staffAccounts",
        "members",
        "joinedWorkspaces",
        "customers",
        "products",
        "credits",
        "payments",
        "onlineApplications",
        "profileChangeRequests",
        "dailyRemittances",
        "regions",
        "fcmTokens",
        "midtransTransactions",
        "installedModules"
    )

    data class CloudProjectDeleteResult(
        val projectId: String,
        val projectDeleted: Boolean,
        val databaseDeleted: Boolean,
        val alreadyAbsent: Boolean = false,
        val detail: String
    )

    data class TenantWorkspaceWipeResult(
        val projectId: String,
        val deletedDocuments: Int,
        val success: Boolean,
        val detail: String
    )

    private data class RestResponse(
        val code: Int,
        val body: String
    ) {
        val isSuccess: Boolean get() = code in 200..299
    }

    private val cleanupHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(18L, TimeUnit.SECONDS)
            .readTimeout(28L, TimeUnit.SECONDS)
            .writeTimeout(25L, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Hard safety guard: NEVER permit deleting the Master Control Plane project (`imperial-signer-281009`)
     * or any malformed project ID.
     */
    fun isDeletableExternalProject(projectId: String): Boolean {
        val clean = projectId.trim().lowercase()
        if (clean.isBlank()) return false
        if (clean.equals(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID, ignoreCase = true)) return false
        return FirebaseTenantAutoProvisioner.isValidProjectId(clean)
    }

    /**
     * Pure classifier for Cloud Resource Manager `projects.delete` HTTP responses (unit-tested).
     */
    internal fun classifyProjectDeleteHttpResult(
        projectId: String,
        httpCode: Int,
        responseBody: String,
        databaseDeleted: Boolean
    ): CloudProjectDeleteResult {
        if (httpCode in 200..299) {
            return CloudProjectDeleteResult(
                projectId = projectId,
                projectDeleted = true,
                databaseDeleted = true,
                alreadyAbsent = false,
                detail = "Proyek Firebase & database '$projectId' berhasil dihapus permanen di Google Cloud."
            )
        }
        val errMsg = FirebaseTenantAutoProvisioner.extractGoogleApiError(responseBody)
        val combined = "$errMsg $responseBody"
        if (httpCode == 404 ||
            combined.contains("NOT_FOUND", ignoreCase = true) ||
            combined.contains("DELETE_REQUESTED", ignoreCase = true) ||
            combined.contains("already being deleted", ignoreCase = true) ||
            combined.contains("has been deleted", ignoreCase = true)
        ) {
            return CloudProjectDeleteResult(
                projectId = projectId,
                projectDeleted = true,
                databaseDeleted = true,
                alreadyAbsent = true,
                detail = "Proyek Firebase '$projectId' sudah dalam status terhapus di Google Cloud."
            )
        }
        if (httpCode == 403 || combined.contains("PERMISSION_DENIED", ignoreCase = true)) {
            return CloudProjectDeleteResult(
                projectId = projectId,
                projectDeleted = false,
                databaseDeleted = databaseDeleted,
                detail = "Akun Google saat ini tidak memiliki izin Owner untuk menghapus proyek '$projectId' (HTTP 403: $errMsg)."
            )
        }
        return CloudProjectDeleteResult(
            projectId = projectId,
            projectDeleted = false,
            databaseDeleted = databaseDeleted,
            detail = "Gagal menghapus proyek '$projectId' di Google Cloud (HTTP $httpCode): ${errMsg.ifBlank { "Coba lagi." }}"
        )
    }

    /**
     * Permanently deletes the target Firestore database AND the entire Firebase / Google Cloud project.
     * Refuses unconditionally if [projectId] is the Master project (`imperial-signer-281009`).
     */
    suspend fun deleteFirebaseProjectAndDatabase(
        accessToken: String,
        projectId: String,
        databaseId: String = "(default)",
        onStatus: (String) -> Unit = {}
    ): CloudProjectDeleteResult = withContext(Dispatchers.IO) {
        val cleanToken = accessToken.trim().removePrefix("Bearer ").trim()
        val cleanPid = projectId.trim().lowercase()
        val cleanDb = databaseId.trim().ifBlank { "(default)" }

        if (!isDeletableExternalProject(cleanPid)) {
            return@withContext CloudProjectDeleteResult(
                projectId = cleanPid,
                projectDeleted = false,
                databaseDeleted = false,
                detail = "Proyek Server Utama atau ID proyek tidak valid tidak boleh dihapus."
            )
        }
        if (cleanToken.length < 20) {
            return@withContext CloudProjectDeleteResult(
                projectId = cleanPid,
                projectDeleted = false,
                databaseDeleted = false,
                detail = "Token otorisasi Google Cloud belum tersedia."
            )
        }

        // Step 1: Delete Firestore database explicitly first
        onStatus("Menghapus database Firestore '$cleanDb' di proyek '$cleanPid'...")
        val encodedDb = URLEncoder.encode(cleanDb, "UTF-8")
        val dbDeleteUrl = "https://firestore.googleapis.com/v1/projects/$cleanPid/databases/$encodedDb"
        val dbRes = executeRest("DELETE", dbDeleteUrl, cleanToken, quotaProjectId = null)
        val dbDeleted = dbRes.isSuccess || dbRes.code == 404 ||
            dbRes.body.contains("NOT_FOUND", ignoreCase = true)

        // Step 2: Permanently delete Firebase / Google Cloud project via Cloud Resource Manager v3
        onStatus("Menghapus proyek Firebase '$cleanPid' di Google Cloud...")
        val crmV3Url = "https://cloudresourcemanager.googleapis.com/v3/projects/$cleanPid"
        var projectRes = executeRest("DELETE", crmV3Url, cleanToken, quotaProjectId = null)

        // Fallback to Cloud Resource Manager v1 if v3 rejects method/endpoint
        if (projectRes.code == 405 || projectRes.code == 501) {
            val crmV1Url = "https://cloudresourcemanager.googleapis.com/v1/projects/$cleanPid"
            projectRes = executeRest("DELETE", crmV1Url, cleanToken, quotaProjectId = null)
        }

        classifyProjectDeleteHttpResult(
            projectId = cleanPid,
            httpCode = projectRes.code,
            responseBody = projectRes.body,
            databaseDeleted = dbDeleted
        )
    }

    /**
     * Deletes 100% of a specific Super User's workspace documents inside a target Firestore database
     * (e.g., a shared BYOB Pool server) using official Firestore REST API v1 with Master Admin's
     * Google Cloud OAuth token, without affecting any other tenants sharing that Pool server.
     */
    suspend fun wipeUserWorkspaceViaFirestoreRest(
        accessToken: String,
        projectId: String,
        databaseId: String = "(default)",
        targetEmail: String,
        knownUids: Set<String> = emptySet(),
        onStatus: (String) -> Unit = {}
    ): TenantWorkspaceWipeResult = withContext(Dispatchers.IO) {
        val cleanToken = accessToken.trim().removePrefix("Bearer ").trim()
        val cleanPid = projectId.trim().lowercase()
        val cleanDb = databaseId.trim().ifBlank { "(default)" }
        val cleanEmail = targetEmail.trim().lowercase()

        if (StaffAuthConstants.isMasterGoogleAccount(cleanEmail)) {
            return@withContext TenantWorkspaceWipeResult(
                projectId = cleanPid,
                deletedDocuments = 0,
                success = false,
                detail = "Akun Super Admin Utama tidak boleh dihapus."
            )
        }
        if (!FirebaseTenantAutoProvisioner.isValidProjectId(cleanPid) || cleanToken.length < 20) {
            return@withContext TenantWorkspaceWipeResult(
                projectId = cleanPid,
                deletedDocuments = 0,
                success = false,
                detail = "Parameter proyek atau token otorisasi Google Cloud tidak valid."
            )
        }

        val encodedDb = URLEncoder.encode(cleanDb, "UTF-8")
        val docsRoot = "https://firestore.googleapis.com/v1/projects/$cleanPid/databases/$encodedDb/documents"
        val docNamePrefix = "projects/$cleanPid/databases/$cleanDb/documents"

        val discoveredUids = LinkedHashSet<String>()
        knownUids.map { it.trim() }.filter { it.isNotBlank() }.forEach { discoveredUids.add(it) }

        onStatus("Mencari database milik $cleanEmail di proyek '$cleanPid'...")
        // Query `users` where email == cleanEmail (and original casing fallback)
        if (cleanEmail.contains("@")) {
            queryDocumentIdsByField(docsRoot, cleanToken, "users", "email", cleanEmail, cleanPid)
                .forEach { discoveredUids.add(it) }
            queryDocumentIdsByField(docsRoot, cleanToken, "authorizedOperators", "email", cleanEmail, cleanPid)
                .forEach { discoveredUids.add(it) }
        }

        val docNamesToDelete = LinkedHashSet<String>()
        for (uid in discoveredUids) {
            onStatus("Menghapus seluruh koleksi data '$uid' di proyek '$cleanPid'...")
            for (sub in USER_WORKSPACE_SUBCOLLECTIONS) {
                val subDocNames = listAllDocumentNames(
                    urlBase = "$docsRoot/users/${URLEncoder.encode(uid, "UTF-8")}/$sub",
                    token = cleanToken,
                    projectId = cleanPid
                )
                docNamesToDelete.addAll(subDocNames)
            }
            docNamesToDelete.add("$docNamePrefix/users/$uid")
            docNamesToDelete.add("$docNamePrefix/onlineStoreDirectory/$uid")
            docNamesToDelete.add("$docNamePrefix/authorizedOperators/$uid")
        }

        if (cleanEmail.contains("@")) {
            queryDocumentNamesByField(docsRoot, cleanToken, "workspaceInvites", "invitedByEmail", cleanEmail, cleanPid)
                .forEach { docNamesToDelete.add(it) }
            queryDocumentNamesByField(docsRoot, cleanToken, "sharedBadDebtCustomers", "reportedByEmail", cleanEmail, cleanPid)
                .forEach { docNamesToDelete.add(it) }
        }

        if (docNamesToDelete.isEmpty()) {
            return@withContext TenantWorkspaceWipeResult(
                projectId = cleanPid,
                deletedDocuments = 0,
                success = true,
                detail = "Tidak ada dokumen tersisa untuk $cleanEmail di proyek '$cleanPid'."
            )
        }

        onStatus("Menghapus ${docNamesToDelete.size} dokumen database di '$cleanPid'...")
        val commitUrl = "$docsRoot:commit"
        var deletedTotal = 0
        var lastErr = ""
        docNamesToDelete.toList().chunked(400).forEach { chunk ->
            val writes = JSONArray()
            chunk.forEach { fullDocName ->
                writes.put(JSONObject().apply { put("delete", fullDocName) })
            }
            val body = JSONObject().apply { put("writes", writes) }.toString()
            val res = executeRest("POST", commitUrl, cleanToken, body, quotaProjectId = null, fallbackQuotaProjectId = cleanPid)
            if (res.isSuccess) {
                deletedTotal += chunk.size
            } else {
                lastErr = FirebaseTenantAutoProvisioner.extractGoogleApiError(res.body)
            }
        }

        TenantWorkspaceWipeResult(
            projectId = cleanPid,
            deletedDocuments = deletedTotal,
            success = lastErr.isBlank(),
            detail = if (lastErr.isBlank()) {
                "$deletedTotal dokumen database milik $cleanEmail di '$cleanPid' berhasil dihapus bersih."
            } else {
                "Sebagian dokumen gagal dihapus di '$cleanPid': $lastErr"
            }
        )
    }

    private suspend fun queryDocumentIdsByField(
        docsRoot: String,
        token: String,
        collectionId: String,
        fieldName: String,
        fieldValue: String,
        projectId: String
    ): List<String> = queryDocumentNamesByField(docsRoot, token, collectionId, fieldName, fieldValue, projectId)
        .mapNotNull { fullName -> fullName.substringAfterLast('/', "").takeIf { it.isNotBlank() } }

    private suspend fun queryDocumentNamesByField(
        docsRoot: String,
        token: String,
        collectionId: String,
        fieldName: String,
        fieldValue: String,
        projectId: String
    ): List<String> {
        val queryBody = JSONObject().apply {
            put(
                "structuredQuery",
                JSONObject().apply {
                    put("from", JSONArray().put(JSONObject().put("collectionId", collectionId)))
                    put(
                        "where",
                        JSONObject().apply {
                            put(
                                "fieldFilter",
                                JSONObject().apply {
                                    put("field", JSONObject().put("fieldPath", fieldName))
                                    put("op", "EQUAL")
                                    put("value", JSONObject().put("stringValue", fieldValue))
                                }
                            )
                        }
                    )
                }
            )
        }.toString()
        val res = executeRest("POST", "$docsRoot:runQuery", token, queryBody, quotaProjectId = null, fallbackQuotaProjectId = projectId)
        if (!res.isSuccess) return emptyList()
        val names = mutableListOf<String>()
        runCatching {
            val arr = JSONArray(res.body)
            for (i in 0 until arr.length()) {
                val doc = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
                val name = doc.optString("name").trim()
                if (name.isNotBlank()) names += name
            }
        }
        return names
    }

    private suspend fun listAllDocumentNames(
        urlBase: String,
        token: String,
        projectId: String
    ): List<String> {
        val allNames = mutableListOf<String>()
        var pageToken = ""
        for (page in 0 until 25) {
            val url = buildString {
                append(urlBase)
                append("?pageSize=200&mask.fieldPaths=__name__")
                if (pageToken.isNotBlank()) {
                    append("&pageToken=")
                    append(URLEncoder.encode(pageToken, "UTF-8"))
                }
            }
            val res = executeRest("GET", url, token, quotaProjectId = null, fallbackQuotaProjectId = projectId)
            if (!res.isSuccess) break
            val json = runCatching { JSONObject(res.body) }.getOrNull() ?: break
            val docs = json.optJSONArray("documents")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val name = docs.optJSONObject(i)?.optString("name").orEmpty().trim()
                    if (name.isNotBlank()) allNames += name
                }
            }
            pageToken = json.optString("nextPageToken").trim()
            if (pageToken.isBlank()) break
        }
        return allNames
    }

    private suspend fun executeRest(
        method: String,
        urlString: String,
        bearerToken: String,
        jsonBody: String? = null,
        quotaProjectId: String? = null,
        fallbackQuotaProjectId: String? = null
    ): RestResponse {
        var activeQuota = quotaProjectId
        var last = RestResponse(-1, "Gagal terhubung ke Google Cloud API")
        for (attempt in 0 until 3) {
            val builder = Request.Builder()
                .url(urlString)
                .header("Authorization", "Bearer $bearerToken")
                .header("Accept", "application/json")
            if (!activeQuota.isNullOrBlank()) {
                builder.header("X-Goog-User-Project", activeQuota)
            }
            val bodyObj = jsonBody?.toRequestBody(JSON_MEDIA_TYPE)
            when (method.uppercase()) {
                "GET" -> builder.get()
                "POST" -> builder.post(bodyObj ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
                "DELETE" -> if (bodyObj != null) builder.delete(bodyObj) else builder.delete()
                else -> builder.method(method.uppercase(), bodyObj)
            }
            val res = try {
                cleanupHttpClient.newCall(builder.build()).execute().use { resp ->
                    RestResponse(resp.code, resp.body?.string().orEmpty())
                }
            } catch (e: IOException) {
                RestResponse(-1, e.localizedMessage ?: "Gangguan koneksi jaringan")
            } catch (e: Exception) {
                RestResponse(-1, e.localizedMessage ?: "Gagal terhubung ke Google API")
            }
            last = res
            if (attempt < 2) {
                if (FirebaseTenantAutoProvisioner.isUserProjectDeniedError(res.code, res.body) && !activeQuota.isNullOrBlank()) {
                    activeQuota = null
                    delay(400L)
                    continue
                }
                if (FirebaseTenantAutoProvisioner.isServicePropagationError(res.code, res.body) &&
                    activeQuota.isNullOrBlank() && !fallbackQuotaProjectId.isNullOrBlank()
                ) {
                    activeQuota = fallbackQuotaProjectId
                    delay(800L)
                    continue
                }
                if (res.code == -1 || res.code == 429 || res.code in 500..599) {
                    delay(1_200L * (attempt + 1))
                    continue
                }
            }
            return res
        }
        return last
    }
}
