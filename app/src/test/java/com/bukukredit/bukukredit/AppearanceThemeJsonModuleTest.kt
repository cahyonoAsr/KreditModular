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

    @Test
    fun appearanceThemeJson_fiftyUniqueThemesParsesWithinSizeLimit() {
        val fiftyThemesJson = """
            {
              "schemaVersion": 1,
              "moduleKey": "builtin_appearance_theme",
              "name": "Tema Kaca Kristal & Mode Malam",
              "description": "Pilih 50 tema kaca & standar unik, Mode Malam & reset tampilan kaca kristal. (Semua Akun)",
              "category": "FEATURE_TOGGLE",
              "version": "2.0.0",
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
                  {"id":"kaca_giok_imperial","label":"Kaca Giok Imperial","subtitle":"Kaca giok zamrud gelap dengan kilau emas lembut","kind":"GLASS","isDark":true,"primaryHex":"#10B981","secondaryHex":"#F59E0B","tertiaryHex":"#34D399","backgroundHex":"#051B16","surfaceHex":"#0B2E25","glassMaterialStyle":"ICE_CRYSTAL","backdropStyle":"MOUNTAIN_SPRING_MIST","blurRadiusDp":26,"glassSurfaceAlpha":0.58,"glassBorderAlpha":0.36,"cornerStyle":"PILL","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_koral_laguna","label":"Kaca Koral Laguna","subtitle":"Kaca cerah bernuansa koral tropis & pirus pantai","kind":"GLASS","isDark":false,"primaryHex":"#0D9488","secondaryHex":"#F97316","tertiaryHex":"#06B6D4","backgroundHex":"#E6FAF8","surfaceHex":"#F2FEFC","glassMaterialStyle":"GLOSSY_SHEEN","backdropStyle":"WATER_RIPPLE_BLUR","blurRadiusDp":24,"glassSurfaceAlpha":0.66,"glassBorderAlpha":0.34,"cornerStyle":"ROUNDED","floatingShape":"PETAL_BLOOM","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_obsidian_tembaga","label":"Kaca Obsidian Tembaga","subtitle":"Kaca gelap mewah berbingkai aksen tembaga hangat","kind":"GLASS","isDark":true,"primaryHex":"#E07A5F","secondaryHex":"#F2CC8F","tertiaryHex":"#81B29A","backgroundHex":"#141115","surfaceHex":"#221C24","glassMaterialStyle":"SATIN_MATTE","backdropStyle":"OBSIDIAN_BLACK_ROSE","blurRadiusDp":30,"glassSurfaceAlpha":0.62,"glassBorderAlpha":0.38,"cornerStyle":"ROUNDED","floatingShape":"CUT_CHAMFER","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_sakura_salju","label":"Kaca Sakura Salju","subtitle":"Kaca embun cerah pastel sakura dan biru langit pagi","kind":"GLASS","isDark":false,"primaryHex":"#DB2777","secondaryHex":"#0284C7","tertiaryHex":"#A855F7","backgroundHex":"#FDF2F8","surfaceHex":"#FFF8FC","glassMaterialStyle":"PRISMATIC","backdropStyle":"TRANSLUCENT_BLOOM_BLUR","blurRadiusDp":22,"glassSurfaceAlpha":0.68,"glassBorderAlpha":0.35,"cornerStyle":"PILL","floatingShape":"CAPSULE_PILL","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_indigo_galaksi","label":"Kaca Indigo Galaksi","subtitle":"Kaca kosmik biru nila dalam dengan kilau bintang violet","kind":"GLASS","isDark":true,"primaryHex":"#6366F1","secondaryHex":"#22D3EE","tertiaryHex":"#C084FC","backgroundHex":"#090B1A","surfaceHex":"#131736","glassMaterialStyle":"LIQUID_CRYSTAL_OPTIC","backdropStyle":"LIQUID_CRYSTAL_GLASS","blurRadiusDp":32,"glassSurfaceAlpha":0.54,"glassBorderAlpha":0.42,"cornerStyle":"PILL","floatingShape":"LEAF_ASYMMETRIC","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_safir_samudra","label":"Kaca Safir Samudra","subtitle":"Kaca biru safir dalam dengan pantulan laut tenang","kind":"GLASS","isDark":true,"primaryHex":"#3B82F6","secondaryHex":"#38BDF8","tertiaryHex":"#60A5FA","backgroundHex":"#071226","surfaceHex":"#102344","glassMaterialStyle":"LIQUID_WATER_GLASS","backdropStyle":"WATER_RIPPLE_BLUR","blurRadiusDp":28,"glassSurfaceAlpha":0.58,"glassBorderAlpha":0.38,"cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_embun_mint","label":"Kaca Embun Mint","subtitle":"Kaca segar hijau mint lembut dan daun kayu putih","kind":"GLASS","isDark":false,"primaryHex":"#059669","secondaryHex":"#14B8A6","tertiaryHex":"#10B981","backgroundHex":"#ECFDF5","surfaceHex":"#F6FFFB","glassMaterialStyle":"MOUNTAIN_SPRING_GLASS","backdropStyle":"LEAF_CANOPY_MIST","blurRadiusDp":24,"glassSurfaceAlpha":0.66,"glassBorderAlpha":0.34,"cornerStyle":"PILL","floatingShape":"LEAF_ASYMMETRIC","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_amber_senja","label":"Kaca Amber Senja","subtitle":"Kaca gelap keemasan bernuansa cahaya matahari terbenam","kind":"GLASS","isDark":true,"primaryHex":"#F59E0B","secondaryHex":"#FB923C","tertiaryHex":"#FDE047","backgroundHex":"#1A1207","surfaceHex":"#2B1E0D","glassMaterialStyle":"HARMONY_OS_FROST","backdropStyle":"HYPER_OS_PRISM_GLOW","blurRadiusDp":26,"glassSurfaceAlpha":0.60,"glassBorderAlpha":0.36,"cornerStyle":"ROUNDED","floatingShape":"FLOATING_TICKET","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_lavender_awan","label":"Kaca Lavender Awan","subtitle":"Kaca awan sutra pastel ungu lavender yang menenangkan","kind":"GLASS","isDark":false,"primaryHex":"#7C3AED","secondaryHex":"#EC4899","tertiaryHex":"#8B5CF6","backgroundHex":"#F5F3FF","surfaceHex":"#FAF8FF","glassMaterialStyle":"CLOUD_VEIL_BLUR","backdropStyle":"CLOUD_DREAM_BLUR","blurRadiusDp":25,"glassSurfaceAlpha":0.67,"glassBorderAlpha":0.33,"cornerStyle":"PILL","floatingShape":"PETAL_BLOOM","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_rubi_beludru","label":"Kaca Rubi Beludru","subtitle":"Kaca merah rubi pekat dengan gradasi kelopak mawar","kind":"GLASS","isDark":true,"primaryHex":"#F43F5E","secondaryHex":"#FB7185","tertiaryHex":"#FDA4AF","backgroundHex":"#1B0910","surfaceHex":"#2E111D","glassMaterialStyle":"IPHONE_VIBRANCY","backdropStyle":"VELVET_RED_ROSE","blurRadiusDp":28,"glassSurfaceAlpha":0.59,"glassBorderAlpha":0.39,"cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_mutiara_salju","label":"Kaca Mutiara Salju","subtitle":"Kaca putih mutiara sejuk dengan refleksi perak bersih","kind":"GLASS","isDark":false,"primaryHex":"#475569","secondaryHex":"#0EA5E9","tertiaryHex":"#64748B","backgroundHex":"#F1F5F9","surfaceHex":"#FAFCFF","glassMaterialStyle":"WINDOWS_11_ACRYLIC","backdropStyle":"PEARL_WHITE_ROSE","blurRadiusDp":22,"glassSurfaceAlpha":0.70,"glassBorderAlpha":0.34,"cornerStyle":"ROUNDED","floatingShape":"STANDARD_ROUNDED","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_pirus_tropis","label":"Kaca Pirus Tropis","subtitle":"Kaca malam biru pirus berkilau dengan aksen akuamarin","kind":"GLASS","isDark":true,"primaryHex":"#06B6D4","secondaryHex":"#2DD4BF","tertiaryHex":"#38BDF8","backgroundHex":"#061A21","surfaceHex":"#0E2D38","glassMaterialStyle":"ULTRA_TRANSPARENT_GLASS","backdropStyle":"CRYSTAL_TRANSPARENT_REFRACT","blurRadiusDp":30,"glassSurfaceAlpha":0.55,"glassBorderAlpha":0.40,"cornerStyle":"PILL","floatingShape":"CAPSULE_PILL","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_persik_pagi","label":"Kaca Persik Pagi","subtitle":"Kaca cerah warna persik dan aprikot lembut","kind":"GLASS","isDark":false,"primaryHex":"#EA580C","secondaryHex":"#F59E0B","tertiaryHex":"#FB7185","backgroundHex":"#FFF3EB","surfaceHex":"#FFF9F5","glassMaterialStyle":"FROSTED_TRANSLUCENT_GLASS","backdropStyle":"TULIP_GARDEN_WASH","blurRadiusDp":23,"glassSurfaceAlpha":0.68,"glassBorderAlpha":0.32,"cornerStyle":"PILL","floatingShape":"PETAL_BLOOM","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_ametis_malam","label":"Kaca Ametis Malam","subtitle":"Kaca kristal batu ametis ungu gelap elegan","kind":"GLASS","isDark":true,"primaryHex":"#A855F7","secondaryHex":"#E879F9","tertiaryHex":"#818CF8","backgroundHex":"#130A21","surfaceHex":"#211238","glassMaterialStyle":"PRISMATIC","backdropStyle":"SOFT_BLUR_MIST","blurRadiusDp":29,"glassSurfaceAlpha":0.57,"glassBorderAlpha":0.39,"cornerStyle":"ROUNDED","floatingShape":"CUT_CHAMFER","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_langit_cerah","label":"Kaca Langit Cerah","subtitle":"Kaca bening biru langit jernih ala tampilan modern","kind":"GLASS","isDark":false,"primaryHex":"#0284C7","secondaryHex":"#2563EB","tertiaryHex":"#38BDF8","backgroundHex":"#EBF7FF","surfaceHex":"#F6FBFF","glassMaterialStyle":"CLEAR_TUMBLER_LENS","backdropStyle":"CRYSTAL_GLASS_CLEAR","blurRadiusDp":24,"glassSurfaceAlpha":0.66,"glassBorderAlpha":0.35,"cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_perunggu_klasik","label":"Kaca Perunggu Klasik","subtitle":"Kaca gelap hangat warna perunggu antik & krem emas","kind":"GLASS","isDark":true,"primaryHex":"#D97706","secondaryHex":"#CA8A04","tertiaryHex":"#F59E0B","backgroundHex":"#18130E","surfaceHex":"#292018","glassMaterialStyle":"SATIN_MATTE","backdropStyle":"MILKY_CREAM_FROST","blurRadiusDp":26,"glassSurfaceAlpha":0.61,"glassBorderAlpha":0.36,"cornerStyle":"ROUNDED","floatingShape":"FLOATING_TICKET","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_limau_embun","label":"Kaca Limau Embun","subtitle":"Kaca cerah hijau limau segar dengan aksen zamrud","kind":"GLASS","isDark":false,"primaryHex":"#65A30D","secondaryHex":"#16A34A","tertiaryHex":"#0D9488","backgroundHex":"#F4FCEB","surfaceHex":"#FAFFF5","glassMaterialStyle":"GLOSSY_SHEEN","backdropStyle":"LEAF_CANOPY_MIST","blurRadiusDp":22,"glassSurfaceAlpha":0.68,"glassBorderAlpha":0.33,"cornerStyle":"PILL","floatingShape":"LEAF_ASYMMETRIC","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_kobal_utara","label":"Kaca Kobal Utara","subtitle":"Kaca biru kobal dingin dengan garis presisi tajam","kind":"GLASS","isDark":true,"primaryHex":"#2563EB","secondaryHex":"#06B6D4","tertiaryHex":"#60A5FA","backgroundHex":"#091020","surfaceHex":"#13203B","glassMaterialStyle":"WINDOWS_11_ACRYLIC","backdropStyle":"IOS_VIBRANCY_MESH","blurRadiusDp":28,"glassSurfaceAlpha":0.59,"glassBorderAlpha":0.38,"cornerStyle":"SHARP","floatingShape":"CRISP_TECH","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_mawar_kuarsa","label":"Kaca Mawar Kuarsa","subtitle":"Kaca kuarsa merah muda lembut berbalut kilau kaca","kind":"GLASS","isDark":false,"primaryHex":"#E11D48","secondaryHex":"#F472B6","tertiaryHex":"#FB7185","backgroundHex":"#FFF0F3","surfaceHex":"#FFF7F9","glassMaterialStyle":"IPHONE_VIBRANCY","backdropStyle":"CRIMSON_APPLE_GLOW","blurRadiusDp":24,"glassSurfaceAlpha":0.67,"glassBorderAlpha":0.34,"cornerStyle":"PILL","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_malakit_rimba","label":"Kaca Malakit Rimba","subtitle":"Kaca batu malakit hijau pekat dan kabut pegunungan","kind":"GLASS","isDark":true,"primaryHex":"#22C55E","secondaryHex":"#10B981","tertiaryHex":"#86EFAC","backgroundHex":"#061910","surfaceHex":"#0E2D1E","glassMaterialStyle":"MOUNTAIN_SPRING_GLASS","backdropStyle":"MOUNTAIN_SPRING_MIST","blurRadiusDp":27,"glassSurfaceAlpha":0.58,"glassBorderAlpha":0.37,"cornerStyle":"ROUNDED","floatingShape":"LEAF_ASYMMETRIC","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_madu_kristal","label":"Kaca Madu Kristal","subtitle":"Kaca terang bernuansa madu keemasan yang hangat","kind":"GLASS","isDark":false,"primaryHex":"#B45309","secondaryHex":"#D97706","tertiaryHex":"#0F766E","backgroundHex":"#FEF9EC","surfaceHex":"#FFFDF7","glassMaterialStyle":"ICE_CRYSTAL","backdropStyle":"MILKY_CREAM_FROST","blurRadiusDp":23,"glassSurfaceAlpha":0.69,"glassBorderAlpha":0.34,"cornerStyle":"ROUNDED","floatingShape":"STANDARD_ROUNDED","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_plum_velvet","label":"Kaca Plum Velvet","subtitle":"Kaca gelap buah plum mewah dengan aksen magenta","kind":"GLASS","isDark":true,"primaryHex":"#D946EF","secondaryHex":"#A855F7","tertiaryHex":"#F472B6","backgroundHex":"#190A1E","surfaceHex":"#2B1233","glassMaterialStyle":"CLOUD_VEIL_BLUR","backdropStyle":"OBSIDIAN_BLACK_ROSE","blurRadiusDp":30,"glassSurfaceAlpha":0.56,"glassBorderAlpha":0.40,"cornerStyle":"PILL","floatingShape":"PETAL_BLOOM","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_es_arktik","label":"Kaca Es Arktik","subtitle":"Kaca gletser biru es dingin yang sangat jernih","kind":"GLASS","isDark":false,"primaryHex":"#0891B2","secondaryHex":"#0284C7","tertiaryHex":"#6366F1","backgroundHex":"#ECFEFF","surfaceHex":"#F5FEFF","glassMaterialStyle":"LIQUID_CRYSTAL_OPTIC","backdropStyle":"CRYSTAL_GLASS_CLEAR","blurRadiusDp":25,"glassSurfaceAlpha":0.65,"glassBorderAlpha":0.36,"cornerStyle":"SHARP","floatingShape":"CUT_CHAMFER","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_grafit_titanium","label":"Kaca Grafit Titanium","subtitle":"Kaca asap abu titanium modern untuk fokus kerja","kind":"GLASS","isDark":true,"primaryHex":"#94A3B8","secondaryHex":"#38BDF8","tertiaryHex":"#CBD5E1","backgroundHex":"#0F1318","surfaceHex":"#1C222B","glassMaterialStyle":"HARMONY_OS_FROST","backdropStyle":"ONE_UI_SILK_GRADIENT","blurRadiusDp":28,"glassSurfaceAlpha":0.60,"glassBorderAlpha":0.36,"cornerStyle":"SHARP","floatingShape":"CRISP_TECH","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"kaca_opal_pelangi","label":"Kaca Opal Pelangi","subtitle":"Kaca opal cerah berkilau spektrum warna lembut","kind":"GLASS","isDark":false,"primaryHex":"#9333EA","secondaryHex":"#06B6D4","tertiaryHex":"#EC4899","backgroundHex":"#F8F4FF","surfaceHex":"#FCF9FF","glassMaterialStyle":"PRISMATIC","backdropStyle":"RAINBOW_SPECTRUM_GLASS","blurRadiusDp":26,"glassSurfaceAlpha":0.66,"glassBorderAlpha":0.37,"cornerStyle":"PILL","floatingShape":"CAPSULE_PILL","topBoundaryShape":"CAPSULE_ISLAND","badge":"KACA JSON"},
                  {"id":"standar_gading_klasik","label":"Gading Klasik","subtitle":"Tampilan standar terang bersih bernuansa gading & biru batu","kind":"STANDARD","isDark":false,"primaryHex":"#1E40AF","secondaryHex":"#B45309","tertiaryHex":"#0F766E","backgroundHex":"#F8F6F0","surfaceHex":"#FFFFFF","cornerStyle":"ROUNDED","floatingShape":"STANDARD_ROUNDED","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_terakota_hangat","label":"Terakota Hangat","subtitle":"Tema standar cerah membumi dengan aksen tanah liat & zaitun","kind":"STANDARD","isDark":false,"primaryHex":"#C2410C","secondaryHex":"#4D7C0F","tertiaryHex":"#0369A1","backgroundHex":"#FBF4EE","surfaceHex":"#FFFDFB","cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_batik_sogan","label":"Batik Sogan","subtitle":"Nuansa standar gelap elegan coklat sogan dan keemasan","kind":"STANDARD","isDark":true,"primaryHex":"#D97706","secondaryHex":"#10B981","tertiaryHex":"#F59E0B","backgroundHex":"#16110D","surfaceHex":"#231B15","cornerStyle":"ROUNDED","floatingShape":"FLOATING_TICKET","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_baja_nordik","label":"Baja Nordik","subtitle":"Tema standar terang minimalis abu biru dingin dan kontras tinggi","kind":"STANDARD","isDark":false,"primaryHex":"#334155","secondaryHex":"#0284C7","tertiaryHex":"#059669","backgroundHex":"#EEF2F6","surfaceHex":"#F9FBFD","cornerStyle":"SHARP","floatingShape":"CRISP_TECH","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_karbon_delima","label":"Karbon Delima","subtitle":"Tampilan standar gelap tegas hitam karbon dengan aksen delima","kind":"STANDARD","isDark":true,"primaryHex":"#E11D48","secondaryHex":"#FB923C","tertiaryHex":"#38BDF8","backgroundHex":"#111216","surfaceHex":"#1B1D24","cornerStyle":"SHARP","floatingShape":"CUT_CHAMFER","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_matcha_tenang","label":"Matcha Tenang","subtitle":"Hijau teh matcha lembut untuk kenyamanan mata seharian","kind":"STANDARD","isDark":false,"primaryHex":"#3F6212","secondaryHex":"#0D9488","tertiaryHex":"#A16207","backgroundHex":"#F3F7EE","surfaceHex":"#FAFDF7","cornerStyle":"ROUNDED","floatingShape":"LEAF_ASYMMETRIC","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_kopi_espresso","label":"Kopi Espresso","subtitle":"Tema gelap coklat kopi sangrai pekat dengan aksen karamel","kind":"STANDARD","isDark":true,"primaryHex":"#EA580C","secondaryHex":"#F59E0B","tertiaryHex":"#A3E635","backgroundHex":"#140E0B","surfaceHex":"#221914","cornerStyle":"ROUNDED","floatingShape":"STANDARD_ROUNDED","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_biru_bahari","label":"Biru Bahari","subtitle":"Tampilan cerah profesional biru laut dan hijau toska","kind":"STANDARD","isDark":false,"primaryHex":"#0369A1","secondaryHex":"#0F766E","tertiaryHex":"#1D4ED8","backgroundHex":"#EDF5FA","surfaceHex":"#F9FCFF","cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_emas_keraton","label":"Emas Keraton","subtitle":"Gelap hijau keraton berkelas dengan sorotan emas","kind":"STANDARD","isDark":true,"primaryHex":"#EAB308","secondaryHex":"#10B981","tertiaryHex":"#FDE047","backgroundHex":"#0B1512","surfaceHex":"#152621","cornerStyle":"ROUNDED","floatingShape":"CUT_CHAMFER","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_pasir_gurun","label":"Pasir Gurun","subtitle":"Warna krem pasir hangat dengan kontras coklat kayu manis","kind":"STANDARD","isDark":false,"primaryHex":"#9A3412","secondaryHex":"#B45309","tertiaryHex":"#15803D","backgroundHex":"#F7EFE4","surfaceHex":"#FFFBF5","cornerStyle":"PILL","floatingShape":"FLOATING_TICKET","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_nila_tengah_malam","label":"Nila Tengah Malam","subtitle":"Gelap biru nila tenang dengan teks sangat terbaca","kind":"STANDARD","isDark":true,"primaryHex":"#818CF8","secondaryHex":"#38BDF8","tertiaryHex":"#34D399","backgroundHex":"#0C0E1F","surfaceHex":"#171B36","cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_daun_pandan","label":"Daun Pandan","subtitle":"Hijau pandan cerah alami yang segar dan ramah kasir","kind":"STANDARD","isDark":false,"primaryHex":"#15803D","secondaryHex":"#059669","tertiaryHex":"#CA8A04","backgroundHex":"#EDF8F0","surfaceHex":"#F8FEFA","cornerStyle":"PILL","floatingShape":"LEAF_ASYMMETRIC","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_merah_bata","label":"Merah Bata","subtitle":"Gelap merah marun bata hangat dengan aksen keemasan","kind":"STANDARD","isDark":true,"primaryHex":"#F97316","secondaryHex":"#FB7185","tertiaryHex":"#FACC15","backgroundHex":"#190D0D","surfaceHex":"#291616","cornerStyle":"ROUNDED","floatingShape":"STANDARD_ROUNDED","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_awan_perak","label":"Awan Perak","subtitle":"Putih perak bersih minimalis bergaya korporat modern","kind":"STANDARD","isDark":false,"primaryHex":"#2563EB","secondaryHex":"#4F46E5","tertiaryHex":"#0891B2","backgroundHex":"#F2F4F8","surfaceHex":"#FFFFFF","cornerStyle":"SHARP","floatingShape":"CRISP_TECH","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_pinus_gelap","label":"Pinus Gelap","subtitle":"Hijau pinus pekat elegan dengan aksen daun muda","kind":"STANDARD","isDark":true,"primaryHex":"#22C55E","secondaryHex":"#2DD4BF","tertiaryHex":"#A3E635","backgroundHex":"#09140E","surfaceHex":"#13261C","cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_bunga_melati","label":"Bunga Melati","subtitle":"Putih melati lembut berpadu aksen hijau zamrud tenang","kind":"STANDARD","isDark":false,"primaryHex":"#0F766E","secondaryHex":"#D97706","tertiaryHex":"#0284C7","backgroundHex":"#F6F7F2","surfaceHex":"#FFFFFC","cornerStyle":"PILL","floatingShape":"PETAL_BLOOM","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_ungu_galaksi","label":"Ungu Galaksi","subtitle":"Gelap ungu antariksa dengan sorotan lilac cerah","kind":"STANDARD","isDark":true,"primaryHex":"#C084FC","secondaryHex":"#F472B6","tertiaryHex":"#38BDF8","backgroundHex":"#120B1F","surfaceHex":"#201436","cornerStyle":"PILL","floatingShape":"CAPSULE_PILL","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_jeruk_bali","label":"Jeruk Bali","subtitle":"Tampilan terang energik warna koral jeruk bali & sitrus","kind":"STANDARD","isDark":false,"primaryHex":"#E11D48","secondaryHex":"#EA580C","tertiaryHex":"#0D9488","backgroundHex":"#FFF2F0","surfaceHex":"#FFF9F8","cornerStyle":"PILL","floatingShape":"PETAL_BLOOM","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_batu_basalt","label":"Batu Basalt","subtitle":"Abu gelap vulkanik basalt dengan aksen cyan tajam","kind":"STANDARD","isDark":true,"primaryHex":"#22D3EE","secondaryHex":"#60A5FA","tertiaryHex":"#34D399","backgroundHex":"#101418","surfaceHex":"#1B2229","cornerStyle":"SHARP","floatingShape":"CRISP_TECH","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_biru_porselen","label":"Biru Porselen","subtitle":"Putih porselen cerah dengan aksen biru klasik","kind":"STANDARD","isDark":false,"primaryHex":"#1D4ED8","secondaryHex":"#0369A1","tertiaryHex":"#7C3AED","backgroundHex":"#F0F4FC","surfaceHex":"#FFFFFF","cornerStyle":"ROUNDED","floatingShape":"STANDARD_ROUNDED","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_zaitun_malam","label":"Zaitun Malam","subtitle":"Gelap hijau zaitun kalem dengan aksen oker hangat","kind":"STANDARD","isDark":true,"primaryHex":"#A3E635","secondaryHex":"#FBBF24","tertiaryHex":"#2DD4BF","backgroundHex":"#11150C","surfaceHex":"#1D2415","cornerStyle":"ROUNDED","floatingShape":"FLOATING_TICKET","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_moka_susu","label":"Moka Susu","subtitle":"Nuansa latte krem lembut dan coklat moka klasik","kind":"STANDARD","isDark":false,"primaryHex":"#78350F","secondaryHex":"#B45309","tertiaryHex":"#0F766E","backgroundHex":"#F5EFEA","surfaceHex":"#FDFBF9","cornerStyle":"ROUNDED","floatingShape":"SOFT_SQUIRCLE","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_toska_laut_dalam","label":"Toska Laut Dalam","subtitle":"Gelap biru toska palung laut dengan kilau buih cerah","kind":"STANDARD","isDark":true,"primaryHex":"#14B8A6","secondaryHex":"#38BDF8","tertiaryHex":"#4ADE80","backgroundHex":"#07171A","surfaceHex":"#102A2F","cornerStyle":"ROUNDED","floatingShape":"CUT_CHAMFER","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_anggrek_pastel","label":"Anggrek Pastel","subtitle":"Tampilan cerah bunga anggrek ungu muda yang halus","kind":"STANDARD","isDark":false,"primaryHex":"#7E22CE","secondaryHex":"#DB2777","tertiaryHex":"#2563EB","backgroundHex":"#F7F1FC","surfaceHex":"#FDFAFF","cornerStyle":"PILL","floatingShape":"CAPSULE_PILL","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"},
                  {"id":"standar_hitam_safir","label":"Hitam Safir","subtitle":"Gelap pekat safir obsidian dengan biru elektrik tegas","kind":"STANDARD","isDark":true,"primaryHex":"#3B82F6","secondaryHex":"#22D3EE","tertiaryHex":"#A78BFA","backgroundHex":"#080C16","surfaceHex":"#121A2E","cornerStyle":"SHARP","floatingShape":"CUT_CHAMFER","topBoundaryShape":"CAPSULE_ISLAND","badge":"STANDAR JSON"}
                ]
              }
            }
        """.trimIndent()

        val rawBytes = fiftyThemesJson.toByteArray(Charsets.UTF_8).size
        assertTrue("Raw 50-theme JSON ($rawBytes bytes) must fit within 64 KB", rawBytes <= ModulePackageCodec.MAX_PACKAGE_BYTES)

        val parsed = ModulePackageCodec.parsePackageJson(fiftyThemesJson).getOrThrow()
        val normBytes = parsed.normalizedJson.toByteArray(Charsets.UTF_8).size
        assertTrue("Normalized 50-theme JSON ($normBytes bytes) must fit within 64 KB", normBytes <= ModulePackageCodec.MAX_PACKAGE_BYTES)

        val ft = parsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals(BuiltInFeatureModule.APPEARANCE_THEME, ft.feature)
        assertEquals(50, ft.customAppearanceThemes.size)
        assertEquals(25, ft.customAppearanceThemes.count { it.kind == AppearanceThemeKind.GLASS })
        assertEquals(25, ft.customAppearanceThemes.count { it.kind == AppearanceThemeKind.STANDARD })

        val builtInLabels = ResolvedAppearanceThemeOption.builtInDefaults().map { it.label.trim().lowercase() }.toSet()
        val builtInIds = ResolvedAppearanceThemeOption.builtInDefaults().map { it.id.trim().lowercase() }.toSet()
        assertEquals(50, ft.customAppearanceThemes.map { it.id.lowercase() }.toSet().size)
        assertEquals(50, ft.customAppearanceThemes.map { it.label.trim().lowercase() }.toSet().size)
        assertTrue(ft.customAppearanceThemes.none { it.id.lowercase() in builtInIds })
        assertTrue(ft.customAppearanceThemes.none { it.label.trim().lowercase() in builtInLabels })

        val reparsed = ModulePackageCodec.parsePackageJson(parsed.normalizedJson).getOrThrow()
        val reparsedFt = reparsed.payload as ModulePackageCodec.ModulePayload.FeatureToggle
        assertEquals(50, reparsedFt.customAppearanceThemes.size)
    }
}
