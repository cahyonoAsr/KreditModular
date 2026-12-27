package com.bukukredit.bukukredit

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.ui.screens.PaymentWidgetPeriodFilter
import com.bukukredit.bukukredit.widget.HomePaymentWidgetProvider
import com.bukukredit.bukukredit.widget.HomePaymentWidgetStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomePaymentWidgetTest {

    @Test
    fun homeWidgetStore_serializesUnpaidCreditsFiltersByPeriodAndCyclesCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_760_000_000_000L

        val dailyUnpaid = CreditContract(
            id = "c_daily",
            customerName = "Sulastri",
            productName = "Elektronik",
            remainingBalance = 2_380_000L,
            installmentAmount = 17_500L,
            paidInstallments = 14L,
            totalInstallments = 150L,
            frequency = InstallmentFrequency.DAILY.name,
            nextDueDateMillis = now + 86_400_000L,
            status = "ACTIVE"
        )
        val weeklyUnpaid = CreditContract(
            id = "c_weekly",
            customerName = "Budi",
            productName = "Kulkas",
            remainingBalance = 1_200_000L,
            installmentAmount = 100_000L,
            paidInstallments = 3L,
            totalInstallments = 15L,
            frequency = InstallmentFrequency.WEEKLY.name,
            nextDueDateMillis = now - 86_400_000L,
            status = "ACTIVE"
        )
        val paidOff = CreditContract(
            id = "c_paid",
            customerName = "Lunas User",
            productName = "TV",
            remainingBalance = 0L,
            installmentAmount = 50_000L,
            paidInstallments = 10L,
            totalInstallments = 10L,
            frequency = InstallmentFrequency.MONTHLY.name,
            status = "PAID_OFF"
        )

        val built = HomePaymentWidgetStore.buildSnapshotFromCredits(
            credits = listOf(dailyUnpaid, weeklyUnpaid, paidOff),
            isHutangMode = false,
            totalOutstandingReceivables = 3_580_000L,
            hideBalances = false,
            nowMillis = now
        )
        assertFalse(built.isHutangMode)
        assertEquals(3_580_000L, built.totalOutstandingReceivables)
        assertEquals(2, built.items.size)
        // Overdue weekly item sorts ahead of upcoming daily item
        assertEquals("c_weekly", built.items[0].creditId)
        assertEquals("c_daily", built.items[1].creditId)

        HomePaymentWidgetStore.saveSnapshotForTest(context, built)
        val loaded = HomePaymentWidgetStore.loadSnapshot(context)
        assertEquals(2, loaded.items.size)
        assertEquals(2, HomePaymentWidgetStore.filterRows(loaded, PaymentWidgetPeriodFilter.ALL).size)
        assertEquals(1, HomePaymentWidgetStore.filterRows(loaded, PaymentWidgetPeriodFilter.DAILY).size)
        assertEquals(1, HomePaymentWidgetStore.filterRows(loaded, PaymentWidgetPeriodFilter.WEEKLY).size)
        assertTrue(HomePaymentWidgetStore.filterRows(loaded, PaymentWidgetPeriodFilter.MONTHLY).isEmpty())

        // Create real widget instance in Robolectric ShadowAppWidgetManager and verify RemoteViews inflation
        val manager = AppWidgetManager.getInstance(context)
        val createdWidgetId = org.robolectric.Shadows.shadowOf(manager)
            .createWidget(HomePaymentWidgetProvider::class.java, R.layout.widget_home_payment)
        HomePaymentWidgetStore.savePeriod(context, createdWidgetId, PaymentWidgetPeriodFilter.ALL)
        assertEquals(PaymentWidgetPeriodFilter.DAILY, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))
        assertEquals(PaymentWidgetPeriodFilter.WEEKLY, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))
        assertEquals(PaymentWidgetPeriodFilter.MONTHLY, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))
        assertEquals(PaymentWidgetPeriodFilter.ALL, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))

        HomePaymentWidgetProvider.updateAppWidget(context, manager, createdWidgetId)

        // Also verify item row and picker preview layouts inflate strictly under RemoteViews rules
        val container = android.widget.FrameLayout(context)
        android.widget.RemoteViews(context.packageName, R.layout.widget_payment_item).apply(context, container)
        android.widget.RemoteViews(context.packageName, R.layout.widget_home_payment_preview).apply(context, container)
    }
}
