package com.iconsmith.studio.engine.styles

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.iconsmith.studio.engine.ExtractionTuning
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.SceneShape
import com.iconsmith.studio.engine.filters.IconMaskMath
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal object DotMatrixStyleRenderer {
    internal fun drawDotMatrixGlyph(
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
    ) {
        val gridN = config.dotGridSize.coerceIn(12, 36)
        val srcW = max(1f, bounds.width())
        val srcH = max(1f, bounds.height())
        val scale = targetSpan / max(srcW, srcH)
        val dstW = srcW * scale
        val dstH = srcH * scale

        var massSum = 0.0
        var sumX = 0.0
        var sumY = 0.0
        val bMinX = bounds.left.toInt().coerceIn(0, ExtractionTuning.SAMPLE_SIZE - 1)
        val bMaxX = (bounds.right.toInt() - 1).coerceIn(bMinX, ExtractionTuning.SAMPLE_SIZE - 1)
        val bMinY = bounds.top.toInt().coerceIn(0, ExtractionTuning.SAMPLE_SIZE - 1)
        val bMaxY = (bounds.bottom.toInt() - 1).coerceIn(bMinY, ExtractionTuning.SAMPLE_SIZE - 1)
        for (y in bMinY..bMaxY) {
            val rowOff = y * ExtractionTuning.SAMPLE_SIZE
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

        val cell = targetSpan / gridN
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        val startX = (outputSize - targetSpan) / 2f
        val startY = (outputSize - targetSpan) / 2f

        val sampledSourceMask = if (isContinuousScene) {
            mask
        } else {
            prepareDotMatrixMask(
                mask = mask,
                w = ExtractionTuning.SAMPLE_SIZE,
                h = ExtractionTuning.SAMPLE_SIZE,
                stepPx = cell / scale,
            )
        }

        val gridValues = sampleDotMatrixGrid(
            mask = sampledSourceMask,
            maskSize = ExtractionTuning.SAMPLE_SIZE,
            gridN = gridN,
            boundsLeft = bounds.left,
            boundsTop = bounds.top,
            boundsRight = bounds.right,
            boundsBottom = bounds.bottom,
            dstLeft = dstLeft,
            dstTop = dstTop,
            scale = scale,
            startX = startX,
            startY = startY,
            cell = cell,
            isContinuousScene = isContinuousScene,
        )

        val sceneBounds = if (isContinuousScene) {
            RectF(dstLeft, dstTop, dstLeft + dstW, dstTop + dstH)
        } else {
            null
        }

        if (isContinuousScene) {
            enhanceSceneDotContrast(gridValues, gridN)
        }

        val treatAsTonal = isContinuousScene || isTonalSubject || hasRichMidtoneSpread(gridValues, gridN)
        val activeThreshold = when {
            isContinuousScene -> 0.20f
            treatAsTonal -> 0.18f
            else -> 0.26f
        }

        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                val cx = startX + (c + 0.5f) * cell
                val cy = startY + (r + 0.5f) * cell
                if (sceneBounds != null && !isPointInsideSceneShape(cx, cy, config.sceneShape, sceneBounds)) {
                    gridValues[r][c] = 0f
                }
            }
        }

        pruneIsolatedSingleDotNoise(gridValues, gridN, activeThreshold)

        // Compute rendered dot bounding box so optical centroid lands dead-center inside badge
        var minLitR = gridN
        var maxLitR = -1
        var minLitC = gridN
        var maxLitC = -1
        var accentRow = -1
        var accentCol = -1
        var bestScore = -1f
        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                val v = gridValues[r][c]
                if (v < activeThreshold) continue
                if (r < minLitR) minLitR = r
                if (r > maxLitR) maxLitR = r
                if (c < minLitC) minLitC = c
                if (c > maxLitC) maxLitC = c
                if (v > max(activeThreshold, 0.42f)) {
                    val cornerScore = c.toFloat() - r.toFloat() * 0.7f
                    if (cornerScore > bestScore) {
                        bestScore = cornerScore
                        accentRow = r
                        accentCol = c
                    }
                }
            }
        }

        if (maxLitR < minLitR || maxLitC < minLitC) return

        val (drawOffsetX, drawOffsetY) = if (isContinuousScene) {
            0f to 0f
        } else {
            val litCenterX = startX + ((minLitC + maxLitC + 1) * 0.5f) * cell
            val litCenterY = startY + ((minLitR + maxLitR + 1) * 0.5f) * cell
            val halfCenter = outputSize * 0.5f
            (halfCenter - litCenterX) to (halfCenter - litCenterY)
        }

        val maxRadius = when {
            isContinuousScene -> cell * 0.425f
            treatAsTonal -> cell * 0.425f
            else -> cell * 0.410f
        }
        val minGraphicRadius = cell * 0.170f
        val minTonalRadius = cell * 0.215f
        val minSceneRadius = cell * 0.120f
        val rowSpan = max(1, maxLitR - minLitR).toFloat()
        val dotShadowPaint = if (use3dDepth && hasBadge && !isLight) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = IconColorMath.withAlpha(IconColorMath.darkenArgb(bgColor, 0.88f), 110)
            }
        } else {
            null
        }
        val dotShadowOffsetY = cell * 0.14f

        for (r in 0 until gridN) {
            val rowProgress = ((r - minLitR) / rowSpan).coerceIn(0f, 1f)
            val rowTintColor = when {
                !use3dDepth -> glyphColor
                isLight -> IconColorMath.blendArgb(
                    IconColorMath.lightenArgb(glyphColor, 0.12f),
                    IconColorMath.darkenArgb(glyphColor, 0.16f),
                    rowProgress,
                )
                hasBadge -> IconColorMath.blendArgb(
                    IconColorMath.lightenArgb(glyphColor, 0.20f),
                    IconColorMath.darkenArgb(glyphColor, 0.08f),
                    rowProgress,
                )
                else -> glyphColor
            }
            val rowRgb = rowTintColor and 0x00FFFFFF
            for (c in 0 until gridN) {
                val v = gridValues[r][c]
                if (v < activeThreshold) continue

                val cx = startX + (c + 0.5f) * cell + drawOffsetX
                val cy = startY + (r + 0.5f) * cell + drawOffsetY
                val isAccent = config.redAccent && r == accentRow && c == accentCol

                val (radius, alpha) = when {
                    !treatAsTonal -> {
                        val norm = ((v - activeThreshold) / 0.36f).coerceIn(0f, 1f)
                        val smooth = norm * norm * (3f - 2f * norm)
                        val dotR = minGraphicRadius + (maxRadius - minGraphicRadius) * smooth
                        val dotAlpha = (210 + 45 * smooth).roundToInt().coerceIn(210, 255)
                        dotR to dotAlpha
                    }
                    isContinuousScene -> {
                        val norm = ((v - activeThreshold) / (1f - activeThreshold)).coerceIn(0f, 1f)
                        val lifted = norm.pow(0.95f)
                        val dotR = minSceneRadius + (maxRadius - minSceneRadius) * lifted
                        val dotAlpha = (145 + 110 * lifted).roundToInt().coerceIn(145, 255)
                        dotR to dotAlpha
                    }
                    else -> {
                        val norm = ((v - activeThreshold) / (1f - activeThreshold)).coerceIn(0f, 1f)
                        val lifted = norm.pow(0.85f)
                        val dotR = minTonalRadius + (maxRadius - minTonalRadius) * lifted
                        val dotAlpha = (185 + 70 * lifted).roundToInt().coerceIn(185, 255)
                        dotR to dotAlpha
                    }
                }

                val drawR = if (isAccent) max(radius, maxRadius) else radius
                if (dotShadowPaint != null) {
                    canvas.drawCircle(cx, cy + dotShadowOffsetY, drawR * 1.02f, dotShadowPaint)
                }

                dotPaint.color = if (isAccent) {
                    accentDotColor
                } else {
                    (alpha shl 24) or rowRgb
                }
                canvas.drawCircle(cx, cy, drawR, dotPaint)
            }
        }
    }

    internal fun hasRichMidtoneSpread(gridValues: Array<FloatArray>, gridN: Int): Boolean {
        var total = 0
        var mid = 0
        var high = 0
        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                val v = gridValues[r][c]
                if (v > 0.12f) {
                    total++
                    if (v in 0.16f..0.58f) mid++ else if (v >= 0.72f) high++
                }
            }
        }
        return total >= 16 && mid >= total * 0.24f && high >= total * 0.14f
    }

    internal fun pruneIsolatedSingleDotNoise(
        gridValues: Array<FloatArray>,
        gridN: Int,
        threshold: Float,
    ) {
        var activeCount = 0
        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                if (gridValues[r][c] >= threshold) activeCount++
            }
        }
        if (activeCount < 10) return

        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                val v = gridValues[r][c]
                if (v < threshold || v >= 0.72f) continue
                var hasNeighbor = false
                for (dr in -1..1) {
                    val nr = r + dr
                    if (nr !in 0 until gridN) continue
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nc = c + dc
                        if (nc in 0 until gridN && gridValues[nr][nc] >= threshold) {
                            hasNeighbor = true
                            break
                        }
                    }
                    if (hasNeighbor) break
                }
                if (!hasNeighbor) {
                    gridValues[r][c] = 0f
                }
            }
        }
    }

    internal fun enhanceSceneDotContrast(gridValues: Array<FloatArray>, gridN: Int) {
        val activeHist = IntArray(256)
        var activeCount = 0
        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                val v = gridValues[r][c]
                if (v > 0.03f) {
                    activeHist[(v * 255f).roundToInt().coerceIn(0, 255)]++
                    activeCount++
                }
            }
        }
        if (activeCount < 4) return
        val low = IconMaskMath.percentileUnitFromHist256(activeHist, activeCount, 0.04f)
        val high = IconMaskMath.percentileUnitFromHist256(activeHist, activeCount, 0.96f)
        val span = (high - low).coerceAtLeast(0.16f)

        val stretched = Array(gridN) { r ->
            FloatArray(gridN) { c ->
                val v = gridValues[r][c]
                if (v <= 0.03f) 0f else ((v - low) / span).coerceIn(0f, 1f)
            }
        }
        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                val center = stretched[r][c]
                if (center <= 0.01f) continue
                var nbSum = 0f
                var nbCount = 0
                for (dr in -1..1) {
                    val nr = r + dr
                    if (nr !in 0 until gridN) continue
                    for (dc in -1..1) {
                        val nc = c + dc
                        if ((dr == 0 && dc == 0) || nc !in 0 until gridN) continue
                        nbSum += stretched[nr][nc]
                        nbCount++
                    }
                }
                val localAvg = if (nbCount > 0) nbSum / nbCount else center
                val boosted = (center + (center - localAvg) * 0.22f).coerceIn(0f, 1f)
                gridValues[r][c] = boosted
            }
        }
    }

    internal fun isPointInsideSceneShape(
        x: Float,
        y: Float,
        shape: SceneShape,
        rect: RectF,
    ): Boolean {
        val hw = rect.width() * 0.5f
        val hh = rect.height() * 0.5f
        if (hw <= 0f || hh <= 0f) return false
        val nx = abs(x - rect.centerX()) / hw
        val ny = abs(y - rect.centerY()) / hh
        return when (shape) {
            SceneShape.CIRCLE -> (nx * nx + ny * ny) <= 1.02f
            SceneShape.SQUIRCLE -> (nx.toDouble().pow(4.2) + ny.toDouble().pow(4.2)) <= 1.03
            SceneShape.ROUNDED_SQUARE -> {
                val corner = 0.48f // maps cleanly to corner radius = 0.24 * span
                val dx = max(0f, nx - (1f - corner))
                val dy = max(0f, ny - (1f - corner))
                nx <= 1.01f && ny <= 1.01f && (dx * dx + dy * dy) <= corner * corner * 1.03f
            }
            SceneShape.SQUARE -> nx <= 1.01f && ny <= 1.01f
        }
    }

    internal fun prepareDotMatrixMask(
        mask: FloatArray,
        w: Int,
        h: Int,
        stepPx: Float,
    ): FloatArray {
        val count = w * h
        if (w <= 2 || h <= 2 || mask.size < count || stepPx <= 0f) return mask
        val minHalfW = (stepPx * 0.28f).coerceIn(2.6f, 4.6f)
        val fg = BooleanArray(count) { i -> mask[i] >= 0.42f }
        val nonFg = BooleanArray(count) { i -> !fg[i] }
        val dIn = IconMaskMath.exactEuclideanDistanceTransform(seeds = nonFg, w = w, h = h)
        val thickCore = BooleanArray(count) { i -> fg[i] && dIn[i] > minHalfW + 1.8f }
        val hasThick = thickCore.any { it }
        val distToThick = if (hasThick) {
            IconMaskMath.exactEuclideanDistanceTransform(seeds = thickCore, w = w, h = h)
        } else {
            FloatArray(count) { (w + h).toFloat() }
        }
        val dOut = IconMaskMath.exactEuclideanDistanceTransform(seeds = fg, w = w, h = h)
        val expand = (minHalfW - 0.9f).coerceIn(0.8f, 2.4f)
        val protectedDist = minHalfW + 3.0f

        return FloatArray(count) { i ->
            val orig = mask[i]
            if (fg[i] || (hasThick && distToThick[i] <= protectedDist)) {
                orig
            } else if (dOut[i] <= expand + 0.9f) {
                val x = i % w
                val y = i / w
                if (isInNarrowGapBetweenStrokes(fg, w, h, x, y, maxHalfGap = 4)) {
                    orig
                } else {
                    val boost = ((expand + 0.9f - dOut[i]) / 1.0f).coerceIn(0f, 1f)
                    max(orig, boost)
                }
            } else {
                orig
            }
        }
    }

    internal fun isInNarrowGapBetweenStrokes(
        fg: BooleanArray,
        w: Int,
        h: Int,
        x: Int,
        y: Int,
        maxHalfGap: Int,
    ): Boolean {
        val axes = arrayOf(intArrayOf(1, 0), intArrayOf(0, 1))
        for (axis in axes) {
            val dx = axis[0]
            val dy = axis[1]
            // Orthogonal check: only protect straight moats between separate strokes, not curved edge rims.
            val orthoBlocked = (y - dx in 0 until h && x + dy in 0 until w && fg[(y - dx) * w + (x + dy)]) ||
                (y + dx in 0 until h && x - dy in 0 until w && fg[(y + dx) * w + (x - dy)])
            if (orthoBlocked) continue

            var posDist = -1
            for (s in 1..maxHalfGap) {
                val nx = x + dx * s
                val ny = y + dy * s
                if (nx !in 0 until w || ny !in 0 until h) break
                if (fg[ny * w + nx]) {
                    posDist = s
                    break
                }
            }
            if (posDist < 0) continue
            var negDist = -1
            for (s in 1..maxHalfGap) {
                val nx = x - dx * s
                val ny = y - dy * s
                if (nx !in 0 until w || ny !in 0 until h) break
                if (fg[ny * w + nx]) {
                    negDist = s
                    break
                }
            }
            if (negDist > 0 && (posDist > 1 || negDist > 1)) {
                return true
            }
        }
        return false
    }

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
    ): Array<FloatArray> {
        val gridValues = Array(gridN) { FloatArray(gridN) }
        if (scale <= 0f || cell <= 0f || maskSize <= 0 || mask.size < maskSize * maskSize) {
            return gridValues
        }
        val stepPx = cell / scale
        val diskR = max(0.95f, stepPx * 0.50f)
        val diskRSq = diskR * diskR

        for (r in 0 until gridN) {
            for (c in 0 until gridN) {
                val outX0 = startX + c * cell
                val outY0 = startY + r * cell
                val outX1 = outX0 + cell
                val outY1 = outY0 + cell

                val rawX0 = ((outX0 - dstLeft) / scale) + boundsLeft
                val rawY0 = ((outY0 - dstTop) / scale) + boundsTop
                val rawX1 = ((outX1 - dstLeft) / scale) + boundsLeft
                val rawY1 = ((outY1 - dstTop) / scale) + boundsTop

                if (rawX1 <= boundsLeft || rawX0 >= boundsRight ||
                    rawY1 <= boundsTop || rawY0 >= boundsBottom ||
                    rawX1 <= 0f || rawX0 >= maskSize ||
                    rawY1 <= 0f || rawY0 >= maskSize
                ) {
                    continue
                }

                val centerSrcX = (rawX0 + rawX1) * 0.5f
                val centerSrcY = (rawY0 + rawY1) * 0.5f

                val minBoundX = max(0, boundsLeft.toInt().coerceAtLeast(0))
                val minBoundY = max(0, boundsTop.toInt().coerceAtLeast(0))
                val maxBoundX = min(maskSize - 1, kotlin.math.ceil(boundsRight.toDouble()).toInt() - 1)
                val maxBoundY = min(maskSize - 1, kotlin.math.ceil(boundsBottom.toDouble()).toInt() - 1)

                val sx0 = kotlin.math.floor((centerSrcX - diskR).toDouble()).toInt().coerceIn(minBoundX, maxBoundX)
                val sy0 = kotlin.math.floor((centerSrcY - diskR).toDouble()).toInt().coerceIn(minBoundY, maxBoundY)
                val sx1 = kotlin.math.ceil((centerSrcX + diskR).toDouble()).toInt().coerceIn(sx0, maxBoundX)
                val sy1 = kotlin.math.ceil((centerSrcY + diskR).toDouble()).toInt().coerceIn(sy0, maxBoundY)

                var weightedSum = 0f
                var weightTotal = 0f
                var coreMax = 0f
                var coreMin = 1f

                for (sy in sy0..sy1) {
                    val dy = (sy + 0.5f) - centerSrcY
                    val rowOff = sy * maskSize
                    for (sx in sx0..sx1) {
                        val dx = (sx + 0.5f) - centerSrcX
                        val distSq = dx * dx + dy * dy
                        if (distSq > diskRSq) continue

                        val v = mask[rowOff + sx]
                        val distRatio = sqrt(distSq) / diskR
                        if (distRatio <= 0.36f && v > coreMax) {
                            coreMax = v
                        }
                        if (distRatio <= 0.40f && v < coreMin) {
                            coreMin = v
                        }
                        val w = if (distRatio <= 0.72f) 1f else (1f - (distRatio - 0.72f) / 0.28f * 0.45f)
                        weightedSum += v * w
                        weightTotal += w
                    }
                }

                if (weightTotal <= 0f) continue
                val weightedAvg = (weightedSum / weightTotal).coerceIn(0f, 1f)
                val cxPix = centerSrcX.roundToInt().coerceIn(minBoundX, maxBoundX)
                val cyPix = centerSrcY.roundToInt().coerceIn(minBoundY, maxBoundY)
                val centerVal = mask[cyPix * maskSize + cxPix]
                val combined = if (!isContinuousScene) {
                    if (centerVal < 0.18f && coreMax < 0.25f && weightedAvg in 0.28f..0.72f) {
                        weightedAvg * 0.74f
                    } else if (weightedAvg in 0.42f..0.88f && centerVal < 0.32f && coreMin < 0.18f) {
                        weightedAvg * 0.45f
                    } else if (coreMax > 0.20f && (weightedAvg >= 0.05f || centerVal > 0.20f)) {
                        max(weightedAvg, weightedAvg * 0.70f + coreMax * 0.30f)
                    } else {
                        weightedAvg
                    }
                } else {
                    weightedAvg
                }
                gridValues[r][c] = combined.coerceIn(0f, 1f)
            }
        }
        return gridValues
    }
}
