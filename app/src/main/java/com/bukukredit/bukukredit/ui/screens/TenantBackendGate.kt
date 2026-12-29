package com.bukukredit.bukukredit.ui.screens

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.bukukredit.bukukredit.data.firebase.AuthManager
import com.bukukredit.bukukredit.data.firebase.FirestoreProvider
import com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.TenantBackendRoute
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class ResolvedTenantSession(
    val masterUid: String,
    val dataUid: String,
    val backend: TenantFirebaseBackendConfig?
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

/**
 * Zero-Setting Auto-Provisioned Multi-Project Firebase Gate.
 *
 * - Master Owner (`saputragadel@gmail.com`) and local master sessions bypass in 0ms.
 * - Registered BYOB Super Users & invited Staff restore from fast local cache on frame 0 (0ms lag,
 *   offline-safe) while silently observing Master Firestore (`superUserLicenses` + `tenantBackendRoutes`)
 *   so any backend/rules pushed from the Super Admin menu apply live and automatically with zero manual
 *   configuration on the client device.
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
    val bypassToMaster = isLocalMasterSession ||
        cleanEmail.isBlank() ||
        StaffAuthConstants.isMasterGoogleAccount(cleanEmail)

    if (bypassToMaster) {
        val context = LocalContext.current
        LaunchedEffect(cleanEmail) {
            if (cleanEmail.isNotBlank()) {
                TenantFirebaseManager.setActiveRuntimeBackend(context, cleanEmail, null)
            }
        }
        content(
            ResolvedTenantSession(
                masterUid = masterUid,
                dataUid = masterUid,
                backend = null
            )
        )
        return
    }

    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()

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

    // 1) Initial cloud route lookup + real-time listener on Master Control Plane so Super Admin pushes take effect live
    LaunchedEffect(masterUid, cleanEmail) {
        val masterDb = FirestoreProvider.getDatabase(context)
        // First fast one-shot resolution (bounded timeout, falls back to cache offline)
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

        // Live listener on Master Control Plane (`superUserLicenses/{hash}` + `tenantBackendRoutes/{hash}`)
        val docId = StaffAuthConstants.licenseDocumentIdForEmail(cleanEmail)
        val licenseFlow = masterDb.collection("superUserLicenses").document(docId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(SuperUserLicense::class.java)
                        ?.takeIf { it.active }
                        ?.toTenantFirebaseBackendConfig()
                } else null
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

        combine(licenseFlow, routeFlow) { licCfg, routeCfg ->
            licCfg?.takeIf { it.isConfigured() } ?: routeCfg?.takeIf { it.isConfigured() }
        }.collect { liveCfg ->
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

        // Already authenticated in secondary FirebaseAuth with matching email -> instant Ready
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

        // Attempt zero-click silent Google sign-in into the client's Firebase project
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
            // Fall back cleanly to 1-tap consent card (no settings to type!)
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

    when (val state = gateState) {
        is TenantGateUiState.Ready -> {
            content(state.session)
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
                onSwitchAccount = {
                    TenantFirebaseManager.signOutAllTenantSessions(context)
                    onSwitchGoogleAccount()
                }
            )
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
                .padding(horizontal = 24.dp, vertical = 32.dp),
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
