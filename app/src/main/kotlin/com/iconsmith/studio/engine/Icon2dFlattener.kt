package com.iconsmith.studio.engine

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class Flattened2dScene(
    val width: Int,
    val height: Int,
    val flatPixels: IntArray,
    val labels: IntArray,
    val paletteRgb: IntArray,
    val isBackgroundCluster: BooleanArray,
    val flatToneMask: FloatArray,
)

/**
 * Converts smoothly shaded 3D, glossy, or gradient-heavy icon scenes into clean flat-2D
 * cel-shaded regions with separated perimeter background and crisp interior boundaries.
 */
internal object Icon2dFlattener {

    private const val KMEANS_ITERATIONS = 8
    private const val CENTROID_MERGE_DIST = 0.085f
    private const val SEED_EARLY_STOP_DIST_SQ = 0.012f

    /**
     * Detects smoothly shaded 3D/gradient artwork on opaque/active regions so flat 2-color
     * or subtle flat vector graphics can keep their exact unmerged tones.
     */
    fun isSmoothlyShaded3dScene(
        pixels: IntArray,
        w: Int,
        h: Int,
        activeMask: FloatArray? = null,
    ): Boolean {
        if (w <= 4 || h <= 4 || pixels.size < w * h) return false
        val gridW = min(64, w)
        val gridH = min(64, h)
        val sampleCount = gridW * gridH
        val samplePixels = IntArray(sampleCount)
        val sampleActive = BooleanArray(sampleCount)
        val buckets = IntArray(512)
        var nonEmptyBuckets = 0

        for (sy in 0 until gridH) {
            val srcY = ((sy * h) / gridH).coerceIn(0, h - 1)
            val srcRow = srcY * w
            val dstRow = sy * gridW
            for (sx in 0 until gridW) {
                val srcX = ((sx * w) / gridW).coerceIn(0, w - 1)
                val srcIdx = srcRow + srcX
                val dstIdx = dstRow + sx
                val c = pixels[srcIdx]
                samplePixels[dstIdx] = c
                val a = (c ushr 24) and 0xFF
                val maskOk = activeMask == null || activeMask[srcIdx] > 0.35f
                if (a > 110 && maskOk) {
                    sampleActive[dstIdx] = true
                    val rBin = ((c ushr 16) and 0xFF) ushr 5
                    val gBin = ((c ushr 8) and 0xFF) ushr 5
                    val bBin = (c and 0xFF) ushr 5
                    val key = (rBin shl 6) or (gBin shl 3) or bBin
                    if (buckets[key] == 0) nonEmptyBuckets++
                    buckets[key]++
                }
            }
        }

        if (nonEmptyBuckets <= 12) return false
        if (nonEmptyBuckets > 20) return true

        var smoothPairs = 0
        var activePairs = 0
        for (sy in 0 until gridH - 1) {
            val rowOff = sy * gridW
            val nextRowOff = (sy + 1) * gridW
            for (sx in 0 until gridW - 1) {
                val idx = rowOff + sx
                if (!sampleActive[idx]) continue
                val c = samplePixels[idx]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val rIdx = idx + 1
                if (sampleActive[rIdx]) {
                    val cr = samplePixels[rIdx]
                    val d1 = abs(r - ((cr ushr 16) and 0xFF)) +
                        abs(g - ((cr ushr 8) and 0xFF)) +
                        abs(b - (cr and 0xFF))
                    activePairs++
                    if (d1 in 6..48) smoothPairs++
                }
                val dIdx = nextRowOff + sx
                if (sampleActive[dIdx]) {
                    val cd = samplePixels[dIdx]
                    val d1 = abs(r - ((cd ushr 16) and 0xFF)) +
                        abs(g - ((cd ushr 8) and 0xFF)) +
                        abs(b - (cd and 0xFF))
                    activePairs++
                    if (d1 in 6..48) smoothPairs++
                }
            }
        }
        val smoothRampRatio = if (activePairs > 0) smoothPairs.toFloat() / activePairs else 0f
        return smoothRampRatio > 0.18f
    }

    /**
     * Flattens shaded 3D pixels in [pixels] via 2-pass integral-image Kuwahara filtering,
     * deterministic perceptual K-Means clustering, 3x3 majority despeckling, and perimeter
     * background identification.
     */
    fun flatten3dTo2d(
        pixels: IntArray,
        w: Int,
        h: Int,
        activeMask: FloatArray? = null,
        maxClusters: Int = 6,
    ): Flattened2dScene {
        val count = if (w > 0 && h > 0) w * h else 0
        if (w <= 4 || h <= 4 || pixels.size < count) {
            return Flattened2dScene(
                width = max(0, w),
                height = max(0, h),
                flatPixels = IntArray(pixels.size),
                labels = IntArray(pixels.size) { -1 },
                paletteRgb = IntArray(0),
                isBackgroundCluster = BooleanArray(0),
                flatToneMask = FloatArray(pixels.size),
            )
        }

        val isActive = BooleanArray(count)
        val alphaArr = IntArray(count)
        val rWork = FloatArray(count)
        val gWork = FloatArray(count)
        val bWork = FloatArray(count)
        var activeCount = 0

        for (i in 0 until count) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            alphaArr[i] = a
            val maskOk = activeMask == null || activeMask[i] > 0.20f
            if (a > 40 && maskOk) {
                isActive[i] = true
                activeCount++
                rWork[i] = ((c ushr 16) and 0xFF) / 255f
                gWork[i] = ((c ushr 8) and 0xFF) / 255f
                bWork[i] = (c and 0xFF) / 255f
            }
        }

        if (activeCount == 0) {
            return Flattened2dScene(
                width = w,
                height = h,
                flatPixels = IntArray(count),
                labels = IntArray(count) { -1 },
                paletteRgb = IntArray(0),
                isBackgroundCluster = BooleanArray(0),
                flatToneMask = FloatArray(count),
            )
        }

        // Stage A: 2-pass O(w*h) integral-image Kuwahara filter
        val minDim = min(w, h)
        val r1 = max(1, (minDim * 0.011f).roundToInt()).coerceIn(1, 3)
        val r2 = max(2, (minDim * 0.015f).roundToInt()).coerceIn(2, 4)

        val kuwaharaScratch = KuwaharaTables(w, h)
        val rOut = FloatArray(count)
        val gOut = FloatArray(count)
        val bOut = FloatArray(count)

        applyKuwaharaPass(rWork, gWork, bWork, isActive, w, h, r1, kuwaharaScratch, rOut, gOut, bOut)
        applyKuwaharaPass(rOut, gOut, bOut, isActive, w, h, r2, kuwaharaScratch, rWork, gWork, bWork)

        // Stage B: Deterministic perceptual K-Means clustering
        val safeMaxClusters = maxClusters.coerceIn(2, 16)
        val stride = max(1, minDim / 64)
        var sampleCap = 0
        for (y in 0 until h step stride) {
            val rowOff = y * w
            for (x in 0 until w step stride) {
                if (isActive[rowOff + x]) sampleCap++
            }
        }
        val sampleR = FloatArray(max(1, sampleCap))
        val sampleG = FloatArray(max(1, sampleCap))
        val sampleB = FloatArray(max(1, sampleCap))
        var sampleLen = 0
        for (y in 0 until h step stride) {
            val rowOff = y * w
            for (x in 0 until w step stride) {
                val i = rowOff + x
                if (isActive[i]) {
                    sampleR[sampleLen] = rWork[i]
                    sampleG[sampleLen] = gWork[i]
                    sampleB[sampleLen] = bWork[i]
                    sampleLen++
                }
            }
        }
        if (sampleLen == 0) {
            for (i in 0 until count) {
                if (isActive[i]) {
                    sampleR[0] = rWork[i]
                    sampleG[0] = gWork[i]
                    sampleB[0] = bWork[i]
                    sampleLen = 1
                    break
                }
            }
        }

        val (centroidsR, centroidsG, centroidsB, clusterCount) = computeDeterministicKMeans(
            sampleR = sampleR,
            sampleG = sampleG,
            sampleB = sampleB,
            sampleLen = sampleLen,
            maxClusters = safeMaxClusters,
        )

        val labels = IntArray(count) { -1 }
        for (i in 0 until count) {
            if (isActive[i]) {
                labels[i] = nearestCentroid(
                    rWork[i],
                    gWork[i],
                    bWork[i],
                    centroidsR,
                    centroidsG,
                    centroidsB,
                    clusterCount,
                )
            }
        }

        // Stage C: 2-pass 3x3 majority-mode despeckling
        val labelsTmp = labels.copyOf()
        despeckleLabelsPass(labels, labelsTmp, isActive, w, h, clusterCount)
        despeckleLabelsPass(labelsTmp, labels, isActive, w, h, clusterCount)

        val paletteRgb = IntArray(clusterCount) { c ->
            val rr = (centroidsR[c] * 255f).roundToInt().coerceIn(0, 255)
            val gg = (centroidsG[c] * 255f).roundToInt().coerceIn(0, 255)
            val bb = (centroidsB[c] * 255f).roundToInt().coerceIn(0, 255)
            (rr shl 16) or (gg shl 8) or bb
        }

        val flatPixels = IntArray(count)
        for (i in 0 until count) {
            val lbl = labels[i]
            if (lbl >= 0 && isActive[i]) {
                flatPixels[i] = (alphaArr[i] shl 24) or paletteRgb[lbl]
            }
        }

        // Stage D: Perimeter background classification & crisp 2D flatToneMask
        val (isBackgroundCluster, flatToneMask) = buildFlatToneMask(
            labels = labels,
            alphaArr = alphaArr,
            centroidsR = centroidsR,
            centroidsG = centroidsG,
            centroidsB = centroidsB,
            clusterCount = clusterCount,
            w = w,
            h = h,
        )

        return Flattened2dScene(
            width = w,
            height = h,
            flatPixels = flatPixels,
            labels = labels,
            paletteRgb = paletteRgb,
            isBackgroundCluster = isBackgroundCluster,
            flatToneMask = flatToneMask,
        )
    }

    private class KuwaharaTables(w: Int, h: Int) {
        val tw = w + 1
        val len = tw * (h + 1)
        val sumR = DoubleArray(len)
        val sumG = DoubleArray(len)
        val sumB = DoubleArray(len)
        val sumR2 = DoubleArray(len)
        val sumG2 = DoubleArray(len)
        val sumB2 = DoubleArray(len)
        val sumCnt = DoubleArray(len)
    }

    private fun applyKuwaharaPass(
        rIn: FloatArray,
        gIn: FloatArray,
        bIn: FloatArray,
        isActive: BooleanArray,
        w: Int,
        h: Int,
        radius: Int,
        t: KuwaharaTables,
        rOut: FloatArray,
        gOut: FloatArray,
        bOut: FloatArray,
    ) {
        val tw = t.tw
        val sumR = t.sumR
        val sumG = t.sumG
        val sumB = t.sumB
        val sumR2 = t.sumR2
        val sumG2 = t.sumG2
        val sumB2 = t.sumB2
        val sumCnt = t.sumCnt

        for (y in 0 until h) {
            val srcRow = y * w
            val prevSatRow = y * tw
            val curSatRow = (y + 1) * tw
            for (x in 0 until w) {
                val srcIdx = srcRow + x
                val activeVal = if (isActive[srcIdx]) 1.0 else 0.0
                val rv = if (isActive[srcIdx]) rIn[srcIdx].toDouble() else 0.0
                val gv = if (isActive[srcIdx]) gIn[srcIdx].toDouble() else 0.0
                val bv = if (isActive[srcIdx]) bIn[srcIdx].toDouble() else 0.0

                val dstIdx = curSatRow + x + 1
                val left = dstIdx - 1
                val up = prevSatRow + x + 1
                val diag = prevSatRow + x

                sumCnt[dstIdx] = activeVal + sumCnt[left] + sumCnt[up] - sumCnt[diag]
                sumR[dstIdx] = rv + sumR[left] + sumR[up] - sumR[diag]
                sumG[dstIdx] = gv + sumG[left] + sumG[up] - sumG[diag]
                sumB[dstIdx] = bv + sumB[left] + sumB[up] - sumB[diag]
                sumR2[dstIdx] = rv * rv + sumR2[left] + sumR2[up] - sumR2[diag]
                sumG2[dstIdx] = gv * gv + sumG2[left] + sumG2[up] - sumG2[diag]
                sumB2[dstIdx] = bv * bv + sumB2[left] + sumB2[up] - sumB2[diag]
            }
        }

        val wMax = w - 1
        val hMax = h - 1
        for (y in 0 until h) {
            val rowOff = y * w
            val yTop = max(0, y - radius)
            val yBot = min(hMax, y + radius)
            for (x in 0 until w) {
                val i = rowOff + x
                if (!isActive[i]) {
                    rOut[i] = 0f
                    gOut[i] = 0f
                    bOut[i] = 0f
                    continue
                }
                val xLeft = max(0, x - radius)
                val xRight = min(wMax, x + radius)

                var bestVar = Double.MAX_VALUE
                var bestR = rIn[i]
                var bestG = gIn[i]
                var bestB = bIn[i]

                for (q in 0 until 4) {
                    val qx1: Int
                    val qx2: Int
                    val qy1: Int
                    val qy2: Int
                    when (q) {
                        0 -> { qx1 = xLeft; qx2 = x; qy1 = yTop; qy2 = y }
                        1 -> { qx1 = x; qx2 = xRight; qy1 = yTop; qy2 = y }
                        2 -> { qx1 = xLeft; qx2 = x; qy1 = y; qy2 = yBot }
                        else -> { qx1 = x; qx2 = xRight; qy1 = y; qy2 = yBot }
                    }

                    val a = qy1 * tw + qx1
                    val b = qy1 * tw + qx2 + 1
                    val c = (qy2 + 1) * tw + qx1
                    val d = (qy2 + 1) * tw + qx2 + 1

                    val cnt = sumCnt[d] - sumCnt[b] - sumCnt[c] + sumCnt[a]
                    if (cnt < 1.0) continue

                    val invCnt = 1.0 / cnt
                    val mR = (sumR[d] - sumR[b] - sumR[c] + sumR[a]) * invCnt
                    val mG = (sumG[d] - sumG[b] - sumG[c] + sumG[a]) * invCnt
                    val mB = (sumB[d] - sumB[b] - sumB[c] + sumB[a]) * invCnt

                    val mR2 = (sumR2[d] - sumR2[b] - sumR2[c] + sumR2[a]) * invCnt
                    val mG2 = (sumG2[d] - sumG2[b] - sumG2[c] + sumG2[a]) * invCnt
                    val mB2 = (sumB2[d] - sumB2[b] - sumB2[c] + sumB2[a]) * invCnt

                    val vR = max(0.0, mR2 - mR * mR)
                    val vG = max(0.0, mG2 - mG * mG)
                    val vB = max(0.0, mB2 - mB * mB)
                    val totalVar = 0.30 * vR + 0.59 * vG + 0.11 * vB

                    if (totalVar < bestVar) {
                        bestVar = totalVar
                        bestR = mR.toFloat().coerceIn(0f, 1f)
                        bestG = mG.toFloat().coerceIn(0f, 1f)
                        bestB = mB.toFloat().coerceIn(0f, 1f)
                    }
                }

                rOut[i] = bestR
                gOut[i] = bestG
                bOut[i] = bestB
            }
        }
    }

    private data class KMeansResult(
        val r: FloatArray,
        val g: FloatArray,
        val b: FloatArray,
        val k: Int,
    )

    private fun perceptualDistSq(r1: Float, g1: Float, b1: Float, r2: Float, g2: Float, b2: Float): Float {
        val dr = r1 - r2
        val dg = g1 - g2
        val db = b1 - b2
        return (2f * dr * dr + 4f * dg * dg + 3f * db * db) / 9f
    }

    private fun nearestCentroid(
        r: Float,
        g: Float,
        b: Float,
        cR: FloatArray,
        cG: FloatArray,
        cB: FloatArray,
        k: Int,
    ): Int {
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (c in 0 until k) {
            val d = perceptualDistSq(r, g, b, cR[c], cG[c], cB[c])
            if (d < bestDist) {
                bestDist = d
                bestIdx = c
            }
        }
        return bestIdx
    }

    private fun computeDeterministicKMeans(
        sampleR: FloatArray,
        sampleG: FloatArray,
        sampleB: FloatArray,
        sampleLen: Int,
        maxClusters: Int,
    ): KMeansResult {
        val cR = FloatArray(maxClusters)
        val cG = FloatArray(maxClusters)
        val cB = FloatArray(maxClusters)

        // Seed 0: sample closest to median luminance
        val lums = FloatArray(sampleLen) { i ->
            0.299f * sampleR[i] + 0.587f * sampleG[i] + 0.114f * sampleB[i]
        }
        val sortedLums = lums.sortedArray()
        val medLum = sortedLums[sampleLen / 2]
        var seed0 = 0
        var bestMedDiff = Float.MAX_VALUE
        for (i in 0 until sampleLen) {
            val diff = abs(lums[i] - medLum)
            if (diff < bestMedDiff) {
                bestMedDiff = diff
                seed0 = i
            }
        }
        cR[0] = sampleR[seed0]
        cG[0] = sampleG[seed0]
        cB[0] = sampleB[seed0]
        var k = 1

        // Farthest-point seeding
        val minDistSq = FloatArray(sampleLen) { Float.MAX_VALUE }
        while (k < maxClusters) {
            val lastIdx = k - 1
            val lr = cR[lastIdx]
            val lg = cG[lastIdx]
            val lb = cB[lastIdx]
            var farthestIdx = -1
            var farthestDistSq = -1f
            for (i in 0 until sampleLen) {
                val d = perceptualDistSq(sampleR[i], sampleG[i], sampleB[i], lr, lg, lb)
                if (d < minDistSq[i]) minDistSq[i] = d
                if (minDistSq[i] > farthestDistSq) {
                    farthestDistSq = minDistSq[i]
                    farthestIdx = i
                }
            }
            if (farthestIdx < 0 || farthestDistSq < SEED_EARLY_STOP_DIST_SQ) break
            cR[k] = sampleR[farthestIdx]
            cG[k] = sampleG[farthestIdx]
            cB[k] = sampleB[farthestIdx]
            k++
        }

        // Lloyd iterations
        val assign = IntArray(sampleLen)
        val sumR = FloatArray(maxClusters)
        val sumG = FloatArray(maxClusters)
        val sumB = FloatArray(maxClusters)
        val counts = IntArray(maxClusters)

        repeat(KMEANS_ITERATIONS) {
            counts.fill(0, 0, k)
            sumR.fill(0f, 0, k)
            sumG.fill(0f, 0, k)
            sumB.fill(0f, 0, k)

            for (i in 0 until sampleLen) {
                val c = nearestCentroid(sampleR[i], sampleG[i], sampleB[i], cR, cG, cB, k)
                assign[i] = c
                counts[c]++
                sumR[c] += sampleR[i]
                sumG[c] += sampleG[i]
                sumB[c] += sampleB[i]
            }

            for (c in 0 until k) {
                if (counts[c] > 0) {
                    val inv = 1f / counts[c]
                    cR[c] = sumR[c] * inv
                    cG[c] = sumG[c] * inv
                    cB[c] = sumB[c] * inv
                }
            }
        }

        // Compact out empty clusters
        var writeIdx = 0
        for (c in 0 until k) {
            if (counts[c] > 0 || writeIdx == 0) {
                cR[writeIdx] = cR[c]
                cG[writeIdx] = cG[c]
                cB[writeIdx] = cB[c]
                counts[writeIdx] = counts[c]
                writeIdx++
            }
        }
        k = writeIdx

        // Merge pairs within CENTROID_MERGE_DIST weighted by cluster counts
        val mergeDistSqThresh = CENTROID_MERGE_DIST * CENTROID_MERGE_DIST
        while (k > 2) {
            var bestI = -1
            var bestJ = -1
            var bestD = Float.MAX_VALUE
            for (i in 0 until k) {
                for (j in i + 1 until k) {
                    val d = perceptualDistSq(cR[i], cG[i], cB[i], cR[j], cG[j], cB[j])
                    if (d < bestD) {
                        bestD = d
                        bestI = i
                        bestJ = j
                    }
                }
            }
            if (bestI < 0 || sqrt(bestD) >= CENTROID_MERGE_DIST || bestD >= mergeDistSqThresh) break

            val wI = counts[bestI].coerceAtLeast(1).toFloat()
            val wJ = counts[bestJ].coerceAtLeast(1).toFloat()
            val wSum = wI + wJ
            cR[bestI] = (cR[bestI] * wI + cR[bestJ] * wJ) / wSum
            cG[bestI] = (cG[bestI] * wI + cG[bestJ] * wJ) / wSum
            cB[bestI] = (cB[bestI] * wI + cB[bestJ] * wJ) / wSum
            counts[bestI] += counts[bestJ]

            for (m in bestJ until k - 1) {
                cR[m] = cR[m + 1]
                cG[m] = cG[m + 1]
                cB[m] = cB[m + 1]
                counts[m] = counts[m + 1]
            }
            k--
        }

        return KMeansResult(
            r = cR.copyOf(k),
            g = cG.copyOf(k),
            b = cB.copyOf(k),
            k = k,
        )
    }

    private fun despeckleLabelsPass(
        src: IntArray,
        dst: IntArray,
        isActive: BooleanArray,
        w: Int,
        h: Int,
        k: Int,
    ) {
        src.copyInto(dst)
        if (k <= 1) return
        val nbHist = IntArray(k)
        for (y in 0 until h) {
            val rowOff = y * w
            val yMin = max(0, y - 1)
            val yMax = min(h - 1, y + 1)
            for (x in 0 until w) {
                val idx = rowOff + x
                if (!isActive[idx]) continue
                val centerLbl = src[idx]
                if (centerLbl !in 0 until k) continue
                nbHist.fill(0)
                val xMin = max(0, x - 1)
                val xMax = min(w - 1, x + 1)
                for (ny in yMin..yMax) {
                    val nbRow = ny * w
                    for (nx in xMin..xMax) {
                        val ni = nbRow + nx
                        if (!isActive[ni]) continue
                        val lbl = src[ni]
                        if (lbl in 0 until k) nbHist[lbl]++
                    }
                }
                if (nbHist[centerLbl] < 3) {
                    var bestLbl = centerLbl
                    var bestCnt = -1
                    for (c in 0 until k) {
                        if (nbHist[c] > bestCnt) {
                            bestCnt = nbHist[c]
                            bestLbl = c
                        }
                    }
                    dst[idx] = bestLbl
                }
            }
        }
    }

    private fun buildFlatToneMask(
        labels: IntArray,
        alphaArr: IntArray,
        centroidsR: FloatArray,
        centroidsG: FloatArray,
        centroidsB: FloatArray,
        clusterCount: Int,
        w: Int,
        h: Int,
    ): Pair<BooleanArray, FloatArray> {
        val count = labels.size
        if (clusterCount <= 0) {
            return BooleanArray(0) to FloatArray(count)
        }

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (labels[rowOff + x] >= 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return BooleanArray(clusterCount) to FloatArray(count)
        }

        val boxW = (maxX - minX + 1).toFloat()
        val boxH = (maxY - minY + 1).toFloat()
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val half = max(boxW, boxH) * 0.5f
        val marginX = boxW * 0.12f
        val marginY = boxH * 0.12f
        val perimDistThresh = half * 0.78f
        val innerDistThresh = half * 0.55f

        val totalClusterCnt = IntArray(clusterCount)
        val perimCnt = IntArray(clusterCount)
        val innerCnt = IntArray(clusterCount)
        var totalPerim = 0
        var totalInner = 0

        for (y in minY..maxY) {
            val rowOff = y * w
            for (x in minX..maxX) {
                val lbl = labels[rowOff + x]
                if (lbl !in 0 until clusterCount) continue
                totalClusterCnt[lbl]++
                val dist = hypot(x + 0.5f - cx, y + 0.5f - cy)
                val isPerim = x < minX + marginX ||
                    x > maxX - marginX ||
                    y < minY + marginY ||
                    y > maxY - marginY ||
                    dist > perimDistThresh
                if (isPerim) {
                    perimCnt[lbl]++
                    totalPerim++
                } else if (dist < innerDistThresh) {
                    innerCnt[lbl]++
                    totalInner++
                }
            }
        }

        val perimShares = FloatArray(clusterCount) { c ->
            perimCnt[c].toFloat() / max(1, totalPerim)
        }
        val innerShares = FloatArray(clusterCount) { c ->
            innerCnt[c].toFloat() / max(1, totalInner)
        }

        val isBackgroundCluster = BooleanArray(clusterCount) { c ->
            totalClusterCnt[c] > 0 && (
                perimShares[c] >= 0.45f ||
                    (perimShares[c] >= 0.24f && perimShares[c] > innerShares[c] * 1.25f)
                )
        }

        // Safety guard: keep at least one foreground cluster
        val anyForeground = (0 until clusterCount).any { totalClusterCnt[it] > 0 && !isBackgroundCluster[it] }
        if (!anyForeground) {
            var bestFg = 0
            var bestScore = -1f
            for (c in 0 until clusterCount) {
                if (totalClusterCnt[c] == 0) continue
                val score = innerShares[c] * 1000f + innerCnt[c].toFloat()
                if (score > bestScore) {
                    bestScore = score
                    bestFg = c
                }
            }
            isBackgroundCluster[bestFg] = false
        }

        // Assign tonal values per cluster
        val clusterTones = FloatArray(clusterCount)
        var dominantBgCluster = -1
        var maxBgPerim = -1
        for (c in 0 until clusterCount) {
            if (isBackgroundCluster[c] && perimCnt[c] > maxBgPerim) {
                maxBgPerim = perimCnt[c]
                dominantBgCluster = c
            }
        }
        for (c in 0 until clusterCount) {
            if (isBackgroundCluster[c]) {
                clusterTones[c] = if (c == dominantBgCluster) 0.0f else 0.08f
            }
        }

        val fgClusters = (0 until clusterCount)
            .filter { totalClusterCnt[it] > 0 && !isBackgroundCluster[it] }
            .sortedBy { c ->
                val r = centroidsR[c]
                val g = centroidsG[c]
                val b = centroidsB[c]
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                val blueRescue = max(0f, b - max(r, g)) * (1f - luma) * 0.30f
                luma + blueRescue
            }

        when (fgClusters.size) {
            0 -> Unit
            1 -> clusterTones[fgClusters[0]] = 1.0f
            2 -> {
                clusterTones[fgClusters[0]] = 0.55f
                clusterTones[fgClusters[1]] = 1.0f
            }
            else -> {
                val denom = (fgClusters.size - 1).toFloat()
                fgClusters.forEachIndexed { idx, c ->
                    clusterTones[c] = 0.42f + (0.58f * idx / denom)
                }
            }
        }

        // Subtle 1px inter-foreground boundary separation where adjacent bright foreground regions meet
        val flatToneMask = FloatArray(count)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val lbl = labels[i]
                if (lbl !in 0 until clusterCount) continue
                val baseTone = clusterTones[lbl] * (alphaArr[i] / 255f)
                if (!isBackgroundCluster[lbl] && baseTone > 0.50f) {
                    var touchesOtherBrightFg = false
                    if (x + 1 < w) {
                        val nl = labels[i + 1]
                        if (nl >= 0 && nl != lbl && !isBackgroundCluster[nl] && clusterTones[nl] > 0.50f) {
                            touchesOtherBrightFg = true
                        }
                    }
                    if (!touchesOtherBrightFg && y + 1 < h) {
                        val nl = labels[i + w]
                        if (nl >= 0 && nl != lbl && !isBackgroundCluster[nl] && clusterTones[nl] > 0.50f) {
                            touchesOtherBrightFg = true
                        }
                    }
                    flatToneMask[i] = if (touchesOtherBrightFg) baseTone * 0.58f else baseTone
                } else {
                    flatToneMask[i] = baseTone
                }
            }
        }

        return isBackgroundCluster to flatToneMask
    }
}
