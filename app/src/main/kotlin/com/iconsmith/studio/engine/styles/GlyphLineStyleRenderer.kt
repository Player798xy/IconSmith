package com.iconsmith.studio.engine.styles

import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import com.iconsmith.studio.engine.ExtractionTuning
import com.iconsmith.studio.engine.Icon2dFlattener
import com.iconsmith.studio.engine.IconStyleRenderer
import com.iconsmith.studio.engine.SceneShape
import com.iconsmith.studio.engine.filters.IconMaskMath
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal object GlyphLineStyleRenderer {
    internal fun computeGlyphLineMask(
        mask: FloatArray,
        w: Int,
        h: Int,
        glyphSpan: Float = 0f,
        isContinuousScene: Boolean = false,
        activeAreaMask: FloatArray? = null,
    ): FloatArray {
        val count = w * h
        if (w <= 2 || h <= 2 || mask.size < count) {
            return FloatArray(mask.size)
        }
        if (isContinuousScene) {
            return computeContinuousSceneGlyphLines(mask, activeAreaMask, w, h)
        }

        val resolvedSpan = if (glyphSpan > 0f) {
            glyphSpan
        } else {
            IconMaskMath.computeMaskSpan(mask, w, h)
        }.coerceAtLeast(16f)

        val peak = mask.maxOrNull() ?: 0f
        val workMask = if (peak in 0.08f..0.75f) {
            FloatArray(count) { i -> (mask[i] / peak).coerceIn(0f, 1f) }
        } else {
            mask
        }

        var activeCount = 0
        var midCount = 0
        var hiCount = 0
        var diffuseMidCount = 0
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val v = workMask[i]
                if (v > 0.14f) {
                    activeCount++
                    if (v in 0.28f..0.84f) {
                        midCount++
                        if (x in 1 until w - 1 && y in 1 until h - 1) {
                            val dL = abs(v - workMask[i - 1])
                            val dR = abs(v - workMask[i + 1])
                            val dU = abs(v - workMask[i - w])
                            val dD = abs(v - workMask[i + w])
                            val isSloping = (dL in 0.018f..0.22f) ||
                                (dR in 0.018f..0.22f) ||
                                (dU in 0.018f..0.22f) ||
                                (dD in 0.018f..0.22f)
                            if (isSloping) diffuseMidCount++
                        }
                    } else if (v >= 0.86f) {
                        hiCount++
                    }
                }
            }
        }
        val hasTonalLayers = activeCount >= 64 &&
            midCount > activeCount * 0.08f &&
            hiCount > activeCount * 0.06f
        val isDiffuseBlur = midCount >= 64 && diffuseMidCount > midCount * 0.72f

        val outerLines = hollowBinaryForeground(workMask, w, h, resolvedSpan, threshold = 0.24f)
        if (!hasTonalLayers || isDiffuseBlur) {
            return outerLines
        }

        val outerEmpty = BooleanArray(count) { i -> workMask[i] <= 0.16f }
        val dInOuter = IconMaskMath.exactEuclideanDistanceTransform(seeds = outerEmpty, w = w, h = h)
        val interiorOnlyMask = FloatArray(count) { i -> if (dInOuter[i] >= 5f) 1f else 0f }
        val stepSeeds = extractStructuralEdgeSeeds(
            mask = workMask,
            w = w,
            h = h,
            highFraction = 0.26f,
            activeMask = interiorOnlyMask,
            extraSmooth = false,
            minCompScale = 0.022f,
            minMagOverride = 0.56f,
            minHighOverride = 0.85f,
        )
        if (!stepSeeds.any { it }) {
            return outerLines
        }
        val strokeW = (resolvedSpan * 0.0185f).coerceIn(4.0f, 5.8f)
        val innerRadius = (strokeW * 0.42f).coerceIn(1.6f, 3.3f)
        val dStep = IconMaskMath.smoothTent3x3(IconMaskMath.exactEuclideanDistanceTransform(seeds = stepSeeds, w = w, h = h), w, h)
        val innerAa = (min(w, h) / 512f * 0.90f).coerceIn(0.60f, 1.05f)
        return FloatArray(count) { i ->
            val tonalLine = if (workMask[i] > 0.20f) {
                IconMaskMath.smoothstep(innerRadius + innerAa, innerRadius - innerAa, dStep[i])
            } else {
                0f
            }
            max(outerLines[i], tonalLine)
        }
    }

    internal fun hollowBinaryForeground(
        mask: FloatArray,
        w: Int,
        h: Int,
        resolvedSpan: Float,
        threshold: Float,
    ): FloatArray {
        val count = w * h
        var activePx = 0
        var slopingSoftPx = 0
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val v = mask[i]
                if (v > 0.12f) {
                    activePx++
                    if (v < 0.78f && x in 1 until w - 1 && y in 1 until h - 1) {
                        val dL = abs(v - mask[i - 1])
                        val dR = abs(v - mask[i + 1])
                        val dU = abs(v - mask[i - w])
                        val dD = abs(v - mask[i + w])
                        if ((dL in 0.015f..0.22f) || (dR in 0.015f..0.22f) ||
                            (dU in 0.015f..0.22f) || (dD in 0.015f..0.22f)
                        ) {
                            slopingSoftPx++
                        }
                    }
                }
            }
        }
        val minDim = min(w, h)
        val isSoftEdge = activePx >= 32 && slopingSoftPx > activePx * 0.22f
        val workMask = if (isSoftEdge) {
            val passes = if (minDim >= 384) 6 else 3
            var s = mask
            repeat(passes) { s = IconMaskMath.smoothTent3x3(s, w, h) }
            s
        } else if (minDim >= 384) {
            var boundaryCount = 0
            var hardBoundaryCount = 0
            for (y in 1 until h - 1) {
                val rowOff = y * w
                for (x in 1 until w - 1) {
                    val i = rowOff + x
                    val v = mask[i]
                    if (v >= threshold) {
                        val nL = mask[i - 1]
                        val nR = mask[i + 1]
                        val nU = mask[i - w]
                        val nD = mask[i + w]
                        if (nL < threshold || nR < threshold || nU < threshold || nD < threshold) {
                            boundaryCount++
                            if (v > 0.92f &&
                                (nL >= threshold || nL < 0.08f) &&
                                (nR >= threshold || nR < 0.08f) &&
                                (nU >= threshold || nU < 0.08f) &&
                                (nD >= threshold || nD < 0.08f)
                            ) {
                                hardBoundaryCount++
                            }
                        }
                    }
                }
            }
            if (boundaryCount >= 48 && hardBoundaryCount > boundaryCount * 0.65f) {
                var s = mask
                repeat(2) { s = IconMaskMath.smoothTent3x3(s, w, h) }
                s
            } else {
                mask
            }
        } else {
            mask
        }

        var dimFlatCount = 0
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val i = rowOff + x
                val v = workMask[i]
                if (v in threshold..0.49f) {
                    var dimNeighbors = 0
                    if (workMask[i - 1] in threshold..0.49f) dimNeighbors++
                    if (workMask[i + 1] in threshold..0.49f) dimNeighbors++
                    if (workMask[i - w] in threshold..0.49f) dimNeighbors++
                    if (workMask[i + w] in threshold..0.49f) dimNeighbors++
                    if (dimNeighbors >= 3) dimFlatCount++
                }
            }
        }
        var aaMask = if (dimFlatCount >= 24) {
            FloatArray(count) { i -> (workMask[i] / (threshold * 2f)).coerceIn(0f, 1f) }
        } else {
            workMask
        }
        var fg = BooleanArray(count) { i -> aaMask[i] >= 0.50f }
        var hasFg = false
        for (i in 0 until count) {
            if (fg[i]) {
                hasFg = true
                break
            }
        }
        if (!hasFg) {
            var hasThresh = false
            for (i in 0 until count) {
                if (workMask[i] >= threshold) {
                    hasThresh = true
                    break
                }
            }
            if (!hasThresh) return FloatArray(count)
            aaMask = FloatArray(count) { i -> (workMask[i] / (threshold * 2f)).coerceIn(0f, 1f) }
            fg = BooleanArray(count) { i -> aaMask[i] >= 0.50f }
        }

        val nonFg = BooleanArray(count) { i -> !fg[i] }
        val dIn = FloatArray(count)
        val nearInX = IntArray(count)
        val nearInY = IntArray(count)
        IconMaskMath.exactEuclideanDistanceTransformWithNearest(
            seeds = nonFg,
            w = w,
            h = h,
            outDist = dIn,
            outNearestX = nearInX,
            outNearestY = nearInY,
        )

        val dOut = FloatArray(count)
        val nearOutX = IntArray(count)
        val nearOutY = IntArray(count)
        IconMaskMath.exactEuclideanDistanceTransformWithNearest(
            seeds = fg,
            w = w,
            h = h,
            outDist = dOut,
            outNearestX = nearOutX,
            outNearestY = nearOutY,
        )

        val strokeW = (resolvedSpan * 0.0185f).coerceIn(4.0f, 5.8f)

        // Classify each 4-connected foreground component uniformly so tapered arms,
        // straight bars with carved cutouts, and sibling shapes hollow consistently.
        val compId = IntArray(count) { -1 }
        val queue = IntArray(count)
        var compCap = 64
        var compAreas = IntArray(compCap)
        var compMaxDIn = FloatArray(compCap)
        var compP75DIn = FloatArray(compCap)
        var compP90DIn = FloatArray(compCap)
        var compCount = 0

        val maxBin = min(w + h, 512)
        val dInHist = IntArray(maxBin + 1)

        for (start in 0 until count) {
            if (!fg[start] || compId[start] >= 0) continue
            val cid = compCount++
            if (cid >= compCap) {
                compCap *= 2
                compAreas = compAreas.copyOf(compCap)
                compMaxDIn = compMaxDIn.copyOf(compCap)
                compP75DIn = compP75DIn.copyOf(compCap)
                compP90DIn = compP90DIn.copyOf(compCap)
            }
            compId[start] = cid
            var head = 0
            var tail = 0
            var maxCompD = 0f
            var maxBinUsed = 0
            queue[tail++] = start
            while (head < tail) {
                val cur = queue[head++]
                val d = dIn[cur]
                if (d > maxCompD) maxCompD = d
                val bin = d.roundToInt().coerceIn(0, maxBin)
                dInHist[bin]++
                if (bin > maxBinUsed) maxBinUsed = bin
                val cx = cur % w
                val cy = cur / w
                if (cx > 0 && fg[cur - 1] && compId[cur - 1] < 0) {
                    compId[cur - 1] = cid
                    queue[tail++] = cur - 1
                }
                if (cx + 1 < w && fg[cur + 1] && compId[cur + 1] < 0) {
                    compId[cur + 1] = cid
                    queue[tail++] = cur + 1
                }
                if (cy > 0 && fg[cur - w] && compId[cur - w] < 0) {
                    compId[cur - w] = cid
                    queue[tail++] = cur - w
                }
                if (cy + 1 < h && fg[cur + w] && compId[cur + w] < 0) {
                    compId[cur + w] = cid
                    queue[tail++] = cur + w
                }
            }
            val cLen = tail
            val p75Target = (cLen * 0.75f).toInt().coerceIn(0, cLen - 1)
            val p90Target = (cLen * 0.90f).toInt().coerceIn(0, cLen - 1)
            var cum = 0
            var p75Val = 0f
            var p90Val = 0f
            var foundP75 = false
            var foundP90 = false
            for (b in 0..maxBinUsed) {
                cum += dInHist[b]
                dInHist[b] = 0
                if (!foundP75 && cum >= p75Target) {
                    p75Val = b.toFloat()
                    foundP75 = true
                }
                if (!foundP90 && cum >= p90Target) {
                    p90Val = b.toFloat()
                    foundP90 = true
                }
            }
            compAreas[cid] = cLen
            compMaxDIn[cid] = maxCompD
            compP75DIn[cid] = p75Val
            compP90DIn[cid] = p90Val
        }

        val isThinWireframe = BooleanArray(compCount)
        val isPrimaryHollow = BooleanArray(compCount)
        val primaryMinArea = max(96, (strokeW * strokeW * 5.0f).roundToInt())
        var hasPrimaryHollow = false
        for (cid in 0 until compCount) {
            val p75 = compP75DIn[cid]
            val p90 = compP90DIn[cid]
            val maxD = compMaxDIn[cid]
            val thin = p75 <= strokeW * 1.15f && p90 <= strokeW * 1.55f && maxD < strokeW * 3.15f
            isThinWireframe[cid] = thin
            val primary = !thin && compAreas[cid] >= primaryMinArea && maxD >= strokeW * 1.95f
            isPrimaryHollow[cid] = primary
            if (primary) hasPrimaryHollow = true
        }

        val compHollow = BooleanArray(compCount)
        val compWallW = FloatArray(compCount)
        val siblingMinArea = max(72, (strokeW * strokeW * 3.0f).roundToInt())
        for (cid in 0 until compCount) {
            val isBoldSibling = hasPrimaryHollow &&
                compAreas[cid] >= siblingMinArea &&
                compMaxDIn[cid] >= strokeW * 1.36f &&
                compP90DIn[cid] >= strokeW * 1.18f &&
                compP75DIn[cid] >= strokeW * 1.03f
            val hollow = isPrimaryHollow[cid] || isBoldSibling
            compHollow[cid] = hollow
            if (hollow) {
                val p90 = compP90DIn[cid]
                compWallW[cid] = if (p90 >= strokeW * 2.2f) {
                    strokeW
                } else {
                    min(strokeW, max(strokeW * 0.58f, p90 * 0.40f))
                }
            }
        }

        // Pure-Euclidean sub-pixel signed distance field smoothed via tent kernel eliminates stair-stepped walls
        var sdf = IconMaskMath.computeAntiAliasedSignedDistanceField(
            aaMask = aaMask,
            w = w,
            h = h,
            fg = fg,
            nearInX = nearInX,
            nearInY = nearInY,
            nearOutX = nearOutX,
            nearOutY = nearOutY,
        )
        val sdfPasses = when {
            isSoftEdge && minDim >= 384 -> 3
            isSoftEdge -> 2
            minDim >= 384 -> 2
            else -> 1
        }
        repeat(sdfPasses) {
            sdf = IconMaskMath.smoothTent3x3(sdf, w, h)
        }

        val aa = (minDim / 512f * 0.95f).coerceIn(0.60f, 1.05f)
        val out = FloatArray(count)

        for (i in 0 until count) {
            val s = sdf[i]
            val cid = compId[i]
            if (cid >= 0 && compHollow[cid]) {
                val wallW = compWallW[cid]
                val outerAA = if (s <= -aa) 0f else IconMaskMath.smoothstep(-aa, aa, s)
                if (outerAA > 0f) {
                    val wallCut = IconMaskMath.smoothstep(wallW - aa, wallW + aa, s)
                    out[i] = min(outerAA, (1f - wallCut).coerceIn(0f, 1f))
                }
            } else {
                var v = IconMaskMath.smoothstep(-aa, aa, s)
                if (fg[i] && dIn[i] <= 1.1f && aaMask[i] > v) {
                    v = aaMask[i]
                }
                out[i] = v
            }
        }
        return out
    }

    internal fun extractStructuralEdgeSeeds(
        mask: FloatArray,
        w: Int,
        h: Int,
        highFraction: Float = 0.28f,
        activeMask: FloatArray? = null,
        extraSmooth: Boolean = false,
        minCompScale: Float = 0.020f,
        minMagOverride: Float? = null,
        minHighOverride: Float? = null,
    ): BooleanArray {
        val count = w * h
        val pass1 = IconMaskMath.smoothTent3x3(mask, w, h)
        val pass2 = IconMaskMath.smoothTent3x3(pass1, w, h)
        val smoothed = if (extraSmooth) IconMaskMath.smoothTent3x3(IconMaskMath.smoothTent3x3(pass2, w, h), w, h) else pass2
        val mag = FloatArray(count)
        val gxArr = FloatArray(count)
        val gyArr = FloatArray(count)

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val tl = smoothed[(y - 1) * w + (x - 1)]
                val t = smoothed[(y - 1) * w + x]
                val tr = smoothed[(y - 1) * w + (x + 1)]
                val l = smoothed[y * w + (x - 1)]
                val r = smoothed[y * w + (x + 1)]
                val bl = smoothed[(y + 1) * w + (x - 1)]
                val b = smoothed[(y + 1) * w + x]
                val br = smoothed[(y + 1) * w + (x + 1)]

                val gx = -3f * tl - 10f * l - 3f * bl + 3f * tr + 10f * r + 3f * br
                val gy = -3f * tl - 10f * t - 3f * tr + 3f * bl + 10f * b + 3f * br
                val idx = y * w + x
                gxArr[idx] = gx
                gyArr[idx] = gy
                mag[idx] = sqrt(gx * gx + gy * gy)
            }
        }

        val nms = FloatArray(count)
        val nmsHist = IntArray(512)
        var nmsCount = 0
        val minMag = minMagOverride ?: if (activeMask != null) 0.30f else 0.50f
        for (y in 2 until h - 2) {
            val rowOff = y * w
            for (x in 2 until w - 2) {
                val idx = rowOff + x
                if (activeMask != null) {
                    val insideActive = activeMask[idx - 2] > 0.45f && activeMask[idx + 2] > 0.45f &&
                        activeMask[idx - 2 * w] > 0.45f && activeMask[idx + 2 * w] > 0.45f
                    if (!insideActive) continue
                }
                val m = mag[idx]
                if (m <= minMag) continue
                val ax = abs(gxArr[idx])
                val ay = abs(gyArr[idx])
                val (m1, m2) = when {
                    ax > ay * 2.414f -> mag[idx - 1] to mag[idx + 1]
                    ay > ax * 2.414f -> mag[idx - w] to mag[idx + w]
                    (gxArr[idx] * gyArr[idx]) > 0f -> mag[idx - w - 1] to mag[idx + w + 1]
                    else -> mag[idx - w + 1] to mag[idx + w - 1]
                }
                if (m >= m1 && m >= m2) {
                    nms[idx] = m
                    val bin = ((m / 20f) * 511f).roundToInt().coerceIn(0, 511)
                    nmsHist[bin]++
                    nmsCount++
                }
            }
        }

        val scaleRef = if (nmsCount >= 16) {
            val p85 = (IconMaskMath.percentileFromHist(nmsHist, nmsCount, 0.85f) / 511f) * 20f
            max(2.2f, p85)
        } else {
            3.6f
        }
        val minHigh = minHighOverride ?: if (activeMask != null) 0.45f else 0.85f
        val highThresh = max(minHigh, scaleRef * highFraction)
        val lowThresh = highThresh * 0.42f
        val minCompSize = max(5, (min(w, h) * minCompScale).roundToInt())

        val strong = BooleanArray(count) { i -> nms[i] >= highThresh }
        val weak = BooleanArray(count) { i -> nms[i] in lowThresh..<highThresh }
        val keep = BooleanArray(count)

        val queue = IntArray(count)
        val component = IntArray(count)
        val visited = BooleanArray(count)
        for (start in 0 until count) {
            if (!strong[start] || visited[start]) continue
            var head = 0
            var tail = 0
            var compSize = 0
            visited[start] = true
            queue[tail++] = start
            while (head < tail) {
                val cur = queue[head++]
                component[compSize++] = cur
                val cx = cur % w
                val cy = cur / w
                for (dy in -1..1) {
                    val ny = cy + dy
                    if (ny !in 1 until h - 1) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = cx + dx
                        if (nx !in 1 until w - 1) continue
                        val nb = ny * w + nx
                        if (!visited[nb] && (strong[nb] || weak[nb])) {
                            visited[nb] = true
                            queue[tail++] = nb
                        }
                    }
                }
            }
            if (compSize >= minCompSize) {
                for (k in 0 until compSize) {
                    keep[component[k]] = true
                }
            }
        }
        return keep
    }

    internal fun computeContinuousSceneGlyphLines(
        mask: FloatArray,
        activeAreaMask: FloatArray?,
        w: Int,
        h: Int,
    ): FloatArray {
        val count = w * h
        var smoothed = mask
        repeat(6) {
            smoothed = IconMaskMath.smoothTent3x3(smoothed, w, h)
        }

        val active = activeAreaMask ?: FloatArray(count) { i -> if (mask[i] > 0.02f) 1f else 0f }
        val activeHist = IntArray(256)
        var activeCount = 0
        for (i in 0 until count) {
            if (active[i] > 0.45f) {
                activeHist[(smoothed[i] * 255f).roundToInt().coerceIn(0, 255)]++
                activeCount++
            }
        }
        if (activeCount < 32) return FloatArray(count)
        val low = IconMaskMath.percentileUnitFromHist256(activeHist, activeCount, 0.12f)
        val high = IconMaskMath.percentileUnitFromHist256(activeHist, activeCount, 0.92f)
        val span = max(0.06f, high - low)

        val norm = FloatArray(count) { i ->
            if (active[i] > 0.45f) ((smoothed[i] - low) / span).coerceIn(0f, 1f) else 0f
        }

        val morphRadius = (min(w, h) * 0.011f).coerceIn(2.0f, 5.2f)
        val minCompPixels = max(24, activeCount / 140)
        val minBoundarySeeds = max(24, (min(w, h) * 0.15f).toInt())

        fun extractRegionBoundary(region: BooleanArray): BooleanArray {
            val b = BooleanArray(count)
            for (y in 3 until h - 3) {
                val rowOff = y * w
                for (x in 3 until w - 3) {
                    val idx = rowOff + x
                    if (!region[idx]) continue
                    val isBoundary = !region[idx - 1] || !region[idx + 1] ||
                        !region[idx - w] || !region[idx + w]
                    if (!isBoundary) continue
                    val insideActiveRim = active[idx - 3] > 0.45f && active[idx + 3] > 0.45f &&
                        active[idx - 3 * w] > 0.45f && active[idx + 3 * w] > 0.45f
                    if (insideActiveRim) b[idx] = true
                }
            }
            return b
        }

        var r1Seeds = BooleanArray(count)
        for (thresh in floatArrayOf(0.50f, 0.34f, 0.66f)) {
            val raw = BooleanArray(count) { i -> active[i] > 0.45f && norm[i] >= thresh }
            val cleaned = IconMaskMath.morphOpenClose(raw, w, h, morphRadius, minCompPixels)
            val candSeeds = extractRegionBoundary(cleaned)
            val seedCnt = candSeeds.count { it }
            if (seedCnt > r1Seeds.count { it }) {
                r1Seeds = candSeeds
            }
            if (seedCnt >= minBoundarySeeds) break
        }

        val r2Raw = BooleanArray(count) { i -> active[i] > 0.45f && norm[i] >= 0.78f }
        val r2RawCount = r2Raw.count { it }
        val r2Ratio = r2RawCount.toFloat() / activeCount
        val keep = r1Seeds.copyOf()
        if (r2Ratio in 0.06f..0.42f) {
            val r2Cleaned = IconMaskMath.morphOpenClose(r2Raw, w, h, morphRadius, minCompPixels)
            val r2Seeds = extractRegionBoundary(r2Cleaned)
            val dToR1 = IconMaskMath.exactEuclideanDistanceTransform(seeds = r1Seeds, w = w, h = h)
            for (i in 0 until count) {
                if (r2Seeds[i] && dToR1[i] >= 5f) {
                    keep[i] = true
                }
            }
        }

        val dEdge = IconMaskMath.exactEuclideanDistanceTransform(seeds = keep, w = w, h = h)
        val lineRadius = max(2.6f, min(w, h) * 0.0105f)
        return FloatArray(count) { i ->
            ((lineRadius + 0.90f - dEdge[i]) / 1.15f).coerceIn(0f, 1f)
        }
    }

    internal fun renderColorSceneGlyphLineMask(
        drawable: Drawable,
        activeAreaMask: FloatArray?,
        sceneShape: SceneShape,
        useIsolatedForeground: Boolean = false,
    ): FloatArray {
        val edgeSize = ExtractionTuning.SCENE_EDGE_SIZE
        val bmp = if (drawable is AdaptiveIconDrawable) {
            val fgLayer = drawable.foreground
            if (useIsolatedForeground && fgLayer != null) {
                IconStyleRenderer.renderAdaptiveLayerToBitmap(fgLayer, edgeSize)
            } else {
                IconStyleRenderer.renderUnmaskedAdaptiveIcon(drawable, edgeSize)
            }
        } else {
            IconStyleRenderer.renderDrawableToBitmap(drawable, edgeSize)
        }
        val pixels = IntArray(edgeSize * edgeSize)
        try {
            bmp.getPixels(pixels, 0, edgeSize, 0, 0, edgeSize, edgeSize)
        } finally {
            bmp.recycle()
        }
        val activeSmall = activeAreaMask?.let { IconMaskMath.downsampleMaskBilinear(it, ExtractionTuning.SAMPLE_SIZE, edgeSize) }
        val (dEdgeSmall, _) = computeColorSceneGlyphLineDistanceField(
            pixels = pixels,
            w = edgeSize,
            h = edgeSize,
            activeAreaMask = activeSmall,
            sceneShape = sceneShape,
        )
        // SDF upsampling from 256 -> 512 preserves macro edge contours while rendering vector-smooth 512px curves
        val upscaled = IconMaskMath.upsampleMaskBilinear(dEdgeSmall, edgeSize, ExtractionTuning.SAMPLE_SIZE)
        val scale = ExtractionTuning.SAMPLE_SIZE.toFloat() / edgeSize
        for (i in upscaled.indices) {
            upscaled[i] *= scale
        }
        val dEdge512 = IconMaskMath.smoothTent3x3(upscaled, ExtractionTuning.SAMPLE_SIZE, ExtractionTuning.SAMPLE_SIZE)
        val lineRadius512 = ExtractionTuning.SAMPLE_SIZE * 0.0052f
        val aa512 = 1.15f
        return FloatArray(ExtractionTuning.SAMPLE_SIZE * ExtractionTuning.SAMPLE_SIZE) { i ->
            IconMaskMath.smoothstep(lineRadius512 + aa512, lineRadius512 - aa512, dEdge512[i])
        }
    }

    internal fun computeColorSceneGlyphLinesFromPixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        activeAreaMask: FloatArray? = null,
        sceneShape: SceneShape = SceneShape.CIRCLE,
    ): FloatArray {
        val count = w * h
        if (w <= 6 || h <= 6 || pixels.size < count) return FloatArray(count)
        val (dEdge, lineRadius) = computeColorSceneGlyphLineDistanceField(
            pixels = pixels,
            w = w,
            h = h,
            activeAreaMask = activeAreaMask,
            sceneShape = sceneShape,
        )
        val aa = (min(w, h) / 256f * 0.85f).coerceIn(0.65f, 1.25f)
        return FloatArray(count) { i ->
            IconMaskMath.smoothstep(lineRadius + aa, lineRadius - aa, dEdge[i])
        }
    }

    internal fun computeColorSceneGlyphLineDistanceField(
        pixels: IntArray,
        w: Int,
        h: Int,
        activeAreaMask: FloatArray?,
        sceneShape: SceneShape,
    ): Pair<FloatArray, Float> {
        val count = w * h
        val infDist = FloatArray(count) { (w + h).toFloat() }
        val fallbackRadius = (min(w, h) * 0.0062f).coerceIn(1.50f, 3.10f)
        if (w <= 6 || h <= 6 || pixels.size < count) return infDist to fallbackRadius

        var rCur = FloatArray(count)
        var gCur = FloatArray(count)
        var bCur = FloatArray(count)
        var rTmp = FloatArray(count)
        var gTmp = FloatArray(count)
        var bTmp = FloatArray(count)
        val alpha = FloatArray(count)
        for (i in 0 until count) {
            val c = pixels[i]
            alpha[i] = ((c ushr 24) and 0xFF) / 255f
            rCur[i] = ((c ushr 16) and 0xFF) / 255f
            gCur[i] = ((c ushr 8) and 0xFF) / 255f
            bCur[i] = (c and 0xFF) / 255f
        }
        val active = activeAreaMask ?: alpha

        var aMinX = w
        var aMinY = h
        var aMaxX = -1
        var aMaxY = -1
        var activeCount = 0
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (active[rowOff + x] > 0.35f) {
                    activeCount++
                    if (x < aMinX) aMinX = x
                    if (x > aMaxX) aMaxX = x
                    if (y < aMinY) aMinY = y
                    if (y > aMaxY) aMaxY = y
                }
            }
        }
        if (activeCount < 16 || aMaxX < aMinX || aMaxY < aMinY) return infDist to fallbackRadius

        // Flatten smooth 3D shading into crisp 2D regions before edge extraction when applicable;
        // otherwise keep 4 bilateral passes for subtle flat graphics and line art.
        if (Icon2dFlattener.isSmoothlyShaded3dScene(pixels, w, h, active)) {
            val rawLum = FloatArray(count) { i ->
                0.299f * rCur[i] + 0.587f * gCur[i] + 0.114f * bCur[i]
            }
            val flat = Icon2dFlattener.flatten3dTo2d(pixels, w, h, active, maxClusters = 4)
            for (y in 1 until h - 1) {
                val rowOff = y * w
                for (x in 1 until w - 1) {
                    val i = rowOff + x
                    val fc = flat.flatPixels[i]
                    if (((fc ushr 24) and 0xFF) <= 10 || active[i] <= 0.15f) continue
                    val fr = ((fc ushr 16) and 0xFF) / 255f
                    val fg = ((fc ushr 8) and 0xFF) / 255f
                    val fb = (fc and 0xFF) / 255f
                    val flatLum = 0.299f * fr + 0.587f * fg + 0.114f * fb

                    var rawNbDiff = 0f
                    var flatNbDiff = 0f
                    val centerRawLum = rawLum[i]
                    for (dy in -1..1) {
                        val nbRow = (y + dy) * w
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val ni = nbRow + x + dx
                            if (active[ni] <= 0.15f) continue
                            val dRaw = abs(centerRawLum - rawLum[ni])
                            if (dRaw > rawNbDiff) rawNbDiff = dRaw
                            val nfc = flat.flatPixels[ni]
                            val nfl = 0.299f * (((nfc ushr 16) and 0xFF) / 255f) +
                                0.587f * (((nfc ushr 8) and 0xFF) / 255f) +
                                0.114f * ((nfc and 0xFF) / 255f)
                            val dFlat = abs(flatLum - nfl)
                            if (dFlat > flatNbDiff) flatNbDiff = dFlat
                        }
                    }
                    if (rawNbDiff > 0.30f && flatNbDiff < rawNbDiff * 0.45f) {
                        rCur[i] = fr * 0.35f + rCur[i] * 0.65f
                        gCur[i] = fg * 0.35f + gCur[i] * 0.65f
                        bCur[i] = fb * 0.35f + bCur[i] * 0.65f
                    } else {
                        rCur[i] = fr
                        gCur[i] = fg
                        bCur[i] = fb
                    }
                }
            }
        }
        val bilateralPasses = if (Icon2dFlattener.isSmoothlyShaded3dScene(pixels, w, h, active)) 1 else 4
        // Edge-preserving 3x3 bilateral smoothing flattens micro-textures while keeping bold boundaries crisp
        repeat(bilateralPasses) {
            rCur.copyInto(rTmp)
            gCur.copyInto(gTmp)
            bCur.copyInto(bTmp)
            for (y in 1 until h - 1) {
                val rowOff = y * w
                for (x in 1 until w - 1) {
                    val i = rowOff + x
                    if (active[i] <= 0.15f) continue
                    val rc = rCur[i]
                    val gc = gCur[i]
                    val bc = bCur[i]
                    var rSum = 0f
                    var gSum = 0f
                    var bSum = 0f
                    var wSum = 0f
                    for (dy in -1..1) {
                        val nbRow = (y + dy) * w
                        for (dx in -1..1) {
                            val ni = nbRow + x + dx
                            if (active[ni] <= 0.15f) continue
                            val diffL1 = abs(rCur[ni] - rc) + abs(gCur[ni] - gc) + abs(bCur[ni] - bc)
                            val wt = if (diffL1 > 0.22f) 0.08f else 1.0f
                            rSum += rCur[ni] * wt
                            gSum += gCur[ni] * wt
                            bSum += bCur[ni] * wt
                            wSum += wt
                        }
                    }
                    if (wSum > 0f) {
                        rTmp[i] = rSum / wSum
                        gTmp[i] = gSum / wSum
                        bTmp[i] = bSum / wSum
                    }
                }
            }
            val sr = rCur; rCur = rTmp; rTmp = sr
            val sg = gCur; gCur = gTmp; gTmp = sg
            val sb = bCur; bCur = bTmp; bTmp = sb
        }

        // Luminance + boosted opponent-chroma Scharr gradients with perceptual sqrt compression
        val lumBuf = FloatArray(count)
        val c1Buf = FloatArray(count)
        val c2Buf = FloatArray(count)
        for (i in 0 until count) {
            val rr = rCur[i]
            val gg = gCur[i]
            val bb = bCur[i]
            lumBuf[i] = 0.299f * rr + 0.587f * gg + 0.114f * bb
            c1Buf[i] = (rr - gg) * 1.20f
            c2Buf[i] = (bb - 0.5f * (rr + gg)) * 1.20f
        }

        val cornerCount = (if (active[0] > 0.35f) 1 else 0) +
            (if (active[w - 1] > 0.35f) 1 else 0) +
            (if (active[(h - 1) * w] > 0.35f) 1 else 0) +
            (if (active[count - 1] > 0.35f) 1 else 0)
        val isFullBleedScene = cornerCount >= 3

        val mag = FloatArray(count)
        val gxArr = FloatArray(count)
        val gyArr = FloatArray(count)

        fun channelScharr(arr: FloatArray, x: Int, y: Int): Pair<Float, Float> {
            val tl = arr[(y - 1) * w + (x - 1)]
            val t = arr[(y - 1) * w + x]
            val tr = arr[(y - 1) * w + (x + 1)]
            val l = arr[y * w + (x - 1)]
            val r = arr[y * w + (x + 1)]
            val bl = arr[(y + 1) * w + (x - 1)]
            val b = arr[(y + 1) * w + x]
            val br = arr[(y + 1) * w + (x + 1)]
            val gx = -3f * tl - 10f * l - 3f * bl + 3f * tr + 10f * r + 3f * br
            val gy = -3f * tl - 10f * t - 3f * tr + 3f * bl + 10f * b + 3f * br
            return gx to gy
        }

        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                val (gxl, gyl) = channelScharr(lumBuf, x, y)
                val (gx1, gy1) = channelScharr(c1Buf, x, y)
                val (gx2, gy2) = channelScharr(c2Buf, x, y)
                val ml = gxl * gxl + gyl * gyl
                val m1 = gx1 * gx1 + gy1 * gy1
                val m2 = gx2 * gx2 + gy2 * gy2
                var bestSq = ml
                var bestGx = gxl
                var bestGy = gyl
                if (m1 > bestSq) {
                    bestSq = m1; bestGx = gx1; bestGy = gy1
                }
                if (m2 > bestSq) {
                    bestSq = m2; bestGx = gx2; bestGy = gy2
                }
                val rawM = sqrt(bestSq)
                mag[idx] = sqrt(rawM)
                gxArr[idx] = bestGx
                gyArr[idx] = bestGy
            }
        }

        // Alpha-channel Scharr for shaped/transparent-corner icons, guarding against dark comic outer halos
        if (!isFullBleedScene) {
            for (y in 1 until h - 1) {
                val rowOff = y * w
                for (x in 1 until w - 1) {
                    val idx = rowOff + x
                    val (gxa, gya) = channelScharr(alpha, x, y)
                    val sGxa = gxa * 1.15f
                    val sGya = gya * 1.15f
                    val aSq = sGxa * sGxa + sGya * sGya
                    if (aSq < 4f) continue
                    val curMag = mag[idx]
                    val curSq = curMag * curMag * curMag * curMag

                    val gn = kotlin.math.hypot(gxa, gya)
                    var suppressComicHalo = false
                    if (gn >= 1e-4f) {
                        val ux = gxa / gn
                        val uy = gya / gn
                        val ix2 = (x + ux * 2f).roundToInt().coerceIn(0, w - 1)
                        val iy2 = (y + uy * 2f).roundToInt().coerceIn(0, h - 1)
                        val lum2 = lumBuf[iy2 * w + ix2]
                        if (lum2 < 0.24f) {
                            var step = 4
                            while (step <= 12) {
                                val ixs = (x + ux * step).roundToInt().coerceIn(0, w - 1)
                                val iys = (y + uy * step).roundToInt().coerceIn(0, h - 1)
                                val sIdx = iys * w + ixs
                                if (active[sIdx] > 0.5f && (lumBuf[sIdx] - lum2 > 0.18f || mag[sIdx] > 1.8f)) {
                                    suppressComicHalo = true
                                    break
                                }
                                step += 2
                            }
                        }
                    }
                    if (suppressComicHalo) {
                        mag[idx] = 0f
                        gxArr[idx] = 0f
                        gyArr[idx] = 0f
                    } else if (aSq > curSq) {
                        mag[idx] = sqrt(sqrt(aSq))
                        gxArr[idx] = sGxa
                        gyArr[idx] = sGya
                    }
                }
            }
        }

        val boxW = (aMaxX - aMinX + 1).coerceAtLeast(1)
        val boxH = (aMaxY - aMinY + 1).coerceAtLeast(1)
        val rimTrim = if (isFullBleedScene) {
            max(4, (min(boxW, boxH) * 0.036f).roundToInt())
        } else {
            1
        }
        val cropRim = 4
        var cropLeft = false
        var cropRight = false
        var cropTop = false
        var cropBottom = false
        if (!isFullBleedScene) {
            if (aMinX <= (w * 0.09f).roundToInt()) {
                var hits = 0
                for (yy in aMinY..aMaxY) {
                    val base = yy * w + aMinX
                    if (active[base] > 0.35f ||
                        (aMinX + 1 < w && active[base + 1] > 0.35f) ||
                        (aMinX + 2 < w && active[base + 2] > 0.35f)
                    ) {
                        hits++
                    }
                }
                cropLeft = hits > boxH * 0.42f
            }
            if (aMaxX >= (w * 0.91f).roundToInt()) {
                var hits = 0
                for (yy in aMinY..aMaxY) {
                    val base = yy * w + aMaxX
                    if (active[base] > 0.35f ||
                        (aMaxX - 1 >= 0 && active[base - 1] > 0.35f) ||
                        (aMaxX - 2 >= 0 && active[base - 2] > 0.35f)
                    ) {
                        hits++
                    }
                }
                cropRight = hits > boxH * 0.42f
            }
            if (aMinY <= (h * 0.09f).roundToInt()) {
                var hits = 0
                for (xx in aMinX..aMaxX) {
                    if (active[aMinY * w + xx] > 0.35f ||
                        (aMinY + 1 < h && active[(aMinY + 1) * w + xx] > 0.35f) ||
                        (aMinY + 2 < h && active[(aMinY + 2) * w + xx] > 0.35f)
                    ) {
                        hits++
                    }
                }
                cropTop = hits > boxW * 0.42f
            }
            if (aMaxY >= (h * 0.91f).roundToInt()) {
                var hits = 0
                for (xx in aMinX..aMaxX) {
                    if (active[aMaxY * w + xx] > 0.35f ||
                        (aMaxY - 1 >= 0 && active[(aMaxY - 1) * w + xx] > 0.35f) ||
                        (aMaxY - 2 >= 0 && active[(aMaxY - 2) * w + xx] > 0.35f)
                    ) {
                        hits++
                    }
                }
                cropBottom = hits > boxW * 0.42f
            }
        }
        val cxBox = (aMinX + aMaxX) * 0.5f
        val cyBox = (aMinY + aMaxY) * 0.5f
        val halfBox = min(boxW, boxH) * 0.5f
        val circleClipR = halfBox * 0.945f
        val clipCircleRim = isFullBleedScene && sceneShape == SceneShape.CIRCLE

        val nms = FloatArray(count)
        val nmsHist = IntArray(512)
        var nmsCount = 0
        for (y in 2 until h - 2) {
            if (isFullBleedScene && (y < aMinY + rimTrim || y > aMaxY - rimTrim)) continue
            if ((cropTop && y < aMinY + cropRim) || (cropBottom && y > aMaxY - cropRim)) continue
            val rowOff = y * w
            for (x in 2 until w - 2) {
                if (isFullBleedScene && (x < aMinX + rimTrim || x > aMaxX - rimTrim)) continue
                if ((cropLeft && x < aMinX + cropRim) || (cropRight && x > aMaxX - cropRim)) continue
                val idx = rowOff + x
                if (isFullBleedScene) {
                    if (active[idx - 2] <= 0.35f || active[idx + 2] <= 0.35f ||
                        active[idx - 2 * w] <= 0.35f || active[idx + 2 * w] <= 0.35f
                    ) {
                        continue
                    }
                } else {
                    if (active[idx] <= 0.15f &&
                        active[idx - 1] <= 0.15f && active[idx + 1] <= 0.15f &&
                        active[idx - w] <= 0.15f && active[idx + w] <= 0.15f
                    ) {
                        continue
                    }
                }
                val rDist = kotlin.math.hypot(x - cxBox, y - cyBox)
                if (clipCircleRim && rDist > circleClipR) continue

                val m = mag[idx]
                if (m <= 0.68f) continue
                val ax = abs(gxArr[idx])
                val ay = abs(gyArr[idx])
                val (m1, m2) = when {
                    ax > ay * 2.414f -> mag[idx - 1] to mag[idx + 1]
                    ay > ax * 2.414f -> mag[idx - w] to mag[idx + w]
                    (gxArr[idx] * gyArr[idx]) > 0f -> mag[idx - w - 1] to mag[idx + w + 1]
                    else -> mag[idx - w + 1] to mag[idx + w - 1]
                }
                if (m >= m1 && m >= m2) {
                    val rNorm = (rDist / max(1f, halfBox)).coerceIn(0f, 1.414f)
                    val focalWeight = if (rNorm <= 0.82f) {
                        1.0f
                    } else {
                        1.0f - ((rNorm - 0.82f) / 0.14f).coerceIn(0f, 1f) * 0.10f
                    }
                    val weightedM = m * focalWeight
                    nms[idx] = weightedM
                    val bin = ((weightedM / 4.5f) * 511f).roundToInt().coerceIn(0, 511)
                    nmsHist[bin]++
                    nmsCount++
                }
            }
        }

        val minCompSize = max(16, min(w, h) / 16)
        val lineRadius = (min(w, h) * 0.0062f).coerceIn(1.50f, 3.10f)
        val safeHalfBox = max(1f, halfBox)
        val covDenom = max(activeCount, (count * 0.80f).roundToInt()).toFloat()
        val maxEdgeCov = 0.185f
        val allCompPixels = IntArray(count)
        val compStarts = IntArray(count / 8 + 16)
        val compLens = IntArray(compStarts.size)
        val compSaliencies = FloatArray(compStarts.size)
        val queue = IntArray(count)
        val compBuf = IntArray(count)
        val visited = BooleanArray(count)
        val strong = BooleanArray(count)
        val weak = BooleanArray(count)

        fun buildPrunedEdgeDistance(highThresh: Float): Pair<FloatArray, Float> {
            val lowThresh = highThresh * 0.45f
            for (i in 0 until count) {
                val v = nms[i]
                strong[i] = v >= highThresh
                weak[i] = v >= lowThresh && v < highThresh
                visited[i] = false
            }

            var compCount = 0
            var totalPacked = 0
            for (start in 0 until count) {
                if (!strong[start] || visited[start]) continue
                var head = 0
                var tail = 0
                var cLen = 0
                var strengthSum = 0f
                var rSum = 0f
                visited[start] = true
                queue[tail++] = start
                while (head < tail) {
                    val cur = queue[head++]
                    compBuf[cLen++] = cur
                    strengthSum += nms[cur]
                    val cx = cur % w
                    val cy = cur / w
                    rSum += kotlin.math.hypot(cx - cxBox, cy - cyBox)
                    for (dy in -1..1) {
                        val ny = cy + dy
                        if (ny !in 1 until h - 1) continue
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = cx + dx
                            if (nx !in 1 until w - 1) continue
                            val nb = ny * w + nx
                            if (!visited[nb] && (strong[nb] || weak[nb])) {
                                visited[nb] = true
                                queue[tail++] = nb
                            }
                        }
                    }
                }
                val meanStrength = strengthSum / max(1, cLen)
                val avgRNorm = (rSum / max(1, cLen)) / safeHalfBox
                val keepComp = cLen >= minCompSize ||
                    (cLen >= 7 && avgRNorm <= 0.65f && meanStrength >= highThresh * 1.12f) ||
                    (cLen >= 10 && meanStrength >= highThresh * 1.35f)
                if (keepComp && compCount < compStarts.size && totalPacked + cLen <= allCompPixels.size) {
                    val lenFactor = min(cLen, 110).toFloat().pow(0.35f)
                    val centerFactor = if (avgRNorm <= 0.65f) {
                        1.55f
                    } else {
                        (1.55f - ((avgRNorm - 0.65f) / 0.35f) * 1.30f).coerceAtLeast(0.25f)
                    }
                    val saliency = lenFactor * meanStrength * meanStrength * centerFactor
                    compStarts[compCount] = totalPacked
                    compLens[compCount] = cLen
                    compSaliencies[compCount] = saliency
                    compBuf.copyInto(allCompPixels, destinationOffset = totalPacked, startIndex = 0, endIndex = cLen)
                    totalPacked += cLen
                    compCount++
                }
            }

            val seedMask = BooleanArray(count)
            if (compCount == 0) {
                return IconMaskMath.exactEuclideanDistanceTransform(seeds = seedMask, w = w, h = h) to 0f
            }

            for (c in 0 until compCount) {
                val start = compStarts[c]
                val end = start + compLens[c]
                for (p in start until end) seedMask[allCompPixels[p]] = true
            }
            var bestD = IconMaskMath.exactEuclideanDistanceTransform(seeds = seedMask, w = w, h = h)
            var bestCov = bestD.count { it <= lineRadius }.toFloat() / covDenom
            if (bestCov <= maxEdgeCov || compCount == 1) {
                return bestD to bestCov
            }

            // Sort component indices descending by saliency so clutter drops first while bold main & central facial contours survive
            val order = Array(compCount) { it }
            order.sortWith { a, b -> compSaliencies[b].compareTo(compSaliencies[a]) }

            var lo = 1
            var hi = compCount - 1
            var bestK = 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                seedMask.fill(false)
                for (oIdx in 0 until mid) {
                    val cid = order[oIdx]
                    val start = compStarts[cid]
                    val end = start + compLens[cid]
                    for (p in start until end) seedMask[allCompPixels[p]] = true
                }
                val dCand = IconMaskMath.exactEuclideanDistanceTransform(seeds = seedMask, w = w, h = h)
                val covCand = dCand.count { it <= lineRadius }.toFloat() / covDenom
                if (covCand <= maxEdgeCov) {
                    bestK = mid
                    bestD = dCand
                    bestCov = covCand
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }

            if (bestCov > maxEdgeCov) {
                seedMask.fill(false)
                val topId = order[0]
                for (p in compStarts[topId] until compStarts[topId] + compLens[topId]) {
                    seedMask[allCompPixels[p]] = true
                }
                bestD = IconMaskMath.exactEuclideanDistanceTransform(seeds = seedMask, w = w, h = h)
                bestCov = bestD.count { it <= lineRadius }.toFloat() / covDenom
            }
            return bestD to bestCov
        }

        val scaleRef = if (nmsCount >= 16) {
            ((IconMaskMath.percentileFromHist(nmsHist, nmsCount, 0.85f) / 511f) * 4.5f).coerceIn(1.30f, 2.75f)
        } else {
            2.0f
        }
        var highThresh = max(0.88f, scaleRef * 0.40f)
        var (dEdge, cov) = buildPrunedEdgeDistance(highThresh)

        // Safety fallback if even top-1 mega-component (e.g. fused checkerboard texture) exceeds coverage cap
        var safetyStep = 0
        while (safetyStep < 5 && cov > maxEdgeCov) {
            highThresh *= 1.18f
            val res = buildPrunedEdgeDistance(highThresh)
            dEdge = res.first
            cov = res.second
            safetyStep++
        }

        if (cov < 0.030f && nmsCount >= 32) {
            val (relaxedD, relaxedCov) = buildPrunedEdgeDistance(highThresh * 0.78f)
            if (relaxedCov <= maxEdgeCov && relaxedCov > cov) {
                dEdge = relaxedD
            }
        }

        return IconMaskMath.smoothTent3x3(dEdge, w, h) to lineRadius
    }

    internal fun computeChromaAwareSceneToneMask(
        drawable: Drawable,
        baseMask: FloatArray,
        activeAreaMask: FloatArray?,
        invert: Boolean,
        useIsolatedForeground: Boolean = false,
    ): FloatArray {
        val smallSize = 192
        val bmp = if (drawable is AdaptiveIconDrawable) {
            val fgLayer = drawable.foreground
            if (useIsolatedForeground && fgLayer != null) {
                IconStyleRenderer.renderAdaptiveLayerToBitmap(fgLayer, smallSize)
            } else {
                IconStyleRenderer.renderUnmaskedAdaptiveIcon(drawable, smallSize)
            }
        } else {
            IconStyleRenderer.renderDrawableToBitmap(drawable, smallSize)
        }
        val pixels = IntArray(smallSize * smallSize)
        try {
            bmp.getPixels(pixels, 0, smallSize, 0, 0, smallSize, smallSize)
        } finally {
            bmp.recycle()
        }
        val activeSmall = activeAreaMask?.let { IconMaskMath.downsampleMaskBilinear(it, ExtractionTuning.SAMPLE_SIZE, smallSize) }
        if (Icon2dFlattener.isSmoothlyShaded3dScene(pixels, smallSize, smallSize, activeSmall)) {
            val flat = Icon2dFlattener.flatten3dTo2d(pixels, smallSize, smallSize, activeSmall, maxClusters = 6)
            val toneSmall = FloatArray(pixels.size) { i ->
                val a = ((pixels[i] ushr 24) and 0xFF) / 255f
                val area = activeSmall?.get(i) ?: a
                if (area <= 0.15f) {
                    0f
                } else {
                    val v = flat.flatToneMask[i]
                    if (invert) (1f - v).coerceIn(0f, 1f) else v
                }
            }
            val upsampled = IconMaskMath.upsampleMaskBilinear(toneSmall, smallSize, ExtractionTuning.SAMPLE_SIZE)
            return FloatArray(baseMask.size) { i ->
                val area = activeAreaMask?.get(i) ?: if (baseMask[i] > 0.02f) 1f else 0f
                if (area <= 0.01f) 0f else (upsampled[i] * area).coerceIn(0f, 1f)
            }
        }
        val toneSmall = FloatArray(pixels.size)
        val isActivePx = BooleanArray(pixels.size)
        val hist = IntArray(256)
        var activeCount = 0
        var outerSum = 0f
        var outerCnt = 0
        var innerSum = 0f
        var innerCnt = 0
        var minActiveY = smallSize
        var maxActiveY = -1
        val half = smallSize * 0.5f

        for (y in 0 until smallSize) {
            val dy = y + 0.5f - half
            val rowOff = y * smallSize
            for (x in 0 until smallSize) {
                val i = rowOff + x
                val a = ((pixels[i] ushr 24) and 0xFF) / 255f
                val area = activeSmall?.get(i) ?: a
                if (area <= 0.15f) continue
                val r = ((pixels[i] ushr 16) and 0xFF) / 255f
                val g = ((pixels[i] ushr 8) and 0xFF) / 255f
                val b = (pixels[i] and 0xFF) / 255f
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                val blueRescue = max(0f, b - max(r, g)) * (1f - luma) * 0.35f
                val visual = (luma + blueRescue).coerceIn(0f, 1f)
                toneSmall[i] = visual
                if (area > 0.45f) {
                    isActivePx[i] = true
                    hist[(visual * 255f).roundToInt().coerceIn(0, 255)]++
                    activeCount++
                    if (y < minActiveY) minActiveY = y
                    if (y > maxActiveY) maxActiveY = y
                    val dx = x + 0.5f - half
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist > half * 0.72f) {
                        outerSum += visual
                        outerCnt++
                    } else if (dist < half * 0.50f) {
                        innerSum += visual
                        innerCnt++
                    }
                }
            }
        }
        if (activeCount < 16 || maxActiveY < minActiveY) return baseMask

        var upperSum = 0f
        var upperCnt = 0
        val upperLimitY = minActiveY + ((maxActiveY - minActiveY + 1) * 0.35f).roundToInt()
        for (y in minActiveY..min(maxActiveY, upperLimitY)) {
            val rowOff = y * smallSize
            for (x in 0 until smallSize) {
                val i = rowOff + x
                if (isActivePx[i]) {
                    upperSum += toneSmall[i]
                    upperCnt++
                }
            }
        }

        val pLow = IconMaskMath.percentileUnitFromHist256(hist, activeCount, 0.10f)
        val pHigh = IconMaskMath.percentileUnitFromHist256(hist, activeCount, 0.92f)
        val span = max(0.14f, pHigh - pLow)
        val outerMean = if (outerCnt > 0) outerSum / outerCnt else 0f
        val innerMean = if (innerCnt > 0) innerSum / innerCnt else 0f
        val upperMean = if (upperCnt > 0) upperSum / upperCnt else 0f
        val autoInvert = !invert && innerCnt >= 16 && (
            (outerCnt >= 16 && (
                (outerMean > 0.58f && outerMean > innerMean + 0.08f) ||
                    (outerMean > 0.74f && outerMean > innerMean + 0.035f)
                )) ||
                (upperCnt >= 16 && upperMean > 0.68f && upperMean > innerMean + 0.14f)
            )
        val effectiveInvert = invert != autoInvert

        val normTone = FloatArray(pixels.size)
        for (i in pixels.indices) {
            val norm = ((toneSmall[i] - pLow) / span).coerceIn(0f, 1f)
            normTone[i] = if (effectiveInvert) 1f - norm else norm
        }

        // Crisp local contrast + color-edge saliency boost so foreground characters stand out sharply
        for (y in 2 until smallSize - 2) {
            val rowOff = y * smallSize
            for (x in 2 until smallSize - 2) {
                val i = rowOff + x
                if (!isActivePx[i]) continue
                var nbSum = 0f
                var nbCnt = 0
                for (dy in -2..2) {
                    val nbRow = (y + dy) * smallSize
                    for (dx in -2..2) {
                        val ni = nbRow + x + dx
                        if (isActivePx[ni]) {
                            nbSum += normTone[ni]
                            nbCnt++
                        }
                    }
                }
                val localAvg = if (nbCnt > 0) nbSum / nbCnt else normTone[i]
                val edge = max(
                    abs(normTone[i + 1] - normTone[i - 1]),
                    abs(normTone[i + smallSize] - normTone[i - smallSize]),
                )
                val localContrast = (normTone[i] - localAvg) * 0.28f
                toneSmall[i] = (normTone[i] + localContrast + edge * 0.32f).coerceIn(0f, 1f)
            }
        }

        val upsampled = IconMaskMath.upsampleMaskBilinear(toneSmall, smallSize, ExtractionTuning.SAMPLE_SIZE)
        val out = FloatArray(baseMask.size)
        for (i in baseMask.indices) {
            val area = activeAreaMask?.get(i) ?: if (baseMask[i] > 0.02f) 1f else 0f
            if (area <= 0.01f) continue
            out[i] = if (autoInvert) upsampled[i] * area else max(baseMask[i], upsampled[i] * 0.94f) * area
        }
        return out
    }
}
