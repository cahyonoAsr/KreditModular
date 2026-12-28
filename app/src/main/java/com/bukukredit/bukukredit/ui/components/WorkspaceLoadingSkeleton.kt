package com.bukukredit.bukukredit.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.ui.screens.AuthWarmPalette
import com.bukukredit.bukukredit.ui.screens.LedgerCrestArt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clean, unobstructed cold-start loading state while live Cloud Firestore streams synchronize.
 * Displays the signature animated BukuKredit emblem directly over the background with silky
 * spring entrance + breathing aura, leaving any custom photo completely free of dark overlays.
 */
@Composable
fun WorkspaceLoadingSkeleton(
    onRetrySync: () -> Unit,
    modifier: Modifier = Modifier
) {
    var slowLoadingTimedOut by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(3_000L)
        slowLoadingTimedOut = true
    }

    val enterScale = remember { Animatable(0.76f) }
    val enterAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch {
            enterAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
        }
        launch {
            enterScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "opening_emblem_pulse")
    val breatheScale by pulseTransition.animateFloat(
        initialValue = 0.975f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "opening_breathe_scale"
    )
    val haloExpand by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "opening_halo_expand"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("workspace_loading_skeleton")
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(164.dp)
                .graphicsLayer {
                    val s = enterScale.value * breatheScale
                    scaleX = s
                    scaleY = s
                    alpha = enterAlpha.value
                },
            contentAlignment = Alignment.Center
        ) {
            // Soft luminous emerald-gold halo ring expanding outward smoothly (cached gradient shader, zero per-frame allocation)
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val baseRadius = size.minDimension * 0.34f
                        val maxRadius = size.minDimension * 0.49f
                        val glowRadius = size.minDimension * 0.46f
                        val strokeStyle = Stroke(width = 2.dp.toPx())
                        val glowBrush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF4ADE80).copy(alpha = 0.22f),
                                Color(0xFFF59E0B).copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            radius = glowRadius.coerceAtLeast(1f)
                        )
                        onDrawBehind {
                            val ringRadius = baseRadius + (maxRadius - baseRadius) * haloExpand
                            val ringAlpha = (1f - haloExpand) * 0.42f
                            drawCircle(
                                brush = glowBrush,
                                radius = glowRadius
                            )
                            drawCircle(
                                color = Color(0xFF6EE7B7).copy(alpha = ringAlpha),
                                radius = ringRadius,
                                style = strokeStyle
                            )
                        }
                    }
            )

            // Rounded-square emerald BukuKredit icon emblem
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .shadow(
                        elevation = 18.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = Color(0xFF0D5C46).copy(alpha = 0.45f),
                        spotColor = Color(0xFF10B981).copy(alpha = 0.45f)
                    )
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                AuthWarmPalette.emeraldGradientStart,
                                AuthWarmPalette.emeraldGradientEnd
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                LedgerCrestArt(modifier = Modifier.size(66.dp))
            }
        }

        if (slowLoadingTimedOut) {
            OutlinedButton(
                onClick = {
                    slowLoadingTimedOut = false
                    onRetrySync()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("loading_slow_retry_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Koneksi Lambat • Muat Ulang & Sinkron")
            }
        }
    }
}
