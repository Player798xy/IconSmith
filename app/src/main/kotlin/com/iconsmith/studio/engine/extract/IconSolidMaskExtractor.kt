package com.iconsmith.studio.engine.extract

import android.graphics.Bitmap
import com.iconsmith.studio.engine.IconStyleRenderer
import com.iconsmith.studio.engine.filters.IconMaskMath
import com.iconsmith.studio.engine.styles.GlyphLineStyleRenderer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal object IconSolidMaskExtractor {
    internal fun computeSolidGraphicMask(
        mask: FloatArray,
        activeAreaMask: FloatArray?,
        w: Int,
        h: Int,
        isContinuousScene: Boolean,
        contrast: Float = 1.25f,
    ): FloatArray {
        val count = w * h
        if (w <= 2 || h <= 2 || mask.size < count) return FloatArray(mask.size)

        if (!isContinuousScene) {
            var activeCount = 0
            var midCount = 0
            var hiCount = 0
            var midSum = 0f
            for (i in 0 until count) {
                val v = mask[i]
                if (v > 0.08f) {
                    activeCount++
                    if (v in 0.45f..0.78f) {
                        midCount++
                        midSum += v
                    } else if (v >= 0.86f) {
                        hiCount++
                    }
                }
            }
            val maybeContainer = activeCount >= 64 &&
                midCount > activeCount * 0.24f &&
                hiCount >= 32 &&
                hiCount > activeCount * 0.020f &&
                hiCount < activeCount * 0.30f

            val hasEnclosedBrightEmblem = if (maybeContainer) {
                val midMean = midSum / midCount
                var tightMidCount = 0
                for (i in 0 until count) {
                    val v = mask[i]
                    if (v in 0.45f..0.78f && abs(v - midMean) <= 0.065f) {
                        tightMidCount++
                    }
                }
                val tightMidRatio = tightMidCount.toFloat() / midCount
                if (tightMidRatio > 0.72f) {
                    // Flood from outer clear space across narrow AA margins (<= aaBridgePx) into >=0.80
                    // regions; genuinely container-moated inner emblems stay unreachable.
                    val aaBridgePx = max(4, (min(w, h) * 0.018f).roundToInt())
                    val clearDist = IntArray(count) { Int.MAX_VALUE }
                    val clearQ = IntArray(count)
                    var cHead = 0
                    var cTail = 0
                    val outerHiReachable = BooleanArray(count)
                    val q = IntArray(count)
                    var headPtr = 0
                    var tailPtr = 0
                    for (i in 0 until count) {
                        if (mask[i] <= 0.18f) {
                            clearDist[i] = 0
                            clearQ[cTail++] = i
                            outerHiReachable[i] = true
                        }
                    }
                    while (cHead < cTail) {
                        val cur = clearQ[cHead++]
                        val nextD = clearDist[cur] + 1
                        if (nextD > aaBridgePx) continue
                        val cx = cur % w
                        val cy = cur / w
                        fun stepClear(nb: Int) {
                            val mv = mask[nb]
                            if (mv >= 0.80f) {
                                if (!outerHiReachable[nb]) {
                                    outerHiReachable[nb] = true
                                    q[tailPtr++] = nb
                                }
                            } else if (nextD < clearDist[nb]) {
                                clearDist[nb] = nextD
                                clearQ[cTail++] = nb
                            }
                        }
                        if (cx > 0) stepClear(cur - 1)
                        if (cx + 1 < w) stepClear(cur + 1)
                        if (cy > 0) stepClear(cur - w)
                        if (cy + 1 < h) stepClear(cur + w)
                    }
                    while (headPtr < tailPtr) {
                        val cur = q[headPtr++]
                        val cx = cur % w
                        val cy = cur / w
                        if (cx > 0 && !outerHiReachable[cur - 1] && (mask[cur - 1] <= 0.18f || mask[cur - 1] >= 0.80f)) {
                            outerHiReachable[cur - 1] = true; q[tailPtr++] = cur - 1
                        }
                        if (cx + 1 < w && !outerHiReachable[cur + 1] && (mask[cur + 1] <= 0.18f || mask[cur + 1] >= 0.80f)) {
                            outerHiReachable[cur + 1] = true; q[tailPtr++] = cur + 1
                        }
                        if (cy > 0 && !outerHiReachable[cur - w] && (mask[cur - w] <= 0.18f || mask[cur - w] >= 0.80f)) {
                            outerHiReachable[cur - w] = true; q[tailPtr++] = cur - w
                        }
                        if (cy + 1 < h && !outerHiReachable[cur + w] && (mask[cur + w] <= 0.18f || mask[cur + w] >= 0.80f)) {
                            outerHiReachable[cur + w] = true; q[tailPtr++] = cur + w
                        }
                    }
                    var enclosedHiCount = 0
                    for (i in 0 until count) {
                        if (mask[i] >= 0.86f && !outerHiReachable[i]) enclosedHiCount++
                    }
                    enclosedHiCount >= 32 && enclosedHiCount > hiCount * 0.28f
                } else {
                    false
                }
            } else {
                false
            }

            val baseThreshold = if (hasEnclosedBrightEmblem) {
                0.81f
            } else {
                (0.45f - (contrast - 1.25f) * 0.14f).coerceIn(0.28f, 0.70f)
            }
            val aaHalf = 0.055f
            val out = FloatArray(count) { i ->
                val v = mask[i]
                when {
                    v <= baseThreshold - aaHalf -> 0f
                    v >= baseThreshold + aaHalf -> 1f
                    else -> {
                        val u = ((v - (baseThreshold - aaHalf)) / (2f * aaHalf)).coerceIn(0f, 1f)
                        u * u * (3f - 2f * u)
                    }
                }
            }
            IconStyleRenderer.pruneTinyIsolatedSpecks(out, w, h)
            return if (min(w, h) >= 128) smoothSolidMaskContoursViaSdf(out, w, h) else out
        }

        return computeContinuousSceneSolidMask(
            mask = mask,
            activeAreaMask = activeAreaMask,
            w = w,
            h = h,
            contrast = contrast,
        )
    }

    /**
     * Smooths jagged raster staircases along solid graphic silhouettes using a tent-smoothed
     * signed distance field while preserving ultra-thin 1px hairlines and sharp interior details.
     */
    internal fun smoothSolidMaskContoursViaSdf(mask: FloatArray, w: Int, h: Int): FloatArray {
        val count = w * h
        val fg = BooleanArray(count) { i -> mask[i] >= 0.5f }
        if (!fg.any { it }) return mask
        val nonFg = BooleanArray(count) { i -> !fg[i] }
        val dIn = IconMaskMath.exactEuclideanDistanceTransform(seeds = nonFg, w = w, h = h)
        val dOut = IconMaskMath.exactEuclideanDistanceTransform(seeds = fg, w = w, h = h)

        var sdf = FloatArray(count) { i ->
            val rawSdf = if (fg[i]) dIn[i] - 0.5f else -(dOut[i] - 0.5f)
            if (dIn[i] <= 1.5f || dOut[i] <= 1.5f) {
                rawSdf + (mask[i] - 0.5f) * 0.55f
            } else {
                rawSdf
            }
        }
        val passes = if (min(w, h) >= 384) 2 else 1
        repeat(passes) {
            sdf = IconMaskMath.smoothTent3x3(sdf, w, h)
        }
        val aa = if (min(w, h) >= 384) {
            (min(w, h) / 512f * 0.95f).coerceIn(0.65f, 1.05f)
        } else {
            0.65f
        }

        return FloatArray(count) { i ->
            when {
                dIn[i] > 3.5f -> 1f
                dOut[i] > 3.5f -> 0f
                else -> {
                    val reconstructed = IconMaskMath.smoothstep(-aa, aa, sdf[i])
                    if (fg[i] && dIn[i] <= 1.1f) {
                        val x = i % w
                        val y = i / w
                        var maxNbrIn = dIn[i]
                        for (dy in -1..1) {
                            val ny = (y + dy).coerceIn(0, h - 1) * w
                            for (dx in -1..1) {
                                val nx = (x + dx).coerceIn(0, w - 1)
                                if (dIn[ny + nx] > maxNbrIn) maxNbrIn = dIn[ny + nx]
                            }
                        }
                        if (maxNbrIn <= 1.1f) max(reconstructed, mask[i]) else reconstructed
                    } else {
                        reconstructed
                    }
                }
            }
        }
    }

    internal fun computeContinuousSceneSolidMask(
        mask: FloatArray,
        activeAreaMask: FloatArray?,
        w: Int,
        h: Int,
        contrast: Float,
    ): FloatArray {
        val count = w * h
        val active = activeAreaMask ?: FloatArray(count) { i -> if (mask[i] > 0.02f) 1f else 0f }

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        var totalActive = 0
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (active[rowOff + x] > 0.45f) {
                    totalActive++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (totalActive < 16 || maxX < minX || maxY < minY) return FloatArray(count)

        val padX = max(8f, (maxX - minX + 1) * 0.10f)
        val padY = max(8f, (maxY - minY + 1) * 0.10f)
        val perimLumHist = IntArray(256)
        var perimCount = 0
        for (y in minY..maxY) {
            val rowOff = y * w
            for (x in minX..maxX) {
                val i = rowOff + x
                if (active[i] <= 0.45f) continue
                val onPerim = x < minX + padX || x > maxX - padX ||
                    y < minY + padY || y > maxY - padY
                if (onPerim) {
                    perimLumHist[(mask[i] * 255f).roundToInt().coerceIn(0, 255)]++
                    perimCount++
                }
            }
        }

        if (perimCount >= 16) {
            val perimP15 = IconMaskMath.percentileUnitFromHist256(perimLumHist, perimCount, 0.15f)
            val perimP50 = IconMaskMath.percentileUnitFromHist256(perimLumHist, perimCount, 0.50f)
            val perimP85 = IconMaskMath.percentileUnitFromHist256(perimLumHist, perimCount, 0.85f)
            var darkSubjectCount = 0
            var brighterThanPerimCount = 0
            for (i in 0 until count) {
                if (active[i] <= 0.45f) continue
                if (mask[i] < perimP15 - 0.14f) darkSubjectCount++
                if (mask[i] > perimP85 + 0.12f) brighterThanPerimCount++
            }
            // Genuine uniform light sky/card surrounding a solid dark silhouette (and NOT bright car on tan sand)
            val isUniformLightBg = (perimP85 - perimP15) < 0.18f &&
                perimP15 > 0.58f &&
                darkSubjectCount > totalActive * 0.04f &&
                brighterThanPerimCount < darkSubjectCount * 0.35f
            if (isUniformLightBg) {
                val cut = (perimP50 - 0.14f - (contrast - 1.25f) * 0.12f).coerceIn(0.20f, 0.78f)
                val aaHalf = 0.055f
                return FloatArray(count) { i ->
                    val a = active[i]
                    if (a <= 0.04f) {
                        0f
                    } else {
                        val sig = 1f - mask[i]
                        val tVal = 1f - cut
                        val solid = when {
                            sig <= tVal - aaHalf -> 0f
                            sig >= tVal + aaHalf -> 1f
                            else -> {
                                val u = ((sig - (tVal - aaHalf)) / (2f * aaHalf)).coerceIn(0f, 1f)
                                u * u * (3f - 2f * u)
                            }
                        }
                        solid * ((a - 0.35f) / 0.25f).coerceIn(0f, 1f)
                    }
                }
            }
        }

        // True multi-tone illustration / photo scene (painted landscapes, characters, photographic plates):
        // Use normalized multi-scale local contrast + crisp structural contours so smooth gradients
        // dissolve cleanly to background without white half-blocks or inverted subjects.
        val minDim = min(maxX - minX + 1, maxY - minY + 1)
        val rTight = max(4, (minDim * 0.022f).roundToInt())
        val rWide = max(12, (minDim * 0.075f).roundToInt())
        val activeBin = FloatArray(count) { i -> if (active[i] > 0.45f) 1f else 0f }
        val localTight = IconMaskMath.maskedBoxBlur2D(mask, activeBin, w, h, rTight)
        val localWide = IconMaskMath.maskedBoxBlur2D(mask, activeBin, w, h, rWide)
        val bgSurface = IconMaskMath.reconstructMinBarrierBackground(mask, active, minX, minY, maxX, maxY, w, h)

        val edgeSeeds = GlyphLineStyleRenderer.extractStructuralEdgeSeeds(
            mask = mask,
            w = w,
            h = h,
            highFraction = 0.32f,
            activeMask = active,
            extraSmooth = minDim >= 180,
        )
        val distToEdge = if (edgeSeeds.any { it }) {
            IconMaskMath.exactEuclideanDistanceTransform(seeds = edgeSeeds, w = w, h = h)
        } else {
            FloatArray(count) { (w + h).toFloat() }
        }
        val contourR = max(2.25f, min(w, h) * 0.0062f)

        val rawOut = FloatArray(count)
        val contrastShift = (contrast - 1.25f) * 0.032f
        val posThreshold = (0.062f - contrastShift).coerceIn(0.028f, 0.115f)
        val posBand = 0.042f

        for (i in 0 until count) {
            val a = active[i]
            if (a <= 0.04f) continue

            val diffTight = mask[i] - localTight[i]
            val diffWide = mask[i] - localWide[i]
            val surfaceDelta = mask[i] - bgSurface.bgValue[i]
            val maxJump = bgSurface.barrierCost[i]
            val specularBoost = max(0f, mask[i] - 0.91f) * 1.4f
            val localPosScore = diffWide * 0.72f + diffTight * 0.58f + specularBoost
            // Keep solid interior of edge-bounded foreground symbols/shapes while keeping inner dark cutouts open
            val isEnclosedDarkHoleInBrightShape = localWide[i] > bgSurface.bgValue[i] + 0.05f &&
                (diffTight < -0.042f || diffWide < -0.065f)
            val isBoundedSolidShape = maxJump >= 0.09f && when {
                surfaceDelta > 0.10f -> !isEnclosedDarkHoleInBrightShape
                surfaceDelta < -0.14f -> !isEnclosedDarkHoleInBrightShape && diffTight > -0.18f &&
                    localWide[i] <= bgSurface.bgValue[i] + 0.02f
                else -> false
            }
            val surfacePosScore = if (isBoundedSolidShape) {
                (abs(surfaceDelta) - 0.055f) * 0.85f
            } else {
                0f
            }
            val posScore = max(localPosScore, surfacePosScore)

            val suppressAsDarkDetail = (diffTight < -0.042f || (diffWide < -0.065f && diffTight < -0.018f)) &&
                !isBoundedSolidShape
            val solidFg = if (suppressAsDarkDetail) {
                0f
            } else {
                val t = ((posScore - (posThreshold - posBand * 0.5f)) / posBand).coerceIn(0f, 1f)
                t * t * (3f - 2f * t)
            }

            // Trace outer contours of dark silhouettes against smooth dark/sky backgrounds
            // while keeping crisp dark interior cutouts open.
            val edgeAlpha = if (diffTight < -0.040f) {
                0f
            } else {
                ((contourR + 0.85f - distToEdge[i]) / 1.05f).coerceIn(0f, 1f)
            }

            val combined = max(solidFg, edgeAlpha)
            val activeFade = ((a - 0.35f) / 0.25f).coerceIn(0f, 1f)
            rawOut[i] = combined * activeFade
        }

        // Prune isolated single-pixel specks while never closing dark inner text/window details
        val cleaned = rawOut.copyOf()
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                if (rawOut[idx] < 0.5f) continue
                var litNeighbors = 0
                for (dy in -1..1) {
                    val nRow = (y + dy) * w
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        if (rawOut[nRow + x + dx] >= 0.5f) litNeighbors++
                    }
                }
                if (litNeighbors <= 1) cleaned[idx] = 0f
            }
        }
        return cleaned
    }

    internal fun stripThinOuterFrameBorder(mask: FloatArray, w: Int, h: Int): FloatArray {
        val count = w * h
        if (w < 32 || h < 32 || mask.size < count) return mask
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (mask[rowOff + x] > 0.20f) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (bw < 32 || bh < 32) return mask

        val band = max(4, (min(bw, bh) * 0.045f).roundToInt())
        val moatOuter = band + 1
        val moatInner = max(band + 6, (min(bw, bh) * 0.11f).roundToInt())
        if (moatInner * 2 >= min(bw, bh)) return mask

        var borderCount = 0
        var moatCount = 0
        var moatTotal = 0
        var innerCount = 0
        var innerTotal = 0
        for (y in minY..maxY) {
            val dySide = min(y - minY, maxY - y)
            val rowOff = y * w
            for (x in minX..maxX) {
                val dxSide = min(x - minX, maxX - x)
                val edgeDist = min(dxSide, dySide)
                val active = mask[rowOff + x] > 0.25f
                when {
                    edgeDist <= band -> if (active) borderCount++
                    edgeDist in moatOuter..moatInner -> {
                        moatTotal++
                        if (active) moatCount++
                    }
                    else -> {
                        innerTotal++
                        if (active) innerCount++
                    }
                }
            }
        }
        if (moatTotal < 64 || innerTotal < 64) return mask
        val hasPerimeterFrame = borderCount >= (bw + bh)
        val hasEmptyMoat = moatCount.toFloat() / moatTotal < 0.03f
        val innerFillRatio = innerCount.toFloat() / innerTotal
        if (!hasPerimeterFrame || !hasEmptyMoat || innerCount < 40 || innerFillRatio !in 0.02f..0.75f) {
            return mask
        }

        return FloatArray(count) { i ->
            val x = i % w
            val y = i / w
            if (x in minX..maxX && y in minY..maxY) {
                val edgeDist = min(min(x - minX, maxX - x), min(y - minY, maxY - y))
                if (edgeDist <= band) 0f else mask[i]
            } else {
                0f
            }
        }
    }

    internal fun stripUniformTranslucentMonoPlate(mask: FloatArray, w: Int, h: Int): FloatArray? {
        val count = w * h
        if (w < 32 || h < 32 || mask.size < count) return null
        var totalActive = 0
        var midCount = 0
        var hiCount = 0
        val midHist = IntArray(256)
        var midMinX = w
        var midMinY = h
        var midMaxX = -1
        var midMaxY = -1
        var hiMinX = w
        var hiMinY = h
        var hiMaxX = -1
        var hiMaxY = -1

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val v = mask[rowOff + x]
                if (v > 0.12f) totalActive++
                if (v in 0.16f..0.76f) {
                    midCount++
                    midHist[(v * 255f).roundToInt().coerceIn(0, 255)]++
                    if (x < midMinX) midMinX = x
                    if (x > midMaxX) midMaxX = x
                    if (y < midMinY) midMinY = y
                    if (y > midMaxY) midMaxY = y
                } else if (v >= 0.82f) {
                    hiCount++
                    if (x < hiMinX) hiMinX = x
                    if (x > hiMaxX) hiMaxX = x
                    if (y < hiMinY) hiMinY = y
                    if (y > hiMaxY) hiMaxY = y
                }
            }
        }

        if (midCount < 64 || hiCount < 32 || totalActive <= 0) return null
        val hiRatio = hiCount.toFloat() / totalActive
        if (hiRatio !in 0.015f..0.52f) return null

        val midW = (midMaxX - midMinX + 1).coerceAtLeast(1)
        val midH = (midMaxY - midMinY + 1).coerceAtLeast(1)
        val plateFill = (midCount + hiCount).toFloat() / (midW * midH)
        if (plateFill < 0.65f) return null

        var modeBin = 40
        for (b in 41..194) {
            if (midHist[b] > midHist[modeBin]) modeBin = b
        }
        val plateMode = modeBin / 255f
        if (plateMode > 0.64f) return null
        val tolBins = 20
        var nearModeCount = 0
        for (b in max(0, modeBin - tolBins)..min(255, modeBin + tolBins)) {
            nearModeCount += midHist[b]
        }
        if (nearModeCount.toFloat() / midCount < 0.68f) return null

        if (hiMinX < midMinX + 6 || hiMaxX > midMaxX - 6 ||
            hiMinY < midMinY + 6 || hiMaxY > midMaxY - 6
        ) {
            return null
        }

        var enclosedHi = 0
        for (y in 4 until h - 4) {
            val rowOff = y * w
            for (x in 4 until w - 4) {
                val i = rowOff + x
                if (mask[i] < 0.82f) continue
                if (mask[i - 4] >= 0.14f && mask[i + 4] >= 0.14f &&
                    mask[i - 4 * w] >= 0.14f && mask[i + 4 * w] >= 0.14f
                ) {
                    enclosedHi++
                }
            }
        }
        if (enclosedHi.toFloat() / hiCount < 0.90f) return null

        val cutStart = (plateMode + 0.09f).coerceIn(0.26f, 0.72f)
        val ramp = 0.11f
        return FloatArray(count) { i ->
            ((mask[i] - cutStart) / ramp).coerceIn(0f, 1f)
        }
    }

    internal fun buildEnclosedContainerMaskFromPlateDiff(
        plateDiff: FloatArray,
        strippedWeight: FloatArray,
        w: Int,
        h: Int,
    ): BooleanArray {
        val count = w * h
        val fgMask = BooleanArray(count) { i -> strippedWeight[i] > 0.5f && plateDiff[i] > 0.45f }
        val outside = BooleanArray(count)
        val queue = IntArray(count)
        var head = 0
        var tail = 0
        for (y in 0 until h) {
            val rowOff = y * w
            val isYBorder = y == 0 || y == h - 1
            for (x in 0 until w) {
                val i = rowOff + x
                val isBorder = isYBorder || x == 0 || x == w - 1
                if (strippedWeight[i] <= 0.5f || (isBorder && !fgMask[i])) {
                    outside[i] = true
                    queue[tail++] = i
                }
            }
        }
        while (head < tail) {
            val cur = queue[head++]
            val cx = cur % w
            val cy = cur / w
            if (cx > 0 && !outside[cur - 1] && !fgMask[cur - 1]) {
                outside[cur - 1] = true
                queue[tail++] = cur - 1
            }
            if (cx + 1 < w && !outside[cur + 1] && !fgMask[cur + 1]) {
                outside[cur + 1] = true
                queue[tail++] = cur + 1
            }
            if (cy > 0 && !outside[cur - w] && !fgMask[cur - w]) {
                outside[cur - w] = true
                queue[tail++] = cur - w
            }
            if (cy + 1 < h && !outside[cur + w] && !fgMask[cur + w]) {
                outside[cur + w] = true
                queue[tail++] = cur + w
            }
        }
        return BooleanArray(count) { i -> strippedWeight[i] > 0.5f && !outside[i] }
    }

    /**
     * Extracts crisp white interior emblems/text (e.g. HRTi) seated inside a colored or dark
     * glossy rounded-button container while discarding glossy surface gradients and rim bevels.
     */
    internal fun extractWhiteEmblemOnGlossyContainer(
        containerMask: BooleanArray,
        rArr: FloatArray,
        gArr: FloatArray,
        bArr: FloatArray,
        lum: FloatArray,
        w: Int,
        h: Int,
    ): FloatArray? {
        val count = w * h
        var containerCount = 0
        var cMinX = w
        var cMaxX = -1
        var cMinY = h
        var cMaxY = -1
        var nonWhiteBodyCount = 0
        var smoothBodyCount = 0
        var chromaBodyCount = 0
        val hueBins = IntArray(12)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                if (!containerMask[i]) continue
                containerCount++
                if (x < cMinX) cMinX = x
                if (x > cMaxX) cMaxX = x
                if (y < cMinY) cMinY = y
                if (y > cMaxY) cMaxY = y
                val r = rArr[i]
                val g = gArr[i]
                val b = bArr[i]
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                val chroma = mx - mn
                val isBrightWhite = mn >= 0.76f && chroma <= 0.18f && lum[i] >= 0.80f
                if (!isBrightWhite && (chroma >= 0.16f || lum[i] <= 0.72f)) {
                    nonWhiteBodyCount++
                    val l = lum[i]
                    val dR = if (x + 1 < w && containerMask[i + 1]) abs(l - lum[i + 1]) else 0f
                    val dD = if (y + 1 < h && containerMask[i + w]) abs(l - lum[i + w]) else 0f
                    if (max(dR, dD) in 0.002f..0.08f) {
                        smoothBodyCount++
                    }
                    if (chroma >= 0.14f) {
                        chromaBodyCount++
                        val rawHue = when {
                            mx == r -> ((g - b) / chroma) % 6f
                            mx == g -> (b - r) / chroma + 2f
                            else -> (r - g) / chroma + 4f
                        }
                        val normHue = if (rawHue < 0f) rawHue + 6f else rawHue
                        val bin = ((normHue * 2f).toInt()).coerceIn(0, 11)
                        hueBins[bin]++
                    }
                }
            }
        }

        val minContainerPixels = max(64, (count * 0.04f).toInt())
        if (containerCount < minContainerPixels || cMaxX < cMinX || cMaxY < cMinY) return null

        val boxW = (cMaxX - cMinX + 1).coerceAtLeast(1)
        val boxH = (cMaxY - cMinY + 1).coerceAtLeast(1)
        val boxFillRatio = containerCount.toFloat() / (boxW * boxH)
        val aspect = max(boxW, boxH).toFloat() / min(boxW, boxH)
        if (boxFillRatio < 0.60f || aspect > 2.2f) return null
        if (nonWhiteBodyCount.toFloat() / containerCount < 0.56f) return null
        if (smoothBodyCount.toFloat() / nonWhiteBodyCount < 0.10f) return null
        if (chromaBodyCount >= containerCount * 0.20f) {
            var maxAdjPair = 0
            for (b in 0 until 12) {
                val pairSum = hueBins[b] + hueBins[(b + 1) % 12]
                if (pairSum > maxAdjPair) maxAdjPair = pairSum
            }
            if (maxAdjPair.toFloat() / chromaBodyCount < 0.72f) return null
        }

        val distWeight = FloatArray(count) { if (containerMask[it]) 1f else 0f }
        val distIn = IconStyleRenderer.computeDistanceToClear(distWeight, w, h)
        val boxMin = min(boxW, boxH).toFloat()
        val rimBandMax = max(2.5f, boxMin * 0.06f)
        var rimTotal = 0
        var rimNonWhite = 0
        for (i in 0 until count) {
            if (!containerMask[i]) continue
            if (distIn[i] in 0.5f..rimBandMax) {
                rimTotal++
                val mx = max(rArr[i], max(gArr[i], bArr[i]))
                val mn = min(rArr[i], min(gArr[i], bArr[i]))
                if (mn < 0.74f || (mx - mn) > 0.20f) {
                    rimNonWhite++
                }
            }
        }
        if (rimTotal < 16 || rimNonWhite.toFloat() / rimTotal < 0.68f) return null

        val whiteCore = BooleanArray(count)
        var whiteCoreCount = 0
        val minCoreInset = max(2.0f, boxMin * 0.035f)
        for (i in 0 until count) {
            if (!containerMask[i] || distIn[i] <= minCoreInset) continue
            val mx = max(rArr[i], max(gArr[i], bArr[i]))
            val mn = min(rArr[i], min(gArr[i], bArr[i]))
            if (mn >= 0.78f && (mx - mn) <= 0.16f && lum[i] >= 0.82f) {
                whiteCore[i] = true
                whiteCoreCount++
            }
        }
        val emblemRatio = whiteCoreCount.toFloat() / containerCount
        if (whiteCoreCount < max(20, (containerCount * 0.025f).toInt()) || emblemRatio > 0.42f) {
            return null
        }

        val compId = IntArray(count) { -1 }
        val queue = IntArray(count)
        var compCount = 0
        val keepComp = ArrayList<Boolean>()
        val minCompArea = max(8, (containerCount * 0.002f).toInt())
        val requiredPeakInset = max(3.5f, boxMin * 0.10f)
        val edgeTouchBand = max(3.0f, boxMin * 0.055f)
        var keptPixelCount = 0

        for (start in 0 until count) {
            if (!whiteCore[start] || compId[start] >= 0) continue
            val cid = compCount++
            var head = 0
            var tail = 0
            queue[tail++] = start
            compId[start] = cid
            var area = 0
            var maxContainerInset = 0f
            var edgeTouchCount = 0
            var lumSum = 0f
            var minRgbSum = 0f

            while (head < tail) {
                val cur = queue[head++]
                area++
                val di = distIn[cur]
                if (di > maxContainerInset) maxContainerInset = di
                if (di <= edgeTouchBand) edgeTouchCount++
                lumSum += lum[cur]
                minRgbSum += min(rArr[cur], min(gArr[cur], bArr[cur]))
                val cx = cur % w
                val cy = cur / w
                if (cx > 0 && whiteCore[cur - 1] && compId[cur - 1] < 0) {
                    compId[cur - 1] = cid
                    queue[tail++] = cur - 1
                }
                if (cx + 1 < w && whiteCore[cur + 1] && compId[cur + 1] < 0) {
                    compId[cur + 1] = cid
                    queue[tail++] = cur + 1
                }
                if (cy > 0 && whiteCore[cur - w] && compId[cur - w] < 0) {
                    compId[cur - w] = cid
                    queue[tail++] = cur - w
                }
                if (cy + 1 < h && whiteCore[cur + w] && compId[cur + w] < 0) {
                    compId[cur + w] = cid
                    queue[tail++] = cur + w
                }
            }

            var ringCount = 0
            var ringLumSum = 0f
            var ringMinRgbSum = 0f
            for (k in 0 until tail) {
                val p = queue[k]
                val px = p % w
                val py = p / w
                for (dy in -3..3 step 3) {
                    val ny = py + dy
                    if (ny !in 0 until h) continue
                    for (dx in -3..3 step 3) {
                        if (dx == 0 && dy == 0) continue
                        val nx = px + dx
                        if (nx !in 0 until w) continue
                        val ni = ny * w + nx
                        if (containerMask[ni] && !whiteCore[ni]) {
                            ringCount++
                            ringLumSum += lum[ni]
                            ringMinRgbSum += min(rArr[ni], min(gArr[ni], bArr[ni]))
                        }
                    }
                }
            }
            val meanCoreLum = if (area > 0) lumSum / area else 0f
            val meanRingLum = if (ringCount > 0) ringLumSum / ringCount else meanCoreLum
            val meanCoreMin = if (area > 0) minRgbSum / area else 0f
            val meanRingMin = if (ringCount > 0) ringMinRgbSum / ringCount else meanCoreMin
            val sharpContrastJump = ringCount >= 4 &&
                ((meanCoreLum - meanRingLum) >= 0.24f || (meanCoreMin - meanRingMin) >= 0.30f)

            val keep = area >= minCompArea &&
                maxContainerInset >= requiredPeakInset &&
                edgeTouchCount.toFloat() / area <= 0.20f &&
                sharpContrastJump
            keepComp.add(keep)
            if (keep) keptPixelCount += area
        }

        if (keptPixelCount < max(20, (containerCount * 0.025f).toInt())) return null

        val keptCore = BooleanArray(count) { i ->
            val cid = compId[i]
            cid >= 0 && keepComp[cid]
        }
        val out = FloatArray(count)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                if (!containerMask[i] || distIn[i] <= minCoreInset) continue
                var nearKept = keptCore[i]
                if (!nearKept) {
                    val y0 = max(0, y - 2)
                    val y1 = min(h - 1, y + 2)
                    val x0 = max(0, x - 2)
                    val x1 = min(w - 1, x + 2)
                    loop@ for (ny in y0..y1) {
                        val nr = ny * w
                        for (nx in x0..x1) {
                            if (keptCore[nr + nx]) {
                                nearKept = true
                                break@loop
                            }
                        }
                    }
                }
                if (!nearKept) continue
                if (keptCore[i]) {
                    out[i] = 1f
                } else {
                    val mx = max(rArr[i], max(gArr[i], bArr[i]))
                    val mn = min(rArr[i], min(gArr[i], bArr[i]))
                    val chroma = mx - mn
                    val whiteWeight = ((mn - 0.56f) / 0.28f).coerceIn(0f, 1f) *
                        (1f - ((chroma - 0.16f) / 0.16f).coerceIn(0f, 1f))
                    out[i] = whiteWeight.coerceIn(0f, 1f)
                }
            }
        }
        return out
    }

    internal fun applyChromaAwareFallbackBw(bitmap: Bitmap, invertGlyph: Boolean) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        applyChromaAwareFallbackBwFromPixels(pixels, invertGlyph)
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    internal fun applyChromaAwareFallbackBwFromPixels(pixels: IntArray, invertGlyph: Boolean) {
        val count = pixels.size
        val tones = FloatArray(count)
        val hist = IntArray(256)
        var histTotal = 0
        for (i in 0 until count) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a <= 8) continue
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val blueRescue = max(0f, b - max(r, g)) * (1f - luma) * 0.38f
            val visual = (luma + blueRescue).coerceIn(0f, 1f)
            tones[i] = visual
            if (a > 120) {
                hist[(visual * 255f).roundToInt().coerceIn(0, 255)]++
                histTotal++
            }
        }
        val pLow = if (histTotal >= 16) IconMaskMath.percentileUnitFromHist256(hist, histTotal, 0.02f) else 0f
        val pHigh = if (histTotal >= 16) IconMaskMath.percentileUnitFromHist256(hist, histTotal, 0.98f) else 1f
        val span = pHigh - pLow
        val stretchLowKey = histTotal >= 16 && pHigh < 0.68f && span >= 0.08f
        for (i in 0 until count) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a <= 8) {
                pixels[i] = 0
                continue
            }
            val normalized = if (stretchLowKey) {
                val rel = ((tones[i] - pLow) / span).coerceIn(0f, 1f)
                0.02f + rel * 0.84f
            } else {
                val toned = tones[i].pow(1.18f) * 0.90f
                ((toned - 0.44f) * 1.14f + 0.44f).coerceIn(0f, 0.91f)
            }
            val finalTone = if (invertGlyph) 1f - normalized else normalized
            val gray = (finalTone * 255f).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (gray shl 16) or (gray shl 8) or gray
        }
    }
}
