package com.bukukredit.bukukredit.ui.screens

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.DueUrgency
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.service.LocalAppSoundPlayer
import com.bukukredit.bukukredit.service.SoundEvent
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.BindScrollPerformanceGate
import com.bukukredit.bukukredit.ui.theme.JetBrainsMonoFontFamily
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
 * Remembers BOTH the selected period dropdown (Belum Lunas / Harian / Mingguan / Bulanan) and the
 * exact scroll position (item index + pixel offset) per operating mode and period across payments,
 * tab switches, and app restarts.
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
    val frequency: InstallmentFrequency
)

/**
 * Interactive, internally-scrollable Kredit & Piutang Payment Widget for Beranda.
 * - Combines the period dropdown (Belum Lunas / Harian / Mingguan / Bulanan) and scroll position
 *   indicator into one sleek header capsule.
 * - Fills the exact remaining screen height cleanly so Beranda stays locked to the viewport while
 *   only the customer bill list inside scrolls smoothly.
 * - Remembers active period filter and exact scroll position persistently across payments & relaunch.
 */
@Composable
fun DashboardPaymentWidget(
    data: LedgerWorkspaceData,
    lastPaidCreditId: String?,
    onPayClick: (CreditContract) -> Unit,
    modifier: Modifier = Modifier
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
    var periodMenuExpanded by remember { mutableStateOf(false) }

    val allActiveRows = remember(data.credits) {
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
                    frequency = credit.frequencyEnum()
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

    val periodCounts = remember(allActiveRows.size, dailyCount, weeklyCount, monthlyCount) {
        mapOf(
            PaymentWidgetPeriodFilter.ALL to allActiveRows.size,
            PaymentWidgetPeriodFilter.DAILY to dailyCount,
            PaymentWidgetPeriodFilter.WEEKLY to weeklyCount,
            PaymentWidgetPeriodFilter.MONTHLY to monthlyCount
        )
    }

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

    // Restore exact saved position ONLY when period filter or operating mode changes (or initial
    // non-empty load), NOT on every filteredRows.size change after paying a bill so the list
    // never jumps after Pay & Print.
    val hasRows = filteredRows.isNotEmpty()
    LaunchedEffect(modeKey, selectedPeriod, hasRows) {
        if (!hasRows) return@LaunchedEffect
        val (savedIndex, savedOffset) = DashboardPaymentWidgetMemory.loadPosition(context, modeKey, selectedPeriod)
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

    // Continuously persist exact scroll index & offset so position survives payment, tab switch & relaunch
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

    val chevronRotation by animateFloatAsState(
        targetValue = if (periodMenuExpanded) 180f else 0f,
        animationSpec = tween(180),
        label = "period_dropdown_chevron"
    )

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
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Unified Widget Header: Title on left + Merged [Period Dropdown | ^ 1/N] Capsule on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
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
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isHutangMode) "Pembayaran Piutang" else "Pembayaran Kredit",
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${allActiveRows.size} belum lunas",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Merged Period Filter Dropdown + Saved Position Indicator Capsule
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                                    alpha = if (isDarkSurface) 0.88f else 0.94f
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = if (periodMenuExpanded || isScrolledDown) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)
                                },
                                shape = RoundedCornerShape(999.dp)
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Segment: Period Filter Dropdown Trigger (Belum Lunas / Harian / Mingguan / Bulanan)
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable {
                                    playSound(SoundEvent.NAVIGATION)
                                    periodMenuExpanded = true
                                }
                                .padding(
                                    start = 10.dp,
                                    end = if (filteredRows.isNotEmpty()) 6.dp else 10.dp
                                )
                                .testTag("dashboard_payment_period_dropdown"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = selectedPeriod.labelId,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Pilih periode tagihan",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(chevronRotation)
                            )
                        }

                        // Right Segment: Position Indicator (^ 1/8) combined seamlessly inside the same pill
                        if (filteredRows.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(18.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            )
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clickable(enabled = isScrolledDown) {
                                        playSound(SoundEvent.NAVIGATION)
                                        coroutineScope.launch {
                                            listState.animateScrollToItem(0, 0)
                                        }
                                    }
                                    .background(
                                        if (isScrolledDown) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.70f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .padding(start = 7.dp, end = 9.dp)
                                    .testTag("dashboard_payment_position_badge"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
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
                                    modifier = Modifier.size(13.dp)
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
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = periodMenuExpanded,
                        onDismissRequest = { periodMenuExpanded = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        PaymentWidgetPeriodFilter.entries.forEach { period ->
                            val isSelected = selectedPeriod == period
                            val count = periodCounts[period] ?: 0
                            DropdownMenuItem(
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .testTag("dashboard_payment_period_${period.tagSuffix}"),
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = period.labelId,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        Surface(
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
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
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Aktif",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    periodMenuExpanded = false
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
                            )
                        }
                    }
                }
            }

            // 2. Compact Active Period Total Bill Summary Strip
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDarkSurface) 0.40f else 0.50f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (selectedPeriod) {
                            PaymentWidgetPeriodFilter.ALL -> "Target Bayar (${filteredRows.size} cicilan)"
                            else -> "Target Bayar ${selectedPeriod.labelId} (${filteredRows.size} cicilan)"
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
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            // 3. Internally Scrollable Customer Bills List filling exact remaining screen height
            if (filteredRows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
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
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("dashboard_payment_widget_list"),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 10.dp,
                        bottom = 12.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            onPayClick = { onPayClick(row.credit) }
                        )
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
    onPayClick: () -> Unit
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
                .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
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

            // Bottom line: Tagihan amount + Sisa on left, Bayar button on right (no print icon)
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
                            .padding(horizontal = 14.dp),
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

            LinearProgressIndicator(
                progress = { credit.progressFraction() },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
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
