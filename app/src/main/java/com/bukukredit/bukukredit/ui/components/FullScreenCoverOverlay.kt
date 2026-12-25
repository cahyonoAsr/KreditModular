package com.bukukredit.bukukredit.ui.components

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bukukredit.bukukredit.data.preferences.CoverAnimationRenderer
import com.bukukredit.bukukredit.data.preferences.CustomCoverThemeSpec
import com.bukukredit.bukukredit.data.preferences.ScreenCoverPreferences
import com.bukukredit.bukukredit.data.preferences.ScreenCoverTheme
import com.bukukredit.bukukredit.data.preferences.ScreenCoverUnlockMode
import com.bukukredit.bukukredit.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val INDONESIAN_LOCALE = Locale.Builder().setLanguage("id").setRegion("ID").build()

// Pre-computed deterministic particle tables (zero per-frame heap allocations)
private val AURORA_STARS: Array<FloatArray> = Array(42) { i ->
    val x = ((i * 73 + 19) % 100) / 100f
    val y = ((i * 41 + 11) % 62) / 100f
    val r = 0.9f + (i % 3) * 0.65f
    val phase = i * 0.77f
    floatArrayOf(x, y, r, phase)
}

private const val MATRIX_COLUMN_COUNT = 22
private val MATRIX_GLYPHS = charArrayOf(
    '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
    'A', 'B', 'C', 'D', 'E', 'F', 'K', 'R', 'X', 'Z',
    '¥', '§', '≡', '∑', '∆', 'Ω', 'λ', 'π', '✦', '◈'
)
private val MATRIX_COL_SEEDS: Array<FloatArray> = Array(MATRIX_COLUMN_COUNT) { i ->
    val speed = 0.24f + ((i * 37) % 10) * 0.042f
    val phase = ((i * 59) % 100) / 100f
    val trailLen = 8f + (i % 7) * 2f
    val glyphOffset = (i * 13).toFloat()
    floatArrayOf(speed, phase, trailLen, glyphOffset)
}

private val COSMIC_STARS: Array<FloatArray> = Array(96) { i ->
    val arm = i % 3
    val radiusFrac = 0.08f + (i / 96f) * 0.88f
    val baseAngle = arm * (2f * PI.toFloat() / 3f) + radiusFrac * 4.2f + ((i * 17) % 10 - 5) * 0.045f
    val size = 1.0f + (i % 4) * 0.65f
    val hueType = (i % 4).toFloat()
    floatArrayOf(radiusFrac, baseAngle, size, hueType)
}

private val FIREFLY_SPECS: Array<FloatArray> = Array(18) { i ->
    val cx = 0.10f + ((i * 47 + 13) % 80) / 100f
    val cy = 0.12f + ((i * 31 + 17) % 76) / 100f
    val fx = 0.35f + (i % 5) * 0.11f
    val fy = 0.28f + ((i * 3) % 5) * 0.10f
    val phase = i * 0.91f
    floatArrayOf(cx, cy, fx, fy, phase)
}

private val AUTO_RIPPLE_ORIGINS: Array<FloatArray> = arrayOf(
    floatArrayOf(0.24f, 0.26f, 0.00f),
    floatArrayOf(0.76f, 0.34f, 0.22f),
    floatArrayOf(0.50f, 0.56f, 0.46f),
    floatArrayOf(0.28f, 0.74f, 0.68f),
    floatArrayOf(0.74f, 0.72f, 0.86f)
)

// Pre-computed deterministic glossy Windows Bubbles table: [x0, y0, vx, vy, radiusDp, huePhase]
private val WINDOWS_BUBBLE_SPECS: Array<FloatArray> = Array(16) { i ->
    val x0 = 0.12f + ((i * 37 + 11) % 76) / 100f
    val y0 = 0.12f + ((i * 53 + 17) % 76) / 100f
    val dirX = if (i % 2 == 0) 1f else -1f
    val dirY = if (i % 3 == 0) -1f else 1f
    val vx = dirX * (0.045f + (i % 5) * 0.016f)
    val vy = dirY * (0.036f + ((i * 3) % 5) * 0.014f)
    val radiusDp = 24f + (i % 6) * 11f
    val huePhase = i * 0.62f
    floatArrayOf(x0, y0, vx, vy, radiusDp, huePhase)
}

// Pre-computed skyline building specs for Skateboard Rider: [widthFrac, heightFrac, windowSeed]
private val SKATE_SKYLINE_SPECS: Array<FloatArray> = Array(14) { i ->
    val wFrac = 0.09f + (i % 4) * 0.032f
    val hFrac = 0.12f + ((i * 29 + 7) % 10) * 0.022f
    val seed = (i * 19 + 3).toFloat()
    floatArrayOf(wFrac, hFrac, seed)
}

private data class InteractiveTouchRipple(
    val xFraction: Float,
    val yFraction: Float,
    val bornTimeSec: Float
)

private data class LiveBatteryReading(
    val percent: Int = 100,
    val isCharging: Boolean = false
)

private fun readBatteryStatus(context: Context): LiveBatteryReading {
    return runCatching {
        val intent = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        LiveBatteryReading(percent = pct, isCharging = charging)
    }.getOrDefault(LiveBatteryReading())
}

/**
 * Full-screen edge-to-edge animated screen cover overlay.
 * Renders 5 completely distinct animated themes plus 1 pure `#000000` AMOLED Digital Clock theme,
 * handles touch/swipe unlock gestures cleanly, pauses all frame loops offscreen, and supports
 * optional PIN verification on unlock.
 */
@Composable
fun FullScreenCoverOverlay(
    visible: Boolean,
    prefs: ScreenCoverPreferences,
    storeName: String,
    pinRequired: Boolean,
    customTheme: CustomCoverThemeSpec? = null,
    onRequestUnlock: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 360)),
        exit = fadeOut(animationSpec = tween(durationMillis = 240)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(9999f)
    ) {
        FullScreenCoverContent(
            prefs = prefs,
            storeName = storeName,
            pinRequired = pinRequired,
            customTheme = customTheme,
            onRequestUnlock = onRequestUnlock
        )
    }
}

@Composable
private fun FullScreenCoverContent(
    prefs: ScreenCoverPreferences,
    storeName: String,
    pinRequired: Boolean,
    customTheme: CustomCoverThemeSpec? = null,
    onRequestUnlock: () -> Unit
) {
    // Intercept hardware/gesture Back so cover stays intact until intentionally unlocked
    BackHandler(enabled = true) {
        if (prefs.unlockMode == ScreenCoverUnlockMode.SINGLE_TAP) {
            onRequestUnlock()
        }
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()

    // Live wall-clock tick (updates once per second cleanly)
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var batteryReading by remember { mutableStateOf(readBatteryStatus(context)) }
    LaunchedEffect(Unit) {
        var tickCount = 0
        while (true) {
            nowMillis = System.currentTimeMillis()
            if (tickCount % 15 == 0) {
                batteryReading = readBatteryStatus(context)
            }
            tickCount++
            delay(1000L)
        }
    }

    // Continuous smooth animation clock — completely paused for pure black clock & when backgrounded
    val effectivePureBlackClock = customTheme?.let {
        it.isPureBlackClock || it.renderer == CoverAnimationRenderer.SOLID_CLOCK
    } ?: prefs.theme.isPureBlackClock
    val activeThemeKey = customTheme?.id ?: prefs.theme.name
    var elapsedSec by remember(activeThemeKey) { mutableFloatStateOf(0f) }
    val needsContinuousAnimation = !effectivePureBlackClock
    LaunchedEffect(lifecycleOwner, needsContinuousAnimation, prefs.animationSpeed, windowInfo.isWindowFocused) {
        if (!needsContinuousAnimation) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastFrameNs = 0L
            val speed = prefs.animationSpeed.multiplier
            while (true) {
                if (!windowInfo.isWindowFocused) {
                    lastFrameNs = 0L
                    delay(180L)
                    continue
                }
                withFrameNanos { frameNs ->
                    if (lastFrameNs != 0L) {
                        val dt = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        elapsedSec += dt * speed
                    }
                    lastFrameNs = frameNs
                }
            }
        }
    }

    // Interactive tap effects (ripples, bubbles, fireworks, orbs, floating symbols, skater/warp/snow boost)
    val touchRipples = remember { mutableStateListOf<InteractiveTouchRipple>() }
    var lastSkateBoostSec by remember(activeThemeKey) { mutableFloatStateOf(-10f) }

    // Swipe-up drag offset for SWIPE_UP unlock mode
    val dragOffsetPx = remember { Animatable(0f) }
    val swipeThresholdPx = with(density) { 110.dp.toPx() }
    var singleTapNoticeVisible by remember { mutableStateOf(false) }
    var singleTapCounter by remember { mutableIntStateOf(0) }
    LaunchedEffect(singleTapCounter) {
        if (singleTapCounter > 0) {
            singleTapNoticeVisible = true
            delay(1600L)
            singleTapNoticeVisible = false
        }
    }

    fun recordThemeTapInteraction(pos: Offset, widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        val xFrac = (pos.x / widthPx.toFloat()).coerceIn(0.05f, 0.95f)
        val yFrac = (pos.y / heightPx.toFloat()).coerceIn(0.05f, 0.95f)
        if (customTheme != null) {
            val scaledTime = elapsedSec * customTheme.sanitized().speedMultiplier
            when (customTheme.renderer) {
                CoverAnimationRenderer.LIQUID_RIPPLE,
                CoverAnimationRenderer.WINDOWS_BUBBLES,
                CoverAnimationRenderer.FIREWORKS,
                CoverAnimationRenderer.BOUNCING_ORBS,
                CoverAnimationRenderer.FLOATING_SYMBOLS -> {
                    touchRipples.add(InteractiveTouchRipple(xFrac, yFrac, scaledTime))
                    if (touchRipples.size > 8) touchRipples.removeAt(0)
                }
                CoverAnimationRenderer.SKATEBOARD_RIDER,
                CoverAnimationRenderer.SNOWFALL,
                CoverAnimationRenderer.STARFIELD_WARP -> {
                    lastSkateBoostSec = scaledTime
                }
                else -> Unit
            }
            return
        }
        when (prefs.theme) {
            ScreenCoverTheme.LIQUID_RIPPLE,
            ScreenCoverTheme.WINDOWS_BUBBLES -> {
                touchRipples.add(
                    InteractiveTouchRipple(
                        xFraction = xFrac,
                        yFraction = yFrac,
                        bornTimeSec = elapsedSec
                    )
                )
                if (touchRipples.size > 8) touchRipples.removeAt(0)
            }
            ScreenCoverTheme.SKATEBOARD_RIDER -> {
                lastSkateBoostSec = elapsedSec
            }
            else -> Unit
        }
    }

    val gestureModifier = when (prefs.unlockMode) {
        ScreenCoverUnlockMode.SINGLE_TAP -> Modifier.pointerInput(prefs.unlockMode) {
            detectTapGestures(onTap = { onRequestUnlock() })
        }
        ScreenCoverUnlockMode.DOUBLE_TAP -> Modifier.pointerInput(prefs.unlockMode, activeThemeKey) {
            detectTapGestures(
                onTap = { pos ->
                    recordThemeTapInteraction(pos, size.width, size.height)
                    singleTapCounter++
                },
                onDoubleTap = { onRequestUnlock() }
            )
        }
        ScreenCoverUnlockMode.SWIPE_UP -> Modifier
            .pointerInput(prefs.unlockMode, prefs.theme) {
                detectTapGestures(
                    onTap = { pos ->
                        recordThemeTapInteraction(pos, size.width, size.height)
                        singleTapCounter++
                    }
                )
            }
            .pointerInput(prefs.unlockMode) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragOffsetPx.value + dragAmount).coerceAtMost(0f)
                        scope.launch { dragOffsetPx.snapTo(next) }
                    },
                    onDragEnd = {
                        if (abs(dragOffsetPx.value) >= swipeThresholdPx) {
                            onRequestUnlock()
                        } else {
                            scope.launch {
                                dragOffsetPx.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragOffsetPx.animateTo(0f, spring()) }
                    }
                )
            }
    }

    val dragProgress = (abs(dragOffsetPx.value) / (swipeThresholdPx * 1.8f)).coerceIn(0f, 0.55f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer {
                translationY = dragOffsetPx.value * 0.45f
                alpha = 1f - dragProgress
            }
            .then(gestureModifier)
            .testTag("full_screen_cover_overlay")
    ) {
        // Layer 1: Full-screen Theme Animation or Pure Black AMOLED Surface
        if (customTheme != null) {
            CustomJsonCoverCanvas(
                spec = customTheme,
                timeSec = elapsedSec,
                touchImpulses = touchRipples.map { CoverTapImpulse(it.xFraction, it.yFraction, it.bornTimeSec) },
                lastBoostSec = lastSkateBoostSec,
                fallbackBuiltIn = { builtInTheme, scaledT ->
                    when (builtInTheme) {
                        ScreenCoverTheme.AURORA_SILK -> AuroraSilkCanvas(timeSec = scaledT)
                        ScreenCoverTheme.CYBER_MATRIX -> CyberMatrixCanvas(timeSec = scaledT)
                        ScreenCoverTheme.COSMIC_ORBIT -> CosmicOrbitCanvas(timeSec = scaledT)
                        ScreenCoverTheme.LIQUID_RIPPLE -> LiquidRippleFireflyCanvas(timeSec = scaledT, touchRipples = touchRipples)
                        ScreenCoverTheme.PRISM_GEOMETRY -> PrismGeometryCanvas(timeSec = scaledT)
                        ScreenCoverTheme.WINDOWS_BUBBLES -> WindowsBubblesCanvas(timeSec = scaledT, touchBubbles = touchRipples)
                        ScreenCoverTheme.SKATEBOARD_RIDER -> SkateboardRiderCanvas(timeSec = scaledT, lastBoostSec = lastSkateBoostSec)
                        ScreenCoverTheme.DIGITAL_CLOCK_BLACK -> Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                    }
                }
            )
        } else {
            when (prefs.theme) {
                ScreenCoverTheme.AURORA_SILK -> AuroraSilkCanvas(timeSec = elapsedSec)
                ScreenCoverTheme.CYBER_MATRIX -> CyberMatrixCanvas(timeSec = elapsedSec)
                ScreenCoverTheme.COSMIC_ORBIT -> CosmicOrbitCanvas(timeSec = elapsedSec)
                ScreenCoverTheme.LIQUID_RIPPLE -> LiquidRippleFireflyCanvas(
                    timeSec = elapsedSec,
                    touchRipples = touchRipples
                )
                ScreenCoverTheme.PRISM_GEOMETRY -> PrismGeometryCanvas(timeSec = elapsedSec)
                ScreenCoverTheme.WINDOWS_BUBBLES -> WindowsBubblesCanvas(
                    timeSec = elapsedSec,
                    touchBubbles = touchRipples
                )
                ScreenCoverTheme.SKATEBOARD_RIDER -> SkateboardRiderCanvas(
                    timeSec = elapsedSec,
                    lastBoostSec = lastSkateBoostSec
                )
                ScreenCoverTheme.DIGITAL_CLOCK_BLACK -> {
                    // Pure #000000 AMOLED true black surface (0 sub-pixel backlight power)
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                }
            }
        }

        // Layer 2: Clock, Date, Battery & Store Name Overlay
        if (effectivePureBlackClock) {
            AmoledDigitalClockCenterpiece(
                nowMillis = nowMillis,
                prefs = prefs,
                storeName = storeName,
                battery = batteryReading
            )
        } else if (prefs.showClockOverlay) {
            AnimatedThemeClockHud(
                nowMillis = nowMillis,
                prefs = prefs,
                storeName = storeName,
                battery = batteryReading
            )
        }

        // Layer 3: Subtle Unlock Hint Footer (respects system bar area gracefully)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (singleTapNoticeVisible && prefs.unlockMode != ScreenCoverUnlockMode.SINGLE_TAP) {
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = prefs.unlockMode.hintId,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = when {
                        pinRequired -> Icons.Rounded.Lock
                        prefs.unlockMode == ScreenCoverUnlockMode.SWIPE_UP -> Icons.Rounded.KeyboardArrowUp
                        else -> Icons.Rounded.TouchApp
                    },
                    contentDescription = null,
                    tint = Color.White.copy(alpha = if (effectivePureBlackClock) 0.42f else 0.65f),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = buildString {
                        append(prefs.unlockMode.hintId)
                        if (pinRequired) append(" • PIN")
                    },
                    color = Color.White.copy(alpha = if (prefs.theme.isPureBlackClock) 0.42f else 0.70f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Layer 4: True Black Dimming Veil (night-friendly & saves AMOLED battery)
        if (prefs.brightnessDimLevel > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = prefs.brightnessDimLevel.coerceIn(0f, 0.75f)))
            )
        }
    }
}

// =================================================================================================
// TEMA 1: AURORA GELOMBANG SUTRA (Harmonic Multi-Layer Polar Aurora Curtains)
// =================================================================================================
@Composable
private fun AuroraSilkCanvas(timeSec: Float) {
    val ribbonPath = remember { Path() }
    val bgColors = remember { listOf(Color(0xFF030714), Color(0xFF071B2E), Color(0xFF040A18)) }
    val curtainColors = remember {
        listOf(
            Color(0xFF10B981),
            Color(0xFF22D3EE),
            Color(0xFF818CF8),
            Color(0xFF34D399)
        )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        drawRect(brush = Brush.verticalGradient(bgColors))

        // Twinkling arctic sky stars
        for (star in AURORA_STARS) {
            val twinkle = 0.25f + 0.75f * (0.5f + 0.5f * sin(timeSec * 1.4f + star[3]))
            drawCircle(
                color = Color.White.copy(alpha = 0.55f * twinkle),
                radius = star[2] * density,
                center = Offset(star[0] * w, star[1] * h)
            )
        }

        // 4 layered flowing silk aurora ribbons with vertical shimmer curtains
        val segments = 24
        for (layer in 0..3) {
            val baseY = h * (0.24f + layer * 0.13f)
            val amp1 = h * (0.045f + layer * 0.010f)
            val amp2 = h * 0.024f
            val speed = (0.52f + layer * 0.14f) * if (layer % 2 == 0) 1f else -1f
            val curtainHeight = h * (0.22f + layer * 0.04f)
            val baseColor = curtainColors[layer]

            ribbonPath.reset()
            for (s in 0..segments) {
                val frac = s / segments.toFloat()
                val x = frac * w
                val wave = sin(frac * PI.toFloat() * (2.2f + layer * 0.45f) + timeSec * speed) * amp1 +
                    cos(frac * PI.toFloat() * 4.5f - timeSec * speed * 1.3f + layer) * amp2
                val y = baseY + wave
                if (s == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
            }
            for (s in segments downTo 0) {
                val frac = s / segments.toFloat()
                val x = frac * w
                val wave = sin(frac * PI.toFloat() * (2.2f + layer * 0.45f) + timeSec * speed) * amp1 +
                    cos(frac * PI.toFloat() * 4.5f - timeSec * speed * 1.3f + layer) * amp2
                val lift = curtainHeight * (0.72f + 0.28f * sin(frac * 6f + timeSec * 0.8f + layer))
                ribbonPath.lineTo(x, baseY + wave + lift)
            }
            ribbonPath.close()

            val alphaTop = 0.34f - layer * 0.04f
            drawPath(
                path = ribbonPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        baseColor.copy(alpha = 0f),
                        baseColor.copy(alpha = alphaTop),
                        baseColor.copy(alpha = alphaTop * 0.45f),
                        Color.Transparent
                    ),
                    startY = baseY - amp1 - amp2,
                    endY = baseY + curtainHeight + amp1
                )
            )
        }
    }
}

// =================================================================================================
// TEMA 2: HUJAN MATRIX DIGITAL (Vertical Falling Code Streams with Glowing Heads)
// =================================================================================================
@Composable
private fun CyberMatrixCanvas(timeSec: Float) {
    val headPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
    }
    val trailPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Deep cyber obsidian gradient
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF010804), Color(0xFF03140B), Color(0xFF010603))
            )
        )

        val colW = w / MATRIX_COLUMN_COUNT.toFloat()
        val cellH = (colW * 1.25f).coerceIn(18f, 36f)
        val rows = (h / cellH).toInt().coerceAtLeast(16) + 6

        headPaint.textSize = (colW * 0.72f).coerceIn(14f, 28f)
        trailPaint.textSize = headPaint.textSize

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            for (c in 0 until MATRIX_COLUMN_COUNT) {
                val spec = MATRIX_COL_SEEDS[c]
                val speed = spec[0]
                val phase = spec[1]
                val trailLen = spec[2].toInt()
                val glyphBase = spec[3].toInt()

                val progress = (timeSec * speed + phase) % 1.45f
                val headRow = (progress * rows).toInt()
                val cx = (c + 0.5f) * colW

                // Faint ambient emerald column glow behind active head
                val headY = headRow * cellH
                if (headY in -cellH..(h + cellH * 2)) {
                    drawCircle(
                        color = Color(0xFF00E676).copy(alpha = 0.14f),
                        radius = colW * 1.15f,
                        center = Offset(cx, headY)
                    )
                }

                for (step in 0 until trailLen) {
                    val row = headRow - step
                    val y = row * cellH
                    if (y < -cellH || y > h + cellH) continue
                    val glyphIdx = (glyphBase + row * 7 + (timeSec * 3.5f).toInt() + step)
                        .let { ((it % MATRIX_GLYPHS.size) + MATRIX_GLYPHS.size) % MATRIX_GLYPHS.size }
                    val ch = MATRIX_GLYPHS[glyphIdx].toString()

                    if (step == 0) {
                        headPaint.color = Color(0xFFD9FFE8).toArgb()
                        native.drawText(ch, cx, y, headPaint)
                    } else {
                        val fade = (1f - step.toFloat() / trailLen.toFloat()).coerceIn(0.06f, 0.92f)
                        val color = if (step <= 2) {
                            Color(0xFF00FF88).copy(alpha = fade * 0.92f)
                        } else {
                            Color(0xFF00C853).copy(alpha = fade * 0.68f)
                        }
                        trailPaint.color = color.toArgb()
                        native.drawText(ch, cx, y, trailPaint)
                    }
                }
            }
        }
    }
}

// =================================================================================================
// TEMA 3: GALAKSI ORBIT KOSMIK (Spiral Galaxy + Planetary Orbits + Shooting Meteors)
// =================================================================================================
@Composable
private fun CosmicOrbitCanvas(timeSec: Float) {
    val starColors = remember {
        arrayOf(
            Color(0xFFE0E7FF),
            Color(0xFFC084FC),
            Color(0xFFF472B6),
            Color(0xFF67E8F9)
        )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val cx = w * 0.5f
        val cy = h * 0.48f
        val maxR = min(w, h) * 0.48f

        // Deep cosmic nebula backdrop
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF1A0B3B), Color(0xFF0A051D), Color(0xFF03020A)),
                center = Offset(cx, cy),
                radius = maxR * 1.9f
            )
        )

        // Luminous galactic core glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFA855F7).copy(alpha = 0.32f),
                    Color(0xFFEC4899).copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = maxR * 0.72f
            ),
            radius = maxR * 0.72f,
            center = Offset(cx, cy)
        )

        // 3 tilted orbital rings & orbiting planets
        for (ring in 0..2) {
            val rx = maxR * (0.36f + ring * 0.26f)
            val ry = rx * (0.42f + ring * 0.08f)
            val ringColor = starColors[(ring + 1) % starColors.size]
            drawOval(
                color = ringColor.copy(alpha = 0.22f),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = 1.1.dp.toPx())
            )
            val orbitAngle = timeSec * (0.55f - ring * 0.13f) + ring * 2.1f
            val px = cx + cos(orbitAngle) * rx
            val py = cy + sin(orbitAngle) * ry
            val planetR = (5.5f + ring * 1.8f) * density
            drawCircle(
                color = ringColor.copy(alpha = 0.30f),
                radius = planetR * 2.3f,
                center = Offset(px, py)
            )
            drawCircle(
                color = ringColor,
                radius = planetR,
                center = Offset(px, py)
            )
        }

        // Rotating 3-arm logarithmic spiral galaxy stars
        for (star in COSMIC_STARS) {
            val dist = star[0] * maxR * 1.18f
            val angularSpeed = 0.12f + (1f - star[0]) * 0.34f
            val angle = star[1] + timeSec * angularSpeed
            val sx = cx + cos(angle) * dist
            val sy = cy + sin(angle) * dist * 0.78f
            val twinkle = 0.45f + 0.55f * sin(timeSec * 2.1f + star[1] * 3f)
            val col = starColors[star[3].toInt() % starColors.size]
            drawCircle(
                color = col.copy(alpha = (0.85f * twinkle).coerceIn(0.15f, 0.95f)),
                radius = star[2] * density * 0.75f,
                center = Offset(sx, sy)
            )
        }

        // Periodic diagonal shooting meteor every ~4.5s
        val meteorCycle = timeSec % 4.5f
        if (meteorCycle < 0.85f) {
            val p = meteorCycle / 0.85f
            val seed = (timeSec / 4.5f).toInt()
            val startX = w * (0.15f + (seed * 37 % 70) / 100f)
            val startY = h * (0.08f + (seed * 23 % 32) / 100f)
            val dx = w * 0.34f
            val dy = h * 0.18f
            val headX = startX + dx * p
            val headY = startY + dy * p
            val tailX = headX - dx * 0.24f
            val tailY = headY - dy * 0.24f
            val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, Color(0xFFE0F2FE).copy(alpha = 0.92f * fade)),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY)
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color.White.copy(alpha = fade),
                radius = 2.6.dp.toPx(),
                center = Offset(headX, headY)
            )
        }
    }
}

// =================================================================================================
// TEMA 4: RIAK AIR & KUNANG-KUNANG (Concentric Water Ripples + Organic Drifting Fireflies)
// =================================================================================================
@Composable
private fun LiquidRippleFireflyCanvas(
    timeSec: Float,
    touchRipples: List<InteractiveTouchRipple>
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val maxRadius = min(w, h) * 0.44f

        // Midnight tranquil pond backdrop
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF031019), Color(0xFF062333), Color(0xFF020B12))
            )
        )

        // Timed autonomous water drops producing concentric rings
        for (origin in AUTO_RIPPLE_ORIGINS) {
            val cycle = ((timeSec * 0.24f) + origin[2]) % 1f
            val cx = origin[0] * w
            val cy = origin[1] * h
            for (ring in 0..2) {
                val rProg = (cycle - ring * 0.14f)
                if (rProg in 0.01f..1f) {
                    val radius = rProg * maxRadius
                    val alpha = (1f - rProg) * (1f - rProg) * 0.48f
                    drawCircle(
                        color = Color(0xFF22D3EE).copy(alpha = alpha),
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = (2.2f - rProg * 1.4f).coerceAtLeast(0.6f).dp.toPx())
                    )
                }
            }
        }

        // Interactive tap ripples triggered by user's finger
        for (tap in touchRipples) {
            val age = timeSec - tap.bornTimeSec
            if (age in 0f..2.6f) {
                val p = age / 2.6f
                val cx = tap.xFraction * w
                val cy = tap.yFraction * h
                for (ring in 0..1) {
                    val rp = (p - ring * 0.16f)
                    if (rp in 0.01f..1f) {
                        val alpha = (1f - rp) * (1f - rp) * 0.72f
                        drawCircle(
                            color = Color(0xFF67E8F9).copy(alpha = alpha),
                            radius = rp * maxRadius * 1.15f,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }
        }

        // Warm golden-amber fireflies gliding along Lissajous paths
        for (fly in FIREFLY_SPECS) {
            val driftX = sin(timeSec * fly[2] + fly[4]) * w * 0.09f
            val driftY = cos(timeSec * fly[3] + fly[4] * 1.3f) * h * 0.07f
            val fx = (fly[0] * w + driftX).coerceIn(12f, w - 12f)
            val fy = (fly[1] * h + driftY).coerceIn(12f, h - 12f)
            val pulse = 0.25f + 0.75f * (0.5f + 0.5f * sin(timeSec * 2.4f + fly[4] * 2f))
            val haloR = (12f + 10f * pulse) * density
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFDE047).copy(alpha = 0.45f * pulse),
                        Color(0xFFF59E0B).copy(alpha = 0.14f * pulse),
                        Color.Transparent
                    ),
                    center = Offset(fx, fy),
                    radius = haloR
                ),
                radius = haloR,
                center = Offset(fx, fy)
            )
            drawCircle(
                color = Color(0xFFFEF9C3).copy(alpha = 0.92f * pulse),
                radius = 2.4.dp.toPx(),
                center = Offset(fx, fy)
            )
        }
    }
}

// =================================================================================================
// TEMA 5: GEOMETRI KRISTAL PRISMA (Rotating Morphing Crystal Polygons + Spectral Light Beams)
// =================================================================================================
@Composable
private fun PrismGeometryCanvas(timeSec: Float) {
    val polyPath = remember { Path() }
    val palette = remember {
        arrayOf(
            Color(0xFFF43F5E),
            Color(0xFF8B5CF6),
            Color(0xFF06B6D4),
            Color(0xFFF59E0B),
            Color(0xFFEC4899)
        )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val cx = w * 0.5f
        val cy = h * 0.48f
        val baseR = min(w, h) * 0.44f

        // Royal obsidian-indigo prism backdrop
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF090516), Color(0xFF150B2E), Color(0xFF06040F)),
                start = Offset.Zero,
                end = Offset(w, h)
            )
        )

        // Sweeping spectral light rays from center
        val rayCount = 8
        for (r in 0 until rayCount) {
            val rayAngle = timeSec * 0.22f + r * (2f * PI.toFloat() / rayCount)
            val ex = cx + cos(rayAngle) * (w + h) * 0.5f
            val ey = cy + sin(rayAngle) * (w + h) * 0.5f
            val col = palette[r % palette.size]
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(col.copy(alpha = 0.22f), Color.Transparent),
                    start = Offset(cx, cy),
                    end = Offset(ex, ey)
                ),
                start = Offset(cx, cy),
                end = Offset(ex, ey),
                strokeWidth = 28.dp.toPx()
            )
        }

        // 5 nested rotating breathing crystal polygons with facet spokes
        val sidesList = intArrayOf(6, 8, 6, 4, 3)
        for (layer in 0 until 5) {
            val sides = sidesList[layer]
            val breath = 1f + 0.08f * sin(timeSec * (0.9f + layer * 0.2f) + layer * 1.2f)
            val radius = baseR * (1.02f - layer * 0.17f) * breath
            val rot = timeSec * (0.28f + layer * 0.12f) * if (layer % 2 == 0) 1f else -1f
            val col = palette[layer % palette.size]

            polyPath.reset()
            for (v in 0 until sides) {
                val theta = rot + v * (2f * PI.toFloat() / sides)
                val vx = cx + cos(theta) * radius
                val vy = cy + sin(theta) * radius
                if (v == 0) polyPath.moveTo(vx, vy) else polyPath.lineTo(vx, vy)
            }
            polyPath.close()

            drawPath(
                path = polyPath,
                color = col.copy(alpha = 0.06f + layer * 0.02f)
            )
            drawPath(
                path = polyPath,
                color = col.copy(alpha = 0.65f - layer * 0.06f),
                style = Stroke(width = (1.9f - layer * 0.18f).coerceAtLeast(1f).dp.toPx())
            )

            // Draw glowing crystal corner vertices & inner spoke lines on outer 2 prisms
            if (layer <= 1) {
                for (v in 0 until sides) {
                    val theta = rot + v * (2f * PI.toFloat() / sides)
                    val vx = cx + cos(theta) * radius
                    val vy = cy + sin(theta) * radius
                    drawCircle(
                        color = Color.White.copy(alpha = 0.78f),
                        radius = 2.6.dp.toPx(),
                        center = Offset(vx, vy)
                    )
                    if (layer == 0) {
                        val oppositeTheta = theta + PI.toFloat()
                        val ox = cx + cos(oppositeTheta) * radius * 0.32f
                        val oy = cy + sin(oppositeTheta) * radius * 0.32f
                        drawLine(
                            color = col.copy(alpha = 0.22f),
                            start = Offset(vx, vy),
                            end = Offset(ox, oy),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }
        }
    }
}

// =================================================================================================
// TEMA 6: BALON WINDOWS (Classic Glossy Iridescent Bouncing Glass Soap Bubbles ala Windows)
// =================================================================================================
private fun triangleBounce(value: Float, minVal: Float, maxVal: Float): Float {
    val span = (maxVal - minVal).coerceAtLeast(1f)
    val period = span * 2f
    val shifted = ((value - minVal) % period + period) % period
    return if (shifted <= span) minVal + shifted else maxVal - (shifted - span)
}

@Composable
private fun WindowsBubblesCanvas(
    timeSec: Float,
    touchBubbles: List<InteractiveTouchRipple>
) {
    val bgColors = remember {
        listOf(
            Color(0xFF040B18),
            Color(0xFF0A1D38),
            Color(0xFF07162C),
            Color(0xFF030812)
        )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Sleek dark Windows Aero glass midnight backdrop
        drawRect(brush = Brush.verticalGradient(bgColors))

        // Subtle Aero horizon glow ribbons
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF0EA5E9).copy(alpha = 0.14f), Color.Transparent),
                center = Offset(w * 0.22f, h * 0.26f),
                radius = min(w, h) * 0.65f
            ),
            radius = min(w, h) * 0.65f,
            center = Offset(w * 0.22f, h * 0.26f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFA855F7).copy(alpha = 0.12f), Color.Transparent),
                center = Offset(w * 0.78f, h * 0.72f),
                radius = min(w, h) * 0.60f
            ),
            radius = min(w, h) * 0.60f,
            center = Offset(w * 0.78f, h * 0.72f)
        )

        fun drawGlossyWindowsBubble(
            cx: Float,
            cy: Float,
            radius: Float,
            phase: Float,
            alphaScale: Float = 1f
        ) {
            if (radius <= 2f || alphaScale <= 0.01f) return
            val shimmer = 0.5f + 0.5f * sin(timeSec * 1.15f + phase)
            val tintA = if (shimmer > 0.5f) Color(0xFF38BDF8) else Color(0xFFF472B6)
            val tintB = if (shimmer > 0.5f) Color(0xFFA855F7) else Color(0xFF34D399)

            // 1. Translucent soap-film interior
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = 0.02f * alphaScale),
                        0.58f to tintA.copy(alpha = 0.05f * alphaScale),
                        0.84f to tintB.copy(alpha = 0.18f * alphaScale),
                        0.96f to Color.White.copy(alpha = 0.36f * alphaScale),
                        1.00f to Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = radius
                ),
                radius = radius,
                center = Offset(cx, cy)
            )

            // 2. Iridescent rainbow rim (rotating sweep gradient)
            val rotIdx = ((phase + timeSec * 0.45f) % 6.28f)
            val rimColors = if (sin(rotIdx) >= 0f) {
                listOf(
                    Color(0xFF38BDF8).copy(alpha = 0.85f * alphaScale),
                    Color(0xFFA855F7).copy(alpha = 0.78f * alphaScale),
                    Color(0xFFF472B6).copy(alpha = 0.85f * alphaScale),
                    Color(0xFFFBBF24).copy(alpha = 0.75f * alphaScale),
                    Color(0xFF34D399).copy(alpha = 0.82f * alphaScale),
                    Color(0xFF38BDF8).copy(alpha = 0.85f * alphaScale)
                )
            } else {
                listOf(
                    Color(0xFFF472B6).copy(alpha = 0.85f * alphaScale),
                    Color(0xFF38BDF8).copy(alpha = 0.82f * alphaScale),
                    Color(0xFF34D399).copy(alpha = 0.78f * alphaScale),
                    Color(0xFFA855F7).copy(alpha = 0.85f * alphaScale),
                    Color(0xFFFDE047).copy(alpha = 0.75f * alphaScale),
                    Color(0xFFF472B6).copy(alpha = 0.85f * alphaScale)
                )
            }
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = rimColors,
                    center = Offset(cx, cy)
                ),
                radius = radius - 1.2.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = (radius * 0.075f).coerceIn(1.5.dp.toPx(), 4.dp.toPx()))
            )

            // 3. Top-left curved white glass window specular arc
            val arcInset = radius * 0.20f
            drawArc(
                color = Color.White.copy(alpha = 0.78f * alphaScale),
                startAngle = 202f,
                sweepAngle = 56f,
                useCenter = false,
                topLeft = Offset(cx - radius + arcInset, cy - radius + arcInset),
                size = Size((radius - arcInset) * 2f, (radius - arcInset) * 2f),
                style = Stroke(
                    width = (radius * 0.11f).coerceIn(2.dp.toPx(), 6.5.dp.toPx()),
                    cap = StrokeCap.Round
                )
            )

            // 4. Crisp secondary top-left pinpoint highlight
            drawCircle(
                color = Color.White.copy(alpha = 0.86f * alphaScale),
                radius = (radius * 0.085f).coerceIn(1.8.dp.toPx(), 5.dp.toPx()),
                center = Offset(cx - radius * 0.42f, cy - radius * 0.46f)
            )

            // 5. Bottom-right warm/cyan iridescent caustic crescent
            val lowerInset = radius * 0.14f
            drawArc(
                color = tintA.copy(alpha = 0.52f * alphaScale),
                startAngle = 22f,
                sweepAngle = 48f,
                useCenter = false,
                topLeft = Offset(cx - radius + lowerInset, cy - radius + lowerInset),
                size = Size((radius - lowerInset) * 2f, (radius - lowerInset) * 2f),
                style = Stroke(
                    width = (radius * 0.07f).coerceIn(1.4.dp.toPx(), 4.dp.toPx()),
                    cap = StrokeCap.Round
                )
            )
        }

        // Render 16 autonomous smoothly-bouncing Windows soap bubbles
        for (spec in WINDOWS_BUBBLE_SPECS) {
            val baseR = spec[4] * density
            val wobble = 1f + 0.035f * sin(timeSec * 2.2f + spec[5])
            val r = (baseR * wobble).coerceAtMost(min(w, h) * 0.22f)
            val rawX = spec[0] * w + spec[2] * w * timeSec
            val rawY = spec[1] * h + spec[3] * h * timeSec
            val cx = triangleBounce(rawX, r, w - r)
            val cy = triangleBounce(rawY, r, h - r)
            drawGlossyWindowsBubble(cx = cx, cy = cy, radius = r, phase = spec[5])
        }

        // Render extra user-tapped bubbles floating smoothly upward
        for (tap in touchBubbles) {
            val age = timeSec - tap.bornTimeSec
            if (age in 0f..5.5f) {
                val p = age / 5.5f
                val alpha = sin(min(p * 3.5f, 1f) * (PI.toFloat() / 2f)) * (1f - p * 0.85f)
                val r = (22f + 16f * sin(p * PI.toFloat())) * density
                val cx = triangleBounce(
                    tap.xFraction * w + sin(age * 2.1f) * 26f * density,
                    r,
                    w - r
                )
                val cy = triangleBounce(
                    tap.yFraction * h - age * h * 0.14f,
                    r,
                    h - r
                )
                drawGlossyWindowsBubble(
                    cx = cx,
                    cy = cy,
                    radius = r,
                    phase = tap.bornTimeSec * 3.1f,
                    alphaScale = alpha.coerceIn(0f, 1f)
                )
            }
        }
    }
}

// =================================================================================================
// TEMA 7: PEMAIN SKATEBOARD (Animated Neon Urban Skater: Pumping, Ollie, Kickflip & Parallax City)
// =================================================================================================
@Composable
private fun SkateboardRiderCanvas(
    timeSec: Float,
    lastBoostSec: Float
) {
    val skyColors = remember {
        listOf(
            Color(0xFF070917),
            Color(0xFF171133),
            Color(0xFF341848),
            Color(0xFF6B244B),
            Color(0xFF120C1F)
        )
    }
    val deckPath = remember { Path() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val groundY = h * 0.78f
        val horizonY = h * 0.66f
        val skaterScale = (min(w, h) / 390f).coerceIn(0.75f, 1.45f) * density

        // 1. Twilight-neon dusk sky gradient
        drawRect(brush = Brush.verticalGradient(skyColors))

        // 2. Twinkling evening stars in upper sky
        for (i in 0 until 28) {
            val sx = ((i * 67 + 13) % 100) / 100f * w
            val sy = ((i * 29 + 7) % 42) / 100f * h
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(timeSec * 1.9f + i * 0.8f))
            drawCircle(
                color = Color(0xFFFDE68A).copy(alpha = 0.58f * tw),
                radius = (1.1f + (i % 3) * 0.5f) * density,
                center = Offset(sx, sy)
            )
        }

        // 3. Retro glowing sunset/moon orb behind the skyline
        val sunCenter = Offset(w * 0.76f, h * 0.30f)
        val sunR = min(w, h) * 0.14f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFF97316).copy(alpha = 0.42f),
                    Color(0xFFEC4899).copy(alpha = 0.16f),
                    Color.Transparent
                ),
                center = sunCenter,
                radius = sunR * 2.3f
            ),
            radius = sunR * 2.3f,
            center = sunCenter
        )
        drawCircle(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFDE047), Color(0xFFF97316), Color(0xFFEC4899)),
                startY = sunCenter.y - sunR,
                endY = sunCenter.y + sunR
            ),
            radius = sunR,
            center = sunCenter
        )

        // 4. Slow parallax scrolling city skyline with lit windows
        val skylineLoopW = w * 1.65f
        val skylineShift = (timeSec * w * 0.065f) % skylineLoopW
        var curX = 0f
        for (spec in SKATE_SKYLINE_SPECS) {
            val bw = spec[0] * skylineLoopW
            val bh = spec[1] * h
            val seed = spec[2].toInt()
            for (copy in 0..1) {
                val bx = curX - skylineShift + copy * skylineLoopW
                if (bx + bw < -10f || bx > w + 10f) continue
                val topY = horizonY - bh
                drawRect(
                    color = Color(0xFF140D29),
                    topLeft = Offset(bx, topY),
                    size = Size(bw + 1f, bh + (groundY - horizonY))
                )
                // Glowing neon rooftop trim on alternating buildings
                if (seed % 3 == 0) {
                    drawLine(
                        color = Color(0xFF22D3EE).copy(alpha = 0.48f),
                        start = Offset(bx + 2f, topY),
                        end = Offset(bx + bw - 2f, topY),
                        strokeWidth = 1.6.dp.toPx()
                    )
                }
                // Warm lit apartment windows
                val cols = (bw / (10f * density)).toInt().coerceIn(2, 5)
                val rows = (bh / (14f * density)).toInt().coerceIn(2, 8)
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if ((seed + r * 5 + c * 3) % 3 == 0) {
                            val wx = bx + (c + 0.35f) * (bw / cols)
                            val wy = topY + (r + 0.35f) * (bh / rows)
                            drawRect(
                                color = if ((r + c) % 2 == 0) Color(0xFFFDE68A).copy(alpha = 0.36f)
                                else Color(0xFF67E8F9).copy(alpha = 0.28f),
                                topLeft = Offset(wx, wy),
                                size = Size(3.5f * density, 5f * density)
                            )
                        }
                    }
                }
            }
            curX += bw
        }

        // 5. Midground scrolling skatepark neon streetlamps & grind rails
        val railSpacing = w * 0.58f
        val railOffset = (timeSec * w * 0.26f) % railSpacing
        for (i in -1..3) {
            val rx = i * railSpacing - railOffset
            val postTopY = horizonY - 26f * density
            // Streetlamp pole + warm pool of light
            drawLine(
                color = Color(0xFF312E81),
                start = Offset(rx, groundY),
                end = Offset(rx, postTopY),
                strokeWidth = 2.6.dp.toPx()
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.38f), Color.Transparent),
                    center = Offset(rx, postTopY),
                    radius = 22f * density
                ),
                radius = 22f * density,
                center = Offset(rx, postTopY)
            )
            drawCircle(
                color = Color(0xFFE0F2FE),
                radius = 3.2f * density,
                center = Offset(rx, postTopY)
            )
            // Low skatepark grind rail between poles
            val railX1 = rx + railSpacing * 0.28f
            val railX2 = rx + railSpacing * 0.62f
            val railY = groundY - 14f * density
            drawLine(
                color = Color(0xFFF97316).copy(alpha = 0.55f),
                start = Offset(railX1, railY),
                end = Offset(railX2, railY),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF475569),
                start = Offset(railX1 + 6f * density, railY),
                end = Offset(railX1 + 6f * density, groundY),
                strokeWidth = 2.dp.toPx()
            )
            drawLine(
                color = Color(0xFF475569),
                start = Offset(railX2 - 6f * density, railY),
                end = Offset(railX2 - 6f * density, groundY),
                strokeWidth = 2.dp.toPx()
            )
        }

        // 6. Concrete skate street deck & neon curb reflection
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF1E1B3A), Color(0xFF0E0B1D), Color(0xFF06040D)),
                startY = groundY,
                endY = h
            ),
            topLeft = Offset(0f, groundY),
            size = Size(w, h - groundY)
        )
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF22D3EE), Color(0xFFF97316), Color(0xFFEC4899), Color(0xFF22D3EE))
            ),
            start = Offset(0f, groundY),
            end = Offset(w, groundY),
            strokeWidth = 2.5.dp.toPx()
        )
        // Fast scrolling asphalt speed dashes
        val dashPeriod = 72f * density
        val dashShift = (timeSec * w * 0.52f) % dashPeriod
        var dx = -dashShift
        while (dx < w + dashPeriod) {
            drawLine(
                color = Color.White.copy(alpha = 0.16f),
                start = Offset(dx, groundY + 18f * density),
                end = Offset(dx + 28f * density, groundY + 18f * density),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF22D3EE).copy(alpha = 0.12f),
                start = Offset(dx + 22f * density, groundY + 38f * density),
                end = Offset(dx + 44f * density, groundY + 38f * density),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            dx += dashPeriod
        }

        // 7. Skater Trick Choreography (4.2s loop: Cruise -> Crouch -> Ollie/Kickflip -> Land)
        // Tapping the screen also triggers an immediate trick boost!
        val boostAge = timeSec - lastBoostSec
        val inManualBoost = boostAge in 0f..1.25f
        val cycleLen = 4.2f
        val cycleT = timeSec % cycleLen

        val jumpFrac: Float
        val crouchAmount: Float
        val boardTiltDeg: Float
        val landingSparkFrac: Float

        if (inManualBoost) {
            val jp = (boostAge / 1.05f).coerceIn(0f, 1f)
            jumpFrac = sin(jp * PI.toFloat()).coerceAtLeast(0f) * 1.15f
            crouchAmount = if (jp > 0.85f) (1f - jp) * 4f else 0.15f
            boardTiltDeg = sin(jp * PI.toFloat() * 2f) * 28f - 12f * jumpFrac
            landingSparkFrac = if (boostAge in 1.02f..1.25f) 1f - (boostAge - 1.02f) / 0.23f else 0f
        } else {
            when {
                // Smooth rhythmic cruising & pumping
                cycleT < 1.85f -> {
                    jumpFrac = 0f
                    crouchAmount = 0.12f + 0.12f * sin(timeSec * 5.2f)
                    boardTiltDeg = sin(timeSec * 2.6f) * 2.5f
                    landingSparkFrac = 0f
                }
                // Deep crouch before popping the tail
                cycleT < 2.25f -> {
                    val p = (cycleT - 1.85f) / 0.40f
                    jumpFrac = 0f
                    crouchAmount = 0.18f + 0.65f * sin(p * (PI.toFloat() / 2f))
                    boardTiltDeg = -p * 6f
                    landingSparkFrac = 0f
                }
                // Parabolic Ollie & Kickflip airtime!
                cycleT < 3.45f -> {
                    val p = (cycleT - 2.25f) / 1.20f
                    jumpFrac = sin(p * PI.toFloat()).coerceAtLeast(0f)
                    crouchAmount = 0.25f + 0.45f * jumpFrac
                    // Pop nose up, level out mid-air with kickflip shimmer, dip into landing
                    boardTiltDeg = when {
                        p < 0.35f -> -26f * (p / 0.35f)
                        p < 0.72f -> -26f + 42f * ((p - 0.35f) / 0.37f)
                        else -> 16f * (1f - (p - 0.72f) / 0.28f)
                    }
                    landingSparkFrac = 0f
                }
                // Touchdown knee absorb + wheel sparks
                else -> {
                    val p = (cycleT - 3.45f) / (cycleLen - 3.45f)
                    jumpFrac = 0f
                    crouchAmount = (1f - p) * 0.55f + 0.12f
                    boardTiltDeg = (1f - p) * 4f
                    landingSparkFrac = (1f - p * 2.2f).coerceIn(0f, 1f)
                }
            }
        }

        // Skater horizontal sway & vertical altitude
        val skaterX = w * 0.46f + sin(timeSec * 0.85f) * w * 0.06f
        val maxJumpPx = 88f * skaterScale
        val jumpHeightPx = jumpFrac * maxJumpPx
        val wheelRadius = 5.4f * skaterScale
        val deckThickness = 4.2f * skaterScale
        val boardBaseY = groundY - wheelRadius * 2f - 4f * skaterScale - jumpHeightPx

        // Dynamic ground shadow (shrinks & softens as skater pops higher)
        val shadowScale = (1f - jumpFrac * 0.48f).coerceIn(0.35f, 1f)
        drawOval(
            color = Color.Black.copy(alpha = 0.52f * shadowScale),
            topLeft = Offset(skaterX - 44f * skaterScale * shadowScale, groundY - 4f * skaterScale),
            size = Size(88f * skaterScale * shadowScale, 11f * skaterScale * shadowScale)
        )

        // Glowing neon motion trails streaming behind skater & board
        for (t in 0..2) {
            val trailY = boardBaseY + (t - 1) * 8f * skaterScale
            val trailLen = (48f + t * 22f + jumpFrac * 28f) * skaterScale
            val trailCol = if (t == 1) Color(0xFF22D3EE) else Color(0xFFF97316)
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, trailCol.copy(alpha = 0.52f - t * 0.10f)),
                    startX = skaterX - 30f * skaterScale - trailLen,
                    endX = skaterX - 28f * skaterScale
                ),
                start = Offset(skaterX - 30f * skaterScale - trailLen, trailY),
                end = Offset(skaterX - 28f * skaterScale, trailY),
                strokeWidth = (2.4f - t * 0.4f) * skaterScale,
                cap = StrokeCap.Round
            )
        }

        // Landing sparks / dust burst on wheel touchdown
        if (landingSparkFrac > 0.02f) {
            for (s in 0..5) {
                val angle = (-155f + s * 28f) * (PI.toFloat() / 180f)
                val dist = (1f - landingSparkFrac) * 34f * skaterScale + 8f * skaterScale
                val px = skaterX + cos(angle) * dist
                val py = groundY + sin(angle) * dist * 0.55f
                drawCircle(
                    color = if (s % 2 == 0) Color(0xFFFDE047).copy(alpha = landingSparkFrac)
                    else Color(0xFF38BDF8).copy(alpha = landingSparkFrac),
                    radius = (2.2f * landingSparkFrac + 1f) * skaterScale,
                    center = Offset(px, py)
                )
            }
        }

        // Helper to rotate a point around skateboard center
        val tiltRad = boardTiltDeg * (PI.toFloat() / 180f)
        val cosT = cos(tiltRad)
        val sinT = sin(tiltRad)
        fun boardPoint(localX: Float, localY: Float): Offset {
            val rx = localX * cosT - localY * sinT
            val ry = localX * sinT + localY * cosT
            return Offset(skaterX + rx, boardBaseY + ry)
        }

        // 8. Draw Skateboard (curved nose/tail deck, trucks & spinning urethane wheels)
        val halfBoard = 40f * skaterScale
        val kickLift = 7f * skaterScale
        val deckTailTip = boardPoint(-halfBoard - 7f * skaterScale, -kickLift)
        val deckTailBend = boardPoint(-halfBoard * 0.72f, 0f)
        val deckNoseBend = boardPoint(halfBoard * 0.72f, 0f)
        val deckNoseTip = boardPoint(halfBoard + 8f * skaterScale, -kickLift)

        // Subtle cyan under-board neon glow
        drawLine(
            color = Color(0xFF22D3EE).copy(alpha = 0.42f + jumpFrac * 0.35f),
            start = boardPoint(-halfBoard * 0.65f, 3f * skaterScale),
            end = boardPoint(halfBoard * 0.65f, 3f * skaterScale),
            strokeWidth = 7f * skaterScale,
            cap = StrokeCap.Round
        )

        // Trucks & spinning wheels
        val wheelSpinAngle = timeSec * 16f
        val wheelOffsetsX = floatArrayOf(-halfBoard * 0.54f, halfBoard * 0.54f)
        for (wxLocal in wheelOffsetsX) {
            val truckTop = boardPoint(wxLocal, 1f * skaterScale)
            val wheelCenter = boardPoint(wxLocal, wheelRadius + 3.5f * skaterScale)
            drawLine(
                color = Color(0xFFCBD5E1),
                start = truckTop,
                end = wheelCenter,
                strokeWidth = 3.2f * skaterScale,
                cap = StrokeCap.Round
            )
            // Urethane wheel rim + core + rotating spoke dot
            drawCircle(
                color = Color(0xFF38BDF8),
                radius = wheelRadius,
                center = wheelCenter
            )
            drawCircle(
                color = Color(0xFF0F172A),
                radius = wheelRadius * 0.48f,
                center = wheelCenter
            )
            val spokeX = wheelCenter.x + cos(wheelSpinAngle) * wheelRadius * 0.72f
            val spokeY = wheelCenter.y + sin(wheelSpinAngle) * wheelRadius * 0.72f
            drawCircle(
                color = Color.White,
                radius = wheelRadius * 0.22f,
                center = Offset(spokeX, spokeY)
            )
        }

        // Curved skateboard deck silhouette
        deckPath.reset()
        deckPath.moveTo(deckTailTip.x, deckTailTip.y)
        deckPath.lineTo(deckTailBend.x, deckTailBend.y)
        deckPath.lineTo(deckNoseBend.x, deckNoseBend.y)
        deckPath.lineTo(deckNoseTip.x, deckNoseTip.y)
        drawPath(
            path = deckPath,
            color = Color(0xFFF97316),
            style = Stroke(width = deckThickness * 1.45f, cap = StrokeCap.Round)
        )
        drawPath(
            path = deckPath,
            color = Color(0xFFFEF08A),
            style = Stroke(width = deckThickness * 0.45f, cap = StrokeCap.Round)
        )

        // 9. Draw Articulated Animated Skater Character
        val backFoot = boardPoint(-halfBoard * 0.46f, -3.5f * skaterScale - jumpFrac * 4f * skaterScale)
        val frontFoot = boardPoint(halfBoard * 0.40f, -3.5f * skaterScale - jumpFrac * 2f * skaterScale)

        val legCompression = crouchAmount * 18f * skaterScale
        val hip = Offset(
            skaterX - 2f * skaterScale + jumpFrac * 4f * skaterScale,
            boardBaseY - (48f * skaterScale - legCompression)
        )
        val backKnee = Offset(
            (backFoot.x + hip.x) * 0.5f - 8f * skaterScale - crouchAmount * 6f * skaterScale,
            (backFoot.y + hip.y) * 0.5f - 4f * skaterScale
        )
        val frontKnee = Offset(
            (frontFoot.x + hip.x) * 0.5f + 10f * skaterScale + crouchAmount * 6f * skaterScale,
            (frontFoot.y + hip.y) * 0.5f - 5f * skaterScale
        )

        val leanForward = (11f + crouchAmount * 9f) * skaterScale
        val shoulder = Offset(
            hip.x + leanForward,
            hip.y - 34f * skaterScale + crouchAmount * 5f * skaterScale
        )
        val headCenter = Offset(
            shoulder.x + 5f * skaterScale,
            shoulder.y - 14f * skaterScale
        )

        // Flowing neon hoodie/scarf ribbon fluttering in the wind behind shoulder
        val scarfWave1 = sin(timeSec * 11f) * 6f * skaterScale
        val scarfWave2 = cos(timeSec * 9.5f) * 8f * skaterScale
        val scarfPath = Path().apply {
            moveTo(shoulder.x - 4f * skaterScale, shoulder.y + 2f * skaterScale)
            quadraticTo(
                shoulder.x - 24f * skaterScale,
                shoulder.y - 4f * skaterScale + scarfWave1,
                shoulder.x - 44f * skaterScale,
                shoulder.y + 4f * skaterScale + scarfWave2
            )
        }
        drawPath(
            path = scarfPath,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFFEC4899).copy(alpha = 0.25f), Color(0xFFF97316))
            ),
            style = Stroke(width = 5.5f * skaterScale, cap = StrokeCap.Round)
        )

        // Back arm (reaching back for balance, lifts higher during ollie/kickflip)
        val armSwing = sin(timeSec * 4.5f) * 6f * skaterScale
        val backElbow = Offset(
            shoulder.x - 18f * skaterScale,
            shoulder.y + 8f * skaterScale - jumpFrac * 16f * skaterScale + armSwing * 0.5f
        )
        val backHand = Offset(
            backElbow.x - 15f * skaterScale,
            backElbow.y - 6f * skaterScale - jumpFrac * 12f * skaterScale + armSwing
        )
        drawLine(Color(0xFF38BDF8), shoulder, backElbow, strokeWidth = 6.2f * skaterScale, cap = StrokeCap.Round)
        drawLine(Color(0xFFF8FAFC), backElbow, backHand, strokeWidth = 5.2f * skaterScale, cap = StrokeCap.Round)

        // Legs (athletic streetwear pants + neon sneakers)
        drawLine(Color(0xFF1E293B), hip, backKnee, strokeWidth = 8.5f * skaterScale, cap = StrokeCap.Round)
        drawLine(Color(0xFF334155), backKnee, backFoot, strokeWidth = 7.5f * skaterScale, cap = StrokeCap.Round)
        drawLine(Color(0xFF1E293B), hip, frontKnee, strokeWidth = 8.5f * skaterScale, cap = StrokeCap.Round)
        drawLine(Color(0xFF334155), frontKnee, frontFoot, strokeWidth = 7.5f * skaterScale, cap = StrokeCap.Round)

        // Sneakers
        drawLine(
            color = Color(0xFFF8FAFC),
            start = Offset(backFoot.x - 4f * skaterScale, backFoot.y),
            end = Offset(backFoot.x + 8f * skaterScale, backFoot.y),
            strokeWidth = 5.5f * skaterScale,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFF22D3EE),
            start = Offset(frontFoot.x - 4f * skaterScale, frontFoot.y),
            end = Offset(frontFoot.x + 9f * skaterScale, frontFoot.y),
            strokeWidth = 5.5f * skaterScale,
            cap = StrokeCap.Round
        )

        // Torso hoodie with vibrant orange-to-cyan neon highlight
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFF97316), Color(0xFFEC4899)),
                start = shoulder,
                end = hip
            ),
            start = shoulder,
            end = hip,
            strokeWidth = 13.5f * skaterScale,
            cap = StrokeCap.Round
        )

        // Front arm (reaches forward/down to style during jump)
        val frontElbow = Offset(
            shoulder.x + 17f * skaterScale,
            shoulder.y + 10f * skaterScale - jumpFrac * 10f * skaterScale - armSwing * 0.4f
        )
        val frontHand = Offset(
            frontElbow.x + 16f * skaterScale,
            frontElbow.y - 4f * skaterScale - jumpFrac * 14f * skaterScale - armSwing * 0.6f
        )
        drawLine(Color(0xFF22D3EE), shoulder, frontElbow, strokeWidth = 6.5f * skaterScale, cap = StrokeCap.Round)
        drawLine(Color(0xFFF8FAFC), frontElbow, frontHand, strokeWidth = 5.2f * skaterScale, cap = StrokeCap.Round)

        // Head + stylish backward skate cap
        val headR = 9.2f * skaterScale
        drawCircle(
            color = Color(0xFFFDE68A),
            radius = headR,
            center = headCenter
        )
        // Cap dome
        drawArc(
            color = Color(0xFF0EA5E9),
            startAngle = 175f,
            sweepAngle = 190f,
            useCenter = true,
            topLeft = Offset(headCenter.x - headR * 1.08f, headCenter.y - headR * 1.08f),
            size = Size(headR * 2.16f, headR * 2.16f)
        )
        // Backward cap brim pointing left into the wind
        drawLine(
            color = Color(0xFFF97316),
            start = Offset(headCenter.x - headR * 0.85f, headCenter.y - headR * 0.1f),
            end = Offset(headCenter.x - headR * 1.85f, headCenter.y - headR * 0.25f),
            strokeWidth = 3.6f * skaterScale,
            cap = StrokeCap.Round
        )
    }
}

// =================================================================================================
// TEMA 8: JAM DIGITAL HITAM AMOLED (Pure #000000 Black Background + Anti Burn-In Pixel Shift)
// =================================================================================================
@Composable
private fun AmoledDigitalClockCenterpiece(
    nowMillis: Long,
    prefs: ScreenCoverPreferences,
    storeName: String,
    battery: LiveBatteryReading
) {
    val date = remember(nowMillis / 1000L) { Date(nowMillis) }
    val minuteBucket = (nowMillis / 60_000L).toInt()
    // Gentle anti-burn-in pixel shift (+/- 10dp) rotating every minute
    val density = LocalDensity.current
    val shiftX = remember(minuteBucket, density.density) {
        with(density) { (sin(minuteBucket * 0.75) * 10.0).toFloat().dp.toPx().roundToInt() }
    }
    val shiftY = remember(minuteBucket, density.density) {
        with(density) { (cos(minuteBucket * 0.55) * 12.0).toFloat().dp.toPx().roundToInt() }
    }

    val hourMin = remember(nowMillis / 1000L, prefs.use24HourFormat) {
        SimpleDateFormat(if (prefs.use24HourFormat) "HH:mm" else "hh:mm", INDONESIAN_LOCALE).format(date)
    }
    val secondsStr = remember(nowMillis / 1000L) {
        SimpleDateFormat("ss", INDONESIAN_LOCALE).format(date)
    }
    val amPmStr = remember(nowMillis / 1000L, prefs.use24HourFormat) {
        if (prefs.use24HourFormat) "" else SimpleDateFormat("a", INDONESIAN_LOCALE).format(date)
    }
    val dateLabel = remember(nowMillis / 60_000L) {
        SimpleDateFormat("EEEE, dd MMMM yyyy", INDONESIAN_LOCALE).format(date)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .offset { IntOffset(shiftX, shiftY) }
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (prefs.showStoreName && storeName.isNotBlank()) {
                Text(
                    text = storeName.uppercase(INDONESIAN_LOCALE),
                    color = Color.White.copy(alpha = 0.52f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.4.sp,
                    textAlign = TextAlign.Center
                )
            }

            // Crisp ultra-large digital clock
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = hourMin,
                    color = Color.White,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 76.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-2).sp
                )
                if (prefs.showSeconds || amPmStr.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(
                        modifier = Modifier.padding(bottom = 12.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        if (amPmStr.isNotEmpty()) {
                            Text(
                                text = amPmStr,
                                color = Color(0xFF38BDF8),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (prefs.showSeconds) {
                            Text(
                                text = ":$secondsStr",
                                color = Color.White.copy(alpha = 0.65f),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Thin luminous accent hairline
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF38BDF8).copy(alpha = 0.55f))
            )

            if (prefs.showDateInfo) {
                Text(
                    text = dateLabel,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }

            if (prefs.showBatteryInfo) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = if (battery.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryFull,
                        contentDescription = null,
                        tint = if (battery.isCharging) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = buildString {
                            append("${battery.percent}%")
                            if (battery.isCharging) append(" • Mengisi")
                        },
                        color = Color.White.copy(alpha = 0.72f),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

// =================================================================================================
// CLOCK HUD FOR THE 5 ANIMATED THEMES
// =================================================================================================
@Composable
private fun AnimatedThemeClockHud(
    nowMillis: Long,
    prefs: ScreenCoverPreferences,
    storeName: String,
    battery: LiveBatteryReading
) {
    val date = remember(nowMillis / 1000L) { Date(nowMillis) }
    val timePattern = remember(prefs.use24HourFormat, prefs.showSeconds) {
        when {
            prefs.use24HourFormat && prefs.showSeconds -> "HH:mm:ss"
            prefs.use24HourFormat -> "HH:mm"
            prefs.showSeconds -> "hh:mm:ss a"
            else -> "hh:mm a"
        }
    }
    val timeText = remember(nowMillis / 1000L, timePattern) {
        SimpleDateFormat(timePattern, INDONESIAN_LOCALE).format(date)
    }
    val dateText = remember(nowMillis / 60_000L) {
        SimpleDateFormat("EEEE, dd MMMM yyyy", INDONESIAN_LOCALE).format(date)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            if (prefs.showStoreName && storeName.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = storeName,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }
            }

            Text(
                text = timeText,
                color = Color.White,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = if (prefs.showSeconds) 50.sp else 64.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp,
                textAlign = TextAlign.Center
            )

            if (prefs.showDateInfo) {
                Text(
                    text = dateText,
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }

            if (prefs.showBatteryInfo) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.26f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = if (battery.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryFull,
                        contentDescription = null,
                        tint = if (battery.isCharging) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.82f),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${battery.percent}%",
                        color = Color.White.copy(alpha = 0.85f),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Compact static miniature preview thumbnail rendered inside the Settings theme selector
 * so each of the 6 screen cover themes is immediately visually distinguishable.
 */
@Composable
fun ScreenCoverThemeMiniPreview(
    theme: ScreenCoverTheme,
    modifier: Modifier = Modifier
) {
    val accent = Color(theme.accentHex)
    val secondary = Color(theme.secondaryHex)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (theme) {
                ScreenCoverTheme.AURORA_SILK -> {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF040A1A), Color(0xFF08223A))))
                    val p = Path().apply {
                        moveTo(0f, h * 0.55f)
                        quadraticTo(w * 0.35f, h * 0.15f, w * 0.65f, h * 0.50f)
                        quadraticTo(w * 0.85f, h * 0.72f, w, h * 0.35f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(p, Brush.horizontalGradient(listOf(accent.copy(alpha = 0.72f), secondary.copy(alpha = 0.58f))))
                }
                ScreenCoverTheme.CYBER_MATRIX -> {
                    drawRect(Color(0xFF020C06))
                    for (col in 0..5) {
                        val x = (col + 0.5f) * (w / 6f)
                        val dropH = h * (0.35f + (col % 3) * 0.25f)
                        drawLine(
                            brush = Brush.verticalGradient(listOf(Color.Transparent, accent)),
                            start = Offset(x, 0f),
                            end = Offset(x, dropH),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawCircle(Color(0xFFD9FFE8), radius = 1.6.dp.toPx(), center = Offset(x, dropH))
                    }
                }
                ScreenCoverTheme.COSMIC_ORBIT -> {
                    drawRect(Brush.radialGradient(listOf(Color(0xFF1D0D42), Color(0xFF04020B))))
                    drawOval(
                        color = accent.copy(alpha = 0.65f),
                        topLeft = Offset(w * 0.14f, h * 0.30f),
                        size = Size(w * 0.72f, h * 0.40f),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                    drawCircle(secondary, radius = 3.dp.toPx(), center = Offset(w * 0.78f, h * 0.44f))
                    drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(w * 0.5f, h * 0.5f))
                }
                ScreenCoverTheme.LIQUID_RIPPLE -> {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF031420), Color(0xFF072B3D))))
                    drawCircle(accent.copy(alpha = 0.55f), radius = min(w, h) * 0.36f, style = Stroke(1.3.dp.toPx()))
                    drawCircle(accent.copy(alpha = 0.32f), radius = min(w, h) * 0.20f, style = Stroke(1.1.dp.toPx()))
                    drawCircle(secondary, radius = 2.2.dp.toPx(), center = Offset(w * 0.72f, h * 0.28f))
                    drawCircle(secondary.copy(alpha = 0.8f), radius = 1.8.dp.toPx(), center = Offset(w * 0.28f, h * 0.70f))
                }
                ScreenCoverTheme.PRISM_GEOMETRY -> {
                    drawRect(Brush.linearGradient(listOf(Color(0xFF0D0620), Color(0xFF1B0E3B))))
                    val r = min(w, h) * 0.34f
                    val hex = Path().apply {
                        for (i in 0 until 6) {
                            val a = (i * 60.0) * PI / 180.0
                            val px = w * 0.5f + cos(a).toFloat() * r
                            val py = h * 0.5f + sin(a).toFloat() * r
                            if (i == 0) moveTo(px, py) else lineTo(px, py)
                        }
                        close()
                    }
                    drawPath(hex, accent.copy(alpha = 0.82f), style = Stroke(1.5.dp.toPx()))
                    drawRoundRect(
                        color = secondary.copy(alpha = 0.65f),
                        topLeft = Offset(w * 0.36f, h * 0.36f),
                        size = Size(w * 0.28f, h * 0.28f),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                        style = Stroke(1.2.dp.toPx())
                    )
                }
                ScreenCoverTheme.WINDOWS_BUBBLES -> {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF050E1F), Color(0xFF0B2344))))
                    val bubbles = arrayOf(
                        floatArrayOf(0.28f, 0.42f, 0.24f),
                        floatArrayOf(0.68f, 0.56f, 0.27f),
                        floatArrayOf(0.52f, 0.28f, 0.16f)
                    )
                    for (b in bubbles) {
                        val bx = w * b[0]
                        val by = h * b[1]
                        val br = min(w, h) * b[2]
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(accent, secondary, Color(0xFF34D399), accent),
                                center = Offset(bx, by)
                            ),
                            radius = br,
                            center = Offset(bx, by),
                            style = Stroke(width = 1.4.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.82f),
                            radius = br * 0.22f,
                            center = Offset(bx - br * 0.36f, by - br * 0.36f)
                        )
                    }
                }
                ScreenCoverTheme.SKATEBOARD_RIDER -> {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF140D2B), Color(0xFF5D214A), Color(0xFF0B0718))))
                    // Glowing dusk sun
                    drawCircle(Color(0xFFF97316).copy(alpha = 0.85f), radius = min(w, h) * 0.18f, center = Offset(w * 0.78f, h * 0.28f))
                    // Neon ground line
                    drawLine(secondary, Offset(0f, h * 0.80f), Offset(w, h * 0.80f), strokeWidth = 1.4.dp.toPx())
                    // Tilted skateboard + skater silhouette
                    drawLine(accent, Offset(w * 0.26f, h * 0.66f), Offset(w * 0.64f, h * 0.58f), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(secondary, radius = 2.dp.toPx(), center = Offset(w * 0.34f, h * 0.70f))
                    drawCircle(secondary, radius = 2.dp.toPx(), center = Offset(w * 0.56f, h * 0.65f))
                    drawLine(Color.White, Offset(w * 0.45f, h * 0.56f), Offset(w * 0.48f, h * 0.34f), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(Color(0xFFFDE68A), radius = 2.8.dp.toPx(), center = Offset(w * 0.50f, h * 0.26f))
                }
                ScreenCoverTheme.DIGITAL_CLOCK_BLACK -> {
                    drawRect(Color.Black)
                }
            }
        }
        if (theme.isPureBlackClock) {
            Text(
                text = "12:00",
                color = Color.White,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
