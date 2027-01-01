package com.bukukredit.bukukredit.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.AutoByobRegistrationOrchestrator
import com.bukukredit.bukukredit.data.firebase.FirebaseTenantAutoProvisioner
import com.bukukredit.bukukredit.data.firebase.GoogleServicesJsonParser
import com.bukukredit.bukukredit.data.firebase.TenantConnectionTestResult
import com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.MonetAlertDialog as AlertDialog
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

private val CLOUD_PROVISION_SCOPES = listOf(
    Scope("https://www.googleapis.com/auth/cloud-platform"),
    Scope("https://www.googleapis.com/auth/firebase"),
    Scope("https://www.googleapis.com/auth/userinfo.email")
)

/**
 * Super Admin 1-Click Multi-Project Firebase (BYOB) Dialog.
 *
 * Designed for effortless 1-click operation:
 *  - Tap "Pilih Proyek Firebase (1 Klik)" -> auto-authorizes Google Cloud, lists the Super Admin's
 *    real Firebase projects (or creates a new one), and tapping any project immediately applies
 *    all 3 BYOB rules (APK + SHA-1/SHA-256 + Google Sign-In, firestore.rules, Hybrid Routing)
 *    and saves live to the target account.
 *  - Or tap "Impor google-services.json (1 Klik)" -> picks the JSON file and activates BYOB instantly.
 *  - Advanced/manual settings remain tucked inside a collapsible accordion.
 */
@Composable
fun TenantFirebaseBackendDialog(
    license: SuperUserLicense,
    isMutating: Boolean,
    byobPoolServers: List<ByobPoolServer> = emptyList(),
    isPoolMode: Boolean = false,
    onDismiss: () -> Unit,
    onOpenGuide: () -> Unit,
    onSaveBackend: (
        config: TenantFirebaseBackendConfig,
        optionalAppCheckToken: String?,
        onDone: () -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var enabled by remember(license.id) { mutableStateOf(license.firebaseBackendEnabled) }
    var label by remember(license.id) {
        mutableStateOf(
            license.firebaseBackendLabel.ifBlank {
                license.displayName.ifBlank { license.email.substringBefore("@") }
            }
        )
    }
    var projectId by remember(license.id) { mutableStateOf(license.firebaseProjectId) }
    var apiKey by remember(license.id) { mutableStateOf(license.firebaseApiKey) }
    var applicationId by remember(license.id) { mutableStateOf(license.firebaseApplicationId) }
    var databaseId by remember(license.id) {
        mutableStateOf(license.firebaseDatabaseId.ifBlank { TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID })
    }
    var webClientId by remember(license.id) { mutableStateOf(license.firebaseWebClientId) }
    var storageBucket by remember(license.id) { mutableStateOf(license.firebaseStorageBucket) }
    var gcmSenderId by remember(license.id) { mutableStateOf(license.firebaseGcmSenderId) }
    var appCheckDebugToken by remember(license.id) { mutableStateOf(license.firebaseAppCheckDebugToken) }

    // 1-Click Cloud Discovery & Provisioning State (volatile OAuth token in RAM only!)
    var cloudAccessToken by remember { mutableStateOf("") }
    var authorizedEmail by remember { mutableStateOf<String?>(null) }
    var isAuthorizingOrLoadingProjects by remember { mutableStateOf(false) }
    var showProjectPicker by remember { mutableStateOf(false) }
    var discoveredProjects by remember { mutableStateOf<List<FirebaseTenantAutoProvisioner.FirebaseProjectSummary>>(emptyList()) }
    var projectDiscoveryError by remember { mutableStateOf<String?>(null) }

    // Auto-create new Firebase project state
    var showCreateProjectRow by remember { mutableStateOf(false) }
    var newProjectIdInput by remember(license.id) {
        mutableStateOf(
            FirebaseTenantAutoProvisioner.suggestProjectId(
                clientLabelOrEmail = license.displayName.ifBlank { license.email },
                randomSuffix = Random.nextInt(1000, 9999).toString()
            )
        )
    }

    // Live 3-step execution state
    var isProvisioning by remember { mutableStateOf(false) }
    var activeProvisionStep by remember { mutableIntStateOf(0) }
    var provisionStatusMessage by remember { mutableStateOf("") }
    var autoProvisionReport by remember { mutableStateOf<FirebaseTenantAutoProvisioner.AutoProvisionReport?>(null) }

    // Collapsible Advanced Settings State
    var showAdvancedSettings by remember { mutableStateOf(false) }
    var showPasteJsonBox by remember { mutableStateOf(false) }
    var pastedJsonText by remember { mutableStateOf("") }
    var showManualTokenBox by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<TenantConnectionTestResult?>(null) }
    var statusFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    // Always wipe volatile OAuth2 token when dialog leaves composition
    DisposableEffect(Unit) {
        onDispose {
            cloudAccessToken = ""
        }
    }

    fun currentConfigSnapshot(
        forceEnabled: Boolean = enabled,
        overrideProjectId: String = projectId,
        overrideLabel: String = label
    ): TenantFirebaseBackendConfig =
        TenantFirebaseBackendConfig(
            enabled = forceEnabled,
            label = overrideLabel.ifBlank { license.displayName.ifBlank { overrideProjectId } },
            projectId = overrideProjectId,
            apiKey = apiKey,
            applicationId = applicationId,
            databaseId = databaseId,
            webClientId = webClientId,
            storageBucket = storageBucket,
            gcmSenderId = gcmSenderId,
            appCheckDebugToken = appCheckDebugToken,
            ownerEmail = license.email
        ).normalized()

    fun loadRealFirebaseProjects(token: String) {
        scope.launch {
            isAuthorizingOrLoadingProjects = true
            projectDiscoveryError = null
            showProjectPicker = true
            val cleanToken = token.trim()
            authorizedEmail = FirebaseTenantAutoProvisioner.fetchAuthorizedAccountEmail(cleanToken)
            val result = FirebaseTenantAutoProvisioner.listAccessibleFirebaseProjects(cleanToken)
            isAuthorizingOrLoadingProjects = false
            result.onSuccess { list ->
                val filtered = list.filterNot {
                    it.projectId.equals(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID, ignoreCase = true)
                }
                discoveredProjects = filtered
                if (filtered.isEmpty()) {
                    showCreateProjectRow = true
                }
            }.onFailure { err ->
                projectDiscoveryError = err.localizedMessage ?: "Gagal memuat daftar proyek Firebase."
                showManualTokenBox = true
            }
        }
    }

    fun runOneClickProvisionForProject(
        targetProjectId: String,
        targetLabel: String,
        tokenToUse: String
    ) {
        if (isProvisioning || isMutating) return
        val cleanPid = targetProjectId.trim().lowercase()
        if (cleanPid.equals(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID, ignoreCase = true)) {
            projectDiscoveryError = "Proyek Server Utama ($cleanPid) tidak boleh dipakai sebagai server BYOB/Pool. Pilih proyek lain atau buat proyek baru."
            return
        }
        val cleanLbl = targetLabel.trim().ifBlank { license.displayName.ifBlank { cleanPid } }
        scope.launch {
            isProvisioning = true
            activeProvisionStep = 0
            provisionStatusMessage = "Menghubungkan ke proyek $cleanPid..."
            statusFeedback = null
            autoProvisionReport = null
            projectId = cleanPid
            label = cleanLbl
            enabled = true

            val baseCfg = currentConfigSnapshot(
                forceEnabled = true,
                overrideProjectId = cleanPid,
                overrideLabel = cleanLbl
            )
            val report = FirebaseTenantAutoProvisioner.provisionTargetFirebaseProject(
                context = context,
                accessToken = tokenToUse,
                baseConfig = baseCfg,
                applyRule1AuthAndSha = true,
                applyRule2FirestoreRules = true,
                onProgress = { idx, msg ->
                    activeProvisionStep = idx
                    provisionStatusMessage = msg
                }
            )

            // Sync pulled Firebase config into local state
            val resolved = report.resolvedConfig
            projectId = resolved.projectId
            apiKey = resolved.apiKey
            applicationId = resolved.applicationId
            webClientId = resolved.webClientId
            storageBucket = resolved.storageBucket
            gcmSenderId = resolved.gcmSenderId

            val stepsCollector = report.steps.toMutableList()
            val validForHybrid = resolved.validateForSave()
            if (validForHybrid.isSuccess) {
                activeProvisionStep = 3
                provisionStatusMessage = "Aturan 3/3: Mengaktifkan server untuk ${license.email}..."
                stepsCollector += FirebaseTenantAutoProvisioner.ProvisionStepOutcome(
                    ruleNumber = 3,
                    title = "Hybrid Lisensi, Routing Staf & Push",
                    status = FirebaseTenantAutoProvisioner.ProvisionStepStatus.SUCCESS,
                    detail = "Server khusus aktif otomatis untuk ${license.email} dan semua stafnya tanpa pengaturan manual."
                )
                val finalSuccess = report.overallSuccess
                autoProvisionReport = FirebaseTenantAutoProvisioner.AutoProvisionReport(
                    overallSuccess = finalSuccess,
                    resolvedConfig = resolved,
                    steps = stepsCollector,
                    summary = if (finalSuccess) {
                        "Selesai! Semua 3 aturan berhasil diterapkan ke $cleanPid."
                    } else {
                        report.summary
                    },
                    authInitialized = report.authInitialized,
                    googleSignInEnabled = report.googleSignInEnabled,
                    authConsoleUrl = report.authConsoleUrl
                )
                // Wipe volatile token right after successful cloud push
                if (finalSuccess) {
                    cloudAccessToken = ""
                }
                isProvisioning = false
                onSaveBackend(resolved, appCheckDebugToken.trim()) {
                    if (finalSuccess) {
                        Toast.makeText(
                            context,
                            "Server Firebase '$cleanPid' langsung aktif untuk ${license.email}!",
                            Toast.LENGTH_LONG
                        ).show()
                        onDismiss()
                    }
                }
            } else {
                // Rule 1 couldn't pull config (e.g. 403/404) -> explain clearly without confusing cascade
                val hasRule1Failure = stepsCollector.any {
                    it.ruleNumber == 1 && it.status == FirebaseTenantAutoProvisioner.ProvisionStepStatus.FAILED
                }
                if (!hasRule1Failure) {
                    stepsCollector += FirebaseTenantAutoProvisioner.ProvisionStepOutcome(
                        ruleNumber = 3,
                        title = "Hybrid Lisensi, Routing Staf & Push",
                        status = FirebaseTenantAutoProvisioner.ProvisionStepStatus.FAILED,
                        detail = validForHybrid.exceptionOrNull()?.message
                            ?: "Konfigurasi Android belum lengkap. Coba impor google-services.json."
                    )
                }
                autoProvisionReport = FirebaseTenantAutoProvisioner.AutoProvisionReport(
                    overallSuccess = false,
                    resolvedConfig = resolved,
                    steps = stepsCollector,
                    summary = report.summary
                )
                isProvisioning = false
            }
        }
    }

    fun runOneClickCreateAndProvision() {
        if (isProvisioning || isMutating) return
        val cleanPid = newProjectIdInput.trim().lowercase()
        if (!FirebaseTenantAutoProvisioner.isValidProjectId(cleanPid)) {
            projectDiscoveryError = "ID Proyek harus 6-30 karakter (huruf kecil, angka, tanda hubung)."
            return
        }
        if (cloudAccessToken.trim().length < 20) {
            projectDiscoveryError = "Otorisasi Google Cloud diperlukan terlebih dahulu."
            return
        }
        scope.launch {
            isProvisioning = true
            activeProvisionStep = 0
            projectDiscoveryError = null
            autoProvisionReport = null
            provisionStatusMessage = "Membuat proyek Firebase baru '$cleanPid'..."
            val createRes = FirebaseTenantAutoProvisioner.createNewFirebaseProject(
                accessToken = cloudAccessToken,
                projectId = cleanPid,
                displayName = FirebaseTenantAutoProvisioner.sanitizeProjectDisplayName(
                    rawName = label.ifBlank { license.displayName.ifBlank { cleanPid } },
                    fallbackProjectId = cleanPid
                ),
                onStatus = { msg -> provisionStatusMessage = msg }
            )
            createRes.onSuccess { created ->
                discoveredProjects = (discoveredProjects + created).distinctBy { it.projectId }
                showCreateProjectRow = false
                isProvisioning = false
                runOneClickProvisionForProject(
                    targetProjectId = created.projectId,
                    targetLabel = created.displayName,
                    tokenToUse = cloudAccessToken
                )
            }.onFailure { err ->
                isProvisioning = false
                showProjectPicker = true
                showCreateProjectRow = true
                val msg = err.localizedMessage ?: "Gagal membuat proyek baru."
                if (msg.contains("already", ignoreCase = true) || msg.contains("409")) {
                    newProjectIdInput = FirebaseTenantAutoProvisioner.suggestProjectId(
                        clientLabelOrEmail = license.displayName.ifBlank { license.email },
                        randomSuffix = Random.nextInt(1000, 9999).toString()
                    )
                }
                projectDiscoveryError = msg
            }
        }
    }

    var pendingAutoCreateBrandNew by remember { mutableStateOf(false) }
    var pendingDirectRepairProjectId by remember { mutableStateOf<String?>(null) }

    // 1-Tap Google Play Services AuthorizationClient consent result handler
    val cloudAuthResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val shouldAutoCreate = pendingAutoCreateBrandNew
        val directRepairPid = pendingDirectRepairProjectId
        pendingAutoCreateBrandNew = false
        pendingDirectRepairProjectId = null
        if (activityResult.resultCode == Activity.RESULT_OK && activityResult.data != null) {
            runCatching {
                Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(activityResult.data)
            }.onSuccess { authResult ->
                val token = authResult.accessToken.orEmpty()
                if (token.isNotBlank()) {
                    cloudAccessToken = token
                    when {
                        !directRepairPid.isNullOrBlank() -> {
                            isAuthorizingOrLoadingProjects = false
                            runOneClickProvisionForProject(
                                targetProjectId = directRepairPid,
                                targetLabel = label.ifBlank { directRepairPid },
                                tokenToUse = token
                            )
                        }
                        shouldAutoCreate -> {
                            isAuthorizingOrLoadingProjects = false
                            runOneClickCreateAndProvision()
                        }
                        else -> loadRealFirebaseProjects(token)
                    }
                } else {
                    isAuthorizingOrLoadingProjects = false
                    projectDiscoveryError = "Token belum diterima dari Google. Coba ulangi atau gunakan Impor JSON."
                    showAdvancedSettings = true
                    showManualTokenBox = true
                }
            }.onFailure { err ->
                isAuthorizingOrLoadingProjects = false
                projectDiscoveryError = "Otorisasi gagal: ${err.localizedMessage ?: "Coba lagi."}"
            }
        } else {
            isAuthorizingOrLoadingProjects = false
            projectDiscoveryError = "Otorisasi Google dibatalkan."
        }
    }

    fun startOneClickFirebasePicker(
        autoCreateNewProject: Boolean = false,
        directRepairProjectId: String? = null
    ) {
        if (isAuthorizingOrLoadingProjects || isProvisioning) return
        projectDiscoveryError = null
        autoProvisionReport = null
        statusFeedback = null

        val cleanDirectPid = directRepairProjectId?.trim()?.lowercase()?.takeIf { it.isNotBlank() }

        // If we already have a fresh volatile token, proceed immediately!
        if (cloudAccessToken.trim().length >= 20) {
            when {
                cleanDirectPid != null -> runOneClickProvisionForProject(
                    targetProjectId = cleanDirectPid,
                    targetLabel = label.ifBlank { cleanDirectPid },
                    tokenToUse = cloudAccessToken
                )
                autoCreateNewProject -> runOneClickCreateAndProvision()
                else -> loadRealFirebaseProjects(cloudAccessToken)
            }
            return
        }

        scope.launch {
            isAuthorizingOrLoadingProjects = true
            pendingAutoCreateBrandNew = autoCreateNewProject && cleanDirectPid == null
            pendingDirectRepairProjectId = cleanDirectPid
            runCatching {
                val request = AuthorizationRequest.builder()
                    .setRequestedScopes(CLOUD_PROVISION_SCOPES)
                    .build()
                Identity.getAuthorizationClient(context).authorize(request).await()
            }.onSuccess { authResult ->
                if (authResult.hasResolution()) {
                    val intentSender = authResult.pendingIntent?.intentSender
                    if (intentSender != null) {
                        cloudAuthResolutionLauncher.launch(
                            IntentSenderRequest.Builder(intentSender).build()
                        )
                    } else {
                        pendingAutoCreateBrandNew = false
                        pendingDirectRepairProjectId = null
                        isAuthorizingOrLoadingProjects = false
                        projectDiscoveryError = "Izin Google Cloud tidak tersedia otomatis. Gunakan Impor google-services.json."
                    }
                } else {
                    pendingAutoCreateBrandNew = false
                    pendingDirectRepairProjectId = null
                    val token = authResult.accessToken.orEmpty()
                    if (token.isNotBlank()) {
                        cloudAccessToken = token
                        when {
                            cleanDirectPid != null -> {
                                isAuthorizingOrLoadingProjects = false
                                runOneClickProvisionForProject(
                                    targetProjectId = cleanDirectPid,
                                    targetLabel = label.ifBlank { cleanDirectPid },
                                    tokenToUse = token
                                )
                            }
                            autoCreateNewProject -> {
                                isAuthorizingOrLoadingProjects = false
                                runOneClickCreateAndProvision()
                            }
                            else -> loadRealFirebaseProjects(token)
                        }
                    } else {
                        isAuthorizingOrLoadingProjects = false
                        projectDiscoveryError = "Token Google Cloud kosong. Coba Impor google-services.json."
                    }
                }
            }.onFailure { err ->
                pendingAutoCreateBrandNew = false
                pendingDirectRepairProjectId = null
                isAuthorizingOrLoadingProjects = false
                projectDiscoveryError =
                    "Layanan otorisasi cepat belum siap (${err.localizedMessage ?: "perlu login"}). Anda tetap bisa memakai 1-Klik Impor google-services.json di bawah."
            }
        }
    }

    // 1-Click JSON Import: parses AND immediately saves & activates BYOB!
    fun importJsonAndActivateImmediately(rawJson: String, autoSave: Boolean = true) {
        val pkg = TenantFirebaseManager.readAppPackageName(context)
        GoogleServicesJsonParser.parse(rawJson, expectedPackageName = pkg)
            .onSuccess { parsed ->
                val cfg = parsed.config.copy(
                    enabled = true,
                    label = label.ifBlank { license.displayName.ifBlank { parsed.config.projectId } },
                    databaseId = databaseId.ifBlank { TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID },
                    appCheckDebugToken = appCheckDebugToken.trim(),
                    ownerEmail = license.email
                ).normalized()

                enabled = true
                label = cfg.label
                projectId = cfg.projectId
                apiKey = cfg.apiKey
                applicationId = cfg.applicationId
                webClientId = cfg.webClientId
                storageBucket = cfg.storageBucket
                gcmSenderId = cfg.gcmSenderId
                showPasteJsonBox = false
                pastedJsonText = ""
                testResult = null

                if (autoSave && cfg.validateForSave().isSuccess) {
                    onSaveBackend(cfg, appCheckDebugToken.trim()) {
                        Toast.makeText(
                            context,
                            "Server '${cfg.projectId}' aktif otomatis untuk ${license.email}!",
                            Toast.LENGTH_LONG
                        ).show()
                        onDismiss()
                    }
                } else {
                    val warnNote = if (parsed.warnings.isNotEmpty()) " ${parsed.warnings.joinToString(" ")}" else ""
                    statusFeedback = true to "Konfigurasi '${cfg.projectId}' berhasil dibaca.$warnNote"
                }
            }
            .onFailure { err ->
                statusFeedback = false to (err.localizedMessage ?: "File google-services.json tidak valid.")
            }
    }

    // Zero-permission SAF Document Picker for 1-click google-services.json import
    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.onSuccess { text ->
            if (text.isBlank()) {
                statusFeedback = false to "File yang dipilih kosong."
            } else {
                importJsonAndActivateImmediately(text, autoSave = true)
            }
        }.onFailure { err ->
            statusFeedback = false to (err.localizedMessage ?: "Tidak dapat membaca file JSON.")
        }
    }

    val isCurrentlyActiveByob = !isPoolMode && license.firebaseBackendEnabled && license.firebaseProjectId.isNotBlank()

    AlertDialog(
        onDismissRequest = { if (!isMutating && !isProvisioning) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.CloudDone,
                contentDescription = if (isPoolMode) "Tambah Server Auto-BYOB" else "Server Firebase Khusus BYOB",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isPoolMode) "Server Auto-BYOB (1 Klik)" else "Server Firebase Khusus",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isPoolMode) {
                        "Siapkan sekali — semua pendaftar Super User baru otomatis langsung memakai server ini."
                    } else {
                        "${license.displayName.ifBlank { license.email }} • ${license.email}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            val dialogScrollState = rememberScrollState()
            LaunchedEffect(showCreateProjectRow) {
                if (showCreateProjectRow) {
                    dialogScrollState.animateScrollTo(dialogScrollState.maxValue)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(dialogScrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // =========================================================================
                // 1. COMPACT STATUS CARD
                // =========================================================================
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isCurrentlyActiveByob) {
                        LedgerTokens.InflowGreen.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isCurrentlyActiveByob) LedgerTokens.InflowGreen.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = when {
                                    isPoolMode -> "Otomatis untuk Semua Pendaftar Baru"
                                    isCurrentlyActiveByob -> "BYOB Aktif • ${license.firebaseProjectId}"
                                    else -> "Mode Server Utama"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrentlyActiveByob) LedgerTokens.InflowGreen
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    isPoolMode -> "Pilih 1 proyek Firebase (atau buat baru). Aturan APK, Google Sign-In & Keamanan dipasang otomatis sekali."
                                    isCurrentlyActiveByob -> "100% data bisnis akun & stafnya terpisah di Firebase khusus."
                                    else -> "Ketuk 1 tombol di bawah untuk memindahkan akun ini ke Firebase khusus."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isCurrentlyActiveByob) {
                            Spacer(Modifier.width(6.dp))
                            TextButton(
                                onClick = {
                                    if (isMutating || isProvisioning) return@TextButton
                                    val disabledCfg = currentConfigSnapshot(forceEnabled = false)
                                    onSaveBackend(disabledCfg, null) {
                                        Toast.makeText(
                                            context,
                                            "Server khusus dinonaktifkan — kembali ke Server Utama.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        onDismiss()
                                    }
                                },
                                enabled = !isMutating && !isProvisioning,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("byob_quick_disable_button")
                            ) {
                                Icon(
                                    Icons.Rounded.CloudOff,
                                    contentDescription = "Nonaktifkan BYOB",
                                    tint = LedgerTokens.OutflowRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Matikan", color = LedgerTokens.OutflowRed)
                            }
                        }
                    }
                }

                // =========================================================================
                // 1A. DIRECT 1-TAP REPAIR FOR EXISTING BYOB / POOL PROJECT
                // =========================================================================
                val existingRepairProjectId = projectId.trim().lowercase()
                if (existingRepairProjectId.isNotBlank() &&
                    !existingRepairProjectId.equals(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID, ignoreCase = true)
                ) {
                    Button(
                        onClick = {
                            startOneClickFirebasePicker(
                                autoCreateNewProject = false,
                                directRepairProjectId = existingRepairProjectId
                            )
                        },
                        enabled = !isAuthorizingOrLoadingProjects && !isProvisioning && !isMutating,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("byob_direct_repair_project_button")
                    ) {
                        Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Perbaiki Auth & Rules ($existingRepairProjectId)",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // =========================================================================
                // 1B. ONE-CLICK BRAND-NEW DEDICATED / POOL PROJECT CREATION
                // =========================================================================
                Button(
                    onClick = { startOneClickFirebasePicker(autoCreateNewProject = true) },
                    enabled = !isAuthorizingOrLoadingProjects && !isProvisioning && !isMutating,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LedgerTokens.InflowGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("byob_one_click_create_new_project_button")
                ) {
                    Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            isPoolMode -> "Buat Proyek Pool Baru (1 Klik)"
                            isCurrentlyActiveByob -> "Buatkan Proyek BARU Otomatis (1 Klik)"
                            else -> "Buat Proyek Firebase BARU Otomatis (1 Klik)"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // =========================================================================
                // 2. SECONDARY: PICK EXISTING FIREBASE PROJECT (Auto-Apply 3 Rules)
                // =========================================================================
                FilledTonalButton(
                    onClick = { startOneClickFirebasePicker(autoCreateNewProject = false) },
                    enabled = !isAuthorizingOrLoadingProjects && !isProvisioning && !isMutating,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("byob_one_click_setup_button")
                ) {
                    if (isAuthorizingOrLoadingProjects) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Memuat Proyek Firebase Anda...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                isPoolMode -> "Pilih Proyek Firebase (1 Klik)"
                                isCurrentlyActiveByob -> "Atau Pilih Proyek Lain yang Sudah Ada"
                                else -> "Atau Pilih Proyek yang Sudah Ada"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // =========================================================================
                // 3. LIVE 3-STEP PROGRESS INDICATOR
                // =========================================================================
                AnimatedVisibility(
                    visible = isProvisioning,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = provisionStatusMessage.ifBlank { "Menyiapkan server Firebase..." },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { ((activeProvisionStep.coerceIn(0, 3) + 1) / 4f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Text(
                                text = "Otomatis: APK + SHA-1/256 + Google Sign-In • Keamanan Firestore • Aktivasi Akun",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // =========================================================================
                // 3B. STANDALONE ERROR BANNER (visible even if project picker is closed)
                // =========================================================================
                if (!showProjectPicker && !isProvisioning && !projectDiscoveryError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = projectDiscoveryError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // =========================================================================
                // 4. REAL FIREBASE PROJECT PICKER (1 Tap on any project -> Auto-Applies All 3 Rules!)
                // =========================================================================
                AnimatedVisibility(
                    visible = showProjectPicker && !isProvisioning,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Ketuk Proyek Firebase Tujuan",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (!authorizedEmail.isNullOrBlank()) {
                                        Text(
                                            text = "Akun Google: $authorizedEmail",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LedgerTokens.InflowGreen
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (cloudAccessToken.isNotBlank()) {
                                            loadRealFirebaseProjects(cloudAccessToken)
                                        } else {
                                            startOneClickFirebasePicker()
                                        }
                                    },
                                    modifier = Modifier.testTag("byob_refresh_projects_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Muat ulang daftar proyek",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (!projectDiscoveryError.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = projectDiscoveryError!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            if (discoveredProjects.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    discoveredProjects.forEach { proj ->
                                        val isSelectedCurrent = proj.projectId.equals(license.firebaseProjectId, ignoreCase = true)
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelectedCurrent) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelectedCurrent) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(enabled = !isProvisioning && !isMutating) {
                                                    runOneClickProvisionForProject(
                                                        targetProjectId = proj.projectId,
                                                        targetLabel = proj.displayName,
                                                        tokenToUse = cloudAccessToken
                                                    )
                                                }
                                                .testTag("byob_project_item_${proj.projectId}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.FolderShared,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Column {
                                                        Text(
                                                            text = proj.displayName,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = proj.projectId,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = "Terapkan ke ${proj.projectId}",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (!isAuthorizingOrLoadingProjects && projectDiscoveryError.isNullOrBlank()) {
                                Text(
                                    text = "Belum ada proyek Firebase pada akun Google ini. Buat proyek baru otomatis di bawah atau buka Firebase Console.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Quick "+ Buat Proyek Firebase Baru" Toggle & 1-Click Creator
                            if (!showCreateProjectRow) {
                                OutlinedButton(
                                    onClick = { showCreateProjectRow = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("byob_show_create_project_button")
                                ) {
                                    Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Buat Proyek Firebase Baru Otomatis")
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = newProjectIdInput,
                                        onValueChange = { newProjectIdInput = it.lowercase().filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '-' }.take(30) },
                                        label = { Text("ID Proyek Firebase Baru") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("byob_new_project_id_input")
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = { runOneClickCreateAndProvision() },
                                            enabled = !isProvisioning && cloudAccessToken.length >= 20,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("byob_create_and_activate_button")
                                        ) {
                                            Text("Buat & Aktifkan", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://console.firebase.google.com/"))
                                                    )
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Console")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // =========================================================================
                // 5. SECONDARY 1-CLICK OPTION: IMPORT google-services.json DIRECTLY
                // =========================================================================
                FilledTonalButton(
                    onClick = { jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    enabled = !isProvisioning && !isMutating,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("byob_import_json_file_button")
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Impor File google-services.json (1 Klik)", fontWeight = FontWeight.SemiBold)
                }

                // =========================================================================
                // 6. RESULT / FEEDBACK CARD (ONLY WHEN RELEVANT)
                // =========================================================================
                autoProvisionReport?.let { report ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (report.overallSuccess) {
                            LedgerTokens.InflowGreen.copy(alpha = 0.12f)
                        } else {
                            LedgerTokens.DueSoonAmber.copy(alpha = 0.14f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (report.overallSuccess) LedgerTokens.InflowGreen.copy(alpha = 0.45f)
                            else LedgerTokens.DueSoonAmber.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = report.summary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            report.steps.forEach { st ->
                                val (icon, tint) = when (st.status) {
                                    FirebaseTenantAutoProvisioner.ProvisionStepStatus.SUCCESS ->
                                        Icons.Rounded.CheckCircle to LedgerTokens.InflowGreen
                                    FirebaseTenantAutoProvisioner.ProvisionStepStatus.WARNING ->
                                        Icons.Rounded.Warning to LedgerTokens.DueSoonAmber
                                    FirebaseTenantAutoProvisioner.ProvisionStepStatus.FAILED ->
                                        Icons.Rounded.ErrorOutline to LedgerTokens.OutflowRed
                                    FirebaseTenantAutoProvisioner.ProvisionStepStatus.SKIPPED ->
                                        Icons.Rounded.AutoAwesome to MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Aturan ${st.ruleNumber}: ${st.title}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tint
                                        )
                                        Text(
                                            text = st.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            val hasRetryableIssue = !report.authInitialized ||
                                !report.googleSignInEnabled ||
                                report.steps.any {
                                    it.status == FirebaseTenantAutoProvisioner.ProvisionStepStatus.FAILED ||
                                        it.status == FirebaseTenantAutoProvisioner.ProvisionStepStatus.WARNING
                                }
                            val targetPid = report.resolvedConfig.projectId.ifBlank { projectId }.trim()
                            if (hasRetryableIssue && targetPid.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                if (!report.authInitialized || !report.googleSignInEnabled) {
                                    val consoleUrl = report.authConsoleUrl.ifBlank {
                                        "https://console.firebase.google.com/project/$targetPid/authentication/providers"
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(consoleUrl)).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }.onFailure {
                                                Toast.makeText(
                                                    context,
                                                    "Buka Firebase Console -> $targetPid -> Authentication -> Sign-in method -> Google",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("byob_open_auth_console_button")
                                    ) {
                                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Buka Firebase Console → Authentication",
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        if (cloudAccessToken.trim().length >= 20) {
                                            runOneClickProvisionForProject(
                                                targetProjectId = targetPid,
                                                targetLabel = report.resolvedConfig.label.ifBlank { label },
                                                tokenToUse = cloudAccessToken
                                            )
                                        } else {
                                            startOneClickFirebasePicker(directRepairProjectId = targetPid)
                                        }
                                    },
                                    enabled = !isProvisioning && !isMutating,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("byob_retry_rules_button")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Kirim Ulang Aturan 1 & 2 ($targetPid)",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                statusFeedback?.let { (ok, msg) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (ok) LedgerTokens.InflowGreen.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) LedgerTokens.InflowGreen else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // =========================================================================
                // 7. COMPACT FOOTER SHORTCUTS: PANDUAN & PENGATURAN LANJUTAN (COLLAPSED)
                // =========================================================================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenGuide,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("byob_open_guide_button")
                    ) {
                        Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Panduan")
                    }
                    OutlinedButton(
                        onClick = { showAdvancedSettings = !showAdvancedSettings },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("byob_toggle_advanced_button")
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Lanjutan")
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = if (showAdvancedSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // =========================================================================
                // 8. COLLAPSIBLE ADVANCED / MANUAL SETTINGS (HIDDEN BY DEFAULT)
                // =========================================================================
                AnimatedVisibility(
                    visible = showAdvancedSettings,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Aktifkan Server BYOB",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Switch(
                                checked = enabled,
                                onCheckedChange = { enabled = it },
                                modifier = Modifier.testTag("byob_enable_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showPasteJsonBox = !showPasteJsonBox },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("byob_paste_json_toggle_button")
                            ) {
                                Text(if (showPasteJsonBox) "Tutup JSON" else "Tempel JSON")
                            }
                            OutlinedButton(
                                onClick = { showManualTokenBox = !showManualTokenBox },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("byob_toggle_token_button")
                            ) {
                                Text(if (showManualTokenBox) "Tutup Token" else "Token Manual")
                            }
                        }

                        if (showPasteJsonBox) {
                            OutlinedTextField(
                                value = pastedJsonText,
                                onValueChange = { pastedJsonText = it },
                                label = { Text("Tempel isi google-services.json") },
                                minLines = 3,
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("byob_paste_json_input")
                            )
                            Button(
                                onClick = { importJsonAndActivateImmediately(pastedJsonText, autoSave = false) },
                                enabled = pastedJsonText.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("byob_parse_pasted_json_button")
                            ) {
                                Text("Isi Form dari JSON")
                            }
                        }

                        if (showManualTokenBox) {
                            OutlinedTextField(
                                value = cloudAccessToken,
                                onValueChange = { cloudAccessToken = it },
                                label = { Text("OAuth2 Access Token Sementara") },
                                placeholder = { Text("ya29.a0...") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("byob_cloud_token_input")
                            )
                            if (cloudAccessToken.trim().length >= 20) {
                                FilledTonalButton(
                                    onClick = { loadRealFirebaseProjects(cloudAccessToken) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Muat Proyek dari Token")
                                }
                            }
                        }

                        OutlinedTextField(
                            value = label,
                            onValueChange = { label = it.take(60) },
                            label = { Text("Label Server Klien") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byob_label_input")
                        )
                        OutlinedTextField(
                            value = projectId,
                            onValueChange = { projectId = it.trim().take(80); testResult = null },
                            label = { Text("Firebase Project ID *") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byob_project_id_input")
                        )
                        OutlinedTextField(
                            value = databaseId,
                            onValueChange = { databaseId = it.trim().take(128); testResult = null },
                            label = { Text("Firestore Database ID") },
                            placeholder = { Text("(default)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byob_database_id_input")
                        )
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it.trim().take(128); testResult = null },
                            label = { Text("Firebase API Key *") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byob_api_key_input")
                        )
                        OutlinedTextField(
                            value = applicationId,
                            onValueChange = { applicationId = it.trim().take(128); testResult = null },
                            label = { Text("Android App ID *") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byob_app_id_input")
                        )
                        OutlinedTextField(
                            value = webClientId,
                            onValueChange = { webClientId = it.trim().take(180) },
                            label = { Text("OAuth Web Client ID") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byob_web_client_id_input")
                        )
                        OutlinedTextField(
                            value = storageBucket,
                            onValueChange = { storageBucket = it.trim().take(160) },
                            label = { Text("Storage Bucket (Opsional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = gcmSenderId,
                            onValueChange = { gcmSenderId = it.filter { ch -> ch.isDigit() }.take(32) },
                            label = { Text("GCM Sender ID (Opsional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = appCheckDebugToken,
                            onValueChange = { appCheckDebugToken = it.trim().take(64) },
                            label = { Text("App Check Debug Token UUID (Opsional)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byob_appcheck_token_input")
                        )

                        OutlinedButton(
                            onClick = {
                                if (isTestingConnection) return@OutlinedButton
                                val cfg = currentConfigSnapshot(forceEnabled = true)
                                val validation = cfg.validateForSave()
                                if (validation.isFailure) {
                                    statusFeedback = false to (validation.exceptionOrNull()?.message ?: "Data belum lengkap.")
                                    return@OutlinedButton
                                }
                                scope.launch {
                                    isTestingConnection = true
                                    testResult = null
                                    testResult = TenantFirebaseManager.testTenantConnection(context, validation.getOrThrow())
                                    isTestingConnection = false
                                }
                            },
                            enabled = !isTestingConnection && !isProvisioning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("byob_test_connection_button")
                        ) {
                            if (isTestingConnection) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Menguji Koneksi...")
                            } else {
                                Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Tes Koneksi Server")
                            }
                        }

                        testResult?.let { res ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (res.reachable) LedgerTokens.InflowGreen.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "${res.title}\n${res.detail}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (res.reachable) LedgerTokens.InflowGreen else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (isMutating || isProvisioning) return@Button
                                val cfg = currentConfigSnapshot(forceEnabled = enabled)
                                val validation = cfg.validateForSave()
                                if (validation.isFailure) {
                                    statusFeedback = false to (validation.exceptionOrNull()?.message ?: "Data belum valid.")
                                    return@Button
                                }
                                onSaveBackend(validation.getOrThrow(), appCheckDebugToken.trim()) {
                                    Toast.makeText(
                                        context,
                                        if (enabled) "Konfigurasi Server Khusus disimpan!" else "Kembali ke Server Utama.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onDismiss()
                                }
                            },
                            enabled = !isMutating && !isProvisioning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("byob_save_manual_button")
                        ) {
                            Text("Simpan Pengaturan Manual", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (!isMutating && !isProvisioning) onDismiss() },
                enabled = !isMutating && !isProvisioning,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("byob_close_dialog_button")
            ) {
                Text("Tutup")
            }
        }
    )
}
