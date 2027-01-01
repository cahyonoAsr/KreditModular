package com.bukukredit.bukukredit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.bukukredit.bukukredit.MainActivity
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.PaymentMethod
import com.bukukredit.bukukredit.data.preferences.AppCustomizationStore
import com.bukukredit.bukukredit.ui.screens.PaymentWidgetPeriodFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Full-screen-capable Android Home Screen AppWidget supporting the complete installment
 * collection -> thermal receipt preview -> Bluetooth ESC/POS printing flow 100% inside the
 * widget without launching the app.
 *
 * Only the dedicated small corner button (`widget_open_app_button`) in the top-right opens
 * [MainActivity]; every other interaction stays strictly inside the widget via foreground
 * broadcasts.
 */
class HomePaymentWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateAppWidget(context, appWidgetManager, widgetId)
            appWidgetManager.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_payment_list)
        }
        if (HomePaymentWidgetStore.loadSnapshot(context).items.isEmpty()) {
            val appCtx = context.applicationContext
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    if (WidgetPaymentProcessor.refreshSnapshotFromCacheOrFirestore(appCtx)) {
                        requestRefreshAll(appCtx)
                    }
                } catch (_: Throwable) {
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateAppWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { widgetId ->
            HomePaymentWidgetStore.clearWidgetConfig(context, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        val appCtx = context.applicationContext
        val rawWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val manager = AppWidgetManager.getInstance(appCtx)

        when (action) {
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_BOOT_COMPLETED -> {
                requestRefreshAll(appCtx)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        WidgetPaymentProcessor.refreshSnapshotFromCacheOrFirestore(appCtx)
                    } catch (_: Throwable) {
                    } finally {
                        requestRefreshAll(appCtx)
                        pendingResult.finish()
                    }
                }
            }

            ACTION_CYCLE_PERIOD -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                HomePaymentWidgetStore.cyclePeriod(appCtx, appWidgetId)
                updateAppWidget(appCtx, manager, appWidgetId)
                manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_payment_list)
            }

            ACTION_REFRESH_WIDGET -> {
                resolveTargetWidgetIds(appCtx, manager, rawWidgetId).forEach { widgetId ->
                    val state = HomePaymentWidgetStore.loadInteractiveState(appCtx, widgetId)
                    HomePaymentWidgetStore.saveInteractiveState(
                        appCtx,
                        widgetId,
                        state.copy(isBusy = false, busyStartedAtMillis = 0L)
                    )
                }
                requestRefreshAll(appCtx)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        WidgetPaymentProcessor.refreshSnapshotFromCacheOrFirestore(appCtx)
                    } catch (_: Throwable) {
                    } finally {
                        requestRefreshAll(appCtx)
                        pendingResult.finish()
                    }
                }
            }

            ACTION_OPEN_PAY_PANEL -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                val creditId = intent.getStringExtra(EXTRA_PAY_CREDIT_ID).orEmpty()
                if (creditId.isBlank()) return
                val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                val nextEpoch = current.stateEpoch + 1L
                val snapshot = HomePaymentWidgetStore.loadSnapshot(appCtx)
                if (HomePaymentWidgetStore.findRow(snapshot, creditId) == null) {
                    HomePaymentWidgetStore.saveInteractiveState(
                        appCtx,
                        appWidgetId,
                        WidgetInteractiveState(
                            stage = WidgetStage.LIST,
                            statusMessage = "Tagihan ini sudah diperbarui atau lunas.",
                            statusIsError = false,
                            stateEpoch = nextEpoch
                        )
                    )
                } else {
                    HomePaymentWidgetStore.saveInteractiveState(
                        appCtx,
                        appWidgetId,
                        WidgetInteractiveState(
                            stage = WidgetStage.PAY_FORM,
                            selectedCreditId = creditId,
                            multiplier = 1,
                            payFullRemaining = false,
                            paymentMethod = PaymentMethod.TUNAI,
                            isBusy = false,
                            busyStartedAtMillis = 0L,
                            statusMessage = "",
                            statusIsError = false,
                            stateEpoch = nextEpoch
                        )
                    )
                }
                updateAppWidget(appCtx, manager, appWidgetId)
            }

            ACTION_BACK_TO_LIST,
            ACTION_DONE_RECEIPT -> {
                val targetIds = resolveTargetWidgetIds(appCtx, manager, rawWidgetId)
                if (targetIds.isEmpty()) return
                targetIds.forEach { widgetId ->
                    val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, widgetId)
                    HomePaymentWidgetStore.saveInteractiveState(
                        appCtx,
                        widgetId,
                        WidgetInteractiveState(
                            stage = WidgetStage.LIST,
                            isBusy = false,
                            busyStartedAtMillis = 0L,
                            statusMessage = "",
                            statusIsError = false,
                            stateEpoch = current.stateEpoch + 1L
                        )
                    )
                    updateAppWidget(appCtx, manager, widgetId)
                    manager.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_payment_list)
                }
            }

            ACTION_VIEW_LAST_RECEIPT -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                val last = HomePaymentWidgetStore.loadLastReceipt(appCtx) ?: return
                val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                HomePaymentWidgetStore.saveInteractiveState(
                    appCtx,
                    appWidgetId,
                    WidgetInteractiveState(
                        stage = WidgetStage.RECEIPT,
                        selectedCreditId = last.creditId,
                        isBusy = false,
                        busyStartedAtMillis = 0L,
                        statusMessage = last.printerMessage,
                        statusIsError = false,
                        stateEpoch = current.stateEpoch + 1L
                    )
                )
                updateAppWidget(appCtx, manager, appWidgetId)
            }

            ACTION_DISMISS_STATUS -> {
                val targetIds = resolveTargetWidgetIds(appCtx, manager, rawWidgetId)
                targetIds.forEach { widgetId ->
                    val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, widgetId)
                    HomePaymentWidgetStore.saveInteractiveState(
                        appCtx,
                        widgetId,
                        current.copy(statusMessage = "", statusIsError = false)
                    )
                    updateAppWidget(appCtx, manager, widgetId)
                }
            }

            ACTION_PAY_STEP_MINUS -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                adjustInstallmentMultiplier(appCtx, manager, appWidgetId, -1)
            }

            ACTION_PAY_STEP_PLUS -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                adjustInstallmentMultiplier(appCtx, manager, appWidgetId, +1)
            }

            ACTION_PAY_FULL -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                if (current.isCurrentlyBusy()) return
                HomePaymentWidgetStore.saveInteractiveState(
                    appCtx,
                    appWidgetId,
                    current.copy(
                        payFullRemaining = !current.payFullRemaining,
                        statusMessage = "",
                        statusIsError = false
                    )
                )
                updateAppWidget(appCtx, manager, appWidgetId)
            }

            ACTION_SELECT_METHOD -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                if (current.isCurrentlyBusy()) return
                val method = PaymentMethod.fromRaw(
                    intent.getStringExtra(EXTRA_PAYMENT_METHOD) ?: PaymentMethod.TUNAI.name
                )
                HomePaymentWidgetStore.saveInteractiveState(
                    appCtx,
                    appWidgetId,
                    current.copy(
                        paymentMethod = method,
                        statusMessage = "",
                        statusIsError = false
                    )
                )
                updateAppWidget(appCtx, manager, appWidgetId)
            }

            ACTION_CYCLE_PRINTER -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                if (current.isCurrentlyBusy()) return
                val launchEpoch = current.stateEpoch
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val res = WidgetPaymentProcessor.cyclePairedPrinter(appCtx)
                        val latest = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                        if (latest.stateEpoch == launchEpoch) {
                            val updated = res.fold(
                                onSuccess = { printer ->
                                    latest.copy(
                                        isBusy = false,
                                        busyStartedAtMillis = 0L,
                                        statusMessage = "Printer dipilih: ${printer.name}",
                                        statusIsError = false
                                    )
                                },
                                onFailure = { err ->
                                    latest.copy(
                                        isBusy = false,
                                        busyStartedAtMillis = 0L,
                                        statusMessage = err.localizedMessage ?: "Gagal memilih printer.",
                                        statusIsError = true
                                    )
                                }
                            )
                            HomePaymentWidgetStore.saveInteractiveState(appCtx, appWidgetId, updated)
                        }
                    } catch (t: Throwable) {
                        val latest = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                        if (latest.stateEpoch == launchEpoch) {
                            HomePaymentWidgetStore.saveInteractiveState(
                                appCtx,
                                appWidgetId,
                                latest.copy(
                                    isBusy = false,
                                    busyStartedAtMillis = 0L,
                                    statusMessage = t.localizedMessage ?: "Gagal memeriksa printer Bluetooth.",
                                    statusIsError = true
                                )
                            )
                        }
                    } finally {
                        updateAppWidget(appCtx, AppWidgetManager.getInstance(appCtx), appWidgetId)
                        pendingResult.finish()
                    }
                }
            }

            ACTION_EXECUTE_PAY_AND_PRINT,
            ACTION_EXECUTE_PAY_ONLY -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                if (current.isCurrentlyBusy()) return
                val launchEpoch = current.stateEpoch + 1L
                val printAfterPay = action == ACTION_EXECUTE_PAY_AND_PRINT

                HomePaymentWidgetStore.saveInteractiveState(
                    appCtx,
                    appWidgetId,
                    current.copy(
                        isBusy = true,
                        busyStartedAtMillis = System.currentTimeMillis(),
                        statusMessage = if (printAfterPay) {
                            "Mencatat pembayaran & mencetak struk..."
                        } else {
                            "Mencatat pembayaran..."
                        },
                        statusIsError = false,
                        stateEpoch = launchEpoch
                    )
                )
                updateAppWidget(appCtx, manager, appWidgetId)

                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val outcome = WidgetPaymentProcessor.executePayment(
                            context = appCtx,
                            appWidgetId = appWidgetId,
                            printAfterPay = printAfterPay
                        )
                        val latest = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                        if (latest.stateEpoch == launchEpoch) {
                            val nextState = if (outcome.success && outcome.receipt != null) {
                                WidgetInteractiveState(
                                    stage = WidgetStage.RECEIPT,
                                    selectedCreditId = outcome.receipt.creditId,
                                    isBusy = false,
                                    busyStartedAtMillis = 0L,
                                    statusMessage = outcome.message,
                                    statusIsError = printAfterPay && !outcome.receipt.printedSuccessfully,
                                    stateEpoch = launchEpoch
                                )
                            } else {
                                latest.copy(
                                    isBusy = false,
                                    busyStartedAtMillis = 0L,
                                    statusMessage = outcome.message,
                                    statusIsError = true
                                )
                            }
                            HomePaymentWidgetStore.saveInteractiveState(appCtx, appWidgetId, nextState)
                        }
                    } catch (t: Throwable) {
                        val latest = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                        if (latest.stateEpoch == launchEpoch) {
                            HomePaymentWidgetStore.saveInteractiveState(
                                appCtx,
                                appWidgetId,
                                latest.copy(
                                    isBusy = false,
                                    busyStartedAtMillis = 0L,
                                    statusMessage = t.localizedMessage ?: "Gagal memproses pembayaran.",
                                    statusIsError = true
                                )
                            )
                        }
                    } finally {
                        requestRefreshAll(appCtx)
                        pendingResult.finish()
                    }
                }
            }

            ACTION_PRINT_LAST_RECEIPT -> {
                val appWidgetId = resolveSingleWidgetId(appCtx, manager, rawWidgetId) ?: return
                val current = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                if (current.isCurrentlyBusy()) return
                val launchEpoch = current.stateEpoch + 1L

                HomePaymentWidgetStore.saveInteractiveState(
                    appCtx,
                    appWidgetId,
                    current.copy(
                        isBusy = true,
                        busyStartedAtMillis = System.currentTimeMillis(),
                        statusMessage = "Menghubungkan Bluetooth & mencetak struk...",
                        statusIsError = false,
                        stateEpoch = launchEpoch
                    )
                )
                updateAppWidget(appCtx, manager, appWidgetId)

                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val outcome = WidgetPaymentProcessor.reprintLastReceipt(appCtx)
                        val latest = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                        if (latest.stateEpoch == launchEpoch) {
                            val updated = latest.copy(
                                stage = WidgetStage.RECEIPT,
                                isBusy = false,
                                busyStartedAtMillis = 0L,
                                statusMessage = outcome.message,
                                statusIsError = !outcome.success
                            )
                            HomePaymentWidgetStore.saveInteractiveState(appCtx, appWidgetId, updated)
                        }
                    } catch (t: Throwable) {
                        val latest = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
                        if (latest.stateEpoch == launchEpoch) {
                            val updated = latest.copy(
                                stage = WidgetStage.RECEIPT,
                                isBusy = false,
                                busyStartedAtMillis = 0L,
                                statusMessage = t.localizedMessage ?: "Gagal mencetak struk Bluetooth.",
                                statusIsError = true
                            )
                            HomePaymentWidgetStore.saveInteractiveState(appCtx, appWidgetId, updated)
                        }
                    } finally {
                        updateAppWidget(appCtx, AppWidgetManager.getInstance(appCtx), appWidgetId)
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun resolveTargetWidgetIds(
        context: Context,
        manager: AppWidgetManager,
        rawWidgetId: Int
    ): IntArray {
        if (rawWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) return intArrayOf(rawWidgetId)
        val component = ComponentName(context, HomePaymentWidgetProvider::class.java)
        return runCatching { manager.getAppWidgetIds(component) }.getOrElse { intArrayOf() }
    }

    private fun resolveSingleWidgetId(
        context: Context,
        manager: AppWidgetManager,
        rawWidgetId: Int
    ): Int? {
        if (rawWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) return rawWidgetId
        val component = ComponentName(context, HomePaymentWidgetProvider::class.java)
        return runCatching { manager.getAppWidgetIds(component).firstOrNull() }.getOrNull()
    }

    private fun adjustInstallmentMultiplier(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        delta: Int
    ) {
        val current = HomePaymentWidgetStore.loadInteractiveState(context, appWidgetId)
        if (current.isCurrentlyBusy()) return
        val snapshot = HomePaymentWidgetStore.loadSnapshot(context)
        val row = HomePaymentWidgetStore.findRow(snapshot, current.selectedCreditId) ?: return
        val maxSteps = row.maxInstallmentSteps()
        val nextMult = if (current.payFullRemaining && delta < 0) {
            1
        } else {
            (current.multiplier + delta).coerceIn(1, maxSteps)
        }
        HomePaymentWidgetStore.saveInteractiveState(
            context,
            appWidgetId,
            current.copy(
                multiplier = nextMult,
                payFullRemaining = false,
                statusMessage = "",
                statusIsError = false
            )
        )
        updateAppWidget(context, manager, appWidgetId)
    }

    companion object {
        const val ACTION_CYCLE_PERIOD = "com.bukukredit.bukukredit.widget.ACTION_CYCLE_PERIOD"
        const val ACTION_REFRESH_WIDGET = "com.bukukredit.bukukredit.widget.ACTION_REFRESH_WIDGET"
        const val ACTION_OPEN_PAY_PANEL = "com.bukukredit.bukukredit.widget.ACTION_OPEN_PAY_PANEL"
        const val ACTION_BACK_TO_LIST = "com.bukukredit.bukukredit.widget.ACTION_BACK_TO_LIST"
        const val ACTION_DONE_RECEIPT = "com.bukukredit.bukukredit.widget.ACTION_DONE_RECEIPT"
        const val ACTION_VIEW_LAST_RECEIPT = "com.bukukredit.bukukredit.widget.ACTION_VIEW_LAST_RECEIPT"
        const val ACTION_DISMISS_STATUS = "com.bukukredit.bukukredit.widget.ACTION_DISMISS_STATUS"
        const val ACTION_PAY_STEP_MINUS = "com.bukukredit.bukukredit.widget.ACTION_PAY_STEP_MINUS"
        const val ACTION_PAY_STEP_PLUS = "com.bukukredit.bukukredit.widget.ACTION_PAY_STEP_PLUS"
        const val ACTION_PAY_FULL = "com.bukukredit.bukukredit.widget.ACTION_PAY_FULL"
        const val ACTION_SELECT_METHOD = "com.bukukredit.bukukredit.widget.ACTION_SELECT_METHOD"
        const val ACTION_CYCLE_PRINTER = "com.bukukredit.bukukredit.widget.ACTION_CYCLE_PRINTER"
        const val ACTION_EXECUTE_PAY_AND_PRINT = "com.bukukredit.bukukredit.widget.ACTION_EXECUTE_PAY_AND_PRINT"
        const val ACTION_EXECUTE_PAY_ONLY = "com.bukukredit.bukukredit.widget.ACTION_EXECUTE_PAY_ONLY"
        const val ACTION_PRINT_LAST_RECEIPT = "com.bukukredit.bukukredit.widget.ACTION_PRINT_LAST_RECEIPT"

        const val EXTRA_PAY_CREDIT_ID = "com.bukukredit.bukukredit.widget.EXTRA_PAY_CREDIT_ID"
        const val EXTRA_OPEN_RECEIPT_AFTER_PAY = "com.bukukredit.bukukredit.widget.EXTRA_OPEN_RECEIPT_AFTER_PAY"
        const val EXTRA_PAYMENT_METHOD = "com.bukukredit.bukukredit.widget.EXTRA_PAYMENT_METHOD"

        fun requestRefreshAll(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val manager = AppWidgetManager.getInstance(appCtx)
                val component = ComponentName(appCtx, HomePaymentWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                ids.forEach { id ->
                    updateAppWidget(appCtx, manager, id)
                }
                manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_payment_list)
            }
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val appCtx = context.applicationContext
            val snapshot = HomePaymentWidgetStore.loadSnapshot(appCtx)
            val period = HomePaymentWidgetStore.loadPeriod(appCtx, appWidgetId)
            val filtered = HomePaymentWidgetStore.filterRows(snapshot, period)
            val filteredDueTotal = filtered.sumOf { it.dueNowAmount }
            val state = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
            val lastReceipt = HomePaymentWidgetStore.loadLastReceipt(appCtx)
            val printerLabel = WidgetPaymentProcessor.currentSavedPrinterLabel(appCtx)

            val selectedPayRow = if (state.stage == WidgetStage.PAY_FORM) {
                HomePaymentWidgetStore.findRow(snapshot, state.selectedCreditId)
            } else {
                null
            }
            val effectiveStage = when {
                state.stage == WidgetStage.PAY_FORM && selectedPayRow == null -> WidgetStage.LIST
                state.stage == WidgetStage.RECEIPT && lastReceipt == null -> WidgetStage.LIST
                else -> state.stage
            }

            // Use a dedicated layout resource per stage so AppWidgetHostView ALWAYS inflates
            // a clean view hierarchy on stage transitions instead of stale RemoteViews.reapply().
            val layoutRes = when (effectiveStage) {
                WidgetStage.LIST -> R.layout.widget_home_payment
                WidgetStage.PAY_FORM -> R.layout.widget_home_payment_pay
                WidgetStage.RECEIPT -> R.layout.widget_home_payment_receipt
            }
            val views = RemoteViews(appCtx.packageName, layoutRes)

            // 1. Common Top Balance Pill & Open-App Corner Button
            val totalReceivablesText = if (snapshot.hideBalances) {
                "Rp ••••••"
            } else {
                FormatUtils.formatRupiah(snapshot.totalOutstandingReceivables)
            }
            views.setTextViewText(R.id.widget_total_receivables, totalReceivablesText)

            // 2. Common Header Title + Subtitle
            views.setTextViewText(
                R.id.widget_header_title,
                when (effectiveStage) {
                    WidgetStage.LIST -> appCtx.getString(
                        if (snapshot.isHutangMode) R.string.widget_title_piutang else R.string.widget_title_kredit
                    )
                    WidgetStage.PAY_FORM -> if (selectedPayRow?.isHutang() == true) {
                        "Bayar Angsuran Hutang"
                    } else {
                        "Bayar Cicilan Kredit"
                    }
                    WidgetStage.RECEIPT -> "Kwitansi Digital"
                }
            )
            val inlineStatusSubtitle = state.statusMessage.takeIf {
                it.isNotBlank() && (!state.statusIsError || state.isBusy)
            }
            views.setTextViewText(
                R.id.widget_header_subtitle,
                when {
                    inlineStatusSubtitle != null -> inlineStatusSubtitle
                    effectiveStage == WidgetStage.LIST -> appCtx.getString(
                        R.string.widget_subtitle_unpaid_count,
                        snapshot.items.size
                    )
                    effectiveStage == WidgetStage.PAY_FORM -> selectedPayRow?.customerName.orEmpty()
                    else -> lastReceipt?.receiptNumber.orEmpty()
                }
            )

            // 3. Common Optional Dismissible Status Banner (only for error states so Pay & Print never shifts widget layout)
            if (state.statusMessage.isNotBlank() && state.statusIsError && !state.isBusy) {
                views.setViewVisibility(R.id.widget_status_banner, View.VISIBLE)
                views.setTextViewText(R.id.widget_status_text, state.statusMessage)
                views.setInt(
                    R.id.widget_status_banner,
                    "setBackgroundResource",
                    R.drawable.widget_status_err_bg
                )
                views.setTextColor(
                    R.id.widget_status_text,
                    appCtx.getColor(R.color.widget_status_err_text)
                )
            } else {
                views.setViewVisibility(R.id.widget_status_banner, View.GONE)
            }

            // 4. Bind Active Stage Only
            when (effectiveStage) {
                WidgetStage.LIST -> bindListStageViews(
                    context = appCtx,
                    appWidgetId = appWidgetId,
                    views = views,
                    snapshot = snapshot,
                    period = period,
                    filteredCount = filtered.size,
                    filteredDueTotal = filteredDueTotal,
                    lastReceipt = lastReceipt
                )
                WidgetStage.PAY_FORM -> if (selectedPayRow != null) {
                    bindPayFormViews(appCtx, views, selectedPayRow, state, printerLabel)
                }
                WidgetStage.RECEIPT -> if (lastReceipt != null) {
                    bindReceiptViews(appCtx, appWidgetId, views, lastReceipt, state, printerLabel)
                }
            }

            // 5. Wire Active Stage Click Listeners (ONLY widget_open_app_button launches MainActivity!)
            wireClickIntents(appCtx, appWidgetId, views, effectiveStage)

            appWidgetManager.updateAppWidget(appWidgetId, views)

            if (effectiveStage == WidgetStage.RECEIPT && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_rcp_list)
            }
        }

        private fun bindListStageViews(
            context: Context,
            appWidgetId: Int,
            views: RemoteViews,
            snapshot: HomeWidgetSnapshot,
            period: PaymentWidgetPeriodFilter,
            filteredCount: Int,
            filteredDueTotal: Long,
            lastReceipt: WidgetReceiptRecord?
        ) {
            views.setTextViewText(R.id.widget_period_label, period.labelId)
            views.setTextViewText(R.id.widget_count_badge, "$filteredCount/${snapshot.items.size}")

            if (lastReceipt != null) {
                views.setViewVisibility(R.id.widget_last_receipt_bar, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_last_receipt_summary,
                    "Struk: ${lastReceipt.customerName} • ${FormatUtils.formatRupiah(lastReceipt.amount)}"
                )
            } else {
                views.setViewVisibility(R.id.widget_last_receipt_bar, View.GONE)
            }

            val targetLabel = when (period) {
                PaymentWidgetPeriodFilter.ALL ->
                    context.getString(R.string.widget_target_pay_all, filteredCount)
                else ->
                    context.getString(R.string.widget_target_pay_period, period.labelId, filteredCount)
            }
            val dueTotalText = if (snapshot.hideBalances) {
                "Rp ••••••"
            } else {
                FormatUtils.formatRupiah(filteredDueTotal)
            }
            views.setTextViewText(R.id.widget_target_label, targetLabel)
            views.setTextViewText(R.id.widget_target_amount, dueTotalText)

            val emptyTitle = if (period == PaymentWidgetPeriodFilter.ALL) {
                context.getString(
                    if (snapshot.isHutangMode) R.string.widget_empty_all_piutang else R.string.widget_empty_all_kredit
                )
            } else {
                context.getString(R.string.widget_empty_period, period.labelId.lowercase())
            }
            views.setTextViewText(R.id.widget_empty_title, emptyTitle)

            val serviceIntent = Intent(context, HomePaymentWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse("bukukredit://widget/$appWidgetId/${period.name}")
            }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_payment_list, serviceIntent)
            views.setEmptyView(R.id.widget_payment_list, R.id.widget_empty_container)
        }

        private fun bindPayFormViews(
            context: Context,
            views: RemoteViews,
            row: HomeWidgetCreditRow,
            state: WidgetInteractiveState,
            printerLabel: String
        ) {
            views.setTextViewText(R.id.widget_pay_customer_name, row.customerName)
            val (freqLabel, freqBgRes, freqTextColorRes) = when (row.frequency) {
                InstallmentFrequency.DAILY -> Triple(
                    context.getString(R.string.widget_freq_daily),
                    R.drawable.widget_badge_daily_bg,
                    R.color.widget_badge_daily_text
                )
                InstallmentFrequency.WEEKLY -> Triple(
                    context.getString(R.string.widget_freq_weekly),
                    R.drawable.widget_badge_weekly_bg,
                    R.color.widget_badge_weekly_text
                )
                InstallmentFrequency.MONTHLY -> Triple(
                    context.getString(R.string.widget_freq_monthly),
                    R.drawable.widget_badge_monthly_bg,
                    R.color.widget_badge_monthly_text
                )
            }
            views.setTextViewText(R.id.widget_pay_freq_badge, freqLabel)
            views.setInt(R.id.widget_pay_freq_badge, "setBackgroundResource", freqBgRes)
            views.setTextColor(R.id.widget_pay_freq_badge, context.getColor(freqTextColorRes))

            val nextNumber = (row.paidInstallments + 1L).coerceAtMost(row.totalInstallments.coerceAtLeast(1L))
            val unitLabel = if (row.isHutang()) "Angsuran" else "Cicilan"
            val meta = buildString {
                if (row.productName.isNotBlank()) {
                    append(row.productName)
                    append(" • ")
                }
                append("$unitLabel ke-$nextNumber/${row.totalInstallments}")
                append(" • Sisa ${FormatUtils.formatRupiah(row.remainingBalance)}")
            }
            views.setTextViewText(R.id.widget_pay_product_meta, meta)

            val selectedAmount = row.amountForSelection(state.multiplier, state.payFullRemaining)
            views.setTextViewText(R.id.widget_pay_amount_text, FormatUtils.formatRupiah(selectedAmount))
            views.setTextViewText(
                R.id.widget_pay_multiplier_label,
                if (state.payFullRemaining) {
                    "Lunasi Semua"
                } else {
                    "${state.multiplier.coerceIn(1, row.maxInstallmentSteps())}x $unitLabel"
                }
            )

            views.setInt(
                R.id.widget_pay_full_btn,
                "setBackgroundResource",
                if (state.payFullRemaining) R.drawable.widget_pay_button_bg else R.drawable.widget_filter_pill_bg
            )
            views.setTextColor(
                R.id.widget_pay_full_btn,
                context.getColor(if (state.payFullRemaining) R.color.widget_on_primary else R.color.widget_primary)
            )

            styleMethodChip(context, views, R.id.widget_method_tunai, state.paymentMethod == PaymentMethod.TUNAI)
            styleMethodChip(context, views, R.id.widget_method_transfer, state.paymentMethod == PaymentMethod.TRANSFER)
            styleMethodChip(context, views, R.id.widget_method_qris, state.paymentMethod == PaymentMethod.QRIS)

            views.setTextViewText(R.id.widget_pay_printer_name, "Printer: $printerLabel")
        }

        private fun bindReceiptViews(
            context: Context,
            appWidgetId: Int,
            views: RemoteViews,
            receipt: WidgetReceiptRecord,
            state: WidgetInteractiveState,
            printerLabel: String
        ) {
            val isPaidOff = receipt.remainingAfterPayment == 0L
            val instKind = if (receipt.isHutang()) "Angsuran" else "Cicilan"
            val summaryPillText = if (isPaidOff) {
                "LUNAS • $instKind ${receipt.installmentNumber}/${receipt.totalInstallments}"
            } else {
                "$instKind ${receipt.installmentNumber}/${receipt.totalInstallments}"
            }
            views.setTextViewText(R.id.widget_rcp_summary_pill, summaryPillText)
            views.setTextViewText(
                R.id.widget_rcp_summary_method,
                PaymentMethod.fromRaw(receipt.paymentMethod).labelId
            )
            views.setTextViewText(
                R.id.widget_rcp_summary_name,
                receipt.customerName.ifBlank { "Pelanggan" }
            )
            views.setTextViewText(R.id.widget_rcp_amount, FormatUtils.formatRupiah(receipt.amount))

            val receiptPrefs = AppCustomizationStore.readSyncReceiptDisplay(context)
            val themeColors = WidgetReceiptPreviewBuilder.resolveThemeColors(receiptPrefs.paperTheme)
            views.setInt(
                R.id.widget_rcp_paper_card,
                "setBackgroundResource",
                themeColors.paperBackgroundRes
            )

            views.setTextViewText(
                R.id.widget_rcp_fallback_store,
                receipt.storeName.ifBlank { "BukuKredit" }.uppercase()
            )
            views.setTextColor(R.id.widget_rcp_fallback_store, themeColors.inkPrimary)
            views.setTextViewText(
                R.id.widget_rcp_fallback_meta,
                "${receipt.receiptNumber} • ${FormatUtils.formatRupiah(receipt.amount)}"
            )
            views.setTextColor(R.id.widget_rcp_fallback_meta, themeColors.inkMuted)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android 12+ (API 31+): attach receipt preview rows inline via RemoteCollectionItems
                // for instant rendering with zero RemoteViewsService binding latency.
                val wsCtx = HomePaymentWidgetStore.loadWorkspaceContext(context)
                val lines = WidgetReceiptPreviewBuilder.buildLines(
                    receipt = receipt,
                    receiptPrefs = receiptPrefs,
                    fallbackCtx = wsCtx
                )
                val collectionBuilder = RemoteViews.RemoteCollectionItems.Builder()
                    .setHasStableIds(false)
                    .setViewTypeCount(6)
                lines.forEachIndexed { idx, line ->
                    collectionBuilder.addItem(
                        idx.toLong(),
                        WidgetReceiptPreviewBuilder.buildRowRemoteView(
                            packageName = context.packageName,
                            item = line,
                            themeColors = themeColors
                        )
                    )
                }
                views.setRemoteAdapter(R.id.widget_rcp_list, collectionBuilder.build())
            } else {
                val receiptServiceIntent = Intent(context, HomePaymentReceiptService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = Uri.parse(
                        "bukukredit://widget/receipt/$appWidgetId/" +
                            "${Uri.encode(receipt.receiptNumber)}/${receipt.paidAtMillis}/" +
                            "${receiptPrefs.hashCode()}/${receipt.storeName.hashCode()}"
                    )
                }
                @Suppress("DEPRECATION")
                views.setRemoteAdapter(R.id.widget_rcp_list, receiptServiceIntent)
            }
            views.setEmptyView(R.id.widget_rcp_list, R.id.widget_rcp_empty_fallback)

            views.setTextViewText(R.id.widget_rcp_printer_name, "Printer: $printerLabel")
            views.setTextViewText(
                R.id.widget_rcp_print_btn_label,
                context.getString(
                    if (state.isCurrentlyBusy()) R.string.widget_reprint_receipt
                    else if (receipt.printedSuccessfully) R.string.widget_reprint_receipt
                    else R.string.widget_print_receipt
                )
            )
        }

        private fun styleMethodChip(
            context: Context,
            views: RemoteViews,
            viewId: Int,
            selected: Boolean
        ) {
            views.setInt(
                viewId,
                "setBackgroundResource",
                if (selected) R.drawable.widget_pay_button_bg else R.drawable.widget_filter_pill_bg
            )
            views.setTextColor(
                viewId,
                context.getColor(if (selected) R.color.widget_on_primary else R.color.widget_text_primary)
            )
        }

        private fun wireClickIntents(
            context: Context,
            appWidgetId: Int,
            views: RemoteViews,
            effectiveStage: WidgetStage
        ) {
            // ONLY the small corner button opens MainActivity
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId * 100 + 1,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_open_app_button, openAppPendingIntent)

            // Common controls present across all 3 stage layouts
            val refreshPi = broadcastPendingIntent(context, appWidgetId, ACTION_REFRESH_WIDGET, 2)
            views.setOnClickPendingIntent(R.id.widget_balance_pill, refreshPi)
            views.setOnClickPendingIntent(
                R.id.widget_status_banner,
                broadcastPendingIntent(context, appWidgetId, ACTION_DISMISS_STATUS, 5)
            )

            when (effectiveStage) {
                WidgetStage.LIST -> {
                    views.setOnClickPendingIntent(R.id.widget_header_title_group, refreshPi)
                    views.setOnClickPendingIntent(R.id.widget_summary_strip, refreshPi)
                    views.setOnClickPendingIntent(R.id.widget_empty_container, refreshPi)
                    views.setOnClickPendingIntent(
                        R.id.widget_period_capsule,
                        broadcastPendingIntent(context, appWidgetId, ACTION_CYCLE_PERIOD, 3)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_last_receipt_bar,
                        broadcastPendingIntent(context, appWidgetId, ACTION_VIEW_LAST_RECEIPT, 6)
                    )

                    // ListView Item Template ("Bayar" / row tap) -> inline PAY_FORM foreground broadcast
                    val payTemplateIntent = Intent(context, HomePaymentWidgetProvider::class.java).apply {
                        action = ACTION_OPEN_PAY_PANEL
                        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    }
                    val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_MUTABLE
                    } else {
                        0
                    }
                    val payTemplatePendingIntent = PendingIntent.getBroadcast(
                        context,
                        appWidgetId * 100 + 7,
                        payTemplateIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag
                    )
                    views.setPendingIntentTemplate(R.id.widget_payment_list, payTemplatePendingIntent)
                }

                WidgetStage.PAY_FORM -> {
                    views.setOnClickPendingIntent(
                        R.id.widget_back_to_list_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_BACK_TO_LIST, 4)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_pay_minus_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_PAY_STEP_MINUS, 8)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_pay_plus_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_PAY_STEP_PLUS, 9)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_pay_full_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_PAY_FULL, 10)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_method_tunai,
                        broadcastPendingIntent(context, appWidgetId, ACTION_SELECT_METHOD, 11) {
                            putExtra(EXTRA_PAYMENT_METHOD, PaymentMethod.TUNAI.name)
                        }
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_method_transfer,
                        broadcastPendingIntent(context, appWidgetId, ACTION_SELECT_METHOD, 12) {
                            putExtra(EXTRA_PAYMENT_METHOD, PaymentMethod.TRANSFER.name)
                        }
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_method_qris,
                        broadcastPendingIntent(context, appWidgetId, ACTION_SELECT_METHOD, 13) {
                            putExtra(EXTRA_PAYMENT_METHOD, PaymentMethod.QRIS.name)
                        }
                    )
                    val cyclePrinterPi = broadcastPendingIntent(context, appWidgetId, ACTION_CYCLE_PRINTER, 14)
                    views.setOnClickPendingIntent(R.id.widget_pay_cycle_printer_btn, cyclePrinterPi)
                    views.setOnClickPendingIntent(R.id.widget_pay_printer_bar, cyclePrinterPi)
                    views.setOnClickPendingIntent(
                        R.id.widget_pay_confirm_print_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_EXECUTE_PAY_AND_PRINT, 15)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_pay_confirm_only_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_EXECUTE_PAY_ONLY, 16)
                    )
                }

                WidgetStage.RECEIPT -> {
                    views.setOnClickPendingIntent(
                        R.id.widget_back_to_list_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_BACK_TO_LIST, 4)
                    )
                    val cyclePrinterPi = broadcastPendingIntent(context, appWidgetId, ACTION_CYCLE_PRINTER, 14)
                    views.setOnClickPendingIntent(R.id.widget_rcp_cycle_printer_btn, cyclePrinterPi)
                    views.setOnClickPendingIntent(R.id.widget_rcp_printer_bar, cyclePrinterPi)
                    views.setOnClickPendingIntent(
                        R.id.widget_rcp_print_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_PRINT_LAST_RECEIPT, 17)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_rcp_done_btn,
                        broadcastPendingIntent(context, appWidgetId, ACTION_DONE_RECEIPT, 18)
                    )
                }
            }
        }

        private fun broadcastPendingIntent(
            context: Context,
            appWidgetId: Int,
            action: String,
            requestOffset: Int,
            configure: Intent.() -> Unit = {}
        ): PendingIntent {
            // Do NOT set a custom data URI here: Android 15/16 (targetSdk 36) Safer Intents
            // enforces intent-filter matching for exported receivers, and our manifest filter
            // matches by action only. Distinct requestCode + action already isolates PendingIntents.
            val intent = Intent(context, HomePaymentWidgetProvider::class.java).apply {
                this.action = action
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                configure()
            }
            return PendingIntent.getBroadcast(
                context,
                appWidgetId * 100 + requestOffset,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
