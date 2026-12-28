package com.bukukredit.bukukredit.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.model.EntryType
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.preferences.AppCustomizationStore
import com.bukukredit.bukukredit.data.preferences.ReceiptDisplayPreferences
import com.bukukredit.bukukredit.data.preferences.ReceiptDividerStyle
import com.bukukredit.bukukredit.data.preferences.ReceiptElementId
import com.bukukredit.bukukredit.data.preferences.ReceiptElementSection
import com.bukukredit.bukukredit.data.preferences.ReceiptPaperTheme
import com.bukukredit.bukukredit.service.ThermalReceiptFormatter

/**
 * Pure row model & RemoteViewsService rendering the inline Home Screen Widget receipt preview
 * identically to [com.bukukredit.bukukredit.ui.screens.DigitalReceiptPaperCard].
 */
sealed interface WidgetReceiptPreviewLine {
    data class HeaderLine(val text: String, val isTitle: Boolean) : WidgetReceiptPreviewLine
    data class DividerLine(val style: ReceiptDividerStyle) : WidgetReceiptPreviewLine
    data class SectionHeader(val title: String) : WidgetReceiptPreviewLine
    data class KeyValueRow(
        val label: String,
        val value: String,
        val boldValue: Boolean = false,
        val accentGreenValue: Boolean = false,
        val accentAmberValue: Boolean = false
    ) : WidgetReceiptPreviewLine

    data class PaidRow(val label: String, val formattedAmount: String) : WidgetReceiptPreviewLine
    data class NoteLine(val text: String, val centered: Boolean, val semibold: Boolean) : WidgetReceiptPreviewLine
}

data class WidgetReceiptThemeColors(
    val paperBackgroundRes: Int,
    val inkPrimary: Int,
    val inkMuted: Int,
    val dividerColor: Int,
    val accentGreen: Int,
    val accentAmber: Int
)

object WidgetReceiptPreviewBuilder {

    fun resolveThemeColors(theme: ReceiptPaperTheme): WidgetReceiptThemeColors = when (theme) {
        ReceiptPaperTheme.THERMAL_CREAM -> WidgetReceiptThemeColors(
            paperBackgroundRes = R.drawable.widget_receipt_paper_cream,
            inkPrimary = Color.parseColor("#1C2420"),
            inkMuted = Color.parseColor("#B81C2420"),
            dividerColor = Color.parseColor("#381C2420"),
            accentGreen = Color.parseColor("#0D5C46"),
            accentAmber = Color.parseColor("#B86300")
        )
        ReceiptPaperTheme.CLEAN_WHITE -> WidgetReceiptThemeColors(
            paperBackgroundRes = R.drawable.widget_receipt_paper_white,
            inkPrimary = Color.parseColor("#181C1A"),
            inkMuted = Color.parseColor("#B8181C1A"),
            dividerColor = Color.parseColor("#38181C1A"),
            accentGreen = Color.parseColor("#0E7A4B"),
            accentAmber = Color.parseColor("#B86300")
        )
        ReceiptPaperTheme.CLASSIC_BLUE -> WidgetReceiptThemeColors(
            paperBackgroundRes = R.drawable.widget_receipt_paper_blue,
            inkPrimary = Color.parseColor("#0E294B"),
            inkMuted = Color.parseColor("#B80E294B"),
            dividerColor = Color.parseColor("#380E294B"),
            accentGreen = Color.parseColor("#0E6F4E"),
            accentAmber = Color.parseColor("#B45309")
        )
        ReceiptPaperTheme.DARK_SLATE -> WidgetReceiptThemeColors(
            paperBackgroundRes = R.drawable.widget_receipt_paper_slate,
            inkPrimary = Color.parseColor("#EAF2EE"),
            inkMuted = Color.parseColor("#BDEAF2EE"),
            dividerColor = Color.parseColor("#4DEAF2EE"),
            accentGreen = Color.parseColor("#56D99F"),
            accentAmber = Color.parseColor("#FFCA6B")
        )
    }

    fun buildLines(
        receipt: WidgetReceiptRecord,
        receiptPrefs: ReceiptDisplayPreferences = ReceiptDisplayPreferences(),
        fallbackCtx: WidgetWorkspaceContext? = null
    ): List<WidgetReceiptPreviewLine> {
        val entry = receipt.toCashflowEntry()
        val profile = receipt.toReceiptProfile(fallbackCtx)
        val relatedCredit = if (receipt.creditId.isNotBlank()) receipt.toRelatedCreditContract() else null
        val isHutang = ThermalReceiptFormatter.isHutangReceipt(entry, relatedCredit)

        fun visible(id: ReceiptElementId): Boolean = receiptPrefs.isElementVisible(id)

        val hasHeaderContent = visible(ReceiptElementId.STORE_NAME) ||
            (visible(ReceiptElementId.STORE_PHONE) && profile.storePhone.isNotBlank()) ||
            (visible(ReceiptElementId.STORE_ADDRESS) && profile.storeAddress.isNotBlank())

        val hasTransactionContent = visible(ReceiptElementId.RECEIPT_NUMBER) ||
            visible(ReceiptElementId.DATE) ||
            visible(ReceiptElementId.ENTRY_TYPE) ||
            (visible(ReceiptElementId.CUSTOMER) && entry.customerName.isNotBlank()) ||
            (visible(ReceiptElementId.ITEM_NAME) && entry.productName.isNotBlank()) ||
            (visible(ReceiptElementId.INSTALLMENT_PROGRESS) &&
                entry.entryTypeEnum() == EntryType.INSTALLMENT &&
                entry.totalInstallments > 0) ||
            visible(ReceiptElementId.PAYMENT_METHOD) ||
            (visible(ReceiptElementId.OFFICER) && entry.recordedByName.isNotBlank())

        val hasBillingContent = entry.creditId.isNotBlank() &&
            relatedCredit != null &&
            receiptPrefs.hasAnyVisibleInSection(ReceiptElementSection.BILLING)

        val hasPaymentContent = visible(ReceiptElementId.PAID_AMOUNT) ||
            (entry.creditId.isNotBlank() && (
                visible(ReceiptElementId.REMAINING_BALANCE) ||
                    (visible(ReceiptElementId.REMAINING_INSTALLMENTS) &&
                        entry.entryTypeEnum() == EntryType.INSTALLMENT &&
                        entry.totalInstallments > 0) ||
                    visible(ReceiptElementId.NEXT_DUE_DATE)
                ))

        val lines = mutableListOf<WidgetReceiptPreviewLine>()

        // === HEADER SECTION ===
        if (visible(ReceiptElementId.STORE_NAME)) {
            lines += WidgetReceiptPreviewLine.HeaderLine(
                text = profile.storeName.ifBlank { "BukuKredit" }.uppercase(),
                isTitle = true
            )
        }
        if (visible(ReceiptElementId.STORE_PHONE) && profile.storePhone.isNotBlank()) {
            lines += WidgetReceiptPreviewLine.HeaderLine(
                text = "Telp: ${profile.storePhone}",
                isTitle = false
            )
        }
        if (visible(ReceiptElementId.STORE_ADDRESS) && profile.storeAddress.isNotBlank()) {
            lines += WidgetReceiptPreviewLine.HeaderLine(
                text = profile.storeAddress,
                isTitle = false
            )
        }

        if (hasHeaderContent && (hasTransactionContent || hasBillingContent || hasPaymentContent)) {
            lines += WidgetReceiptPreviewLine.DividerLine(receiptPrefs.dividerStyle)
        }

        // === TRANSACTION INFO SECTION ===
        if (visible(ReceiptElementId.RECEIPT_NUMBER)) {
            lines += WidgetReceiptPreviewLine.KeyValueRow("No. Struk", entry.receiptNumber)
        }
        if (visible(ReceiptElementId.DATE)) {
            val dateText = if (entry.paidAtMillis > 0L) {
                FormatUtils.formatDateTime(entry.paidAtMillis)
            } else {
                "Baru saja"
            }
            lines += WidgetReceiptPreviewLine.KeyValueRow("Tanggal", dateText)
        }
        val entryKindLabel = when {
            isHutang && entry.entryTypeEnum() == EntryType.INSTALLMENT -> "Angsuran Hutang"
            isHutang && entry.entryTypeEnum() == EntryType.DOWN_PAYMENT -> "Bayar Awal"
            else -> entry.entryTypeEnum().labelId
        }
        if (visible(ReceiptElementId.ENTRY_TYPE)) {
            lines += WidgetReceiptPreviewLine.KeyValueRow("Jenis", entryKindLabel)
        }
        if (visible(ReceiptElementId.CUSTOMER) && entry.customerName.isNotBlank()) {
            lines += WidgetReceiptPreviewLine.KeyValueRow(
                label = if (isHutang) "Debitur" else "Pelanggan",
                value = entry.customerName
            )
        }
        if (visible(ReceiptElementId.ITEM_NAME) && entry.productName.isNotBlank()) {
            lines += WidgetReceiptPreviewLine.KeyValueRow(
                label = if (isHutang) "Pinjaman" else "Barang/Ket",
                value = entry.productName
            )
        }
        if (visible(ReceiptElementId.INSTALLMENT_PROGRESS) &&
            entry.entryTypeEnum() == EntryType.INSTALLMENT &&
            entry.totalInstallments > 0
        ) {
            lines += WidgetReceiptPreviewLine.KeyValueRow(
                label = "Angsuran",
                value = "Ke-${entry.installmentNumber} / ${entry.totalInstallments}"
            )
        }
        if (visible(ReceiptElementId.PAYMENT_METHOD)) {
            lines += WidgetReceiptPreviewLine.KeyValueRow("Metode", entry.paymentMethodEnum().labelId)
        }
        if (visible(ReceiptElementId.OFFICER) && entry.recordedByName.isNotBlank()) {
            lines += WidgetReceiptPreviewLine.KeyValueRow("Petugas", entry.recordedByName)
        }

        // === BILLING DETAIL SECTION ===
        if (hasBillingContent && relatedCredit != null) {
            val effectiveTotalPrice = relatedCredit.totalPrice.takeIf { it > 0L }
                ?: (relatedCredit.principalFinanced + relatedCredit.downPayment)
                    .takeIf { it > 0L }
                ?: (relatedCredit.paidInstallmentsAmount + entry.remainingAfterPayment + relatedCredit.downPayment)
            val totalPaidToHere = (effectiveTotalPrice - entry.remainingAfterPayment)
                .coerceIn(0L, effectiveTotalPrice)

            if (hasTransactionContent) {
                lines += WidgetReceiptPreviewLine.DividerLine(receiptPrefs.dividerStyle)
            }
            if (visible(ReceiptElementId.BILLING_HEADER)) {
                lines += WidgetReceiptPreviewLine.SectionHeader(
                    if (isHutang) "DETAIL TAGIHAN HUTANG PIUTANG" else "DETAIL TAGIHAN KREDIT"
                )
            }
            if (visible(ReceiptElementId.TOTAL_CREDIT)) {
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = if (isHutang) "Total Pinjaman" else "Total Kredit",
                    value = FormatUtils.formatRupiah(effectiveTotalPrice)
                )
            }
            if (visible(ReceiptElementId.DOWN_PAYMENT) && relatedCredit.downPayment > 0L) {
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = if (isHutang) "Bayar Awal" else "Uang Muka/DP",
                    value = FormatUtils.formatRupiah(relatedCredit.downPayment)
                )
            }
            if (visible(ReceiptElementId.PRINCIPAL)) {
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = if (isHutang) "Pokok Piutang" else "Pokok Kredit",
                    value = FormatUtils.formatRupiah(relatedCredit.principalFinanced)
                )
            }
            if (relatedCredit.latePenaltyAmount > 0L) {
                val rateLabel = relatedCredit.formattedLatePenaltyRateLabel()
                val periods = relatedCredit.effectiveLatePenaltyPeriodsApplied()
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = "Denda ($rateLabel x$periods)",
                    value = FormatUtils.formatRupiah(relatedCredit.latePenaltyAmount)
                )
            }
            if (visible(ReceiptElementId.INSTALLMENT_AMOUNT)) {
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = "Angsuran",
                    value = "${FormatUtils.formatRupiah(relatedCredit.installmentAmount)} / ${relatedCredit.frequencyEnum().unitLabel}"
                )
            }
            if (visible(ReceiptElementId.TOTAL_PAID)) {
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = "Total Masuk",
                    value = FormatUtils.formatRupiah(totalPaidToHere)
                )
            }
        }

        // === PAYMENT & REMAINING SECTION ===
        if (hasPaymentContent && (hasTransactionContent || hasBillingContent)) {
            lines += WidgetReceiptPreviewLine.DividerLine(receiptPrefs.dividerStyle)
        }
        if (visible(ReceiptElementId.PAID_AMOUNT)) {
            lines += WidgetReceiptPreviewLine.PaidRow(
                label = "DIBAYAR",
                formattedAmount = FormatUtils.formatRupiah(entry.amount)
            )
        }
        if (entry.creditId.isNotBlank()) {
            val isPaidOff = entry.remainingAfterPayment == 0L
            if (visible(ReceiptElementId.REMAINING_BALANCE)) {
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = if (isHutang) "Sisa Hutang" else "Sisa Saldo",
                    value = if (isPaidOff) "LUNAS (Rp 0)" else FormatUtils.formatRupiah(entry.remainingAfterPayment),
                    boldValue = true,
                    accentGreenValue = isPaidOff
                )
            }
            if (visible(ReceiptElementId.REMAINING_INSTALLMENTS) &&
                entry.entryTypeEnum() == EntryType.INSTALLMENT &&
                entry.totalInstallments > 0
            ) {
                val remainingCount = (entry.totalInstallments - entry.installmentNumber).coerceAtLeast(0L)
                lines += WidgetReceiptPreviewLine.KeyValueRow(
                    label = if (isHutang) "Sisa Angsuran" else "Sisa Cicilan",
                    value = if (isPaidOff) "0x (Lunas)" else "${remainingCount}x lagi"
                )
            }
            if (visible(ReceiptElementId.NEXT_DUE_DATE)) {
                val resolvedNextDueMillis = entry.nextDueDateMillis.takeIf { it > 0L }
                    ?: relatedCredit?.nextDueDateMillis ?: 0L
                val dueLabel = when {
                    isPaidOff -> "Lunas"
                    resolvedNextDueMillis > 0L -> FormatUtils.formatDate(resolvedNextDueMillis)
                    else -> ""
                }
                if (dueLabel.isNotBlank()) {
                    lines += WidgetReceiptPreviewLine.KeyValueRow(
                        label = "Tagihan Berikutnya",
                        value = dueLabel,
                        boldValue = true,
                        accentGreenValue = isPaidOff,
                        accentAmberValue = !isPaidOff
                    )
                }
            }
        }

        // === NOTES & FOOTER SECTION ===
        val resolvedNote = ThermalReceiptFormatter.resolveReceiptNoteDisplay(entry, relatedCredit)
        if (visible(ReceiptElementId.NOTES) && resolvedNote.isNotBlank()) {
            lines += WidgetReceiptPreviewLine.NoteLine(
                text = "Catatan: $resolvedNote",
                centered = false,
                semibold = entry.creditId.isNotBlank()
            )
        }
        if (visible(ReceiptElementId.FOOTER_NOTE)) {
            lines += WidgetReceiptPreviewLine.DividerLine(receiptPrefs.dividerStyle)
            val footer = profile.receiptFooterNote.takeIf { it.isNotBlank() }
                ?: WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER
            lines += WidgetReceiptPreviewLine.NoteLine(
                text = footer,
                centered = true,
                semibold = false
            )
        }
        return lines
    }

    fun buildRowRemoteView(
        packageName: String,
        item: WidgetReceiptPreviewLine,
        themeColors: WidgetReceiptThemeColors
    ): RemoteViews = when (item) {
        is WidgetReceiptPreviewLine.HeaderLine -> {
            RemoteViews(packageName, R.layout.widget_receipt_item_header).apply {
                val text = if (item.isTitle) boldText(item.text) else item.text
                setTextViewText(R.id.widget_rcp_item_header_text, text)
                setTextViewTextSize(
                    R.id.widget_rcp_item_header_text,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (item.isTitle) 14f else 10.5f
                )
                setTextColor(
                    R.id.widget_rcp_item_header_text,
                    if (item.isTitle) themeColors.inkPrimary else themeColors.inkMuted
                )
            }
        }

        is WidgetReceiptPreviewLine.DividerLine -> {
            RemoteViews(packageName, R.layout.widget_receipt_item_divider).apply {
                setViewVisibility(
                    R.id.widget_rcp_divider_dashed,
                    if (item.style == ReceiptDividerStyle.DASHED) View.VISIBLE else View.GONE
                )
                setViewVisibility(
                    R.id.widget_rcp_divider_solid,
                    if (item.style == ReceiptDividerStyle.SOLID) View.VISIBLE else View.GONE
                )
                setViewVisibility(
                    R.id.widget_rcp_divider_double,
                    if (item.style == ReceiptDividerStyle.DOUBLE) View.VISIBLE else View.GONE
                )
                setTextColor(R.id.widget_rcp_divider_dashed, themeColors.dividerColor)
                setInt(R.id.widget_rcp_divider_solid, "setBackgroundColor", themeColors.dividerColor)
                setInt(R.id.widget_rcp_divider_double_top, "setBackgroundColor", themeColors.dividerColor)
                setInt(R.id.widget_rcp_divider_double_bottom, "setBackgroundColor", themeColors.dividerColor)
            }
        }

        is WidgetReceiptPreviewLine.SectionHeader -> {
            RemoteViews(packageName, R.layout.widget_receipt_item_section).apply {
                setTextViewText(R.id.widget_rcp_item_section_title, boldText(item.title))
                setTextColor(R.id.widget_rcp_item_section_title, themeColors.inkMuted)
            }
        }

        is WidgetReceiptPreviewLine.KeyValueRow -> {
            RemoteViews(packageName, R.layout.widget_receipt_item_row).apply {
                setTextViewText(R.id.widget_rcp_item_label, item.label)
                setTextColor(R.id.widget_rcp_item_label, themeColors.inkMuted)
                val valText = if (item.boldValue) boldText(item.value) else item.value
                setTextViewText(R.id.widget_rcp_item_value, valText)
                val valueColor = when {
                    item.accentGreenValue -> themeColors.accentGreen
                    item.accentAmberValue -> themeColors.accentAmber
                    else -> themeColors.inkPrimary
                }
                setTextColor(R.id.widget_rcp_item_value, valueColor)
            }
        }

        is WidgetReceiptPreviewLine.PaidRow -> {
            RemoteViews(packageName, R.layout.widget_receipt_item_paid).apply {
                setTextViewText(R.id.widget_rcp_item_paid_label, boldText(item.label))
                setTextColor(R.id.widget_rcp_item_paid_label, themeColors.inkPrimary)
                setTextViewText(R.id.widget_rcp_item_paid_value, boldText(item.formattedAmount))
                setTextColor(R.id.widget_rcp_item_paid_value, themeColors.accentGreen)
            }
        }

        is WidgetReceiptPreviewLine.NoteLine -> {
            RemoteViews(packageName, R.layout.widget_receipt_item_note).apply {
                val content = if (item.semibold) boldText(item.text) else item.text
                setTextViewText(R.id.widget_rcp_item_note_text, content)
                setInt(
                    R.id.widget_rcp_item_note_text,
                    "setGravity",
                    if (item.centered) Gravity.CENTER_HORIZONTAL else Gravity.START
                )
                setTextColor(
                    R.id.widget_rcp_item_note_text,
                    if (item.semibold) themeColors.inkPrimary else themeColors.inkMuted
                )
                setTextViewTextSize(
                    R.id.widget_rcp_item_note_text,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (item.centered) 10f else 10.5f
                )
            }
        }
    }

    private fun boldText(raw: String): SpannableString = SpannableString(raw).apply {
        setSpan(StyleSpan(Typeface.BOLD), 0, raw.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

/**
 * Scrollable RemoteViewsService adapter rendering the exact Kwitansi Digital paper rows inside
 * the Home Screen Widget on Android 7-11 (API 24-30). Android 12+ uses inline RemoteCollectionItems.
 */
class HomePaymentReceiptService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        return HomePaymentReceiptRemoteViewsFactory(applicationContext, appWidgetId)
    }
}

class HomePaymentReceiptRemoteViewsFactory(
    private val context: Context,
    private val appWidgetId: Int
) : RemoteViewsService.RemoteViewsFactory {

    private var lines: List<WidgetReceiptPreviewLine> = emptyList()
    private var themeColors: WidgetReceiptThemeColors =
        WidgetReceiptPreviewBuilder.resolveThemeColors(ReceiptPaperTheme.THERMAL_CREAM)

    override fun onCreate() {
        loadLines()
    }

    override fun onDataSetChanged() {
        loadLines()
    }

    private fun loadLines() {
        val receipt = HomePaymentWidgetStore.loadLastReceipt(context)
        val prefs = AppCustomizationStore.readSyncReceiptDisplay(context)
        val wsCtx = HomePaymentWidgetStore.loadWorkspaceContext(context)
        themeColors = WidgetReceiptPreviewBuilder.resolveThemeColors(prefs.paperTheme)
        lines = if (receipt != null) {
            WidgetReceiptPreviewBuilder.buildLines(
                receipt = receipt,
                receiptPrefs = prefs,
                fallbackCtx = wsCtx
            )
        } else {
            emptyList()
        }
    }

    override fun onDestroy() {
        lines = emptyList()
    }

    override fun getCount(): Int = lines.size

    override fun getViewAt(position: Int): RemoteViews? {
        if (position !in lines.indices) return null
        return WidgetReceiptPreviewBuilder.buildRowRemoteView(
            packageName = context.packageName,
            item = lines[position],
            themeColors = themeColors
        )
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 6

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = false
}
