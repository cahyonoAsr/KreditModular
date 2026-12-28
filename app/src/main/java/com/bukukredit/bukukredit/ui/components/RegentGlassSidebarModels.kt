package com.bukukredit.bukukredit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.model.SharedBadDebtCustomer
import com.bukukredit.bukukredit.data.preferences.AppNuanceStyle
import kotlin.math.abs

enum class RegentSidebarPanelMode {
    TUCKED_EDGE,
    COLLAPSED_RAIL,
    EXPANDED_MAIN,
    EXPANDED_ALERTS
}

@Immutable
data class RegentSidebarAlertItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val timeTag: String,
    val avatarColorHex: Long,
    val isUrgent: Boolean,
    val opensOverdueRegistry: Boolean
)

object RegentGlassSidebarLogic {
    val AVATAR_COLORS = listOf(
        0xFF4F46E5L, // Indigo Blue (matches Design team)
        0xFF9333EAL, // Electric Violet (matches App team)
        0xFFF59E0BL, // Warm Amber (matches Lead bot)
        0xFF10B981L  // Vivid Emerald-Teal (matches Support)
    )

    val CTA_GRADIENT_COLORS = listOf(
        Color(0xFF7C3AED),
        Color(0xFFA855F7),
        Color(0xFFEC4899)
    )

    val PRISM_BRAND_COLORS = listOf(
        Color(0xFF3B82F6),
        Color(0xFF7C3AED),
        Color(0xFFEC4899),
        Color(0xFFFB923C)
    )

    fun stepBack(current: RegentSidebarPanelMode): RegentSidebarPanelMode = when (current) {
        RegentSidebarPanelMode.EXPANDED_ALERTS -> RegentSidebarPanelMode.EXPANDED_MAIN
        RegentSidebarPanelMode.EXPANDED_MAIN -> RegentSidebarPanelMode.COLLAPSED_RAIL
        RegentSidebarPanelMode.COLLAPSED_RAIL -> RegentSidebarPanelMode.COLLAPSED_RAIL
        RegentSidebarPanelMode.TUCKED_EDGE -> RegentSidebarPanelMode.TUCKED_EDGE
    }

    fun toggleExpandCollapse(current: RegentSidebarPanelMode): RegentSidebarPanelMode = when (current) {
        RegentSidebarPanelMode.TUCKED_EDGE -> RegentSidebarPanelMode.EXPANDED_MAIN
        RegentSidebarPanelMode.COLLAPSED_RAIL -> RegentSidebarPanelMode.EXPANDED_MAIN
        RegentSidebarPanelMode.EXPANDED_MAIN,
        RegentSidebarPanelMode.EXPANDED_ALERTS -> RegentSidebarPanelMode.COLLAPSED_RAIL
    }

    fun openAlertsPanel(current: RegentSidebarPanelMode): RegentSidebarPanelMode =
        RegentSidebarPanelMode.EXPANDED_ALERTS

    fun tuckToEdge(): RegentSidebarPanelMode = RegentSidebarPanelMode.TUCKED_EDGE

    fun restoreFromEdge(): RegentSidebarPanelMode = RegentSidebarPanelMode.COLLAPSED_RAIL

    fun extractInitial(text: String, fallback: String = "B"): String {
        val clean = text.trim()
        val firstAlphaNum = clean.firstOrNull { it.isLetterOrDigit() }
        return firstAlphaNum?.uppercaseChar()?.toString() ?: fallback
    }

    fun buildLiveAlertItems(
        credits: List<CreditContract>,
        badDebtCustomers: List<SharedBadDebtCustomer>,
        nowMillis: Long = System.currentTimeMillis(),
        maxItems: Int = 8
    ): List<RegentSidebarAlertItem> {
        val items = mutableListOf<RegentSidebarAlertItem>()
        val seenKeys = mutableSetOf<String>()

        // 1) Active credits that are overdue or have automatic 10% late penalty applied
        val urgentCredits = credits
            .filter { it.statusEnum() == CreditStatus.ACTIVE && it.remainingBalance > 0L }
            .map { credit ->
                val overdue = credit.isOverduePastFinalDue(nowMillis)
                val hasPenalty = credit.hasAppliedLatePenalty()
                val dueMillis = credit.effectiveFinalDueDateMillis()
                val daysUntilDue = if (dueMillis > 0L) {
                    ((dueMillis - nowMillis) / 86_400_000L).toInt()
                } else {
                    Int.MAX_VALUE
                }
                Triple(credit, overdue || hasPenalty, daysUntilDue)
            }
            .filter { (_, isOverdueOrPenalized, daysUntilDue) ->
                isOverdueOrPenalized || daysUntilDue <= 3
            }
            .sortedWith(compareByDescending<Triple<CreditContract, Boolean, Int>> { it.second }.thenBy { it.third })

        urgentCredits.forEachIndexed { idx, (credit, isUrgent, daysUntilDue) ->
            val key = "credit_${credit.id}"
            if (items.size >= maxItems || !seenKeys.add(key)) return@forEachIndexed
            val subtitle = when {
                credit.hasAppliedLatePenalty() ->
                    "Denda ${credit.formattedLatePenaltyRateLabel()} (x${credit.effectiveLatePenaltyPeriodsApplied()}) • Sisa ${FormatUtils.formatRupiah(credit.remainingBalance)}"
                daysUntilDue < 0 ->
                    "Lewat jatuh tempo ${abs(daysUntilDue)}h • Sisa ${FormatUtils.formatRupiah(credit.remainingBalance)}"
                daysUntilDue == 0 ->
                    "Jatuh tempo hari ini • Sisa ${FormatUtils.formatRupiah(credit.remainingBalance)}"
                else ->
                    "Jatuh tempo ${daysUntilDue}h lagi • ${credit.productName.ifBlank { "Kredit" }}"
            }
            val tag = when {
                daysUntilDue < 0 -> "${abs(daysUntilDue)}h lalu"
                daysUntilDue == 0 -> "Hari ini"
                else -> "${daysUntilDue}h lagi"
            }
            items += RegentSidebarAlertItem(
                id = key,
                title = credit.customerName.ifBlank { "Pelanggan" },
                subtitle = subtitle,
                timeTag = tag,
                avatarColorHex = AVATAR_COLORS[idx % AVATAR_COLORS.size],
                isUrgent = isUrgent,
                opensOverdueRegistry = false
            )
        }

        // 2) Bad debt registry records
        badDebtCustomers.forEachIndexed { idx, record ->
            val key = "bad_${record.id.ifBlank { record.customerName }}"
            if (items.size >= maxItems || !seenKeys.add(key)) return@forEachIndexed
            items += RegentSidebarAlertItem(
                id = key,
                title = record.customerName.ifBlank { "Daftar Macet" },
                subtitle = record.reason.ifBlank {
                    "Blacklist macet • Sisa ${FormatUtils.formatRupiah(record.outstandingAmount)}"
                },
                timeTag = if (record.overdueDays > 0) "${record.overdueDays}h" else "Macet",
                avatarColorHex = AVATAR_COLORS[(items.size + idx) % AVATAR_COLORS.size],
                isUrgent = true,
                opensOverdueRegistry = true
            )
        }

        return items
    }
}

@Composable
fun RegentBrandMonogramBadge(
    letter: String,
    sizeDp: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val monogram = remember(letter) { RegentGlassSidebarLogic.extractInitial(letter, "B") }
    Box(
        modifier = modifier
            .size(sizeDp)
            .shadow(
                elevation = 6.dp,
                shape = CircleShape,
                ambientColor = Color(0xFF7C3AED).copy(alpha = 0.25f),
                spotColor = Color(0xFFEC4899).copy(alpha = 0.28f),
                clip = false
            )
            .clip(CircleShape)
            .background(Color.White)
            .border(1.dp, Color.White.copy(alpha = 0.90f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = monogram,
            style = TextStyle(
                brush = Brush.linearGradient(RegentGlassSidebarLogic.PRISM_BRAND_COLORS),
                fontSize = (sizeDp.value * 0.52f).sp,
                fontWeight = FontWeight.ExtraBold
            )
        )
    }
}

/**
 * 100% faithful Regent Studio glowing Violet-to-Magenta pill toggle switch (frames 00:11–00:12).
 */
@Composable
fun RegentNightModeSwitch(
    checked: Boolean,
    useDarkGlass: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
        label = "regent_night_switch_thumb"
    )
    val trackBorderColor by animateColorAsState(
        targetValue = if (checked) Color(0xFFF472B6).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.34f),
        animationSpec = tween(200),
        label = "regent_night_switch_border"
    )
    val offTrackColor = if (useDarkGlass) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.Black.copy(alpha = 0.18f)
    }

    Box(
        modifier = modifier
            .size(width = 48.dp, height = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 26.dp)
                .shadow(
                    elevation = if (checked) 10.dp else 2.dp,
                    shape = CircleShape,
                    ambientColor = if (checked) Color(0xFFEC4899) else Color.Black.copy(alpha = 0.15f),
                    spotColor = if (checked) Color(0xFF8B5CF6) else Color.Black.copy(alpha = 0.18f),
                    clip = false
                )
                .clip(CircleShape)
                .then(
                    if (checked) {
                        Modifier.background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF7C3AED), Color(0xFFA855F7), Color(0xFFEC4899))
                            )
                        )
                    } else {
                        Modifier.background(offTrackColor)
                    }
                )
                .border(1.dp, trackBorderColor, CircleShape),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(20.dp)
                    .shadow(3.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/**
 * Side-by-side miniature preview cards in Settings so users can pick between
 * Nova Studio and Regent Glass Sidebar in one tap.
 */
@Composable
fun NuanceStyleSelectorGrid(
    selectedNuance: AppNuanceStyle,
    onSelectNuance: (AppNuanceStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Pilih Nuansa Tampilan",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NuancePreviewCard(
                style = AppNuanceStyle.NOVA_STUDIO,
                selected = selectedNuance == AppNuanceStyle.NOVA_STUDIO,
                onClick = { onSelectNuance(AppNuanceStyle.NOVA_STUDIO) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_nuance_nova_studio")
            )
            NuancePreviewCard(
                style = AppNuanceStyle.REGENT_GLASS_SIDEBAR,
                selected = selectedNuance == AppNuanceStyle.REGENT_GLASS_SIDEBAR,
                onClick = { onSelectNuance(AppNuanceStyle.REGENT_GLASS_SIDEBAR) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_nuance_regent_glass")
            )
        }
        NuancePreviewCard(
            style = AppNuanceStyle.LIQUID_GLASS,
            selected = selectedNuance == AppNuanceStyle.LIQUID_GLASS,
            onClick = { onSelectNuance(AppNuanceStyle.LIQUID_GLASS) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_nuance_liquid_glass")
        )
    }
}

@Composable
private fun NuancePreviewCard(
    style: AppNuanceStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRegent = style == AppNuanceStyle.REGENT_GLASS_SIDEBAR
    val isLiquid = style == AppNuanceStyle.LIQUID_GLASS
    val borderBrush = if (selected) {
        when {
            isLiquid -> Brush.linearGradient(listOf(Color(0xFF0A84FF), Color(0xFF38BDF8), Color(0xFF6366F1)))
            isRegent -> Brush.linearGradient(RegentGlassSidebarLogic.CTA_GRADIENT_COLORS)
            else -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
        }
    } else {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        )
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
        },
        border = BorderStroke(if (selected) 1.8.dp else 1.dp, borderBrush),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Miniature live-style visual swatch
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            isLiquid -> Brush.linearGradient(
                                listOf(
                                    Color(0xFF0B1F3A),
                                    Color(0xFF0284C7),
                                    Color(0xFF38BDF8),
                                    Color(0xFF1E3A8A)
                                )
                            )
                            isRegent -> Brush.linearGradient(
                                listOf(
                                    Color(0xFF1A1C2C),
                                    Color(0xFF4C1D95),
                                    Color(0xFFBE185D),
                                    Color(0xFF3E2723)
                                )
                            )
                            else -> Brush.linearGradient(
                                listOf(
                                    Color(0xFFEBD9C1),
                                    Color(0xFFD9B892),
                                    Color(0xFFC29870)
                                )
                            )
                        }
                    )
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = if (isLiquid || isRegent) 0.42f else 0.55f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(6.dp)
            ) {
                if (isLiquid) {
                    // Miniature Apple Liquid Glass silhouette: standard floating top nav bar + crystal card + liquid glass bottom pill
                    Column(
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(15.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.24f))
                                .border(0.9.dp, Color.White.copy(alpha = 0.88f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.72f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.44f))
                                    .border(0.8.dp, Color.White, CircleShape)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .border(0.7.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth(0.90f)
                                .height(18.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.20f))
                                .border(1.1.dp, Color.White.copy(alpha = 0.92f), CircleShape)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(12.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.76f))
                                    .border(0.8.dp, Color.White, CircleShape)
                            )
                            repeat(4) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .border(0.9.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                                )
                            }
                        }
                    }
                } else if (isRegent) {
                    // Miniature Regent Glass Top Navigation silhouette (floating top glass card + glowing violet-magenta CTA)
                    Column(
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF141524).copy(alpha = 0.56f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.68f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.42f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEC4899))
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF131422).copy(alpha = 0.58f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.50f), RoundedCornerShape(9.dp))
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(9.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(
                                        Brush.horizontalGradient(RegentGlassSidebarLogic.CTA_GRADIENT_COLORS)
                                    )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF38BDF8)))
                                    Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF34D399)))
                                    Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFFFB923C)))
                                }
                                Box(
                                    modifier = Modifier
                                        .width(14.dp)
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(RegentGlassSidebarLogic.CTA_GRADIENT_COLORS)
                                        )
                                )
                            }
                        }
                    }
                } else {
                    // Miniature Nova Studio floating top cards silhouette
                    Column(
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFFFF8EE).copy(alpha = 0.78f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 5.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(0xFF3E784B))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFFFFF8EE).copy(alpha = 0.68f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.80f), RoundedCornerShape(9.dp))
                                .padding(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF3E784B).copy(alpha = 0.35f))
                            )
                        }
                    }
                }

                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Aktif",
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(16.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = style.labelId,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = style.subtitleId,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp
                )
            }
        }
    }
}
