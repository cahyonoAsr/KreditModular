package com.bukukredit.bukukredit.ui.screens

import com.bukukredit.bukukredit.data.model.CashDirection
import com.bukukredit.bukukredit.data.model.CashflowEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class ReportsChartComponentsTest {

    @Test
    fun formatCompactRupiahAxis_formatsZeroThousandsMillionsBillions() {
        assertEquals("0", formatCompactRupiahAxis(0L))
        assertEquals("500", formatCompactRupiahAxis(500L))
        assertEquals("500rb", formatCompactRupiahAxis(500_000L))
        assertEquals("1jt", formatCompactRupiahAxis(1_000_000L))
        assertEquals("1,5jt", formatCompactRupiahAxis(1_500_000L))
        assertEquals("2M", formatCompactRupiahAxis(2_000_000_000L))
    }

    @Test
    fun buildSixMonthChartSeries_aggregatesInflowAndOutflowAcrossSixMonths() {
        val jan2027 = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 15, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec2026 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 10, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val entries = listOf(
            CashflowEntry(id = "1", direction = CashDirection.IN.name, amount = 250_000L, paidAtMillis = jan2027),
            CashflowEntry(id = "2", direction = CashDirection.IN.name, amount = 150_000L, paidAtMillis = jan2027),
            CashflowEntry(id = "3", direction = CashDirection.OUT.name, amount = 100_000L, paidAtMillis = jan2027),
            CashflowEntry(id = "4", direction = CashDirection.IN.name, amount = 500_000L, paidAtMillis = dec2026)
        )

        val series = buildSixMonthChartSeries(
            payments = entries,
            anchorYear = 2027,
            anchorMonthZeroBased = Calendar.JANUARY
        )
        assertEquals(6, series.size)
        // Last point is Jan 2027
        assertEquals(2027, series[5].year)
        assertEquals(Calendar.JANUARY, series[5].monthZeroBased)
        assertEquals(400_000L, series[5].inflow)
        assertEquals(100_000L, series[5].outflow)
        // Previous point is Dec 2026
        assertEquals(2026, series[4].year)
        assertEquals(Calendar.DECEMBER, series[4].monthZeroBased)
        assertEquals(500_000L, series[4].inflow)
        assertEquals(0L, series[4].outflow)
    }
}
