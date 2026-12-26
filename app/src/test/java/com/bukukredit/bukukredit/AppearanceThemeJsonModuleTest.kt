package com.bukukredit.bukukredit

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.AppAppearancePreferences
import com.bukukredit.bukukredit.data.preferences.AppThemeMode
import com.bukukredit.bukukredit.data.preferences.AppearanceThemeKind
import com.bukukredit.bukukredit.data.preferences.FloatingSurfaceShapePreset
import com.bukukredit.bukukredit.data.preferences.ResolvedAppearanceThemeOption
import com.bukukredit.bukukredit.data.preferences.TopBoundaryShapePreset
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.ui.theme.StudioWallpaperManager
import com.bukukredit.bukukredit.ui.theme.buildReadableMonetPopupColorScheme
import com.bukukredit.bukukredit.ui.theme.resolveMonetPopupTones
import com.bukukredit.bukukredit.ui.theme.resolveThemePopupCornerDp
import com.bukukredit.bukukredit.ui.theme.resolveThemePopupShape
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
        assertEquals(TopBoundaryShapePreset.CAPSULE_ISLAND, basePrefs.topBoundaryShape)
        assertEquals(TopBoundaryShapePreset.CAPSULE_ISLAND, glassJson.customSpec?.topBoundaryShape)

        val appliedGlass = basePrefs.applyAppearanceThemeOption(glassJson)
        assertEquals("kaca_giok_imperial", appliedGlass.activeCustomThemeId)
        assertEquals(AppThemeMode.GLASS_DARK, appliedGlass.themeMode)
        assertEquals(TopBoundaryShapePreset.CAPSULE_ISLAND, appliedGlass.topBoundaryShape)
        assertTrue(appliedGlass.blurCardsEnabled)
        assertTrue(glassJson.matchesSelection(appliedGlass))
        assertFalse(standardJson.matchesSelection(appliedGlass))

        val appliedStandard = appliedGlass.applyAppearanceThemeOption(standardJson)
        assertEquals("standar_gading_klasik", appliedStandard.activeCustomThemeId)
        assertEquals(AppThemeMode.LIGHT, appliedStandard.themeMode)
        assertEquals(TopBoundaryShapePreset.CAPSULE_ISLAND, appliedStandard.topBoundaryShape)
        assertFalse(appliedStandard.blurCardsEnabled)
        assertEquals(0f, appliedStandard.blurRadiusDp, 0.01f)
        assertTrue(standardJson.matchesSelection(appliedStandard))
    }

    @Test
    fun themeStability_backdropGating_darkPolarity_hexOpacity_andCatalogShadowing() {
        val parsed = ModulePackageCodec.parsePackageJson(updatedAppearanceJson).getOrThrow()
        val options = ModulePackageCodec.resolveActiveAppearanceThemeOptions(
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = setOf("owner@toko.id"),
            installedModules = listOf(
                InstalledWorkspaceModule(
                    id = "builtin_appearance_theme",
                    moduleKey = "builtin_appearance_theme",
                    name = parsed.name,
                    description = parsed.description,
                    version = parsed.version,
                    category = AppModuleCategory.FEATURE_TOGGLE.name,
                    packageJson = parsed.normalizedJson,
                    enabled = true
                )
            ),
            catalogModules = emptyList()
        )

        // 1. Default SYSTEM appearance does NOT use Nova Studio wallpaper; built-in GLASS_LIGHT does; Aurora & JSON themes do NOT
        val defaultSystem = AppAppearancePreferences()
        assertFalse(defaultSystem.usesNovaStudioWallpaperBackdrop)
        assertFalse(defaultSystem.hasCustomBackgroundImage)
        assertFalse(defaultSystem.isDarkResolved(systemDark = false))
        assertTrue(defaultSystem.isDarkResolved(systemDark = true))

        val builtInGlassLight = options.first { it.id == AppThemeMode.GLASS_LIGHT.name }
        val defaultGlass = defaultSystem.applyAppearanceThemeOption(builtInGlassLight)
        assertTrue(defaultGlass.usesNovaStudioWallpaperBackdrop)
        assertFalse(defaultGlass.isDarkResolved(systemDark = false))
        assertFalse(defaultGlass.isDarkResolved(systemDark = true))

        val aurora = options.first { it.id == AppThemeMode.AURORA_GLASS.name }
        val auroraPrefs = defaultGlass.applyAppearanceThemeOption(aurora)
        assertFalse(auroraPrefs.usesNovaStudioWallpaperBackdrop)
        assertTrue(auroraPrefs.isDarkResolved(systemDark = false))

        // Gallery background path is independent of Theme Module: switching themes keeps customBackgroundImagePath intact
        // and customBackgroundImagePath never forces usesNovaStudioWallpaperBackdrop on JSON/Standard themes.
        val jsonGlass = options.first { it.id == "kaca_giok_imperial" }
        val jsonGlassPrefs = defaultGlass.copy(customBackgroundImagePath = "/tmp/old_photo.jpg")
            .applyAppearanceThemeOption(jsonGlass)
        assertEquals("/tmp/old_photo.jpg", jsonGlassPrefs.customBackgroundImagePath)
        assertTrue(jsonGlassPrefs.hasCustomBackgroundImage)
        assertFalse(jsonGlassPrefs.usesNovaStudioWallpaperBackdrop)
        assertTrue(jsonGlassPrefs.isDarkResolved(systemDark = false))

        val jsonStandard = options.first { it.id == "standar_gading_klasik" }
        val jsonStandardPrefs = jsonGlassPrefs.applyAppearanceThemeOption(jsonStandard)
        assertEquals("/tmp/old_photo.jpg", jsonStandardPrefs.customBackgroundImagePath)
        assertTrue(jsonStandardPrefs.hasCustomBackgroundImage)
        assertFalse(jsonStandardPrefs.usesNovaStudioWallpaperBackdrop)
        assertFalse(jsonStandardPrefs.isDarkResolved(systemDark = true))

        // 2. toggledDarkMode keeps Standard as Standard even when gallery background is set, and keeps Glass as Glass
        val toggledToDarkStandard = jsonStandardPrefs.toggledDarkMode(true)
        assertEquals(AppThemeMode.DARK, toggledToDarkStandard.themeMode)
        assertEquals("", toggledToDarkStandard.activeCustomThemeId)
        assertEquals("/tmp/old_photo.jpg", toggledToDarkStandard.customBackgroundImagePath)
        assertFalse(toggledToDarkStandard.usesNovaStudioWallpaperBackdrop)

        val galleryPrefs = defaultGlass.copy(
            themeMode = AppThemeMode.GLASS_LIGHT,
            customBackgroundImagePath = "/tmp/custom_wall.jpg"
        )
        val galleryDark = galleryPrefs.toggledDarkMode(true)
        assertEquals(AppThemeMode.GLASS_DARK, galleryDark.themeMode)
        assertEquals("/tmp/custom_wall.jpg", galleryDark.customBackgroundImagePath)
        assertTrue(galleryDark.hasCustomBackgroundImage)
        assertTrue(galleryDark.usesNovaStudioWallpaperBackdrop)

        // 3. Opaque hex color normalization & inferred dark mode when isDark is omitted in JSON
        assertEquals(
            0xFF10B981L,
            com.bukukredit.bukukredit.data.preferences.CustomAppearanceThemeSpec.parseHexColor("#0010B981", 0L)
        )
        val darkNoFlagJson = """
            {
              "schemaVersion": 1,
              "moduleKey": "builtin_appearance_theme",
              "name": "Tema Tes",
              "description": "Tes inferensi gelap",
              "category": "FEATURE_TOGGLE",
              "version": "1.0.0",
              "payload": {
                "featureKey": "APPEARANCE_THEME",
                "defaultEnabled": true,
                "customThemes": [
                  {
                    "id": "tema_gelap_otomatis",
                    "label": "Gelap Otomatis",
                    "kind": "STANDARD",
                    "backgroundHex": "#090B14",
                    "surfaceHex": "#141828"
                  }
                ]
              }
            }
        """.trimIndent()
        val inferredFt = ModulePackageCodec.parsePackageJson(darkNoFlagJson).getOrThrow().payload
            as ModulePackageCodec.ModulePayload.FeatureToggle
        assertTrue(inferredFt.customAppearanceThemes.single().isDark)

        // 4. Disabled installed builtin_appearance_theme shadows catalog module with same key
        val disabledInstalled = InstalledWorkspaceModule(
            id = "builtin_appearance_theme",
            moduleKey = "builtin_appearance_theme",
            name = "Disabled",
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = parsed.normalizedJson,
            enabled = false
        )
        val catalogEntry = AppCatalogModule(
            id = "builtin_appearance_theme",
            moduleKey = "builtin_appearance_theme",
            name = parsed.name,
            category = AppModuleCategory.FEATURE_TOGGLE.name,
            packageJson = parsed.normalizedJson,
            active = true
        )
        val shadowedOptions = ModulePackageCodec.resolveActiveAppearanceThemeOptions(
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = setOf("owner@toko.id"),
            installedModules = listOf(disabledInstalled),
            catalogModules = listOf(catalogEntry)
        )
        assertTrue(shadowedOptions.none { it.isCustomJson })
    }

    @Test
    fun deleteAppearanceThemes_deletesBuiltInAndJsonWithFallbackAndRestore() {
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
        val allOptions = ModulePackageCodec.resolveActiveAppearanceThemeOptions(
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = setOf("owner@toko.id"),
            installedModules = listOf(installed),
            catalogModules = emptyList()
        )
        val jsonGlass = allOptions.first { it.id == "kaca_giok_imperial" }
        val builtInLight = allOptions.first { it.id == AppThemeMode.LIGHT.name }

        // 1. Activate JSON theme, then delete it -> automatically falls back to first remaining theme
        var prefs = AppAppearancePreferences().applyAppearanceThemeOption(jsonGlass)
        prefs = prefs.deleteAppearanceTheme(jsonGlass, allOptions)
        assertTrue("kaca_giok_imperial" in prefs.hiddenThemeIds)
        var visible = prefs.filterVisibleAppearanceThemes(allOptions)
        assertEquals(allOptions.size - 1, visible.size)
        assertTrue(visible.none { it.id == "kaca_giok_imperial" })
        assertTrue(visible.first().matchesSelection(prefs))

        // 2. Delete a built-in theme (LIGHT) as well
        prefs = prefs.deleteAppearanceTheme(builtInLight, allOptions)
        visible = prefs.filterVisibleAppearanceThemes(allOptions)
        assertEquals(allOptions.size - 2, visible.size)
        assertTrue(visible.none { it.id == AppThemeMode.LIGHT.name })

        // 3. Re-importing JSON unhides IDs included in the package, while keeping other deletions intact
        prefs = prefs.unhideAppearanceThemeIds(listOf("kaca_giok_imperial"))
        visible = prefs.filterVisibleAppearanceThemes(allOptions)
        assertTrue(visible.any { it.id == "kaca_giok_imperial" })
        assertTrue(visible.none { it.id == AppThemeMode.LIGHT.name })

        // 4. Deleting ALL remaining themes leaves empty visible list and resets safely to SYSTEM fallback
        for (opt in allOptions) {
            prefs = prefs.deleteAppearanceTheme(opt, allOptions)
        }
        assertTrue(prefs.filterVisibleAppearanceThemes(allOptions).isEmpty())
        assertEquals(AppThemeMode.SYSTEM, prefs.themeMode)
        assertEquals("", prefs.activeCustomThemeId)

        // 5. Restoring brings back all themes
        prefs = prefs.restoreHiddenAppearanceThemes()
        assertEquals(allOptions.size, prefs.filterVisibleAppearanceThemes(allOptions).size)
    }

    @Test
    fun popupThemeIntegration_honorsThemeShapesColorsAndGlassVsStandardPolarity() {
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
            catalogModules = emptyList()
        )

        val chamferTheme = options.first { it.id == "kaca_obsidian_tembaga" }
        val glassPrefs = AppAppearancePreferences().applyAppearanceThemeOption(chamferTheme)
        assertEquals(FloatingSurfaceShapePreset.CUT_CHAMFER, glassPrefs.floatingSurfaceShape)
        assertEquals(18.dp, resolveThemePopupCornerDp(glassPrefs))
        assertTrue(resolveThemePopupShape(glassPrefs) is CutCornerShape)

        val glassTones = resolveMonetPopupTones(glassPrefs, darkColorScheme())
        assertTrue(glassTones.isGlassOrBlur)
        val glassPopupScheme = buildReadableMonetPopupColorScheme(darkColorScheme(), glassPrefs)
        assertTrue(glassPopupScheme.surface.alpha < 0.99f)

        val standardTheme = options.first { it.id == "standar_batik_sogan" }
        val standardPrefs = glassPrefs.applyAppearanceThemeOption(standardTheme)
        assertEquals(FloatingSurfaceShapePreset.FLOATING_TICKET, standardPrefs.floatingSurfaceShape)
        assertTrue(resolveThemePopupShape(standardPrefs) is RoundedCornerShape)

        // Standard theme must stay opaque & non-glass even when popupBlurIntensity is at default 0.65f
        val standardTones = resolveMonetPopupTones(standardPrefs, darkColorScheme())
        assertFalse(standardTones.isGlassOrBlur)
        val standardPopupScheme = buildReadableMonetPopupColorScheme(darkColorScheme(), standardPrefs)
        assertEquals(1f, standardPopupScheme.surface.alpha, 0.001f)

        val lightStandard = options.first { it.id == "standar_gading_klasik" }
        val lightPrefs = standardPrefs.applyAppearanceThemeOption(lightStandard)
        assertFalse(resolveMonetPopupTones(lightPrefs, lightColorScheme()).isGlassOrBlur)
        assertEquals(1f, buildReadableMonetPopupColorScheme(lightColorScheme(), lightPrefs).surface.alpha, 0.001f)
    }

    @Test
    fun saveGalleryBackgroundOnly_readsImageUriAndPreservesActiveTheme() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val sourceFile = File(context.cacheDir, "test_gallery_photo.png")
        val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(34, 139, 94))
        }
        FileOutputStream(sourceFile).use { fos ->
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, fos))
        }
        bmp.recycle()

        val activeThemePrefs = AppAppearancePreferences(
            themeMode = AppThemeMode.DARK,
            activeCustomThemeId = "standar_batik_sogan",
            activeCustomThemeName = "Batik Sogan",
            customPrimaryHex = 0xFFD97706L
        )
        val result = StudioWallpaperManager.saveGalleryBackgroundOnly(
            context = context,
            uri = Uri.fromFile(sourceFile),
            currentAppearance = activeThemePrefs
        )
        assertTrue(result.isSuccess)
        val updated = result.getOrThrow()
        assertTrue(updated.hasCustomBackgroundImage)
        assertTrue(File(updated.customBackgroundImagePath).exists())
        assertTrue(File(updated.customBackgroundImagePath).length() > 0L)
        assertEquals(AppThemeMode.DARK, updated.themeMode)
        assertEquals("standar_batik_sogan", updated.activeCustomThemeId)
        assertEquals(0xFFD97706L, updated.customPrimaryHex)

        val loaded = StudioWallpaperManager.loadBackdropState(
            customImagePath = updated.customBackgroundImagePath,
            isDark = true
        )
        assertTrue(loaded.isCustomPhoto)
        assertNotNull(loaded.sharpWallpaper)
        assertNotNull(loaded.blurredWallpaper)

        // Replacing with a larger image (>1440px) via content:// URI downscales cleanly and deletes old wallpaper
        val largeBytes = java.io.ByteArrayOutputStream().use { baos ->
            val bigBmp = Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888).apply {
                eraseColor(AndroidColor.rgb(24, 90, 180))
            }
            assertTrue(bigBmp.compress(Bitmap.CompressFormat.JPEG, 90, baos))
            bigBmp.recycle()
            baos.toByteArray()
        }
        val contentUri = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/1001")
        org.robolectric.Shadows.shadowOf(context.contentResolver)
            .registerInputStream(contentUri, java.io.ByteArrayInputStream(largeBytes))

        val firstPath = updated.customBackgroundImagePath
        val replacedResult = StudioWallpaperManager.saveGalleryBackgroundOnly(
            context = context,
            uri = contentUri,
            currentAppearance = updated
        )
        assertTrue("Expected content:// photo picker URI to succeed: ${replacedResult.exceptionOrNull()}", replacedResult.isSuccess)
        val replaced = replacedResult.getOrThrow()
        assertTrue(replaced.customBackgroundImagePath != firstPath)
        assertTrue(File(replaced.customBackgroundImagePath).exists())
        assertFalse("Old wallpaper should be cleaned up after replacement", File(firstPath).exists())
        val decodedReplaced = android.graphics.BitmapFactory.decodeFile(replaced.customBackgroundImagePath)
        assertNotNull(decodedReplaced)
        assertTrue(maxOf(decodedReplaced.width, decodedReplaced.height) <= 1440)
        decodedReplaced.recycle()

        // Unreadable URI must fail cleanly with diagnostic detail and NOT delete existing saved wallpaper
        val brokenUri = Uri.parse("content://com.bukukredit.test.broken/missing/999")
        val failedResult = StudioWallpaperManager.saveGalleryBackgroundOnly(
            context = context,
            uri = brokenUri,
            currentAppearance = replaced
        )
        assertTrue(failedResult.isFailure)
        assertTrue(File(replaced.customBackgroundImagePath).exists())
    }
}
