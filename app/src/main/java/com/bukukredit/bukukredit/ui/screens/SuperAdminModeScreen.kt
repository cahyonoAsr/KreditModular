package com.bukukredit.bukukredit.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.AppUpdateRelease
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.StaffAllowedAppMode
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.SuperUserRegistrationRequest
import com.bukukredit.bukukredit.data.model.SuperUserRenewalRequest
import com.bukukredit.bukukredit.data.model.SuperUserRequestStatus
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.service.LocalAppSoundPlayer
import com.bukukredit.bukukredit.service.SoundEvent
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.Android17UpwardDrawerLayout
import com.bukukredit.bukukredit.ui.theme.BindScrollPerformanceGate
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.LocalAppAppearance
import com.bukukredit.bukukredit.ui.theme.SmoothKeepAliveTabHost
import com.bukukredit.bukukredit.ui.theme.StyledBottomNavBar
import com.bukukredit.bukukredit.ui.theme.StyledNavTabSpec
import com.bukukredit.bukukredit.ui.theme.TactileNavItem
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior
import com.bukukredit.bukukredit.util.MasterSecurityPreferences

enum class SuperAdminTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Ringkas", Icons.Rounded.Dashboard),
    USERS("User", Icons.Rounded.Group),
    BILLING("Sewa", Icons.AutoMirrored.Rounded.ReceiptLong),
    BROADCAST("Siaran", Icons.Rounded.Campaign),
    MODULES("Modul", Icons.Rounded.Extension),
    CONTROLS("Kontrol", Icons.Rounded.Security)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuperAdminModeScreen(
    data: LedgerWorkspaceData,
    masterSecurityPrefs: MasterSecurityPreferences,
    isMutating: Boolean,
    snackbarHostState: SnackbarHostState,
    initialTab: SuperAdminTab = SuperAdminTab.OVERVIEW,
    onExitSuperAdmin: () -> Unit,
    onSwitchToAppMode: (AppOperatingMode) -> Unit,
    onOpenChat: (String?) -> Unit,
    onSaveSuperUserLicense: (
        existingLicenseId: String?,
        email: String,
        displayName: String,
        passwordPlain: String,
        existingPasswordHash: String,
        phone: String,
        notes: String,
        durationDays: Int,
        expiresAtMillis: Long,
        active: Boolean,
        allowedAppMode: StaffAllowedAppMode,
        maxStaffAccounts: Int,
        canExportBackup: Boolean,
        canUseCalculator: Boolean,
        suspendReason: String,
        adminTag: String,
        onDone: () -> Unit
    ) -> Unit,
    onExtendDays: (SuperUserLicense, Int, () -> Unit) -> Unit,
    onAdjustDeltaDays: (SuperUserLicense, Int, () -> Unit) -> Unit,
    onSetExactDays: (SuperUserLicense, Int, () -> Unit) -> Unit,
    onForceExpire: (SuperUserLicense, () -> Unit) -> Unit,
    onResetPassword: (SuperUserLicense, String, () -> Unit) -> Unit,
    onToggleActive: (String, Boolean, String) -> Unit,
    onDeleteLicense: (String) -> Unit,
    onBulkExtend: (Int, Boolean, () -> Unit) -> Unit,
    onBulkDeactivateExpired: () -> Unit,
    onSendExpiryReminders: (Int) -> Unit,
    onSaveBillingConfig: (String, String, String, String, String, Long, String, String, () -> Unit) -> Unit,
    onApproveRequest: (SuperUserRegistrationRequest, SuperUserApprovalConfig) -> Unit,
    onRejectRequest: (SuperUserRegistrationRequest, String) -> Unit,
    onDeleteRequest: (SuperUserRegistrationRequest) -> Unit,
    onClearProcessedRequests: () -> Unit = {},
    onApproveRenewal: (SuperUserRenewalRequest, Int?) -> Unit,
    onRejectRenewal: (SuperUserRenewalRequest) -> Unit,
    onDeleteRenewal: (SuperUserRenewalRequest) -> Unit,
    onClearProcessedRenewals: () -> Unit,
    onSendBroadcast: (String, () -> Unit) -> Unit,
    onSaveGlobalControls: (Boolean, Int, Boolean, String, String, Int) -> Unit,
    onSaveAutoReply: (Boolean, String) -> Unit,
    onPublishAppUpdate: (String, Int, String, Long, String, String, Boolean, Boolean, () -> Unit) -> Unit,
    onToggleAppUpdateActive: (AppUpdateRelease, Boolean) -> Unit,
    onToggleAppUpdateMandatory: (AppUpdateRelease, Boolean) -> Unit,
    onDeleteAppUpdate: (AppUpdateRelease) -> Unit,
    onRefreshAppUpdates: () -> Unit = {},
    onMessage: (String) -> Unit,
    onChangeMasterPassword: (String, String, (Boolean, String) -> Unit) -> Unit,
    onConfigureMasterPin: (Boolean, String?, (Boolean, String) -> Unit) -> Unit,
    onUpdateSecurityToggles: (Boolean, Int, Boolean) -> Unit,
    onClearAuditLog: () -> Unit,
    onPublishCatalogModule: (rawJson: String, target: ModuleTargetSpec, alsoInstallToOwn: Boolean, onDone: () -> Unit) -> Unit = { _, _, _, done -> done() },
    onToggleCatalogModuleActive: (AppCatalogModule, Boolean) -> Unit = { _, _ -> },
    onUpdateCatalogModuleTarget: (AppCatalogModule, ModuleTargetSpec, (Boolean, String) -> Unit) -> Unit = { _, _, cb -> cb(false, "") },
    onDeleteCatalogModule: (AppCatalogModule) -> Unit = {},
    onToggleBuiltInFeature: (BuiltInFeatureModule, Boolean, ModuleTargetSpec) -> Unit = { _, _, _ -> },
    onPermanentUninstallBuiltIn: (BuiltInFeatureModule, ModuleTargetSpec) -> Unit = { _, _ -> },
    onReinstallBuiltIn: (BuiltInFeatureModule, ModuleTargetSpec) -> Unit = { _, _ -> },
    onPermanentUninstallCatalogModule: (AppCatalogModule) -> Unit = onDeleteCatalogModule,
    onReinstallArchivedModule: (com.bukukredit.bukukredit.data.model.ArchivedModuleRecord, Boolean, (Boolean, String) -> Unit) -> Unit = { _, _, cb -> cb(false, "") },
    onDeleteArchivedModuleForever: (String) -> Unit = {},
    onUpdateSuperUserFirebaseBackend: (SuperUserLicense, TenantFirebaseBackendConfig, String?, () -> Unit) -> Unit = { _, _, _, done -> done() },
    onSetRemoteByobActivationRequest: (SuperUserLicense, Boolean, String, () -> Unit) -> Unit = { _, _, _, done -> done() },
    onRequestRemoteByobActivationForUnassigned: (List<SuperUserLicense>, () -> Unit) -> Unit = { _, done -> done() },
    onUpsertByobPoolServer: (TenantFirebaseBackendConfig, () -> Unit) -> Unit = { _, done -> done() },
    onToggleByobPoolServer: (ByobPoolServer, Boolean) -> Unit = { _, _ -> },
    onUpdateByobPoolCapacity: (ByobPoolServer, String, Int, Int, () -> Unit) -> Unit = { _, _, _, _, done -> done() },
    onDeleteByobPoolServer: (ByobPoolServer) -> Unit = {},
    onAutoAssignPoolToExistingUsers: (() -> Unit) -> Unit = { done -> done() },
    onReconcileByobPoolCounts: (List<ByobPoolServer>, List<SuperUserLicense>) -> Unit = { _, _ -> }
) {
    // Hard fail-closed guard: Mode Super Admin is EXCLUSIVELY for Super User Utama
    if (!data.isMasterGoogleOwner || data.currentRole != WorkspaceRole.SUPER_USER) {
        onExitSuperAdmin()
        return
    }

    val tabs = SuperAdminTab.entries
    var currentTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    var openAddUserOnSwitch by remember { mutableStateOf(false) }
    var controlsInitialFilter by remember { mutableStateOf(SuperAdminControlsFilter.ALL) }

    val appearance = LocalAppAppearance.current
    val haptic = LocalHapticFeedback.current
    val playSound = LocalAppSoundPlayer.current

    fun selectAdminTab(tab: SuperAdminTab) {
        if (currentTab != tab) {
            if (appearance.hapticFeedbackEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            playSound(SoundEvent.NAVIGATION)
            currentTab = tab
        }
    }

    BackHandler {
        if (currentTab != SuperAdminTab.OVERVIEW) {
            selectAdminTab(SuperAdminTab.OVERVIEW)
        } else {
            onExitSuperAdmin()
        }
    }

    val pendingTotal = data.pendingSuperUserRenewals.size
    val warningDays = (data.superUserBillingConfig?.expiryWarningDays ?: 3).coerceIn(1, 30)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    val latestSelectAdminTab by rememberUpdatedState(::selectAdminTab)
                    val bottomNavTabs = remember(tabs, currentTab, pendingTotal) {
                        tabs.map { tab ->
                            StyledNavTabSpec(
                                id = tab.name,
                                label = tab.label,
                                icon = tab.icon,
                                selected = currentTab == tab,
                                badgeCount = if (tab == SuperAdminTab.BILLING) pendingTotal else 0,
                                testTag = "super_admin_nav_${tab.name.lowercase()}",
                                onClick = { latestSelectAdminTab(tab) }
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        StyledBottomNavBar(
                            tabs = bottomNavTabs,
                            appearance = appearance
                        )
                    }
                }
            }
        ) { innerPadding ->
            Android17UpwardDrawerLayout(
                activeTabKey = "SUPER_ADMIN_${currentTab.name}",
                appearance = appearance,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                topHeader = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AdminPanelSettings,
                                    contentDescription = "Mode Super Admin",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Super Admin",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val maintenanceActive = data.superUserBillingConfig?.maintenanceMode == true
                                val isOnlineSync = data.syncState == com.bukukredit.bukukredit.data.firebase.SyncConnectionState.ONLINE_SYNCED
                                val statusDotColor = when {
                                    maintenanceActive -> MaterialTheme.colorScheme.error
                                    isOnlineSync -> LedgerTokens.InflowGreen
                                    else -> LedgerTokens.DueSoonAmber
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(statusDotColor, CircleShape)
                                    )
                                    Text(
                                        text = when {
                                            maintenanceActive -> "Pemeliharaan Aktif"
                                            isOnlineSync -> "Cloud Tersinkron"
                                            else -> "Cache Offline Lokal"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (maintenanceActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = { onOpenChat(null) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("super_admin_topbar_chat_button")
                            ) {
                                Icon(Icons.Rounded.Forum, contentDescription = "Buka Chat Super User")
                            }
                            FilledTonalButton(
                                onClick = onExitSuperAdmin,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("super_admin_exit_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ExitToApp,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Keluar", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            ) {
                val floatingTopClearance = com.bukukredit.bukukredit.ui.theme.LocalFloatingTopBarClearance.current
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useRail) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            windowInsets = WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Start + WindowInsetsSides.Bottom
                            )
                        ) {
                            Spacer(modifier = Modifier.height(floatingTopClearance))
                            tabs.forEach { tab ->
                                val badgeCount = if (tab == SuperAdminTab.BILLING) pendingTotal else 0
                                TactileNavItem(
                                    selected = currentTab == tab,
                                    onClick = { selectAdminTab(tab) },
                                    icon = tab.icon,
                                    label = tab.label,
                                    badgeCount = badgeCount,
                                    modifier = Modifier
                                        .padding(vertical = 4.dp, horizontal = 4.dp)
                                        .testTag("super_admin_rail_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }

                    SmoothKeepAliveTabHost(
                        currentTab = currentTab,
                        allTabs = tabs,
                        onTabSelected = { selectAdminTab(it) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) { tab ->
                    when (tab) {
                        SuperAdminTab.OVERVIEW -> SuperAdminOverviewTab(
                            data = data,
                            warningDays = warningDays,
                            onGoToUsersAdd = {
                                openAddUserOnSwitch = true
                                selectAdminTab(SuperAdminTab.USERS)
                            },
                            onGoToTab = { targetTab ->
                                if (targetTab == SuperAdminTab.CONTROLS) {
                                    controlsInitialFilter = SuperAdminControlsFilter.ALL
                                }
                                selectAdminTab(targetTab)
                            },
                            onGoToControlsFilter = { filter ->
                                controlsInitialFilter = filter
                                if (filter == SuperAdminControlsFilter.POLICY_APK) {
                                    onRefreshAppUpdates()
                                }
                                selectAdminTab(SuperAdminTab.CONTROLS)
                            },
                            onSwitchToAppMode = onSwitchToAppMode,
                            onExtendDays = { lic, days -> onExtendDays(lic, days) {} },
                            onSendExpiryReminders = onSendExpiryReminders,
                            onOpenDirectChat = { email -> onOpenChat(email) },
                            onMessage = onMessage
                        )

                        SuperAdminTab.USERS -> SuperAdminUsersTab(
                            licenses = data.superUserLicenses,
                            warningDays = warningDays,
                            onAddOrEditLicense = onSaveSuperUserLicense,
                            onExtendDays = onExtendDays,
                            onAdjustDeltaDays = onAdjustDeltaDays,
                            onSetExactDays = onSetExactDays,
                            onForceExpire = onForceExpire,
                            onResetPassword = onResetPassword,
                            onToggleActive = onToggleActive,
                            onDeleteLicense = onDeleteLicense,
                            onBulkExtend = onBulkExtend,
                            onBulkDeactivateExpired = onBulkDeactivateExpired,
                            onSendExpiryReminders = onSendExpiryReminders,
                            onOpenDirectChat = { email -> onOpenChat(email) },
                            isMutating = isMutating,
                            byobPoolServers = data.byobServerPool,
                            onUpdateFirebaseBackend = onUpdateSuperUserFirebaseBackend,
                            onSetRemoteByobActivationRequest = onSetRemoteByobActivationRequest,
                            openAddDialogInitially = openAddUserOnSwitch,
                            onConsumedOpenAdd = { openAddUserOnSwitch = false }
                        )

                        SuperAdminTab.BILLING -> SuperAdminBillingAndRequestsTab(
                            billingConfig = data.superUserBillingConfig,
                            pendingRequests = data.pendingSuperUserRequests,
                            allRequests = data.allSuperUserRequests,
                            pendingRenewals = data.pendingSuperUserRenewals,
                            allRenewals = data.allSuperUserRenewals,
                            isMutating = isMutating,
                            onSaveBillingConfig = onSaveBillingConfig,
                            onApproveRequest = onApproveRequest,
                            onRejectRequest = onRejectRequest,
                            onDeleteRequest = onDeleteRequest,
                            onClearProcessedRequests = onClearProcessedRequests,
                            onApproveRenewal = onApproveRenewal,
                            onRejectRenewal = onRejectRenewal,
                            onDeleteRenewal = onDeleteRenewal,
                            onClearProcessedRenewals = onClearProcessedRenewals
                        )

                        SuperAdminTab.BROADCAST -> SuperAdminBroadcastTab(
                            billingConfig = data.superUserBillingConfig,
                            licenses = data.superUserLicenses,
                            chats = data.superUserChats,
                            warningDays = warningDays,
                            isMutating = isMutating,
                            onSendBroadcast = onSendBroadcast,
                            onSaveAutoReply = onSaveAutoReply,
                            onSendExpiryReminders = onSendExpiryReminders,
                            onOpenChatThread = onOpenChat
                        )

                        SuperAdminTab.MODULES -> SuperAdminModulesTab(
                            data = data,
                            isMutating = isMutating,
                            onPublishCatalogModule = onPublishCatalogModule,
                            onToggleCatalogModuleActive = onToggleCatalogModuleActive,
                            onUpdateCatalogModuleTarget = onUpdateCatalogModuleTarget,
                            onDeleteCatalogModule = onDeleteCatalogModule,
                            onToggleBuiltInFeature = onToggleBuiltInFeature,
                            onPermanentUninstallBuiltIn = onPermanentUninstallBuiltIn,
                            onReinstallBuiltIn = onReinstallBuiltIn,
                            onPermanentUninstallCatalogModule = onPermanentUninstallCatalogModule,
                            onReinstallArchivedModule = onReinstallArchivedModule,
                            onDeleteArchivedModuleForever = onDeleteArchivedModuleForever,
                            onMessage = onMessage
                        )

                        SuperAdminTab.CONTROLS -> SuperAdminControlsTab(
                            billingConfig = data.superUserBillingConfig,
                            masterSecurityPrefs = masterSecurityPrefs,
                            appUpdateReleases = data.appUpdateReleases,
                            workspaceData = data,
                            initialFilter = controlsInitialFilter,
                            customByobCount = data.superUserLicenses.count { it.hasCustomFirebaseBackend() },
                            unassignedByobLicenseCount = data.superUserLicenses.count { !it.hasCustomFirebaseBackend() },
                            unassignedByobLicenses = data.superUserLicenses.filter { !it.hasCustomFirebaseBackend() },
                            allSuperUserLicenses = data.superUserLicenses,
                            byobServerPool = data.byobServerPool,
                            isMutating = isMutating,
                            onSaveGlobalControls = onSaveGlobalControls,
                            onSaveAutoReply = onSaveAutoReply,
                            onPublishAppUpdate = onPublishAppUpdate,
                            onToggleAppUpdateActive = onToggleAppUpdateActive,
                            onToggleAppUpdateMandatory = onToggleAppUpdateMandatory,
                            onDeleteAppUpdate = onDeleteAppUpdate,
                            onRefreshAppUpdates = onRefreshAppUpdates,
                            onMessage = onMessage,
                            onChangeMasterPassword = onChangeMasterPassword,
                            onConfigureMasterPin = onConfigureMasterPin,
                            onUpdateSecurityToggles = onUpdateSecurityToggles,
                            onClearAuditLog = onClearAuditLog,
                            onSwitchToAppMode = onSwitchToAppMode,
                            onSaveDedicatedByobForLicense = onUpdateSuperUserFirebaseBackend,
                            onRequestRemoteByobForUnassigned = onRequestRemoteByobActivationForUnassigned,
                            onUpsertByobPoolServer = onUpsertByobPoolServer,
                            onToggleByobPoolServer = onToggleByobPoolServer,
                            onUpdateByobPoolCapacity = onUpdateByobPoolCapacity,
                            onDeleteByobPoolServer = onDeleteByobPoolServer,
                            onAutoAssignPoolToExistingUsers = onAutoAssignPoolToExistingUsers,
                            onReconcileByobPoolCounts = onReconcileByobPoolCounts
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SuperAdminOverviewTab(
    data: LedgerWorkspaceData,
    warningDays: Int,
    onGoToUsersAdd: () -> Unit,
    onGoToTab: (SuperAdminTab) -> Unit,
    onGoToControlsFilter: (SuperAdminControlsFilter) -> Unit = { onGoToTab(SuperAdminTab.CONTROLS) },
    onSwitchToAppMode: (AppOperatingMode) -> Unit,
    onExtendDays: (SuperUserLicense, Int) -> Unit,
    onSendExpiryReminders: (Int) -> Unit,
    onOpenDirectChat: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val nowMillis = remember(data.superUserLicenses) { System.currentTimeMillis() }
    val totalCount = data.superUserLicenses.size
    val activeList = remember(data.superUserLicenses, nowMillis) {
        data.superUserLicenses.filter { it.isUsable(nowMillis) }
    }
    val expiringList = remember(activeList, warningDays, nowMillis) {
        activeList
            .filter { it.remainingDaysCeil(nowMillis) <= warningDays }
            .sortedBy { it.expiresAtMillis }
    }
    val inactiveOrExpiredCount = totalCount - activeList.size
    val pendingQueueCount = data.pendingSuperUserRenewals.size
    val approvedRevenue = remember(data.allSuperUserRenewals) {
        data.allSuperUserRenewals
            .filter { it.statusEnum() == SuperUserRequestStatus.APPROVED }
            .sumOf { it.amountPaid }
    }
    val byobCount = remember(data.superUserLicenses) {
        data.superUserLicenses.count { it.hasCustomFirebaseBackend() }
    }
    val maintenanceOn = data.superUserBillingConfig?.maintenanceMode == true
    val listState = rememberLazyListState()
    BindScrollPerformanceGate(listState)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("super_admin_overview_list"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = com.bukukredit.bukukredit.ui.theme.LocalFloatingTopBarClearance.current,
            bottom = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        flingBehavior = rememberSmoothVerticalFlingBehavior()
    ) {
        item(key = "overview_hero", contentType = "hero") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Pusat Kendali Utama",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "${activeList.size} aktif • $byobCount server BYOB • ${data.byobServerPool.size} Pool",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                        if (maintenanceOn) {
                            Surface(
                                color = MaterialTheme.colorScheme.error,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "MAINTENANCE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = { onSwitchToAppMode(AppOperatingMode.KREDIT) },
                            color = Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sa_overview_mode_kredit")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Storefront, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Mode Kredit", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                        Surface(
                            onClick = { onSwitchToAppMode(AppOperatingMode.HUTANG_PIUTANG) },
                            color = Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sa_overview_mode_hutang")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Payments, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Hutang Piutang", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        if (data.pendingSuperUserRenewals.isNotEmpty()) {
            item(key = "overview_pending_banner", contentType = "alert") {
                Card(
                    onClick = { onGoToTab(SuperAdminTab.BILLING) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Column {
                                Text(
                                    "${data.pendingSuperUserRenewals.size} Bukti Perpanjangan Menunggu",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    "Ketuk untuk cek transfer & perpanjang masa aktif",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                        Text(
                            "Tinjau",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        item(key = "overview_kpi_header", contentType = "section_header") {
            SuperAdminSectionHeader(
                title = "Ringkasan Operasional",
                subtitle = "Tarif aktif ${FormatUtils.formatRupiah(data.superUserBillingConfig?.dailyPriceRupiah ?: 0L)} / hari"
            )
        }
        item(key = "overview_kpi_row_1", contentType = "kpi_row") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SuperAdminKpiCard(
                    title = "Super User Aktif",
                    value = "${activeList.size}/$totalCount",
                    subtitle = if (inactiveOrExpiredCount > 0) "$inactiveOrExpiredCount habis / diblokir" else "Semua akun aktif",
                    tint = MaterialTheme.colorScheme.primary,
                    icon = Icons.Rounded.Group,
                    onClick = { onGoToTab(SuperAdminTab.USERS) },
                    modifier = Modifier.weight(1f)
                )
                SuperAdminKpiCard(
                    title = "Segera Habis",
                    value = "${expiringList.size}",
                    subtitle = "Sisa ≤ $warningDays hari",
                    tint = if (expiringList.isEmpty()) LedgerTokens.InflowGreen else LedgerTokens.DueSoonAmber,
                    icon = Icons.Rounded.Schedule,
                    onClick = { onGoToTab(SuperAdminTab.USERS) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item(key = "overview_kpi_row_2", contentType = "kpi_row") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SuperAdminKpiCard(
                    title = "Cek Bukti Sewa",
                    value = "$pendingQueueCount",
                    subtitle = if (pendingQueueCount > 0) "Perlu verifikasi" else "Semua terverifikasi",
                    tint = if (pendingQueueCount > 0) LedgerTokens.OutflowRed else LedgerTokens.InflowGreen,
                    icon = Icons.Rounded.HowToReg,
                    onClick = { onGoToTab(SuperAdminTab.BILLING) },
                    modifier = Modifier.weight(1f)
                )
                SuperAdminKpiCard(
                    title = "Pendapatan Sewa",
                    value = FormatUtils.formatRupiah(approvedRevenue),
                    subtitle = "${data.allSuperUserRenewals.count { it.statusEnum() == SuperUserRequestStatus.APPROVED }} transaksi disetujui",
                    tint = LedgerTokens.InflowGreen,
                    icon = Icons.Rounded.Payments,
                    onClick = { onGoToTab(SuperAdminTab.BILLING) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "overview_main_db_header", contentType = "section_header") {
            SuperAdminSectionHeader(
                title = "Memori Database Aplikasi",
                subtitle = "Pemantauan kapasitas Firestore utama & cache lokal"
            )
        }
        item(key = "overview_main_db_memory", contentType = "db_memory") {
            MainDatabaseMemoryCard(
                data = data,
                onOpenPoolControls = { onGoToTab(SuperAdminTab.CONTROLS) },
                onMessage = onMessage
            )
        }

        item(key = "overview_quick_actions_header", contentType = "section_header") {
            SuperAdminSectionHeader(
                title = "Aksi Cepat",
                subtitle = "Pintasan kendali utama Super Admin"
            )
        }
        item(key = "overview_quick_actions", contentType = "quick_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SuperAdminQuickActionTile(
                        icon = Icons.Rounded.Add,
                        title = "Tambah User",
                        subtitle = "Buat lisensi baru",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onGoToUsersAdd,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sa_overview_add_user")
                    )
                    SuperAdminQuickActionTile(
                        icon = Icons.Rounded.Campaign,
                        title = "Kirim Siaran",
                        subtitle = "Notifikasi massal",
                        tint = MaterialTheme.colorScheme.tertiary,
                        onClick = { onGoToTab(SuperAdminTab.BROADCAST) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sa_overview_broadcast")
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SuperAdminQuickActionTile(
                        icon = Icons.Rounded.SystemUpdate,
                        title = "Update APK",
                        subtitle = "${data.appUpdateReleases.size} riwayat rilis",
                        tint = LedgerTokens.InflowGreen,
                        onClick = { onGoToControlsFilter(SuperAdminControlsFilter.POLICY_APK) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sa_overview_app_update")
                    )
                    SuperAdminQuickActionTile(
                        icon = Icons.Rounded.CloudDone,
                        title = "Server & Pool",
                        subtitle = "${data.byobServerPool.size} Pool • Kontrol",
                        tint = MaterialTheme.colorScheme.secondary,
                        onClick = { onGoToControlsFilter(SuperAdminControlsFilter.SERVER_DB) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sa_overview_server_pool")
                    )
                }
            }
        }

        item(key = "overview_expiring_header", contentType = "section_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SuperAdminSectionHeader(
                    title = "Pantauan Masa Aktif",
                    subtitle = "Sisa ≤ $warningDays hari",
                    modifier = Modifier.weight(1f)
                )
                if (expiringList.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { onSendExpiryReminders(warningDays) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ingatkan", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (expiringList.isEmpty()) {
            item(key = "overview_expiring_empty", contentType = "empty_state") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = LedgerTokens.InflowGreen)
                        Text(
                            text = "Semua Super User aktif masih memiliki sisa masa aktif lebih dari $warningDays hari.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(
                items = expiringList,
                key = { "exp_${it.id}" },
                contentType = { "expiring_item" }
            ) { lic ->
                val rem = lic.remainingDaysCeil(nowMillis)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, LedgerTokens.DueSoonAmber.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = lic.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Sisa $rem hari • Berakhir ${FormatUtils.formatDate(lic.expiresAtMillis)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTokens.DueSoonAmber,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(
                                onClick = { onOpenDirectChat(lic.email) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Forum, contentDescription = "Chat Super User", modifier = Modifier.size(20.dp))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onExtendDays(lic, 7) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("+7 Hari", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = { onExtendDays(lic, 30) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("+30 Hari", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        item(key = "overview_bottom_spacer", contentType = "spacer") {
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SuperAdminSectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SuperAdminQuickActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.heightIn(min = 68.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = tint.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SuperAdminKpiCard(
    title: String,
    value: String,
    subtitle: String,
    tint: Color,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = tint.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(16.dp)
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
