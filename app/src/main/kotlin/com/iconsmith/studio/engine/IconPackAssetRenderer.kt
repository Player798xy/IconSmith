package com.iconsmith.studio.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

/**
 * Renders IconSmith pack-level assets (the generated pack's own launcher badge,
 * appfilter fallback back/mask/upon bitmaps, and the 31 dynamic calendar day icons).
 */
internal object IconPackAssetRenderer {

    fun renderPackLauncherIcon(size: Int = IconStyleRenderer.OUTPUT_SIZE): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0C0E.toInt() }
        val r = size * 0.44f
        val cx = size / 2f
        val cy = size / 2f
        canvas.drawCircle(cx, cy, r, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = IconStyleRenderer.COLOR_DARK_BORDER
            style = Paint.Style.STROKE
            strokeWidth = max(2f, size * 0.015f)
        }
        canvas.drawCircle(cx, cy, r, borderPaint)

        // Map 108dp adaptive safe-zone (radius 36 around 54,54) into the AMOLED badge circle
        val scale = r / 36f
        fun sx(v: Float): Float = cx + (v - 54f) * scale
        fun sy(v: Float): Float = cy + (v - 54f) * scale

        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3F3F5.toInt() }
        val anvilPath = Path().apply {
            moveTo(sx(26f), sy(53f))
            lineTo(sx(78f), sy(53f))
            lineTo(sx(78f), sy(59f))
            lineTo(sx(64f), sy(59f))
            lineTo(sx(64f), sy(67f))
            lineTo(sx(72f), sy(73.5f))
            lineTo(sx(72f), sy(77f))
            lineTo(sx(36f), sy(77f))
            lineTo(sx(36f), sy(73.5f))
            lineTo(sx(44f), sy(67f))
            lineTo(sx(44f), sy(60f))
            cubicTo(
                sx(35.5f), sy(60f),
                sx(29f), sy(57f),
                sx(26f), sy(53f),
            )
            close()
        }
        canvas.drawPath(anvilPath, inkPaint)

        val tilePath = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRoundRect(
                RectF(sx(42f), sy(29f), sx(59f), sy(46f)),
                4f * scale,
                4f * scale,
                Path.Direction.CW,
            )
            addRoundRect(
                RectF(sx(46.2f), sy(33.2f), sx(54.8f), sy(41.8f)),
                2f * scale,
                2f * scale,
                Path.Direction.CW,
            )
        }
        canvas.drawPath(tilePath, inkPaint)

        val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = IconStyleRenderer.COLOR_ACCENT_RED
        }
        canvas.drawCircle(sx(67.5f), sy(37.5f), 4.2f * scale, sparkPaint)
        return bmp
    }

    fun renderFallbackIconBack(
        config: IconStyleConfig,
        size: Int = IconStyleRenderer.OUTPUT_SIZE,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        IconStyleRenderer.drawBadge(canvas, size, config)
        return bmp
    }

    fun renderFallbackIconUpon(
        config: IconStyleConfig,
        size: Int = IconStyleRenderer.OUTPUT_SIZE,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        IconStyleRenderer.drawBadgeBorder(canvas, size, config)
        return bmp
    }

    fun renderFallbackIconMask(
        config: IconStyleConfig,
        size: Int = IconStyleRenderer.OUTPUT_SIZE,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val rect = IconStyleRenderer.badgeRect(size, config.shape, config.iconScale)
        IconStyleRenderer.drawShapeOutline(canvas, config.shape, rect, paint, insetStroke = false)
        return bmp
    }

    fun renderCalendarDayIcon(
        day: Int,
        config: IconStyleConfig,
        outputSize: Int = IconStyleRenderer.OUTPUT_SIZE,
    ): Bitmap {
        val safeDay = day.coerceIn(1, 31)
        val safeSize = outputSize.coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        IconStyleRenderer.drawBadge(canvas, safeSize, config)

        val palette = IconStyleRenderer.resolvePaletteColors(config)
        val badge = IconStyleRenderer.badgeRect(safeSize, config.shape, config.iconScale)
        val badgeSpan = min(badge.width(), badge.height())
        val cx = badge.centerX()
        val cy = badge.centerY()

        // Subtle header binding bar/rings near the top of the calendar glyph
        val headerY = cy - badgeSpan * (0.20f * config.glyphScale / IconStyleConfig.DEFAULT_GLYPH_SCALE)
        val ringOffset = badgeSpan * (0.11f * config.glyphScale / IconStyleConfig.DEFAULT_GLYPH_SCALE)
        val ringRadius = max(2f, badgeSpan * 0.022f)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (config.redAccent) palette.accentDotColor else IconColorMath.withAlpha(palette.glyphColor, 180)
        }
        canvas.drawCircle(cx - ringOffset, headerY, ringRadius, accentPaint)
        canvas.drawCircle(cx + ringOffset, headerY, ringRadius, accentPaint)

        val text = safeDay.toString()
        val textSizePx = badgeSpan * 0.40f * (config.glyphScale / IconStyleConfig.DEFAULT_GLYPH_SCALE).coerceIn(0.65f, 1.45f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.glyphColor
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textBounds = Rect()
        textPaint.getTextBounds(text, 0, text.length, textBounds)
        val baselineY = cy + badgeSpan * 0.06f - textBounds.exactCenterY()
        canvas.drawText(text, cx, baselineY, textPaint)

        return bmp
    }
}
