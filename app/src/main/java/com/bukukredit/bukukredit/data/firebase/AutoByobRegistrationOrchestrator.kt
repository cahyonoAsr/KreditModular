package com.bukukredit.bukukredit.data.firebase

import android.accounts.Account
import android.content.Context
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.common.api.Scope
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

/**
 * Orchestrates dedicated BYOB Firebase provisioning (`bk-<nama>-<4digit>`) AND Zero-OAuth BYOB
 * activation paths (Master-approved `byobServerPool` or client-imported `google-services.json`) so
 * BYOB works seamlessly even while Master's Google Cloud OAuth Consent Screen is still in Testing.
 *
 * Security: Any OAuth2 access token is held strictly in volatile memory during the call and never
 * persisted or logged.
 */
object AutoByobRegistrationOrchestrator {

    const val MASTER_PROJECT_ID = "imperial-signer-281009"

    fun buildGoogleCloudAuthorizationRequest(accountEmail: String? = null): AuthorizationRequest {
        val cleanEmail = accountEmail?.trim()?.lowercase().orEmpty()
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope("https://www.googleapis.com/auth/cloud-platform"),
                    Scope("https://www.googleapis.com/auth/firebase"),
                    Scope("https://www.googleapis.com/auth/userinfo.email")
                )
            )
        if (cleanEmail.contains("@")) {
            builder.setAccount(Account(cleanEmail, "com.google"))
        }
        return builder.build()
    }

    fun isAllowedClientByobProjectId(projectId: String): Boolean {
        val clean = projectId.trim().lowercase()
        return FirebaseTenantAutoProvisioner.isValidProjectId(clean) && clean != MASTER_PROJECT_ID
    }

    data class DedicatedProvisionOutcome(
        val config: TenantFirebaseBackendConfig?,
        val projectId: String,
        val detailMessage: String,
        val authInitialized: Boolean = true,
        val googleSignInEnabled: Boolean = true,
        val authConsoleUrl: String = ""
    )

    /**
     * Fetches the first healthy, non-full Master-approved Auto-BYOB Pool Server for [email].
     * Performs a lightweight public Auth readiness probe so new users are never auto-assigned
     * onto a Pool server whose Firebase Authentication is uninitialized (`CONFIGURATION_NOT_FOUND`)
     * or whose project/API key has been deleted.
     */
    suspend fun fetchApprovedPoolServerForEmail(
        masterDb: FirebaseFirestore,
        email: String
    ): ByobPoolServer? {
        val cleanEmail = email.trim().lowercase()
        if (!cleanEmail.contains("@")) return null
        return runCatching {
            val snap = masterDb.collection("byobServerPool")
                .whereEqualTo("active", true)
                .whereEqualTo("autoAssignNewUsers", true)
                .get()
                .await()
            val pool = ByobPoolServer.sortByFillPriority(
                snap.toObjects(
                    ByobPoolServer::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).filter { it.isReadyForAutoAssign() }
            )
            if (pool.isEmpty()) return@runCatching null

            // Prefer the first non-full server whose Firebase Auth is verified READY (or not fatally unconfigured)
            val orderedCandidates = pool.filter { !it.isFull() }.ifEmpty { pool }
            for (candidate in orderedCandidates) {
                val probe = FirebaseTenantAutoProvisioner.probeAuthInitializationPublic(
                    apiKey = candidate.firebaseApiKey,
                    projectId = candidate.firebaseProjectId
                )
                val fatallyBroken = probe.status == FirebaseTenantAutoProvisioner.AuthProbeStatus.CONFIGURATION_NOT_FOUND ||
                    probe.status == FirebaseTenantAutoProvisioner.AuthProbeStatus.API_KEY_INVALID ||
                    probe.status == FirebaseTenantAutoProvisioner.AuthProbeStatus.PROJECT_NOT_FOUND
                if (!fatallyBroken) {
                    return@runCatching candidate
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Automatically creates (or reuses on retry) a dedicated Firebase project (`bk-...`) under the
     * authorized Google account, installs Rule 1 (Android App + SHA-1/SHA-256 + Auth Init + Google
     * Sign-In) and Rule 2 (Firestore Jakarta + tenant_firestore.rules), and returns a validated
     * [TenantFirebaseBackendConfig] ready to store on the user's license.
     */
    suspend fun createAndProvisionBrandNewProject(
        context: Context,
        accessToken: String,
        displayName: String,
        email: String,
        preferredExistingProjectId: String? = null,
        reuseMatchingOwnBkProject: Boolean = true,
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

        val cleanEmail = email.trim().lowercase()
        val cleanLabel = displayName.trim().ifBlank { cleanEmail.substringBefore("@").ifBlank { "Usaha Kredit" } }.take(40)

        // Verify token belongs to the signed-in client account on multi-account phones
        if (reuseMatchingOwnBkProject && cleanEmail.contains("@")) {
            val authorizedEmail = FirebaseTenantAutoProvisioner.fetchAuthorizedAccountEmail(cleanToken)
                ?.trim()
                ?.lowercase()
            if (!authorizedEmail.isNullOrBlank() && authorizedEmail != cleanEmail) {
                return DedicatedProvisionOutcome(
                    config = null,
                    projectId = "",
                    detailMessage = "Izin Google Cloud diberikan untuk akun '$authorizedEmail', bukan '$cleanEmail'. " +
                        "Pilih akun '$cleanEmail' saat memberi izin, atau gunakan Mode Tanpa OAuth di bawah."
                )
            }
        }

        var createdSummary: FirebaseTenantAutoProvisioner.FirebaseProjectSummary? = null
        var lastCreateError = ""
        var attemptedPid = ""

        // Step 0: Reuse an already-created bk-* project from an earlier attempt (prevents burning GCP quota!)
        val candidateReusablePid = preferredExistingProjectId?.trim()?.lowercase()
            ?.takeIf { it.startsWith("bk-") && FirebaseTenantAutoProvisioner.isValidProjectId(it) }
            ?: if (reuseMatchingOwnBkProject) {
                onProgress("1/4 Memeriksa proyek Firebase pribadi yang sudah ada...")
                val prefix = FirebaseTenantAutoProvisioner.projectIdPrefixFor(cleanLabel.ifBlank { cleanEmail })
                FirebaseTenantAutoProvisioner.findExistingReusableBkProject(cleanToken, prefix)?.projectId
            } else {
                null
            }

        if (!candidateReusablePid.isNullOrBlank()) {
            attemptedPid = candidateReusablePid
            onProgress("1/4 Melanjutkan proyek '$candidateReusablePid' (hemat kuota)...")
            val attachRes = FirebaseTenantAutoProvisioner.attachFirebaseToExistingGcpProject(
                accessToken = cleanToken,
                projectId = candidateReusablePid,
                displayName = cleanLabel,
                onStatus = { status -> onProgress("1/4 $status") }
            )
            if (attachRes.isSuccess) {
                createdSummary = attachRes.getOrNull()
            } else {
                lastCreateError = attachRes.exceptionOrNull()?.localizedMessage.orEmpty()
                // Do NOT spawn a brand-new duplicate project when the existing one just needs Firebase ToS approval
                return DedicatedProvisionOutcome(
                    config = null,
                    projectId = candidateReusablePid,
                    detailMessage = lastCreateError.ifBlank { "Gagal mengaktifkan Firebase pada proyek '$candidateReusablePid'." }
                )
            }
        }

        // Step 1: Create brand-new GCP + Firebase project only if no reusable bk-* project exists yet
        if (createdSummary == null) {
            for (attempt in 0 until 2) {
                val suffix = Random.nextInt(1000, 9999).toString()
                attemptedPid = FirebaseTenantAutoProvisioner.suggestProjectId(
                    clientLabelOrEmail = cleanLabel.ifBlank { cleanEmail },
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
            ownerEmail = cleanEmail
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
            ownerEmail = cleanEmail
        ).normalized()

        val validated = finalConfig.validateForSave()
        val rule2Succeeded = report.steps.any {
            it.ruleNumber == 2 && it.status == FirebaseTenantAutoProvisioner.ProvisionStepStatus.SUCCESS
        }

        return if (validated.isSuccess &&
            rule2Succeeded &&
            report.authInitialized &&
            isAllowedClientByobProjectId(finalConfig.projectId)
        ) {
            val extraNote = if (!report.googleSignInEnabled) {
                " Catatan: pastikan metode login Google aktif di Firebase Console (${summary.projectId})."
            } else {
                ""
            }
            DedicatedProvisionOutcome(
                config = validated.getOrThrow(),
                projectId = summary.projectId,
                detailMessage = "Server Firebase baru (${summary.projectId}) otomatis siap digunakan!$extraNote",
                authInitialized = true,
                googleSignInEnabled = report.googleSignInEnabled,
                authConsoleUrl = report.authConsoleUrl
            )
        } else {
            DedicatedProvisionOutcome(
                config = null,
                projectId = summary.projectId,
                detailMessage = when {
                    !report.authInitialized ->
                        "Proyek '${summary.projectId}' berhasil dibuat, tetapi Firebase Authentication belum aktif (CONFIGURATION_NOT_FOUND). Buka Firebase Console -> Authentication -> Get Started lalu aktifkan Google Sign-In, kemudian ulangi."
                    else ->
                        validated.exceptionOrNull()?.message ?: report.summary
                },
                authInitialized = report.authInitialized,
                googleSignInEnabled = report.googleSignInEnabled,
                authConsoleUrl = report.authConsoleUrl
            )
        }
    }

    /**
     * Persists a self-provisioned BYOB project (auto-created via OAuth, manually imported via
     * `google-services.json`, OR selected from Master's approved `byobServerPool`) onto the caller's
     * own `superUserLicenses/{hash}` document on Master Firestore (validated by zero-trust
     * `isValidSuperUserLicenseUpdate`), clears `byobActivationRequested = false`, and updates any
     * staff routing entries in `tenantBackendRoutes`.
     */
    suspend fun completeSelfProvisionedByobOnMaster(
        masterDb: FirebaseFirestore,
        ownerEmail: String,
        rawConfig: TenantFirebaseBackendConfig,
        isFromApprovedPool: Boolean = false
    ): Result<TenantFirebaseBackendConfig> {
        val cleanEmail = ownerEmail.trim().lowercase()
        val docId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val path = "superUserLicenses/$docId"
        return try {
            val normalized = rawConfig.copy(
                enabled = true,
                databaseId = if (isFromApprovedPool) {
                    rawConfig.effectiveDatabaseId()
                } else {
                    TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID
                },
                appCheckDebugToken = if (isFromApprovedPool) rawConfig.appCheckDebugToken.trim() else "",
                ownerEmail = cleanEmail
            ).validateForSave().getOrThrow()
            require(isAllowedClientByobProjectId(normalized.projectId)) {
                "ID proyek Firebase pribadi tidak valid atau bentrok dengan server utama."
            }
            val effectiveDbId = normalized.effectiveDatabaseId()
            val updateMap = mapOf(
                "firebaseBackendEnabled" to true,
                "firebaseBackendLabel" to normalized.label.ifBlank { normalized.projectId },
                "firebaseProjectId" to normalized.projectId,
                "firebaseApiKey" to normalized.apiKey,
                "firebaseApplicationId" to normalized.applicationId,
                "firebaseDatabaseId" to effectiveDbId,
                "firebaseWebClientId" to normalized.webClientId,
                "firebaseStorageBucket" to normalized.storageBucket,
                "firebaseGcmSenderId" to normalized.gcmSenderId,
                "firebaseAppCheckDebugToken" to normalized.appCheckDebugToken,
                "byobActivationRequested" to false,
                "byobActivationNote" to "",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            masterDb.collection("superUserLicenses").document(docId).update(updateMap).await()

            // Increment the Pool server's assigned tenant counter (zero-trust guarded by firestore.rules)
            if (isFromApprovedPool) {
                runCatching {
                    masterDb.collection("byobServerPool")
                        .document(normalized.projectId)
                        .update(
                            mapOf(
                                "assignedTenantsCount" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        .await()
                }
            }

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
                                "firebaseBackendLabel" to normalized.label.ifBlank { normalized.projectId },
                                "firebaseProjectId" to normalized.projectId,
                                "firebaseApiKey" to normalized.apiKey,
                                "firebaseApplicationId" to normalized.applicationId,
                                "firebaseDatabaseId" to effectiveDbId,
                                "firebaseWebClientId" to normalized.webClientId,
                                "firebaseStorageBucket" to normalized.storageBucket,
                                "firebaseGcmSenderId" to normalized.gcmSenderId,
                                "firebaseAppCheckDebugToken" to normalized.appCheckDebugToken,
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

