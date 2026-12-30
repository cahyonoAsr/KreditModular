package com.bukukredit.bukukredit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.FirebaseDisconnectionReason
import com.bukukredit.bukukredit.data.firebase.FirebaseRealtimeSyncMonitor
import com.bukukredit.bukukredit.data.firebase.FirebaseSyncAlertBannerModel
import com.bukukredit.bukukredit.data.firebase.FirebaseSyncBannerSeverity
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import kotlinx.coroutines.launch

/**
 * Prominent real-time notification banner displayed at the top of the main dashboard whenever
 * Firebase synchronization disconnects, pauses (manual offline / daily quota), encounters a
 * Firestore stream error, or has queued local writes syncing back to the cloud.
 */
@Composable
fun FirebaseSyncAlertBanner(
    model: FirebaseSyncAlertBannerModel?,
    showDiagnosticsShortcut: Boolean = false,
    onToggleManualOfflineMode: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    onMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isReconnecting by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = model != null,
        enter = fadeIn(animationSpec = tween(220)) + expandVertically(animationSpec = spring()),
        exit = fadeOut(animationSpec = tween(180)) + shrinkVertically(),
        modifier = modifier.fillMaxWidth()
    ) {
        val current = model ?: return@AnimatedVisibility
        val isSyncingOnly = current.severity == FirebaseSyncBannerSeverity.SYNCING
        val isQuota = current.severity == FirebaseSyncBannerSeverity.QUOTA_PAUSED

        val accentColor = when (current.severity) {
            FirebaseSyncBannerSeverity.DISCONNECTED -> MaterialTheme.colorScheme.error
            FirebaseSyncBannerSeverity.QUOTA_PAUSED -> LedgerTokens.DueSoonAmber
            FirebaseSyncBannerSeverity.SYNCING -> LedgerTokens.DueSoonAmber
        }
        val containerBrush = when (current.severity) {
            FirebaseSyncBannerSeverity.DISCONNECTED -> Brush.linearGradient(
                listOf(
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                )
            )
            FirebaseSyncBannerSeverity.QUOTA_PAUSED,
            FirebaseSyncBannerSeverity.SYNCING -> Brush.linearGradient(
                listOf(
                    LedgerTokens.DueSoonBg,
                    MaterialTheme.colorScheme.surfaceContainerHigh
                )
            )
        }
        val contentColor = when (current.severity) {
            FirebaseSyncBannerSeverity.DISCONNECTED -> MaterialTheme.colorScheme.onErrorContainer
            FirebaseSyncBannerSeverity.QUOTA_PAUSED,
            FirebaseSyncBannerSeverity.SYNCING -> MaterialTheme.colorScheme.onSurface
        }
        val statusIcon = when (current.severity) {
            FirebaseSyncBannerSeverity.DISCONNECTED -> Icons.Rounded.CloudOff
            FirebaseSyncBannerSeverity.QUOTA_PAUSED -> Icons.Rounded.Warning
            FirebaseSyncBannerSeverity.SYNCING -> Icons.Rounded.Sync
        }

        val pulseTransition = rememberInfiniteTransition(label = "firebase_sync_pulse")
        val pulseAlpha by pulseTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "firebase_sync_dot_alpha"
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dashboard_firebase_sync_alert_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(containerBrush)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Status Icon with Live Pulsing Indicator Dot
                Box(
                    modifier = Modifier.size(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = current.title,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(1.5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(CircleShape)
                                .alpha(pulseAlpha)
                                .background(accentColor)
                        )
                    }
                }

                // Headline, live badge & concise explanation
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accentColor.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = current.badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = buildString {
                            append(current.detail)
                            if (current.lastSyncedLabel.isNotBlank() && !isSyncingOnly) {
                                append(" • Terakhir sinkron ${current.lastSyncedLabel}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.88f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Optional Master Diagnostics Shortcut + Primary Reconnect / Go-Online Action
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (showDiagnosticsShortcut && !isSyncingOnly) {
                        IconButton(
                            onClick = onOpenDiagnostics,
                            modifier = Modifier.testTag("dashboard_firebase_sync_diagnostics_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MonitorHeart,
                                contentDescription = "Buka Diagnostik Sinkronisasi Firebase",
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (!current.isPolicyLockedOffline && !current.actionLabel.isNullOrBlank()) {
                        FilledTonalButton(
                            enabled = !isReconnecting,
                            onClick = {
                                if (current.reason == FirebaseDisconnectionReason.MANUAL_OFFLINE || isQuota) {
                                    onToggleManualOfflineMode(false)
                                }
                                onSyncNow()
                                scope.launch {
                                    isReconnecting = true
                                    val result = FirebaseRealtimeSyncMonitor.verifyLiveReconnect(context)
                                    isReconnecting = false
                                    result.onSuccess {
                                        onMessage("Sinkronisasi Firebase terhubung kembali.")
                                    }.onFailure { err ->
                                        onMessage(err.localizedMessage ?: "Server Firebase belum dapat dijangkau.")
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = accentColor.copy(alpha = 0.16f),
                                contentColor = contentColor
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_firebase_sync_action_button")
                        ) {
                            if (isReconnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = accentColor
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = current.actionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
