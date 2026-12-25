package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.AppAppearancePreferences
import com.bukukredit.bukukredit.data.preferences.AppThemeMode
import com.bukukredit.bukukredit.data.preferences.AppearanceThemeKind
import com.bukukredit.bukukredit.data.preferences.ResolvedAppearanceThemeOption
import com.bukukredit.bukukredit.service.ModulePackageCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppearanceThemeJsonModuleTest {

    private val updatedAppearanceJson = """
        {
          "schemaVersion": 1,
          "moduleKey": "builtin_appearance_theme",
          "name": "Tema Kaca Kristal, Mode Malam & Galeri",
          "description": "Ganti latar belakang galeri, Mode Malam & pilih 5 tema Kaca + 5 tema Standar baru tanpa duplikat. (Semua Akun)",
          "category": "FEATURE_TOGGLE",
          "version": "1.1.0",
          "authorName": "BukuKredit",
          "target": {
            "scope": "ALL",
            "roles": [],
            "accountKeys": []
          },
          "payload": {
            "featureKey": "APPEARANCE_THEME",
            "defaultEnabled": true,
            "customThemes": [
              {
                "id": "kaca_giok_imperial",
                "label": "Kaca Giok Imperial",
                "subtitle": "Kaca giok hijau zamrud transparan dengan kilau keemasan lembut",
                "kind": "GLASS",
                "isDark": true,
                "primaryHex": "#10B981",
                "secondaryHex": "#F59E0B",
                "tertiaryHex": "#34D399",
                "backgroundHex": "#051B16",
                "surfaceHex": "#0B2E25",
                "glassMaterialStyle": "ICE_CRYSTAL",
                "backdropStyle": "MOUNTAIN_SPRING_MIST",
                "blurRadiusDp": 26,
                "glassSurfaceAlpha": 0.58,
                "glassBorderAlpha": 0.36,
                "cornerStyle": "PILL",
                "floatingShape": "SOFT_SQUIRCLE",
                "badge": "KACA JSON"
              },
              {
                "id": "kaca_koral_laguna",
                "label": "Kaca Koral Laguna",
                "subtitle": "Kaca cerah bernuansa koral tropis & pirus pantai",
                "kind": "GLASS",
                "isDark": false,
                "primaryHex": "#0D9488",
                "secondaryHex": "#F97316",
                "tertiaryHex": "#06B6D4",
                "backgroundHex": "#E6FAF8",
                "surfaceHex": "#F2FEFC",
                "glassMaterialStyle": "GLOSSY_SHEEN",
                "backdropStyle": "WATER_RIPPLE_BLUR",
                "blurRadiusDp": 24,
                "glassSurfaceAlpha": 0.66,
                "glassBorderAlpha": 0.34,
                "cornerStyle": "ROUNDED",
                "floatingShape": "PETAL_BLOOM",
                "badge": "KACA JSON"
              },
              {
                "id": "kaca_obsidian_tembaga",
                "label": "Kaca Obsidian Tembaga",
                "subtitle": "Kaca gelap mewah berbingkai aksen tembaga hangat",
                "kind": "GLASS",
                "isDark": true,
                "primaryHex": "#E07A5F",
                "secondaryHex": "#F2CC8F",
                "tertiaryHex": "#81B29A",
                "backgroundHex": "#141115",
                "surfaceHex": "#221C24",
                "glassMaterialStyle": "SATIN_MATTE",
                "backdropStyle": "OBSIDIAN_BLACK_ROSE",
                "blurRadiusDp": 30,
                "glassSurfaceAlpha": 0.62,
                "glassBorderAlpha": 0.38,
                "cornerStyle": "ROUNDED",
                "floatingShape": "CUT_CHAMFER",
                "badge": "KACA JSON"
              },
              {
                "id": "kaca_sakura_salju",
                "label": "Kaca Sakura Salju",
                "subtitle": "Kaca embun cerah pastel sakura dan biru langit pagi",
                "kind": "GLASS",
                "isDark": false,
                "primaryHex": "#DB2777",
                "secondaryHex": "#0284C7",
                "tertiaryHex": "#A855F7",
                "backgroundHex": "#FDF2F8",
                "surfaceHex": "#FFF8FC",
                "glassMaterialStyle": "PRISMATIC",
                "backdropStyle": "TRANSLUCENT_BLOOM_BLUR",
                "blurRadiusDp": 22,
                "glassSurfaceAlpha": 0.68,
                "glassBorderAlpha": 0.35,
                "cornerStyle": "PILL",
                "floatingShape": "CAPSULE_PILL",
                "badge": "KACA JSON"
              },
              {
                "id": "kaca_indigo_galaksi",
                "label": "Kaca Indigo Galaksi",
                "subtitle": "Kaca kosmik biru nila dalam dengan kilau bintang violet",
                "kind": "GLASS",
                "isDark": true,
                "primaryHex": "#6366F1",
                "secondaryHex": "#22D3EE",
                "tertiaryHex": "#C084FC",
                "backgroundHex": "#090B1A",
                "surfaceHex": "#131736",
                "glassMaterialStyle": "LIQUID_CRYSTAL_OPTIC",
                "backdropStyle": "LIQUID_CRYSTAL_GLASS",
                "blurRadiusDp": 32,
                "glassSurfaceAlpha": 0.54,
                "glassBorderAlpha": 0.42,
                "cornerStyle": "PILL",
                "floatingShape": "LEAF_ASYMMETRIC",
                "badge": "KACA JSON"
              },
              {
                "id": "standar_gading_klasik",
                "label": "Gading Klasik",
                "subtitle": "Tampilan standar terang bersih bernuansa gading & biru batu",
                "kind": "STANDARD",
                "isDark": false,
                "primaryHex": "#1E40AF",
                "secondaryHex": "#B45309",
                "tertiaryHex": "#0F766E",
                "backgroundHex": "#F8F6F0",
                "surfaceHex": "#FFFFFF",
                "cornerStyle": "ROUNDED",
                "floatingShape": "STANDARD_ROUNDED",
                "badge": "STANDAR JSON"
              },
              {
                "id": "standar_terakota_hangat",
                "label": "Terakota Hangat",
                "subtitle": "Tema standar cerah membumi dengan aksen tanah liat & zaitun",
                "kind": "STANDARD",
                "isDark": false,
                "primaryHex": "#C2410C",
                "secondaryHex": "#4D7C0F",
                "tertiaryHex": "#0369A1",
                "backgroundHex": "#FBF4EE",
                "surfaceHex": "#FFFDFB",
                "cornerStyle": "ROUNDED",
                "floatingShape": "SOFT_SQUIRCLE",
                "badge": "STANDAR JSON"
              },
              {
                "id": "standar_batik_sogan",
                "label": "Batik Sogan",
                "subtitle": "Nuansa standar gelap elegan coklat sogan dan keemasan",
                "kind": "STANDARD",
                "isDark": true,
                "primaryHex": "#D97706",
                "secondaryHex": "#10B981",
                "tertiaryHex": "#F59E0B",
                "backgroundHex": "#16110D",
                "surfaceHex": "#231B15",
                "cornerStyle": "ROUNDED",
                "floatingShape": "FLOATING_TICKET",
                "badge": "STANDAR JSON"
              },
              {
                "id": "standar_baja_nordik",
                "label": "Baja Nordik",
                "subtitle": "Tema standar terang minimalis abu biru dingin dan kontras tinggi",
                "kind": "STANDARD",
                "isDark": false,
                "primaryHex": "#334155",
                "secondaryHex": "#0284C7",
                "tertiaryHex": "#059669",
                "backgroundHex": "#EEF2F6",
                "surfaceHex": "#F9FBFD",
                "cornerStyle": "SHARP",
                "floatingShape": "CRISP_TECH",
                "badge": "STANDAR JSON"
              },
              {
                "id": "standar_karbon_delima",
                "label": "Karbon Delima",
                "subtitle": "Tampilan standar gelap tegas hitam karbon dengan aksen delima",
                "kind": "STANDARD",
                "isDark": true,
                "primaryHex": "#E11D48",
                "secondaryHex": "#FB923C",
                "tertiaryHex": "#38BDF8",
                "backgroundHex": "#111216",
                "surfaceHex": "#1B1D24",
                "cornerStyle": "SHARP",
                "floatingShape": "CUT_CHAMFER",
                "badge": "STANDAR JSON"
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun appearanceThemeJson_parsesFiveGlassAndFiveStandardWithZeroDuplicates() {
        val parsed = ModulePackageCodec.parsePackageJson(updatedAppearanceJson).getOrThrow()
        assertEquals("builtin_appearance_theme", parsed.moduleKey)
        assertEquals(AppModuleCategory.FEATURE_TOGGLE, parsed.category)

        val ft = parsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals(BuiltInFeatureModule.APPEARANCE_THEME, ft.feature)
        assertTrue(ft.defaultEnabled)
        assertEquals(10, ft.customAppearanceThemes.size)
        assertEquals(5, ft.customAppearanceThemes.count { it.kind == AppearanceThemeKind.GLASS })
        assertEquals(5, ft.customAppearanceThemes.count { it.kind == AppearanceThemeKind.STANDARD })

        // Verify all IDs and labels are strictly unique across custom + built-in themes
        val builtInLabels = ResolvedAppearanceThemeOption.builtInDefaults().map { it.label.lowercase() }.toSet()
        val customIds = ft.customAppearanceThemes.map { it.id.lowercase() }
        val customLabels = ft.customAppearanceThemes.map { it.label.lowercase() }
        assertEquals(10, customIds.toSet().size)
        assertEquals(10, customLabels.toSet().size)
        assertTrue(customLabels.none { it in builtInLabels })

        // Round-trip canonical JSON preserves all 10 custom appearance themes
        val reparsed = ModulePackageCodec.parsePackageJson(parsed.normalizedJson).getOrThrow()
        val reparsedFt = reparsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals(10, reparsedFt.customAppearanceThemes.size)

        // Deduplicates duplicate ID or built-in name if accidentally supplied
        val withDupJson = updatedAppearanceJson.replace(
            """"id": "standar_karbon_delima"""",
            """"id": "kaca_giok_imperial""""
        )
        val parsedWithDup = ModulePackageCodec.parsePackageJson(withDupJson).getOrThrow()
        val dupFt = parsedWithDup.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals(9, dupFt.customAppearanceThemes.size)
    }

    @Test
    fun resolveActiveAppearanceThemeOptions_andApplyUpdatesPreferencesCleanly() {
        val parsed = ModulePackageCodec.parsePackageJson(updatedAppearanceJson).getOrThrow()
        val installed = InstalledWorkspaceModule(
            id = "builtin_appearance_theme",
            moduleKey = "builtin_appearance_theme",
            name = parsed.name,
            description = parsed.description,
            version = parsed.version,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = parsed.normalizedJson,
            enabled = true
        )

        val options = ModulePackageCodec.resolveActiveAppearanceThemeOptions(
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = setOf("owner@toko.id"),
            installedModules = listOf(installed),
            catalogModules = emptyList<AppCatalogModule>()
        )

        // 12 built-ins + 10 unique JSON themes = 22
        assertEquals(22, options.size)
        val glassJson = options.first { it.id == "kaca_giok_imperial" }
        val standardJson = options.first { it.id == "standar_gading_klasik" }

        val basePrefs = AppAppearancePreferences()
        val appliedGlass = basePrefs.applyAppearanceThemeOption(glassJson)
        assertEquals("kaca_giok_imperial", appliedGlass.activeCustomThemeId)
        assertEquals(AppThemeMode.GLASS_DARK, appliedGlass.themeMode)
        assertTrue(appliedGlass.blurCardsEnabled)
        assertTrue(glassJson.matchesSelection(appliedGlass))
        assertFalse(standardJson.matchesSelection(appliedGlass))

        val appliedStandard = appliedGlass.applyAppearanceThemeOption(standardJson)
        assertEquals("standar_gading_klasik", appliedStandard.activeCustomThemeId)
        assertEquals(AppThemeMode.LIGHT, appliedStandard.themeMode)
        assertFalse(appliedStandard.blurCardsEnabled)
        assertEquals(0f, appliedStandard.blurRadiusDp, 0.01f)
        assertTrue(standardJson.matchesSelection(appliedStandard))
    }
}
