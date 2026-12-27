package com.bukukredit.bukukredit.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.model.DueUrgency
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.model.InstallmentFrequency

/**
 * RemoteViewsService providing the vertically scrollable unpaid customer bill list inside
 * the full-screen Android Home Screen Payment Widget.
 */
class HomePaymentWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        return HomePaymentWidgetRemoteViewsFactory(applicationContext, appWidgetId)
    }
}

private class HomePaymentWidgetRemoteViewsFactory(
    private val context: Context,
    private val appWidgetId: Int
) : RemoteViewsService.RemoteViewsFactory {

    private var rows: List<HomeWidgetCreditRow> = emptyList()
    private var maskBalances: Boolean = false

    override fun onCreate() {
        loadData()
    }

    override fun onDataSetChanged() {
        loadData()
    }

    private fun loadData() {
        val snapshot = HomePaymentWidgetStore.loadSnapshot(context)
        val period = HomePaymentWidgetStore.loadPeriod(context, appWidgetId)
        maskBalances = snapshot.hideBalances
        rows = HomePaymentWidgetStore.filterRows(snapshot, period)
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews? {
        if (position !in rows.indices) return null
        val row = rows[position]
        val rv = RemoteViews(context.packageName, R.layout.widget_payment_item)

        rv.setTextViewText(R.id.widget_item_name, row.customerName)

        // Frequency badge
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
        rv.setTextViewText(R.id.widget_item_freq_badge, freqLabel)
        rv.setInt(R.id.widget_item_freq_badge, "setBackgroundResource", freqBgRes)
        rv.setTextColor(R.id.widget_item_freq_badge, context.getColor(freqTextColorRes))

        // Urgency badge
        val urgencyVisual = when (row.urgency) {
            DueUrgency.OVERDUE -> Triple(
                context.getString(R.string.widget_urgency_overdue),
                R.drawable.widget_badge_overdue_bg,
                R.color.widget_badge_overdue_text
            )
            DueUrgency.DUE_TODAY -> Triple(
                context.getString(R.string.widget_urgency_today),
                R.drawable.widget_badge_today_bg,
                R.color.widget_badge_today_text
            )
            DueUrgency.DUE_SOON -> Triple(
                context.getString(R.string.widget_urgency_soon),
                R.drawable.widget_badge_soon_bg,
                R.color.widget_badge_soon_text
            )
            else -> null
        }
        if (urgencyVisual != null) {
            rv.setViewVisibility(R.id.widget_item_urgency_badge, View.VISIBLE)
            rv.setTextViewText(R.id.widget_item_urgency_badge, urgencyVisual.first)
            rv.setInt(R.id.widget_item_urgency_badge, "setBackgroundResource", urgencyVisual.second)
            rv.setTextColor(R.id.widget_item_urgency_badge, context.getColor(urgencyVisual.third))
        } else {
            rv.setViewVisibility(R.id.widget_item_urgency_badge, View.GONE)
        }

        // Subtitle: Product • paid/total
        val subtitle = buildString {
            if (row.productName.isNotBlank()) {
                append(row.productName)
                append(" • ")
            }
            append("${row.paidInstallments}/${row.totalInstallments}")
        }
        rv.setTextViewText(R.id.widget_item_subtitle, subtitle)

        // Due amount & Remaining balance
        val dueText = if (maskBalances) "Rp ••••••" else FormatUtils.formatRupiah(row.dueNowAmount)
        val remText = if (maskBalances) {
            "Sisa Rp ••••••"
        } else {
            "Sisa ${FormatUtils.formatRupiah(row.remainingBalance)}"
        }
        rv.setTextViewText(R.id.widget_item_due_amount, dueText)
        rv.setTextViewText(R.id.widget_item_remaining, remText)

        // Progress bar (0..100)
        rv.setProgressBar(R.id.widget_item_progress, 100, row.progressPercent, false)

        // Fill-in intent for Bayar button & row click -> launches MainActivity directly into PayInstallmentDialog + Receipt Printing
        val fillInIntent = Intent().apply {
            putExtra(HomePaymentWidgetProvider.EXTRA_PAY_CREDIT_ID, row.creditId)
            putExtra(HomePaymentWidgetProvider.EXTRA_OPEN_RECEIPT_AFTER_PAY, true)
        }
        rv.setOnClickFillInIntent(R.id.widget_item_pay_button, fillInIntent)
        rv.setOnClickFillInIntent(R.id.widget_item_root, fillInIntent)

        return rv
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long {
        return rows.getOrNull(position)?.creditId?.hashCode()?.toLong() ?: position.toLong()
    }

    override fun hasStableIds(): Boolean = true
}
