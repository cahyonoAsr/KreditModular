package com.bukukredit.bukukredit.data.firebase

import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppUpdateRelease
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.ChatMediaType
import com.bukukredit.bukukredit.data.model.CustomerIdentityValidator
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.InviteStatus
import com.bukukredit.bukukredit.data.model.JoinedWorkspace
import com.bukukredit.bukukredit.data.model.ModuleSourceType
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.SharedBadDebtCustomer
import com.bukukredit.bukukredit.data.model.StaffAllowedAppMode
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.SuperUserBillingConfig
import com.bukukredit.bukukredit.data.model.SuperUserChatMessage
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.SuperUserRegistrationRequest
import com.bukukredit.bukukredit.data.model.SuperUserRenewalRequest
import com.bukukredit.bukukredit.data.model.SuperUserRequestStatus
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.bukukredit.bukukredit.data.model.WorkspaceInvite
import com.bukukredit.bukukredit.data.model.WorkspaceMember
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class WorkspaceAccessRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val workspaceDb: FirebaseFirestore = db,
    private val workspaceAuth: FirebaseAuth = auth,
    private val activeTenantBackend: TenantFirebaseBackendConfig? = null,
    private val fallbackLocalUid: String? = null,
    private val fallbackLocalEmail: String? = null
) {
    private fun requireSignedInUid(): String {
        return auth.currentUser?.uid
            ?: fallbackLocalUid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
    }

    private fun requireWorkspaceUid(): String {
        return workspaceAuth.currentUser?.uid
            ?: auth.currentUser?.uid
            ?: fallbackLocalUid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Sesi workspace belum aktif. Silakan masuk ulang dengan Google.")
    }

    companion object {
        internal const val GLOBAL_BILLING_CONFIG_TTL_MS = 6L * 60L * 60L * 1000L
        internal const val GLOBAL_APP_UPDATE_TTL_MS = 6L * 60L * 60L * 1000L
        internal const val GLOBAL_SHARED_BAD_DEBT_TTL_MS = 30L * 60L * 1000L
        internal const val MASTER_LICENSES_TTL_MS = 15L * 60L * 1000L
        internal const val MASTER_REQUESTS_TTL_MS = 10L * 60L * 1000L
        internal const val MASTER_RENEWALS_TTL_MS = 10L * 60L * 1000L
        internal const val MASTER_LIST_LIMIT = 200L
        internal const val MASTER_LICENSES_LIMIT = 500L

        @Volatile
        private var lastBillingConfigFetchMs: Long = 0L

        @Volatile
        private var lastAppUpdateFetchMs: Long = 0L

        @Volatile
        private var lastSharedBadDebtFetchMs: Long = 0L

        @Volatile
        private var lastMasterLicensesFetchMs: Long = 0L

        @Volatile
        private var lastMasterRequestsFetchMs: Long = 0L

        @Volatile
        private var lastMasterRenewalsFetchMs: Long = 0L

        fun invalidateGlobalTtlCaches() {
            lastBillingConfigFetchMs = 0L
            lastAppUpdateFetchMs = 0L
            lastSharedBadDebtFetchMs = 0L
            lastMasterLicensesFetchMs = 0L
            lastMasterRequestsFetchMs = 0L
            lastMasterRenewalsFetchMs = 0L
        }
    }

    private fun currentEmailNormalized(): String {
        return (auth.currentUser?.email ?: fallbackLocalEmail).orEmpty().trim().lowercase()
    }

    private fun currentWorkspaceEmailNormalized(): String {
        return (workspaceAuth.currentUser?.email ?: auth.currentUser?.email ?: fallbackLocalEmail)
            .orEmpty().trim().lowercase()
    }

    private fun <T : Any> Flow<List<T>>.catchListWithLocalFallback(
        uid: String,
        path: String,
        query: Query? = null,
        modelClass: Class<T>? = null,
        postProcess: ((List<T>) -> List<T>)? = null,
        activeAuth: FirebaseAuth = auth,
        activeDb: FirebaseFirestore = db
    ): Flow<List<T>> = this.catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        if (com.bukukredit.bukukredit.service.OfflineAiConnectivity.isQuotaExhaustedError(error)) {
            com.bukukredit.bukukredit.service.OfflineAiConnectivity.onFirestoreQuotaExhausted(activeDb)
        }
        if (firestoreError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && activeAuth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, OperationType.LIST, path)
            }
        }
        val cached = if (query != null && modelClass != null) {
            withTimeoutOrNull(220L) {
                runCatching {
                    query.get(Source.CACHE).await()
                        .toObjects(modelClass, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull()
            }.orEmpty()
        } else {
            emptyList()
        }
        emit(if (postProcess != null) postProcess(cached) else cached)
    }

    private fun <T : Any> Flow<T?>.catchSingleWithLocalFallback(
        uid: String,
        path: String,
        docRef: DocumentReference? = null,
        query: Query? = null,
        modelClass: Class<T>? = null,
        activeAuth: FirebaseAuth = auth,
        activeDb: FirebaseFirestore = db
    ): Flow<T?> = this.catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        if (com.bukukredit.bukukredit.service.OfflineAiConnectivity.isQuotaExhaustedError(error)) {
            com.bukukredit.bukukredit.service.OfflineAiConnectivity.onFirestoreQuotaExhausted(activeDb)
        }
        if (firestoreError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && activeAuth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, OperationType.GET, path)
            }
        }
        val cached: T? = if (modelClass != null) {
            withTimeoutOrNull(220L) {
                runCatching {
                    when {
                        docRef != null -> {
                            val snap = docRef.get(Source.CACHE).await()
                            if (snap.exists()) {
                                snap.toObject(modelClass, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            } else null
                        }
                        query != null -> {
                            query.get(Source.CACHE).await()
                                .toObjects(modelClass, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                                .firstOrNull()
                        }
                        else -> null
                    }
                }.getOrNull()
            }
        } else null
        emit(cached)
    }

    fun observeSelfMembership(workspaceId: String, personalUid: String): Flow<WorkspaceMember?> = flow {
        val uid = requireWorkspaceUid()
        check(uid == personalUid) { "Sesi pengguna berubah; menolak pembacaan keanggotaan." }
        if (workspaceId == personalUid) {
            emit(
                WorkspaceMember(
                    id = personalUid,
                    workspaceId = workspaceId,
                    memberUid = personalUid,
                    email = currentWorkspaceEmailNormalized(),
                    displayName = (workspaceAuth.currentUser?.displayName ?: auth.currentUser?.displayName)
                        .orEmpty().ifBlank { "Pemilik Usaha" },
                    role = WorkspaceRole.SUPER_USER.name,
                    inviteId = "",
                    active = true
                )
            )
            return@flow
        }
        val path = "users/$workspaceId/members/$personalUid"
        val docRef = workspaceDb.collection("users").document(workspaceId)
            .collection("members").document(personalUid)
        val cachedSnap = withTimeoutOrNull(1_200L) {
            runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
        }
        if (cachedSnap != null && cachedSnap.exists()) {
            val cachedMember = cachedSnap.toObject(WorkspaceMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (cachedMember != null) {
                emit(cachedMember)
            }
        }
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(WorkspaceMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catchSingleWithLocalFallback(
                    uid = uid,
                    path = path,
                    docRef = docRef,
                    modelClass = WorkspaceMember::class.java,
                    activeAuth = workspaceAuth,
                    activeDb = workspaceDb
                )
        )
    }

    /**
     * Resolves the inviter / workspace owner email for a joined USER or COLEKTOR member via their
     * membership record's `inviteId` -> `workspaceInvites/{inviteId}`. Used as a fallback so USER
     * and COLEKTOR accounts under Master Super User (`saputragadel@gmail.com`) are recognized
     * immediately even before `storeConfig/public` has been refreshed by the Super User.
     */
    suspend fun resolveWorkspaceOwnerEmailFromMembership(
        workspaceId: String,
        personalUid: String
    ): String {
        if (workspaceId.isBlank() || personalUid.isBlank() || workspaceId == personalUid) return ""
        return try {
            val memberRef = workspaceDb.collection("users").document(workspaceId)
                .collection("members").document(personalUid)
            val memberSnap = withTimeoutOrNull(1_800L) {
                runCatching { memberRef.get(Source.CACHE).await() }.getOrNull()
                    ?.takeIf { it.exists() }
                    ?: runCatching { memberRef.get().await() }.getOrNull()
            }
            val inviteId = memberSnap?.getString("inviteId").orEmpty().trim()
            if (inviteId.isNotBlank()) {
                val inviteRef = workspaceDb.collection("workspaceInvites").document(inviteId)
                val inviteSnap = withTimeoutOrNull(2_000L) {
                    runCatching { inviteRef.get(Source.CACHE).await() }.getOrNull()
                        ?.takeIf { it.exists() }
                        ?: runCatching { inviteRef.get().await() }.getOrNull()
                }
                val invitedBy = inviteSnap?.getString("invitedByEmail").orEmpty().trim().lowercase()
                if (invitedBy.isNotBlank()) return invitedBy
            }
            // Secondary fallback: scan accepted invites targeting this user's email for this workspaceId
            val selfEmail = currentWorkspaceEmailNormalized()
            if (selfEmail.isNotBlank()) {
                val query = workspaceDb.collection("workspaceInvites")
                    .whereEqualTo("targetEmail", selfEmail)
                val listSnap = withTimeoutOrNull(2_000L) {
                    runCatching { query.get(Source.CACHE).await() }.getOrNull()
                        ?.takeIf { !it.isEmpty }
                        ?: runCatching { query.get().await() }.getOrNull()
                }
                val match = listSnap?.documents?.firstOrNull { doc ->
                    doc.getString("workspaceId").orEmpty().trim() == workspaceId
                }
                val invitedBy = match?.getString("invitedByEmail").orEmpty().trim().lowercase()
                if (invitedBy.isNotBlank()) return invitedBy
            }
            ""
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ""
        }
    }

    fun observeWorkspaceMembers(workspaceId: String, canViewMembers: Boolean): Flow<List<WorkspaceMember>> {
        if (!canViewMembers) return flowOf(emptyList())
        return flow {
            val uid = requireWorkspaceUid()
            val path = "users/$workspaceId/members"
            val colRef = workspaceDb.collection("users").document(workspaceId).collection("members")
            emitAll(
                colRef.snapshots()
                    .map { snap ->
                        snap.toObjects(WorkspaceMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .sortedBy { it.displayName.lowercase() }
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = colRef,
                        modelClass = WorkspaceMember::class.java,
                        postProcess = { list -> list.sortedBy { it.displayName.lowercase() } },
                        activeAuth = workspaceAuth,
                        activeDb = workspaceDb
                    )
            )
        }
    }

    fun observeJoinedWorkspaces(personalUid: String): Flow<List<JoinedWorkspace>> = flow {
        val uid = requireWorkspaceUid()
        check(uid == personalUid)
        val path = "users/$personalUid/joinedWorkspaces"
        val colRef = workspaceDb.collection("users").document(personalUid).collection("joinedWorkspaces")
        emitAll(
            colRef.snapshots()
                .map { snap ->
                    snap.toObjects(JoinedWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.workspaceName.lowercase() }
                }
                .catchListWithLocalFallback(
                    uid = uid,
                    path = path,
                    query = colRef,
                    modelClass = JoinedWorkspace::class.java,
                    postProcess = { list -> list.sortedBy { it.workspaceName.lowercase() } },
                    activeAuth = workspaceAuth,
                    activeDb = workspaceDb
                )
        )
    }

    fun observePendingInvitesForCurrentUser(): Flow<List<WorkspaceInvite>> {
        val email = currentWorkspaceEmailNormalized()
        if (email.isBlank()) return flowOf(emptyList())
        return flow {
            val uid = requireWorkspaceUid()
            val path = "workspaceInvites"
            val query = workspaceDb.collection("workspaceInvites").whereEqualTo("targetEmail", email)
            emitAll(
                query.snapshots()
                    .map { snap ->
                        snap.toObjects(WorkspaceInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .filter { it.statusEnum() == InviteStatus.PENDING }
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = query,
                        modelClass = WorkspaceInvite::class.java,
                        postProcess = { list -> list.filter { it.statusEnum() == InviteStatus.PENDING } },
                        activeAuth = workspaceAuth,
                        activeDb = workspaceDb
                    )
            )
        }
    }

    fun observeSentInvites(workspaceId: String, canViewInvites: Boolean): Flow<List<WorkspaceInvite>> {
        if (!canViewInvites) return flowOf(emptyList())
        return flow {
            val uid = requireWorkspaceUid()
            val path = "workspaceInvites"
            val query = workspaceDb.collection("workspaceInvites").whereArrayContains("adminUids", uid)
            emitAll(
                query.snapshots()
                    .map { snap ->
                        snap.toObjects(WorkspaceInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .filter { it.workspaceId == workspaceId && it.statusEnum() == InviteStatus.PENDING }
                            .sortedBy { it.targetName.lowercase() }
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = query,
                        modelClass = WorkspaceInvite::class.java,
                        postProcess = { list ->
                            list.filter { it.workspaceId == workspaceId && it.statusEnum() == InviteStatus.PENDING }
                                .sortedBy { it.targetName.lowercase() }
                        },
                        activeAuth = workspaceAuth,
                        activeDb = workspaceDb
                    )
            )
        }
    }

    suspend fun setActiveWorkspace(personalUid: String, targetWorkspaceId: String): Result<Unit> {
        val path = "users/$personalUid"
        return try {
            val uid = requireWorkspaceUid()
            check(uid == personalUid)
            val normalized = if (targetWorkspaceId == personalUid) "" else targetWorkspaceId.trim().take(128)
            workspaceDb.collection("users").document(uid).update(
                mapOf(
                    "activeWorkspaceId" to normalized,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun inviteMember(
        workspaceId: String,
        workspaceName: String,
        targetEmail: String,
        targetName: String,
        role: WorkspaceRole
    ): Result<Unit> {
        val path = "workspaceInvites"
        return try {
            val uid = requireWorkspaceUid()
            val cleanEmail = targetEmail.trim().lowercase().take(120)
            val cleanName = targetName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(80)
            require(cleanEmail.contains("@") && cleanEmail.length >= 3) { "Format email Google tidak valid." }
            val selfEmail = currentWorkspaceEmailNormalized()
            require(cleanEmail != selfEmail) { "Tidak dapat mengundang email Anda sendiri." }

            val adminUids = listOf(workspaceId, uid).distinct().take(20)
            val inviteRef = workspaceDb.collection("workspaceInvites").document()
            inviteRef.set(
                mapOf(
                    "workspaceId" to workspaceId,
                    "workspaceName" to workspaceName.trim().ifEmpty { "Usaha Kredit" }.take(80),
                    "invitedByUid" to uid,
                    "invitedByEmail" to selfEmail.take(120),
                    "adminUids" to adminUids,
                    "targetEmail" to cleanEmail,
                    "targetName" to cleanName,
                    "role" to role.name,
                    "status" to InviteStatus.PENDING.name,
                    "acceptedUid" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Zero-Setting Multi-Project Auto-Routing: register invited staff's email on Master Control Plane
            // so when they install the universal APK and sign in with Google, they are routed straight here.
            if (activeTenantBackend != null && activeTenantBackend.isConfigured()) {
                runCatching {
                    upsertTenantBackendRoute(
                        targetEmail = cleanEmail,
                        workspaceName = workspaceName,
                        active = true
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun acceptInvite(invite: WorkspaceInvite): Result<Unit> {
        val path = "users/${invite.workspaceId}/members"
        return try {
            val uid = requireWorkspaceUid()
            val user = workspaceAuth.currentUser ?: auth.currentUser
            val userEmail = (user?.email ?: invite.targetEmail).trim().lowercase().take(120)
            val displayName = (user?.displayName?.takeIf { it.isNotBlank() } ?: invite.targetName).take(80)

            val batch = workspaceDb.batch()
            val inviteRef = workspaceDb.collection("workspaceInvites").document(invite.id)
            val memberRef = workspaceDb.collection("users").document(invite.workspaceId)
                .collection("members").document(uid)
            val joinedRef = workspaceDb.collection("users").document(uid)
                .collection("joinedWorkspaces").document(invite.workspaceId)
            val profileRef = workspaceDb.collection("users").document(uid)

            batch.update(
                inviteRef,
                mapOf(
                    "status" to InviteStatus.ACCEPTED.name,
                    "acceptedUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                memberRef,
                mapOf(
                    "workspaceId" to invite.workspaceId,
                    "memberUid" to uid,
                    "email" to userEmail,
                    "displayName" to displayName,
                    "role" to invite.roleEnum().name,
                    "inviteId" to invite.id,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                joinedRef,
                mapOf(
                    "userId" to uid,
                    "workspaceId" to invite.workspaceId,
                    "workspaceName" to invite.workspaceName.take(80),
                    "role" to invite.roleEnum().name,
                    "inviteId" to invite.id,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                profileRef,
                mapOf(
                    "activeWorkspaceId" to invite.workspaceId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeInvite(inviteId: String): Result<Unit> {
        val path = "workspaceInvites/$inviteId"
        return try {
            requireWorkspaceUid()
            workspaceDb.collection("workspaceInvites").document(inviteId).update(
                mapOf(
                    "status" to InviteStatus.REVOKED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemberRole(workspaceId: String, memberUid: String, role: WorkspaceRole): Result<Unit> {
        val path = "users/$workspaceId/members/$memberUid"
        return try {
            requireWorkspaceUid()
            workspaceDb.collection("users").document(workspaceId)
                .collection("members").document(memberUid)
                .update(
                    mapOf(
                        "role" to role.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMemberActive(workspaceId: String, memberUid: String, active: Boolean): Result<Unit> {
        val path = "users/$workspaceId/members/$memberUid"
        return try {
            requireWorkspaceUid()
            workspaceDb.collection("users").document(workspaceId)
                .collection("members").document(memberUid)
                .update(
                    mapOf(
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeMember(workspaceId: String, memberUid: String): Result<Unit> {
        val path = "users/$workspaceId/members/$memberUid"
        return try {
            requireWorkspaceUid()
            workspaceDb.collection("users").document(workspaceId)
                .collection("members").document(memberUid)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveWorkspace(personalUid: String, workspaceId: String): Result<Unit> {
        val path = "users/$personalUid/joinedWorkspaces/$workspaceId"
        return try {
            val uid = requireWorkspaceUid()
            check(uid == personalUid)
            val batch = workspaceDb.batch()
            batch.delete(workspaceDb.collection("users").document(workspaceId).collection("members").document(uid))
            batch.delete(workspaceDb.collection("users").document(uid).collection("joinedWorkspaces").document(workspaceId))
            batch.update(
                workspaceDb.collection("users").document(uid),
                mapOf(
                    "activeWorkspaceId" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Master-Only Super User Licenses & Day-Based Expiry Management ---

    fun observeAllSuperUserLicenses(isMasterOwner: Boolean, forceRefresh: Boolean = false): Flow<List<SuperUserLicense>> {
        if (!isMasterOwner) return flowOf(emptyList())
        return flow {
            val uid = requireSignedInUid()
            val path = "superUserLicenses"
            val query = db.collection("superUserLicenses").limit(MASTER_LICENSES_LIMIT)
            val sortLicenses: (List<SuperUserLicense>) -> List<SuperUserLicense> = { list ->
                list.sortedWith(compareBy<SuperUserLicense> { it.expiresAtMillis }.thenBy { it.displayName.lowercase() })
            }
            emitAll(
                query.snapshots()
                    .map { snap ->
                        lastMasterLicensesFetchMs = System.currentTimeMillis()
                        snap.toObjects(
                            SuperUserLicense::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).let(sortLicenses)
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = query,
                        modelClass = SuperUserLicense::class.java,
                        postProcess = sortLicenses
                    )
            )
        }
    }

    fun observeOwnSuperUserLicense(email: String): Flow<SuperUserLicense?> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || StaffAuthConstants.isMasterGoogleAccount(cleanEmail)) {
            return flowOf(null)
        }
        return flow {
            val uid = requireSignedInUid()
            val path = "superUserLicenses"
            val query = db.collection("superUserLicenses").whereEqualTo("email", cleanEmail)
            emitAll(
                query.snapshots()
                    .map { snap ->
                        snap.toObjects(SuperUserLicense::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .firstOrNull()
                    }
                    .catchSingleWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = query,
                        modelClass = SuperUserLicense::class.java
                    )
            )
        }
    }

    suspend fun saveSuperUserLicense(
        existingLicenseId: String?,
        email: String,
        displayName: String,
        passwordPlainOrEmpty: String,
        existingPasswordHash: String,
        phone: String,
        notes: String,
        durationDays: Int,
        expiresAtMillis: Long,
        active: Boolean,
        allowedAppMode: StaffAllowedAppMode = StaffAllowedAppMode.BOTH,
        maxStaffAccounts: Int = 0,
        canExportBackup: Boolean = true,
        canUseCalculator: Boolean = true,
        suspendReason: String = "",
        adminTag: String = ""
    ): Result<Unit> {
        val cleanEmail = email.trim().lowercase().take(120)
        val docId = existingLicenseId?.takeIf { it.isNotBlank() }
            ?: StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val path = "superUserLicenses/$docId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengelola Super User."
            }
            require(cleanEmail.contains("@") && cleanEmail.length >= 3) {
                "Format email Google Super User tidak valid."
            }
            require(!StaffAuthConstants.isMasterGoogleAccount(cleanEmail)) {
                "Akun admin utama sudah memiliki akses permanen tanpa batas waktu."
            }
            val cleanName = displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(80)
            val safeDays = durationDays.coerceIn(1, 3650)
            val safeExpiry = expiresAtMillis.coerceAtLeast(1L)
            val safeMaxStaff = maxStaffAccounts.coerceIn(0, 500)
            val cleanSuspendReason = if (active) "" else suspendReason.trim().take(200)
            val cleanAdminTag = adminTag.trim().take(40)
            val resolvedPasswordHash = when {
                passwordPlainOrEmpty.isNotBlank() -> StaffAuthConstants.sha256(passwordPlainOrEmpty)
                else -> existingPasswordHash.take(128)
            }
            val docRef = db.collection("superUserLicenses").document(docId)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "passwordHash" to resolvedPasswordHash,
                        "phone" to phone.trim().take(30),
                        "notes" to notes.trim().take(200),
                        "durationDays" to safeDays,
                        "expiresAtMillis" to safeExpiry,
                        "active" to active,
                        "allowedAppMode" to allowedAppMode.name,
                        "maxStaffAccounts" to safeMaxStaff,
                        "canExportBackup" to canExportBackup,
                        "canUseCalculator" to canUseCalculator,
                        "suspendReason" to cleanSuspendReason,
                        "adminTag" to cleanAdminTag,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "email" to cleanEmail,
                        "displayName" to cleanName,
                        "passwordHash" to resolvedPasswordHash,
                        "phone" to phone.trim().take(30),
                        "notes" to notes.trim().take(200),
                        "durationDays" to safeDays,
                        "expiresAtMillis" to safeExpiry,
                        "active" to active,
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "allowedAppMode" to allowedAppMode.name,
                        "maxStaffAccounts" to safeMaxStaff,
                        "canExportBackup" to canExportBackup,
                        "canUseCalculator" to canUseCalculator,
                        "suspendReason" to cleanSuspendReason,
                        "adminTag" to cleanAdminTag,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSuperUserFirebaseAppCheckToken(
        licenseId: String,
        rawToken: String
    ): Result<String> {
        val cleanId = licenseId.trim()
        val cleanToken = rawToken.trim()
        val path = "superUserLicenses/$cleanId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengatur Token Firebase App Check Super User."
            }
            require(cleanId.isNotBlank()) { "ID lisensi Super User tidak valid." }
            if (cleanToken.isNotEmpty()) {
                require(isValidAppCheckDebugUuid(cleanToken)) {
                    "Format token tidak valid. Gunakan UUID 36 karakter dari Firebase Console -> App Check -> Manage debug tokens (bukan Token FCM)."
                }
            }
            db.collection("superUserLicenses").document(cleanId).update(
                mapOf(
                    "firebaseAppCheckDebugToken" to cleanToken,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(cleanToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Master-Only: Assigns, updates, or disables a dedicated BYOB Firebase project for a Super User.
     * Automatically propagates the updated routing config to all staff entries in `tenantBackendRoutes`
     * belonging to this Super User so invited staff require zero manual configuration.
     */
    suspend fun updateSuperUserFirebaseBackend(
        license: SuperUserLicense,
        rawConfig: TenantFirebaseBackendConfig
    ): Result<TenantFirebaseBackendConfig> {
        val cleanId = license.id.trim().ifBlank {
            StaffAuthConstants.licenseDocumentIdForEmail(license.email)
        }
        val path = "superUserLicenses/$cleanId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengatur Server Firebase BYOB."
            }
            require(cleanId.isNotBlank()) { "ID lisensi Super User tidak valid." }

            val normalized = rawConfig.validateForSave().getOrThrow()

            val updateMap = mapOf(
                "firebaseBackendEnabled" to normalized.enabled,
                "firebaseBackendLabel" to normalized.label,
                "firebaseProjectId" to normalized.projectId,
                "firebaseApiKey" to normalized.apiKey,
                "firebaseApplicationId" to normalized.applicationId,
                "firebaseDatabaseId" to normalized.effectiveDatabaseId(),
                "firebaseWebClientId" to normalized.webClientId,
                "firebaseStorageBucket" to normalized.storageBucket,
                "firebaseGcmSenderId" to normalized.gcmSenderId,
                "firebaseAppCheckDebugToken" to normalized.appCheckDebugToken,
                "byobActivationRequested" to false,
                "byobActivationNote" to "",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("superUserLicenses").document(cleanId).update(updateMap).await()

            // Propagate backend change to any existing staff routes owned by this Super User
            val ownerEmailClean = license.email.trim().lowercase()
            if (ownerEmailClean.isNotBlank()) {
                runCatching {
                    val existingRoutes = db.collection("tenantBackendRoutes")
                        .whereEqualTo("ownerEmail", ownerEmailClean)
                        .get()
                        .await()
                    if (!existingRoutes.isEmpty) {
                        val batch = db.batch()
                        existingRoutes.documents.forEach { doc ->
                            batch.update(
                                doc.reference,
                                mapOf(
                                    "firebaseBackendLabel" to normalized.label,
                                    "firebaseProjectId" to normalized.projectId,
                                    "firebaseApiKey" to normalized.apiKey,
                                    "firebaseApplicationId" to normalized.applicationId,
                                    "firebaseDatabaseId" to normalized.effectiveDatabaseId(),
                                    "firebaseWebClientId" to normalized.webClientId,
                                    "firebaseStorageBucket" to normalized.storageBucket,
                                    "firebaseGcmSenderId" to normalized.gcmSenderId,
                                    "firebaseAppCheckDebugToken" to normalized.appCheckDebugToken,
                                    "active" to (normalized.enabled && normalized.isConfigured()),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                        batch.commit().await()
                    }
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

    /**
     * Master-Only: Sends (or cancels) a Remote BYOB Activation Trigger to a Super User's phone.
     * When the Super User opens the app on their own device, a 1-tap prompt creates a brand-new
     * Firebase project under the Super User's own Google account (0% Master quota used).
     */
    suspend fun setRemoteByobActivationRequest(
        license: SuperUserLicense,
        requested: Boolean,
        note: String = ""
    ): Result<Unit> {
        val cleanId = license.id.trim().ifBlank {
            StaffAuthConstants.licenseDocumentIdForEmail(license.email)
        }
        val path = "superUserLicenses/$cleanId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengirim perintah aktivasi BYOB."
            }
            require(cleanId.isNotBlank()) { "ID lisensi Super User tidak valid." }

            val cleanNote = if (requested) {
                note.trim().ifBlank {
                    "Super Admin meminta Anda mengaktifkan Server Firebase Pribadi (gratis di akun Google Anda sendiri)."
                }.take(200)
            } else {
                ""
            }
            val updateMap = mapOf(
                "byobActivationRequested" to requested,
                "byobActivationRequestedAtMillis" to if (requested) System.currentTimeMillis() else 0L,
                "byobActivationNote" to cleanNote,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("superUserLicenses").document(cleanId).update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Master-Only: Batch-sends Remote BYOB Activation Triggers to all unassigned Super Users
     * (uses 0% Master Google Cloud project quota; each user creates their own project in 1 tap).
     */
    suspend fun requestRemoteByobActivationForLicenses(
        licenses: List<SuperUserLicense>,
        note: String = "Super Admin meminta Anda mengaktifkan Server Firebase Pribadi (gratis di akun Google Anda sendiri)."
    ): Result<Int> {
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengirim perintah aktivasi BYOB."
            }
            val targets = licenses.filter {
                !it.hasCustomFirebaseBackend() &&
                    !it.byobActivationRequested &&
                    it.email.isNotBlank() &&
                    !StaffAuthConstants.isMasterGoogleAccount(it.email)
            }
            if (targets.isEmpty()) return Result.success(0)

            val nowMs = System.currentTimeMillis()
            val cleanNote = note.trim().take(200)
            val batch = db.batch()
            targets.forEach { lic ->
                val cleanId = lic.id.trim().ifBlank { StaffAuthConstants.licenseDocumentIdForEmail(lic.email) }
                val ref = db.collection("superUserLicenses").document(cleanId)
                batch.update(
                    ref,
                    mapOf(
                        "byobActivationRequested" to true,
                        "byobActivationRequestedAtMillis" to nowMs,
                        "byobActivationNote" to cleanNote,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(targets.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "superUserLicenses")
            Result.failure(e)
        }
    }

    /**
     * Registers or updates a Zero-Setting BYOB route on Master Firestore for a staff/team email
     * so when that staff member installs the app and logs in with Google, they are automatically
     * routed to the Super User's dedicated Firebase project without entering any settings.
     */
    suspend fun upsertTenantBackendRoute(
        targetEmail: String,
        workspaceName: String = "",
        active: Boolean = true,
        overrideConfig: TenantFirebaseBackendConfig? = null,
        overrideOwnerEmail: String? = null
    ): Result<Unit> {
        val cleanTarget = targetEmail.trim().lowercase().take(120)
        if (!cleanTarget.contains("@") || cleanTarget.length < 3) return Result.success(Unit)
        if (StaffAuthConstants.isMasterGoogleAccount(cleanTarget)) return Result.success(Unit)

        val config = (overrideConfig ?: activeTenantBackend)?.normalized()
            ?: return Result.success(Unit)
        if (!config.enabled || !config.isConfigured()) return Result.success(Unit)

        val ownerEmail = (overrideOwnerEmail ?: currentEmailNormalized()).trim().lowercase().take(120)
        if (ownerEmail.isBlank() || ownerEmail == cleanTarget) return Result.success(Unit)

        val routeId = StaffAuthConstants.licenseDocumentIdForEmail(cleanTarget)
        val ownerLicenseId = StaffAuthConstants.licenseDocumentIdForEmail(ownerEmail)
        val safeWorkspaceName = workspaceName.trim()
            .ifBlank { config.displayTitle().ifBlank { "Usaha Kredit" } }
            .take(80)
        val path = "tenantBackendRoutes/$routeId"
        return try {
            val callerUid = requireSignedInUid()
            val docRef = db.collection("tenantBackendRoutes").document(routeId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                docRef.update(
                    mapOf(
                        "ownerEmail" to ownerEmail,
                        "ownerLicenseId" to ownerLicenseId,
                        "ownerUid" to callerUid,
                        "workspaceName" to safeWorkspaceName,
                        "firebaseBackendLabel" to config.label,
                        "firebaseProjectId" to config.projectId,
                        "firebaseApiKey" to config.apiKey,
                        "firebaseApplicationId" to config.applicationId,
                        "firebaseDatabaseId" to config.effectiveDatabaseId(),
                        "firebaseWebClientId" to config.webClientId,
                        "firebaseStorageBucket" to config.storageBucket,
                        "firebaseGcmSenderId" to config.gcmSenderId,
                        "firebaseAppCheckDebugToken" to config.appCheckDebugToken,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "targetEmail" to cleanTarget,
                        "ownerEmail" to ownerEmail,
                        "ownerLicenseId" to ownerLicenseId,
                        "ownerUid" to callerUid,
                        "workspaceName" to safeWorkspaceName,
                        "firebaseBackendLabel" to config.label,
                        "firebaseProjectId" to config.projectId,
                        "firebaseApiKey" to config.apiKey,
                        "firebaseApplicationId" to config.applicationId,
                        "firebaseDatabaseId" to config.effectiveDatabaseId(),
                        "firebaseWebClientId" to config.webClientId,
                        "firebaseStorageBucket" to config.storageBucket,
                        "firebaseGcmSenderId" to config.gcmSenderId,
                        "firebaseAppCheckDebugToken" to config.appCheckDebugToken,
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deactivateTenantBackendRoute(targetEmail: String): Result<Unit> {
        val cleanTarget = targetEmail.trim().lowercase().take(120)
        if (!cleanTarget.contains("@")) return Result.success(Unit)
        val routeId = StaffAuthConstants.licenseDocumentIdForEmail(cleanTarget)
        val path = "tenantBackendRoutes/$routeId"
        return try {
            requireSignedInUid()
            val docRef = db.collection("tenantBackendRoutes").document(routeId)
            val snap = runCatching { docRef.get().await() }.getOrNull()
            if (snap != null && snap.exists()) {
                docRef.update(
                    mapOf(
                        "active" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Observes the Master-configured Auto-BYOB Server Pool (`byobServerPool`).
     */
    fun observeByobServerPool(isMasterOwner: Boolean): Flow<List<com.bukukredit.bukukredit.data.model.ByobPoolServer>> {
        if (!isMasterOwner) return flowOf(emptyList())
        return flow {
            requireSignedInUid()
            emitAll(
                db.collection("byobServerPool")
                    .snapshots()
                    .map { snap ->
                        com.bukukredit.bukukredit.data.model.ByobPoolServer.sortByFillPriority(
                            snap.toObjects(
                                com.bukukredit.bukukredit.data.model.ByobPoolServer::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        )
                    }
                    .catch { err ->
                        android.util.Log.w("WorkspaceAccessRepo", "observeByobServerPool warning: ${err.message}")
                        emit(emptyList())
                    }
            )
        }
    }

    /**
     * Fetches all active auto-assign servers in `byobServerPool` ordered by fill priority
     * (`priorityOrder` -> `createdAt` -> `projectId`) so newly registering Super Users
     * automatically fill Pool #1 and spill over to Pool #2 when Pool #1 reaches `maxTenants`.
     */
    suspend fun fetchActiveAutoAssignByobPool(): List<com.bukukredit.bukukredit.data.model.ByobPoolServer> {
        return runCatching {
            requireSignedInUid()
            val snap = db.collection("byobServerPool")
                .whereEqualTo("active", true)
                .whereEqualTo("autoAssignNewUsers", true)
                .get()
                .await()
            com.bukukredit.bukukredit.data.model.ByobPoolServer.sortByFillPriority(
                snap.toObjects(
                    com.bukukredit.bukukredit.data.model.ByobPoolServer::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).filter { it.isReadyForAutoAssign() }
            )
        }.getOrDefault(emptyList())
    }

    suspend fun upsertByobPoolServer(
        rawConfig: TenantFirebaseBackendConfig,
        active: Boolean = true,
        autoAssignNewUsers: Boolean = true,
        firebasePlan: String = com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_SPARK,
        maxTenants: Int? = null,
        priorityOrder: Int? = null
    ): Result<com.bukukredit.bukukredit.data.model.ByobPoolServer> {
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super Admin Utama yang dapat mengatur Pool Server Otomatis BYOB."
            }
            val normalized = rawConfig.copy(enabled = true).validateForSave().getOrThrow()
            val poolId = normalized.projectId
            val docRef = db.collection("byobServerPool").document(poolId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val cleanPlan = if (firebasePlan.trim().equals(
                    com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_BLAZE,
                    ignoreCase = true
                )
            ) {
                com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_BLAZE
            } else {
                com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_SPARK
            }
            val resolvedMaxTenants = (maxTenants
                ?: existing?.getLong("maxTenants")?.toInt()
                ?: if (cleanPlan == com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_BLAZE) {
                    com.bukukredit.bukukredit.data.model.ByobPoolServer.DEFAULT_BLAZE_MAX_TENANTS
                } else {
                    com.bukukredit.bukukredit.data.model.ByobPoolServer.DEFAULT_SPARK_MAX_TENANTS
                }).coerceIn(1, 5000)
            val resolvedPriority = (priorityOrder
                ?: existing?.getLong("priorityOrder")?.toInt()
                ?: 1).coerceIn(1, 1000)
            val existingAssigned = (existing?.getLong("assignedTenantsCount")?.toInt() ?: 0).coerceAtLeast(0)

            val baseFields = mapOf(
                "firebaseBackendLabel" to normalized.label.ifBlank { poolId },
                "firebaseProjectId" to normalized.projectId,
                "firebaseApiKey" to normalized.apiKey,
                "firebaseApplicationId" to normalized.applicationId,
                "firebaseDatabaseId" to normalized.effectiveDatabaseId(),
                "firebaseWebClientId" to normalized.webClientId,
                "firebaseStorageBucket" to normalized.storageBucket,
                "firebaseGcmSenderId" to normalized.gcmSenderId,
                "firebaseAppCheckDebugToken" to normalized.appCheckDebugToken,
                "active" to active,
                "autoAssignNewUsers" to autoAssignNewUsers,
                "firebasePlan" to cleanPlan,
                "maxTenants" to resolvedMaxTenants,
                "assignedTenantsCount" to existingAssigned,
                "priorityOrder" to resolvedPriority,
                "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (existing != null && existing.exists()) {
                docRef.update(baseFields).await()
            } else {
                docRef.set(baseFields + ("createdAt" to FieldValue.serverTimestamp())).await()
            }

            // Propagate refreshed config (apiKey, webClientId, applicationId, label, etc.)
            // to every Super User license & staff route currently assigned to this Pool project
            // so repairing a Pool server heals all connected client devices immediately!
            val syncFields = mapOf(
                "firebaseBackendLabel" to normalized.label.ifBlank { poolId },
                "firebaseProjectId" to normalized.projectId,
                "firebaseApiKey" to normalized.apiKey,
                "firebaseApplicationId" to normalized.applicationId,
                "firebaseDatabaseId" to normalized.effectiveDatabaseId(),
                "firebaseWebClientId" to normalized.webClientId,
                "firebaseStorageBucket" to normalized.storageBucket,
                "firebaseGcmSenderId" to normalized.gcmSenderId,
                "firebaseAppCheckDebugToken" to normalized.appCheckDebugToken,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            runCatching {
                val matchingLicenses = db.collection("superUserLicenses")
                    .whereEqualTo("firebaseProjectId", normalized.projectId)
                    .get()
                    .await()
                matchingLicenses.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.update(doc.reference, syncFields) }
                    batch.commit().await()
                }
            }
            runCatching {
                val matchingRoutes = db.collection("tenantBackendRoutes")
                    .whereEqualTo("firebaseProjectId", normalized.projectId)
                    .get()
                    .await()
                matchingRoutes.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.update(doc.reference, syncFields) }
                    batch.commit().await()
                }
            }

            Result.success(
                com.bukukredit.bukukredit.data.model.ByobPoolServer(
                    id = poolId,
                    firebaseBackendLabel = normalized.label.ifBlank { poolId },
                    firebaseProjectId = normalized.projectId,
                    firebaseApiKey = normalized.apiKey,
                    firebaseApplicationId = normalized.applicationId,
                    firebaseDatabaseId = normalized.effectiveDatabaseId(),
                    firebaseWebClientId = normalized.webClientId,
                    firebaseStorageBucket = normalized.storageBucket,
                    firebaseGcmSenderId = normalized.gcmSenderId,
                    firebaseAppCheckDebugToken = normalized.appCheckDebugToken,
                    active = active,
                    autoAssignNewUsers = autoAssignNewUsers,
                    firebasePlan = cleanPlan,
                    maxTenants = resolvedMaxTenants,
                    assignedTenantsCount = existingAssigned,
                    priorityOrder = resolvedPriority
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "byobServerPool")
            Result.failure(e)
        }
    }

    suspend fun updateByobPoolServerCapacity(
        poolId: String,
        firebasePlan: String,
        maxTenants: Int,
        priorityOrder: Int,
        assignedTenantsCountOverride: Int? = null
    ): Result<Unit> {
        val cleanId = poolId.trim()
        return try {
            requireSignedInUid()
            require(StaffAuthConstants.isMasterGoogleAccount(currentEmailNormalized())) {
                "Hanya Super Admin Utama yang dapat mengatur kapasitas Pool BYOB."
            }
            val cleanPlan = if (firebasePlan.trim().equals(
                    com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_BLAZE,
                    ignoreCase = true
                )
            ) {
                com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_BLAZE
            } else {
                com.bukukredit.bukukredit.data.model.ByobPoolServer.PLAN_SPARK
            }
            val updateMap = linkedMapOf<String, Any>(
                "firebasePlan" to cleanPlan,
                "maxTenants" to maxTenants.coerceIn(1, 5000),
                "priorityOrder" to priorityOrder.coerceIn(1, 1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (assignedTenantsCountOverride != null) {
                updateMap["assignedTenantsCount"] = assignedTenantsCountOverride.coerceIn(0, 50_000)
            }
            db.collection("byobServerPool").document(cleanId).update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "byobServerPool/$cleanId")
            Result.failure(e)
        }
    }

    /**
     * Silently reconciles Firestore's `assignedTenantsCount` on each Pool server against the Master's
     * authoritative license list so future self-registering clients always see accurate fill counts
     * for automatic overflow from Pool #1 -> Pool #2 -> Pool #3.
     */
    suspend fun reconcileByobPoolAssignedCounts(
        updatesByPoolId: Map<String, Int>
    ): Result<Int> {
        if (updatesByPoolId.isEmpty()) return Result.success(0)
        return try {
            requireSignedInUid()
            if (!StaffAuthConstants.isMasterGoogleAccount(currentEmailNormalized())) {
                return Result.success(0)
            }
            val batch = db.batch()
            updatesByPoolId.forEach { (poolId, actualCount) ->
                val cleanId = poolId.trim()
                if (cleanId.isNotBlank()) {
                    val ref = db.collection("byobServerPool").document(cleanId)
                    batch.update(
                        ref,
                        mapOf(
                            "assignedTenantsCount" to actualCount.coerceIn(0, 50_000),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(updatesByPoolId.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "byobServerPool")
            Result.failure(e)
        }
    }

    suspend fun setByobPoolServerStatus(
        poolId: String,
        active: Boolean,
        autoAssignNewUsers: Boolean
    ): Result<Unit> {
        val cleanId = poolId.trim()
        return try {
            requireSignedInUid()
            require(StaffAuthConstants.isMasterGoogleAccount(currentEmailNormalized())) {
                "Hanya Super Admin Utama yang dapat mengubah status Pool BYOB."
            }
            db.collection("byobServerPool").document(cleanId).update(
                mapOf(
                    "active" to active,
                    "autoAssignNewUsers" to autoAssignNewUsers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "byobServerPool/$cleanId")
            Result.failure(e)
        }
    }

    suspend fun deleteByobPoolServer(poolId: String): Result<Unit> {
        val cleanId = poolId.trim()
        return try {
            requireSignedInUid()
            require(StaffAuthConstants.isMasterGoogleAccount(currentEmailNormalized())) {
                "Hanya Super Admin Utama yang dapat menghapus server dari Pool BYOB."
            }
            db.collection("byobServerPool").document(cleanId).delete().await()

            // Detach all Super User licenses that were pointing to this deleted Pool server
            val clearFields = mapOf(
                "firebaseBackendEnabled" to false,
                "firebaseBackendLabel" to "",
                "firebaseProjectId" to "",
                "firebaseApiKey" to "",
                "firebaseApplicationId" to "",
                "firebaseDatabaseId" to TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
                "firebaseWebClientId" to "",
                "firebaseStorageBucket" to "",
                "firebaseGcmSenderId" to "",
                "firebaseAppCheckDebugToken" to "",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            runCatching {
                val matchingLicenses = db.collection("superUserLicenses")
                    .whereEqualTo("firebaseProjectId", cleanId)
                    .get()
                    .await()
                matchingLicenses.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.update(doc.reference, clearFields) }
                    batch.commit().await()
                }
            }
            // Delete all staff routing records that pointed to this deleted Pool server
            runCatching {
                val matchingRoutes = db.collection("tenantBackendRoutes")
                    .whereEqualTo("firebaseProjectId", cleanId)
                    .get()
                    .await()
                matchingRoutes.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "byobServerPool/$cleanId")
            Result.failure(e)
        }
    }

    suspend fun bulkUpdateSuperUserFirebaseAppCheckToken(
        licenses: List<SuperUserLicense>,
        rawToken: String,
        onlyActive: Boolean
    ): Result<Int> {
        val cleanToken = rawToken.trim()
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat membagikan Token Firebase App Check ke semua Super User."
            }
            if (cleanToken.isNotEmpty()) {
                require(isValidAppCheckDebugUuid(cleanToken)) {
                    "Format token tidak valid. Gunakan UUID 36 karakter dari Firebase Console -> App Check -> Manage debug tokens (bukan Token FCM)."
                }
            }
            val now = System.currentTimeMillis()
            val targets = licenses.filter { lic ->
                lic.id.isNotBlank() && (!onlyActive || lic.isUsable(now))
            }
            if (targets.isEmpty()) return Result.success(0)
            var updated = 0
            targets.forEach { lic ->
                db.collection("superUserLicenses").document(lic.id).update(
                    mapOf(
                        "firebaseAppCheckDebugToken" to cleanToken,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                updated++
            }
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "superUserLicenses")
            Result.failure(e)
        }
    }

    suspend fun extendSuperUserLicenseDays(
        license: SuperUserLicense,
        addDays: Int
    ): Result<Long> {
        val path = "superUserLicenses/${license.id}"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat menambah waktu Super User."
            }
            val safeAdd = addDays.coerceIn(1, 3650)
            val now = System.currentTimeMillis()
            val newExpiry = StaffAuthConstants.computeExtendedExpiryMillis(
                currentExpiresAtMillis = license.expiresAtMillis,
                addDays = safeAdd,
                nowMillis = now
            )
            val newDurationDays = ((newExpiry - now) / StaffAuthConstants.MILLIS_PER_DAY)
                .toInt()
                .coerceIn(1, 3650)
            db.collection("superUserLicenses").document(license.id).update(
                mapOf(
                    "durationDays" to newDurationDays,
                    "expiresAtMillis" to newExpiry,
                    "active" to true,
                    "suspendReason" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(newExpiry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adjustSuperUserLicenseExpiry(
        licenseId: String,
        newExpiresAtMillis: Long,
        newDurationDays: Int,
        active: Boolean
    ): Result<Long> {
        val path = "superUserLicenses/$licenseId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengatur masa aktif Super User."
            }
            val safeExpiry = newExpiresAtMillis.coerceAtLeast(1L)
            val safeDays = newDurationDays.coerceIn(1, 3650)
            db.collection("superUserLicenses").document(licenseId).update(
                mapOf(
                    "durationDays" to safeDays,
                    "expiresAtMillis" to safeExpiry,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(safeExpiry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun resetSuperUserLicensePassword(
        licenseId: String,
        newPasswordPlain: String
    ): Result<Unit> {
        val path = "superUserLicenses/$licenseId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mereset sandi Super User."
            }
            require(newPasswordPlain.length >= 4) { "Sandi baru minimal 4 karakter." }
            db.collection("superUserLicenses").document(licenseId).update(
                mapOf(
                    "passwordHash" to StaffAuthConstants.sha256(newPasswordPlain),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleSuperUserLicenseActive(
        licenseId: String,
        active: Boolean,
        suspendReason: String = ""
    ): Result<Unit> {
        val path = "superUserLicenses/$licenseId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengubah status Super User."
            }
            val cleanReason = if (active) "" else suspendReason.trim().take(200)
            db.collection("superUserLicenses").document(licenseId).update(
                mapOf(
                    "active" to active,
                    "suspendReason" to cleanReason,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun bulkExtendSuperUserLicenses(
        licenses: List<SuperUserLicense>,
        addDays: Int
    ): Result<Int> {
        val path = "superUserLicenses"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama yang dapat melakukan perpanjangan massal."
            }
            val safeAdd = addDays.coerceIn(1, 3650)
            val targets = licenses.filter { it.id.isNotBlank() }
            if (targets.isEmpty()) return Result.success(0)
            val now = System.currentTimeMillis()
            targets.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { lic ->
                    val newExpiry = StaffAuthConstants.computeExtendedExpiryMillis(
                        currentExpiresAtMillis = lic.expiresAtMillis,
                        addDays = safeAdd,
                        nowMillis = now
                    )
                    val newDurationDays = ((newExpiry - now) / StaffAuthConstants.MILLIS_PER_DAY)
                        .toInt()
                        .coerceIn(1, 3650)
                    val ref = db.collection("superUserLicenses").document(lic.id)
                    batch.update(
                        ref,
                        mapOf(
                            "durationDays" to newDurationDays,
                            "expiresAtMillis" to newExpiry,
                            "active" to true,
                            "suspendReason" to "",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(targets.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun bulkDeactivateExpiredSuperUsers(licenses: List<SuperUserLicense>): Result<Int> {
        val path = "superUserLicenses"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama yang dapat menonaktifkan akun habis massal."
            }
            val now = System.currentTimeMillis()
            val targets = licenses.filter { it.id.isNotBlank() && it.active && it.isExpired(now) }
            if (targets.isEmpty()) return Result.success(0)
            targets.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { lic ->
                    val ref = db.collection("superUserLicenses").document(lic.id)
                    batch.update(
                        ref,
                        mapOf(
                            "active" to false,
                            "suspendReason" to "Dinonaktifkan otomatis karena masa aktif habis.",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(targets.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    data class SuperUserDatabaseWipeSummary(
        val deletedMasterDocs: Int,
        val discoveredUids: Set<String>
    )

    private suspend fun deleteDocRefsInChunks(
        refs: List<com.google.firebase.firestore.DocumentReference>
    ): Int {
        if (refs.isEmpty()) return 0
        var count = 0
        refs.distinctBy { it.path }.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { ref -> batch.delete(ref) }
            batch.commit().await()
            count += chunk.size
        }
        return count
    }

    /**
     * Tahap 1: Permanently deletes a Super User license AND wipes 100% of their data from Master
     * Firestore (workspace `users/{uid}` + all 15 subcollections, `onlineStoreDirectory/{uid}`,
     * `authorizedOperators`, `tenantBackendRoutes`, `workspaceInvites`, `superUserRequests`,
     * `superUserRenewalRequests`, `superUserChats`, and `sharedBadDebtCustomers`).
     *
     * Hard-guarded so Master Owner (`saputragadel@gmail.com`) and Master Owner's own UID can NEVER be deleted.
     */
    suspend fun deleteSuperUserLicenseAndAllMasterData(
        licenseId: String,
        targetEmailRaw: String,
        assignedPoolProjectId: String = ""
    ): Result<SuperUserDatabaseWipeSummary> {
        val path = "superUserLicenses/$licenseId"
        return try {
            val selfUid = requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat menghapus Super User."
            }
            val cleanEmail = targetEmailRaw.trim().lowercase()
            require(!StaffAuthConstants.isMasterGoogleAccount(cleanEmail)) {
                "Akun Super Admin Utama tidak boleh dihapus."
            }

            var deletedDocs = 0
            val discoveredUids = LinkedHashSet<String>()

            // 1. Delete license document itself
            runCatching {
                db.collection("superUserLicenses").document(licenseId).delete().await()
                deletedDocs++
            }

            // 2. Delete staff routing records & personal routing record
            val refsToDelete = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            if (cleanEmail.contains("@")) {
                runCatching {
                    val ownRoutes = db.collection("tenantBackendRoutes")
                        .whereEqualTo("ownerEmail", cleanEmail)
                        .get()
                        .await()
                    ownRoutes.documents.forEach { refsToDelete.add(it.reference) }
                }
                refsToDelete.add(db.collection("tenantBackendRoutes").document(licenseId))

                runCatching {
                    val reqs = db.collection("superUserRequests")
                        .whereEqualTo("email", cleanEmail)
                        .get()
                        .await()
                    reqs.documents.forEach {
                        val reqUid = it.getString("requesterUid").orEmpty().trim()
                        if (reqUid.isNotBlank() && reqUid != selfUid) discoveredUids.add(reqUid)
                        refsToDelete.add(it.reference)
                    }
                }
                runCatching {
                    val renewals = db.collection("superUserRenewalRequests")
                        .whereEqualTo("email", cleanEmail)
                        .get()
                        .await()
                    renewals.documents.forEach {
                        val rUid = it.getString("requesterUid").orEmpty().trim()
                        if (rUid.isNotBlank() && rUid != selfUid) discoveredUids.add(rUid)
                        refsToDelete.add(it.reference)
                    }
                }
                runCatching {
                    val chatsByParticipant = db.collection("superUserChats")
                        .whereEqualTo("participantEmail", cleanEmail)
                        .get()
                        .await()
                    chatsByParticipant.documents.forEach { refsToDelete.add(it.reference) }
                }
                runCatching {
                    val chatsBySuper = db.collection("superUserChats")
                        .whereEqualTo("superUserEmail", cleanEmail)
                        .get()
                        .await()
                    chatsBySuper.documents.forEach { refsToDelete.add(it.reference) }
                }
                runCatching {
                    val invitesBy = db.collection("workspaceInvites")
                        .whereEqualTo("invitedByEmail", cleanEmail)
                        .get()
                        .await()
                    invitesBy.documents.forEach { refsToDelete.add(it.reference) }
                }
                runCatching {
                    val invitesTo = db.collection("workspaceInvites")
                        .whereEqualTo("targetEmail", cleanEmail)
                        .get()
                        .await()
                    invitesTo.documents.forEach { refsToDelete.add(it.reference) }
                }
                runCatching {
                    val opsByEmail = db.collection("authorizedOperators")
                        .whereEqualTo("email", cleanEmail)
                        .get()
                        .await()
                    opsByEmail.documents.forEach { doc ->
                        if (doc.id.isNotBlank() && doc.id != selfUid) discoveredUids.add(doc.id)
                        refsToDelete.add(doc.reference)
                    }
                }
                runCatching {
                    val opsByProof = db.collection("authorizedOperators")
                        .whereEqualTo("proofId", licenseId)
                        .get()
                        .await()
                    opsByProof.documents.forEach { doc ->
                        if (doc.id.isNotBlank() && doc.id != selfUid) discoveredUids.add(doc.id)
                        refsToDelete.add(doc.reference)
                    }
                }
                runCatching {
                    val userDocs = db.collection("users")
                        .whereEqualTo("email", cleanEmail)
                        .get()
                        .await()
                    userDocs.documents.forEach { doc ->
                        if (doc.id.isNotBlank() && doc.id != selfUid) discoveredUids.add(doc.id)
                    }
                }
            }

            deletedDocs += runCatching { deleteDocRefsInChunks(refsToDelete) }.getOrDefault(0)

            // 3. Wipe every discovered `users/{uid}` workspace + ALL 15 subcollections + directory
            for (targetUid in discoveredUids) {
                if (targetUid.isBlank() || targetUid == selfUid) continue
                val userDocRef = db.collection("users").document(targetUid)
                for (subName in FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS) {
                    runCatching {
                        while (true) {
                            val subSnap = userDocRef.collection(subName).limit(400).get().await()
                            if (subSnap.isEmpty) break
                            deletedDocs += deleteDocRefsInChunks(subSnap.documents.map { it.reference })
                            if (subSnap.size() < 400) break
                        }
                    }
                }
                runCatching {
                    val badDebts = db.collection("sharedBadDebtCustomers")
                        .whereEqualTo("workspaceId", targetUid)
                        .get()
                        .await()
                    deletedDocs += deleteDocRefsInChunks(badDebts.documents.map { it.reference })
                }
                runCatching {
                    db.collection("onlineStoreDirectory").document(targetUid).delete().await()
                    deletedDocs++
                }
                runCatching {
                    userDocRef.delete().await()
                    deletedDocs++
                }
            }

            // 4. Decrement assignedTenantsCount on Pool server if applicable
            val cleanPoolPid = assignedPoolProjectId.trim()
            if (cleanPoolPid.isNotBlank()) {
                runCatching {
                    val poolRef = db.collection("byobServerPool").document(cleanPoolPid)
                    val snap = poolRef.get().await()
                    if (snap.exists()) {
                        val cur = (snap.getLong("assignedTenantsCount") ?: 0L).coerceAtLeast(0L)
                        poolRef.update(
                            mapOf(
                                "assignedTenantsCount" to (cur - 1L).coerceAtLeast(0L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }

            Result.success(
                SuperUserDatabaseWipeSummary(
                    deletedMasterDocs = deletedDocs,
                    discoveredUids = discoveredUids
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSuperUserLicense(licenseId: String): Result<Unit> {
        val path = "superUserLicenses/$licenseId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat menghapus Super User."
            }
            val existing = runCatching { db.collection("superUserLicenses").document(licenseId).get().await() }.getOrNull()
            val email = existing?.getString("email").orEmpty()
            val poolPid = existing?.getString("firebaseProjectId").orEmpty()
            if (email.isNotBlank()) {
                deleteSuperUserLicenseAndAllMasterData(
                    licenseId = licenseId,
                    targetEmailRaw = email,
                    assignedPoolProjectId = poolPid
                ).map { Unit }
            } else {
                db.collection("superUserLicenses").document(licenseId).delete().await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Super User Registration Requests (Login Form -> Master Owner saputragadel@gmail.com) ---

    fun observeAllSuperUserRequests(isMasterOwner: Boolean, forceRefresh: Boolean = false): Flow<List<SuperUserRegistrationRequest>> {
        if (!isMasterOwner) return flowOf(emptyList())
        return flow {
            val uid = requireSignedInUid()
            val path = "superUserRequests"
            val query = db.collection("superUserRequests").limit(MASTER_LIST_LIMIT)
            val sortRequests: (List<SuperUserRegistrationRequest>) -> List<SuperUserRegistrationRequest> = { list ->
                list.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            emitAll(
                query.snapshots()
                    .map { snap ->
                        lastMasterRequestsFetchMs = System.currentTimeMillis()
                        snap.toObjects(
                            SuperUserRegistrationRequest::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).let(sortRequests)
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = query,
                        modelClass = SuperUserRegistrationRequest::class.java,
                        postProcess = sortRequests
                    )
            )
        }
    }

    fun observeOwnSuperUserRequests(
        personalUid: String,
        isMasterOwner: Boolean
    ): Flow<List<SuperUserRegistrationRequest>> {
        if (isMasterOwner || personalUid.isBlank()) return flowOf(emptyList())
        return flow {
            val uid = requireSignedInUid()
            check(uid == personalUid)
            val path = "superUserRequests"
            val query = db.collection("superUserRequests").whereEqualTo("requesterUid", uid)
            emitAll(
                query.snapshots()
                    .map { snap ->
                        snap.toObjects(
                            SuperUserRegistrationRequest::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = query,
                        modelClass = SuperUserRegistrationRequest::class.java,
                        postProcess = { list -> list.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
                    )
            )
        }
    }

    suspend fun submitSuperUserRequest(
        emailInput: String,
        displayName: String,
        passwordPlain: String,
        requestedDays: Int,
        whatsappNumber: String,
        dedicatedByobConfig: TenantFirebaseBackendConfig? = null
    ): Result<Unit> {
        val path = "superUserLicenses"
        return try {
            val uid = requireSignedInUid()
            val signedInEmail = currentEmailNormalized()
            val cleanInputEmail = emailInput.trim().lowercase()
            require(signedInEmail.contains("@") && signedInEmail.length >= 3) {
                "Email akun Google aktif tidak ditemukan."
            }
            require(!StaffAuthConstants.isMasterGoogleAccount(signedInEmail)) {
                "Akun admin utama sudah aktif permanen dan tidak perlu mendaftar."
            }
            require(cleanInputEmail.isEmpty() || cleanInputEmail == signedInEmail) {
                "Email pendaftaran harus sama dengan akun Google yang sedang login ($signedInEmail)."
            }
            val cleanName = displayName.trim().take(80)
            require(cleanName.isNotEmpty()) { "Nama wajib diisi." }
            require(passwordPlain.length >= 4) { "Sandi minimal 4 karakter." }
            val trialDays = StaffAuthConstants.AUTO_TRIAL_SUPER_USER_DAYS
            val cleanWa = whatsappNumber.trim().take(30)
            require(cleanWa.length >= 4) { "Nomor WhatsApp wajib diisi dengan benar." }

            val now = System.currentTimeMillis()
            val licenseDocId = StaffAuthConstants.licenseDocumentIdForEmail(signedInEmail)
            val licenseRef = db.collection("superUserLicenses").document(licenseDocId)
            val existingLicSnap = runCatching { licenseRef.get().await() }.getOrNull()
            if (existingLicSnap != null && existingLicSnap.exists()) {
                val isActive = existingLicSnap.getBoolean("active") ?: false
                val expiresAt = (existingLicSnap.get("expiresAtMillis") as? Number)?.toLong() ?: 0L
                val reason = existingLicSnap.getString("suspendReason").orEmpty().trim()
                if (!isActive) {
                    throw IllegalStateException(
                        if (reason.isNotEmpty()) {
                            "Akun ini diblokir oleh Super User Utama: $reason"
                        } else {
                            "Akun ini diblokir oleh Super User Utama. Hubungi ${StaffAuthConstants.SUPER_USER_ID}."
                        }
                    )
                }
                if (expiresAt > now) {
                    return Result.success(Unit)
                }
                throw IllegalStateException(
                    "Masa aktif uji coba 7 hari untuk akun ini sudah berakhir. Silakan ajukan perpanjangan sewa."
                )
            }

            // Bersihkan sisa pengajuan PENDING lama milik akun yang sama jika ada
            runCatching {
                val existingPending = db.collection("superUserRequests")
                    .whereEqualTo("requesterUid", uid)
                    .get()
                    .await()
                val stalePendingDocs = existingPending.documents.filter { doc ->
                    doc.getString("status").equals(SuperUserRequestStatus.PENDING.name, ignoreCase = true)
                }
                if (stalePendingDocs.isNotEmpty()) {
                    val cleanupBatch = db.batch()
                    stalePendingDocs.forEach { cleanupBatch.delete(it.reference) }
                    cleanupBatch.commit().await()
                }
            }

            val passwordHash = StaffAuthConstants.sha256(passwordPlain)
            val expiresAtMillis = now + trialDays.toLong() * StaffAuthConstants.MILLIS_PER_DAY
            val reqRef = db.collection("superUserRequests").document()

            // Zero-Touch BYOB: prefer brand-new dedicated project if provided, otherwise automatically
            // pick an active Master-approved Auto-BYOB Pool Server (works 100% with ZERO client OAuth
            // even while Google Cloud OAuth status is still Testing / not Public).
            val validatedDedicatedByob = dedicatedByobConfig
                ?.copy(
                    enabled = true,
                    databaseId = TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
                    appCheckDebugToken = ""
                )
                ?.validateForSave()
                ?.getOrNull()
                ?.takeIf { AutoByobRegistrationOrchestrator.isAllowedClientByobProjectId(it.projectId) }

            val matchedPoolServer = if (validatedDedicatedByob == null) {
                val activePool = fetchActiveAutoAssignByobPool()
                com.bukukredit.bukukredit.data.model.ByobPoolServer.pickForEmail(signedInEmail, activePool)
            } else {
                null
            }

            val licensePayload = linkedMapOf<String, Any>(
                "email" to signedInEmail.take(120),
                "displayName" to cleanName,
                "passwordHash" to passwordHash,
                "phone" to cleanWa,
                "notes" to when {
                    validatedDedicatedByob != null ->
                        "Aktif otomatis $trialDays hari • Server pribadi (${validatedDedicatedByob.projectId})"
                    matchedPoolServer != null ->
                        "Aktif otomatis $trialDays hari • Auto-BYOB (${matchedPoolServer.firebaseProjectId})"
                    else ->
                        "Aktif otomatis $trialDays hari dari pendaftaran Super User"
                },
                "durationDays" to trialDays,
                "expiresAtMillis" to expiresAtMillis,
                "active" to true,
                "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                "allowedAppMode" to StaffAllowedAppMode.BOTH.name,
                "maxStaffAccounts" to 0,
                "canExportBackup" to true,
                "canUseCalculator" to true,
                "suspendReason" to "",
                "adminTag" to "AUTO-7H",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (validatedDedicatedByob != null) {
                licensePayload["firebaseBackendEnabled"] = true
                licensePayload["firebaseBackendLabel"] = validatedDedicatedByob.label.ifBlank { cleanName }.take(80)
                licensePayload["firebaseProjectId"] = validatedDedicatedByob.projectId
                licensePayload["firebaseApiKey"] = validatedDedicatedByob.apiKey
                licensePayload["firebaseApplicationId"] = validatedDedicatedByob.applicationId
                licensePayload["firebaseDatabaseId"] = TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID
                licensePayload["firebaseWebClientId"] = validatedDedicatedByob.webClientId
                licensePayload["firebaseStorageBucket"] = validatedDedicatedByob.storageBucket
                licensePayload["firebaseGcmSenderId"] = validatedDedicatedByob.gcmSenderId
                licensePayload["firebaseAppCheckDebugToken"] = ""
            } else if (matchedPoolServer != null) {
                licensePayload["firebaseBackendEnabled"] = true
                licensePayload["firebaseBackendLabel"] = matchedPoolServer.firebaseBackendLabel
                licensePayload["firebaseProjectId"] = matchedPoolServer.firebaseProjectId
                licensePayload["firebaseApiKey"] = matchedPoolServer.firebaseApiKey
                licensePayload["firebaseApplicationId"] = matchedPoolServer.firebaseApplicationId
                licensePayload["firebaseDatabaseId"] = matchedPoolServer.firebaseDatabaseId.ifBlank {
                    TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID
                }
                licensePayload["firebaseWebClientId"] = matchedPoolServer.firebaseWebClientId
                licensePayload["firebaseStorageBucket"] = matchedPoolServer.firebaseStorageBucket
                licensePayload["firebaseGcmSenderId"] = matchedPoolServer.firebaseGcmSenderId
                licensePayload["firebaseAppCheckDebugToken"] = matchedPoolServer.firebaseAppCheckDebugToken
            }

            val batch = db.batch()
            batch.set(licenseRef, licensePayload)
            batch.set(
                reqRef,
                mapOf(
                    "requesterUid" to uid,
                    "email" to signedInEmail.take(120),
                    "displayName" to cleanName,
                    "passwordHash" to passwordHash,
                    "requestedDays" to trialDays,
                    "whatsappNumber" to cleanWa,
                    "status" to SuperUserRequestStatus.APPROVED.name,
                    "reviewedByEmail" to "AUTO_7D",
                    "reviewedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            if (matchedPoolServer != null) {
                runCatching {
                    db.collection("byobServerPool")
                        .document(matchedPoolServer.firebaseProjectId)
                        .update(
                            mapOf(
                                "assignedTenantsCount" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Automatically converts any legacy PENDING registration requests in Firestore into real
     * 7-day `superUserLicenses/{emailHash}` documents and marks the registration log as APPROVED
     * (or REJECTED if an existing license is already blocked) — zero manual approval required.
     */
    suspend fun autoMaterializeLegacyPendingRegistrations(
        pendingRequests: List<SuperUserRegistrationRequest>
    ): Int {
        if (pendingRequests.isEmpty()) return 0
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            if (!StaffAuthConstants.isMasterGoogleAccount(selfEmail)) return 0
            val now = System.currentTimeMillis()
            var processed = 0
            for (req in pendingRequests) {
                val cleanEmail = req.email.trim().lowercase().take(120)
                if (cleanEmail.length < 3 || !cleanEmail.contains("@") || StaffAuthConstants.isMasterGoogleAccount(cleanEmail)) {
                    continue
                }
                val licenseDocId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
                val licenseRef = db.collection("superUserLicenses").document(licenseDocId)
                val existingLicSnap = runCatching { licenseRef.get().await() }.getOrNull()
                val reqRef = if (req.id.isNotBlank()) db.collection("superUserRequests").document(req.id) else null
                val existingReqSnap = reqRef?.let { runCatching { it.get().await() }.getOrNull() }

                val batch = db.batch()
                var hasWrites = false
                val targetStatus: String
                if (existingLicSnap != null && existingLicSnap.exists()) {
                    val isActive = existingLicSnap.getBoolean("active") ?: false
                    targetStatus = if (isActive) {
                        SuperUserRequestStatus.APPROVED.name
                    } else {
                        SuperUserRequestStatus.REJECTED.name
                    }
                } else {
                    val trialDays = StaffAuthConstants.AUTO_TRIAL_SUPER_USER_DAYS
                    val createdMs = req.createdAt?.toDate()?.time?.takeIf { it > 0L } ?: now
                    val autoExpiry = (createdMs + trialDays.toLong() * StaffAuthConstants.MILLIS_PER_DAY)
                        .coerceAtLeast(now + 60_000L)
                    val legacyLicensePayload = linkedMapOf<String, Any>(
                        "email" to cleanEmail,
                        "displayName" to req.displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(80),
                        "passwordHash" to req.passwordHash.take(128),
                        "phone" to req.whatsappNumber.trim().take(30),
                        "notes" to "Aktif otomatis $trialDays hari dari pendaftaran Super User",
                        "durationDays" to trialDays,
                        "expiresAtMillis" to autoExpiry,
                        "active" to true,
                        "allowedAppMode" to StaffAllowedAppMode.BOTH.name,
                        "maxStaffAccounts" to 0,
                        "canExportBackup" to true,
                        "canUseCalculator" to true,
                        "suspendReason" to "",
                        "adminTag" to "AUTO-7H",
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    batch.set(licenseRef, legacyLicensePayload)
                    hasWrites = true
                    targetStatus = SuperUserRequestStatus.APPROVED.name
                }

                if (reqRef != null && existingReqSnap != null && existingReqSnap.exists() &&
                    existingReqSnap.getString("status").equals(SuperUserRequestStatus.PENDING.name, ignoreCase = true)
                ) {
                    batch.update(
                        reqRef,
                        mapOf(
                            "status" to targetStatus,
                            "reviewedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                            "reviewedAtMillis" to now,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    hasWrites = true
                }

                if (hasWrites) {
                    runCatching { batch.commit().await() }.onSuccess { processed++ }
                }
            }
            processed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0
        }
    }

    suspend fun approveSuperUserRequest(
        request: SuperUserRegistrationRequest,
        overrideDays: Int? = null,
        allowedAppMode: StaffAllowedAppMode = StaffAllowedAppMode.BOTH,
        maxStaffAccounts: Int = 0,
        canExportBackup: Boolean = true,
        canUseCalculator: Boolean = true,
        adminTag: String = "",
        adminNotes: String = ""
    ): Result<Long> {
        val cleanEmail = request.email.trim().lowercase().take(120)
        val licenseDocId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val path = "superUserRequests/${request.id}"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengaktifkan lisensi Super User."
            }
            val grantedDays = (overrideDays ?: request.requestedDays).coerceIn(1, 3650)
            val safeMaxStaff = maxStaffAccounts.coerceIn(0, 500)
            val cleanTag = adminTag.trim().take(40)
            val defaultNote = "Diaktifkan oleh Super User Utama ($grantedDays hari)"
            val finalNotes = adminNotes.trim().ifBlank { defaultNote }.take(200)
            val now = System.currentTimeMillis()
            val licenseRef = db.collection("superUserLicenses").document(licenseDocId)
            val existingLicenseSnap = licenseRef.get().await()
            val existingExpiry = if (existingLicenseSnap.exists()) {
                (existingLicenseSnap.get("expiresAtMillis") as? Number)?.toLong() ?: 0L
            } else 0L
            val newExpiry = StaffAuthConstants.computeExtendedExpiryMillis(
                currentExpiresAtMillis = existingExpiry,
                addDays = grantedDays,
                nowMillis = now
            )
            val effectiveDurationDays = ((newExpiry - now) / StaffAuthConstants.MILLIS_PER_DAY)
                .toInt()
                .coerceIn(1, 3650)

            val batch = db.batch()
            if (existingLicenseSnap.exists()) {
                batch.update(
                    licenseRef,
                    mapOf(
                        "displayName" to request.displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(80),
                        "passwordHash" to request.passwordHash.take(128),
                        "phone" to request.whatsappNumber.trim().take(30),
                        "notes" to finalNotes,
                        "durationDays" to effectiveDurationDays,
                        "expiresAtMillis" to newExpiry,
                        "active" to true,
                        "allowedAppMode" to allowedAppMode.name,
                        "maxStaffAccounts" to safeMaxStaff,
                        "canExportBackup" to canExportBackup,
                        "canUseCalculator" to canUseCalculator,
                        "suspendReason" to "",
                        "adminTag" to cleanTag,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    licenseRef,
                    mapOf(
                        "email" to cleanEmail,
                        "displayName" to request.displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(80),
                        "passwordHash" to request.passwordHash.take(128),
                        "phone" to request.whatsappNumber.trim().take(30),
                        "notes" to finalNotes,
                        "durationDays" to grantedDays,
                        "expiresAtMillis" to newExpiry,
                        "active" to true,
                        "allowedAppMode" to allowedAppMode.name,
                        "maxStaffAccounts" to safeMaxStaff,
                        "canExportBackup" to canExportBackup,
                        "canUseCalculator" to canUseCalculator,
                        "suspendReason" to "",
                        "adminTag" to cleanTag,
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (request.id.isNotBlank()) {
                val reqRef = db.collection("superUserRequests").document(request.id)
                val existingReqSnap = runCatching { reqRef.get().await() }.getOrNull()
                if (existingReqSnap != null && existingReqSnap.exists() &&
                    !existingReqSnap.getString("status").equals(SuperUserRequestStatus.APPROVED.name, ignoreCase = true)
                ) {
                    batch.update(
                        reqRef,
                        mapOf(
                            "status" to SuperUserRequestStatus.APPROVED.name,
                            "reviewedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                            "reviewedAtMillis" to now,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(newExpiry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun rejectSuperUserRequest(requestId: String): Result<Unit> {
        val path = "superUserRequests/$requestId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat memblokir pendaftaran Super User."
            }
            db.collection("superUserRequests").document(requestId).update(
                mapOf(
                    "status" to SuperUserRequestStatus.REJECTED.name,
                    "reviewedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                    "reviewedAtMillis" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Blocks a newly registered (auto-active 7-day) Super User immediately by BOTH marking the
     * registration request as REJECTED and writing an inactive (`active = false`) license document
     * under `superUserLicenses/{emailHash}` so they cannot re-register to bypass the block.
     */
    suspend fun blockSuperUserRequest(
        request: SuperUserRegistrationRequest,
        reason: String = ""
    ): Result<Unit> {
        val cleanEmail = request.email.trim().lowercase().take(120)
        val licenseDocId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val path = "superUserRequests/${request.id}"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat memblokir Super User."
            }
            val now = System.currentTimeMillis()
            val cleanReason = reason.trim().ifBlank { "Akses diblokir oleh Super User Utama" }.take(200)
            val licenseRef = db.collection("superUserLicenses").document(licenseDocId)
            val existingLicSnap = licenseRef.get().await()
            val batch = db.batch()
            if (existingLicSnap.exists()) {
                batch.update(
                    licenseRef,
                    mapOf(
                        "active" to false,
                        "suspendReason" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                val createdMs = request.createdAt?.toDate()?.time?.takeIf { it > 0L } ?: now
                val autoExpiry = createdMs + StaffAuthConstants.AUTO_TRIAL_SUPER_USER_DAYS.toLong() * StaffAuthConstants.MILLIS_PER_DAY
                batch.set(
                    licenseRef,
                    mapOf(
                        "email" to cleanEmail,
                        "displayName" to request.displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(80),
                        "passwordHash" to request.passwordHash.take(128),
                        "phone" to request.whatsappNumber.trim().take(30),
                        "notes" to "Diblokir dari pendaftaran otomatis 7 hari",
                        "durationDays" to StaffAuthConstants.AUTO_TRIAL_SUPER_USER_DAYS,
                        "expiresAtMillis" to autoExpiry.coerceAtLeast(1L),
                        "active" to false,
                        "allowedAppMode" to StaffAllowedAppMode.BOTH.name,
                        "maxStaffAccounts" to 0,
                        "canExportBackup" to true,
                        "canUseCalculator" to true,
                        "suspendReason" to cleanReason,
                        "adminTag" to "DIBLOKIR",
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            if (request.id.isNotBlank()) {
                val reqRef = db.collection("superUserRequests").document(request.id)
                val existingReqSnap = runCatching { reqRef.get().await() }.getOrNull()
                if (existingReqSnap != null && existingReqSnap.exists() &&
                    !existingReqSnap.getString("status").equals(SuperUserRequestStatus.REJECTED.name, ignoreCase = true)
                ) {
                    batch.update(
                        reqRef,
                        mapOf(
                            "status" to SuperUserRequestStatus.REJECTED.name,
                            "reviewedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                            "reviewedAtMillis" to now,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSuperUserRegistrationRequest(requestId: String): Result<Unit> {
        val path = "superUserRequests/$requestId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya admin utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat menghapus riwayat pendaftaran."
            }
            require(requestId.isNotBlank()) { "ID pendaftaran tidak valid." }
            db.collection("superUserRequests").document(requestId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Super User Chat (Master-Only Broadcast & Direct Chat with All Super Users) ---

    fun observeSuperUserChats(
        isMasterOwner: Boolean,
        currentEmail: String
    ): Flow<List<SuperUserChatMessage>> {
        val cleanEmail = currentEmail.trim().lowercase()
        if (!isMasterOwner && (cleanEmail.length < 3 || !cleanEmail.contains("@"))) {
            return flowOf(emptyList())
        }
        return flow {
            val uid = requireSignedInUid()
            val path = "superUserChats"
            if (isMasterOwner) {
                val query = db.collection("superUserChats")
                    .orderBy("sentAtMillis", Query.Direction.DESCENDING)
                    .limit(MASTER_LIST_LIMIT)
                val sortChats: (List<SuperUserChatMessage>) -> List<SuperUserChatMessage> = { list ->
                    list.sortedBy { it.effectiveTimestampMillis() }
                }
                emitAll(
                    observeRealtimeChatQuery(
                        uid = uid,
                        path = path,
                        query = query,
                        postProcess = sortChats
                    )
                )
            } else {
                val broadcastQuery = db.collection("superUserChats")
                    .whereArrayContains("visibleToEmails", StaffAuthConstants.SUPER_USER_CHAT_ALL)
                val broadcastFlow = observeRealtimeChatQuery(
                    uid = uid,
                    path = path,
                    query = broadcastQuery
                )

                val directQuery = db.collection("superUserChats")
                    .whereArrayContains("visibleToEmails", cleanEmail)
                val directFlow = observeRealtimeChatQuery(
                    uid = uid,
                    path = path,
                    query = directQuery
                )

                emitAll(
                    combine(broadcastFlow, directFlow) { broadcasts, directs ->
                        (broadcasts + directs)
                            .associateBy { it.id }
                            .values
                            .sortedBy { it.effectiveTimestampMillis() }
                    }
                )
            }
        }
    }

    /**
     * Self-healing real-time Firestore snapshot stream for Super User Chat:
     * - Emits local persistent cache immediately if available for instant first paint.
     * - Streams live server snapshots continuously without terminating on transient network blips.
     * - Automatically reconnects with capped exponential backoff on recoverable errors.
     */
    private fun observeRealtimeChatQuery(
        uid: String,
        path: String,
        query: Query,
        postProcess: ((List<SuperUserChatMessage>) -> List<SuperUserChatMessage>)? = null
    ): Flow<List<SuperUserChatMessage>> = flow {
        var attempt = 0
        while (true) {
            var shouldRetry = false
            var shouldFallbackAndStop = false
            query.snapshots()
                .map { snap ->
                    attempt = 0
                    val items = snap.toObjects(
                        SuperUserChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    if (postProcess != null) postProcess(items) else items
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (com.bukukredit.bukukredit.service.OfflineAiConnectivity.isQuotaExhaustedError(error)) {
                        com.bukukredit.bukukredit.service.OfflineAiConnectivity.onFirestoreQuotaExhausted(db)
                        shouldFallbackAndStop = true
                    } else if (firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        shouldFallbackAndStop = true
                    } else {
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                        }
                        shouldRetry = auth.currentUser?.uid == uid
                    }
                    val cached = withTimeoutOrNull(250L) {
                        runCatching {
                            query.get(Source.CACHE).await()
                                .toObjects(
                                    SuperUserChatMessage::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )
                        }.getOrNull()
                    }.orEmpty()
                    emit(if (postProcess != null) postProcess(cached) else cached)
                }
                .collect { emit(it) }

            if (!shouldRetry || shouldFallbackAndStop) break
            attempt += 1
            val delayMs = when (attempt) {
                1 -> 1_500L
                2 -> 3_000L
                3 -> 6_000L
                else -> 12_000L
            }
            kotlinx.coroutines.delay(delayMs)
        }
    }

    suspend fun fetchSuperUserChatsFromServer(
        isMasterOwner: Boolean,
        currentEmail: String
    ): Result<List<SuperUserChatMessage>> {
        val cleanEmail = currentEmail.trim().lowercase()
        if (!isMasterOwner && (cleanEmail.length < 3 || !cleanEmail.contains("@"))) {
            return Result.success(emptyList())
        }
        val path = "superUserChats"
        return try {
            requireSignedInUid()
            if (isMasterOwner) {
                val snap = db.collection("superUserChats")
                    .orderBy("sentAtMillis", Query.Direction.DESCENDING)
                    .limit(MASTER_LIST_LIMIT)
                    .get(Source.SERVER)
                    .await()
                val sorted = snap.toObjects(
                    SuperUserChatMessage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedBy { it.effectiveTimestampMillis() }
                Result.success(sorted)
            } else {
                val broadcasts = db.collection("superUserChats")
                    .whereArrayContains("visibleToEmails", StaffAuthConstants.SUPER_USER_CHAT_ALL)
                    .get(Source.SERVER)
                    .await()
                    .toObjects(
                        SuperUserChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                val directs = db.collection("superUserChats")
                    .whereArrayContains("visibleToEmails", cleanEmail)
                    .get(Source.SERVER)
                    .await()
                    .toObjects(
                        SuperUserChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                val merged = (broadcasts + directs)
                    .associateBy { it.id }
                    .values
                    .sortedBy { it.effectiveTimestampMillis() }
                Result.success(merged)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun sendSuperUserChat(
        targetEmail: String,
        targetName: String,
        senderDisplayName: String,
        messageText: String,
        mediaType: ChatMediaType = ChatMediaType.NONE,
        mediaBase64: String = "",
        videoThumbBase64: String = "",
        mediaFileName: String = "",
        mediaDurationMs: Long = 0L,
        isAutoReply: Boolean = false,
        messageIdOverride: String? = null
    ): Result<Unit> {
        val path = "superUserChats"
        return try {
            val uid = requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(selfEmail.length >= 3 && selfEmail.contains("@")) {
                "Email akun Google tidak valid."
            }
            val cleanText = messageText.trim().take(1000)
            val cleanMediaBase64 = if (mediaType == ChatMediaType.NONE) "" else {
                com.bukukredit.bukukredit.data.local.HybridMediaVault
                    .resolvePointerForCloudSave(mediaBase64.trim()).take(700_000)
            }
            val cleanThumbBase64 = if (mediaType == ChatMediaType.VIDEO) {
                com.bukukredit.bukukredit.data.local.HybridMediaVault
                    .resolvePointerForCloudSave(videoThumbBase64.trim()).take(100_000)
            } else ""
            val cleanFileName = if (mediaType == ChatMediaType.NONE) "" else mediaFileName.trim().take(120)
            val safeDurationMs = if (mediaType == ChatMediaType.VIDEO) mediaDurationMs.coerceIn(0L, 3_600_000L) else 0L
            val hasMedia = mediaType != ChatMediaType.NONE && cleanMediaBase64.length >= 16
            require(cleanText.isNotEmpty() || hasMedia) { "Pesan atau media tidak boleh kosong." }

            val isMaster = StaffAuthConstants.isMasterGoogleAccount(selfEmail)
            val resolvedTargetEmail: String
            val resolvedTargetName: String
            val visibleTo: List<String>

            if (isMaster) {
                val rawTarget = targetEmail.trim()
                if (rawTarget.isEmpty() || rawTarget.equals(StaffAuthConstants.SUPER_USER_CHAT_ALL, ignoreCase = true)) {
                    resolvedTargetEmail = StaffAuthConstants.SUPER_USER_CHAT_ALL
                    resolvedTargetName = "Semua Super User"
                    visibleTo = listOf(StaffAuthConstants.SUPER_USER_ID, StaffAuthConstants.SUPER_USER_CHAT_ALL)
                } else {
                    val cleanTarget = rawTarget.lowercase().take(120)
                    require(cleanTarget.length >= 3 && cleanTarget.contains("@")) {
                        "Email Super User tujuan tidak valid."
                    }
                    resolvedTargetEmail = cleanTarget
                    resolvedTargetName = targetName.trim().ifEmpty { cleanTarget.substringBefore("@") }.take(80)
                    visibleTo = listOf(StaffAuthConstants.SUPER_USER_ID, cleanTarget)
                }
            } else {
                // Non-master Super Users can NEVER broadcast or message other Super Users — only private reply to master
                val requested = targetEmail.trim()
                require(
                    requested.isEmpty() ||
                        requested.equals(StaffAuthConstants.SUPER_USER_ID, ignoreCase = true)
                ) {
                    "Hanya Admin Utama yang dapat mengirim chat ke semua Super User."
                }
                resolvedTargetEmail = StaffAuthConstants.SUPER_USER_ID
                resolvedTargetName = "Admin Utama"
                visibleTo = listOf(StaffAuthConstants.SUPER_USER_ID, selfEmail)
            }

            val cleanSenderName = senderDisplayName.trim()
                .ifEmpty { if (isMaster) "Admin Utama" else selfEmail.substringBefore("@") }
                .take(80)
            val now = System.currentTimeMillis().coerceAtLeast(1L)

            val docRef = messageIdOverride?.trim()?.takeIf { it.isNotBlank() }?.let { customId ->
                db.collection("superUserChats").document(customId)
            } ?: db.collection("superUserChats").document()
            docRef.set(
                mapOf(
                    "senderUid" to uid,
                    "senderEmail" to selfEmail.take(120),
                    "senderName" to cleanSenderName,
                    "targetEmail" to resolvedTargetEmail,
                    "targetName" to resolvedTargetName,
                    "visibleToEmails" to visibleTo,
                    "messageText" to cleanText,
                    "mediaType" to (if (hasMedia) mediaType.name else ChatMediaType.NONE.name),
                    "mediaBase64" to cleanMediaBase64,
                    "videoThumbBase64" to cleanThumbBase64,
                    "mediaFileName" to cleanFileName,
                    "mediaDurationMs" to safeDurationMs,
                    "readByEmails" to emptyList<String>(),
                    "readAtMillis" to 0L,
                    "isAutoReply" to (isMaster && isAutoReply),
                    "sentAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markSuperUserChatsRead(messageIds: List<String>): Result<Unit> {
        val cleanIds = messageIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleanIds.isEmpty()) return Result.success(Unit)
        val path = "superUserChats"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            if (selfEmail.length < 3 || !selfEmail.contains("@")) return Result.success(Unit)
            val now = System.currentTimeMillis()
            cleanIds.chunked(300).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { msgId ->
                    val ref = db.collection("superUserChats").document(msgId)
                    batch.update(
                        ref,
                        mapOf(
                            "readByEmails" to FieldValue.arrayUnion(selfEmail),
                            "readAtMillis" to now,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSuperUserChat(messageId: String): Result<Unit> {
        val path = "superUserChats/$messageId"
        return try {
            requireSignedInUid()
            db.collection("superUserChats").document(messageId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Super User Rental Payment Settings & Extension Proof Submissions ---

    fun observeSuperUserBillingConfig(forceRefresh: Boolean = false): Flow<SuperUserBillingConfig?> = flow {
        val uid = requireSignedInUid()
        val path = "superUserBillingConfig/default"
        val docRef = db.collection("superUserBillingConfig").document("default")

        val cached = withTimeoutOrNull(400L) {
            runCatching {
                val snap = docRef.get(Source.CACHE).await()
                if (snap.exists()) {
                    snap.toObject(
                        SuperUserBillingConfig::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else null
            }.getOrNull()
        }
        emit(cached)

        val now = System.currentTimeMillis()
        val cacheExpired = forceRefresh ||
            cached == null ||
            lastBillingConfigFetchMs <= 0L ||
            (now - lastBillingConfigFetchMs) >= GLOBAL_BILLING_CONFIG_TTL_MS
        if (!cacheExpired) return@flow

        runCatching {
            val serverSnap = docRef.get(Source.SERVER).await()
            lastBillingConfigFetchMs = System.currentTimeMillis()
            if (serverSnap.exists()) {
                serverSnap.toObject(
                    SuperUserBillingConfig::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } else null
        }.onSuccess { serverValue ->
            emit(serverValue)
        }.onFailure { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            if (com.bukukredit.bukukredit.service.OfflineAiConnectivity.isQuotaExhaustedError(error)) {
                com.bukukredit.bukukredit.service.OfflineAiConnectivity.onFirestoreQuotaExhausted(db)
            }
            if (firestoreError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, path)
                }
            }
        }
    }

    suspend fun saveSuperUserBillingConfig(
        bankName: String,
        accountNumber: String,
        accountHolderName: String,
        otherPaymentMethods: String,
        priceNote: String,
        dailyPriceRupiah: Long,
        whatsappContact: String,
        qrisPhotoBase64: String
    ): Result<Unit> {
        val path = "superUserBillingConfig/default"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Admin Utama yang dapat mengubah pengaturan pembayaran sewa Super User."
            }
            val cleanBank = bankName.trim().take(80)
            val cleanAccNo = accountNumber.trim().take(60)
            val cleanHolder = accountHolderName.trim().take(80)
            val cleanOther = otherPaymentMethods.trim().take(600)
            val cleanPrice = priceNote.trim().take(600)
            val safeDailyPrice = dailyPriceRupiah.coerceIn(0L, 100_000_000L)
            val cleanWa = whatsappContact.trim().take(30)
            val cleanQris = com.bukukredit.bukukredit.data.local.HybridMediaVault
                .resolvePointerForCloudSave(qrisPhotoBase64).take(250_000)
            require(safeDailyPrice > 0L || cleanAccNo.isNotEmpty() || cleanOther.isNotEmpty() || cleanQris.isNotEmpty()) {
                "Isi minimal Harga Sewa Per Hari, Nomor Rekening, Metode Pembayaran Lainnya, atau Foto QRIS."
            }

            val docRef = db.collection("superUserBillingConfig").document("default")
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "bankName" to cleanBank,
                        "accountNumber" to cleanAccNo,
                        "accountHolderName" to cleanHolder,
                        "otherPaymentMethods" to cleanOther,
                        "priceNote" to cleanPrice,
                        "dailyPriceRupiah" to safeDailyPrice,
                        "whatsappContact" to cleanWa,
                        "qrisPhotoBase64" to cleanQris,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "bankName" to cleanBank,
                        "accountNumber" to cleanAccNo,
                        "accountHolderName" to cleanHolder,
                        "otherPaymentMethods" to cleanOther,
                        "priceNote" to cleanPrice,
                        "dailyPriceRupiah" to safeDailyPrice,
                        "whatsappContact" to cleanWa,
                        "qrisPhotoBase64" to cleanQris,
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveSuperUserGlobalControls(
        allowNewRegistrations: Boolean,
        defaultTrialDays: Int,
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        globalAnnouncement: String,
        expiryWarningDays: Int
    ): Result<Unit> {
        val path = "superUserBillingConfig/default"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Admin Utama yang dapat mengubah kebijakan global Super User."
            }
            val safeTrialDays = defaultTrialDays.coerceIn(1, 365)
            val safeWarningDays = expiryWarningDays.coerceIn(1, 30)
            val cleanMaintMsg = maintenanceMessage.trim().take(300)
            val cleanAnnouncement = globalAnnouncement.trim().take(400)
            val docRef = db.collection("superUserBillingConfig").document("default")
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "allowNewRegistrations" to allowNewRegistrations,
                        "defaultTrialDays" to safeTrialDays,
                        "maintenanceMode" to maintenanceMode,
                        "maintenanceMessage" to cleanMaintMsg,
                        "globalAnnouncement" to cleanAnnouncement,
                        "expiryWarningDays" to safeWarningDays,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "bankName" to "",
                        "accountNumber" to "",
                        "accountHolderName" to "",
                        "otherPaymentMethods" to "",
                        "priceNote" to "",
                        "dailyPriceRupiah" to 0L,
                        "whatsappContact" to "",
                        "qrisPhotoBase64" to "",
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "allowNewRegistrations" to allowNewRegistrations,
                        "defaultTrialDays" to safeTrialDays,
                        "maintenanceMode" to maintenanceMode,
                        "maintenanceMessage" to cleanMaintMsg,
                        "globalAnnouncement" to cleanAnnouncement,
                        "expiryWarningDays" to safeWarningDays,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveMasterAutoReplyConfig(
        enabled: Boolean,
        message: String
    ): Result<Unit> {
        val path = "superUserBillingConfig/default"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama yang dapat mengatur balas otomatis chat."
            }
            val cleanMsg = message.trim()
                .ifEmpty { SuperUserBillingConfig.DEFAULT_MASTER_AUTO_REPLY }
                .take(500)
            val docRef = db.collection("superUserBillingConfig").document("default")
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "autoReplyEnabled" to enabled,
                        "autoReplyMessage" to cleanMsg,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "bankName" to "",
                        "accountNumber" to "",
                        "accountHolderName" to "",
                        "otherPaymentMethods" to "",
                        "priceNote" to "",
                        "dailyPriceRupiah" to 0L,
                        "whatsappContact" to "",
                        "qrisPhotoBase64" to "",
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "autoReplyEnabled" to enabled,
                        "autoReplyMessage" to cleanMsg,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun approveSuperUserRenewalById(renewalId: String): Result<Long> {
        val path = "superUserRenewalRequests/$renewalId"
        return try {
            requireSignedInUid()
            val snap = db.collection("superUserRenewalRequests").document(renewalId).get().await()
            val req = snap.toObject(SuperUserRenewalRequest::class.java)
                ?: return Result.failure(IllegalStateException("Pengajuan perpanjangan tidak ditemukan."))
            if (req.statusEnum() != SuperUserRequestStatus.PENDING) {
                return Result.failure(IllegalStateException("Pengajuan ini sudah diproses sebelumnya."))
            }
            approveSuperUserRenewalRequest(req, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun approveSuperUserRequestById(requestId: String): Result<Long> {
        val path = "superUserRequests/$requestId"
        return try {
            requireSignedInUid()
            val snap = db.collection("superUserRequests").document(requestId).get().await()
            val req = snap.toObject(SuperUserRegistrationRequest::class.java)
                ?: return Result.failure(IllegalStateException("Pendaftaran Super User tidak ditemukan."))
            if (req.statusEnum() != SuperUserRequestStatus.PENDING) {
                return Result.failure(IllegalStateException("Pendaftaran ini sudah diproses sebelumnya."))
            }
            approveSuperUserRequest(req, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun extendSuperUserLicenseById(licenseId: String, addDays: Int = 30): Result<Long> {
        val path = "superUserLicenses/$licenseId"
        return try {
            requireSignedInUid()
            val snap = db.collection("superUserLicenses").document(licenseId).get().await()
            val lic = snap.toObject(SuperUserLicense::class.java)
                ?: return Result.failure(IllegalStateException("Lisensi Super User tidak ditemukan."))
            extendSuperUserLicenseDays(lic, addDays)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun acceptWorkspaceInviteById(inviteId: String): Result<Unit> {
        val path = "workspaceInvites/$inviteId"
        return try {
            requireWorkspaceUid()
            val snap = workspaceDb.collection("workspaceInvites").document(inviteId).get().await()
            val invite = snap.toObject(WorkspaceInvite::class.java)
                ?: return Result.failure(IllegalStateException("Undangan workspace tidak ditemukan."))
            if (invite.statusEnum() != InviteStatus.PENDING) {
                return Result.failure(IllegalStateException("Undangan ini sudah tidak berlaku."))
            }
            acceptInvite(invite)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    fun observeAllSuperUserRenewals(isMasterOwner: Boolean): Flow<List<SuperUserRenewalRequest>> {
        if (!isMasterOwner) return flowOf(emptyList())
        return flow {
            val uid = requireSignedInUid()
            val path = "superUserRenewalRequests"
            val colRef = db.collection("superUserRenewalRequests")
            emitAll(
                colRef.snapshots()
                    .map { snap ->
                        snap.toObjects(
                            SuperUserRenewalRequest::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = colRef,
                        modelClass = SuperUserRenewalRequest::class.java,
                        postProcess = { list -> list.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
                    )
            )
        }
    }

    fun observeOwnSuperUserRenewals(
        personalUid: String,
        isMasterOwner: Boolean
    ): Flow<List<SuperUserRenewalRequest>> {
        if (isMasterOwner || personalUid.isBlank()) return flowOf(emptyList())
        return flow {
            val uid = requireSignedInUid()
            check(uid == personalUid)
            val path = "superUserRenewalRequests"
            val query = db.collection("superUserRenewalRequests").whereEqualTo("requesterUid", uid)
            emitAll(
                query.snapshots()
                    .map { snap ->
                        snap.toObjects(
                            SuperUserRenewalRequest::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    }
                    .catchListWithLocalFallback(
                        uid = uid,
                        path = path,
                        query = query,
                        modelClass = SuperUserRenewalRequest::class.java,
                        postProcess = { list -> list.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
                    )
            )
        }
    }

    suspend fun submitSuperUserRenewalRequest(
        displayName: String,
        requestedDays: Int,
        amountPaid: Long,
        paymentMethod: String,
        senderAccountName: String,
        notes: String,
        proofPhotoBase64: String
    ): Result<Unit> {
        val path = "superUserRenewalRequests"
        return try {
            val uid = requireSignedInUid()
            val signedInEmail = currentEmailNormalized()
            require(signedInEmail.contains("@") && signedInEmail.length >= 3) {
                "Email akun Google aktif tidak ditemukan."
            }
            require(!StaffAuthConstants.isMasterGoogleAccount(signedInEmail)) {
                "Akun Admin Utama sudah aktif permanen tanpa batas sewa."
            }
            val cleanProof = com.bukukredit.bukukredit.data.local.HybridMediaVault
                .resolvePointerForCloudSave(proofPhotoBase64.trim()).take(300_000)
            require(cleanProof.length >= 10) {
                "Foto bukti pembayaran wajib diunggah terlebih dahulu."
            }
            val cleanName = displayName.trim()
                .ifEmpty { auth.currentUser?.displayName?.trim().orEmpty() }
                .ifEmpty { signedInEmail.substringBefore("@") }
                .take(80)
            val safeDays = requestedDays.coerceIn(1, 3650)
            val safeAmount = amountPaid.coerceAtLeast(0L)
            val cleanMethod = paymentMethod.trim().ifEmpty { "Transfer Bank" }.take(60)

            val docRef = db.collection("superUserRenewalRequests").document()
            docRef.set(
                mapOf(
                    "requesterUid" to uid,
                    "email" to signedInEmail.take(120),
                    "displayName" to cleanName,
                    "requestedDays" to safeDays,
                    "amountPaid" to safeAmount,
                    "paymentMethod" to cleanMethod,
                    "senderAccountName" to senderAccountName.trim().take(80),
                    "notes" to notes.trim().take(300),
                    "proofPhotoBase64" to cleanProof,
                    "status" to SuperUserRequestStatus.PENDING.name,
                    "reviewedByEmail" to "",
                    "reviewedAtMillis" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun approveSuperUserRenewalRequest(
        request: SuperUserRenewalRequest,
        overrideDays: Int? = null
    ): Result<Long> {
        val cleanEmail = request.email.trim().lowercase().take(120)
        val licenseDocId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val path = "superUserRenewalRequests/${request.id}"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Admin Utama yang dapat menyetujui perpanjangan sewa Super User."
            }
            val grantedDays = (overrideDays ?: request.requestedDays).coerceIn(1, 3650)
            val now = System.currentTimeMillis()
            val licenseRef = db.collection("superUserLicenses").document(licenseDocId)
            val existingLicenseSnap = licenseRef.get().await()
            val existingExpiry = if (existingLicenseSnap.exists()) {
                (existingLicenseSnap.get("expiresAtMillis") as? Number)?.toLong() ?: 0L
            } else 0L
            val newExpiry = StaffAuthConstants.computeExtendedExpiryMillis(
                currentExpiresAtMillis = existingExpiry,
                addDays = grantedDays,
                nowMillis = now
            )
            val effectiveDurationDays = ((newExpiry - now) / StaffAuthConstants.MILLIS_PER_DAY)
                .toInt()
                .coerceIn(1, 3650)

            val batch = db.batch()
            if (existingLicenseSnap.exists()) {
                batch.update(
                    licenseRef,
                    mapOf(
                        "notes" to "Perpanjangan sewa +$grantedDays hari (${request.paymentMethod})".take(200),
                        "durationDays" to effectiveDurationDays,
                        "expiresAtMillis" to newExpiry,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    licenseRef,
                    mapOf(
                        "email" to cleanEmail,
                        "displayName" to request.displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(80),
                        "passwordHash" to "",
                        "phone" to "",
                        "notes" to "Perpanjangan sewa +$grantedDays hari (${request.paymentMethod})".take(200),
                        "durationDays" to grantedDays,
                        "expiresAtMillis" to newExpiry,
                        "active" to true,
                        "managedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val reqRef = db.collection("superUserRenewalRequests").document(request.id)
            batch.update(
                reqRef,
                mapOf(
                    "status" to SuperUserRequestStatus.APPROVED.name,
                    "reviewedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                    "reviewedAtMillis" to now,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(newExpiry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun rejectSuperUserRenewalRequest(renewalId: String): Result<Unit> {
        val path = "superUserRenewalRequests/$renewalId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Admin Utama yang dapat menolak perpanjangan sewa Super User."
            }
            db.collection("superUserRenewalRequests").document(renewalId).update(
                mapOf(
                    "status" to SuperUserRequestStatus.REJECTED.name,
                    "reviewedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                    "reviewedAtMillis" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSuperUserRenewalRequest(renewalId: String): Result<Unit> {
        val path = "superUserRenewalRequests/$renewalId"
        return try {
            requireSignedInUid()
            require(renewalId.isNotBlank()) { "ID riwayat perpanjangan tidak valid." }
            db.collection("superUserRenewalRequests").document(renewalId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProcessedSuperUserRenewals(renewals: List<SuperUserRenewalRequest>): Result<Int> {
        val path = "superUserRenewalRequests"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Admin Utama yang dapat membersihkan riwayat sewa massal."
            }
            val targets = renewals.filter {
                it.id.isNotBlank() && it.statusEnum() != SuperUserRequestStatus.PENDING
            }
            if (targets.isEmpty()) return Result.success(0)
            targets.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { req ->
                    batch.delete(db.collection("superUserRenewalRequests").document(req.id))
                }
                batch.commit().await()
            }
            Result.success(targets.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- App Update Releases (Published & Managed Exclusively by Super User Utama) ---

    private fun sortAppUpdateReleases(list: List<AppUpdateRelease>): List<AppUpdateRelease> {
        return list.sortedWith(
            compareByDescending<AppUpdateRelease> { it.effectivePublishedMillis() }
                .thenByDescending { it.versionCode }
        )
    }

    fun observeAppUpdateReleases(forceRefresh: Boolean = false): Flow<List<AppUpdateRelease>> = flow {
        val uid = requireSignedInUid()
        val path = "appUpdateReleases"
        val colRef = db.collection("appUpdateReleases")

        val cached = withTimeoutOrNull(400L) {
            runCatching {
                colRef.get(Source.CACHE).await()
                    .toObjects(
                        AppUpdateRelease::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).let(::sortAppUpdateReleases)
            }.getOrNull()
        }.orEmpty()
        emit(cached)

        if (forceRefresh) {
            lastAppUpdateFetchMs = 0L
        }

        emitAll(
            colRef.snapshots()
                .map { snap ->
                    lastAppUpdateFetchMs = System.currentTimeMillis()
                    snap.toObjects(
                        AppUpdateRelease::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).let(::sortAppUpdateReleases)
                }
                .catchListWithLocalFallback(
                    uid = uid,
                    path = path,
                    query = colRef,
                    modelClass = AppUpdateRelease::class.java,
                    postProcess = ::sortAppUpdateReleases,
                    activeAuth = auth,
                    activeDb = db
                )
        )
    }

    suspend fun fetchAppUpdateReleasesFromServer(): Result<List<AppUpdateRelease>> {
        val path = "appUpdateReleases"
        return try {
            requireSignedInUid()
            val colRef = db.collection("appUpdateReleases")
            val snap = runCatching { colRef.get(Source.SERVER).await() }
                .getOrElse { colRef.get(Source.DEFAULT).await() }
            lastAppUpdateFetchMs = System.currentTimeMillis()
            val sorted = snap.toObjects(
                AppUpdateRelease::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).let(::sortAppUpdateReleases)
            Result.success(sorted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun publishAppUpdateRelease(
        versionName: String,
        versionCode: Int,
        apkFileName: String,
        apkFileSizeBytes: Long,
        downloadUrl: String,
        releaseNotes: String,
        mandatory: Boolean,
        active: Boolean
    ): Result<String> {
        val path = "appUpdateReleases"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat mengirim update APK."
            }
            var rawVersion = versionName.trim()
            while (rawVersion.startsWith("v", ignoreCase = true)) {
                rawVersion = rawVersion.substring(1).trimStart()
            }
            val cleanVersion = rawVersion.take(40)
            require(cleanVersion.isNotEmpty()) { "Nama versi (mis. 2.47.0-hybrid) wajib diisi." }
            val safeVersionCode = versionCode.coerceIn(1, 1_000_000)
            val cleanFileName = apkFileName.trim().ifEmpty { "BukuKredit-v$cleanVersion.apk" }.take(160)
            val safeSize = apkFileSizeBytes.coerceIn(0L, Int.MAX_VALUE.toLong())
            val cleanUrl = downloadUrl.trim().take(1200)
            require(cleanUrl.startsWith("https://") && cleanUrl.length >= 10) {
                "Tautan unduh APK wajib menggunakan HTTPS yang valid (https://...)."
            }
            val cleanNotes = releaseNotes.trim().take(1500)
            val now = System.currentTimeMillis()
            val newDocRef = db.collection("appUpdateReleases").document()
            newDocRef.set(
                mapOf(
                    "versionName" to cleanVersion,
                    "versionCode" to safeVersionCode,
                    "apkFileName" to cleanFileName,
                    "apkFileSizeBytes" to safeSize,
                    "downloadUrl" to cleanUrl,
                    "releaseNotes" to cleanNotes,
                    "mandatory" to mandatory,
                    "active" to active,
                    "publishedByEmail" to StaffAuthConstants.SUPER_USER_ID,
                    "publishedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            lastAppUpdateFetchMs = 0L
            Result.success(newDocRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAppUpdateReleaseStatus(
        releaseId: String,
        active: Boolean,
        mandatory: Boolean
    ): Result<Unit> {
        val path = "appUpdateReleases/$releaseId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama yang dapat mengubah status rilis APK."
            }
            require(releaseId.isNotBlank()) { "ID rilis APK tidak valid." }
            db.collection("appUpdateReleases").document(releaseId).update(
                mapOf(
                    "active" to active,
                    "mandatory" to mandatory,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            lastAppUpdateFetchMs = 0L
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAppUpdateRelease(releaseId: String): Result<Unit> {
        val path = "appUpdateReleases/$releaseId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama yang dapat menghapus riwayat APK."
            }
            require(releaseId.isNotBlank()) { "ID riwayat APK tidak valid." }
            db.collection("appUpdateReleases").document(releaseId).delete().await()
            lastAppUpdateFetchMs = 0L
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Global Shared Bad-Debt Customers (Pelanggan Macet Bersama) ---
    // Readable by ALL signed-in Super Users, Users, and Kolektors across all workspaces.
    // Reportable (create) by any signed-in Super User, User, or Kolektor.
    // Deletable STRICTLY ONLY by Super User Utama (saputragadel@gmail.com).

    fun observeSharedBadDebtCustomers(forceRefresh: Boolean = false): Flow<List<SharedBadDebtCustomer>> = flow {
        val uid = requireSignedInUid()
        val path = "sharedBadDebtCustomers"
        val colRef = db.collection("sharedBadDebtCustomers")

        val cached = withTimeoutOrNull(400L) {
            runCatching {
                colRef.get(Source.CACHE).await()
                    .toObjects(
                        SharedBadDebtCustomer::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.effectiveReportedAtMillis() }
            }.getOrNull()
        }.orEmpty()
        emit(cached)

        val now = System.currentTimeMillis()
        val cacheExpired = forceRefresh ||
            cached.isEmpty() ||
            lastSharedBadDebtFetchMs <= 0L ||
            (now - lastSharedBadDebtFetchMs) >= GLOBAL_SHARED_BAD_DEBT_TTL_MS
        if (!cacheExpired) return@flow

        runCatching {
            val serverSnap = colRef.get(Source.SERVER).await()
            lastSharedBadDebtFetchMs = System.currentTimeMillis()
            serverSnap.toObjects(
                SharedBadDebtCustomer::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveReportedAtMillis() }
        }.onSuccess { serverList ->
            emit(serverList)
        }.onFailure { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            if (com.bukukredit.bukukredit.service.OfflineAiConnectivity.isQuotaExhaustedError(error)) {
                com.bukukredit.bukukredit.service.OfflineAiConnectivity.onFirestoreQuotaExhausted(db)
            }
            if (firestoreError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
            }
        }
    }

    suspend fun reportSharedBadDebtCustomer(
        customerName: String,
        ktpNumber: String,
        phone: String,
        address: String,
        facePhotoBase64: String,
        ktpPhotoBase64: String,
        productOrLoanInfo: String,
        outstandingAmount: Long,
        overdueDays: Int,
        reason: String,
        sourceType: String,
        contractMode: String,
        reportedByName: String,
        reportedByRole: WorkspaceRole,
        reportedByStoreName: String
    ): Result<String> {
        val path = "sharedBadDebtCustomers"
        return try {
            val uid = requireSignedInUid()
            val selfEmail = currentEmailNormalized().take(120)
            val cleanName = customerName.trim().take(80)
            require(cleanName.isNotEmpty()) { "Nama pelanggan macet wajib diisi." }
            val cleanKtp = ktpNumber.trim().take(32)
            val normalizedKtp = CustomerIdentityValidator.normalizeNik(cleanKtp).take(32)
            val cleanPhone = phone.trim().take(30)
            val normalizedPhone = CustomerIdentityValidator.normalizePhone(cleanPhone).take(30)
            val cleanAddress = address.trim().take(240)
            val cleanFace = com.bukukredit.bukukredit.data.local.HybridMediaVault
                .resolvePointerForCloudSave(facePhotoBase64.trim()).takeIf { it.length <= 180_000 }.orEmpty()
            val cleanKtpPhoto = com.bukukredit.bukukredit.data.local.HybridMediaVault
                .resolvePointerForCloudSave(ktpPhotoBase64.trim()).takeIf { it.length <= 220_000 }.orEmpty()
            val cleanProduct = productOrLoanInfo.trim().take(120)
            val safeOutstanding = outstandingAmount.coerceIn(0L, 10_000_000_000L)
            val safeOverdueDays = overdueDays.coerceIn(0, 36_500)
            val cleanReason = reason.trim().take(500)
            val safeSourceType = if (sourceType == "AUTO_OVERDUE_90D") "AUTO_OVERDUE_90D" else "MANUAL"
            val safeContractMode = if (contractMode.equals("HUTANG", ignoreCase = true)) "HUTANG" else "KREDIT"
            val cleanReporterName = reportedByName.trim().ifEmpty { selfEmail.substringBefore("@").ifBlank { "Petugas" } }.take(80)
            val cleanStoreName = reportedByStoreName.trim().take(100)
            val now = System.currentTimeMillis()
            val docRef = db.collection("sharedBadDebtCustomers").document()
            docRef.set(
                mapOf(
                    "customerName" to cleanName,
                    "ktpNumber" to cleanKtp,
                    "ktpNormalized" to normalizedKtp,
                    "phone" to cleanPhone,
                    "phoneNormalized" to normalizedPhone,
                    "address" to cleanAddress,
                    "facePhotoBase64" to cleanFace,
                    "ktpPhotoBase64" to cleanKtpPhoto,
                    "productOrLoanInfo" to cleanProduct,
                    "outstandingAmount" to safeOutstanding,
                    "overdueDays" to safeOverdueDays,
                    "reason" to cleanReason,
                    "sourceType" to safeSourceType,
                    "contractMode" to safeContractMode,
                    "reportedByUid" to uid,
                    "reportedByEmail" to selfEmail,
                    "reportedByName" to cleanReporterName,
                    "reportedByRole" to reportedByRole.name,
                    "reportedByStoreName" to cleanStoreName,
                    "reportedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSharedBadDebtCustomer(recordId: String): Result<Unit> {
        val path = "sharedBadDebtCustomers/$recordId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat menghapus data pelanggan macet."
            }
            require(recordId.isNotBlank()) { "ID data pelanggan macet tidak valid." }
            db.collection("sharedBadDebtCustomers").document(recordId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Silently ensures the signed-in operator's `/authorizedOperators/{uid}` record exists and
     * stays synchronized with their unforgeable proof (`MASTER`, `LICENSE`, or `MEMBER`) so they
     * pass strict Firestore Security Rules on `sharedBadDebtCustomers` and `superUserChats`.
     */
    suspend fun ensureAuthorizedOperatorRegistration(
        workspaceId: String,
        googleWorkspaceRole: WorkspaceRole,
        ownLicense: SuperUserLicense?
    ): Result<Unit> {
        return try {
            val uid = requireSignedInUid()
            val selfEmail = currentEmailNormalized().take(120)
            if (selfEmail.isBlank()) return Result.success(Unit)

            val resolvedProof: Triple<String, String, WorkspaceRole> = when {
                StaffAuthConstants.isMasterGoogleAccount(selfEmail) ->
                    Triple("MASTER", uid, WorkspaceRole.SUPER_USER)
                ownLicense != null && ownLicense.isUsable() ->
                    Triple("LICENSE", StaffAuthConstants.licenseDocumentIdForEmail(selfEmail), WorkspaceRole.SUPER_USER)
                activeTenantBackend != null && activeTenantBackend.isConfigured() ->
                    // BYOB tenant staff membership lives on the isolated tenant Firebase project, not Master Firestore.
                    return Result.success(Unit)
                workspaceId.isNotBlank() && workspaceId != uid ->
                    Triple("MEMBER", workspaceId, googleWorkspaceRole)
                else -> return Result.success(Unit)
            }

            val (proofType, proofId, resolvedRole) = resolvedProof
            val docRef = db.collection("authorizedOperators").document(uid)
            val snap = runCatching { docRef.get().await() }.getOrNull()
            if (snap != null && snap.exists()) {
                val existingActive = snap.getBoolean("active") ?: false
                if (!existingActive && !StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                    return Result.success(Unit)
                }
                val sameProof = snap.getString("proofType") == proofType &&
                    snap.getString("proofId") == proofId &&
                    snap.getString("role") == resolvedRole.name &&
                    existingActive
                if (sameProof) return Result.success(Unit)

                val updateFields = mutableMapOf<String, Any>(
                    "role" to resolvedRole.name,
                    "proofType" to proofType,
                    "proofId" to proofId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (StaffAuthConstants.isMasterGoogleAccount(selfEmail) && !existingActive) {
                    updateFields["active"] = true
                }
                docRef.update(updateFields).await()
            } else {
                docRef.set(
                    mapOf(
                        "uid" to uid,
                        "email" to selfEmail,
                        "role" to resolvedRole.name,
                        "proofType" to proofType,
                        "proofId" to proofId,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Non-blocking best-effort sync (e.g., offline or trial user awaiting license)
            Result.failure(e)
        }
    }

    // --- Declarative JSON Module Catalog & Workspace Installed Modules ---

    fun observeCatalogModules(): Flow<List<AppCatalogModule>> = flow {
        val uid = requireSignedInUid()
        val path = "appModules"
        val colRef = db.collection("appModules")
        val sortCatalog: (List<AppCatalogModule>) -> List<AppCatalogModule> = { list ->
            list.sortedWith(
                compareByDescending<AppCatalogModule> { it.active }
                    .thenBy { it.category }
                    .thenBy { it.name.lowercase() }
            )
        }
        emitAll(
            colRef.snapshots()
                .map { snap ->
                    snap.toObjects(AppCatalogModule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .let(sortCatalog)
                }
                .catchListWithLocalFallback(
                    uid = uid,
                    path = path,
                    query = colRef,
                    modelClass = AppCatalogModule::class.java,
                    postProcess = sortCatalog
                )
        )
    }

    fun observeInstalledWorkspaceModules(workspaceId: String): Flow<List<InstalledWorkspaceModule>> = flow {
        val uid = requireWorkspaceUid()
        require(workspaceId.isNotBlank())
        val path = "users/$workspaceId/installedModules"
        val colRef = workspaceDb.collection("users").document(workspaceId).collection("installedModules")
        val sortModules: (List<InstalledWorkspaceModule>) -> List<InstalledWorkspaceModule> = { list ->
            list.sortedWith(
                compareBy<InstalledWorkspaceModule> { it.category }
                    .thenBy { it.name.lowercase() }
            )
        }
        emitAll(
            colRef.snapshots()
                .map { snap ->
                    snap.toObjects(InstalledWorkspaceModule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .let(sortModules)
                }
                .catchListWithLocalFallback(
                    uid = uid,
                    path = path,
                    query = colRef,
                    modelClass = InstalledWorkspaceModule::class.java,
                    postProcess = sortModules,
                    activeAuth = workspaceAuth,
                    activeDb = workspaceDb
                )
        )
    }

    suspend fun publishOrUpdateCatalogModule(
        parsed: ModulePackageCodec.ParsedModulePackage,
        active: Boolean = true,
        target: ModuleTargetSpec = parsed.target
    ): Result<String> {
        val normTarget = target.normalized()
        val finalParsed = parsed.withTarget(normTarget)
        val moduleId = finalParsed.moduleKey
        val path = "appModules/$moduleId"
        return try {
            val uid = requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama (${StaffAuthConstants.SUPER_USER_ID}) yang dapat menerbitkan modul ke katalog global."
            }
            val docRef = db.collection("appModules").document(moduleId)
            val existingSnap = runCatching { withTimeoutOrNull(4_500L) { docRef.get().await() } }.getOrNull()
                ?: runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
            if (existingSnap != null && existingSnap.exists()) {
                withTimeoutOrNull(8_000L) {
                    docRef.update(
                        mapOf(
                            "moduleKey" to finalParsed.moduleKey,
                            "name" to finalParsed.name.take(80),
                            "description" to finalParsed.description.take(240),
                            "category" to finalParsed.category.name,
                            "version" to finalParsed.version.take(24),
                            "authorName" to finalParsed.authorName.take(60),
                            "authorEmail" to selfEmail.take(120),
                            "packageJson" to finalParsed.normalizedJson,
                            "active" to active,
                            "targetScope" to normTarget.scope.name,
                            "targetRoles" to normTarget.roles,
                            "targetAccountKeys" to normTarget.accountKeys,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                withTimeoutOrNull(8_000L) {
                    docRef.set(
                        mapOf(
                            "moduleKey" to finalParsed.moduleKey,
                            "name" to finalParsed.name.take(80),
                            "description" to finalParsed.description.take(240),
                            "category" to finalParsed.category.name,
                            "version" to finalParsed.version.take(24),
                            "authorName" to finalParsed.authorName.take(60),
                            "authorEmail" to selfEmail.take(120),
                            "packageJson" to finalParsed.normalizedJson,
                            "active" to active,
                            "targetScope" to normTarget.scope.name,
                            "targetRoles" to normTarget.roles,
                            "targetAccountKeys" to normTarget.accountKeys,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(moduleId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCatalogModuleTarget(
        module: AppCatalogModule,
        target: ModuleTargetSpec
    ): Result<Unit> {
        val moduleId = module.id.ifBlank { module.moduleKey }
        val path = "appModules/$moduleId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama yang dapat mengatur sasaran modul katalog."
            }
            require(moduleId.isNotBlank()) { "ID modul tidak valid." }
            val normTarget = target.normalized()
            val updatedJson = ModulePackageCodec.parsePackageJson(module.packageJson)
                .getOrNull()?.withTarget(normTarget)?.normalizedJson ?: module.packageJson
            db.collection("appModules").document(moduleId).update(
                mapOf(
                    "packageJson" to updatedJson,
                    "targetScope" to normTarget.scope.name,
                    "targetRoles" to normTarget.roles,
                    "targetAccountKeys" to normTarget.accountKeys,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleCatalogModuleActive(moduleId: String, active: Boolean): Result<Unit> {
        val path = "appModules/$moduleId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama yang dapat mengubah status modul katalog."
            }
            require(moduleId.isNotBlank()) { "ID modul tidak valid." }
            db.collection("appModules").document(moduleId).update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCatalogModule(moduleId: String): Result<Unit> {
        val path = "appModules/$moduleId"
        return try {
            requireSignedInUid()
            val selfEmail = currentEmailNormalized()
            require(StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
                "Hanya Super User Utama yang dapat menghapus modul katalog."
            }
            require(moduleId.isNotBlank()) { "ID modul tidak valid." }
            db.collection("appModules").document(moduleId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun installOrUploadWorkspaceModule(
        workspaceId: String,
        parsed: ModulePackageCodec.ParsedModulePackage,
        sourceType: ModuleSourceType,
        enabled: Boolean = true,
        target: ModuleTargetSpec = parsed.target
    ): Result<String> {
        val normTarget = target.normalized()
        val finalParsed = parsed.withTarget(normTarget)
        val moduleId = finalParsed.moduleKey
        val path = "users/$workspaceId/installedModules/$moduleId"
        return try {
            val uid = requireWorkspaceUid()
            require(workspaceId.isNotBlank()) { "Workspace tidak valid." }
            val docRef = workspaceDb.collection("users").document(workspaceId).collection("installedModules").document(moduleId)
            val existingSnap = runCatching { withTimeoutOrNull(4_500L) { docRef.get().await() } }.getOrNull()
                ?: runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
            if (existingSnap != null && existingSnap.exists()) {
                withTimeoutOrNull(8_000L) {
                    docRef.update(
                        mapOf(
                            "moduleKey" to finalParsed.moduleKey,
                            "name" to finalParsed.name.take(80),
                            "description" to finalParsed.description.take(240),
                            "category" to finalParsed.category.name,
                            "version" to finalParsed.version.take(24),
                            "packageJson" to finalParsed.normalizedJson,
                            "enabled" to enabled,
                            "sourceType" to sourceType.name,
                            "targetScope" to normTarget.scope.name,
                            "targetRoles" to normTarget.roles,
                            "targetAccountKeys" to normTarget.accountKeys,
                            "installedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                withTimeoutOrNull(8_000L) {
                    docRef.set(
                        mapOf(
                            "userId" to workspaceId,
                            "moduleKey" to finalParsed.moduleKey,
                            "name" to finalParsed.name.take(80),
                            "description" to finalParsed.description.take(240),
                            "category" to finalParsed.category.name,
                            "version" to finalParsed.version.take(24),
                            "packageJson" to finalParsed.normalizedJson,
                            "enabled" to enabled,
                            "sourceType" to sourceType.name,
                            "targetScope" to normTarget.scope.name,
                            "targetRoles" to normTarget.roles,
                            "targetAccountKeys" to normTarget.accountKeys,
                            "installedByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(moduleId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateInstalledWorkspaceModuleTarget(
        workspaceId: String,
        module: InstalledWorkspaceModule,
        target: ModuleTargetSpec
    ): Result<Unit> {
        val moduleId = module.id.ifBlank { module.moduleKey }
        val path = "users/$workspaceId/installedModules/$moduleId"
        return try {
            val uid = requireWorkspaceUid()
            require(workspaceId.isNotBlank() && moduleId.isNotBlank())
            val normTarget = target.normalized()
            val updatedJson = ModulePackageCodec.parsePackageJson(module.packageJson)
                .getOrNull()?.withTarget(normTarget)?.normalizedJson ?: module.packageJson
            workspaceDb.collection("users").document(workspaceId)
                .collection("installedModules").document(moduleId)
                .update(
                    mapOf(
                        "packageJson" to updatedJson,
                        "targetScope" to normTarget.scope.name,
                        "targetRoles" to normTarget.roles,
                        "targetAccountKeys" to normTarget.accountKeys,
                        "installedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleWorkspaceModuleEnabled(
        workspaceId: String,
        moduleId: String,
        enabled: Boolean
    ): Result<Unit> {
        val path = "users/$workspaceId/installedModules/$moduleId"
        return try {
            val uid = requireWorkspaceUid()
            require(workspaceId.isNotBlank() && moduleId.isNotBlank())
            workspaceDb.collection("users").document(workspaceId)
                .collection("installedModules").document(moduleId)
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "installedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun uninstallWorkspaceModule(
        workspaceId: String,
        moduleId: String
    ): Result<Unit> {
        val path = "users/$workspaceId/installedModules/$moduleId"
        return try {
            requireWorkspaceUid()
            require(workspaceId.isNotBlank() && moduleId.isNotBlank())
            workspaceDb.collection("users").document(workspaceId)
                .collection("installedModules").document(moduleId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun setBuiltInFeatureModuleEnabled(
        workspaceId: String,
        feature: BuiltInFeatureModule,
        enabled: Boolean,
        target: ModuleTargetSpec = ModuleTargetSpec(),
        uninstalled: Boolean = false
    ): Result<Unit> {
        val normTarget = target.normalized()
        val effectiveEnabled = if (uninstalled) false else enabled
        val packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
            feature = feature,
            enabled = effectiveEnabled,
            target = normTarget,
            uninstalled = uninstalled
        )
        val parsed = ModulePackageCodec.parsePackageJson(packageJson).getOrElse {
            return Result.failure(it)
        }
        val selfEmail = currentEmailNormalized()
        return if (StaffAuthConstants.isMasterGoogleAccount(selfEmail)) {
            publishOrUpdateCatalogModule(
                parsed = parsed,
                active = true,
                target = normTarget
            ).also { res ->
                if (res.isSuccess && normTarget.scope == com.bukukredit.bukukredit.data.model.ModuleTargetScope.ALL) {
                    // Clean up legacy local override doc if present so ALL-targeted global rule takes clean precedence
                    runCatching {
                        workspaceDb.collection("users").document(workspaceId)
                            .collection("installedModules").document(feature.docId)
                            .delete().await()
                    }
                }
            }.map { }
        } else {
            installOrUploadWorkspaceModule(
                workspaceId = workspaceId,
                parsed = parsed,
                sourceType = ModuleSourceType.FEATURE_TOGGLE,
                enabled = effectiveEnabled,
                target = normTarget
            ).map { }
        }
    }
}
