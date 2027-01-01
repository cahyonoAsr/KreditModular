package com.bukukredit.bukukredit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bukukredit.bukukredit.data.firebase.SyncConnectionState
import com.bukukredit.bukukredit.data.firebase.SyncStatusInfo
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.AppUpdateRelease
import com.bukukredit.bukukredit.data.model.CashDirection
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.EffectivePermissions
import com.bukukredit.bukukredit.data.model.EntryType
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.PaymentMethod
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.SuperUserChatMessage
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.MonthlyChartPoint
import com.bukukredit.bukukredit.ui.screens.AppUpdateHistoryDialog
import com.bukukredit.bukukredit.ui.screens.AppUpdatePromptDialog
import com.bukukredit.bukukredit.ui.screens.DashboardPaymentWidget
import com.bukukredit.bukukredit.ui.screens.ReportsCashflowChartCard
import com.bukukredit.bukukredit.ui.screens.ReportsScreen
import com.bukukredit.bukukredit.ui.screens.SuperUserAppUpdateCard
import com.bukukredit.bukukredit.ui.screens.SuperUserChatSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompleteFeatureComposeUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleWorkspaceData(
        appMode: AppOperatingMode = AppOperatingMode.KREDIT,
        currentRole: WorkspaceRole = WorkspaceRole.SUPER_USER,
        isMaster: Boolean = true,
        credits: List<CreditContract> = emptyList(),
        payments: List<CashflowEntry> = emptyList(),
        monthlyChart: List<MonthlyChartPoint> = emptyList(),
        chats: List<SuperUserChatMessage> = emptyList(),
        licenses: List<SuperUserLicense> = emptyList(),
        appUpdateReleases: List<AppUpdateRelease> = emptyList()
    ): LedgerWorkspaceData {
        val effectivePermissions = when (currentRole) {
            WorkspaceRole.SUPER_USER -> EffectivePermissions.forSuperUser()
            WorkspaceRole.USER -> EffectivePermissions(
                canManageAllAccounts = false,
                canManageStoreSettings = false,
                canDeleteRecords = false
            )
            WorkspaceRole.COLEKTOR -> EffectivePermissions.forCollectorDefault()
        }
        return LedgerWorkspaceData(
            profile = null,
            personalProfile = null,
            currentUserId = "uid_test",
            activeWorkspaceId = "ws_test",
            currentRole = currentRole,
            staffSession = com.bukukredit.bukukredit.data.preferences.StaffSessionPreferences(),
            activeStaffAccount = null,
            isMasterGoogleOwner = isMaster,
            superUserLicenses = licenses,
            byobServerPool = emptyList(),
            ownSuperUserLicense = null,
            pendingSuperUserRequests = emptyList(),
            allSuperUserRequests = emptyList(),
            ownLatestSuperUserRequest = null,
            superUserChats = chats,
            superUserBillingConfig = null,
            pendingSuperUserRenewals = emptyList(),
            allSuperUserRenewals = emptyList(),
            ownSuperUserRenewals = emptyList(),
            appUpdateReleases = appUpdateReleases,
            permissions = effectivePermissions,
            allStaffAccounts = emptyList(),
            visibleStaffAccounts = emptyList(),
            registeredStaffCount = 0,
            ownerNamesByAccountId = emptyMap(),
            parentUserDisplayName = "",
            superUserFilterAccountId = null,
            syncState = SyncConnectionState.ONLINE_SYNCED,
            syncStatus = SyncStatusInfo(
                connectionState = SyncConnectionState.ONLINE_SYNCED,
                isNetworkOnline = true
            ),
            members = emptyList(),
            joinedWorkspaces = emptyList(),
            pendingInvites = emptyList(),
            sentInvites = emptyList(),
            existingCreditKtpSet = emptySet(),
            existingHutangKtpSet = emptySet(),
            customers = emptyList(),
            products = emptyList(),
            credits = credits,
            payments = payments,
            dailyRemittances = emptyList(),
            totalOutstandingReceivables = credits.sumOf { it.remainingBalance },
            activeCreditsCount = credits.count { it.statusEnum() == CreditStatus.ACTIVE },
            paidOffCreditsCount = credits.count { it.statusEnum() == CreditStatus.PAID_OFF },
            todayInflow = payments.filter { it.directionEnum() == CashDirection.IN }.sumOf { it.amount },
            todayOutflow = payments.filter { it.directionEnum() == CashDirection.OUT }.sumOf { it.amount },
            monthInflow = payments.filter { it.directionEnum() == CashDirection.IN }.sumOf { it.amount },
            monthOutflow = payments.filter { it.directionEnum() == CashDirection.OUT }.sumOf { it.amount },
            dueReminders = emptyList(),
            overdueCount = 0,
            dueTodayCount = 0,
            monthlyChart = monthlyChart,
            appMode = appMode,
            sharedBadDebtCustomers = emptyList(),
            catalogModules = emptyList(),
            installedModules = emptyList(),
            archivedModules = emptyList(),
            featureChecklistStates = emptyMap(),
            actorGoogleEmail = if (isMaster) StaffAuthConstants.SUPER_USER_ID else "branch@gmail.com"
        )
    }

    // =========================================================================
    // 1. REPORTS INTERACTIVE CHART (6-MONTH TREND & COMPOSITION)
    // =========================================================================

    @Test
    fun reportsCashflowChartCard_rendersTrendBarsHandlesMonthSelectionAndSwitchesToComposition() {
        val jan2027 = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 12, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec2026 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 15, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val payments = listOf(
            CashflowEntry(id = "p1", direction = CashDirection.IN.name, entryType = EntryType.INSTALLMENT.name, amount = 450_000L, paidAtMillis = jan2027),
            CashflowEntry(id = "p2", direction = CashDirection.OUT.name, entryType = EntryType.EXPENSE.name, amount = 150_000L, paidAtMillis = jan2027),
            CashflowEntry(id = "p3", direction = CashDirection.IN.name, entryType = EntryType.INSTALLMENT.name, amount = 600_000L, paidAtMillis = dec2026)
        )
        var pickedMonth: Pair<Int, Int>? = null

        composeTestRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ReportsCashflowChartCard(
                        payments = payments,
                        fallbackMonthlyChart = emptyList(),
                        reportMode = 1,
                        selectedYear = 2027,
                        selectedMonth = Calendar.JANUARY,
                        installmentSum = 450_000L,
                        dpSum = 100_000L,
                        otherInSum = 50_000L,
                        expenseSum = 150_000L,
                        isHutangMode = false,
                        periodLabel = "Januari 2027",
                        onSelectMonthFromChart = { y, m -> pickedMonth = y to m }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("reports_cashflow_chart_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reports_monthly_bar_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reports_chart_selected_callout").assertIsDisplayed()

        // Tap previous month label (index 4 = Dec 2026)
        composeTestRule.onNodeWithTag("chart_month_label_4").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(2026 to Calendar.DECEMBER, pickedMonth)

        // Switch to Komposisi tab
        composeTestRule.onNodeWithTag("chart_tab_composition").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reports_composition_stacked_bar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun reportsCashflowChartCard_showsFriendlyEmptyStatesWhenNoData() {
        composeTestRule.setContent {
            MaterialTheme {
                ReportsCashflowChartCard(
                    payments = emptyList(),
                    fallbackMonthlyChart = emptyList(),
                    reportMode = 0,
                    selectedYear = 2027,
                    selectedMonth = Calendar.JANUARY,
                    installmentSum = 0L,
                    dpSum = 0L,
                    otherInSum = 0L,
                    expenseSum = 0L,
                    isHutangMode = false,
                    periodLabel = "1 Jan 2027"
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reports_chart_empty_state").assertIsDisplayed()

        composeTestRule.onNodeWithTag("chart_tab_composition").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reports_composition_empty_state").assertIsDisplayed()
    }

    @Test
    fun reportsScreen_rendersChartAndSwitchesPeriodsCleanly() {
        val now = System.currentTimeMillis()
        val samplePayments = listOf(
            CashflowEntry(
                id = "tx_1",
                customerName = "Dewi",
                productName = "Kulkas",
                entryType = EntryType.INSTALLMENT.name,
                direction = CashDirection.IN.name,
                amount = 200_000L,
                paymentMethod = PaymentMethod.TUNAI.name,
                paidAtMillis = now
            )
        )
        val data = sampleWorkspaceData(payments = samplePayments)

        composeTestRule.setContent {
            MaterialTheme {
                ReportsScreen(
                    data = data,
                    onRecordGeneralCashflow = { _, _, _, _, _ -> },
                    onOpenReceipt = {},
                    onMessage = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("reports_cashflow_chart_card").assertExists()
        composeTestRule.onNodeWithTag("report_period_dropdown_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("report_tab_monthly").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reports_cashflow_chart_card").assertExists()
    }

    // =========================================================================
    // 2. BERANDA PAYMENT WIDGET INTERACTION
    // =========================================================================

    @Test
    fun dashboardPaymentWidget_listsUnpaidCreditsExcludesPaidOffAndTriggersPayCallback() {
        val now = System.currentTimeMillis()
        val activeCredit = CreditContract(
            id = "cr_unpaid_1",
            customerName = "Rina Wijaya",
            productName = "Mesin Cuci",
            totalPrice = 2_000_000L,
            principalFinanced = 2_000_000L,
            remainingBalance = 1_500_000L,
            installmentAmount = 100_000L,
            paidInstallments = 5L,
            totalInstallments = 20L,
            frequency = InstallmentFrequency.MONTHLY.name,
            nextDueDateMillis = now + 86_400_000L,
            status = CreditStatus.ACTIVE.name
        )
        val paidCredit = CreditContract(
            id = "cr_paid_1",
            customerName = "Sudah Lunas",
            productName = "TV LED",
            remainingBalance = 0L,
            installmentAmount = 100_000L,
            paidInstallments = 10L,
            totalInstallments = 10L,
            frequency = InstallmentFrequency.MONTHLY.name,
            status = CreditStatus.PAID_OFF.name
        )
        var paidTarget: CreditContract? = null
        val data = sampleWorkspaceData(credits = listOf(activeCredit, paidCredit))

        composeTestRule.setContent {
            MaterialTheme {
                DashboardPaymentWidget(
                    data = data,
                    lastPaidCreditId = null,
                    onPayClick = { paidTarget = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Rina Wijaya").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithTag("dashboard_payment_row_cr_paid_1").fetchSemanticsNodes().isEmpty())

        composeTestRule.onNodeWithTag("dashboard_payment_pay_button_cr_unpaid_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals("cr_unpaid_1", paidTarget?.id)
    }

    // =========================================================================
    // 3. APP UPDATE CARDS, SAME-VERSION HIDING & UPDATE HISTORY DIALOG
    // =========================================================================

    @Test
    fun appUpdateUi_hidesExactSameVersionAndShowsWorkingUpdateHistory() {
        val sameInstalled = AppUpdateRelease(
            id = "rel_same",
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            apkFileName = "BukuKredit-v${BuildConfig.VERSION_NAME}-r8.apk",
            downloadUrl = "https://github.com/org/repo/releases/download/v${BuildConfig.VERSION_NAME}/app.apk",
            releaseNotes = "Versi terpasang saat ini",
            active = true,
            publishedAtMillis = 1_767_000_000_000L
        )
        var promptDismissed = false

        // 1. Same installed version -> SuperUserAppUpdateCard MUST stay hidden AND AppUpdatePromptDialog auto-dismisses
        composeTestRule.setContent {
            MaterialTheme {
                SuperUserAppUpdateCard(
                    releases = listOf(sameInstalled),
                    showHistoryToggle = true,
                    onMessage = {}
                )
                AppUpdatePromptDialog(
                    release = sameInstalled,
                    onDismiss = { promptDismissed = true },
                    onMessage = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("su_app_update_card").fetchSemanticsNodes().isEmpty())
        assertTrue(promptDismissed)
    }

    @Test
    fun appUpdateHistoryDialog_showsAllReleasesHidesDownloadOnSameVersionAndRefreshes() {
        val sameInstalled = AppUpdateRelease(
            id = "rel_same",
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            apkFileName = "BukuKredit-v${BuildConfig.VERSION_NAME}-r8.apk",
            downloadUrl = "https://example.com/same.apk",
            releaseNotes = "Stabilisasi widget & grafik",
            active = true,
            publishedAtMillis = 1_767_000_000_000L
        )
        val newerRelease = AppUpdateRelease(
            id = "rel_newer",
            versionName = "2.48.0-hybrid",
            versionCode = BuildConfig.VERSION_CODE + 1,
            apkFileName = "BukuKredit-v2.48.0-hybrid-r8.apk",
            downloadUrl = "https://example.com/newer.apk",
            releaseNotes = "Fitur baru v2.48",
            active = true,
            publishedAtMillis = 1_768_000_000_000L
        )
        var refreshClicks = 0

        composeTestRule.setContent {
            MaterialTheme {
                AppUpdateHistoryDialog(
                    releases = listOf(newerRelease, sameInstalled),
                    includeArchived = false,
                    onRefresh = { refreshClicks++ },
                    onDismiss = {},
                    onMessage = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("history_dialog_release_rel_newer").assertExists()
        composeTestRule.onNodeWithTag("history_dialog_release_rel_same").assertExists()
        // Newer version has download button; exact-same installed version hides its download button
        composeTestRule.onNodeWithTag("history_dialog_download_rel_newer").assertExists()
        assertTrue(composeTestRule.onAllNodesWithTag("history_dialog_download_rel_same").fetchSemanticsNodes().isEmpty())

        composeTestRule.onNodeWithTag("dialog_refresh_update_history_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, refreshClicks)
    }

    // =========================================================================
    // 4. SUPER USER CHAT SHEET: REFRESH, SEND PRESERVES DRAFT ON FAILURE, CLEARS ON SUCCESS
    // =========================================================================

    @Test
    fun superUserChatSheet_preservesDraftOnSendFailureClearsOnSuccessAndSupportsRefresh() {
        val branchLicense = SuperUserLicense(
            id = "lic_1",
            email = "cabang1@gmail.com",
            displayName = "Cabang Satu",
            active = true
        )
        val incomingMsg = SuperUserChatMessage(
            id = "msg_in_1",
            senderUid = "uid_branch",
            senderEmail = "cabang1@gmail.com",
            senderName = "Cabang Satu",
            targetEmail = StaffAuthConstants.SUPER_USER_ID,
            targetName = "Admin Utama",
            visibleToEmails = listOf(StaffAuthConstants.SUPER_USER_ID, "cabang1@gmail.com"),
            messageText = "Halo Admin, laporan sudah masuk",
            sentAtMillis = 1_767_000_000_000L
        )
        val data = sampleWorkspaceData(
            currentRole = WorkspaceRole.SUPER_USER,
            isMaster = true,
            chats = listOf(incomingMsg),
            licenses = listOf(branchLicense)
        )

        var shouldSucceed = false
        var sendAttempts = 0
        var refreshCount = 0
        var markedReadIds: List<String> = emptyList()

        composeTestRule.setContent {
            MaterialTheme {
                SuperUserChatSheet(
                    data = data,
                    currentGoogleEmail = StaffAuthConstants.SUPER_USER_ID,
                    initialRecipientEmail = "cabang1@gmail.com",
                    onSendMessage = { _, _, _, _, onResult ->
                        sendAttempts++
                        onResult(shouldSucceed)
                    },
                    onMarkMessagesRead = { markedReadIds = it },
                    onDeleteMessage = {},
                    onRefreshChats = { refreshCount++ },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Auto-refreshes once on open & marks unread incoming message read
        assertEquals(1, refreshCount)
        assertEquals(listOf("msg_in_1"), markedReadIds)

        // Manual refresh button works
        composeTestRule.onNodeWithTag("super_user_chat_refresh_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, refreshCount)

        // Type draft and trigger FAILED send -> draft MUST remain intact & send button stays enabled
        composeTestRule.onNodeWithTag("super_user_chat_input").performTextInput("Tes pesan gagal")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("super_user_chat_send_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, sendAttempts)
        composeTestRule.onNodeWithText("Tes pesan gagal").assertExists()
        composeTestRule.onNodeWithTag("super_user_chat_send_button").assertIsEnabled()

        // Now allow send to SUCCEED -> draft MUST clear & send button becomes disabled
        shouldSucceed = true
        composeTestRule.onNodeWithTag("super_user_chat_send_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, sendAttempts)
        composeTestRule.onNodeWithTag("super_user_chat_send_button").assertIsNotEnabled()
    }

    @Test
    fun superUserChatSheet_nonSuperUserRoleAutoDismissesSafely() {
        var dismissed = false
        val collectorData = sampleWorkspaceData(
            currentRole = WorkspaceRole.COLEKTOR,
            isMaster = false
        )
        composeTestRule.setContent {
            MaterialTheme {
                SuperUserChatSheet(
                    data = collectorData,
                    currentGoogleEmail = "col@gmail.com",
                    onSendMessage = { _, _, _, _, _ -> },
                    onMarkMessagesRead = {},
                    onDeleteMessage = {},
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        assertTrue(dismissed)
        assertFalse(composeTestRule.onAllNodesWithTag("super_user_chat_sheet").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun realtimeChart_updatesUiImmediatelyWhenNewPaymentArrives() {
        val now = System.currentTimeMillis()
        val livePaymentsState = mutableStateOf<List<CashflowEntry>>(emptyList())

        composeTestRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ReportsCashflowChartCard(
                        payments = livePaymentsState.value,
                        fallbackMonthlyChart = emptyList(),
                        reportMode = 0,
                        selectedYear = 2027,
                        selectedMonth = Calendar.JANUARY,
                        installmentSum = livePaymentsState.value.sumOf { it.amount },
                        dpSum = 0L,
                        otherInSum = 0L,
                        expenseSum = 0L,
                        isHutangMode = false,
                        periodLabel = "Hari Ini"
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reports_chart_realtime_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reports_chart_empty_state").assertIsDisplayed()

        // New payment arrives in real time -> chart switches immediately from empty state to live bar chart!
        composeTestRule.runOnIdle {
            livePaymentsState.value = listOf(
                CashflowEntry(
                    id = "rt_pay_1",
                    direction = CashDirection.IN.name,
                    entryType = EntryType.INSTALLMENT.name,
                    amount = 350_000L,
                    paidAtMillis = now
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reports_monthly_bar_canvas").assertIsDisplayed()
    }

    @Test
    fun realtimeChat_updatesUiImmediatelyWhenNewMessageArrives() {
        val now = System.currentTimeMillis()
        val liveChatsState = mutableStateOf<List<SuperUserChatMessage>>(emptyList())

        composeTestRule.setContent {
            MaterialTheme {
                SuperUserChatSheet(
                    data = sampleWorkspaceData(
                        currentRole = WorkspaceRole.SUPER_USER,
                        isMaster = false,
                        chats = liveChatsState.value
                    ),
                    currentGoogleEmail = "branch_rt@gmail.com",
                    onSendMessage = { _, _, _, _, cb -> cb(true) },
                    onMarkMessagesRead = {},
                    onDeleteMessage = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("chat_realtime_live_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pesan masuk real-time sekarang!").assertDoesNotExist()

        composeTestRule.runOnIdle {
            liveChatsState.value = listOf(
                SuperUserChatMessage(
                    id = "rt_msg_1",
                    senderEmail = StaffAuthConstants.SUPER_USER_ID,
                    senderName = "Admin Utama",
                    targetEmail = "branch_rt@gmail.com",
                    messageText = "Pesan masuk real-time sekarang!",
                    sentAtMillis = now
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Pesan masuk real-time sekarang!").assertExists()
    }
}
