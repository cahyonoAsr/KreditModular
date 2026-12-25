package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.firebase.SyncConnectionState
import com.bukukredit.bukukredit.data.firebase.SyncStatusInfo
import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.EffectivePermissions
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.ModuleSourceType
import com.bukukredit.bukukredit.data.model.ModuleTargetScope
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.NetworkModePolicy
import com.bukukredit.bukukredit.data.model.StaffAccount
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.CreditMarginBasis
import com.bukukredit.bukukredit.data.preferences.StaffSessionPreferences
import com.bukukredit.bukukredit.service.ModuleDependencyAnalyzer
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModulePackageCodecTest {

    @Test
    fun sampleTemplates_parseAndRoundTripSuccessfullyForAllCategories() {
        AppModuleCategory.entries.forEach { category ->
            val sampleJson = ModulePackageCodec.sampleTemplateJson(category)
            val parsedResult = ModulePackageCodec.parsePackageJson(sampleJson)
            assertTrue("Sample for $category failed: ${parsedResult.exceptionOrNull()}", parsedResult.isSuccess)
            val parsed = parsedResult.getOrThrow()
            assertEquals(category, parsed.category)
            assertEquals(ModulePackageCodec.SCHEMA_VERSION, parsed.schemaVersion)
            assertTrue(parsed.moduleKey.isNotBlank())
            assertTrue(parsed.name.length >= 2)

            val reparsed = ModulePackageCodec.parsePackageJson(parsed.normalizedJson)
            assertTrue("Re-parse for $category failed", reparsed.isSuccess)
            assertEquals(parsed.moduleKey, reparsed.getOrThrow().moduleKey)
        }
    }

    @Test
    fun featureTogglePackage_roundTripsEveryBuiltInModuleAndTarget() {
        val roleTarget = ModuleTargetSpec(
            scope = ModuleTargetScope.BY_ROLE,
            roles = listOf(WorkspaceRole.USER.name, WorkspaceRole.COLEKTOR.name)
        )
        val accountTarget = ModuleTargetSpec(
            scope = ModuleTargetScope.BY_ACCOUNT,
            accountKeys = listOf("kolektor1@toko.id", "@kasir_utama")
        )
        val generatedRuleKeys = mutableSetOf<String>()
        val allRolesTarget = ModuleTargetSpec(
            scope = ModuleTargetScope.BY_ROLE,
            roles = WorkspaceRole.entries.map { it.name }
        )
        BuiltInFeatureModule.entries.forEach { feature ->
            val enabledJson = ModulePackageCodec.buildFeatureTogglePackageJson(feature, enabled = true, target = roleTarget)
            val disabledJson = ModulePackageCodec.buildFeatureTogglePackageJson(feature, enabled = false, target = accountTarget)

            val parsedEnabled = ModulePackageCodec.parsePackageJson(enabledJson).getOrThrow()
            val payloadEnabled = parsedEnabled.payload as ModulePackageCodec.ModulePayload.FeatureToggle
            assertEquals(feature, payloadEnabled.feature)
            assertTrue(payloadEnabled.defaultEnabled)
            assertEquals(ModuleTargetScope.BY_ROLE, parsedEnabled.target.scope)
            assertEquals(listOf("USER", "COLEKTOR"), parsedEnabled.target.roles)

            val parsedDisabled = ModulePackageCodec.parsePackageJson(disabledJson).getOrThrow()
            val payloadDisabled = parsedDisabled.payload as ModulePackageCodec.ModulePayload.FeatureToggle
            assertEquals(feature, payloadDisabled.feature)
            assertFalse(payloadDisabled.defaultEnabled)
            assertEquals(ModuleTargetScope.BY_ACCOUNT, parsedDisabled.target.scope)
            assertTrue(parsedDisabled.target.accountKeys.contains("@kasir_utama"))

            val kAll = ModulePackageCodec.buildFeatureRuleModuleKey(feature, ModuleTargetSpec())
            val kRoles = ModulePackageCodec.buildFeatureRuleModuleKey(feature, allRolesTarget)
            val kAcct = ModulePackageCodec.buildFeatureRuleModuleKey(feature, accountTarget)
            assertTrue("Key too long: $kRoles", kRoles.length in 2..63)
            assertTrue("Key too long: $kAcct", kAcct.length in 2..63)
            assertTrue("Duplicate key $kAll", generatedRuleKeys.add(kAll))
            assertTrue("Duplicate key $kRoles", generatedRuleKeys.add(kRoles))
            assertTrue("Duplicate key $kAcct", generatedRuleKeys.add(kAcct))
        }

        assertEquals(17, BuiltInFeatureModule.entries.size)
        val allKey = ModulePackageCodec.buildFeatureRuleModuleKey(BuiltInFeatureModule.HUTANG_PIUTANG, ModuleTargetSpec())
        val roleKey = ModulePackageCodec.buildFeatureRuleModuleKey(BuiltInFeatureModule.HUTANG_PIUTANG, roleTarget)
        val acctKey = ModulePackageCodec.buildFeatureRuleModuleKey(BuiltInFeatureModule.HUTANG_PIUTANG, accountTarget)
        assertEquals(BuiltInFeatureModule.HUTANG_PIUTANG.docId, allKey)
        assertNotEquals(allKey, roleKey)
        assertNotEquals(roleKey, acctKey)
    }

    @Test
    fun networkModePolicyAndRequestedModules_resolveBySpecificityTarget() {
        val allOnlineOnly = AppCatalogModule(
            id = BuiltInFeatureModule.ONLINE_ONLY_MODE.docId,
            moduleKey = BuiltInFeatureModule.ONLINE_ONLY_MODE.docId,
            name = BuiltInFeatureModule.ONLINE_ONLY_MODE.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                BuiltInFeatureModule.ONLINE_ONLY_MODE,
                enabled = true,
                target = ModuleTargetSpec(ModuleTargetScope.ALL)
            ),
            active = true,
            targetScope = ModuleTargetScope.ALL.name
        )
        val collectorOfflineOnly = AppCatalogModule(
            id = ModulePackageCodec.buildFeatureRuleModuleKey(
                BuiltInFeatureModule.OFFLINE_ONLY_MODE,
                ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name))
            ),
            moduleKey = ModulePackageCodec.buildFeatureRuleModuleKey(
                BuiltInFeatureModule.OFFLINE_ONLY_MODE,
                ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name))
            ),
            name = BuiltInFeatureModule.OFFLINE_ONLY_MODE.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                BuiltInFeatureModule.OFFLINE_ONLY_MODE,
                enabled = true,
                target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name))
            ),
            active = true,
            targetScope = ModuleTargetScope.BY_ROLE.name,
            targetRoles = listOf(WorkspaceRole.COLEKTOR.name)
        )
        val budiTarget = ModuleTargetSpec(ModuleTargetScope.BY_ACCOUNT, accountKeys = listOf("@budi_kolektor"))
        val budiBothModes = AppCatalogModule(
            id = ModulePackageCodec.buildFeatureRuleModuleKey(BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE, budiTarget),
            moduleKey = ModulePackageCodec.buildFeatureRuleModuleKey(BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE, budiTarget),
            name = BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE,
                enabled = true,
                target = budiTarget
            ),
            active = true,
            targetScope = ModuleTargetScope.BY_ACCOUNT.name,
            targetAccountKeys = listOf("@budi_kolektor")
        )
        val disableSoundForUser = AppCatalogModule(
            id = ModulePackageCodec.buildFeatureRuleModuleKey(
                BuiltInFeatureModule.SOUND_SETTINGS,
                ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.USER.name))
            ),
            moduleKey = ModulePackageCodec.buildFeatureRuleModuleKey(
                BuiltInFeatureModule.SOUND_SETTINGS,
                ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.USER.name))
            ),
            name = BuiltInFeatureModule.SOUND_SETTINGS.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                BuiltInFeatureModule.SOUND_SETTINGS,
                enabled = false,
                target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.USER.name))
            ),
            active = true,
            targetScope = ModuleTargetScope.BY_ROLE.name,
            targetRoles = listOf(WorkspaceRole.USER.name)
        )
        val disableCoverAndPinForBudi = listOf(
            BuiltInFeatureModule.FULLSCREEN_COVER,
            BuiltInFeatureModule.SENSITIVE_TX_PIN,
            BuiltInFeatureModule.BOTTOM_NAVIGATION,
            BuiltInFeatureModule.TOP_NAVIGATION,
            BuiltInFeatureModule.CREDIT_MODE,
            BuiltInFeatureModule.BACKUP_EXCEL
        ).map { feat ->
            val key = ModulePackageCodec.buildFeatureRuleModuleKey(feat, budiTarget)
            AppCatalogModule(
                id = key,
                moduleKey = key,
                name = feat.title,
                category = AppModuleCategory.FEATURE_TOGGLE.name,
                packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(feat, enabled = false, target = budiTarget),
                active = true,
                targetScope = ModuleTargetScope.BY_ACCOUNT.name,
                targetAccountKeys = listOf("@budi_kolektor")
            )
        }

        val catalog = listOf(
            allOnlineOnly,
            collectorOfflineOnly,
            budiBothModes,
            disableSoundForUser
        ) + disableCoverAndPinForBudi

        val userWs = buildWorkspaceData(currentRole = WorkspaceRole.USER, catalogModules = catalog)
        assertEquals(NetworkModePolicy.ONLINE_ONLY, userWs.effectiveNetworkModePolicy())
        assertTrue(userWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_ONLY_MODE))
        assertFalse(userWs.isFeatureEnabled(BuiltInFeatureModule.OFFLINE_ONLY_MODE))
        assertFalse(userWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE))
        assertFalse(userWs.isFeatureEnabled(BuiltInFeatureModule.SOUND_SETTINGS))
        assertTrue(userWs.isFeatureEnabled(BuiltInFeatureModule.CREDIT_MODE))

        val andiWs = buildWorkspaceData(
            currentRole = WorkspaceRole.COLEKTOR,
            staffSession = StaffSessionPreferences(username = "andi_kolektor"),
            catalogModules = catalog
        )
        assertEquals(NetworkModePolicy.OFFLINE_ONLY, andiWs.effectiveNetworkModePolicy())
        assertTrue(andiWs.isFeatureEnabled(BuiltInFeatureModule.OFFLINE_ONLY_MODE))
        assertFalse(andiWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_ONLY_MODE))
        assertTrue(andiWs.isFeatureEnabled(BuiltInFeatureModule.SOUND_SETTINGS))

        val budiWs = buildWorkspaceData(
            currentRole = WorkspaceRole.COLEKTOR,
            staffSession = StaffSessionPreferences(username = "budi_kolektor"),
            catalogModules = catalog
        )
        assertEquals(NetworkModePolicy.ONLINE_AND_OFFLINE, budiWs.effectiveNetworkModePolicy())
        assertTrue(budiWs.isFeatureEnabled(BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE))
        assertFalse(budiWs.isFeatureEnabled(BuiltInFeatureModule.FULLSCREEN_COVER))
        assertFalse(budiWs.isFeatureEnabled(BuiltInFeatureModule.SENSITIVE_TX_PIN))
        assertFalse(budiWs.isFeatureEnabled(BuiltInFeatureModule.BOTTOM_NAVIGATION))
        assertFalse(budiWs.isFeatureEnabled(BuiltInFeatureModule.TOP_NAVIGATION))
        assertFalse(budiWs.isFeatureEnabled(BuiltInFeatureModule.CREDIT_MODE))
        assertFalse(budiWs.isFeatureEnabled(BuiltInFeatureModule.BACKUP_EXCEL))
    }

    @Test
    fun catalogExport_preservesUpdatedTargetSpec() {
        val sampleJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET)
        val catalogMod = AppCatalogModule(
            id = "preset_elektronik_10pct",
            moduleKey = "preset_elektronik_10pct",
            name = "Skema Kredit Elektronik Ringan",
            category = AppModuleCategory.CALCULATOR_PRESET.name,
            packageJson = sampleJson,
            active = true,
            targetScope = ModuleTargetScope.BY_ACCOUNT.name,
            targetAccountKeys = listOf("tokoa@gmail.com", "@budi_kolektor")
        )
        val exportedJson = ModulePackageCodec.buildCatalogExportJson(catalogMod)
        val reparsed = ModulePackageCodec.parsePackageJson(exportedJson).getOrThrow()
        assertEquals(ModuleTargetScope.BY_ACCOUNT, reparsed.target.scope)
        assertEquals(listOf("tokoa@gmail.com", "@budi_kolektor"), reparsed.target.accountKeys)
    }

    @Test
    fun parsePackageJson_sanitizesXssPayloadsAndKeepsMultilineAgreementBody() {
        val dirtyJson = """
            {
              "schemaVersion": 1,
              "moduleKey": "akad_aman_test",
              "name": "Akad <script>alert(1)</script>Toko",
              "description": "<b>Deskripsi</b> javascript:alert(2) aman",
              "category": "AGREEMENT_TEMPLATE",
              "version": "1.2.0",
              "authorName": "Admin <img src=x onerror=alert(1)>",
              "payload": {
                "templateTitle": "Akad Resmi",
                "templateBody": "Baris 1: Perjanjian resmi antara toko dan pelanggan.\nBaris 2: <script>hack()</script>Barang wajib dijaga."
              }
            }
        """.trimIndent()

        val parsed = ModulePackageCodec.parsePackageJson(dirtyJson).getOrThrow()
        assertFalse(parsed.name.contains("<script"))
        assertFalse(parsed.description.contains("<b>"))
        assertFalse(parsed.description.contains("javascript:", ignoreCase = true))
        assertFalse(parsed.authorName.contains("<img"))

        val agreement = parsed.payload as ModulePackageCodec.ModulePayload.AgreementTemplate
        assertTrue(agreement.templateBody.contains("\nBaris 2:"))
        assertFalse(agreement.templateBody.contains("<script"))
    }

    @Test
    fun parsePackageJson_rejectsOversizedBadSchemaUnknownCategoryAndDuplicateFields() {
        val hugeBody = "A".repeat(ModulePackageCodec.MAX_PACKAGE_BYTES + 200)
        val oversizedJson = """{"schemaVersion":1,"name":"Besar","category":"CALCULATOR_PRESET","payload":{"notes":"$hugeBody"}}"""
        assertTrue(ModulePackageCodec.parsePackageJson(oversizedJson).isFailure)

        assertTrue(ModulePackageCodec.parsePackageJson("").isFailure)
        assertTrue(ModulePackageCodec.parsePackageJson("not-json").isFailure)

        val badSchemaJson = """{"schemaVersion":99,"name":"Test","category":"CALCULATOR_PRESET","payload":{}}"""
        assertTrue(ModulePackageCodec.parsePackageJson(badSchemaJson).isFailure)

        val unknownCategoryJson = """{"schemaVersion":1,"name":"Test","category":"NATIVE_DEX","payload":{}}"""
        assertTrue(ModulePackageCodec.parsePackageJson(unknownCategoryJson).isFailure)

        val duplicateFieldsJson = """
            {
              "schemaVersion": 1,
              "moduleKey": "form_dup",
              "name": "Form Duplikat",
              "category": "CUSTOM_CREDIT_FIELDS",
              "payload": {
                "sectionTitle": "Data",
                "fields": [
                  {"key": "imei", "label": "Nomor IMEI"},
                  {"key": "imei", "label": "IMEI Kedua"}
                ]
              }
            }
        """.trimIndent()
        assertTrue(ModulePackageCodec.parsePackageJson(duplicateFieldsJson).isFailure)
    }

    @Test
    fun targetedCatalogModulesAndSwitches_resolveByAccountOverRoleOverAllWithoutApkUpdate() {
        val calcSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET)
        val widgetSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.DASHBOARD_WIDGET)

        val globalDisableThermal = AppCatalogModule(
            id = "builtin_thermal_printer",
            moduleKey = "builtin_thermal_printer",
            name = BuiltInFeatureModule.THERMAL_PRINTER.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                BuiltInFeatureModule.THERMAL_PRINTER,
                enabled = false,
                target = ModuleTargetSpec(ModuleTargetScope.ALL)
            ),
            active = true,
            targetScope = ModuleTargetScope.ALL.name
        )
        val roleEnableForKolektor = AppCatalogModule(
            id = "rule_thermal_printer_role_colector",
            moduleKey = "rule_thermal_printer_role_colector",
            name = BuiltInFeatureModule.THERMAL_PRINTER.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                BuiltInFeatureModule.THERMAL_PRINTER,
                enabled = true,
                target = ModuleTargetSpec(ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name))
            ),
            active = true,
            targetScope = ModuleTargetScope.BY_ROLE.name,
            targetRoles = listOf(WorkspaceRole.COLEKTOR.name)
        )
        val accountDisableForKolektor1 = AppCatalogModule(
            id = "rule_thermal_printer_acct_1",
            moduleKey = "rule_thermal_printer_acct_1",
            name = BuiltInFeatureModule.THERMAL_PRINTER.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(
                BuiltInFeatureModule.THERMAL_PRINTER,
                enabled = false,
                target = ModuleTargetSpec(ModuleTargetScope.BY_ACCOUNT, accountKeys = listOf("@budi_kolektor"))
            ),
            active = true,
            targetScope = ModuleTargetScope.BY_ACCOUNT.name,
            targetAccountKeys = listOf("@budi_kolektor")
        )
        val roleCalcForUserOnly = AppCatalogModule(
            id = "preset_elektronik_10pct",
            moduleKey = "preset_elektronik_10pct",
            name = "Preset User",
            category = AppModuleCategory.CALCULATOR_PRESET.name,
            packageJson = calcSample,
            active = true,
            targetScope = ModuleTargetScope.BY_ROLE.name,
            targetRoles = listOf(WorkspaceRole.USER.name)
        )
        val accountWidgetForBudi = AppCatalogModule(
            id = "widget_target_harian_tim",
            moduleKey = "widget_target_harian_tim",
            name = "Widget Khusus Budi",
            category = AppModuleCategory.DASHBOARD_WIDGET.name,
            packageJson = widgetSample,
            active = true,
            targetScope = ModuleTargetScope.BY_ACCOUNT.name,
            targetAccountKeys = listOf("budi_kolektor")
        )

        val catalog = listOf(
            globalDisableThermal,
            roleEnableForKolektor,
            accountDisableForKolektor1,
            roleCalcForUserOnly,
            accountWidgetForBudi
        )

        val userData = buildWorkspaceData(
            currentRole = WorkspaceRole.USER,
            actorGoogleEmail = "kasir@toko.id",
            catalogModules = catalog
        )
        assertFalse(userData.isFeatureEnabled(BuiltInFeatureModule.THERMAL_PRINTER))
        assertEquals(1, userData.activeCalculatorPresets().size)
        assertTrue(userData.activeDashboardWidgetModules().isEmpty())

        val kolektor2Data = buildWorkspaceData(
            currentRole = WorkspaceRole.COLEKTOR,
            staffSession = StaffSessionPreferences(username = "andi_kolektor"),
            catalogModules = catalog
        )
        assertTrue(kolektor2Data.isFeatureEnabled(BuiltInFeatureModule.THERMAL_PRINTER))
        assertTrue(kolektor2Data.activeCalculatorPresets().isEmpty())
        assertTrue(kolektor2Data.activeDashboardWidgetModules().isEmpty())

        val budiData = buildWorkspaceData(
            currentRole = WorkspaceRole.COLEKTOR,
            staffSession = StaffSessionPreferences(username = "budi_kolektor"),
            catalogModules = catalog,
            superUserLicenses = listOf(SuperUserLicense(email = "owner2@toko.id", displayName = "Owner 2", active = true)),
            allStaffAccounts = listOf(StaffAccount(id = "s1", username = "budi_kolektor", role = WorkspaceRole.COLEKTOR.name, displayName = "Budi"))
        )
        assertFalse(budiData.isFeatureEnabled(BuiltInFeatureModule.THERMAL_PRINTER))
        assertEquals(1, budiData.activeDashboardWidgetModules().size)
        assertTrue(budiData.registeredTargetAccounts().any { it.key == "owner2@toko.id" && it.role == WorkspaceRole.SUPER_USER })
        assertTrue(budiData.registeredTargetAccounts().any { it.key == "@budi_kolektor" && it.role == WorkspaceRole.COLEKTOR })
    }

    @Test
    fun workspaceModuleHelpers_resolveFeatureTogglesAndCustomPlugins() {
        val calcSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET)
        val fieldsSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CUSTOM_CREDIT_FIELDS)
        val toggleDisabled = ModulePackageCodec.buildFeatureTogglePackageJson(
            BuiltInFeatureModule.THERMAL_PRINTER,
            enabled = false
        )

        val data = buildWorkspaceData(
            installedModules = listOf(
                InstalledWorkspaceModule(
                    id = "preset_elektronik_10pct",
                    moduleKey = "preset_elektronik_10pct",
                    name = "Skema Kredit Elektronik Ringan",
                    category = AppModuleCategory.CALCULATOR_PRESET.name,
                    packageJson = calcSample,
                    enabled = true,
                    sourceType = ModuleSourceType.LOCAL_UPLOAD.name
                ),
                InstalledWorkspaceModule(
                    id = "form_imei_dan_penjamin",
                    moduleKey = "form_imei_dan_penjamin",
                    name = "Data IMEI HP & Penjamin Keluarga",
                    category = AppModuleCategory.CUSTOM_CREDIT_FIELDS.name,
                    packageJson = fieldsSample,
                    enabled = false,
                    sourceType = ModuleSourceType.CATALOG.name
                ),
                InstalledWorkspaceModule(
                    id = BuiltInFeatureModule.THERMAL_PRINTER.docId,
                    moduleKey = BuiltInFeatureModule.THERMAL_PRINTER.docId,
                    name = BuiltInFeatureModule.THERMAL_PRINTER.title,
                    category = AppModuleCategory.FEATURE_TOGGLE.name,
                    packageJson = toggleDisabled,
                    enabled = false,
                    sourceType = ModuleSourceType.FEATURE_TOGGLE.name
                )
            )
        )

        assertFalse(data.isFeatureEnabled(BuiltInFeatureModule.THERMAL_PRINTER))
        assertTrue(data.isFeatureEnabled(BuiltInFeatureModule.CREDIT_CALCULATOR))
        assertEquals(1, data.activeCustomModulesCount())
        val calcPresets = data.activeCalculatorPresets()
        assertEquals(1, calcPresets.size)
        assertEquals(CreditMarginBasis.FROM_CASH_PRICE, calcPresets.first().second.marginBasis)
        assertEquals(InstallmentFrequency.MONTHLY, calcPresets.first().second.defaultFrequency)
        assertTrue(data.activeCustomCreditFieldModules().isEmpty())
    }

    @Test
    fun dependencyAnalyzer_detectsCrossModuleLinksAndUnavailableFeatures() {
        val calcSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET)
        val fieldsSample = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CUSTOM_CREDIT_FIELDS)

        val catalogFields = AppCatalogModule(
            id = "form_imei_dan_penjamin",
            moduleKey = "form_imei_dan_penjamin",
            name = "Data IMEI HP & Penjamin Keluarga",
            category = AppModuleCategory.CUSTOM_CREDIT_FIELDS.name,
            packageJson = fieldsSample,
            active = true
        )
        val installedFields = InstalledWorkspaceModule(
            id = "form_imei_dan_penjamin",
            moduleKey = "form_imei_dan_penjamin",
            name = "Data IMEI HP & Penjamin Keluarga",
            category = AppModuleCategory.CUSTOM_CREDIT_FIELDS.name,
            packageJson = fieldsSample,
            enabled = true,
            sourceType = ModuleSourceType.CATALOG.name
        )
        val installedCalc = InstalledWorkspaceModule(
            id = "preset_elektronik_10pct",
            moduleKey = "preset_elektronik_10pct",
            name = "Skema Kredit Elektronik Ringan",
            category = AppModuleCategory.CALCULATOR_PRESET.name,
            packageJson = calcSample,
            enabled = true,
            sourceType = ModuleSourceType.LOCAL_UPLOAD.name
        )
        val topNavDisabledRule = InstalledWorkspaceModule(
            id = BuiltInFeatureModule.TOP_NAVIGATION.docId,
            moduleKey = BuiltInFeatureModule.TOP_NAVIGATION.docId,
            name = BuiltInFeatureModule.TOP_NAVIGATION.title,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = ModulePackageCodec.buildFeatureTogglePackageJson(BuiltInFeatureModule.TOP_NAVIGATION, enabled = false),
            enabled = false,
            sourceType = ModuleSourceType.FEATURE_TOGGLE.name
        )

        val data = buildWorkspaceData(
            catalogModules = listOf(catalogFields),
            installedModules = listOf(installedFields, installedCalc, topNavDisabledRule),
            credits = listOf(CreditContract(id = "c1", customerName = "Budi"))
        )

        val calcImpact = ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
            feature = BuiltInFeatureModule.CREDIT_CALCULATOR,
            isDeleteRule = false,
            targetTurningEnabled = false,
            target = ModuleTargetSpec(),
            data = data
        )
        assertTrue(calcImpact.shouldWarn)
        assertTrue(calcImpact.connectedItems.any { it.contains("Skema Kredit Elektronik Ringan") })
        assertTrue(calcImpact.unavailableFeatures.any { it.contains("Kalkulator Cicilan") })

        val bottomNavImpact = ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
            feature = BuiltInFeatureModule.BOTTOM_NAVIGATION,
            isDeleteRule = false,
            targetTurningEnabled = false,
            target = ModuleTargetSpec(),
            data = data
        )
        assertTrue(bottomNavImpact.shouldWarn)
        assertTrue(bottomNavImpact.connectedItems.any { it.contains("Navigasi Atas") && it.contains("NONAKTIF") })

        val pinImpact = ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
            feature = BuiltInFeatureModule.SENSITIVE_TX_PIN,
            isDeleteRule = false,
            targetTurningEnabled = false,
            target = ModuleTargetSpec(),
            data = data
        )
        assertTrue(pinImpact.connectedItems.any { it.contains("Animasi Penutup Layar Penuh") })
        assertTrue(pinImpact.connectedItems.any { it.contains("Backup Data & Ekspor Excel") })
        assertTrue(pinImpact.unavailableFeatures.any { it.contains("PIN 6 digit") })

        val offlineLockImpact = ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
            feature = BuiltInFeatureModule.OFFLINE_ONLY_MODE,
            isDeleteRule = false,
            targetTurningEnabled = true,
            target = ModuleTargetSpec(),
            data = data
        )
        assertTrue(offlineLockImpact.shouldWarn)
        assertTrue(offlineLockImpact.connectedItems.any { it.contains("Mode Online dan Offline") })
        assertTrue(offlineLockImpact.unavailableFeatures.any { it.contains("Sinkronisasi data cloud") })

        val deleteCatalogFieldsImpact = ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(
            module = catalogFields,
            isDelete = true,
            data = data
        )
        assertTrue(deleteCatalogFieldsImpact.shouldWarn)
        assertTrue(deleteCatalogFieldsImpact.connectedItems.any { it.contains("Modul Terpasang Lokal") })
        assertTrue(deleteCatalogFieldsImpact.connectedItems.any { it.contains("1 data kontrak tersimpan") })
        assertTrue(deleteCatalogFieldsImpact.unavailableFeatures.any { it.contains("Pengisian kolom tambahan") })
    }

    private fun buildWorkspaceData(
        currentRole: WorkspaceRole = WorkspaceRole.SUPER_USER,
        actorGoogleEmail: String = "",
        staffSession: StaffSessionPreferences = StaffSessionPreferences(),
        superUserLicenses: List<SuperUserLicense> = emptyList(),
        allStaffAccounts: List<StaffAccount> = emptyList(),
        catalogModules: List<AppCatalogModule> = emptyList(),
        installedModules: List<InstalledWorkspaceModule> = emptyList(),
        credits: List<CreditContract> = emptyList()
    ): LedgerWorkspaceData {
        return LedgerWorkspaceData(
            profile = null,
            personalProfile = null,
            currentUserId = "uid_1",
            activeWorkspaceId = "ws_1",
            currentRole = currentRole,
            staffSession = staffSession,
            activeStaffAccount = null,
            isMasterGoogleOwner = false,
            superUserLicenses = superUserLicenses,
            ownSuperUserLicense = null,
            pendingSuperUserRequests = emptyList(),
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
            members = emptyList(),
            joinedWorkspaces = emptyList(),
            pendingInvites = emptyList(),
            sentInvites = emptyList(),
            existingCreditKtpSet = emptySet(),
            existingHutangKtpSet = emptySet(),
            customers = emptyList(),
            products = emptyList(),
            credits = credits,
            payments = emptyList(),
            totalOutstandingReceivables = 0L,
            activeCreditsCount = 0,
            paidOffCreditsCount = 0,
            todayInflow = 0L,
            todayOutflow = 0L,
            monthInflow = 0L,
            monthOutflow = 0L,
            dueReminders = emptyList(),
            overdueCount = 0,
            dueTodayCount = 0,
            monthlyChart = emptyList(),
            catalogModules = catalogModules,
            installedModules = installedModules,
            actorGoogleEmail = actorGoogleEmail
        )
    }
}
