package com.bukukredit.bukukredit

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bukukredit.bukukredit.data.firebase.SyncConnectionState
import com.bukukredit.bukukredit.data.firebase.SyncStatusInfo
import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureGroup
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.ContractType
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.Customer
import com.bukukredit.bukukredit.data.model.DailyRemittance
import com.bukukredit.bukukredit.data.model.EffectivePermissions
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.ModuleSourceType
import com.bukukredit.bukukredit.data.model.ModuleTargetScope
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.NetworkModePolicy
import com.bukukredit.bukukredit.data.model.ProductItem
import com.bukukredit.bukukredit.data.model.RegionItem
import com.bukukredit.bukukredit.data.model.SharedBadDebtCustomer
import com.bukukredit.bukukredit.data.model.StaffAccount
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.SuperUserRegistrationRequest
import com.bukukredit.bukukredit.data.model.SuperUserRequestStatus
import com.bukukredit.bukukredit.data.model.WorkspaceMember
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.CreditMarginBasis
import com.bukukredit.bukukredit.data.preferences.StaffSessionPreferences
import com.bukukredit.bukukredit.service.ModuleDependencyAnalyzer
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.buildActorIdentifiers
import com.bukukredit.bukukredit.ui.resolveFeatureRuleWinner
import com.bukukredit.bukukredit.ui.screens.BuiltInModuleFilterBar
import com.bukukredit.bukukredit.ui.screens.BuiltInModuleVisibilityCard
import com.bukukredit.bukukredit.ui.screens.ModuleDependencyWarningDialog
import com.bukukredit.bukukredit.ui.screens.evaluateFeaturePreviewForTarget
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AllModulesComprehensiveTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    // =========================================================================
    // 1. ALL 30 BUILT-IN FEATURE MODULES: KEYS, DEFAULTS, TARGETING & RESOLUTION
    // =========================================================================

    @Test
    fun all30BuiltInModules_haveUniqueDocIdsDefaultsAndKeyLookup() {
        val expectedFeatures = setOf(
            BuiltInFeatureModule.CREDIT_MODE,
            BuiltInFeatureModule.HUTANG_PIUTANG,
            BuiltInFeatureModule.GENERAL_CASHFLOW,
            BuiltInFeatureModule.DAILY_REMITTANCE,
            BuiltInFeatureModule.DASHBOARD_PAYMENT_WIDGET,
            BuiltInFeatureModule.CREDIT_CALCULATOR,
            BuiltInFeatureModule.BOTTOM_NAVIGATION,
            BuiltInFeatureModule.TOP_NAVIGATION,
            BuiltInFeatureModule.REPORTS_TAB,
            BuiltInFeatureModule.CATALOG_TAB,
            BuiltInFeatureModule.DASHBOARD_FILTERS,
            BuiltInFeatureModule.APPEARANCE_THEME,
            BuiltInFeatureModule.FULLSCREEN_COVER,
            BuiltInFeatureModule.BALANCE_PRIVACY_EYE,
            BuiltInFeatureModule.SOUND_SETTINGS,
            BuiltInFeatureModule.THERMAL_PRINTER,
            BuiltInFeatureModule.RECEIPT_CUSTOMIZATION,
            BuiltInFeatureModule.STORE_IDENTITY,
            BuiltInFeatureModule.BACKUP_EXCEL,
            BuiltInFeatureModule.REGION_DIVISION,
            BuiltInFeatureModule.STAFF_TEAM_MANAGEMENT,
            BuiltInFeatureModule.BAD_DEBT_REGISTRY,
            BuiltInFeatureModule.AUTO_REMINDERS,
            BuiltInFeatureModule.SUPER_USER_CHAT,
            BuiltInFeatureModule.ONLINE_PORTAL,
            BuiltInFeatureModule.DEVICE_PERMISSIONS_CARD,
            BuiltInFeatureModule.SENSITIVE_TX_PIN,
            BuiltInFeatureModule.SCREEN_PRIVACY_GUARD,
            BuiltInFeatureModule.ONLINE_ONLY_MODE,
            BuiltInFeatureModule.OFFLINE_ONLY_MODE,
            BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE
        )
        assertEquals(expectedFeatures, BuiltInFeatureModule.entries.toSet())
        assertEquals(31, BuiltInFeatureModule.entries.map { it.docId }.distinct().size)
        assertEquals(BuiltInFeatureGroup.entries.toSet(), BuiltInFeatureModule.entries.map { it.group }.toSet())

        BuiltInFeatureModule.entries.forEach { feature ->
            assertEquals(feature, BuiltInFeatureModule.fromKey(feature.name))
            assertEquals(feature, BuiltInFeatureModule.fromKey(feature.name.lowercase()))
            assertEquals(feature, BuiltInFeatureModule.fromKey(feature.docId))
            assertEquals(feature, BuiltInFeatureModule.fromKey(" ${feature.docId.uppercase()} "))
            assertTrue(feature.title.isNotBlank())
            assertTrue(feature.description.isNotBlank())

            val expectDefault = when (feature) {
                BuiltInFeatureModule.ONLINE_ONLY_MODE,
                BuiltInFeatureModule.OFFLINE_ONLY_MODE -> false
                else -> true
            }
            assertEquals("Default mismatch for $feature", expectDefault, feature.defaultEnabled)
        }
        assertNull(BuiltInFeatureModule.fromKey("UNKNOWN_FEATURE_KEY"))
    }

    @Test
    fun all30BuiltInModules_canBeToggledPerAllRoleAndAccountIndependently() {
        val nonNetworkModules = BuiltInFeatureModule.entries.filterNot {
            it == BuiltInFeatureModule.ONLINE_ONLY_MODE ||
                it == BuiltInFeatureModule.OFFLINE_ONLY_MODE ||
                it == BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE
        }

        // Test toggling each non-network built-in module for ALL, BY_ROLE, and BY_ACCOUNT
        nonNetworkModules.forEach { feature ->
            val roleTarget = ModuleTargetSpec(
                scope = ModuleTargetScope.BY_ROLE,
                roles = listOf(WorkspaceRole.COLEKTOR.name)
            )
            val accountTarget = ModuleTargetSpec(
                scope = ModuleTargetScope.BY_ACCOUNT,
                accountKeys = listOf("@siti_kolektor")
            )

            val disableAllRule = catalogFeatureRule(
                feature = feature,
                enabled = false,
                target = ModuleTargetSpec(ModuleTargetScope.ALL),
                updatedAtMillis = 1_000L
            )
            val enableCollectorRule = catalogFeatureRule(
                feature = feature,
                enabled = true,
                target = roleTarget,
                updatedAtMillis = 2_000L
            )
            val disableSitiRule = catalogFeatureRule(
                feature = feature,
                enabled = false,
                target = accountTarget,
                updatedAtMillis = 3_000L
            )

            val rules = listOf(disableAllRule, enableCollectorRule, disableSitiRule)

            val superUserWs = buildWorkspaceData(currentRole = WorkspaceRole.SUPER_USER, catalogModules = rules)
            val userWs = buildWorkspaceData(currentRole = WorkspaceRole.USER, catalogModules = rules)
            val genericCollectorWs = buildWorkspaceData(
                currentRole = WorkspaceRole.COLEKTOR,
                staffSession = StaffSessionPreferences(username = "agus_kolektor"),
                catalogModules = rules
            )
            val sitiCollectorWs = buildWorkspaceData(
                currentRole = WorkspaceRole.COLEKTOR,
                staffSession = StaffSessionPreferences(username = "siti_kolektor"),
                catalogModules = rules
            )

            assertFalse("${feature.name} should be disabled for SUPER_USER via ALL rule", superUserWs.isFeatureEnabled(feature))
            assertFalse("${feature.name} should be disabled for USER via ALL rule", userWs.isFeatureEnabled(feature))
            assertTrue("${feature.name} should be enabled for COLEKTOR via BY_ROLE rule", genericCollectorWs.isFeatureEnabled(feature))
            assertFalse("${feature.name} should be overridden disabled for @siti_kolektor via BY_ACCOUNT", sitiCollectorWs.isFeatureEnabled(feature))
        }
    }

    @Test
    fun networkModeModules_mutuallyExclusivePolicyAndTimestampTieBreaking() {
        val defaultWs = buildWorkspaceData()
        assertEquals(NetworkModePolicy.ONLINE_AND_OFFLINE, defaultWs.effectiveNetworkModePolicy())
        assertTrue(defaultWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE))
        assertFalse(defaultWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_ONLY_MODE))
        assertFalse(defaultWs.isFeatureEnabled(BuiltInFeatureModule.OFFLINE_ONLY_MODE))

        // At same specificity rank (BY_ROLE), newer updatedAt wins regardless of module order
        val olderOffline = catalogFeatureRule(
            feature = BuiltInFeatureModule.OFFLINE_ONLY_MODE,
            enabled = true,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.USER.name)),
            updatedAtMillis = 10_000L
        )
        val newerOnline = catalogFeatureRule(
            feature = BuiltInFeatureModule.ONLINE_ONLY_MODE,
            enabled = true,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.USER.name)),
            updatedAtMillis = 20_000L
        )
        val userWs = buildWorkspaceData(
            currentRole = WorkspaceRole.USER,
            catalogModules = listOf(olderOffline, newerOnline)
        )
        assertEquals(NetworkModePolicy.ONLINE_ONLY, userWs.effectiveNetworkModePolicy())
        assertTrue(userWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_ONLY_MODE))
        assertFalse(userWs.isFeatureEnabled(BuiltInFeatureModule.OFFLINE_ONLY_MODE))
        assertFalse(userWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE))

        // Inactive catalog rule must be completely ignored
        val inactiveAccountOffline = catalogFeatureRule(
            feature = BuiltInFeatureModule.OFFLINE_ONLY_MODE,
            enabled = true,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ACCOUNT, accountKeys = listOf("kasir@toko.id")),
            active = false,
            updatedAtMillis = 99_000L
        )
        val kasirWs = buildWorkspaceData(
            currentRole = WorkspaceRole.USER,
            actorGoogleEmail = "kasir@toko.id",
            catalogModules = listOf(olderOffline, newerOnline, inactiveAccountOffline)
        )
        assertEquals(NetworkModePolicy.ONLINE_ONLY, kasirWs.effectiveNetworkModePolicy())
    }

    @Test
    fun installedRuleVsCatalogRule_resolvesBySpecificityAndEvaluateFeaturePreviewMatches() {
        val roleCatalogDisable = catalogFeatureRule(
            feature = BuiltInFeatureModule.SOUND_SETTINGS,
            enabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name)),
            updatedAtMillis = 1_000L
        )
        val acctInstalledEnable = installedFeatureRule(
            feature = BuiltInFeatureModule.SOUND_SETTINGS,
            enabled = true,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ACCOUNT, accountKeys = listOf("budi@toko.id")),
            updatedAtMillis = 500L // Lower timestamp, higher specificity rank (BY_ACCOUNT > BY_ROLE)
        )

        val winner = resolveFeatureRuleWinner(
            feature = BuiltInFeatureModule.SOUND_SETTINGS,
            forRole = WorkspaceRole.COLEKTOR,
            forIdentifiers = setOf("budi@toko.id"),
            installedModules = listOf(acctInstalledEnable),
            catalogModules = listOf(roleCatalogDisable)
        )
        assertTrue(winner.explicit)
        assertEquals(3, winner.rank)
        assertTrue(winner.enabled)

        val data = buildWorkspaceData(
            catalogModules = listOf(roleCatalogDisable),
            installedModules = listOf(acctInstalledEnable),
            allStaffAccounts = listOf(
                StaffAccount(
                    id = "st1",
                    username = "budi_k",
                    googleEmail = "budi@toko.id",
                    role = WorkspaceRole.COLEKTOR.name,
                    displayName = "Budi Kolektor",
                    active = true
                )
            )
        )
        val registered = data.registeredTargetAccounts()
        assertFalse(
            evaluateFeaturePreviewForTarget(
                data = data,
                feature = BuiltInFeatureModule.SOUND_SETTINGS,
                target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name)),
                registeredAccounts = registered
            )
        )
        assertTrue(
            evaluateFeaturePreviewForTarget(
                data = data,
                feature = BuiltInFeatureModule.SOUND_SETTINGS,
                target = ModuleTargetSpec(ModuleTargetScope.BY_ACCOUNT, accountKeys = listOf("budi@toko.id")),
                registeredAccounts = registered
            )
        )
    }

    // =========================================================================
    // 2. ALL 6 PLUGIN MODULE CATEGORIES: CODEC, VALIDATION & WORKSPACE HELPERS
    // =========================================================================

    @Test
    fun allCustomPluginCategories_resolveActiveHelpersAndDeduplicateInstalledOverCatalog() {
        val calcJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET)
        val agreeJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.AGREEMENT_TEMPLATE)
        val receiptJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.RECEIPT_WA_PRESET)
        val fieldsJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CUSTOM_CREDIT_FIELDS)
        val widgetCreditsJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.DASHBOARD_WIDGET)

        val catalogAll = listOf(
            AppCatalogModule(
                id = "preset_elektronik_10pct",
                moduleKey = "preset_elektronik_10pct",
                name = "Preset Katalog",
                category = AppModuleCategory.CALCULATOR_PRESET.name,
                packageJson = calcJson,
                active = true
            ),
            AppCatalogModule(
                id = "akad_elektronik_garansi_toko",
                moduleKey = "akad_elektronik_garansi_toko",
                name = "Akad Elektronik",
                category = AppModuleCategory.AGREEMENT_TEMPLATE.name,
                packageJson = agreeJson,
                active = true
            ),
            AppCatalogModule(
                id = "paket_struk_wa_ramah",
                moduleKey = "paket_struk_wa_ramah",
                name = "Struk WA",
                category = AppModuleCategory.RECEIPT_WA_PRESET.name,
                packageJson = receiptJson,
                active = true
            ),
            AppCatalogModule(
                id = "form_imei_dan_penjamin",
                moduleKey = "form_imei_dan_penjamin",
                name = "Form IMEI",
                category = AppModuleCategory.CUSTOM_CREDIT_FIELDS.name,
                packageJson = fieldsJson,
                active = true
            ),
            AppCatalogModule(
                id = "widget_target_harian_tim",
                moduleKey = "widget_target_harian_tim",
                name = "Widget SOP",
                category = AppModuleCategory.DASHBOARD_WIDGET.name,
                packageJson = widgetCreditsJson,
                active = true
            )
        )

        // Disable "preset_elektronik_10pct" locally to ensure disabled local copy suppresses catalog copy
        val localDisabledCalc = InstalledWorkspaceModule(
            id = "preset_elektronik_10pct",
            moduleKey = "preset_elektronik_10pct",
            name = "Preset Katalog (Nonaktif Lokal)",
            category = AppModuleCategory.CALCULATOR_PRESET.name,
            packageJson = calcJson,
            enabled = false,
            sourceType = ModuleSourceType.CATALOG.name
        )

        val ws = buildWorkspaceData(
            catalogModules = catalogAll,
            installedModules = listOf(localDisabledCalc)
        )

        assertTrue(ws.activeCalculatorPresets().isEmpty())
        assertEquals(1, ws.activeAgreementTemplates().size)
        assertEquals(1, ws.activeReceiptWaPresets().size)
        assertEquals(1, ws.activeCustomCreditFieldModules().size)
        assertEquals(1, ws.activeDashboardWidgetModules().size)
        assertEquals(4, ws.activeCustomModulesCount())
    }

    @Test
    fun allDashboardWidgetActions_parseAndSerializeCleanly() {
        ModulePackageCodec.DashboardWidgetAction.entries.forEach { action ->
            val raw = """
                {
                  "schemaVersion": 1,
                  "moduleKey": "widget_${action.name.lowercase()}",
                  "name": "Widget ${action.name}",
                  "category": "DASHBOARD_WIDGET",
                  "payload": {
                    "title": "Judul ${action.name}",
                    "subtitle": "Subjudul singkat",
                    "bodyText": "Isi kartu widget",
                    "badgeText": "INFO",
                    "actionTarget": "${action.name}"
                  }
                }
            """.trimIndent()
            val parsed = ModulePackageCodec.parsePackageJson(raw).getOrThrow()
            val payload = parsed.payload as ModulePackageCodec.ModulePayload.DashboardWidget
            assertEquals(action, payload.actionTarget)
        }
        assertEquals(
            ModulePackageCodec.DashboardWidgetAction.NONE,
            ModulePackageCodec.DashboardWidgetAction.fromRaw("UNKNOWN")
        )
    }

    @Test
    fun packageCodec_validatesCategorySpecificConstraints() {
        // Too-short agreement body (< 20 chars)
        val shortAgreement = """
            {"schemaVersion":1,"name":"Akad Pendek","category":"AGREEMENT_TEMPLATE","payload":{"templateTitle":"Akad","templateBody":"Terlalu pendek"}}
        """.trimIndent()
        assertTrue(ModulePackageCodec.parsePackageJson(shortAgreement).isFailure)

        // Empty receipt footer AND empty WA template
        val emptyReceiptWa = """
            {"schemaVersion":1,"name":"Kosong","category":"RECEIPT_WA_PRESET","payload":{"receiptFooterNote":"","waReminderTemplate":""}}
        """.trimIndent()
        assertTrue(ModulePackageCodec.parsePackageJson(emptyReceiptWa).isFailure)

        // Custom credit fields count > 8 rejected
        val nineFields = (1..9).joinToString(",") { """{"key":"f$it","label":"Field $it"}""" }
        val tooManyFields = """
            {"schemaVersion":1,"name":"Banyak Field","category":"CUSTOM_CREDIT_FIELDS","payload":{"sectionTitle":"Extra","fields":[$nineFields]}}
        """.trimIndent()
        assertTrue(ModulePackageCodec.parsePackageJson(tooManyFields).isFailure)

        // Dashboard widget without subtitle & bodyText rejected
        val emptyWidget = """
            {"schemaVersion":1,"name":"Widget Kosong","category":"DASHBOARD_WIDGET","payload":{"title":"Judul","subtitle":"","bodyText":""}}
        """.trimIndent()
        assertTrue(ModulePackageCodec.parsePackageJson(emptyWidget).isFailure)

        // Calculator preset clamps out-of-range percentages & tenor
        val extremeCalc = """
            {"schemaVersion":1,"name":"Calc Clamp","category":"CALCULATOR_PRESET","payload":{"dailyPercent":99.0,"weeklyPercent":-5.0,"monthlyPercent":250.0,"defaultTenor":99999,"roundToThousand":false,"marginBasis":"FROM_FINANCED_PRINCIPAL","defaultFrequency":"WEEKLY"}}
        """.trimIndent()
        val parsedCalc = ModulePackageCodec.parsePackageJson(extremeCalc).getOrThrow()
            .payload as ModulePackageCodec.ModulePayload.CalculatorPreset
        assertEquals(25.0, parsedCalc.dailyPercent, 0.001)
        assertEquals(0.0, parsedCalc.weeklyPercent, 0.001)
        assertEquals(100.0, parsedCalc.monthlyPercent, 0.001)
        assertEquals(3650L, parsedCalc.defaultTenor)
        assertEquals(CreditMarginBasis.FROM_FINANCED_PRINCIPAL, parsedCalc.marginBasis)
        assertEquals(InstallmentFrequency.WEEKLY, parsedCalc.defaultFrequency)
        assertFalse(parsedCalc.roundToThousand)
    }

    // =========================================================================
    // 3. TARGETING SPEC & ACTOR IDENTIFIER TESTS
    // =========================================================================

    @Test
    fun moduleTargetSpec_normalizesValidatesAndMatchesCorrectly() {
        val all = ModuleTargetSpec(
            scope = ModuleTargetScope.ALL,
            roles = listOf("USER"),
            accountKeys = listOf("a@b.com")
        ).normalized()
        assertTrue(all.roles.isEmpty())
        assertTrue(all.accountKeys.isEmpty())
        assertTrue(all.isValidSelection())
        assertEquals("Semua Akun", all.summaryLabel())

        val emptyRole = ModuleTargetSpec(scope = ModuleTargetScope.BY_ROLE, roles = listOf("INVALID")).normalized()
        assertFalse(emptyRole.isValidSelection())
        assertEquals("Peran: Belum dipilih", emptyRole.summaryLabel())

        val emptyAccount = ModuleTargetSpec(scope = ModuleTargetScope.BY_ACCOUNT).normalized()
        assertFalse(emptyAccount.isValidSelection())
        assertEquals("Akun: Belum dipilih", emptyAccount.summaryLabel())

        val manyAccounts = ModuleTargetSpec(
            scope = ModuleTargetScope.BY_ACCOUNT,
            accountKeys = listOf(" A@Toko.id ", "a@toko.id", "@Budi", "c@toko.id")
        ).normalized()
        assertEquals(listOf("a@toko.id", "@budi", "c@toko.id"), manyAccounts.accountKeys)
        assertTrue(manyAccounts.summaryLabel().contains("+1"))
        assertTrue(manyAccounts.matchesActor(WorkspaceRole.COLEKTOR, setOf("budi")))
        assertFalse(manyAccounts.matchesActor(WorkspaceRole.COLEKTOR, setOf("andi")))
    }

    @Test
    fun buildActorIdentifiers_andRegisteredTargetAccounts_collectsAllRolesWithoutLeakingSuperAdminId() {
        val collectorIds = buildActorIdentifiers(
            actorGoogleEmail = "Budi@Toko.id",
            personalProfileEmail = "",
            workspaceProfileEmail = "owner@toko.id",
            currentUserId = "uid_owner",
            activeStaff = StaffAccount(id = "st_1", username = "budi_lap", googleEmail = "Budi@Toko.id"),
            staffSession = StaffSessionPreferences(
                staffAccountId = StaffAuthConstants.SUPER_USER_ACCOUNT_ID,
                username = "budi_lap",
                firebaseUid = "fb_1"
            ),
            linkedStaffUsernameHint = "@budi_lap"
        )
        assertTrue("budi@toko.id" in collectorIds)
        assertTrue("budi_lap" in collectorIds)
        assertTrue("@budi_lap" in collectorIds)
        assertFalse(StaffAuthConstants.SUPER_USER_ACCOUNT_ID.lowercase() in collectorIds)

        val ws = buildWorkspaceData(
            superUserLicenses = listOf(
                SuperUserLicense(email = "mitra@toko.id", displayName = "Mitra Utama", active = true)
            ),
            allSuperUserRequests = listOf(
                SuperUserRegistrationRequest(
                    email = "calon@toko.id",
                    displayName = "Calon Mitra",
                    status = SuperUserRequestStatus.PENDING.name
                )
            ),
            allStaffAccounts = listOf(
                StaffAccount(id = "u1", username = "kasir1", googleEmail = "kasir1@toko.id", role = WorkspaceRole.USER.name, displayName = "Kasir Satu", active = true),
                StaffAccount(id = "c1", username = "kol1", googleEmail = "", role = WorkspaceRole.COLEKTOR.name, displayName = "Kolektor Satu", active = false)
            ),
            members = listOf(
                WorkspaceMember(memberUid = "m1", email = "member@toko.id", displayName = "Member", role = WorkspaceRole.USER.name, active = true)
            )
        )
        val targets = ws.registeredTargetAccounts()
        assertTrue(targets.any { it.key == StaffAuthConstants.SUPER_USER_ID && it.role == WorkspaceRole.SUPER_USER })
        assertTrue(targets.any { it.key == "mitra@toko.id" && it.role == WorkspaceRole.SUPER_USER && it.active })
        assertTrue(targets.any { it.key == "calon@toko.id" && !it.active })
        assertTrue(targets.any { it.key == "kasir1@toko.id" && it.role == WorkspaceRole.USER })
        assertTrue(targets.any { it.key == "@kol1" && it.role == WorkspaceRole.COLEKTOR && !it.active })
        assertTrue(targets.any { it.key == "member@toko.id" })
    }

    // =========================================================================
    // 4. MODULE DEPENDENCY ANALYZER: ALL 17 BUILT-IN + ALL 6 PLUGIN CATEGORIES
    // =========================================================================

    @Test
    fun dependencyAnalyzer_checksEveryBuiltInModuleDisableAndRuleDeleteImpact() {
        val calcPreset = InstalledWorkspaceModule(
            id = "p1",
            moduleKey = "p1",
            name = "Preset Elektronik",
            category = AppModuleCategory.CALCULATOR_PRESET.name,
            packageJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET),
            enabled = true
        )
        val agreeMod = InstalledWorkspaceModule(
            id = "a1",
            moduleKey = "a1",
            name = "Akad Garansi",
            category = AppModuleCategory.AGREEMENT_TEMPLATE.name,
            packageJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.AGREEMENT_TEMPLATE),
            enabled = true
        )
        val receiptMod = InstalledWorkspaceModule(
            id = "r1",
            moduleKey = "r1",
            name = "Footer WA",
            category = AppModuleCategory.RECEIPT_WA_PRESET.name,
            packageJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.RECEIPT_WA_PRESET),
            enabled = true
        )
        val fieldMod = InstalledWorkspaceModule(
            id = "f1",
            moduleKey = "f1",
            name = "Field IMEI",
            category = AppModuleCategory.CUSTOM_CREDIT_FIELDS.name,
            packageJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CUSTOM_CREDIT_FIELDS),
            enabled = true
        )
        val widgetCalc = InstalledWorkspaceModule(
            id = "w_calc",
            moduleKey = "w_calc",
            name = "Widget Kalkulator",
            category = AppModuleCategory.DASHBOARD_WIDGET.name,
            packageJson = """
                {
                  "schemaVersion": 1,
                  "moduleKey": "w_calc",
                  "name": "Widget Kalkulator",
                  "category": "DASHBOARD_WIDGET",
                  "payload": {
                    "title": "Hitung Cicilan",
                    "subtitle": "Cek cepat",
                    "bodyText": "Buka kalkulator",
                    "actionTarget": "CALCULATOR"
                  }
                }
            """.trimIndent(),
            enabled = true
        )

        val richData = buildWorkspaceData(
            installedModules = listOf(calcPreset, agreeMod, receiptMod, fieldMod, widgetCalc),
            customers = listOf(Customer(id = "cu1", name = "Andi")),
            products = listOf(ProductItem(id = "pr1", name = "Kulkas")),
            credits = listOf(
                CreditContract(id = "c_kredit", contractType = ContractType.KREDIT.name, customerName = "Andi"),
                CreditContract(id = "c_hutang", contractType = ContractType.HUTANG.name, customerName = "Budi")
            ),
            payments = listOf(CashflowEntry(id = "pay1", amount = 100_000L)),
            dailyRemittances = listOf(DailyRemittance(id = "rem1", amountSubmitted = 100_000L)),
            availableRegions = listOf(RegionItem(code = "UTARA", name = "Utara"), RegionItem(code = "SELATAN", name = "Selatan")),
            sharedBadDebtCustomers = listOf(SharedBadDebtCustomer(id = "bd1", customerName = "X"))
        )

        // Check every single one of all 17 built-in modules produces warnings when disabled (or when locking network mode)
        BuiltInFeatureModule.entries.forEach { feature ->
            val turningEnabled = feature == BuiltInFeatureModule.OFFLINE_ONLY_MODE ||
                feature == BuiltInFeatureModule.ONLINE_ONLY_MODE
            val report = ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
                feature = feature,
                isDeleteRule = false,
                targetTurningEnabled = turningEnabled,
                target = ModuleTargetSpec(),
                data = richData
            )
            assertTrue("Expected shouldWarn for $feature", report.shouldWarn)
            assertTrue("Expected connectedItems for $feature", report.connectedItems.isNotEmpty())
            if (feature != BuiltInFeatureModule.ONLINE_ONLY_MODE && feature != BuiltInFeatureModule.OFFLINE_ONLY_MODE) {
                assertTrue("Expected unavailableFeatures when disabling $feature", report.unavailableFeatures.isNotEmpty())
            } else {
                assertTrue("Expected unavailableFeatures when enabling $feature", report.unavailableFeatures.isNotEmpty())
            }
        }

        // Verify rule deletion simulation detects sibling rules & fallback behavior
        val siblingRule = catalogFeatureRule(
            feature = BuiltInFeatureModule.CREDIT_MODE,
            enabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name))
        )
        val allCreditDisableRule = catalogFeatureRule(
            feature = BuiltInFeatureModule.CREDIT_MODE,
            enabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.ALL)
        )
        val deleteData = richData.copy(
            catalogModules = listOf(allCreditDisableRule, siblingRule),
            installedModules = listOf(fieldMod, agreeMod)
        )
        val deleteCreditReport = ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
            feature = BuiltInFeatureModule.CREDIT_MODE,
            isDeleteRule = true,
            targetTurningEnabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.ALL),
            data = deleteData
        )
        assertTrue(deleteCreditReport.shouldWarn)
        assertTrue(deleteCreditReport.isDeleteAction)
        assertTrue(deleteCreditReport.connectedItems.any { it.contains("1 aturan sasaran lain") })
        assertTrue(deleteCreditReport.connectedItems.any { it.contains("Form Tambahan") })
    }

    @Test
    fun dependencyAnalyzer_checksAllCustomCatalogAndInstalledCategoriesIncludingWidgetTargets() {
        val sampleCredits = listOf(CreditContract(id = "c1", customerName = "Rina"))
        val sampleReminders = listOf(CreditContract(id = "c2", customerName = "Doni"))

        val actionExpectedKeywords = mapOf(
            ModulePackageCodec.DashboardWidgetAction.CREDITS to "Kredit/Pinjaman",
            ModulePackageCodec.DashboardWidgetAction.CALCULATOR to "Kalkulator Cicilan",
            ModulePackageCodec.DashboardWidgetAction.REPORTS to "Laporan",
            ModulePackageCodec.DashboardWidgetAction.SETTINGS to "Pengaturan",
            ModulePackageCodec.DashboardWidgetAction.NONE to "Beranda"
        )

        actionExpectedKeywords.forEach { (action, keyword) ->
            val widgetJson = """
                {
                  "schemaVersion": 1,
                  "moduleKey": "widget_${action.name.lowercase()}",
                  "name": "Widget $action",
                  "category": "DASHBOARD_WIDGET",
                  "payload": {
                    "title": "Widget $action",
                    "subtitle": "Subjudul",
                    "bodyText": "Konten",
                    "actionTarget": "${action.name}"
                  }
                }
            """.trimIndent()
            val cat = AppCatalogModule(
                id = "widget_${action.name.lowercase()}",
                moduleKey = "widget_${action.name.lowercase()}",
                name = "Widget $action",
                category = AppModuleCategory.DASHBOARD_WIDGET.name,
                packageJson = widgetJson,
                active = true
            )
            val report = ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(cat, isDelete = true, data = buildWorkspaceData())
            assertTrue(report.shouldWarn)
            assertTrue(
                "Missing keyword '$keyword' in ${report.connectedItems} / ${report.unavailableFeatures}",
                (report.connectedItems + report.unavailableFeatures).any { it.contains(keyword, ignoreCase = true) }
            )
        }

        // Check every installed custom category for uninstall & disable
        val customCategories = listOf(
            AppModuleCategory.CALCULATOR_PRESET,
            AppModuleCategory.AGREEMENT_TEMPLATE,
            AppModuleCategory.RECEIPT_WA_PRESET,
            AppModuleCategory.CUSTOM_CREDIT_FIELDS,
            AppModuleCategory.DASHBOARD_WIDGET
        )
        customCategories.forEach { category ->
            val sample = ModulePackageCodec.sampleTemplateJson(category)
            val key = "test_${category.name.lowercase()}"
            val catMod = AppCatalogModule(
                id = key,
                moduleKey = key,
                name = "Mod ${category.labelId}",
                category = category.name,
                packageJson = sample,
                active = true
            )
            val instMod = InstalledWorkspaceModule(
                id = key,
                moduleKey = key,
                name = "Mod ${category.labelId}",
                category = category.name,
                packageJson = sample,
                enabled = true
            )
            val ws = buildWorkspaceData(
                catalogModules = listOf(catMod),
                installedModules = listOf(instMod),
                credits = sampleCredits,
                dueReminders = sampleReminders
            )

            val catReport = ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(catMod, isDelete = false, data = ws)
            assertTrue("Catalog disable should warn for $category", catReport.shouldWarn)
            assertTrue(catReport.connectedItems.any { it.contains("Modul Terpasang Lokal") })

            val instDeleteReport = ModuleDependencyAnalyzer.analyzeInstalledModuleImpact(instMod, isDelete = true, data = ws)
            assertTrue("Installed delete should warn for $category", instDeleteReport.shouldWarn)
            assertTrue(instDeleteReport.isDeleteAction)
            assertTrue(instDeleteReport.connectedItems.any { it.contains("Sumber Katalog Cloud") || it.contains("Terhubung ke Katalog Cloud") })
        }

        // Catalog & installed FEATURE_TOGGLE should delegate to BuiltInFeatureModule dependency graph
        val featToggleJson = ModulePackageCodec.buildFeatureTogglePackageJson(BuiltInFeatureModule.THERMAL_PRINTER, enabled = true)
        val catToggle = AppCatalogModule(
            id = BuiltInFeatureModule.THERMAL_PRINTER.docId,
            moduleKey = BuiltInFeatureModule.THERMAL_PRINTER.docId,
            name = BuiltInFeatureModule.THERMAL_PRINTER.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = featToggleJson,
            active = true
        )
        val instToggle = InstalledWorkspaceModule(
            id = BuiltInFeatureModule.THERMAL_PRINTER.docId,
            moduleKey = BuiltInFeatureModule.THERMAL_PRINTER.docId,
            name = BuiltInFeatureModule.THERMAL_PRINTER.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = featToggleJson,
            enabled = true,
            sourceType = ModuleSourceType.FEATURE_TOGGLE.name
        )
        val toggleWs = buildWorkspaceData(
            catalogModules = listOf(catToggle),
            installedModules = listOf(instToggle)
        )
        val catToggleReport = ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(catToggle, isDelete = true, data = toggleWs)
        assertTrue(catToggleReport.connectedItems.any { it.contains("Salinan Terpasang Lokal") })
        assertTrue(catToggleReport.unavailableFeatures.any { it.contains("Printer Thermal Bluetooth") })

        val instToggleReport = ModuleDependencyAnalyzer.analyzeInstalledModuleImpact(instToggle, isDelete = true, data = toggleWs)
        assertTrue(instToggleReport.connectedItems.any { it.contains("Sumber Katalog Cloud") })
        assertTrue(instToggleReport.unavailableFeatures.any { it.contains("Printer Thermal Bluetooth") })
    }

    // =========================================================================
    // 5. ROBOLECTRIC COMPOSE UI TEST FOR DEPENDENCY WARNING DIALOG
    // =========================================================================

    @Test
    fun moduleDependencyWarningDialog_displaysLinksAndInvokesConfirmOrDismiss() {
        var confirmed = false
        var dismissed = false
        val ws = buildWorkspaceData(
            installedModules = listOf(
                InstalledWorkspaceModule(
                    id = "calc_1",
                    moduleKey = "calc_1",
                    name = "Preset Margin Elektronik",
                    category = AppModuleCategory.CALCULATOR_PRESET.name,
                    packageJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET),
                    enabled = true
                )
            )
        )
        val report = ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
            feature = BuiltInFeatureModule.CREDIT_CALCULATOR,
            isDeleteRule = true,
            targetTurningEnabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.ALL),
            data = ws
        )

        composeTestRule.setContent {
            MaterialTheme {
                ModuleDependencyWarningDialog(
                    report = report,
                    isMutating = false,
                    onDismiss = { dismissed = true },
                    onConfirm = { confirmed = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("module_dependency_warning_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Peringatan Ketergantungan Modul").assertIsDisplayed()
        composeTestRule.onNodeWithText("Terhubung Dengan Modul / Data Lain:").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Fitur yang Tidak Bisa Digunakan:").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("confirm_dependency_action_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(confirmed)
        assertFalse(dismissed)

        composeTestRule.onNodeWithText("Batal").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun perRoleVisibilityControls_isolateSuperUserUserAndKolektorIndependently() {
        val hideReportsForCollector = catalogFeatureRule(
            feature = BuiltInFeatureModule.REPORTS_TAB,
            enabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name))
        )
        val hideStaffForUser = catalogFeatureRule(
            feature = BuiltInFeatureModule.STAFF_TEAM_MANAGEMENT,
            enabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.USER.name))
        )
        val hideChatForSpecificSuperUser = catalogFeatureRule(
            feature = BuiltInFeatureModule.SUPER_USER_CHAT,
            enabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ACCOUNT, accountKeys = listOf("mitra2@toko.id"))
        )
        val rules = listOf(hideReportsForCollector, hideStaffForUser, hideChatForSpecificSuperUser)

        val superUser1 = buildWorkspaceData(
            currentRole = WorkspaceRole.SUPER_USER,
            actorGoogleEmail = "mitra1@toko.id",
            catalogModules = rules
        )
        val superUser2 = buildWorkspaceData(
            currentRole = WorkspaceRole.SUPER_USER,
            actorGoogleEmail = "mitra2@toko.id",
            catalogModules = rules
        )
        val userWs = buildWorkspaceData(
            currentRole = WorkspaceRole.USER,
            actorGoogleEmail = "kasir@toko.id",
            catalogModules = rules
        )
        val collectorWs = buildWorkspaceData(
            currentRole = WorkspaceRole.COLEKTOR,
            staffSession = StaffSessionPreferences(username = "kol_1"),
            catalogModules = rules
        )

        assertTrue(superUser1.isFeatureEnabled(BuiltInFeatureModule.REPORTS_TAB))
        assertTrue(userWs.isFeatureEnabled(BuiltInFeatureModule.REPORTS_TAB))
        assertFalse(collectorWs.isFeatureEnabled(BuiltInFeatureModule.REPORTS_TAB))

        assertTrue(superUser1.isFeatureEnabled(BuiltInFeatureModule.STAFF_TEAM_MANAGEMENT))
        assertFalse(userWs.isFeatureEnabled(BuiltInFeatureModule.STAFF_TEAM_MANAGEMENT))
        assertTrue(collectorWs.isFeatureEnabled(BuiltInFeatureModule.STAFF_TEAM_MANAGEMENT))

        assertTrue(superUser1.isFeatureEnabled(BuiltInFeatureModule.SUPER_USER_CHAT))
        assertFalse(superUser2.isFeatureEnabled(BuiltInFeatureModule.SUPER_USER_CHAT))
    }

    @Test
    fun builtInModuleVisibilityCard_displaysPerRoleChipsAndDispatchesRoleTargetToggle() {
        val hideReportsForCollector = catalogFeatureRule(
            feature = BuiltInFeatureModule.REPORTS_TAB,
            enabled = false,
            target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name))
        )
        val ws = buildWorkspaceData(catalogModules = listOf(hideReportsForCollector))
        var toggledRole: Pair<WorkspaceRole, Boolean>? = null
        var hiddenFilterClicked = false

        composeTestRule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    BuiltInModuleFilterBar(
                        searchQuery = "",
                        onSearchQueryChange = {},
                        selectedGroup = null,
                        showHiddenOnly = false,
                        totalCount = BuiltInFeatureModule.entries.size,
                        hiddenForTargetCount = 1,
                        onSelectAll = {},
                        onSelectHiddenOnly = { hiddenFilterClicked = true },
                        onSelectGroup = {},
                        testTagPrefix = "test_filter"
                    )
                    BuiltInModuleVisibilityCard(
                        feature = BuiltInFeatureModule.REPORTS_TAB,
                        data = ws,
                        selectedTarget = ModuleTargetSpec(ModuleTargetScope.ALL),
                        registeredAccounts = emptyList(),
                        hasExplicitRule = false,
                        isMutating = false,
                        switchTestTag = "test_switch_reports_tab",
                        roleChipTagPrefix = "test_role_vis",
                        onToggleForSelectedTarget = {},
                        onToggleForRole = { role, nextVisible -> toggledRole = role to nextVisible },
                        onExport = {},
                        onDeleteExplicitRule = null
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Super User: Tampil").assertIsDisplayed()
        composeTestRule.onNodeWithText("User: Tampil").assertIsDisplayed()
        composeTestRule.onNodeWithText("Kolektor: Sembunyi").assertIsDisplayed()

        composeTestRule.onNodeWithTag("test_role_vis_colektor_reports_tab").performClick()
        composeTestRule.waitForIdle()
        assertEquals(WorkspaceRole.COLEKTOR to true, toggledRole)

        composeTestRule.onNodeWithTag("test_filter_chip_hidden").performClick()
        composeTestRule.waitForIdle()
        assertTrue(hiddenFilterClicked)
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private fun catalogFeatureRule(
        feature: BuiltInFeatureModule,
        enabled: Boolean,
        target: ModuleTargetSpec,
        active: Boolean = true,
        updatedAtMillis: Long = 1_000L
    ): AppCatalogModule {
        val key = ModulePackageCodec.buildFeatureRuleModuleKey(feature, target)
        val norm = target.normalized()
        return AppCatalogModule(
            id = key,
            moduleKey = key,
            name = feature.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(feature, enabled, norm),
            active = active,
            targetScope = norm.scope.name,
            targetRoles = norm.roles,
            targetAccountKeys = norm.accountKeys,
            updatedAt = Timestamp(Date(updatedAtMillis))
        )
    }

    private fun installedFeatureRule(
        feature: BuiltInFeatureModule,
        enabled: Boolean,
        target: ModuleTargetSpec,
        updatedAtMillis: Long = 1_000L
    ): InstalledWorkspaceModule {
        val key = ModulePackageCodec.buildFeatureRuleModuleKey(feature, target)
        val norm = target.normalized()
        return InstalledWorkspaceModule(
            id = key,
            moduleKey = key,
            name = feature.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(feature, enabled, norm),
            enabled = enabled,
            sourceType = ModuleSourceType.FEATURE_TOGGLE.name,
            targetScope = norm.scope.name,
            targetRoles = norm.roles,
            targetAccountKeys = norm.accountKeys,
            updatedAt = Timestamp(Date(updatedAtMillis))
        )
    }

    private fun buildWorkspaceData(
        currentRole: WorkspaceRole = WorkspaceRole.SUPER_USER,
        actorGoogleEmail: String = "",
        staffSession: StaffSessionPreferences = StaffSessionPreferences(),
        superUserLicenses: List<SuperUserLicense> = emptyList(),
        allSuperUserRequests: List<SuperUserRegistrationRequest> = emptyList(),
        allStaffAccounts: List<StaffAccount> = emptyList(),
        members: List<WorkspaceMember> = emptyList(),
        catalogModules: List<AppCatalogModule> = emptyList(),
        installedModules: List<InstalledWorkspaceModule> = emptyList(),
        customers: List<Customer> = emptyList(),
        products: List<ProductItem> = emptyList(),
        credits: List<CreditContract> = emptyList(),
        payments: List<CashflowEntry> = emptyList(),
        dailyRemittances: List<DailyRemittance> = emptyList(),
        availableRegions: List<RegionItem> = emptyList(),
        dueReminders: List<CreditContract> = emptyList(),
        sharedBadDebtCustomers: List<SharedBadDebtCustomer> = emptyList()
    ): LedgerWorkspaceData {
        return LedgerWorkspaceData(
            profile = null,
            personalProfile = null,
            currentUserId = "uid_1",
            activeWorkspaceId = "ws_1",
            currentRole = currentRole,
            staffSession = staffSession,
            activeStaffAccount = null,
            isMasterGoogleOwner = true,
            superUserLicenses = superUserLicenses,
            ownSuperUserLicense = null,
            pendingSuperUserRequests = emptyList(),
            allSuperUserRequests = allSuperUserRequests,
            ownLatestSuperUserRequest = null,
            superUserChats = emptyList(),
            superUserBillingConfig = null,
            pendingSuperUserRenewals = emptyList(),
            ownSuperUserRenewals = emptyList(),
            permissions = EffectivePermissions.forSuperUser(),
            allStaffAccounts = allStaffAccounts,
            visibleStaffAccounts = allStaffAccounts,
            registeredStaffCount = allStaffAccounts.size,
            ownerNamesByAccountId = emptyMap(),
            parentUserDisplayName = "",
            superUserFilterAccountId = null,
            syncState = SyncConnectionState.ONLINE_SYNCED,
            syncStatus = SyncStatusInfo(),
            members = members,
            joinedWorkspaces = emptyList(),
            pendingInvites = emptyList(),
            sentInvites = emptyList(),
            existingCreditKtpSet = emptySet(),
            existingHutangKtpSet = emptySet(),
            customers = customers,
            products = products,
            credits = credits,
            payments = payments,
            dailyRemittances = dailyRemittances,
            availableRegions = availableRegions,
            totalOutstandingReceivables = 0L,
            activeCreditsCount = 0,
            paidOffCreditsCount = 0,
            todayInflow = 0L,
            todayOutflow = 0L,
            monthInflow = 0L,
            monthOutflow = 0L,
            dueReminders = dueReminders,
            overdueCount = 0,
            dueTodayCount = 0,
            monthlyChart = emptyList(),
            sharedBadDebtCustomers = sharedBadDebtCustomers,
            catalogModules = catalogModules,
            installedModules = installedModules,
            actorGoogleEmail = actorGoogleEmail
        )
    }
}
