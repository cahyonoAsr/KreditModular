package com.bukukredit.bukukredit.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.ByobPoolSyncDiagnosticReport
import com.bukukredit.bukukredit.data.firebase.ByobPoolSyncDiagnostics
import com.bukukredit.bukukredit.data.firebase.DiagnosticSeverity
import com.bukukredit.bukukredit.data.firebase.FirebaseSyncDiagnosticResult
import com.bukukredit.bukukredit.data.firebase.FirestoreProvider
import com.bukukredit.bukukredit.data.firebase.PoolServerDiagnosticResult
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.service.OfflineAiConnectivity
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.MonetAlertDialog as AlertDialog
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Live diagnostic modal verifying Master Firebase synchronization health and testing every
 * server registered in the Auto-BYOB Server Pool (`byobServerPool`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ByobPoolSyncDiagnosticsDialog(
    byobServerPool: List<ByobPoolServer>,
    onOpenAddPoolServer: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isRunning by remember { mutableStateOf(true) }
    var progressMessage by remember { mutableStateOf("Memulai pemeriksaan Firebase & Pool Auto-BYOB...") }
    var report by remember { mutableStateOf<ByobPoolSyncDiagnosticReport?>(null) }

    fun executeDiagnostics() {
        scope.launch {
            isRunning = true
            progressMessage = "Memulai pemeriksaan jaringan & server Firebase..."
            val result = ByobPoolSyncDiagnostics.runFullDiagnostics(
                context = context,
                knownPoolServers = byobServerPool,
                onProgress = { msg -> progressMessage = msg }
            )
            report = result
            isRunning = false
        }
    }

    LaunchedEffect(Unit) {
        executeDiagnostics()
    }

    AlertDialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.MonitorHeart,
                contentDescription = "Diagnostik Pool Auto-BYOB dan Sinkronisasi Firebase",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Diagnostik Pool & Sinkronisasi",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Verifikasi koneksi live server Auto-BYOB dan status sinkronisasi Firebase",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isRunning) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                strokeWidth = 3.dp
                            )
                            Text(
                                text = progressMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Mengukur latensi server, status antrean sinkronisasi lokal, autentikasi, dan aturan keamanan Firestore...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !isRunning && report != null,
                    enter = fadeIn() + expandVertically()
                ) {
                    val current = report ?: return@AnimatedVisibility
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 1. Hero Overall Health Banner
                        DiagnosticHealthHeroBanner(report = current)

                        // 2. Firebase Master Synchronization Status Card
                        FirebaseSyncStatusSection(
                            syncStatus = current.syncStatus,
                            onReEnableOnlineSync = {
                                OfflineAiConnectivity.setManualOffline(false)
                                runCatching {
                                    FirestoreProvider.getDatabase(context).enableNetwork()
                                }
                                executeDiagnostics()
                            }
                        )

                        // 3. Auto-BYOB Pool Servers Live Probe Section
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Server Pool Auto-BYOB",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                DiagnosticBadgePill(
                                    text = "${current.activePoolReadyCount}/${current.totalPoolCount} Siap",
                                    tint = if (current.activePoolReadyCount > 0) {
                                        LedgerTokens.InflowGreen
                                    } else {
                                        LedgerTokens.DueSoonAmber
                                    }
                                )
                            }

                            if (current.poolResults.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = LedgerTokens.DueSoonAmber.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, LedgerTokens.DueSoonAmber.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Belum Ada Server Pool Auto-BYOB",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Tambahkan minimal 1 proyek Firebase ke Pool agar semua pendaftar baru langsung memakai server terpisah walau OAuth masih Testing.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                onDismiss()
                                                onOpenAddPoolServer()
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("diag_add_pool_server_shortcut")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AddCircleOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Tambah Server Pool Sekarang", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            } else {
                                current.poolResults.forEach { poolDiag ->
                                    PoolServerDiagnosticCard(result = poolDiag)
                                }
                            }
                        }

                        // 4. Copy Full Diagnostic Report Action
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(
                                    ClipData.newPlainText(
                                        "Diagnostik Pool Auto-BYOB & Firebase",
                                        current.toShareableTextReport()
                                    )
                                )
                                Toast.makeText(
                                    context,
                                    "Laporan diagnostik disalin ke papan klip.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("diag_copy_report_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Salin Laporan Diagnostik", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { executeDiagnostics() },
                enabled = !isRunning,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("diag_rerun_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isRunning) "Menguji..." else "Uji Ulang")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isRunning,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("diag_close_button")
            ) {
                Text("Tutup")
            }
        }
    )
}

@Composable
private fun DiagnosticHealthHeroBanner(report: ByobPoolSyncDiagnosticReport) {
    val (accent, icon) = severityStyle(report.overallSeverity)
    val timeLabel = remember(report.executedAtMillis) {
        SimpleDateFormat("HH:mm:ss", Locale("id", "ID")).format(Date(report.executedAtMillis))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                )
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = report.overallSeverity.labelId,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = report.summaryHeadline,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = report.summaryDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirebaseSyncStatusSection(
    syncStatus: FirebaseSyncDiagnosticResult,
    onReEnableOnlineSync: () -> Unit
) {
    val (accent, _) = severityStyle(syncStatus.severity)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Status Sinkronisasi Firebase",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                DiagnosticBadgePill(
                    text = syncStatus.severity.labelId,
                    tint = accent
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DiagnosticStatusChip(
                    icon = if (syncStatus.networkOnline) Icons.Rounded.Wifi else Icons.Rounded.CloudOff,
                    text = syncStatus.transportLabel,
                    positive = syncStatus.networkOnline && !syncStatus.manualOfflineEnabled
                )
                DiagnosticStatusChip(
                    icon = Icons.Rounded.CloudDone,
                    text = "Latensi: ${ByobPoolSyncDiagnostics.formatLatencyMs(syncStatus.masterLatencyMs)}",
                    positive = syncStatus.masterFirestoreReachable
                )
                DiagnosticStatusChip(
                    icon = if (syncStatus.masterHasPendingWrites) Icons.Rounded.Sync else Icons.Rounded.CheckCircle,
                    text = if (syncStatus.masterHasPendingWrites) "Ada Antrean Tulis" else "Tersinkron Penuh",
                    positive = !syncStatus.masterHasPendingWrites && syncStatus.masterFirestoreReachable
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            DiagnosticKeyValueRow(
                label = "Proyek Utama",
                value = "${syncStatus.masterProjectId} (${syncStatus.masterDatabaseId})"
            )
            DiagnosticKeyValueRow(
                label = "Sesi Auth Master",
                value = if (syncStatus.masterAuthEmail.isNotBlank()) {
                    "${syncStatus.masterAuthEmail} • ${if (syncStatus.masterAuthTokenValid) "Token Aktif" else "Token Kedaluwarsa"}"
                } else {
                    "Belum Login"
                }
            )
            DiagnosticKeyValueRow(
                label = "Backend Bisnis Aktif",
                value = if (syncStatus.activeBackendIsByob) {
                    "${syncStatus.activeBackendLabel} (${syncStatus.activeBackendProjectId})"
                } else {
                    "Server Utama (${syncStatus.masterProjectId})"
                }
            )

            Text(
                text = syncStatus.masterSyncDetail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!syncStatus.recommendation.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = syncStatus.recommendation,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (syncStatus.manualOfflineEnabled || syncStatus.quotaProtectionActive) {
                FilledTonalButton(
                    onClick = onReEnableOnlineSync,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("diag_reenable_online_sync_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Aktifkan Kembali Sinkronisasi Online", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PoolServerDiagnosticCard(result: PoolServerDiagnosticResult) {
    val (accent, icon) = severityStyle(result.severity)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("diag_pool_server_card_${result.projectId}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = result.severity.labelId,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = result.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${result.projectId} • DB: ${result.databaseId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                DiagnosticBadgePill(
                    text = if (result.latencyMs != null) {
                        ByobPoolSyncDiagnostics.formatLatencyMs(result.latencyMs)
                    } else {
                        result.severity.labelId
                    },
                    tint = accent
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DiagnosticStatusChip(
                    icon = if (result.reachable) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                    text = if (result.reachable) "Terjangkau" else "Gagal Ping",
                    positive = result.reachable
                )
                DiagnosticStatusChip(
                    icon = Icons.Rounded.Shield,
                    text = if (result.rulesProtected) "Rules Aktif" else "Rules Terbuka",
                    positive = result.rulesProtected
                )
                DiagnosticStatusChip(
                    icon = Icons.Rounded.CheckCircle,
                    text = if (result.isReadyForAutoAssign) "Auto-Assign ON" else "Auto-Assign OFF",
                    positive = result.isReadyForAutoAssign
                )
                DiagnosticStatusChip(
                    icon = Icons.Rounded.Sync,
                    text = if (result.hasWebClientId) "OAuth Siap" else "WebClient Kosong",
                    positive = result.hasWebClientId
                )
            }

            Text(
                text = "${result.statusTitle}: ${result.statusDetail}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!result.recommendation.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Saran: ${result.recommendation}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticBadgePill(
    text: String,
    tint: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DiagnosticStatusChip(
    icon: ImageVector,
    text: String,
    positive: Boolean
) {
    val tint = if (positive) LedgerTokens.InflowGreen else LedgerTokens.DueSoonAmber
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = tint.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DiagnosticKeyValueRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun severityStyle(severity: DiagnosticSeverity): Pair<Color, ImageVector> = when (severity) {
    DiagnosticSeverity.HEALTHY -> LedgerTokens.InflowGreen to Icons.Rounded.CheckCircle
    DiagnosticSeverity.WARNING -> LedgerTokens.DueSoonAmber to Icons.Rounded.Warning
    DiagnosticSeverity.ERROR -> LedgerTokens.OutflowRed to Icons.Rounded.ErrorOutline
    DiagnosticSeverity.OFFLINE -> MaterialTheme.colorScheme.outline to Icons.Rounded.CloudOff
}
