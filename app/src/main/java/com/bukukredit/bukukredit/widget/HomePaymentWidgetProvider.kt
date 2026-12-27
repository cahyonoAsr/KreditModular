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
import android.widget.RemoteViews
import com.bukukredit.bukukredit.MainActivity
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.ui.screens.PaymentWidgetPeriodFilter

/**
 * Full-screen-capable Android Home Screen AppWidget mirroring the Beranda Pembayaran Kredit widget:
 * - Slim top "Total Belum Lunas" capsule with live Rupiah total
 * - Header with interactive period switcher (Belum Lunas / Harian / Mingguan / Bulanan) & item count
 * - "Target Bayar (N cicilan)" summary strip with total due amount
 * - Full-height vertically scrollable ListView of unpaid customers
 * - Tapping "Bayar" opens BukuKredit straight to PayInstallmentDialog and immediately shows the
 *   Receipt Sheet for Bluetooth thermal printing / sharing after payment completes.
 */
class HomePaymentWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateAppWidget(context, appWidgetManager, widgetId)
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
        when (intent.action) {
            ACTION_CYCLE_PERIOD -> {
                val appWidgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    HomePaymentWidgetStore.cyclePeriod(context, appWidgetId)
                    val manager = AppWidgetManager.getInstance(context)
                    updateAppWidget(context, manager, appWidgetId)
                    manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_payment_list)
                }
            }

            ACTION_REFRESH_WIDGET -> {
                requestRefreshAll(context)
            }
        }
    }

    companion object {
        const val ACTION_CYCLE_PERIOD = "com.bukukredit.bukukredit.widget.ACTION_CYCLE_PERIOD"
        const val ACTION_REFRESH_WIDGET = "com.bukukredit.bukukredit.widget.ACTION_REFRESH_WIDGET"
        const val EXTRA_PAY_CREDIT_ID = "com.bukukredit.bukukredit.widget.EXTRA_PAY_CREDIT_ID"
        const val EXTRA_OPEN_RECEIPT_AFTER_PAY = "com.bukukredit.bukukredit.widget.EXTRA_OPEN_RECEIPT_AFTER_PAY"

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
            val snapshot = HomePaymentWidgetStore.loadSnapshot(context)
            val period = HomePaymentWidgetStore.loadPeriod(context, appWidgetId)
            val filtered = HomePaymentWidgetStore.filterRows(snapshot, period)
            val filteredDueTotal = filtered.sumOf { it.dueNowAmount }

            val views = RemoteViews(context.packageName, R.layout.widget_home_payment)

            // 1. Top slim balance pill: "Total Belum Lunas" + Rupiah amount
            val totalReceivablesText = if (snapshot.hideBalances) {
                "Rp ••••••"
            } else {
                FormatUtils.formatRupiah(snapshot.totalOutstandingReceivables)
            }
            views.setTextViewText(R.id.widget_total_receivables, totalReceivablesText)

            // 2. Header title + subtitle + period dropdown pill + count badge
            views.setTextViewText(
                R.id.widget_header_title,
                context.getString(
                    if (snapshot.isHutangMode) {
                        R.string.widget_title_piutang
                    } else {
                        R.string.widget_title_kredit
                    }
                )
            )
            views.setTextViewText(
                R.id.widget_header_subtitle,
                context.getString(R.string.widget_subtitle_unpaid_count, snapshot.items.size)
            )
            views.setTextViewText(R.id.widget_period_label, period.labelId)
            views.setTextViewText(R.id.widget_count_badge, "${filtered.size}/${snapshot.items.size}")

            // 3. Summary strip: Target Bayar (N cicilan) + total due amount
            val targetLabel = when (period) {
                PaymentWidgetPeriodFilter.ALL ->
                    context.getString(R.string.widget_target_pay_all, filtered.size)
                else ->
                    context.getString(R.string.widget_target_pay_period, period.labelId, filtered.size)
            }
            val dueTotalText = if (snapshot.hideBalances) {
                "Rp ••••••"
            } else {
                FormatUtils.formatRupiah(filteredDueTotal)
            }
            views.setTextViewText(R.id.widget_target_label, targetLabel)
            views.setTextViewText(R.id.widget_target_amount, dueTotalText)

            // 4. Empty state text
            val emptyTitle = if (period == PaymentWidgetPeriodFilter.ALL) {
                context.getString(
                    if (snapshot.isHutangMode) R.string.widget_empty_all_piutang else R.string.widget_empty_all_kredit
                )
            } else {
                context.getString(R.string.widget_empty_period, period.labelId.lowercase())
            }
            views.setTextViewText(R.id.widget_empty_title, emptyTitle)

            // 5. Bind RemoteViewsService adapter for scrollable ListView
            val serviceIntent = Intent(context, HomePaymentWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                // Unique URI per widget + period so Android binds a fresh factory cleanly
                data = Uri.parse("bukukredit://widget/$appWidgetId/${period.name}")
            }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_payment_list, serviceIntent)
            views.setEmptyView(R.id.widget_payment_list, R.id.widget_empty_container)

            // 6. Click: Top balance pill & header -> open BukuKredit Beranda
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 1,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_balance_pill, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_header_title_group, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_empty_container, openAppPendingIntent)

            // 7. Click: Merged Period Dropdown Pill -> cycle Belum Lunas / Harian / Mingguan / Bulanan
            val cycleIntent = Intent(context, HomePaymentWidgetProvider::class.java).apply {
                action = ACTION_CYCLE_PERIOD
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            val cyclePendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 2,
                cycleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_period_capsule, cyclePendingIntent)

            // 8. Click template on ListView items ("Bayar") -> launch MainActivity directly into PayInstallmentDialog + Receipt Printing
            val payTemplateIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val payTemplatePendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 3,
                payTemplateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag
            )
            views.setPendingIntentTemplate(R.id.widget_payment_list, payTemplatePendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
