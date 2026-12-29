package com.bukukredit.bukukredit.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.FirebaseTenantAutoProvisioner
import com.bukukredit.bukukredit.data.firebase.GoogleServicesJsonParser
import com.bukukredit.bukukredit.data.firebase.TenantConnectionTestResult
import com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.MonetAlertDialog as AlertDialog
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private val CLOUD_PROVISION_SCOPES = listOf(
    Scope("https://www.googleapis.com/auth/cloud-platform"),
    Scope("https://www.googleapis.com/auth/firebase")
)

/**
 * Super Admin Multi-Project Firebase (BYOB) Management & 3-Rule Auto-Push Dialog.
 *
 * Allows Master Super Admin to:
 *  1) Automatically push all 3 rules directly to a client's Firebase project in one click:
 *       - Rule 1: Register Android App + upload APK SHA-1/SHA-256 + pull config + enable Google Sign-In
 *       - Rule 2: Deploy verified `firestore.rules` + optional App Check Debug Token sync
 *       - Rule 3: Push Hybrid Routing config to Master (`superUserLicenses` + `tenantBackendRoutes`) so
 *                 the target Super User and all of their staff connect automatically with zero settings
 *  2) Or import `google-services.json` (zero-permission SAF picker or paste) + live connection test.
 */
@Composable
fun TenantFirebaseBackendDialog(
    license: SuperUserLicense,
    isMutating: Boolean,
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

    // 3-Rule Auto-Push State (access token strictly in volatile memory — never saved!)
    var applyRule1AuthAndSha by remember { mutableStateOf(true) }
    var applyRule2FirestoreRules by remember { mutableStateOf(true) }
    var applyRule3HybridPush by remember { mutableStateOf(true) }
    var cloudAccessToken by remember { mutableStateOf("") }
    var cloudAuthStatusText by remember { mutableStateOf<String?>(null) }
    var showManualTokenBox by remember { mutableStateOf(false) }
    var isAuthorizingCloud by remember { mutableStateOf(false) }
    var isAutoProvisioning by remember { mutableStateOf(false) }
    var autoProvisionReport by remember { mutableStateOf<FirebaseTenantAutoProvisioner.AutoProvisionReport?>(null) }

    // JSON Import & Live Test State
    var showPasteJsonBox by remember { mutableStateOf(false) }
    var pastedJsonText by remember { mutableStateOf("") }
    var importFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<TenantConnectionTestResult?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }

    fun currentConfigSnapshot(forceEnabled: Boolean = enabled): TenantFirebaseBackendConfig =
        TenantFirebaseBackendConfig(
            enabled = forceEnabled,
            label = label,
            projectId = projectId,
            apiKey = apiKey,
            applicationId = applicationId,
            databaseId = databaseId,
            webClientId = webClientId,
            storageBucket = storageBucket,
            gcmSenderId = gcmSenderId,
            appCheckDebugToken = appCheckDebugToken,
            ownerEmail = license.email
        ).normalized()

    fun applyParsedJson(rawJson: String) {
        val pkg = TenantFirebaseManager.readAppPackageName(context)
        GoogleServicesJsonParser.parse(rawJson, expectedPackageName = pkg)
            .onSuccess { parsed ->
                val cfg = parsed.config
                enabled = true
                if (label.isBlank()) label = license.displayName.ifBlank { cfg.projectId }
                projectId = cfg.projectId
                apiKey = cfg.apiKey
                applicationId = cfg.applicationId
                webClientId = cfg.webClientId
                storageBucket = cfg.storageBucket
                gcmSenderId = cfg.gcmSenderId
                localError = null
                testResult = null
                val warnNote = if (parsed.warnings.isNotEmpty()) {
                    " Catatan: ${parsed.warnings.joinToString(" ")}"
                } else ""
                importFeedback = true to "Berhasil mengimpor proyek '${cfg.projectId}' ($pkg).$warnNote"
                showPasteJsonBox = false
                pastedJsonText = ""
            }
            .onFailure { err ->
                importFeedback = false to (err.localizedMessage ?: "Gagal membaca file google-services.json")
            }
    }

    // Zero-permission SAF Document Picker for google-services.json
    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.onSuccess { text ->
            if (text.isBlank()) {
                importFeedback = false to "File yang dipilih kosong."
            } else {
                applyParsedJson(text)
            }
        }.onFailure { err ->
            importFeedback = false to (err.localizedMessage ?: "Tidak dapat membaca file JSON.")
        }
    }

    // 1-Tap Google Play Services AuthorizationClient consent result handler
    val cloudAuthResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        isAuthorizingCloud = false
        if (activityResult.resultCode == Activity.RESULT_OK && activityResult.data != null) {
            runCatching {
                Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(activityResult.data)
            }.onSuccess { authResult ->
                val token = authResult.accessToken.orEmpty()
                if (token.isNotBlank()) {
                    cloudAccessToken = token
                    cloudAuthStatusText = "Otorisasi Google Cloud siap (token aktif di memori sementara)."
                    localError = null
                } else {
                    cloudAuthStatusText = "Token belum diterima. Anda dapat memakai opsi tempel Token Akses di bawah."
                    showManualTokenBox = true
                }
            }.onFailure { err ->
                cloudAuthStatusText = "Otorisasi dibatalkan/gagal: ${err.localizedMessage ?: "Coba opsi tempel token."}"
                showManualTokenBox = true
            }
        } else {
            cloudAuthStatusText = "Otorisasi Google Cloud dibatalkan."
        }
    }

    fun requestGoogleCloudAuthorization() {
        if (isAuthorizingCloud) return
        scope.launch {
            isAuthorizingCloud = true
            localError = null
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
                        isAuthorizingCloud = false
                        showManualTokenBox = true
                        cloudAuthStatusText = "Perlu persetujuan manual — tempel Token Akses Google Cloud di bawah."
                    }
                } else {
                    isAuthorizingCloud = false
                    val token = authResult.accessToken.orEmpty()
                    if (token.isNotBlank()) {
                        cloudAccessToken = token
                        cloudAuthStatusText = "Otorisasi Google Cloud aktif — siap kirim 3 aturan otomatis!"
                    } else {
                        showManualTokenBox = true
                        cloudAuthStatusText = "Token tidak tersedia otomatis — gunakan tempel Token Akses."
                    }
                }
            }.onFailure { err ->
                isAuthorizingCloud = false
                showManualTokenBox = true
                cloudAuthStatusText = "Otorisasi Play Services tidak tersedia (${err.localizedMessage ?: "perlu verifikasi OAuth"}). Gunakan tombol 'Tempel Token Akses' di bawah."
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isMutating && !isAutoProvisioning) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.CloudDone,
                contentDescription = "Server Firebase Khusus BYOB",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Server Firebase Khusus (BYOB)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${license.displayName.ifBlank { license.email }} • ${license.email}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Master Enable Toggle + Guide Shortcut
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (enabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Aktifkan Multi-Project Firebase",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (enabled) {
                                    "100% data bisnis akun & stafnya terisolasi di Firebase tujuan (tanpa setting di HP klien)"
                                } else {
                                    "Nonaktif — akun memakai Server Utama bersama"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = enabled,
                            onCheckedChange = {
                                enabled = it
                                localError = null
                            },
                            modifier = Modifier.testTag("byob_enable_switch")
                        )
                    }
                }

                // =========================================================================
                // 3-RULE AUTOMATIC PUSH SECTION (Direct from Super Admin to Target Project)
                // =========================================================================
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RocketLaunch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Kirim & Terapkan 3 Aturan Otomatis",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Cukup isi Project ID klien di bawah lalu kirim semua aturan langsung dari menu Super Admin ini:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Rule 1 checkbox
                        RuleToggleRow(
                            checked = applyRule1AuthAndSha,
                            onCheckedChange = { applyRule1AuthAndSha = it },
                            title = "Aturan 1 • Google Sign-In & Sertifikat APK",
                            subtitle = "Daftarkan APK + upload SHA-1 & SHA-256 + tarik config + aktifkan login Google",
                            testTag = "byob_rule1_checkbox"
                        )
                        // Rule 2 checkbox
                        RuleToggleRow(
                            checked = applyRule2FirestoreRules,
                            onCheckedChange = { applyRule2FirestoreRules = it },
                            title = "Aturan 2 • Keamanan Database & App Check",
                            subtitle = "Pasang firestore.rules resmi & sinkronkan token App Check ke tujuan",
                            testTag = "byob_rule2_checkbox"
                        )
                        // Rule 3 checkbox
                        RuleToggleRow(
                            checked = applyRule3HybridPush,
                            onCheckedChange = { applyRule3HybridPush = it },
                            title = "Aturan 3 • Hybrid Lisensi, Routing Staf & Push",
                            subtitle = "Terapkan ke akun tujuan & semua stafnya secara real-time (tanpa setting)",
                            testTag = "byob_rule3_checkbox"
                        )

                        if (applyRule1AuthAndSha || applyRule2FirestoreRules) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { requestGoogleCloudAuthorization() },
                                    enabled = !isAuthorizingCloud && !isAutoProvisioning,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("byob_authorize_cloud_button")
                                ) {
                                    if (isAuthorizingCloud) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (cloudAccessToken.isNotBlank()) "Terotorisasi" else "Otorisasi Cloud")
                                }
                                OutlinedButton(
                                    onClick = { showManualTokenBox = !showManualTokenBox },
                                    enabled = !isAutoProvisioning,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("byob_toggle_token_button")
                                ) {
                                    Text(if (showManualTokenBox) "Tutup Token" else "Tempel Token")
                                }
                            }

                            if (!cloudAuthStatusText.isNullOrBlank()) {
                                Text(
                                    text = cloudAuthStatusText!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (cloudAccessToken.isNotBlank()) LedgerTokens.InflowGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (showManualTokenBox) {
                                OutlinedTextField(
                                    value = cloudAccessToken,
                                    onValueChange = { cloudAccessToken = it },
                                    label = { Text("OAuth2 Access Token Google Cloud (Sementara)") },
                                    placeholder = { Text("ya29.a0...") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    supportingText = {
                                        Text("Tidak pernah disimpan ke database — hanya dipakai sekali untuk mengirim Aturan 1 & 2 via API resmi Google.")
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("byob_cloud_token_input")
                                )
                                TextButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    Uri.parse("https://developers.google.com/oauthplayground")
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Ambil Token Sementara di Google OAuth Playground")
                                }
                            }
                        }

                        // Primary 1-Click Auto-Push CTA
                        Button(
                            onClick = {
                                if (isAutoProvisioning || isMutating) return@Button
                                localError = null
                                autoProvisionReport = null
                                val cleanPid = projectId.trim()
                                if (!FirebaseTenantAutoProvisioner.isValidProjectId(cleanPid)) {
                                    localError = "Isi Project ID Firebase tujuan terlebih dahulu (contoh: bisnis-klien-123)."
                                    return@Button
                                }
                                val needsCloudApi = applyRule1AuthAndSha || applyRule2FirestoreRules
                                if (needsCloudApi && cloudAccessToken.trim().length < 20) {
                                    localError = "Ketuk 'Otorisasi Cloud' atau tempel Token Akses Google Cloud untuk mengirim Aturan 1 & 2 otomatis, atau nonaktifkan centang Aturan 1 & 2 jika proyek sudah siap."
                                    return@Button
                                }

                                scope.launch {
                                    isAutoProvisioning = true
                                    enabled = true
                                    var finalConfig = currentConfigSnapshot(forceEnabled = true)
                                    val stepsCollector = mutableListOf<FirebaseTenantAutoProvisioner.ProvisionStepOutcome>()
                                    var cloudSuccess = true

                                    if (needsCloudApi) {
                                        val report = FirebaseTenantAutoProvisioner.provisionTargetFirebaseProject(
                                            context = context,
                                            accessToken = cloudAccessToken,
                                            baseConfig = finalConfig,
                                            applyRule1AuthAndSha = applyRule1AuthAndSha,
                                            applyRule2FirestoreRules = applyRule2FirestoreRules
                                        )
                                        // Clear volatile token right after API sequence completes
                                        cloudAccessToken = ""
                                        finalConfig = report.resolvedConfig
                                        // Reflect freshly pulled config into UI fields immediately
                                        projectId = finalConfig.projectId
                                        apiKey = finalConfig.apiKey
                                        applicationId = finalConfig.applicationId
                                        webClientId = finalConfig.webClientId
                                        storageBucket = finalConfig.storageBucket
                                        gcmSenderId = finalConfig.gcmSenderId
                                        stepsCollector += report.steps
                                        cloudSuccess = report.overallSuccess
                                    }

                                    if (applyRule3HybridPush) {
                                        val validResult = finalConfig.validateForSave()
                                        if (validResult.isSuccess) {
                                            stepsCollector += FirebaseTenantAutoProvisioner.ProvisionStepOutcome(
                                                ruleNumber = 3,
                                                title = "Hybrid Lisensi, Routing Staf & Push",
                                                status = FirebaseTenantAutoProvisioner.ProvisionStepStatus.SUCCESS,
                                                detail = "Konfigurasi Hybrid & App Check dikirim ke akun ${license.email} serta seluruh stafnya secara otomatis."
                                            )
                                            autoProvisionReport = FirebaseTenantAutoProvisioner.AutoProvisionReport(
                                                overallSuccess = cloudSuccess,
                                                resolvedConfig = finalConfig,
                                                steps = stepsCollector,
                                                summary = if (cloudSuccess) {
                                                    "Ketiga aturan berhasil diterapkan & dikirim ke akun tujuan!"
                                                } else {
                                                    "Konfigurasi Hybrid terkirim, namun periksa catatan pada Aturan 1/2 di atas."
                                                }
                                            )
                                            isAutoProvisioning = false
                                            onSaveBackend(
                                                finalConfig,
                                                appCheckDebugToken.trim()
                                            ) {
                                                if (cloudSuccess) {
                                                    Toast.makeText(
                                                        context,
                                                        "3 Aturan BYOB diterapkan otomatis ke ${license.email}!",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                            return@launch
                                        } else {
                                            stepsCollector += FirebaseTenantAutoProvisioner.ProvisionStepOutcome(
                                                ruleNumber = 3,
                                                title = "Hybrid Lisensi, Routing Staf & Push",
                                                status = FirebaseTenantAutoProvisioner.ProvisionStepStatus.FAILED,
                                                detail = validResult.exceptionOrNull()?.message
                                                    ?: "API Key / App ID belum lengkap — impor google-services.json atau lengkapi field di bawah."
                                            )
                                            cloudSuccess = false
                                        }
                                    }

                                    autoProvisionReport = FirebaseTenantAutoProvisioner.AutoProvisionReport(
                                        overallSuccess = cloudSuccess,
                                        resolvedConfig = finalConfig,
                                        steps = stepsCollector,
                                        summary = if (cloudSuccess) {
                                            "Aturan cloud berhasil diterapkan ke proyek $cleanPid."
                                        } else {
                                            "Sebagian aturan membutuhkan perbaikan — periksa rincian di bawah."
                                        }
                                    )
                                    isAutoProvisioning = false
                                }
                            },
                            enabled = !isAutoProvisioning && !isMutating &&
                                (applyRule1AuthAndSha || applyRule2FirestoreRules || applyRule3HybridPush),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("byob_auto_push_all_rules_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (isAutoProvisioning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Menerapkan Aturan ke Firebase...")
                            } else {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Kirim & Terapkan 3 Aturan ke Tujuan", fontWeight = FontWeight.Bold)
                            }
                        }

                        // Step-by-step Auto-Provision Result Card
                        autoProvisionReport?.let { report ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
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
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                                }
                            }
                        }
                    }
                }

                // =========================================================================
                // QUICK IMPORT google-services.json + GUIDE BUTTONS
                // =========================================================================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        enabled = !isAutoProvisioning,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("byob_import_json_file_button")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Impor JSON")
                    }
                    OutlinedButton(
                        onClick = { showPasteJsonBox = !showPasteJsonBox },
                        enabled = !isAutoProvisioning,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("byob_paste_json_toggle_button")
                    ) {
                        Text(if (showPasteJsonBox) "Tutup" else "Tempel JSON")
                    }
                    OutlinedButton(
                        onClick = onOpenGuide,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("byob_open_guide_button")
                    ) {
                        Icon(Icons.Rounded.MenuBook, contentDescription = "Panduan BYOB", modifier = Modifier.size(16.dp))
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
                        onClick = { applyParsedJson(pastedJsonText) },
                        enabled = pastedJsonText.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("byob_parse_pasted_json_button")
                    ) {
                        Text("Baca & Isi Otomatis dari JSON")
                    }
                }

                importFeedback?.let { (ok, msg) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (ok) LedgerTokens.InflowGreen.copy(alpha = 0.12f) else MaterialTheme.colorScheme.errorContainer,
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

                HorizontalDivider()

                // =========================================================================
                // CONFIGURATION FIELDS
                // =========================================================================
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(60) },
                    label = { Text("Label Server Klien") },
                    placeholder = { Text("Contoh: Server Toko Makmur") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byob_label_input")
                )
                OutlinedTextField(
                    value = projectId,
                    onValueChange = { projectId = it.trim().take(80); testResult = null },
                    label = { Text("Firebase Project ID *") },
                    placeholder = { Text("contoh: bukukredit-klien-01") },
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
                    label = { Text("Firebase API Key (AIza...) *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byob_api_key_input")
                )
                OutlinedTextField(
                    value = applicationId,
                    onValueChange = { applicationId = it.trim().take(128); testResult = null },
                    label = { Text("Android App ID (1:...:android:...) *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byob_app_id_input")
                )
                OutlinedTextField(
                    value = webClientId,
                    onValueChange = { webClientId = it.trim().take(180) },
                    label = { Text("OAuth Web Client ID (Google Sign-In)") },
                    placeholder = { Text("....apps.googleusercontent.com") },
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
                    label = { Text("Project Number / GCM Sender ID (Opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = appCheckDebugToken,
                    onValueChange = { appCheckDebugToken = it.trim().take(64) },
                    label = { Text("App Check Debug Token UUID (Opsional)") },
                    placeholder = { Text("Kosongkan jika tidak memakai debug token") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byob_appcheck_token_input")
                )

                // Live Server Connection Test
                OutlinedButton(
                    onClick = {
                        if (isTestingConnection) return@OutlinedButton
                        scope.launch {
                            isTestingConnection = true
                            testResult = null
                            localError = null
                            testResult = TenantFirebaseManager.testTenantConnection(
                                context = context,
                                rawConfig = currentConfigSnapshot(forceEnabled = true)
                            )
                            isTestingConnection = false
                        }
                    },
                    enabled = !isTestingConnection && !isAutoProvisioning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("byob_test_connection_button")
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Uji Koneksi & Cek Rules Server")
                }

                testResult?.let { res ->
                    val tint = when {
                        res.reachable && res.rulesProtected -> LedgerTokens.InflowGreen
                        res.reachable -> LedgerTokens.DueSoonAmber
                        else -> LedgerTokens.OutflowRed
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = tint.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (res.reachable) Icons.Rounded.Security else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = res.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = tint
                                )
                            }
                            Text(
                                text = res.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (!localError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = localError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val snapshot = currentConfigSnapshot(forceEnabled = enabled)
                    val validation = snapshot.validateForSave()
                    if (validation.isFailure) {
                        localError = validation.exceptionOrNull()?.message ?: "Konfigurasi belum lengkap."
                        return@Button
                    }
                    localError = null
                    onSaveBackend(snapshot, appCheckDebugToken.trim()) {
                        onDismiss()
                    }
                },
                enabled = !isMutating && !isAutoProvisioning,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("byob_save_button")
            ) {
                Text(if (enabled) "Simpan & Terapkan" else "Simpan (Server Utama)")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isMutating && !isAutoProvisioning,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun RuleToggleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    subtitle: String,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
