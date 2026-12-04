package com.iconsmith.studio.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SiteShowcaseExporterTest {

    private data class PalettePreset(
        val key: String,
        val hex: Int,
    )

    private data class ShowcaseSource(
        val id: String,
        val drawable: AdaptiveIconDrawable,
    )

    private class VectorCanvasDrawable(
        private val painter: (Canvas, Float) -> Unit,
    ) : Drawable() {
        private val state = object : ConstantState() {
            override fun newDrawable(): Drawable = VectorCanvasDrawable(painter)
            override fun getChangingConfigurations(): Int = 0
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val save = canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            painter(canvas, min(w, h))
            canvas.restoreToCount(save)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun getIntrinsicWidth(): Int = 512
        override fun getIntrinsicHeight(): Int = 512
        override fun getConstantState(): ConstantState = state
    }

    @Test
    fun exportShowcaseRenderStrips() {
        Assume.assumeTrue(
            "Run with -DgenerateSiteAssets=true",
            java.lang.Boolean.getBoolean("generateSiteAssets"),
        )

        val outputDir = resolveOutputDir()
        if (outputDir.exists()) {
            outputDir.listFiles()?.forEach { child ->
                if (child.isFile && (child.name.endsWith(".png") || child.name == "manifest.json")) {
                    child.delete()
                }
            }
        } else {
            outputDir.mkdirs()
        }

        val sources = buildShowcaseSources()
        assertEquals(listOf("camera", "music", "compass", "calendar", "messages", "arcade"), sources.map { it.id })

        // Verify engine classification matches showcase intent before baking all strips
        for (src in sources) {
            val extraction = IconStyleRenderer.extractGlyphResult(src.drawable, 1.25f, invertGlyph = false)
            if (src.id == "arcade") {
                assertTrue("arcade must classify as continuous scene", extraction.isContinuousScene)
            } else {
                assertFalse("${src.id} must classify as isolated/geometric graphic", extraction.isContinuousScene)
            }
        }

        val tileSize = 192
        val palettes = listOf(
            PalettePreset("black", 0xFF000000.toInt()),
            PalettePreset("white", 0xFFFFFFFF.toInt()),
            PalettePreset("red", 0xFFF43636.toInt()),
            PalettePreset("blue", 0xFF216FF3.toInt()),
            PalettePreset("cyan", 0xFF00D4D4.toInt()),
            PalettePreset("green", 0xFF38B13D.toInt()),
        )
        val modes = listOf(
            "classic" to IconStyleMode.MONOCHROME,
            "dot_matrix" to IconStyleMode.DOT_MATRIX,
            "glyph_line" to IconStyleMode.GLYPH_OUTLINE,
        )
        val shapes = listOf(
            "circle" to IconShape.CIRCLE,
            "squircle" to IconShape.SQUIRCLE,
            "rounded" to IconShape.ROUNDED_SQUARE,
            "no_mask" to IconShape.NO_MASK,
        )

        var fileCount = 0

        // 1. Original launcher-clipped strip
        exportOriginalStrip(sources, File(outputDir, "orig.png"), tileSize)
        fileCount++

        // 2. Hero strips (mode x shape x palette x normal/swap)
        for ((modeKey, modeEnum) in modes) {
            for ((shapeKey, shapeEnum) in shapes) {
                for (palette in palettes) {
                    val normalGlyph = IconColorMath.autoContrastingGlyph(
                        palette.hex,
                        IconStyleConfig.DEFAULT_GLYPH_COLOR,
                    )
                    val normalCfg = IconStyleConfig(
                        mode = modeEnum,
                        bgColor = palette.hex,
                        glyphColor = normalGlyph,
                    ).withBadgeShape(shapeEnum)
                    exportRenderedStrip(
                        sources = sources,
                        config = normalCfg,
                        outFile = File(outputDir, "hero_${modeKey}_${shapeKey}_${palette.key}.png"),
                        tileSize = tileSize,
                    )
                    fileCount++

                    val swapCfg = IconStyleConfig(
                        mode = modeEnum,
                        bgColor = normalGlyph,
                        glyphColor = palette.hex,
                    ).withBadgeShape(shapeEnum)
                    exportRenderedStrip(
                        sources = sources,
                        config = swapCfg,
                        outFile = File(outputDir, "hero_${modeKey}_${shapeKey}_${palette.key}_swap.png"),
                        tileSize = tileSize,
                    )
                    fileCount++
                }
            }
        }

        // 3. Styles-chapter feature strips
        for (grid in listOf(17, 25, 33)) {
            exportRenderedStrip(
                sources = sources,
                config = IconStyleConfig(
                    mode = IconStyleMode.DOT_MATRIX,
                    bgColor = 0xFF000000.toInt(),
                    glyphColor = 0xFFFFFFFF.toInt(),
                    dotGridSize = grid,
                ).withBadgeShape(IconShape.CIRCLE),
                outFile = File(outputDir, "dot_density_$grid.png"),
                tileSize = tileSize,
            )
            fileCount++
        }

        exportRenderedStrip(
            sources = sources,
            config = IconStyleConfig(
                mode = IconStyleMode.GLYPH_OUTLINE,
                bgColor = 0xFF000000.toInt(),
                glyphColor = 0xFFFFFFFF.toInt(),
                glyphLineClassicFallback = false,
            ).withBadgeShape(IconShape.CIRCLE),
            outFile = File(outputDir, "glyph_nonsvg_outline.png"),
            tileSize = tileSize,
        )
        fileCount++

        exportRenderedStrip(
            sources = sources,
            config = IconStyleConfig(
                mode = IconStyleMode.GLYPH_OUTLINE,
                bgColor = 0xFF000000.toInt(),
                glyphColor = 0xFFFFFFFF.toInt(),
                glyphLineClassicFallback = true,
                fallbackBw = true,
            ).withBadgeShape(IconShape.CIRCLE),
            outFile = File(outputDir, "glyph_nonsvg_classic.png"),
            tileSize = tileSize,
        )
        fileCount++

        // 4. App Inspector strips (all CIRCLE, 6 palettes, flat & depth)
        val depths = listOf("flat" to false, "depth" to true)
        val classicFallbacks = listOf(
            Triple("bw", true, false),
            Triple("color", false, false),
            Triple("tint", true, true),
        )

        for ((depthKey, depthEnabled) in depths) {
            for (palette in palettes) {
                val glyph = IconColorMath.autoContrastingGlyph(
                    palette.hex,
                    IconStyleConfig.DEFAULT_GLYPH_COLOR,
                )

                for ((fbKey, fbBw, fbTint) in classicFallbacks) {
                    exportRenderedStrip(
                        sources = sources,
                        config = IconStyleConfig(
                            mode = IconStyleMode.MONOCHROME,
                            bgColor = palette.hex,
                            glyphColor = glyph,
                            depthEffect = depthEnabled,
                            fallbackBw = fbBw,
                            fallbackTint = fbTint,
                        ).withBadgeShape(IconShape.CIRCLE),
                        outFile = File(outputDir, "insp_classic_${depthKey}_${fbKey}_${palette.key}.png"),
                        tileSize = tileSize,
                    )
                    fileCount++
                }

                for (grid in listOf(17, 25, 33)) {
                    exportRenderedStrip(
                        sources = sources,
                        config = IconStyleConfig(
                            mode = IconStyleMode.DOT_MATRIX,
                            bgColor = palette.hex,
                            glyphColor = glyph,
                            depthEffect = depthEnabled,
                            dotGridSize = grid,
                        ).withBadgeShape(IconShape.CIRCLE),
                        outFile = File(outputDir, "insp_dot_${depthKey}_${grid}_${palette.key}.png"),
                        tileSize = tileSize,
                    )
                    fileCount++
                }

                for ((glyphFbKey, classicFallback) in listOf("outline" to false, "classic" to true)) {
                    exportRenderedStrip(
                        sources = sources,
                        config = IconStyleConfig(
                            mode = IconStyleMode.GLYPH_OUTLINE,
                            bgColor = palette.hex,
                            glyphColor = glyph,
                            depthEffect = depthEnabled,
                            glyphLineClassicFallback = classicFallback,
                            fallbackBw = true,
                        ).withBadgeShape(IconShape.CIRCLE),
                        outFile = File(outputDir, "insp_glyph_${depthKey}_${glyphFbKey}_${palette.key}.png"),
                        tileSize = tileSize,
                    )
                    fileCount++
                }
            }
        }

        writeManifest(File(outputDir, "manifest.json"), tileSize, sources, palettes)
        assertEquals(246, fileCount)
    }

    private fun resolveOutputDir(): File {
        val rootDocs = File("docs")
        val parentDocs = File("../docs")
        return when {
            rootDocs.isDirectory -> File(rootDocs, "assets/renders")
            parentDocs.isDirectory -> File(parentDocs, "assets/renders")
            else -> File("docs/assets/renders")
        }
    }

    private fun exportOriginalStrip(
        sources: List<ShowcaseSource>,
        outFile: File,
        tileSize: Int,
    ) {
        val strip = Bitmap.createBitmap(tileSize * sources.size, tileSize, Bitmap.Config.ARGB_8888)
        val stripCanvas = Canvas(strip)
        val extraInset = AdaptiveIconDrawable.getExtraInsetFraction()
        val margin = tileSize * (1f - IconStyleConfig.DEFAULT_ICON_SCALE) * 0.5f
        val rect = RectF(margin, margin, tileSize - margin, tileSize - margin)
        val corner = rect.width() * 0.28f

        sources.forEachIndexed { idx, src ->
            val tile = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(tile)
            val clip = Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) }
            val save = canvas.save()
            canvas.clipPath(clip)
            val inset = (-tileSize * extraInset).toInt()
            src.drawable.background?.let { bg ->
                IconStyleRenderer.drawDrawableSafely(bg, canvas, inset, inset, tileSize - inset, tileSize - inset)
            }
            src.drawable.foreground?.let { fg ->
                IconStyleRenderer.drawDrawableSafely(fg, canvas, inset, inset, tileSize - inset, tileSize - inset)
            }
            canvas.restoreToCount(save)

            stripCanvas.drawBitmap(tile, (idx * tileSize).toFloat(), 0f, null)
            tile.recycle()
        }

        writePng(strip, outFile)
        strip.recycle()
    }

    private fun exportRenderedStrip(
        sources: List<ShowcaseSource>,
        config: IconStyleConfig,
        outFile: File,
        tileSize: Int,
    ) {
        val strip = Bitmap.createBitmap(tileSize * sources.size, tileSize, Bitmap.Config.ARGB_8888)
        val stripCanvas = Canvas(strip)
        sources.forEachIndexed { idx, src ->
            val rendered = IconStyleRenderer.renderIcon(src.drawable, config, outputSize = tileSize)
            stripCanvas.drawBitmap(rendered, (idx * tileSize).toFloat(), 0f, null)
            rendered.recycle()
        }
        writePng(strip, outFile)
        strip.recycle()
    }

    private fun writePng(bitmap: Bitmap, outFile: File) {
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }

    private fun writeManifest(
        outFile: File,
        tileSize: Int,
        sources: List<ShowcaseSource>,
        palettes: List<PalettePreset>,
    ) {
        val paletteObj = JSONObject()
        for (p in palettes) {
            val normalGlyph = IconColorMath.autoContrastingGlyph(p.hex, IconStyleConfig.DEFAULT_GLYPH_COLOR)
            paletteObj.put(
                p.key,
                JSONObject().apply {
                    put("bg", IconColorMath.formatHexRgb(p.hex))
                    put("glyph", IconColorMath.formatHexRgb(normalGlyph))
                    put("swapBg", IconColorMath.formatHexRgb(normalGlyph))
                    put("swapGlyph", IconColorMath.formatHexRgb(p.hex))
                },
            )
        }

        val manifest = JSONObject().apply {
            put("version", "1.4.0")
            put("tileSize", tileSize)
            put("stripWidth", tileSize * sources.size)
            put("stripHeight", tileSize)
            put("icons", JSONArray(sources.map { it.id }))
            put("palettes", paletteObj)
            put(
                "templates",
                JSONObject().apply {
                    put("orig", "orig.png")
                    put("hero", "hero_{mode}_{shape}_{palette}.png")
                    put("heroSwap", "hero_{mode}_{shape}_{palette}_swap.png")
                    put("dotDensity", "dot_density_{grid}.png")
                    put("glyphNonSvgOutline", "glyph_nonsvg_outline.png")
                    put("glyphNonSvgClassic", "glyph_nonsvg_classic.png")
                    put("inspectorClassic", "insp_classic_{depth}_{fallback}_{palette}.png")
                    put("inspectorDot", "insp_dot_{depth}_{grid}_{palette}.png")
                    put("inspectorGlyph", "insp_glyph_{depth}_{fallback}_{palette}.png")
                },
            )
        }
        outFile.writeText(manifest.toString(2) + "\n")
    }

    // -------------------------------------------------------------------------
    // 6 High-Craft Original AdaptiveIconDrawables
    // Coordinate helper: safe viewport [-1..1] maps to center 2/3 of 108dp canvas
    // -------------------------------------------------------------------------

    private fun buildShowcaseSources(): List<ShowcaseSource> = listOf(
        ShowcaseSource("camera", createCameraDrawable()),
        ShowcaseSource("music", createMusicDrawable()),
        ShowcaseSource("compass", createCompassDrawable()),
        ShowcaseSource("calendar", createCalendarDrawable()),
        ShowcaseSource("messages", createMessagesDrawable()),
        ShowcaseSource("arcade", createArcadeDrawable()),
    )

    private fun safeCoord(s: Float, nx: Float): Float = s * 0.5f + nx * (s / 3f)
    private fun safeScale(s: Float, d: Float): Float = d * (s / 3f)

    private fun createCameraDrawable(): AdaptiveIconDrawable {
        val bg = VectorCanvasDrawable { canvas, s ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, s,
                    Color.parseColor("#2E3440"),
                    Color.parseColor("#1D222B"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, s, s, p)
        }
        val fg = VectorCanvasDrawable { canvas, s ->
            fun x(nx: Float) = safeCoord(s, nx)
            fun y(ny: Float) = safeCoord(s, ny)
            fun d(v: Float) = safeScale(s, v)

            // Unified silver camera silhouette (chassis + top viewfinder hump)
            val bodyPath = Path().apply {
                val left = x(-0.56f)
                val top = y(-0.28f)
                val right = x(0.56f)
                val bottom = y(0.42f)
                val cr = d(0.14f)
                addRoundRect(RectF(left, top, right, bottom), cr, cr, Path.Direction.CW)

                // Top prism/viewfinder hump
                val hump = Path().apply {
                    moveTo(x(-0.28f), y(-0.26f))
                    lineTo(x(-0.20f), y(-0.44f))
                    quadTo(x(-0.18f), y(-0.48f), x(-0.12f), y(-0.48f))
                    lineTo(x(0.12f), y(-0.48f))
                    quadTo(x(0.18f), y(-0.48f), x(0.20f), y(-0.44f))
                    lineTo(x(0.28f), y(-0.26f))
                    close()
                }
                op(hump, Path.Op.UNION)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, y(-0.48f), 0f, y(0.42f),
                    Color.parseColor("#F4F6FA"),
                    Color.parseColor("#CBD2DC"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawPath(bodyPath, bodyPaint)

            // Outer dark lens barrel
            val cx = x(0f)
            val cy = y(0.08f)
            val lensOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#181B22")
            }
            canvas.drawCircle(cx, cy, d(0.255f), lensOuterPaint)

            // Crisp silver inner lens ring so lens stays multi-ringed in monochrome
            val lensRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E2E7F0")
                style = Paint.Style.STROKE
                strokeWidth = d(0.036f)
            }
            canvas.drawCircle(cx, cy, d(0.165f), lensRingPaint)

            // Inner dark glass core
            val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx - d(0.03f), cy - d(0.03f), d(0.14f),
                    Color.parseColor("#334155"),
                    Color.parseColor("#12161E"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(cx, cy, d(0.115f), glassPaint)

            // Specular highlight dot inside glass
            val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F8FAFC")
            }
            canvas.drawCircle(cx - d(0.045f), cy - d(0.045f), d(0.032f), glintPaint)

            // Crimson shutter indicator dot (rich contrast so it survives Classic/Dot/Glyph cutouts too)
            val shutterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#D62828")
            }
            canvas.drawCircle(x(0.39f), y(-0.14f), d(0.060f), shutterPaint)
        }
        return AdaptiveIconDrawable(bg, fg)
    }

    private fun createMusicDrawable(): AdaptiveIconDrawable {
        val bg = VectorCanvasDrawable { canvas, s ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, s, s,
                    Color.parseColor("#FF4154"),
                    Color.parseColor("#B9112A"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, s, s, p)
        }
        val fg = VectorCanvasDrawable { canvas, s ->
            fun x(nx: Float) = safeCoord(s, nx)
            fun y(ny: Float) = safeCoord(s, ny)
            fun d(v: Float) = safeScale(s, v)

            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
            }

            // Left tilted oval notehead
            canvas.save()
            canvas.translate(x(-0.27f), y(0.28f))
            canvas.rotate(-22f)
            canvas.drawOval(RectF(-d(0.16f), -d(0.12f), d(0.16f), d(0.12f)), notePaint)
            canvas.restore()

            // Right tilted oval notehead
            canvas.save()
            canvas.translate(x(0.22f), y(0.19f))
            canvas.rotate(-22f)
            canvas.drawOval(RectF(-d(0.16f), -d(0.12f), d(0.16f), d(0.12f)), notePaint)
            canvas.restore()

            // Stems & slanted top beam
            val beamAndStems = Path().apply {
                // Left stem
                val sw = d(0.088f)
                addRect(x(-0.145f) - sw, y(-0.34f), x(-0.145f), y(0.28f), Path.Direction.CW)
                // Right stem
                addRect(x(0.345f) - sw, y(-0.46f), x(0.345f), y(0.19f), Path.Direction.CW)
                // Top slanted beam connecting stems cleanly
                val beam = Path().apply {
                    moveTo(x(-0.145f) - sw, y(-0.34f))
                    lineTo(x(0.345f), y(-0.47f))
                    lineTo(x(0.345f), y(-0.31f))
                    lineTo(x(-0.145f) - sw, y(-0.18f))
                    close()
                }
                addPath(beam)
            }
            canvas.drawPath(beamAndStems, notePaint)
        }
        return AdaptiveIconDrawable(bg, fg)
    }

    private fun createCompassDrawable(): AdaptiveIconDrawable {
        val bg = VectorCanvasDrawable { canvas, s ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, s, s, 0f,
                    Color.parseColor("#0E4DA4"),
                    Color.parseColor("#2989F5"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, s, s, p)
        }
        val fg = VectorCanvasDrawable { canvas, s ->
            fun x(nx: Float) = safeCoord(s, nx)
            fun y(ny: Float) = safeCoord(s, ny)
            fun d(v: Float) = safeScale(s, v)

            val cx = x(0f)
            val cy = y(0f)

            // Outer ring
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = d(0.082f)
            }
            canvas.drawCircle(cx, cy, d(0.49f), ringPaint)

            // Subtle cardinal tick marks on inner ring
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                strokeWidth = d(0.052f)
                strokeCap = Paint.Cap.ROUND
            }
            val rOut = d(0.44f)
            val rIn = d(0.36f)
            canvas.drawLine(cx, cy - rOut, cx, cy - rIn, tickPaint)
            canvas.drawLine(cx, cy + rIn, cx, cy + rOut, tickPaint)
            canvas.drawLine(cx - rOut, cy, cx - rIn, cy, tickPaint)
            canvas.drawLine(cx + rIn, cy, cx + rOut, cy, tickPaint)

            // Two-tone diamond needle tilted 45 deg (North-East solid white, South-West hollow/blue)
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(45f)

            val northNeedle = Path().apply {
                moveTo(0f, -d(0.34f))
                lineTo(d(0.115f), 0f)
                lineTo(-d(0.115f), 0f)
                close()
            }
            val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

            // South half: transparent hollow interior with crisp white outline so it reads two-tone everywhere
            val southNeedle = Path().apply {
                moveTo(0f, d(0.34f))
                lineTo(d(0.115f), 0f)
                lineTo(-d(0.115f), 0f)
                close()
            }
            val southStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = d(0.046f)
                strokeJoin = Paint.Join.ROUND
            }

            // Center pivot circle cutout
            val pivotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.TRANSPARENT
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            }
            val layerSave = canvas.saveLayer(-d(0.4f), -d(0.4f), d(0.4f), d(0.4f), null)
            canvas.drawPath(northNeedle, whiteFill)
            canvas.drawPath(southNeedle, southStroke)
            canvas.drawCircle(0f, 0f, d(0.044f), pivotPaint)
            canvas.restoreToCount(layerSave)

            canvas.restore()
        }
        return AdaptiveIconDrawable(bg, fg)
    }

    private fun createCalendarDrawable(): AdaptiveIconDrawable {
        val bg = VectorCanvasDrawable { canvas, s ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, s,
                    Color.parseColor("#243046"),
                    Color.parseColor("#141B29"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, s, s, p)
        }
        val fg = VectorCanvasDrawable { canvas, s ->
            fun x(nx: Float) = safeCoord(s, nx)
            fun y(ny: Float) = safeCoord(s, ny)
            fun d(v: Float) = safeScale(s, v)

            // Outer white plate (rounded rect) + binding tabs at top
            val plateRect = RectF(x(-0.50f), y(-0.42f), x(0.50f), y(0.52f))
            val plateCr = d(0.14f)
            val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F6F7FA")
            }

            val tabW = d(0.10f)
            val tabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F6F7FA") }
            for (tx in listOf(-0.24f, 0.24f)) {
                val tabRect = RectF(x(tx) - tabW * 0.5f, y(-0.56f), x(tx) + tabW * 0.5f, y(-0.34f))
                canvas.drawRoundRect(tabRect, tabW * 0.5f, tabW * 0.5f, tabPaint)
            }
            canvas.drawRoundRect(plateRect, plateCr, plateCr, platePaint)

            // Inset cobalt header bar inside a slim white top frame so Classic/Glyph keep full card outline
            val headerRect = RectF(x(-0.43f), y(-0.35f), x(0.43f), y(-0.13f))
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2563EB")
            }
            canvas.drawRoundRect(headerRect, d(0.06f), d(0.06f), headerPaint)

            // Bold dark "24" numeral
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#12161F")
                textSize = d(0.47f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.02f
            }
            val fm = textPaint.fontMetrics
            val textBaseline = y(0.22f) - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText("24", x(0f), textBaseline, textPaint)
        }
        return AdaptiveIconDrawable(bg, fg)
    }

    private fun createMessagesDrawable(): AdaptiveIconDrawable {
        val bg = VectorCanvasDrawable { canvas, s ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, s, s,
                    Color.parseColor("#22C55E"),
                    Color.parseColor("#15803D"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, s, s, p)
        }
        val fg = VectorCanvasDrawable { canvas, s ->
            fun x(nx: Float) = safeCoord(s, nx)
            fun y(ny: Float) = safeCoord(s, ny)
            fun d(v: Float) = safeScale(s, v)

            // White speech bubble with 3 genuinely transparent EVEN_ODD dot cutouts
            val bubblePath = Path().apply {
                val rect = RectF(x(-0.56f), y(-0.46f), x(0.56f), y(0.32f))
                val cr = d(0.24f)
                addRoundRect(rect, cr, cr, Path.Direction.CW)

                val tail = Path().apply {
                    moveTo(x(-0.38f), y(0.28f))
                    lineTo(x(-0.46f), y(0.51f))
                    lineTo(x(-0.14f), y(0.30f))
                    close()
                }
                op(tail, Path.Op.UNION)

                // Cut 3 clean circular holes so emerald bg shines through & Classic/Dot/Glyph keep all 3 dots
                fillType = Path.FillType.EVEN_ODD
                val dotR = d(0.074f)
                val dotY = y(-0.07f)
                addCircle(x(-0.25f), dotY, dotR, Path.Direction.CW)
                addCircle(x(0f), dotY, dotR, Path.Direction.CW)
                addCircle(x(0.25f), dotY, dotR, Path.Direction.CW)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawPath(bubblePath, paint)
        }
        return AdaptiveIconDrawable(bg, fg)
    }

    private fun createArcadeDrawable(): AdaptiveIconDrawable {
        val bg = VectorCanvasDrawable { canvas, s ->
            // Warm sunset sky gradient + glowing sun + dark violet cityscape skyline
            val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, s,
                    intArrayOf(
                        Color.parseColor("#3B0764"),
                        Color.parseColor("#BE185D"),
                        Color.parseColor("#F97316"),
                        Color.parseColor("#FDE047"),
                    ),
                    floatArrayOf(0f, 0.34f, 0.68f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, s, s, skyPaint)

            // Retro sun halo behind character
            val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    s * 0.50f, s * 0.44f, s * 0.36f,
                    Color.parseColor("#FEF08A"),
                    Color.parseColor("#00F97316"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(s * 0.50f, s * 0.44f, s * 0.36f, sunPaint)

            // Subtle dark indigo cityscape silhouette & neon streaks
            val cityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E1B4B") }
            val towers = listOf(
                floatArrayOf(0.00f, 0.54f, 0.19f, 1.00f),
                floatArrayOf(0.16f, 0.44f, 0.32f, 1.00f),
                floatArrayOf(0.68f, 0.46f, 0.85f, 1.00f),
                floatArrayOf(0.82f, 0.56f, 1.00f, 1.00f),
            )
            for (t in towers) {
                canvas.drawRect(s * t[0], s * t[1], s * t[2], s * t[3], cityPaint)
            }
            val neonCyan = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22D3EE") }
            val neonPink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F472B6") }
            canvas.drawRect(s * 0.21f, s * 0.50f, s * 0.23f, s * 0.72f, neonCyan)
            canvas.drawRect(s * 0.76f, s * 0.52f, s * 0.78f, s * 0.76f, neonPink)
        }

        val fg = VectorCanvasDrawable { canvas, s ->
            fun x(nx: Float) = safeCoord(s, nx)
            fun y(ny: Float) = safeCoord(s, ny)
            fun d(v: Float) = safeScale(s, v)

            // Stylized hoodie torso extending to bottom border so foreground fills portrait frame
            val hoodiePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    x(0f), y(0.28f), x(0f), y(1.15f),
                    Color.parseColor("#1E293B"),
                    Color.parseColor("#0F172A"),
                    Shader.TileMode.CLAMP,
                )
            }
            val hoodiePath = Path().apply {
                moveTo(x(-0.74f), y(1.15f))
                quadTo(x(-0.66f), y(0.42f), x(-0.32f), y(0.34f))
                lineTo(x(0.32f), y(0.34f))
                quadTo(x(0.66f), y(0.42f), x(0.74f), y(1.15f))
                close()
            }
            canvas.drawPath(hoodiePath, hoodiePaint)

            // Cyan hoodie collar & trim
            val collarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#06B6D4")
                style = Paint.Style.STROKE
                strokeWidth = d(0.065f)
                strokeCap = Paint.Cap.ROUND
            }
            val collarArc = RectF(x(-0.28f), y(0.22f), x(0.28f), y(0.56f))
            canvas.drawArc(collarArc, 15f, 150f, false, collarPaint)

            // Neck & warm stylized head
            val neckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EA580C") }
            canvas.drawRoundRect(RectF(x(-0.14f), y(0.18f), x(0.14f), y(0.44f)), d(0.06f), d(0.06f), neckPaint)

            // Ears
            val earPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F97316") }
            canvas.drawCircle(x(-0.34f), y(-0.04f), d(0.075f), earPaint)
            canvas.drawCircle(x(0.34f), y(-0.04f), d(0.075f), earPaint)

            // Face
            val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    x(-0.2f), y(-0.38f), x(0.2f), y(0.28f),
                    Color.parseColor("#FDBA74"),
                    Color.parseColor("#FB923C"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(RectF(x(-0.33f), y(-0.42f), x(0.33f), y(0.28f)), d(0.26f), d(0.28f), facePaint)

            // Confident grin / smile
            val smilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            val smilePath = Path().apply {
                moveTo(x(-0.13f), y(0.11f))
                quadTo(x(0f), y(0.14f), x(0.14f), y(0.09f))
                quadTo(x(0.03f), y(0.24f), x(-0.13f), y(0.11f))
                close()
            }
            canvas.drawPath(smilePath, smilePaint)

            // Bold wrap-around dark visor sunglasses + specular glint
            val visorFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
            val visorRect = RectF(x(-0.35f), y(-0.20f), x(0.35f), y(0.02f))
            canvas.drawRoundRect(visorRect, d(0.08f), d(0.08f), visorFramePaint)

            val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8") }
            val glint1 = Path().apply {
                moveTo(x(-0.22f), y(-0.18f))
                lineTo(x(-0.11f), y(-0.18f))
                lineTo(x(-0.20f), y(0.00f))
                lineTo(x(-0.30f), y(0.00f))
                close()
            }
            val glint2 = Path().apply {
                moveTo(x(0.05f), y(-0.18f))
                lineTo(x(0.13f), y(-0.18f))
                lineTo(x(0.04f), y(0.00f))
                lineTo(x(-0.04f), y(0.00f))
                close()
            }
            canvas.drawPath(glint1, glintPaint)
            canvas.drawPath(glint2, glintPaint)

            // Stylized streetwear cap (crimson crown + yellow front emblem + dark tilted brim)
            val capCrownPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    x(-0.3f), y(-0.68f), x(0.3f), y(-0.24f),
                    Color.parseColor("#F43F5E"),
                    Color.parseColor("#BE123C"),
                    Shader.TileMode.CLAMP,
                )
            }
            val capArc = RectF(x(-0.36f), y(-0.68f), x(0.36f), y(-0.02f))
            canvas.drawArc(capArc, 180f, 180f, true, capCrownPaint)

            val capBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FACC15") }
            canvas.drawRoundRect(RectF(x(-0.10f), y(-0.52f), x(0.10f), y(-0.37f)), d(0.03f), d(0.03f), capBadgePaint)

            val brimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#111827") }
            val brimPath = Path().apply {
                moveTo(x(-0.37f), y(-0.35f))
                quadTo(x(0.08f), y(-0.42f), x(0.50f), y(-0.26f))
                quadTo(x(0.46f), y(-0.18f), x(0.12f), y(-0.24f))
                quadTo(x(-0.18f), y(-0.27f), x(-0.37f), y(-0.30f))
                close()
            }
            canvas.drawPath(brimPath, brimPaint)

            // Handheld retro game controller at lower-right for "Arcade" identity
            canvas.save()
            canvas.translate(x(0.34f), y(0.58f))
            canvas.rotate(-14f)
            val ctrlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
            canvas.drawRoundRect(RectF(-d(0.28f), -d(0.14f), d(0.28f), d(0.14f)), d(0.12f), d(0.12f), ctrlPaint)
            val dpadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B") }
            canvas.drawRect(-d(0.17f), -d(0.025f), -d(0.07f), d(0.025f), dpadPaint)
            canvas.drawRect(-d(0.145f), -d(0.05f), -d(0.095f), d(0.05f), dpadPaint)
            val btnRed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EF4444") }
            val btnGreen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22C55E") }
            canvas.drawCircle(d(0.16f), -d(0.025f), d(0.035f), btnRed)
            canvas.drawCircle(d(0.10f), d(0.03f), d(0.035f), btnGreen)
            canvas.restore()
        }
        return AdaptiveIconDrawable(bg, fg)
    }
}
