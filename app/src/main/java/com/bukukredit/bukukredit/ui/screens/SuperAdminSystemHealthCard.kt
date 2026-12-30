package com.bukukredit.bukukredit.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bukukredit.bukukredit.BuildConfig
import com.bukukredit.bukukredit.data.firebase.MainDatabaseMemoryAnalyzer
import com.bukukredit.bukukredit.service.AdaptivePerformanceAiEngine
import com.bukukredit.bukukredit.service.AppIntelligenceGuardian
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.util.MasterSecurityPreferences
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Live Security, Health, Battery, Stability, Smoothness & Advanced R8 Build telemetry card
 * shown inside Mode Super Admin. Reads live values directly from [AppIntelligenceGuardian]
 * and [AdaptivePerformanceAiEngine] (zero mock data).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuperAdminSystemHealthCard(
    masterSecurityPrefs: MasterSecurityPreferences,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val guardian by AppIntelligenceGuardian.snapshot.collectAsStateWithLifecycle()
    val perf by AdaptivePerformanceAiEngine.snapshot.collectAsStateWithLifecycle()
    var isAuditing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AdaptivePerformanceAiEngine.sampleDeviceTelemetry(context, force = false)
        AppIntelligenceGuardian.sampleBatteryAndAdapt(context, force = false)
        AppIntelligenceGuardian.sampleMemoryAndPeakGuard(context, forceOptimize = false)
    }

    val securityColor = scoreColor(guardian.securityScore)
    val healthColor = scoreColor(guardian.healthScore)
    val batteryColor = scoreColor(guardian.batteryScore)
    val smoothnessColor = scoreColor(guardian.smoothnessScore)
    val isReleaseR8Active = !BuildConfig.DEBUG

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sa_system_health_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(9.dp)
                                .size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Keamanan, Baterai & Performa R8",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Kebijakan ${guardian.securityReport.policyVersion} • ${perf.hardwareTier.labelId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    color = if (isReleaseR8Active) {
                        LedgerTokens.InflowGreen.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = if (isReleaseR8Active) "R8 Full Aktif" else "Siap R8 Full",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isReleaseR8Active) LedgerTokens.InflowGreen else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HealthScoreTile(
                    icon = Icons.Rounded.Security,
                    label = "Keamanan",
                    scoreText = "${guardian.securityScore}/100",
                    detail = if (guardian.securityReport.appCheckActive) "App Check Aktif" else "Perlu Audit",
                    accent = securityColor,
                    modifier = Modifier.weight(1f)
                )
                HealthScoreTile(
                    icon = Icons.Rounded.MonitorHeart,
                    label = "Kesehatan",
                    scoreText = "${guardian.healthScore}/100",
                    detail = "${guardian.autoFixesTotal} perbaikan auto",
                    accent = healthColor,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HealthScoreTile(
                    icon = Icons.Rounded.BatteryChargingFull,
                    label = "Baterai AI",
                    scoreText = "${guardian.batteryLevelPercent}%",
                    detail = guardian.activeBatteryProfile.labelId,
                    accent = batteryColor,
                    modifier = Modifier.weight(1f)
                )
                HealthScoreTile(
                    icon = Icons.Rounded.Speed,
                    label = "Kehalusan",
                    scoreText = "${perf.liveFps} FPS",
                    detail = "Layar ${perf.displayRefreshRateHz}Hz • Jank ${perf.jankPercent}%",
                    accent = smoothnessColor,
                    modifier = Modifier.weight(1f)
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TelemetryChip(
                    icon = Icons.Rounded.Memory,
                    text = "RAM Heap ${perf.heapUsedMb}/${perf.heapMaxMb} MB (${perf.heapUsagePercent}%)"
                )
                TelemetryChip(
                    icon = Icons.Rounded.Bolt,
                    text = "Suhu ${String.format(Locale.US, "%.1f", perf.batteryTempCelsius)}°C • ${perf.thermalLevel.labelId}"
                )
                TelemetryChip(
                    icon = Icons.Rounded.AutoAwesome,
                    text = "Blokir Duplikat: ${guardian.duplicateTxBlockedTotal} • Crash Guard Aktif"
                )
            }

            if (guardian.securityReport.findings.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Catatan Audit Keamanan",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    guardian.securityReport.findings.take(3).forEach { note ->
                        Text(
                            text = "• $note",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = {
                    if (isAuditing) return@Button
                    isAuditing = true
                    scope.launch {
                        AdaptivePerformanceAiEngine.sampleDeviceTelemetry(context, force = true)
                        AppIntelligenceGuardian.sampleBatteryAndAdapt(context, force = true)
                        AppIntelligenceGuardian.sampleMemoryAndPeakGuard(context, forceOptimize = true)
                        val report = AppIntelligenceGuardian.runSecuritySelfAuditAndUpdate(
                            masterSecurity = masterSecurityPrefs,
                            forcePolicyRefresh = true
                        )
                        val freed = MainDatabaseMemoryAnalyzer.clearTemporaryCacheSafely(context)
                        isAuditing = false
                        val freedText = if (freed > 0L) {
                            " • Cache dibersihkan ${MainDatabaseMemoryAnalyzer.formatBytes(freed)}"
                        } else {
                            ""
                        }
                        onMessage(
                            "Audit selesai: Skor keamanan ${report.score}/100 (${report.policyVersion})$freedText."
                        )
                    }
                },
                enabled = !isAuditing,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("sa_run_system_audit_optimize_button")
            ) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isAuditing) "Mengaudit & Mengoptimalkan..." else "Audit Keamanan & Optimalkan Sistem",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun HealthScoreTile(
    icon: ImageVector,
    label: String,
    scoreText: String,
    detail: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = scoreText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TelemetryChip(
    icon: ImageVector,
    text: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun scoreColor(score: Int): Color = when {
    score >= 85 -> LedgerTokens.InflowGreen
    score >= 65 -> LedgerTokens.DueSoonAmber
    else -> MaterialTheme.colorScheme.error
}
