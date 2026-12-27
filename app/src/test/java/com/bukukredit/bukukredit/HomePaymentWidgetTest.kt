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

    @Test
    fun homeWidget_busyTimeoutExpiresAndAllStageControlsRemainResponsive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_760_000_000_000L

        val activeBusy = WidgetInteractiveState(
            stage = WidgetStage.PAY_FORM,
            selectedCreditId = "c_1",
            isBusy = true,
            busyStartedAtMillis = now - 5_000L
        )
        assertTrue(activeBusy.isCurrentlyBusy(now))

        val expiredBusy = activeBusy.copy(busyStartedAtMillis = now - 12_500L)
        assertFalse(expiredBusy.isCurrentlyBusy(now))
        assertFalse(WidgetInteractiveState(isBusy = true, busyStartedAtMillis = 0L).isCurrentlyBusy(now))

        val credit = CreditContract(
            id = "c_1",
            userId = "ws_1",
            customerName = "Wati",
            productName = "Blender",
            totalPrice = 400_000L,
            principalFinanced = 400_000L,
            remainingBalance = 200_000L,
            installmentAmount = 50_000L,
            paidInstallments = 4L,
            totalInstallments = 8L,
            frequency = InstallmentFrequency.DAILY.name,
            nextDueDateMillis = now,
            status = "ACTIVE"
        )
        val snap = HomePaymentWidgetStore.buildSnapshotFromCredits(
            credits = listOf(credit),
            isHutangMode = false,
            totalOutstandingReceivables = 200_000L,
            hideBalances = false,
            nowMillis = now
        )
        HomePaymentWidgetStore.saveSnapshotForTest(context, snap)

        val manager = AppWidgetManager.getInstance(context)
        val widgetId = Shadows.shadowOf(manager)
            .createWidget(HomePaymentWidgetProvider::class.java, R.layout.widget_home_payment)
        val provider = HomePaymentWidgetProvider()

        // Seed stale busy lock > 11s ago and confirm interactive controls still respond
        HomePaymentWidgetStore.saveInteractiveState(
            context,
            widgetId,
            WidgetInteractiveState(
                stage = WidgetStage.PAY_FORM,
                selectedCreditId = "c_1",
                isBusy = true,
                busyStartedAtMillis = now - 15_000L,
                statusMessage = "Menunggu...",
                statusIsError = false
            )
        )
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_PAY_FULL).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        var state = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertTrue(state.payFullRemaining)
        assertFalse(state.isCurrentlyBusy())

        // Dismiss status banner works cleanly
        HomePaymentWidgetStore.saveInteractiveState(
            context,
            widgetId,
            state.copy(statusMessage = "Test banner", statusIsError = true)
        )
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_DISMISS_STATUS).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        assertEquals("", HomePaymentWidgetStore.loadInteractiveState(context, widgetId).statusMessage)

        // Back to list resets stage and keeps widget interactive
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_BACK_TO_LIST).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        state = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(WidgetStage.LIST, state.stage)

        // Cycle period and package-replaced refresh render without RemoteViews ActionException
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_CYCLE_PERIOD).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        assertEquals(PaymentWidgetPeriodFilter.DAILY, HomePaymentWidgetStore.loadPeriod(context, widgetId))

        provider.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertNotNull(Shadows.shadowOf(manager).getViewFor(widgetId))
    }

    @Test
    @Config(qualifiers = "night", sdk = [36])
    fun homeWidget_inflatesCleanlyInNightTheme() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = AppWidgetManager.getInstance(context)
        val widgetId = Shadows.shadowOf(manager)
            .createWidget(HomePaymentWidgetProvider::class.java, R.layout.widget_home_payment)
        HomePaymentWidgetProvider.updateAppWidget(context, manager, widgetId)
        assertNotNull(Shadows.shadowOf(manager).getViewFor(widgetId))
    }

    @Test
    fun homeWidget_escPosReceiptMatchesKwitansiDigitalPhotoLayout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val paidAt = 1_798_351_080_000L // Dec 27, 2026
        val finalDue = 1_809_043_200_000L // Apr 30, 2027

        val credit = CreditContract(
            id = "c_rantai",
            userId = "ws_rantai",
            customerName = "Cahyono Hadisaputra",
            productName = "Elektronik Cahyono",
            totalPrice = 2_625_000L,
            downPayment = 0L,
            principalFinanced = 2_625_000L,
            frequency = InstallmentFrequency.DAILY.name,
            totalInstallments = 150L,
            installmentAmount = 18_000L,
            paidInstallments = 33L,
            paidInstallmentsAmount = 594_000L,
            remainingBalance = 2_031_000L,
            finalDueDateMillis = finalDue
        )
        val entry = CashflowEntry(
            id = "pay_33",
            userId = "ws_rantai",
            receiptNumber = "KW-20261227-125802-973",
            creditId = "c_rantai",
            customerName = "Cahyono Hadisaputra",
            productName = "Elektronik Cahyono",
            installmentNumber = 33L,
            totalInstallments = 150L,
            amount = 18_000L,
            remainingAfterPayment = 2_031_000L,
            paymentMethod = PaymentMethod.TUNAI.name,
            paidAtMillis = paidAt,
            finalDueDateMillis = finalDue
        )

        val record = WidgetReceiptRecord.fromPaymentResult(
            entry = entry,
            credit = credit,
            storeName = "RANTAI MAS",
            printerMessage = "OK",
            printedSuccessfully = true,
            storePhone = "085947662011",
            storeAddress = "Indramayu"
        )
        HomePaymentWidgetStore.saveLastReceipt(context, record)
        val restored = HomePaymentWidgetStore.loadLastReceipt(context)!!
        assertEquals("085947662011", restored.storePhone)
        assertEquals("Indramayu", restored.storeAddress)
        assertEquals(594_000L, restored.paidInstallmentsAmount)

        val bytes = com.bukukredit.bukukredit.service.ThermalReceiptFormatter.buildEscPosReceipt(
            entry = restored.toCashflowEntry(),
            profile = restored.toReceiptProfile(),
            relatedCredit = restored.toRelatedCreditContract(),
            nextDueDateMillis = restored.nextDueDateMillis,
            options = com.bukukredit.bukukredit.service.ThermalFormatOptions(
                paperWidth = com.bukukredit.bukukredit.service.PrinterPaperWidth.MM_58,
                receiptPrefs = com.bukukredit.bukukredit.data.preferences.ReceiptDisplayPreferences()
                    .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.PAYMENT_METHOD, false)
                    .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.OFFICER, false)
                    .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.TOTAL_CREDIT, false)
                    .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.DOWN_PAYMENT, false)
                    .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.PRINCIPAL, false)
                    .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.NEXT_DUE_DATE, false)
            )
        )
        val text = String(bytes, Charsets.US_ASCII)
        assertTrue(text.contains("RANTAI MAS"))
        assertTrue(text.contains("Telp: 085947662011"))
        assertTrue(text.contains("Indramayu"))
        // Fits on a single 32-char line without wrapping the trailing digit '3'
        assertTrue(text.contains("No. Struk KW-20261227-125802-973"))
        assertTrue(text.contains("Barang/Ket    Elektronik Cahyono"))
        assertTrue(text.contains("Angsuran             Ke-33 / 150"))
        assertTrue(text.contains("DETAIL TAGIHAN KREDIT"))
        assertTrue(text.contains("Rp 18.000 / Hari"))
        assertTrue(text.contains("Total Masuk           Rp 594.000"))
        assertTrue(text.contains("DIBAYAR                Rp 18.000"))
        assertTrue(text.contains("Sisa Saldo          Rp 2.031.000"))
        assertTrue(text.contains("Sisa Cicilan           117x lagi"))
        assertTrue(text.contains("Catatan: Harus Lunas"))
        assertTrue(text.contains("Simpan Kwitansi Digital Ini"))
    }

    @Test
    fun homeWidget_doneAndBackButtonsReturnToListAndBumpEpochImmediately() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appShadow = Shadows.shadowOf(context as android.app.Application)
        val manager = AppWidgetManager.getInstance(context)
        val widgetId = Shadows.shadowOf(manager)
            .createWidget(HomePaymentWidgetProvider::class.java, R.layout.widget_home_payment)
        val provider = HomePaymentWidgetProvider()

        val credit = CreditContract(
            id = "c_btn",
            userId = "ws_1",
            customerName = "Sulastri",
            productName = "Elektronik Cahyono",
            totalPrice = 2_625_000L,
            principalFinanced = 2_625_000L,
            installmentAmount = 17_500L,
            paidInstallments = 19L,
            paidInstallmentsAmount = 332_500L,
            totalInstallments = 150L,
            remainingBalance = 2_292_500L
        )
        val snap = HomePaymentWidgetStore.buildSnapshotFromCredits(
            credits = listOf(credit),
            isHutangMode = false,
            totalOutstandingReceivables = 2_292_500L,
            hideBalances = false,
            nowMillis = 1_798_351_080_000L
        )
        HomePaymentWidgetStore.saveSnapshotForTest(context, snap)

        val entry = CashflowEntry(
            id = "pay_btn_test",
            userId = "ws_1",
            receiptNumber = "KW-20261227-999",
            creditId = "c_btn",
            customerName = "Sulastri",
            productName = "Elektronik Cahyono",
            installmentNumber = 19L,
            totalInstallments = 150L,
            amount = 17_500L,
            remainingAfterPayment = 2_292_500L,
            paymentMethod = PaymentMethod.TUNAI.name,
            paidAtMillis = 1_798_351_080_000L
        )
        HomePaymentWidgetStore.saveLastReceipt(
            context,
            WidgetReceiptRecord.fromPaymentResult(
                entry = entry,
                credit = credit,
                storeName = "RANTAI MAS",
                printerMessage = "OK",
                printedSuccessfully = true
            )
        )

        // 1. Enter RECEIPT stage and click Selesai directly on the rendered RemoteViews
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_VIEW_LAST_RECEIPT).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        val receiptState = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(WidgetStage.RECEIPT, receiptState.stage)

        val renderedReceipt = Shadows.shadowOf(manager).getViewFor(widgetId)
        assertNotNull(renderedReceipt.findViewById<android.view.View>(R.id.widget_stage_receipt))
        assertNull(renderedReceipt.findViewById<android.view.View>(R.id.widget_stage_list))
        val doneButton = renderedReceipt.findViewById<android.view.View>(R.id.widget_rcp_done_btn)
        val receiptBackButton = renderedReceipt.findViewById<android.view.View>(R.id.widget_back_to_list_btn)
        assertNotNull(doneButton)
        assertNotNull(receiptBackButton)
        assertTrue(doneButton.isClickable)
        assertTrue(receiptBackButton.isClickable)

        appShadow.clearNextStartedActivities()
        appShadow.broadcastIntents.clear()
        doneButton.performClick()
        assertNull(appShadow.nextStartedActivity)
        val doneBroadcast = appShadow.broadcastIntents.lastOrNull()
        assertNotNull(doneBroadcast)
        assertEquals(HomePaymentWidgetProvider.ACTION_DONE_RECEIPT, doneBroadcast!!.action)
        assertEquals(HomePaymentWidgetProvider::class.java.name, doneBroadcast.component?.className)
        assertNull("Broadcast intent must omit custom data URI for Android 15/16 Safer Intents", doneBroadcast.data)
        assertEquals(widgetId, doneBroadcast.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))

        provider.onReceive(context, doneBroadcast)
        val afterDone = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(WidgetStage.LIST, afterDone.stage)
        assertFalse(afterDone.isCurrentlyBusy())
        assertTrue(afterDone.stateEpoch > receiptState.stateEpoch)
        val renderedListAfterDone = Shadows.shadowOf(manager).getViewFor(widgetId)
        assertNotNull(renderedListAfterDone.findViewById<android.view.View>(R.id.widget_payment_list))
        assertNull(renderedListAfterDone.findViewById<android.view.View>(R.id.widget_stage_receipt))

        // 2. Re-enter RECEIPT stage and click Kembali directly on the rendered RemoteViews
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_VIEW_LAST_RECEIPT).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        val secondReceiptState = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(WidgetStage.RECEIPT, secondReceiptState.stage)

        appShadow.clearNextStartedActivities()
        appShadow.broadcastIntents.clear()
        val renderedReceipt2 = Shadows.shadowOf(manager).getViewFor(widgetId)
        renderedReceipt2.findViewById<android.view.View>(R.id.widget_back_to_list_btn).performClick()
        assertNull(appShadow.nextStartedActivity)
        val backFromReceiptBroadcast = appShadow.broadcastIntents.lastOrNull()
        assertNotNull(backFromReceiptBroadcast)
        assertEquals(HomePaymentWidgetProvider.ACTION_BACK_TO_LIST, backFromReceiptBroadcast!!.action)
        assertNull(backFromReceiptBroadcast.data)
        assertEquals(widgetId, backFromReceiptBroadcast.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))

        provider.onReceive(context, backFromReceiptBroadcast)
        val afterBack = HomePaymentWidgetStore.loadInteractiveState(context, widgetId)
        assertEquals(WidgetStage.LIST, afterBack.stage)
        assertTrue(afterBack.stateEpoch > secondReceiptState.stateEpoch)

        // 3. Enter PAY_FORM stage and click Kembali directly on the rendered RemoteViews
        provider.onReceive(
            context,
            Intent(HomePaymentWidgetProvider.ACTION_OPEN_PAY_PANEL).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                putExtra(HomePaymentWidgetProvider.EXTRA_PAY_CREDIT_ID, "c_btn")
            }
        )
        assertEquals(WidgetStage.PAY_FORM, HomePaymentWidgetStore.loadInteractiveState(context, widgetId).stage)
        val renderedPay = Shadows.shadowOf(manager).getViewFor(widgetId)
        assertNotNull(renderedPay.findViewById<android.view.View>(R.id.widget_stage_pay))
        assertNull(renderedPay.findViewById<android.view.View>(R.id.widget_stage_list))

        appShadow.clearNextStartedActivities()
        appShadow.broadcastIntents.clear()
        renderedPay.findViewById<android.view.View>(R.id.widget_back_to_list_btn).performClick()
        assertNull(appShadow.nextStartedActivity)
        val backFromPayBroadcast = appShadow.broadcastIntents.lastOrNull()
        assertNotNull(backFromPayBroadcast)
        assertEquals(HomePaymentWidgetProvider.ACTION_BACK_TO_LIST, backFromPayBroadcast!!.action)
        assertNull(backFromPayBroadcast.data)

        provider.onReceive(context, backFromPayBroadcast)
        assertEquals(WidgetStage.LIST, HomePaymentWidgetStore.loadInteractiveState(context, widgetId).stage)
        assertNotNull(Shadows.shadowOf(manager).getViewFor(widgetId).findViewById<android.view.View>(R.id.widget_payment_list))
    }

    @Test
    fun homeWidget_receiptPreviewLinesAndFactoryMatchInAppKwitansiDigital() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val paidAt = 1_798_351_080_000L
        val finalDue = 1_809_043_200_000L

        val credit = CreditContract(
            id = "c_preview",
            userId = "ws_preview",
            customerName = "Cahyono Hadisaputra",
            productName = "Elektronik Cahyono",
            totalPrice = 2_625_000L,
            downPayment = 0L,
            principalFinanced = 2_625_000L,
            frequency = InstallmentFrequency.DAILY.name,
            totalInstallments = 150L,
            installmentAmount = 18_000L,
            paidInstallments = 33L,
            paidInstallmentsAmount = 594_000L,
            remainingBalance = 2_031_000L,
            finalDueDateMillis = finalDue
        )
        val entry = CashflowEntry(
            id = "pay_preview",
            userId = "ws_preview",
            receiptNumber = "KW-20261227-125802-973",
            creditId = "c_preview",
            customerName = "Cahyono Hadisaputra",
            productName = "Elektronik Cahyono",
            installmentNumber = 33L,
            totalInstallments = 150L,
            amount = 18_000L,
            remainingAfterPayment = 2_031_000L,
            paymentMethod = PaymentMethod.TUNAI.name,
            paidAtMillis = paidAt,
            finalDueDateMillis = finalDue
        )
        val record = WidgetReceiptRecord.fromPaymentResult(
            entry = entry,
            credit = credit,
            storeName = "RANTAI MAS",
            printerMessage = "OK",
            printedSuccessfully = true,
            storePhone = "085947662011",
            storeAddress = "Indramayu"
        )
        HomePaymentWidgetStore.saveLastReceipt(context, record)

        val prefs = com.bukukredit.bukukredit.data.preferences.ReceiptDisplayPreferences()
            .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.PAYMENT_METHOD, false)
            .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.OFFICER, false)
            .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.TOTAL_CREDIT, false)
            .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.PRINCIPAL, false)
            .withElementVisible(com.bukukredit.bukukredit.data.preferences.ReceiptElementId.NEXT_DUE_DATE, false)

        val lines = com.bukukredit.bukukredit.widget.WidgetReceiptPreviewBuilder.buildLines(record, prefs)
        val textDump = lines.joinToString("\n") { line ->
            when (line) {
                is com.bukukredit.bukukredit.widget.WidgetReceiptPreviewLine.HeaderLine -> line.text
                is com.bukukredit.bukukredit.widget.WidgetReceiptPreviewLine.DividerLine -> "---"
                is com.bukukredit.bukukredit.widget.WidgetReceiptPreviewLine.SectionHeader -> line.title
                is com.bukukredit.bukukredit.widget.WidgetReceiptPreviewLine.KeyValueRow -> "${line.label}=${line.value}"
                is com.bukukredit.bukukredit.widget.WidgetReceiptPreviewLine.PaidRow -> "${line.label}=${line.formattedAmount}"
                is com.bukukredit.bukukredit.widget.WidgetReceiptPreviewLine.NoteLine -> line.text
            }
        }
        assertTrue(textDump.contains("RANTAI MAS"))
        assertTrue(textDump.contains("Telp: 085947662011"))
        assertTrue(textDump.contains("Indramayu"))
        assertTrue(textDump.contains("No. Struk=KW-20261227-125802-973"))
        assertTrue(textDump.contains("Pelanggan=Cahyono Hadisaputra"))
        assertTrue(textDump.contains("Barang/Ket=Elektronik Cahyono"))
        assertTrue(textDump.contains("Angsuran=Ke-33 / 150"))
        assertTrue(textDump.contains("DETAIL TAGIHAN KREDIT"))
        assertTrue(textDump.contains("Angsuran=Rp 18.000 / Hari"))
        assertTrue(textDump.contains("Total Masuk=Rp 594.000"))
        assertTrue(textDump.contains("DIBAYAR=Rp 18.000"))
        assertTrue(textDump.contains("Sisa Saldo=Rp 2.031.000"))
        assertTrue(textDump.contains("Sisa Cicilan=117x lagi"))
        assertTrue(textDump.contains("Catatan: Harus Lunas"))
        assertTrue(textDump.contains("Simpan Kwitansi Digital Ini Sebagai Bukti Yang Sah"))
        // Disabled elements must stay hidden
        assertFalse(textDump.contains("Metode="))
        assertFalse(textDump.contains("Total Kredit="))
        assertFalse(textDump.contains("Tagihan Berikutnya="))

        // Verify all RemoteViews item rows inflate cleanly
        val factory = com.bukukredit.bukukredit.widget.HomePaymentReceiptRemoteViewsFactory(context, 1)
        factory.onCreate()
        assertTrue(factory.count >= 12)
        val container = FrameLayout(context)
        for (idx in 0 until factory.count) {
            val rv = factory.getViewAt(idx)
            assertNotNull(rv)
            rv!!.apply(context, container)
        }
    }
}
