package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import android.util.Log
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.tasks.await

/**
 * Automatic Deleted-Database Detection & Self-Healing Engine (Tahap 1).
 *
 * If a user intentionally deletes their Firestore database (or entire BYOB Firebase project)
 * in Firebase Console to wipe/reset all data and then installs/opens BukuKredit:
 *  1. [probeActiveDatabase] detects the missing database via a fast server-side check (`NOT_FOUND`).
 *  2. [autoRebuildDeletedDatabase] automatically recreates the Firestore database in the exact same
 *     project with the exact same `databaseId`, deploys `tenant_firestore.rules` (= `firestore.rules`),
 *     and verifies Android App + SHA-1/SHA-256 + Google Sign-In — leaving a fresh, clean, empty database.
 *  3. For BYOB Super Users whose entire Firebase project was deleted, it seamlessly creates a brand-new
 *     dedicated `bk-<nama>-<4digit>` project with the identical flow & security rules.
 */
object FirestoreDatabaseAutoRecovery {
    private const val TAG = "FirestoreAutoRecovery"

    sealed interface DatabaseProbeResult {
        data object Healthy : DatabaseProbeResult
        data class MissingDatabase(
            val projectId: String,
            val databaseId: String,
            val rawError: String
        ) : DatabaseProbeResult
    }

    sealed interface RecoveryOutcome {
        data class SameProjectRecreated(
            val projectId: String,
            val databaseId: String,
            val message: String
        ) : RecoveryOutcome

        data class NewByobProjectCreated(
            val config: TenantFirebaseBackendConfig,
            val message: String
        ) : RecoveryOutcome

        data class Failed(
            val errorMessage: String
        ) : RecoveryOutcome
    }

    /**
     * Distinguishes a genuinely deleted/missing Firestore database or deleted Firebase project
     * from transient offline (`UNAVAILABLE`) or normal security-rule denials (`PERMISSION_DENIED`).
     */
    fun isMissingDatabaseError(error: Throwable?): Boolean {
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 6) {
            val msg = cur.message.orEmpty()
            if (cur is FirebaseFirestoreException) {
                if (cur.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    return true
                }
                if (cur.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION &&
                    (msg.contains("database", ignoreCase = true) ||
                        msg.contains("does not exist", ignoreCase = true) ||
                        msg.contains("not enabled", ignoreCase = true) ||
                        msg.contains("Cloud Firestore", ignoreCase = true))
                ) {
                    return true
                }
            }
            if ((msg.contains("The database", ignoreCase = true) && msg.contains("does not exist", ignoreCase = true)) ||
                msg.contains("does not have a Cloud Firestore database", ignoreCase = true) ||
                msg.contains("NOT_FOUND: The database", ignoreCase = true) ||
                (msg.contains("project", ignoreCase = true) && msg.contains("has been deleted", ignoreCase = true))
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    /**
     * Detects Firebase Auth / config errors that occur when an entire BYOB Firebase project
     * was deleted in Firebase Console (so tenant sign-in fails before Firestore is even queried).
     */
    fun isDeletedProjectOrAuthError(errorMessage: String?): Boolean {
        val msg = errorMessage.orEmpty()
        if (msg.isBlank()) return false
        return msg.contains("PROJECT_NOT_FOUND", ignoreCase = true) ||
            msg.contains("API_KEY_INVALID", ignoreCase = true) ||
            msg.contains("API key not valid", ignoreCase = true) ||
            msg.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true) ||
            msg.contains("INVALID_API_KEY", ignoreCase = true) ||
            msg.contains("project has been deleted", ignoreCase = true) ||
            msg.contains("does not have a Cloud Firestore database", ignoreCase = true)
    }

    /**
     * Performs a lightweight server-only check on `users/{uid}`.
     * Note: A missing *document* returns `DocumentSnapshot(exists=false)` cleanly without throwing
     * (and `users/{uid}` permits owner reads in `firestore.rules`), so `NOT_FOUND` thrown by the
     * Firestore SDK specifically indicates a missing/deleted database or deleted Firebase project.
     */
    suspend fun probeActiveDatabase(
        db: FirebaseFirestore,
        uid: String,
        projectId: String,
        databaseId: String
    ): DatabaseProbeResult {
        if (uid.isBlank() || projectId.isBlank()) return DatabaseProbeResult.Healthy
        return try {
            withTimeoutOrNull(12_000L) {
                db.collection("users").document(uid).get(Source.SERVER).await()
            }
            DatabaseProbeResult.Healthy
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            if (isMissingDatabaseError(err)) {
                Log.w(TAG, "Detected deleted/missing Firestore database $projectId/$databaseId: ${err.message}")
                DatabaseProbeResult.MissingDatabase(
                    projectId = projectId,
                    databaseId = databaseId,
                    rawError = err.localizedMessage ?: "Database Firestore tidak ditemukan."
                )
            } else {
                // Offline, timeout, or transient network issue — never block normal offline startup
                DatabaseProbeResult.Healthy
            }
        }
    }

    /**
     * Fallback probe when BYOB tenant Google Auth fails (for instance, if the BYOB owner deleted
     * their entire `bk-*` Firebase project in Firebase Console before reinstalling on their phone).
     */
    suspend fun probeTenantBackendWhenAuthFails(
        context: Context,
        config: TenantFirebaseBackendConfig,
        authErrorMessage: String?
    ): DatabaseProbeResult {
        val dbId = config.effectiveDatabaseId()
        if (isDeletedProjectOrAuthError(authErrorMessage)) {
            return DatabaseProbeResult.MissingDatabase(
                projectId = config.projectId,
                databaseId = dbId,
                rawError = authErrorMessage ?: "Proyek Firebase (${config.projectId}) tidak ditemukan."
            )
        }
        val testRes = runCatching {
            TenantFirebaseManager.testTenantConnection(context, config)
        }.getOrNull() ?: return DatabaseProbeResult.Healthy

        val isMissingDb = !testRes.reachable && (
            testRes.title.contains("Belum Dibuat", ignoreCase = true) ||
                testRes.title.contains("Tidak Cocok", ignoreCase = true) ||
                isDeletedProjectOrAuthError(testRes.detail) ||
                testRes.detail.contains("NOT_FOUND", ignoreCase = true) ||
                testRes.detail.contains("does not exist", ignoreCase = true)
            )
        return if (isMissingDb) {
            DatabaseProbeResult.MissingDatabase(
                projectId = config.projectId,
                databaseId = dbId,
                rawError = testRes.detail
            )
        } else {
            DatabaseProbeResult.Healthy
        }
    }

    /**
     * Rebuilds the deleted Firestore database + security rules identically (clean empty data).
     * For BYOB tenants whose entire project was deleted, automatically provisions a brand-new `bk-*` project.
     */
    suspend fun autoRebuildDeletedDatabase(
        context: Context,
        accessToken: String,
        targetProjectId: String,
        targetDatabaseId: String,
        isByobTenant: Boolean,
        ownerEmail: String,
        displayName: String,
        onProgress: (String) -> Unit
    ): RecoveryOutcome {
        val cleanToken = accessToken.trim().removePrefix("Bearer ").trim()
        if (cleanToken.length < 20) {
            return RecoveryOutcome.Failed("Otorisasi Google Cloud diperlukan untuk membuat ulang database.")
        }

        val cleanProjectId = targetProjectId.trim()
        val cleanDbId = targetDatabaseId.trim().ifBlank { TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID }
        val cleanLabel = displayName.trim().ifBlank {
            ownerEmail.substringBefore("@").ifBlank { "BukuKredit" }
        }.take(40)

        // Step 1: Attempt to recreate the exact Firestore database & rules in the existing project
        onProgress("1/3 Membuat ulang database Firestore ($cleanDbId) di $cleanProjectId...")
        val baseCfg = TenantFirebaseBackendConfig(
            enabled = true,
            label = cleanLabel,
            projectId = cleanProjectId,
            databaseId = cleanDbId,
            ownerEmail = ownerEmail.trim().lowercase()
        ).normalized()

        val report = FirebaseTenantAutoProvisioner.provisionTargetFirebaseProject(
            context = context,
            accessToken = cleanToken,
            baseConfig = baseCfg,
            applyRule1AuthAndSha = true,
            applyRule2FirestoreRules = true,
            onProgress = { stepIdx, msg ->
                val prefix = when (stepIdx) {
                    0 -> "1/3"
                    1 -> "2/3"
                    else -> "3/3"
                }
                onProgress("$prefix $msg")
            }
        )

        val rule2Ok = report.steps.any {
            it.ruleNumber == 2 && it.status == FirebaseTenantAutoProvisioner.ProvisionStepStatus.SUCCESS
        }

        if (rule2Ok) {
            return RecoveryOutcome.SameProjectRecreated(
                projectId = cleanProjectId,
                databaseId = cleanDbId,
                message = "Database baru ($cleanDbId) & aturan keamanan di $cleanProjectId berhasil dibuat ulang (data bersih kosong)."
            )
        }

        // Step 2: If this is a BYOB tenant and the old project itself was deleted / unavailable,
        // automatically create a brand-new dedicated bk-* Firebase project with the identical flow!
        if (isByobTenant) {
            onProgress("Proyek lama tidak tersedia — membuat Proyek Firebase BARU otomatis...")
            val created = AutoByobRegistrationOrchestrator.createAndProvisionBrandNewProject(
                context = context,
                accessToken = cleanToken,
                displayName = cleanLabel,
                email = ownerEmail,
                onProgress = onProgress
            )
            if (created.config != null) {
                return RecoveryOutcome.NewByobProjectCreated(
                    config = created.config,
                    message = "Proyek Firebase baru (${created.config.projectId}) otomatis dibuat dengan database baru yang bersih!"
                )
            }
            return RecoveryOutcome.Failed(
                created.detailMessage.ifBlank { report.summary }
            )
        }

        val failedDetail = report.steps
            .firstOrNull { it.status == FirebaseTenantAutoProvisioner.ProvisionStepStatus.FAILED }
            ?.detail
            ?: report.summary
        return RecoveryOutcome.Failed(
            failedDetail.ifBlank { "Gagal membuat ulang database Firestore di $cleanProjectId." }
        )
    }
}
