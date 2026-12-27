package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.preferences.AppAppearancePreferences
import com.bukukredit.bukukredit.data.preferences.AppColorPalette
import com.bukukredit.bukukredit.data.preferences.AppNuanceStyle
import com.bukukredit.bukukredit.data.preferences.AppThemeMode
import com.bukukredit.bukukredit.data.preferences.GlassMaterialStyle
import com.bukukredit.bukukredit.ui.components.LiquidGlassTabMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassNuanceTest {

    @Test
    fun applyNuanceStyle_switchesToLiquidGlassAndHidesBottomDock() {
        val baseLight = AppAppearancePreferences(themeMode = AppThemeMode.GLASS_LIGHT)
        val liquidLight = baseLight.applyNuanceStyle(AppNuanceStyle.LIQUID_GLASS)

        assertEquals(AppNuanceStyle.LIQUID_GLASS, liquidLight.nuanceStyle)
        assertEquals(AppThemeMode.GLASS_LIGHT, liquidLight.themeMode)
        assertEquals(AppColorPalette.LIQUID_CRYSTAL, liquidLight.colorPalette)
        assertEquals(GlassMaterialStyle.FROSTED_TRANSLUCENT_GLASS, liquidLight.glassMaterialStyle)
        assertTrue(liquidLight.blurCardsEnabled)
        assertTrue(liquidLight.blurNavBarEnabled)
        assertTrue(liquidLight.hideBottomNavBar)

        val baseDark = AppAppearancePreferences(themeMode = AppThemeMode.GLASS_DARK)
        val liquidDark = baseDark.applyNuanceStyle(AppNuanceStyle.LIQUID_GLASS)
        assertEquals(AppNuanceStyle.LIQUID_GLASS, liquidDark.nuanceStyle)
        assertEquals(AppThemeMode.GLASS_DARK, liquidDark.themeMode)
        assertTrue(liquidDark.hideBottomNavBar)
    }

    @Test
    fun applyNuanceStyle_restoresBottomDockWhenLeavingLiquidGlass() {
        val liquid = AppAppearancePreferences().applyNuanceStyle(AppNuanceStyle.LIQUID_GLASS)
        assertTrue(liquid.hideBottomNavBar)

        val backToNova = liquid.applyNuanceStyle(AppNuanceStyle.NOVA_STUDIO)
        assertEquals(AppNuanceStyle.NOVA_STUDIO, backToNova.nuanceStyle)
        assertFalse(backToNova.hideBottomNavBar)

        val backToRegent = liquid.applyNuanceStyle(AppNuanceStyle.REGENT_GLASS_SIDEBAR)
        assertEquals(AppNuanceStyle.REGENT_GLASS_SIDEBAR, backToRegent.nuanceStyle)
        assertFalse(backToRegent.hideBottomNavBar)
    }

    @Test
    fun applyNuanceStyle_preservesCustomGalleryBackdropForLiquidGlass() {
        val customPhoto = AppAppearancePreferences(
            themeMode = AppThemeMode.GLASS_DARK,
            colorPalette = AppColorPalette.CUSTOM,
            customBackgroundImagePath = "/data/user/0/custom_bg/ocean.jpg"
        )
        val liquidCustom = customPhoto.applyNuanceStyle(AppNuanceStyle.LIQUID_GLASS)

        assertEquals(AppNuanceStyle.LIQUID_GLASS, liquidCustom.nuanceStyle)
        assertEquals(AppColorPalette.CUSTOM, liquidCustom.colorPalette)
        assertEquals("/data/user/0/custom_bg/ocean.jpg", liquidCustom.customBackgroundImagePath)
        assertTrue(liquidCustom.hideBottomNavBar)
    }

    @Test
    fun liquidGlassTabMath_clampsIndexFractionAndElasticStretchCorrectly() {
        // 5 tabs over 500px -> 100px per slot
        assertEquals(0, LiquidGlassTabMath.clampedIndexForPosition(-25f, 500f, 5))
        assertEquals(0, LiquidGlassTabMath.clampedIndexForPosition(10f, 500f, 5))
        assertEquals(2, LiquidGlassTabMath.clampedIndexForPosition(250f, 500f, 5))
        assertEquals(4, LiquidGlassTabMath.clampedIndexForPosition(495f, 500f, 5))
        assertEquals(4, LiquidGlassTabMath.clampedIndexForPosition(999f, 500f, 5))

        // Fraction centered on slot centers (50, 150, 250, 350, 450)
        assertEquals(0f, LiquidGlassTabMath.clampedFractionForPosition(50f, 500f, 5), 0.001f)
        assertEquals(2f, LiquidGlassTabMath.clampedFractionForPosition(250f, 500f, 5), 0.001f)
        assertEquals(2.5f, LiquidGlassTabMath.clampedFractionForPosition(300f, 500f, 5), 0.001f)
        assertEquals(4f, LiquidGlassTabMath.clampedFractionForPosition(500f, 500f, 5), 0.001f)

        // Elastic droplet stretch bounds
        assertEquals(1f, LiquidGlassTabMath.elasticStretchScaleX(0f), 0.001f)
        assertEquals(1f, LiquidGlassTabMath.elasticStretchScaleY(0f), 0.001f)
        assertTrue(LiquidGlassTabMath.elasticStretchScaleX(0.8f) > 1.05f)
        assertTrue(LiquidGlassTabMath.elasticStretchScaleX(5.0f) <= 1.16f)
        assertTrue(LiquidGlassTabMath.elasticStretchScaleY(0.8f) < 1f)
        assertTrue(LiquidGlassTabMath.elasticStretchScaleY(5.0f) >= 0.93f)
    }
}
