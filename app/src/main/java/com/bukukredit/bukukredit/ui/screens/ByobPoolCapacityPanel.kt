package com.bukukredit.bukukredit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.ByobPoolCapacityCalculator
import com.bukukredit.bukukredit.data.firebase.FirebasePlanTier
import com.bukukredit.bukukredit.data.firebase.FirebaseQuotaMetricBar
import com.bukukredit.bukukredit.data.firebase.OverallPoolMemorySummary
import com.bukukredit.bukukredit.data.firebase.PoolCapacityHealth
import com.bukukredit.bukukredit.data.firebase.PoolServerAllocationStatus
import com.bukukredit.bukukredit.data.firebase.PoolServerCapacitySnapshot
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.ui.theme.LedgerTokens

/**
 * Memory-style Capacity & Auto-Overflow Dashboard for Master Super User's Auto-BYOB Server Pool.
 * Displays:
 * - Animated circular memory ring & segmented multi-pool bar (like Android Storage Manager)
 * - Real-time Auto-Overflow routing indicator (Pool #1 -> Pool #2 -> Pool #3 when full)
 * - Expandable official Firebase Spark (Free) vs Blaze plan quota reference in plain Indonesian
 * - Individual per-server memory cards with expandable 4-metric Firebase quota bars & quota editor
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ByobPoolCapacityPanel(
    summary: OverallPoolMemorySummary,
    isMutating: Boolean,
    onTogglePoolServer: (ByobPoolServer, Boolean) -> Unit,
    onDeletePoolServer: (ByobPoolServer) -> Unit,
    onUpdatePoolCapacity: (
        server: ByobPoolServer,
        firebasePlan: String,
        maxTenants: Int,
        priorityOrder: Int,
        onDone: () -> Unit
    ) -> Unit,
    onRepairPoolServer: (ByobPoolServer) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showFirebasePlanDetails by remember { mutableStateOf(false) }
    var editingSnapshot by remember { mutableStateOf<PoolServerCapacitySnapshot?>(null) }

    val segmentPalette = listOf(
        LedgerTokens.InflowGreen,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        LedgerTokens.DueSoonAmber,
        MaterialTheme.colorScheme.secondary
    )

    val overallAccent = when (summary.health) {
        PoolCapacityHealth.HEALTHY -> LedgerTokens.InflowGreen
        PoolCapacityHealth.WARNING -> LedgerTokens.DueSoonAmber
        PoolCapacityHealth.CRITICAL -> MaterialTheme.colorScheme.error
        PoolCapacityHealth.EMPTY -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("byob_pool_capacity_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. HERO MEMORY GAUGE CARD (Android Storage-style overview)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, overallAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            overallAccent.copy(alpha = 0.14f),
                            MaterialTheme.colorScheme.surfaceContainerLow,
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Animated Circular Memory Gauge Ring
                    PoolMemoryCircularGauge(
                        fraction = summary.overallUsageFraction,
                        percent = summary.overallUsagePercent,
                        accentColor = overallAccent,
                        modifier = Modifier.size(82.dp)
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = overallAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Memori Kapasitas Pool",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = if (summary.activePoolServers > 0) {
                                "${summary.totalAssignedTenants} / ${summary.totalMaxTenants} Toko Terisi"
                            } else {
                                "0 Server Aktif"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                summary.activePoolServers == 0 ->
                                    "Tambahkan proyek Pool agar klien tinggal install & login."
                                summary.allActivePoolsFull ->
                                    "0 slot tersisa • Tambah Pool #${summary.totalPoolServers + 1} segera!"
                                else ->
                                    "Tersisa ${summary.totalRemainingSlots} slot toko siap pakai"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = overallAccent,
                            fontWeight = FontWeight.SemiBold
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            MiniStatusPill(
                                label = "Aktif: ${summary.activePoolServers}",
                                tint = LedgerTokens.InflowGreen
                            )
                            if (summary.standbyPoolServers > 0) {
                                MiniStatusPill(
                                    label = "Siaga: ${summary.standbyPoolServers}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (summary.fullPoolServers > 0) {
                                MiniStatusPill(
                                    label = "Penuh: ${summary.fullPoolServers}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                // Segmented Multi-Pool Memory Bar (like Android Storage breakdown)
                if (summary.activePoolServers > 0 && summary.totalMaxTenants > 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val activeSnaps = summary.snapshots.filter {
                            it.status != PoolServerAllocationStatus.PAUSED
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            activeSnaps.forEachIndexed { idx, snap ->
                                val weight = (snap.assignedTenants.toFloat() / summary.totalMaxTenants.toFloat())
                                    .coerceAtLeast(0f)
                                if (weight > 0.004f) {
                                    val segColor = if (snap.status == PoolServerAllocationStatus.FULL_OVERFLOWED) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        segmentPalette[idx % segmentPalette.size]
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(weight)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(segColor)
                                    )
                                }
                            }
                            val remainingWeight = (summary.totalRemainingSlots.toFloat() / summary.totalMaxTenants.toFloat())
                                .coerceAtLeast(0f)
                            if (remainingWeight > 0.004f) {
                                Spacer(modifier = Modifier.weight(remainingWeight))
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            activeSnaps.forEachIndexed { idx, snap ->
                                val dotColor = if (snap.status == PoolServerAllocationStatus.FULL_OVERFLOWED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    segmentPalette[idx % segmentPalette.size]
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Text(
                                        text = "#${snap.priorityOrder} (${snap.assignedTenants}/${snap.maxTenants})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.outlineVariant)
                                )
                                Text(
                                    text = "Kosong (${summary.totalRemainingSlots})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Auto-Overflow Live Routing Status Banner
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = overallAccent.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, overallAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                summary.allActivePoolsFull -> Icons.Rounded.Warning
                                summary.activePoolServers > 0 -> Icons.Rounded.SwapHoriz
                                else -> Icons.Rounded.Info
                            },
                            contentDescription = null,
                            tint = overallAccent,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = summary.routingHeadline,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = summary.routingDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Aggregate Firebase Quota Strip (Storage, Daily Reads, Daily Writes)
                if (summary.activePoolServers > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactQuotaChip(
                            title = "Penyimpanan",
                            value = "${ByobPoolCapacityCalculator.formatStorageMb(summary.totalEstimatedStorageMb)} / ${ByobPoolCapacityCalculator.formatStorageMb(summary.totalStorageQuotaMb)}",
                            modifier = Modifier.weight(1f)
                        )
                        CompactQuotaChip(
                            title = "Baca / Hari",
                            value = "${ByobPoolCapacityCalculator.formatCompactNumber(summary.totalEstimatedDailyReads)} / ${ByobPoolCapacityCalculator.formatCompactNumber(summary.totalDailyReadsQuota)}",
                            modifier = Modifier.weight(1f)
                        )
                        CompactQuotaChip(
                            title = "Tulis / Hari",
                            value = "${ByobPoolCapacityCalculator.formatCompactNumber(summary.totalEstimatedDailyWrites)} / ${ByobPoolCapacityCalculator.formatCompactNumber(summary.totalDailyWritesQuota)}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Expandable Official Firebase Plan Reference (Spark Free vs Blaze)
                TextButton(
                    onClick = { showFirebasePlanDetails = !showFirebasePlanDetails },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("byob_pool_firebase_plan_info_toggle")
                ) {
                    Icon(
                        imageVector = if (showFirebasePlanDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (showFirebasePlanDetails) {
                            "Tutup Rincian Kuota Paket Firebase"
                        } else {
                            "Lihat Rincian Kuota Paket Firebase (Spark vs Blaze)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                AnimatedVisibility(visible = showFirebasePlanDetails) {
                    FirebasePlanComparisonCard()
                }
            }
        }

        // 2. PER-SERVER MEMORY CARDS (ordered by Priority #1 -> #2 -> #3 ...)
        summary.snapshots.forEachIndexed { idx, snapshot ->
            val accentColor = when (snapshot.status) {
                PoolServerAllocationStatus.ACTIVE_RECEIVING -> LedgerTokens.InflowGreen
                PoolServerAllocationStatus.STANDBY_NEXT -> segmentPalette[idx % segmentPalette.size]
                PoolServerAllocationStatus.FULL_OVERFLOWED -> MaterialTheme.colorScheme.error
                PoolServerAllocationStatus.PAUSED -> MaterialTheme.colorScheme.outline
            }
            PoolServerMemoryCard(
                snapshot = snapshot,
                accentColor = accentColor,
                isMutating = isMutating,
                onToggle = { checked -> onTogglePoolServer(snapshot.server, checked) },
                onConfigureCapacity = { editingSnapshot = snapshot },
                onRepairServer = { onRepairPoolServer(snapshot.server) },
                onDelete = { onDeletePoolServer(snapshot.server) }
            )
        }
    }

    editingSnapshot?.let { snap ->
        ByobPoolCapacityConfigDialog(
            snapshot = snap,
            totalPoolCount = summary.totalPoolServers.coerceAtLeast(1),
            isMutating = isMutating,
            onDismiss = { editingSnapshot = null },
            onSave = { planCode, maxTenants, priorityOrder ->
                onUpdatePoolCapacity(snap.server, planCode, maxTenants, priorityOrder) {
                    editingSnapshot = null
                }
            }
        )
    }
}

@Composable
private fun PoolMemoryCircularGauge(
    fraction: Float,
    percent: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val animatedSweep by animateFloatAsState(
        targetValue = (fraction.coerceIn(0f, 1f) * 360f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "pool_memory_gauge_sweep"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 9.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedSweep > 0.5f) {
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${percent.coerceAtMost(999)}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor
            )
            Text(
                text = "Terpakai",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MiniStatusPill(
    label: String,
    tint: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(0.75.dp, tint.copy(alpha = 0.35f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun CompactQuotaChip(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PoolServerMemoryCard(
    snapshot: PoolServerCapacitySnapshot,
    accentColor: Color,
    isMutating: Boolean,
    onToggle: (Boolean) -> Unit,
    onConfigureCapacity: () -> Unit,
    onRepairServer: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    val barColor = when (snapshot.health) {
        PoolCapacityHealth.CRITICAL -> MaterialTheme.colorScheme.error
        PoolCapacityHealth.WARNING -> LedgerTokens.DueSoonAmber
        PoolCapacityHealth.HEALTHY -> LedgerTokens.InflowGreen
        PoolCapacityHealth.EMPTY -> MaterialTheme.colorScheme.outline
    }
    val animatedBarFraction by animateFloatAsState(
        targetValue = snapshot.slotUsageFraction.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "server_memory_bar_${snapshot.server.firebaseProjectId}"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (snapshot.status == PoolServerAllocationStatus.ACTIVE_RECEIVING) 1.5.dp else 1.dp,
            color = accentColor.copy(
                alpha = if (snapshot.status == PoolServerAllocationStatus.ACTIVE_RECEIVING) 0.65f else 0.30f
            )
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sa_pool_memory_card_${snapshot.server.firebaseProjectId}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header: Priority badge + label/projectId + Switch & Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "#${snapshot.priorityOrder}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentColor
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = snapshot.server.firebaseBackendLabel.ifBlank { snapshot.server.firebaseProjectId },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = snapshot.server.firebaseProjectId,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = snapshot.server.active && snapshot.server.autoAssignNewUsers,
                    enabled = !isMutating,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("sa_pool_toggle_${snapshot.server.firebaseProjectId}")
                )

                IconButton(
                    onClick = onDelete,
                    enabled = !isMutating,
                    modifier = Modifier.testTag("sa_pool_delete_${snapshot.server.firebaseProjectId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Hapus server pool ${snapshot.server.firebaseProjectId}",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Status & Plan Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MiniStatusPill(
                    label = snapshot.status.labelId,
                    tint = accentColor
                )
                MiniStatusPill(
                    label = snapshot.plan.badgeLabel,
                    tint = if (snapshot.plan == FirebasePlanTier.BLAZE) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
                if (snapshot.status == PoolServerAllocationStatus.FULL_OVERFLOWED) {
                    MiniStatusPill(
                        label = "Otomatis dilewati ke Pool berikutnya",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Memory Bar (Primary Tenant Capacity Meter)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${snapshot.assignedTenants} / ${snapshot.maxTenants} Toko (${snapshot.slotUsagePercent}%)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (snapshot.remainingSlots > 0) {
                            "Sisa ${snapshot.remainingSlots} slot"
                        } else {
                            "Penuh (100%)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = barColor
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    if (animatedBarFraction > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedBarFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(barColor.copy(alpha = 0.78f), barColor)
                                    )
                                )
                        )
                    }
                }

                // Quick Firebase Resource Glance
                Text(
                    text = "Estimasi: ${ByobPoolCapacityCalculator.formatStorageMb(snapshot.estimatedStorageMb)}/${ByobPoolCapacityCalculator.formatStorageMb(snapshot.plan.storageQuotaMb)} • " +
                        "${ByobPoolCapacityCalculator.formatCompactNumber(snapshot.estimatedDailyReads)}/${ByobPoolCapacityCalculator.formatCompactNumber(snapshot.plan.dailyReadsQuota)} baca/hr • " +
                        "${ByobPoolCapacityCalculator.formatCompactNumber(snapshot.estimatedDailyWrites)}/${ByobPoolCapacityCalculator.formatCompactNumber(snapshot.plan.dailyWritesQuota)} tulis/hr",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Action Controls (Expand Detailed Firebase Quota Bars + Edit Capacity/Plan/Priority)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("sa_pool_expand_detail_${snapshot.server.firebaseProjectId}")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (expanded) "Tutup Detail" else "Detail Memori",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onConfigureCapacity,
                    enabled = !isMutating,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("sa_pool_configure_${snapshot.server.firebaseProjectId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Atur Kuota",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            FilledTonalButton(
                onClick = onRepairServer,
                enabled = !isMutating,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("sa_pool_repair_${snapshot.server.firebaseProjectId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Build,
                    contentDescription = "Perbaiki server ${snapshot.server.firebaseProjectId}",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Perbaiki Auth, SHA & Update Rules",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Expanded 4-Metric Firebase Quota Breakdown + Assigned Tenant Emails Preview
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()
                    Text(
                        text = "Rincian Memori & Kuota ${snapshot.plan.displayName}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    snapshot.quotaBars.forEach { bar ->
                        QuotaMetricRow(metric = bar)
                    }

                    if (snapshot.assignedTenantEmails.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Group,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Super User di Server Ini (${snapshot.assignedTenantEmails.size}):",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                snapshot.assignedTenantEmails.take(5).forEach { email ->
                                    Text(
                                        text = "• $email",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (snapshot.assignedTenantEmails.size > 5) {
                                    Text(
                                        text = "+ ${snapshot.assignedTenantEmails.size - 5} toko lainnya",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaMetricRow(metric: FirebaseQuotaMetricBar) {
    val barColor = when {
        metric.fraction >= 0.90f -> MaterialTheme.colorScheme.error
        metric.fraction >= 0.72f -> LedgerTokens.DueSoonAmber
        else -> LedgerTokens.InflowGreen
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = metric.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${metric.usedLabel} / ${metric.limitLabel}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = barColor
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            if (metric.fraction > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(metric.fraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(barColor)
                )
            }
        }
        Text(
            text = metric.helperNote,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FirebasePlanComparisonCard() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Panduan Kapasitas Resmi Paket Firebase",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            // Spark Free Tier Specs
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = LedgerTokens.InflowGreen.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, LedgerTokens.InflowGreen.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${FirebasePlanTier.SPARK.displayName} • ${FirebasePlanTier.SPARK.priceLabel}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = LedgerTokens.InflowGreen
                    )
                    Text("• Penyimpanan Database: 1 GiB (1.024 MB) total per proyek", style = MaterialTheme.typography.bodySmall)
                    Text("• Baca Data (Reads): 50.000 baca / hari (reset otomatis tiap hari)", style = MaterialTheme.typography.bodySmall)
                    Text("• Tulis & Hapus Data: 20.000 tulis + 20.000 hapus / hari", style = MaterialTheme.typography.bodySmall)
                    Text("• Transfer Data (Egress): 10 GiB / bulan", style = MaterialTheme.typography.bodySmall)
                    Text("• Login Google (Auth): 50.000 pengguna aktif / bulan gratis", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Rekomendasi Aman BukuKredit: 25 Toko per proyek Spark (~875 MB, ~45K baca/hari). Jika Pool #1 mencapai 25/25 toko, pendaftar baru otomatis dialihkan ke Pool #2!",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Blaze Tier Specs
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${FirebasePlanTier.BLAZE.displayName}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text("• Tetap mendapat seluruh kuota gratis harian Spark di atas.", style = MaterialTheme.typography.bodySmall)
                    Text("• Jika trafik melewati batas gratis, server tetap lancar tanpa berhenti (bayar hanya selisih pemakaian).", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Rekomendasi Aman BukuKredit: 200+ Toko per proyek Blaze.",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ByobPoolCapacityConfigDialog(
    snapshot: PoolServerCapacitySnapshot,
    totalPoolCount: Int,
    isMutating: Boolean,
    onDismiss: () -> Unit,
    onSave: (firebasePlan: String, maxTenants: Int, priorityOrder: Int) -> Unit
) {
    var selectedPlan by remember(snapshot) { mutableStateOf(snapshot.plan) }
    var maxTenantsText by remember(snapshot) { mutableStateOf(snapshot.maxTenants.toString()) }
    var priorityOrder by remember(snapshot) { mutableIntStateOf(snapshot.priorityOrder.coerceIn(1, 1000)) }

    val parsedMax = maxTenantsText.trim().toIntOrNull()?.coerceIn(1, 5000) ?: selectedPlan.recommendedMaxTenants
    val estStorageAtCap = parsedMax * ByobPoolCapacityCalculator.ESTIMATED_STORAGE_MB_PER_TENANT
    val estReadsAtCap = parsedMax * ByobPoolCapacityCalculator.ESTIMATED_DAILY_READS_PER_TENANT
    val exceedsSparkComfort = selectedPlan == FirebasePlanTier.SPARK &&
        (estStorageAtCap > FirebasePlanTier.SPARK.storageQuotaMb || estReadsAtCap > FirebasePlanTier.SPARK.dailyReadsQuota)

    AlertDialog(
        onDismissRequest = { if (!isMutating) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Atur Kapasitas & Auto-Pindah",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "${snapshot.server.firebaseBackendLabel.ifBlank { snapshot.server.firebaseProjectId }} (${snapshot.server.firebaseProjectId})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                // 1. Firebase Plan Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Paket Proyek Firebase",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FirebasePlanTier.entries.forEach { tier ->
                            val selected = selectedPlan == tier
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedPlan = tier
                                        maxTenantsText = tier.recommendedMaxTenants.toString()
                                    }
                                    .testTag("pool_plan_option_${tier.code}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (tier == FirebasePlanTier.SPARK) "Spark Gratis" else "Blaze Pro",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (tier == FirebasePlanTier.SPARK) "Rek. 25 toko" else "Rek. 200 toko",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Max Tenants Before Auto-Overflow
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Batas Maksimal Toko (Auto-Pindah Saat Penuh)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val presets = if (selectedPlan == FirebasePlanTier.SPARK) {
                            listOf(10, 20, 25, 35, 50)
                        } else {
                            listOf(50, 100, 200, 500)
                        }
                        presets.forEach { preset ->
                            FilterChip(
                                selected = parsedMax == preset,
                                onClick = { maxTenantsText = preset.toString() },
                                label = { Text("$preset Toko") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = maxTenantsText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(4)
                            maxTenantsText = digits
                        },
                        label = { Text("Maksimal Toko di Server Ini (1 - 5000)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = {
                            Text(
                                text = if (exceedsSparkComfort) {
                                    "Perhatian: di atas 28 toko pada paket Spark Gratis dapat mendekati batas 50K baca/hari & 1 GiB."
                                } else {
                                    "Estimasi penuh: ${ByobPoolCapacityCalculator.formatStorageMb(estStorageAtCap)} storage • ${ByobPoolCapacityCalculator.formatCompactNumber(estReadsAtCap)} baca/hari."
                                },
                                color = if (exceedsSparkComfort) LedgerTokens.DueSoonAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pool_max_tenants_input")
                    )
                }

                // 3. Priority Fill Order Stepper
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Urutan Pengisian Pool (Prioritas Auto-Overflow)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { if (priorityOrder > 1) priorityOrder-- },
                            enabled = priorityOrder > 1,
                            modifier = Modifier.testTag("pool_priority_minus")
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Kurangi urutan prioritas")
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Prioritas #$priorityOrder",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (priorityOrder == 1) {
                                        "Diisi paling awal (Pool #1)"
                                    } else {
                                        "Otomatis aktif setelah Pool #${priorityOrder - 1} penuh"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { if (priorityOrder < (totalPoolCount + 10).coerceAtMost(1000)) priorityOrder++ },
                            modifier = Modifier.testTag("pool_priority_plus")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Tambah urutan prioritas")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeMax = maxTenantsText.trim().toIntOrNull()?.coerceIn(1, 5000)
                        ?: selectedPlan.recommendedMaxTenants
                    onSave(selectedPlan.code, safeMax, priorityOrder)
                },
                enabled = !isMutating && (maxTenantsText.trim().toIntOrNull() ?: 0) >= 1,
                colors = ButtonDefaults.buttonColors(containerColor = LedgerTokens.InflowGreen),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("pool_capacity_save_button")
            ) {
                Text("Simpan Kapasitas", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isMutating,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}
