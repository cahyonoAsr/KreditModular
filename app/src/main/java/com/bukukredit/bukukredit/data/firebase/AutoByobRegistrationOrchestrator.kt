package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.common.api.Scope
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

/**
 * Orchestrates 100% automatic creation & provisioning of a BRAND-NEW dedicated Firebase project
 * (`bk-<nama>-<4digit>`) for each newly registering Super User — never sharing or picking from
 * a pre-existing pool.
 *
 * Security: The OAuth2 access token is held strictly in volatile memory during the call and never
 * persisted or logged.
 */
object AutoByobRegistrationOrchestrator {

    fun buildGoogleCloudAuthorizationRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope("https://www.googleapis.com/auth/cloud-platform"),
                    Scope("https://www.googleapis.com/auth/firebase"),
                    Scope("https://www.googleapis.com/auth/userinfo.email")
                )
            )
            .build()

    data class DedicatedProvisionOutcome(
        val config: TenantFirebaseBackendConfig?,
        val projectId: String,
        val detailMessage: String
    )

    /**
     * Automatically creates a brand-new Firebase project (`bk-...`) under the authorized Google
     * account, installs Rule 1 (Android App + SHA-1/SHA-256 + Auth Init + Google Sign-In) and
     * Rule 2 (Firestore Jakarta + tenant_firestore.rules), and returns a validated
     * [TenantFirebaseBackendConfig] ready to store on the user's `AUTO-7H` license.
     */
    suspend fun createAndProvisionBrandNewProject(
        context: Context,
        accessToken: String,
        displayName: String,
        email: String,
        onProgress: (String) -> Unit
    ): DedicatedProvisionOutcome {
        val cleanToken = accessToken.trim().removePrefix("Bearer ").trim()
        if (cleanToken.length < 20) {
            return DedicatedProvisionOutcome(
                config = null,
                projectId = "",
                detailMessage = "Otorisasi Google Cloud tidak tersedia."
            )
        }

        val cleanLabel = displayName.trim().ifBlank { email.substringBefore("@").ifBlank { "Usaha Kredit" } }.take(40)
        var createdSummary: FirebaseTenantAutoProvisioner.FirebaseProjectSummary? = null
        var lastCreateError = ""
        var attemptedPid = ""

        // Up to 2 attempts with fresh random suffixes in case of global GCP project ID collision
        for (attempt in 0 until 2) {
            val suffix = Random.nextInt(1000, 9999).toString()
            attemptedPid = FirebaseTenantAutoProvisioner.suggestProjectId(
                clientLabelOrEmail = cleanLabel.ifBlank { email },
                randomSuffix = suffix
            )
            onProgress("1/4 Membuat proyek Firebase baru ($attemptedPid)...")
            val createRes = FirebaseTenantAutoProvisioner.createNewFirebaseProject(
                accessToken = cleanToken,
                projectId = attemptedPid,
                displayName = cleanLabel,
                onStatus = { status -> onProgress("1/4 $status") }
            )
            if (createRes.isSuccess) {
                createdSummary = createRes.getOrNull()
                break
            } else {
                lastCreateError = createRes.exceptionOrNull()?.localizedMessage.orEmpty()
                if (!lastCreateError.contains("409") && !lastCreateError.contains("already", ignoreCase = true)) {
                    break
                }
            }
        }

        val summary = createdSummary
            ?: return DedicatedProvisionOutcome(
                config = null,
                projectId = attemptedPid,
                detailMessage = lastCreateError.ifBlank { "Gagal membuat proyek Firebase baru." }
            )

        val baseConfig = TenantFirebaseBackendConfig(
            enabled = true,
            label = cleanLabel,
            projectId = summary.projectId,
            databaseId = TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
            ownerEmail = email.trim().lowercase()
        ).normalized()

        val report = FirebaseTenantAutoProvisioner.provisionTargetFirebaseProject(
            context = context,
            accessToken = cleanToken,
            baseConfig = baseConfig,
            applyRule1AuthAndSha = true,
            applyRule2FirestoreRules = true,
            onProgress = { stepIndex, msg ->
                val stepLabel = when (stepIndex) {
                    0 -> "2/4"
                    1 -> "2/4"
                    else -> "3/4"
                }
                onProgress("$stepLabel $msg")
            }
        )

        val finalConfig = report.resolvedConfig.copy(
            enabled = true,
            label = cleanLabel,
            projectId = summary.projectId,
            databaseId = TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
            appCheckDebugToken = "",
            ownerEmail = email.trim().lowercase()
        ).normalized()

        val validated = finalConfig.validateForSave()
        val rule2Succeeded = report.steps.any {
            it.ruleNumber == 2 && it.status == FirebaseTenantAutoProvisioner.ProvisionStepStatus.SUCCESS
        }

        return if (validated.isSuccess && rule2Succeeded && finalConfig.projectId.startsWith("bk-")) {
            DedicatedProvisionOutcome(
                config = validated.getOrThrow(),
                projectId = summary.projectId,
                detailMessage = "Server Firebase baru (${summary.projectId}) otomatis siap digunakan!"
            )
        } else {
            DedicatedProvisionOutcome(
                config = null,
                projectId = summary.projectId,
                detailMessage = validated.exceptionOrNull()?.message
                    ?: report.summary
            )
        }
    }

    /**
     * Persists a freshly self-provisioned `bk-*` project onto the caller's own `superUserLicenses/{hash}`
     * document on Master Firestore (validated by zero-trust `isValidSuperUserLicenseUpdate`), clears
     * `byobActivationRequested = false`, and updates any staff routing entries in `tenantBackendRoutes`.
     */
    suspend fun completeSelfProvisionedByobOnMaster(
        masterDb: FirebaseFirestore,
        ownerEmail: String,
        rawConfig: TenantFirebaseBackendConfig
    ): Result<TenantFirebaseBackendConfig> {
        val cleanEmail = ownerEmail.trim().lowercase()
        val docId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val path = "superUserLicenses/$docId"
        return try {
            val normalized = rawConfig.copy(
                enabled = true,
                databaseId = TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
                appCheckDebugToken = "",
                ownerEmail = cleanEmail
            ).validateForSave().getOrThrow()
            require(normalized.projectId.startsWith("bk-")) {
                "ID proyek pribadi harus diawali bk-."
            }
            val updateMap = mapOf(
                "firebaseBackendEnabled" to true,
                "firebaseBackendLabel" to normalized.label,
                "firebaseProjectId" to normalized.projectId,
                "firebaseApiKey" to normalized.apiKey,
                "firebaseApplicationId" to normalized.applicationId,
                "firebaseDatabaseId" to TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
                "firebaseWebClientId" to normalized.webClientId,
                "firebaseStorageBucket" to normalized.storageBucket,
                "firebaseGcmSenderId" to normalized.gcmSenderId,
                "firebaseAppCheckDebugToken" to "",
                "byobActivationRequested" to false,
                "byobActivationNote" to "",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            masterDb.collection("superUserLicenses").document(docId).update(updateMap).await()

            // Propagate updated backend to any existing staff routes owned by this Super User
            runCatching {
                val existingRoutes = masterDb.collection("tenantBackendRoutes")
                    .whereEqualTo("ownerEmail", cleanEmail)
                    .get()
                    .await()
                if (!existingRoutes.isEmpty) {
                    val batch = masterDb.batch()
                    existingRoutes.documents.forEach { doc ->
                        batch.update(
                            doc.reference,
                            mapOf(
                                "firebaseBackendLabel" to normalized.label,
                                "firebaseProjectId" to normalized.projectId,
                                "firebaseApiKey" to normalized.apiKey,
                                "firebaseApplicationId" to normalized.applicationId,
                                "firebaseDatabaseId" to TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
                                "firebaseWebClientId" to normalized.webClientId,
                                "firebaseStorageBucket" to normalized.storageBucket,
                                "firebaseGcmSenderId" to normalized.gcmSenderId,
                                "firebaseAppCheckDebugToken" to "",
                                "active" to true,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    batch.commit().await()
                }
            }
            Result.success(normalized)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}

