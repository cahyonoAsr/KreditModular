package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.SharedBadDebtCustomer
import com.bukukredit.bukukredit.data.preferences.AppAppearancePreferences
import com.bukukredit.bukukredit.data.preferences.AppColorPalette
import com.bukukredit.bukukredit.data.preferences.AppNuanceStyle
import com.bukukredit.bukukredit.data.preferences.AppThemeMode
import com.bukukredit.bukukredit.data.preferences.GlassMaterialStyle
import com.bukukredit.bukukredit.ui.components.RegentGlassSidebarLogic
import com.bukukredit.bukukredit.ui.components.RegentSidebarPanelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegentGlassNuanceTest {

    @Test
    fun applyNuanceStyle_switchesToRegentGlassAndPreservesDarkPreference() {
        val baseDark = AppAppearancePreferences(themeMode = AppThemeMode.GLASS_DARK)
        val regentDark = baseDark.applyNuanceStyle(AppNuanceStyle.REGENT_GLASS_SIDEBAR)

        assertEquals(AppNuanceStyle.REGENT_GLASS_SIDEBAR, regentDark.nuanceStyle)
        assertEquals(AppThemeMode.GLASS_DARK, regentDark.themeMode)
        assertEquals(AppColorPalette.CLOUD_MIST, regentDark.colorPalette)
        assertEquals(GlassMaterialStyle.FROSTED_TRANSLUCENT_GLASS, regentDark.glassMaterialStyle)
        assertTrue(regentDark.blurCardsEnabled)
        assertTrue(regentDark.blurNavBarEnabled)

        val baseLight = AppAppearancePreferences(themeMode = AppThemeMode.GLASS_LIGHT)
        val regentLight = baseLight.applyNuanceStyle(AppNuanceStyle.REGENT_GLASS_SIDEBAR)
        assertEquals(AppThemeMode.GLASS_LIGHT, regentLight.themeMode)
        assertEquals(AppNuanceStyle.REGENT_GLASS_SIDEBAR, regentLight.nuanceStyle)
    }

    @Test
    fun applyNuanceStyle_preservesCustomGalleryPaletteWhenSwitching() {
        val customPhoto = AppAppearancePreferences(
            themeMode = AppThemeMode.GLASS_DARK,
            colorPalette = AppColorPalette.CUSTOM,
            customBackgroundImagePath = "/data/user/0/custom_bg/wall.jpg"
        )
        val switched = customPhoto.applyNuanceStyle(AppNuanceStyle.REGENT_GLASS_SIDEBAR)
        assertEquals(AppNuanceStyle.REGENT_GLASS_SIDEBAR, switched.nuanceStyle)
        assertEquals(AppColorPalette.CUSTOM, switched.colorPalette)
        assertEquals("/data/user/0/custom_bg/wall.jpg", switched.customBackgroundImagePath)

        val backToNova = switched.applyNuanceStyle(AppNuanceStyle.NOVA_STUDIO)
        assertEquals(AppNuanceStyle.NOVA_STUDIO, backToNova.nuanceStyle)
        assertEquals(AppColorPalette.CUSTOM, backToNova.colorPalette)
    }

    @Test
    fun sidebarStateTransitions_coverCollapsedExpandedDrilldownAndEdgeTuck() {
        assertEquals(
            RegentSidebarPanelMode.EXPANDED_MAIN,
            RegentGlassSidebarLogic.toggleExpandCollapse(RegentSidebarPanelMode.COLLAPSED_RAIL)
        )
        assertEquals(
            RegentSidebarPanelMode.COLLAPSED_RAIL,
            RegentGlassSidebarLogic.toggleExpandCollapse(RegentSidebarPanelMode.EXPANDED_MAIN)
        )
        assertEquals(
            RegentSidebarPanelMode.COLLAPSED_RAIL,
            RegentGlassSidebarLogic.toggleExpandCollapse(RegentSidebarPanelMode.EXPANDED_ALERTS)
        )
        assertEquals(
            RegentSidebarPanelMode.EXPANDED_MAIN,
            RegentGlassSidebarLogic.stepBack(RegentSidebarPanelMode.EXPANDED_ALERTS)
        )
        assertEquals(
            RegentSidebarPanelMode.COLLAPSED_RAIL,
            RegentGlassSidebarLogic.stepBack(RegentSidebarPanelMode.EXPANDED_MAIN)
        )
        assertEquals(RegentSidebarPanelMode.TUCKED_EDGE, RegentGlassSidebarLogic.tuckToEdge())
        assertEquals(RegentSidebarPanelMode.COLLAPSED_RAIL, RegentGlassSidebarLogic.restoreFromEdge())
        assertEquals("R", RegentGlassSidebarLogic.extractInitial("Rantai Mas"))
        assertEquals("B", RegentGlassSidebarLogic.extractInitial("   "))
    }

    @Test
    fun buildLiveAlertItems_surfacesPenalizedOverdueAndBadDebtWithoutPaidContracts() {
        val now = 1_750_000_000_000L
        val dayMs = 86_400_000L
        val penalizedCredit = CreditContract(
            id = "c_pen",
            customerName = "Budi Santoso",
            productName = "Kulkas 2 Pintu",
            status = CreditStatus.ACTIVE.name,
            remainingBalance = 550_000L,
            finalDueDateMillis = now - 2 * dayMs,
            latePenaltyAmount = 50_000L,
            latePenaltyAppliedAtMillis = now - dayMs,
            latePenaltyPercent = 16L,
            latePenaltyRatePercent = 16.0,
            latePenaltyPeriodsApplied = 1L
        )
        val paidCredit = CreditContract(
            id = "c_paid",
            customerName = "Siti Lunas",
            status = CreditStatus.PAID_OFF.name,
            remainingBalance = 0L,
            finalDueDateMillis = now - 5 * dayMs
        )
        val badDebt = SharedBadDebtCustomer(
            id = "bd_1",
            customerName = "Agus Macet",
            outstandingAmount = 1_200_000L,
            overdueDays = 45,
            reason = "Menunggak 45 hari"
        )

        val alerts = RegentGlassSidebarLogic.buildLiveAlertItems(
            credits = listOf(paidCredit, penalizedCredit),
            badDebtCustomers = listOf(badDebt),
            nowMillis = now
        )

        assertEquals(2, alerts.size)
        assertEquals("Budi Santoso", alerts[0].title)
        assertTrue(alerts[0].subtitle.contains("Denda 16%/bulan (x1)"))
        assertTrue(alerts[0].isUrgent)
        assertFalse(alerts[0].opensOverdueRegistry)

        assertEquals("Agus Macet", alerts[1].title)
        assertEquals("45h", alerts[1].timeTag)
        assertTrue(alerts[1].opensOverdueRegistry)
    }
}
