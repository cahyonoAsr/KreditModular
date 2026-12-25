package com.bukukredit.bukukredit

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.bukukredit.bukukredit.data.firebase.SyncConnectionState
import com.bukukredit.bukukredit.data.firebase.SyncStatusInfo
import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.ArchivedModuleRecord
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.BuiltInModuleLifecycleState
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.Customer
import com.bukukredit.bukukredit.data.model.EffectivePermissions
import com.bukukredit.bukukredit.data.model.EntryType
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.ModuleSourceType
import com.bukukredit.bukukredit.data.model.ModuleTargetScope
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.ProductItem
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.AppCustomizationStore
import com.bukukredit.bukukredit.data.preferences.CreditMarginBasis
import com.bukukredit.bukukredit.data.preferences.StaffSessionPreferences
import com.bukukredit.bukukredit.service.ModuleDependencyAnalyzer
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.service.ModuleRuntimePatchEngine
import com.bukukredit.bukukredit.service.SafeFormulaEvaluator
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.screens.ArchivedModulesSectionCard
import com.bukukredit.bukukredit.ui.screens.BuiltInModuleVisibilityCard
import com.bukukredit.bukukredit.ui.screens.DynamicFeatureBundleSheet
import com.bukukredit.bukukredit.ui.screens.HotfixAnnouncementBannersCard
import com.bukukredit.bukukredit.ui.screens.calculateCreditQuote
import com.bukukredit.bukukredit.ui.screens.evaluateFeatureUninstalledForTarget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModularLifecycleAndJsonHotfixTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun baseWorkspaceData(
        role: WorkspaceRole = WorkspaceRole.SUPER_USER,
        actorEmail: String = "saputragadel@gmail.com",
        installedModules: List<InstalledWorkspaceModule> = emptyList(),
        catalogModules: List<AppCatalogModule> = emptyList(),
        archivedModules: List<ArchivedModuleRecord> = emptyList(),
        featureChecklistStates: Map<String, Boolean> = emptyMap()
    ): LedgerWorkspaceData {
        val sampleCredit = CreditContract(
            id = "c1",
            customerId = "cust1",
            customerName = "Budi Santoso",
            productName = "Kulkas",
            totalPrice = 3_000_000L,
            downPayment = 500_000L,
            remainingBalance = 2_000_000L,
            totalInstallments = 10L,
            paidInstallments = 2L,
            installmentAmount = 250_000L,
            status = "ACTIVE"
        )
        val paidCredit = CreditContract(
            id = "c2",
            customerId = "cust2",
            customerName = "Siti Aminah",
            productName = "TV LED",
            totalPrice = 2_000_000L,
            remainingBalance = 0L,
            totalInstallments = 4L,
            paidInstallments = 4L,
            installmentAmount = 500_000L,
            status = "PAID_OFF"
        )
        return LedgerWorkspaceData(
            profile = null,
            personalProfile = null,
            currentUserId = "uid_test",
            activeWorkspaceId = "ws_test",
            currentRole = role,
            staffSession = StaffSessionPreferences(),
            activeStaffAccount = null,
            isMasterGoogleOwner = actorEmail.equals("saputragadel@gmail.com", ignoreCase = true),
            superUserLicenses = emptyList(),
            ownSuperUserLicense = null,
            pendingSuperUserRequests = emptyList(),
            ownLatestSuperUserRequest = null,
            superUserChats = emptyList(),
            superUserBillingConfig = null,
            pendingSuperUserRenewals = emptyList(),
            ownSuperUserRenewals = emptyList(),
            permissions = EffectivePermissions(),
            allStaffAccounts = emptyList(),
            visibleStaffAccounts = emptyList(),
            registeredStaffCount = 0,
            ownerNamesByAccountId = emptyMap(),
            parentUserDisplayName = "",
            superUserFilterAccountId = null,
            syncState = SyncConnectionState.ONLINE_SYNCED,
            syncStatus = SyncStatusInfo(connectionState = SyncConnectionState.ONLINE_SYNCED),
            members = emptyList(),
            joinedWorkspaces = emptyList(),
            pendingInvites = emptyList(),
            sentInvites = emptyList(),
            existingCreditKtpSet = emptySet(),
            existingHutangKtpSet = emptySet(),
            customers = listOf(Customer(id = "cust1", name = "Budi Santoso"), Customer(id = "cust2", name = "Siti Aminah")),
            products = listOf(ProductItem(id = "p1", name = "Kulkas", stock = 5L), ProductItem(id = "p2", name = "TV LED", stock = 2L)),
            credits = listOf(sampleCredit, paidCredit),
            payments = listOf(
                CashflowEntry(id = "cf1", entryType = EntryType.INSTALLMENT.name, direction = "IN", amount = 750_000L),
                CashflowEntry(id = "cf2", entryType = EntryType.EXPENSE.name, direction = "OUT", amount = 150_000L)
            ),
            pendingRemittancesCount = 3,
            totalOutstandingReceivables = 2_000_000L,
            activeCreditsCount = 1,
            paidOffCreditsCount = 1,
            todayInflow = 750_000L,
            todayOutflow = 150_000L,
            monthInflow = 2_500_000L,
            monthOutflow = 500_000L,
            dueReminders = emptyList(),
            overdueCount = 2,
            dueTodayCount = 1,
            monthlyChart = emptyList(),
            installedModules = installedModules,
            catalogModules = catalogModules,
            archivedModules = archivedModules,
            featureChecklistStates = featureChecklistStates,
            actorGoogleEmail = actorEmail
        )
    }

    // =========================================================================
    // 1. PERMANENT UNINSTALL & REINSTALL FOR ALL 30 BUILT-IN MODULES
    // =========================================================================

    @Test
    fun all30BuiltInModules_supportPermanentUninstallHiddenAndReinstallStates() {
        val roleTarget = ModuleTargetSpec(
            scope = ModuleTargetScope.BY_ROLE,
            roles = listOf(WorkspaceRole.COLEKTOR.name)
        )
        val accountTarget = ModuleTargetSpec(
            scope = ModuleTargetScope.BY_ACCOUNT,
            accountKeys = listOf("kasir@toko.id")
        )

        BuiltInFeatureModule.entries.forEach { feature ->
            val uninstallJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                feature = feature,
                enabled = true, // codec MUST force false when uninstalled = true
                target = roleTarget,
                uninstalled = true
            )
            val parsed = ModulePackageCodec.parsePackageJson(uninstallJson).getOrThrow()
            val payload = parsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
            assertTrue("Expected uninstalled=true for $feature", payload.uninstalled)
            assertFalse("Expected defaultEnabled=false when uninstalled for $feature", payload.defaultEnabled)

            val ruleKey = ModulePackageCodec.buildFeatureRuleModuleKey(feature, roleTarget)
            val catUninstall = AppCatalogModule(
                id = ruleKey,
                moduleKey = ruleKey,
                name = feature.title,
                category = AppModuleCategory.FEATURE_TOGGLE.name,
                packageJson = uninstallJson,
                active = true,
                targetScope = roleTarget.scope.name,
                targetRoles = roleTarget.roles
            )

            // Collector sees UNINSTALLED and feature disabled
            val collectorData = baseWorkspaceData(
                role = WorkspaceRole.COLEKTOR,
                actorEmail = "col@toko.id",
                catalogModules = listOf(catUninstall)
            )
            assertTrue("Collector should see $feature uninstalled", collectorData.isFeatureUninstalled(feature))
            assertFalse("Collector should see $feature disabled", collectorData.isFeatureEnabled(feature))
            assertEquals(
                BuiltInModuleLifecycleState.UNINSTALLED,
                collectorData.builtInModuleLifecycleState(feature)
            )
            assertTrue(
                evaluateFeatureUninstalledForTarget(
                    data = collectorData,
                    feature = feature,
                    target = roleTarget,
                    registeredAccounts = emptyList()
                )
            )

            // Super User is unaffected by COLEKTOR-only uninstall
            val superData = baseWorkspaceData(
                role = WorkspaceRole.SUPER_USER,
                actorEmail = "saputragadel@gmail.com",
                catalogModules = listOf(catUninstall)
            )
            assertFalse("Super User should NOT see $feature uninstalled", superData.isFeatureUninstalled(feature))

            // Account-specific reinstall overrides role-level uninstall
            val reinstallJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                feature = feature,
                enabled = true,
                target = accountTarget,
                uninstalled = false
            )
            val acctRuleKey = ModulePackageCodec.buildFeatureRuleModuleKey(feature, accountTarget)
            val catReinstall = AppCatalogModule(
                id = acctRuleKey,
                moduleKey = acctRuleKey,
                name = feature.title,
                category = AppModuleCategory.FEATURE_TOGGLE.name,
                packageJson = reinstallJson,
                active = true,
                targetScope = accountTarget.scope.name,
                targetAccountKeys = accountTarget.accountKeys
            )
            val specificCollector = baseWorkspaceData(
                role = WorkspaceRole.COLEKTOR,
                actorEmail = "kasir@toko.id",
                catalogModules = listOf(catUninstall, catReinstall)
            )
            assertFalse(specificCollector.isFeatureUninstalled(feature))
            assertTrue(specificCollector.isFeatureEnabled(feature))
            assertEquals(
                BuiltInModuleLifecycleState.INSTALLED,
                specificCollector.builtInModuleLifecycleState(feature)
            )
        }
    }

    // =========================================================================
    // 2. JSON BEHAVIOR_HOTFIX: TEXT OVERRIDE, VALIDATION, ROUNDING, FORCED STATE
    // =========================================================================

    @Test
    fun behaviorHotfixJson_appliesPatchesResolvesConflictsAndRollsBackWhenRemoved() {
        val lowPriorityJson = """
            {
              "schemaVersion": 1,
              "moduleKey": "hotfix_low",
              "name": "Hotfix Umum",
              "description": "Patch umum",
              "category": "BEHAVIOR_HOTFIX",
              "version": "1.0.0",
              "authorName": "Master",
              "payload": {
                "priority": 10,
                "uiTextOverrides": {
                  "dashboard_receivables_title": "Total Tagihan Umum",
                  "helper_note": "Catatan Umum"
                },
                "featureForcedStates": {
                  "CREDIT_CALCULATOR": false
                },
                "validationRules": {
                  "minDownPaymentPercent": 5,
                  "maxTenor": 24,
                  "maxCreditAmount": 50000000,
                  "requireCustomerPhone": false
                },
                "calculatorOverrides": {
                  "roundingUnit": 500
                },
                "announcementBanner": {
                  "title": "Info Umum",
                  "message": "Pesan info standar",
                  "severity": "INFO",
                  "dismissible": true
                }
              }
            }
        """.trimIndent()

        val highPriorityJson = """
            {
              "schemaVersion": 1,
              "moduleKey": "hotfix_high",
              "name": "Hotfix Khusus User",
              "description": "Patch prioritas tinggi",
              "category": "BEHAVIOR_HOTFIX",
              "version": "1.0.2",
              "authorName": "Master",
              "payload": {
                "priority": 80,
                "minAppVersionCode": 1,
                "maxAppVersionCode": 999999,
                "uiTextOverrides": {
                  "dashboard_receivables_title": "Piutang Prioritas Tinggi"
                },
                "validationRules": {
                  "minDownPaymentPercent": 20,
                  "maxTenor": 12,
                  "requireCustomerPhone": true,
                  "requireCustomerKtp": true
                },
                "calculatorOverrides": {
                  "roundingUnit": 5000
                },
                "announcementBanner": {
                  "title": "Peringatan Kritis",
                  "message": "Wajib cek nomor HP dan DP minimal 20%.",
                  "severity": "CRITICAL",
                  "dismissible": false
                }
              }
            }
        """.trimIndent()

        val parsedLow = ModulePackageCodec.parsePackageJson(lowPriorityJson).getOrThrow()
        val parsedHigh = ModulePackageCodec.parsePackageJson(highPriorityJson).getOrThrow()
        assertEquals(AppModuleCategory.BEHAVIOR_HOTFIX, parsedLow.category)
        assertEquals(AppModuleCategory.BEHAVIOR_HOTFIX, parsedHigh.category)

        val modLow = InstalledWorkspaceModule(
            id = parsedLow.moduleKey,
            moduleKey = parsedLow.moduleKey,
            name = parsedLow.name,
            category = AppModuleCategory.BEHAVIOR_HOTFIX.name,
            version = parsedLow.version,
            packageJson = parsedLow.normalizedJson,
            enabled = true,
            sourceType = ModuleSourceType.LOCAL_UPLOAD.name,
            targetScope = ModuleTargetScope.ALL.name
        )
        val modHigh = InstalledWorkspaceModule(
            id = parsedHigh.moduleKey,
            moduleKey = parsedHigh.moduleKey,
            name = parsedHigh.name,
            category = AppModuleCategory.BEHAVIOR_HOTFIX.name,
            version = parsedHigh.version,
            packageJson = parsedHigh.normalizedJson,
            enabled = true,
            sourceType = ModuleSourceType.LOCAL_UPLOAD.name,
            targetScope = ModuleTargetScope.BY_ROLE.name,
            targetRoles = listOf(WorkspaceRole.USER.name)
        )

        val userData = baseWorkspaceData(
            role = WorkspaceRole.USER,
            actorEmail = "staf@toko.id",
            installedModules = listOf(modLow, modHigh)
        )
        val hotfix = userData.effectiveHotfix(appVersionCode = 100)

        // Specificity + priority winner for overlapping keys; low-priority non-overlapping key preserved
        assertEquals("Piutang Prioritas Tinggi", userData.resolvePatchedText("dashboard_receivables_title", "Default"))
        assertEquals("Catatan Umum", userData.resolvePatchedText("helper_note", "Default"))
        assertEquals("Default", userData.resolvePatchedText("unknown_key", "Default"))

        // Forced feature state disables calculator without APK update
        assertFalse(userData.isFeatureEnabled(BuiltInFeatureModule.CREDIT_CALCULATOR))

        // Validation hotfix enforces DP >= 20%, tenor <= 12, phone & KTP required
        assertTrue(hotfix.validateCreditDraft(1_000_000L, 100_000L, 6, "08123456789", "3201010101010001").isNotEmpty())
        assertTrue(hotfix.validateCreditDraft(1_000_000L, 300_000L, 18, "08123456789", "3201010101010001").isNotEmpty())
        assertTrue(hotfix.validateCreditDraft(1_000_000L, 300_000L, 6, "", "3201010101010001").isNotEmpty())
        assertTrue(hotfix.validateCreditDraft(1_000_000L, 300_000L, 6, "08123456789", "123").isNotEmpty())
        assertTrue(hotfix.validateCreditDraft(1_000_000L, 250_000L, 10, "08123456789", "3201010101010001").isEmpty())

        // Calculator rounding unit hotfix (Rp5.000) applies to quote
        assertEquals(5000L, hotfix.calculatorRoundingUnit)
        assertEquals(105_000L, hotfix.applyCalculatorRounding(101_200.0, defaultRoundToThousand = true))
        val quote = calculateCreditQuote(
            cashPrice = 1_000_000L,
            downPayment = 0L,
            ratePercentPerPeriod = 2.0,
            tenor = 7L,
            frequency = InstallmentFrequency.MONTHLY,
            basis = CreditMarginBasis.FROM_CASH_PRICE,
            roundToThousand = true,
            customRoundingUnit = hotfix.calculatorRoundingUnit
        )
        assertEquals(0L, quote.perInstallment % 5000L)

        // Critical banner sorted before Info banner
        assertEquals(2, hotfix.announcementBanners.size)
        assertEquals(ModulePackageCodec.HotfixBannerSeverity.CRITICAL, hotfix.announcementBanners.first().severity)

        // Version gating: if appVersionCode is outside min..max, high-priority hotfix is skipped
        val gatedHotfix = userData.effectiveHotfix(appVersionCode = 1_000_001)
        assertEquals("Total Tagihan Umum", gatedHotfix.resolveText("dashboard_receivables_title", "Default"))
        assertEquals(500L, gatedHotfix.calculatorRoundingUnit)

        // Permanent uninstall / removal rolls back immediately to clean defaults
        val rolledBack = baseWorkspaceData(role = WorkspaceRole.USER, actorEmail = "staf@toko.id")
        assertEquals("Default", rolledBack.resolvePatchedText("dashboard_receivables_title", "Default"))
        assertTrue(rolledBack.isFeatureEnabled(BuiltInFeatureModule.CREDIT_CALCULATOR))
        assertNull(rolledBack.effectiveHotfix().calculatorRoundingUnit)
    }

    // =========================================================================
    // 3. SAFE FORMULA EVALUATOR & SECURITY / PLAY-POLICY REJECTION TESTS
    // =========================================================================

    @Test
    fun safeFormulaEvaluator_computesArithmeticAndRejectsUnsafeInputs() {
        val ok1 = SafeFormulaEvaluator.evaluate(
            expression = "(pokok - dp) * (1 + bunga / 100) / tenor",
            variables = mapOf("pokok" to 2_000_000.0, "dp" to 500_000.0, "bunga" to 20.0, "tenor" to 6.0)
        )
        assertTrue(ok1.isSuccess)
        assertEquals(300_000.0, ok1.getOrThrow(), 0.001)

        val okUnary = SafeFormulaEvaluator.evaluate(
            expression = "-10 + 3 * (4 + 2)",
            variables = emptyMap()
        )
        assertEquals(8.0, okUnary.getOrThrow(), 0.001)

        // Division by zero rejected cleanly
        assertTrue(SafeFormulaEvaluator.evaluate("100 / (5 - 5)", emptyMap()).isFailure)
        // Undeclared variable rejected
        assertTrue(SafeFormulaEvaluator.evaluate("pokok + unknown_var", mapOf("pokok" to 10.0)).isFailure)
        // Code-injection / DCL / reflection tokens rejected
        assertTrue(SafeFormulaEvaluator.evaluate("Runtime.getRuntime()", emptyMap()).isFailure)
        assertTrue(SafeFormulaEvaluator.evaluate("eval(1+1)", emptyMap()).isFailure)
        assertTrue(SafeFormulaEvaluator.evaluate("DexClassLoader", emptyMap()).isFailure)

        // Codec also rejects <script> and DCL payload strings in JSON packages
        val maliciousHotfix = """
            {
              "schemaVersion": 1,
              "moduleKey": "evil_mod",
              "name": "Evil",
              "category": "BEHAVIOR_HOTFIX",
              "version": "1.0.0",
              "payload": {
                "uiTextOverrides": {
                  "title": "<script>alert(1)</script>"
                }
              }
            }
        """.trimIndent()
        val parsedSanitized = ModulePackageCodec.parsePackageJson(maliciousHotfix)
        if (parsedSanitized.isSuccess) {
            val payload = parsedSanitized.getOrThrow().payload as ModulePackageCodec.ModulePayload.BehaviorHotfix
            assertFalse(payload.uiTextOverrides["title"].orEmpty().contains("<script>", ignoreCase = true))
        }
    }

    // =========================================================================
    // 4. FEATURE_BUNDLE LIVE METRICS, ARCHIVE PERSISTENCE & DEPENDENCY IMPACT
    // =========================================================================

    @Test
    fun featureBundleMetrics_andMmkvArchivePersistence_workEndToEnd() = runBlocking {
        val data = baseWorkspaceData()
        assertTrue(ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.TOTAL_RECEIVABLES, data).contains("2.000.000"))
        assertEquals("1 kontrak", ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.ACTIVE_CREDITS, data))
        assertEquals("2 terlambat", ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.OVERDUE_COUNT, data))
        assertTrue(ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.TODAY_INFLOW, data).contains("750.000"))
        assertTrue(ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.TODAY_OUTFLOW, data).contains("150.000"))
        assertTrue(ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.MONTH_NET, data).contains("2.000.000"))
        assertEquals("2 orang", ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.CUSTOMERS_COUNT, data))
        assertEquals("1 lunas", ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.PAID_OFF_COUNT, data))
        assertEquals("3 menunggu", ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.PENDING_REMITTANCES, data))
        assertEquals("0 tercatat", ModuleRuntimePatchEngine.resolveLiveMetricValue(ModulePackageCodec.FeatureMetricKey.BAD_DEBT_COUNT, data))

        // MMKV archive & checklist persistence
        val context = RuntimeEnvironment.getApplication()
        val store = AppCustomizationStore(context)
        store.clearArchivedModules()

        val bundleSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.FEATURE_BUNDLE)
        val parsedBundle = ModulePackageCodec.parsePackageJson(bundleSample).getOrThrow()
        val archiveRecord = ArchivedModuleRecord(
            moduleKey = parsedBundle.moduleKey,
            name = parsedBundle.name,
            description = parsedBundle.description,
            category = AppModuleCategory.FEATURE_BUNDLE.name,
            version = parsedBundle.version,
            packageJson = parsedBundle.normalizedJson,
            targetSpec = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, listOf(WorkspaceRole.USER.name)),
            archivedAtMillis = 123456789L
        )

        store.archiveUninstalledModule(archiveRecord)
        val afterArchive = store.archivedModulesFlow.first()
        assertEquals(1, afterArchive.size)
        assertEquals(parsedBundle.moduleKey, afterArchive.first().moduleKey)
        assertEquals(AppModuleCategory.FEATURE_BUNDLE, afterArchive.first().categoryEnum())
        assertEquals(ModuleTargetScope.BY_ROLE, afterArchive.first().targetSpec.scope)

        // Checklist persistence toggle
        val checkKey = "${parsedBundle.moduleKey}:chk_1:0"
        val firstState = store.toggleFeatureChecklistItem(checkKey)
        assertTrue(firstState)
        assertEquals(true, store.featureChecklistFlow.first()[checkKey])
        val secondState = store.toggleFeatureChecklistItem(checkKey)
        assertFalse(secondState)

        // Remove from archive after reinstall
        store.removeArchivedModule(parsedBundle.moduleKey)
        assertTrue(store.archivedModulesFlow.first().isEmpty())

        // Dependency impact analysis recognizes BEHAVIOR_HOTFIX and FEATURE_BUNDLE
        val hotfixSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.BEHAVIOR_HOTFIX)
        val hotfixMod = InstalledWorkspaceModule(
            id = "hf_test",
            moduleKey = "hf_test",
            name = "Patch Test",
            category = AppModuleCategory.BEHAVIOR_HOTFIX.name,
            packageJson = hotfixSample,
            enabled = true
        )
        val impact = ModuleDependencyAnalyzer.analyzeInstalledModuleImpact(hotfixMod, isDelete = true, data = data)
        assertTrue("Disabling/uninstalling BEHAVIOR_HOTFIX should report affected dependencies", impact.shouldWarn)
    }

    // =========================================================================
    // 5. ROBOLECTRIC COMPOSE UI TESTS (PERMANENT UNINSTALL, ARCHIVE, HOTFIX, BUNDLE)
    // =========================================================================

    @Test
    fun builtInModuleVisibilityCard_displaysPermanentUninstallAndReinstallControls() {
        val target = ModuleTargetSpec(ModuleTargetScope.ALL)
        var uninstalledClicked = false
        var reinstalledClicked = false

        val uninstallJson = ModulePackageCodec.buildFeatureTogglePackageJson(
            feature = BuiltInFeatureModule.CREDIT_CALCULATOR,
            enabled = false,
            target = target,
            uninstalled = true
        )
        val uninstalledCatalog = AppCatalogModule(
            id = BuiltInFeatureModule.CREDIT_CALCULATOR.docId,
            moduleKey = BuiltInFeatureModule.CREDIT_CALCULATOR.docId,
            name = BuiltInFeatureModule.CREDIT_CALCULATOR.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = uninstallJson,
            active = true,
            targetScope = ModuleTargetScope.ALL.name
        )

        var isUninstalledState by mutableStateOf(false)

        composeTestRule.setContent {
            MaterialTheme {
                val data = if (isUninstalledState) {
                    baseWorkspaceData(catalogModules = listOf(uninstalledCatalog))
                } else {
                    baseWorkspaceData()
                }
                BuiltInModuleVisibilityCard(
                    feature = BuiltInFeatureModule.CREDIT_CALCULATOR,
                    data = data,
                    selectedTarget = target,
                    registeredAccounts = emptyList(),
                    hasExplicitRule = isUninstalledState,
                    isMutating = false,
                    switchTestTag = "test_calc_switch",
                    roleChipTagPrefix = "test_role",
                    onToggleForSelectedTarget = {},
                    onToggleForRole = { _, _ -> },
                    onExport = {},
                    onDeleteExplicitRule = null,
                    onPermanentUninstall = {
                        uninstalledClicked = true
                        isUninstalledState = true
                    },
                    onReinstall = {
                        reinstalledClicked = true
                        isUninstalledState = false
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag("permanent_uninstall_builtin_credit_calculator")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(uninstalledClicked)

        // After permanent uninstall, card shows "Dicopot Permanen" badge and "Pasang Ulang" button
        composeTestRule.onNodeWithText("Dicopot Permanen").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("reinstall_builtin_credit_calculator")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(reinstalledClicked)
    }

    @Test
    fun archivedModulesSectionCard_triggersReinstallEditAndDeleteForever() {
        var reinstalledKey: String? = null
        var editedKey: String? = null
        var deletedKey: String? = null
        val rec = ArchivedModuleRecord(
            moduleKey = "promo_lebaran",
            name = "Modul Promo Lebaran",
            description = "Kalkulator promo",
            category = AppModuleCategory.CALCULATOR_PRESET.name,
            version = "1.2.0",
            packageJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET),
            targetSpec = ModuleTargetSpec(ModuleTargetScope.ALL)
        )

        composeTestRule.setContent {
            MaterialTheme {
                ArchivedModulesSectionCard(
                    archivedModules = listOf(rec),
                    isMutating = false,
                    onReinstall = { reinstalledKey = it.moduleKey },
                    onEditAndReinstall = { editedKey = it.moduleKey },
                    onExport = {},
                    onDeleteForever = { deletedKey = it.moduleKey }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("archived_module_card_promo_lebaran").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reinstall_archived_promo_lebaran").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_reinstall_archived_promo_lebaran").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("purge_archived_promo_lebaran").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals("promo_lebaran", reinstalledKey)
        assertEquals("promo_lebaran", editedKey)
        assertEquals("promo_lebaran", deletedKey)
    }

    @Test
    fun hotfixBannerAndDynamicFeatureBundleSheet_renderInteractiveChecklistAndFormulaCalculator() {
        val bundleJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.FEATURE_BUNDLE)
        val parsed = ModulePackageCodec.parsePackageJson(bundleJson).getOrThrow()
        val bundle = parsed.payload as ModulePackageCodec.ModulePayload.FeatureBundle
        val mod = InstalledWorkspaceModule(
            id = parsed.moduleKey,
            moduleKey = parsed.moduleKey,
            name = parsed.name,
            category = AppModuleCategory.FEATURE_BUNDLE.name,
            version = parsed.version,
            packageJson = parsed.normalizedJson,
            enabled = true
        )

        var toggledCheckKey: String? = null
        var clickedAction: ModulePackageCodec.FeatureBundleActionTarget? = null
        var dismissedBannerKey: String? = null
        var openSheet by mutableStateOf(false)

        composeTestRule.setContent {
            MaterialTheme {
                var dismissed by remember { mutableStateOf(emptySet<String>()) }
                HotfixAnnouncementBannersCard(
                    banners = listOf(
                        com.bukukredit.bukukredit.service.ResolvedHotfixBanner(
                            moduleKey = "patch_1",
                            title = "Patch Validasi Aktif",
                            message = "Pembulatan Rp500 aktif.",
                            severity = ModulePackageCodec.HotfixBannerSeverity.INFO,
                            dismissible = true
                        )
                    ),
                    dismissedKeys = dismissed,
                    onDismissBanner = {
                        dismissedBannerKey = it
                        dismissed = dismissed + it
                    }
                )
                if (openSheet) {
                    DynamicFeatureBundleSheet(
                        module = mod,
                        bundle = bundle,
                        data = baseWorkspaceData(),
                        onToggleChecklistItem = { toggledCheckKey = it },
                        onQuickAction = { clickedAction = it },
                        onDismiss = { openSheet = false }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Verify hotfix banner renders and dismisses
        composeTestRule.onNodeWithTag("hotfix_banner_patch_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dismiss_hotfix_banner_patch_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals("patch_1", dismissedBannerKey)

        // Open dynamic feature bundle sheet and verify all blocks
        openSheet = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dynamic_feature_bundle_sheet_${mod.moduleKey}").assertIsDisplayed()

        // Toggle interactive checklist item
        val firstChecklist = bundle.blocks.filterIsInstance<ModulePackageCodec.FeatureBundleBlock.Checklist>().first()
        composeTestRule.onNodeWithTag("bundle_check_item_${firstChecklist.id}_0").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals("${mod.moduleKey}:${firstChecklist.id}:0", toggledCheckKey)

        // Update formula calculator input and verify live recalculated output
        val firstFormula = bundle.blocks.filterIsInstance<ModulePackageCodec.FeatureBundleBlock.FormulaCalculator>().first()
        val firstInput = firstFormula.inputs.first()
        composeTestRule.onNodeWithTag("bundle_formula_input_${firstFormula.id}_${firstInput.key}").performScrollTo().performTextClearance()
        composeTestRule.onNodeWithTag("bundle_formula_input_${firstFormula.id}_${firstInput.key}").performTextInput("100000")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bundle_formula_result_${firstFormula.id}").performScrollTo().assertIsDisplayed()

        // Trigger QuickAction button
        val firstAction = bundle.blocks.filterIsInstance<ModulePackageCodec.FeatureBundleBlock.QuickAction>().first()
        composeTestRule.onNodeWithTag("bundle_action_${firstAction.id}").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(firstAction.actionTarget, clickedAction)
    }
}
