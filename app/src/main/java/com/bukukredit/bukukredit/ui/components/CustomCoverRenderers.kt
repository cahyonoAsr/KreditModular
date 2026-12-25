package com.bukukredit.bukukredit.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.preferences.CoverAnimationRenderer
import com.bukukredit.bukukredit.data.preferences.CustomCoverThemeSpec
import com.bukukredit.bukukredit.data.preferences.ResolvedCoverThemeOption
import com.bukukredit.bukukredit.data.preferences.ScreenCoverTheme
import com.bukukredit.bukukredit.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal data class CoverTapImpulse(
    val xFraction: Float,
    val yFraction: Float,
    val bornTimeSec: Float
)

/**
 * Renders any JSON-defined [CustomCoverThemeSpec] using Play-compliant procedural Compose Canvas engines.
 */
@Composable
internal fun CustomJsonCoverCanvas(
    spec: CustomCoverThemeSpec,
    timeSec: Float,
    touchImpulses: List<CoverTapImpulse>,
    lastBoostSec: Float,
    fallbackBuiltIn: @Composable (ScreenCoverTheme, Float) -> Unit
) {
    val clean = remember(spec) { spec.sanitized() }
    val t = timeSec * clean.speedMultiplier
    val bgStart = Color(clean.backgroundStartHex)
    val bgEnd = Color(clean.backgroundEndHex)
    val primary = Color(clean.primaryHex)
    val secondary = Color(clean.secondaryHex)
    val accent = Color(clean.accentHex)

    Box(modifier = Modifier.fillMaxSize()) {
        when (clean.renderer) {
            CoverAnimationRenderer.WINDOWS_BUBBLES -> fallbackBuiltIn(ScreenCoverTheme.WINDOWS_BUBBLES, t)
            CoverAnimationRenderer.SKATEBOARD_RIDER -> fallbackBuiltIn(ScreenCoverTheme.SKATEBOARD_RIDER, t)
            CoverAnimationRenderer.AURORA_SILK -> fallbackBuiltIn(ScreenCoverTheme.AURORA_SILK, t)
            CoverAnimationRenderer.CYBER_MATRIX -> fallbackBuiltIn(ScreenCoverTheme.CYBER_MATRIX, t)
            CoverAnimationRenderer.COSMIC_ORBIT -> fallbackBuiltIn(ScreenCoverTheme.COSMIC_ORBIT, t)
            CoverAnimationRenderer.LIQUID_RIPPLE -> fallbackBuiltIn(ScreenCoverTheme.LIQUID_RIPPLE, t)
            CoverAnimationRenderer.PRISM_GEOMETRY -> fallbackBuiltIn(ScreenCoverTheme.PRISM_GEOMETRY, t)
            CoverAnimationRenderer.SOLID_CLOCK -> {
                val solidBrush = if (clean.isPureBlackClock) {
                    Brush.verticalGradient(listOf(Color.Black, Color.Black))
                } else {
                    Brush.verticalGradient(listOf(bgStart, bgEnd))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(solidBrush)
                )
            }
            CoverAnimationRenderer.FIREWORKS -> FireworksCoverCanvas(
                timeSec = t,
                bgStart = bgStart,
                bgEnd = bgEnd,
                primary = primary,
                secondary = secondary,
                accent = accent,
                densityFactor = clean.density,
                touchImpulses = touchImpulses
            )
            CoverAnimationRenderer.SNOWFALL -> SnowfallCoverCanvas(
                timeSec = t,
                bgStart = bgStart,
                bgEnd = bgEnd,
                primary = primary,
                secondary = secondary,
                accent = accent,
                densityFactor = clean.density,
                lastBoostSec = lastBoostSec
            )
            CoverAnimationRenderer.STARFIELD_WARP -> StarfieldWarpCoverCanvas(
                timeSec = t,
                bgStart = bgStart,
                bgEnd = bgEnd,
                primary = primary,
                secondary = secondary,
                accent = accent,
                densityFactor = clean.density,
                lastBoostSec = lastBoostSec
            )
            CoverAnimationRenderer.BOUNCING_ORBS -> BouncingOrbsCoverCanvas(
                timeSec = t,
                bgStart = bgStart,
                bgEnd = bgEnd,
                primary = primary,
                secondary = secondary,
                accent = accent,
                densityFactor = clean.density,
                touchImpulses = touchImpulses
            )
            CoverAnimationRenderer.FLOATING_SYMBOLS -> FloatingSymbolsCoverCanvas(
                timeSec = t,
                bgStart = bgStart,
                bgEnd = bgEnd,
                primary = primary,
                secondary = secondary,
                accent = accent,
                densityFactor = clean.density,
                symbols = clean.symbols.ifEmpty { listOf("✨", "⭐", "🎈", "🛹", "💎") },
                touchImpulses = touchImpulses
            )
        }

        if (clean.marqueeText.isNotBlank()) {
            Surface(
                color = bgStart.copy(alpha = 0.62f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp, start = 20.dp, end = 20.dp)
            ) {
                Text(
                    text = clean.marqueeText,
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun FireworksCoverCanvas(
    timeSec: Float,
    bgStart: Color,
    bgEnd: Color,
    primary: Color,
    secondary: Color,
    accent: Color,
    densityFactor: Float,
    touchImpulses: List<CoverTapImpulse>
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        drawRect(Brush.verticalGradient(listOf(bgStart, bgEnd, Color(0xFF02040A))))

        val burstCount = (5 * densityFactor).toInt().coerceIn(3, 9)
        val palette = listOf(primary, secondary, accent, Color(0xFF34D399), Color(0xFFA78BFA))

        fun drawBurst(cx: Float, cy: Float, progress: Float, color: Color, ringColor: Color) {
            if (progress <= 0f || progress >= 1f) return
            val fade = (1f - progress).coerceIn(0f, 1f)
            val maxR = minDim * (0.18f + 0.14f * (1f - fade * 0.4f))
            val radius = maxR * (1f - (1f - progress) * (1f - progress))
            val gravityY = progress * progress * minDim * 0.14f

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(color.copy(alpha = 0.42f * fade), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = maxR * 0.65f
                ),
                radius = maxR * 0.65f,
                center = Offset(cx, cy)
            )

            val rays = 20
            for (r in 0 until rays) {
                val angle = (r.toFloat() / rays) * (2f * PI.toFloat()) + progress * 0.25f
                val headX = cx + cos(angle) * radius
                val headY = cy + sin(angle) * radius + gravityY
                val tailR = radius * 0.62f
                val tailX = cx + cos(angle) * tailR
                val tailY = cy + sin(angle) * tailR + gravityY * 0.55f
                val sparkColor = if (r % 2 == 0) color else ringColor
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(Color.Transparent, sparkColor.copy(alpha = 0.92f * fade)),
                        start = Offset(tailX, tailY),
                        end = Offset(headX, headY)
                    ),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY),
                    strokeWidth = (2.6f * fade + 0.8f).dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f * fade),
                    radius = (2.2f * fade + 0.5f).dp.toPx(),
                    center = Offset(headX, headY)
                )
            }
        }

        for (i in 0 until burstCount) {
            val period = 2.4f + (i % 3) * 0.65f
            val localT = (timeSec + i * 0.77f) % period
            val cycleIdx = ((timeSec + i * 0.77f) / period).toInt()
            val seed = (cycleIdx * 37 + i * 19) % 100
            val cx = w * (0.14f + (seed % 72) / 100f)
            val cy = h * (0.16f + ((seed * 7) % 44) / 100f)
            val mainCol = palette[(i + cycleIdx) % palette.size]
            val subCol = palette[(i + cycleIdx + 2) % palette.size]

            val launchDur = 0.48f
            if (localT < launchDur) {
                val lp = localT / launchDur
                val rocketY = h * (1.02f - (1.02f - cy / h) * lp)
                drawLine(
                    brush = Brush.verticalGradient(listOf(mainCol, Color.Transparent)),
                    start = Offset(cx, rocketY),
                    end = Offset(cx, rocketY + minDim * 0.08f),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(Color.White, radius = 2.5.dp.toPx(), center = Offset(cx, rocketY))
            } else {
                val burstP = ((localT - launchDur) / (period - launchDur)).coerceIn(0f, 1f)
                drawBurst(cx, cy, burstP, mainCol, subCol)
            }
        }

        touchImpulses.forEachIndexed { idx, imp ->
            val age = timeSec - imp.bornTimeSec
            if (age in 0f..1.8f) {
                drawBurst(
                    cx = w * imp.xFraction,
                    cy = h * imp.yFraction,
                    progress = age / 1.8f,
                    color = palette[idx % palette.size],
                    ringColor = accent
                )
            }
        }
    }
}

@Composable
private fun SnowfallCoverCanvas(
    timeSec: Float,
    bgStart: Color,
    bgEnd: Color,
    primary: Color,
    secondary: Color,
    accent: Color,
    densityFactor: Float,
    lastBoostSec: Float
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val boost = ((1.4f - (timeSec - lastBoostSec)).coerceIn(0f, 1.4f)) / 1.4f

        drawRect(Brush.verticalGradient(listOf(bgStart, bgEnd, bgStart.copy(alpha = 0.96f))))

        // Soft winter glow horizon
        drawCircle(
            brush = Brush.radialGradient(
                listOf(primary.copy(alpha = 0.22f), secondary.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.88f),
                radius = w * 0.95f
            ),
            radius = w * 0.95f,
            center = Offset(w * 0.5f, h * 0.88f)
        )

        val flakeCount = (64 * densityFactor).toInt().coerceIn(28, 120)
        for (i in 0 until flakeCount) {
            val depth = 0.35f + ((i * 29) % 100) / 150f
            val baseX = ((i * 73 + 17) % 1000) / 1000f
            val fallSpeed = (0.045f + depth * 0.085f) * (1f + boost * 1.1f)
            val yFrac = (((i * 41) % 1000) / 1000f + timeSec * fallSpeed) % 1.12f - 0.06f
            val sway = sin(timeSec * (0.9f + depth) + i * 0.6f) * (0.025f + boost * 0.03f)
            val x = ((baseX + sway + 1f) % 1f) * w
            val y = yFrac * h
            val r = (1.6f + depth * 4.4f).dp.toPx()
            val tint = when (i % 5) {
                0 -> primary.copy(alpha = 0.72f * depth)
                1 -> accent.copy(alpha = 0.55f * depth)
                else -> Color.White.copy(alpha = (0.45f + 0.5f * depth).coerceAtMost(0.95f))
            }
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(tint, tint.copy(alpha = 0.15f), Color.Transparent),
                    center = Offset(x, y),
                    radius = r * 2.1f
                ),
                radius = r * 2.1f,
                center = Offset(x, y)
            )
            drawCircle(color = Color.White.copy(alpha = 0.9f * depth), radius = r * 0.58f, center = Offset(x, y))
        }
    }
}

@Composable
private fun StarfieldWarpCoverCanvas(
    timeSec: Float,
    bgStart: Color,
    bgEnd: Color,
    primary: Color,
    secondary: Color,
    accent: Color,
    densityFactor: Float,
    lastBoostSec: Float
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val boost = ((1.2f - (timeSec - lastBoostSec)).coerceIn(0f, 1.2f)) / 1.2f

        drawRect(Brush.radialGradient(listOf(bgEnd, bgStart, Color.Black), center = Offset(cx, cy), radius = maxOf(w, h) * 0.75f))

        val starCount = (72 * densityFactor).toInt().coerceIn(32, 130)
        val warpSpeed = 0.36f + boost * 0.85f
        for (i in 0 until starCount) {
            val angle = ((i * 137.508f) % 360f) * (PI.toFloat() / 180f)
            val phase = ((i * 53) % 1000) / 1000f
            val z = 1f - ((phase + timeSec * warpSpeed) % 1f)
            val prevZ = (z + 0.045f + boost * 0.06f).coerceAtMost(1f)
            val scale = 1f / z.coerceAtLeast(0.05f)
            val prevScale = 1f / prevZ.coerceAtLeast(0.05f)
            val spread = min(w, h) * 0.11f

            val x = cx + cos(angle) * spread * scale
            val y = cy + sin(angle) * spread * scale
            val px = cx + cos(angle) * spread * prevScale
            val py = cy + sin(angle) * spread * prevScale

            if (x < -80f || x > w + 80f || y < -80f || y > h + 80f) continue
            val alpha = (1f - z).coerceIn(0.08f, 1f)
            val col = when (i % 4) {
                0 -> primary
                1 -> secondary
                2 -> accent
                else -> Color.White
            }
            drawLine(
                brush = Brush.linearGradient(
                    listOf(Color.Transparent, col.copy(alpha = alpha * 0.92f)),
                    start = Offset(px, py),
                    end = Offset(x, y)
                ),
                start = Offset(px, py),
                end = Offset(x, y),
                strokeWidth = (1.1f + (1f - z) * 2.6f).dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(Color.White.copy(alpha = alpha), radius = (1.0f + (1f - z) * 1.8f).dp.toPx(), center = Offset(x, y))
        }
    }
}

@Composable
private fun BouncingOrbsCoverCanvas(
    timeSec: Float,
    bgStart: Color,
    bgEnd: Color,
    primary: Color,
    secondary: Color,
    accent: Color,
    densityFactor: Float,
    touchImpulses: List<CoverTapImpulse>
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        drawRect(Brush.verticalGradient(listOf(bgStart, bgEnd)))

        val count = (12 * densityFactor).toInt().coerceIn(6, 22)
        val colors = listOf(primary, secondary, accent)

        fun triangleBounce(v: Float): Float {
            val m = ((v % 2f) + 2f) % 2f
            return if (m <= 1f) m else 2f - m
        }

        for (i in 0 until count) {
            val r = minDim * (0.045f + (i % 4) * 0.018f)
            val vx = 0.14f + (i % 5) * 0.032f
            val vy = 0.11f + ((i * 3) % 5) * 0.029f
            val x = r + triangleBounce((i * 0.27f) + timeSec * vx) * (w - 2f * r).coerceAtLeast(1f)
            val y = r + triangleBounce((i * 0.41f) + timeSec * vy) * (h - 2f * r).coerceAtLeast(1f)
            val col = colors[i % colors.size]

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(col.copy(alpha = 0.55f), col.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(x, y),
                    radius = r * 1.85f
                ),
                radius = r * 1.85f,
                center = Offset(x, y)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.9f), col, col.copy(alpha = 0.45f)),
                    center = Offset(x - r * 0.28f, y - r * 0.28f),
                    radius = r * 1.15f
                ),
                radius = r,
                center = Offset(x, y)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.55f),
                radius = r,
                center = Offset(x, y),
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        touchImpulses.forEach { imp ->
            val age = timeSec - imp.bornTimeSec
            if (age in 0f..2.2f) {
                val p = age / 2.2f
                val r = minDim * (0.04f + p * 0.22f)
                drawCircle(
                    color = accent.copy(alpha = (1f - p) * 0.72f),
                    radius = r,
                    center = Offset(w * imp.xFraction, h * imp.yFraction),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun FloatingSymbolsCoverCanvas(
    timeSec: Float,
    bgStart: Color,
    bgEnd: Color,
    primary: Color,
    secondary: Color,
    accent: Color,
    densityFactor: Float,
    symbols: List<String>,
    touchImpulses: List<CoverTapImpulse>
) {
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        drawRect(Brush.verticalGradient(listOf(bgStart, bgEnd)))

        val count = (16 * densityFactor).toInt().coerceIn(8, 30)
        val palette = listOf(primary, secondary, accent)

        fun triangleBounce(v: Float): Float {
            val m = ((v % 2f) + 2f) % 2f
            return if (m <= 1f) m else 2f - m
        }

        for (i in 0 until count) {
            val sym = symbols[i % symbols.size]
            val sizePx = minDim * (0.065f + (i % 4) * 0.022f)
            val vx = 0.08f + (i % 5) * 0.024f
            val vy = 0.07f + ((i * 2) % 5) * 0.022f
            val x = sizePx + triangleBounce(i * 0.31f + timeSec * vx) * (w - 2f * sizePx).coerceAtLeast(1f)
            val y = sizePx + triangleBounce(i * 0.19f + timeSec * vy) * (h - 2f * sizePx).coerceAtLeast(1f)
            val col = palette[i % palette.size]

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(col.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(x, y),
                    radius = sizePx * 1.15f
                ),
                radius = sizePx * 1.15f,
                center = Offset(x, y)
            )
            drawIntoCanvas { canvas ->
                textPaint.textSize = sizePx * 0.92f
                textPaint.color = col.copy(alpha = 0.95f).toArgb()
                val yOffset = -(textPaint.descent() + textPaint.ascent()) / 2f
                canvas.nativeCanvas.drawText(sym, x, y + yOffset, textPaint)
            }
        }

        touchImpulses.forEachIndexed { idx, imp ->
            val age = timeSec - imp.bornTimeSec
            if (age in 0f..2.5f) {
                val p = age / 2.5f
                val sym = symbols[idx % symbols.size]
                val cx = w * imp.xFraction
                val cy = h * imp.yFraction - p * minDim * 0.24f
                val alpha = (1f - p).coerceIn(0f, 1f)
                drawIntoCanvas { canvas ->
                    textPaint.textSize = minDim * (0.09f + p * 0.04f)
                    textPaint.color = accent.copy(alpha = alpha).toArgb()
                    canvas.nativeCanvas.drawText(sym, cx, cy, textPaint)
                }
            }
        }
    }
}

/**
 * Unified miniature preview card supporting BOTH built-in [ScreenCoverTheme] and JSON-defined [CustomCoverThemeSpec].
 */
@Composable
fun ScreenCoverResolvedThemeMiniPreview(
    option: ResolvedCoverThemeOption,
    modifier: Modifier = Modifier
) {
    val builtIn = option.builtInTheme
    val custom = option.customSpec
    if (builtIn != null && custom == null) {
        ScreenCoverThemeMiniPreview(theme = builtIn, modifier = modifier)
        return
    }
    val spec = custom ?: return
    val bgStart = Color(spec.backgroundStartHex)
    val bgEnd = Color(spec.backgroundEndHex)
    val primary = Color(spec.primaryHex)
    val secondary = Color(spec.secondaryHex)
    val accent = Color(spec.accentHex)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (spec.isPureBlackClock) Color.Black else bgStart),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (spec.isPureBlackClock || spec.renderer == CoverAnimationRenderer.SOLID_CLOCK) {
                if (spec.isPureBlackClock) {
                    drawRect(color = Color.Black)
                } else {
                    drawRect(brush = Brush.verticalGradient(listOf(bgStart, bgEnd)))
                }
            } else {
                drawRect(Brush.verticalGradient(listOf(bgStart, bgEnd)))
                when (spec.renderer) {
                    CoverAnimationRenderer.FIREWORKS -> {
                        val cx = w * 0.52f
                        val cy = h * 0.45f
                        val r = min(w, h) * 0.34f
                        for (i in 0 until 10) {
                            val a = (i * 36.0) * PI / 180.0
                            drawLine(
                                color = if (i % 2 == 0) primary else secondary,
                                start = Offset(cx, cy),
                                end = Offset(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                        drawCircle(accent, radius = 2.2.dp.toPx(), center = Offset(cx, cy))
                    }
                    CoverAnimationRenderer.SNOWFALL -> {
                        val pts = listOf(0.2f to 0.25f, 0.5f to 0.35f, 0.78f to 0.22f, 0.34f to 0.68f, 0.66f to 0.72f)
                        pts.forEachIndexed { idx, (fx, fy) ->
                            drawCircle(
                                color = if (idx % 2 == 0) Color.White else primary,
                                radius = (1.6f + (idx % 3) * 0.6f).dp.toPx(),
                                center = Offset(w * fx, h * fy)
                            )
                        }
                    }
                    CoverAnimationRenderer.STARFIELD_WARP -> {
                        val cx = w * 0.5f
                        val cy = h * 0.5f
                        for (i in 0 until 8) {
                            val a = (i * 45.0) * PI / 180.0
                            drawLine(
                                color = if (i % 2 == 0) primary else accent,
                                start = Offset(cx + cos(a).toFloat() * w * 0.12f, cy + sin(a).toFloat() * h * 0.12f),
                                end = Offset(cx + cos(a).toFloat() * w * 0.42f, cy + sin(a).toFloat() * h * 0.42f),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    CoverAnimationRenderer.BOUNCING_ORBS,
                    CoverAnimationRenderer.WINDOWS_BUBBLES -> {
                        drawCircle(primary, radius = min(w, h) * 0.24f, center = Offset(w * 0.32f, h * 0.46f), style = Stroke(1.5.dp.toPx()))
                        drawCircle(secondary, radius = min(w, h) * 0.22f, center = Offset(w * 0.68f, h * 0.55f), style = Stroke(1.5.dp.toPx()))
                        drawCircle(accent, radius = min(w, h) * 0.13f, center = Offset(w * 0.55f, h * 0.26f))
                    }
                    CoverAnimationRenderer.SKATEBOARD_RIDER -> {
                        drawLine(secondary, Offset(0f, h * 0.80f), Offset(w, h * 0.80f), strokeWidth = 1.4.dp.toPx())
                        drawLine(primary, Offset(w * 0.26f, h * 0.66f), Offset(w * 0.64f, h * 0.56f), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(accent, radius = 2.6.dp.toPx(), center = Offset(w * 0.48f, h * 0.28f))
                    }
                    else -> {
                        drawCircle(primary.copy(alpha = 0.72f), radius = min(w, h) * 0.32f, center = Offset(w * 0.35f, h * 0.5f))
                        drawCircle(secondary.copy(alpha = 0.68f), radius = min(w, h) * 0.26f, center = Offset(w * 0.68f, h * 0.46f))
                    }
                }
            }
        }
        if (spec.isPureBlackClock || spec.renderer == CoverAnimationRenderer.SOLID_CLOCK) {
            Text(
                text = "12:00",
                color = primary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        } else if (spec.renderer == CoverAnimationRenderer.FLOATING_SYMBOLS) {
            Text(
                text = spec.symbols.firstOrNull() ?: "✨",
                fontSize = 18.sp
            )
        }
    }
}
