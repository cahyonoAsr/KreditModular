package com.bukukredit.bukukredit.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.geometry.Offset
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Ultra-compact vector signature codec (`vec_sig://v1;...`).
 *
 * Replaces 30–80 KB PNG Base64 signatures in Firestore with a ~0.6–2.5 KB normalized vector path
 * string (~96% storage reduction). Renders razor-sharp anti-aliased strokes at any resolution
 * on screen, in PDF agreements, and in Excel/ZIP exports.
 */
object VectorSignatureCodec {
    const val PREFIX = "vec_sig://v1;"
    private const val NORM_SCALE = 1000f
    private const val MIN_POINT_DELTA = 6
    private const val MAX_STROKES = 256
    private const val MAX_POINTS_PER_STROKE = 1500
    private const val MAX_PAYLOAD_CHARS = 24_000

    fun isVectorSignature(raw: String?): Boolean {
        return !raw.isNullOrBlank() && raw.startsWith(PREFIX)
    }

    /**
     * Encodes touch strokes into a normalized 0..1000 coordinate vector string.
     * Points closer than [MIN_POINT_DELTA] in normalized units are thinned automatically
     * while preserving stroke start and end points.
     */
    fun encodeStrokes(
        strokes: List<List<Offset>>,
        sourceWidthPx: Float,
        sourceHeightPx: Float
    ): String {
        val safeW = if (sourceWidthPx > 1f) sourceWidthPx else 600f
        val safeH = if (sourceHeightPx > 1f) sourceHeightPx else 260f
        val aspectW = 600
        val aspectH = ((safeH / safeW) * 600f).roundToInt().coerceIn(180, 420)

        val sb = StringBuilder(512)
        sb.append(PREFIX).append(aspectW).append('x').append(aspectH).append(';')

        var strokeWritten = 0
        for (stroke in strokes) {
            if (stroke.isEmpty()) continue
            if (strokeWritten >= MAX_STROKES) break
            if (sb.length >= MAX_PAYLOAD_CHARS - 64) break

            val normalizedPoints = ArrayList<Pair<Int, Int>>(stroke.size)
            var lastX = Int.MIN_VALUE
            var lastY = Int.MIN_VALUE
            val lastIdx = stroke.lastIndex

            for (idx in stroke.indices) {
                if (normalizedPoints.size >= MAX_POINTS_PER_STROKE) break
                val pt = stroke[idx]
                val nx = ((pt.x / safeW) * NORM_SCALE).roundToInt().coerceIn(0, 1000)
                val ny = ((pt.y / safeH) * NORM_SCALE).roundToInt().coerceIn(0, 1000)
                val isEndpoint = idx == 0 || idx == lastIdx
                val dx = nx - lastX
                val dy = ny - lastY
                if (isEndpoint || dx * dx + dy * dy >= MIN_POINT_DELTA * MIN_POINT_DELTA) {
                    normalizedPoints.add(nx to ny)
                    lastX = nx
                    lastY = ny
                }
            }

            if (normalizedPoints.isEmpty()) continue
            if (strokeWritten > 0) sb.append('|')
            for (i in normalizedPoints.indices) {
                if (i > 0) sb.append(' ')
                val (nx, ny) = normalizedPoints[i]
                sb.append(nx).append(',').append(ny)
            }
            strokeWritten++
        }

        return if (strokeWritten > 0) sb.toString() else ""
    }

    /**
     * Parses a [PREFIX] payload into normalized strokes in `0f..1f` space plus target aspect ratio.
     */
    data class ParsedVectorSignature(
        val widthHint: Int,
        val heightHint: Int,
        val normalizedStrokes: List<List<Pair<Float, Float>>>
    )

    fun parse(vectorPayload: String?): ParsedVectorSignature? {
        if (!isVectorSignature(vectorPayload)) return null
        val body = vectorPayload!!.removePrefix(PREFIX)
        val headerEnd = body.indexOf(';')
        if (headerEnd <= 0 || headerEnd >= body.lastIndex) return null

        val dims = body.substring(0, headerEnd).split('x')
        val widthHint = dims.getOrNull(0)?.toIntOrNull()?.coerceIn(200, 1200) ?: 600
        val heightHint = dims.getOrNull(1)?.toIntOrNull()?.coerceIn(120, 600) ?: 260

        val strokesPart = body.substring(headerEnd + 1)
        if (strokesPart.isBlank()) return null

        val parsedStrokes = ArrayList<List<Pair<Float, Float>>>()
        val rawStrokes = strokesPart.split('|')
        for (rawStroke in rawStrokes) {
            if (parsedStrokes.size >= MAX_STROKES) break
            if (rawStroke.isBlank()) continue
            val pts = ArrayList<Pair<Float, Float>>()
            val tokens = rawStroke.split(' ')
            for (token in tokens) {
                if (pts.size >= MAX_POINTS_PER_STROKE) break
                val comma = token.indexOf(',')
                if (comma <= 0 || comma >= token.lastIndex) continue
                val nx = token.substring(0, comma).toIntOrNull() ?: continue
                val ny = token.substring(comma + 1).toIntOrNull() ?: continue
                pts.add(
                    (nx.coerceIn(0, 1000) / NORM_SCALE) to (ny.coerceIn(0, 1000) / NORM_SCALE)
                )
            }
            if (pts.isNotEmpty()) {
                parsedStrokes.add(pts)
            }
        }
        if (parsedStrokes.isEmpty()) return null
        return ParsedVectorSignature(widthHint, heightHint, parsedStrokes)
    }

    /**
     * Renders a vector signature string onto an anti-aliased white-background Android [Bitmap].
     */
    fun renderToBitmap(
        vectorPayload: String,
        targetWidth: Int = 600,
        targetHeight: Int = 260
    ): Bitmap? {
        val parsed = parse(vectorPayload) ?: return null
        val w = targetWidth.coerceIn(180, 1200)
        val h = targetHeight.coerceIn(90, 600)
        return runCatching {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)

            val paint = Paint().apply {
                color = Color.parseColor("#111827")
                isAntiAlias = true
                style = Paint.Style.STROKE
                strokeWidth = (w / 108f).coerceIn(3.2f, 7.5f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            val dotPaint = Paint(paint).apply {
                style = Paint.Style.FILL
            }

            for (stroke in parsed.normalizedStrokes) {
                if (stroke.isEmpty()) continue
                if (stroke.size == 1) {
                    val (nx, ny) = stroke[0]
                    canvas.drawCircle(nx * w, ny * h, paint.strokeWidth * 0.55f, dotPaint)
                } else {
                    val path = Path()
                    val first = stroke[0]
                    path.moveTo(first.first * w, first.second * h)
                    for (i in 1 until stroke.size) {
                        val prev = stroke[i - 1]
                        val curr = stroke[i]
                        val px = prev.first * w
                        val py = prev.second * h
                        val midX = ((prev.first + curr.first) * 0.5f) * w
                        val midY = ((prev.second + curr.second) * 0.5f) * h
                        path.quadTo(px, py, midX, midY)
                    }
                    val last = stroke.last()
                    path.lineTo(last.first * w, last.second * h)
                    canvas.drawPath(path, paint)
                }
            }
            bmp
        }.getOrNull()
    }

    /**
     * Renders a vector signature string into PNG bytes for Excel / ZIP export bundles.
     */
    fun renderToPngBytes(vectorPayload: String): ByteArray? {
        val bmp = renderToBitmap(vectorPayload) ?: return null
        return try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            out.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            bmp.recycle()
        }
    }
}
