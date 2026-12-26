package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.ModuleTargetScope
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.ScreenCoverTheme
import com.bukukredit.bukukredit.service.ModulePackageCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScreenCoverJsonModuleTest {

    @Test
    fun fullscreenCoverJson_exportsAndParsesWindowsBubblesAndSkateboardRider() {
        val json = ModulePackageCodec.buildFeatureTogglePackageJson(
            feature = BuiltInFeatureModule.FULLSCREEN_COVER,
            enabled = true
        )
        val parsed = ModulePackageCodec.parsePackageJson(json).getOrThrow()
        assertEquals("builtin_fullscreen_cover", parsed.moduleKey)
        assertEquals(AppModuleCategory.FEATURE_TOGGLE, parsed.category)
        assertEquals("1.1.0", parsed.version)

        val payload = parsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals(BuiltInFeatureModule.FULLSCREEN_COVER, payload.feature)
        assertTrue(payload.defaultEnabled)
        assertEquals(8, payload.coverThemes.size)
        assertTrue(payload.coverThemes.contains(ScreenCoverTheme.WINDOWS_BUBBLES.name))
        assertTrue(payload.coverThemes.contains(ScreenCoverTheme.SKATEBOARD_RIDER.name))
        assertTrue(parsed.normalizedJson.contains("WINDOWS_BUBBLES"))
        assertTrue(parsed.normalizedJson.contains("SKATEBOARD_RIDER"))
    }

    @Test
    fun resolveActiveCoverThemes_respectsCustomJsonSubsetAndLegacyFallback() {
        val legacyJsonWithoutThemes = """
            {
              "schemaVersion": 1,
              "moduleKey": "builtin_fullscreen_cover",
              "name": "Animasi Penutup Layar Penuh",
              "description": "Penutup layar otomatis/manual dengan 6 tema animasi & jam. (Semua Akun)",
              "category": "FEATURE_TOGGLE",
              "version": "1.0.0",
              "authorName": "BukuKredit",
              "target": {
                "scope": "ALL",
                "roles": [],
                "accountKeys": []
              },
              "payload": {
                "featureKey": "FULLSCREEN_COVER",
                "defaultEnabled": true
              }
            }
        """.trimIndent()

        val legacyInstalled = InstalledWorkspaceModule(
            id = "builtin_fullscreen_cover",
            moduleKey = "builtin_fullscreen_cover",
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = legacyJsonWithoutThemes,
            enabled = true
        )
        val fallbackThemes = ModulePackageCodec.resolveActiveCoverThemes(
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = setOf("owner@toko.id"),
            installedModules = listOf(legacyInstalled),
            catalogModules = emptyList()
        )
        assertEquals(ScreenCoverTheme.entries, fallbackThemes)

        val customJson = ModulePackageCodec.buildFeatureTogglePackageJson(
            feature = BuiltInFeatureModule.FULLSCREEN_COVER,
            enabled = true,
            target = ModuleTargetSpec(scope = ModuleTargetScope.BY_ROLE, roles = listOf(WorkspaceRole.COLEKTOR.name)),
            coverThemes = listOf(
                ScreenCoverTheme.WINDOWS_BUBBLES.name,
                ScreenCoverTheme.SKATEBOARD_RIDER.name,
                ScreenCoverTheme.DIGITAL_CLOCK_BLACK.name
            )
        )
        val catalogRule = AppCatalogModule(
            id = "rule_fullscreen_cover_role_collector",
            moduleKey = "rule_fullscreen_cover_role_collector",
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = customJson,
            active = true,
            targetScope = ModuleTargetScope.BY_ROLE.name,
            targetRoles = listOf(WorkspaceRole.COLEKTOR.name)
        )

        val collectorThemes = ModulePackageCodec.resolveActiveCoverThemes(
            forRole = WorkspaceRole.COLEKTOR,
            forIdentifiers = setOf("kolektor@toko.id"),
            installedModules = listOf(legacyInstalled),
            catalogModules = listOf(catalogRule)
        )
        assertEquals(
            listOf(
                ScreenCoverTheme.WINDOWS_BUBBLES,
                ScreenCoverTheme.SKATEBOARD_RIDER,
                ScreenCoverTheme.DIGITAL_CLOCK_BLACK
            ),
            collectorThemes
        )
    }

    @Test
    fun customCoverThemes_parseRoundTripAndResolveIntoActiveOptions() {
        val customCoverJson = """
            {
              "schemaVersion": 1,
              "moduleKey": "builtin_fullscreen_cover",
              "name": "Penutup Layar Edisi JSON",
              "description": "Animasi baru dari JSON tanpa update aplikasi",
              "category": "FEATURE_TOGGLE",
              "version": "1.2.0",
              "authorName": "BukuKredit",
              "target": {
                "scope": "ALL",
                "roles": [],
                "accountKeys": []
              },
              "payload": {
                "featureKey": "FULLSCREEN_COVER",
                "defaultEnabled": true,
                "coverThemes": [
                  "WINDOWS_BUBBLES",
                  "SKATEBOARD_RIDER",
                  "DIGITAL_CLOCK_BLACK"
                ],
                "defaultThemeId": "kembang_api_lebaran",
                "customThemes": [
                  {
                    "id": "kembang_api_lebaran",
                    "label": "Kembang Api Emas",
                    "subtitle": "Ledakan kembang api neon emas & cyan via JSON",
                    "renderer": "FIREWORKS",
                    "primaryColor": "#FFD54F",
                    "secondaryColor": "#00E5FF",
                    "accentColor": "#FF4081",
                    "backgroundTop": "#050714",
                    "backgroundBottom": "#1A0D2E",
                    "density": 1.3,
                    "speedMultiplier": 1.15,
                    "marqueeText": "Selamat Datang di BukuKredit",
                    "badge": "JSON"
                  },
                  {
                    "id": "hujan_emoji_uang",
                    "label": "Hujan Emoji Cuan",
                    "subtitle": "Simbol melayang kustom dari JSON",
                    "renderer": "FLOATING_SYMBOLS",
                    "primaryColor": "#4ADE80",
                    "secondaryColor": "#FACC15",
                    "symbols": ["💸", "✨", "🚀", "💰"],
                    "badge": "BARU"
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = ModulePackageCodec.parsePackageJson(customCoverJson).getOrThrow()
        val ft = parsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals("kembang_api_lebaran", ft.defaultCoverThemeId)
        assertEquals(2, ft.customCoverThemes.size)
        assertEquals("Kembang Api Emas", ft.customCoverThemes[0].label)
        assertEquals(com.bukukredit.bukukredit.data.preferences.CoverAnimationRenderer.FIREWORKS, ft.customCoverThemes[0].renderer)
        assertEquals("Selamat Datang di BukuKredit", ft.customCoverThemes[0].marqueeText)
        assertEquals(listOf("💸", "✨", "🚀", "💰"), ft.customCoverThemes[1].symbols)

        // Canonical JSON round-trip preserves customThemes and defaultThemeId
        val reparsed = ModulePackageCodec.parsePackageJson(parsed.normalizedJson).getOrThrow()
        val reparsedFt = reparsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals(2, reparsedFt.customCoverThemes.size)
        assertEquals("kembang_api_lebaran", reparsedFt.defaultCoverThemeId)

        val installed = InstalledWorkspaceModule(
            id = "builtin_fullscreen_cover",
            moduleKey = "builtin_fullscreen_cover",
            name = parsed.name,
            description = parsed.description,
            version = parsed.version,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = parsed.normalizedJson,
            enabled = true,
            updatedAt = com.google.firebase.Timestamp(2L, 0)
        )
        val options = ModulePackageCodec.resolveActiveCoverThemeOptions(
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = setOf("owner@toko.id"),
            installedModules = listOf(installed),
            catalogModules = emptyList()
        )
        // 3 built-in selected + 2 custom JSON themes = 5 options
        assertEquals(5, options.size)
        assertTrue(options.any { it.id == "WINDOWS_BUBBLES" && !it.isCustomJson })
        assertTrue(options.any { it.id == "SKATEBOARD_RIDER" && !it.isCustomJson })
        assertTrue(options.any { it.id == "kembang_api_lebaran" && it.isCustomJson && it.badge == "JSON" })
        assertTrue(options.any { it.id == "hujan_emoji_uang" && it.isCustomJson && it.badge == "BARU" })

        val meta = ModulePackageCodec.resolveFeatureMetadataOverride(
            feature = BuiltInFeatureModule.FULLSCREEN_COVER,
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = setOf("owner@toko.id"),
            installedModules = listOf(installed),
            catalogModules = emptyList()
        )
        assertEquals("Penutup Layar Edisi JSON", meta?.name)
        assertEquals("1.2.0", meta?.version)
        assertEquals(2, meta?.customThemesCount)
    }

    @Test
    fun parsePackageOrBundleJson_supportsSingleArrayAndBundleObject() {
        val coverJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.FEATURE_TOGGLE)
        val widgetJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.DASHBOARD_WIDGET)
        val hotfixJson = ModulePackageCodec.sampleTemplateJson(AppModuleCategory.BEHAVIOR_HOTFIX)

        // Single JSON
        assertEquals(1, ModulePackageCodec.parsePackageOrBundleJson(coverJson).getOrThrow().size)

        // Array JSON
        val arrayJson = "[$coverJson, $widgetJson]"
        val fromArray = ModulePackageCodec.parsePackageOrBundleJson(arrayJson).getOrThrow()
        assertEquals(2, fromArray.size)

        // Bundle wrapper JSON
        val bundleJson = """{"bundleVersion": 1, "modules": [$coverJson, $widgetJson, $hotfixJson]}"""
        val fromBundle = ModulePackageCodec.parsePackageOrBundleJson(bundleJson).getOrThrow()
        assertEquals(3, fromBundle.size)
        assertEquals(AppModuleCategory.FEATURE_TOGGLE, fromBundle[0].category)
        assertEquals(AppModuleCategory.DASHBOARD_WIDGET, fromBundle[1].category)
        assertEquals(AppModuleCategory.BEHAVIOR_HOTFIX, fromBundle[2].category)
    }

    @Test
    fun mergeInstalledWithLocalOverrides_localNewerImportImmediatelyOverridesRemote() {
        val remoteOlder = InstalledWorkspaceModule(
            id = "builtin_fullscreen_cover",
            moduleKey = "builtin_fullscreen_cover",
            name = "Versi Lama Cloud",
            version = "1.0.0",
            updatedAt = com.google.firebase.Timestamp(1000L, 0),
            enabled = true
        )
        val localNewer = InstalledWorkspaceModule(
            id = "builtin_fullscreen_cover",
            moduleKey = "builtin_fullscreen_cover",
            name = "Versi Baru Impor JSON",
            version = "1.2.0",
            updatedAt = com.google.firebase.Timestamp(5000L, 0),
            enabled = true
        )
        val merged = com.bukukredit.bukukredit.ui.mergeInstalledWithLocalOverrides(
            workspaceId = "ws_test",
            remoteModules = listOf(remoteOlder),
            localOverrides = listOf(localNewer)
        )
        assertEquals(1, merged.size)
        assertEquals("Versi Baru Impor JSON", merged.first().name)
        assertEquals("1.2.0", merged.first().version)
    }

    @Test
    fun deleteCoverThemes_deletesBuiltInAndJsonWithFallbackAndRestore() {
        val options = listOf(
            com.bukukredit.bukukredit.data.preferences.ResolvedCoverThemeOption.fromBuiltIn(ScreenCoverTheme.WINDOWS_BUBBLES),
            com.bukukredit.bukukredit.data.preferences.ResolvedCoverThemeOption.fromBuiltIn(ScreenCoverTheme.DIGITAL_CLOCK_BLACK),
            com.bukukredit.bukukredit.data.preferences.ResolvedCoverThemeOption.fromCustom(
                com.bukukredit.bukukredit.data.preferences.CustomCoverThemeSpec(
                    id = "kembang_api_lebaran",
                    label = "Kembang Api Emas"
                )
            )
        )

        var prefs = com.bukukredit.bukukredit.data.preferences.ScreenCoverPreferences(
            enabled = true,
            theme = ScreenCoverTheme.AURORA_SILK,
            customThemeId = "kembang_api_lebaran"
        )

        // Delete active JSON cover theme -> switches to first remaining option
        prefs = prefs.deleteCoverTheme(options[2], options)
        assertEquals(2, prefs.filterVisibleCoverThemes(options).size)
        assertEquals("", prefs.customThemeId)
        assertEquals(ScreenCoverTheme.WINDOWS_BUBBLES, prefs.theme)
        assertTrue(prefs.enabled)

        // Delete remaining built-in themes until empty -> disables auto-cover safely
        prefs = prefs.deleteCoverTheme(options[0], options)
        prefs = prefs.deleteCoverTheme(options[1], options)
        assertTrue(prefs.filterVisibleCoverThemes(options).isEmpty())
        assertTrue(!prefs.enabled)

        // Restore all deleted themes
        prefs = prefs.restoreHiddenCoverThemes()
        assertEquals(3, prefs.filterVisibleCoverThemes(options).size)
    }
}
