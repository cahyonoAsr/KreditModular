package com.bukukredit.bukukredit.ui.screens

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.DueUrgency
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.service.LocalAppSoundPlayer
import com.bukukredit.bukukredit.service.SoundEvent
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.BindScrollPerformanceGate
import com.bukukredit.bukukredit.ui.theme.JetBrainsMonoFontFamily
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.LocalAppAppearance
import com.bukukredit.bukukredit.ui.theme.LocalCrystalBackdropState
import com.bukukredit.bukukredit.ui.theme.cardBorderForAppearance
import com.bukukredit.bukukredit.ui.theme.crystalGlassBackdrop
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior
import com.bukukredit.bukukredit.ui.theme.tactilePressScale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

enum class PaymentWidgetPeriodFilter(val labelId: String, val tagSuffix: String) {
    ALL("Belum Lunas", "unpaid"),
    DAILY("Harian", "daily"),
    WEEKLY("Mingguan", "weekly"),
    MONTHLY("Bulanan", "monthly");

    companion object {
        fun fromRaw(raw: String?): PaymentWidgetPeriodFilter {
            val clean = raw?.trim().orEmpty()
            if (clean.equals("UNPAID", ignoreCase = true)) return ALL
            return entries.firstOrNull { it.name.equals(clean, ignoreCase = true) } ?: ALL
        }
    }
}

/**
 * Lightweight persistent memory store for the Beranda Payment Widget.
 * Remembers BOTH the selected period tab (Semua / Harian / Mingguan / Bulanan) and the exact
 * scroll position (item index + pixel offset) per operating mode and period across payments,
 * receipt printing, tab switches, and app restarts.
 */
object DashboardPaymentWidgetMemory {
    private const val PREFS_NAME = "dashboard_payment_widget_memory"
    private val inMemoryPeriods = mutableMapOf<String, PaymentWidgetPeriodFilter>()
    private val inMemoryPositions = mutableMapOf<String, Pair<Int, Int>>()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPeriod(context: Context, modeKey: String): PaymentWidgetPeriodFilter {
        inMemoryPeriods[modeKey]?.let { return it }
        val loaded = PaymentWidgetPeriodFilter.fromRaw(prefs(context).getString("period_$modeKey", null))
        inMemoryPeriods[modeKey] = loaded
        return loaded
    }

    fun savePeriod(context: Context, modeKey: String, period: PaymentWidgetPeriodFilter) {
        inMemoryPeriods[modeKey] = period
        prefs(context).edit().putString("period_$modeKey", period.name).apply()
    }

    fun loadPosition(context: Context, modeKey: String, period: PaymentWidgetPeriodFilter): Pair<Int, Int> {
        val key = "${modeKey}_${period.name}"
        inMemoryPositions[key]?.let { return it }
        val p = prefs(context)
        val idx = p.getInt("idx_$key", 0).coerceAtLeast(0)
        val off = p.getInt("off_$key", 0).coerceAtLeast(0)
        val result = idx to off
        inMemoryPositions[key] = result
        return result
    }

    fun savePosition(
        context: Context,
        modeKey: String,
        period: PaymentWidgetPeriodFilter,
        index: Int,
        offset: Int
    ) {
        val safeIdx = index.coerceAtLeast(0)
        val safeOff = offset.coerceAtLeast(0)
        val key = "${modeKey}_${period.name}"
        inMemoryPositions[key] = safeIdx to safeOff
        prefs(context).edit()
            .putInt("idx_$key", safeIdx)
            .putInt("off_$key", safeOff)
            .apply()
    }
}

private data class PaymentWidgetRowModel(
    val credit: CreditContract,
    val dueNowAmount: Long,
    val urgency: DueUrgency,
    val frequency: InstallmentFrequency,
    val latestReceipt: CashflowEntry?
)

/**
 * Interactive, internally-scrollable Kredit & Piutang Payment Widget for Beranda.
 * - Filters active bills by Semua / Harian / Mingguan / Bulanan with live totals & counts.
 * - Lets users pay installments directly from Beranda and immediately open/print receipts.
 * - Remembers active period tab and exact scroll position persistently across payments & navigation.
 */
@Composable
fun DashboardPaymentWidget(
    data: LedgerWorkspaceData,
    lastPaidCreditId: String?,
    onPayClick: (CreditContract) -> Unit,
    onPrintReceiptClick: (CashflowEntry) -> Unit,
    modifier: Modifier = Modifier,
    listViewportHeight: Dp = 420.dp
) {
    val context = LocalContext.current
    val appearance = LocalAppAppearance.current
    val crystalState = LocalCrystalBackdropState.current
    val playSound = LocalAppSoundPlayer.current
    val coroutineScope = rememberCoroutineScope()

    val isHutangMode = data.appMode == AppOperatingMode.HUTANG_PIUTANG
    val modeKey = data.appMode.name
    val maskBalances = appearance.hideBalancesOnDashboard
    val hasCrystalBlur = crystalState.blurredWallpaper != null && appearance.blurCardsEnabled
    val isDarkSurface = crystalState.isDark ||
        MaterialTheme.colorScheme.background.red * 0.299f +
            MaterialTheme.colorScheme.background.green * 0.587f +
            MaterialTheme.colorScheme.background.blue * 0.114f < 0.45f

    var selectedPeriod by remember(modeKey) {
        mutableStateOf(DashboardPaymentWidgetMemory.loadPeriod(context, modeKey))
    }

    val latestReceiptByCreditId = remember(data.payments) {
        val map = LinkedHashMap<String, CashflowEntry>()
        data.payments
            .asSequence()
            .filter { it.creditId.isNotBlank() }
            .sortedByDescending { it.paidAtMillis }
            .forEach { entry ->
                if (!map.containsKey(entry.creditId)) {
                    map[entry.creditId] = entry
                }
            }
        map
    }

    val allActiveRows = remember(data.credits, latestReceiptByCreditId) {
        val now = System.currentTimeMillis()
        data.credits
            .asSequence()
            .filter { !isCreditPaidOff(it) }
            .map { credit ->
                val dueNow = credit.installmentAmount
                    .coerceAtMost(credit.remainingBalance)
                    .coerceAtLeast(0L)
                PaymentWidgetRowModel(
                    credit = credit,
                    dueNowAmount = dueNow,
                    urgency = credit.dueUrgency(now),
                    frequency = credit.frequencyEnum(),
                    latestReceipt = latestReceiptByCreditId[credit.id]
                )
            }
            .sortedWith(
                compareBy<PaymentWidgetRowModel>(
                    { urgencySortRank(it.urgency) },
                    { if (it.credit.nextDueDateMillis > 0L) it.credit.nextDueDateMillis else Long.MAX_VALUE },
                    { it.credit.customerName.lowercase() }
                )
            )
            .toList()
    }

    val dailyCount = remember(allActiveRows) { allActiveRows.count { it.frequency == InstallmentFrequency.DAILY } }
    val weeklyCount = remember(allActiveRows) { allActiveRows.count { it.frequency == InstallmentFrequency.WEEKLY } }
    val monthlyCount = remember(allActiveRows) { allActiveRows.count { it.frequency == InstallmentFrequency.MONTHLY } }

    val filteredRows = remember(allActiveRows, selectedPeriod) {
        when (selectedPeriod) {
            PaymentWidgetPeriodFilter.ALL -> allActiveRows
            PaymentWidgetPeriodFilter.DAILY -> allActiveRows.filter { it.frequency == InstallmentFrequency.DAILY }
            PaymentWidgetPeriodFilter.WEEKLY -> allActiveRows.filter { it.frequency == InstallmentFrequency.WEEKLY }
            PaymentWidgetPeriodFilter.MONTHLY -> allActiveRows.filter { it.frequency == InstallmentFrequency.MONTHLY }
        }
    }

    val filteredDueTotal = remember(filteredRows) {
        filteredRows.sumOf { it.dueNowAmount }
    }

    val initialSavedPos = remember(modeKey, selectedPeriod) {
        DashboardPaymentWidgetMemory.loadPosition(context, modeKey, selectedPeriod)
    }
    val listState = remember(modeKey) {
        LazyListState(
            firstVisibleItemIndex = initialSavedPos.first,
            firstVisibleItemScrollOffset = initialSavedPos.second
        )
    }
    BindScrollPerformanceGate(listState)

    // Restore exact saved position whenever period filter or operating mode changes
    LaunchedEffect(modeKey, selectedPeriod, filteredRows.size) {
        val (savedIndex, savedOffset) = DashboardPaymentWidgetMemory.loadPosition(context, modeKey, selectedPeriod)
        if (filteredRows.isNotEmpty()) {
            val clampedIndex = savedIndex.coerceIn(0, (filteredRows.size - 1).coerceAtLeast(0))
            if (listState.firstVisibleItemIndex != clampedIndex ||
                (clampedIndex == savedIndex && listState.firstVisibleItemScrollOffset != savedOffset)
            ) {
                listState.scrollToItem(
                    index = clampedIndex,
                    scrollOffset = if (clampedIndex == savedIndex) savedOffset else 0
                )
            }
        }
    }

    // Continuously persist exact scroll index & offset so position survives payment, print, tab switch & relaunch
    LaunchedEffect(listState, modeKey, selectedPeriod) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (idx, off) ->
                DashboardPaymentWidgetMemory.savePosition(context, modeKey, selectedPeriod, idx, off)
            }
    }

    val visibleIndexOneBased by remember(listState, filteredRows.size) {
        derivedStateOf {
            if (filteredRows.isEmpty()) 0
            else (listState.firstVisibleItemIndex + 1).coerceIn(1, filteredRows.size)
        }
    }
    val isScrolledDown by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 36
        }
    }

    val widgetShape = RoundedCornerShape(24.dp)
    val outerBorder = if (hasCrystalBlur) {
        null
    } else {
        cardBorderForAppearance(appearance) ?: BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isDarkSurface) 10.dp else 6.dp,
                shape = widgetShape,
                ambientColor = Color.Black.copy(alpha = if (isDarkSurface) 0.42f else 0.12f),
                spotColor = Color.Black.copy(alpha = if (isDarkSurface) 0.48f else 0.16f),
                clip = false
            )
            .then(
                if (hasCrystalBlur) {
                    Modifier.crystalGlassBackdrop(
                        cornerRadiusDp = 24.dp,
                        tintColor = if (isDarkSurface) {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        tintAlpha = if (isDarkSurface) 0.78f else 0.80f,
                        drawCrystalRim = true
                    )
                } else {
                    Modifier
                        .clip(widgetShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f))
                        .then(
                            if (outerBorder != null) {
                                Modifier.border(outerBorder, widgetShape)
                            } else {
                                Modifier
                            }
                        )
                }
            )
            .testTag("dashboard_payment_widget")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Widget Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.tertiary
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isHutangMode) {
                                Icons.Rounded.AccountBalanceWallet
                            } else {
                                Icons.Rounded.Payments
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isHutangMode) "Pembayaran Piutang" else "Pembayaran Kredit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${allActiveRows.size} belum lunas • Bayar & cetak struk",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (filteredRows.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = isScrolledDown) {
                                playSound(SoundEvent.NAVIGATION)
                                coroutineScope.launch {
                                    listState.animateScrollToItem(0, 0)
                                }
                            }
                            .testTag("dashboard_payment_position_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isScrolledDown) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (isScrolledDown) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.BookmarkAdded
                                },
                                contentDescription = if (isScrolledDown) "Kembali ke atas" else "Posisi tersimpan",
                                tint = if (isScrolledDown) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$visibleIndexOneBased/${filteredRows.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = if (isScrolledDown) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            // 2. Period Selector Tabs: Semua | Harian | Mingguan | Bulanan
            val periodCounts = remember(allActiveRows.size, dailyCount, weeklyCount, monthlyCount) {
                mapOf(
                    PaymentWidgetPeriodFilter.ALL to allActiveRows.size,
                    PaymentWidgetPeriodFilter.DAILY to dailyCount,
                    PaymentWidgetPeriodFilter.WEEKLY to weeklyCount,
                    PaymentWidgetPeriodFilter.MONTHLY to monthlyCount
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PaymentWidgetPeriodFilter.entries.forEach { period ->
                    val isSelected = selectedPeriod == period
                    val count = periodCounts[period] ?: 0
                    val pillBg by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isDarkSurface) 0.72f else 0.85f)
                        },
                        animationSpec = tween(160),
                        label = "period_pill_bg_${period.name}"
                    )
                    val pillContent by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = tween(160),
                        label = "period_pill_fg_${period.name}"
                    )

                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                if (selectedPeriod != period) {
                                    playSound(SoundEvent.NAVIGATION)
                                    DashboardPaymentWidgetMemory.savePosition(
                                        context,
                                        modeKey,
                                        selectedPeriod,
                                        listState.firstVisibleItemIndex,
                                        listState.firstVisibleItemScrollOffset
                                    )
                                    selectedPeriod = period
                                    DashboardPaymentWidgetMemory.savePeriod(context, modeKey, period)
                                }
                            }
                            .testTag("dashboard_payment_period_${period.tagSuffix}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) {
                                        Color.White.copy(alpha = 0.25f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    },
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = period.labelId,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                color = pillContent,
                                maxLines = 1
                            )
                            Surface(
                                color = if (isSelected) {
                                    Color.White.copy(alpha = 0.22f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = count.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Active Period Total Bill Summary Strip
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDarkSurface) 0.42f else 0.52f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (selectedPeriod) {
                            PaymentWidgetPeriodFilter.ALL -> "Belum Lunas (${filteredRows.size} tagihan)"
                            else -> "Belum Lunas ${selectedPeriod.labelId} (${filteredRows.size})"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (maskBalances) "Rp ••••••" else FormatUtils.formatRupiah(filteredDueTotal),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                modifier = Modifier.padding(horizontal = 14.dp)
            )

            // 4. Internally Scrollable Customer Bills List
            if (filteredRows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (selectedPeriod == PaymentWidgetPeriodFilter.ALL) {
                                if (isHutangMode) "Semua piutang sudah lunas" else "Semua kredit sudah lunas"
                            } else {
                                "Tidak ada tagihan ${selectedPeriod.labelId.lowercase()} yang belum lunas"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tagihan yang belum lunas akan otomatis tampil di sini untuk pembayaran cepat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(listViewportHeight)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("dashboard_payment_widget_list"),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 10.dp,
                            bottom = 12.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        flingBehavior = rememberSmoothVerticalFlingBehavior()
                    ) {
                        itemsIndexed(
                            items = filteredRows,
                            key = { _, row -> row.credit.id }
                        ) { _, row ->
                            DashboardPaymentWidgetItemRow(
                                row = row,
                                isDarkSurface = isDarkSurface,
                                maskBalances = maskBalances,
                                isRecentlyPaid = lastPaidCreditId == row.credit.id,
                                onPayClick = { onPayClick(row.credit) },
                                onPrintReceiptClick = row.latestReceipt?.let { receipt ->
                                    { onPrintReceiptClick(receipt) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardPaymentWidgetItemRow(
    row: PaymentWidgetRowModel,
    isDarkSurface: Boolean,
    maskBalances: Boolean,
    isRecentlyPaid: Boolean,
    onPayClick: () -> Unit,
    onPrintReceiptClick: (() -> Unit)?
) {
    val credit = row.credit
    val freqStyle = remember(row.frequency, isDarkSurface) {
        when (row.frequency) {
            InstallmentFrequency.DAILY -> Triple(
                if (isDarkSurface) Color(0xFF143C32) else Color(0xFFDFF6EE),
                if (isDarkSurface) Color(0xFF6FE4C1) else Color(0xFF0A6C52),
                "Harian"
            )
            InstallmentFrequency.WEEKLY -> Triple(
                if (isDarkSurface) Color(0xFF423112) else Color(0xFFFFF1D6),
                if (isDarkSurface) Color(0xFFFFCA68) else Color(0xFF9A5B00),
                "Mingguan"
            )
            InstallmentFrequency.MONTHLY -> Triple(
                if (isDarkSurface) Color(0xFF1C2D4F) else Color(0xFFE3ECFF),
                if (isDarkSurface) Color(0xFF95B8FF) else Color(0xFF1E4C9A),
                "Bulanan"
            )
        }
    }

    val urgencyBadge = when (row.urgency) {
        DueUrgency.OVERDUE -> Triple(
            if (isDarkSurface) Color(0xFF5A1F25) else Color(0xFFFDE2E4),
            if (isDarkSurface) Color(0xFFFFB4BC) else Color(0xFFB3261E),
            "Telat"
        )
        DueUrgency.DUE_TODAY -> Triple(
            if (isDarkSurface) Color(0xFF47330E) else Color(0xFFFFF3CD),
            if (isDarkSurface) Color(0xFFFFD479) else Color(0xFF8C5300),
            "Hari Ini"
        )
        DueUrgency.DUE_SOON -> Triple(
            if (isDarkSurface) Color(0xFF1A3A36) else Color(0xFFE1F5F2),
            if (isDarkSurface) Color(0xFF7ADFD3) else Color(0xFF0D6960),
            "Segera"
        )
        else -> null
    }

    val cardContainer = if (isRecentlyPaid) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDarkSurface) 0.56f else 0.72f)
    } else if (isDarkSurface) {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f)
    }
    val cardBorderColor = if (isRecentlyPaid) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    } else if (isDarkSurface) {
        Color.White.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardContainer,
        border = BorderStroke(1.dp, cardBorderColor),
        shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_payment_row_${credit.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = credit.customerName.ifBlank { "Tanpa Nama" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            color = freqStyle.first,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = freqStyle.third,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = freqStyle.second,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (urgencyBadge != null) {
                            Surface(
                                color = urgencyBadge.first,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = urgencyBadge.third,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = urgencyBadge.second,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = buildString {
                            if (credit.productName.isNotBlank()) {
                                append(credit.productName)
                                append(" • ")
                            }
                            append("${credit.paidInstallments}/${credit.totalInstallments}")
                            if (isRecentlyPaid) {
                                append(" • Baru dibayar")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isRecentlyPaid) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (isRecentlyPaid) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom line: Tagihan amount + Sisa on left, Print Struk + Bayar button on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (maskBalances) "Rp ••••••" else FormatUtils.formatRupiah(row.dueNowAmount),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                    Text(
                        text = if (maskBalances) {
                            "Sisa Rp ••••••"
                        } else {
                            "Sisa ${FormatUtils.formatRupiah(credit.remainingBalance)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (onPrintReceiptClick != null) {
                        IconButton(
                            onClick = onPrintReceiptClick,
                            modifier = Modifier.testTag("dashboard_payment_print_button_${credit.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Print,
                                    contentDescription = "Cetak struk terakhir ${credit.customerName}",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .tactilePressScale()
                            .clickable(onClick = onPayClick)
                            .testTag("dashboard_payment_pay_button_${credit.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Payments,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Bayar",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            LinearProgressIndicator(
                progress = { credit.progressFraction() },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 4.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
        }
    }
}

private fun urgencySortRank(urgency: DueUrgency): Int = when (urgency) {
    DueUrgency.OVERDUE -> 0
    DueUrgency.DUE_TODAY -> 1
    DueUrgency.DUE_SOON -> 2
    DueUrgency.UPCOMING -> 3
    DueUrgency.PAID_OFF -> 4
}
