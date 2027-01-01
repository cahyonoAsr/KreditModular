package com.bukukredit.bukukredit.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DonutSmall
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.model.CashDirection
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.ui.MonthlyChartPoint
import com.bukukredit.bukukredit.ui.theme.JetBrainsMonoFontFamily
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.LocalAppAppearance
import com.bukukredit.bukukredit.ui.theme.cardBorderForAppearance
import com.bukukredit.bukukredit.ui.theme.cardElevationForAppearance
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure helper to build a 6-month inflow/outflow series anchored to the target (year, monthZeroBased).
 */
internal fun buildSixMonthChartSeries(
    payments: List<CashflowEntry>,
    anchorYear: Int,
    anchorMonthZeroBased: Int
): List<MonthlyChartPoint> {
    return (5 downTo 0).map { monthsBack ->
        val mCal = Calendar.getInstance().apply {
            set(anchorYear, anchorMonthZeroBased, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -monthsBack)
        }
        val y = mCal.get(Calendar.YEAR)
        val m = mCal.get(Calendar.MONTH)
        val start = mCal.timeInMillis
        val end = Calendar.getInstance().apply {
            set(y, m, 1, 23, 59, 59)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        var inflow = 0L
        var outflow = 0L
        payments.forEach { entry ->
            if (entry.paidAtMillis in start..end) {
                when (entry.directionEnum()) {
                    CashDirection.IN -> inflow += entry.amount
                    CashDirection.OUT -> outflow += entry.amount
                }
            }
        }
        MonthlyChartPoint(
            year = y,
            monthZeroBased = m,
            label = FormatUtils.formatShortMonth(y, m),
            inflow = inflow,
            outflow = outflow
        )
    }
}

/**
 * Formats large Rupiah values concisely for Y-axis tick labels (e.g., "0", "500rb", "1,5jt", "2M").
 */
internal fun formatCompactRupiahAxis(amount: Long): String {
    val absVal = abs(amount)
    val sign = if (amount < 0L) "-" else ""
    return when {
        absVal == 0L -> "0"
        absVal >= 1_000_000_000L -> {
            val v = absVal / 1_000_000_000.0
            val formatted = if (v >= 10 || v == v.toLong().toDouble()) "${v.toLong()}M"
            else String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1fM", v)
            "$sign$formatted"
        }
        absVal >= 1_000_000L -> {
            val v = absVal / 1_000_000.0
            val formatted = if (v >= 10 || v == v.toLong().toDouble()) "${v.toLong()}jt"
            else String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1fjt", v)
            "$sign$formatted"
        }
        absVal >= 1_000L -> {
            val v = absVal / 1_000.0
            val formatted = if (v >= 10 || v == v.toLong().toDouble()) "${v.toLong()}rb"
            else String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1frb", v)
            "$sign$formatted"
        }
        else -> "$sign$absVal"
    }
}

private data class CompositionSegment(
    val label: String,
    val amount: Long,
    val color: Color,
    val isPositive: Boolean
)

/**
 * Interactive Cashflow Chart Card for ReportsScreen:
 * - Tab 0 ("Tren 6 Bln"): Grouped Pemasukan vs Pengeluaran bar chart with Y-axis ticks, gridlines,
 *   and tap-to-inspect month detail callout.
 * - Tab 1 ("Komposisi"): Proportional stacked bar + percentages for the active period's breakdown.
 */
@Composable
fun ReportsCashflowChartCard(
    payments: List<CashflowEntry>,
    fallbackMonthlyChart: List<MonthlyChartPoint>,
    reportMode: Int,
    selectedYear: Int,
    selectedMonth: Int,
    installmentSum: Long,
    dpSum: Long,
    otherInSum: Long,
    expenseSum: Long,
    isHutangMode: Boolean,
    periodLabel: String,
    onSelectMonthFromChart: ((year: Int, monthZeroBased: Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppAppearance.current
    var chartTab by remember { mutableIntStateOf(0) } // 0 = Tren 6 Bulan, 1 = Komposisi Periode

    val monthlyPoints = remember(payments, fallbackMonthlyChart, reportMode, selectedYear, selectedMonth) {
        if (reportMode == 1) {
            buildSixMonthChartSeries(payments, selectedYear, selectedMonth)
        } else if (payments.isNotEmpty()) {
            val now = Calendar.getInstance()
            buildSixMonthChartSeries(payments, now.get(Calendar.YEAR), now.get(Calendar.MONTH))
        } else if (fallbackMonthlyChart.isNotEmpty()) {
            fallbackMonthlyChart
        } else {
            val now = Calendar.getInstance()
            buildSixMonthChartSeries(payments, now.get(Calendar.YEAR), now.get(Calendar.MONTH))
        }
    }

    val defaultSelectedIdx = remember(monthlyPoints) {
        val lastActive = monthlyPoints.indexOfLast { it.inflow > 0L || it.outflow > 0L }
        if (lastActive >= 0) lastActive else (monthlyPoints.size - 1).coerceAtLeast(0)
    }
    var selectedBarIndex by remember(monthlyPoints) { mutableIntStateOf(defaultSelectedIdx) }
    LaunchedEffect(monthlyPoints.size) {
        if (selectedBarIndex !in monthlyPoints.indices) {
            selectedBarIndex = defaultSelectedIdx
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = cardBorderForAppearance(appearance),
        elevation = cardElevationForAppearance(appearance),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_cashflow_chart_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Mode Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (chartTab == 0) Icons.Rounded.BarChart else Icons.Rounded.DonutSmall,
                                contentDescription = "Grafik Arus Kas",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = if (isHutangMode) "Grafik Arus Hutang" else "Grafik Arus Kas",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (chartTab == 0) "Perbandingan 6 bulan terakhir" else "Komposisi $periodLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    color = LedgerTokens.InflowGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("reports_chart_realtime_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(LedgerTokens.InflowGreen)
                        )
                        Text(
                            text = "Real-Time",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = LedgerTokens.InflowGreen,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = chartTab == 0,
                    onClick = { chartTab = 0 },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Tren 6 Bulan", maxLines = 1) },
                    modifier = Modifier.testTag("chart_tab_monthly_trend")
                )
                FilterChip(
                    selected = chartTab == 1,
                    onClick = { chartTab = 1 },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.DonutSmall,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Komposisi", maxLines = 1) },
                    modifier = Modifier.testTag("chart_tab_composition")
                )
            }

            if (chartTab == 0) {
                SixMonthBarChartContent(
                    points = monthlyPoints,
                    selectedIndex = selectedBarIndex,
                    onSelectIndex = { idx ->
                        selectedBarIndex = idx
                        val pt = monthlyPoints.getOrNull(idx)
                        if (pt != null && reportMode == 1 && onSelectMonthFromChart != null) {
                            onSelectMonthFromChart(pt.year, pt.monthZeroBased)
                        }
                    }
                )
            } else {
                PeriodCompositionChartContent(
                    installmentSum = installmentSum,
                    dpSum = dpSum,
                    otherInSum = otherInSum,
                    expenseSum = expenseSum,
                    isHutangMode = isHutangMode,
                    periodLabel = periodLabel
                )
            }
        }
    }
}

@Composable
private fun SixMonthBarChartContent(
    points: List<MonthlyChartPoint>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit
) {
    val maxVal = remember(points) {
        points.maxOfOrNull { max(it.inflow, it.outflow) } ?: 0L
    }
    val hasAnyData = maxVal > 0L

    val animationProgress by animateFloatAsState(
        targetValue = if (hasAnyData) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
        label = "cashflowBarAnim"
    )

    val selectedPoint = points.getOrNull(selectedIndex)
    val inflowColor = LedgerTokens.InflowGreen
    val outflowColor = LedgerTokens.OutflowRed
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    val highlightBgColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)

    // Legend row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDotLabel(color = inflowColor, label = "Pemasukan")
        LegendDotLabel(color = outflowColor, label = "Pengeluaran")
        Spacer(Modifier.weight(1f))
        if (hasAnyData) {
            Text(
                text = "Ketuk batang untuk detail",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (!hasAnyData) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reports_chart_empty_state")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = "Belum ada data grafik 6 bulan terakhir",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Catat pembayaran cicilan atau transaksi kas untuk melihat tren arus kas secara otomatis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    // Selected Month Detail Callout
    if (selectedPoint != null) {
        val net = selectedPoint.inflow - selectedPoint.outflow
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reports_chart_selected_callout")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = FormatUtils.formatMonthYear(selectedPoint.year, selectedPoint.monthZeroBased),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Bersih: ${FormatUtils.formatRupiah(net)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (net >= 0L) inflowColor else outflowColor
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Masuk: +${FormatUtils.formatRupiah(selectedPoint.inflow)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = inflowColor
                    )
                    Text(
                        text = "Keluar: -${FormatUtils.formatRupiah(selectedPoint.outflow)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = outflowColor
                    )
                }
            }
        }
    }

    // Plot Area: Y-Axis Labels + Responsive Bar Canvas
    val yMaxLabel = remember(maxVal) { formatCompactRupiahAxis(maxVal) }
    val yMidLabel = remember(maxVal) { formatCompactRupiahAxis(maxVal / 2L) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(156.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        // Y-axis tick labels
        Column(
            modifier = Modifier
                .height(156.dp)
                .padding(end = 6.dp, top = 4.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = yMaxLabel,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = yMidLabel,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = "0",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        // Responsive grouped bar canvas
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(156.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.isNotEmpty() && size.width > 0) {
                            val slotW = size.width.toFloat() / points.size.toFloat()
                            val tappedIdx = (offset.x / slotW).toInt().coerceIn(0, points.lastIndex)
                            onSelectIndex(tappedIdx)
                        }
                    }
                }
                .testTag("reports_monthly_bar_canvas")
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f || points.isEmpty()) return@Canvas

            val topPad = 8.dp.toPx()
            val bottomPad = 4.dp.toPx()
            val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)
            val baselineY = h - bottomPad

            // Dashed horizontal reference lines (100%, 50%, 0%)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f)
            drawLine(
                color = gridColor,
                start = Offset(0f, topPad),
                end = Offset(w, topPad),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect
            )
            drawLine(
                color = gridColor,
                start = Offset(0f, topPad + plotH * 0.5f),
                end = Offset(w, topPad + plotH * 0.5f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect
            )
            drawLine(
                color = gridColor.copy(alpha = 0.9f),
                start = Offset(0f, baselineY),
                end = Offset(w, baselineY),
                strokeWidth = 1.2.dp.toPx()
            )

            val slotW = w / points.size.toFloat()
            val barGap = 3.dp.toPx()
            val barW = ((slotW * 0.68f - barGap) / 2f).coerceIn(6.dp.toPx(), 18.dp.toPx())
            val barCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            val minVisibleBarH = 3.dp.toPx()
            val denom = maxVal.toFloat().coerceAtLeast(1f)

            points.forEachIndexed { idx, pt ->
                val slotLeft = idx * slotW
                val centerX = slotLeft + slotW / 2f

                if (idx == selectedIndex) {
                    drawRoundRect(
                        color = highlightBgColor,
                        topLeft = Offset(slotLeft + 2.dp.toPx(), topPad - 2.dp.toPx()),
                        size = Size((slotW - 4.dp.toPx()).coerceAtLeast(1f), plotH + 2.dp.toPx()),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                }

                val inflowRatio = (pt.inflow.toFloat() / denom).coerceIn(0f, 1f) * animationProgress
                val outflowRatio = (pt.outflow.toFloat() / denom).coerceIn(0f, 1f) * animationProgress

                val inflowH = if (pt.inflow > 0L) max(plotH * inflowRatio, minVisibleBarH) else 0f
                val outflowH = if (pt.outflow > 0L) max(plotH * outflowRatio, minVisibleBarH) else 0f

                val leftBarX = centerX - barGap / 2f - barW
                val rightBarX = centerX + barGap / 2f
                val alphaFactor = if (idx == selectedIndex) 1f else 0.72f

                if (inflowH > 0f) {
                    drawRoundRect(
                        color = inflowColor.copy(alpha = alphaFactor),
                        topLeft = Offset(leftBarX, baselineY - inflowH),
                        size = Size(barW, inflowH),
                        cornerRadius = barCorner
                    )
                }
                if (outflowH > 0f) {
                    drawRoundRect(
                        color = outflowColor.copy(alpha = alphaFactor),
                        topLeft = Offset(rightBarX, baselineY - outflowH),
                        size = Size(barW, outflowH),
                        cornerRadius = barCorner
                    )
                }
            }
        }
    }

    // Accessible clickable Month Labels aligned with the bar slots
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 34.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        points.forEachIndexed { idx, pt ->
            val isSelected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelectIndex(idx) }
                    .testTag("chart_month_label_$idx"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = pt.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodCompositionChartContent(
    installmentSum: Long,
    dpSum: Long,
    otherInSum: Long,
    expenseSum: Long,
    isHutangMode: Boolean,
    periodLabel: String
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val segments = remember(installmentSum, dpSum, otherInSum, expenseSum, isHutangMode, primaryColor, tertiaryColor) {
        listOf(
            CompositionSegment(
                label = if (isHutangMode) "Angsuran Hutang" else "Cicilan Kredit",
                amount = installmentSum.coerceAtLeast(0L),
                color = LedgerTokens.InflowGreen,
                isPositive = true
            ),
            CompositionSegment(
                label = if (isHutangMode) "Bayar Awal" else "Uang Muka (DP)",
                amount = dpSum.coerceAtLeast(0L),
                color = primaryColor,
                isPositive = true
            ),
            CompositionSegment(
                label = "Pemasukan Lain",
                amount = otherInSum.coerceAtLeast(0L),
                color = tertiaryColor,
                isPositive = true
            ),
            CompositionSegment(
                label = if (isHutangMode) "Pengeluaran / Pencairan" else "Pengeluaran / Modal",
                amount = expenseSum.coerceAtLeast(0L),
                color = LedgerTokens.OutflowRed,
                isPositive = false
            )
        )
    }

    val totalVolume = remember(segments) { segments.sumOf { it.amount } }
    if (totalVolume <= 0L) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reports_composition_empty_state")
        ) {
            Text(
                text = "Belum ada transaksi pada periode $periodLabel untuk ditampilkan pada grafik komposisi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
        }
        return
    }

    val animProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
        label = "compositionBarAnim"
    )

    // Stacked Horizontal Proportional Bar
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .testTag("reports_composition_stacked_bar")
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val nonZero = segments.filter { it.amount > 0L }
        val gapPx = if (nonZero.size > 1) 2.dp.toPx() else 0f
        val usableW = (w - gapPx * (nonZero.size - 1)).coerceAtLeast(1f)
        var cursorX = 0f
        nonZero.forEachIndexed { index, seg ->
            val segW = (usableW * (seg.amount.toFloat() / totalVolume.toFloat()) * animProgress)
                .coerceAtLeast(3.dp.toPx())
            drawRect(
                color = seg.color,
                topLeft = Offset(cursorX, 0f),
                size = Size(segW.coerceAtMost((w - cursorX).coerceAtLeast(0f)), h)
            )
            cursorX += segW + if (index < nonZero.lastIndex) gapPx else 0f
        }
    }

    // Percentage + Rupiah breakdown rows
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        segments.forEach { seg ->
            val pct = if (totalVolume > 0L) (seg.amount * 100.0 / totalVolume.toDouble()) else 0.0
            val pctLabel = String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f%%", pct)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(seg.color)
                    )
                    Text(
                        text = seg.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = seg.color.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = pctLabel,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = seg.color,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = (if (seg.isPositive) "+" else "-") + FormatUtils.formatRupiah(seg.amount),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (seg.isPositive) LedgerTokens.InflowGreen else LedgerTokens.OutflowRed
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDotLabel(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
    }
}
