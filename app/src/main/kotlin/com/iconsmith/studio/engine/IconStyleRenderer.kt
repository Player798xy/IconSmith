package com.iconsmith.studio.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import com.iconsmith.studio.engine.extract.IconSolidMaskExtractor
import com.iconsmith.studio.engine.filters.IconMaskMath
import com.iconsmith.studio.engine.styles.DotMatrixStyleRenderer
import com.iconsmith.studio.engine.styles.GlyphLineStyleRenderer

/**
 * Converts any Android app [Drawable] into a monochrome, dot-matrix, or glyph-line icon [Bitmap].
 */
object IconStyleRenderer {

    private const val SAMPLE_SIZE = 512
    private const val SCENE_EDGE_SIZE = 256
    const val OUTPUT_SIZE = 512

    private const val COMPLEXITY_SAMPLE_GRID = ExtractionTuning.COMPLEXITY_SAMPLE_GRID
    private const val COMPLEXITY_GRADIENT_STEP = ExtractionTuning.COMPLEXITY_GRADIENT_STEP
    private const val COMPLEXITY_GRADIENT_RATIO = ExtractionTuning.COMPLEXITY_GRADIENT_RATIO
    private const val COMPLEXITY_COLOR_BUCKET_THRESHOLD = ExtractionTuning.COMPLEXITY_COLOR_BUCKET_THRESHOLD
    private const val QUADRATIC_UPPER_GRAY = ExtractionTuning.QUADRATIC_UPPER_GRAY
    private const val QUADRATIC_UPPER_SQ = ExtractionTuning.QUADRATIC_UPPER_SQ

    private const val COLOR_DARK_BG = 0xFF1B1B1D.toInt()
    internal const val COLOR_DARK_BORDER = ExtractionTuning.COLOR_DARK_BORDER
    private const val COLOR_DARK_GLYPH = 0xFFF2F0F4.toInt()

    private const val COLOR_LIGHT_BG = 0xFFF0F0F3.toInt()
    private const val COLOR_LIGHT_BORDER = 0xFFD8D9DF.toInt()
    private const val COLOR_LIGHT_GLYPH = 0xFF151619.toInt()

    internal const val COLOR_ACCENT_RED = ExtractionTuning.COLOR_ACCENT_RED

    fun renderIcon(
        drawable: Drawable,
        config: IconStyleConfig,
        outputSize: Int = OUTPUT_SIZE,
    ): Bitmap {
        val safeSize = outputSize.coerceAtLeast(1)
        val extraction = extractGlyphResult(drawable, config.contrast, config.invertGlyph)
        return composeIconBitmap(drawable, extraction, config, safeSize)
    }

    internal fun composeIconBitmap(
        drawable: Drawable,
        extraction: GlyphExtractionResult,
        config: IconStyleConfig,
        outputSize: Int = OUTPUT_SIZE,
    ): Bitmap = composeStyledBitmap(drawable, extraction, config, outputSize.coerceAtLeast(1))

    fun renderToPngBytes(bitmap: Bitmap): ByteArray {
        val baos = ByteArrayOutputStream(8192)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return baos.toByteArray()
    }

    fun renderPackLauncherIcon(size: Int = OUTPUT_SIZE): Bitmap =
        IconPackAssetRenderer.renderPackLauncherIcon(size)

    fun renderCalendarDayIcon(
        day: Int,
        config: IconStyleConfig,
        outputSize: Int = OUTPUT_SIZE,
    ): Bitmap = IconPackAssetRenderer.renderCalendarDayIcon(day, config, outputSize)

    internal data class ResolvedPaletteColors(
        val bgColor: Int,
        val borderColor: Int,
        val glyphColor: Int,
        val accentDotColor: Int,
    )

    internal fun resolvePaletteColors(config: IconStyleConfig): ResolvedPaletteColors {
        val bg = IconColorMath.opaque(config.bgColor)
        val glyph = IconColorMath.opaque(config.glyphColor)
        val border = IconColorMath.deriveBorderColor(bg)
        return ResolvedPaletteColors(
            bgColor = bg,
            borderColor = border,
            glyphColor = glyph,
            accentDotColor = COLOR_ACCENT_RED,
        )
    }

    fun renderFallbackIconBack(config: IconStyleConfig, size: Int = OUTPUT_SIZE): Bitmap =
        IconPackAssetRenderer.renderFallbackIconBack(config, size)

    fun renderFallbackIconUpon(config: IconStyleConfig, size: Int = OUTPUT_SIZE): Bitmap =
        IconPackAssetRenderer.renderFallbackIconUpon(config, size)

    fun renderFallbackIconMask(config: IconStyleConfig, size: Int = OUTPUT_SIZE): Bitmap =
        IconPackAssetRenderer.renderFallbackIconMask(config, size)

    internal data class GlyphExtractionResult(
        val mask: FloatArray,
        val isContinuousScene: Boolean = false,
        val activeAreaMask: FloatArray? = null,
        val isTonalSubject: Boolean = false,
        val usedIsolatedForeground: Boolean = false,
    )

    /**
     * Extracts a normalized [0f..1f] mask of size [SAMPLE_SIZE] x [SAMPLE_SIZE]
     * representing the foreground symbol or tonal artwork of [drawable].
     */
    internal fun extractGlyphMask(
        drawable: Drawable,
        contrast: Float,
        invertGlyph: Boolean = false,
    ): FloatArray = extractGlyphResult(drawable, contrast, invertGlyph).mask

    /**
     * Direct alpha-channel extraction for known single-ink vector/glyph drawables so
     * compact or high-fill symbols (like camera, mail, or folder silhouettes) never trigger
     * plate subtraction.
     */
    internal fun extractMonochromeAlphaResult(
        drawable: Drawable,
        contrast: Float,
        invertGlyph: Boolean = false,
    ): GlyphExtractionResult {
        val fullBmp = renderDrawableToBitmap(drawable, SAMPLE_SIZE)
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        try {
            fullBmp.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        } finally {
            fullBmp.recycle()
        }
        return extractMonochromeAlphaResultFromPixels(pixels, contrast, invertGlyph)
    }

    /**
     * Extracts a user-imported image glyph while protecting flat monochrome transparent PNGs
     * from being misclassified as solid backdrop plates.
     */
    internal fun extractCustomImageGlyphResult(
        drawable: Drawable,
        contrast: Float,
        invertGlyph: Boolean = false,
    ): GlyphExtractionResult {
        val fullBmp = renderDrawableToBitmap(drawable, SAMPLE_SIZE)
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        try {
            fullBmp.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        } finally {
            fullBmp.recycle()
        }

        val count = pixels.size
        val lumHist = IntArray(256)
        val buckets = IntArray(512)
        var opaqueCount = 0
        for (c in pixels) {
            val a255 = (c ushr 24) and 0xFF
            if (a255 <= 110) continue
            opaqueCount++
            val r255 = (c ushr 16) and 0xFF
            val g255 = (c ushr 8) and 0xFF
            val b255 = c and 0xFF
            val gInt = (0.30 * r255 + 0.59 * g255 + 0.11 * b255).toInt().coerceIn(0, 255)
            lumHist[gInt]++
            buckets[((r255 / 32) shl 6) or ((g255 / 32) shl 3) or (b255 / 32)]++
        }

        if (opaqueCount == 0) {
            return GlyphExtractionResult(FloatArray(count))
        }

        val coverage = opaqueCount.toFloat() / count
        val cornerClearCount = (if (((pixels[0] ushr 24) and 0xFF) <= 90) 1 else 0) +
            (if (((pixels[SAMPLE_SIZE - 1] ushr 24) and 0xFF) <= 90) 1 else 0) +
            (if (((pixels[(SAMPLE_SIZE - 1) * SAMPLE_SIZE] ushr 24) and 0xFF) <= 90) 1 else 0) +
            (if (((pixels[count - 1] ushr 24) and 0xFF) <= 90) 1 else 0)
        val hasTransparentMargins = cornerClearCount >= 3 || coverage < 0.90f

        val lumP10 = percentileUnitFromHist256(lumHist, opaqueCount, 0.10f)
        val lumP92 = percentileUnitFromHist256(lumHist, opaqueCount, 0.92f)
        var richBuckets = 0
        val bucketMin = max(4, opaqueCount / 160)
        for (b in buckets) {
            if (b >= bucketMin) richBuckets++
        }

        if (hasTransparentMargins && (lumP92 - lumP10) < 0.14f && richBuckets <= 3) {
            return extractMonochromeAlphaResultFromPixels(pixels, contrast, invertGlyph)
        }

        return extractGlyphResultFromPixels(
            pixels = pixels,
            w = SAMPLE_SIZE,
            h = SAMPLE_SIZE,
            contrast = contrast,
            invertGlyph = invertGlyph,
            isAdaptiveForeground = false,
        )
    }

    private fun extractMonochromeAlphaResultFromPixels(
        pixels: IntArray,
        contrast: Float,
        invertGlyph: Boolean,
    ): GlyphExtractionResult {
        val rawAlpha = FloatArray(pixels.size) { i -> ((pixels[i] ushr 24) and 0xFF) / 255f }
        val normalized = applyTonalContrast(rawAlpha, contrast, isContinuousScene = false)
        val oriented = if (invertGlyph) invertActiveRegion(normalized, SAMPLE_SIZE, SAMPLE_SIZE) else normalized
        return GlyphExtractionResult(mask = oriented, isContinuousScene = false)
    }

    internal fun extractGlyphResult(
        drawable: Drawable,
        contrast: Float,
        invertGlyph: Boolean = false,
    ): GlyphExtractionResult {
        // 1. Prefer official Android 13+ AdaptiveIconDrawable monochrome layer when it is a true single-ink alpha layer
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && drawable is AdaptiveIconDrawable) {
            val mono = drawable.monochrome
            if (mono != null) {
                val bmp = renderAdaptiveLayerToBitmap(mono, SAMPLE_SIZE, insetFraction = 0.0f)
                val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
                try {
                    bmp.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
                } finally {
                    bmp.recycle()
                }
                if (isValidMonochromeLayer(pixels)) {
                    val rawMask = stripThinOuterFrameBorder(
                        FloatArray(pixels.size) { i -> ((pixels[i] ushr 24) and 0xFF) / 255f },
                        SAMPLE_SIZE,
                        SAMPLE_SIZE,
                    )
                    val isTonalMono = hasIntentionalAlphaShading(rawMask, SAMPLE_SIZE, SAMPLE_SIZE)
                    if (isTonalMono) {
                        val strippedPlate = stripUniformTranslucentMonoPlate(rawMask, SAMPLE_SIZE, SAMPLE_SIZE)
                        if (strippedPlate != null) {
                            var cleanFlat = promoteUniformSemiTransparentComponents(strippedPlate, SAMPLE_SIZE, SAMPLE_SIZE)
                            cleanFlat = thickenUltraThinMonochromeMask(cleanFlat, SAMPLE_SIZE, SAMPLE_SIZE)
                            val normalizedFlat = applyTonalContrast(cleanFlat, contrast, isContinuousScene = false)
                            val orientedFlat = if (invertGlyph) invertActiveRegion(normalizedFlat, SAMPLE_SIZE, SAMPLE_SIZE) else normalizedFlat
                            return GlyphExtractionResult(mask = orientedFlat, isContinuousScene = false)
                        }
                        val activeSilhouette = FloatArray(rawMask.size) { ((rawMask[it] - 0.06f) / 0.14f).coerceIn(0f, 1f) }
                        val liftedMask = FloatArray(rawMask.size) { i ->
                            val a = rawMask[i]
                            if (a <= 0.06f) {
                                0f
                            } else {
                                val ramp = smoothstep(0.06f, 0.14f, a)
                                ((0.38f + 0.62f * a.pow(0.75f)) * ramp).coerceIn(0f, 1f)
                            }
                        }
                        val normalized = applyTonalContrast(liftedMask, contrast, isContinuousScene = true)
                        val oriented = if (invertGlyph) invertActiveRegion(normalized, SAMPLE_SIZE, SAMPLE_SIZE) else normalized
                        return GlyphExtractionResult(
                            mask = oriented,
                            isContinuousScene = false,
                            activeAreaMask = activeSilhouette,
                            isTonalSubject = true,
                        )
                    }
                    val promotedFlat = promoteUniformSemiTransparentComponents(rawMask, SAMPLE_SIZE, SAMPLE_SIZE)
                    val fgLayer = drawable.foreground
                    val fgPixels = if (fgLayer != null) {
                        val fgBmp = renderAdaptiveLayerToBitmap(fgLayer, SAMPLE_SIZE, insetFraction = 0.0f)
                        IntArray(SAMPLE_SIZE * SAMPLE_SIZE).also { arr ->
                            try {
                                fgBmp.getPixels(arr, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
                            } finally {
                                fgBmp.recycle()
                            }
                        }
                    } else {
                        null
                    }
                    var flatMask = thickenUltraThinMonochromeMask(promotedFlat, SAMPLE_SIZE, SAMPLE_SIZE)
                    var flatSilhouetteDestroysFg = false
                    if (fgPixels != null && !hasEnclosedTransparentHole(flatMask, SAMPLE_SIZE, SAMPLE_SIZE)) {
                        if (isFlatSilhouetteDestroyingDetailedForeground(flatMask, fgPixels, SAMPLE_SIZE, SAMPLE_SIZE)) {
                            flatSilhouetteDestroysFg = true
                        } else {
                            flatMask = carveMissingForegroundCutoutsFromMono(flatMask, fgPixels, SAMPLE_SIZE, SAMPLE_SIZE)
                        }
                    }
                    if (!flatSilhouetteDestroysFg) {
                        val normalized = applyTonalContrast(flatMask, contrast, isContinuousScene = false)
                        val oriented = if (invertGlyph) invertActiveRegion(normalized, SAMPLE_SIZE, SAMPLE_SIZE) else normalized
                        return GlyphExtractionResult(mask = oriented, isContinuousScene = false)
                    }
                }
            }
        }

        // 2. Check AdaptiveIconDrawable foreground layer alone (when genuinely isolated on transparency)
        if (drawable is AdaptiveIconDrawable && drawable.foreground != null) {
            val adaptiveInset = AdaptiveIconDrawable.getExtraInsetFraction()
            val fgBmp = renderAdaptiveLayerToBitmap(drawable.foreground, SAMPLE_SIZE, insetFraction = adaptiveInset)
            val fgPixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
            try {
                fgBmp.getPixels(fgPixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
            } finally {
                fgBmp.recycle()
            }

            if (isIsolatedAdaptiveForeground(fgPixels, SAMPLE_SIZE, SAMPLE_SIZE)) {
                val fgResult = extractGlyphResultFromPixels(
                    pixels = fgPixels,
                    w = SAMPLE_SIZE,
                    h = SAMPLE_SIZE,
                    contrast = contrast,
                    invertGlyph = invertGlyph,
                    isAdaptiveForeground = true,
                )
                if (hasMeaningfulSignal(fgResult.mask)) {
                    return fgResult.copy(usedIsolatedForeground = true)
                }
            }

            // Full-bleed or fragmented foreground: composite background + foreground without launcher mask
            val composedBmp = renderUnmaskedAdaptiveIcon(drawable, SAMPLE_SIZE)
            val composedPixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
            try {
                composedBmp.getPixels(composedPixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
            } finally {
                composedBmp.recycle()
            }
            return extractGlyphResultFromPixels(
                pixels = composedPixels,
                w = SAMPLE_SIZE,
                h = SAMPLE_SIZE,
                contrast = contrast,
                invertGlyph = invertGlyph,
                isAdaptiveForeground = false,
            )
        }

        // 3. Fallback: non-adaptive drawable bitmap
        val fullBmp = renderDrawableToBitmap(drawable, SAMPLE_SIZE)
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        try {
            fullBmp.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        } finally {
            fullBmp.recycle()
        }
        return extractGlyphResultFromPixels(
            pixels = pixels,
            w = SAMPLE_SIZE,
            h = SAMPLE_SIZE,
            contrast = contrast,
            invertGlyph = invertGlyph,
            isAdaptiveForeground = false,
        )
    }

    /**
     * Draws [drawable] onto a software [Canvas] safely across threads, handling `HARDWARE`-backed
     * bitmaps and malformed third-party drawables without mutating shared bounds concurrently.
     */
    internal fun drawDrawableSafely(
        drawable: Drawable,
        canvas: Canvas,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        if (right <= left || bottom <= top) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is BitmapDrawable) {
            val srcBmp = drawable.bitmap
            if (srcBmp != null && !srcBmp.isRecycled && srcBmp.config == Bitmap.Config.HARDWARE) {
                val swBmp = srcBmp.copy(Bitmap.Config.ARGB_8888, false)
                if (swBmp != null) {
                    try {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                        canvas.drawBitmap(swBmp, null, Rect(left, top, right, bottom), paint)
                    } finally {
                        swBmp.recycle()
                    }
                    return
                }
            }
        }
        val state = drawable.constantState
        try {
            if (state != null) {
                val copy = state.newDrawable().mutate()
                copy.setBounds(left, top, right, bottom)
                copy.draw(canvas)
            } else {
                synchronized(drawable) {
                    val copy = drawable.mutate()
                    copy.setBounds(left, top, right, bottom)
                    copy.draw(canvas)
                }
            }
        } catch (_: Throwable) {
            // Unwrap wrapped HARDWARE BitmapDrawable if direct software Canvas draw threw.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && drawable is DrawableWrapper) {
                drawable.drawable?.let { inner ->
                    drawDrawableSafely(inner, canvas, left, top, right, bottom)
                }
            }
        }
    }

    internal fun renderAdaptiveLayerToBitmap(
        layer: Drawable,
        size: Int,
        insetFraction: Float = AdaptiveIconDrawable.getExtraInsetFraction(),
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val inset = (-size * insetFraction).roundToInt()
        drawDrawableSafely(layer, canvas, inset, inset, size - inset, size - inset)
        return bmp
    }

    internal fun renderUnmaskedAdaptiveIcon(
        drawable: AdaptiveIconDrawable,
        size: Int,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val inset = (-size * AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
        drawable.background?.let { bg ->
            drawDrawableSafely(bg, canvas, inset, inset, size - inset, size - inset)
        }
        drawable.foreground?.let { fg ->
            drawDrawableSafely(fg, canvas, inset, inset, size - inset, size - inset)
        }
        return bmp
    }

    internal fun renderDrawableToBitmap(drawable: Drawable, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawDrawableSafely(drawable, canvas, 0, 0, size, size)
        return bmp
    }

    private fun isIsolatedAdaptiveForeground(pixels: IntArray, w: Int, h: Int): Boolean {
        val margin = 4
        var borderSamples = 0
        var borderOpaque = 0
        var opaqueCount = 0
        val cx = w / 2f
        val cy = h / 2f
        val circleRadiusSq = (min(w, h) * 0.5f) * (min(w, h) * 0.5f)
        var circleTotal = 0
        var circleOpaque = 0

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val c = pixels[rowOff + x]
                val a = (c ushr 24) and 0xFF
                val isBorder = x < margin || x >= w - margin || y < margin || y >= h - margin
                if (isBorder) {
                    borderSamples++
                    if (a > 40) borderOpaque++
                }
                if (a > 110) {
                    opaqueCount++
                }
                val dx = x + 0.5f - cx
                val dy = y + 0.5f - cy
                if (dx * dx + dy * dy <= circleRadiusSq) {
                    circleTotal++
                    if (a > 40) circleOpaque++
                }
            }
        }

        val borderOpaqueRatio = if (borderSamples > 0) borderOpaque.toFloat() / borderSamples else 1f
        val opaqueCoverage = opaqueCount.toFloat() / pixels.size
        if (borderOpaqueRatio >= 0.18f || opaqueCoverage !in 0.004f..0.72f) {
            return false
        }

        // Complex foregrounds filling <60% of the safe circle depend on their background layer,
        // so retry with full background + foreground composited.
        val circleFillRatio = if (circleTotal > 0) circleOpaque.toFloat() / circleTotal else 0f
        if (circleFillRatio < 0.60f && detectIconComplexity(pixels, w, h)) {
            return false
        }
        return true
    }

    /**
     * Rejects broken developer `<monochrome>` assets that actually point to an opaque
     * multi-color icon plate (which would turn into a solid square if only alpha is read).
     */
    internal fun isValidMonochromeLayer(pixels: IntArray): Boolean {
        var opaqueCount = 0
        val interiorLumHist = IntArray(256)
        var interiorCount = 0
        for (c in pixels) {
            val a = (c ushr 24) and 0xFF
            if (a > 110) opaqueCount++
            if (a > 180) {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val gInt = (0.30f * r + 0.59f * g + 0.11f * b).roundToInt().coerceIn(0, 255)
                interiorLumHist[gInt]++
                interiorCount++
            }
        }
        val coverage = opaqueCount.toFloat() / pixels.size
        if (coverage !in 0.004f..0.95f) return false
        if (coverage > 0.18f && interiorCount >= 64) {
            val lumP02 = percentileUnitFromHist256(interiorLumHist, interiorCount, 0.02f)
            val lumP98 = percentileUnitFromHist256(interiorLumHist, interiorCount, 0.98f)
            if (lumP98 - lumP02 > 0.20f) {
                return false
            }
        }
        return true
    }

    private data class RgbF(val r: Float, val g: Float, val b: Float)

    private data class PlateRimGradient(
        val top: RgbF,
        val bottom: RgbF,
        val left: RgbF,
        val right: RgbF,
        val topY: Float,
        val bottomY: Float,
        val leftX: Float,
        val rightX: Float,
    ) {
        fun sampleR(x: Int, y: Int): Float {
            val vt = ((y - topY) / max(1f, bottomY - topY)).coerceIn(-0.18f, 1.18f)
            val ut = ((x - leftX) / max(1f, rightX - leftX)).coerceIn(-0.18f, 1.18f)
            return (top.r + vt * (bottom.r - top.r) + (ut - 0.5f) * (right.r - left.r)).coerceIn(0f, 1f)
        }

        fun sampleG(x: Int, y: Int): Float {
            val vt = ((y - topY) / max(1f, bottomY - topY)).coerceIn(-0.18f, 1.18f)
            val ut = ((x - leftX) / max(1f, rightX - leftX)).coerceIn(-0.18f, 1.18f)
            return (top.g + vt * (bottom.g - top.g) + (ut - 0.5f) * (right.g - left.g)).coerceIn(0f, 1f)
        }

        fun sampleB(x: Int, y: Int): Float {
            val vt = ((y - topY) / max(1f, bottomY - topY)).coerceIn(-0.18f, 1.18f)
            val ut = ((x - leftX) / max(1f, rightX - leftX)).coerceIn(-0.18f, 1.18f)
            return (top.b + vt * (bottom.b - top.b) + (ut - 0.5f) * (right.b - left.b)).coerceIn(0f, 1f)
        }
    }

    private data class DominantGrayStats(
        val globalDominantGray: Int,
        val perimeterDominantGray: Int,
        val perimeterDominance: Float,
    )

    /**
     * Icon complexity detector combining luminance gradient density and quantized color spread.
     * Evaluates a 50x50 sample using L1 neighbor gradient density (>30% above step 10)
     * and 8x8x8 quantized 512-bucket RGB color occupancy (>34 non-empty buckets).
     */
    internal fun detectIconComplexity(pixels: IntArray, w: Int, h: Int): Boolean {
        if (w <= 1 || h <= 1 || pixels.isEmpty()) return false
        val grid = COMPLEXITY_SAMPLE_GRID
        val sample = IntArray(grid * grid)
        for (sy in 0 until grid) {
            val srcY = ((sy * h) / grid).coerceIn(0, h - 1)
            val rowOff = srcY * w
            val outOff = sy * grid
            for (sx in 0 until grid) {
                val srcX = ((sx * w) / grid).coerceIn(0, w - 1)
                sample[outOff + sx] = pixels[rowOff + srcX]
            }
        }
        val nonEmptyBuckets = countNonEmptyColorBuckets(sample)
        if (nonEmptyBuckets <= 12) return false
        return nonEmptyBuckets > COMPLEXITY_COLOR_BUCKET_THRESHOLD || hasHighGradientRatio(sample, grid)
    }

    private fun hasHighGradientRatio(sample: IntArray, grid: Int): Boolean {
        var complexPixels = 0
        var validPairs = 0
        for (y in 0 until grid - 1) {
            val rowOff = y * grid
            val nextRowOff = (y + 1) * grid
            for (x in 0 until grid - 1) {
                val c = sample[rowOff + x]
                val a = (c ushr 24) and 0xFF
                if (a <= 110) continue
                val right = sample[rowOff + x + 1]
                val down = sample[nextRowOff + x]
                if (((right ushr 24) and 0xFF) <= 110 || ((down ushr 24) and 0xFF) <= 110) continue

                validPairs++
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val rr = (right ushr 16) and 0xFF
                val gr = (right ushr 8) and 0xFF
                val br = right and 0xFF

                val rd = (down ushr 16) and 0xFF
                val gd = (down ushr 8) and 0xFF
                val bd = down and 0xFF

                val diffRight = abs(r - rr) + abs(g - gr) + abs(b - br)
                val diffDown = abs(r - rd) + abs(g - gd) + abs(b - bd)
                if (diffRight + diffDown > COMPLEXITY_GRADIENT_STEP) {
                    complexPixels++
                }
            }
        }
        if (validPairs < 25) return false
        return complexPixels > validPairs * COMPLEXITY_GRADIENT_RATIO
    }

    private fun countNonEmptyColorBuckets(sample: IntArray): Int {
        val buckets = IntArray(512)
        for (c in sample) {
            if (((c ushr 24) and 0xFF) <= 110) continue
            val rBin = ((c ushr 16) and 0xFF) / 32
            val gBin = ((c ushr 8) and 0xFF) / 32
            val bBin = (c and 0xFF) / 32
            buckets[(rBin shl 6) or (gBin shl 3) or bBin]++
        }
        var nonEmptyBuckets = 0
        for (count in buckets) {
            if (count > 0) nonEmptyBuckets++
        }
        return nonEmptyBuckets
    }

    /**
     * Unified monochrome and tonal icon extraction pipeline with glossy outer-rim stripping.
     */
    internal fun extractGlyphMaskFromPixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        contrast: Float,
        invertGlyph: Boolean = false,
        isAdaptiveForeground: Boolean = false,
    ): FloatArray = extractGlyphResultFromPixels(
        pixels = pixels,
        w = w,
        h = h,
        contrast = contrast,
        invertGlyph = invertGlyph,
        isAdaptiveForeground = isAdaptiveForeground,
    ).mask

    internal fun extractGlyphResultFromPixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        contrast: Float,
        invertGlyph: Boolean = false,
        isAdaptiveForeground: Boolean = false,
    ): GlyphExtractionResult {
        if (w <= 0 || h <= 0 || pixels.size < w * h) {
            return GlyphExtractionResult(FloatArray(0))
        }
        val count = w * h
        val alpha = FloatArray(count)
        val rArr = FloatArray(count)
        val gArr = FloatArray(count)
        val bArr = FloatArray(count)
        val lum = FloatArray(count)
        val gray255 = IntArray(count)

        var opaqueCount = 0
        var boxMinX = w
        var boxMinY = h
        var boxMaxX = -1
        var boxMaxY = -1
        val opaqueLumHist = IntArray(256)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val c = pixels[i]
                val a255 = (c ushr 24) and 0xFF
                val r255 = (c ushr 16) and 0xFF
                val g255 = (c ushr 8) and 0xFF
                val b255 = c and 0xFF
                val a = a255 / 255f
                val r = r255 / 255f
                val g = g255 / 255f
                val b = b255 / 255f
                // Rec.601 luminance weights: 0.30*R + 0.59*G + 0.11*B
                val gInt = (0.30 * r255 + 0.59 * g255 + 0.11 * b255).toInt().coerceIn(0, 255)
                alpha[i] = a
                rArr[i] = r
                gArr[i] = g
                bArr[i] = b
                gray255[i] = gInt
                lum[i] = gInt / 255f
                if (a255 > 110) {
                    opaqueCount++
                    opaqueLumHist[gInt]++
                    if (x < boxMinX) boxMinX = x
                    if (x > boxMaxX) boxMaxX = x
                    if (y < boxMinY) boxMinY = y
                    if (y > boxMaxY) boxMaxY = y
                }
            }
        }

        if (opaqueCount == 0 || boxMaxX < boxMinX || boxMaxY < boxMinY) {
            return GlyphExtractionResult(FloatArray(count))
        }

        val coverage = opaqueCount.toFloat() / count
        val boxW = (boxMaxX - boxMinX + 1).coerceAtLeast(1)
        val boxH = (boxMaxY - boxMinY + 1).coerceAtLeast(1)
        val boxFillRatio = opaqueCount.toFloat() / (boxW * boxH)

        // 1. Alpha shape classification without premature erosion so full-bleed icons never shrink into boxes
        val distToClear = computeDistanceToClear(alpha, w, h)
        val cornerClearCount = (if (alpha[0] <= 0.35f) 1 else 0) +
            (if (alpha[w - 1] <= 0.35f) 1 else 0) +
            (if (alpha[(h - 1) * w] <= 0.35f) 1 else 0) +
            (if (alpha[count - 1] <= 0.35f) 1 else 0)
        val hasTransparentMargins = cornerClearCount >= 3 || coverage < 0.90f
        val isPlateShape = (coverage > 0.32f && boxFillRatio > 0.60f) ||
            (!isAdaptiveForeground && boxFillRatio > 0.58f)

        val safeMask = if (!isPlateShape && isAdaptiveForeground) {
            val safeRadius = min(w, h) * 0.495f
            val centerX = w / 2f
            val centerY = h / 2f
            FloatArray(count) { i ->
                val x = i % w
                val y = i / w
                val dx = x + 0.5f - centerX
                val dy = y + 0.5f - centerY
                val distCenter = sqrt(dx * dx + dy * dy)
                alpha[i] * ((safeRadius - distCenter) / 3f).coerceIn(0f, 1f)
            }
        } else {
            alpha
        }

        // 2. Isolated foreground glyph on transparency
        if (!isPlateShape) {
            val fgComplex = detectIconComplexity(pixels, w, h)
            val lumP10 = percentileUnitFromHist256(opaqueLumHist, opaqueCount, 0.10f)
            val lumP50 = percentileUnitFromHist256(opaqueLumHist, opaqueCount, 0.50f)
            val lumP92 = percentileUnitFromHist256(opaqueLumHist, opaqueCount, 0.92f)
            if ((lumP92 - lumP10 < 0.24f) || (coverage < 0.14f)) {
                val isTonalAlpha = hasIntentionalAlphaShading(safeMask, w, h)
                if (isTonalAlpha) {
                    val activeSilhouette = FloatArray(count) { ((safeMask[it] - 0.06f) / 0.14f).coerceIn(0f, 1f) }
                    val normalized = applyTonalContrast(safeMask, contrast, isContinuousScene = true)
                    val finalMask = if (invertGlyph) invertActiveRegion(normalized, w, h) else normalized
                    return GlyphExtractionResult(
                        mask = finalMask,
                        isContinuousScene = false,
                        activeAreaMask = activeSilhouette,
                        isTonalSubject = true,
                    )
                }
                val promoted = promoteUniformSemiTransparentComponents(safeMask, w, h)
                val normalized = applyTonalContrast(promoted, contrast, isContinuousScene = false)
                val finalMask = if (invertGlyph) invertActiveRegion(normalized, w, h) else normalized
                return GlyphExtractionResult(finalMask, isContinuousScene = false)
            }

            val fgLumBins = IntArray(16)
            var opaqueSolidCount = 0
            var smoothShadedCount = 0
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    val i = rowOff + x
                    if (safeMask[i] > 0.85f) {
                        opaqueSolidCount++
                        val l = lum[i]
                        val bin = (l * 15f).roundToInt().coerceIn(0, 15)
                        fgLumBins[bin]++
                        val dR = if (x + 1 < w && safeMask[i + 1] > 0.85f) abs(l - lum[i + 1]) else 0f
                        val dD = if (y + 1 < h && safeMask[i + w] > 0.85f) abs(l - lum[i + w]) else 0f
                        val step = max(dR, dD)
                        if (step in 0.004f..0.09f) {
                            smoothShadedCount++
                        }
                    }
                }
            }
            val minTonalBinCount = max(6, opaqueSolidCount / 100)
            var tonalSpreadBins = 0
            for (bCount in fgLumBins) if (bCount >= minTonalBinCount) tonalSpreadBins++
            val smoothShadedRatio = if (opaqueSolidCount > 0) smoothShadedCount.toFloat() / opaqueSolidCount else 0f
            val isSculpted3dGlyph = opaqueSolidCount >= 64 &&
                tonalSpreadBins >= 7 &&
                smoothShadedRatio >= 0.14f &&
                lumP92 - lumP10 > 0.34f &&
                lumP50 in 0.24f..0.78f

            if (fgComplex || isSculpted3dGlyph) {
                val isPhotoCardInMargins = fgComplex && coverage >= 0.36f && boxFillRatio > 0.66f
                if (isPhotoCardInMargins) {
                    val sceneMask = applyQuadraticToneCurve(
                        gray255 = gray255,
                        alpha = alpha,
                        activeWeight = safeMask,
                        isComplex = true,
                        invertGlyph = invertGlyph,
                    )
                    return GlyphExtractionResult(
                        mask = applyTonalContrast(sceneMask, contrast, isContinuousScene = true),
                        isContinuousScene = true,
                        activeAreaMask = safeMask,
                    )
                }
                if (!invertGlyph && isSculpted3dGlyph && boxFillRatio >= 0.58f) {
                    val containerMask = BooleanArray(count) { safeMask[it] > 0.5f }
                    extractWhiteEmblemOnGlossyContainer(
                        containerMask = containerMask,
                        rArr = rArr,
                        gArr = gArr,
                        bArr = bArr,
                        lum = lum,
                        w = w,
                        h = h,
                    )?.let { emblemMask ->
                        return GlyphExtractionResult(
                            mask = applyTonalContrast(emblemMask, contrast, isContinuousScene = false),
                            isContinuousScene = false,
                            isTonalSubject = false,
                        )
                    }
                }
                // Isolated complex/gradient logo or sculpted 3D object on transparency (e.g. Phone, Settings, Gallery, Camera):
                // foreground bounds are already known from alpha; preserve smooth 3D tonal sculpting or solid interior & crisp dark cutouts.

                val darkCut = FloatArray(count)
                val lumCut = (lumP50 - 0.18f).coerceIn(0.14f, 0.55f)
                for (i in 0 until count) {
                    val iw = safeMask[i]
                    if (iw <= 0.02f) continue
                    val tone = if (isSculpted3dGlyph) {
                        val rel = ((lum[i] - lumP10) / max(0.20f, lumP92 - lumP10)).coerceIn(0f, 1f)
                        (0.22f + 0.78f * rel).coerceIn(0f, 1f)
                    } else {
                        val isDarkDetail = lumP92 - lumP10 > 0.34f && lum[i] < lumCut && lumP50 > 0.42f
                        if (isDarkDetail) {
                            0.12f
                        } else {
                            val rel = ((lum[i] - lumP10) / max(0.20f, lumP92 - lumP10)).coerceIn(0f, 1f)
                            (0.68f + 0.32f * rel).coerceIn(0f, 1f)
                        }
                    }
                    darkCut[i] = (if (invertGlyph) 1f - tone else tone) * iw
                }
                val activeSilhouette = if (isSculpted3dGlyph) {
                    FloatArray(count) { ((safeMask[it] - 0.52f) / 0.26f).coerceIn(0f, 1f) }
                } else {
                    safeMask
                }
                return GlyphExtractionResult(
                    mask = applyTonalContrast(darkCut, contrast, isContinuousScene = isSculpted3dGlyph),
                    isContinuousScene = false,
                    activeAreaMask = activeSilhouette,
                    isTonalSubject = isSculpted3dGlyph,
                )
            }

            // Flat multi-tone isolated foreground (e.g., bright emblem on bag or multi-color open vector icon)
            val hasBrightCutout = lumP92 > 0.86f && lumP50 < 0.72f
            val hasDarkCutout = lumP10 < 0.22f && lumP50 > 0.45f
            val bodyLumHist = IntArray(256)
            var bodyCount = 0
            if (hasBrightCutout && boxFillRatio > 0.54f) {
                for (i in 0 until count) {
                    if (safeMask[i] > 0.45f && lum[i] <= 0.82f) {
                        bodyLumHist[gray255[i].coerceIn(0, 255)]++
                        bodyCount++
                    }
                }
            }
            val isUniformBody = bodyCount >= 16 &&
                (percentileUnitFromHist256(bodyLumHist, bodyCount, 0.85f) -
                    percentileUnitFromHist256(bodyLumHist, bodyCount, 0.15f)) <= 0.16f
            val isDarkRectangularContainer = hasBrightCutout && boxFillRatio > 0.74f && lumP50 < 0.54f && lumP10 < 0.42f && isUniformBody
            val isFilledContainerBody = hasBrightCutout && boxFillRatio > 0.54f && isUniformBody
            val enclosedCutouts = if (!isDarkRectangularContainer && !isFilledContainerBody) {
                detectEnclosedInternalCutoutsBranch2(lum, safeMask, distToClear, lumP50, w, h)
            } else {
                null
            }
            val detailMask = FloatArray(count)
            val span = max(0.20f, lumP92 - lumP10)

            for (i in 0 until count) {
                val iw = safeMask[i]
                if (iw <= 0.02f) {
                    detailMask[i] = 0f
                    continue
                }
                val tone = when {
                    isDarkRectangularContainer -> {
                        val lumFloor = max(lumP10 + 0.16f, min(lumP50 + 0.08f, lumP10 + 0.22f))
                        val rel = ((lum[i] - lumFloor) / max(0.20f, lumP92 - lumP10)).coerceIn(0f, 1f)
                        if (rel <= 0.05f) 0f else (0.55f + 0.45f * rel).coerceIn(0f, 1f)
                    }
                    isFilledContainerBody -> {
                        val isHighlight = lum[i] > lumP50 + 0.14f
                        val rimEdge = max(4.2f, min(w, h) * 0.015f)
                        val body = if (distToClear[i] <= rimEdge) 0.94f else 0.62f
                        if (isHighlight) 1.0f else body
                    }
                    enclosedCutouts != null && enclosedCutouts[i] -> 0f
                    hasBrightCutout -> {
                        // Open two-tone symbol (e.g. white + dark-blue arcs/arms): keep every opaque stroke solid
                        val rel = ((lum[i] - lumP10) / span).coerceIn(0f, 1f)
                        max(0.88f, 0.88f + 0.12f * rel)
                    }
                    hasDarkCutout -> {
                        val isShadow = lum[i] < lumP50 - 0.14f
                        if (isShadow) 0.12f else max(0.80f, 0.64f + 0.36f * ((lum[i] - lumP10) / span).coerceIn(0f, 1f))
                    }
                    else -> {
                        val rel = ((lum[i] - lumP10) / span).coerceIn(0f, 1f)
                        max(0.82f, 0.82f + 0.18f * rel)
                    }
                }
                val oriented = if (invertGlyph) 1f - tone else tone
                detailMask[i] = oriented * iw
            }
            return GlyphExtractionResult(
                mask = applyTonalContrast(detailMask, contrast, isContinuousScene = true),
                isContinuousScene = false,
                activeAreaMask = safeMask,
            )
        }

        // 3. Plate / full-bleed icons: check complexity on full foreground before deciding between plate strip vs tone curve
        val isComplex = detectIconComplexity(pixels, w, h)
        val rimStripPx = if (hasTransparentMargins) {
            max(6, (min(boxW, boxH) * 0.06f).roundToInt())
        } else {
            2
        }
        val strippedWeight = FloatArray(count) { i ->
            ((distToClear[i] - rimStripPx) / 3f).coerceIn(0f, 1f) * alpha[i]
        }

        val rimResult = sampleErodedPlateRim(
            rArr = rArr,
            gArr = gArr,
            bArr = bArr,
            alpha = alpha,
            distToClear = distToClear,
            erodePx = rimStripPx,
            hasTransparentMargins = hasTransparentMargins,
            w = w,
            h = h,
            boxMinX = boxMinX,
            boxMinY = boxMinY,
            boxMaxX = boxMaxX,
            boxMaxY = boxMaxY,
        )

        // Precompute crisp pixelwise chroma-boosted luminance (no spatial blur / no halo)
        val percepLum = FloatArray(count) { i ->
            val maxRgb = max(rArr[i], max(gArr[i], bArr[i]))
            (0.65f * lum[i] + 0.35f * maxRgb).coerceIn(0f, 1f)
        }

        // 3a. Coherent solid or smooth gradient plate subtraction for symbol logos (works even >34 RGB buckets)
        var routeBranch3aToSceneFallback = false
        if (rimResult != null && rimResult.rimMad < 0.085f && rimResult.rimNoise < 0.032f) {
            val plateDiff = FloatArray(count)
            var interiorPixels = 0
            var activePixels = 0
            var strongContrastPixels = 0
            val fgLumHist = IntArray(256)
            val fgLumBins = IntArray(16)
            var fgCount = 0
            var fgLumSum = 0.0

            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    val i = rowOff + x
                    val sw = strippedWeight[i]
                    if (sw <= 0f) continue
                    val bgR = rimResult.gradient.sampleR(x, y)
                    val bgG = rimResult.gradient.sampleG(x, y)
                    val bgB = rimResult.gradient.sampleB(x, y)
                    val bgLum = 0.30f * bgR + 0.59f * bgG + 0.11f * bgB
                    val dr = rArr[i] - bgR
                    val dg = gArr[i] - bgG
                    val db = bArr[i] - bgB
                    val rgbDist = sqrt(dr * dr + dg * dg + db * db) / 1.732f
                    val lumDiff = abs(lum[i] - bgLum)
                    val score = max(rgbDist * 1.45f, lumDiff * 1.50f)
                    val raw = ((score - 0.11f) / 0.19f).coerceIn(0f, 1f)
                    plateDiff[i] = raw
                    if (sw > 0.5f) {
                        interiorPixels++
                        if (raw > 0.30f) activePixels++
                        if (raw > 0.65f) strongContrastPixels++
                        if (raw > 0.52f) {
                            val pLum = percepLum[i]
                            fgLumHist[(pLum * 255f).roundToInt().coerceIn(0, 255)]++
                            fgLumBins[(pLum * 15f).roundToInt().coerceIn(0, 15)]++
                            fgLumSum += pLum
                            fgCount++
                        }
                    }
                }
            }

            val activeRatio = if (interiorPixels > 0) activePixels.toFloat() / interiorPixels else 0f
            if (activeRatio in 0.015f..0.68f) {
                var richFgBuckets = 0
                var fgLumSpreadBins = 0
                var fgP10 = 0f
                var fgP90 = 0f
                if (activeRatio > 0.08f && fgCount > 24) {
                    fgP10 = percentileUnitFromHist256(fgLumHist, fgCount, 0.10f)
                    fgP90 = percentileUnitFromHist256(fgLumHist, fgCount, 0.90f)
                    val fgBuckets = IntArray(512)
                    for (idx in 0 until count) {
                        if (strippedWeight[idx] > 0.5f && plateDiff[idx] > 0.45f) {
                            val c = pixels[idx]
                            val rB = ((c ushr 16) and 0xFF) / 32
                            val gB = ((c ushr 8) and 0xFF) / 32
                            val bB = (c and 0xFF) / 32
                            fgBuckets[(rB shl 6) or (gB shl 3) or bB]++
                        }
                    }
                    for (bCount in fgBuckets) {
                        if (bCount >= 4) richFgBuckets++
                    }
                    val minFgLumBin = max(6, fgCount / 100)
                    for (bCount in fgLumBins) {
                        if (bCount >= minFgLumBin) fgLumSpreadBins++
                    }
                }

                // Route non-SVG illustrated scenes (textured landscape, multi-object toy collage, etc.)
                // to the continuous scene pipeline rather than shredding them as flat cutouts.
                val hasRichColorOrTone = richFgBuckets > 18 || fgLumSpreadBins >= 7
                if (hasRichColorOrTone) {
                    val fgComponents = countForegroundComponents(plateDiff, strippedWeight, w, h, interiorPixels)
                    val isCollageScene = fgComponents >= 7
                    var isPainterly = false
                    var isNoisyBackdrop = false
                    val isTexturedScene = if (!isCollageScene && isComplex) {
                        val cues = computeForegroundSceneCues(pixels, plateDiff, strippedWeight, w, h)
                        fun rgbSpan(a: RgbF, b: RgbF): Float {
                            val dr = a.r - b.r
                            val dg = a.g - b.g
                            val db = a.b - b.b
                            return sqrt(dr * dr + dg * dg + db * db) / 1.732f
                        }
                        val rimGradientSpan = max(
                            rgbSpan(rimResult.gradient.top, rimResult.gradient.bottom),
                            rgbSpan(rimResult.gradient.left, rimResult.gradient.right),
                        )
                        val fgMeanLum = if (fgCount > 0) (fgLumSum / fgCount).toFloat() else 1f
                        isPainterly = rimGradientSpan >= 0.14f && richFgBuckets > 24 && fgMeanLum < 0.68f
                        isNoisyBackdrop = rimResult.rimNoise >= 0.012f && cues.fgHighFreqRatio >= 0.16f
                        rimResult.rimMad >= 0.016f ||
                            rimResult.rimNoise >= 0.009f ||
                            cues.softEdgeHazeRatio >= 0.24f ||
                            cues.fgHighFreqRatio >= 0.16f ||
                            isPainterly
                    } else {
                        false
                    }
                    if ((isCollageScene && activeRatio >= 0.12f) ||
                        (isPainterly && activeRatio >= 0.16f) ||
                        (isNoisyBackdrop && activeRatio >= 0.08f) ||
                        (isTexturedScene && activeRatio >= 0.24f)
                    ) {
                        routeBranch3aToSceneFallback = true
                    }
                }

                if (!routeBranch3aToSceneFallback) {
                    val enclosedLight = if (activeRatio >= 0.34f && !invertGlyph && interiorPixels > 0) {
                        detectEnclosedPlateEmblems(
                            plateDiff = plateDiff,
                            percepLum = percepLum,
                            rArr = rArr,
                            gArr = gArr,
                            bArr = bArr,
                            strippedWeight = strippedWeight,
                            w = w,
                            h = h,
                            interiorPixels = interiorPixels,
                        )
                    } else {
                        null
                    }

                    val extracted = FloatArray(count)
                    if (enclosedLight != null) {
                        for (i in 0 until count) {
                            val sw = strippedWeight[i]
                            if (sw <= 0f) continue
                            val v = if (enclosedLight[i]) 1.0f else 0f
                            extracted[i] = v * sw
                        }
                        return GlyphExtractionResult(
                            mask = applyTonalContrast(extracted, contrast, isContinuousScene = false),
                            isContinuousScene = false,
                        )
                    }
                    var plateLumSum = 0f
                    var plateLumCount = 0
                    for (i in 0 until count) {
                        if (strippedWeight[i] > 0.5f && plateDiff[i] <= 0.22f) {
                            plateLumSum += percepLum[i]
                            plateLumCount++
                        }
                    }
                    val avgPlateLum = if (plateLumCount > 0) plateLumSum / plateLumCount else 0.5f
                    val isEnclosedDarkCavity = if (plateLumCount > 0 && avgPlateLum >= 0.20f) {
                        detectEnclosedDarkCavities(
                            percepLum = percepLum,
                            fgDiff = plateDiff,
                            strippedWeight = strippedWeight,
                            outsideThreshold = 0.24f,
                            avgPlateLum = avgPlateLum,
                            interiorPixels = interiorPixels,
                            w = w,
                            h = h,
                        )
                    } else {
                        null
                    }

                    val fgToneMod = FloatArray(count) { 1f }
                    var isTonalSubject = false
                    if (activeRatio > 0.11f && fgCount > 24 && fgP90 - fgP10 > 0.28f) {
                        val cues = computeForegroundSceneCues(pixels, plateDiff, strippedWeight, w, h)
                        val strongRatio = if (activePixels > 0) strongContrastPixels.toFloat() / activePixels else 0f
                        val isLightPlateCavity = isEnclosedDarkCavity != null && avgPlateLum > 0.78f
                        isTonalSubject = (richFgBuckets > 20 || fgLumSpreadBins >= 7) &&
                            strongRatio >= 0.48f &&
                            !isLightPlateCavity &&
                            cues.softEdgeHazeRatio < 0.26f

                        if (isTonalSubject && !invertGlyph && activeRatio in 0.11f..0.68f) {
                            val containerMask = buildEnclosedContainerMaskFromPlateDiff(
                                plateDiff = plateDiff,
                                strippedWeight = strippedWeight,
                                w = w,
                                h = h,
                            )
                            extractWhiteEmblemOnGlossyContainer(
                                containerMask = containerMask,
                                rArr = rArr,
                                gArr = gArr,
                                bArr = bArr,
                                lum = lum,
                                w = w,
                                h = h,
                            )?.let { emblemMask ->
                                return GlyphExtractionResult(
                                    mask = applyTonalContrast(emblemMask, contrast, isContinuousScene = false),
                                    isContinuousScene = false,
                                    isTonalSubject = false,
                                )
                            }
                        }

                        // Suppress decorative background swooshes/halos (e.g. Contacts diagonal crescent glow)
                        // when a crisp bright core sits on a wide smoothly-sloping backdrop haze.
                        var hiCoreCount = 0
                        if (!isTonalSubject && cues.softEdgeHazeRatio >= 0.26f) {
                            for (i in 0 until count) {
                                if (strippedWeight[i] > 0.5f && plateDiff[i] >= 0.88f && percepLum[i] >= 0.84f) {
                                    hiCoreCount++
                                }
                            }
                        }
                        val hasAmbientGlowSwoosh = !isTonalSubject &&
                            cues.softEdgeHazeRatio >= 0.26f &&
                            hiCoreCount >= max(24, (activePixels * 0.10f).toInt())

                        val fgSpan = max(0.20f, fgP90 - fgP10)
                        val floorTone = if (isTonalSubject) 0.28f else 0.68f
                        for (i in 0 until count) {
                            if (isEnclosedDarkCavity != null && isEnclosedDarkCavity[i]) {
                                fgToneMod[i] = 0.06f
                            } else if (hasAmbientGlowSwoosh && plateDiff[i] < 0.82f && percepLum[i] < 0.82f) {
                                fgToneMod[i] = 0f
                            } else if (plateDiff[i] > 0.1f) {
                                val rel = ((percepLum[i] - fgP10) / fgSpan).coerceIn(0f, 1f)
                                val shaped = rel * rel * 0.58f + rel * 0.42f
                                fgToneMod[i] = (floorTone + (1f - floorTone) * shaped).coerceIn(0f, 1f)
                            }
                        }
                    } else if (isEnclosedDarkCavity != null) {
                        for (i in 0 until count) {
                            if (isEnclosedDarkCavity[i]) fgToneMod[i] = 0.06f
                        }
                    }

                    val compactCutouts = if (!isTonalSubject && isEnclosedDarkCavity == null) {
                        detectCompactEnclosedContrastCutouts(percepLum, plateDiff, strippedWeight, w, h)
                    } else {
                        null
                    }

                    val plateSilhouette = if (isTonalSubject) FloatArray(count) else null
                    for (i in 0 until count) {
                        val sw = strippedWeight[i]
                        if (sw <= 0f) continue
                        val isCavity = (isEnclosedDarkCavity != null && isEnclosedDarkCavity[i]) ||
                            (compactCutouts != null && compactCutouts[i])
                        val v = if (!isTonalSubject && !isCavity) {
                            min(plateDiff[i], fgToneMod[i]).coerceIn(0f, 1f)
                        } else if (compactCutouts != null && compactCutouts[i]) {
                            0.06f
                        } else {
                            (plateDiff[i] * fgToneMod[i]).coerceIn(0f, 1f)
                        }
                        val oriented = if (invertGlyph) 1f - v else v
                        extracted[i] = oriented * sw
                        if (plateSilhouette != null) {
                            plateSilhouette[i] = ((plateDiff[i] - 0.34f) / 0.16f).coerceIn(0f, 1f) * sw
                        }
                    }
                    return GlyphExtractionResult(
                        mask = applyTonalContrast(extracted, contrast, isContinuousScene = isTonalSubject),
                        isContinuousScene = false,
                        activeAreaMask = plateSilhouette,
                        isTonalSubject = isTonalSubject,
                    )
                }
            }
        }

        // 3b. Edge-seeded 2-region simple plate removal (keeps split 2-color vector plates crisp,
        // while routing multi-quadrant / busy non-SVG game boards cleanly into Photo 2 framed fallback)
        val multiRegionResult = if (routeBranch3aToSceneFallback) {
            MultiRegionPlateResult(routeToSceneFallback = true)
        } else {
            extractMultiRegionPlateForeground(
                rArr = rArr,
                gArr = gArr,
                bArr = bArr,
                alpha = alpha,
                distToClear = distToClear,
                strippedWeight = strippedWeight,
                erodePx = rimStripPx,
                hasTransparentMargins = hasTransparentMargins,
                w = w,
                h = h,
                invertGlyph = invertGlyph,
            )
        }
        multiRegionResult.foreground?.let { extracted ->
            return GlyphExtractionResult(
                mask = applyTonalContrast(extracted, contrast, isContinuousScene = false),
                isContinuousScene = false,
                activeAreaMask = alpha,
            )
        }

        // 3c. Uncomplex split-color / dual-tone plates fallback (folded gray + quadratic mapping)
        if (!isComplex && !multiRegionResult.routeToSceneFallback && (rimResult == null || rimResult.rimNoise < 0.022f)) {
            val grayStats = computeDominantGrayStats(
                gray255 = gray255,
                interiorWeight = strippedWeight,
                distToClear = distToClear,
                erodePx = rimStripPx,
                hasTransparentMargins = hasTransparentMargins,
                w = w,
                boxMinX = boxMinX,
                boxMinY = boxMinY,
                boxMaxX = boxMaxX,
                boxMaxY = boxMaxY,
            )
            val dominantGray = if (grayStats.perimeterDominance >= 0.40f) {
                grayStats.perimeterDominantGray
            } else {
                grayStats.globalDominantGray
            }
            val rawOffset = 255 - dominantGray
            val foldedArr = IntArray(count)
            val interiorFoldedHist = IntArray(256)
            var interiorFoldedCount = 0

            for (i in 0 until count) {
                if (strippedWeight[i] <= 0.1f) {
                    foldedArr[i] = 255
                    continue
                }
                val fLum = foldGray(gray255[i], rawOffset).coerceIn(0, 255)
                foldedArr[i] = fLum
                if (strippedWeight[i] > 0.5f) {
                    interiorFoldedHist[fLum]++
                    interiorFoldedCount++
                }
            }

            if (interiorFoldedCount > 0) {
                val minFolded = percentileFromHist(interiorFoldedHist, interiorFoldedCount, 0.01f)
                    .coerceIn(0, QUADRATIC_UPPER_GRAY - 2)
                val denom = (QUADRATIC_UPPER_SQ - minFolded * minFolded).coerceAtLeast(1).toFloat()
                val k = 210.0f / denom

                val rawMask = FloatArray(count)
                var activeCount = 0
                var interiorCount = 0
                for (i in 0 until count) {
                    val sw = strippedWeight[i]
                    if (sw <= 0f) continue
                    val folded = foldedArr[i]
                    val mappedAlpha = if (folded >= QUADRATIC_UPPER_GRAY) {
                        255
                    } else {
                        (((folded * folded - QUADRATIC_UPPER_SQ).toFloat() * k).toInt() + 255).coerceIn(45, 255)
                    }
                    val vRaw = ((255 - mappedAlpha) / 210.0f).coerceIn(0f, 1f)
                    val vClean = if (vRaw < 0.065f) 0f else vRaw
                    val v = if (invertGlyph) 1f - vClean else vClean
                    rawMask[i] = v * sw
                    if (sw > 0.5f) {
                        interiorCount++
                        if (vClean > 0.30f) activeCount++
                    }
                }

                val activeRatio = if (interiorCount > 0) activeCount.toFloat() / interiorCount else 0f
                if (activeRatio <= 0.54f || invertGlyph) {
                    return GlyphExtractionResult(
                        mask = applyTonalContrast(rawMask, contrast, isContinuousScene = false),
                        isContinuousScene = false,
                    )
                }
            }
        }

        // 4. Dense complex game / photo scenes (no blur, pixelwise quadratic tone curve)
        val sceneMask = applyQuadraticToneCurve(
            gray255 = gray255,
            alpha = alpha,
            activeWeight = alpha,
            isComplex = isComplex || (rimResult != null && rimResult.rimNoise >= 0.022f),
            invertGlyph = invertGlyph,
        )

        return GlyphExtractionResult(
            mask = applyTonalContrast(sceneMask, contrast, isContinuousScene = true),
            isContinuousScene = true,
            activeAreaMask = alpha,
        )
    }

    /**
     * Pixelwise quadratic tone curve mapping foreground luminance to high-contrast monochrome ink:
     * computes dominant 8-level luma bin over alpha>110, avoids shifting brightness on complex
     * scenes so sky/stars stay crisply separated, folds brightness via `foldGray` on simple icons,
     * and applies the quadratic curve to `[45..255]`.
     */
    private fun applyQuadraticToneCurve(
        gray255: IntArray,
        alpha: FloatArray,
        activeWeight: FloatArray,
        isComplex: Boolean,
        invertGlyph: Boolean,
    ): FloatArray {
        val count = gray255.size
        val hist = IntArray(32)
        var opaqueSamples = 0
        for (i in 0 until count) {
            if (alpha[i] > 110f / 255f && activeWeight[i] > 0.4f) {
                val bin = (gray255[i] / 8).coerceIn(0, 31)
                hist[bin]++
                opaqueSamples++
            }
        }
        var bestBin = 0
        for (b in 1 until 32) {
            if (hist[b] > hist[bestBin]) bestBin = b
        }
        val dominantGray = if (opaqueSamples > 0) (bestBin + 1) * 8 - 1 else 128

        var offset = if (isComplex) 0 else 255 - dominantGray
        if (!isComplex && dominantGray < 120 && offset > 80) {
            offset = 0
        }

        val folded = IntArray(count)
        val foldedOpaqueHist = IntArray(256)
        var foldedOpaqueCount = 0
        for (i in 0 until count) {
            if (alpha[i] <= 0.01f) {
                folded[i] = 0
                continue
            }
            val f = foldGray(gray255[i], offset).coerceIn(0, 255)
            folded[i] = f
            if (alpha[i] > 110f / 255f && activeWeight[i] > 0.4f) {
                foldedOpaqueHist[f]++
                foldedOpaqueCount++
            }
        }
        if (foldedOpaqueCount == 0) return FloatArray(count)

        val minFolded = percentileFromHist(foldedOpaqueHist, foldedOpaqueCount, 0.005f)
        val useQuadratic = minFolded < QUADRATIC_UPPER_GRAY
        val denom = (QUADRATIC_UPPER_SQ - minFolded * minFolded).coerceAtLeast(1).toFloat()
        val k = 210.0f / denom

        val out = FloatArray(count)
        for (i in 0 until count) {
            val aw = activeWeight[i]
            if (aw <= 0.01f) continue
            val mappedAlpha = if (useQuadratic) {
                val f = folded[i]
                if (f >= QUADRATIC_UPPER_GRAY) {
                    255f
                } else {
                    (((f * f - QUADRATIC_UPPER_SQ).toFloat() * k) + 255f).coerceIn(45f, 255f)
                }
            } else {
                255f
            }
            val v = ((mappedAlpha - 38f) / 217f).coerceIn(0f, 1f)
            val oriented = if (invertGlyph) 1f - v else v
            out[i] = oriented * aw
        }
        return out
    }

    /** Folds brightness values past 255 back down so contrast distance is preserved. */
    private fun foldGray(gray: Int, offset: Int): Int {
        val sum = gray + offset
        return if (sum > 255) 510 - sum else sum
    }

    private fun computeDominantGrayStats(
        gray255: IntArray,
        interiorWeight: FloatArray,
        distToClear: FloatArray,
        erodePx: Int,
        hasTransparentMargins: Boolean,
        w: Int,
        boxMinX: Int,
        boxMinY: Int,
        boxMaxX: Int,
        boxMaxY: Int,
    ): DominantGrayStats {
        val globalHist = IntArray(32)
        val perimHist = IntArray(32)
        var perimTotal = 0

        val boxW = (boxMaxX - boxMinX + 1).coerceAtLeast(1)
        val boxH = (boxMaxY - boxMinY + 1).coerceAtLeast(1)
        val ringMin = erodePx + 1f
        val ringMax = erodePx + 9f
        val insetX = max(4, (boxW * 0.14f).roundToInt())
        val insetY = max(4, (boxH * 0.14f).roundToInt())

        for (i in gray255.indices) {
            if (interiorWeight[i] <= 0.5f) continue
            val bin = (gray255[i] / 8).coerceIn(0, 31)
            globalHist[bin]++

            val inPerim = if (hasTransparentMargins) {
                distToClear[i] in ringMin..ringMax
            } else {
                val x = i % w
                val y = i / w
                x < boxMinX + insetX || x > boxMaxX - insetX ||
                    y < boxMinY + insetY || y > boxMaxY - insetY
            }
            if (inPerim) {
                perimHist[bin]++
                perimTotal++
            }
        }

        var bestGlobal = 0
        for (b in 1 until 32) {
            if (globalHist[b] > globalHist[bestGlobal]) bestGlobal = b
        }

        var bestPerim = bestGlobal
        if (perimTotal > 0) {
            bestPerim = 0
            for (b in 1 until 32) {
                if (perimHist[b] > perimHist[bestPerim]) bestPerim = b
            }
        }

        val perimDominance = if (perimTotal > 0) perimHist[bestPerim].toFloat() / perimTotal else 0f
        return DominantGrayStats(
            globalDominantGray = (bestGlobal + 1) * 8 - 1,
            perimeterDominantGray = (bestPerim + 1) * 8 - 1,
            perimeterDominance = perimDominance,
        )
    }

    internal fun computeDistanceToClear(alpha: FloatArray, w: Int, h: Int): FloatArray {
        val maxDist = (w + h).toFloat()
        val dist = FloatArray(w * h)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                dist[i] = when {
                    alpha[i] <= 0.35f -> 0f
                    x == 0 || y == 0 || x == w - 1 || y == h - 1 -> 1f
                    else -> maxDist
                }
            }
        }
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val i = rowOff + x
                if (dist[i] == 0f) continue
                var d = dist[i]
                d = min(d, dist[i - 1] + 1f)
                d = min(d, dist[i - w] + 1f)
                d = min(d, dist[i - w - 1] + 1.414f)
                d = min(d, dist[i - w + 1] + 1.414f)
                dist[i] = d
            }
        }
        for (y in h - 2 downTo 1) {
            val rowOff = y * w
            for (x in w - 2 downTo 1) {
                val i = rowOff + x
                if (dist[i] == 0f) continue
                var d = dist[i]
                d = min(d, dist[i + 1] + 1f)
                d = min(d, dist[i + w] + 1f)
                d = min(d, dist[i + w + 1] + 1.414f)
                d = min(d, dist[i + w - 1] + 1.414f)
                dist[i] = d
            }
        }
        return dist
    }

    private data class RimSampleResult(
        val gradient: PlateRimGradient,
        val rimMad: Float,
        val rimNoise: Float,
    )

    private fun sampleErodedPlateRim(
        rArr: FloatArray,
        gArr: FloatArray,
        bArr: FloatArray,
        alpha: FloatArray,
        distToClear: FloatArray,
        erodePx: Int,
        hasTransparentMargins: Boolean,
        w: Int,
        h: Int,
        boxMinX: Int,
        boxMinY: Int,
        boxMaxX: Int,
        boxMaxY: Int,
    ): RimSampleResult? {
        val boxW = max(1, boxMaxX - boxMinX + 1)
        val boxH = max(1, boxMaxY - boxMinY + 1)
        val cx = (boxMinX + boxMaxX) / 2f
        val cy = (boxMinY + boxMaxY) / 2f
        val rimMin = if (hasTransparentMargins) erodePx + 1f else erodePx + 2f
        val rimMax = if (hasTransparentMargins) erodePx + 7f else erodePx + 10f

        val topR = ArrayList<Float>()
        val topG = ArrayList<Float>()
        val topB = ArrayList<Float>()
        var topYSum = 0f
        val botR = ArrayList<Float>()
        val botG = ArrayList<Float>()
        val botB = ArrayList<Float>()
        var botYSum = 0f
        val leftR = ArrayList<Float>()
        val leftG = ArrayList<Float>()
        val leftB = ArrayList<Float>()
        var leftXSum = 0f
        val rightR = ArrayList<Float>()
        val rightG = ArrayList<Float>()
        val rightB = ArrayList<Float>()
        var rightXSum = 0f
        val allRimIndices = ArrayList<Int>()

        for (y in boxMinY..boxMaxY) {
            val rowOff = y * w
            for (x in boxMinX..boxMaxX) {
                val i = rowOff + x
                if (alpha[i] <= 0.7f) continue
                val d = distToClear[i]
                if (d < rimMin || d > rimMax) continue
                allRimIndices.add(i)
                if (y < cy - boxH * 0.14f) {
                    topR.add(rArr[i])
                    topG.add(gArr[i])
                    topB.add(bArr[i])
                    topYSum += y
                } else if (y > cy + boxH * 0.14f) {
                    botR.add(rArr[i])
                    botG.add(gArr[i])
                    botB.add(bArr[i])
                    botYSum += y
                }
                if (x < cx - boxW * 0.14f) {
                    leftR.add(rArr[i])
                    leftG.add(gArr[i])
                    leftB.add(bArr[i])
                    leftXSum += x
                } else if (x > cx + boxW * 0.14f) {
                    rightR.add(rArr[i])
                    rightG.add(gArr[i])
                    rightB.add(bArr[i])
                    rightXSum += x
                }
            }
        }

        if (allRimIndices.isEmpty()) return null
        val top = medianRgb(topR, topG, topB)
        val bottom = medianRgb(botR, botG, botB)
        val left = medianRgb(leftR, leftG, leftB)
        val right = medianRgb(rightR, rightG, rightB)
        val valid = listOfNotNull(top, bottom, left, right)
        if (valid.isEmpty()) return null

        val fallback = RgbF(
            r = valid.map { it.r }.average().toFloat(),
            g = valid.map { it.g }.average().toFloat(),
            b = valid.map { it.b }.average().toFloat(),
        )
        val topY = if (topR.isNotEmpty()) topYSum / topR.size else boxMinY + boxH * 0.14f
        val bottomY = if (botR.isNotEmpty()) botYSum / botR.size else boxMaxY - boxH * 0.14f
        val leftX = if (leftR.isNotEmpty()) leftXSum / leftR.size else boxMinX + boxW * 0.14f
        val rightX = if (rightR.isNotEmpty()) rightXSum / rightR.size else boxMaxX - boxW * 0.14f

        val gradient = PlateRimGradient(
            top = top ?: fallback,
            bottom = bottom ?: fallback,
            left = left ?: fallback,
            right = right ?: fallback,
            topY = topY,
            bottomY = max(topY + 1f, bottomY),
            leftX = leftX,
            rightX = max(leftX + 1f, rightX),
        )

        var errSum = 0f
        var noiseSum = 0f
        var noiseCount = 0
        for (idx in allRimIndices) {
            val x = idx % w
            val y = idx / w
            val bgR = gradient.sampleR(x, y)
            val bgG = gradient.sampleG(x, y)
            val bgB = gradient.sampleB(x, y)
            errSum += (abs(rArr[idx] - bgR) + abs(gArr[idx] - bgG) + abs(bArr[idx] - bgB)) / 3f
            if (x + 1 < w && alpha[idx + 1] > 0.7f) {
                noiseSum += (abs(rArr[idx] - rArr[idx + 1]) + abs(gArr[idx] - gArr[idx + 1]) + abs(bArr[idx] - bArr[idx + 1])) / 3f
                noiseCount++
            }
        }
        val rimNoise = if (noiseCount > 0) noiseSum / noiseCount else 0f
        return RimSampleResult(gradient, errSum / allRimIndices.size, rimNoise)
    }

    private fun detectEnclosedPlateEmblems(
        plateDiff: FloatArray,
        percepLum: FloatArray,
        rArr: FloatArray,
        gArr: FloatArray,
        bArr: FloatArray,
        strippedWeight: FloatArray,
        w: Int,
        h: Int,
        interiorPixels: Int,
    ): BooleanArray? {
        val count = w * h
        val outside = BooleanArray(count)
        val queue = IntArray(count)
        var head = 0
        var tail = 0

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val isBorderSeed = strippedWeight[i] <= 0.1f || x == 0 || y == 0 || x == w - 1 || y == h - 1
                if (isBorderSeed && plateDiff[i] < 0.34f) {
                    outside[i] = true
                    queue[tail++] = i
                }
            }
        }

        while (head < tail) {
            val cur = queue[head++]
            val cx = cur % w
            val cy = cur / w
            if (cx > 0) {
                val n = cur - 1
                if (!outside[n] && plateDiff[n] < 0.34f) {
                    outside[n] = true
                    queue[tail++] = n
                }
            }
            if (cx + 1 < w) {
                val n = cur + 1
                if (!outside[n] && plateDiff[n] < 0.34f) {
                    outside[n] = true
                    queue[tail++] = n
                }
            }
            if (cy > 0) {
                val n = cur - w
                if (!outside[n] && plateDiff[n] < 0.34f) {
                    outside[n] = true
                    queue[tail++] = n
                }
            }
            if (cy + 1 < h) {
                val n = cur + w
                if (!outside[n] && plateDiff[n] < 0.34f) {
                    outside[n] = true
                    queue[tail++] = n
                }
            }
        }

        val enclosed = BooleanArray(count)
        var enclosedCount = 0
        var cardCount = 0
        var cardLumSum = 0f
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumRSq = 0.0
        var sumGSq = 0.0
        var sumBSq = 0.0
        for (i in 0 until count) {
            if (strippedWeight[i] <= 0.5f) continue
            if (!outside[i] && plateDiff[i] < 0.32f && percepLum[i] >= 0.70f) {
                enclosed[i] = true
                enclosedCount++
            } else if (plateDiff[i] > 0.35f) {
                cardCount++
                cardLumSum += percepLum[i]
                val cr = rArr[i].toDouble()
                val cg = gArr[i].toDouble()
                val cb = bArr[i].toDouble()
                sumR += cr
                sumG += cg
                sumB += cb
                sumRSq += cr * cr
                sumGSq += cg * cg
                sumBSq += cb * cb
            }
        }
        val enclosedRatio = enclosedCount.toFloat() / max(1, interiorPixels)
        val cardAvgLum = if (cardCount > 0) cardLumSum / cardCount else 1f
        val meanR = sumR / max(1, cardCount)
        val meanG = sumG / max(1, cardCount)
        val meanB = sumB / max(1, cardCount)
        val varR = (sumRSq / max(1, cardCount) - meanR * meanR).coerceAtLeast(0.0)
        val varG = (sumGSq / max(1, cardCount) - meanG * meanG).coerceAtLeast(0.0)
        val varB = (sumBSq / max(1, cardCount) - meanB * meanB).coerceAtLeast(0.0)
        val cardColorStd = sqrt((varR + varG + varB) / 3.0).toFloat()
        return if (enclosedRatio in 0.020f..0.28f && cardAvgLum < 0.52f && cardColorStd <= 0.16f) enclosed else null
    }

    private fun detectEnclosedDarkCavities(
        percepLum: FloatArray,
        fgDiff: FloatArray,
        strippedWeight: FloatArray,
        outsideThreshold: Float,
        avgPlateLum: Float,
        interiorPixels: Int,
        w: Int,
        h: Int,
    ): BooleanArray? {
        val count = w * h
        val isLightPlate = avgPlateLum > 0.78f
        val isSolidWall = if (isLightPlate) BooleanArray(count) else null
        if (!isLightPlate) {
            var lightCount = 0
            var darkCount = 0
            for (i in 0 until count) {
                if (strippedWeight[i] > 0.5f && fgDiff[i] > 0.35f) {
                    if (percepLum[i] > avgPlateLum + 0.14f) lightCount++
                    else if (percepLum[i] < avgPlateLum - 0.14f) darkCount++
                }
            }
            if (lightCount < 24 || darkCount < 24 ||
                lightCount <= interiorPixels * 0.004f ||
                darkCount <= interiorPixels * 0.002f
            ) {
                return null
            }
        } else {
            val isWallRaw = BooleanArray(count)
            for (i in 0 until count) {
                if (strippedWeight[i] > 0.5f && fgDiff[i] > 0.72f && percepLum[i] >= 0.69f) {
                    isWallRaw[i] = true
                }
            }
            var wallCount = 0
            var darkCoreCount = 0
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    val i = rowOff + x
                    if (y in 2 until h - 2 && x in 2 until w - 2 && isWallRaw[i]) {
                        var rawNbrs = 0
                        for (dy in -2..2) {
                            val nOff = (y + dy) * w + x
                            for (dx in -2..2) {
                                if (isWallRaw[nOff + dx]) rawNbrs++
                            }
                        }
                        if (rawNbrs >= 17) {
                            isSolidWall!![i] = true
                            wallCount++
                        }
                    }
                    if (strippedWeight[i] > 0.5f && fgDiff[i] > 0.35f && percepLum[i] <= 0.56f) {
                        darkCoreCount++
                    }
                }
            }
            if (wallCount < max(32, (interiorPixels * 0.03f).toInt()) ||
                darkCoreCount < max(48, (interiorPixels * 0.05f).toInt())
            ) {
                return null
            }
        }

        val reachable = BooleanArray(count)
        val q = IntArray(count)
        var hPtr = 0
        var tPtr = 0
        for (i in 0 until count) {
            if (strippedWeight[i] <= 0.1f || fgDiff[i] <= outsideThreshold) {
                reachable[i] = true
                q[tPtr++] = i
            }
        }
        val barrierLum = avgPlateLum + 0.12f
        fun canFlood(nb: Int): Boolean = if (isLightPlate) {
            isSolidWall?.get(nb) != true
        } else {
            percepLum[nb] <= barrierLum
        }

        while (hPtr < tPtr) {
            val cur = q[hPtr++]
            val cx = cur % w
            val cy = cur / w
            if (cx > 0 && !reachable[cur - 1] && canFlood(cur - 1)) {
                reachable[cur - 1] = true
                q[tPtr++] = cur - 1
            }
            if (cx + 1 < w && !reachable[cur + 1] && canFlood(cur + 1)) {
                reachable[cur + 1] = true
                q[tPtr++] = cur + 1
            }
            if (cy > 0 && !reachable[cur - w] && canFlood(cur - w)) {
                reachable[cur - w] = true
                q[tPtr++] = cur - w
            }
            if (cy + 1 < h && !reachable[cur + w] && canFlood(cur + w)) {
                reachable[cur + w] = true
                q[tPtr++] = cur + w
            }
        }

        val darkLimit = if (isLightPlate) 0.58f else avgPlateLum - 0.12f
        val enclosed = BooleanArray(count)
        var enclosedDarkCount = 0
        for (i in 0 until count) {
            if (!reachable[i] && fgDiff[i] > 0.30f && percepLum[i] < darkLimit) {
                enclosed[i] = true
                enclosedDarkCount++
            }
        }
        if (isLightPlate && enclosedDarkCount < max(48, (interiorPixels * 0.05f).toInt())) {
            return null
        }
        return enclosed
    }

    private data class ForegroundSceneCues(
        val softEdgeHazeRatio: Float,
        val fgHighFreqRatio: Float,
    )

    private fun countForegroundComponents(
        plateDiff: FloatArray,
        strippedWeight: FloatArray,
        w: Int,
        h: Int,
        interiorPixels: Int,
    ): Int {
        val count = w * h
        val visited = BooleanArray(count)
        val queue = IntArray(count)
        val minCompPixels = max(12, interiorPixels / 450)
        var components = 0

        for (i in 0 until count) {
            if (visited[i] || strippedWeight[i] <= 0.5f || plateDiff[i] <= 0.35f) continue
            visited[i] = true
            var head = 0
            var tail = 0
            queue[tail++] = i
            var sizePx = 0
            while (head < tail) {
                val cur = queue[head++]
                sizePx++
                val cx = cur % w
                val cy = cur / w
                fun push(nb: Int) {
                    if (!visited[nb] && strippedWeight[nb] > 0.5f && plateDiff[nb] > 0.35f) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
                if (cx > 0) push(cur - 1)
                if (cx + 1 < w) push(cur + 1)
                if (cy > 0) push(cur - w)
                if (cy + 1 < h) push(cur + w)
            }
            if (sizePx >= minCompPixels) components++
        }
        return components
    }

    private fun computeForegroundSceneCues(
        pixels: IntArray,
        plateDiff: FloatArray,
        strippedWeight: FloatArray,
        w: Int,
        h: Int,
    ): ForegroundSceneCues {
        var totalActive = 0
        var softHaze = 0
        var strongFg = 0
        var highFreq = 0

        for (y in 0 until h - 1) {
            val rowOff = y * w
            for (x in 0 until w - 1) {
                val i = rowOff + x
                if (strippedWeight[i] <= 0.5f) continue
                val d = plateDiff[i]
                if (d > 0.08f) {
                    totalActive++
                    if (d < 0.72f) softHaze++
                }
                if (d > 0.36f && strippedWeight[i + 1] > 0.5f && strippedWeight[i + w] > 0.5f) {
                    strongFg++
                    val c = pixels[i]
                    val cr = pixels[i + 1]
                    val cd = pixels[i + w]
                    val gradRight = abs(((c ushr 16) and 0xFF) - ((cr ushr 16) and 0xFF)) +
                        abs(((c ushr 8) and 0xFF) - ((cr ushr 8) and 0xFF)) +
                        abs((c and 0xFF) - (cr and 0xFF))
                    val gradDown = abs(((c ushr 16) and 0xFF) - ((cd ushr 16) and 0xFF)) +
                        abs(((c ushr 8) and 0xFF) - ((cd ushr 8) and 0xFF)) +
                        abs((c and 0xFF) - (cd and 0xFF))
                    if (gradRight + gradDown > 64) highFreq++
                }
            }
        }
        return ForegroundSceneCues(
            softEdgeHazeRatio = if (totalActive > 0) softHaze.toFloat() / totalActive else 0f,
            fgHighFreqRatio = if (strongFg > 0) highFreq.toFloat() / strongFg else 0f,
        )
    }

    private class MultiRegionPlateResult(
        val foreground: FloatArray? = null,
        val routeToSceneFallback: Boolean = false,
    )

    private fun extractMultiRegionPlateForeground(
        rArr: FloatArray,
        gArr: FloatArray,
        bArr: FloatArray,
        alpha: FloatArray,
        distToClear: FloatArray,
        strippedWeight: FloatArray,
        erodePx: Int,
        hasTransparentMargins: Boolean,
        w: Int,
        h: Int,
        invertGlyph: Boolean,
    ): MultiRegionPlateResult {
        val count = w * h
        val rimMin = if (hasTransparentMargins) erodePx + 1f else erodePx + 2f
        val rimMax = if (hasTransparentMargins) erodePx + 7f else erodePx + 10f

        val rimIndices = ArrayList<Int>(512)
        val isRimMask = BooleanArray(count)
        for (i in 0 until count) {
            if (alpha[i] > 0.70f && distToClear[i] in rimMin..rimMax) {
                rimIndices.add(i)
                isRimMask[i] = true
            }
        }
        if (rimIndices.size < 32) return MultiRegionPlateResult()

        val rimSteps = ArrayList<Float>(rimIndices.size * 2)
        for (idx in rimIndices) {
            val x = idx % w
            val y = idx / w
            if (x + 1 < w && isRimMask[idx + 1]) {
                val dr = rArr[idx] - rArr[idx + 1]
                val dg = gArr[idx] - gArr[idx + 1]
                val db = bArr[idx] - bArr[idx + 1]
                rimSteps.add(sqrt(dr * dr + dg * dg + db * db) / 1.732f)
            }
            if (y + 1 < h && isRimMask[idx + w]) {
                val dr = rArr[idx] - rArr[idx + w]
                val dg = gArr[idx] - gArr[idx + w]
                val db = bArr[idx] - bArr[idx + w]
                rimSteps.add(sqrt(dr * dr + dg * dg + db * db) / 1.732f)
            }
        }
        if (rimSteps.size < 16) return MultiRegionPlateResult()
        rimSteps.sort()
        val p50RimStep = rimSteps[(rimSteps.size * 0.50f).toInt()]
        val p75RimStep = rimSteps[(rimSteps.size * 0.75f).toInt()]
        if (p50RimStep > 0.024f || p75RimStep > 0.048f) return MultiRegionPlateResult()

        // Greedy color clustering of the perimeter ring (handles 1-tone, split-2, and 4-quadrant plates)
        data class ColorCluster(var sumR: Float, var sumG: Float, var sumB: Float, var n: Int) {
            val r: Float get() = sumR / n
            val g: Float get() = sumG / n
            val b: Float get() = sumB / n
        }
        val clusters = ArrayList<ColorCluster>(8)
        val clusterTolSq = 0.14f * 0.14f
        for (idx in rimIndices) {
            val cr = rArr[idx]
            val cg = gArr[idx]
            val cb = bArr[idx]
            var matched: ColorCluster? = null
            var bestDist = Float.MAX_VALUE
            for (cl in clusters) {
                val dr = cr - cl.r
                val dg = cg - cl.g
                val db = cb - cl.b
                val dSq = dr * dr + dg * dg + db * db
                if (dSq <= clusterTolSq && dSq < bestDist) {
                    bestDist = dSq
                    matched = cl
                }
            }
            if (matched != null) {
                matched.sumR += cr
                matched.sumG += cg
                matched.sumB += cb
                matched.n++
            } else if (clusters.size < 12) {
                clusters.add(ColorCluster(cr, cg, cb, 1))
            }
        }

        val sortedClusters = clusters
            .filter { it.n >= max(4, rimIndices.size / 24) }
            .sortedByDescending { it.n }
            .take(6)
        if (sortedClusters.isEmpty()) return MultiRegionPlateResult()

        val top2Count = sortedClusters.take(2).sumOf { it.n }
        val top2Ratio = top2Count.toFloat() / rimIndices.size
        if (sortedClusters.size >= 3 && top2Ratio < 0.78f) {
            return MultiRegionPlateResult(routeToSceneFallback = true)
        }
        // Restrict plate-stripping here to 1-to-2 color plates holding simple symbols; 4-quadrant / complex scenes use framed fallback.
        val isStructuredPlate = top2Ratio >= 0.78f && p75RimStep < 0.032f
        if (!isStructuredPlate) return MultiRegionPlateResult()

        val bgClusters = if (sortedClusters.size >= 2 && sortedClusters[1].n >= rimIndices.size * 0.14f) {
            sortedClusters.take(2)
        } else {
            sortedClusters.take(1)
        }

        val isBg = BooleanArray(count)
        val bgClusterId = IntArray(count) { -1 }
        val seedR = FloatArray(count)
        val seedG = FloatArray(count)
        val seedB = FloatArray(count)
        val queue = IntArray(count)
        var head = 0
        var tail = 0

        for (idx in rimIndices) {
            val cr = rArr[idx]
            val cg = gArr[idx]
            val cb = bArr[idx]
            var bestClusterIdx = -1
            var bestSq = Float.MAX_VALUE
            for (cIdx in bgClusters.indices) {
                val cl = bgClusters[cIdx]
                val dr = cr - cl.r
                val dg = cg - cl.g
                val db = cb - cl.b
                val dSq = dr * dr + dg * dg + db * db
                if (dSq <= clusterTolSq && dSq < bestSq) {
                    bestSq = dSq
                    bestClusterIdx = cIdx
                }
            }
            if (bestClusterIdx >= 0) {
                val bestC = bgClusters[bestClusterIdx]
                isBg[idx] = true
                bgClusterId[idx] = bestClusterIdx
                seedR[idx] = bestC.r
                seedG[idx] = bestC.g
                seedB[idx] = bestC.b
                queue[tail++] = idx
            }
        }
        if (tail == 0) return MultiRegionPlateResult()

        val stepTol = 0.056f
        val seedDriftTol = 0.21f
        val clusterMatchTol = 0.11f

        while (head < tail) {
            val cur = queue[head++]
            val cx = cur % w
            val cy = cur / w
            val sr = seedR[cur]
            val sg = seedG[cur]
            val sb = seedB[cur]
            val cr = rArr[cur]
            val cg = gArr[cur]
            val cb = bArr[cur]

            fun tryVisit(nb: Int) {
                if (isBg[nb] || strippedWeight[nb] <= 0.02f) return
                val nr = rArr[nb]
                val ng = gArr[nb]
                val nbB = bArr[nb]
                val stepDist = sqrt(
                    (nr - cr) * (nr - cr) + (ng - cg) * (ng - cg) + (nbB - cb) * (nbB - cb),
                ) / 1.732f
                if (stepDist > stepTol) return

                val seedDist = sqrt(
                    (nr - sr) * (nr - sr) + (ng - sg) * (ng - sg) + (nbB - sb) * (nbB - sb),
                ) / 1.732f
                var matchedClusterIdx = -1
                if (seedDist > seedDriftTol) {
                    for (cIdx in bgClusters.indices) {
                        val cl = bgClusters[cIdx]
                        val cd = sqrt(
                            (nr - cl.r) * (nr - cl.r) + (ng - cl.g) * (ng - cl.g) + (nbB - cl.b) * (nbB - cl.b),
                        ) / 1.732f
                        if (cd <= clusterMatchTol) {
                            matchedClusterIdx = cIdx
                            break
                        }
                    }
                    if (matchedClusterIdx < 0) return
                }

                isBg[nb] = true
                if (matchedClusterIdx >= 0) {
                    bgClusterId[nb] = matchedClusterIdx
                    seedR[nb] = nr
                    seedG[nb] = ng
                    seedB[nb] = nbB
                } else {
                    bgClusterId[nb] = bgClusterId[cur]
                    seedR[nb] = sr
                    seedG[nb] = sg
                    seedB[nb] = sb
                }
                queue[tail++] = nb
            }

            if (cx > 0) tryVisit(cur - 1)
            if (cx + 1 < w) tryVisit(cur + 1)
            if (cy > 0) tryVisit(cur - w)
            if (cy + 1 < h) tryVisit(cur + w)
        }

        // Propagate local background cluster identity outward into non-background regions so each
        // foreground pixel is contrasted against the cluster surrounding its own half (fixes split plates).
        val nearestBgCluster = bgClusterId.copyOf()
        var nHead = 0
        var nTail = 0
        for (i in 0 until count) {
            if (isBg[i] && nearestBgCluster[i] >= 0) {
                queue[nTail++] = i
            }
        }
        while (nHead < nTail) {
            val cur = queue[nHead++]
            val cluster = nearestBgCluster[cur]
            val cx = cur % w
            val cy = cur / w
            fun pushNearest(nb: Int) {
                if (nearestBgCluster[nb] < 0 && strippedWeight[nb] > 0.02f) {
                    nearestBgCluster[nb] = cluster
                    queue[nTail++] = nb
                }
            }
            if (cx > 0) pushNearest(cur - 1)
            if (cx + 1 < w) pushNearest(cur + 1)
            if (cy > 0) pushNearest(cur - w)
            if (cy + 1 < h) pushNearest(cur + w)
        }

        // Propagate flooded background cluster match into enclosed pockets (e.g. counters in '4', '0', handles)
        // using the local half's surrounding background cluster when available.
        for (y in 2 until h - 2) {
            val rowOff = y * w
            for (x in 2 until w - 2) {
                val idx = rowOff + x
                if (isBg[idx] || strippedWeight[idx] <= 0.5f) continue
                val cr = rArr[idx]
                val cg = gArr[idx]
                val cb = bArr[idx]
                val localIdx = nearestBgCluster[idx]
                val minClusterDist = if (localIdx in bgClusters.indices) {
                    val cl = bgClusters[localIdx]
                    sqrt((cr - cl.r) * (cr - cl.r) + (cg - cl.g) * (cg - cl.g) + (cb - cl.b) * (cb - cl.b)) / 1.732f
                } else {
                    var best = Float.MAX_VALUE
                    for (cl in bgClusters) {
                        val d = sqrt((cr - cl.r) * (cr - cl.r) + (cg - cl.g) * (cg - cl.g) + (cb - cl.b) * (cb - cl.b)) / 1.732f
                        if (d < best) best = d
                    }
                    best
                }
                if (minClusterDist <= 0.085f) {
                    val dRight = abs(cr - rArr[idx + 1]) + abs(cg - gArr[idx + 1]) + abs(cb - bArr[idx + 1])
                    val dDown = abs(cr - rArr[idx + w]) + abs(cg - gArr[idx + w]) + abs(cb - bArr[idx + w])
                    if (dRight < 0.09f && dDown < 0.09f) {
                        isBg[idx] = true
                        if (localIdx >= 0) bgClusterId[idx] = localIdx
                    }
                }
            }
        }

        val rawScore = FloatArray(count)
        val rawBestDiff = FloatArray(count)

        for (i in 0 until count) {
            val sw = strippedWeight[i]
            if (sw <= 0.02f || isBg[i]) continue
            val cr = rArr[i]
            val cg = gArr[i]
            val cb = bArr[i]
            val lumC = 0.30f * cr + 0.59f * cg + 0.11f * cb

            val localClusterIdx = nearestBgCluster[i]
            val bestLumDiff = if (localClusterIdx in bgClusters.indices) {
                val cl = bgClusters[localClusterIdx]
                val clLum = 0.30f * cl.r + 0.59f * cl.g + 0.11f * cl.b
                val rgbDist = sqrt(
                    (cr - cl.r) * (cr - cl.r) + (cg - cl.g) * (cg - cl.g) + (cb - cl.b) * (cb - cl.b),
                ) / 1.732f
                val lDiff = abs(lumC - clLum)
                max(rgbDist * 1.40f, lDiff * 1.35f)
            } else {
                var minClusterDist = Float.MAX_VALUE
                var best = 0f
                for (cl in bgClusters) {
                    val clLum = 0.30f * cl.r + 0.59f * cl.g + 0.11f * cl.b
                    val rgbDist = sqrt(
                        (cr - cl.r) * (cr - cl.r) + (cg - cl.g) * (cg - cl.g) + (cb - cl.b) * (cb - cl.b),
                    ) / 1.732f
                    val lDiff = abs(lumC - clLum)
                    val dist = max(rgbDist * 1.40f, lDiff * 1.35f)
                    if (rgbDist < minClusterDist) {
                        minClusterDist = rgbDist
                        best = dist
                    }
                }
                best
            }
            rawBestDiff[i] = bestLumDiff
            rawScore[i] = ((bestLumDiff - 0.12f) / 0.22f).coerceIn(0f, 1f)
        }

        if (bgClusters.size == 2) {
            val c0 = bgClusters[0]
            val c1 = bgClusters[1]
            val vr = c1.r - c0.r
            val vg = c1.g - c0.g
            val vb = c1.b - c0.b
            val vLenSq = max(1e-4f, vr * vr + vg * vg + vb * vb)
            for (y in 4 until h - 4) {
                val rowOff = y * w
                for (x in 4 until w - 4) {
                    val idx = rowOff + x
                    if (rawScore[idx] <= 0f) continue
                    var sees0 = false
                    var sees1 = false
                    for (dy in -4..4) {
                        val nOff = (y + dy) * w + x
                        for (dx in -4..4) {
                            val cid = bgClusterId[nOff + dx]
                            if (cid == 0) sees0 = true else if (cid == 1) sees1 = true
                        }
                    }
                    if (sees0 && sees1) {
                        val r = rArr[idx]
                        val g = gArr[idx]
                        val b = bArr[idx]
                        val t = (((r - c0.r) * vr + (g - c0.g) * vg + (b - c0.b) * vb) / vLenSq).coerceIn(0f, 1f)
                        val sr = r - (c0.r + t * vr)
                        val sg = g - (c0.g + t * vg)
                        val sb = b - (c0.b + t * vb)
                        val segDist = sqrt(sr * sr + sg * sg + sb * sb) / 1.732f
                        if (segDist <= 0.11f) {
                            rawScore[idx] = 0f
                        }
                    }
                }
            }
        }

        var interiorCount = 0
        var fgCount = 0
        val fgContrastHist = IntArray(256)
        for (i in 0 until count) {
            if (strippedWeight[i] > 0.5f) {
                interiorCount++
                if (!isBg[i] && rawScore[i] > 0.30f) {
                    fgCount++
                    fgContrastHist[(rawBestDiff[i] * 255f).roundToInt().coerceIn(0, 255)]++
                }
            }
        }
        val fgRatio = if (interiorCount > 0) fgCount.toFloat() / interiorCount else 0f
        if (fgRatio !in 0.025f..0.46f || fgCount < 24) return MultiRegionPlateResult()

        // If foreground itself contains many distinct multi-color textures (e.g. dense illustrated scenes),
        // let the framed fallback preserve its crisp detail rather than shredding it to monochrome.
        val fgBuckets = IntArray(512)
        for (i in 0 until count) {
            if (strippedWeight[i] > 0.5f && rawScore[i] > 0.35f) {
                val rB = (rArr[i] * 7.99f).toInt().coerceIn(0, 7)
                val gB = (gArr[i] * 7.99f).toInt().coerceIn(0, 7)
                val bB = (bArr[i] * 7.99f).toInt().coerceIn(0, 7)
                fgBuckets[(rB shl 6) or (gB shl 3) or bB]++
            }
        }
        var richFgBuckets = 0
        for (bCount in fgBuckets) if (bCount >= 6) richFgBuckets++
        if (richFgBuckets > 22) return MultiRegionPlateResult(routeToSceneFallback = true)

        val medianFgContrast = percentileUnitFromHist256(fgContrastHist, fgCount, 0.50f)
        if (medianFgContrast < 0.22f) return MultiRegionPlateResult()

        val foreground = FloatArray(count) { i ->
            val sw = strippedWeight[i]
            if (sw <= 0f) {
                0f
            } else {
                val v = rawScore[i]
                (if (invertGlyph) 1f - v else v) * sw
            }
        }
        return MultiRegionPlateResult(foreground = foreground)
    }

    internal fun hasIntentionalAlphaShading(mask: FloatArray, w: Int, h: Int): Boolean {
        val count = w * h
        if (w <= 4 || h <= 4 || mask.size < count) return false
        var interiorCount = 0
        var solidInterior = 0
        var midInterior = 0
        val midValHist = IntArray(256)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val i = rowOff + x
                val v = mask[i]
                if (v > 0.12f &&
                    mask[i - 1] > 0.12f &&
                    mask[i + 1] > 0.12f &&
                    mask[i - w] > 0.12f &&
                    mask[i + w] > 0.12f
                ) {
                    interiorCount++
                    if (v >= 0.90f) {
                        solidInterior++
                    } else if (v in 0.24f..0.86f) {
                        midInterior++
                        midValHist[(v * 255f).roundToInt().coerceIn(0, 255)]++
                    }
                }
            }
        }
        if (interiorCount < 64 || solidInterior < 24 || midInterior < max(48, (interiorCount * 0.08f).toInt())) {
            return false
        }
        val midP50 = percentileUnitFromHist256(midValHist, midInterior, 0.50f)
        return midP50 >= 0.30f
    }

    private fun hasEnclosedTransparentHole(mask: FloatArray, w: Int, h: Int): Boolean {
        val count = w * h
        if (w <= 4 || h <= 4 || mask.size < count) return false
        val visited = BooleanArray(count)
        val q = IntArray(count)
        var head = 0
        var tail = 0
        for (x in 0 until w) {
            if (mask[x] <= 0.35f) {
                visited[x] = true; q[tail++] = x
            }
            val bot = (h - 1) * w + x
            if (!visited[bot] && mask[bot] <= 0.35f) {
                visited[bot] = true; q[tail++] = bot
            }
        }
        for (y in 1 until h - 1) {
            val left = y * w
            if (!visited[left] && mask[left] <= 0.35f) {
                visited[left] = true; q[tail++] = left
            }
            val right = y * w + w - 1
            if (!visited[right] && mask[right] <= 0.35f) {
                visited[right] = true; q[tail++] = right
            }
        }
        while (head < tail) {
            val cur = q[head++]
            val cx = cur % w
            val cy = cur / w
            if (cx > 0 && !visited[cur - 1] && mask[cur - 1] <= 0.35f) {
                visited[cur - 1] = true; q[tail++] = cur - 1
            }
            if (cx + 1 < w && !visited[cur + 1] && mask[cur + 1] <= 0.35f) {
                visited[cur + 1] = true; q[tail++] = cur + 1
            }
            if (cy > 0 && !visited[cur - w] && mask[cur - w] <= 0.35f) {
                visited[cur - w] = true; q[tail++] = cur - w
            }
            if (cy + 1 < h && !visited[cur + w] && mask[cur + w] <= 0.35f) {
                visited[cur + w] = true; q[tail++] = cur + w
            }
        }
        for (i in 0 until count) {
            if (visited[i] || mask[i] > 0.35f) continue
            visited[i] = true
            var cHead = 0
            var cTail = 0
            q[cTail++] = i
            while (cHead < cTail) {
                val cur = q[cHead++]
                val cx = cur % w
                val cy = cur / w
                if (cx > 0 && !visited[cur - 1] && mask[cur - 1] <= 0.35f) {
                    visited[cur - 1] = true; q[cTail++] = cur - 1
                }
                if (cx + 1 < w && !visited[cur + 1] && mask[cur + 1] <= 0.35f) {
                    visited[cur + 1] = true; q[cTail++] = cur + 1
                }
                if (cy > 0 && !visited[cur - w] && mask[cur - w] <= 0.35f) {
                    visited[cur - w] = true; q[cTail++] = cur - w
                }
                if (cy + 1 < h && !visited[cur + w] && mask[cur + w] <= 0.35f) {
                    visited[cur + w] = true; q[cTail++] = cur + w
                }
            }
            if (cTail >= 12) return true
        }
        return false
    }

    private fun carveMissingForegroundCutoutsFromMono(
        monoMask: FloatArray,
        fgPixels: IntArray,
        w: Int,
        h: Int,
    ): FloatArray {
        val count = w * h
        if (w <= 8 || h <= 8 || monoMask.size < count || fgPixels.size < count) return monoMask
        val distToClear = computeDistanceToClear(monoMask, w, h)
        val lum = FloatArray(count)
        val bodyLumHist = IntArray(256)
        var monoOpaque = 0
        for (i in 0 until count) {
            val c = fgPixels[i]
            val l = (0.30f * ((c ushr 16) and 0xFF) + 0.59f * ((c ushr 8) and 0xFF) + 0.11f * (c and 0xFF)) / 255f
            lum[i] = l
            if (monoMask[i] > 0.80f) {
                monoOpaque++
                bodyLumHist[(l * 255f).roundToInt().coerceIn(0, 255)]++
            }
        }
        if (monoOpaque < 64) return monoMask
        val lumP50 = percentileUnitFromHist256(bodyLumHist, monoOpaque, 0.50f)

        val minSize = max(12, monoOpaque / 400)
        val maxSize = (monoOpaque * 0.10f).toInt().coerceAtLeast(minSize)
        val visited = BooleanArray(count)
        val queue = IntArray(count)
        val comp = IntArray(count)
        var out: FloatArray? = null

        for (i in 0 until count) {
            if (visited[i] || monoMask[i] <= 0.80f || distToClear[i] < 4f) continue
            if (abs(lum[i] - lumP50) < 0.50f) continue
            visited[i] = true
            var head = 0
            var tail = 0
            var cLen = 0
            var touchesClear = false
            queue[tail++] = i
            while (head < tail) {
                val cur = queue[head++]
                comp[cLen++] = cur
                val cx = cur % w
                val cy = cur / w
                fun visit(nb: Int) {
                    if (monoMask[nb] <= 0.80f || distToClear[nb] < 3.5f) {
                        touchesClear = true
                        return
                    }
                    if (!visited[nb] && abs(lum[nb] - lumP50) >= 0.50f) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
                if (cx > 0) visit(cur - 1)
                if (cx + 1 < w) visit(cur + 1)
                if (cy > 0) visit(cur - w)
                if (cy + 1 < h) visit(cur + w)
            }
            if (!touchesClear && cLen in minSize..maxSize) {
                val target = out ?: monoMask.copyOf().also { out = it }
                for (k in 0 until cLen) target[comp[k]] = 0f
            }
        }
        return out ?: monoMask
    }

    internal fun isFlatSilhouetteDestroyingDetailedForeground(
        monoMask: FloatArray,
        fgPixels: IntArray,
        w: Int,
        h: Int,
    ): Boolean {
        val count = w * h
        if (w <= 8 || h <= 8 || monoMask.size < count || fgPixels.size < count) return false
        if (hasEnclosedTransparentHole(monoMask, w, h)) return false

        val visited = BooleanArray(count)
        val queue = IntArray(count)
        var monoComponentCount = 0
        for (i in 0 until count) {
            if (visited[i] || monoMask[i] <= 0.50f) continue
            visited[i] = true
            var head = 0
            var tail = 0
            queue[tail++] = i
            while (head < tail) {
                val cur = queue[head++]
                val cx = cur % w
                val cy = cur / w
                if (cx > 0) {
                    val nb = cur - 1
                    if (!visited[nb] && monoMask[nb] > 0.50f) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
                if (cx + 1 < w) {
                    val nb = cur + 1
                    if (!visited[nb] && monoMask[nb] > 0.50f) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
                if (cy > 0) {
                    val nb = cur - w
                    if (!visited[nb] && monoMask[nb] > 0.50f) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
                if (cy + 1 < h) {
                    val nb = cur + w
                    if (!visited[nb] && monoMask[nb] > 0.50f) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
            }
            if (tail >= 16) {
                monoComponentCount++
                if (monoComponentCount > 2) return false
            }
        }

        val distToClear = computeDistanceToClear(monoMask, w, h)
        val buckets = IntArray(512)
        val lumBins = IntArray(16)
        val lumHist = IntArray(256)
        val rArr = FloatArray(count)
        val gArr = FloatArray(count)
        val bArr = FloatArray(count)
        val isInterior = BooleanArray(count)
        var monoOpaque = 0

        for (i in 0 until count) {
            if (monoMask[i] > 0.80f && distToClear[i] > 4f) {
                isInterior[i] = true
                monoOpaque++
                val c = fgPixels[i]
                val r255 = (c ushr 16) and 0xFF
                val g255 = (c ushr 8) and 0xFF
                val b255 = c and 0xFF
                val r = r255 / 255f
                val g = g255 / 255f
                val b = b255 / 255f
                rArr[i] = r
                gArr[i] = g
                bArr[i] = b
                val l = (0.30f * r + 0.59f * g + 0.11f * b).coerceIn(0f, 1f)
                buckets[((r255 / 32) shl 6) or ((g255 / 32) shl 3) or (b255 / 32)]++
                lumBins[(l * 15f).roundToInt().coerceIn(0, 15)]++
                lumHist[(l * 255f).roundToInt().coerceIn(0, 255)]++
            }
        }
        if (monoOpaque < 2000) return false

        var fgRichBuckets = 0
        for (bCount in buckets) {
            if (bCount >= 6) fgRichBuckets++
        }
        if (fgRichBuckets < 22) return false

        val lumP10 = percentileUnitFromHist256(lumHist, monoOpaque, 0.10f)
        val lumP92 = percentileUnitFromHist256(lumHist, monoOpaque, 0.92f)
        if ((lumP92 - lumP10) < 0.34f) return false

        val minBinCount = max(6, monoOpaque / 100)
        var fgLumSpreadBins = 0
        for (bCount in lumBins) {
            if (bCount >= minBinCount) fgLumSpreadBins++
        }
        if (fgLumSpreadBins < 6) return false

        var edgePixels = 0
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                if (!isInterior[i]) continue
                var hasEdge = false
                if (x + 1 < w && isInterior[i + 1]) {
                    val diffR = abs(rArr[i] - rArr[i + 1]) + abs(gArr[i] - gArr[i + 1]) + abs(bArr[i] - bArr[i + 1])
                    if (diffR > 0.14f) hasEdge = true
                }
                if (!hasEdge && y + 1 < h && isInterior[i + w]) {
                    val diffD = abs(rArr[i] - rArr[i + w]) + abs(gArr[i] - gArr[i + w]) + abs(bArr[i] - bArr[i + w])
                    if (diffD > 0.14f) hasEdge = true
                }
                if (hasEdge) edgePixels++
            }
        }
        val internalEdgeRatio = edgePixels.toFloat() / monoOpaque
        return internalEdgeRatio >= 0.035f
    }

    /**
     * Reinforces ultra-thin `<monochrome>` wireframe strokes so hairlines remain readable on dark/colored badges.
     */
    internal fun thickenUltraThinMonochromeMask(mask: FloatArray, w: Int, h: Int): FloatArray {
        val count = w * h
        if (w <= 6 || h <= 6 || mask.size < count) return mask
        var activeCount = 0
        for (i in 0 until count) {
            if (mask[i] > 0.25f) activeCount++
        }
        val activeRatio = activeCount.toFloat() / count
        if (activeRatio !in 0.002f..0.060f || activeCount == 0) return mask

        var erodedCount = 0
        for (y in 2 until h - 2) {
            val rowOff = y * w
            for (x in 2 until w - 2) {
                val idx = rowOff + x
                if (mask[idx] <= 0.25f) continue
                var allActive = true
                outer@ for (dy in -2..2) {
                    val ny = y + dy
                    val nOff = ny * w
                    for (dx in -2..2) {
                        if (mask[nOff + x + dx] <= 0.25f) {
                            allActive = false
                            break@outer
                        }
                    }
                }
                if (allActive) erodedCount++
            }
        }
        if (erodedCount.toFloat() / activeCount >= 0.35f) return mask

        val seeds = BooleanArray(count) { mask[it] > 0.25f }
        val dist = exactEuclideanDistanceTransform(seeds, w, h)
        val targetRadius = max(2.8f, min(w, h) * 0.0068f)
        return FloatArray(count) { i ->
            val dilated = ((targetRadius + 0.9f - dist[i]) / 1.15f).coerceIn(0f, 1f)
            max(mask[i], dilated)
        }
    }

    private fun detectEnclosedInternalCutoutsBranch2(
        lum: FloatArray,
        safeMask: FloatArray,
        distToClear: FloatArray,
        lumP50: Float,
        w: Int,
        h: Int,
    ): BooleanArray? {
        val count = w * h
        var opaqueCount = 0
        for (i in 0 until count) {
            if (safeMask[i] > 0.70f) opaqueCount++
        }
        if (opaqueCount < 64) return null

        val minSize = max(12, opaqueCount / 900)
        val maxSize = (opaqueCount * 0.18f).toInt().coerceAtLeast(minSize)
        val visited = BooleanArray(count)
        val queue = IntArray(count)
        val comp = IntArray(count)
        val cutouts = BooleanArray(count)
        var anyFound = false

        for (i in 0 until count) {
            if (visited[i] || safeMask[i] <= 0.70f || distToClear[i] < 3f) continue
            if (abs(lum[i] - lumP50) < 0.36f) continue
            visited[i] = true
            var head = 0
            var tail = 0
            var cLen = 0
            var touchesClear = false
            queue[tail++] = i
            while (head < tail) {
                val cur = queue[head++]
                comp[cLen++] = cur
                val cx = cur % w
                val cy = cur / w
                fun visit(nb: Int) {
                    if (safeMask[nb] <= 0.70f || distToClear[nb] < 2.5f) {
                        touchesClear = true
                        return
                    }
                    if (!visited[nb] && distToClear[nb] >= 3f && abs(lum[nb] - lumP50) >= 0.36f) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
                if (cx > 0) visit(cur - 1)
                if (cx + 1 < w) visit(cur + 1)
                if (cy > 0) visit(cur - w)
                if (cy + 1 < h) visit(cur + w)
            }
            if (!touchesClear && cLen in minSize..maxSize) {
                anyFound = true
                for (k in 0 until cLen) cutouts[comp[k]] = true
            }
        }
        return if (anyFound) cutouts else null
    }

    private fun detectCompactEnclosedContrastCutouts(
        percepLum: FloatArray,
        plateDiff: FloatArray,
        strippedWeight: FloatArray,
        w: Int,
        h: Int,
    ): BooleanArray? {
        val count = w * h
        val isFg = BooleanArray(count) { i -> strippedWeight[i] > 0.5f && plateDiff[i] > 0.55f }
        val compId = IntArray(count) { -1 }
        val compPixels = IntArray(count)
        val queue = IntArray(count)
        val isCompRim = BooleanArray(count)
        val distToEdge = IntArray(count) { Int.MAX_VALUE }
        val rimLums = ArrayList<Float>(512)
        val pocketVisited = BooleanArray(count)
        val pocketPixels = IntArray(count)
        val cutouts = BooleanArray(count)
        var anyFound = false
        var nextCompId = 0

        for (i in 0 until count) {
            if (!isFg[i] || compId[i] >= 0) continue
            val cid = nextCompId++
            compId[i] = cid
            var head = 0
            var tail = 0
            var cLen = 0
            queue[tail++] = i
            while (head < tail) {
                val cur = queue[head++]
                compPixels[cLen++] = cur
                val cx = cur % w
                val cy = cur / w
                fun pushFg(nb: Int) {
                    if (isFg[nb] && compId[nb] < 0) {
                        compId[nb] = cid
                        queue[tail++] = nb
                    }
                }
                if (cx > 0) pushFg(cur - 1)
                if (cx + 1 < w) pushFg(cur + 1)
                if (cy > 0) pushFg(cur - w)
                if (cy + 1 < h) pushFg(cur + w)
            }
            if (cLen < 64) continue

            // Seed BFS from foreground pixels touching !isFg to locate the outer 2-3px rim of this component.
            var rHead = 0
            var rTail = 0
            for (k in 0 until cLen) {
                val p = compPixels[k]
                val px = p % w
                val py = p / w
                val boundary = px == 0 || px == w - 1 || py == 0 || py == h - 1 ||
                    !isFg[p - 1] || !isFg[p + 1] || !isFg[p - w] || !isFg[p + w]
                if (boundary) {
                    distToEdge[p] = 0
                    queue[rTail++] = p
                }
            }
            rimLums.clear()
            while (rHead < rTail) {
                val cur = queue[rHead++]
                val d = distToEdge[cur]
                if (d <= 2) {
                    isCompRim[cur] = true
                    rimLums.add(percepLum[cur])
                }
                if (d >= 2) continue
                val cx = cur % w
                val cy = cur / w
                fun pushRim(nb: Int) {
                    if (compId[nb] == cid && distToEdge[nb] > d + 1) {
                        distToEdge[nb] = d + 1
                        queue[rTail++] = nb
                    }
                }
                if (cx > 0) pushRim(cur - 1)
                if (cx + 1 < w) pushRim(cur + 1)
                if (cy > 0) pushRim(cur - w)
                if (cy + 1 < h) pushRim(cur + w)
            }
            if (rimLums.isEmpty()) continue
            rimLums.sort()
            val rimLum = rimLums[rimLums.size / 2]

            val minPocket = max(12, cLen / 120)
            val maxPocket = (cLen * 0.28f).toInt().coerceAtLeast(minPocket)
            for (k in 0 until cLen) {
                val p = compPixels[k]
                if (isCompRim[p] || pocketVisited[p] || abs(percepLum[p] - rimLum) < 0.30f) continue
                pocketVisited[p] = true
                var pHead = 0
                var pTail = 0
                var pLen = 0
                var touchesRim = false
                queue[pTail++] = p
                while (pHead < pTail) {
                    val cur = queue[pHead++]
                    pocketPixels[pLen++] = cur
                    val cx = cur % w
                    val cy = cur / w
                    fun pushPocket(nb: Int) {
                        if (compId[nb] != cid || isCompRim[nb]) {
                            touchesRim = true
                            return
                        }
                        if (!pocketVisited[nb] && abs(percepLum[nb] - rimLum) >= 0.30f) {
                            pocketVisited[nb] = true
                            queue[pTail++] = nb
                        }
                    }
                    if (cx > 0) pushPocket(cur - 1)
                    if (cx + 1 < w) pushPocket(cur + 1)
                    if (cy > 0) pushPocket(cur - w)
                    if (cy + 1 < h) pushPocket(cur + w)
                }
                if (!touchesRim && pLen in minPocket..maxPocket) {
                    anyFound = true
                    for (pk in 0 until pLen) cutouts[pocketPixels[pk]] = true
                }
            }
        }
        return if (anyFound) cutouts else null
    }

    internal fun pruneTinyIsolatedSpecks(out: FloatArray, w: Int, h: Int) {
        val count = w * h
        val compId = IntArray(count) { -1 }
        val compSizes = ArrayList<Int>(16)
        val queue = IntArray(count)
        val pixelsByComp = ArrayList<IntArray>(16)
        var totalFg = 0
        var maxComp = 0

        for (i in 0 until count) {
            if (out[i] < 0.45f || compId[i] >= 0) continue
            val cid = compSizes.size
            compId[i] = cid
            var head = 0
            var tail = 0
            queue[tail++] = i
            val members = ArrayList<Int>(64)
            while (head < tail) {
                val cur = queue[head++]
                members.add(cur)
                val cx = cur % w
                val cy = cur / w
                fun push(nb: Int) {
                    if (out[nb] >= 0.45f && compId[nb] < 0) {
                        compId[nb] = cid
                        queue[tail++] = nb
                    }
                }
                if (cx > 0) push(cur - 1)
                if (cx + 1 < w) push(cur + 1)
                if (cy > 0) push(cur - w)
                if (cy + 1 < h) push(cur + w)
            }
            val size = members.size
            compSizes.add(size)
            pixelsByComp.add(members.toIntArray())
            totalFg += size
            if (size > maxComp) maxComp = size
        }

        if (maxComp < 64) return
        val tinyThresh = max(8, totalFg / 260)
        for (cid in compSizes.indices) {
            if (compSizes[cid] >= tinyThresh) continue
            val members = pixelsByComp[cid]
            var nearOtherComp = false
            outer@ for (p in members) {
                val px = p % w
                val py = p / w
                val y0 = max(0, py - 4)
                val y1 = min(h - 1, py + 4)
                val x0 = max(0, px - 4)
                val x1 = min(w - 1, px + 4)
                for (ny in y0..y1) {
                    val rowOff = ny * w
                    for (nx in x0..x1) {
                        val nb = rowOff + nx
                        if (out[nb] >= 0.45f && compId[nb] != cid) {
                            nearOtherComp = true
                            break@outer
                        }
                    }
                }
            }
            if (!nearOtherComp) {
                for (p in members) {
                    out[p] = 0f
                    val px = p % w
                    val py = p / w
                    if (px > 0 && out[p - 1] < 0.45f) out[p - 1] = 0f
                    if (px + 1 < w && out[p + 1] < 0.45f) out[p + 1] = 0f
                    if (py > 0 && out[p - w] < 0.45f) out[p - w] = 0f
                    if (py + 1 < h && out[p + w] < 0.45f) out[p + w] = 0f
                }
            }
        }
    }

    private fun medianRgb(rVals: ArrayList<Float>, gVals: ArrayList<Float>, bVals: ArrayList<Float>): RgbF? {
        if (rVals.isEmpty()) return null
        rVals.sort()
        gVals.sort()
        bVals.sort()
        val mid = rVals.size / 2
        return RgbF(rVals[mid], gVals[mid], bVals[mid])
    }

    private fun invertActiveRegion(mask: FloatArray, w: Int, h: Int): FloatArray {
        val bounds = computeTightBounds(mask, w, h)
        val pad = max(3f, w * 0.03f)
        val minX = (bounds.left - pad).roundToInt().coerceIn(0, w - 1)
        val minY = (bounds.top - pad).roundToInt().coerceIn(0, h - 1)
        val maxX = (bounds.right + pad).roundToInt().coerceIn(minX, w - 1)
        val maxY = (bounds.bottom + pad).roundToInt().coerceIn(minY, h - 1)

        val out = FloatArray(mask.size)
        for (y in minY..maxY) {
            val rowOff = y * w
            for (x in minX..maxX) {
                val i = rowOff + x
                out[i] = (1f - mask[i]).coerceIn(0f, 1f)
            }
        }
        return out
    }

    /**
     * Lifts coherent flat-opacity secondary vector shapes (e.g. 30-55% opacity bars/dots/panels
     * in Android monochrome or adaptive foreground layers) to full ink strength while leaving
     * soft fading drop-shadows/halos unpromoted so they clear cleanly.
     */
    internal fun promoteUniformSemiTransparentComponents(
        mask: FloatArray,
        w: Int,
        h: Int,
    ): FloatArray {
        val count = w * h
        if (w <= 4 || h <= 4 || mask.size < count) return mask
        val out = mask.copyOf()

        val isFlatMid = BooleanArray(count)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val i = rowOff + x
                val v = mask[i]
                if (v !in 0.20f..0.68f) continue
                var flatNeighbors = 0
                if (mask[i - 1] in 0.18f..0.72f && abs(v - mask[i - 1]) < 0.045f) flatNeighbors++
                if (mask[i + 1] in 0.18f..0.72f && abs(v - mask[i + 1]) < 0.045f) flatNeighbors++
                if (mask[i - w] in 0.18f..0.72f && abs(v - mask[i - w]) < 0.045f) flatNeighbors++
                if (mask[i + w] in 0.18f..0.72f && abs(v - mask[i + w]) < 0.045f) flatNeighbors++
                if (flatNeighbors >= 3) isFlatMid[i] = true
            }
        }

        val minCompPixels = max(16, count / 2000)
        val visited = BooleanArray(count)
        val queue = IntArray(count)
        val compPixels = IntArray(count)
        val vals = FloatArray(count)

        for (i in 0 until count) {
            if (!isFlatMid[i] || visited[i]) continue
            visited[i] = true
            var head = 0
            var tail = 0
            var cLen = 0
            queue[tail++] = i
            while (head < tail) {
                val cur = queue[head++]
                compPixels[cLen++] = cur
                val cx = cur % w
                val cy = cur / w
                fun tryPush(nb: Int) {
                    if (!visited[nb] && isFlatMid[nb]) {
                        visited[nb] = true
                        queue[tail++] = nb
                    }
                }
                if (cx > 0) tryPush(cur - 1)
                if (cx + 1 < w) tryPush(cur + 1)
                if (cy > 0) tryPush(cur - w)
                if (cy + 1 < h) tryPush(cur + w)
            }
            if (cLen < minCompPixels) continue

            for (k in 0 until cLen) vals[k] = mask[compPixels[k]]
            vals.sort(0, cLen)
            val med = vals[cLen / 2]
            val p10 = vals[(cLen * 0.10f).toInt()]
            val p90 = vals[(cLen * 0.90f).toInt()]
            if (med < 0.22f || (p90 - p10) > 0.07f) continue

            // Reject soft radial halos/drop-shadows that taper out into a broad faint skirt.
            val lifted = BooleanArray(count)
            for (k in 0 until cLen) lifted[compPixels[k]] = true
            val haloSeen = BooleanArray(count)
            val haloRing = ArrayList<Int>(cLen / 2)
            for (k in 0 until cLen) haloRing.add(compPixels[k])
            var haloSkirtPixels = 0
            val skirtMax = min(0.19f, med * 0.55f)
            var ringStart = 0
            for (step in 1..6) {
                val ringEnd = haloRing.size
                for (rIdx in ringStart until ringEnd) {
                    val p = haloRing[rIdx]
                    val px = p % w
                    val py = p / w
                    fun visitSkirt(nb: Int) {
                        if (lifted[nb] || haloSeen[nb]) return
                        val mv = mask[nb]
                        if (mv in 0.04f..med) {
                            haloSeen[nb] = true
                            haloRing.add(nb)
                            if (step >= 3 && mv <= skirtMax) haloSkirtPixels++
                        }
                    }
                    if (px > 0) visitSkirt(p - 1)
                    if (px + 1 < w) visitSkirt(p + 1)
                    if (py > 0) visitSkirt(p - w)
                    if (py + 1 < h) visitSkirt(p + w)
                }
                ringStart = ringEnd
            }
            if (haloSkirtPixels > max(32, cLen / 3)) continue

            val gain = (0.96f / med).coerceAtLeast(1.2f)
            for (k in 0 until cLen) {
                val p = compPixels[k]
                out[p] = max(out[p], (mask[p] * gain).coerceIn(0f, 1f))
            }
            // Preserve crisp 2px outer AA rolloff around promoted shapes.
            repeat(2) {
                val frontier = ArrayList<Int>(256)
                for (k in 0 until cLen) {
                    val p = compPixels[k]
                    val px = p % w
                    val py = p / w
                    fun checkEdge(nb: Int) {
                        if (!lifted[nb] && mask[nb] in 0.08f..(med + 0.08f)) {
                            lifted[nb] = true
                            out[nb] = max(out[nb], (mask[nb] * gain).coerceIn(0f, 1f))
                            frontier.add(nb)
                        }
                    }
                    if (px > 0) checkEdge(p - 1)
                    if (px + 1 < w) checkEdge(p + 1)
                    if (py > 0) checkEdge(p - w)
                    if (py + 1 < h) checkEdge(p + w)
                }
                for (fIdx in frontier) {
                    if (cLen < compPixels.size) compPixels[cLen++] = fIdx
                }
            }
        }
        return out
    }

    /**
     * Adjusts tonal contrast without 1-bit binary crushing, preserving mid-tone grey shading.
     */
    private fun applyTonalContrast(
        mask: FloatArray,
        contrast: Float,
        isContinuousScene: Boolean,
    ): FloatArray {
        val out = FloatArray(mask.size)
        val clampedContrast = contrast.coerceIn(0.6f, 2.2f)
        val sBlend = ((clampedContrast - 0.85f) * 0.55f).coerceIn(0f, 0.72f)
        val gamma = if (clampedContrast >= 1.25f) {
            1f - ((clampedContrast - 1.25f) * 0.25f).coerceAtMost(0.28f)
        } else {
            1f + (1.25f - clampedContrast) * 0.35f
        }

        for (i in mask.indices) {
            val v = mask[i].coerceIn(0f, 1f)
            if (v <= 0.025f) {
                out[i] = 0f
                continue
            }
            val linear = if (!isContinuousScene) {
                // Smooth noise floor between 0.025..0.075 while keeping genuine midtones [0.15..0.85]
                ((v - 0.025f) / 0.975f).coerceIn(0f, 1f)
            } else {
                v
            }
            val gammaCorrected = linear.pow(gamma)
            val smooth = gammaCorrected * gammaCorrected * (3f - 2f * gammaCorrected)
            out[i] = ((1f - sBlend * 0.55f) * gammaCorrected + (sBlend * 0.55f) * smooth).coerceIn(0f, 1f)
        }
        return out
    }

    internal fun hasMeaningfulSignal(mask: FloatArray): Boolean {
        var active = 0
        for (v in mask) {
            if (v > 0.20f) active++
        }
        val ratio = active.toFloat() / mask.size
        return ratio in 0.004f..0.95f
    }

    internal fun shouldUseFramedFallback(
        config: IconStyleConfig,
        isContinuousScene: Boolean,
    ): Boolean = isContinuousScene && (
        config.mode == IconStyleMode.MONOCHROME ||
            (config.mode == IconStyleMode.GLYPH_OUTLINE && config.glyphLineClassicFallback)
        )

    private fun composeStyledBitmap(
        drawable: Drawable,
        extraction: GlyphExtractionResult,
        config: IconStyleConfig,
        size: Int,
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val paletteColors = resolvePaletteColors(config)
        val isLight = IconColorMath.isLightColor(paletteColors.bgColor)
        val invertSceneForLightTile = isLight && !IconColorMath.isLightColor(paletteColors.glyphColor)

        val useFramedFallback = shouldUseFramedFallback(config, extraction.isContinuousScene)

        val effectiveMask = if (!useFramedFallback && extraction.isContinuousScene && invertSceneForLightTile) {
            val area = extraction.activeAreaMask
            FloatArray(extraction.mask.size) { i ->
                val a = area?.get(i) ?: if (extraction.mask[i] > 0.02f) 1f else 0f
                if (a <= 0.01f) 0f else (1f - extraction.mask[i]).coerceIn(0f, 1f) * a
            }
        } else {
            extraction.mask
        }

        val solidGraphicMask = if (config.mode == IconStyleMode.MONOCHROME &&
            !extraction.isContinuousScene &&
            !extraction.isTonalSubject
        ) {
            computeSolidGraphicMask(
                mask = extraction.mask,
                activeAreaMask = extraction.activeAreaMask,
                w = SAMPLE_SIZE,
                h = SAMPLE_SIZE,
                isContinuousScene = false,
                contrast = config.contrast,
            )
        } else {
            null
        }

        val layout = computeLayoutMetrics(
            size = size,
            config = config,
            isContinuousScene = useFramedFallback || (solidGraphicMask == null && extraction.isContinuousScene),
        )
        val badgeBounds = badgeRect(size, config.shape, config.iconScale)
        drawBadgeFill(canvas, size, config)

        val shouldClipShape = config.shape != IconShape.NO_MASK
        val dstInMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        val sizeF = size.toFloat()
        val shapeLayerSave = if (shouldClipShape) {
            canvas.saveLayer(0f, 0f, sizeF, sizeF, null)
        } else {
            -1
        }

        val glyphColor = paletteColors.glyphColor

        val trimmedBounds = when {
            solidGraphicMask != null ->
                computeTightBounds(solidGraphicMask, SAMPLE_SIZE, SAMPLE_SIZE)
            extraction.isContinuousScene && extraction.activeAreaMask != null ->
                computeTightBounds(extraction.activeAreaMask, SAMPLE_SIZE, SAMPLE_SIZE)
            else ->
                computeTightBounds(effectiveMask, SAMPLE_SIZE, SAMPLE_SIZE)
        }

        val glyphTargetSize = layout.glyphTargetSize
        val clipScene = !useFramedFallback && if (solidGraphicMask != null) {
            extraction.isContinuousScene ||
                hasShadedRectangularCorners(solidGraphicMask, SAMPLE_SIZE, SAMPLE_SIZE, trimmedBounds)
        } else {
            extraction.isContinuousScene ||
                hasShadedRectangularCorners(effectiveMask, SAMPLE_SIZE, SAMPLE_SIZE, trimmedBounds)
        }
        val sceneClipPath = if (clipScene && config.mode != IconStyleMode.DOT_MATRIX) {
            val srcW = max(1f, trimmedBounds.width())
            val srcH = max(1f, trimmedBounds.height())
            val scale = glyphTargetSize / max(srcW, srcH)
            val dstW = srcW * scale
            val dstH = srcH * scale
            val artRect = RectF(
                (size - dstW) / 2f,
                (size - dstH) / 2f,
                (size + dstW) / 2f,
                (size + dstH) / 2f,
            )
            buildSceneClipPath(config.sceneShape, artRect)
        } else {
            null
        }
        val sceneSaveCount = if (sceneClipPath != null) {
            canvas.saveLayer(0f, 0f, sizeF, sizeF, null)
        } else {
            -1
        }
        var applySceneClip = sceneClipPath != null

        val hasBadge = true
        val use3dDepth = config.depthEffect

        when (config.mode) {
            IconStyleMode.MONOCHROME -> {
                if (useFramedFallback) {
                    drawFramedFallbackIcon(
                        canvas = canvas,
                        drawable = drawable,
                        config = config,
                        outputSize = size,
                        targetSpan = glyphTargetSize,
                        paletteColors = paletteColors,
                        isLight = isLight,
                    )
                } else {
                    val useTonalRender = solidGraphicMask == null && extraction.isTonalSubject
                    drawMonochromeGlyph(
                        canvas = canvas,
                        mask = solidGraphicMask ?: effectiveMask,
                        bounds = trimmedBounds,
                        outputSize = size,
                        targetSpan = glyphTargetSize,
                        glyphColor = glyphColor,
                        redAccent = false,
                        bgColor = paletteColors.bgColor,
                        borderColor = paletteColors.borderColor,
                        isLight = isLight,
                        hasBadge = hasBadge,
                        use3dDepth = use3dDepth,
                        isTonalSubject = useTonalRender,
                        activeAreaMask = if (useTonalRender) extraction.activeAreaMask else null,
                    )
                }
            }
            IconStyleMode.DOT_MATRIX -> {
                val dotMask = if (extraction.isContinuousScene) {
                    computeChromaAwareSceneToneMask(
                        drawable = drawable,
                        baseMask = effectiveMask,
                        activeAreaMask = extraction.activeAreaMask,
                        invert = invertSceneForLightTile != config.invertGlyph,
                        useIsolatedForeground = extraction.usedIsolatedForeground,
                    )
                } else {
                    effectiveMask
                }
                drawDotMatrixGlyph(
                    canvas = canvas,
                    mask = dotMask,
                    bounds = trimmedBounds,
                    outputSize = size,
                    targetSpan = glyphTargetSize,
                    glyphColor = glyphColor,
                    config = config,
                    isContinuousScene = clipScene,
                    isTonalSubject = extraction.isTonalSubject,
                    accentDotColor = paletteColors.accentDotColor,
                    bgColor = paletteColors.bgColor,
                    isLight = isLight,
                    hasBadge = hasBadge,
                    use3dDepth = use3dDepth,
                )
            }
            IconStyleMode.GLYPH_OUTLINE -> {
                if (useFramedFallback) {
                    drawFramedFallbackIcon(
                        canvas = canvas,
                        drawable = drawable,
                        config = config,
                        outputSize = size,
                        targetSpan = glyphTargetSize,
                        paletteColors = paletteColors,
                        isLight = isLight,
                    )
                } else {
                    val glyphLineMask = if (extraction.isContinuousScene) {
                        renderColorSceneGlyphLineMask(
                            drawable = drawable,
                            activeAreaMask = extraction.activeAreaMask,
                            sceneShape = config.sceneShape,
                            useIsolatedForeground = extraction.usedIsolatedForeground,
                        )
                    } else {
                        computeGlyphLineMask(
                            mask = effectiveMask,
                            w = SAMPLE_SIZE,
                            h = SAMPLE_SIZE,
                            glyphSpan = max(trimmedBounds.width(), trimmedBounds.height()),
                            isContinuousScene = false,
                            activeAreaMask = extraction.activeAreaMask,
                        )
                    }
                    val effectiveBounds = if (extraction.isContinuousScene) {
                        val glBounds = computeTightBounds(glyphLineMask, SAMPLE_SIZE, SAMPLE_SIZE)
                        val glSpan = max(glBounds.width(), glBounds.height())
                        val sceneSpan = max(trimmedBounds.width(), trimmedBounds.height())
                        if (!glBounds.isEmpty && glSpan >= SAMPLE_SIZE * 0.18f && glSpan < sceneSpan * 0.84f) {
                            applySceneClip = false
                            val pad = glSpan * 0.05f
                            RectF(
                                (glBounds.left - pad).coerceIn(0f, SAMPLE_SIZE.toFloat()),
                                (glBounds.top - pad).coerceIn(0f, SAMPLE_SIZE.toFloat()),
                                (glBounds.right + pad).coerceIn(0f, SAMPLE_SIZE.toFloat()),
                                (glBounds.bottom + pad).coerceIn(0f, SAMPLE_SIZE.toFloat()),
                            )
                        } else {
                            trimmedBounds
                        }
                    } else {
                        trimmedBounds
                    }
                    drawMonochromeGlyph(
                        canvas = canvas,
                        mask = glyphLineMask,
                        bounds = effectiveBounds,
                        outputSize = size,
                        targetSpan = glyphTargetSize,
                        glyphColor = glyphColor,
                        redAccent = false,
                        bgColor = paletteColors.bgColor,
                        borderColor = paletteColors.borderColor,
                        isLight = isLight,
                        hasBadge = hasBadge,
                        use3dDepth = use3dDepth,
                    )
                }
            }
        }

        if (sceneSaveCount >= 0) {
            if (applySceneClip && sceneClipPath != null) {
                canvas.drawPath(sceneClipPath, dstInMaskPaint)
            }
            canvas.restoreToCount(sceneSaveCount)
        }

        if (shapeLayerSave >= 0) {
            drawShapeOutline(
                canvas = canvas,
                shape = config.shape,
                rect = badgeBounds,
                paint = dstInMaskPaint,
                insetStroke = false,
            )
            canvas.restoreToCount(shapeLayerSave)
        }

        drawBadgeBorder(canvas, size, config)

        if (config.redAccent && config.mode != IconStyleMode.DOT_MATRIX) {
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paletteColors.accentDotColor }
            canvas.drawCircle(layout.redAccentCenterX, layout.redAccentCenterY, layout.redAccentRadius, accentPaint)
        }

        out.setHasMipMap(true)
        return out
    }

    /**
     * Renders complex/non-SVG app artwork neatly framed inside the badge,
     * supporting optional B&W grayscale conversion and optional translucent theme tint.
     */
    private fun drawFramedFallbackIcon(
        canvas: Canvas,
        drawable: Drawable,
        config: IconStyleConfig,
        outputSize: Int,
        targetSpan: Float,
        paletteColors: ResolvedPaletteColors,
        isLight: Boolean,
    ) {
        val innerPx = targetSpan.roundToInt().coerceIn(8, outputSize)
        val rawBmp = if (drawable is AdaptiveIconDrawable) {
            renderUnmaskedAdaptiveIcon(drawable, innerPx)
        } else {
            renderDrawableToBitmap(drawable, innerPx)
        }

        try {
            val processed = Bitmap.createBitmap(innerPx, innerPx, Bitmap.Config.ARGB_8888)
            val procCanvas = Canvas(processed)
            try {
                // Crop tight non-transparent bounds on legacy drawables if significant transparent margins exist
                var srcRect: Rect? = null
                if (drawable !is AdaptiveIconDrawable) {
                    val px = IntArray(innerPx * innerPx)
                    rawBmp.getPixels(px, 0, innerPx, 0, 0, innerPx, innerPx)
                    // Tight bounds crop strips translucent shadow fringes around boxed fallback cards.
                    var minX = innerPx
                    var minY = innerPx
                    var maxX = -1
                    var maxY = -1
                    var solidMinX = innerPx
                    var solidMinY = innerPx
                    var solidMaxX = -1
                    var solidMaxY = -1
                    for (y in 0 until innerPx) {
                        val rowOff = y * innerPx
                        for (x in 0 until innerPx) {
                            val a = (px[rowOff + x] ushr 24) and 0xFF
                            if (a > 24) {
                                if (x < minX) minX = x
                                if (x > maxX) maxX = x
                                if (y < minY) minY = y
                                if (y > maxY) maxY = y
                            }
                            if (a > 150) {
                                if (x < solidMinX) solidMinX = x
                                if (x > solidMaxX) solidMaxX = x
                                if (y < solidMinY) solidMinY = y
                                if (y > solidMaxY) solidMaxY = y
                            }
                        }
                    }
                    val useSolid = solidMaxX > solidMinX && solidMaxY > solidMinY &&
                        (solidMaxX - solidMinX + 1) >= innerPx * 0.25f &&
                        (solidMaxY - solidMinY + 1) >= innerPx * 0.25f
                    val bMinX = if (useSolid) solidMinX else minX
                    val bMinY = if (useSolid) solidMinY else minY
                    val bMaxX = if (useSolid) solidMaxX else maxX
                    val bMaxY = if (useSolid) solidMaxY else maxY
                    if (bMaxX > bMinX && bMaxY > bMinY) {
                        val cw = bMaxX - bMinX + 1
                        val ch = bMaxY - bMinY + 1
                        if (cw < innerPx * 0.90f || ch < innerPx * 0.90f) {
                            srcRect = Rect(bMinX, bMinY, bMaxX + 1, bMaxY + 1)
                        }
                    }
                }

                val matrix = ColorMatrix()
                if (config.fallbackBw) {
                    matrix.setSaturation(0f)
                    val c = 1.18f
                    val t = (-0.09f * 255f)
                    val contrastMat = ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                    matrix.postConcat(contrastMat)
                }
                if (config.invertGlyph) {
                    val inv = ColorMatrix(
                        floatArrayOf(
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                    matrix.postConcat(inv)
                }

                val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
                    if (!config.fallbackBw && config.invertGlyph) {
                        colorFilter = ColorMatrixColorFilter(matrix)
                    }
                }
                procCanvas.drawBitmap(rawBmp, srcRect, Rect(0, 0, innerPx, innerPx), drawPaint)

                if (config.fallbackBw) {
                    applyChromaAwareFallbackBw(processed, invertGlyph = config.invertGlyph)
                }

                if (config.fallbackTint) {
                    val tintBase = IconColorMath.resolveFallbackTintColor(paletteColors.bgColor, paletteColors.glyphColor)
                    val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = IconColorMath.withAlpha(tintBase, 98)
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                    }
                    procCanvas.drawRect(0f, 0f, innerPx.toFloat(), innerPx.toFloat(), tintPaint)
                }

                processed.setHasMipMap(true)

                val dstLeft = (outputSize - innerPx) / 2f
                val dstTop = (outputSize - innerPx) / 2f
                val artRect = RectF(dstLeft, dstTop, dstLeft + innerPx, dstTop + innerPx)
                val clipPath = buildSceneClipPath(config.sceneShape, artRect)

                if (config.depthEffect) {
                    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (isLight) {
                            IconColorMath.withAlpha(IconColorMath.darkenArgb(paletteColors.borderColor, 0.55f), 48)
                        } else {
                            IconColorMath.withAlpha(0xFF000000.toInt(), 132)
                        }
                        maskFilter = BlurMaskFilter(max(2f, outputSize * 0.020f), BlurMaskFilter.Blur.NORMAL)
                    }
                    val shadowSave = canvas.save()
                    canvas.translate(0f, outputSize * 0.012f)
                    canvas.drawPath(clipPath, shadowPaint)
                    canvas.restoreToCount(shadowSave)
                }

                val shaderMatrix = Matrix().apply { setTranslate(dstLeft, dstTop) }
                val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    shader = BitmapShader(processed, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        setLocalMatrix(shaderMatrix)
                    }
                }
                canvas.drawPath(clipPath, shaderPaint)
            } finally {
                processed.recycle()
            }
        } finally {
            rawBmp.recycle()
        }
    }

    internal fun hasShadedRectangularCorners(
        mask: FloatArray,
        w: Int,
        h: Int,
        bounds: RectF,
    ): Boolean = hasShadedRectangularCorners(mask, w, h, bounds.left, bounds.top, bounds.right, bounds.bottom)

    internal fun hasShadedRectangularCorners(
        mask: FloatArray,
        w: Int,
        h: Int,
        boundsLeft: Float,
        boundsTop: Float,
        boundsRight: Float,
        boundsBottom: Float,
    ): Boolean {
        val bw = boundsRight - boundsLeft
        val bh = boundsBottom - boundsTop
        if (bw < w * 0.40f || bh < h * 0.40f) return false

        val minX = boundsLeft.roundToInt().coerceIn(0, w - 1)
        val minY = boundsTop.roundToInt().coerceIn(0, h - 1)
        val maxX = (boundsRight.roundToInt() - 1).coerceIn(minX, w - 1)
        val maxY = (boundsBottom.roundToInt() - 1).coerceIn(minY, h - 1)
        val padX = max(5, ((maxX - minX) * 0.08f).roundToInt())
        val padY = max(5, ((maxY - minY) * 0.08f).roundToInt())

        val sampleCoords = arrayOf(
            intArrayOf(minX + padX, minY + padY),
            intArrayOf(maxX - padX, minY + padY),
            intArrayOf(minX + padX, maxY - padY),
            intArrayOf(maxX - padX, maxY - padY),
        )
        var shadedCorners = 0
        for (pt in sampleCoords) {
            val cx = pt[0].coerceIn(0, w - 1)
            val cy = pt[1].coerceIn(0, h - 1)
            var sum = 0f
            var filled = 0
            var minVal = 1f
            var maxVal = 0f
            for (dy in -3..3) {
                val y = (cy + dy).coerceIn(0, h - 1)
                for (dx in -3..3) {
                    val x = (cx + dx).coerceIn(0, w - 1)
                    val v = mask[y * w + x]
                    sum += v
                    if (v > 0.06f) filled++
                    if (v < minVal) minVal = v
                    if (v > maxVal) maxVal = v
                }
            }
            val avg = sum / 49f
            // Require a genuinely solid, uniform card corner (rejects sparse high-contrast corner digits like Sudoku).
            if (filled >= 42 && avg in 0.14f..0.64f && (maxVal - minVal) <= 0.25f) {
                shadedCorners++
            }
        }
        return shadedCorners >= 3
    }

    internal data class IconLayoutMetrics(
        val margin: Float,
        val badgeSpan: Float,
        val glyphTargetSize: Float,
        val redAccentCenterX: Float,
        val redAccentCenterY: Float,
        val redAccentRadius: Float,
        val borderStrokeWidth: Float,
    )

    private fun clampIconScale(iconScale: Float): Float =
        iconScale.coerceIn(IconStyleConfig.MIN_ICON_SCALE, IconStyleConfig.MAX_ICON_SCALE)

    private fun badgeMargin(size: Int, shape: IconShape, clampedIconScale: Float): Float =
        if (shape == IconShape.NO_MASK) 0f else size * (1f - clampedIconScale) * 0.5f

    internal fun computeLayoutMetrics(
        size: Int,
        config: IconStyleConfig,
        isContinuousScene: Boolean,
    ): IconLayoutMetrics {
        val clampedIconScale = clampIconScale(config.iconScale)
        val badgeFactor = clampedIconScale / IconStyleConfig.DEFAULT_ICON_SCALE
        val margin = badgeMargin(size, config.shape, clampedIconScale)
        val badgeSpan = size - margin * 2f

        val clampedGlyphScale = config.glyphScale.coerceIn(
            IconStyleConfig.MIN_GLYPH_SCALE,
            IconStyleConfig.MAX_GLYPH_SCALE,
        )

        val sceneExtraSpan = if (config.sceneShape == SceneShape.CIRCLE) 0.08f else 0.04f
        val rawTargetSize = if (isContinuousScene) {
            size * ((clampedGlyphScale + sceneExtraSpan).coerceIn(0.42f, 0.80f)) * badgeFactor
        } else {
            size * clampedGlyphScale * badgeFactor
        }
        val maxAllowedSpan = if (config.shape != IconShape.NO_MASK) {
            badgeSpan * 0.92f
        } else {
            size * 0.92f
        }
        val glyphTargetSize = rawTargetSize.coerceIn(size * 0.18f, max(size * 0.25f, maxAllowedSpan))

        val anchorMargin = size * (1f - clampedIconScale) * 0.5f
        val anchorSpan = size * clampedIconScale
        return IconLayoutMetrics(
            margin = margin,
            badgeSpan = badgeSpan,
            glyphTargetSize = glyphTargetSize,
            redAccentCenterX = anchorMargin + anchorSpan * (0.68f / 0.88f),
            redAccentCenterY = anchorMargin + anchorSpan * (0.20f / 0.88f),
            redAccentRadius = anchorSpan * (0.036f / 0.88f),
            borderStrokeWidth = max(2.0f, size * 0.015f * badgeFactor),
        )
    }

    internal fun badgeRect(
        size: Int,
        shape: IconShape,
        iconScale: Float = IconStyleConfig.DEFAULT_ICON_SCALE,
    ): RectF {
        val margin = badgeMargin(size, shape, clampIconScale(iconScale))
        return RectF(margin, margin, size - margin, size - margin)
    }

    private fun buildShapePath(shape: IconShape, rect: RectF): Path =
        buildSceneClipPath(
            when (shape) {
                IconShape.CIRCLE -> SceneShape.CIRCLE
                IconShape.SQUIRCLE -> SceneShape.SQUIRCLE
                IconShape.ROUNDED_SQUARE -> SceneShape.ROUNDED_SQUARE
                IconShape.NO_MASK -> SceneShape.SQUARE
            },
            rect,
        )

    private fun buildSceneClipPath(sceneShape: SceneShape, rect: RectF): Path = when (sceneShape) {
        SceneShape.CIRCLE -> Path().apply {
            addCircle(rect.centerX(), rect.centerY(), min(rect.width(), rect.height()) / 2f, Path.Direction.CW)
        }
        SceneShape.SQUIRCLE -> buildSquirclePath(rect)
        SceneShape.ROUNDED_SQUARE -> Path().apply {
            val corner = min(rect.width(), rect.height()) * 0.24f
            addRoundRect(rect, corner, corner, Path.Direction.CW)
        }
        SceneShape.SQUARE -> Path().apply {
            addRect(rect, Path.Direction.CW)
        }
    }

    internal fun drawShapeOutline(
        canvas: Canvas,
        shape: IconShape,
        rect: RectF,
        paint: Paint,
        insetStroke: Boolean,
    ) {
        when (shape) {
            IconShape.CIRCLE -> {
                val r = max(0f, min(rect.width(), rect.height()) / 2f - if (insetStroke) paint.strokeWidth / 2f else 0f)
                canvas.drawCircle(rect.centerX(), rect.centerY(), r, paint)
            }
            IconShape.SQUIRCLE -> {
                val drawRect = clampedInsetRect(rect, if (insetStroke) paint.strokeWidth / 2f else 0f)
                canvas.drawPath(buildSquirclePath(drawRect), paint)
            }
            IconShape.ROUNDED_SQUARE -> {
                val drawRect = clampedInsetRect(rect, if (insetStroke) paint.strokeWidth / 2f else 0f)
                val corner = min(drawRect.width(), drawRect.height()) * 0.24f
                canvas.drawRoundRect(drawRect, corner, corner, paint)
            }
            IconShape.NO_MASK -> {
                canvas.drawRect(rect, paint)
            }
        }
    }

    private fun clampedInsetRect(rect: RectF, half: Float): RectF {
        if (half <= 0f) return rect
        val maxHalfW = rect.width() / 2f
        val maxHalfH = rect.height() / 2f
        val safeHalf = min(half, min(maxHalfW, maxHalfH))
        return RectF(rect.left + safeHalf, rect.top + safeHalf, rect.right - safeHalf, rect.bottom - safeHalf)
    }

    internal fun drawBadge(canvas: Canvas, size: Int, config: IconStyleConfig) {
        drawBadgeFill(canvas, size, config)
        drawBadgeBorder(canvas, size, config)
    }

    private fun drawBadgeFill(canvas: Canvas, size: Int, config: IconStyleConfig) {
        val paletteColors = resolvePaletteColors(config)
        val bgColor = paletteColors.bgColor
        val isLight = IconColorMath.isLightColor(bgColor)
        val rect = badgeRect(size, config.shape, config.iconScale)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        if (config.depthEffect && rect.width() > 2f && rect.height() > 2f) {
            val topColor = if (isLight) {
                IconColorMath.lightenArgb(bgColor, 0.34f)
            } else {
                IconColorMath.lightenArgb(bgColor, 0.16f)
            }
            val bottomColor = if (isLight) {
                IconColorMath.darkenArgb(bgColor, 0.14f)
            } else {
                IconColorMath.darkenArgb(bgColor, 0.22f)
            }
            bgPaint.shader = LinearGradient(
                rect.left + rect.width() * 0.18f,
                rect.top,
                rect.right - rect.width() * 0.18f,
                rect.bottom,
                intArrayOf(topColor, bgColor, bottomColor),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        drawShapeOutline(
            canvas = canvas,
            shape = config.shape,
            rect = rect,
            paint = bgPaint,
            insetStroke = false,
        )

        if (config.depthEffect && rect.width() > 2f && rect.height() > 2f) {
            val glowRadius = min(rect.width(), rect.height()) * 0.54f
            val glowCenterY = rect.top + rect.height() * (if (isLight) 0.36f else 0.40f)
            val glowCenterColor = IconColorMath.withAlpha(0xFFFFFFFF.toInt(), if (isLight) 72 else 46)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    rect.centerX(),
                    glowCenterY,
                    glowRadius,
                    intArrayOf(glowCenterColor, IconColorMath.withAlpha(glowCenterColor, 14), 0),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            drawShapeOutline(
                canvas = canvas,
                shape = config.shape,
                rect = rect,
                paint = glowPaint,
                insetStroke = false,
            )
        }
    }

    internal fun drawBadgeBorder(canvas: Canvas, size: Int, config: IconStyleConfig) {
        if (!config.subtleBorder || config.shape == IconShape.NO_MASK) return
        val paletteColors = resolvePaletteColors(config)
        val bgColor = paletteColors.bgColor
        val borderColor = paletteColors.borderColor
        val isLight = IconColorMath.isLightColor(bgColor)
        val layout = computeLayoutMetrics(size, config, isContinuousScene = false)
        val rect = badgeRect(size, config.shape, config.iconScale)

        val rimTop = if (isLight) {
            IconColorMath.lightenArgb(bgColor, 0.85f)
        } else {
            IconColorMath.lightenArgb(borderColor, 0.28f)
        }
        val rimBottom = if (isLight) {
            IconColorMath.darkenArgb(borderColor, 0.16f)
        } else {
            IconColorMath.darkenArgb(borderColor, 0.28f)
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = layout.borderStrokeWidth
            if (config.depthEffect && rect.width() > 2f && rect.height() > 2f) {
                shader = LinearGradient(
                    rect.left,
                    rect.top,
                    rect.left,
                    rect.bottom,
                    intArrayOf(rimTop, borderColor, rimBottom),
                    floatArrayOf(0f, 0.44f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
        }
        drawShapeOutline(
            canvas = canvas,
            shape = config.shape,
            rect = rect,
            paint = borderPaint,
            insetStroke = true,
        )

        if (config.depthEffect && rect.width() > 8f && rect.height() > 8f) {
            val innerRect = clampedInsetRect(rect, layout.borderStrokeWidth * 1.15f)
            val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1f, layout.borderStrokeWidth * 0.45f)
                shader = LinearGradient(
                    innerRect.left,
                    innerRect.top,
                    innerRect.left,
                    innerRect.bottom,
                    intArrayOf(
                        IconColorMath.withAlpha(rimTop, if (isLight) 128 else 64),
                        0,
                        IconColorMath.withAlpha(0xFF000000.toInt(), if (isLight) 14 else 38),
                    ),
                    floatArrayOf(0f, 0.50f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            drawShapeOutline(
                canvas = canvas,
                shape = config.shape,
                rect = innerRect,
                paint = innerPaint,
                insetStroke = true,
            )
        }
    }

    private fun drawMonochromeGlyph(
        canvas: Canvas,
        mask: FloatArray,
        bounds: RectF,
        outputSize: Int,
        targetSpan: Float,
        glyphColor: Int,
        redAccent: Boolean,
        bgColor: Int = 0,
        borderColor: Int = 0,
        isLight: Boolean = false,
        hasBadge: Boolean = false,
        use3dDepth: Boolean = true,
        isTonalSubject: Boolean = false,
        activeAreaMask: FloatArray? = null,
    ) {
        val maskBmp = Bitmap.createBitmap(SAMPLE_SIZE, SAMPLE_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(mask.size)
        val tonalShadowColor = if (isLight) {
            IconColorMath.lightenArgb(glyphColor, 0.58f)
        } else {
            IconColorMath.darkenArgb(glyphColor, 0.78f)
        }
        for (i in mask.indices) {
            val tone = mask[i].coerceIn(0f, 1f)
            if (isTonalSubject) {
                val silAlpha = activeAreaMask?.get(i)?.coerceIn(0f, 1f)
                    ?: ((tone - 0.06f) / 0.16f).coerceIn(0f, 1f)
                val a = (silAlpha * 255f).roundToInt()
                val rgb = IconColorMath.blendArgb(tonalShadowColor, glyphColor, tone)
                pixels[i] = IconColorMath.withAlpha(rgb, a)
            } else {
                val a = (tone * 255f).roundToInt()
                pixels[i] = (a shl 24) or 0x00FFFFFF
            }
        }
        maskBmp.setPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        maskBmp.setHasMipMap(true)

        val srcW = max(1f, bounds.width())
        val srcH = max(1f, bounds.height())
        val scale = targetSpan / max(srcW, srcH)
        val dstW = srcW * scale
        val dstH = srcH * scale

        var massSum = 0.0
        var sumX = 0.0
        var sumY = 0.0
        val bMinX = bounds.left.toInt().coerceIn(0, SAMPLE_SIZE - 1)
        val bMaxX = (bounds.right.toInt() - 1).coerceIn(bMinX, SAMPLE_SIZE - 1)
        val bMinY = bounds.top.toInt().coerceIn(0, SAMPLE_SIZE - 1)
        val bMaxY = (bounds.bottom.toInt() - 1).coerceIn(bMinY, SAMPLE_SIZE - 1)
        for (y in bMinY..bMaxY) {
            val rowOff = y * SAMPLE_SIZE
            for (x in bMinX..bMaxX) {
                val w = mask[rowOff + x]
                if (w > 0.20f) {
                    val weight = w.toDouble()
                    massSum += weight
                    sumX += (x + 0.5) * weight
                    sumY += (y + 0.5) * weight
                }
            }
        }
        val maxShift = targetSpan * 0.055f
        val nudgeX = if (massSum > 0.0) {
            val massCx = (sumX / massSum).toFloat()
            ((bounds.centerX() - massCx) * scale * 0.30f).coerceIn(-maxShift, maxShift)
        } else {
            0f
        }
        val nudgeY = if (massSum > 0.0) {
            val massCy = (sumY / massSum).toFloat()
            ((bounds.centerY() - massCy) * scale * 0.30f).coerceIn(-maxShift, maxShift)
        } else {
            0f
        }
        val safeEdge = outputSize * 0.08f
        val centeredLeft = (outputSize - dstW) / 2f
        val centeredTop = (outputSize - dstH) / 2f
        val minLeft = min(safeEdge, centeredLeft)
        val maxLeft = max(centeredLeft, outputSize - safeEdge - dstW)
        val minTop = min(safeEdge, centeredTop)
        val maxTop = max(centeredTop, outputSize - safeEdge - dstH)
        val dstLeft = (centeredLeft + nudgeX).coerceIn(minLeft, maxLeft)
        val dstTop = (centeredTop + nudgeY).coerceIn(minTop, maxTop)

        val matrix = Matrix().apply {
            postTranslate(-bounds.left, -bounds.top)
            postScale(scale, scale)
            postTranslate(dstLeft, dstTop)
        }

        try {
            if (use3dDepth && hasBadge) {
                val shadowBmp = runCatching { maskBmp.extractAlpha() }.getOrNull()
                if (shadowBmp != null) {
                    try {
                        if (!isLight) {
                            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                                color = IconColorMath.withAlpha(
                                    IconColorMath.blendArgb(glyphColor, borderColor, 0.35f),
                                    28,
                                )
                                maskFilter = BlurMaskFilter(max(2f, outputSize * 0.032f), BlurMaskFilter.Blur.NORMAL)
                            }
                            canvas.drawBitmap(shadowBmp, matrix, haloPaint)
                        }

                        val shadowShiftY = outputSize * (if (isLight) 0.010f else 0.013f)
                        val shadowMatrix = Matrix(matrix).apply { postTranslate(0f, shadowShiftY) }
                        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                            color = if (isLight) {
                                IconColorMath.withAlpha(IconColorMath.darkenArgb(borderColor, 0.56f), 50)
                            } else {
                                IconColorMath.withAlpha(IconColorMath.darkenArgb(bgColor, 0.88f), 156)
                            }
                            maskFilter = BlurMaskFilter(
                                max(1.5f, outputSize * (if (isLight) 0.014f else 0.020f)),
                                BlurMaskFilter.Blur.NORMAL,
                            )
                        }
                        canvas.drawBitmap(shadowBmp, shadowMatrix, shadowPaint)
                    } finally {
                        shadowBmp.recycle()
                    }
                }
            }

            if (isTonalSubject) {
                canvas.drawBitmap(maskBmp, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else if (use3dDepth) {
                val glyphTop = if (isLight) {
                    IconColorMath.lightenArgb(glyphColor, 0.14f)
                } else {
                    IconColorMath.lightenArgb(glyphColor, 0.22f)
                }
                val glyphBottom = if (isLight) {
                    IconColorMath.darkenArgb(glyphColor, 0.18f)
                } else {
                    IconColorMath.darkenArgb(glyphColor, 0.10f)
                }
                val layerLeft = (dstLeft - 2f).coerceAtLeast(0f)
                val layerTop = (dstTop - 2f).coerceAtLeast(0f)
                val layerRight = (dstLeft + dstW + 2f).coerceAtMost(outputSize.toFloat())
                val layerBottom = (dstTop + dstH + 2f).coerceAtMost(outputSize.toFloat())
                val glyphSave = if (dstH > 2f && layerRight > layerLeft && layerBottom > layerTop) {
                    canvas.saveLayer(layerLeft, layerTop, layerRight, layerBottom, null)
                } else {
                    -1
                }
                if (glyphSave >= 0) {
                    canvas.drawBitmap(maskBmp, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                        shader = LinearGradient(
                            0f,
                            dstTop,
                            0f,
                            dstTop + dstH,
                            intArrayOf(glyphTop, glyphColor, glyphBottom),
                            floatArrayOf(0f, 0.46f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.drawRect(layerLeft, layerTop, layerRight, layerBottom, tintPaint)
                    canvas.restoreToCount(glyphSave)
                } else {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        colorFilter = PorterDuffColorFilter(glyphColor, PorterDuff.Mode.SRC_IN)
                    }
                    canvas.drawBitmap(maskBmp, matrix, paint)
                }
            } else {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = PorterDuffColorFilter(glyphColor, PorterDuff.Mode.SRC_IN)
                }
                canvas.drawBitmap(maskBmp, matrix, paint)
            }
        } finally {
            maskBmp.recycle()
        }

        if (redAccent) {
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ACCENT_RED }
            val dotR = outputSize * 0.036f
            canvas.drawCircle(outputSize * 0.74f, outputSize * 0.26f, dotR, accentPaint)
        }
    }

    private fun buildSquirclePath(rect: RectF): Path {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val rx = rect.width() / 2f
        val ry = rect.height() / 2f
        val path = Path()
        val steps = 72
        val n = 4.2 // superellipse exponent for smooth squircle
        for (i in 0 until steps) {
            val theta = (2.0 * Math.PI * i) / steps
            val cosT = kotlin.math.cos(theta)
            val sinT = kotlin.math.sin(theta)
            val x = cx + rx * kotlin.math.sign(cosT).toFloat() * abs(cosT).pow(2.0 / n).toFloat()
            val y = cy + ry * kotlin.math.sign(sinT).toFloat() * abs(sinT).pow(2.0 / n).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }


    internal fun percentileFromHist(hist: IntArray, total: Int, fraction: Float): Int =
        IconMaskMath.percentileFromHist(hist, total, fraction)

    internal fun percentileUnitFromHist256(hist: IntArray, total: Int, fraction: Float): Float =
        IconMaskMath.percentileUnitFromHist256(hist, total, fraction)

    internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float =
        IconMaskMath.smoothstep(edge0, edge1, x)

    internal fun exactEuclideanDistanceTransform(seeds: BooleanArray, w: Int, h: Int): FloatArray =
        IconMaskMath.exactEuclideanDistanceTransform(seeds, w, h)

    internal fun computeRobustBoundsArray(mask: FloatArray, w: Int, h: Int): IntArray =
        IconMaskMath.computeRobustBoundsArray(mask, w, h)

    private fun computeTightBounds(mask: FloatArray, w: Int, h: Int): RectF =
        IconMaskMath.computeTightBounds(mask, w, h)

    private fun drawDotMatrixGlyph(
        canvas: Canvas,
        mask: FloatArray,
        bounds: RectF,
        outputSize: Int,
        targetSpan: Float,
        glyphColor: Int,
        config: IconStyleConfig,
        isContinuousScene: Boolean = false,
        isTonalSubject: Boolean = false,
        accentDotColor: Int = ExtractionTuning.COLOR_ACCENT_RED,
        bgColor: Int = 0,
        isLight: Boolean = false,
        hasBadge: Boolean = false,
        use3dDepth: Boolean = true,
    ) = DotMatrixStyleRenderer.drawDotMatrixGlyph(
        canvas, mask, bounds, outputSize, targetSpan, glyphColor, config,
        isContinuousScene, isTonalSubject, accentDotColor, bgColor, isLight, hasBadge, use3dDepth,
    )

    internal fun prepareDotMatrixMask(
        mask: FloatArray,
        w: Int,
        h: Int,
        stepPx: Float,
    ): FloatArray = DotMatrixStyleRenderer.prepareDotMatrixMask(mask, w, h, stepPx)

    internal fun sampleDotMatrixGrid(
        mask: FloatArray,
        maskSize: Int,
        gridN: Int,
        boundsLeft: Float,
        boundsTop: Float,
        boundsRight: Float,
        boundsBottom: Float,
        dstLeft: Float,
        dstTop: Float,
        scale: Float,
        startX: Float,
        startY: Float,
        cell: Float,
        isContinuousScene: Boolean = false,
    ): Array<FloatArray> = DotMatrixStyleRenderer.sampleDotMatrixGrid(
        mask, maskSize, gridN, boundsLeft, boundsTop, boundsRight, boundsBottom,
        dstLeft, dstTop, scale, startX, startY, cell, isContinuousScene,
    )

    internal fun computeGlyphLineMask(
        mask: FloatArray,
        w: Int,
        h: Int,
        glyphSpan: Float = 0f,
        isContinuousScene: Boolean = false,
        activeAreaMask: FloatArray? = null,
    ): FloatArray = GlyphLineStyleRenderer.computeGlyphLineMask(
        mask, w, h, glyphSpan, isContinuousScene, activeAreaMask,
    )

    private fun renderColorSceneGlyphLineMask(
        drawable: Drawable,
        activeAreaMask: FloatArray?,
        sceneShape: SceneShape,
        useIsolatedForeground: Boolean = false,
    ): FloatArray = GlyphLineStyleRenderer.renderColorSceneGlyphLineMask(
        drawable, activeAreaMask, sceneShape, useIsolatedForeground,
    )

    internal fun computeColorSceneGlyphLinesFromPixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        activeAreaMask: FloatArray? = null,
        sceneShape: SceneShape = SceneShape.CIRCLE,
    ): FloatArray = GlyphLineStyleRenderer.computeColorSceneGlyphLinesFromPixels(
        pixels, w, h, activeAreaMask, sceneShape,
    )

    private fun computeChromaAwareSceneToneMask(
        drawable: Drawable,
        baseMask: FloatArray,
        activeAreaMask: FloatArray?,
        invert: Boolean,
        useIsolatedForeground: Boolean = false,
    ): FloatArray = GlyphLineStyleRenderer.computeChromaAwareSceneToneMask(
        drawable, baseMask, activeAreaMask, invert, useIsolatedForeground,
    )

    internal fun computeSolidGraphicMask(
        mask: FloatArray,
        activeAreaMask: FloatArray?,
        w: Int,
        h: Int,
        isContinuousScene: Boolean,
        contrast: Float = 1.25f,
    ): FloatArray = IconSolidMaskExtractor.computeSolidGraphicMask(
        mask, activeAreaMask, w, h, isContinuousScene, contrast,
    )

    internal fun stripThinOuterFrameBorder(mask: FloatArray, w: Int, h: Int): FloatArray =
        IconSolidMaskExtractor.stripThinOuterFrameBorder(mask, w, h)

    internal fun stripUniformTranslucentMonoPlate(mask: FloatArray, w: Int, h: Int): FloatArray? =
        IconSolidMaskExtractor.stripUniformTranslucentMonoPlate(mask, w, h)

    private fun buildEnclosedContainerMaskFromPlateDiff(
        plateDiff: FloatArray,
        strippedWeight: FloatArray,
        w: Int,
        h: Int,
    ): BooleanArray = IconSolidMaskExtractor.buildEnclosedContainerMaskFromPlateDiff(
        plateDiff, strippedWeight, w, h,
    )

    private fun extractWhiteEmblemOnGlossyContainer(
        containerMask: BooleanArray,
        rArr: FloatArray,
        gArr: FloatArray,
        bArr: FloatArray,
        lum: FloatArray,
        w: Int,
        h: Int,
    ): FloatArray? = IconSolidMaskExtractor.extractWhiteEmblemOnGlossyContainer(
        containerMask, rArr, gArr, bArr, lum, w, h,
    )

    private fun applyChromaAwareFallbackBw(bitmap: Bitmap, invertGlyph: Boolean) =
        IconSolidMaskExtractor.applyChromaAwareFallbackBw(bitmap, invertGlyph)

    internal fun applyChromaAwareFallbackBwFromPixels(pixels: IntArray, invertGlyph: Boolean) =
        IconSolidMaskExtractor.applyChromaAwareFallbackBwFromPixels(pixels, invertGlyph)
}
