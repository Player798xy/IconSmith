package com.iconsmith.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioGlyphLibraryTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun allBuiltinGlyphs_haveUniqueIdsAndParseForBothAndroidAndCompose() {
        assertTrue("Expected at least 45 built-in glyphs", StudioGlyphLibrary.ALL.size >= 45)
        val ids = StudioGlyphLibrary.ALL.map { it.id }
        assertEquals("Glyph IDs must be unique", ids.size, ids.toSet().size)

        val legacyIds = listOf(
            "game", "camera", "music", "chat", "mail", "browser", "calendar", "clock",
            "folder", "terminal", "wallet", "map", "phone", "video", "star", "bolt",
        )
        for (legacyId in legacyIds) {
            assertNotNull("Legacy glyph '$legacyId' must remain present", StudioGlyphLibrary.findBuiltin(legacyId))
        }

        for (glyph in StudioGlyphLibrary.ALL) {
            val vector = StudioGlyphLibrary.toImageVector(glyph)
            assertTrue("Vector for '${glyph.id}' should not be empty", vector.root.size > 0)

            val bmp = StudioGlyphLibrary.renderBuiltinGlyphBitmap(glyph.id, 128)
            assertNotNull("Bitmap for '${glyph.id}' must not be null", bmp)
            val rendered = bmp!!
            try {
                val pixels = IntArray(rendered.width * rendered.height)
                rendered.getPixels(pixels, 0, rendered.width, 0, 0, rendered.width, rendered.height)
                val opaqueRatio = pixels.count { ((it ushr 24) and 0xFF) > 128 }.toFloat() / pixels.size
                assertTrue(
                    "Glyph '${glyph.id}' opaque ratio $opaqueRatio out of expected range 0.04..0.75",
                    opaqueRatio in 0.04f..0.75f,
                )
            } finally {
                rendered.recycle()
            }
        }
    }

    @Test
    fun allBuiltinGlyphs_renderVisibleForegroundInAllThreeStyles() {
        val baseConfig = IconStyleConfig(
            bgColor = Color.BLACK,
            glyphColor = Color.WHITE,
        )
        for (glyph in StudioGlyphLibrary.ALL) {
            val drawable = StudioGlyphLibrary.renderBuiltinGlyphDrawable(glyph.id, context.resources, 256)
            assertNotNull("Drawable for '${glyph.id}' must not be null", drawable)
            val safeDrawable = drawable!!
            val extraction = IconStyleRenderer.extractMonochromeAlphaResult(
                drawable = safeDrawable,
                contrast = baseConfig.contrast,
                invertGlyph = baseConfig.invertGlyph,
            )

            for (mode in IconStyleMode.entries) {
                val rendered = IconStyleRenderer.composeIconBitmap(
                    drawable = safeDrawable,
                    extraction = extraction,
                    config = baseConfig.copy(mode = mode),
                    outputSize = 128,
                )
                try {
                    val pixels = IntArray(rendered.width * rendered.height)
                    rendered.getPixels(pixels, 0, rendered.width, 0, 0, rendered.width, rendered.height)
                    var innerTotal = 0
                    var innerBright = 0
                    for (y in 20 until 108) {
                        val row = y * rendered.width
                        for (x in 20 until 108) {
                            innerTotal++
                            val c = pixels[row + x]
                            val r = (c ushr 16) and 0xFF
                            val a = (c ushr 24) and 0xFF
                            if (a > 180 && r > 160) {
                                innerBright++
                            }
                        }
                    }
                    val brightRatio = innerBright.toFloat() / innerTotal.coerceAtLeast(1)
                    assertTrue(
                        "Glyph '${glyph.id}' in mode $mode rendered blank/too faint (brightRatio=$brightRatio)",
                        brightRatio >= 0.015f,
                    )
                } finally {
                    rendered.recycle()
                }
            }
        }
    }

    @Test
    fun customImageGlyph_flatWhiteTransparentPng_doesNotVanish() {
        val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRoundRect(RectF(42f, 42f, 214f, 214f), 28f, 28f, paint)
        val drawable = BitmapDrawable(context.resources, bmp)

        val extraction = IconStyleRenderer.extractCustomImageGlyphResult(
            drawable = drawable,
            contrast = 1.0f,
            invertGlyph = false,
        )
        val rendered = IconStyleRenderer.composeIconBitmap(
            drawable = drawable,
            extraction = extraction,
            config = IconStyleConfig(
                mode = IconStyleMode.MONOCHROME,
                bgColor = Color.BLACK,
                glyphColor = Color.WHITE,
            ),
            outputSize = 128,
        )
        try {
            val pixels = IntArray(rendered.width * rendered.height)
            rendered.getPixels(pixels, 0, rendered.width, 0, 0, rendered.width, rendered.height)
            val brightRatio = pixels.count { ((it ushr 16) and 0xFF) > 160 && ((it ushr 24) and 0xFF) > 180 }
                .toFloat() / pixels.size
            assertTrue("Custom flat transparent PNG should remain visible, got ratio=$brightRatio", brightRatio >= 0.08f)
        } finally {
            rendered.recycle()
        }
    }
}
