package com.iconsmith.studio.engine

import com.iconsmith.studio.data.InstalledAppsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

class IconStyleRendererTest {

    private val size = 192

    private fun squircleNorm(x: Int, y: Int, halfSpan: Float = 84f): Float {
        val nx = abs(x - (size - 1) / 2f) / halfSpan
        val ny = abs(y - (size - 1) / 2f) / halfSpan
        val n = 4.2
        return (nx.toDouble().pow(n) + ny.toDouble().pow(n)).pow(1.0 / n).toFloat()
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun extractGlyphMaskFromPixels_stripsGlossySquircleRimHalo() {
        val pixels = IntArray(size * size)
        val rimIndices = ArrayList<Int>()
        val centerGlyphIndices = ArrayList<Int>()
        val darkPlateIndices = ArrayList<Int>()

        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val d = squircleNorm(x, y)
                if (d > 1.0f) {
                    pixels[i] = 0x00000000
                } else if (d > 0.94f) {
                    // Bright glossy squircle rim border
                    pixels[i] = argb(255, 255, 255, 255)
                    rimIndices.add(i)
                } else {
                    val inCross = (abs(x - cx) <= 8 && abs(y - cy) <= 28) ||
                        (abs(y - cy) <= 8 && abs(x - cx) <= 28)
                    if (inCross) {
                        pixels[i] = argb(255, 245, 245, 248)
                        centerGlyphIndices.add(i)
                    } else {
                        pixels[i] = argb(255, 21, 21, 24)
                        if (d < 0.70f) darkPlateIndices.add(i)
                    }
                }
            }
        }

        val mask = IconStyleRenderer.extractGlyphMaskFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        assertTrue("Rim indices should be populated", rimIndices.isNotEmpty())
        for (idx in rimIndices) {
            assertEquals("Outer glossy squircle rim must be stripped to 0", 0.0f, mask[idx], 0.001f)
        }
        for (idx in centerGlyphIndices) {
            assertTrue("Center glyph pixel should be strongly active (>0.8), was ${mask[idx]}", mask[idx] > 0.8f)
        }
        val plateMax = darkPlateIndices.maxOf { mask[it] }
        assertTrue("Dark plate background should stay quiet (<0.1), was $plateMax", plateMax < 0.1f)
    }

    @Test
    fun extractGlyphMaskFromPixels_whiteBackgroundGameIcon_doesNotProduceWhiteBlob() {
        val pixels = IntArray(size * size)
        val whiteBgIndices = ArrayList<Int>()
        val darkSubjectIndices = ArrayList<Int>()
        val rimIndices = ArrayList<Int>()

        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val d = squircleNorm(x, y)
                if (d > 1.0f) {
                    pixels[i] = 0x00000000
                } else if (d > 0.94f) {
                    pixels[i] = argb(255, 225, 225, 230)
                    rimIndices.add(i)
                } else {
                    val dx = x - cx
                    val dy = y - cy
                    val inCar = (abs(dx) <= 24 && abs(dy) <= 14) || (abs(dx) <= 14 && dy in -24..0)
                    if (inCar) {
                        pixels[i] = argb(255, 32, 37, 48)
                        darkSubjectIndices.add(i)
                    } else {
                        pixels[i] = argb(255, 244, 244, 246)
                        if (d < 0.72f && max(abs(dx), abs(dy)) > 34) {
                            whiteBgIndices.add(i)
                        }
                    }
                }
            }
        }

        val mask = IconStyleRenderer.extractGlyphMaskFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        val activeRatio = mask.count { it > 0.3f }.toFloat() / mask.size
        assertTrue("Active ratio must not become a white squircle blob (<0.32), was $activeRatio", activeRatio < 0.32f)
        for (idx in rimIndices) {
            assertEquals("Outer rim must be stripped to 0", 0.0f, mask[idx], 0.001f)
        }
        val bgMax = whiteBgIndices.maxOf { mask[it] }
        assertTrue("Interior white background should stay <0.1, was $bgMax", bgMax < 0.1f)
        val subjectAvg = darkSubjectIndices.map { mask[it] }.average()
        assertTrue("Dark foreground subject should extract brightly (>0.7), avg was $subjectAvg", subjectAvg > 0.7)
    }

    @Test
    fun extractGlyphMaskFromPixels_splitAndGradientPlate_extractsSymbolOnly() {
        val pixels = IntArray(size * size)
        val rimIndices = ArrayList<Int>()
        val symbolIndices = ArrayList<Int>()

        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val d = squircleNorm(x, y)
                if (d > 1.0f) {
                    pixels[i] = 0x00000000
                } else if (d > 0.94f) {
                    pixels[i] = argb(255, 250, 250, 255)
                    rimIndices.add(i)
                } else {
                    val inSymbol = abs(x - cx) <= 22 && abs(y - cy) <= 22 && (abs(x - cx) >= 8 || abs(y - cy) >= 8)
                    if (inSymbol) {
                        pixels[i] = argb(255, 252, 252, 255)
                        symbolIndices.add(i)
                    } else if (x < cx) {
                        val shade = (180 + (y * 55 / size)).coerceIn(0, 255)
                        pixels[i] = argb(255, shade, 55, 65)
                    } else {
                        val shade = (170 + (y * 65 / size)).coerceIn(0, 255)
                        pixels[i] = argb(255, 40, 105, shade)
                    }
                }
            }
        }

        val mask = IconStyleRenderer.extractGlyphMaskFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        val activeRatio = mask.count { it > 0.3f }.toFloat() / mask.size
        assertTrue("Active ratio should stay compact in 0.02..0.32, was $activeRatio", activeRatio in 0.02f..0.32f)
        for (idx in rimIndices) {
            assertEquals("Outer rim must be stripped to 0", 0.0f, mask[idx], 0.001f)
        }
        val symbolAvg = symbolIndices.map { mask[it] }.average()
        assertTrue("Central symbol should remain strongly extracted (>0.65), avg was $symbolAvg", symbolAvg > 0.65)
    }

    @Test
    fun detectIconComplexity_distinguishesSimpleLogoFromComplexGameScene() {
        val simplePixels = IntArray(size * size)
        val complexPixels = IntArray(size * size)
        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val inLogo = abs(x - cx) <= 26 && abs(y - cy) <= 26
                simplePixels[i] = if (inLogo) argb(255, 245, 245, 248) else argb(255, 22, 24, 30)

                // Complex rich game scene spanning dark shadows, mid-tone characters/pitch, highlights & textures
                val bandR = ((x * 235 / size) + ((y * 3) % 45)).coerceIn(10, 245)
                val bandG = ((y * 220 / size) + ((x * 5) % 50)).coerceIn(15, 240)
                val bandB = ((((x + y) * 190) / (2 * size)) + (((x xor y) and 31) * 3)).coerceIn(10, 245)
                complexPixels[i] = argb(255, bandR, bandG, bandB)
            }
        }

        assertFalse(
            "Two-color geometric logo should not be classified as complex",
            IconStyleRenderer.detectIconComplexity(simplePixels, size, size),
        )
        assertTrue(
            "Multi-tone high-detail game scene should be classified as complex",
            IconStyleRenderer.detectIconComplexity(complexPixels, size, size),
        )
    }

    @Test
    fun extractGlyphMaskFromPixels_complexMultiToneGameIcon_preservesContinuousTonalShading() {
        val pixels = IntArray(size * size)
        val midtoneIndices = ArrayList<Int>()
        val highlightIndices = ArrayList<Int>()
        val shadowIndices = ArrayList<Int>()

        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val dx = x - cx
                val dy = y - cy
                val distSq = dx * dx + dy * dy
                when {
                    // Bright highlight emblem/sky region at center-top
                    distSq <= 22 * 22 && dy <= -4 -> {
                        pixels[i] = argb(255, 240, 242, 246)
                        if (distSq <= 16 * 16) highlightIndices.add(i)
                    }
                    // Mid-tone richly textured game character / uniform region (>34 RGB buckets across gradient)
                    distSq <= 54 * 54 -> {
                        val r = (128 + ((x * 23 + y * 11) % 48)).coerceIn(0, 255)
                        val g = (118 + ((x * 13 + y * 19) % 44)).coerceIn(0, 255)
                        val b = (100 + (((x xor y) and 15) * 4)).coerceIn(0, 255)
                        pixels[i] = argb(255, r, g, b)
                        if (distSq in 28 * 28..44 * 44) midtoneIndices.add(i)
                    }
                    // Dark complex background arena (gradient + texture buckets, low luminance -> dominantGray < 175)
                    else -> {
                        val r = (24 + ((x * 7 + y * 3) % 36)).coerceIn(0, 255)
                        val g = (26 + ((x * 5 + y * 11) % 42)).coerceIn(0, 255)
                        val b = (30 + ((x * 13 + y * 7) % 48)).coerceIn(0, 255)
                        pixels[i] = argb(255, r, g, b)
                        if (x in 24..(size - 24) && y in 24..(size - 24) && distSq >= 64 * 64) {
                            shadowIndices.add(i)
                        }
                    }
                }
            }
        }

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        assertTrue("Complex multi-tone dark game scene should produce continuous tonal mode", result.isContinuousScene)
        val midtonePreservedCount = midtoneIndices.count { result.mask[it] in 0.20f..0.80f }
        val midtoneFraction = midtonePreservedCount.toFloat() / midtoneIndices.size
        assertTrue(
            "Midtone pixels must preserve continuous grey values in [0.20..0.80] instead of 1-bit crushing (fraction=$midtoneFraction)",
            midtoneFraction > 0.70f,
        )
        val highlightAvg = highlightIndices.map { result.mask[it] }.average()
        val shadowAvg = shadowIndices.map { result.mask[it] }.average()
        assertTrue(
            "Highlights ($highlightAvg) must stay much brighter than dark shadows ($shadowAvg)",
            highlightAvg > 0.85 && shadowAvg < 0.20,
        )
    }

    @Test
    fun extractGlyphMaskFromPixels_gradientPlateExceeding34ColorBuckets_stillRemovesBackground() {
        val pixels = IntArray(size * size)
        val bgIndices = ArrayList<Int>()
        val symbolIndices = ArrayList<Int>()
        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val dx = x - cx
                val dy = y - cy
                val inSymbol = abs(dx) <= 20 && abs(dy) <= 20 && (abs(dx) >= 7 || abs(dy) >= 7)
                if (inSymbol) {
                    pixels[i] = argb(255, 250, 250, 255)
                    symbolIndices.add(i)
                } else {
                    // Rich diagonal gradient spanning >45 quantized RGB buckets (triggers isComplex == true)
                    val r = (35 + (x * 165 / size)).coerceIn(0, 255)
                    val g = (25 + (y * 95 / size)).coerceIn(0, 255)
                    val b = (180 + ((x + y) * 35 / size) - (x * 110 / size)).coerceIn(0, 255)
                    pixels[i] = argb(255, r, g, b)
                    if (x in 20..(size - 20) && y in 20..(size - 20) && max(abs(dx), abs(dy)) > 32) {
                        bgIndices.add(i)
                    }
                }
            }
        }

        assertTrue(
            "Rich diagonal gradient must trigger complexity > 34 RGB buckets",
            IconStyleRenderer.detectIconComplexity(pixels, size, size),
        )

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        assertFalse("Gradient plate with compact symbol should extract foreground without continuous scene mode", result.isContinuousScene)
        val bgMax = bgIndices.maxOf { result.mask[it] }
        assertTrue("Gradient plate background must be removed (<0.12), max was $bgMax", bgMax < 0.12f)
        val symbolAvg = symbolIndices.map { result.mask[it] }.average()
        assertTrue("Symbol over gradient plate must extract cleanly (>0.75), avg was $symbolAvg", symbolAvg > 0.75)
    }

    @Test
    fun extractGlyphMaskFromPixels_complexSceneWithLightSky_doesNotInvertIntoWhiteBlob() {
        val pixels = IntArray(size * size)
        val skyIndices = ArrayList<Int>()
        val carBodyIndices = ArrayList<Int>()
        val darkWindowIndices = ArrayList<Int>()
        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val dx = x - cx
                val dy = y - cy
                when {
                    // Top warm cream sky (>190 luminance -> dominantGray >= 175 -> rawOffset <= 80)
                    y < size * 0.34f -> {
                        val shade = (225 + (x % 20)).coerceIn(0, 255)
                        pixels[i] = argb(255, shade, shade - 8, shade - 20)
                        if (x in 24..(size - 24) && y in 24..(size / 4)) skyIndices.add(i)
                    }
                    // Dark car windshield & shadow details
                    abs(dx) <= 18 && dy in -6..10 -> {
                        pixels[i] = argb(255, 28, 30, 36)
                        darkWindowIndices.add(i)
                    }
                    // Textured orange/tan car hood & tarmac road covering ~58% (many gradients & buckets)
                    else -> {
                        val tex = ((x * 19 + y * 13) % 40)
                        val r = (145 + tex + if (y > size * 0.65f) -65 else 25).coerceIn(15, 240)
                        val g = (95 + tex + if (y > size * 0.65f) -25 else 15).coerceIn(15, 220)
                        val b = (65 + tex).coerceIn(15, 190)
                        pixels[i] = argb(255, r, g, b)
                        if (abs(dx) <= 28 && dy in 16..34) carBodyIndices.add(i)
                    }
                }
            }
        }

        val mask = IconStyleRenderer.extractGlyphMaskFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        val solidWhiteRatio = mask.count { it > 0.85f }.toFloat() / mask.size
        assertTrue(
            "Complex light-sky scene must not blow up into a solid white blob (>0.50), ratio was $solidWhiteRatio",
            solidWhiteRatio < 0.50f,
        )
        val skyAvg = skyIndices.map { mask[it] }.average()
        val windowAvg = darkWindowIndices.map { mask[it] }.average()
        val bodyAvg = carBodyIndices.map { mask[it] }.average()
        assertTrue(
            "Tonal separation must be preserved positively (sky=$skyAvg > body=$bodyAvg > window=$windowAvg)",
            skyAvg > bodyAvg && bodyAvg > windowAvg,
        )
    }

    @Test
    fun computeLayoutMetrics_iconScaleResizesBadgeGlyphAndAccentProportionally() {
        val outputSize = IconStyleRenderer.OUTPUT_SIZE
        val defaultCfg = IconStyleConfig(shape = IconShape.CIRCLE)
        val compactCfg = defaultCfg.copy(iconScale = 0.72f)
        val fullCfg = defaultCfg.copy(iconScale = 1.00f)

        val defaultMetrics = IconStyleRenderer.computeLayoutMetrics(outputSize, defaultCfg, isContinuousScene = false)
        val compactMetrics = IconStyleRenderer.computeLayoutMetrics(outputSize, compactCfg, isContinuousScene = false)
        val fullMetrics = IconStyleRenderer.computeLayoutMetrics(outputSize, fullCfg, isContinuousScene = false)

        assertEquals(outputSize * 0.06f, defaultMetrics.margin, 0.01f)
        assertEquals(outputSize * 0.88f, defaultMetrics.badgeSpan, 0.01f)
        assertEquals(outputSize * 0.14f, compactMetrics.margin, 0.01f)
        assertEquals(outputSize * 0.72f, compactMetrics.badgeSpan, 0.01f)
        assertEquals(0f, fullMetrics.margin, 0.01f)
        assertEquals(outputSize.toFloat(), fullMetrics.badgeSpan, 0.01f)

        assertTrue(
            "Smaller iconScale must shrink glyph (${compactMetrics.glyphTargetSize} < ${defaultMetrics.glyphTargetSize} < ${fullMetrics.glyphTargetSize})",
            compactMetrics.glyphTargetSize < defaultMetrics.glyphTargetSize &&
                defaultMetrics.glyphTargetSize < fullMetrics.glyphTargetSize,
        )

        val center = outputSize / 2f
        val dotDist = kotlin.math.hypot(
            (compactMetrics.redAccentCenterX - center).toDouble(),
            (compactMetrics.redAccentCenterY - center).toDouble(),
        ).toFloat()
        assertTrue(
            "Red accent dot must remain inside the compact badge circle (edge=${dotDist + compactMetrics.redAccentRadius} < radius=${compactMetrics.badgeSpan / 2f})",
            dotDist + compactMetrics.redAccentRadius < compactMetrics.badgeSpan / 2f,
        )

        val noMaskCompact = IconStyleRenderer.computeLayoutMetrics(
            outputSize,
            compactCfg.copy(shape = IconShape.NO_MASK),
            isContinuousScene = false,
        )
        assertEquals("Full Bleed keeps 0f background margin for external launcher masking", 0f, noMaskCompact.margin, 0.01f)
        assertTrue(
            "Full Bleed still scales icon content with iconScale",
            noMaskCompact.glyphTargetSize < defaultMetrics.glyphTargetSize,
        )
    }

    @Test
    fun computeLayoutMetrics_glyphScaleAffectsContinuousScenesToo() {
        val outputSize = IconStyleRenderer.OUTPUT_SIZE
        val baseScene = IconStyleConfig(mode = IconStyleMode.MONOCHROME, glyphScale = 0.56f)
        val zoomedOutScene = baseScene.copy(glyphScale = 0.42f)
        val zoomedInScene = baseScene.copy(glyphScale = 0.72f)

        val base = IconStyleRenderer.computeLayoutMetrics(outputSize, baseScene, isContinuousScene = true)
        val smaller = IconStyleRenderer.computeLayoutMetrics(outputSize, zoomedOutScene, isContinuousScene = true)
        val larger = IconStyleRenderer.computeLayoutMetrics(outputSize, zoomedInScene, isContinuousScene = true)

        assertTrue(
            "Continuous scenes must respond to glyphScale (${smaller.glyphTargetSize} < ${base.glyphTargetSize} < ${larger.glyphTargetSize})",
            smaller.glyphTargetSize < base.glyphTargetSize && base.glyphTargetSize < larger.glyphTargetSize,
        )
        assertTrue(
            "Continuous scenes must stay inset inside badge (${base.glyphTargetSize} <= ${outputSize * 0.72f})",
            base.glyphTargetSize <= outputSize * 0.72f,
        )
    }

    @Test
    fun isValidMonochromeLayer_rejectsOpaqueMultiColorPlateAndAcceptsSingleInk() {
        val validMono = IntArray(size * size)
        val bogusColoredPlate = IntArray(size * size)
        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val dx = abs(x - cx)
                val dy = abs(y - cy)
                if (dx <= 28 && dy <= 28) {
                    validMono[i] = argb(255, 255, 255, 255)
                }
                if (dx <= 58 && dy <= 58) {
                    val inText = dx <= 24 && dy <= 10
                    bogusColoredPlate[i] = if (inText) argb(255, 250, 250, 245) else argb(255, 190, 12, 18)
                }
            }
        }

        assertTrue(
            "Single-color alpha vector/bitmap must be accepted as valid <monochrome>",
            IconStyleRenderer.isValidMonochromeLayer(validMono),
        )
        assertFalse(
            "Opaque multi-color plate masquerading as <monochrome> (e.g. red square + white text) must be rejected",
            IconStyleRenderer.isValidMonochromeLayer(bogusColoredPlate),
        )
    }

    @Test
    fun extractGlyphResultFromPixels_continuousPaintedSkyScene_keepsMoonBrighterThanSky() {
        val pixels = IntArray(size * size)
        val moonIndices = ArrayList<Int>()
        val skyIndices = ArrayList<Int>()
        val shadowIndices = ArrayList<Int>()
        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val dx = x - cx
                val dy = y - (cy - 24)
                val distMoonSq = dx * dx + dy * dy
                when {
                    distMoonSq <= 16 * 16 -> {
                        pixels[i] = argb(255, 252, 252, 248)
                        moonIndices.add(i)
                    }
                    y > size * 0.62 -> {
                        val shade = (18 + ((x * 5 + y * 7) % 28)).coerceIn(0, 60)
                        pixels[i] = argb(255, shade, shade + 4, shade + 2)
                        shadowIndices.add(i)
                    }
                    else -> {
                        val tex = ((x * 9 + y * 13) % 36)
                        pixels[i] = argb(255, 130 + tex, 178 + tex / 2, 160 + tex / 2)
                        if (x in 24..(size - 24) && y in 20..50 && distMoonSq > 26 * 26) {
                            skyIndices.add(i)
                        }
                    }
                }
            }
        }

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        assertTrue("Landscape scene must stay continuous", result.isContinuousScene)
        val moonAvg = moonIndices.map { result.mask[it] }.average()
        val skyAvg = skyIndices.map { result.mask[it] }.average()
        val shadowAvg = shadowIndices.map { result.mask[it] }.average()
        assertTrue(
            "Moon ($moonAvg) must stay brighter than sage sky ($skyAvg) and dark silhouette ($shadowAvg)",
            moonAvg > skyAvg + 0.08 && skyAvg > shadowAvg + 0.35,
        )
    }

    @Test
    fun extractGlyphResultFromPixels_fullBleedRoundedSquareScene_preservesEdgesWithoutErosion() {
        val pixels = IntArray(size * size)
        val innerEdgeSamples = ArrayList<Int>()
        val halfSpan = 82f

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val d = squircleNorm(x, y, halfSpan = halfSpan)
                if (d > 1.0f) {
                    pixels[i] = 0x00000000
                } else {
                    // Rich multi-tone full-bleed card right up to squircle boundary (like game cards on transparent margin)
                    val r = (30 + (x * 200 / size) + ((x * 7 + y * 13) % 45)).coerceIn(0, 255)
                    val g = (40 + (y * 175 / size) + ((x * 11 + y * 5) % 40)).coerceIn(0, 255)
                    val b = (50 + (((x xor y) and 31) * 5)).coerceIn(0, 255)
                    pixels[i] = argb(255, r, g, b)
                    if (d in 0.89f..0.95f) {
                        innerEdgeSamples.add(i)
                    }
                }
            }
        }

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        assertTrue("Full-bleed scene must use continuous scene mode", result.isContinuousScene)
        val retainedAtOuterEdge = innerEdgeSamples.count { (result.activeAreaMask?.get(it) ?: 0f) > 0.9f }
        assertTrue(
            "Full-bleed artwork must not be prematurely eroded near card border ($retainedAtOuterEdge/${innerEdgeSamples.size})",
            retainedAtOuterEdge > innerEdgeSamples.size * 0.9f,
        )
    }

    @Test
    fun extractGlyphResultFromPixels_multiToneCompactSubject_hasZeroBlurHaloOutsideSubject() {
        val pixels = IntArray(size * size)
        val nearBgIndices = ArrayList<Int>()
        val brightSymbolIndices = ArrayList<Int>()
        val midSymbolIndices = ArrayList<Int>()
        val cx = size / 2
        val cy = size / 2

        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val dx = abs(x - cx)
                val dy = abs(y - cy)
                when {
                    // Two-tone emblem (bright top half, mid-tone bottom half) exceeding activeRatio > 0.14
                    dx <= 42 && y in (cy - 26)..(cy - 1) -> {
                        pixels[i] = argb(255, 250, 250, 252)
                        brightSymbolIndices.add(i)
                    }
                    dx <= 42 && y in cy..(cy + 40) -> {
                        pixels[i] = argb(255, 80, 125, 165)
                        midSymbolIndices.add(i)
                    }
                    else -> {
                        pixels[i] = argb(255, 28, 34, 62)
                        // Check pixels only 4..10 px away from the emblem (where box-blur halo previously bled!)
                        if (dx in 46..52 && dy in 46..52) {
                            nearBgIndices.add(i)
                        }
                    }
                }
            }
        }

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = size,
            h = size,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        assertFalse("Compact multi-tone emblem on solid plate should stay non-continuous", result.isContinuousScene)
        val nearHaloMax = nearBgIndices.maxOf { result.mask[it] }
        assertEquals("Pixelwise tonal modulation must leave zero blur halo around emblem", 0.0f, nearHaloMax, 0.001f)
        val brightAvg = brightSymbolIndices.map { result.mask[it] }.average()
        val midAvg = midSymbolIndices.map { result.mask[it] }.average()
        assertTrue("Bright tone ($brightAvg) must remain brighter than mid-tone ($midAvg)", brightAvg > midAvg + 0.25)
    }

    @Test
    fun hasMeaningfulSignal_retainsSlimMonochromeVectorAboveThreshold() {
        val mask = FloatArray(size * size)
        // Simulate a slim circular monochrome outline (~0.75% active pixels)
        val cx = size / 2
        val cy = size / 2
        for (y in 0 until size) {
            for (x in 0 until size) {
                val dist = kotlin.math.hypot((x - cx).toDouble(), (y - cy).toDouble())
                if (dist in 38.0..39.3) {
                    mask[y * size + x] = 1.0f
                }
            }
        }
        assertTrue(
            "Thin <monochrome> vector outlines (~0.75% coverage) must be retained",
            IconStyleRenderer.hasMeaningfulSignal(mask),
        )
    }

    @Test
    fun isAndroidBinaryXmlHeader_identifiesExtensionlessAxmlAndRejectsRaster() {
        val axml = byteArrayOf(0x03, 0x00, 0x08, 0x00, 0x40, 0x02)
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
        val webp = byteArrayOf(0x52, 0x49, 0x46, 0x46)

        assertTrue(InstalledAppsRepository.isAndroidBinaryXmlHeader(axml, axml.size))
        assertFalse(InstalledAppsRepository.isAndroidBinaryXmlHeader(png, png.size))
        assertFalse(InstalledAppsRepository.isAndroidBinaryXmlHeader(webp, webp.size))
        assertFalse(InstalledAppsRepository.isAndroidBinaryXmlHeader(axml, 3))
    }

    @Test
    fun extractGlyphResultFromPixels_invalidDimensions_returnsEmptyMaskWithoutCrashing() {
        assertEquals(0, IconStyleRenderer.extractGlyphResultFromPixels(IntArray(0), 0, 0, 1.25f).mask.size)
        assertEquals(0, IconStyleRenderer.extractGlyphResultFromPixels(IntArray(10), -4, 4, 1.25f).mask.size)
        assertEquals(0, IconStyleRenderer.extractGlyphResultFromPixels(IntArray(4), 10, 10, 1.25f).mask.size)
    }

    @Test
    fun isValidMonochromeLayer_rejectsMultiToneOpaqueSquareAndAcceptsSingleInkGlyph() {
        val bogusPhotoPlate = IntArray(size * size)
        val validSingleInk = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * size + x
                val luma = ((x + y) * 255) / (size * 2)
                bogusPhotoPlate[i] = argb(255, luma, (255 - luma), luma / 2)
                if (x in 64..128 && y in 64..128) {
                    validSingleInk[i] = argb(255, 255, 255, 255)
                }
            }
        }

        assertFalse(IconStyleRenderer.isValidMonochromeLayer(bogusPhotoPlate))
        assertTrue(IconStyleRenderer.isValidMonochromeLayer(validSingleInk))
    }

    @Test
    fun sampleDotMatrixGrid_narrowEdgeAlignedGlyph_leavesSideMarginsZero() {
        val sampleSize = 100
        val mask = FloatArray(sampleSize * sampleSize)
        // Vertical bar flush with x=0..11 spanning full height 0..99
        for (y in 0 until sampleSize) {
            for (x in 0 until 12) {
                mask[y * sampleSize + x] = 1f
            }
        }

        val gridN = 16
        val targetSpan = 160f
        val scale = targetSpan / 100f
        val dstW = 12f * scale
        val outputSize = 200f
        val dstLeft = (outputSize - dstW) / 2f
        val dstTop = (outputSize - targetSpan) / 2f
        val startX = (outputSize - targetSpan) / 2f
        val startY = (outputSize - targetSpan) / 2f
        val cell = targetSpan / gridN

        val grid = IconStyleRenderer.sampleDotMatrixGrid(
            mask = mask,
            maskSize = sampleSize,
            gridN = gridN,
            boundsLeft = 0f,
            boundsTop = 0f,
            boundsRight = 12f,
            boundsBottom = 100f,
            dstLeft = dstLeft,
            dstTop = dstTop,
            scale = scale,
            startX = startX,
            startY = startY,
            cell = cell,
        )

        assertEquals("Left margin column must remain empty", 0f, grid[8][0], 0.0001f)
        assertEquals("Right margin column must remain empty", 0f, grid[8][gridN - 1], 0.0001f)
        assertTrue("Centered bar column must remain active", grid[8][gridN / 2] > 0.8f)
    }

    @Test
    fun computeLayoutMetrics_staysBoundedAcrossExtremeScalesAndShapes() {
        val extremeConfig = IconStyleConfig(
            iconScale = 2.0f,
            glyphScale = 0.05f,
            shape = IconShape.ROUNDED_SQUARE,
            sceneShape = SceneShape.SQUARE,
        )
        val metrics = IconStyleRenderer.computeLayoutMetrics(
            size = 432,
            config = extremeConfig,
            isContinuousScene = true,
        )
        assertTrue(metrics.badgeSpan in 200f..432f)
        assertTrue(metrics.glyphTargetSize in (432 * 0.18f)..metrics.badgeSpan)
        assertTrue(metrics.borderStrokeWidth > 0f)
    }

    @Test
    fun computeGlyphLineMask_thinLineStaysSingleSolidStrokeAndWideShapeHollowsCleanly() {
        val sampleSize = 192
        val thinMask = FloatArray(sampleSize * sampleSize)
        val wideMask = FloatArray(sampleSize * sampleSize)
        val thinCenterIndices = ArrayList<Int>()
        val wideBorderIndices = ArrayList<Int>()
        val wideCenterIndices = ArrayList<Int>()

        for (y in 0 until sampleSize) {
            for (x in 0 until sampleSize) {
                val i = y * sampleSize + x
                // Thin horizontal line (6px thick across middle, like Clock hands / thin line icons)
                if (y in 93..98 && x in 36..156) {
                    thinMask[i] = 1f
                    if (y in 95..96 && x in 50..140) thinCenterIndices.add(i)
                }
                // Wide filled square (100x100, like Camera / Files / badge body)
                if (x in 46..145 && y in 46..145) {
                    wideMask[i] = 1f
                    val edgeDist = minOf(x - 46, 145 - x, y - 46, 145 - y)
                    val onHorizontalBorder = (y - 46 in 0..3 || 145 - y in 0..3) && x in 56..135
                    val onVerticalBorder = (x - 46 in 0..3 || 145 - x in 0..3) && y in 56..135
                    if (onHorizontalBorder || onVerticalBorder) {
                        wideBorderIndices.add(i)
                    } else if (edgeDist >= 22) {
                        wideCenterIndices.add(i)
                    }
                }
            }
        }

        val thinOut = IconStyleRenderer.computeGlyphLineMask(
            mask = thinMask,
            w = sampleSize,
            h = sampleSize,
            glyphSpan = 121f,
            isContinuousScene = false,
        )
        val wideOut = IconStyleRenderer.computeGlyphLineMask(
            mask = wideMask,
            w = sampleSize,
            h = sampleSize,
            glyphSpan = 100f,
            isContinuousScene = false,
        )

        val thinCenterAvg = thinCenterIndices.map { thinOut[it] }.average()
        assertTrue(
            "Thin stroke center must stay solid (>0.90) instead of splitting into hollow double walls, was $thinCenterAvg",
            thinCenterAvg > 0.90,
        )

        val wideBorderAvg = wideBorderIndices.map { wideOut[it] }.average()
        val wideCenterMax = wideCenterIndices.maxOf { wideOut[it] }
        assertTrue("Wide filled shape border must remain crisp and solid (>0.90), was $wideBorderAvg", wideBorderAvg > 0.90)
        assertTrue("Wide filled shape interior must hollow out cleanly (<0.05), was $wideCenterMax", wideCenterMax < 0.05f)
    }

    @Test
    fun sampleDotMatrixGrid_thinStrokePreservesContinuityAndHoleStaysOpen() {
        val sampleSize = 288
        val mask = FloatArray(sampleSize * sampleSize)
        val cx = 144f
        val cy = 144f
        // Draw a 4px thin ring at radius 80px around an open empty interior hole
        for (y in 0 until sampleSize) {
            for (x in 0 until sampleSize) {
                val dist = kotlin.math.hypot(x - cx, y - cy)
                if (dist in 78f..82f) {
                    mask[y * sampleSize + x] = 1f
                }
            }
        }

        val gridN = 22
        val targetSpan = 240f
        val scale = targetSpan / sampleSize
        val startX = (432f - targetSpan) / 2f
        val startY = (432f - targetSpan) / 2f
        val cell = targetSpan / gridN
        val preparedMask = IconStyleRenderer.prepareDotMatrixMask(
            mask = mask,
            w = sampleSize,
            h = sampleSize,
            stepPx = cell / scale,
        )

        val grid = IconStyleRenderer.sampleDotMatrixGrid(
            mask = preparedMask,
            maskSize = sampleSize,
            gridN = gridN,
            boundsLeft = 0f,
            boundsTop = 0f,
            boundsRight = sampleSize.toFloat(),
            boundsBottom = sampleSize.toFloat(),
            dstLeft = startX,
            dstTop = startY,
            scale = scale,
            startX = startX,
            startY = startY,
            cell = cell,
            isContinuousScene = false,
        )

        val centerCell = grid[gridN / 2][gridN / 2]
        assertTrue("Center cutout inside ring must remain empty (<0.05), was $centerCell", centerCell < 0.05f)

        val topRingPeak = maxOf(grid[4][gridN / 2], grid[5][gridN / 2])
        assertTrue("Thin ring stroke should exceed Dot Matrix active threshold (>0.32), was $topRingPeak", topRingPeak > 0.32f)
    }

    @Test
    fun computeRobustBoundsArray_prunesDistantOutlierSpeckAndCentersMainGlyph() {
        val sampleSize = 192
        val mask = FloatArray(sampleSize * sampleSize)
        // Main bold uppercase wordmark in upper-mid region (x=46..146, y=40..90)
        for (y in 40..90) {
            for (x in 46..146) {
                mask[y * sampleSize + x] = 1f
            }
        }
        // Stray 2x2 faint speck far below (like bottom halo dot at y=166)
        for (y in 166..167) {
            for (x in 150..151) {
                mask[y * sampleSize + x] = 0.28f
            }
        }

        val bounds = IconStyleRenderer.computeRobustBoundsArray(mask, sampleSize, sampleSize)
        assertEquals(46, bounds[0])
        assertEquals(40, bounds[1])
        assertEquals(146, bounds[2])
        assertEquals(90, bounds[3])
    }

    @Test
    fun prepareDotMatrixMask_preservesNarrowGapBetweenParallelStrokes() {
        val sampleSize = 64
        val mask = FloatArray(sampleSize * sampleSize)
        // Two 3px thin vertical letter stems separated by a 3px air gap (x=27..29 | gap 30..32 | x=33..35)
        for (y in 16..48) {
            for (x in 27..29) mask[y * sampleSize + x] = 1f
            for (x in 33..35) mask[y * sampleSize + x] = 1f
        }

        val prepared = IconStyleRenderer.prepareDotMatrixMask(
            mask = mask,
            w = sampleSize,
            h = sampleSize,
            stepPx = 12f,
        )

        val centerGapValue = prepared[32 * sampleSize + 31]
        assertTrue(
            "Middle of narrow gap between letter stems must stay open (<0.20), was $centerGapValue",
            centerGapValue < 0.20f,
        )
    }

    @Test
    fun extractGlyphResultFromPixels_largeMultiToneBadgeOnWhitePlate_separatesInnerSymbolFromOuterCard() {
        val sizePx = 192
        val pixels = IntArray(sizePx * sizePx)
        val cx = sizePx / 2
        val cy = sizePx / 2
        val darkCardIndices = ArrayList<Int>()
        val brightSymbolIndices = ArrayList<Int>()

        for (y in 0 until sizePx) {
            for (x in 0 until sizePx) {
                val i = y * sizePx + x
                val dx = abs(x - cx)
                val dy = abs(y - cy)
                when {
                    // Inner bright store symbol inside dark card
                    dx <= 22 && dy <= 22 && (dx >= 8 || dy >= 8) -> {
                        pixels[i] = argb(255, 250, 250, 252)
                        brightSymbolIndices.add(i)
                    }
                    // Large dark-indigo chamfered card covering ~52% of interior on white plate
                    dx <= 62 && dy <= 62 -> {
                        pixels[i] = argb(255, 42, 54, 88)
                        if (dx in 36..50 && dy in 36..50) darkCardIndices.add(i)
                    }
                    // Outer white plate
                    else -> {
                        pixels[i] = argb(255, 248, 248, 250)
                    }
                }
            }
        }

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = sizePx,
            h = sizePx,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        val cardAvg = darkCardIndices.map { result.mask[it] }.average()
        val symbolAvg = brightSymbolIndices.map { result.mask[it] }.average()
        assertTrue(
            "Bright inner symbol ($symbolAvg) must stay much stronger than outer dark card ($cardAvg) so card doesn't become a solid blob",
            symbolAvg > cardAvg + 0.55 && cardAvg < 0.28,
        )
    }

    @Test
    fun iconStyleConfig_withBadgeShape_syncsNonSquareSceneShape() {
        val circle = IconStyleConfig().withBadgeShape(IconShape.SQUIRCLE)
        assertEquals(IconShape.SQUIRCLE, circle.shape)
        assertEquals(SceneShape.SQUIRCLE, circle.sceneShape)

        val customSquare = circle.copy(sceneShape = SceneShape.SQUARE).withBadgeShape(IconShape.NO_MASK)
        assertEquals(IconShape.NO_MASK, customSquare.shape)
        assertEquals(SceneShape.SQUARE, customSquare.sceneShape)
    }

    @Test
    fun computeGlyphLineMask_continuousScene_tracksCleanEdgeAndRejectsNoiseFlecks() {
        val sampleSize = 192
        val sceneMask = FloatArray(sampleSize * sampleSize)
        val cx = sampleSize / 2f
        val cy = sampleSize / 2f
        val edgeIndices = ArrayList<Int>()
        val interiorTextureIndices = ArrayList<Int>()

        for (y in 0 until sampleSize) {
            for (x in 0 until sampleSize) {
                val i = y * sampleSize + x
                val dist = kotlin.math.hypot(x - cx, y - cy)
                // Clean bold circle over subtle textured background
                val base = if (dist <= 52f) 0.92f else 0.14f
                // Weak isolated texture variation on outer background (must not turn into wire spaghetti)
                val ripple = if ((x * 7 + y * 13) % 19 == 0 && dist > 62f) 0.05f else 0f
                sceneMask[i] = (base + ripple).coerceIn(0f, 1f)
                if (dist in 51.0f..53.0f) edgeIndices.add(i)
                if (dist in 66f..86f) interiorTextureIndices.add(i)
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = sceneMask,
            w = sampleSize,
            h = sampleSize,
            glyphSpan = 104f,
            isContinuousScene = true,
        )

        val edgeAvg = edgeIndices.map { lines[it] }.average()
        val noiseMax = interiorTextureIndices.maxOf { lines[it] }
        assertTrue("Clean object boundary must stay bright (>0.75), was $edgeAvg", edgeAvg > 0.75)
        assertTrue("Isolated texture flecks must be pruned cleanly (<0.05), was $noiseMax", noiseMax < 0.05f)
    }

    @Test
    fun extractGlyphResultFromPixels_darkCubicContainerWithBrightEmblem_stripsCubicFrame() {
        val sizePx = 192
        val pixels = IntArray(sizePx * sizePx)
        val cx = sizePx / 2
        val cy = sizePx / 2
        val cubeCornerIndices = ArrayList<Int>()
        val watchDialIndices = ArrayList<Int>()

        for (y in 0 until sizePx) {
            for (x in 0 until sizePx) {
                val i = y * sizePx + x
                val dx = abs(x - cx)
                val dy = abs(y - cy)
                val dist = kotlin.math.hypot((x - cx).toFloat(), (y - cy).toFloat())
                when {
                    // Bright circular watch emblem inside a dark-grey 54% square adaptive card (~29% coverage)
                    dist <= 20f -> {
                        pixels[i] = argb(255, 248, 248, 250)
                        watchDialIndices.add(i)
                    }
                    dx <= 52 && dy <= 52 -> {
                        pixels[i] = argb(255, 58, 60, 66)
                        if (dx in 38..48 && dy in 38..48) cubeCornerIndices.add(i)
                    }
                    else -> {
                        pixels[i] = argb(0, 0, 0, 0)
                    }
                }
            }
        }

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = sizePx,
            h = sizePx,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = true,
        )

        val cornerAvg = cubeCornerIndices.map { result.mask[it] }.average()
        val dialAvg = watchDialIndices.map { result.mask[it] }.average()
        assertTrue(
            "Bright inner emblem ($dialAvg) must isolate cleanly without dark cubic box corners ($cornerAvg)",
            dialAvg > 0.85 && cornerAvg < 0.08,
        )
    }

    @Test
    fun solidSwatchesAndCustomColors_resolveOpaqueWithValidBordersAndHsvRoundTrip() {
        assertEquals(12, SolidColorSwatches.ALL.size)

        for (swatch in SolidColorSwatches.ALL) {
            val resolved = IconStyleRenderer.resolvePaletteColors(
                IconStyleConfig(
                    bgColor = swatch.argb,
                    glyphColor = IconColorMath.autoContrastingGlyph(swatch.argb, 0xFFFFFFFF.toInt()),
                ),
            )
            assertEquals(0xFF, (resolved.bgColor ushr 24) and 0xFF)
            assertEquals(0xFF, (resolved.glyphColor ushr 24) and 0xFF)
            assertEquals(0xFF, (resolved.borderColor ushr 24) and 0xFF)
            assertNotEquals(resolved.bgColor, resolved.borderColor)
        }

        val navy = 0xFF0D3D8F.toInt()
        val hsv = IconColorMath.argbToHsv(navy)
        val roundTripped = IconColorMath.hsvToArgb(hsv[0], hsv[1], hsv[2])
        assertTrue(kotlin.math.abs(((navy ushr 16) and 0xFF) - ((roundTripped ushr 16) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs(((navy ushr 8) and 0xFF) - ((roundTripped ushr 8) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs((navy and 0xFF) - (roundTripped and 0xFF)) <= 2)

        val transparentInput = 0x4400D4D4
        val forcedOpaque = IconStyleRenderer.resolvePaletteColors(
            IconStyleConfig(bgColor = transparentInput, glyphColor = 0x22FFFFFF),
        )
        assertEquals(0xFF00D4D4.toInt(), forcedOpaque.bgColor)
        assertEquals(0xFFFFFFFF.toInt(), forcedOpaque.glyphColor)
    }

    @Test
    fun colorMathHelpers_adjustToneWhilePreservingAlpha() {
        val base = 0xFF0D3D8F.toInt()
        val lighter = IconColorMath.lightenArgb(base, 0.35f)
        val darker = IconColorMath.darkenArgb(base, 0.40f)
        val faded = IconColorMath.withAlpha(base, 96)

        fun sumRgb(argb: Int): Int =
            ((argb ushr 16) and 0xFF) + ((argb ushr 8) and 0xFF) + (argb and 0xFF)

        assertEquals(0xFF, (lighter ushr 24) and 0xFF)
        assertEquals(0xFF, (darker ushr 24) and 0xFF)
        assertEquals(96, (faded ushr 24) and 0xFF)
        assertTrue(sumRgb(lighter) > sumRgb(base))
        assertTrue(sumRgb(darker) < sumRgb(base))
        assertEquals(base and 0x00FFFFFF, faded and 0x00FFFFFF)
    }

    @Test
    fun computeGlyphLineMask_preservesExistingMediumOutlineStrokes() {
        val w = 288
        val h = 288
        // 1. True outline stroke (10px wide on 200px span = 5%) stays single-walled
        val stroke10Mask = FloatArray(w * h)
        for (y in 44..244) {
            for (x in 139..148) {
                stroke10Mask[y * w + x] = 1f
            }
        }
        val outlined = IconStyleRenderer.computeGlyphLineMask(
            mask = stroke10Mask,
            w = w,
            h = h,
            glyphSpan = 200f,
            isContinuousScene = false,
        )
        var centerSum = 0f
        var centerCount = 0
        for (y in 80..200) {
            for (x in 142..145) {
                centerSum += outlined[y * w + x]
                centerCount++
            }
        }
        val centerAvg = centerSum / centerCount
        assertTrue("10px outline stroke should remain single-walled (centerAvg=$centerAvg)", centerAvg > 0.90f)

        // 2. Bold 24px block stroke (12% of 200px span, like a heavy geometric symbol) hollows cleanly
        val bold24Mask = FloatArray(w * h)
        for (y in 44..244) {
            for (x in 132..155) {
                bold24Mask[y * w + x] = 1f
            }
        }
        val hollowed = IconStyleRenderer.computeGlyphLineMask(
            mask = bold24Mask,
            w = w,
            h = h,
            glyphSpan = 200f,
            isContinuousScene = false,
        )
        var boldCenterMax = 0f
        for (y in 80..200) {
            for (x in 141..146) {
                if (hollowed[y * w + x] > boldCenterMax) boldCenterMax = hollowed[y * w + x]
            }
        }
        val edgeAvg = (80..200).map { y -> maxOf(hollowed[y * w + 133], hollowed[y * w + 154]) }.average()
        assertTrue("24px bold stroke center should hollow cleanly (<0.15), was $boldCenterMax", boldCenterMax < 0.15f)
        assertTrue("24px bold stroke outer edge must stay bright (>0.85), was $edgeAvg", edgeAvg > 0.85)
    }

    @Test
    fun depthEffectToggle_distinguishesFlatSolidAnd3dConfigs() {
        val depthOn = IconStyleConfig(bgColor = 0xFF00D4D4.toInt(), glyphColor = 0xFFFFFFFF.toInt(), depthEffect = true)
        val depthOff = depthOn.copy(depthEffect = false)
        assertNotEquals(depthOn, depthOff)
        assertFalse(IconStyleConfig().depthEffect)
    }

    @Test
    fun computeSolidGraphicMask_eliminatesTranslucentFoilOnScenesAndCutouts() {
        val w = 288
        val h = 288

        // 1. Continuous game/photo scene (bright sky top + dark windmill center)
        val scene = FloatArray(w * h)
        val area = FloatArray(w * h)
        for (y in 24 until 264) {
            for (x in 24 until 264) {
                val i = y * w + x
                area[i] = 1f
                val inSubject = x in 108..180 && y in 92..210
                scene[i] = if (inSubject) 0.18f else 0.72f
            }
        }
        val solidScene = IconStyleRenderer.computeSolidGraphicMask(
            mask = scene,
            activeAreaMask = area,
            w = w,
            h = h,
            isContinuousScene = true,
        )
        var translucentCount = 0
        var subjectSum = 0f
        var subjectCount = 0
        var skySum = 0f
        var skyCount = 0
        for (y in 36 until 252) {
            for (x in 36 until 252) {
                val v = solidScene[y * w + x]
                if (v in 0.12f..0.88f) translucentCount++
                if (x in 118..170 && y in 104..198) {
                    subjectSum += v
                    subjectCount++
                } else if (x < 80 && y < 80) {
                    skySum += v
                    skyCount++
                }
            }
        }
        assertTrue("Scene subject should become solid opaque (>0.95)", subjectSum / subjectCount > 0.95f)
        assertTrue("Bright sky background should dissolve cleanly (<0.05)", skySum / skyCount < 0.05f)
        assertTrue(
            "Solid scene stencil must have almost zero semi-transparent foil pixels (found $translucentCount)",
            translucentCount < 900,
        )

        // 2. Graphic icon with translucent midtone body + bright emblem (AliExpress bag) and dim card halo (Amazfit)
        val graphic = FloatArray(w * h)
        for (y in 48 until 240) {
            for (x in 48 until 240) {
                val i = y * w + x
                val onRim = x < 53 || x >= 235 || y < 53 || y >= 235
                val inEmblem = x in 110..178 && y in 110..178
                graphic[i] = when {
                    onRim || inEmblem -> 0.96f
                    else -> 0.62f
                }
            }
        }
        val solidGraphic = IconStyleRenderer.computeSolidGraphicMask(
            mask = graphic,
            activeAreaMask = null,
            w = w,
            h = h,
            isContinuousScene = false,
        )
        assertTrue("Inner bright emblem stays 100% solid", solidGraphic[144 * w + 144] > 0.95f)
        assertTrue("Midtone translucent body clears to solid background", solidGraphic[80 * w + 144] < 0.05f)
    }

    @Test
    fun computeGlyphLineMask_retainsShadedHalfArmsAndHollowsHeavyShapesUniformly() {
        val w = 288
        val h = 288

        // 1. Multi-color / shaded icon (like a two-tone ring icon) where one half has mask ~0.30f
        val shadedRing = FloatArray(w * h)
        val cx = w / 2f
        val cy = h / 2f
        val dimSideEdge = ArrayList<Int>()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dist = kotlin.math.hypot(x - cx, y - cy)
                if (dist in 52f..64f) {
                    val i = y * w + x
                    shadedRing[i] = if (x < w / 2) 0.30f else 0.96f
                    if (x < w / 2 - 12 && dist in 53f..63f) {
                        dimSideEdge.add(i)
                    }
                }
            }
        }
        val shadedOut = IconStyleRenderer.computeGlyphLineMask(
            mask = shadedRing,
            w = w,
            h = h,
            glyphSpan = 128f,
            isContinuousScene = false,
        )
        val dimAvg = dimSideEdge.map { shadedOut[it] }.average()
        assertTrue("Shaded half of icon (~0.30) must remain visible instead of disappearing ($dimAvg)", dimAvg > 0.45)

        // 2. Heavy solid badge + 18px arm (like a heavy solid emblem) should hollow cleanly across the solid arm too
        val heavyIcon = FloatArray(w * h)
        for (y in 44..244) {
            for (x in 44..244) {
                // Thick core block on left + 18px bar extending right
                val inBlock = x in 60..140 && y in 80..200
                val inArm = x in 140..220 && y in 131..148
                if (inBlock || inArm) {
                    heavyIcon[y * w + x] = 1f
                }
            }
        }
        val heavyOut = IconStyleRenderer.computeGlyphLineMask(
            mask = heavyIcon,
            w = w,
            h = h,
            glyphSpan = 180f,
            isContinuousScene = false,
        )
        assertTrue("18px arm center on heavy solid icon should hollow cleanly (<0.20), was ${heavyOut[139 * w + 185]}", heavyOut[139 * w + 185] < 0.20f)
        assertTrue("18px arm outer edge remains crisp (>0.85), was ${heavyOut[132 * w + 185]}", heavyOut[132 * w + 185] > 0.85f)
    }

    @Test
    fun extractGlyphResultFromPixels_quadrantPlate_routesToFramedFallback() {
        val w = 288
        val pixels = IntArray(w * w)
        val cx = w / 2
        val cy = w / 2

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val inNumeral = (abs(x - cx) <= 10 && abs(y - cy) <= 44) ||
                    (abs(y - cy) <= 10 && x in (cx - 42)..(cx + 22))
                pixels[i] = if (inNumeral) {
                    argb(255, 250, 250, 252)
                } else {
                    when {
                        x < cx && y < cy -> argb(255, 232, 54, 62)
                        x >= cx && y < cy -> argb(255, 252, 206, 34)
                        x < cx && y >= cy -> argb(255, 56, 178, 72)
                        else -> argb(255, 36, 118, 238)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = w,
            h = w,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )
        assertTrue(
            "4-quadrant colorful icon should route to Photo 2 framed fallback (isContinuousScene)",
            res.isContinuousScene,
        )
    }

    @Test
    fun computeSolidGraphicMask_gradientLandscape_dissolvesSkyWithoutBottomWhiteBlock() {
        val w = 288
        val pixels = IntArray(w * w)
        val lowerGradientSamples = ArrayList<Int>()
        val moonHighlightSamples = ArrayList<Int>()
        val ridgeEdgeSamples = ArrayList<Int>()
        val cx = w / 2f
        val cy = w / 2f

        val ridgeY = (w * 0.64f).roundToInt()
        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val distMoon = kotlin.math.hypot(x - cx, y - w * 0.36f)
                val isGround = y > ridgeY
                if (abs(y - ridgeY) <= 3 && x in 40..(w - 40) && distMoon > 26f) {
                    ridgeEdgeSamples.add(i)
                }
                if (distMoon <= 22f) {
                    pixels[i] = argb(255, 250, 248, 240)
                    if (distMoon <= 12f) moonHighlightSamples.add(i)
                } else if (isGround) {
                    val v = (24f + ((y - ridgeY).toFloat() / (w - ridgeY)) * 20f).roundToInt().coerceIn(0, 255)
                    pixels[i] = argb(255, v, v + 8, v + 22)
                } else {
                    // Sunset gradient dark blue top (y=0) to warm bright mist (y=ridgeY)
                    val t = (y.toFloat() / ridgeY).coerceIn(0f, 1f)
                    val r = (24 + t * 205).roundToInt().coerceIn(0, 255)
                    val g = (38 + t * 182).roundToInt().coerceIn(0, 255)
                    val b = (88 + t * 130).roundToInt().coerceIn(0, 255)
                    pixels[i] = argb(255, r, g, b)
                    if (y in (w * 0.48f).roundToInt()..(w * 0.56f).roundToInt() && (x < 70 || x > w - 70)) {
                        lowerGradientSamples.add(i)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val lowerAvg = lowerGradientSamples.map { solid[it] }.average()
        val moonAvg = moonHighlightSamples.map { solid[it] }.average()
        val ridgePeak = ridgeEdgeSamples.maxOf { solid[it] }
        assertTrue("Smooth bright horizon mist must not turn into a solid white block (<0.10), was $lowerAvg", lowerAvg < 0.10)
        assertTrue("Bright moon focal highlight must stay opaque (>0.80), was $moonAvg", moonAvg > 0.80)
        assertTrue("Mountain horizon ridge must outline cleanly (>0.65), was $ridgePeak", ridgePeak > 0.65f)
    }

    @Test
    fun computeSolidGraphicMask_brightCarOnWarmSand_keepsCarSolidAndSandClean() {
        val w = 288
        val pixels = IntArray(w * w)
        val carRoofSamples = ArrayList<Int>()
        val windshieldSamples = ArrayList<Int>()
        val sandSamples = ArrayList<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val inCar = x in 94..194 && y in 86..202
                val inWindshield = x in 114..174 && y in 112..136
                if (inWindshield) {
                    pixels[i] = argb(255, 28, 34, 44)
                    if (x in 122..166 && y in 118..130) windshieldSamples.add(i)
                } else if (inCar) {
                    pixels[i] = argb(255, 244, 242, 238)
                    if (x in 112..176 && y in 148..182) carRoofSamples.add(i)
                } else {
                    // Varied warm desert gradient & natural dune shading (bright enough to fail naive perimeter inversion!)
                    val dune = (kotlin.math.sin(x * 0.04) * 14.0 + kotlin.math.cos(y * 0.05) * 12.0).roundToInt()
                    pixels[i] = argb(255, (186 + dune).coerceIn(0, 255), (156 + dune).coerceIn(0, 255), (112 + dune).coerceIn(0, 255))
                    if (x in 30..75 && y in 30..75) sandSamples.add(i)
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val carAvg = carRoofSamples.map { solid[it] }.average()
        val glassAvg = windshieldSamples.map { solid[it] }.average()
        val sandAvg = sandSamples.map { solid[it] }.average()
        assertTrue("Bright car roof must remain solid visible (>0.75) instead of inverting black, was $carAvg", carAvg > 0.75)
        assertTrue("Dark windshield cutout inside car must stay open (<0.20), was $glassAvg", glassAvg < 0.20)
        assertTrue("Sand background must clear cleanly (<0.15), was $sandAvg", sandAvg < 0.15)
    }

    @Test
    fun extractGlyphResultFromPixels_multiColorPlateLogo_keepsDarkColoredArmVisible() {
        val w = 288
        val pixels = IntArray(w * w)
        val cx = w / 2f
        val cy = w / 2f
        val darkBlueArcSamples = ArrayList<Int>()
        val whiteArmSamples = ArrayList<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val dist = kotlin.math.hypot((x - cx).toDouble(), (y - cy).toDouble())
                if (dist in 42.0..66.0) {
                    if (x < cx) {
                        pixels[i] = argb(255, 58, 108, 212)
                        if (x < cx - 18 && dist in 48.0..60.0) darkBlueArcSamples.add(i)
                    } else {
                        pixels[i] = argb(255, 250, 252, 255)
                        if (x > cx + 18 && dist in 48.0..60.0) whiteArmSamples.add(i)
                    }
                } else {
                    pixels[i] = argb(255, 24, 28, 38)
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        val darkAvg = darkBlueArcSamples.map { res.mask[it] }.average()
        val whiteAvg = whiteArmSamples.map { res.mask[it] }.average()
        assertTrue("Dark-blue half of plate logo must stay full strength (>0.80), was $darkAvg", darkAvg > 0.80)
        assertTrue("White half of plate logo must stay full strength (>0.80), was $whiteAvg", whiteAvg > 0.80)
    }

    @Test
    fun computeSolidGraphicMask_smallClockInHaloAndThinTextCutout_preserveSharpDetail() {
        val w = 288
        // 1. Small bright clock emblem (<8% area) inside a mid-tone circular halo
        val haloMask = FloatArray(w * w)
        val haloBgSamples = ArrayList<Int>()
        val clockSamples = ArrayList<Int>()
        val cx = w / 2f
        val cy = w / 2f
        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val d = kotlin.math.hypot((x - cx).toDouble(), (y - cy).toDouble())
                when {
                    d <= 22.0 -> {
                        haloMask[i] = 0.96f
                        clockSamples.add(i)
                    }
                    d <= 92.0 -> {
                        haloMask[i] = 0.62f
                        if (d in 40.0..78.0) haloBgSamples.add(i)
                    }
                }
            }
        }
        val haloSolid = IconStyleRenderer.computeSolidGraphicMask(haloMask, null, w, w, isContinuousScene = false)
        assertTrue("Small enclosed clock center must stay opaque (>0.95)", clockSamples.map { haloSolid[it] }.average() > 0.95)
        assertTrue("Soft outer halo must clear cleanly (<0.05)", haloBgSamples.maxOf { haloSolid[it] } < 0.05f)

        // 2. Crisp 2px dark letter cutout inside bright solid pill must stay open without hole filling
        val pillScene = FloatArray(w * w) { 0.1f }
        val area = FloatArray(w * w) { 1f }
        for (y in 90..198) {
            for (x in 44..244) {
                pillScene[y * w + x] = 0.95f
            }
        }
        for (y in 130..158) {
            for (x in 130..131) {
                pillScene[y * w + x] = 0.12f
            }
        }
        val pillSolid = IconStyleRenderer.computeSolidGraphicMask(pillScene, area, w, w, isContinuousScene = true)
        assertTrue("2px dark letter stroke inside white pill must stay carved (<0.20), was ${pillSolid[144 * w + 130]}", pillSolid[144 * w + 130] < 0.20f)
        assertTrue("Surrounding bright pill surface must remain solid (>0.80)", pillSolid[144 * w + 110] > 0.80f)
    }

    @Test
    fun extractAndComputeSolid_highlightRimmedLogoOnPlateAndBoundedGradientScene_preserveFullBody() {
        val w = 288
        // 1. Highlight-rimmed logo (e.g. highlight-rimmed colored logo): colored body (~0.58) with bright top rim touching clear bg
        val logoMask = FloatArray(w * w)
        val bodyIndices = ArrayList<Int>()
        for (y in 80..208) {
            for (x in 80..208) {
                val i = y * w + x
                val isHighlightEdge = y < 98
                logoMask[i] = if (isHighlightEdge) 0.96f else 0.58f
                if (x in 110..178 && y in 125..185) bodyIndices.add(i)
            }
        }
        val solidLogo = IconStyleRenderer.computeSolidGraphicMask(logoMask, null, w, w, isContinuousScene = false)
        val bodyAvg = bodyIndices.map { solidLogo[it] }.average()
        assertTrue("Colored main body of highlight-rimmed logo must stay solid (>0.90), was $bodyAvg", bodyAvg > 0.90)

        // 2. Wide bounded solid F-arrow gradient shape in continuous scene must retain solid center (>0.85)
        val fScene = FloatArray(w * w) { 0.14f }
        val area = FloatArray(w * w) { 1f }
        for (y in 68..220) {
            for (x in 76..212) {
                fScene[y * w + x] = 0.56f + ((x - 76) * 0.18f / 136f)
            }
        }
        val fSolid = IconStyleRenderer.computeSolidGraphicMask(fScene, area, w, w, isContinuousScene = true)
        assertTrue("Wide bounded scene subject interior must remain solid instead of hollow wireframe (>0.85), was ${fSolid[144 * w + 144]}", fSolid[144 * w + 144] > 0.85f)
        assertTrue("Surrounding smooth scene background must stay clean (<0.10), was ${fSolid[24 * w + 24]}", fSolid[24 * w + 24] < 0.10f)
    }

    @Test
    fun rendererOutputResolution_is512ForSharpIcons() {
        assertEquals(512, IconStyleRenderer.OUTPUT_SIZE)
    }

    @Test
    fun extractGlyphResultFromPixels_sculpted3dObjectVsFlatLogo_setsTonalSubjectFlagAppropriately() {
        val w = 256
        val cx = w / 2f
        val cy = w / 2f

        // 1. Isolated 3D shaded adaptive foreground object (e.g. metallic Settings gear / Camera lens) -> isTonalSubject = true
        val sculptedAdaptive = IntArray(w * w)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val dist = kotlin.math.hypot(x - cx, y - cy)
                if (dist in 26f..78f) {
                    val norm = ((dist - 26f) / 52f).coerceIn(0f, 1f)
                    val v = (52 + (1f - norm) * 192f).roundToInt().coerceIn(0, 255)
                    sculptedAdaptive[y * w + x] = argb(255, v, v, v)
                }
            }
        }
        val sculptedRes = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = sculptedAdaptive,
            w = w,
            h = w,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = true,
        )
        assertFalse("Single sculpted 3D object should not fall back to scene box", sculptedRes.isContinuousScene)
        assertTrue("3D shaded foreground should preserve smooth tonal sculpting (isTonalSubject=true)", sculptedRes.isTonalSubject)

        // 2. Sculpted 3D metallic ring/lens on a dark squircle plate (Branch 3a, like a sculpted 3D ring or lens) -> isTonalSubject = true
        val sculptedPlate = IntArray(w * w) { argb(255, 22, 24, 28) }
        for (y in 0 until w) {
            for (x in 0 until w) {
                val dist = kotlin.math.hypot(x - cx, y - cy)
                if (dist <= 62f) {
                    val norm = (1f - dist / 62f).coerceIn(0f, 1f)
                    val v = (108 + norm * 144f).roundToInt().coerceIn(0, 255)
                    sculptedPlate[y * w + x] = argb(255, v, v, v)
                }
            }
        }
        val sculptedPlateRes = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = sculptedPlate,
            w = w,
            h = w,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )
        assertFalse("Sculpted 3D plate object should not fall back to scene box", sculptedPlateRes.isContinuousScene)
        assertTrue("3D shaded object on plate should set isTonalSubject=true", sculptedPlateRes.isTonalSubject)

        // 3. Crisp flat single-color vector glyph on transparent background -> isTonalSubject = false
        val flatPixels = IntArray(w * w)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val dist = kotlin.math.hypot(x - cx, y - cy)
                if (dist in 38f..74f) {
                    flatPixels[y * w + x] = argb(255, 250, 250, 252)
                }
            }
        }
        val flatRes = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = flatPixels,
            w = w,
            h = w,
            contrast = 1.25f,
            invertGlyph = false,
            isAdaptiveForeground = true,
        )
        assertFalse("Flat vector ring should not trigger scene fallback", flatRes.isContinuousScene)
        assertFalse("Flat single-tone vector logo should keep crisp binary render (isTonalSubject=false)", flatRes.isTonalSubject)
    }

    @Test
    fun extractGlyphResultFromPixels_texturedCarSceneAndToyCollage_routeToFramedFallbackWhileClean3dPetalsStayTonal() {
        val w = 256
        val cx = w / 2f
        val cy = w / 2f

        // 1. Textured desert + complex shaded rally car + skid haze (#DRIVE-like) -> isContinuousScene = true
        val drivePixels = IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val sandNoise = ((kotlin.math.sin(x * 0.45) + kotlin.math.cos(y * 0.37)) * 18.0).roundToInt()
            val dx = x - cx
            val dy = y - cy
            val inCar = abs(dx) <= 44 && abs(dy) <= 30
            val inSkid = (y in (cy.roundToInt() + 18)..(cy.roundToInt() + 64)) && abs(dx - (dy * 0.4f)) <= 12f
            when {
                inCar -> {
                    val shade = ((dx + 44f) / 88f)
                    val checker = if ((x + y) % 4 == 0) 24 else 0
                    argb(
                        255,
                        (120 + shade * 120f - checker).roundToInt().coerceIn(0, 255),
                        (68 + shade * 115f).roundToInt().coerceIn(0, 255),
                        (48 + shade * 165f + (x % 3) * 18).roundToInt().coerceIn(0, 255),
                    )
                }
                inSkid -> argb(255, 148 + sandNoise / 2, 118 + sandNoise / 2, 82)
                else -> argb(
                    255,
                    (206 + sandNoise).coerceIn(0, 255),
                    (164 + sandNoise).coerceIn(0, 255),
                    (112 + sandNoise).coerceIn(0, 255),
                )
            }
        }
        val driveRes = IconStyleRenderer.extractGlyphResultFromPixels(drivePixels, w, w, 1.25f)
        assertTrue("Textured sand + shaded rally car scene must route to continuous scene fallback", driveRes.isContinuousScene)

        // 2. Multi-object colorful miniature collage on solid blue plate -> isContinuousScene = true
        val collagePixels = IntArray(w * w) { argb(255, 42, 152, 226) }
        val toyCenters = listOf(
            68f to 68f, 128f to 60f, 188f to 68f,
            64f to 128f, 128f to 128f, 192f to 128f,
            72f to 188f, 134f to 192f, 188f to 186f,
        )
        toyCenters.forEachIndexed { cIdx, (tx, ty) ->
            for (y in 0 until w) {
                for (x in 0 until w) {
                    val dist = kotlin.math.hypot(x - tx, y - ty)
                    if (dist <= 18f) {
                        val grad = (1f - dist / 18f)
                        val r = (((cIdx * 73 + 60) % 190) + grad * 65f).roundToInt().coerceIn(0, 255)
                        val g = (((cIdx * 131 + 40) % 190) + grad * 65f).roundToInt().coerceIn(0, 255)
                        val b = (((cIdx * 47 + 90) % 190) + grad * 65f).roundToInt().coerceIn(0, 255)
                        collagePixels[y * w + x] = argb(255, r, g, b)
                    }
                }
            }
        }
        val collageRes = IconStyleRenderer.extractGlyphResultFromPixels(collagePixels, w, w, 1.25f)
        assertTrue("9-item colorful toy collage must route to continuous scene fallback", collageRes.isContinuousScene)

        // 3. Clean 6-petal smooth vector emblem on pure white plate (Gallery-like) -> stays Photo 1 sculpted tonal glyph
        val galleryPixels = IntArray(w * w) { argb(255, 250, 250, 252) }
        for (p in 0 until 6) {
            val angle = (p * Math.PI / 3.0)
            val px = cx + (kotlin.math.cos(angle) * 34.0).toFloat()
            val py = cy + (kotlin.math.sin(angle) * 34.0).toFloat()
            for (y in 0 until w) {
                for (x in 0 until w) {
                    val d = kotlin.math.hypot(x - px, y - py)
                    if (d <= 22f) {
                        val radial = (d / 22f).coerceIn(0f, 1f)
                        val base = if (p % 2 == 0) 220 else 75
                        val tone = (base * (1f - radial * 0.6f)).roundToInt().coerceIn(0, 255)
                        galleryPixels[y * w + x] = when (p) {
                            0 -> argb(255, tone, 45, 55)
                            1 -> argb(255, (tone + 120).coerceIn(0, 255), (tone + 80).coerceIn(0, 255), 35)
                            2 -> argb(255, 240, (190 - radial * 70f).roundToInt().coerceIn(0, 255), 40)
                            3 -> argb(255, 45, (tone + 95).coerceIn(0, 255), 75)
                            4 -> argb(255, 45, 130, (tone / 2 + 120).coerceIn(0, 255))
                            else -> argb(255, (tone + 90).coerceIn(0, 255), 55, (tone + 115).coerceIn(0, 255))
                        }
                    }
                }
            }
        }
        val galleryRes = IconStyleRenderer.extractGlyphResultFromPixels(galleryPixels, w, w, 1.25f)
        assertFalse("Clean 6-petal smooth emblem on pure white plate must remain Photo 1 glyph", galleryRes.isContinuousScene)
        assertTrue("6-petal shaded emblem should keep smooth tonal flag (isTonalSubject=true)", galleryRes.isTonalSubject)
    }

    @Test
    fun promoteUniformSemiTransparentComponents_liftsSecondaryFlatBarsWhileDroppingGradientGlow() {
        val w = 256
        val mask = FloatArray(w * w)
        val primaryBarIndices = ArrayList<Int>()
        val secondaryDotIndices = ArrayList<Int>()
        val glowIndices = ArrayList<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val dPrimary = kotlin.math.hypot(x - 84f, y - 96f)
                val dSecondary = kotlin.math.hypot(x - 168f, y - 96f)
                val dGlow = kotlin.math.hypot(x - 128f, y - 186f)
                when {
                    dPrimary <= 22f -> {
                        mask[i] = 1.0f
                        if (dPrimary <= 16f) primaryBarIndices.add(i)
                    }
                    dSecondary <= 22f -> {
                        // Coherent flat 36% alpha secondary dot (multi-dot / multi-bar vector style)
                        mask[i] = 0.36f
                        if (dSecondary <= 16f) secondaryDotIndices.add(i)
                    }
                    dGlow <= 32f -> {
                        // Broad soft drop-shadow / halo sloping smoothly from 0.34f down to 0.04f
                        val fade = (1f - dGlow / 32f).coerceIn(0f, 1f)
                        mask[i] = 0.04f + fade * 0.30f
                        glowIndices.add(i)
                    }
                }
            }
        }

        val promoted = IconStyleRenderer.promoteUniformSemiTransparentComponents(mask, w, w)
        val solid = IconStyleRenderer.computeSolidGraphicMask(promoted, null, w, w, isContinuousScene = false)
        assertTrue("Primary shape remains solid (>0.95)", primaryBarIndices.map { solid[it] }.average() > 0.95)
        assertTrue("Uniform 36% opacity secondary shape lifts solidly (>0.95)", secondaryDotIndices.map { solid[it] }.average() > 0.95)
        assertTrue("Smooth fading glow halo remains suppressed (<0.05)", glowIndices.maxOf { solid[it] } < 0.05f)
    }

    @Test
    fun extractAndComputeSolid_twoToneBarsAndDotsOnPlate_preservesAllSecondaryStrokesAndFullWidth() {
        val w = 256
        val pixels = IntArray(w * w) { argb(255, 232, 24, 34) }
        val tallWhiteBarSamples = ArrayList<Int>()
        val pinkSecondaryBarSamples = ArrayList<Int>()

        // Alternating tall pure white bars + shorter soft pastel-pink bars on red plate (audio waveform style)
        val bars = listOf(
            76..88 to (94..162 to argb(255, 255, 165, 165)),
            102..114 to (70..186 to argb(255, 252, 252, 255)),
            128..140 to (94..162 to argb(255, 255, 165, 165)),
            154..166 to (70..186 to argb(255, 252, 252, 255)),
            180..192 to (94..162 to argb(255, 255, 165, 165)),
        )
        for ((xRange, yColor) in bars) {
            val (yRange, color) = yColor
            for (y in yRange) {
                for (x in xRange) {
                    val i = y * w + x
                    pixels[i] = color
                    if (color == argb(255, 252, 252, 255) && x in (xRange.first + 2)..(xRange.last - 2)) {
                        tallWhiteBarSamples.add(i)
                    } else if (x in (xRange.first + 2)..(xRange.last - 2)) {
                        pinkSecondaryBarSamples.add(i)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        assertFalse("Multi-bar vector glyph stays monochrome vector, not scene fallback", res.isContinuousScene)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val whiteAvg = tallWhiteBarSamples.map { solid[it] }.average()
        val pinkAvg = pinkSecondaryBarSamples.map { solid[it] }.average()
        assertTrue("Primary white bars keep full stroke width (>0.95), was $whiteAvg", whiteAvg > 0.95)
        assertTrue("Secondary pastel-pink bars must not disappear (<0.95 fails), was $pinkAvg", pinkAvg > 0.95)
    }

    @Test
    fun extractAndComputeSolid_decorativeSwooshBehindBrightCore_dissolvesSwooshWithoutTurningGrayOrBlob() {
        val w = 256
        val pixels = IntArray(w * w)
        val swooshSamples = ArrayList<Int>()
        val coreSamples = ArrayList<Int>()
        val cx = w / 2f
        val cy = w / 2f

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val headDist = kotlin.math.hypot(x - cx, y - (cy - 22f))
                val shoulderDist = kotlin.math.hypot((x - cx) * 0.72f, y - (cy + 30f))
                val inPerson = headDist <= 22f || (shoulderDist <= 34f && y >= cy - 4)
                if (inPerson) {
                    pixels[i] = argb(255, 252, 252, 255)
                    if (headDist <= 14f) coreSamples.add(i)
                } else {
                    // Decorative orange diagonal highlight swoosh fading gradually into dark orange plate (Contacts-style)
                    val diag = ((256f - x) * 0.5f + (256f - y) * 0.5f) / 256f
                    val glow = ((diag - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    val r = (232 + glow * 22f).roundToInt().coerceIn(0, 255)
                    val g = (84 + glow * 58f).roundToInt().coerceIn(0, 255)
                    val b = (22 + glow * 38f).roundToInt().coerceIn(0, 255)
                    pixels[i] = argb(255, r, g, b)
                    if (x in 28..76 && y in 28..76) swooshSamples.add(i)
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        assertFalse("Contacts-style crisp core + decorative glow swoosh must not set isTonalSubject", res.isTonalSubject)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val coreAvg = coreSamples.map { solid[it] }.average()
        val swooshMax = swooshSamples.maxOf { solid[it] }
        assertTrue("Bright core glyph stays solid (>0.95), was $coreAvg", coreAvg > 0.95)
        assertTrue("Decorative gradient swoosh dissolves cleanly (<0.05), was $swooshMax", swooshMax < 0.05f)
    }

    @Test
    fun extractAndComputeSolid_chalkboardPlateWithBrightBorderAndFigures_carvesBoardCleanly() {
        val w = 256
        val pixels = IntArray(w * w) { argb(255, 248, 248, 250) } // white outer plate
        val frameSamples = ArrayList<Int>()
        val boardSamples = ArrayList<Int>()
        val figureSamples = ArrayList<Int>()

        for (y in 44 until 212) {
            for (x in 36 until 220) {
                val i = y * w + x
                val onFrame = x < 52 || x >= 204 || y < 60 || y >= 196
                val inFigure = kotlin.math.hypot(x - 128f, y - 128f) <= 22f ||
                    kotlin.math.hypot(x - 86f, y - 134f) <= 14f ||
                    kotlin.math.hypot(x - 170f, y - 134f) <= 14f
                when {
                    onFrame -> {
                        pixels[i] = argb(255, 251, 188, 4) // bright yellow chalkboard frame
                        if (y in 48..56 && x in 80..176) frameSamples.add(i)
                    }
                    inFigure -> {
                        pixels[i] = argb(255, 198, 238, 212) // bright mint-white figures inside board
                        if (kotlin.math.hypot(x - 128f, y - 128f) <= 12f) figureSamples.add(i)
                    }
                    else -> {
                        pixels[i] = argb(255, 15, 157, 88) // enclosed darker green chalkboard
                        if (x in 58..68 && y in 72..100) boardSamples.add(i)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        assertFalse("Chalkboard-style flat board container should stay crisp graphic (not murky gray tonal)", res.isTonalSubject)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val frameAvg = frameSamples.map { solid[it] }.average()
        val boardMax = boardSamples.maxOf { solid[it] }
        val figureAvg = figureSamples.map { solid[it] }.average()
        assertTrue("Outer border stays solid (>0.95), was $frameAvg", frameAvg > 0.95)
        assertTrue("Enclosed dark board carves out cleanly (<0.05), was $boardMax", boardMax < 0.05f)
        assertTrue("Bright inner figures stay crisp solid (>0.95), was $figureAvg", figureAvg > 0.95)
    }

    @Test
    fun splitTwoColorPlateExtractsForegroundAgainstLocalHalfBackdrop() {
        val w = 192
        val pixels = IntArray(w * w)
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        val blue = rgb(66, 133, 244)
        val lightGray = rgb(232, 234, 237)
        val white = rgb(255, 255, 255)
        val darkGray = rgb(95, 99, 104)

        val leftGlyphSamples = mutableListOf<Int>()
        val rightGlyphSamples = mutableListOf<Int>()
        val leftBgSamples = mutableListOf<Int>()
        val rightBgSamples = mutableListOf<Int>()

        for (y in 20 until 172) {
            for (x in 20 until 172) {
                val baseColor = if (x < 96) blue else lightGray
                // Left glyph: thick C/G block on blue half; right glyph: thick X/crossbar block on gray half
                val inLeftGlyph =
                    (x in 40..49 && y in 64..128) ||
                    (x in 40..78 && (y in 64..73 || y in 119..128)) ||
                    (x in 62..78 && y in 94..103) ||
                    (x in 69..78 && y in 94..128)
                val inRightGlyph =
                    (x in 128..137 && y in 60..76) ||
                    (x in 112..154 && y in 74..83) ||
                    (kotlin.math.abs((x - 118) - (y - 84)) <= 5 && x in 116..152 && y in 84..124) ||
                    (kotlin.math.abs((148 - x) - (y - 84)) <= 5 && x in 114..150 && y in 84..124)

                val idx = y * w + x
                when {
                    inLeftGlyph && x < 88 -> {
                        pixels[idx] = white
                        leftGlyphSamples.add(idx)
                    }
                    inRightGlyph && x >= 104 -> {
                        pixels[idx] = darkGray
                        rightGlyphSamples.add(idx)
                    }
                    else -> {
                        pixels[idx] = baseColor
                        if (x in 28..35 && y in 28..50) leftBgSamples.add(idx)
                        if (x in 156..164 && y in 28..50) rightBgSamples.add(idx)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val leftFgAvg = leftGlyphSamples.map { solid[it] }.average()
        val rightFgAvg = rightGlyphSamples.map { solid[it] }.average()
        val leftBgAvg = leftBgSamples.map { solid[it] }.average()
        val rightBgAvg = rightBgSamples.map { solid[it] }.average()

        assertTrue("Left white glyph on blue plate half should survive (>0.90), was $leftFgAvg", leftFgAvg > 0.90)
        assertTrue("Right dark glyph on light-gray plate half should survive (>0.90), was $rightFgAvg", rightFgAvg > 0.90)
        assertTrue("Left backdrop should clear (<0.10), was $leftBgAvg", leftBgAvg < 0.10)
        assertTrue("Right backdrop should clear (<0.10), was $rightBgAvg", rightBgAvg < 0.10)
    }

    @Test
    fun thickenUltraThinMonochromeMaskBoostsWireframeWithoutBloatingBoldStrokes() {
        val w = 192
        val thinMask = FloatArray(w * w)
        for (i in 44..148) {
            thinMask[44 * w + i] = 1f
            thinMask[148 * w + i] = 1f
            thinMask[i * w + 44] = 1f
            thinMask[i * w + 148] = 1f
        }
        val thinBefore = thinMask.sum()
        val thickenedThin = IconStyleRenderer.thickenUltraThinMonochromeMask(thinMask, w, w)
        val thinAfter = thickenedThin.sum()
        assertTrue("1px wireframe should gain thickness ($thinAfter vs $thinBefore)", thinAfter > thinBefore * 1.8f)
        assertTrue("Adjacent wireframe pixel should be reinforced", thickenedThin[45 * w + 96] >= 0.7f)
        assertTrue("Distant interior should stay empty", thickenedThin[96 * w + 96] < 0.01f)

        val boldMask = FloatArray(w * w)
        for (y in 40..152) {
            for (x in 40..152) {
                if (x < 52 || x > 140 || y < 52 || y > 140) {
                    boldMask[y * w + x] = 1f
                }
            }
        }
        val boldBefore = boldMask.sum()
        val thickenedBold = IconStyleRenderer.thickenUltraThinMonochromeMask(boldMask, w, w)
        val boldAfter = thickenedBold.sum()
        assertTrue("Bold 12px frame should stay essentially unchanged ($boldAfter vs $boldBefore)", kotlin.math.abs(boldAfter - boldBefore) <= 1f)
    }

    @Test
    fun multiShadeApertureWithEnclosedLetterStaysSolidAndCarvesCutout() {
        val w = 192
        val pixels = IntArray(w * w)
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        val bladeColors = intArrayOf(
            rgb(18, 125, 150),
            rgb(82, 198, 212),
            rgb(16, 52, 112),
            rgb(122, 74, 190)
        )
        val letterWhite = rgb(250, 252, 255)
        val bladeSamples = mutableListOf<Int>()
        val letterSamples = mutableListOf<Int>()

        // Adaptive foreground size (radius 52 -> coverage ~0.23 <= 0.32, boxFillRatio ~0.78 > 0.54)
        // specifically triggers Branch 2 + hasBrightCutout + boxFillRatio > 0.54f so isUniformBody must hold.
        for (y in 0 until w) {
            for (x in 0 until w) {
                val dx = x - 96f
                val dy = y - 96f
                val dist = kotlin.math.hypot(dx, dy)
                if (dist <= 52f) {
                    val inL = (x in 80..91 && y in 68..124) || (x in 80..116 && y in 113..124)
                    val idx = y * w + x
                    if (inL) {
                        pixels[idx] = letterWhite
                        if (x in 82..89 && y in 72..120) letterSamples.add(idx)
                    } else {
                        val quad = (if (dx >= 0f) 1 else 0) or (if (dy >= 0f) 2 else 0)
                        pixels[idx] = bladeColors[quad]
                        if (dist in 30f..44f) bladeSamples.add(idx)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f, isAdaptiveForeground = true)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val bladeAvg = bladeSamples.map { solid[it] }.average()
        val letterAvg = letterSamples.map { solid[it] }.average()

        assertTrue("Multi-shade aperture blades should stay solid (>0.90), was $bladeAvg", bladeAvg > 0.90)
        assertTrue("Enclosed bright L cutout should carve cleanly (<0.15), was $letterAvg", letterAvg < 0.15)
    }

    @Test
    fun enclosedInnerContrastCutoutsCarveOutCleanlyInBranch2AndBranch3a() {
        val w = 192
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

        // Part A: Branch 2 tapered whale/orca silhouette (boxFillRatio <= 0.54) with compact enclosed white eye
        val pixels2 = IntArray(w * w)
        val bodySamples2 = mutableListOf<Int>()
        val eyeSamples2 = mutableListOf<Int>()
        val darkBody = rgb(24, 34, 48)
        val bellyGray = rgb(92, 108, 124)
        val eyeWhite = rgb(252, 252, 252)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val mainBody = kotlin.math.hypot((x - 96f) / 56f, (y - 102f) / 34f) <= 1f
                val dorsalFin = x in 76..98 && y in 38..74 && (x - 76) <= (y - 38) * 2 / 3
                val tailFin = x in 32..52 && y in 74..128 && kotlin.math.abs(y - 102) >= (x - 32) / 2
                if (mainBody || dorsalFin || tailFin) {
                    val eyeDist = kotlin.math.hypot(x - 118f, y - 92f)
                    val idx = y * w + x
                    when {
                        eyeDist <= 7f -> {
                            pixels2[idx] = eyeWhite
                            if (eyeDist <= 4f) eyeSamples2.add(idx)
                        }
                        y > 110 -> {
                            pixels2[idx] = bellyGray
                            if (mainBody && eyeDist > 12f) bodySamples2.add(idx)
                        }
                        else -> {
                            pixels2[idx] = darkBody
                            if (mainBody && eyeDist > 12f) bodySamples2.add(idx)
                        }
                    }
                }
            }
        }
        val res2 = IconStyleRenderer.extractGlyphResultFromPixels(pixels2, w, w, 1.25f, isAdaptiveForeground = true)
        val solid2 = IconStyleRenderer.computeSolidGraphicMask(res2.mask, res2.activeAreaMask, w, w, res2.isContinuousScene)
        val bodyAvg2 = bodySamples2.map { solid2[it] }.average()
        val eyeAvg2 = eyeSamples2.map { solid2[it] }.average()
        assertTrue("Branch 2 dark body stays solid (>0.90), was $bodyAvg2", bodyAvg2 > 0.90)
        assertTrue("Branch 2 compact enclosed white eye carves out (<0.15), was $eyeAvg2", eyeAvg2 < 0.15)

        // Part B: Branch 3a dark plate with enclosed dark pocket inside bright circle (enclosed dark pocket style)
        val plateColor = rgb(26, 28, 36)
        val pixels3 = IntArray(w * w) { plateColor }
        val circleColor = rgb(245, 200, 45)
        val fgSamples3 = mutableListOf<Int>()
        val cutoutSamples3 = mutableListOf<Int>()
        for (y in 0 until w) {
            for (x in 0 until w) {
                val dist = kotlin.math.hypot(x - 96f, y - 96f)
                if (dist <= 56f) {
                    val pocketDist = kotlin.math.hypot(x - 108f, y - 96f)
                    val idx = y * w + x
                    if (pocketDist <= 12f) {
                        pixels3[idx] = plateColor
                        if (pocketDist <= 7f) cutoutSamples3.add(idx)
                    } else {
                        pixels3[idx] = circleColor
                        if (dist <= 48f && pocketDist > 16f) fgSamples3.add(idx)
                    }
                }
            }
        }
        val res3 = IconStyleRenderer.extractGlyphResultFromPixels(pixels3, w, w, 1.25f)
        val solid3 = IconStyleRenderer.computeSolidGraphicMask(res3.mask, res3.activeAreaMask, w, w, res3.isContinuousScene)
        val fgAvg3 = fgSamples3.map { solid3[it] }.average()
        val cutoutAvg3 = cutoutSamples3.map { solid3[it] }.average()
        assertTrue("Branch 3a bright body stays solid (>0.90), was $fgAvg3", fgAvg3 > 0.90)
        assertTrue("Branch 3a compact enclosed cutout carves out (<0.15), was $cutoutAvg3", cutoutAvg3 < 0.15)
    }

    @Test
    fun painterlyDarkSubjectOnOceanGradientRoutesToContinuousSceneUnlikeFlatPastelFlower() {
        val w = 192
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

        // Subnautica-like: smooth deep ocean gradient + painterly dark multi-hue fish creature
        val oceanPixels = IntArray(w * w)
        for (y in 0 until w) {
            val t = y / (w - 1f)
            val bgR = (8 + (1f - t) * 18).toInt()
            val bgG = (45 + (1f - t) * 120).toInt()
            val bgB = (95 + (1f - t) * 120).toInt()
            for (x in 0 until w) {
                val idx = y * w + x
                val dx = (x - 94f) / 56f
                val dy = (y - 96f) / 38f
                val bodyDist = kotlin.math.hypot(dx, dy)
                val eyeDist = kotlin.math.hypot(x - 114f, y - 92f)
                oceanPixels[idx] = when {
                    eyeDist <= 12f -> {
                        val glow = (1f - eyeDist / 12f)
                        rgb((175 + glow * 75).toInt(), (110 + glow * 105).toInt(), (18 + glow * 40).toInt())
                    }
                    bodyDist <= 1f -> {
                        val waveA = 0.5f + 0.5f * kotlin.math.sin(x * 0.14f + y * 0.08f)
                        val waveB = 0.5f + 0.5f * kotlin.math.cos(x * 0.09f - y * 0.16f)
                        val r = (18 + waveA * 145).toInt().coerceIn(0, 255)
                        val g = (38 + waveB * 92 + (1f - bodyDist) * 35).toInt().coerceIn(0, 255)
                        val b = (14 + (1f - waveA) * 58 + bodyDist * 22).toInt().coerceIn(0, 255)
                        rgb(r, g, b)
                    }
                    else -> rgb(bgR, bgG, bgB)
                }
            }
        }
        val oceanRes = IconStyleRenderer.extractGlyphResultFromPixels(oceanPixels, w, w, 1.25f)
        assertTrue("Dark painterly creature on ocean gradient should route to continuous scene", oceanRes.isContinuousScene)

        // Gallery-like: clean white plate with flat geometric pastel petals
        val pastelBg = rgb(248, 249, 252)
        val flowerPixels = IntArray(w * w) { pastelBg }
        val petalPalette = intArrayOf(
            rgb(255, 130, 120),
            rgb(255, 175, 110),
            rgb(250, 215, 95),
            rgb(115, 215, 175),
            rgb(115, 185, 245),
            rgb(180, 145, 240)
        )
        for (p in 0 until 6) {
            val angle = p * (kotlin.math.PI / 3.0)
            val cx = 96.0 + kotlin.math.cos(angle) * 32.0
            val cy = 96.0 + kotlin.math.sin(angle) * 32.0
            val color = petalPalette[p]
            for (y in 0 until w) {
                for (x in 0 until w) {
                    if (kotlin.math.hypot((x - cx).toFloat(), (y - cy).toFloat()) <= 20f) {
                        flowerPixels[y * w + x] = color
                    }
                }
            }
        }
        val flowerRes = IconStyleRenderer.extractGlyphResultFromPixels(flowerPixels, w, w, 1.25f)
        assertFalse("Flat pastel geometric flower on clean white plate must stay crisp graphic", flowerRes.isContinuousScene)
    }

    @Test
    fun computeSolidGraphicMaskPrunesTinyIsolatedSpecksWhileKeepingIntentionalDots() {
        val w = 192
        val mask = FloatArray(w * w)
        // Main center square glyph
        for (y in 68..124) {
            for (x in 68..124) {
                mask[y * w + x] = 1f
            }
        }
        // Intentional 10px-radius dot
        for (y in 34..62) {
            for (x in 134..162) {
                if (kotlin.math.hypot(x - 148f, y - 48f) <= 10f) {
                    mask[y * w + x] = 1f
                }
            }
        }
        // Two isolated 2px noise specks
        for (y in 150..151) {
            for (x in 28..29) {
                mask[y * w + x] = 1f
            }
        }
        mask[160 * w + 162] = 1f
        mask[161 * w + 162] = 1f

        val solid = IconStyleRenderer.computeSolidGraphicMask(mask, null, w, w, isContinuousScene = false)
        assertTrue("Main glyph should remain solid (>0.95)", solid[96 * w + 96] > 0.95f)
        assertTrue("Intentional 10px-radius dot should survive (>0.95)", solid[48 * w + 148] > 0.95f)
        assertTrue("Isolated 2x2 noise speck should be pruned (<0.05)", solid[150 * w + 28] < 0.05f)
        assertTrue("Isolated 1x2 noise speck should be pruned (<0.05)", solid[160 * w + 162] < 0.05f)
    }

    @Test
    fun hasIntentionalAlphaShadingDetectsTranslucentAndShadedLayersWithoutTrippingOnBinary() {
        val w = 192
        // 1. Overlapping translucent + solid circles (overlapping translucent + solid circles)
        val tonalMask = FloatArray(w * w)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val c1 = kotlin.math.hypot(x - 82f, y - 96f) <= 36f
                val c2 = kotlin.math.hypot(x - 112f, y - 96f) <= 36f
                tonalMask[y * w + x] = when {
                    c2 -> 1.0f
                    c1 -> 0.62f
                    else -> 0f
                }
            }
        }
        assertTrue("Overlapping translucent + solid layer should detect intentional alpha shading", IconStyleRenderer.hasIntentionalAlphaShading(tonalMask, w, w))

        // 2. Crisp binary vector
        val binaryMask = FloatArray(w * w)
        for (y in 48..144) {
            for (x in 48..144) binaryMask[y * w + x] = 1.0f
        }
        assertFalse("Flat binary mask must not be flagged as alpha-shaded", IconStyleRenderer.hasIntentionalAlphaShading(binaryMask, w, w))

        // 3. Uniform semi-transparent layer (no 100% solid anchor)
        val uniformMidMask = FloatArray(w * w)
        for (y in 48..144) {
            for (x in 48..144) uniformMidMask[y * w + x] = 0.50f
        }
        assertFalse("Uniform 50% mask without solid ink anchor must stay promotable", IconStyleRenderer.hasIntentionalAlphaShading(uniformMidMask, w, w))
    }

    @Test
    fun twoToneSplitCardWithRimTouchingWhiteSymbolKeepsSymbolSolid() {
        val w = 192
        val pixels = IntArray(w * w)
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        val cyan = rgb(0, 195, 225)
        val darkTeal = rgb(0, 75, 102)
        val white = rgb(255, 255, 255)
        val symbolSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val idx = y * w + x
                val inArrow = (x in 52..116 && y in 52..72) ||
                    (x in 52..72 && y in 52..140) ||
                    (x in 72..140 && kotlin.math.abs(y - 102) <= 14) ||
                    (x in 118..146 && kotlin.math.abs(y - 102) <= (146 - x))
                val inRimBridge = y in 0..51 && x in 56..68
                when {
                    inArrow || inRimBridge -> {
                        pixels[idx] = white
                        if (inArrow && x in 58..68 && y in 58..134) symbolSamples.add(idx)
                    }
                    x < 104 -> pixels[idx] = cyan
                    else -> pixels[idx] = darkTeal
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val symbolAvg = symbolSamples.map { solid[it] }.average()
        assertTrue("White symbol touching <14% of rim on 2-tone card should stay solid (>0.90), was $symbolAvg", symbolAvg > 0.90)
    }

    @Test
    fun splitPlateSuppressesAntiAliasedSeamBetweenHalvesWhileKeepingGlyphs() {
        val w = 192
        val pixels = IntArray(w * w)
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        val blue = rgb(66, 133, 244)
        val lightGray = rgb(232, 234, 237)
        val seamMid = rgb(149, 184, 240)
        val white = rgb(255, 255, 255)
        val darkGray = rgb(90, 94, 100)
        val seamSamples = mutableListOf<Int>()
        val glyphSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            val splitX = (96f - (y - 96f) * 0.12f).roundToInt()
            for (x in 0 until w) {
                val idx = y * w + x
                val inLeftGlyph = x in 36..72 && y in 66..126 && (x < 46 || y < 76 || y > 116 || (x > 58 && y > 92))
                val inRightGlyph = x in 118..154 && y in 66..126 && (y in 70..80 || kotlin.math.abs((x - 136) - (y - 98)) <= 5 || kotlin.math.abs((136 - x) - (y - 98)) <= 5)
                when {
                    inLeftGlyph -> {
                        pixels[idx] = white
                        glyphSamples.add(idx)
                    }
                    inRightGlyph -> {
                        pixels[idx] = darkGray
                        glyphSamples.add(idx)
                    }
                    kotlin.math.abs(x - splitX) <= 1 -> {
                        pixels[idx] = seamMid
                        if (y in 20..56) seamSamples.add(idx)
                    }
                    x < splitX -> pixels[idx] = blue
                    else -> pixels[idx] = lightGray
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val glyphAvg = glyphSamples.map { solid[it] }.average()
        val seamAvg = seamSamples.map { solid[it] }.average()
        assertTrue("Both glyphs should survive (>0.90), was $glyphAvg", glyphAvg > 0.90)
        assertTrue("Anti-aliased seam between halves should be suppressed (<0.05), was $seamAvg", seamAvg < 0.05)
    }

    @Test
    fun whitePlateWithDarkMultiShadeShapesAndThinAntiAliasedFringeKeepsForegroundSolid() {
        val w = 192
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        val whitePlate = rgb(252, 252, 252)
        val orangeBox = rgb(215, 76, 18)
        val lightOrangeFringe = rgb(242, 198, 172) // thin 1px AA fringe (>0.69 lum)
        val darkBurgundy = rgb(142, 36, 10)
        val pixels = IntArray(w * w) { whitePlate }
        val bladeSamples = mutableListOf<Int>()
        val letterCutoutSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val idx = y * w + x
                val distCircle = kotlin.math.hypot(x - 108f, y - 96f)
                val inBox = x in 50..92 && y in 74..118
                val isThinBoxEdge = inBox && (x == 50 || x == 92 || y == 74 || y == 118)
                val inLetterL = (x in 64..70 && y in 84..108) || (x in 64..82 && y in 102..108)
                when {
                    inLetterL -> {
                        pixels[idx] = whitePlate
                        letterCutoutSamples.add(idx)
                    }
                    isThinBoxEdge -> pixels[idx] = lightOrangeFringe
                    inBox -> {
                        pixels[idx] = orangeBox
                        bladeSamples.add(idx)
                    }
                    distCircle <= 44f -> {
                        pixels[idx] = if (y < 96) darkBurgundy else orangeBox
                        if (x > 98 && distCircle <= 36f) bladeSamples.add(idx)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val bladeAvg = bladeSamples.map { solid[it] }.average()
        val letterAvg = letterCutoutSamples.map { solid[it] }.average()
        assertTrue("Multi-shade Lens-like blades and L-box should stay solid (>0.90), was $bladeAvg", bladeAvg > 0.90)
        assertTrue("Enclosed white L cutout inside box should carve out (<0.15), was $letterAvg", letterAvg < 0.15)
    }

    @Test
    fun computeGlyphLineMask_continuousScene_distillsClutteredCollageToCleanMinimalOutlines() {
        val w = 288
        val sceneMask = FloatArray(w * w) { 0.10f }
        // Busy multi-object collage with noisy high-frequency checkers inside multiple bold shapes
        val majorEdgeSamples = mutableListOf<Int>()
        for (y in 24 until w - 24) {
            for (x in 24 until w - 24) {
                val i = y * w + x
                val c1 = kotlin.math.hypot(x - 102f, y - 104f) <= 52f
                val c2 = kotlin.math.hypot(x - 186f, y - 182f) <= 52f
                if (c1 || c2) {
                    val checker = if (((x / 4) + (y / 4)) % 2 == 0) 0.18f else 0.0f
                    sceneMask[i] = (0.76f + checker).coerceIn(0f, 1f)
                    if (kotlin.math.abs(kotlin.math.hypot(x - 102f, y - 104f) - 52f) <= 1.2f) {
                        majorEdgeSamples.add(i)
                    }
                } else if (((x / 5) * 3 + (y / 5) * 7) % 5 == 0) {
                    sceneMask[i] = 0.28f
                }
            }
        }
        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = sceneMask,
            w = w,
            h = w,
            glyphSpan = 220f,
            isContinuousScene = true,
        )
        val activeCoverage = lines.count { it > 0.35f }.toFloat() / lines.size
        val majorEdgeMax = majorEdgeSamples.maxOf { lines[it] }
        assertTrue("Cluttered scene outline coverage should stay minimalist (<0.32f), was $activeCoverage", activeCoverage < 0.32f)
        assertTrue("Major object silhouette contour must stay visible (>0.50), was $majorEdgeMax", majorEdgeMax > 0.50f)
    }

    @Test
    fun computeGlyphLineMask_overlappingMultiToneShapes_tracesOuterAndInternalSeam() {
        val w = 288
        val mask = FloatArray(w * w)
        val outerArcSamples = mutableListOf<Int>()
        val internalSeamSamples = mutableListOf<Int>()
        val interiorFlatSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val d1 = kotlin.math.hypot(x - 118f, y - 144f)
                val d2 = kotlin.math.hypot(x - 170f, y - 144f)
                val i = y * w + x
                when {
                    d2 <= 62f -> {
                        mask[i] = 1.0f
                        if (d1 < 54f && kotlin.math.abs(d2 - 62f) <= 1.5f) {
                            internalSeamSamples.add(i)
                        } else if (d2 <= 30f && d1 > 70f) {
                            interiorFlatSamples.add(i)
                        }
                    }
                    d1 <= 62f -> {
                        mask[i] = 0.62f
                        if (kotlin.math.abs(d1 - 62f) <= 1.5f && d2 > 68f) {
                            outerArcSamples.add(i)
                        }
                    }
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 176f,
            isContinuousScene = false,
        )
        val outerMax = outerArcSamples.maxOf { lines[it] }
        val seamMax = internalSeamSamples.maxOf { lines[it] }
        val flatAvg = interiorFlatSamples.map { lines[it] }.average()
        assertTrue("Outer circle contour should trace strongly (>0.60), was $outerMax", outerMax > 0.60f)
        assertTrue("Internal overlapping seam between 0.62 and 1.0 should trace cleanly (>0.60), was $seamMax", seamMax > 0.60f)
        assertTrue("Solid interior far from boundaries should hollow out (<0.10), was $flatAvg", flatAvg < 0.10)
    }

    @Test
    fun sampleDotMatrixGrid_thinDiagonalStroke_preservesContinuityWithCleanMargins() {
        val w = 288
        val mask = FloatArray(w * w)
        for (y in 48..240) {
            for (x in 48..240) {
                if (kotlin.math.abs(x - y) <= 2) {
                    mask[y * w + x] = 1.0f
                }
            }
        }
        val grid = IconStyleRenderer.sampleDotMatrixGrid(
            mask = mask,
            maskSize = w,
            gridN = 23,
            boundsLeft = 48f,
            boundsTop = 48f,
            boundsRight = 241f,
            boundsBottom = 241f,
            dstLeft = 48f,
            dstTop = 48f,
            scale = 1f,
            startX = 48f,
            startY = 48f,
            cell = (241f - 48f) / 23f,
            isContinuousScene = false,
        )
        val diagValues = (2..20).map { idx -> grid[idx][idx] }
        assertTrue("Thin diagonal stroke should stay continuously lit (>=0.27 at every sample), min=${diagValues.minOrNull()}", diagValues.all { it >= 0.27f })
        assertTrue("Far off-diagonal corner margin must stay dark (0f), was ${grid[0][22]}", grid[0][22] == 0f)
        assertTrue("Opposite off-diagonal margin must stay dark (0f), was ${grid[22][0]}", grid[22][0] == 0f)
    }

    @Test
    fun computeGlyphLineMask_lowContrastDarkContinuousSceneProducesCleanVisibleOutlines() {
        val w = 288
        val sceneMask = FloatArray(w * w)
        val activeMask = FloatArray(w * w)
        val edgeSamples = mutableListOf<Int>()
        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val inDisk = kotlin.math.hypot(x - 144f, y - 144f) <= 116f
                if (inDisk) {
                    activeMask[i] = 1f
                    val inSubject = kotlin.math.hypot(x - 144f, y - 144f) <= 58f
                    sceneMask[i] = if (inSubject) 0.24f else 0.06f
                    if (kotlin.math.abs(kotlin.math.hypot(x - 144f, y - 144f) - 58f) <= 2f) {
                        edgeSamples.add(i)
                    }
                }
            }
        }
        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = sceneMask,
            w = w,
            h = w,
            glyphSpan = 232f,
            isContinuousScene = true,
            activeAreaMask = activeMask,
        )
        val peak = lines.maxOrNull() ?: 0f
        val cov = lines.count { it > 0.35f }.toFloat() / lines.size
        val edgeAvg = edgeSamples.map { lines[it] }.average()
        assertTrue("Dark low-contrast scene must normalize to bright outlines (peak=$peak)", peak > 0.90f)
        assertTrue("Dark low-contrast scene coverage must be clean minimalist (0.02..0.30), was $cov", cov in 0.02f..0.30f)
        assertTrue("Subject boundary should be cleanly outlined (>0.60), was $edgeAvg", edgeAvg > 0.60)
    }

    @Test
    fun computeGlyphLineMask_dimSingleLayerGlyphNormalizesToCrispOutline() {
        val w = 288
        val dimMask = FloatArray(w * w)
        val strokeSamples = mutableListOf<Int>()
        for (y in 90..198) {
            for (x in 60..228) {
                if (y in 140..147) {
                    dimMask[y * w + x] = 0.30f
                    if (x in 80..208 && y in 143..144) strokeSamples.add(y * w + x)
                }
            }
        }
        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = dimMask,
            w = w,
            h = w,
            glyphSpan = 168f,
            isContinuousScene = false,
        )
        val peak = lines.maxOrNull() ?: 0f
        val strokeAvg = strokeSamples.map { lines[it] }.average()
        assertTrue("Dim glyph mask should normalize to bright peak (>0.90), was $peak", peak > 0.90f)
        assertTrue("Dim glyph stroke should stay bright (>0.90), was $strokeAvg", strokeAvg > 0.90)
    }

    @Test
    fun computeGlyphLineMask_overlappingTranslucentCirclesTracesOuterAndInternalArc() {
        val w = 288
        val mask = FloatArray(w * w)
        val outerArcSamples = mutableListOf<Int>()
        val internalArcSamples = mutableListOf<Int>()
        for (y in 0 until w) {
            for (x in 0 until w) {
                val d1 = kotlin.math.hypot(x - 118f, y - 144f)
                val d2 = kotlin.math.hypot(x - 170f, y - 144f)
                val i = y * w + x
                when {
                    d2 <= 62f -> {
                        mask[i] = 1.0f
                        if (d1 < 54f && kotlin.math.abs(d2 - 62f) <= 1.5f) {
                            internalArcSamples.add(i)
                        }
                    }
                    d1 <= 62f -> {
                        mask[i] = 0.78f
                        if (kotlin.math.abs(d1 - 62f) <= 1.5f && d2 > 68f) {
                            outerArcSamples.add(i)
                        }
                    }
                }
            }
        }
        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 176f,
            isContinuousScene = false,
        )
        val outerMax = outerArcSamples.maxOf { lines[it] }
        val internalMax = internalArcSamples.maxOf { lines[it] }
        assertTrue("Outer overlapping circle contour should trace strongly (>0.65), was $outerMax", outerMax > 0.65f)
        assertTrue("Internal 0.78->1.0 overlapping arc must trace cleanly (>0.65), was $internalMax", internalMax > 0.65f)
    }

    @Test
    fun visualSheetDumpWhenRequested() {
        val dumpDir = System.getProperty("iconsmith.visualDumpDir") ?: return
        val w = 288
        val sheet = java.awt.image.BufferedImage(w * 6 + 70, w * 2 + 40, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val g2 = sheet.createGraphics()
        g2.color = java.awt.Color(0x101012)
        g2.fillRect(0, 0, sheet.width, sheet.height)

        fun addSample(col: Int, pixels: IntArray) {
            val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
            val classic = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
            val line = IconStyleRenderer.computeGlyphLineMask(res.mask, w, w, glyphSpan = 0f, isContinuousScene = res.isContinuousScene, activeAreaMask = res.activeAreaMask)
            val xOff = 10 + col * (w + 10)
            fun drawTile(yOff: Int, m: FloatArray) {
                for (y in 0 until w) {
                    for (x in 0 until w) {
                        val dx = x - w / 2f
                        val dy = y - w / 2f
                        if (dx * dx + dy * dy <= (w * 0.44f) * (w * 0.44f)) {
                            val a = m[y * w + x].coerceIn(0f, 1f)
                            val c = (a * 255f).roundToInt().coerceIn(0, 255)
                            sheet.setRGB(xOff + x, yOff + y, (0xFF shl 24) or (c shl 16) or (c shl 8) or c)
                        }
                    }
                }
            }
            drawTile(10, classic)
            drawTile(w + 25, line)
        }

        // 0: 4-quadrant 1-2-3-4
        addSample(0, IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val cx = w / 2
            val cy = w / 2
            val inNum = (abs(x - cx) <= 10 && abs(y - cy) <= 44) || (abs(y - cy) <= 10 && x in (cx - 42)..(cx + 22))
            if (inNum) argb(255, 250, 250, 252) else when {
                x < cx && y < cy -> argb(255, 232, 54, 62)
                x >= cx && y < cy -> argb(255, 252, 206, 34)
                x < cx && y >= cy -> argb(255, 56, 178, 72)
                else -> argb(255, 36, 118, 238)
            }
        })
        // 1: Painted sunset + snow + dark silhouette
        addSample(1, IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val cx = w / 2f
            val distMoon = kotlin.math.hypot(x - cx, y - w * 0.36f)
            val inSkier = kotlin.math.hypot(x - cx * 1.15f, y - w * 0.25f) <= 10f
            val inMill = abs(x - cx.roundToInt()) <= 6 && y in (w * 0.46f).roundToInt()..(w * 0.66f).roundToInt()
            when {
                inSkier || inMill -> argb(255, 24, 30, 50)
                distMoon <= 22f -> argb(255, 250, 248, 240)
                y > w * 0.64f -> argb(255, 26, 34, 54)
                else -> {
                    val t = (y / (w * 0.64f)).coerceIn(0f, 1f)
                    argb(255, (24 + t * 205).roundToInt(), (38 + t * 182).roundToInt(), (88 + t * 130).roundToInt())
                }
            }
        })
        // 2: #DRIVE car on natural sand dune gradient
        addSample(2, IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val inCar = x in 94..194 && y in 86..202
            val inGlass = x in 114..174 && y in 112..136
            val dune = (kotlin.math.sin(x * 0.04) * 14.0 + kotlin.math.cos(y * 0.05) * 12.0).roundToInt()
            when {
                inGlass -> argb(255, 28, 34, 44)
                inCar -> argb(255, 244, 242, 238)
                else -> argb(255, (186 + dune).coerceIn(0, 255), (156 + dune).coerceIn(0, 255), (112 + dune).coerceIn(0, 255))
            }
        })
        // 3: Routines+ multi-color ring + white plus
        addSample(3, IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val d = kotlin.math.hypot((x - w / 2f).toDouble(), (y - w / 2f).toDouble())
            val inPlus = (abs(x - w / 2) <= 6 && abs(y - w / 2) <= 22) || (abs(y - w / 2) <= 6 && abs(x - w / 2) <= 22)
            when {
                inPlus -> argb(255, 250, 252, 255)
                d in 46.0..66.0 && x < w / 2 -> argb(255, 36, 72, 168)
                d in 46.0..66.0 -> argb(255, 250, 252, 255)
                else -> argb(255, 24, 26, 34)
            }
        })
        // 4: Teal glossy plate + dark screen + white bezel + 'a'
        addSample(4, IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val inCard = x in 68..220 && y in 80..208
            val inScreen = x in 82..206 && y in 94..186
            val inA = kotlin.math.hypot(x - w / 2f, y - w * 0.48f) <= 16f
            when {
                inA -> argb(255, 250, 252, 255)
                inScreen -> argb(255, 18, 28, 38)
                inCard -> argb(255, 242, 248, 252)
                else -> {
                    val shade = ((y * 35) / w)
                    argb(255, (28 + shade).coerceIn(0, 255), (156 + shade).coerceIn(0, 255), (186 + shade).coerceIn(0, 255))
                }
            }
        })
        // 5: Heavy solid X + curved wave strokes
        addSample(5, IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val d1 = abs((x - w / 2) - (y - w / 2))
            val d2 = abs((x - w / 2) + (y - w / 2))
            if (x in 64..224 && y in 64..224 && (d1 <= 14 || d2 <= 14)) argb(255, 250, 250, 252) else argb(255, 0, 0, 0)
        })

        g2.dispose()
        val outFile = java.io.File(dumpDir, "visual_check.png")
        outFile.parentFile?.mkdirs()
        javax.imageio.ImageIO.write(sheet, "png", outFile)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_extractsIsoluminantColorEdgesAndKeepsFlatInteriorClean() {
        val w = 256
        val pixels = IntArray(w * w)
        val seamSamples = mutableListOf<Int>()
        val flatInteriorSamples = mutableListOf<Int>()
        // Same luminance (~95/255): red plate (255,30,30) with blue central emblem (30,60,255)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val dist = kotlin.math.hypot(x - 128f, y - 128f)
                pixels[i] = if (dist <= 52f) {
                    if (kotlin.math.abs(dist - 52f) <= 1.8f) seamSamples.add(i)
                    if (dist <= 26f) flatInteriorSamples.add(i)
                    argb(255, 30, 60, 255)
                } else {
                    argb(255, 255, 30, 30)
                }
            }
        }

        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(
            pixels = pixels,
            w = w,
            h = w,
        )
        val seamAvg = seamSamples.map { lines[it] }.average()
        val interiorMax = flatInteriorSamples.maxOf { lines[it] }
        assertTrue("Color-only boundary must extract crisp glyph line (>0.75), was $seamAvg", seamAvg > 0.75)
        assertTrue("Flat color interior must stay clean (<0.05), was $interiorMax", interiorMax < 0.05f)
    }

    @Test
    fun computeGlyphLineMask_smoothGradientDoesNotCreateFakeInteriorRings() {
        val w = 288
        val mask = FloatArray(w * w)
        val outerSamples = mutableListOf<Int>()
        val smoothGradSamples = mutableListOf<Int>()
        for (y in 0 until w) {
            for (x in 0 until w) {
                val dist = kotlin.math.hypot(x - 144f, y - 144f)
                val i = y * w + x
                if (dist <= 78f) {
                    // Smooth falloff from 0.98 at center down to 0.38 at outer boundary (like shaded petals/glow)
                    val v = (0.38f + (1f - dist / 78f) * 0.60f).coerceIn(0f, 1f)
                    mask[i] = v
                    if (kotlin.math.abs(dist - 76.5f) <= 1.5f) outerSamples.add(i)
                    if (dist in 10f..48f) smoothGradSamples.add(i)
                }
            }
        }
        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 156f,
            isContinuousScene = false,
        )
        val outerAvg = outerSamples.map { lines[it] }.average()
        val fakeInteriorMax = smoothGradSamples.maxOf { lines[it] }
        assertTrue("Outer boundary must stay crisp (>0.70), was $outerAvg", outerAvg > 0.70)
        assertTrue("Smooth tonal gradient must not spawn fake interior contour rings (<0.05), was $fakeInteriorMax", fakeInteriorMax < 0.05f)
    }

    @Test
    fun stripThinOuterFrameBorder_removesOuterBoxAroundCenteredLogo() {
        val w = 192
        val mask = FloatArray(w * w)
        for (y in 20..171) {
            for (x in 20..171) {
                val onBorder = x in 20..22 || x in 169..171 || y in 20..22 || y in 169..171
                val inCenter = kotlin.math.hypot(x - 96f, y - 96f) <= 28f
                if (onBorder || inCenter) {
                    mask[y * w + x] = 1f
                }
            }
        }
        val stripped = IconStyleRenderer.stripThinOuterFrameBorder(mask, w, w)
        val bounds = IconStyleRenderer.computeRobustBoundsArray(stripped, w, w)
        assertTrue("Outer border left side must be stripped (>=60), was ${bounds[0]}", bounds[0] >= 60)
        assertTrue("Outer border right side must be stripped (<=132), was ${bounds[2]}", bounds[2] <= 132)
        assertTrue("Center emblem must survive cleanly", stripped[96 * w + 96] > 0.9f)
    }

    @Test
    fun stripUniformTranslucentMonoPlate_stripsContainerButPreservesRadialPetals() {
        val w = 192
        // 1. Contacts-like solid white center emblem on uniform translucent rounded plate (alpha 0.45)
        val contactsMask = FloatArray(w * w)
        for (y in 24..167) {
            for (x in 24..167) {
                contactsMask[y * w + x] = 0.45f
            }
        }
        for (y in 66..126) {
            for (x in 66..126) {
                if (kotlin.math.hypot(x - 96f, y - 96f) <= 28f) {
                    contactsMask[y * w + x] = 1.0f
                }
            }
        }
        val strippedContacts = IconStyleRenderer.stripUniformTranslucentMonoPlate(contactsMask, w, w)
        assertNotNull("Uniform translucent container plate behind enclosed solid glyph must strip cleanly", strippedContacts)
        assertEquals(0f, strippedContacts!![35 * w + 35], 0.01f)
        assertEquals(1f, strippedContacts[96 * w + 96], 0.01f)

        // 2. Gallery-like 6 radial translucent petals touching the center: must NOT trigger plate stripping
        val galleryMask = FloatArray(w * w)
        for (y in 24..167) {
            for (x in 24..167) {
                val dx = (x - 96f)
                val dy = (y - 96f)
                val d = kotlin.math.hypot(dx, dy)
                val angle = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
                val petalWave = kotlin.math.cos(angle * 3.0)
                if (d <= 64f && (d <= 18f || petalWave > 0.35)) {
                    galleryMask[y * w + x] = if (d <= 18f) 1.0f else 0.48f
                }
            }
        }
        val strippedGallery = IconStyleRenderer.stripUniformTranslucentMonoPlate(galleryMask, w, w)
        assertNull("Radial petal icon must preserve shaded translucent petals", strippedGallery)
    }

    @Test
    fun hasShadedRectangularCorners_rejectsSparseCornerDigits() {
        val w = 192
        val sudokuMask = FloatArray(w * w)
        // Thin 3px corner digits near all 4 corners (0.50f density like Sudoku blue digits)
        for (y in 24..46) {
            for (x in 26..28) sudokuMask[y * w + x] = 0.50f
            for (x in 162..164) sudokuMask[y * w + x] = 0.50f
        }
        for (y in 146..168) {
            for (x in 26..28) sudokuMask[y * w + x] = 0.50f
            for (x in 162..164) sudokuMask[y * w + x] = 0.50f
        }
        assertFalse(
            "Sparse corner digits must not trigger corner card clipping",
            IconStyleRenderer.hasShadedRectangularCorners(sudokuMask, w, w, 20f, 20f, 172f, 172f),
        )

        val cardMask = FloatArray(w * w)
        for (y in 20..171) {
            for (x in 20..171) cardMask[y * w + x] = 0.45f
        }
        assertTrue(
            "Uniform shaded 7x7 corners must still detect shaded rectangular cards",
            IconStyleRenderer.hasShadedRectangularCorners(cardMask, w, w, 20f, 20f, 172f, 172f),
        )

        val bwPx = intArrayOf(
            argb(255, 10, 12, 16),
            argb(255, 10, 12, 16),
            argb(255, 0, 90, 255),
            argb(255, 0, 90, 255),
        ).let { base -> IntArray(64) { idx -> base[idx % 4] } }
        IconStyleRenderer.applyChromaAwareFallbackBwFromPixels(bwPx, invertGlyph = false)
        val blueGray = bwPx[2] and 0xFF
        val bgGray = bwPx[0] and 0xFF
        assertTrue("Chroma-aware fallback B&W must lift blue logos crisply ($blueGray vs $bgGray)", blueGray > bgGray + 150)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_clutteredGameSceneStaysMinimalistUnderCoverageCap() {
        val w = 256
        val pixels = IntArray(w * w)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val check = ((x / 6) + (y / 6)) % 2
                pixels[y * w + x] = when {
                    kotlin.math.hypot(x - 128f, y - 128f) <= 48f -> argb(255, 245, 245, 248)
                    check == 0 -> argb(255, 36, 118, 210)
                    else -> argb(255, 22, 92, 178)
                }
            }
        }
        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(pixels, w, w)
        val activeCov = lines.count { it > 0.35f }.toFloat() / lines.size
        assertTrue("Cluttered game background should stay clean & minimalist (<0.20), was $activeCov", activeCov < 0.20f)
    }

    @Test
    fun stripUniformTranslucentMonoPlate_preservesShadedHeadCrownWithoutSquashing() {
        val w = 192
        val contactsMask = FloatArray(w * w)
        for (y in 20 until 172) {
            for (x in 20 until 172) {
                contactsMask[y * w + x] = 0.45f
            }
        }
        val topCrownSamples = mutableListOf<Int>()
        val shoulderSamples = mutableListOf<Int>()
        for (y in 0 until w) {
            for (x in 0 until w) {
                val headDist = kotlin.math.hypot(x - 96f, y - 70f)
                val shoulderDist = kotlin.math.hypot((x - 96f) / 42f, (y - 124f) / 24f)
                val i = y * w + x
                when {
                    headDist <= 22f -> {
                        val grad = 0.70f + (1f - headDist / 22f) * 0.30f
                        contactsMask[i] = grad.coerceIn(0f, 1f)
                        if (y in 50..56 && kotlin.math.abs(x - 96) <= 8) topCrownSamples.add(i)
                    }
                    shoulderDist <= 1f && y >= 106 -> {
                        val grad = 0.68f + (1f - shoulderDist) * 0.32f
                        contactsMask[i] = grad.coerceIn(0f, 1f)
                        if (y in 118..126 && kotlin.math.abs(x - 96) <= 18) shoulderSamples.add(i)
                    }
                }
            }
        }

        val stripped = IconStyleRenderer.stripUniformTranslucentMonoPlate(contactsMask, w, w)
        assertNotNull("Uniform 0.45 plate behind shaded person glyph must strip", stripped)
        assertEquals("Uniform outer plate must clear to 0", 0f, stripped!![30 * w + 30], 0.01f)
        val crownAvg = topCrownSamples.map { stripped[it] }.average()
        val shoulderAvg = shoulderSamples.map { stripped[it] }.average()
        assertTrue("Shaded top crown must remain full strength without squashing (>0.90), was $crownAvg", crownAvg > 0.90)
        assertTrue("Shaded shoulders must remain full strength (>0.90), was $shoulderAvg", shoulderAvg > 0.90)
    }

    @Test
    fun applyChromaAwareFallbackBwFromPixels_tamesBrightSkiesWithoutBlowingOutToWhite() {
        val skyPixels = IntArray(64) { idx ->
            when {
                idx < 32 -> argb(255, 95, 215, 255)
                idx < 48 -> argb(255, 255, 255, 255)
                else -> argb(255, 32, 36, 44)
            }
        }
        IconStyleRenderer.applyChromaAwareFallbackBwFromPixels(skyPixels, invertGlyph = false)
        val skyGray = skyPixels[0] and 0xFF
        val highlightGray = skyPixels[32] and 0xFF
        val shadowGray = skyPixels[56] and 0xFF
        assertTrue("Bright colorful sky must not blow out to blinding white (<200), was $skyGray", skyGray < 200)
        assertTrue("Pure specular highlight should stay below 235 (was $highlightGray)", highlightGray < 235)
        assertTrue("Shadow detail must remain much darker than highlight ($shadowGray vs $highlightGray)", shadowGray + 150 < highlightGray)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_suppressesOuterCardRimAndChromaticBlobbing() {
        val w = 256
        val pixels = IntArray(w * w) { idx ->
            val x = idx % w
            val y = idx / w
            val onBorder = x in 3..5 || x in (w - 6)..(w - 4) || y in 3..5 || y in (w - 6)..(w - 4)
            val dR = kotlin.math.hypot(x - 125f, y - 128f)
            val dB = kotlin.math.hypot(x - 131f, y - 128f)
            when {
                onBorder -> argb(255, 190, 210, 235)
                dR <= 40f && dB > 40f -> argb(255, 240, 40, 40)
                dB <= 40f && dR > 40f -> argb(255, 40, 90, 245)
                dR <= 40f -> argb(255, 225, 230, 240)
                else -> argb(255, 22, 26, 36)
            }
        }
        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(
            pixels = pixels,
            w = w,
            h = w,
            sceneShape = SceneShape.CIRCLE,
        )
        val rimPeak = maxOf(lines[128 * w + 4], lines[4 * w + 128])
        assertTrue("Outer card frame sticks near perimeter must be suppressed (<0.05), was $rimPeak", rimPeak < 0.05f)
        val activeCov = lines.count { it > 0.35f }.toFloat() / lines.size
        assertTrue("Chromatic subject edges must stay crisp and minimalist (<0.16), was $activeCov", activeCov < 0.16f)
    }

    @Test
    fun extractGlyphResultFromPixels_multiColorWheelRingWithInnerWhiteRing_keepsFullWheelAndCenterDot() {
        val w = 192
        val cx = w / 2f
        val cy = w / 2f
        val plateGray = argb(255, 228, 228, 232)
        val whiteRing = argb(255, 255, 255, 255)
        val red = argb(255, 234, 67, 53)
        val yellow = argb(255, 251, 188, 5)
        val green = argb(255, 52, 168, 83)
        val blue = argb(255, 66, 133, 244)

        val pixels = IntArray(w * w) { plateGray }
        val wheelSamples = mutableListOf<Int>()
        val ringSamples = mutableListOf<Int>()
        val dotSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val r = kotlin.math.hypot(dx, dy)
                val i = y * w + x
                when {
                    r <= 26f -> {
                        pixels[i] = blue
                        if (r <= 18f) dotSamples.add(i)
                    }
                    r <= 36f -> {
                        pixels[i] = whiteRing
                        if (r in 29f..33f) ringSamples.add(i)
                    }
                    r <= 72f -> {
                        val angle = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble()))
                        pixels[i] = when {
                            angle in -150.0..-30.0 -> red
                            angle > -30.0 && angle <= 90.0 -> yellow
                            else -> green
                        }
                        if (r in 44f..64f) wheelSamples.add(i)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        assertFalse("Multi-color wheel logo should stay crisp graphic, not continuous scene", res.isContinuousScene)
        val solid = IconStyleRenderer.computeSolidGraphicMask(res.mask, res.activeAreaMask, w, w, res.isContinuousScene)
        val wheelAvg = wheelSamples.map { solid[it] }.average()
        val dotAvg = dotSamples.map { solid[it] }.average()
        val ringAvg = ringSamples.map { solid[it] }.average()
        assertTrue("Outer multi-color segmented ring must stay solid (>0.90), was $wheelAvg", wheelAvg > 0.90)
        assertTrue("Center blue dot must stay solid (>0.90), was $dotAvg", dotAvg > 0.90)
        assertTrue("Inner white ring must carve out cleanly (<0.15), was $ringAvg", ringAvg < 0.15)
    }

    @Test
    fun shouldUseFramedFallback_enablesClassicFallbackInGlyphLineOnlyWhenOptionEnabled() {
        val classic = IconStyleConfig(mode = IconStyleMode.MONOCHROME)
        val dotMatrix = IconStyleConfig(mode = IconStyleMode.DOT_MATRIX, glyphLineClassicFallback = true)
        val glyphDefault = IconStyleConfig(mode = IconStyleMode.GLYPH_OUTLINE, glyphLineClassicFallback = false)
        val glyphWithClassic = IconStyleConfig(mode = IconStyleMode.GLYPH_OUTLINE, glyphLineClassicFallback = true)

        assertTrue(IconStyleRenderer.shouldUseFramedFallback(classic, isContinuousScene = true))
        assertFalse(IconStyleRenderer.shouldUseFramedFallback(classic, isContinuousScene = false))

        assertFalse(IconStyleRenderer.shouldUseFramedFallback(dotMatrix, isContinuousScene = true))
        assertFalse(IconStyleRenderer.shouldUseFramedFallback(dotMatrix, isContinuousScene = false))

        assertFalse(IconStyleRenderer.shouldUseFramedFallback(glyphDefault, isContinuousScene = true))
        assertFalse(IconStyleRenderer.shouldUseFramedFallback(glyphDefault, isContinuousScene = false))

        assertTrue(IconStyleRenderer.shouldUseFramedFallback(glyphWithClassic, isContinuousScene = true))
        assertFalse(IconStyleRenderer.shouldUseFramedFallback(glyphWithClassic, isContinuousScene = false))
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_preservesMediumContrastHexagonBesideHighContrastBars() {
        val w = 256
        val cx = w / 2f
        val cy = w / 2f
        val bgWhite = argb(255, 245, 245, 247)
        val hexGray = argb(255, 198, 200, 206)
        val redBar = argb(255, 226, 28, 34)
        val darkBar = argb(255, 24, 26, 30)
        val pixels = IntArray(w * w) { bgWhite }
        val hexRimSamples = mutableListOf<Int>()
        val radialBarSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val d = kotlin.math.hypot(dx, dy)
                val i = y * w + x
                val inHex = max(abs(dx), abs(dx) * 0.5f + abs(dy) * 0.866f) <= 78f
                val onHexRim = kotlin.math.abs(max(abs(dx), abs(dx) * 0.5f + abs(dy) * 0.866f) - 78f) <= 1.8f
                val inHorizBar = d in 16f..42f && abs(dy) <= 4f
                val inVertBar = d in 16f..42f && abs(dx) <= 4f
                when {
                    inHorizBar -> {
                        pixels[i] = redBar
                        if (abs(dy) in 3f..5f && d in 22f..36f) radialBarSamples.add(i)
                    }
                    inVertBar -> {
                        pixels[i] = darkBar
                        if (abs(dx) in 3f..5f && d in 22f..36f) radialBarSamples.add(i)
                    }
                    inHex -> {
                        pixels[i] = hexGray
                        if (onHexRim) hexRimSamples.add(i)
                    }
                }
            }
        }

        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(pixels, w, w)
        val hexRimPeak = hexRimSamples.maxOf { lines[it] }
        val barAvg = radialBarSamples.map { lines[it] }.average()
        assertTrue("Medium-contrast hexagon perimeter must survive beside bold bars (>0.65), was $hexRimPeak", hexRimPeak > 0.65f)
        assertTrue("Inner radial bars must stay clearly traced (>0.55), was $barAvg", barAvg > 0.55)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_preservesBoldTextOverNoisyBackground() {
        val w = 256
        val pixels = IntArray(w * w)
        val letterRimSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val check = ((x / 8) + (y / 8)) % 2
                val baseBg = if (check == 0) argb(255, 68, 92, 138) else argb(255, 96, 128, 86)
                val inBlockO = (x in 76..180 && y in 92..164) && !(x in 94..162 && y in 110..146)
                val onOuterEdge = ((x in 75..77 || x in 179..181) && y in 94..162) ||
                    ((y in 91..93 || y in 163..165) && x in 78..178)
                val i = y * w + x
                pixels[i] = if (inBlockO) argb(255, 250, 250, 252) else baseBg
                if (onOuterEdge) letterRimSamples.add(i)
            }
        }

        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(pixels, w, w)
        val cov = lines.count { it > 0.35f }.toFloat() / lines.size
        val textAvg = letterRimSamples.map { lines[it] }.average()
        assertTrue("Bold central text contour must survive cleanly over noisy backdrop (>0.60), was $textAvg", textAvg > 0.60)
        assertTrue("Coverage must remain minimalist (<0.20), was $cov", cov < 0.20f)
    }

    @Test
    fun computeGlyphLineMask_softBlurryCloudProducesSmoothContinuousOutline() {
        val w = 288
        val mask = FloatArray(w * w)
        val interiorSamples = mutableListOf<Int>()
        for (y in 0 until w) {
            for (x in 0 until w) {
                val d = kotlin.math.hypot(x - 144f, y - 144f)
                // Wide soft feathery blur falloff from r=54..82 (like blurry glow icons)
                val v = when {
                    d <= 54f -> 1f
                    d >= 82f -> 0f
                    else -> {
                        val t = (82f - d) / 28f
                        (t * t * (3f - 2f * t)).coerceIn(0f, 1f)
                    }
                }
                mask[y * w + x] = v
                if (d <= 55f) interiorSamples.add(y * w + x)
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(mask, w, w, glyphSpan = 148f, isContinuousScene = false)
        var rPeak = 68.0
        var bestAvg = -1.0
        for (rCandidate in 56..78) {
            val rF = rCandidate.toDouble()
            val ringAvg = (0 until 72).map { step ->
                val theta = Math.toRadians(step * 5.0)
                val px = (144.0 + rF * kotlin.math.cos(theta)).roundToInt().coerceIn(0, w - 1)
                val py = (144.0 + rF * kotlin.math.sin(theta)).roundToInt().coerceIn(0, w - 1)
                lines[py * w + px].toDouble()
            }.average()
            if (ringAvg > bestAvg) {
                bestAvg = ringAvg
                rPeak = rF
            }
        }

        val minAngleVal = (0 until 72).minOf { step ->
            val theta = Math.toRadians(step * 5.0)
            val px = (144.0 + rPeak * kotlin.math.cos(theta)).roundToInt().coerceIn(0, w - 1)
            val py = (144.0 + rPeak * kotlin.math.sin(theta)).roundToInt().coerceIn(0, w - 1)
            lines[py * w + px]
        }
        val interiorMax = interiorSamples.maxOf { lines[it] }
        assertTrue("Soft blurry edge must produce smooth continuous 360° outline (rPeak=$rPeak, min=$minAngleVal, avg=$bestAvg)", minAngleVal > 0.75f)
        assertTrue("Diffuse interior must not spawn ragged blur chunks (<0.05), was $interiorMax", interiorMax < 0.05f)
    }

    @Test
    fun computeGlyphLineMask_smallLettersBesideSolidPlanetStayCrispWithoutPinholes() {
        val w = 288
        val mask = FloatArray(w * w)
        val planetCenterSamples = mutableListOf<Int>()
        val letterJunctionSamples = mutableListOf<Int>()
        val letterOutsideSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val dPlanet = kotlin.math.hypot(x - 144f, y - 144f)
                // Small 'T' letter above the solid planet with a 12px stem/crossbar junction (width ~10px -> dIn ~5px)
                val inStem = x in 139..149 && y in 66..96
                val inCross = x in 128..160 && y in 60..70
                val inLetter = inStem || inCross
                if (dPlanet <= 38f || inLetter) {
                    mask[i] = 1f
                    if (dPlanet <= 14f) planetCenterSamples.add(i)
                    if (x in 142..146 && y in 64..68) letterJunctionSamples.add(i)
                } else if (x in 134..136 && y in 74..92) {
                    letterOutsideSamples.add(i)
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(mask, w, w, glyphSpan = 190f, isContinuousScene = false)
        val planetCenterMax = planetCenterSamples.maxOf { lines[it] }
        val junctionMin = letterJunctionSamples.minOf { lines[it] }
        val outsideMax = letterOutsideSamples.maxOf { lines[it] }
        assertTrue("Large solid planet interior must hollow out cleanly (<0.05), was $planetCenterMax", planetCenterMax < 0.05f)
        assertTrue("Small letter junction must NOT punch pinhole holes (>0.85), was $junctionMin", junctionMin > 0.85f)
        assertTrue("Small letters must NOT bloat outward (<0.15 outside 3px), was $outsideMax", outsideMax < 0.15f)
    }

    @Test
    fun computeGlyphLineMask_multiArmAsteriskDoesNotPunchWeirdCenterTriangleHole() {
        val w = 288
        val cx = 144f
        val cy = 144f
        val mask = FloatArray(w * w)
        val hubSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val d = kotlin.math.hypot(dx, dy)
                var onArm = false
                for (k in 0 until 3) {
                    val angle = k * Math.PI / 3.0
                    val nx = -kotlin.math.sin(angle).toFloat()
                    val ny = kotlin.math.cos(angle).toFloat()
                    val perpDist = kotlin.math.abs(dx * nx + dy * ny)
                    if (d <= 72f && perpDist <= 5.5f) {
                        onArm = true
                        break
                    }
                }
                if (onArm) {
                    mask[y * w + x] = 1f
                    if (d <= 4.5f) hubSamples.add(y * w + x)
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(mask, w, w, glyphSpan = 160f, isContinuousScene = false)
        val hubMin = hubSamples.minOf { lines[it] }
        assertTrue("6-arm asterisk hub must stay solid without center pinhole (>0.85), was $hubMin", hubMin > 0.85f)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_shapedTransparentIconPreservesOuterSilhouette() {
        val w = 256
        val pixels = IntArray(w * w) // transparent corners
        val leftRimSamples = mutableListOf<Int>()
        val bottomRimSamples = mutableListOf<Int>()

        for (y in 36..220) {
            for (x in 44..212) {
                // Chamfered SD-card silhouette on transparency
                if (x + y < 105) continue
                val i = y * w + x
                pixels[i] = if (x < 128) argb(255, 224, 152, 24) else argb(255, 24, 168, 72)
                if (x in 44..45 && y in 90..190) leftRimSamples.add(i)
                if (y in 219..220 && x in 70..190) bottomRimSamples.add(i)
            }
        }

        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(pixels, w, w)
        val leftAvg = leftRimSamples.map { lines[it] }.average()
        val bottomAvg = bottomRimSamples.map { lines[it] }.average()
        assertTrue("Shaped transparent icon left outer silhouette must stay intact (>0.65), was $leftAvg", leftAvg > 0.65f)
        assertTrue("Shaped transparent icon bottom outer silhouette must stay intact (>0.65), was $bottomAvg", bottomAvg > 0.65f)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_veryLightGrayHexagonOnWhiteSurvivesBesideBlackBars() {
        val w = 256
        val cx = w / 2f
        val cy = w / 2f
        val bgWhite = argb(255, 255, 255, 255)
        val hexLightGray = argb(255, 224, 224, 226)
        val blackBar = argb(255, 18, 20, 24)
        val redBar = argb(255, 226, 28, 34)
        val pixels = IntArray(w * w) { bgWhite }
        val hexRimSamples = mutableListOf<Int>()
        val barSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val d = kotlin.math.hypot(dx, dy)
                val i = y * w + x
                val hexDist = max(abs(dx), abs(dx) * 0.5f + abs(dy) * 0.866f)
                val inHex = hexDist <= 78f
                val onHexRim = kotlin.math.abs(hexDist - 78f) <= 1.8f
                val inHorizBar = d in 16f..42f && abs(dy) <= 4f
                val inVertBar = d in 16f..42f && abs(dx) <= 4f
                when {
                    inHorizBar -> {
                        pixels[i] = redBar
                        if (abs(dy) in 3f..5f && d in 22f..36f) barSamples.add(i)
                    }
                    inVertBar -> {
                        pixels[i] = blackBar
                        if (abs(dx) in 3f..5f && d in 22f..36f) barSamples.add(i)
                    }
                    inHex -> {
                        pixels[i] = hexLightGray
                        if (onHexRim) hexRimSamples.add(i)
                    }
                }
            }
        }

        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(pixels, w, w)
        val hexAvg = hexRimSamples.map { lines[it] }.average()
        val barAvg = barSamples.map { lines[it] }.average()
        assertTrue("Very light #E0E0E2 hexagon on #FFFFFF must survive beside black bars (>0.65), was $hexAvg", hexAvg > 0.65f)
        assertTrue("Inner black/red bars must also stay cleanly outlined (>0.55), was $barAvg", barAvg > 0.55f)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_characterPortraitPreservesCentralEyesAndSmileAndTrimsCropBorders() {
        val w = 256
        val pixels = IntArray(w * w) // transparent outside character foreground
        val outlineNavy = argb(255, 12, 18, 32)
        val hatWhite = argb(255, 240, 242, 246)
        val brimRed = argb(255, 214, 28, 32)
        val peachSkin = argb(255, 244, 178, 124)
        val sprayCyan = argb(255, 42, 198, 244)
        val eyeDark = argb(255, 24, 16, 12)
        val leftEyeSamples = mutableListOf<Int>()
        val rightEyeSamples = mutableListOf<Int>()
        val smileSamples = mutableListOf<Int>()

        for (y in 40..238) {
            for (x in 36..238) {
                val hDx = x - 168f
                val hDy = y - 144f
                val headDist = kotlin.math.hypot(hDx / 68f, hDy / 84f)
                val inHead = headDist <= 1f && x <= 238 && y <= 238
                val inCan = x in 42..98 && y in 118..224
                if (!inHead && !inCan) continue

                val i = y * w + x
                if (inHead) {
                    val onOuterComicBorder = headDist >= 0.90f && x < 235 && y < 235
                    pixels[i] = when {
                        onOuterComicBorder -> outlineNavy
                        y < 92 -> hatWhite
                        y < 110 -> brimRed
                        else -> peachSkin
                    }
                } else {
                    val onCanBorder = x <= 48 || x >= 92 || y <= 124 || y >= 218
                    pixels[i] = if (onCanBorder) outlineNavy else sprayCyan
                }
            }
        }

        // Draw compact eyebrows, eyes, and warm smile inside face (avoiding y=238 crop)
        for (y in 122..196) {
            for (x in 118..216) {
                val i = y * w + x
                val dLeftEye = kotlin.math.hypot((x - 142f) / 11f, (y - 148f) / 10f)
                val dRightEye = kotlin.math.hypot((x - 192f) / 11f, (y - 148f) / 10f)
                val inLeftBrow = x in 128..154 && y in 126..132
                val inRightBrow = x in 178..204 && y in 126..132
                val sDx = x - 168f
                val smileY = 186f - (sDx * sDx) / 280f
                val onSmile = abs(sDx) <= 24f && kotlin.math.abs(y - smileY) <= 2.2f
                when {
                    dLeftEye <= 1f -> {
                        pixels[i] = if (dLeftEye <= 0.65f) eyeDark else hatWhite
                        if (dLeftEye in 0.50f..1.05f) leftEyeSamples.add(i)
                    }
                    dRightEye <= 1f -> {
                        pixels[i] = if (dRightEye <= 0.65f) eyeDark else hatWhite
                        if (dRightEye in 0.50f..1.05f) rightEyeSamples.add(i)
                    }
                    inLeftBrow || inRightBrow -> pixels[i] = eyeDark
                    onSmile -> {
                        pixels[i] = eyeDark
                        smileSamples.add(i)
                    }
                }
            }
        }

        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(pixels, w, w)
        val leftEyePeak = leftEyeSamples.maxOf { lines[it] }
        val rightEyePeak = rightEyeSamples.maxOf { lines[it] }
        val smileAvg = smileSamples.map { lines[it] }.average()
        assertTrue("Left eye must stay clearly outlined (>0.65), was $leftEyePeak", leftEyePeak > 0.65f)
        assertTrue("Right eye must stay clearly outlined (>0.65), was $rightEyePeak", rightEyePeak > 0.65f)
        assertTrue("Central smile curve must stay clearly outlined (>0.65), was $smileAvg", smileAvg > 0.65f)

        val rightCropBorderAvg = (150..215).flatMap { yy -> (236..238).map { xx -> lines[yy * w + xx] } }.average()
        val bottomCropBorderAvg = (145..215).flatMap { xx -> (236..238).map { yy -> lines[yy * w + xx] } }.average()
        assertTrue("Straight right crop border must be suppressed (<0.12), was $rightCropBorderAvg", rightCropBorderAvg < 0.12f)
        assertTrue("Straight bottom crop border must be suppressed (<0.12), was $bottomCropBorderAvg", bottomCropBorderAvg < 0.12f)

        // Check hat top vertical slice (y in 45..75 at x=168): comic outline should produce a single peak, not two separate parallel rings
        var hatPeaks = 0
        var inPeak = false
        for (y in 45..80) {
            val v = lines[y * w + 168]
            if (v > 0.5f && !inPeak) {
                hatPeaks++
                inPeak = true
            } else if (v < 0.25f) {
                inPeak = false
            }
        }
        assertTrue("Hat comic outline should render as a single clean contour (<=1 peak), found $hatPeaks", hatPeaks <= 1)

        val canvasCov = lines.count { it > 0.35f }.toFloat() / lines.size
        assertTrue("Portrait Glyph Line coverage should stay clean (<0.22), was $canvasCov", canvasCov < 0.22f)
    }

    @Test
    fun isFlatSilhouetteDestroyingDetailedForeground_rejectsFeaturelessBlobOverDetailedArtwork() {
        val w = 192
        val count = w * w
        val monoMask = FloatArray(count)
        val multiCompMask = FloatArray(count)
        val detailedFg = IntArray(count)
        val flatFg = IntArray(count)

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val dist = kotlin.math.hypot(x - 96f, y - 96f)
                val band = ((x * 5 + y * 7) % 180)
                val detailedPx = when {
                    y < 76 -> argb(255, (235 - band / 3).coerceIn(0, 255), (225 - band / 2).coerceIn(0, 255), (210 - band).coerceIn(0, 255))
                    x < 96 -> argb(255, (30 + band).coerceIn(0, 255), (145 - band / 2).coerceIn(0, 255), (220 - band / 3).coerceIn(0, 255))
                    else -> argb(255, (20 + band / 5).coerceIn(0, 255), (28 + band / 4).coerceIn(0, 255), (40 + band / 3).coerceIn(0, 255))
                }
                if (dist <= 52f) {
                    monoMask[i] = 1f
                    flatFg[i] = argb(255, 66, 133, 244)
                    detailedFg[i] = detailedPx
                }

                // Multi-component composition (orb + two separate bars/letters = 3 disconnected components, >= 2000 opaque px)
                val inOrb = kotlin.math.hypot(x - 62f, y - 96f) <= 24f
                val inTopPart = kotlin.math.hypot(x - 130f, y - 64f) <= 15f
                val inBotPart = kotlin.math.hypot(x - 130f, y - 128f) <= 15f
                if (inOrb || inTopPart || inBotPart) {
                    multiCompMask[i] = 1f
                    detailedFg[i] = detailedPx
                }
            }
        }

        assertTrue(
            "Solid 1-component blob mono masking a richly detailed multi-tone foreground must be rejected",
            IconStyleRenderer.isFlatSilhouetteDestroyingDetailedForeground(monoMask, detailedFg, w, w),
        )
        assertFalse(
            "Solid blob mono matching a flat single-color foreground must remain accepted",
            IconStyleRenderer.isFlatSilhouetteDestroyingDetailedForeground(monoMask, flatFg, w, w),
        )
        assertFalse(
            "Multi-component mono composition (>= 3 components, e.g. text + orb) must remain accepted",
            IconStyleRenderer.isFlatSilhouetteDestroyingDetailedForeground(multiCompMask, detailedFg, w, w),
        )
    }

    @Test
    fun detectIconComplexity_ignoresTwoColorHighFrequencyPlates() {
        val w = 192
        val pixels = IntArray(w * w)
        val bg = argb(255, 24, 28, 36)
        val fg = argb(255, 245, 246, 250)
        for (y in 0 until w) {
            for (x in 0 until w) {
                // Dense high-frequency stripes in only 2 colors (<= 12 color buckets)
                pixels[y * w + x] = if (((x + y) / 2) % 2 == 0) fg else bg
            }
        }
        assertFalse(
            "Crisp 2-color plate with <=12 color buckets must not be misclassified as a continuous photo scene",
            IconStyleRenderer.detectIconComplexity(pixels, w, w),
        )
    }

    @Test
    fun sampleDotMatrixGrid_preservesDarkCutoutInsideBrightBar() {
        val w = 512
        val mask = FloatArray(w * w)
        val slitCenterX = 256
        for (y in 96..416) {
            for (x in 56..456) {
                val inSlit = abs(x - slitCenterX) <= 1
                mask[y * w + x] = if (inSlit) 0f else 1f
            }
        }

        val gridN = 25
        val targetSpan = 160f
        val outputSize = 200f
        val boundsLeft = 56f
        val boundsTop = 96f
        val boundsRight = 456f
        val boundsBottom = 416f
        val srcW = boundsRight - boundsLeft
        val srcH = boundsBottom - boundsTop
        val scale = targetSpan / max(srcW, srcH)
        val dstLeft = (outputSize - srcW * scale) / 2f
        val dstTop = (outputSize - srcH * scale) / 2f
        val startX = (outputSize - targetSpan) / 2f
        val startY = (outputSize - targetSpan) / 2f
        val cell = targetSpan / gridN

        val grid = IconStyleRenderer.sampleDotMatrixGrid(
            mask = mask,
            maskSize = w,
            gridN = gridN,
            boundsLeft = boundsLeft,
            boundsTop = boundsTop,
            boundsRight = boundsRight,
            boundsBottom = boundsBottom,
            dstLeft = dstLeft,
            dstTop = dstTop,
            scale = scale,
            startX = startX,
            startY = startY,
            cell = cell,
            isContinuousScene = false,
        )
        // Center column (col 12) lies directly over the dark slit; col 8 lies on solid bar
        val slitVal = grid[12][12]
        val barVal = grid[12][8]
        assertTrue("Solid bright bar dot must stay high (>0.85), was $barVal", barVal > 0.85f)
        assertTrue("Dark slit center dot must stay suppressed (<0.42), was $slitVal", slitVal < 0.42f)
    }

    @Test
    fun detectIconComplexity_twoColorHighContrastGraphicPlate_isNotComplex() {
        val w = 192
        val pixels = IntArray(w * w)
        val darkKey = argb(255, 18, 20, 26)
        val lightKey = argb(255, 246, 248, 252)

        for (y in 0 until w) {
            for (x in 0 until w) {
                // High-contrast piano-style alternating key plate using only 2 colors (<= 12 color buckets)
                val keyCol = x / 16
                val isSharpKey = (keyCol % 2 == 1) && y < (w * 2) / 3
                val isDivider = (x % 16 == 0) || y < 8 || y >= w - 8 || x < 8 || x >= w - 8
                pixels[y * w + x] = if (isSharpKey || isDivider) darkKey else lightKey
            }
        }

        assertFalse(
            "Two-color high-contrast piano-style graphic plate must not be classified as complex",
            IconStyleRenderer.detectIconComplexity(pixels, w, w),
        )
    }

    @Test
    fun extractGlyphResultFromPixels_sparseColorfulMonogramOnDarkBackdrop_staysNonContinuous() {
        val w = 192
        val pixels = IntArray(w * w)
        val darkPlate = argb(255, 16, 18, 24)
        val strokeSamples = mutableListOf<Int>()
        val bgSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val d = squircleNorm(x, y, halfSpan = 88f)
                if (d > 1.0f) {
                    pixels[i] = 0x00000000
                    continue
                }
                // Sparse colorful geometric 'N' monogram (~13% of interior) with smooth multi-hue gradient
                val inLeftStem = x in 68..77 && y in 62..130
                val inRightStem = x in 114..123 && y in 62..130
                val diagX = 72f + ((y - 64f) / 64f) * 47f
                val inDiag = y in 64..128 && kotlin.math.abs(x - diagX) <= 4.8f
                if (inLeftStem || inRightStem || inDiag) {
                    val t = ((x - 68f) / 56f).coerceIn(0f, 1f)
                    val r = (245 - t * 185).roundToInt().coerceIn(0, 255)
                    val g = (80 + kotlin.math.sin(t * Math.PI).toFloat() * 140).roundToInt().coerceIn(0, 255)
                    val b = (65 + t * 185).roundToInt().coerceIn(0, 255)
                    pixels[i] = argb(255, r, g, b)
                    strokeSamples.add(i)
                } else {
                    pixels[i] = darkPlate
                    if (abs(x - 96) > 46 && abs(y - 96) > 46 && d < 0.85f) {
                        bgSamples.add(i)
                    }
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(pixels, w, w, 1.25f)
        assertFalse(
            "Sparse colorful monogram on dark backdrop must stay non-continuous",
            res.isContinuousScene,
        )
        val strokeAvg = strokeSamples.map { res.mask[it] }.average()
        val bgMax = bgSamples.maxOf { res.mask[it] }
        assertTrue("Monogram strokes must extract solidly (>0.75), was $strokeAvg", strokeAvg > 0.75)
        assertTrue("Dark backdrop must stay dissolved (<0.08), was $bgMax", bgMax < 0.08f)
    }

    @Test
    fun sampleDotMatrixGrid_preservesDarkCutoutTextInsideBrightBar() {
        val w = 512
        val mask = FloatArray(w * w)
        // Bright horizontal bar spanning x in 56..456, y in 156..356 with dark cutout "H" letter inside
        // For scale=0.4, dstLeft=20, dstTop=60, cell=6.4 (16 src px/cell):
        // col 9 center -> x=208, col 12 center -> x=256, col 15 center -> x=304; row 9 -> y=208, row 12 -> y=256
        for (y in 156..356) {
            for (x in 56..456) {
                val inLeftStem = abs(x - 208) <= 2 && y in 188..324
                val inRightStem = abs(x - 304) <= 2 && y in 188..324
                val inCrossbar = abs(y - 256) <= 2 && x in 208..304
                mask[y * w + x] = if (inLeftStem || inRightStem || inCrossbar) 0f else 1f
            }
        }

        val gridN = 25
        val targetSpan = 160f
        val outputSize = 200f
        val boundsLeft = 56f
        val boundsTop = 156f
        val boundsRight = 456f
        val boundsBottom = 356f
        val srcW = boundsRight - boundsLeft
        val srcH = boundsBottom - boundsTop
        val scale = targetSpan / max(srcW, srcH)
        val dstLeft = (outputSize - srcW * scale) / 2f
        val dstTop = (outputSize - srcH * scale) / 2f
        val startX = (outputSize - targetSpan) / 2f
        val startY = (outputSize - targetSpan) / 2f
        val cell = targetSpan / gridN

        val grid = IconStyleRenderer.sampleDotMatrixGrid(
            mask = mask,
            maskSize = w,
            gridN = gridN,
            boundsLeft = boundsLeft,
            boundsTop = boundsTop,
            boundsRight = boundsRight,
            boundsBottom = boundsBottom,
            dstLeft = dstLeft,
            dstTop = dstTop,
            scale = scale,
            startX = startX,
            startY = startY,
            cell = cell,
            isContinuousScene = false,
        )

        val leftStemDot = grid[12][9]
        val crossbarDot = grid[12][12]
        val rightStemDot = grid[12][15]
        val solidBarDot = grid[9][12]
        assertTrue("Solid bright bar dot above H-cutout must stay high (>0.85), was $solidBarDot", solidBarDot > 0.85f)
        assertTrue("Dark cutout left stem dot must stay suppressed (<0.42), was $leftStemDot", leftStemDot < 0.42f)
        assertTrue("Dark cutout crossbar dot must stay suppressed (<0.42), was $crossbarDot", crossbarDot < 0.42f)
        assertTrue("Dark cutout right stem dot must stay suppressed (<0.42), was $rightStemDot", rightStemDot < 0.42f)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_preservesNearEdgeHorizontalTextWithoutClipping() {
        val w = 256
        val pixels = IntArray(w * w)
        val nearEdgeTextSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val tX = x / (w - 1f)
                val tY = y / (w - 1f)
                // Full-bleed multi-tone scene with a rich central geometric arch + dark bottom band
                val cx = x - 128f
                val cy = y - 104f
                val r = kotlin.math.hypot(cx, cy)
                val inCenterRing = r in 34f..56f
                val inCenterCore = r <= 20f

                // Near-edge horizontal bar/text ("T - T") at y in 216..230 (inside rimTrim=9 & circleClipR=121)
                val inLeftT = (y in 216..219 && x in 90..112) || (y in 216..230 && x in 99..103)
                val inDash = y in 222..225 && x in 120..136
                val inRightT = (y in 216..219 && x in 144..166) || (y in 216..230 && x in 153..157)
                val onNearEdgeText = inLeftT || inDash || inRightT

                when {
                    onNearEdgeText -> {
                        pixels[i] = argb(255, 250, 252, 255)
                        nearEdgeTextSamples.add(i)
                    }
                    y >= 202 -> {
                        pixels[i] = argb(255, 20, 24, 38)
                    }
                    inCenterCore -> {
                        pixels[i] = argb(255, 252, 188, 36)
                    }
                    inCenterRing -> {
                        pixels[i] = argb(255, 224, 64, 72)
                    }
                    else -> {
                        val rBg = (44 + tX * 68).roundToInt().coerceIn(0, 255)
                        val gBg = (96 + tY * 54).roundToInt().coerceIn(0, 255)
                        val bBg = (168 - tX * 40).roundToInt().coerceIn(0, 255)
                        pixels[i] = argb(255, rBg, gBg, bBg)
                    }
                }
            }
        }

        val lines = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(
            pixels = pixels,
            w = w,
            h = w,
            sceneShape = SceneShape.CIRCLE,
        )

        // Check stroke boundary peaks around the near-edge horizontal text (y in 214..232, x in 88..168)
        val textRegionPeak = (214..232).flatMap { yy ->
            (88..168).map { xx -> lines[yy * w + xx] }
        }.maxOrNull() ?: 0f
        val leftTPeak = (214..232).flatMap { yy ->
            (88..114).map { xx -> lines[yy * w + xx] }
        }.maxOrNull() ?: 0f
        val rightTPeak = (214..232).flatMap { yy ->
            (142..168).map { xx -> lines[yy * w + xx] }
        }.maxOrNull() ?: 0f

        assertTrue(
            "Near-edge horizontal text must not be clipped (>0.65), peak was $textRegionPeak",
            textRegionPeak > 0.65f,
        )
        assertTrue("Left near-edge letter must stay outlined (>0.65), peak was $leftTPeak", leftTPeak > 0.65f)
        assertTrue("Right near-edge letter must stay outlined (>0.65), peak was $rightTPeak", rightTPeak > 0.65f)
    }

    @Test
    fun extractGlyphResultFromPixels_dimTonalAlphaSubject_preservesTonalSubjectAndMidtones() {
        val w = 192
        val pixels = IntArray(w * w)
        val dimRingSamples = mutableListOf<Int>()
        val brightCoreSamples = mutableListOf<Int>()
        val outerSamples = mutableListOf<Int>()

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val d = kotlin.math.hypot(x - 96f, y - 96f)
                when {
                    d <= 22f -> {
                        pixels[i] = argb(235, 255, 255, 255)
                        brightCoreSamples.add(i)
                    }
                    d in 26f..46f -> {
                        // Intentional semi-transparent tonal alpha shading (~24%..50% alpha)
                        val t = 1f - ((d - 26f) / 20f)
                        val a255 = (64 + t * 72).roundToInt().coerceIn(0, 255)
                        pixels[i] = argb(a255, 255, 255, 255)
                        if (d in 30f..40f) dimRingSamples.add(i)
                    }
                    d > 60f -> outerSamples.add(i)
                }
            }
        }

        val res = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = w,
            h = w,
            contrast = 1.25f,
            isAdaptiveForeground = true,
        )
        assertFalse("Tonal alpha subject must stay non-continuous", res.isContinuousScene)
        assertTrue("Tonal alpha subject must set isTonalSubject = true", res.isTonalSubject)
        val activeMask = res.activeAreaMask
        assertNotNull("Tonal alpha subject must retain activeAreaMask", activeMask)
        val dimAvg = dimRingSamples.map { res.mask[it] }.average()
        val coreAvg = brightCoreSamples.map { res.mask[it] }.average()
        val outerMax = outerSamples.maxOf { res.mask[it] }
        assertTrue("Tonal midtone ring must stay shaded and visible (>0.25), was $dimAvg", dimAvg > 0.25)
        assertTrue("Bright core must exceed midtone ring ($coreAvg > $dimAvg)", coreAvg > dimAvg)
        assertTrue("Active silhouette must cover dim tonal strokes (>0.80)", dimRingSamples.map { activeMask!![it] }.average() > 0.80)
        assertTrue("Outer transparent region must stay zero (<0.02), was $outerMax", outerMax < 0.02f)
    }

    @Test
    fun sampleDotMatrixGrid_continuousScene_preservesTonalHierarchyWithoutBinaryInflation() {
        val w = 512
        val mask = FloatArray(w * w)
        // Full-bleed continuous tone mask: top bright band (0.94), middle midtone band (0.48), bottom dark band (0.12)
        for (y in 40..472) {
            for (x in 40..472) {
                mask[y * w + x] = when {
                    y < 180 -> 0.94f
                    y < 320 -> 0.48f
                    else -> 0.12f
                }
            }
        }

        val gridN = 25
        val targetSpan = 160f
        val outputSize = 200f
        val boundsLeft = 40f
        val boundsTop = 40f
        val boundsRight = 472f
        val boundsBottom = 472f
        val scale = targetSpan / (boundsRight - boundsLeft)
        val startX = (outputSize - targetSpan) / 2f
        val startY = (outputSize - targetSpan) / 2f
        val cell = targetSpan / gridN

        val grid = IconStyleRenderer.sampleDotMatrixGrid(
            mask = mask,
            maskSize = w,
            gridN = gridN,
            boundsLeft = boundsLeft,
            boundsTop = boundsTop,
            boundsRight = boundsRight,
            boundsBottom = boundsBottom,
            dstLeft = startX,
            dstTop = startY,
            scale = scale,
            startX = startX,
            startY = startY,
            cell = cell,
            isContinuousScene = true,
        )

        val brightDot = grid[4][12]
        val midDot = grid[12][12]
        val darkDot = grid[20][12]
        assertTrue("Continuous-scene bright dot must stay bright (>0.88), was $brightDot", brightDot > 0.88f)
        assertTrue(
            "Continuous-scene midtone dot must preserve proportional tone without binary boost (0.42..0.54), was $midDot",
            midDot in 0.42f..0.54f,
        )
        assertTrue("Continuous-scene dark valley dot must stay low (<0.18), was $darkDot", darkDot < 0.18f)
    }

    @Test
    fun computeGlyphLineMask_taperedBoldLetterHollowsUniformlyWithoutSolidLeg() {
        val w = 512
        val mask = FloatArray(w * w)
        val loopInteriorSamples = mutableListOf<Int>()
        val loopOuterWallSamples = mutableListOf<Int>()
        val legCenterSamples = mutableListOf<Int>()
        val legOuterWallSamples = mutableListOf<Int>()

        val loopCx = 224f
        val loopCy = 186f
        val legAx = 250f
        val legAy = 236f
        val legBx = 336f
        val legBy = 398f
        val legDx = legBx - legAx
        val legDy = legBy - legAy
        val legLenSq = legDx * legDx + legDy * legDy

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val dLoop = kotlin.math.hypot(x - loopCx, y - loopCy)
                val inUpperLoop = dLoop in 40f..76f

                val proj = (((x - legAx) * legDx + (y - legAy) * legDy) / legLenSq).coerceIn(0f, 1f)
                val px = legAx + proj * legDx
                val py = legAy + proj * legDy
                val distToLeg = kotlin.math.hypot(x - px, y - py)
                val inSlantedLeg = distToLeg <= 9.0f

                if (inUpperLoop || inSlantedLeg) {
                    mask[i] = 1f
                    // Upper loop interior (away from the leg junction)
                    if (y < 210 && dLoop in 54f..62f) {
                        loopInteriorSamples.add(i)
                    }
                    // Upper loop outer wall
                    if (y < 210 && dLoop in 73f..75f) {
                        loopOuterWallSamples.add(i)
                    }
                    // Slanted leg centerline (away from endpoints/junction)
                    if (proj in 0.25f..0.85f && distToLeg <= 1.8f) {
                        legCenterSamples.add(i)
                    }
                    // Slanted leg outer walls (~1.5-2.5px inside the 9px half-width edge)
                    if (proj in 0.25f..0.85f && distToLeg in 6.5f..8.0f) {
                        legOuterWallSamples.add(i)
                    }
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 360f,
            isContinuousScene = false,
        )

        val loopInteriorMax = loopInteriorSamples.maxOf { lines[it] }
        val loopWallMin = loopOuterWallSamples.minOf { lines[it] }
        val legCenterMax = legCenterSamples.maxOf { lines[it] }
        val legWallMin = legOuterWallSamples.minOf { lines[it] }

        assertTrue("Upper loop interior must hollow cleanly (<0.15), was $loopInteriorMax", loopInteriorMax < 0.15f)
        assertTrue("Upper loop outer wall must stay crisp (>0.85), was $loopWallMin", loopWallMin > 0.85f)
        assertTrue("Slanted leg centerline must hollow cleanly (<0.15), was $legCenterMax", legCenterMax < 0.15f)
        assertTrue("Slanted leg outer walls must stay crisp (>0.85), was $legWallMin", legWallMin > 0.85f)
    }

    @Test
    fun computeGlyphLineMask_straightBarWithInnerCutoutsHasStraightUniformTopAndBottomWalls() {
        val w = 512
        val mask = FloatArray(w * w)
        val cutoutRanges = listOf(116..146, 190..220, 264..294, 338..368)
        val cutoutCenters = listOf(131, 205, 279, 353)
        val ribCenters = listOf(168, 242, 316)

        val barLeft = 76
        val barRight = 436
        val barTop = 180
        val barBottom = 332
        val cornerR = 16f

        for (y in barTop..barBottom) {
            for (x in barLeft..barRight) {
                val dx = when {
                    x < barLeft + cornerR -> (barLeft + cornerR) - x
                    x > barRight - cornerR -> x - (barRight - cornerR)
                    else -> 0f
                }
                val dy = when {
                    y < barTop + cornerR -> (barTop + cornerR) - y
                    y > barBottom - cornerR -> y - (barBottom - cornerR)
                    else -> 0f
                }
                if (dx > 0f && dy > 0f && kotlin.math.hypot(dx, dy) > cornerR) continue

                val inCutout = y in 210..302 && cutoutRanges.any { x in it }
                if (!inCutout) {
                    mask[y * w + x] = 1f
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 360f,
            isContinuousScene = false,
        )

        // Top and bottom outer walls across the flat horizontal span (away from rounded corners)
        val topWallBand = (180..183).flatMap { y -> (110..400).map { x -> lines[y * w + x] } }
        val bottomWallBand = (329..332).flatMap { y -> (110..400).map { x -> lines[y * w + x] } }
        val topWallMin = topWallBand.minOf { it }
        val bottomWallMin = bottomWallBand.minOf { it }
        val topWallPeakMin = (110..400).minOf { x -> (180..185).maxOf { y -> lines[y * w + x] } }
        val bottomWallPeakMin = (110..400).minOf { x -> (327..332).maxOf { y -> lines[y * w + x] } }

        assertTrue("Top outer wall core (y in 180..183) must stay >0.85, min was $topWallMin", topWallMin > 0.85f)
        assertTrue("Bottom outer wall core (y in 329..332) must stay >0.85, min was $bottomWallMin", bottomWallMin > 0.85f)
        assertTrue("Top outer wall peak (y in 180..185) must stay >0.85 across whole bar, min was $topWallPeakMin", topWallPeakMin > 0.85f)
        assertTrue("Bottom outer wall peak (y in 327..332) must stay >0.85 across whole bar, min was $bottomWallPeakMin", bottomWallPeakMin > 0.85f)

        // Sub-pixel inner edge y-coordinate of the top wall (where line value crosses below 0.5f)
        fun findTopWallInnerEdgeY(x: Int): Float {
            for (y in 183..205) {
                val cur = lines[y * w + x]
                val next = lines[(y + 1) * w + x]
                if (cur >= 0.5f && next < 0.5f) {
                    val frac = (cur - 0.5f) / max(1e-4f, cur - next)
                    return y + frac
                }
            }
            return -1f
        }

        val cutoutEdgeYs = cutoutCenters.map { findTopWallInnerEdgeY(it) }
        val ribEdgeYs = ribCenters.map { findTopWallInnerEdgeY(it) }
        assertTrue("All cutout x-positions must have clean inner edge, found $cutoutEdgeYs", cutoutEdgeYs.all { it > 0f })
        assertTrue("All rib x-positions must have clean inner edge, found $ribEdgeYs", ribEdgeYs.all { it > 0f })

        val maxCutoutVsRibDiff = cutoutEdgeYs.flatMap { cy ->
            ribEdgeYs.map { ry -> abs(cy - ry) }
        }.maxOf { it }
        assertTrue(
            "Top inner wall edge above cutouts vs ribs must stay straight (diff <= 1.5px), diff was $maxCutoutVsRibDiff (cutouts=$cutoutEdgeYs, ribs=$ribEdgeYs)",
            maxCutoutVsRibDiff <= 1.5f,
        )
    }

    @Test
    fun computeGlyphLineMask_mixedSiblingBarsAndBoldNumeralsHollowConsistently() {
        val w = 512
        val mask = FloatArray(w * w)
        val pillCenterSamples = mutableListOf<Int>()
        val pillEdgeSamples = mutableListOf<Int>()
        val leftBarCenterSamples = mutableListOf<Int>()
        val leftBarEdgeSamples = mutableListOf<Int>()
        val rightBarCenterSamples = mutableListOf<Int>()
        val rightBarEdgeSamples = mutableListOf<Int>()
        val thinUnderlineSamples = mutableListOf<Int>()

        // Large central pill: 120x180 (x in 196..315, y in 146..325), corner radius 24
        val pillLeft = 196
        val pillRight = 315
        val pillTop = 146
        val pillBottom = 325
        val pillR = 24f

        for (y in 0 until w) {
            for (x in 0 until w) {
                val i = y * w + x
                val dx = when {
                    x < pillLeft + pillR -> (pillLeft + pillR) - x
                    x > pillRight - pillR -> x - (pillRight - pillR)
                    else -> 0f
                }
                val dy = when {
                    y < pillTop + pillR -> (pillTop + pillR) - y
                    y > pillBottom - pillR -> y - (pillBottom - pillR)
                    else -> 0f
                }
                val inCenterPill = x in pillLeft..pillRight && y in pillTop..pillBottom &&
                    (dx <= 0f || dy <= 0f || kotlin.math.hypot(dx, dy) <= pillR)

                // Left & right medium-bold sibling bars (20px wide each)
                val inLeftBar = x in 136..155 && y in 166..305
                val inRightBar = x in 356..375 && y in 166..305

                // Small thin 10px accent underline (10px tall)
                val inThinUnderline = x in 156..355 && y in 356..365

                if (inCenterPill || inLeftBar || inRightBar || inThinUnderline) {
                    mask[i] = 1f
                    if (inCenterPill) {
                        if (x in 226..285 && y in 186..285) pillCenterSamples.add(i)
                        if ((x in 198..199 || x in 312..313) && y in 186..285) pillEdgeSamples.add(i)
                    }
                    if (inLeftBar) {
                        if (x in 145..146 && y in 186..285) leftBarCenterSamples.add(i)
                        if ((x == 137 || x == 154) && y in 186..285) leftBarEdgeSamples.add(i)
                    }
                    if (inRightBar) {
                        if (x in 365..366 && y in 186..285) rightBarCenterSamples.add(i)
                        if ((x == 357 || x == 374) && y in 186..285) rightBarEdgeSamples.add(i)
                    }
                    if (inThinUnderline && x in 176..335 && y in 358..363) {
                        thinUnderlineSamples.add(i)
                    }
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 360f,
            isContinuousScene = false,
        )

        val pillCenterMax = pillCenterSamples.maxOf { lines[it] }
        val pillEdgeMin = pillEdgeSamples.minOf { lines[it] }
        val leftCenterMax = leftBarCenterSamples.maxOf { lines[it] }
        val leftEdgeMin = leftBarEdgeSamples.minOf { lines[it] }
        val rightCenterMax = rightBarCenterSamples.maxOf { lines[it] }
        val rightEdgeMin = rightBarEdgeSamples.minOf { lines[it] }
        val underlineMin = thinUnderlineSamples.minOf { lines[it] }

        assertTrue("Large central pill must hollow cleanly (<0.15), was $pillCenterMax", pillCenterMax < 0.15f)
        assertTrue("Large central pill outer edge must stay >0.85, was $pillEdgeMin", pillEdgeMin > 0.85f)
        assertTrue("Left medium-bold sibling bar center must hollow cleanly (<0.15), was $leftCenterMax", leftCenterMax < 0.15f)
        assertTrue("Left medium-bold sibling bar outer edge must stay >0.85, was $leftEdgeMin", leftEdgeMin > 0.85f)
        assertTrue("Right medium-bold sibling bar center must hollow cleanly (<0.15), was $rightCenterMax", rightCenterMax < 0.15f)
        assertTrue("Right medium-bold sibling bar outer edge must stay >0.85, was $rightEdgeMin", rightEdgeMin > 0.85f)
        assertTrue("Thin 10px underline must stay solid without double-splitting (>0.85), was $underlineMin", underlineMin > 0.85f)
    }

    @Test
    fun computeGlyphLineMask_aliasedUpscaledDiagonalProducesSmoothStraightWalls() {
        val w = 512
        val mask = FloatArray(w * w)
        val cx = 256
        val cy = 256

        // Hard binary (0f or 1f) 42px-wide diagonal stripe (|dx - dy| <= 21)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                if (abs(dx - dy) <= 21 && abs(dx + dy) <= 260) {
                    mask[y * w + x] = 1f
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 360f,
            isContinuousScene = false,
        )

        val centerValues = mutableListOf<Float>()
        val upperWallPeaks = mutableListOf<Float>()
        val lowerWallPeaks = mutableListOf<Float>()
        val upperWallEdgeOffsets = mutableListOf<Float>()
        val lowerWallEdgeOffsets = mutableListOf<Float>()

        for (t in -90..90) {
            val bx = cx + t
            val by = cy + t
            centerValues.add(lines[by * w + bx])

            // Sample perpendicular-ish horizontal cross section across upper/right and lower/left walls
            var upperPeak = 0f
            var lowerPeak = 0f
            for (k in 10..24) {
                upperPeak = max(upperPeak, lines[by * w + (bx + k)])
                lowerPeak = max(lowerPeak, lines[by * w + (bx - k)])
            }
            upperWallPeaks.add(upperPeak)
            lowerWallPeaks.add(lowerPeak)

            // Locate sub-pixel outer edge (crossing 0.5f) on both sides to verify straightness/smoothness
            var upperEdge = -1f
            for (k in 24 downTo 14) {
                val cur = lines[by * w + (bx + k)]
                val inward = lines[by * w + (bx + k - 1)]
                if (cur < 0.5f && inward >= 0.5f) {
                    val frac = (0.5f - cur) / max(1e-4f, inward - cur)
                    upperEdge = k - frac
                    break
                }
            }
            var lowerEdge = -1f
            for (k in 24 downTo 14) {
                val cur = lines[by * w + (bx - k)]
                val inward = lines[by * w + (bx - k + 1)]
                if (cur < 0.5f && inward >= 0.5f) {
                    val frac = (0.5f - cur) / max(1e-4f, inward - cur)
                    lowerEdge = k - frac
                    break
                }
            }
            if (upperEdge > 0f) upperWallEdgeOffsets.add(upperEdge)
            if (lowerEdge > 0f) lowerWallEdgeOffsets.add(lowerEdge)
        }

        val centerMax = centerValues.maxOf { it }
        val upperMin = upperWallPeaks.minOf { it }
        val lowerMin = lowerWallPeaks.minOf { it }
        val upperSpread = (upperWallEdgeOffsets.maxOf { it }) - (upperWallEdgeOffsets.minOf { it })
        val lowerSpread = (lowerWallEdgeOffsets.maxOf { it }) - (lowerWallEdgeOffsets.minOf { it })

        assertTrue("Diagonal stripe center must hollow cleanly (<0.15), was $centerMax", centerMax < 0.15f)
        assertTrue("Diagonal upper wall must stay continuous and bright (>0.80), min was $upperMin", upperMin > 0.80f)
        assertTrue("Diagonal lower wall must stay continuous and bright (>0.80), min was $lowerMin", lowerMin > 0.80f)
        assertEquals("Every sample along diagonal must detect upper outer wall", 181, upperWallEdgeOffsets.size)
        assertEquals("Every sample along diagonal must detect lower outer wall", 181, lowerWallEdgeOffsets.size)
        assertTrue("Diagonal upper wall must stay straight without stair-step notches (spread < 0.6px), was $upperSpread", upperSpread < 0.6f)
        assertTrue("Diagonal lower wall must stay straight without stair-step notches (spread < 0.6px), was $lowerSpread", lowerSpread < 0.6f)
    }

    @Test
    fun computeGlyphLineMask_slantedAntiAliasedBarHasLaserStraightOuterAndInnerWalls() {
        val w = 512
        val mask = FloatArray(w * w)
        val slope = 0.23f
        val halfWidth = 18f
        val halfLength = 192f
        val invNorm = 1f / kotlin.math.sqrt(1f + slope * slope)
        val tx = slope * invNorm
        val ty = invNorm
        val nx = invNorm
        val ny = -slope * invNorm

        for (y in 0 until w) {
            val dy = y - 256f
            for (x in 0 until w) {
                val dx = x - 256f
                val along = abs(dx * tx + dy * ty)
                val across = abs(dx * nx + dy * ny)
                val sd = if (across <= halfWidth || along <= halfLength) {
                    kotlin.math.min(halfWidth - across, halfLength - along)
                } else {
                    -kotlin.math.hypot(across - halfWidth, along - halfLength)
                }
                mask[y * w + x] = (sd + 0.5f).coerceIn(0f, 1f)
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = w,
            glyphSpan = 360f,
            isContinuousScene = false,
        )

        val rows = (120..380).toList()
        val leftCentroids = FloatArray(rows.size)
        val rightCentroids = FloatArray(rows.size)
        var minLeftPeak = Float.MAX_VALUE
        var minRightPeak = Float.MAX_VALUE
        var maxCenter = 0f

        for ((idx, y) in rows.withIndex()) {
            val barCx = 256f + slope * (y - 256f)
            val centerX = barCx.roundToInt()
            maxCenter = max(maxCenter, lines[y * w + centerX])

            var leftSum = 0f
            var leftWeighted = 0f
            var leftPeak = 0f
            var rightSum = 0f
            var rightWeighted = 0f
            var rightPeak = 0f

            val xStart = max(0, (barCx - 30f).toInt())
            val xEnd = kotlin.math.min(w - 1, (barCx + 30f).toInt())
            for (x in xStart..xEnd) {
                val v = lines[y * w + x]
                if (x < barCx) {
                    leftSum += v
                    leftWeighted += x * v
                    if (v > leftPeak) leftPeak = v
                } else if (x > barCx) {
                    rightSum += v
                    rightWeighted += x * v
                    if (v > rightPeak) rightPeak = v
                }
            }

            if (leftPeak < minLeftPeak) minLeftPeak = leftPeak
            if (rightPeak < minRightPeak) minRightPeak = rightPeak
            assertTrue("Left wall row $y must have positive mass", leftSum > 0f)
            assertTrue("Right wall row $y must have positive mass", rightSum > 0f)
            leftCentroids[idx] = leftWeighted / leftSum
            rightCentroids[idx] = rightWeighted / rightSum
        }

        assertTrue("Left slanted wall must stay bright (>0.85), min was $minLeftPeak", minLeftPeak > 0.85f)
        assertTrue("Right slanted wall must stay bright (>0.85), min was $minRightPeak", minRightPeak > 0.85f)
        assertTrue("Slanted bar interior must hollow cleanly (<0.05), max was $maxCenter", maxCenter < 0.05f)

        fun fitMaxResidual(xs: FloatArray): Float {
            var sumY = 0.0
            var sumX = 0.0
            for (i in rows.indices) {
                sumY += rows[i].toDouble()
                sumX += xs[i].toDouble()
            }
            val meanY = sumY / rows.size
            val meanX = sumX / rows.size
            var num = 0.0
            var den = 0.0
            for (i in rows.indices) {
                val dy = rows[i] - meanY
                val dx = xs[i] - meanX
                num += dy * dx
                den += dy * dy
            }
            val m = num / den
            val b = meanX - m * meanY
            var maxErr = 0.0
            for (i in rows.indices) {
                val err = kotlin.math.abs(xs[i] - (m * rows[i] + b))
                if (err > maxErr) maxErr = err
            }
            return maxErr.toFloat()
        }

        val leftMaxResidual = fitMaxResidual(leftCentroids)
        val rightMaxResidual = fitMaxResidual(rightCentroids)
        println(
            "SLANTED_BAR_METRICS leftMaxResidual=$leftMaxResidual " +
                "rightMaxResidual=$rightMaxResidual minLeftPeak=$minLeftPeak " +
                "minRightPeak=$minRightPeak maxCenter=$maxCenter",
        )
        assertTrue(
            "Left slanted wall centroid max linear residual must be < 0.18px, was $leftMaxResidual",
            leftMaxResidual < 0.18f,
        )
        assertTrue(
            "Right slanted wall centroid max linear residual must be < 0.18px, was $rightMaxResidual",
            rightMaxResidual < 0.18f,
        )
    }

    @Test
    fun flatten3dTo2d_collapses3dShadedSphereAndGradientSkyIntoFlatRegionsAndSuppressesBackground() {
        val w = 192
        val h = 192
        val pixels = IntArray(w * h)
        val cx = w / 2f
        val cy = h / 2f
        val radius = 48f

        for (y in 0 until h) {
            val ty = y / (h - 1f)
            val skyR = (50 + ty * 115).toInt().coerceIn(0, 255)
            val skyG = (135 + ty * 95).toInt().coerceIn(0, 255)
            val skyB = (230 + ty * 20).toInt().coerceIn(0, 255)
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val d = kotlin.math.hypot(dx, dy)
                if (d <= radius) {
                    val nx = dx / radius
                    val ny = dy / radius
                    val nz = kotlin.math.sqrt((1f - nx * nx - ny * ny).coerceAtLeast(0f))
                    val diff = (nx * -0.45f + ny * -0.55f + nz * 0.70f).coerceIn(0f, 1f)
                    val spec = kotlin.math.max(0f, diff - 0.80f) / 0.20f
                    val r = (120 + diff * 120 + spec * 135).toInt().coerceIn(0, 255)
                    val g = (30 + diff * 65 + spec * 190).toInt().coerceIn(0, 255)
                    val b = (25 + diff * 45 + spec * 200).toInt().coerceIn(0, 255)
                    pixels[y * w + x] = argb(255, r, g, b)
                } else {
                    // Subtle soft drop shadow beneath the 3D sphere
                    val shadowD = kotlin.math.hypot(dx - 8f, dy - 10f)
                    val shadowMul = if (shadowD < radius * 1.15f) 0.75f else 1f
                    pixels[y * w + x] = argb(
                        255,
                        (skyR * shadowMul).toInt(),
                        (skyG * shadowMul).toInt(),
                        (skyB * shadowMul).toInt(),
                    )
                }
            }
        }

        assertTrue(Icon2dFlattener.isSmoothlyShaded3dScene(pixels, w, h))
        val flat = Icon2dFlattener.flatten3dTo2d(pixels, w, h, maxClusters = 6)
        assertTrue("Expected <= 6 quantized colors, got ${flat.paletteRgb.size}", flat.paletteRgb.size <= 6)

        var skySum = 0f
        var skyCnt = 0
        var centerSum = 0f
        var centerCnt = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val d = kotlin.math.hypot(x - cx, y - cy)
                val v = flat.flatToneMask[y * w + x]
                if (d > 78f) {
                    skySum += v
                    skyCnt++
                } else if (d < 30f) {
                    centerSum += v
                    centerCnt++
                }
            }
        }
        val skyMean = skySum / skyCnt
        val centerMean = centerSum / centerCnt
        val cornerLabel = flat.labels[10 * w + 10]
        assertTrue("Corner sky cluster must be marked background", cornerLabel >= 0 && flat.isBackgroundCluster[cornerLabel])
        assertTrue("Sky background tone must be suppressed (<0.12), was $skyMean", skyMean < 0.12f)
        assertTrue("Foreground sphere tone must remain bright (>0.55), was $centerMean", centerMean > 0.55f)
    }

    @Test
    fun computeColorSceneGlyphLinesFromPixels_3dShadedObjectEliminatesInteriorShadingNoiseWhileKeepingOuterContour() {
        val w = 256
        val h = 256
        val pixels = IntArray(w * h)
        val cx = w / 2f
        val cy = h / 2f
        val radius = 68f

        for (y in 0 until h) {
            val ty = y / (h - 1f)
            val bgR = (35 + ty * 60).toInt()
            val bgG = (55 + ty * 75).toInt()
            val bgB = (95 + ty * 85).toInt()
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val d = kotlin.math.hypot(dx, dy)
                if (d <= radius) {
                    val nx = dx / radius
                    val ny = dy / radius
                    val nz = kotlin.math.sqrt((1f - nx * nx - ny * ny).coerceAtLeast(0f))
                    val diff = (nx * -0.4f + ny * -0.5f + nz * 0.76f).coerceIn(0f, 1f)
                    val spec = kotlin.math.max(0f, diff - 0.85f) / 0.15f
                    val r = (140 + diff * 95 + spec * 90).toInt().coerceIn(0, 255)
                    val g = (85 + diff * 95 + spec * 120).toInt().coerceIn(0, 255)
                    val b = (20 + diff * 60 + spec * 160).toInt().coerceIn(0, 255)
                    pixels[y * w + x] = argb(255, r, g, b)
                } else {
                    pixels[y * w + x] = argb(255, bgR, bgG, bgB)
                }
            }
        }

        val out = IconStyleRenderer.computeColorSceneGlyphLinesFromPixels(pixels, w, h)
        var maxBoundary = 0f
        var interiorSum = 0f
        var interiorCnt = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val d = kotlin.math.hypot(x - cx, y - cy)
                val v = out[y * w + x]
                if (d in 64f..72f && v > maxBoundary) {
                    maxBoundary = v
                }
                if (d < 46f) {
                    interiorSum += v
                    interiorCnt++
                }
            }
        }
        val interiorMean = interiorSum / interiorCnt
        assertTrue("Outer 3D object contour must be crisp (>0.70), was $maxBoundary", maxBoundary > 0.70f)
        assertTrue("Interior 3D shading must flatten cleanly without noise (<0.12), was $interiorMean", interiorMean < 0.12f)
    }

    @Test
    fun flatten3dTo2d_preservesSimpleFlatIconWithoutDetecting3dShading() {
        val w = 128
        val h = 128
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val inCross = (kotlin.math.abs(x - 64) <= 10 && y in 28..100) ||
                    (kotlin.math.abs(y - 64) <= 10 && x in 28..100)
                pixels[y * w + x] = if (inCross) argb(255, 250, 250, 250) else argb(255, 20, 45, 110)
            }
        }
        assertFalse(Icon2dFlattener.isSmoothlyShaded3dScene(pixels, w, h))
    }

    @Test
    fun computeGlyphLineMask_wordWithSlightlySlimmerSiblingLetterHollowsAllLettersConsistently() {
        val w = 256
        val h = 256
        val mask = FloatArray(w * h)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val inFirst = x in 28..65 && y in 84..172
                val inSecond = x in 90..127 && y in 84..172
                val inSlimSibling = x in 158..173 && y in 88..170
                if (inFirst || inSecond || inSlimSibling) {
                    mask[rowOff + x] = 1f
                }
            }
        }

        val lines = IconStyleRenderer.computeGlyphLineMask(
            mask = mask,
            w = w,
            h = h,
            glyphSpan = 314f,
            isContinuousScene = false,
        )

        val boldCenter = lines[128 * w + 46]
        val slimCenter = lines[129 * w + 165]
        var slimLeftWallPeak = 0f
        var slimRightWallPeak = 0f
        for (x in 155..162) slimLeftWallPeak = max(slimLeftWallPeak, lines[129 * w + x])
        for (x in 169..176) slimRightWallPeak = max(slimRightWallPeak, lines[129 * w + x])

        assertTrue("Bold primary glyph interior must hollow (<0.08), was $boldCenter", boldCenter < 0.08f)
        assertTrue("Slightly slimmer sibling interior must also hollow (<0.08), was $slimCenter", slimCenter < 0.08f)
        assertTrue("Slim sibling left wall must stay bright (>0.75), was $slimLeftWallPeak", slimLeftWallPeak > 0.75f)
        assertTrue("Slim sibling right wall must stay bright (>0.75), was $slimRightWallPeak", slimRightWallPeak > 0.75f)
    }

    @Test
    fun extractGlyphResultFromPixels_glossyRedButtonWithWhiteLogoExtractsLogoOnly() {
        val w = 256
        val h = 256
        val pixels = IntArray(w * h)
        val half = 80f
        val radius = 26f
        val innerHalf = half - radius

        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = kotlin.math.abs(x - 128f) - innerHalf
                val dy = kotlin.math.abs(y - 128f) - innerHalf
                val qx = max(dx, 0f)
                val qy = max(dy, 0f)
                val distRounded = kotlin.math.hypot(qx, qy) + kotlin.math.min(max(dx, dy), 0f) - radius
                if (distRounded <= 0f) {
                    val inLeftBar = x in 96..110 && y in 92..164
                    val inRightBar = x in 146..160 && y in 92..164
                    val inCrossBar = x in 108..148 && y in 121..135
                    if (inLeftBar || inRightBar || inCrossBar) {
                        pixels[y * w + x] = argb(255, 250, 250, 250)
                    } else {
                        val glossT = ((1f - (y - 48f) / 160f).coerceIn(0f, 1f))
                        val r = (108 + glossT * 140).toInt().coerceIn(0, 255)
                        val g = (8 + glossT * glossT * 124).toInt().coerceIn(0, 255)
                        val b = (10 + glossT * glossT * 126).toInt().coerceIn(0, 255)
                        pixels[y * w + x] = argb(255, r, g, b)
                    }
                } else {
                    pixels[y * w + x] = argb(255, 245, 245, 245)
                }
            }
        }

        val result = IconStyleRenderer.extractGlyphResultFromPixels(
            pixels = pixels,
            w = w,
            h = h,
            contrast = 1.15f,
            invertGlyph = false,
            isAdaptiveForeground = false,
        )

        assertFalse("Glossy container with white logo must not fall back to continuous scene", result.isContinuousScene)
        assertFalse("Glossy red container must be stripped instead of marked as tonal box", result.isTonalSubject)
        val containerBodyVal = result.mask[128 * w + 64]
        val containerTopVal = result.mask[64 * w + 128]
        val logoStrokeLeft = result.mask[128 * w + 103]
        val logoStrokeCross = result.mask[128 * w + 128]
        assertTrue("Red glossy button body must be suppressed (<0.08), was $containerBodyVal", containerBodyVal < 0.08f)
        assertTrue("Red glossy button top sheen must be suppressed (<0.08), was $containerTopVal", containerTopVal < 0.08f)
        assertTrue("White emblem left stroke must be crisp (>0.85), was $logoStrokeLeft", logoStrokeLeft > 0.85f)
        assertTrue("White emblem crossbar must be crisp (>0.85), was $logoStrokeCross", logoStrokeCross > 0.85f)
    }
}
