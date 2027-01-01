package com.bukukredit.bukukredit.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.firebase.AuthManager
import com.bukukredit.bukukredit.data.firebase.AutoByobRegistrationOrchestrator
import com.bukukredit.bukukredit.data.firebase.FirebaseTenantAutoProvisioner
import com.bukukredit.bukukredit.data.firebase.FirestoreDatabaseAutoRecovery
import com.bukukredit.bukukredit.data.firebase.FirestoreProvider
import com.bukukredit.bukukredit.data.firebase.GoogleServicesJsonParser
import com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.TenantBackendRoute
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.google.android.gms.auth.api.identity.Identity
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ResolvedTenantSession(
    val masterUid: String,
    val dataUid: String,
    val backend: TenantFirebaseBackendConfig?,
    val recoveryEpoch: Int = 0
)

private sealed interface TenantGateUiState {
    data object ResolvingCloudRoute : TenantGateUiState
    data class ConnectingTenantAuth(val config: TenantFirebaseBackendConfig) : TenantGateUiState
    data class NeedsOneTapConsent(
        val config: TenantFirebaseBackendConfig,
        val errorMessage: String? = null
    ) : TenantGateUiState
    data class Ready(val session: ResolvedTenantSession) : TenantGateUiState
}

private data class PendingAutoDbRecovery(
    val projectId: String,
    val databaseId: String,
    val isByobTenant: Boolean,
    val displayName: String,
    val rawError: String
)

private enum class CloudOAuthPurpose {
    REMOTE_BYOB_ACTIVATION,
    AUTO_REBUILD_DELETED_DB
}

/**
 * Zero-Setting Auto-Provisioned Multi-Project Firebase Gate.
 *
 * Capabilities:
 * 1. Master Owner (`saputragadel@gmail.com`) and local master sessions open immediately (0ms lag),
 *    while running a silent background deleted-database check so if Master intentionally deleted
 *    their Firestore database and reinstalled the app, it automatically recreates the database
 *    and deploys identical security rules with clean empty data.
 * 2. Registered BYOB Super Users & invited Staff restore from fast local cache on frame 0 while
 *    observing Master Firestore (`superUserLicenses` + `tenantBackendRoutes`) live.
 * 3. Remote BYOB Activation Trigger: When Super Admin requests private server activation on an
 *    existing Super User, that Super User sees a 1-tap activation screen on their own phone which
 *    creates a brand-new Firebase project under THEIR OWN Google account (0% Master quota used).
 * 4. Deleted-Database Auto-Recovery (Tahap 1): If any Super User (or Master) deletes their Firestore
 *    database (or BYOB project) to wipe data and installs/opens the app, the app automatically
 *    recreates the database (or fresh `bk-*` project) with the identical flow & security rules.
 */
@Composable
fun TenantBackendGate(
    masterUid: String,
    masterEmail: String,
    isLocalMasterSession: Boolean,
    onSwitchGoogleAccount: () -> Unit,
    content: @Composable (ResolvedTenantSession) -> Unit
) {
    val cleanEmail = remember(masterEmail) { masterEmail.trim().lowercase() }
    val isMasterGoogle = remember(cleanEmail) { StaffAuthConstants.isMasterGoogleAccount(cleanEmail) }
    val bypassToMaster = isLocalMasterSession || cleanEmail.isBlank() || isMasterGoogle

    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()

    // Shared Recovery & Remote BYOB Activation state (supports both Master & Super Users)
    var recoveryGenerationNonce by remember(masterUid, cleanEmail) { mutableIntStateOf(0) }
    var pendingRecovery by remember(masterUid, cleanEmail) { mutableStateOf<PendingAutoDbRecovery?>(null) }
    var isRecoveringDatabase by remember { mutableStateOf(false) }
    var recoveryProgressMsg by remember { mutableStateOf("") }
    var recoveryErrorMsg by remember { mutableStateOf<String?>(null) }
    var dismissedRecoveryThisSession by remember(masterUid, cleanEmail) { mutableStateOf(false) }

    var remoteByobLicense by remember(masterUid, cleanEmail) { mutableStateOf<SuperUserLicense?>(null) }
    var dismissedRemoteByobThisSession by remember(masterUid, cleanEmail) { mutableStateOf(false) }
    var isActivatingRemoteByob by remember { mutableStateOf(false) }
    var remoteByobProgressMsg by remember { mutableStateOf("") }
    var remoteByobErrorMsg by remember { mutableStateOf<String?>(null) }
    var pendingCreatedByobProjectId by remember(masterUid, cleanEmail) { mutableStateOf<String?>(null) }
    var availableApprovedPoolServer by remember(masterUid, cleanEmail) { mutableStateOf<ByobPoolServer?>(null) }

    var activeOAuthPurpose by remember { mutableStateOf<CloudOAuthPurpose?>(null) }

    // Forward reference lambda updated after gateState is created for non-master path
    var onSelfProvisionedBackendReady by remember {
        mutableStateOf<(TenantFirebaseBackendConfig) -> Unit>({})
    }

    // Whenever remote BYOB activation is shown, check if Super Admin configured an active Pool Server
    // so the client can activate in 1 tap with ZERO Google Cloud OAuth (works 100% in Testing mode).
    LaunchedEffect(remoteByobLicense?.email) {
        if (remoteByobLicense != null && cleanEmail.contains("@")) {
            val masterDb = FirestoreProvider.getDatabase(context)
            availableApprovedPoolServer = AutoByobRegistrationOrchestrator.fetchApprovedPoolServerForEmail(
                masterDb = masterDb,
                email = cleanEmail
            )
        } else {
            availableApprovedPoolServer = null
        }
    }

    fun activateRemoteByobFromConfig(
        cfg: TenantFirebaseBackendConfig,
        isFromApprovedPool: Boolean
    ) {
        scope.launch {
            isActivatingRemoteByob = true
            remoteByobErrorMsg = null
            remoteByobProgressMsg = "Menghubungkan akun Anda ke server (${cfg.projectId})..."
            val masterDb = FirestoreProvider.getDatabase(context)
            val saveRes = AutoByobRegistrationOrchestrator.completeSelfProvisionedByobOnMaster(
                masterDb = masterDb,
                ownerEmail = cleanEmail,
                rawConfig = cfg,
                isFromApprovedPool = isFromApprovedPool
            )
            isActivatingRemoteByob = false
            saveRes.onSuccess { savedCfg ->
                remoteByobLicense = null
                remoteByobProgressMsg = ""
                remoteByobErrorMsg = null
                pendingCreatedByobProjectId = null
                Toast.makeText(
                    context,
                    "Server Firebase pribadi (${savedCfg.projectId}) aktif otomatis!",
                    Toast.LENGTH_LONG
                ).show()
                onSelfProvisionedBackendReady(savedCfg)
            }.onFailure { err ->
                remoteByobErrorMsg = err.localizedMessage
                    ?: "Gagal menyimpan konfigurasi server ${cfg.projectId} ke akun Anda. Coba lagi."
            }
        }
    }

    val remoteByobJsonPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val lic = remoteByobLicense ?: return@rememberLauncherForActivityResult
        scope.launch {
            isActivatingRemoteByob = true
            remoteByobErrorMsg = null
            remoteByobProgressMsg = "Membaca file google-services.json..."
            val rawJson = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (rawJson.isNullOrBlank()) {
                isActivatingRemoteByob = false
                remoteByobErrorMsg = "File google-services.json kosong atau tidak dapat dibaca."
                return@launch
            }
            val pkgName = TenantFirebaseManager.readAppPackageName(context)
            val parsedRes = GoogleServicesJsonParser.parse(rawJson, expectedPackageName = pkgName)
            parsedRes.onFailure { err ->
                isActivatingRemoteByob = false
                remoteByobErrorMsg = err.localizedMessage
                    ?: "Format google-services.json tidak valid. Pastikan file berasal dari Firebase Console."
                return@launch
            }.onSuccess { parsed ->
                if (!parsed.packageNameMatches) {
                    isActivatingRemoteByob = false
                    remoteByobErrorMsg = "File google-services.json tidak memuat aplikasi Android '$pkgName'. " +
                        "Tambahkan aplikasi Android dengan package '$pkgName' di Firebase Console lalu unduh ulang google-services.json."
                    return@launch
                }
                val displayLabel = lic.displayName.ifBlank { cleanEmail.substringBefore("@") }
                val cfg = parsed.config.copy(
                    enabled = true,
                    label = displayLabel.ifBlank { parsed.config.projectId },
                    databaseId = TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID,
                    appCheckDebugToken = "",
                    ownerEmail = cleanEmail
                ).normalized()
                if (!AutoByobRegistrationOrchestrator.isAllowedClientByobProjectId(cfg.projectId)) {
                    isActivatingRemoteByob = false
                    remoteByobErrorMsg = "Proyek '${cfg.projectId}' tidak valid untuk Server Pribadi (gunakan proyek Firebase milik Anda sendiri)."
                    return@launch
                }
                activateRemoteByobFromConfig(cfg = cfg, isFromApprovedPool = false)
            }
        }
    }

    fun executeRemoteByobWithToken(license: SuperUserLicense, token: String) {
        scope.launch {
            isActivatingRemoteByob = true
            remoteByobErrorMsg = null
            val displayLabel = license.displayName.ifBlank { cleanEmail.substringBefore("@") }
            val outcome = runCatching {
                AutoByobRegistrationOrchestrator.createAndProvisionBrandNewProject(
                    context = context,
                    accessToken = token,
                    displayName = displayLabel,
                    email = cleanEmail,
                    preferredExistingProjectId = pendingCreatedByobProjectId,
                    reuseMatchingOwnBkProject = true,
                    onProgress = { msg -> remoteByobProgressMsg = msg }
                )
            }.getOrNull()

            if (!outcome?.projectId.isNullOrBlank()) {
                pendingCreatedByobProjectId = outcome?.projectId
            }

            val cfg = outcome?.config
            if (cfg == null) {
                isActivatingRemoteByob = false
                remoteByobErrorMsg = outcome?.detailMessage
                    ?: "Gagal membuat proyek Firebase pribadi. Pastikan koneksi lancar atau gunakan Mode Tanpa OAuth di bawah."
                return@launch
            }

            remoteByobProgressMsg = "4/4 Menghubungkan akun Anda ke server baru (${cfg.projectId})..."
            val masterDb = FirestoreProvider.getDatabase(context)
            val saveRes = AutoByobRegistrationOrchestrator.completeSelfProvisionedByobOnMaster(
                masterDb = masterDb,
                ownerEmail = cleanEmail,
                rawConfig = cfg,
                isFromApprovedPool = false
            )
            isActivatingRemoteByob = false
            saveRes.onSuccess { savedCfg ->
                remoteByobLicense = null
                remoteByobProgressMsg = ""
                remoteByobErrorMsg = null
                pendingCreatedByobProjectId = null
                Toast.makeText(
                    context,
                    "Server Firebase pribadi (${savedCfg.projectId}) aktif otomatis!",
                    Toast.LENGTH_LONG
                ).show()
                onSelfProvisionedBackendReady(savedCfg)
            }.onFailure { err ->
                remoteByobErrorMsg = err.localizedMessage
                    ?: "Proyek ${cfg.projectId} berhasil dibuat, namun gagal menyimpan rute ke server utama. Coba lagi."
            }
        }
    }

    fun executeAutoRebuildWithToken(target: PendingAutoDbRecovery, token: String) {
        scope.launch {
            isRecoveringDatabase = true
            recoveryErrorMsg = null
            recoveryProgressMsg = "Menyiapkan pembuatan ulang database Firestore otomatis..."
            val outcome = runCatching {
                FirestoreDatabaseAutoRecovery.autoRebuildDeletedDatabase(
                    context = context,
                    accessToken = token,
                    targetProjectId = target.projectId,
                    targetDatabaseId = target.databaseId,
                    isByobTenant = target.isByobTenant,
                    ownerEmail = cleanEmail,
                    displayName = target.displayName,
                    onProgress = { msg -> recoveryProgressMsg = msg }
                )
            }.getOrElse { err ->
                FirestoreDatabaseAutoRecovery.RecoveryOutcome.Failed(
                    err.localizedMessage ?: "Gagal membuat ulang database Firestore."
                )
            }

            when (outcome) {
                is FirestoreDatabaseAutoRecovery.RecoveryOutcome.SameProjectRecreated -> {
                    if (!target.isByobTenant) {
                        FirestoreProvider.resetDatabaseClientAfterRebuild(context)
                    } else {
                        val activeCfg = TenantFirebaseManager.getActiveRuntimeBackend(context)
                            ?: TenantFirebaseManager.getCachedBackend(context, cleanEmail)?.config
                        if (activeCfg != null) {
                            TenantFirebaseManager.resetTenantDatabaseClientAfterRebuild(context, activeCfg)
                        }
                    }
                    isRecoveringDatabase = false
                    pendingRecovery = null
                    recoveryProgressMsg = ""
                    recoveryErrorMsg = null
                    recoveryGenerationNonce += 1
                    Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                }
                is FirestoreDatabaseAutoRecovery.RecoveryOutcome.NewByobProjectCreated -> {
                    recoveryProgressMsg = "Menghubungkan akun Anda ke proyek Firebase baru (${outcome.config.projectId})..."
                    val masterDb = FirestoreProvider.getDatabase(context)
                    val saveRes = AutoByobRegistrationOrchestrator.completeSelfProvisionedByobOnMaster(
                        masterDb = masterDb,
                        ownerEmail = cleanEmail,
                        rawConfig = outcome.config
                    )
                    isRecoveringDatabase = false
                    saveRes.onSuccess { savedCfg ->
                        pendingRecovery = null
                        recoveryProgressMsg = ""
                        recoveryErrorMsg = null
                        recoveryGenerationNonce += 1
                        Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                        onSelfProvisionedBackendReady(savedCfg)
                    }.onFailure { err ->
                        recoveryErrorMsg = err.localizedMessage ?: "Gagal menyimpan server baru ke lisensi."
                    }
                }
                is FirestoreDatabaseAutoRecovery.RecoveryOutcome.Failed -> {
                    isRecoveringDatabase = false
                    recoveryErrorMsg = outcome.errorMessage
                }
            }
        }
    }

    val cloudOAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val purpose = activeOAuthPurpose
        activeOAuthPurpose = null
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val token = runCatching {
                Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(result.data)
                    .accessToken
            }.getOrNull()
            if (!token.isNullOrBlank()) {
                when (purpose) {
                    CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION -> {
                        val lic = remoteByobLicense
                        if (lic != null) executeRemoteByobWithToken(lic, token)
                        else isActivatingRemoteByob = false
                    }
                    CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB -> {
                        val rec = pendingRecovery
                        if (rec != null) executeAutoRebuildWithToken(rec, token)
                        else isRecoveringDatabase = false
                    }
                    null -> {}
                }
            } else {
                isActivatingRemoteByob = false
                isRecoveringDatabase = false
                if (purpose == CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION) {
                    remoteByobErrorMsg = "Token otorisasi Google tidak diterima. Silakan coba lagi."
                } else {
                    recoveryErrorMsg = "Token otorisasi Google tidak diterima. Ketuk tombol di bawah untuk ulangi."
                }
            }
        } else {
            isActivatingRemoteByob = false
            isRecoveringDatabase = false
            if (purpose == CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION) {
                remoteByobErrorMsg = "Izin Google dibatalkan. Ketuk tombol di atas kapan saja untuk mengaktifkan."
            } else {
                recoveryErrorMsg = "Izin Google diperlukan sekali untuk membuat ulang database Firebase Anda secara otomatis."
            }
        }
    }

    fun requestCloudTokenFor(purpose: CloudOAuthPurpose, silentOnly: Boolean = false) {
        when (purpose) {
            CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION -> {
                if (isActivatingRemoteByob) return
                isActivatingRemoteByob = true
                remoteByobErrorMsg = null
                remoteByobProgressMsg = "Menghubungkan izin Google (kuota akun Anda sendiri)..."
            }
            CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB -> {
                if (isRecoveringDatabase) return
                isRecoveringDatabase = true
                recoveryErrorMsg = null
                recoveryProgressMsg = "Memeriksa izin Google untuk membuat ulang database otomatis..."
            }
        }
        runCatching {
            val req = AutoByobRegistrationOrchestrator.buildGoogleCloudAuthorizationRequest(cleanEmail)
            Identity.getAuthorizationClient(context)
                .authorize(req)
                .addOnSuccessListener { authResult ->
                    val resolution = authResult.pendingIntent
                    val directToken = authResult.accessToken
                    when {
                        !directToken.isNullOrBlank() -> {
                            when (purpose) {
                                CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION -> {
                                    val lic = remoteByobLicense
                                    if (lic != null) executeRemoteByobWithToken(lic, directToken)
                                    else isActivatingRemoteByob = false
                                }
                                CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB -> {
                                    val rec = pendingRecovery
                                    if (rec != null) executeAutoRebuildWithToken(rec, directToken)
                                    else isRecoveringDatabase = false
                                }
                            }
                        }
                        authResult.hasResolution() && resolution != null -> {
                            if (silentOnly) {
                                // Show friendly 1-tap auto-recovery screen and also prompt once
                                activeOAuthPurpose = purpose
                                runCatching {
                                    cloudOAuthLauncher.launch(
                                        IntentSenderRequest.Builder(resolution.intentSender).build()
                                    )
                                }.onFailure {
                                    activeOAuthPurpose = null
                                    isRecoveringDatabase = false
                                    recoveryErrorMsg = "Ketuk tombol di bawah untuk mengizinkan pembuatan ulang database otomatis."
                                }
                            } else {
                                activeOAuthPurpose = purpose
                                runCatching {
                                    cloudOAuthLauncher.launch(
                                        IntentSenderRequest.Builder(resolution.intentSender).build()
                                    )
                                }.onFailure { err ->
                                    activeOAuthPurpose = null
                                    isActivatingRemoteByob = false
                                    isRecoveringDatabase = false
                                    val msg = err.localizedMessage ?: "Gagal membuka layar izin Google."
                                    if (purpose == CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION) remoteByobErrorMsg = msg
                                    else recoveryErrorMsg = msg
                                }
                            }
                        }
                        else -> {
                            isActivatingRemoteByob = false
                            isRecoveringDatabase = false
                            val msg = "Izin Google Cloud belum tersedia. Coba ketuk tombol sekali lagi."
                            if (purpose == CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION) remoteByobErrorMsg = msg
                            else recoveryErrorMsg = msg
                        }
                    }
                }
                .addOnFailureListener { err ->
                    isActivatingRemoteByob = false
                    isRecoveringDatabase = false
                    val msg = err.localizedMessage ?: "Gagal meminta otorisasi Google."
                    if (purpose == CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION) remoteByobErrorMsg = msg
                    else recoveryErrorMsg = msg
                }
        }.onFailure { err ->
            isActivatingRemoteByob = false
            isRecoveringDatabase = false
            val msg = err.localizedMessage ?: "Gagal memulai otorisasi Google."
            if (purpose == CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION) remoteByobErrorMsg = msg
            else recoveryErrorMsg = msg
        }
    }

    if (bypassToMaster) {
        LaunchedEffect(cleanEmail) {
            if (cleanEmail.isNotBlank()) {
                TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, null)
            }
        }

        // Tahap 1: Silent deleted-database health probe for Master Google account on fresh install / launch
        LaunchedEffect(masterUid, cleanEmail, isLocalMasterSession, recoveryGenerationNonce) {
            if (isLocalMasterSession || cleanEmail.isBlank() || dismissedRecoveryThisSession) return@LaunchedEffect
            val masterDb = FirestoreProvider.getDatabase(context)
            val masterProjectId = runCatching { FirebaseApp.getInstance().options.projectId.orEmpty() }.getOrDefault("")
            val masterDbId = runCatching { context.getString(R.string.firestore_database_id) }.getOrDefault("(default)")
            if (masterProjectId.isBlank()) return@LaunchedEffect
            val probe = FirestoreDatabaseAutoRecovery.probeActiveDatabase(
                db = masterDb,
                uid = masterUid,
                projectId = masterProjectId,
                databaseId = masterDbId
            )
            if (probe is FirestoreDatabaseAutoRecovery.DatabaseProbeResult.MissingDatabase) {
                pendingRecovery = PendingAutoDbRecovery(
                    projectId = probe.projectId,
                    databaseId = probe.databaseId,
                    isByobTenant = false,
                    displayName = "BukuKredit",
                    rawError = probe.rawError
                )
                requestCloudTokenFor(CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB, silentOnly = true)
            }
        }

        val activeMasterRecovery = pendingRecovery?.takeIf { !dismissedRecoveryThisSession }
        if (activeMasterRecovery != null) {
            AutoRebuildDeletedDatabaseScaffold(
                target = activeMasterRecovery,
                isLoading = isRecoveringDatabase,
                progressMessage = recoveryProgressMsg,
                errorMessage = recoveryErrorMsg,
                onRebuildNow = { requestCloudTokenFor(CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB, silentOnly = false) },
                onContinueAnyway = {
                    dismissedRecoveryThisSession = true
                    pendingRecovery = null
                },
                onSwitchAccount = onSwitchGoogleAccount
            )
            return
        }

        key("master_gen_$recoveryGenerationNonce") {
            content(
                ResolvedTenantSession(
                    masterUid = masterUid,
                    dataUid = masterUid,
                    backend = null,
                    recoveryEpoch = recoveryGenerationNonce
                )
            )
        }
        return
    }

    // Synchronous frame-0 cache check -> 0ms lag & 0 flicker on repeat boots + full offline support
    val initialState = remember(masterUid, cleanEmail) {
        val cachedRecord = TenantFirebaseManager.getCachedBackend(context, cleanEmail)
        if (cachedRecord == null) {
            TenantGateUiState.ResolvingCloudRoute
        } else {
            val cachedCfg = cachedRecord.config?.takeIf { it.isConfigured() }
            if (cachedCfg == null) {
                TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, null)
                TenantGateUiState.Ready(
                    ResolvedTenantSession(
                        masterUid = masterUid,
                        dataUid = masterUid,
                        backend = null
                    )
                )
            } else {
                val existingTenantUser = runCatching {
                    TenantFirebaseManager.getTenantAuth(context, cachedCfg).currentUser
                }.getOrNull()
                val sameEmail = existingTenantUser != null &&
                    (existingTenantUser.email.isNullOrBlank() ||
                        existingTenantUser.email.equals(cleanEmail, ignoreCase = true))
                if (sameEmail && existingTenantUser != null) {
                    TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, cachedCfg)
                    TenantGateUiState.Ready(
                        ResolvedTenantSession(
                            masterUid = masterUid,
                            dataUid = existingTenantUser.uid,
                            backend = cachedCfg
                        )
                    )
                } else {
                    TenantGateUiState.ConnectingTenantAuth(cachedCfg)
                }
            }
        }
    }

    var gateState by remember(masterUid, cleanEmail) { mutableStateOf(initialState) }
    var authAttemptNonce by remember(masterUid, cleanEmail) { mutableIntStateOf(0) }
    var isInteractiveLoading by remember { mutableStateOf(false) }

    LaunchedEffect(masterUid, cleanEmail) {
        onSelfProvisionedBackendReady = { newCfg ->
            TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, newCfg)
            gateState = resolveNextGateState(
                context = context,
                masterUid = masterUid,
                cleanEmail = cleanEmail,
                targetConfig = newCfg,
                currentState = gateState
            )
            authAttemptNonce += 1
        }
    }

    // 1) Initial cloud route lookup + real-time listener on Master Control Plane so Super Admin pushes
    //    AND Remote BYOB Activation Triggers take effect live
    LaunchedEffect(masterUid, cleanEmail) {
        val masterDb = FirestoreProvider.getDatabase(context)
        val initialResult = TenantFirebaseManager.resolveBackendFromMasterCloud(
            context = context,
            masterDb = masterDb,
            masterEmail = cleanEmail
        )
        val initialConfig = initialResult.getOrNull()?.takeIf { it.isConfigured() }
        gateState = resolveNextGateState(
            context = context,
            masterUid = masterUid,
            cleanEmail = cleanEmail,
            targetConfig = initialConfig,
            currentState = gateState
        )

        val docId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val licenseFlow = masterDb.collection("superUserLicenses").document(docId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) snap.toObject(SuperUserLicense::class.java) else null
            }
            .catch { /* keep last known state offline */ }

        val routeFlow = masterDb.collection("tenantBackendRoutes").document(docId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(TenantBackendRoute::class.java)
                        ?.takeIf { it.active }
                        ?.toTenantFirebaseBackendConfig()
                } else null
            }
            .catch { /* keep last known state offline */ }

        combine(licenseFlow, routeFlow) { licObj, routeCfg ->
            val activeLic = licObj?.takeIf { it.active }
            val licCfg = activeLic?.toTenantFirebaseBackendConfig()
            val resolvedCfg = licCfg?.takeIf { it.isConfigured() } ?: routeCfg?.takeIf { it.isConfigured() }
            val pendingRemoteLic = activeLic?.takeIf {
                it.byobActivationRequested && !it.hasCustomFirebaseBackend() && resolvedCfg == null
            }
            resolvedCfg to pendingRemoteLic
        }.collect { (liveCfg, pendingRemoteLic) ->
            remoteByobLicense = pendingRemoteLic
            val currentReadyBackend = (gateState as? TenantGateUiState.Ready)?.session?.backend
            val currentTargetBackend = when (val st = gateState) {
                is TenantGateUiState.Ready -> st.session.backend
                is TenantGateUiState.ConnectingTenantAuth -> st.config
                is TenantGateUiState.NeedsOneTapConsent -> st.config
                TenantGateUiState.ResolvingCloudRoute -> null
            }
            val changed = currentTargetBackend?.fingerprint() != liveCfg?.fingerprint() ||
                (currentReadyBackend?.appCheckDebugToken != liveCfg?.appCheckDebugToken) ||
                gateState is TenantGateUiState.ResolvingCloudRoute
            if (changed) {
                TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, liveCfg)
                gateState = resolveNextGateState(
                    context = context,
                    masterUid = masterUid,
                    cleanEmail = cleanEmail,
                    targetConfig = liveCfg,
                    currentState = gateState
                )
            }
        }
    }

    // 2) Silent automatic tenant authentication whenever state enters ConnectingTenantAuth
    val connectingConfig = (gateState as? TenantGateUiState.ConnectingTenantAuth)?.config
    LaunchedEffect(connectingConfig?.fingerprint(), authAttemptNonce) {
        val cfg = connectingConfig ?: return@LaunchedEffect
        val tenantAuth = runCatching {
            TenantFirebaseManager.getTenantAuth(context, cfg)
        }.getOrElse { err ->
            gateState = TenantGateUiState.NeedsOneTapConsent(
                config = cfg,
                errorMessage = err.localizedMessage ?: "Gagal inisialisasi server bisnis."
            )
            return@LaunchedEffect
        }

        val existing = tenantAuth.currentUser
        if (existing != null && (existing.email.isNullOrBlank() || existing.email.equals(cleanEmail, ignoreCase = true))) {
            TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, cfg)
            gateState = TenantGateUiState.Ready(
                ResolvedTenantSession(
                    masterUid = masterUid,
                    dataUid = existing.uid,
                    backend = cfg
                )
            )
            return@LaunchedEffect
        }

        val silentResult = AuthManager.signInTenantSilently(
            context = context,
            credentialManager = credentialManager,
            tenantAuth = tenantAuth,
            tenantWebClientId = cfg.webClientId,
            expectedEmail = cleanEmail
        )
        silentResult.onSuccess { tenantUser ->
            TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, cfg)
            gateState = TenantGateUiState.Ready(
                ResolvedTenantSession(
                    masterUid = masterUid,
                    dataUid = tenantUser.uid,
                    backend = cfg
                )
            )
        }.onFailure { err ->
            val isByobOwner = cfg.ownerEmail.isBlank() || cfg.ownerEmail.equals(cleanEmail, ignoreCase = true)
            if (isByobOwner && !dismissedRecoveryThisSession) {
                val authFailProbe = FirestoreDatabaseAutoRecovery.probeTenantBackendWhenAuthFails(
                    context = context,
                    config = cfg,
                    authErrorMessage = err.message
                )
                if (authFailProbe is FirestoreDatabaseAutoRecovery.DatabaseProbeResult.MissingDatabase) {
                    pendingRecovery = PendingAutoDbRecovery(
                        projectId = authFailProbe.projectId,
                        databaseId = authFailProbe.databaseId,
                        isByobTenant = true,
                        displayName = cfg.displayTitle().ifBlank { cleanEmail.substringBefore("@") },
                        rawError = authFailProbe.rawError
                    )
                    requestCloudTokenFor(CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB, silentOnly = true)
                }
            }
            val friendlyMsg = if (cfg.webClientId.isBlank()) {
                "Server bisnis siap disambungkan melalui Browser Google."
            } else {
                null
            }
            gateState = TenantGateUiState.NeedsOneTapConsent(
                config = cfg,
                errorMessage = friendlyMsg ?: err.localizedMessage?.takeIf {
                    it.contains("SHA", ignoreCase = true) || it.contains("sign-in", ignoreCase = true)
                }
            )
        }
    }

    // 2b) Tahap 1 safety check if user is on NeedsOneTapConsent because their BYOB database/project was deleted
    val consentCfg = (gateState as? TenantGateUiState.NeedsOneTapConsent)?.config
    LaunchedEffect(consentCfg?.fingerprint(), recoveryGenerationNonce) {
        val cfg = consentCfg ?: return@LaunchedEffect
        if (dismissedRecoveryThisSession || pendingRecovery != null) return@LaunchedEffect
        val isByobOwner = cfg.ownerEmail.isBlank() || cfg.ownerEmail.equals(cleanEmail, ignoreCase = true)
        if (!isByobOwner) return@LaunchedEffect
        val probe = FirestoreDatabaseAutoRecovery.probeTenantBackendWhenAuthFails(
            context = context,
            config = cfg,
            authErrorMessage = (gateState as? TenantGateUiState.NeedsOneTapConsent)?.errorMessage
        )
        if (probe is FirestoreDatabaseAutoRecovery.DatabaseProbeResult.MissingDatabase) {
            pendingRecovery = PendingAutoDbRecovery(
                projectId = probe.projectId,
                databaseId = probe.databaseId,
                isByobTenant = true,
                displayName = cfg.displayTitle().ifBlank { cleanEmail.substringBefore("@") },
                rawError = probe.rawError
            )
            requestCloudTokenFor(CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB, silentOnly = true)
        }
    }

    // 3) Tahap 1: Deleted-Database Auto-Recovery probe whenever a BYOB Super User enters Ready
    val readySession = (gateState as? TenantGateUiState.Ready)?.session
    LaunchedEffect(readySession?.dataUid, readySession?.backend?.fingerprint(), recoveryGenerationNonce) {
        val sess = readySession ?: return@LaunchedEffect
        val backend = sess.backend ?: return@LaunchedEffect
        if (dismissedRecoveryThisSession) return@LaunchedEffect
        // Only the owner of this BYOB project can recreate its deleted database/project on their Google quota
        val isByobOwner = backend.ownerEmail.isBlank() || backend.ownerEmail.equals(cleanEmail, ignoreCase = true)
        if (!isByobOwner) return@LaunchedEffect

        val tenantDb = runCatching {
            TenantFirebaseManager.getTenantFirestore(context, backend)
        }.getOrNull() ?: return@LaunchedEffect

        val probe = FirestoreDatabaseAutoRecovery.probeActiveDatabase(
            db = tenantDb,
            uid = sess.dataUid,
            projectId = backend.projectId,
            databaseId = backend.effectiveDatabaseId()
        )
        if (probe is FirestoreDatabaseAutoRecovery.DatabaseProbeResult.MissingDatabase) {
            pendingRecovery = PendingAutoDbRecovery(
                projectId = probe.projectId,
                databaseId = probe.databaseId,
                isByobTenant = true,
                displayName = backend.displayTitle().ifBlank { cleanEmail.substringBefore("@") },
                rawError = probe.rawError
            )
            requestCloudTokenFor(CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB, silentOnly = true)
        }
    }

    // Priority 1: Deleted-Database Auto-Recovery screen if active
    val activeTenantRecovery = pendingRecovery?.takeIf { !dismissedRecoveryThisSession }
    if (activeTenantRecovery != null) {
        AutoRebuildDeletedDatabaseScaffold(
            target = activeTenantRecovery,
            isLoading = isRecoveringDatabase,
            progressMessage = recoveryProgressMsg,
            errorMessage = recoveryErrorMsg,
            onRebuildNow = { requestCloudTokenFor(CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB, silentOnly = false) },
            onContinueAnyway = {
                dismissedRecoveryThisSession = true
                pendingRecovery = null
            },
            onSwitchAccount = {
                TenantFirebaseManager.signOutAllTenantSessions(context)
                onSwitchGoogleAccount()
            }
        )
        return
    }

    // Priority 2: Remote BYOB Activation Trigger sent by Super Admin (works in BOTH Testing & Public OAuth modes!)
    val activeRemoteLicense = remoteByobLicense?.takeIf { !dismissedRemoteByobThisSession }
    if (activeRemoteLicense != null) {
        RemoteByobActivationPromptScaffold(
            license = activeRemoteLicense,
            userEmail = cleanEmail,
            isLoading = isActivatingRemoteByob,
            progressMessage = remoteByobProgressMsg,
            errorMessage = remoteByobErrorMsg,
            pendingProjectId = pendingCreatedByobProjectId,
            approvedPoolServer = availableApprovedPoolServer,
            onActivateWithApprovedPool = { poolServer ->
                activateRemoteByobFromConfig(
                    cfg = poolServer.toTenantFirebaseBackendConfig(cleanEmail),
                    isFromApprovedPool = true
                )
            },
            onActivateNow = { requestCloudTokenFor(CloudOAuthPurpose.REMOTE_BYOB_ACTIVATION, silentOnly = false) },
            onPickGoogleServicesJson = {
                runCatching {
                    remoteByobJsonPickerLauncher.launch(arrayOf("application/json", "*/*"))
                }.onFailure { err ->
                    remoteByobErrorMsg = err.localizedMessage ?: "Gagal membuka pemilih file google-services.json."
                }
            },
            onOpenFirebaseConsole = {
                val targetUrl = if (!pendingCreatedByobProjectId.isNullOrBlank()) {
                    "https://console.firebase.google.com/u/0/project/$pendingCreatedByobProjectId/overview"
                } else {
                    "https://console.firebase.google.com/"
                }
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }.onFailure {
                    Toast.makeText(context, "Buka console.firebase.google.com di browser Anda.", Toast.LENGTH_LONG).show()
                }
            },
            onDismissLater = { dismissedRemoteByobThisSession = true },
            onSwitchAccount = {
                TenantFirebaseManager.signOutAllTenantSessions(context)
                onSwitchGoogleAccount()
            }
        )
        return
    }

    when (val state = gateState) {
        is TenantGateUiState.Ready -> {
            key("tenant_gen_$recoveryGenerationNonce") {
                content(state.session.copy(recoveryEpoch = recoveryGenerationNonce))
            }
        }
        is TenantGateUiState.ResolvingCloudRoute -> {
            TenantAutoConnectingScaffold(
                title = "Menyiapkan Server Bisnis",
                subtitle = "Mendeteksi ruang kerja cloud Anda secara otomatis...",
                serverBadge = cleanEmail,
                isLoading = true,
                errorMessage = null,
                showActionButtons = false,
                onOneTapGoogle = {},
                onBrowserGoogle = {},
                onSwitchAccount = onSwitchGoogleAccount
            )
        }
        is TenantGateUiState.ConnectingTenantAuth -> {
            TenantAutoConnectingScaffold(
                title = "Menghubungkan Server Khusus",
                subtitle = "Menyambungkan akun Anda ke ${state.config.displayTitle()} tanpa pengaturan manual...",
                serverBadge = "${state.config.displayTitle()} • ${state.config.projectId}",
                isLoading = true,
                errorMessage = null,
                showActionButtons = false,
                onOneTapGoogle = {},
                onBrowserGoogle = {},
                onSwitchAccount = onSwitchGoogleAccount
            )
        }
        is TenantGateUiState.NeedsOneTapConsent -> {
            val cfg = state.config
            val isAuthConfigError = AuthManager.isAuthConfigurationNotFoundError(state.errorMessage)
            val isOwnDedicatedByob = (cfg.ownerEmail.isBlank() || cfg.ownerEmail.equals(cleanEmail, ignoreCase = true)) &&
                !cfg.projectId.startsWith("bk-pool-", ignoreCase = true)
            val showAutoRepairAction = isAuthConfigError && (isOwnDedicatedByob || StaffAuthConstants.isMasterGoogleAccount(cleanEmail))
            TenantAutoConnectingScaffold(
                title = "Sambungkan Server Bisnis",
                subtitle = "Akun Anda terdaftar pada server cloud khusus ${cfg.displayTitle()}. Ketuk sekali untuk mengonfirmasi login Google Anda.",
                serverBadge = "${cfg.displayTitle()} • ${cfg.projectId}",
                isLoading = isInteractiveLoading,
                errorMessage = state.errorMessage,
                showActionButtons = true,
                onOneTapGoogle = {
                    if (isInteractiveLoading) return@TenantAutoConnectingScaffold
                    val tenantAuth = runCatching {
                        TenantFirebaseManager.getTenantAuth(context, cfg)
                    }.getOrNull()
                    if (tenantAuth == null) {
                        gateState = state.copy(errorMessage = "Konfigurasi server bisnis belum valid.")
                        return@TenantAutoConnectingScaffold
                    }
                    isInteractiveLoading = true
                    AuthManager.signInTenantInteractive(
                        context = context,
                        credentialManager = credentialManager,
                        scope = scope,
                        tenantAuth = tenantAuth,
                        tenantWebClientId = cfg.webClientId,
                        loginHintEmail = cleanEmail,
                        onAuthSuccess = { tenantUser ->
                            isInteractiveLoading = false
                            TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, cfg)
                            gateState = TenantGateUiState.Ready(
                                ResolvedTenantSession(
                                    masterUid = masterUid,
                                    dataUid = tenantUser.uid,
                                    backend = cfg
                                )
                            )
                        },
                        onAuthError = { msg ->
                            isInteractiveLoading = false
                            gateState = state.copy(errorMessage = msg)
                        },
                        onAuthCancelled = {
                            isInteractiveLoading = false
                        }
                    )
                },
                onBrowserGoogle = {
                    if (isInteractiveLoading || activity == null) return@TenantAutoConnectingScaffold
                    val tenantAuth = runCatching {
                        TenantFirebaseManager.getTenantAuth(context, cfg)
                    }.getOrNull()
                    if (tenantAuth == null) {
                        gateState = state.copy(errorMessage = "Konfigurasi server bisnis belum valid.")
                        return@TenantAutoConnectingScaffold
                    }
                    isInteractiveLoading = true
                    AuthManager.signInTenantWithWebOAuth(
                        context = activity,
                        scope = scope,
                        tenantAuth = tenantAuth,
                        loginHintEmail = cleanEmail,
                        onAuthSuccess = { tenantUser ->
                            isInteractiveLoading = false
                            TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, cfg)
                            gateState = TenantGateUiState.Ready(
                                ResolvedTenantSession(
                                    masterUid = masterUid,
                                    dataUid = tenantUser.uid,
                                    backend = cfg
                                )
                            )
                        },
                        onAuthError = { msg ->
                            isInteractiveLoading = false
                            gateState = state.copy(errorMessage = msg)
                        },
                        onAuthCancelled = {
                            isInteractiveLoading = false
                        }
                    )
                },
                onRefreshAndReconnect = {
                    if (isInteractiveLoading) return@TenantAutoConnectingScaffold
                    scope.launch {
                        isInteractiveLoading = true
                        TenantFirebaseManager.resetTenantAppInstance(context, cfg)
                        val masterDb = FirestoreProvider.getDatabase(context)
                        val refreshedCfg = TenantFirebaseManager.resolveBackendFromMasterCloud(
                            context = context,
                            masterDb = masterDb,
                            masterEmail = cleanEmail,
                            forceServer = true
                        ).getOrNull()
                        if (refreshedCfg == null) {
                            // Server BYOB was detached/disabled by Super Admin -> cleanly enter Master
                            isInteractiveLoading = false
                            gateState = TenantGateUiState.Ready(
                                ResolvedTenantSession(
                                    masterUid = masterUid,
                                    dataUid = masterUid,
                                    backend = null
                                )
                            )
                            return@launch
                        }
                        val authProbe = FirebaseTenantAutoProvisioner.probeAuthInitializationPublic(
                            apiKey = refreshedCfg.apiKey,
                            projectId = refreshedCfg.projectId
                        )
                        if (authProbe.status == FirebaseTenantAutoProvisioner.AuthProbeStatus.CONFIGURATION_NOT_FOUND) {
                            isInteractiveLoading = false
                            gateState = TenantGateUiState.NeedsOneTapConsent(
                                config = refreshedCfg,
                                errorMessage = AuthManager.formatTenantAuthError(
                                    rawMessage = "CONFIGURATION_NOT_FOUND",
                                    projectId = refreshedCfg.projectId,
                                    usedBrowserOAuth = false
                                )
                            )
                            return@launch
                        }
                        isInteractiveLoading = false
                        gateState = resolveNextGateState(
                            context = context,
                            masterUid = masterUid,
                            cleanEmail = cleanEmail,
                            targetConfig = refreshedCfg,
                            currentState = TenantGateUiState.ResolvingCloudRoute
                        )
                    }
                },
                onAutoRepairServer = if (showAutoRepairAction) {
                    {
                        dismissedRecoveryThisSession = false
                        pendingRecovery = PendingAutoDbRecovery(
                            projectId = cfg.projectId,
                            databaseId = cfg.effectiveDatabaseId(),
                            isByobTenant = true,
                            displayName = cfg.displayTitle().ifBlank { cleanEmail.substringBefore("@") },
                            rawError = state.errorMessage.orEmpty()
                        )
                        requestCloudTokenFor(CloudOAuthPurpose.AUTO_REBUILD_DELETED_DB, silentOnly = false)
                    }
                } else {
                    null
                },
                onSwitchAccount = {
                    TenantFirebaseManager.signOutAllTenantSessions(context)
                    onSwitchGoogleAccount()
                }
            )
        }
    }
}

@Composable
private fun RemoteByobActivationPromptScaffold(
    license: SuperUserLicense,
    userEmail: String,
    isLoading: Boolean,
    progressMessage: String,
    errorMessage: String?,
    pendingProjectId: String? = null,
    approvedPoolServer: ByobPoolServer? = null,
    onActivateWithApprovedPool: (ByobPoolServer) -> Unit = {},
    onActivateNow: () -> Unit,
    onPickGoogleServicesJson: () -> Unit = {},
    onOpenFirebaseConsole: () -> Unit = {},
    onDismissLater: () -> Unit,
    onSwitchAccount: () -> Unit
) {
    val context = LocalContext.current
    val hasFirebaseTosOrOAuthError = remember(errorMessage) {
        val msg = errorMessage.orEmpty()
        msg.contains("403", ignoreCase = true) ||
            msg.contains("permission", ignoreCase = true) ||
            msg.contains("console.firebase.google.com", ignoreCase = true) ||
            msg.contains("Syarat", ignoreCase = true) ||
            msg.contains("dibatalkan", ignoreCase = true) ||
            msg.contains("access_denied", ignoreCase = true) ||
            msg.contains("OAuth", ignoreCase = true)
    }
    var showZeroOAuthMode by remember { mutableStateOf(false) }
    LaunchedEffect(hasFirebaseTosOrOAuthError) {
        if (hasFirebaseTosOrOAuthError) {
            showZeroOAuthMode = true
        }
    }

    fun copyToClipboard(label: String, text: String) {
        if (text.isBlank()) {
            Toast.makeText(context, "$label tidak tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label berhasil disalin!", Toast.LENGTH_SHORT).show()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(60.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = "Aktivasi Server Pribadi",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Text(
                        text = "Aktivasi Server Pribadi",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = license.byobActivationNote.ifBlank {
                            "Super Admin meminta pengaktifan Server Firebase Pribadi khusus usaha Anda. Pilih cara paling mudah di bawah — tetap berjalan penuh walau status OAuth masih Testing."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Kuota Akun Sendiri",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Akun Google: $userEmail",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (isLoading) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                            Text(
                                text = progressMessage.ifBlank { "Menyiapkan Proyek Firebase pribadi Anda..." },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    textAlign = TextAlign.Center
                                )
                                if (!pendingProjectId.isNullOrBlank()) {
                                    Text(
                                        text = "Proyek tersimpan: $pendingProjectId (akan dilanjutkan otomatis agar kuota hemat)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    // Option 0: Instant Zero-OAuth Master Pool Server (works 100% even in Testing mode!)
                    if (approvedPoolServer != null) {
                        Button(
                            onClick = { onActivateWithApprovedPool(approvedPoolServer) },
                            enabled = !isLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = LedgerTokens.InflowGreen),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("remote_byob_activate_pool_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Aktifkan Instan Tanpa OAuth (${approvedPoolServer.firebaseProjectId})",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Option 1: 1-Click OAuth Auto-Provision (for Test Users / Public OAuth)
                    Button(
                        onClick = onActivateNow,
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("remote_byob_activate_now_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (!pendingProjectId.isNullOrBlank()) {
                                "Lanjutkan Aktivasi ($pendingProjectId)"
                            } else {
                                "Aktifkan Server Pribadi (1 Klik)"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Direct 1-tap Firebase Console button whenever 403/ToS occurs
                    if (hasFirebaseTosOrOAuthError) {
                        FilledTonalButton(
                            onClick = onOpenFirebaseConsole,
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("remote_byob_open_firebase_console_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Buka Firebase Console (Setujui Syarat 1x)",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Option 2: Zero-OAuth Client Personal Server via google-services.json (100% Testing-Mode-Safe!)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                onClick = { showZeroOAuthMode = !showZeroOAuthMode },
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("remote_byob_toggle_zero_oauth_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Mode Tanpa OAuth (Impor google-services.json)",
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Start
                                )
                                Icon(
                                    imageVector = if (showZeroOAuthMode) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showZeroOAuthMode) "Tutup" else "Buka"
                                )
                            }

                            AnimatedVisibility(visible = showZeroOAuthMode) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Tetap berjalan 100% walaupun status OAuth aplikasi masih Testing (belum Public) dan tanpa daftar penguji:\n" +
                                            "1. Buka Firebase Console pakai akun $userEmail, buat proyek baru & tambah aplikasi Android.\n" +
                                            "2. Tempel SHA-1 & SHA-256, aktifkan Auth Google + Firestore (tempel Rules), lalu unduh google-services.json.\n" +
                                            "3. Ketuk tombol impor di bawah.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                copyToClipboard(
                                                    "Package Name",
                                                    TenantFirebaseManager.readAppPackageName(context)
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("remote_byob_copy_pkg_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Package")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                copyToClipboard(
                                                    "SHA-1",
                                                    TenantFirebaseManager.readRuntimeSigningSha1(context)
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("remote_byob_copy_sha1_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("SHA-1")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                copyToClipboard(
                                                    "SHA-256",
                                                    TenantFirebaseManager.readRuntimeSigningSha256(context)
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("remote_byob_copy_sha256_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("SHA-256")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                copyToClipboard(
                                                    "firestore.rules",
                                                    FirebaseTenantAutoProvisioner.loadBundledTenantRules(context)
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("remote_byob_copy_rules_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Rules")
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = onOpenFirebaseConsole,
                                            enabled = !isLoading,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("remote_byob_console_helper_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Console")
                                        }
                                        FilledTonalButton(
                                            onClick = onPickGoogleServicesJson,
                                            enabled = !isLoading,
                                            modifier = Modifier
                                                .weight(1.4f)
                                                .heightIn(min = 48.dp)
                                                .testTag("remote_byob_import_json_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Impor JSON", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onDismissLater,
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("remote_byob_dismiss_later_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Nanti Saja (Lanjut Dulu)")
                    }

                    TextButton(
                        onClick = onSwitchAccount,
                        enabled = !isLoading,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("remote_byob_switch_account_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Ganti Akun Google",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Ganti Akun Google")
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoRebuildDeletedDatabaseScaffold(
    target: PendingAutoDbRecovery,
    isLoading: Boolean,
    progressMessage: String,
    errorMessage: String?,
    onRebuildNow: () -> Unit,
    onContinueAnyway: () -> Unit,
    onSwitchAccount: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = "Pemulihan Database Otomatis",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Text(
                        text = "Membuat Ulang Database Baru",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Database Firebase (${target.projectId}) terdeteksi sudah dihapus atau kosong. Aplikasi otomatis membuatkan database baru dengan alur & aturan keamanan yang sama persis — dengan data awal bersih kosong.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudSync,
                                contentDescription = "Target Proyek",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${target.projectId} • ${target.databaseId}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (isLoading) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                            Text(
                                text = progressMessage.ifBlank { "Membuat ulang database & aturan keamanan..." },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Button(
                        onClick = onRebuildNow,
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("auto_rebuild_deleted_db_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Buat Database Baru Otomatis (1 Klik)",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = onContinueAnyway,
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("auto_rebuild_skip_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Lanjut Tanpa Membuat Ulang")
                    }

                    TextButton(
                        onClick = onSwitchAccount,
                        enabled = !isLoading,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("auto_rebuild_switch_account_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Ganti Akun Google",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Ganti Akun Google")
                    }
                }
            }
        }
    }
}

private fun resolveNextGateState(
    context: android.content.Context,
    masterUid: String,
    cleanEmail: String,
    targetConfig: TenantFirebaseBackendConfig?,
    currentState: TenantGateUiState
): TenantGateUiState {
    if (targetConfig == null || !targetConfig.isConfigured()) {
        TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, null)
        return TenantGateUiState.Ready(
            ResolvedTenantSession(
                masterUid = masterUid,
                dataUid = masterUid,
                backend = null
            )
        )
    }
    val existingUser = runCatching {
        TenantFirebaseManager.getTenantAuth(context, targetConfig).currentUser
    }.getOrNull()
    val sameEmail = existingUser != null &&
        (existingUser.email.isNullOrBlank() || existingUser.email.equals(cleanEmail, ignoreCase = true))
    if (sameEmail && existingUser != null) {
        TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, targetConfig)
        return TenantGateUiState.Ready(
            ResolvedTenantSession(
                masterUid = masterUid,
                dataUid = existingUser.uid,
                backend = targetConfig
            )
        )
    }
    if (currentState is TenantGateUiState.NeedsOneTapConsent &&
        currentState.config.fingerprint() == targetConfig.fingerprint()
    ) {
        return currentState
    }
    return TenantGateUiState.ConnectingTenantAuth(targetConfig)
}

@Composable
private fun TenantAutoConnectingScaffold(
    title: String,
    subtitle: String,
    serverBadge: String,
    isLoading: Boolean,
    errorMessage: String?,
    showActionButtons: Boolean,
    onOneTapGoogle: () -> Unit,
    onBrowserGoogle: () -> Unit,
    onSwitchAccount: () -> Unit,
    onRefreshAndReconnect: (() -> Unit)? = null,
    onAutoRepairServer: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (showActionButtons) Icons.Rounded.CloudDone else Icons.Rounded.CloudSync,
                                contentDescription = title,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (serverBadge.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Server Terisolasi",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = serverBadge,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (isLoading) {
                        Spacer(modifier = Modifier.height(4.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp
                        )
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (showActionButtons) {
                        Button(
                            onClick = onOneTapGoogle,
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("tenant_connect_google_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = "Lanjutkan dengan Google",
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedButton(
                            onClick = onBrowserGoogle,
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("tenant_connect_browser_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInBrowser,
                                contentDescription = "Sambungkan via Browser",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Sambungkan via Browser Google")
                        }

                        if (onAutoRepairServer != null) {
                            FilledTonalButton(
                                onClick = onAutoRepairServer,
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("tenant_auto_repair_server_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoFixHigh,
                                    contentDescription = "Perbaiki Server Otomatis",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Perbaiki Server BYOB Otomatis", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (onRefreshAndReconnect != null) {
                            FilledTonalButton(
                                onClick = onRefreshAndReconnect,
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("tenant_refresh_server_config_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Muat Ulang Konfigurasi",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Muat Ulang Konfigurasi & Coba Lagi", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        TextButton(
                            onClick = onSwitchAccount,
                            enabled = !isLoading,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tenant_switch_account_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Ganti Akun Google",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Ganti Akun Google")
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun android.content.Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}
