package com.bukukredit.bukukredit.ui.theme

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Size as AndroidSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.preferences.AppAppearancePreferences
import com.bukukredit.bukukredit.data.preferences.AppColorPalette
import com.bukukredit.bukukredit.data.preferences.AppNuanceStyle
import com.bukukredit.bukukredit.data.preferences.AppThemeMode
import com.bukukredit.bukukredit.data.preferences.ColorHarmonyMode
import com.bukukredit.bukukredit.data.preferences.FrameColorPreset
import com.bukukredit.bukukredit.data.preferences.GlassMaterialStyle
import com.bukukredit.bukukredit.data.preferences.PopupGlassThemePreset
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class ExtractedThemeColors(
    val primaryHue: Float,
    val saturation: Float,
    val lightness: Float,
    val secondaryHue: Float,
    val isMostlyDark: Boolean
)

@Immutable
data class CrystalBackdropState(
    val sharpWallpaper: ImageBitmap? = null,
    val blurredWallpaper: ImageBitmap? = null,
    val isDark: Boolean = false,
    val isCustomPhoto: Boolean = false,
    val nuanceStyle: AppNuanceStyle = AppNuanceStyle.NOVA_STUDIO,
    val glassTintColor: Color = Color.Unspecified,
    val accentColor: Color = Color.Unspecified,
    val secondaryAccentColor: Color = Color.Unspecified,
    val rootWidthPx: Int = 1080,
    val rootHeightPx: Int = 2400
)

/**
 * Dynamic composition local (NOT staticCompositionLocalOf) so viewport or wallpaper updates
 * only invalidate nodes that actively draw crystal glass blur — zero full-tree recomposition storms.
 */
val LocalCrystalBackdropState = compositionLocalOf { CrystalBackdropState() }

object StudioWallpaperManager {
    private const val BG_DIR_NAME = "custom_bg"
    private const val STAGE_DIR_NAME = "custom_bg_stage"
    private const val MAX_SHARP_SIDE_PX = 1440
    private const val BLUR_TARGET_WIDTH = 180
    private const val BLUR_RADIUS = 16

    private const val MAX_CACHED_BACKDROPS = 3
    private val backdropCacheLock = Any()
    private val backdropCache = object : LinkedHashMap<String, CrystalBackdropState>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CrystalBackdropState>?): Boolean {
            return size > MAX_CACHED_BACKDROPS
        }
    }

    @Volatile
    private var cachedKey: String = ""

    @Volatile
    private var cachedState: CrystalBackdropState? = null

    fun peekCachedBackdropState(
        customImagePath: String,
        isDark: Boolean,
        nuanceStyle: AppNuanceStyle = AppNuanceStyle.NOVA_STUDIO
    ): CrystalBackdropState? {
        val cleanPath = customImagePath.trim()
        val keyWithCtx = "$cleanPath|$isDark|${nuanceStyle.name}|true"
        val keyNoCtx = "$cleanPath|$isDark|${nuanceStyle.name}|false"
        synchronized(backdropCacheLock) {
            return backdropCache[keyWithCtx] ?: backdropCache[keyNoCtx]
        }
    }

    fun trimMemoryCache() {
        synchronized(backdropCacheLock) {
            if (backdropCache.size > 1) {
                val keepKey = cachedKey
                val keepVal = cachedState
                backdropCache.clear()
                if (keepKey.isNotBlank() && keepVal != null) {
                    backdropCache[keepKey] = keepVal
                }
            }
        }
    }

    fun clearMemoryCache() {
        synchronized(backdropCacheLock) {
            backdropCache.clear()
            cachedKey = ""
            cachedState = null
        }
    }

    private fun hsvToComposeColor(hue: Float, sat: Float, value: Float): Color {
        val wrappedHue = ((hue % 360f) + 360f) % 360f
        return Color(
            android.graphics.Color.HSVToColor(
                floatArrayOf(wrappedHue, sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
            )
        )
    }

    /**
     * Pure perceptual palette extraction from ARGB pixel samples (unit-testable on JVM without Android).
     * Automatically derives vibrant primary & harmonious secondary hues from any gallery wallpaper.
     */
    fun extractPaletteFromArgbPixels(argbPixels: IntArray): ExtractedThemeColors {
        if (argbPixels.isEmpty()) {
            return ExtractedThemeColors(
                primaryHue = 135f,
                saturation = 0.48f,
                lightness = 0.42f,
                secondaryHue = 34f,
                isMostlyDark = false
            )
        }
        val hueBins = FloatArray(36)
        val satSum = FloatArray(36)
        val lightSum = FloatArray(36)
        val binCount = IntArray(36)
        var totalLum = 0.0
        var sampleCount = 0

        val step = (argbPixels.size / 1024).coerceAtLeast(1)
        var i = 0
        while (i < argbPixels.size) {
            val px = argbPixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            val lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
            totalLum += lum
            sampleCount++

            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val delta = maxC - minC
            val l = (maxC + minC) * 0.5f
            val s = if (delta < 0.0001f) 0f else delta / (1f - abs(2f * l - 1f))
            val h = when {
                delta < 0.0001f -> 0f
                maxC == r -> 60f * (((g - b) / delta) % 6f)
                maxC == g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }

            // Favor vivid, mid-luminance tones while down-weighting muddy grays and clipped highlights
            if (s >= 0.14f && l in 0.12f..0.88f) {
                val bin = ((h / 10f).toInt()).coerceIn(0, 35)
                val weight = (0.35f + s * 1.45f) * (1f - abs(l - 0.48f) * 0.9f).coerceAtLeast(0.2f)
                hueBins[bin] += weight
                satSum[bin] += s
                lightSum[bin] += l
                binCount[bin]++
            }
            i += step
        }

        val avgLum = if (sampleCount > 0) totalLum / sampleCount else 0.55
        var bestBin = -1
        var bestWeight = 0f
        for (b in 0 until 36) {
            if (hueBins[b] > bestWeight) {
                bestWeight = hueBins[b]
                bestBin = b
            }
        }
        if (bestBin < 0 || binCount[bestBin] == 0) {
            // Neutral monochrome wallpaper (pure white/gray/black): keep cool slate neutral tint
            return ExtractedThemeColors(
                primaryHue = 212f,
                saturation = 0.26f,
                lightness = 0.44f,
                secondaryHue = 192f,
                isMostlyDark = avgLum < 0.44
            )
        }

        val primaryHue = (bestBin * 10f + 5f) % 360f
        val avgSat = (satSum[bestBin] / binCount[bestBin]).coerceIn(0.42f, 0.88f)
        val avgLight = (lightSum[bestBin] / binCount[bestBin]).coerceIn(0.36f, 0.56f)

        // Find a distinct secondary hue at least 40 degrees away
        var secondBin = -1
        var secondWeight = 0f
        for (b in 0 until 36) {
            val diffDeg = min(abs(b - bestBin), 36 - abs(b - bestBin)) * 10
            if (diffDeg >= 40 && hueBins[b] > secondWeight) {
                secondWeight = hueBins[b]
                secondBin = b
            }
        }
        val secondaryHue = if (secondBin >= 0) {
            (secondBin * 10f + 5f) % 360f
        } else {
            (primaryHue + 38f) % 360f
        }

        return ExtractedThemeColors(
            primaryHue = primaryHue,
            saturation = avgSat,
            lightness = avgLight,
            secondaryHue = secondaryHue,
            isMostlyDark = avgLum < 0.44
        )
    }

    private fun extractPaletteFromBitmap(bitmap: Bitmap): ExtractedThemeColors {
        val sampleW = 48.coerceAtMost(bitmap.width).coerceAtLeast(1)
        val sampleH = 48.coerceAtMost(bitmap.height).coerceAtLeast(1)
        val tiny = if (bitmap.width == sampleW && bitmap.height == sampleH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)
        }
        val pixels = IntArray(sampleW * sampleH)
        tiny.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
        if (tiny !== bitmap) tiny.recycle()
        return extractPaletteFromArgbPixels(pixels)
    }

    private fun copyStreamToFile(input: InputStream, dest: File): Long {
        var total = 0L
        val buffer = ByteArray(8 * 1024)
        FileOutputStream(dest).use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.flush()
        }
        return total
    }

    /**
     * Stages any gallery / Photo Picker / SAF / file:// URI into a private local temp file in a
     * single read pass so non-seekable and single-use picker streams never fail on second access.
     */
    private fun stageUriToTempFile(context: Context, uri: Uri): File? {
        val appCtx = context.applicationContext
        val stageDir = File(appCtx.cacheDir, STAGE_DIR_NAME).apply { mkdirs() }
        val tempFile = File(stageDir, "pick_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.tmp")

        // 1) Direct file:// URI fast-path
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            val srcPath = uri.path
            if (!srcPath.isNullOrBlank()) {
                val srcFile = File(srcPath)
                if (srcFile.exists() && srcFile.canRead() && srcFile.length() > 0L) {
                    val copied = runCatching {
                        FileInputStream(srcFile).use { copyStreamToFile(it, tempFile) }
                    }.getOrDefault(0L)
                    if (copied > 0L && tempFile.length() > 0L) return tempFile
                }
            }
        }

        val resolvers = buildList<ContentResolver> {
            add(context.contentResolver)
            if (appCtx.contentResolver !== context.contentResolver) {
                add(appCtx.contentResolver)
            }
        }

        for (resolver in resolvers) {
            // 2) Standard openInputStream
            val copiedInput = runCatching {
                resolver.openInputStream(uri)?.use { copyStreamToFile(it, tempFile) } ?: 0L
            }.getOrDefault(0L)
            if (copiedInput > 0L && tempFile.length() > 0L) return tempFile

            // 3) Typed asset file descriptor (handles virtual / cloud / HEIC transcode providers)
            val copiedTyped = runCatching {
                resolver.openTypedAssetFileDescriptor(uri, "image/*", null)?.use { afd ->
                    afd.createInputStream().use { copyStreamToFile(it, tempFile) }
                } ?: 0L
            }.getOrDefault(0L)
            if (copiedTyped > 0L && tempFile.length() > 0L) return tempFile

            // 4) Generic asset file descriptor
            val copiedAfd = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.createInputStream().use { copyStreamToFile(it, tempFile) }
                } ?: 0L
            }.getOrDefault(0L)
            if (copiedAfd > 0L && tempFile.length() > 0L) return tempFile

            // 5) Raw ParcelFileDescriptor
            val copiedPfd = runCatching {
                resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    FileInputStream(pfd.fileDescriptor).use { copyStreamToFile(it, tempFile) }
                } ?: 0L
            }.getOrDefault(0L)
            if (copiedPfd > 0L && tempFile.length() > 0L) return tempFile
        }

        runCatching { tempFile.delete() }
        return null
    }

    private fun computeSampleSize(srcW: Int, srcH: Int): Int {
        if (srcW <= 0 || srcH <= 0) return 1
        var sample = 1
        while ((srcW / (sample * 2)) >= MAX_SHARP_SIDE_PX || (srcH / (sample * 2)) >= MAX_SHARP_SIDE_PX) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, filePath: String): Bitmap {
        val orientation = runCatching {
            ExifInterface(filePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        }.getOrDefault(bitmap)
    }

    /**
     * Ensures software-backed ARGB_8888 bitmap (converting HARDWARE, 10-bit Ultra HDR RGBA_1010102,
     * RGBA_F16, or RGB_565 bitmaps safely so getPixels() and JPEG compression never fail).
     */
    private fun ensureSoftwareArgb8888(source: Bitmap): Bitmap {
        val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE
        if (!isHardware && source.config == Bitmap.Config.ARGB_8888) {
            return source
        }
        val copied = runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        if (copied != null) {
            if (copied !== source) source.recycle()
            return copied
        }
        val drawn = Bitmap.createBitmap(source.width.coerceAtLeast(1), source.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(drawn)
        canvas.drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        source.recycle()
        return drawn
    }

    private fun decodeBitmapFromLocalFile(file: File): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null

        // Strategy A: Android 9+ ImageDecoder (native HEIC, WebP, EXIF rotation, Samsung Motion Photo)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decodedTarget = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    decoder.setOnPartialImageListener { true }
                    val w = info.size.width
                    val h = info.size.height
                    val maxSide = max(w, h)
                    if (maxSide > MAX_SHARP_SIDE_PX && w > 0 && h > 0) {
                        val scale = MAX_SHARP_SIDE_PX.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
            if (decodedTarget != null && decodedTarget.width > 0 && decodedTarget.height > 0) {
                return decodedTarget
            }

            val decodedSampled = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setOnPartialImageListener { true }
                    decoder.setTargetSampleSize(computeSampleSize(info.size.width, info.size.height))
                }
            }.getOrNull()
            if (decodedSampled != null && decodedSampled.width > 0 && decodedSampled.height > 0) {
                return decodedSampled
            }
        }

        // Strategy B: BitmapFactory.decodeFile (never treat bounds pass null return as error!)
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, boundsOpts) }
        val sampleSize = computeSampleSize(boundsOpts.outWidth, boundsOpts.outHeight)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val factoryBmp = runCatching {
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull() ?: runCatching {
            // Retry with doubled sample size in case of low memory
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = (sampleSize * 2).coerceAtLeast(2)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        }.getOrNull()

        return factoryBmp?.let { applyExifOrientation(it, file.absolutePath) }
    }

    private fun decodeBitmapDirectlyFromUri(context: Context, uri: Uri): Bitmap? {
        val appCtx = context.applicationContext
        val resolvers = buildList<ContentResolver> {
            add(context.contentResolver)
            if (appCtx.contentResolver !== context.contentResolver) {
                add(appCtx.contentResolver)
            }
        }

        for (resolver in resolvers) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val directDecoded = runCatching {
                    val source = ImageDecoder.createSource(resolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setOnPartialImageListener { true }
                        val maxSide = max(info.size.width, info.size.height)
                        if (maxSide > MAX_SHARP_SIDE_PX && info.size.width > 0 && info.size.height > 0) {
                            val scale = MAX_SHARP_SIDE_PX.toFloat() / maxSide.toFloat()
                            decoder.setTargetSize(
                                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                                (info.size.height * scale).roundToInt().coerceAtLeast(1)
                            )
                        }
                    }
                }.getOrNull()
                if (directDecoded != null && directDecoded.width > 0 && directDecoded.height > 0) {
                    return directDecoded
                }
            }

            // Fresh ParcelFileDescriptor for bounds, then SECOND fresh ParcelFileDescriptor for pixels
            val pfdDecoded = runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, bounds)
                }
                val sample = computeSampleSize(bounds.outWidth, bounds.outHeight)
                resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    BitmapFactory.decodeFileDescriptor(
                        pfd.fileDescriptor,
                        null,
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                    )
                }
            }.getOrNull()
            if (pfdDecoded != null && pfdDecoded.width > 0 && pfdDecoded.height > 0) {
                return pfdDecoded
            }

            // API 29+ system thumbnail provider fallback (works even for restricted cloud media URIs)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val thumb = runCatching {
                    resolver.loadThumbnail(uri, AndroidSize(MAX_SHARP_SIDE_PX, MAX_SHARP_SIDE_PX), null)
                }.getOrNull()
                if (thumb != null && thumb.width > 0 && thumb.height > 0) {
                    return thumb
                }
            }
        }
        return null
    }

    /**
     * Copies a chosen gallery image into internal storage at crisp display resolution,
     * extracts its harmonious color theme & dark/light polarity, and returns the updated
     * [AppAppearancePreferences] so changing the wallpaper automatically transforms EVERY visual
     * layer of the app while keeping the wallpaper itself 100% razor-sharp (never blurred).
     */
    suspend fun saveGalleryBackgroundAndBuildTheme(
        context: Context,
        uri: Uri,
        currentAppearance: AppAppearancePreferences
    ): Result<AppAppearancePreferences> = withContext(Dispatchers.IO) {
        runCatching {
            val appCtx = context.applicationContext
            val stagedFile = stageUriToTempFile(context, uri)
            val rawDecoded: Bitmap = try {
                val fromStaged = stagedFile?.let { decodeBitmapFromLocalFile(it) }
                fromStaged ?: decodeBitmapDirectlyFromUri(context, uri)
                    ?: error("Tidak dapat membaca gambar dari galeri. Pilih foto JPG/PNG/WebP lain.")
            } finally {
                if (stagedFile != null) {
                    runCatching { stagedFile.delete() }
                }
            }

            val softwareBmp = ensureSoftwareArgb8888(rawDecoded)
            val maxSide = max(softwareBmp.width, softwareBmp.height)
            val finalBitmap = if (maxSide > MAX_SHARP_SIDE_PX) {
                val scale = MAX_SHARP_SIDE_PX.toFloat() / maxSide.toFloat()
                val targetW = (softwareBmp.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (softwareBmp.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(softwareBmp, targetW, targetH, true).also {
                    if (it !== softwareBmp) softwareBmp.recycle()
                }
            } else {
                softwareBmp
            }

            // Sample pixels for automatic full-app dynamic theme harmonization
            val palette = extractPaletteFromBitmap(finalBitmap)

            val bgDir = File(appCtx.filesDir, BG_DIR_NAME).apply { mkdirs() }
            val outFile = File(
                bgDir,
                "wallpaper_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
            )
            val compressed = FileOutputStream(outFile).use { fos ->
                val ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                fos.flush()
                runCatching { fos.fd.sync() }
                ok
            }
            finalBitmap.recycle()

            if (!compressed || !outFile.exists() || outFile.length() <= 0L) {
                runCatching { outFile.delete() }
                error("Gagal menyimpan gambar latar belakang.")
            }

            // Only delete previous wallpapers AFTER the new file is safely verified on disk
            bgDir.listFiles()?.forEach { old ->
                if (old.absolutePath != outFile.absolutePath) {
                    runCatching { old.delete() }
                }
            }

            clearMemoryCache()

            currentAppearance.copy(
                customBackgroundImagePath = outFile.absolutePath,
                themeMode = if (palette.isMostlyDark) AppThemeMode.GLASS_DARK else AppThemeMode.GLASS_LIGHT,
                colorPalette = AppColorPalette.CUSTOM,
                customHue = palette.primaryHue,
                customSaturation = palette.saturation,
                customLightness = palette.lightness,
                customSecondaryHue = palette.secondaryHue,
                colorHarmony = ColorHarmonyMode.CUSTOM_DUAL,
                popupGlassTheme = PopupGlassThemePreset.AUTO_MONET,
                frameColorPreset = FrameColorPreset.AUTO_THEME,
                glassMaterialStyle = GlassMaterialStyle.FROSTED_TRANSLUCENT_GLASS,
                blurCardsEnabled = true,
                blurNavBarEnabled = true,
                blurBackdropEnabled = false,
                glassSurfaceAlpha = 0.68f,
                glassReflectionStrength = 0.72f
            )
        }
    }

    suspend fun clearCustomBackground(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val bgDir = File(context.applicationContext.filesDir, BG_DIR_NAME)
            bgDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        clearMemoryCache()
    }

    private fun decodeBundledRegentBackdrop(context: Context, isDark: Boolean): Bitmap? {
        val resId = if (isDark) {
            R.drawable.img_regent_studio_night_1798388453552
        } else {
            R.drawable.img_regent_studio_day_1798388452445
        }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, bounds)
            val sample = computeSampleSize(bounds.outWidth, bounds.outHeight)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return@runCatching null
            val maxSide = max(decoded.width, decoded.height)
            if (maxSide > MAX_SHARP_SIDE_PX && decoded.width > 0 && decoded.height > 0) {
                val scale = MAX_SHARP_SIDE_PX.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).roundToInt().coerceAtLeast(1),
                    (decoded.height * scale).roundToInt().coerceAtLeast(1),
                    true
                ).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
        }.getOrNull()
    }

    /**
     * Loads (or synthesizes) the sharp full-screen wallpaper AND its lightweight pre-blurred
     * companion bitmap used exclusively behind floating buttons, cards, popups, top bar, and bottom dock.
     */
    suspend fun loadBackdropState(
        customImagePath: String,
        isDark: Boolean,
        nuanceStyle: AppNuanceStyle = AppNuanceStyle.NOVA_STUDIO,
        context: Context? = null
    ): CrystalBackdropState = withContext(Dispatchers.Default) {
        val cleanPath = customImagePath.trim()
        val hasCtx = context != null
        val key = "$cleanPath|$isDark|${nuanceStyle.name}|$hasCtx"
        synchronized(backdropCacheLock) {
            backdropCache[key]
        }?.let { hit ->
            cachedKey = key
            cachedState = hit
            return@withContext hit
        }

        val sharpBitmap: Bitmap?
        val isCustom: Boolean
        if (cleanPath.isNotBlank() && File(cleanPath).exists()) {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            sharpBitmap = runCatching { BitmapFactory.decodeFile(cleanPath, opts) }.getOrNull()
            isCustom = sharpBitmap != null
        } else {
            sharpBitmap = when (nuanceStyle) {
                AppNuanceStyle.REGENT_GLASS_SIDEBAR ->
                    context?.let { decodeBundledRegentBackdrop(it.applicationContext, isDark) }
                        ?: synthesizeRegentStudioWallpaper(isDark)
                AppNuanceStyle.LIQUID_GLASS -> synthesizeLiquidGlassWallpaper(isDark)
                AppNuanceStyle.NOVA_STUDIO -> synthesizeNovaStudioWallpaper(isDark)
            }
            isCustom = false
        }

        val resolvedSharp = sharpBitmap ?: when (nuanceStyle) {
            AppNuanceStyle.REGENT_GLASS_SIDEBAR -> synthesizeRegentStudioWallpaper(isDark)
            AppNuanceStyle.LIQUID_GLASS -> synthesizeLiquidGlassWallpaper(isDark)
            AppNuanceStyle.NOVA_STUDIO -> synthesizeNovaStudioWallpaper(isDark)
        }
        val blurred = buildFastBlurredCompanion(resolvedSharp)

        val (glassTint, accent, secondaryAccent) = if (isCustom) {
            val palette = extractPaletteFromBitmap(blurred)
            val primaryTone = hsvToComposeColor(
                hue = palette.primaryHue,
                sat = palette.saturation.coerceIn(0.36f, 0.85f),
                value = if (isDark) 0.76f else 0.52f
            )
            val secondaryTone = hsvToComposeColor(
                hue = palette.secondaryHue,
                sat = (palette.saturation * 0.90f).coerceIn(0.32f, 0.82f),
                value = if (isDark) 0.78f else 0.54f
            )
            val tint = if (isDark) {
                lerp(Color(0xFF10131A), primaryTone, 0.24f)
            } else {
                lerp(Color(0xFFF9FBFD), primaryTone, 0.16f)
            }
            Triple(tint, primaryTone, secondaryTone)
        } else if (nuanceStyle == AppNuanceStyle.LIQUID_GLASS) {
            val tint = if (isDark) Color(0xFF0C1524) else Color(0xFFF4F9FF)
            Triple(tint, Color(0xFF0A84FF), Color(0xFF38BDF8))
        } else if (nuanceStyle == AppNuanceStyle.REGENT_GLASS_SIDEBAR) {
            val tint = if (isDark) Color(0xFF0E101A) else Color(0xFFF3F1F7)
            Triple(tint, Color(0xFF8B5CF6), Color(0xFFEC4899))
        } else {
            Triple(Color.Unspecified, Color.Unspecified, Color.Unspecified)
        }

        val state = CrystalBackdropState(
            sharpWallpaper = resolvedSharp.asImageBitmap(),
            blurredWallpaper = blurred.asImageBitmap(),
            isDark = isDark,
            isCustomPhoto = isCustom,
            nuanceStyle = nuanceStyle,
            glassTintColor = glassTint,
            accentColor = accent,
            secondaryAccentColor = secondaryAccent
        )
        synchronized(backdropCacheLock) {
            backdropCache[key] = state
        }
        cachedKey = key
        cachedState = state
        state
    }

    /**
     * Synthesizes a luminous Apple Liquid Glass aquatic caustic canvas (crisp glacial pearl-sky
     * caustics in Light Mode; deep sapphire-cyan liquid obsidian in Dark Mode) so refractive
     * glass capsules and floating cards radiate clear aquatic depth.
     */
    private fun synthesizeLiquidGlassWallpaper(isDark: Boolean): Bitmap {
        val w = 540
        val h = 1140
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1) Base vivid crystal lagoon / deep sapphire liquid obsidian gradient (inspired by reference video clarity)
        paint.shader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            if (isDark) {
                intArrayOf(0xFF040812.toInt(), 0xFF071426.toInt(), 0xFF0B2239.toInt(), 0xFF050A14.toInt())
            } else {
                intArrayOf(0xFFD6ECFD.toInt(), 0xFFBCE1FA.toInt(), 0xFFCFEBF7.toInt(), 0xFFE2F1FC.toInt())
            },
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 2) Upper-left luminous turquoise-cyan lagoon refraction light
        paint.shader = RadialGradient(
            w * 0.20f,
            h * 0.14f,
            w * 0.78f,
            if (isDark) {
                intArrayOf(0xCC0EA5E9.toInt(), 0x5E0284C7, 0x00000000)
            } else {
                intArrayOf(0xD838BDF8.toInt(), 0x6C7DD3FC, 0x00FFFFFF)
            },
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 3) Upper-right electric cobalt-violet optical prism wave
        paint.shader = RadialGradient(
            w * 0.85f,
            h * 0.24f,
            w * 0.72f,
            if (isDark) {
                intArrayOf(0xBA4F46E5.toInt(), 0x4A2563EB, 0x00000000)
            } else {
                intArrayOf(0xB8818CF8.toInt(), 0x5260A5FA, 0x00FFFFFF)
            },
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 4) Mid-screen vivid teal-aqua water caustic ribbon (high contrast so glass lens magnification pops)
        paint.shader = RadialGradient(
            w * 0.50f,
            h * 0.56f,
            w * 0.76f,
            if (isDark) {
                intArrayOf(0x9606B6D4.toInt(), 0x3C0E7490, 0x00000000)
            } else {
                intArrayOf(0xB422D3EE.toInt(), 0x4E38BDF8, 0x00FFFFFF)
            },
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 5) Lower-left luminous crystal-pearl & deep ocean contrast pool behind bottom bar
        paint.shader = RadialGradient(
            w * 0.26f,
            h * 0.88f,
            w * 0.72f,
            if (isDark) {
                intArrayOf(0x880284C7.toInt(), 0x361E3A8A, 0x00000000)
            } else {
                intArrayOf(0xC60EA5E9.toInt(), 0x5A7DD3FC, 0x00FFFFFF)
            },
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 6) Crisp specular diagonal liquid light streak for authentic optical refraction shimmer
        paint.shader = LinearGradient(
            w * 0.05f,
            h * 0.22f,
            w * 0.95f,
            h * 0.78f,
            if (isDark) {
                intArrayOf(0x00000000, 0x26BAE6FD, 0x00000000, 0x20A5B4FC, 0x00000000)
            } else {
                intArrayOf(0x00FFFFFF, 0x54FFFFFF, 0x00FFFFFF, 0x42E0F2FE, 0x00FFFFFF)
            },
            floatArrayOf(0f, 0.30f, 0.52f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        return bmp
    }

    /**
     * Synthesizes the atmospheric Regent Studio workspace backdrop:
     * deep moody architectural slate + warm upper-right studio lamp glow + vibrant violet/magenta/coral
     * refractive prism aura behind the glass + warm walnut studio desk horizon at the bottom.
     */
    private fun synthesizeRegentStudioWallpaper(isDark: Boolean): Bitmap {
        val w = 540
        val h = 1140
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1) Base deep architectural studio wall -> slate depth
        paint.shader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            if (isDark) {
                intArrayOf(0xFF11131C.toInt(), 0xFF181A28.toInt(), 0xFF1F1C2A.toInt(), 0xFF0E0D14.toInt())
            } else {
                intArrayOf(0xFF232735.toInt(), 0xFF2B2C3C.toInt(), 0xFF39323C.toInt(), 0xFF251E1C.toInt())
            },
            floatArrayOf(0f, 0.34f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 2) Subtle cool daylight window bloom on far upper-left
        paint.shader = RadialGradient(
            w * 0.08f,
            h * 0.24f,
            w * 0.68f,
            if (isDark) {
                intArrayOf(0x463B5168, 0x1E263445, 0x00000000)
            } else {
                intArrayOf(0x6E5D7B98, 0x303A4F66, 0x00000000)
            },
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 3) Warm studio desk-lamp glow on upper-right (matches the warm golden lamp light in the video)
        paint.shader = RadialGradient(
            w * 0.90f,
            h * 0.20f,
            w * 0.78f,
            if (isDark) {
                intArrayOf(0x70E6B47A, 0x30A36D40, 0x00000000)
            } else {
                intArrayOf(0xB8FFE6BE.toInt(), 0x52D9A26B, 0x00000000)
            },
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 4) Iconic Regent vibrant violet-blue prism glow (upper-center refraction behind glass)
        paint.shader = RadialGradient(
            w * 0.48f,
            h * 0.46f,
            w * 0.56f,
            if (isDark) {
                intArrayOf(0xC86D28D9.toInt(), 0x7E4F46E5, 0x243B82F6, 0x00000000)
            } else {
                intArrayOf(0xD67C3AED.toInt(), 0x8A6366F1.toInt(), 0x3638BDF8, 0x00000000)
            },
            floatArrayOf(0f, 0.40f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 5) Iconic electric magenta-pink core glow (right-center behind glass sidebar)
        paint.shader = RadialGradient(
            w * 0.58f,
            h * 0.54f,
            w * 0.48f,
            if (isDark) {
                intArrayOf(0xD4EC4899.toInt(), 0x7CD946EF, 0x249333EA, 0x00000000)
            } else {
                intArrayOf(0xE0EC4899.toInt(), 0x8AF43F5E.toInt(), 0x30A855F7, 0x00000000)
            },
            floatArrayOf(0f, 0.42f, 0.76f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 6) Warm fiery coral-amber lower accent lobe (matching the bottom curve of the rainbow prism emblem)
        paint.shader = RadialGradient(
            w * 0.62f,
            h * 0.62f,
            w * 0.36f,
            if (isDark) {
                intArrayOf(0xB8FB923C.toInt(), 0x5CF97316, 0x00000000)
            } else {
                intArrayOf(0xCCFB923C.toInt(), 0x70F59E0B, 0x00000000)
            },
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 7) Subtle luminous cyan edge highlight (upper-left curve of the prism aura)
        paint.shader = RadialGradient(
            w * 0.34f,
            h * 0.38f,
            w * 0.34f,
            if (isDark) {
                intArrayOf(0x6438BDF8, 0x200EA5E9, 0x00000000)
            } else {
                intArrayOf(0x7838BDF8, 0x2A60A5FA, 0x00000000)
            },
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // 8) Rich warm walnut/espresso studio desk surface along the lower third
        paint.shader = LinearGradient(
            0f,
            h * 0.68f,
            w * 0.3f,
            h.toFloat(),
            if (isDark) {
                intArrayOf(0x00000000, 0x7A3A281E, 0xC81C130E.toInt())
            } else {
                intArrayOf(0x00000000, 0x866B4C38.toInt(), 0xC43D291D.toInt())
            },
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.68f, w.toFloat(), h.toFloat(), paint)

        return bmp
    }

    /**
     * Synthesizes a razor-sharp warm architectural sunlit studio backdrop matching the Nova Studio
     * Crystal Glass aesthetic (warm sunlit sand/wood studio in Light Mode, moody espresso-amber dusk in Dark Mode).
     */
    private fun synthesizeNovaStudioWallpaper(isDark: Boolean): Bitmap {
        val w = 540
        val h = 1140
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Base warm studio wall + wooden desk gradient
        paint.shader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            if (isDark) {
                intArrayOf(0xFF281F17.toInt(), 0xFF1D1610.toInt(), 0xFF2A2018.toInt(), 0xFF15100C.toInt())
            } else {
                intArrayOf(0xFFEBD9C1.toInt(), 0xFFE3C8A8.toInt(), 0xFFCFA77E.toInt(), 0xFFBB8E64.toInt())
            },
            floatArrayOf(0f, 0.36f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // Architectural sunlit window light beam on upper-left
        paint.shader = RadialGradient(
            w * 0.14f,
            h * 0.24f,
            w * 0.92f,
            if (isDark) {
                intArrayOf(0x587A5C3E, 0x244C3826, 0x00000000)
            } else {
                intArrayOf(0xD8FFF5E4.toInt(), 0x6EF5DFC1, 0x00FFFFFF)
            },
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // Diagonal golden sunlight streak across wall (crisp geometric shadow contrast)
        paint.shader = LinearGradient(
            0f,
            h * 0.12f,
            w * 0.95f,
            h * 0.62f,
            if (isDark) {
                intArrayOf(0x00000000, 0x26A8845A, 0x165E462E, 0x00000000)
            } else {
                intArrayOf(0x00FFFFFF, 0x7AFFF2D9, 0x38D4AA7D, 0x00FFFFFF)
            },
            floatArrayOf(0f, 0.32f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // Subtle botanical sage-green accent on mid-left (reminiscent of sunlit window plant)
        paint.shader = RadialGradient(
            w * 0.06f,
            h * 0.44f,
            w * 0.48f,
            if (isDark) {
                intArrayOf(0x4A3A593E, 0x1A253827, 0x00000000)
            } else {
                intArrayOf(0x526A8C5E, 0x1E87A377, 0x00000000)
            },
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // Crisp subtle lower wood-desk horizon separation
        paint.shader = LinearGradient(
            0f,
            h * 0.64f,
            0f,
            h.toFloat(),
            if (isDark) {
                intArrayOf(0x00000000, 0x62302218, 0x94160F0B.toInt())
            } else {
                intArrayOf(0x00000000, 0x489B6E46, 0x726C4829)
            },
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.64f, w.toFloat(), h.toFloat(), paint)

        return bmp
    }

    /**
     * Produces a smooth, fast StackBlurred companion bitmap (~180px wide, <6ms once off main thread).
     * Never modifies or blurs the sharp source wallpaper.
     */
    private fun buildFastBlurredCompanion(source: Bitmap): Bitmap {
        val ratio = source.height.toFloat() / source.width.coerceAtLeast(1).toFloat()
        val smallW = BLUR_TARGET_WIDTH
        val smallH = (smallW * ratio).roundToInt().coerceIn(120, 460)
        val scaled = Bitmap.createScaledBitmap(source, smallW, smallH, true)
        val mutable = if (scaled.isMutable && scaled.config == Bitmap.Config.ARGB_8888) {
            scaled
        } else {
            scaled.copy(Bitmap.Config.ARGB_8888, true).also {
                if (scaled !== source) scaled.recycle()
            }
        }
        applyFastBoxBlurInPlace(mutable, BLUR_RADIUS)
        return mutable
    }

    /**
     * 2-pass separable box blur approximating a true Gaussian frosted-glass blur in O(W*H) time.
     */
    private fun applyFastBoxBlurInPlace(bitmap: Bitmap, radius: Int) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 2 || h <= 2 || radius <= 0) return
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val r = radius.coerceIn(1, 24)
        val div = r * 2 + 1
        repeat(2) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOff = y * w
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (dx in -r..r) {
                    val px = pixels[rowOff + dx.coerceIn(0, w - 1)]
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (x in 0 until w) {
                    temp[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val outPx = pixels[rowOff + (x - r).coerceIn(0, w - 1)]
                    val inPx = pixels[rowOff + (x + r + 1).coerceIn(0, w - 1)]
                    rSum += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                    gSum += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                    bSum += (inPx and 0xFF) - (outPx and 0xFF)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (dy in -r..r) {
                    val px = temp[dy.coerceIn(0, h - 1) * w + x]
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (y in 0 until h) {
                    pixels[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val outPx = temp[(y - r).coerceIn(0, h - 1) * w + x]
                    val inPx = temp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                    rSum += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                    gSum += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                    bSum += (inPx and 0xFF) - (outPx and 0xFF)
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
}

/**
 * Renders the full-screen background wallpaper at 100% RAZOR-SHARP clarity (ZERO blur on the background,
 * ZERO overdraw behind it, hardware bilinear FilterQuality.Low for locked 60–120fps).
 */
@Composable
fun StudioCrystalWallpaperBackdrop(
    backdropState: CrystalBackdropState,
    modifier: Modifier = Modifier
) {
    val sharp = backdropState.sharpWallpaper
    val fallbackBg = when {
        backdropState.glassTintColor != Color.Unspecified -> backdropState.glassTintColor
        backdropState.nuanceStyle == AppNuanceStyle.REGENT_GLASS_SIDEBAR && backdropState.isDark -> Color(0xFF11131C)
        backdropState.nuanceStyle == AppNuanceStyle.REGENT_GLASS_SIDEBAR -> Color(0xFF252838)
        backdropState.isDark -> Color(0xFF1A1510)
        else -> Color(0xFFE7D3B9)
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        if (sharp == null) {
            drawRect(fallbackBg)
            return@Canvas
        }
        val dstW = size.width
        val dstH = size.height
        if (dstW <= 0f || dstH <= 0f) return@Canvas
        val srcW = sharp.width.toFloat().coerceAtLeast(1f)
        val srcH = sharp.height.toFloat().coerceAtLeast(1f)
        // Center-crop calculation matching ContentScale.Crop
        val scale = max(dstW / srcW, dstH / srcH)
        val cropW = (dstW / scale).roundToInt().coerceIn(1, sharp.width)
        val cropH = (dstH / scale).roundToInt().coerceIn(1, sharp.height)
        val cropX = ((sharp.width - cropW) / 2).coerceIn(0, (sharp.width - cropW).coerceAtLeast(0))
        val cropY = ((sharp.height - cropH) / 2).coerceIn(0, (sharp.height - cropH).coerceAtLeast(0))

        drawImage(
            image = sharp,
            srcOffset = IntOffset(cropX, cropY),
            srcSize = IntSize(cropW, cropH),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Low
        )
    }
}

/**
 * Zero-recomposition, ModifierNodeElement frosted Crystal Glass backdrop applied EXCLUSIVELY
 * to foreground UI (floating top header, top nav panel, cards, floating buttons, popups, and bottom dock).
 *
 * - Tracks window offset in primitive Float fields (zero mutableStateOf, zero Modifier.composed overhead).
 * - Draws the exact screen-aligned slice of the pre-blurred wallpaper (`FilterQuality.Low`)
 *   + single merged translucent glaze/sheen pass + razor-crisp wallpaper-harmonized crystal rim border.
 */
fun Modifier.crystalGlassBackdrop(
    cornerRadiusDp: Dp = 22.dp,
    tintColor: Color = Color.Unspecified,
    tintAlpha: Float = Float.NaN,
    drawCrystalRim: Boolean = true,
    enabled: Boolean = true
): Modifier {
    if (!enabled) return this
    return this.then(
        CrystalGlassBackdropElement(
            cornerRadiusDp = cornerRadiusDp,
            tintColor = tintColor,
            tintAlpha = tintAlpha,
            drawCrystalRim = drawCrystalRim
        )
    )
}

private data class CrystalGlassBackdropElement(
    val cornerRadiusDp: Dp,
    val tintColor: Color,
    val tintAlpha: Float,
    val drawCrystalRim: Boolean
) : ModifierNodeElement<CrystalGlassBlurNode>() {
    override fun create(): CrystalGlassBlurNode = CrystalGlassBlurNode(
        cornerRadiusDp = cornerRadiusDp,
        tintColor = tintColor,
        tintAlpha = tintAlpha,
        drawCrystalRim = drawCrystalRim
    )

    override fun update(node: CrystalGlassBlurNode) {
        node.cornerRadiusDp = cornerRadiusDp
        node.tintColor = tintColor
        node.tintAlpha = tintAlpha
        node.drawCrystalRim = drawCrystalRim
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "crystalGlassBackdrop"
        properties["cornerRadiusDp"] = cornerRadiusDp
    }
}

private class CrystalGlassBlurNode(
    var cornerRadiusDp: Dp,
    var tintColor: Color,
    var tintAlpha: Float,
    var drawCrystalRim: Boolean
) : Modifier.Node(),
    LayoutAwareModifierNode,
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {

    private var windowX: Float = 0f
    private var windowY: Float = 0f
    private val clipPathCache = Path()
    private var lastClipW: Float = -1f
    private var lastClipH: Float = -1f
    private var lastClipR: Float = -1f
    private var cachedGlazeBrush: Brush? = null
    private var cachedRimBrush: Brush? = null
    private var cachedLiquidDomeBrush: Brush? = null
    private var cachedLiquidMeniscusBrush: Brush? = null
    private var cachedLiquidDispersionBrush: Brush? = null
    private var lastBrushW: Float = -1f
    private var lastBrushH: Float = -1f
    private var lastBrushDark: Boolean = false
    private var lastBrushNuance: AppNuanceStyle = AppNuanceStyle.NOVA_STUDIO
    private var lastBrushTint: Color = Color.Unspecified
    private var lastBrushAccent: Color = Color.Unspecified
    private var lastBrushAlpha: Float = -1f

    override fun onPlaced(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached || TabTransitionGate.isTransitioning) return
        val pos = coordinates.positionInWindow()
        // Smooth 1.5px threshold prevents visible 6px step-flicker in frosted/liquid glass during scroll
        if (abs(pos.x - windowX) >= 1.5f || abs(pos.y - windowY) >= 1.5f) {
            windowX = pos.x
            windowY = pos.y
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) {
            drawContent()
            return
        }
        val state = currentValueOf(LocalCrystalBackdropState)
        val blurred = state.blurredWallpaper
        val isDark = state.isDark
        val rPx = cornerRadiusDp.toPx().coerceAtMost(min(w, h) * 0.5f)

        if (lastClipW != w || lastClipH != h || lastClipR != rPx) {
            clipPathCache.reset()
            clipPathCache.addRoundRect(
                RoundRect(
                    rect = Rect(0f, 0f, w, h),
                    cornerRadius = CornerRadius(rPx, rPx)
                )
            )
            lastClipW = w
            lastClipH = h
            lastClipR = rPx
        }

        val resolvedTint = when {
            tintColor != Color.Unspecified -> tintColor
            state.glassTintColor != Color.Unspecified -> state.glassTintColor
            isDark -> Color(0xFF281F17)
            else -> Color(0xFFFBF3E7)
        }
        val resolvedAccent = state.accentColor
        val resolvedAlpha = if (!tintAlpha.isNaN()) {
            tintAlpha.coerceIn(0.08f, 0.92f)
        } else {
            if (isDark) 0.48f else 0.54f
        }

        val isRegent = state.nuanceStyle == AppNuanceStyle.REGENT_GLASS_SIDEBAR
        val isLiquid = state.nuanceStyle == AppNuanceStyle.LIQUID_GLASS
        if (
            cachedGlazeBrush == null ||
            lastBrushW != w ||
            lastBrushH != h ||
            lastBrushDark != isDark ||
            lastBrushNuance != state.nuanceStyle ||
            lastBrushTint != resolvedTint ||
            lastBrushAccent != resolvedAccent ||
            lastBrushAlpha != resolvedAlpha
        ) {
            if (isLiquid) {
                val liquidBodyAlpha = if (!tintAlpha.isNaN()) {
                    tintAlpha.coerceIn(0.08f, 0.62f)
                } else if (isDark) {
                    0.34f
                } else {
                    0.22f
                }
                val topHighlight = if (isDark) {
                    Color.White.copy(alpha = 0.22f)
                } else {
                    Color.White.copy(alpha = 0.54f)
                }
                val bodyTint = if (isDark) {
                    Color(0xFF0A0F18).copy(alpha = liquidBodyAlpha)
                } else {
                    Color.White.copy(alpha = liquidBodyAlpha)
                }
                val bottomTint = if (isDark) {
                    Color(0xFF080D16).copy(alpha = (liquidBodyAlpha + 0.08f).coerceAtMost(0.68f))
                } else {
                    Color(0xFFEAF3FF).copy(alpha = (liquidBodyAlpha + 0.08f).coerceAtMost(0.42f))
                }
                cachedGlazeBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to topHighlight,
                        0.16f to bodyTint,
                        0.82f to bottomTint,
                        1.0f to Color.White.copy(alpha = if (isDark) 0.14f else 0.36f)
                    ),
                    startY = 0f,
                    endY = h
                )
            } else {
                val topHighlight = when {
                    isRegent && isDark -> Color.White.copy(alpha = 0.14f)
                    isRegent -> Color.White.copy(alpha = 0.28f)
                    isDark -> Color.White.copy(alpha = 0.14f)
                    else -> Color.White.copy(alpha = 0.64f)
                }
                val bodyTint = resolvedTint.copy(alpha = resolvedAlpha)
                val bottomTint = resolvedTint.copy(alpha = (resolvedAlpha + 0.08f).coerceAtMost(0.90f))
                cachedGlazeBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to topHighlight,
                        0.14f to bodyTint,
                        1.0f to bottomTint
                    ),
                    startY = 0f,
                    endY = h
                )
            }
            val rimAccent = if (resolvedAccent != Color.Unspecified) {
                lerp(Color.White, resolvedAccent, if (isDark) 0.34f else 0.22f)
            } else {
                Color.White
            }
            cachedRimBrush = Brush.linearGradient(
                colorStops = if (isLiquid) {
                    if (isDark) {
                        arrayOf(
                            0.0f to Color.White.copy(alpha = 0.90f),
                            0.20f to Color.White.copy(alpha = 0.44f),
                            0.50f to Color(0xFFBAE6FD).copy(alpha = 0.22f),
                            0.80f to Color.White.copy(alpha = 0.46f),
                            1.0f to Color.White.copy(alpha = 0.84f)
                        )
                    } else {
                        arrayOf(
                            0.0f to Color.White.copy(alpha = 0.99f),
                            0.22f to Color.White.copy(alpha = 0.66f),
                            0.50f to Color(0xFFE0F2FE).copy(alpha = 0.38f),
                            0.78f to Color.White.copy(alpha = 0.68f),
                            1.0f to Color.White.copy(alpha = 0.96f)
                        )
                    }
                } else if (isRegent) {
                    if (isDark) {
                        arrayOf(
                            0.0f to Color.White.copy(alpha = 0.56f),
                            0.28f to Color.White.copy(alpha = 0.20f),
                            0.68f to rimAccent.copy(alpha = 0.20f),
                            1.0f to Color.White.copy(alpha = 0.40f)
                        )
                    } else {
                        arrayOf(
                            0.0f to Color.White.copy(alpha = 0.80f),
                            0.28f to Color.White.copy(alpha = 0.32f),
                            0.68f to Color.White.copy(alpha = 0.24f),
                            1.0f to Color.White.copy(alpha = 0.62f)
                        )
                    }
                } else if (isDark) {
                    arrayOf(
                        0.0f to Color.White.copy(alpha = 0.48f),
                        0.32f to rimAccent.copy(alpha = 0.28f),
                        0.70f to rimAccent.copy(alpha = 0.22f),
                        1.0f to Color.White.copy(alpha = 0.36f)
                    )
                } else {
                    arrayOf(
                        0.0f to Color.White.copy(alpha = 0.94f),
                        0.32f to rimAccent.copy(alpha = 0.56f),
                        0.72f to rimAccent.copy(alpha = 0.48f),
                        1.0f to Color.White.copy(alpha = 0.84f)
                    )
                },
                start = Offset.Zero,
                end = Offset(w, h)
            )
            if (isLiquid) {
                cachedLiquidDomeBrush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = if (isDark) 0.24f else 0.50f),
                    0.55f to Color.White.copy(alpha = if (isDark) 0.05f else 0.12f),
                    1.0f to Color.Transparent
                )
                cachedLiquidMeniscusBrush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = if (isDark) 0.34f else 0.78f),
                    0.30f to Color(0xFF7DD3FC).copy(alpha = if (isDark) 0.14f else 0.18f),
                    0.72f to Color.Black.copy(alpha = if (isDark) 0.38f else 0.14f),
                    1.0f to Color.White.copy(alpha = if (isDark) 0.26f else 0.62f)
                )
                cachedLiquidDispersionBrush = Brush.horizontalGradient(
                    0.0f to Color(0xFF7DD3FC).copy(alpha = if (isDark) 0.18f else 0.20f),
                    0.16f to Color.Transparent,
                    0.84f to Color.Transparent,
                    1.0f to Color(0xFFC4B5FD).copy(alpha = if (isDark) 0.16f else 0.18f)
                )
            } else {
                cachedLiquidDomeBrush = null
                cachedLiquidMeniscusBrush = null
                cachedLiquidDispersionBrush = null
            }
            lastBrushW = w
            lastBrushH = h
            lastBrushDark = isDark
            lastBrushNuance = state.nuanceStyle
            lastBrushTint = resolvedTint
            lastBrushAccent = resolvedAccent
            lastBrushAlpha = resolvedAlpha
        }

        clipPath(clipPathCache) {
            if (isLiquid && state.rootWidthPx > 0 && state.rootHeightPx > 0) {
                // 1A) True Apple Liquid Glass convex-lens optical refraction: sample 1.045x magnified sharp wallpaper
                val sharp = state.sharpWallpaper
                if (sharp != null) {
                    val rootW = state.rootWidthPx.toFloat()
                    val rootH = state.rootHeightPx.toFloat()
                    val srcW = sharp.width.toFloat().coerceAtLeast(1f)
                    val srcH = sharp.height.toFloat().coerceAtLeast(1f)
                    val coverScale = max(rootW / srcW, rootH / srcH)
                    val visSrcW = rootW / coverScale
                    val visSrcH = rootH / coverScale
                    val visOffX = (srcW - visSrcW) * 0.5f
                    val visOffY = (srcH - visSrcH) * 0.5f

                    val centerFracX = ((windowX + w * 0.5f) / rootW).coerceIn(0f, 1f)
                    val centerFracY = ((windowY + h * 0.5f) / rootH).coerceIn(0f, 1f)
                    val halfSpanX = (w * 0.5f / rootW) / 1.045f
                    val halfSpanY = (h * 0.5f / rootH) / 1.045f

                    val leftFrac = (centerFracX - halfSpanX).coerceIn(0f, 1f)
                    val topFrac = (centerFracY - halfSpanY).coerceIn(0f, 1f)
                    val rightFrac = (centerFracX + halfSpanX).coerceIn(leftFrac, 1f)
                    val bottomFrac = (centerFracY + halfSpanY).coerceIn(topFrac, 1f)

                    val sx = (visOffX + leftFrac * visSrcW).roundToInt().coerceIn(0, sharp.width - 1)
                    val sy = (visOffY + topFrac * visSrcH).roundToInt().coerceIn(0, sharp.height - 1)
                    val sw = ((rightFrac - leftFrac) * visSrcW).roundToInt().coerceIn(1, sharp.width - sx)
                    val sh = ((bottomFrac - topFrac) * visSrcH).roundToInt().coerceIn(1, sharp.height - sy)

                    drawImage(
                        image = sharp,
                        srcOffset = IntOffset(sx, sy),
                        srcSize = IntSize(sw, sh),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.Medium
                    )
                }

                // 1B) Delicate optical diffusion pass (preserves background clarity while keeping text crisp)
                if (blurred != null) {
                    val rootW = state.rootWidthPx.toFloat()
                    val rootH = state.rootHeightPx.toFloat()
                    val srcW = blurred.width.toFloat().coerceAtLeast(1f)
                    val srcH = blurred.height.toFloat().coerceAtLeast(1f)
                    val coverScale = max(rootW / srcW, rootH / srcH)
                    val visSrcW = rootW / coverScale
                    val visSrcH = rootH / coverScale
                    val visOffX = (srcW - visSrcW) * 0.5f
                    val visOffY = (srcH - visSrcH) * 0.5f

                    val leftFrac = (windowX / rootW).coerceIn(0f, 1f)
                    val topFrac = (windowY / rootH).coerceIn(0f, 1f)
                    val rightFrac = ((windowX + w) / rootW).coerceIn(leftFrac, 1f)
                    val bottomFrac = ((windowY + h) / rootH).coerceIn(topFrac, 1f)

                    val sx = (visOffX + leftFrac * visSrcW).roundToInt().coerceIn(0, blurred.width - 1)
                    val sy = (visOffY + topFrac * visSrcH).roundToInt().coerceIn(0, blurred.height - 1)
                    val sw = ((rightFrac - leftFrac) * visSrcW).roundToInt().coerceIn(1, blurred.width - sx)
                    val sh = ((bottomFrac - topFrac) * visSrcH).roundToInt().coerceIn(1, blurred.height - sy)

                    drawImage(
                        image = blurred,
                        srcOffset = IntOffset(sx, sy),
                        srcSize = IntSize(sw, sh),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                        alpha = if (isDark) 0.34f else 0.38f,
                        filterQuality = FilterQuality.Medium
                    )
                }
            } else if (blurred != null && state.rootWidthPx > 0 && state.rootHeightPx > 0) {
                // 1) Screen-aligned real frosted blur slice sampled ONLY from the pre-blurred companion bitmap
                val rootW = state.rootWidthPx.toFloat()
                val rootH = state.rootHeightPx.toFloat()
                val srcW = blurred.width.toFloat().coerceAtLeast(1f)
                val srcH = blurred.height.toFloat().coerceAtLeast(1f)
                val coverScale = max(rootW / srcW, rootH / srcH)
                val visSrcW = rootW / coverScale
                val visSrcH = rootH / coverScale
                val visOffX = (srcW - visSrcW) * 0.5f
                val visOffY = (srcH - visSrcH) * 0.5f

                val leftFrac = (windowX / rootW).coerceIn(0f, 1f)
                val topFrac = (windowY / rootH).coerceIn(0f, 1f)
                val rightFrac = ((windowX + w) / rootW).coerceIn(leftFrac, 1f)
                val bottomFrac = ((windowY + h) / rootH).coerceIn(topFrac, 1f)

                val sx = (visOffX + leftFrac * visSrcW).roundToInt().coerceIn(0, blurred.width - 1)
                val sy = (visOffY + topFrac * visSrcH).roundToInt().coerceIn(0, blurred.height - 1)
                val sw = ((rightFrac - leftFrac) * visSrcW).roundToInt().coerceIn(1, blurred.width - sx)
                val sh = ((bottomFrac - topFrac) * visSrcH).roundToInt().coerceIn(1, blurred.height - sy)

                drawImage(
                    image = blurred,
                    srcOffset = IntOffset(sx, sy),
                    srcSize = IntSize(sw, sh),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Medium
                )
            }

            // 2) Single merged glass glaze + luminous top specular highlight pass
            cachedGlazeBrush?.let { drawRect(brush = it) }

            // 2B) Signature 3D Curved Meniscus Inner Refraction Bevel & Prismatic Dispersion for Liquid Glass (cached brushes)
            if (isLiquid && drawCrystalRim) {
                val domeH = (h * 0.36f).coerceAtMost(36.dp.toPx())
                cachedLiquidDomeBrush?.let { domeBrush ->
                    drawRoundRect(
                        brush = domeBrush,
                        topLeft = Offset(w * 0.03f, 1.dp.toPx()),
                        size = Size(w * 0.94f, domeH),
                        cornerRadius = CornerRadius((rPx * 0.85f).coerceAtLeast(0f), (rPx * 0.85f).coerceAtLeast(0f))
                    )
                }

                val meniscusStrokePx = 3.2.dp.toPx()
                val meniscusInset = 2.2.dp.toPx()
                cachedLiquidMeniscusBrush?.let { meniscusBrush ->
                    drawRoundRect(
                        brush = meniscusBrush,
                        topLeft = Offset(meniscusInset, meniscusInset),
                        size = Size(
                            (w - meniscusInset * 2f).coerceAtLeast(0f),
                            (h - meniscusInset * 2f).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius((rPx - meniscusInset).coerceAtLeast(0f), (rPx - meniscusInset).coerceAtLeast(0f)),
                        style = Stroke(width = meniscusStrokePx)
                    )
                }

                cachedLiquidDispersionBrush?.let { dispBrush ->
                    drawRoundRect(
                        brush = dispBrush,
                        topLeft = Offset.Zero,
                        size = Size(w, h),
                        cornerRadius = CornerRadius(rPx, rPx)
                    )
                }
            }
        }

        // Foreground child content (100% razor-sharp text & icons — NEVER blurred!)
        drawContent()

        // 3) Crisp Crystal Specular Rim (thin luminous outline harmonized with wallpaper)
        if (drawCrystalRim) {
            val strokePx = when {
                isLiquid -> 1.6.dp.toPx()
                isRegent -> 1.25.dp.toPx()
                else -> 1.15.dp.toPx()
            }
            val inset = strokePx * 0.5f
            cachedRimBrush?.let { rim ->
                drawRoundRect(
                    brush = rim,
                    topLeft = Offset(inset, inset),
                    size = Size((w - strokePx).coerceAtLeast(0f), (h - strokePx).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius((rPx - inset).coerceAtLeast(0f), (rPx - inset).coerceAtLeast(0f)),
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}
