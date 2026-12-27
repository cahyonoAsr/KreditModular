package com.bukukredit.bukukredit

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.PaymentMethod
import com.bukukredit.bukukredit.ui.screens.PaymentWidgetPeriodFilter
import com.bukukredit.bukukredit.widget.HomePaymentWidgetProvider
import com.bukukredit.bukukredit.widget.HomePaymentWidgetStore
import com.bukukredit.bukukredit.widget.WidgetInteractiveState
import com.bukukredit.bukukredit.widget.WidgetReceiptRecord
import com.bukukredit.bukukredit.widget.WidgetStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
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
            totalPrice = 2_625_000L,
            principalFinanced = 2_625_000L,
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
            totalPrice = 1_500_000L,
            principalFinanced = 1_500_000L,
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

        // Restored contract retains unit installment & calculates multipliers cleanly
        val restoredDaily = HomePaymentWidgetStore.findRow(loaded, "c_daily")!!
        assertEquals(17_500L, restoredDaily.toCreditContract().installmentAmount)
        assertEquals(35_000L, restoredDaily.amountForSelection(multiplier = 2, payFullRemaining = false))
        assertEquals(2_380_000L, restoredDaily.amountForSelection(multiplier = 1, payFullRemaining = true))

        // Create real widget instance in Robolectric ShadowAppWidgetManager and verify RemoteViews inflation
        val manager = AppWidgetManager.getInstance(context)
        val createdWidgetId = Shadows.shadowOf(manager)
            .createWidget(HomePaymentWidgetProvider::class.java, R.layout.widget_home_payment)
        HomePaymentWidgetStore.savePeriod(context, createdWidgetId, PaymentWidgetPeriodFilter.ALL)
        assertEquals(PaymentWidgetPeriodFilter.DAILY, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))
        assertEquals(PaymentWidgetPeriodFilter.WEEKLY, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))
        assertEquals(PaymentWidgetPeriodFilter.MONTHLY, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))
        assertEquals(PaymentWidgetPeriodFilter.ALL, HomePaymentWidgetStore.cyclePeriod(context, createdWidgetId))

        HomePaymentWidgetProvider.updateAppWidget(context, manager, createdWidgetId)

        // Verify item row and picker preview layouts inflate strictly under RemoteViews rules
        val container = FrameLayout(context)
        RemoteViews(context.packageName, R.layout.widget_payment_item).apply(context, container)
        RemoteViews(context.packageName, R.layout.widget_home_payment_preview).apply(context, container)
    }

    @Test
    fun homeWidget_inlinePayAndReceiptFlowNeverLaunchesActivityExceptCornerOpenButton() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_760_000_000_000L

        val credit = CreditContract(
            id = "c_inline",
            userId = "ws_1",
            ownerAccountId = "SUPER_USER",
            customerName = "Cahyono",
            productName = "Handphone",
            totalPrice = 2_250_000L,
            principalFinanced = 2_250_000L,
            remainingBalance = 300_000L,
            installmentAmount = 100_000L,
            paidInstallments = 19L,
            paidInstallmentsAmount = 1_950_000L,
            totalInstallments = 22L,
            frequency = InstallmentFrequency.MONTHLY.name,
            nextDueDateMillis = now,
            status = "ACTIVE"
        )
        val snap = HomePaymentWidgetStore.buildSnapshotFromCredits(
            credits = listOf(credit),
            isHutangMode = false,
            totalOutstandingReceivables = 300_000L,
            hideBalances = false,
            nowMillis = now
        )
        HomePaymentWidgetStore.saveSnapshotForTest(context, snap)

        val manager = AppWidgetManager.getInstance(context)
        val widgetId = Shadows.shadowOf(manager)
            .createWidget(HomePaymentWidgetProvider::class.java, R.layout.widget_home_payment)
        val provider = HomePaymentWidgetProvider()

        // 1. Open inline pay form inside widget via broadcast
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_OPEN_PAY_PANEL).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                putExtra(HomePaymentWidgetProvider.EXTRA_PAY_CREDIT_ID, "c_inline")
            }
        )
        var state = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(WidgetStage.PAY_FORM, state.stage)
        assertEquals("c_inline", state.selectedCreditId)
        assertEquals(1, state.multiplier)
        assertEquals(PaymentMethod.TUNAI, state.paymentMethod)

        // 2. Step +1 multiplier and switch payment method to QRIS inside widget
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_PAY_STEP_PLUS).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_SELECT_METHOD).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                putExtra(HomePaymentWidgetProvider.EXTRA_PAYMENT_METHOD, PaymentMethod.QRIS.name)
            }
        )
        state = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(2, state.multiplier)
        assertEquals(PaymentMethod.QRIS, state.paymentMethod)

        // Verify PAY_FORM RemoteViews inflates cleanly
        val payView = Shadows.shadowOf(manager).getViewFor(widgetId)
        assertNotNull(payView)

        // 3. Apply local payment patch & open inline RECEIPT stage inside widget
        val entry = CashflowEntry(
            id = "pay_1",
            userId = "ws_1",
            receiptNumber = "KW-20261227-001",
            creditId = "c_inline",
            customerName = "Cahyono",
            productName = "Handphone",
            installmentNumber = 20L,
            totalInstallments = 22L,
            amount = 200_000L,
            remainingAfterPayment = 100_000L,
            paymentMethod = PaymentMethod.QRIS.name,
            paidAtMillis = now,
            nextDueDateMillis = now + 2_592_000_000L,
            recordedByName = "Kasir Widget"
        )
        val patched = HomePaymentWidgetStore.applyLocalPaymentToSnapshot(context, "c_inline", entry, now)
        assertEquals(100_000L, patched.totalOutstandingReceivables)
        assertEquals(1, patched.items.size)
        assertEquals(100_000L, patched.items.first().remainingBalance)

        HomePaymentWidgetStore.saveLastReceipt(
            context,
            WidgetReceiptRecord.fromPaymentResult(
                entry = entry,
                credit = credit,
                storeName = "Toko Maju",
                printerMessage = "Struk tercetak ke RPP02N",
                printedSuccessfully = true
            )
        )
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_VIEW_LAST_RECEIPT).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        state = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(WidgetStage.RECEIPT, state.stage)

        // 4. Paying remaining 100_000 marks contract LUNAS and removes it from unpaid queue
        val payoffEntry = entry.copy(
            id = "pay_2",
            receiptNumber = "KW-20261227-002",
            installmentNumber = 21L,
            amount = 100_000L,
            remainingAfterPayment = 0L
        )
        val afterPayoff = HomePaymentWidgetStore.applyLocalPaymentToSnapshot(context, "c_inline", payoffEntry, now)
        assertEquals(0L, afterPayoff.totalOutstandingReceivables)
        assertNull(HomePaymentWidgetStore.findRow(afterPayoff, "c_inline"))

        // 5. Verify ONLY the small top-right corner button opens an Activity; other clicks do NOT launch MainActivity
        val appShadow = Shadows.shadowOf(context as android.app.Application)
        appShadow.clearNextStartedActivities()
        val rendered = Shadows.shadowOf(manager).getViewFor(widgetId)
        rendered.findViewById<android.view.View>(R.id.widget_balance_pill).performClick()
        rendered.findViewById<android.view.View>(R.id.widget_header_title_group).performClick()
        assertNull(appShadow.nextStartedActivity)

        rendered.findViewById<android.view.View>(R.id.widget_open_app_button).performClick()
        val launched = appShadow.nextStartedActivity
        assertNotNull(launched)
        assertEquals(MainActivity::class.java.name, launched.component?.className)
    }
}
