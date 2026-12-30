package com.bukukredit.bukukredit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.DatabaseMemoryCategory
import com.bukukredit.bukukredit.data.firebase.FirebaseQuotaMetricBar
import com.bukukredit.bukukredit.data.firebase.MainDatabaseMemoryAnalyzer
import com.bukukredit.bukukredit.data.firebase.OnDeviceStorageFootprint
import com.bukukredit.bukukredit.data.firebase.PoolCapacityHealth
import com.bukukredit.bukukredit.data.firebase.SyncConnectionState
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import kotlinx.coroutines.launch

/**
 * Android Storage / Memory Manager style panel displaying the Master Database used by this app,
 * including live document counts, segmented category usage, official Firebase Spark quota bars,
 * real on-device offline cache footprint, and safe 1-tap temporary cache cleanup.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainDatabaseMemoryCard(
    data: LedgerWorkspaceData,
    onOpenPoolControls: (() -> Unit)? = null,
    onMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var onDeviceFootprint by remember { mutableStateOf(OnDeviceStorageFootprint()) }
    var expandedDetails by remember { mutableStateOf(false) }
    var isCleaningCache by remember { mutableStateOf(false) }

    LaunchedEffect(data.superUserLicenses.size, data.payments.size, data.superUserChats.size) {
        onDeviceFootprint = MainDatabaseMemoryAnalyzer.measureOnDeviceFootprint(context)
    }

    val report = remember(data, onDeviceFootprint) {
        MainDatabaseMemoryAnalyzer.analyzeCloud(
            context = context,
            data = data,
            onDeviceFootprint = onDeviceFootprint
        )
    }

    val accent = when (report.health) {
        PoolCapacityHealth.HEALTHY -> LedgerTokens.InflowGreen
        PoolCapacityHealth.WARNING -> LedgerTokens.DueSoonAmber
        PoolCapacityHealth.CRITICAL -> MaterialTheme.colorScheme.error
        PoolCapacityHealth.EMPTY -> MaterialTheme.colorScheme.primary
    }

    val categoryColors = mapOf(
        DatabaseMemoryCategory.BUSINESS to LedgerTokens.InflowGreen,
        DatabaseMemoryCategory.LICENSES_BYOB to MaterialTheme.colorScheme.primary,
        DatabaseMemoryCategory.MEDIA_CHAT to MaterialTheme.colorScheme.tertiary,
        DatabaseMemoryCategory.SYSTEM_UPDATES to LedgerTokens.DueSoonAmber
    )

    val animatedGaugeSweep by animateFloatAsState(
        targetValue = (report.storageUsageFraction.coerceIn(0f, 1f) * 360f).coerceAtLeast(
            if (report.totalDocuments > 0) 8f else 0f
        ),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "main_db_memory_gauge_sweep"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.12f),
                        MaterialTheme.colorScheme.surfaceContainerLow,
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                    )
                )
            )
            .testTag("main_database_memory_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with live database icon, identity & sync badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.16f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Memori Database Aplikasi",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${report.projectId} • DB: ${report.databaseId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val syncTint = when (report.syncState) {
                    SyncConnectionState.ONLINE_SYNCED -> LedgerTokens.InflowGreen
                    SyncConnectionState.SYNCING -> MaterialTheme.colorScheme.primary
                    SyncConnectionState.OFFLINE_LOCAL -> LedgerTokens.DueSoonAmber
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = syncTint.copy(alpha = 0.14f),
                    border = BorderStroke(0.75.dp, syncTint.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = when (report.syncState) {
                                SyncConnectionState.ONLINE_SYNCED -> Icons.Rounded.CloudDone
                                SyncConnectionState.SYNCING -> Icons.Rounded.Sync
                                SyncConnectionState.OFFLINE_LOCAL -> Icons.Rounded.CloudOff
                            },
                            contentDescription = null,
                            tint = syncTint,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = when (report.syncState) {
                                SyncConnectionState.ONLINE_SYNCED -> "Online"
                                SyncConnectionState.SYNCING -> "Sinkron"
                                SyncConnectionState.OFFLINE_LOCAL -> "Offline"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = syncTint
                        )
                    }
                }
            }

            // Hero Gauge + Storage Summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                Box(
                    modifier = Modifier.size(86.dp),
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
                        if (animatedGaugeSweep > 0.5f) {
                            drawArc(
                                color = accent,
                                startAngle = -90f,
                                sweepAngle = animatedGaugeSweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (report.storageUsagePercent == 0 && report.totalDocuments > 0) "<1%" else "${report.storageUsagePercent}%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent
                        )
                        Text(
                            text = "Spark 1 GiB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = report.healthHeadline,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${MainDatabaseMemoryAnalyzer.formatBytes(report.totalEstimatedCloudBytes)} / 1 GiB • ${report.totalDocuments} dokumen",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                    Text(
                        text = report.healthDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Segmented Android-Storage-Style Memory Bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val totalKnown = report.totalEstimatedCloudBytes.coerceAtLeast(1L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    DatabaseMemoryCategory.entries.forEach { cat ->
                        val catBytes = report.categoryBytes[cat] ?: 0L
                        val weight = (catBytes.toFloat() / totalKnown.toFloat()).coerceIn(0f, 1f)
                        if (weight > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .weight(weight)
                                    .fillMaxHeight()
                                    .background(categoryColors[cat] ?: MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DatabaseMemoryCategory.entries.forEach { cat ->
                        val catBytes = report.categoryBytes[cat] ?: 0L
                        val dotColor = categoryColors[cat] ?: MaterialTheme.colorScheme.primary
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(dotColor, CircleShape)
                            )
                            Text(
                                text = "${cat.shortLabel}: ${MainDatabaseMemoryAnalyzer.formatBytes(catBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3 Quick Memory Tiles: Cache HP, Antrean Tulis, Klien BYOB
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MainDbMiniTile(
                    label = "Cache HP",
                    value = MainDatabaseMemoryAnalyzer.formatBytes(report.onDeviceFootprint.totalBytes),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MainDbMiniTile(
                    label = "Antrean Tulis",
                    value = if (report.pendingWritesCount == 0) "0 (Sinkron)" else "${report.pendingWritesCount} tunda",
                    accent = if (report.pendingWritesCount == 0) LedgerTokens.InflowGreen else LedgerTokens.DueSoonAmber,
                    modifier = Modifier.weight(1f)
                )
                val byobClients = remember(data.superUserLicenses) {
                    data.superUserLicenses.count { it.hasCustomFirebaseBackend() }
                }
                MainDbMiniTile(
                    label = "Klien BYOB",
                    value = "$byobClients akun",
                    accent = LedgerTokens.InflowGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            // Action Row: Expand Full Details + Jump to Pool Auto-BYOB
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { expandedDetails = !expandedDetails },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("main_db_toggle_details_button")
                ) {
                    Icon(
                        imageVector = if (expandedDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (expandedDetails) "Tutup Rincian" else "Detail Memori",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onOpenPoolControls != null) {
                    FilledTonalButton(
                        onClick = onOpenPoolControls,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("main_db_open_pool_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Pool BYOB",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Expandable Full Breakdown
            AnimatedVisibility(visible = expandedDetails) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider()

                    Text(
                        text = "Kuota Resmi Firebase Spark (${report.projectId})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    report.quotaBars.forEach { metric ->
                        MainDbQuotaBarRow(metric = metric)
                    }

                    HorizontalDivider()

                    Text(
                        text = "Rincian Memori per Koleksi (${report.totalDocuments} Dokumen)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.collections.forEach { entry ->
                            val dotColor = categoryColors[entry.category] ?: MaterialTheme.colorScheme.primary
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                                .size(8.dp)
                                                .background(dotColor, CircleShape)
                                        )
                                        Column {
                                            Text(
                                                text = entry.displayName,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "/${entry.collectionName} • ${entry.documentCount} dok",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = MainDatabaseMemoryAnalyzer.formatBytes(entry.estimatedBytes),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Memori Lokal Perangkat (Offline & Cache)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MainDbStorageLine("Cache Offline Firestore", report.onDeviceFootprint.firestoreCacheBytes)
                            MainDbStorageLine("Pengaturan Cepat (MMKV & Prefs)", report.onDeviceFootprint.mmkvAndPrefsBytes)
                            MainDbStorageLine("Cache Sementara (Aman Dihapus)", report.onDeviceFootprint.tempCacheBytes)
                            MainDbStorageLine("Berkas Lokal Lainnya", report.onDeviceFootprint.otherFilesBytes)
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Region: ${report.regionLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (report.activeRuntimeIsByob) {
                                        "Aktif: BYOB (${report.activeRuntimeProjectId})"
                                    } else {
                                        "Aktif: Utama (${report.activeRuntimeProjectId})"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            if (isCleaningCache) return@FilledTonalButton
                            isCleaningCache = true
                            scope.launch {
                                val freed = MainDatabaseMemoryAnalyzer.clearTemporaryCacheSafely(context)
                                onDeviceFootprint = MainDatabaseMemoryAnalyzer.measureOnDeviceFootprint(context)
                                isCleaningCache = false
                                onMessage(
                                    if (freed > 0L) {
                                        "Cache sementara dibersihkan (${MainDatabaseMemoryAnalyzer.formatBytes(freed)}) tanpa menghapus data transaksi."
                                    } else {
                                        "Cache sementara sudah bersih — data transaksi tetap aman."
                                    }
                                )
                            }
                        },
                        enabled = !isCleaningCache,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("main_db_clean_temp_cache_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isCleaningCache) {
                                "Membersihkan Cache Sementara..."
                            } else {
                                "Bersihkan Cache Sementara (${MainDatabaseMemoryAnalyzer.formatBytes(report.onDeviceFootprint.tempCacheBytes)})"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MainDbMiniTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MainDbQuotaBarRow(metric: FirebaseQuotaMetricBar) {
    val barColor = when {
        metric.fraction >= 0.90f -> MaterialTheme.colorScheme.error
        metric.fraction >= 0.70f -> LedgerTokens.DueSoonAmber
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
        LinearProgressIndicator(
            progress = { metric.fraction.coerceIn(0.02f, 1f) },
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
        )
        Text(
            text = metric.helperNote,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MainDbStorageLine(label: String, bytes: Long) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = MainDatabaseMemoryAnalyzer.formatBytes(bytes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}
