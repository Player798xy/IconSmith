package com.iconsmith.studio.engine

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class IconStyleMode(val displayName: String, val subtitle: String) {
    MONOCHROME("Classic", "Minimalist monochrome"),
    DOT_MATRIX("Dot Matrix", "Signature dot-matrix grid"),
    GLYPH_OUTLINE("Glyph Line", "Minimalist edge outline"),
}

@Immutable
data class SolidColorSwatch(
    val name: String,
    val argb: Int,
)

object SolidColorSwatches {
    val ALL: List<SolidColorSwatch> = listOf(
        SolidColorSwatch("Black", 0xFF000000.toInt()),
        SolidColorSwatch("Purple", 0xFFB81CC4.toInt()),
        SolidColorSwatch("Red", 0xFFF43636.toInt()),
        SolidColorSwatch("Deep Orange", 0xFFFF5722.toInt()),
        SolidColorSwatch("Orange", 0xFFFF9800.toInt()),
        SolidColorSwatch("Yellow", 0xFFFFC107.toInt()),
        SolidColorSwatch("White", 0xFFFFFFFF.toInt()),
        SolidColorSwatch("Indigo", 0xFF673AB7.toInt()),
        SolidColorSwatch("Blue", 0xFF216FF3.toInt()),
        SolidColorSwatch("Sky", 0xFF03A9F4.toInt()),
        SolidColorSwatch("Cyan", 0xFF00D4D4.toInt()),
        SolidColorSwatch("Green", 0xFF38B13D.toInt()),
    )
}

enum class IconShape(val displayName: String) {
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded"),
    NO_MASK("Full Bleed"),
}

enum class SceneShape(val displayName: String) {
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded"),
    SQUARE("Square"),
}

@Immutable
data class IconStyleConfig(
    val mode: IconStyleMode = IconStyleMode.MONOCHROME,
    val bgColor: Int = DEFAULT_BG_COLOR,
    val glyphColor: Int = DEFAULT_GLYPH_COLOR,
    val shape: IconShape = IconShape.CIRCLE,
    val sceneShape: SceneShape = SceneShape.CIRCLE,
    val dotGridSize: Int = 25,
    val glyphScale: Float = DEFAULT_GLYPH_SCALE,
    val iconScale: Float = DEFAULT_ICON_SCALE,
    val contrast: Float = 1.25f,
    val redAccent: Boolean = false,
    val subtleBorder: Boolean = true,
    val invertGlyph: Boolean = false,
    val depthEffect: Boolean = false,
    val fallbackBw: Boolean = true,
    val fallbackTint: Boolean = false,
    val glyphLineClassicFallback: Boolean = false,
    val customGlyphId: String? = null,
) {
    fun withBadgeShape(newShape: IconShape): IconStyleConfig {
        val syncedScene = when (newShape) {
            IconShape.CIRCLE -> SceneShape.CIRCLE
            IconShape.SQUIRCLE -> SceneShape.SQUIRCLE
            IconShape.ROUNDED_SQUARE -> SceneShape.ROUNDED_SQUARE
            IconShape.NO_MASK -> sceneShape
        }
        return copy(shape = newShape, sceneShape = syncedScene)
    }

    companion object {
        const val MIN_ICON_SCALE = 0.56f
        const val DEFAULT_ICON_SCALE = 0.88f
        const val MAX_ICON_SCALE = 1.00f
        const val MIN_GLYPH_SCALE = 0.38f
        const val DEFAULT_GLYPH_SCALE = 0.56f
        const val MAX_GLYPH_SCALE = 0.82f

        const val DEFAULT_BG_COLOR = 0xFF000000.toInt()
        const val DEFAULT_GLYPH_COLOR = 0xFFFFFFFF.toInt()
        const val DEFAULT_DARK_GLYPH = 0xFF141518.toInt()
    }
}

object IconColorMath {
    fun opaque(argb: Int): Int = (0xFF shl 24) or (argb and 0x00FFFFFF)

    fun relativeLuminance(argb: Int): Float {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    fun isLightColor(argb: Int): Boolean = relativeLuminance(argb) >= 0.72f

    fun deriveBorderColor(bgArgb: Int): Int {
        val solid = opaque(bgArgb)
        val luma = relativeLuminance(solid)
        return when {
            luma < 0.14f -> lightenArgb(solid, 0.22f)
            luma > 0.85f -> darkenArgb(solid, 0.14f)
            else -> lightenArgb(solid, 0.16f)
        }
    }

    /**
     * Prevents an invisible icon when selecting a background color that closely matches
     * the current glyph color (e.g., picking white fill while the icon is white), while
     * preserving intentional combinations such as white on yellow or dark on navy blue.
     */
    fun autoContrastingGlyph(bgArgb: Int, currentGlyphArgb: Int): Int {
        val bg = opaque(bgArgb)
        val glyph = opaque(currentGlyphArgb)
        val dr = ((bg ushr 16) and 0xFF) - ((glyph ushr 16) and 0xFF)
        val dg = ((bg ushr 8) and 0xFF) - ((glyph ushr 8) and 0xFF)
        val db = (bg and 0xFF) - (glyph and 0xFF)
        val channelDist = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
        val lumaDiff = abs(relativeLuminance(bg) - relativeLuminance(glyph))
        if (channelDist < 55f && lumaDiff < 0.14f) {
            return if (relativeLuminance(bg) >= 0.55f) {
                IconStyleConfig.DEFAULT_DARK_GLYPH
            } else {
                IconStyleConfig.DEFAULT_GLYPH_COLOR
            }
        }
        return glyph
    }

    fun blendArgb(baseArgb: Int, overlayArgb: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val a0 = (baseArgb ushr 24) and 0xFF
        val r0 = (baseArgb ushr 16) and 0xFF
        val g0 = (baseArgb ushr 8) and 0xFF
        val b0 = baseArgb and 0xFF

        val a1 = (overlayArgb ushr 24) and 0xFF
        val r1 = (overlayArgb ushr 16) and 0xFF
        val g1 = (overlayArgb ushr 8) and 0xFF
        val b1 = overlayArgb and 0xFF

        val a = (a0 + (a1 - a0) * t).roundToInt().coerceIn(0, 255)
        val r = (r0 + (r1 - r0) * t).roundToInt().coerceIn(0, 255)
        val g = (g0 + (g1 - g0) * t).roundToInt().coerceIn(0, 255)
        val b = (b0 + (b1 - b0) * t).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun lightenArgb(argb: Int, amount: Float): Int =
        blendArgb(argb, (argb and 0xFF000000.toInt()) or 0x00FFFFFF, amount)

    fun darkenArgb(argb: Int, amount: Float): Int =
        blendArgb(argb, argb and 0xFF000000.toInt(), amount)

    fun withAlpha(argb: Int, alpha: Int): Int =
        ((alpha.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF))

    fun resolveFallbackTintColor(bgArgb: Int, glyphArgb: Int): Int {
        val solidBg = opaque(bgArgb)
        val solidGlyph = opaque(glyphArgb)
        val bgSat = argbToHsv(solidBg)[1]
        val glyphSat = argbToHsv(solidGlyph)[1]
        return when {
            bgSat >= 0.16f -> solidBg
            glyphSat >= 0.16f -> solidGlyph
            else -> solidBg
        }
    }

    fun formatHexRgb(argb: Int): String {
        val rgb = argb and 0x00FFFFFF
        return "#%06X".format(rgb)
    }

    fun argbToHsv(argb: Int): FloatArray {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val h = when {
            delta < 0.0001f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { ((it % 360f) + 360f) % 360f }
        val s = if (maxC < 0.0001f) 0f else (delta / maxC).coerceIn(0f, 1f)
        val v = maxC.coerceIn(0f, 1f)
        return floatArrayOf(h, s, v)
    }

    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val sector = h / 60f
        val x = c * (1f - abs((sector % 2f) - 1f))
        val m = v - c
        val (rf, gf, bf) = when {
            sector < 1f -> Triple(c, x, 0f)
            sector < 2f -> Triple(x, c, 0f)
            sector < 3f -> Triple(0f, c, x)
            sector < 4f -> Triple(0f, x, c)
            sector < 5f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
