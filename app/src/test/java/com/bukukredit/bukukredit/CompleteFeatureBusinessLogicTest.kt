package com.bukukredit.bukukredit

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.bukukredit.bukukredit.data.firebase.AutoByobRegistrationOrchestrator
import com.bukukredit.bukukredit.data.firebase.DatabaseMemoryCategory
import com.bukukredit.bukukredit.data.firebase.FirebaseProjectCleanupEngine
import com.bukukredit.bukukredit.data.firebase.FirebaseRealtimeSyncMonitor
import com.bukukredit.bukukredit.data.firebase.FirebaseRealtimeSyncSignal
import com.bukukredit.bukukredit.data.firebase.GoogleServicesJsonParser
import com.bukukredit.bukukredit.data.firebase.MainDatabaseMemoryAnalyzer
import com.bukukredit.bukukredit.data.firebase.OperationType
import com.bukukredit.bukukredit.data.firebase.SyncConnectionState
import com.bukukredit.bukukredit.data.firebase.SyncStatusInfo
import com.bukukredit.bukukredit.data.firebase.handleFirestoreError
import com.bukukredit.bukukredit.data.local.PaidOffContractArchiver
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.AppUpdateRelease
import com.bukukredit.bukukredit.data.model.CashDirection
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.ConflictIdentityField
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.Customer
import com.bukukredit.bukukredit.data.model.CustomerIdentityValidator
import com.bukukredit.bukukredit.data.model.DailyRemittance
import com.bukukredit.bukukredit.data.model.DueUrgency
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.ProductItem
import com.bukukredit.bukukredit.data.model.RegisteredIdentityRole
import com.bukukredit.bukukredit.data.model.ScheduleItemStatus
import com.bukukredit.bukukredit.data.model.StaffAccount
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.TenantIsolationEngine
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.model.computeDefaultFinalDueDateMillis
import com.bukukredit.bukukredit.data.model.computeNextDueDateMillis
import com.bukukredit.bukukredit.data.model.generateInstallmentSchedule
import com.bukukredit.bukukredit.data.model.EffectivePermissions
import com.bukukredit.bukukredit.data.model.SuperUserChatMessage
import com.bukukredit.bukukredit.data.preferences.CalculatorRatePreferences
import com.bukukredit.bukukredit.data.preferences.CreditMarginBasis
import com.bukukredit.bukukredit.data.preferences.StaffSessionPreferences
import com.bukukredit.bukukredit.service.GlobalCrashRecoveryManager
import com.bukukredit.bukukredit.service.RemoteConfigSduiEngine
import com.bukukredit.bukukredit.service.SuperUserBackgroundNotificationEngine
import com.bukukredit.bukukredit.service.ThermalReceiptFormatter
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.screens.DashboardPaymentWidgetMemory
import com.bukukredit.bukukredit.ui.screens.PaymentWidgetPeriodFilter
import com.bukukredit.bukukredit.ui.screens.buildSixMonthChartSeries
import com.bukukredit.bukukredit.ui.screens.calculateCreditQuote
import com.bukukredit.bukukredit.ui.screens.calculateCreditQuoteFromPreferences
import com.google.firebase.firestore.FirebaseFirestoreException
import com.bukukredit.bukukredit.util.EmailOtpResetManager
import com.bukukredit.bukukredit.util.EmailOtpVerifyResult
import com.bukukredit.bukukredit.util.InputSanitizer
import com.bukukredit.bukukredit.util.MasterSecurityManager
import com.bukukredit.bukukredit.util.MasterSecurityPreferences
import com.bukukredit.bukukredit.util.PasswordStrengthLevel
import com.bukukredit.bukukredit.widget.HomePaymentWidgetProvider
import com.bukukredit.bukukredit.widget.HomePaymentWidgetStore
import com.bukukredit.bukukredit.widget.WidgetInteractiveState
import com.bukukredit.bukukredit.widget.WidgetStage
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompleteFeatureBusinessLogicTest {

    // =========================================================================
    // 1. CREDIT & HUTANG CALCULATOR ENGINE
    // =========================================================================

    @Test
    fun creditCalculator_computesMarginPrincipalAndRoundingAccuratelyForAllModes() {
        // FROM_CASH_PRICE: 1_000_000 cash, 100_000 DP, 2% per month x 10 months = 20% margin = 200_000
        // totalCreditPrice = 1_200_000, financedPrincipal = 1_100_000, per installment = 110_000
        val quoteFromCash = calculateCreditQuote(
            cashPrice = 1_000_000L,
            downPayment = 100_000L,
            ratePercentPerPeriod = 2.0,
            tenor = 10L,
            frequency = InstallmentFrequency.MONTHLY,
            basis = CreditMarginBasis.FROM_CASH_PRICE,
            roundToThousand = true
        )
        assertEquals(20.0, quoteFromCash.marginPercent, 0.001)
        assertEquals(200_000L, quoteFromCash.marginAmount)
        assertEquals(1_200_000L, quoteFromCash.totalCreditPrice)
        assertEquals(1_100_000L, quoteFromCash.financedPrincipal)
        assertEquals(110_000L, quoteFromCash.perInstallment)

        // FROM_FINANCED_PRINCIPAL: base = 900_000, 20% margin = 180_000, financed = 1_080_000, 108_000/mo
        val quoteFromPrincipal = calculateCreditQuote(
            cashPrice = 1_000_000L,
            downPayment = 100_000L,
            ratePercentPerPeriod = 2.0,
            tenor = 10L,
            frequency = InstallmentFrequency.MONTHLY,
            basis = CreditMarginBasis.FROM_FINANCED_PRINCIPAL,
            roundToThousand = true
        )
        assertEquals(180_000L, quoteFromPrincipal.marginAmount)
        assertEquals(1_080_000L, quoteFromPrincipal.financedPrincipal)
        assertEquals(1_180_000L, quoteFromPrincipal.totalCreditPrice)
        assertEquals(108_000L, quoteFromPrincipal.perInstallment)

        // Rounding up to nearest 1,000 for uneven division
        val quoteRounded = calculateCreditQuote(
            cashPrice = 1_000_000L,
            downPayment = 0L,
            ratePercentPerPeriod = 0.0,
            tenor = 3L,
            frequency = InstallmentFrequency.MONTHLY,
            basis = CreditMarginBasis.FROM_CASH_PRICE,
            roundToThousand = true
        )
        assertEquals(333_334L, quoteRounded.rawPerInstallment)
        assertEquals(334_000L, quoteRounded.perInstallment)

        // Edge case: DP >= cash price & zero tenor clamped safely
        val quoteEdge = calculateCreditQuote(
            cashPrice = 500_000L,
            downPayment = 800_000L,
            ratePercentPerPeriod = 0.0,
            tenor = 0L,
            frequency = InstallmentFrequency.DAILY,
            basis = CreditMarginBasis.FROM_CASH_PRICE,
            roundToThousand = false
        )
        assertEquals(1L, quoteEdge.tenor)
        assertEquals(0L, quoteEdge.financedPrincipal)
        assertEquals(0L, quoteEdge.perInstallment)

        // Preferences wrapper honors custom daily/weekly/monthly rates
        val prefs = CalculatorRatePreferences(
            dailyPercentPerDay = 0.5,
            weeklyPercentPer7Days = 1.5,
            monthlyPercentPer30Days = 3.0,
            marginBasis = CreditMarginBasis.FROM_CASH_PRICE,
            roundToThousand = true
        )
        val dailyFromPrefs = calculateCreditQuoteFromPreferences(
            cashPrice = 1_000_000L,
            downPayment = 0L,
            tenor = 30L,
            frequency = InstallmentFrequency.DAILY,
            calculatorRates = prefs
        )
        assertEquals(15.0, dailyFromPrefs.marginPercent, 0.001)
        assertEquals(1_150_000L, dailyFromPrefs.totalCreditPrice)
    }

    // =========================================================================
    // 2. INSTALLMENT SCHEDULE, DUE DATES & URGENCY LIFECYCLE
    // =========================================================================

    @Test
    fun installmentSchedule_andDueUrgency_trackPaidOverdueAndUpcomingCleanly() {
        val baseCal = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 1, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMillis = baseCal.timeInMillis
        val dayMs = 24L * 60L * 60L * 1000L

        val nextDaily = computeNextDueDateMillis(startMillis, InstallmentFrequency.DAILY, 1)
        assertTrue(nextDaily > startMillis)
        val nextWeekly = computeNextDueDateMillis(startMillis, InstallmentFrequency.WEEKLY, 1)
        assertTrue(nextWeekly - startMillis >= 6L * dayMs)
        val nextMonthly = computeNextDueDateMillis(startMillis, InstallmentFrequency.MONTHLY, 1)
        assertTrue(nextMonthly > nextWeekly)

        val finalDue = computeDefaultFinalDueDateMillis(startMillis, InstallmentFrequency.MONTHLY, 6L)
        assertTrue(finalDue > nextMonthly)

        val now = computeNextDueDateMillis(startMillis, InstallmentFrequency.MONTHLY, 3) + dayMs
        val contract = CreditContract(
            id = "cr_sched",
            customerName = "Andi",
            productName = "Kulkas",
            totalPrice = 1_200_000L,
            principalFinanced = 1_200_000L,
            remainingBalance = 800_000L,
            installmentAmount = 200_000L,
            totalInstallments = 6L,
            paidInstallments = 2L,
            paidInstallmentsAmount = 400_000L,
            frequency = InstallmentFrequency.MONTHLY.name,
            startDateMillis = startMillis,
            nextDueDateMillis = computeNextDueDateMillis(startMillis, InstallmentFrequency.MONTHLY, 3),
            status = CreditStatus.ACTIVE.name
        )
        assertEquals(DueUrgency.OVERDUE, contract.dueUrgency(now))

        val schedule = generateInstallmentSchedule(
            anchorDueDateMillis = contract.nextDueDateMillis,
            frequency = contract.frequencyEnum(),
            totalInstallments = contract.totalInstallments,
            principalFinanced = contract.principalFinanced,
            installmentAmount = contract.installmentAmount,
            paidInstallments = contract.paidInstallments,
            isPaidOff = false,
            remainingBalanceOverride = contract.remainingBalance
        )
        assertEquals(6, schedule.size)
        assertEquals(ScheduleItemStatus.PAID, schedule[0].status)
        assertEquals(ScheduleItemStatus.PAID, schedule[1].status)
        assertEquals(ScheduleItemStatus.NEXT_DUE, schedule[2].status)
        assertEquals(ScheduleItemStatus.UPCOMING, schedule[5].status)

        val paidOffContract = contract.copy(remainingBalance = 0L, status = CreditStatus.PAID_OFF.name)
        assertEquals(DueUrgency.PAID_OFF, paidOffContract.dueUrgency(now))
    }

    // =========================================================================
    // 3. CUSTOMER IDENTITY CONFLICT VALIDATOR (TAHAP 1 & TAHAP 2)
    // =========================================================================

    @Test
    fun customerIdentityValidator_blocksDuplicateCustomersAndStaffWhileAllowingSelfEdit() {
        val existingCustomerKredit = Customer(
            id = "cust_1",
            name = "Budi Santoso",
            ktpNumber = "3201-1234-5678-0001",
            phone = "081234567890",
            googleEmail = "budi@gmail.com",
            appMode = AppOperatingMode.KREDIT.name
        )
        val existingCustomerHutangCounterpart = Customer(
            id = "cust_1_hutang",
            name = "Budi Santoso",
            ktpNumber = "3201123456780001",
            phone = "+6281234567890",
            googleEmail = "budi@gmail.com",
            appMode = AppOperatingMode.HUTANG_PIUTANG.name
        )
        val staffCollector = StaffAccount(
            id = "col_1",
            username = "kolektor_agus",
            displayName = "Agus Kolektor",
            role = WorkspaceRole.COLEKTOR.name,
            ktpNumber = "3201999988887777",
            phone = "089988776655",
            googleEmail = "agus.col@gmail.com"
        )

        val directory = CustomerIdentityValidator.buildRegisteredIdentityDirectory(
            workspaceProfile = null,
            personalProfile = null,
            activeGoogleEmail = StaffAuthConstants.SUPER_USER_ID,
            isMasterGoogleOwner = true,
            currentRole = WorkspaceRole.SUPER_USER,
            superUserLicenses = emptyList(),
            ownSuperUserLicense = null,
            superUserRequests = emptyList(),
            billingConfig = null,
            staffAccounts = listOf(staffCollector),
            members = emptyList(),
            invites = emptyList(),
            allCustomers = listOf(existingCustomerKredit, existingCustomerHutangCounterpart)
        )

        // Adding new customer with same phone in +62 format or NIK with spaces MUST conflict
        val dupResult = CustomerIdentityValidator.validateCustomerInput(
            name = "  budi   santoso ",
            ktpNumber = "3201 1234 5678 0001",
            phone = "6281234567890",
            email = "BUDI@GMAIL.COM",
            registeredIdentities = directory,
            editingCustomer = null
        )
        assertTrue(dupResult.hasConflict)
        assertEquals(4, dupResult.allConflicts.size)
        assertEquals(RegisteredIdentityRole.PELANGGAN_DAN_DEBITUR, dupResult.nameConflict?.matchedRole)
        assertEquals(ConflictIdentityField.NIK, dupResult.nikConflict?.field)
        assertTrue(dupResult.summaryNotificationMessage().contains("Pemberitahuan Pendaftaran Ditolak"))

        // Adding customer using Master Owner email or Kolektor phone MUST be rejected as staff/admin
        val staffConflict = CustomerIdentityValidator.validateCustomerInput(
            name = "Orang Baru",
            ktpNumber = "3201999988887777",
            phone = "89988776655",
            email = StaffAuthConstants.SUPER_USER_ID,
            registeredIdentities = directory,
            editingCustomer = null
        )
        assertTrue(staffConflict.hasConflict)
        assertEquals(RegisteredIdentityRole.SUPER_USER_UTAMA, staffConflict.emailConflict?.matchedRole)
        assertEquals(RegisteredIdentityRole.KOLEKTOR, staffConflict.nikConflict?.matchedRole)
        assertEquals(RegisteredIdentityRole.KOLEKTOR, staffConflict.phoneConflict?.matchedRole)

        // Editing Budi himself (including matching opposite-mode counterpart) MUST be allowed
        val selfEditResult = CustomerIdentityValidator.validateCustomerInput(
            name = "Budi Santoso",
            ktpNumber = "3201123456780001",
            phone = "081234567890",
            email = "budi@gmail.com",
            registeredIdentities = directory,
            editingCustomer = existingCustomerKredit
        )
        assertFalse(selfEditResult.hasConflict)
    }

    // =========================================================================
    // 4. MULTI-TENANT & DYNAMIC MULTI-REGION ISOLATION ENGINE
    // =========================================================================

    @Test
    fun tenantIsolationEngine_enforcesMultiRegionFailClosedBoundaries() {
        val userMulti = StaffAccount(
            id = "u_multi",
            username = "umulti",
            displayName = "User Multi",
            role = WorkspaceRole.USER.name,
            regionCode = "REG_A",
            allowedRegionCodes = listOf("REG_A", "REG_B")
        )
        val colUnderMulti = StaffAccount(
            id = "c_multi",
            username = "cmulti",
            displayName = "Kolektor Multi",
            role = WorkspaceRole.COLEKTOR.name,
            parentAccountId = "u_multi"
        )
        val staff = listOf(userMulti, colUnderMulti)

        val custA = Customer(id = "ca", ownerAccountId = "u_multi", name = "Cust A", regionCode = "REG_A")
        val custB = Customer(id = "cb", ownerAccountId = "u_multi", name = "Cust B", regionCode = "REG_B")
        val custC = Customer(id = "cc", ownerAccountId = "u_multi", name = "Cust C", regionCode = "REG_C")

        val credA = CreditContract(id = "cra", customerId = "ca", ownerAccountId = "u_multi", regionCode = "REG_A", assignedCollectorId = "c_multi")
        val credB = CreditContract(id = "crb", customerId = "cb", ownerAccountId = "u_multi", regionCode = "REG_B", assignedCollectorId = "other_col")
        val credC = CreditContract(id = "crc", customerId = "cc", ownerAccountId = "u_multi", regionCode = "REG_C")

        val payA = CashflowEntry(id = "pa", ownerAccountId = "u_multi", regionCode = "REG_A", recordedByAccountId = "c_multi")
        val payOther = CashflowEntry(id = "pb", ownerAccountId = "u_multi", regionCode = "REG_B", recordedByAccountId = "other_col")
        val remA = DailyRemittance(id = "ra", ownerAccountId = "u_multi", senderAccountId = "c_multi", regionCode = "REG_A")

        // Fail-closed on blank actor ID
        val failClosed = TenantIsolationEngine.filterForRole(
            role = WorkspaceRole.USER,
            actorAccountId = "",
            actorDisplayName = "",
            parentAccountId = "",
            requestedFilterId = null,
            allStaffAccounts = staff,
            allCustomers = listOf(custA, custB, custC),
            allProducts = listOf(ProductItem(id = "p1", ownerAccountId = "u_multi", regionCode = "REG_A")),
            allCredits = listOf(credA, credB, credC),
            allPayments = listOf(payA, payOther),
            allDailyRemittances = listOf(remA)
        )
        assertTrue(failClosed.customers.isEmpty())
        assertTrue(failClosed.credits.isEmpty())

        // User sees REG_A & REG_B, NEVER REG_C
        val userScope = TenantIsolationEngine.filterForRole(
            role = WorkspaceRole.USER,
            actorAccountId = "u_multi",
            actorDisplayName = "User Multi",
            parentAccountId = "",
            requestedFilterId = null,
            allStaffAccounts = staff,
            allCustomers = listOf(custA, custB, custC),
            allProducts = emptyList(),
            allCredits = listOf(credA, credB, credC),
            allPayments = listOf(payA, payOther),
            allDailyRemittances = listOf(remA)
        )
        assertEquals(setOf("ca", "cb"), userScope.customers.map { it.id }.toSet())
        assertEquals(setOf("cra", "crb"), userScope.credits.map { it.id }.toSet())

        // User narrows to permitted REGION:REG_B
        val userNarrowed = TenantIsolationEngine.filterForRole(
            role = WorkspaceRole.USER,
            actorAccountId = "u_multi",
            actorDisplayName = "User Multi",
            parentAccountId = "",
            requestedFilterId = TenantIsolationEngine.regionFilterKey("REG_B"),
            allStaffAccounts = staff,
            allCustomers = listOf(custA, custB, custC),
            allProducts = emptyList(),
            allCredits = listOf(credA, credB, credC),
            allPayments = listOf(payA, payOther),
            allDailyRemittances = listOf(remA)
        )
        assertEquals(listOf("cb"), userNarrowed.customers.map { it.id })

        // Kolektor inherits parent regions, sees ONLY self-assigned/unassigned credits & own payments/remittances
        val colScope = TenantIsolationEngine.filterForRole(
            role = WorkspaceRole.COLEKTOR,
            actorAccountId = "c_multi",
            actorDisplayName = "Kolektor Multi",
            parentAccountId = "u_multi",
            requestedFilterId = null,
            allStaffAccounts = staff,
            allCustomers = listOf(custA, custB, custC),
            allProducts = emptyList(),
            allCredits = listOf(credA, credB, credC),
            allPayments = listOf(payA, payOther),
            allDailyRemittances = listOf(remA),
            kolektorFollowsParentRegion = true
        )
        assertEquals(listOf("cra"), colScope.credits.map { it.id })
        assertEquals(listOf("pa"), colScope.payments.map { it.id })
        assertEquals(listOf("ra"), colScope.dailyRemittances.map { it.id })
        assertTrue(colScope.visibleStaffAccounts.isEmpty())
    }

    // =========================================================================
    // 5. SECURITY, PBKDF2, PIN, LOCKOUT, AUDIT LOG, EMAIL OTP & SANITIZER
    // =========================================================================

    @Test
    fun masterSecurityAndEmailOtpAndSanitizer_enforceCryptographicAndInputSafety() {
        val hash = MasterSecurityManager.hashSecretPbkdf2("RahasiaKuat#2027")
        assertTrue(hash.startsWith("pbkdf2_v2$"))
        assertTrue(MasterSecurityManager.verifySecret("RahasiaKuat#2027", hash))
        assertFalse(MasterSecurityManager.verifySecret("salah", hash))
        assertFalse(MasterSecurityManager.verifyMasterPassword("RahasiaKuat#2027", null, null))
        assertTrue(MasterSecurityManager.verifyMasterPassword("RahasiaKuat#2027", hash, null))

        // Legacy SHA-256 fallback still works
        val legacyHash = StaffAuthConstants.sha256("LegacyPass123")
        assertTrue(MasterSecurityManager.verifySecret("LegacyPass123", legacyHash))

        // PIN format & password strength
        assertTrue(MasterSecurityManager.isValidPinFormat("123456"))
        assertFalse(MasterSecurityManager.isValidPinFormat("12345"))
        assertFalse(MasterSecurityManager.isValidPinFormat("12345a"))
        assertEquals(PasswordStrengthLevel.WEAK, MasterSecurityManager.evaluatePasswordStrength("abc").level)
        assertEquals(PasswordStrengthLevel.VERY_STRONG, MasterSecurityManager.evaluatePasswordStrength("AbcDef123456!").level)

        // Progressive brute-force lockout
        assertEquals(0L, MasterSecurityManager.computeLockoutDurationMillis(4))
        assertEquals(60_000L, MasterSecurityManager.computeLockoutDurationMillis(5))
        assertEquals(120_000L, MasterSecurityManager.computeLockoutDurationMillis(6))
        assertEquals(900_000L, MasterSecurityManager.computeLockoutDurationMillis(10))

        // Security score & audit log cap
        val fullPrefs = MasterSecurityPreferences(
            customMasterPasswordHash = hash,
            pinEnabled = true,
            pinHash = MasterSecurityManager.hashSecretPbkdf2("654321"),
            requirePinForSensitiveActions = true,
            autoLockMinutes = 5,
            screenSecurityFlagEnabled = true
        )
        assertEquals(100, fullPrefs.securityScorePercent())

        var log = "[]"
        for (i in 1..45) {
            log = MasterSecurityManager.appendAuditLog(log, "ACTION_$i", "Detail $i", true, 1_700_000_000_000L + i)
        }
        val parsed = MasterSecurityManager.parseAuditLog(log)
        assertEquals(MasterSecurityManager.MAX_AUDIT_ENTRIES, parsed.size)
        assertEquals("ACTION_45", parsed.first().action)

        // Email OTP challenge lifecycle
        val t0 = 1_760_000_000_000L
        val (plainOtp, challenge) = EmailOtpResetManager.generateChallenge("Owner@Example.com", nowMillis = t0)
        assertEquals(6, plainOtp.length)
        assertEquals("owner@example.com", challenge.emailNormalized)
        assertEquals("ow**r@example.com", EmailOtpResetManager.maskEmail("owner@example.com"))
        assertEquals("05:00", EmailOtpResetManager.formatCountdown(300))

        // Wrong code decrements attempts, 5th wrong code locks out
        var current = challenge
        val wrongOtp = if (plainOtp == "000000") "999999" else "000000"
        for (attempt in 1..4) {
            val res = EmailOtpResetManager.verifyCode(current, wrongOtp, nowMillis = t0 + 1000L)
            assertTrue(res is EmailOtpVerifyResult.InvalidCode)
            current = (res as EmailOtpVerifyResult.InvalidCode).updatedChallenge
            assertEquals(5 - attempt, res.remainingAttempts)
        }
        assertEquals(EmailOtpVerifyResult.LockedOut, EmailOtpResetManager.verifyCode(current, wrongOtp, nowMillis = t0 + 2000L))

        // Fresh challenge verifies with right OTP and rejects after expiry
        val (otp2, challenge2) = EmailOtpResetManager.generateChallenge("user@domain.com", nowMillis = t0)
        val okRes = EmailOtpResetManager.verifyCode(challenge2, otp2, nowMillis = t0 + 10_000L)
        assertTrue(okRes is EmailOtpVerifyResult.Verified)
        assertEquals(
            EmailOtpVerifyResult.Expired,
            EmailOtpResetManager.verifyCode(challenge2, otp2, nowMillis = t0 + EmailOtpResetManager.OTP_TTL_MILLIS + 1L)
        )

        // InputSanitizer prevents CSV formula injection
        val safeCsv = InputSanitizer.sanitizeCsvCell("=CMD|' /C calc'!A0")
        assertFalse(safeCsv.startsWith("="))
        assertFalse(safeCsv.startsWith("\"="))
    }

    // =========================================================================
    // 6. PAID-OFF CONTRACT ARCHIVER
    // =========================================================================

    @Test
    fun paidOffContractArchiver_archivesOnlyOldPaidOffContractsAndPersistsLocally() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_780_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        val wsId = "ws_archive_test_${System.nanoTime()}"

        val oldPaidOff = CreditContract(
            id = "c_old_paid",
            customerId = "cust1",
            customerName = "Siti Lama",
            remainingBalance = 0L,
            startDateMillis = now - 150L * dayMs,
            nextDueDateMillis = now - 100L * dayMs,
            status = CreditStatus.PAID_OFF.name
        )
        val recentPaidOff = CreditContract(
            id = "c_recent_paid",
            customerId = "cust2",
            customerName = "Budi Baru Lunas",
            remainingBalance = 0L,
            startDateMillis = now - 60L * dayMs,
            nextDueDateMillis = now - 10L * dayMs,
            status = CreditStatus.PAID_OFF.name
        )
        val activeOld = CreditContract(
            id = "c_active_old",
            customerId = "cust3",
            customerName = "Wati Aktif",
            remainingBalance = 250_000L,
            startDateMillis = now - 150L * dayMs,
            nextDueDateMillis = now - 100L * dayMs,
            status = CreditStatus.ACTIVE.name
        )

        val result = PaidOffContractArchiver.archiveOldPaidOff(
            context = context,
            workspaceId = wsId,
            contracts = listOf(oldPaidOff, recentPaidOff, activeOld),
            nowMillis = now
        )
        assertEquals(listOf("c_old_paid"), result.newlyArchivedContracts.map { it.id })
        assertEquals(setOf("c_recent_paid", "c_active_old"), result.activeContracts.map { it.id }.toSet())
        assertEquals(1, result.totalArchivedCount)

        val reloaded = PaidOffContractArchiver.loadArchived(context, wsId)
        assertEquals(1, reloaded.size)
        assertEquals("Siti Lama", reloaded.first().customerName)
    }

    // =========================================================================
    // 7. BYOB DEEP CLOUD CLEANUP SAFETY & HTTP CLASSIFIER
    // =========================================================================

    @Test
    fun firebaseProjectCleanupEngine_blocksMasterProjectAndClassifiesResponses() {
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID))
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject("  IMPERIAL-SIGNER-281009  "))
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject(""))
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject("bad project!"))
        assertTrue(FirebaseProjectCleanupEngine.isDeletableExternalProject("bk-pool-auto-byob-1148"))
        assertEquals(15, FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS.size)

        val deletedOk = FirebaseProjectCleanupEngine.classifyProjectDeleteHttpResult(
            projectId = "bk-pool-auto-byob-1148",
            httpCode = 200,
            responseBody = """{"done":true}""",
            databaseDeleted = true
        )
        assertTrue(deletedOk.projectDeleted)
        assertTrue(deletedOk.databaseDeleted)
        assertFalse(deletedOk.alreadyAbsent)

        val alreadyGone = FirebaseProjectCleanupEngine.classifyProjectDeleteHttpResult(
            projectId = "bk-pool-auto-byob-1148",
            httpCode = 404,
            responseBody = """{"error":{"status":"NOT_FOUND"}}""",
            databaseDeleted = true
        )
        assertTrue(alreadyGone.projectDeleted)
        assertTrue(alreadyGone.alreadyAbsent)

        val denied = FirebaseProjectCleanupEngine.classifyProjectDeleteHttpResult(
            projectId = "bk-pool-auto-byob-1148",
            httpCode = 403,
            responseBody = """{"error":{"status":"PERMISSION_DENIED","message":"Not owner"}}""",
            databaseDeleted = false
        )
        assertFalse(denied.projectDeleted)
        assertTrue(denied.detail.contains("403"))
    }

    // =========================================================================
    // 8. BERANDA WIDGET MEMORY, SYNC NO-SHIFT GUARD & HOME WIDGET NO-JUMP
    // =========================================================================

    @Test
    fun dashboardWidgetMemory_andHomeWidgetTransientStatus_preventLayoutJumpAndPreserveState() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Beranda widget remembers period & scroll position per operating mode
        DashboardPaymentWidgetMemory.savePeriod(context, AppOperatingMode.KREDIT.name, PaymentWidgetPeriodFilter.WEEKLY)
        DashboardPaymentWidgetMemory.savePosition(context, AppOperatingMode.KREDIT.name, PaymentWidgetPeriodFilter.WEEKLY, 4, 120)
        DashboardPaymentWidgetMemory.savePeriod(context, AppOperatingMode.HUTANG_PIUTANG.name, PaymentWidgetPeriodFilter.MONTHLY)

        assertEquals(PaymentWidgetPeriodFilter.WEEKLY, DashboardPaymentWidgetMemory.loadPeriod(context, AppOperatingMode.KREDIT.name))
        assertEquals(4 to 120, DashboardPaymentWidgetMemory.loadPosition(context, AppOperatingMode.KREDIT.name, PaymentWidgetPeriodFilter.WEEKLY))
        assertEquals(PaymentWidgetPeriodFilter.MONTHLY, DashboardPaymentWidgetMemory.loadPeriod(context, AppOperatingMode.HUTANG_PIUTANG.name))

        // Optimistic local write during Pay & Print MUST NOT flip cache-only disconnected banner
        FirebaseRealtimeSyncMonitor.reset()
        FirebaseRealtimeSyncMonitor.onSnapshotMetadata(isFromCache = false, hasPendingWrites = false)
        FirebaseRealtimeSyncMonitor.onSnapshotMetadata(isFromCache = true, hasPendingWrites = true)
        val onlineInfo = SyncStatusInfo(
            connectionState = SyncConnectionState.ONLINE_SYNCED,
            isNetworkOnline = true,
            isManualOfflineMode = false,
            pendingWritesCount = 0
        )
        assertNull(
            FirebaseRealtimeSyncMonitor.resolveBannerModel(
                syncInfo = onlineInfo,
                isQuotaExhausted = false,
                signal = FirebaseRealtimeSyncMonitor.signal.value
            )
        )
        FirebaseRealtimeSyncMonitor.reset()

        // Home Screen Widget: non-error busy/success message MUST NOT show widget_status_banner (avoids vertical shift)
        val manager = AppWidgetManager.getInstance(context)
        val widgetId = Shadows.shadowOf(manager)
            .createWidget(HomePaymentWidgetProvider::class.java, R.layout.widget_home_payment)
        HomePaymentWidgetStore.saveInteractiveState(
            context,
            widgetId,
            WidgetInteractiveState(
                stage = WidgetStage.LIST,
                isBusy = false,
                statusMessage = "Tercetak ke RPP02N",
                statusIsError = false
            )
        )
        HomePaymentWidgetProvider.updateAppWidget(context, manager, widgetId)
        val viewNormal = Shadows.shadowOf(manager).getViewFor(widgetId)
        val bannerNormal = viewNormal.findViewById<View>(R.id.widget_status_banner)
        val subtitleNormal = viewNormal.findViewById<TextView>(R.id.widget_header_subtitle)
        assertEquals(View.GONE, bannerNormal.visibility)
        assertEquals("Tercetak ke RPP02N", subtitleNormal.text.toString())

        // Error message DOES show widget_status_banner
        HomePaymentWidgetStore.saveInteractiveState(
            context,
            widgetId,
            WidgetInteractiveState(
                stage = WidgetStage.LIST,
                isBusy = false,
                statusMessage = "Printer terputus",
                statusIsError = true
            )
        )
        HomePaymentWidgetProvider.updateAppWidget(context, manager, widgetId)
        val viewError = Shadows.shadowOf(manager).getViewFor(widgetId)
        assertEquals(View.VISIBLE, viewError.findViewById<View>(R.id.widget_status_banner).visibility)
    }

    // =========================================================================
    // 9. CURRENT APP VERSION & EXACT-SAME-VERSION UPDATE HIDING
    // =========================================================================

    @Test
    fun appVersion_matchesV247AndHidesSameInstalledRelease() {
        assertEquals(63, BuildConfig.VERSION_CODE)
        assertEquals("2.47.0-hybrid", BuildConfig.VERSION_NAME)

        val sameRelease = AppUpdateRelease(
            id = "rel_247",
            versionName = "2.47.0-hybrid",
            versionCode = 63,
            active = true
        )
        assertTrue(sameRelease.isSameInstalledVersion(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME))
        assertFalse(sameRelease.isNewerThan(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME))

        val newerRelease = AppUpdateRelease(
            id = "rel_248",
            versionName = "2.48.0-hybrid",
            versionCode = 64,
            active = true
        )
        assertFalse(newerRelease.isSameInstalledVersion(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME))
        assertTrue(newerRelease.isNewerThan(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME))
    }

    // =========================================================================
    // 10. SIX-MONTH CHART CALENDAR BOUNDARY REGRESSION (FEB / 30-DAY / 31-DAY)
    // =========================================================================

    @Test
    fun buildSixMonthChartSeries_respectsExactMonthEndForShortAndLongMonths() {
        fun at(year: Int, month: Int, day: Int, hour: Int = 12): Long =
            Calendar.getInstance().apply {
                set(year, month, day, hour, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

        val entries = listOf(
            // Nov 30 (last day of 30-day month)
            CashflowEntry(id = "nov30", direction = CashDirection.IN.name, amount = 100_000L, paidAtMillis = at(2026, Calendar.NOVEMBER, 30, 22)),
            // Dec 1 (must NOT bleed into November!)
            CashflowEntry(id = "dec1", direction = CashDirection.IN.name, amount = 200_000L, paidAtMillis = at(2026, Calendar.DECEMBER, 1, 8)),
            // Dec 31 (last day of 31-day month)
            CashflowEntry(id = "dec31", direction = CashDirection.IN.name, amount = 50_000L, paidAtMillis = at(2026, Calendar.DECEMBER, 31, 22)),
            // Feb 28 (last day of non-leap Feb 2027)
            CashflowEntry(id = "feb28", direction = CashDirection.IN.name, amount = 300_000L, paidAtMillis = at(2027, Calendar.FEBRUARY, 28, 22)),
            // Mar 1 (must NOT bleed into February!)
            CashflowEntry(id = "mar1", direction = CashDirection.IN.name, amount = 400_000L, paidAtMillis = at(2027, Calendar.MARCH, 1, 8))
        )

        val series = buildSixMonthChartSeries(entries, anchorYear = 2027, anchorMonthZeroBased = Calendar.MARCH)
        assertEquals(6, series.size)

        val nov = series.first { it.year == 2026 && it.monthZeroBased == Calendar.NOVEMBER }
        val dec = series.first { it.year == 2026 && it.monthZeroBased == Calendar.DECEMBER }
        val feb = series.first { it.year == 2027 && it.monthZeroBased == Calendar.FEBRUARY }
        val mar = series.first { it.year == 2027 && it.monthZeroBased == Calendar.MARCH }

        assertEquals(100_000L, nov.inflow)
        assertEquals(250_000L, dec.inflow)
        assertEquals(300_000L, feb.inflow)
        assertEquals(400_000L, mar.inflow)
    }

    // =========================================================================
    // 11. BYOB GOOGLE-SERVICES.JSON PARSER
    // =========================================================================

    @Test
    fun googleServicesJsonParser_extractsValidConfigAndFlagsMissingFieldsOrMismatch() {
        val validJson = """
            {
              "project_info": {
                "project_number": "123456789012",
                "project_id": "tenant-cabang-solo",
                "storage_bucket": "tenant-cabang-solo.firebasestorage.app"
              },
              "client": [
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:123456789012:android:abcdef123456",
                    "android_client_info": {
                      "package_name": "com.bukukredit.bukukredit"
                    }
                  },
                  "oauth_client": [
                    { "client_id": "123456789012-web.apps.googleusercontent.com", "client_type": 3 }
                  ],
                  "api_key": [
                    { "current_key": "AIzaSyTenantValidTestKey1234567890" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = GoogleServicesJsonParser.parse(validJson, existingLabel = "Cabang Solo").getOrThrow()
        assertTrue(parsed.packageNameMatches)
        assertTrue(parsed.warnings.isEmpty())
        assertEquals("tenant-cabang-solo", parsed.config.projectId)
        assertEquals("Cabang Solo", parsed.config.label)
        assertEquals("123456789012-web.apps.googleusercontent.com", parsed.config.webClientId)
        assertEquals("123456789012", parsed.config.gcmSenderId)

        // Mismatched package + missing web client ID produces helpful warnings without failing
        val warnJson = validJson
            .replace("com.bukukredit.bukukredit", "com.other.app")
            .replace("\"client_type\": 3", "\"client_type\": 1")
        val parsedWarn = GoogleServicesJsonParser.parse(warnJson).getOrThrow()
        assertFalse(parsedWarn.packageNameMatches)
        assertEquals(2, parsedWarn.warnings.size)

        // Empty or invalid JSON fails safely
        assertTrue(GoogleServicesJsonParser.parse("").isFailure)
        assertTrue(GoogleServicesJsonParser.parse("{}").isFailure)
    }

    // =========================================================================
    // 12. MAIN DATABASE MEMORY ANALYZER
    // =========================================================================

    @Test
    fun mainDatabaseMemoryAnalyzer_deduplicatesAndComputesCloudBytesCleanly() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val c1 = Customer(id = "c1", name = "Nasabah 1", facePhotoBase64 = "A".repeat(2000), ktpPhotoBase64 = "B".repeat(3000))
        val p1 = ProductItem(id = "p1", name = "TV", photoBase64 = "C".repeat(1500))
        val cr1 = CreditContract(id = "cr1", customerName = "Nasabah 1", agreementText = "Perjanjian".repeat(100))
        val data = LedgerWorkspaceData(
            profile = null,
            personalProfile = null,
            currentUserId = "uid_mem",
            activeWorkspaceId = "ws_mem",
            currentRole = WorkspaceRole.SUPER_USER,
            staffSession = StaffSessionPreferences(),
            activeStaffAccount = null,
            isMasterGoogleOwner = true,
            superUserLicenses = emptyList(),
            ownSuperUserLicense = null,
            pendingSuperUserRequests = emptyList(),
            ownLatestSuperUserRequest = null,
            superUserChats = emptyList(),
            superUserBillingConfig = null,
            pendingSuperUserRenewals = emptyList(),
            ownSuperUserRenewals = emptyList(),
            permissions = EffectivePermissions.forSuperUser(),
            allStaffAccounts = emptyList(),
            visibleStaffAccounts = emptyList(),
            registeredStaffCount = 0,
            ownerNamesByAccountId = emptyMap(),
            parentUserDisplayName = "",
            superUserFilterAccountId = null,
            syncState = SyncConnectionState.ONLINE_SYNCED,
            syncStatus = SyncStatusInfo(connectionState = SyncConnectionState.ONLINE_SYNCED, isNetworkOnline = true),
            members = emptyList(),
            joinedWorkspaces = emptyList(),
            pendingInvites = emptyList(),
            sentInvites = emptyList(),
            existingCreditKtpSet = emptySet(),
            existingHutangKtpSet = emptySet(),
            customers = listOf(c1),
            products = listOf(p1),
            credits = listOf(cr1),
            payments = emptyList(),
            allWorkspaceCustomersForSuperUser = listOf(c1), // duplicate of c1 -> must deduplicate!
            allWorkspaceProductsForSuperUser = listOf(p1),
            allWorkspaceCreditsForSuperUser = listOf(cr1),
            totalOutstandingReceivables = 0L,
            activeCreditsCount = 1,
            paidOffCreditsCount = 0,
            todayInflow = 0L,
            todayOutflow = 0L,
            monthInflow = 0L,
            monthOutflow = 0L,
            dueReminders = emptyList(),
            overdueCount = 0,
            dueTodayCount = 0,
            monthlyChart = emptyList()
        )

        val report = MainDatabaseMemoryAnalyzer.analyzeCloud(context, data)
        val customersEntry = report.collections.first { it.collectionName == "customers" }
        assertEquals(1, customersEntry.documentCount)
        assertEquals(900L + 2000L + 3000L, customersEntry.estimatedBytes)
        assertTrue((report.categoryBytes[DatabaseMemoryCategory.BUSINESS] ?: 0L) > 5_900L)
        assertTrue(report.storageUsagePercent in 0..100)
    }

    // =========================================================================
    // 13. REMOTE CONFIG SDUI BANNER PARSER
    // =========================================================================

    @Test
    fun remoteConfigSduiEngine_parsesValidDisabledAndMalformedBannersSafely() {
        val valid = RemoteConfigSduiEngine.parseSduiBannerJson(
            """{"enabled":true,"id":"maint_1","title":"Pemeliharaan","message":"Server normal","severity":"warning","dismissible":false}"""
        )
        assertTrue(valid.enabled)
        assertEquals("maint_1", valid.id)
        assertEquals("warning", valid.severity)
        assertFalse(valid.dismissible)

        val disabled = RemoteConfigSduiEngine.parseSduiBannerJson(
            """{"enabled":false,"title":"Hidden","message":"Ignored"}"""
        )
        assertFalse(disabled.enabled)

        val malformed = RemoteConfigSduiEngine.parseSduiBannerJson("not-json-at-all")
        assertFalse(malformed.enabled)
    }

    // =========================================================================
    // 14. GLOBAL CRASH RECOVERY MANAGER
    // =========================================================================

    @Test
    fun globalCrashRecoveryManager_tracksSettingsAndNonFatalDiagnostics() {
        val context: Context = ApplicationProvider.getApplicationContext()
        GlobalCrashRecoveryManager.setEnabled(context, false)
        assertFalse(GlobalCrashRecoveryManager.isEnabled(context))
        GlobalCrashRecoveryManager.setEnabled(context, true)
        assertTrue(GlobalCrashRecoveryManager.isEnabled(context))

        val beforeCount = GlobalCrashRecoveryManager.getStatus(context).nonFatalErrorCount
        GlobalCrashRecoveryManager.recordNonFatalError(
            context = context,
            source = "UnitTest",
            throwable = IllegalStateException("Simulasi non-fatal")
        )
        val after = GlobalCrashRecoveryManager.getStatus(context)
        assertEquals(beforeCount + 1, after.nonFatalErrorCount)
        assertTrue(after.lastNonFatalSummary.orEmpty().contains("Simulasi non-fatal"))
    }

    // =========================================================================
    // 15. THERMAL RECEIPT FORMATTER (KREDIT VS HUTANG, SANITIZATION, WRAPPING)
    // =========================================================================

    @Test
    fun thermalReceiptFormatter_formatsNotesWrappingAndModeDetectionCorrectly() {
        val finalDue = Calendar.getInstance().apply {
            set(2027, Calendar.DECEMBER, 31, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val kreditEntry = CashflowEntry(
            id = "tx_k",
            creditId = "cr_k",
            receiptNumber = "BK-001",
            notes = "Cicilan ke-3",
            finalDueDateMillis = finalDue,
            appMode = AppOperatingMode.KREDIT.name
        )
        assertFalse(ThermalReceiptFormatter.isHutangReceipt(kreditEntry, null))
        val noteReplaced = ThermalReceiptFormatter.resolveReceiptNoteDisplay(kreditEntry, null)
        assertTrue(noteReplaced.startsWith("Harus Lunas"))
        assertFalse(noteReplaced.contains("Cicilan ke-3"))

        val customNoteEntry = kreditEntry.copy(notes = "Titip via transfer")
        val noteCombined = ThermalReceiptFormatter.resolveReceiptNoteDisplay(customNoteEntry, null)
        assertTrue(noteCombined.contains("Harus Lunas"))
        assertTrue(noteCombined.contains("Titip via transfer"))

        val hutangEntry = kreditEntry.copy(receiptNumber = "HP-001", appMode = AppOperatingMode.HUTANG_PIUTANG.name)
        assertTrue(ThermalReceiptFormatter.isHutangReceipt(hutangEntry, null))

        assertEquals("Toko - \"Maju\"", ThermalReceiptFormatter.sanitizeAscii("Toko • “Maju”"))
        val wrapped = ThermalReceiptFormatter.wrapLines("Pembayaran cicilan kulkas dua pintu lunas bulan ini", 16)
        assertTrue(wrapped.size >= 3)
        assertTrue(wrapped.all { it.length <= 16 })

        val twoCol = ThermalReceiptFormatter.formatTwoColumn("Total", "Rp 200.000", 32)
        assertEquals(1, twoCol.size)
        assertEquals(32, twoCol.first().length)
    }

    // =========================================================================
    // 16. FIRESTORE ERROR HANDLER DIAGNOSTICS
    // =========================================================================

    @Test
    fun handleFirestoreError_producesStructuredJsonAndHandlesOfflineFallbackGracefully() {
        val unavailable = FirebaseFirestoreException(
            "Unable to resolve host firestore.googleapis.com",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
        val json = handleFirestoreError(unavailable, OperationType.LIST, "workspaces/ws_1/credits")
        assertTrue(json.contains("\"operationType\":\"list\""))
        assertTrue(json.contains("workspaces\\/ws_1\\/credits") || json.contains("workspaces/ws_1/credits"))
        assertTrue(json.contains("Unable to resolve host"))
    }

    // =========================================================================
    // 17. REAL-TIME CHAT NOTIFICATIONS & ZERO DEVICE ACCESSIBILITY COMPLIANCE
    // =========================================================================

    @Test
    fun realtimeChatNotifications_neverRegisterAccessibilityServiceAndAlertLiveIncomingMessages() {
        val context: Context = ApplicationProvider.getApplicationContext()

        // 1. Strict verification: app declares ZERO Accessibility Services & ZERO BIND_ACCESSIBILITY_SERVICE permission
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_SERVICES or android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val requestedPerms = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertFalse(requestedPerms.contains("android.permission.BIND_ACCESSIBILITY_SERVICE"))
        assertFalse(requestedPerms.contains("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"))
        val declaredServices = pkgInfo.services?.toList().orEmpty()
        assertTrue(
            declaredServices.none {
                it.permission == "android.permission.BIND_ACCESSIBILITY_SERVICE" ||
                    it.name.contains("Accessibility", ignoreCase = true)
            }
        )

        // 2. Real-time chat notification engine: historical seed does not spam, live new message triggers alert immediately
        val uid = "uid_rt_chat_${System.currentTimeMillis()}"
        val selfEmail = "branch_rt@gmail.com"
        val now = System.currentTimeMillis()
        val oldMsg = SuperUserChatMessage(
            id = "old_chat_1",
            senderEmail = StaffAuthConstants.SUPER_USER_ID,
            senderName = "Admin Utama",
            targetEmail = selfEmail,
            messageText = "Pesan lama minggu lalu",
            sentAtMillis = now - 24L * 60L * 60L * 1000L
        )
        SuperUserBackgroundNotificationEngine.isAppInForeground = true
        SuperUserBackgroundNotificationEngine.isSuperUserChatSheetOpen = false

        val receivedAlerts = mutableListOf<String>()
        val collectJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            SuperUserBackgroundNotificationEngine.inAppAlerts.collect { alert ->
                receivedAlerts.add(alert.id)
            }
        }
        try {
            // Initial historical seed -> must NOT alert old message
            SuperUserBackgroundNotificationEngine.handleIncomingChats(
                context = context,
                uid = uid,
                cleanSelfEmail = selfEmail,
                messages = listOf(oldMsg),
                isInitialSnapshot = true
            )
            assertTrue(receivedAlerts.isEmpty())

            // Second listener initial snapshot with another old message -> still must NOT spam
            val oldDirect = oldMsg.copy(id = "old_chat_2", sentAtMillis = now - 2L * 60L * 60L * 1000L)
            SuperUserBackgroundNotificationEngine.handleIncomingChats(
                context = context,
                uid = uid,
                cleanSelfEmail = selfEmail,
                messages = listOf(oldMsg, oldDirect),
                isInitialSnapshot = true
            )
            assertTrue(receivedAlerts.isEmpty())

            // Real-time new message arrives -> MUST immediately emit live in-app alert!
            val liveMsg = SuperUserChatMessage(
                id = "live_chat_now",
                senderEmail = StaffAuthConstants.SUPER_USER_ID,
                senderName = "Admin Utama",
                targetEmail = selfEmail,
                messageText = "Halo, chat real-time aktif!",
                sentAtMillis = now
            )
            SuperUserBackgroundNotificationEngine.handleIncomingChats(
                context = context,
                uid = uid,
                cleanSelfEmail = selfEmail,
                messages = listOf(oldMsg, oldDirect, liveMsg),
                isInitialSnapshot = false
            )
            assertTrue(receivedAlerts.contains("chat_live_chat_now"))
        } finally {
            collectJob.cancel()
            SuperUserBackgroundNotificationEngine.isAppInForeground = false
        }
    }
}
