package com.iconsmith.studio.engine

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser

data class BuiltinGlyph(
    val id: String,
    val label: String,
    val pathData: String,
)

/**
 * Curated set of 16 clean 24x24 geometric symbols that users can substitute for noisy game
 * or illustrative icons before applying Classic, Dot Matrix, or Glyph Line rendering.
 */
object StudioGlyphLibrary {

    const val PREFIX_BUILTIN = "builtin:"
    const val PREFIX_FILE = "file:"

    val ALL: List<BuiltinGlyph> = listOf(
        BuiltinGlyph(
            id = "game",
            label = "Game",
            pathData = "M21 6H3c-1.1 0-2 .9-2 2v8c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2zm-10 7H8v3H6v-3H3v-2h3V8h2v3h3v2zm4.5 2c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5zm4-3c-.83 0-1.5-.67-1.5-1.5S18.67 9 19.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
        ),
        BuiltinGlyph(
            id = "camera",
            label = "Camera",
            pathData = "M9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z",
        ),
        BuiltinGlyph(
            id = "music",
            label = "Music",
            pathData = "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z",
        ),
        BuiltinGlyph(
            id = "chat",
            label = "Chat",
            pathData = "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2z",
        ),
        BuiltinGlyph(
            id = "mail",
            label = "Mail",
            pathData = "M20 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 4l-8 5-8-5V6l8 5 8-5v2z",
        ),
        BuiltinGlyph(
            id = "browser",
            label = "Web",
            pathData = "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-1 17.93c-3.95-.49-7-3.85-7-7.93 0-.62.08-1.21.21-1.79L9 15v1c0 1.1.9 2 2 2v1.93zm6.9-2.54c-.26-.81-1-1.39-1.9-1.39h-1v-3c0-.55-.45-1-1-1H8v-2h2c.55 0 1-.45 1-1V7h2c1.1 0 2-.9 2-2v-.41c2.93 1.19 5 4.06 5 7.41 0 2.08-.8 3.97-2.1 5.39z",
        ),
        BuiltinGlyph(
            id = "calendar",
            label = "Calendar",
            pathData = "M19 3h-1V1h-2v2H8V1H6v2H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 16H5V8h14v11z",
        ),
        BuiltinGlyph(
            id = "clock",
            label = "Clock",
            pathData = "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67V7z",
        ),
        BuiltinGlyph(
            id = "folder",
            label = "Files",
            pathData = "M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z",
        ),
        BuiltinGlyph(
            id = "terminal",
            label = "Code",
            pathData = "M20 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zM7.5 17l-1.4-1.4L9.7 12 6.1 8.4 7.5 7l5 5-5 5zm9.5 0h-6v-2h6v2z",
        ),
        BuiltinGlyph(
            id = "wallet",
            label = "Wallet",
            pathData = "M21 18v1c0 1.1-.9 2-2 2H5c-1.11 0-2-.9-2-2V5c0-1.1.89-2 2-2h14c1.1 0 2 .9 2 2v1h-9c-1.11 0-2 .9-2 2v8c0 1.1.89 2 2 2h9zm-9-2h10V8H12v8zm4-2.5c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
        ),
        BuiltinGlyph(
            id = "map",
            label = "Map",
            pathData = "M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5c-1.38 0-2.5-1.12-2.5-2.5S10.62 6.5 12 6.5s2.5 1.12 2.5 2.5S13.38 11.5 12 11.5z",
        ),
        BuiltinGlyph(
            id = "phone",
            label = "Phone",
            pathData = "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z",
        ),
        BuiltinGlyph(
            id = "video",
            label = "Video",
            pathData = "M17 10.5V7c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v10c0 .55.45 1 1 1h12c.55 0 1-.45 1-1v-3.5l4 4v-11l-4 4z",
        ),
        BuiltinGlyph(
            id = "star",
            label = "Star",
            pathData = "M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z",
        ),
        BuiltinGlyph(
            id = "bolt",
            label = "Bolt",
            pathData = "M7 2v11h3v9l7-12h-4l4-8z",
        ),
    )

    private val BY_ID: Map<String, BuiltinGlyph> = ALL.associateBy { it.id }

    fun findBuiltin(idOrPrefixed: String): BuiltinGlyph? {
        val rawId = idOrPrefixed.removePrefix(PREFIX_BUILTIN)
        return BY_ID[rawId]
    }

    fun renderBuiltinGlyphBitmap(idOrPrefixed: String, sizePx: Int = 256): Bitmap? {
        val glyph = findBuiltin(idOrPrefixed) ?: return null
        val path = try {
            PathParser.createPathFromPathData(glyph.pathData)
        } catch (_: Throwable) {
            return null
        } ?: return null

        val safeSize = sizePx.coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        val maxDim = maxOf(bounds.width(), bounds.height(), 1f)
        val targetSpan = safeSize * 0.64f
        val scale = targetSpan / maxDim

        val matrix = Matrix().apply {
            postTranslate(-bounds.centerX(), -bounds.centerY())
            postScale(scale, scale)
            postTranslate(safeSize / 2f, safeSize / 2f)
        }
        path.transform(matrix)

        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawPath(path, paint)
        return bmp
    }

    fun renderBuiltinGlyphDrawable(
        idOrPrefixed: String,
        resources: Resources,
        sizePx: Int = 256,
    ): Drawable? {
        val bmp = renderBuiltinGlyphBitmap(idOrPrefixed, sizePx) ?: return null
        return BitmapDrawable(resources, bmp)
    }
}
