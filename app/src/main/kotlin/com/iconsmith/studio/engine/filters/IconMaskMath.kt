package com.iconsmith.studio.engine.filters

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal object IconMaskMath {
    internal fun percentileFromHist(hist: IntArray, total: Int, fraction: Float): Int {
        if (total <= 0 || hist.isEmpty()) return 0
        val target = (total * fraction.coerceIn(0f, 1f)).toInt().coerceIn(0, total - 1)
        var cum = 0
        for (i in hist.indices) {
            cum += hist[i]
            if (cum > target) return i
        }
        return hist.lastIndex
    }

    internal fun percentileUnitFromHist256(hist: IntArray, total: Int, fraction: Float): Float =
        percentileFromHist(hist, total, fraction) / 255f


    internal fun morphOpenClose(
        src: BooleanArray,
        w: Int,
        h: Int,
        radius: Float,
        minCompPixels: Int,
    ): BooleanArray {
        val count = w * h
        // Open: erode by radius then dilate by radius (wipes micro-flecks and jagged spikes)
        val nonSrc = BooleanArray(count) { i -> !src[i] }
        val dIn = exactEuclideanDistanceTransform(seeds = nonSrc, w = w, h = h)
        val eroded = BooleanArray(count) { i -> src[i] && dIn[i] > radius }
        val dEroded = exactEuclideanDistanceTransform(seeds = eroded, w = w, h = h)
        val opened = BooleanArray(count) { i -> dEroded[i] <= radius }

        // Close: dilate by 0.85 * radius then erode by 0.85 * radius (seals tiny pinholes into smooth curves)
        val closeR = radius * 0.85f
        val dOpened = exactEuclideanDistanceTransform(seeds = opened, w = w, h = h)
        val dilated = BooleanArray(count) { i -> dOpened[i] <= closeR }
        val nonDilated = BooleanArray(count) { i -> !dilated[i] }
        val dOutDilated = exactEuclideanDistanceTransform(seeds = nonDilated, w = w, h = h)
        val closed = BooleanArray(count) { i -> dilated[i] && dOutDilated[i] > closeR }

        // Prune isolated small confetti components via 4-connected BFS
        val visited = BooleanArray(count)
        val queue = IntArray(count)
        val comp = IntArray(count)
        val cleaned = BooleanArray(count)
        for (i in 0 until count) {
            if (!closed[i] || visited[i]) continue
            visited[i] = true
            var head = 0
            var tail = 0
            var cLen = 0
            queue[tail++] = i
            while (head < tail) {
                val cur = queue[head++]
                comp[cLen++] = cur
                val cx = cur % w
                val cy = cur / w
                if (cx > 0 && closed[cur - 1] && !visited[cur - 1]) {
                    visited[cur - 1] = true; queue[tail++] = cur - 1
                }
                if (cx + 1 < w && closed[cur + 1] && !visited[cur + 1]) {
                    visited[cur + 1] = true; queue[tail++] = cur + 1
                }
                if (cy > 0 && closed[cur - w] && !visited[cur - w]) {
                    visited[cur - w] = true; queue[tail++] = cur - w
                }
                if (cy + 1 < h && closed[cur + w] && !visited[cur + w]) {
                    visited[cur + w] = true; queue[tail++] = cur + w
                }
            }
            if (cLen >= minCompPixels) {
                for (k in 0 until cLen) cleaned[comp[k]] = true
            }
        }
        return cleaned
    }

    internal fun downsampleMaskBilinear(src: FloatArray, srcSize: Int, dstSize: Int): FloatArray {
        val out = FloatArray(dstSize * dstSize)
        val scale = srcSize.toFloat() / dstSize
        for (dy in 0 until dstSize) {
            val sy = min(srcSize - 1, ((dy + 0.5f) * scale).toInt())
            val sRow = sy * srcSize
            val dRow = dy * dstSize
            for (dx in 0 until dstSize) {
                val sx = min(srcSize - 1, ((dx + 0.5f) * scale).toInt())
                out[dRow + dx] = src[sRow + sx]
            }
        }
        return out
    }

    internal fun upsampleMaskBilinear(src: FloatArray, srcSize: Int, dstSize: Int): FloatArray {
        val out = FloatArray(dstSize * dstSize)
        val scale = (srcSize - 1).toFloat() / (dstSize - 1).coerceAtLeast(1)
        for (dy in 0 until dstSize) {
            val syf = dy * scale
            val sy0 = syf.toInt().coerceIn(0, srcSize - 1)
            val sy1 = min(srcSize - 1, sy0 + 1)
            val ty = syf - sy0
            val r0 = sy0 * srcSize
            val r1 = sy1 * srcSize
            val dRow = dy * dstSize
            for (dx in 0 until dstSize) {
                val sxf = dx * scale
                val sx0 = sxf.toInt().coerceIn(0, srcSize - 1)
                val sx1 = min(srcSize - 1, sx0 + 1)
                val tx = sxf - sx0
                val top = src[r0 + sx0] + (src[r0 + sx1] - src[r0 + sx0]) * tx
                val bot = src[r1 + sx0] + (src[r1 + sx1] - src[r1 + sx0]) * tx
                out[dRow + dx] = top + (bot - top) * ty
            }
        }
        return out
    }

    internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val span = edge1 - edge0
        if (abs(span) < 1e-6f) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / span).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    internal class MinBarrierResult(
        val bgValue: FloatArray,
        val barrierCost: FloatArray,
    )

    /**
     * Propagates outer-perimeter background values along minimum-barrier paths (0-255 bucketed Dial search
     * on a coarse ~108px grid) so smooth gradients track cleanly while enclosed solid objects preserve
     * full background contrast across their entire interior.
     */
    internal fun reconstructMinBarrierBackground(
        mask: FloatArray,
        active: FloatArray,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        w: Int,
        h: Int,
    ): MinBarrierResult {
        val ds = max(1, min(w, h) / 108)
        val dw = max(4, (w + ds - 1) / ds)
        val dh = max(4, (h + ds - 1) / ds)
        val dCount = dw * dh

        val dsMask = FloatArray(dCount)
        val dsActive = BooleanArray(dCount)
        val pinPadX = max(1, (((maxX - minX + 1) * 0.08f) / ds).roundToInt())
        val pinPadY = max(1, (((maxY - minY + 1) * 0.08f) / ds).roundToInt())
        val dMinX = minX / ds
        val dMaxX = maxX / ds
        val dMinY = minY / ds
        val dMaxY = maxY / ds

        val cost = IntArray(dCount) { Int.MAX_VALUE }
        val coarseBg = FloatArray(dCount)
        val pathMin = FloatArray(dCount)
        val pathMax = FloatArray(dCount)
        val settled = BooleanArray(dCount)

        val buckets = Array(256) { IntArray(16) }
        val bucketLens = IntArray(256)
        fun pushBucket(b: Int, node: Int) {
            val idx = b.coerceIn(0, 255)
            val len = bucketLens[idx]
            if (len == buckets[idx].size) {
                buckets[idx] = buckets[idx].copyOf(len * 2)
            }
            buckets[idx][len] = node
            bucketLens[idx] = len + 1
        }

        for (dy in 0 until dh) {
            val sy0 = dy * ds
            val sy1 = min(h - 1, sy0 + ds - 1)
            for (dx in 0 until dw) {
                val sx0 = dx * ds
                val sx1 = min(w - 1, sx0 + ds - 1)
                var sum = 0f
                var aSum = 0f
                var n = 0
                for (sy in sy0..sy1) {
                    val rowOff = sy * w
                    for (sx in sx0..sx1) {
                        val idx = rowOff + sx
                        if (active[idx] > 0.45f) {
                            sum += mask[idx]
                            aSum += 1f
                        }
                        n++
                    }
                }
                val di = dy * dw + dx
                if (aSum >= n * 0.35f) {
                    val v = sum / aSum
                    dsMask[di] = v
                    dsActive[di] = true
                    if (dx < dMinX + pinPadX || dx > dMaxX - pinPadX ||
                        dy < dMinY + pinPadY || dy > dMaxY - pinPadY
                    ) {
                        cost[di] = 0
                        coarseBg[di] = v
                        pathMin[di] = v
                        pathMax[di] = v
                        pushBucket(0, di)
                    }
                }
            }
        }

        var cursor = 0
        while (cursor < 256) {
            while (bucketLens[cursor] > 0) {
                val len = --bucketLens[cursor]
                val cur = buckets[cursor][len]
                if (settled[cur]) continue
                settled[cur] = true
                val cx = cur % dw
                val cy = cur / dw
                val curMin = pathMin[cur]
                val curMax = pathMax[cur]
                val curOrigin = coarseBg[cur]

                fun visit(nb: Int) {
                    if (!dsActive[nb] || settled[nb]) return
                    val nv = dsMask[nb]
                    val nMin = min(curMin, nv)
                    val nMax = max(curMax, nv)
                    val b = ((nMax - nMin) * 255f).roundToInt().coerceIn(0, 255)
                    if (b < cost[nb]) {
                        cost[nb] = b
                        coarseBg[nb] = curOrigin
                        pathMin[nb] = nMin
                        pathMax[nb] = nMax
                        pushBucket(b, nb)
                    }
                }

                if (cx > 0) visit(cur - 1)
                if (cx + 1 < dw) visit(cur + 1)
                if (cy > 0) visit(cur - dw)
                if (cy + 1 < dh) visit(cur + dw)
            }
            cursor++
        }

        val outBg = FloatArray(w * h)
        val outCost = FloatArray(w * h)
        for (y in 0 until h) {
            val fy = (y.toFloat() / ds - 0.5f).coerceIn(0f, (dh - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(dh - 1, y0 + 1)
            val ty = fy - y0
            val rowOff = y * w
            for (x in 0 until w) {
                val fx = (x.toFloat() / ds - 0.5f).coerceIn(0f, (dw - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(dw - 1, x0 + 1)
                val tx = fx - x0
                val i00 = y0 * dw + x0
                val i10 = y0 * dw + x1
                val i01 = y1 * dw + x0
                val i11 = y1 * dw + x1

                val b0 = coarseBg[i00] + (coarseBg[i10] - coarseBg[i00]) * tx
                val b1 = coarseBg[i01] + (coarseBg[i11] - coarseBg[i01]) * tx
                outBg[rowOff + x] = b0 + (b1 - b0) * ty

                val c00 = if (cost[i00] == Int.MAX_VALUE) 0f else cost[i00] / 255f
                val c10 = if (cost[i10] == Int.MAX_VALUE) 0f else cost[i10] / 255f
                val c01 = if (cost[i01] == Int.MAX_VALUE) 0f else cost[i01] / 255f
                val c11 = if (cost[i11] == Int.MAX_VALUE) 0f else cost[i11] / 255f
                val cTop = c00 + (c10 - c00) * tx
                val cBot = c01 + (c11 - c01) * tx
                outCost[rowOff + x] = cTop + (cBot - cTop) * ty
            }
        }
        return MinBarrierResult(bgValue = outBg, barrierCost = outCost)
    }

    internal fun maskedBoxBlur2D(
        src: FloatArray,
        activeWeight: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
    ): FloatArray {
        val count = w * h
        if (radius <= 0 || w <= 1 || h <= 1) return src.copyOf()

        val horizNum = FloatArray(count)
        val horizDen = FloatArray(count)
        val rowPrefNum = FloatArray(w + 1)
        val rowPrefDen = FloatArray(w + 1)

        for (y in 0 until h) {
            val rowOff = y * w
            rowPrefNum[0] = 0f
            rowPrefDen[0] = 0f
            for (x in 0 until w) {
                val aw = activeWeight[rowOff + x]
                rowPrefNum[x + 1] = rowPrefNum[x] + src[rowOff + x] * aw
                rowPrefDen[x + 1] = rowPrefDen[x] + aw
            }
            for (x in 0 until w) {
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                horizNum[rowOff + x] = rowPrefNum[x1 + 1] - rowPrefNum[x0]
                horizDen[rowOff + x] = rowPrefDen[x1 + 1] - rowPrefDen[x0]
            }
        }

        val out = FloatArray(count)
        val colPrefNum = FloatArray(h + 1)
        val colPrefDen = FloatArray(h + 1)
        for (x in 0 until w) {
            colPrefNum[0] = 0f
            colPrefDen[0] = 0f
            for (y in 0 until h) {
                val idx = y * w + x
                colPrefNum[y + 1] = colPrefNum[y] + horizNum[idx]
                colPrefDen[y + 1] = colPrefDen[y] + horizDen[idx]
            }
            for (y in 0 until h) {
                val y0 = max(0, y - radius)
                val y1 = min(h - 1, y + radius)
                val den = colPrefDen[y1 + 1] - colPrefDen[y0]
                val num = colPrefNum[y1 + 1] - colPrefNum[y0]
                out[y * w + x] = if (den > 0.01f) num / den else src[y * w + x]
            }
        }
        return out
    }

    internal fun smoothTent3x3(src: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(src.size)
        for (y in 0 until h) {
            val rowOff = y * w
            val yUp = max(0, y - 1) * w
            val yDn = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val xl = max(0, x - 1)
                val xr = min(w - 1, x + 1)
                val sum =
                    src[yUp + xl] + 2f * src[yUp + x] + src[yUp + xr] +
                    2f * src[rowOff + xl] + 4f * src[rowOff + x] + 2f * src[rowOff + xr] +
                    src[yDn + xl] + 2f * src[yDn + x] + src[yDn + xr]
                out[rowOff + x] = sum / 16f
            }
        }
        return out
    }

    /**
     * Exact linear-time 2D Euclidean distance transform (Meijster, Roerdink, Hesselink 2000).
     */
    internal fun exactEuclideanDistanceTransform(
        seeds: BooleanArray,
        w: Int,
        h: Int,
    ): FloatArray {
        val count = w * h
        val out = FloatArray(count)
        if (w <= 0 || h <= 0 || seeds.size < count) return out

        val inf = w + h
        val g = IntArray(count)

        for (x in 0 until w) {
            g[x] = if (seeds[x]) 0 else inf
            for (y in 1 until h) {
                val idx = y * w + x
                g[idx] = if (seeds[idx]) 0 else min(inf, g[idx - w] + 1)
            }
            for (y in h - 2 downTo 0) {
                val idx = y * w + x
                val down = g[idx + w] + 1
                if (down < g[idx]) g[idx] = down
            }
        }

        val s = IntArray(w)
        val t = IntArray(w)
        for (y in 0 until h) {
            val rowOff = y * w
            var q = 0
            s[0] = 0
            t[0] = 0

            for (u in 1 until w) {
                val gu = g[rowOff + u]
                val guSq = gu.toLong() * gu
                while (q >= 0) {
                    val sq = s[q]
                    val gsq = g[rowOff + sq]
                    val dOld = (t[q] - sq).toLong() * (t[q] - sq) + gsq.toLong() * gsq
                    val dNew = (t[q] - u).toLong() * (t[q] - u) + guSq
                    if (dOld <= dNew) break
                    q--
                }
                if (q < 0) {
                    q = 0
                    s[0] = u
                } else {
                    val sq = s[q]
                    val gsq = g[rowOff + sq]
                    val num = u.toLong() * u - sq.toLong() * sq + guSq - gsq.toLong() * gsq
                    val den = 2L * (u - sq)
                    val qDiv = num / den
                    val floorDiv = if ((num xor den) < 0L && qDiv * den != num) qDiv - 1L else qDiv
                    val sep = 1 + floorDiv.toInt()
                    if (sep < w) {
                        q++
                        s[q] = u
                        t[q] = sep
                    }
                }
            }

            for (u in w - 1 downTo 0) {
                val sq = s[q]
                val gs = g[rowOff + sq]
                val dSq = (u - sq).toLong() * (u - sq) + gs.toLong() * gs
                out[rowOff + u] = sqrt(dSq.toFloat())
                if (u == t[q]) q--
            }
        }
        return out
    }

    /**
     * Exact linear-time 2D Euclidean distance transform that also records nearest seed coordinates.
     */
    internal fun exactEuclideanDistanceTransformWithNearest(
        seeds: BooleanArray,
        w: Int,
        h: Int,
        outDist: FloatArray,
        outNearestX: IntArray,
        outNearestY: IntArray,
    ) {
        val count = w * h
        if (w <= 0 || h <= 0 || seeds.size < count ||
            outDist.size < count || outNearestX.size < count || outNearestY.size < count
        ) {
            return
        }

        val inf = w + h
        val g = IntArray(count)
        val gy = IntArray(count)

        for (x in 0 until w) {
            if (seeds[x]) {
                g[x] = 0
                gy[x] = 0
            } else {
                g[x] = inf
                gy[x] = 0
            }
            for (y in 1 until h) {
                val idx = y * w + x
                if (seeds[idx]) {
                    g[idx] = 0
                    gy[idx] = y
                } else {
                    val prev = g[idx - w]
                    if (prev < inf) {
                        g[idx] = prev + 1
                        gy[idx] = gy[idx - w]
                    } else {
                        g[idx] = inf
                        gy[idx] = 0
                    }
                }
            }
            for (y in h - 2 downTo 0) {
                val idx = y * w + x
                val down = g[idx + w] + 1
                if (down < g[idx]) {
                    g[idx] = down
                    gy[idx] = gy[idx + w]
                }
            }
        }

        val s = IntArray(w)
        val t = IntArray(w)
        for (y in 0 until h) {
            val rowOff = y * w
            var q = 0
            s[0] = 0
            t[0] = 0

            for (u in 1 until w) {
                val gu = g[rowOff + u]
                val guSq = gu.toLong() * gu
                while (q >= 0) {
                    val sq = s[q]
                    val gsq = g[rowOff + sq]
                    val dOld = (t[q] - sq).toLong() * (t[q] - sq) + gsq.toLong() * gsq
                    val dNew = (t[q] - u).toLong() * (t[q] - u) + guSq
                    if (dOld <= dNew) break
                    q--
                }
                if (q < 0) {
                    q = 0
                    s[0] = u
                } else {
                    val sq = s[q]
                    val gsq = g[rowOff + sq]
                    val num = u.toLong() * u - sq.toLong() * sq + guSq - gsq.toLong() * gsq
                    val den = 2L * (u - sq)
                    val qDiv = num / den
                    val floorDiv = if ((num xor den) < 0L && qDiv * den != num) qDiv - 1L else qDiv
                    val sep = 1 + floorDiv.toInt()
                    if (sep < w) {
                        q++
                        s[q] = u
                        t[q] = sep
                    }
                }
            }

            for (u in w - 1 downTo 0) {
                val sq = s[q]
                val gs = g[rowOff + sq]
                val dSq = (u - sq).toLong() * (u - sq) + gs.toLong() * gs
                val idx = rowOff + u
                outDist[idx] = sqrt(dSq.toFloat())
                outNearestX[idx] = sq
                outNearestY[idx] = gy[rowOff + sq].coerceIn(0, h - 1)
                if (u == t[q]) q--
            }
        }
    }

    /**
     * Computes a pure-Euclidean sub-pixel signed distance field from an anti-aliased coverage mask
     * using 3x3 Scharr edge gradients and piecewise linear/quadratic sub-pixel contour offsets.
     */
    internal fun computeAntiAliasedSignedDistanceField(
        aaMask: FloatArray,
        w: Int,
        h: Int,
        fg: BooleanArray,
        nearInX: IntArray,
        nearInY: IntArray,
        nearOutX: IntArray,
        nearOutY: IntArray,
    ): FloatArray {
        val count = w * h
        val ux = FloatArray(count)
        val uy = FloatArray(count)
        val df = FloatArray(count)
        val gradNorm = FloatArray(count)

        for (y in 0 until h) {
            val ym1 = if (y > 0) y - 1 else 0
            val yp1 = if (y + 1 < h) y + 1 else h - 1
            val rM1 = ym1 * w
            val r0 = y * w
            val rP1 = yp1 * w
            for (x in 0 until w) {
                val xm1 = if (x > 0) x - 1 else 0
                val xp1 = if (x + 1 < w) x + 1 else w - 1
                val tl = aaMask[rM1 + xm1]
                val t = aaMask[rM1 + x]
                val tr = aaMask[rM1 + xp1]
                val l = aaMask[r0 + xm1]
                val r = aaMask[r0 + xp1]
                val bl = aaMask[rP1 + xm1]
                val b = aaMask[rP1 + x]
                val br = aaMask[rP1 + xp1]

                val gx = (-3f * tl - 10f * l - 3f * bl + 3f * tr + 10f * r + 3f * br) / 32f
                val gy = (-3f * tl - 10f * t - 3f * tr + 3f * bl + 10f * b + 3f * br) / 32f
                val gn = sqrt(gx * gx + gy * gy)
                val i = r0 + x
                gradNorm[i] = gn
                val a = aaMask[i]

                if (gn > 1e-4f) {
                    ux[i] = gx / gn
                    uy[i] = gy / gn
                    val ax = abs(gx)
                    val ay = abs(gy)
                    val g1 = max(ax, ay)
                    val g2 = min(ax, ay)
                    val gLen = sqrt(g1 * g1 + g2 * g2)
                    val ng1 = g1 / gLen
                    val ng2 = g2 / gLen
                    val a1 = 0.5f * ng2 / max(1e-6f, ng1)
                    df[i] = when {
                        a < a1 -> 0.5f * (ng1 + ng2) - sqrt(max(0f, 2f * ng1 * ng2 * a))
                        a > 1f - a1 -> -0.5f * (ng1 + ng2) + sqrt(max(0f, 2f * ng1 * ng2 * (1f - a)))
                        else -> (0.5f - a) * ng1
                    }
                } else {
                    df[i] = if (a < 0.5f) 0.5f else -0.5f
                }
            }
        }

        val sdf = FloatArray(count)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                var d = if (fg[i]) {
                    val bx = nearInX[i]
                    val by = nearInY[i]
                    val bIdx = by * w + bx
                    hypot(x - (bx + ux[bIdx] * df[bIdx]), y - (by + uy[bIdx] * df[bIdx]))
                } else {
                    val bx = nearOutX[i]
                    val by = nearOutY[i]
                    val bIdx = by * w + bx
                    -hypot(x - (bx + ux[bIdx] * df[bIdx]), y - (by + uy[bIdx] * df[bIdx]))
                }
                val a = aaMask[i]
                if (a in 0.02f..0.98f && gradNorm[i] > 0.08f) {
                    val isRidge = (x in 1 until w - 1 && aaMask[i - 1] < a && aaMask[i + 1] < a) ||
                        (y in 1 until h - 1 && aaMask[i - w] < a && aaMask[i + w] < a)
                    if (!isRidge) {
                        val curFg = fg[i]
                        val xm1 = if (x > 0) x - 1 else 0
                        val xp1 = if (x + 1 < w) x + 1 else w - 1
                        val ym1 = if (y > 0) y - 1 else 0
                        val yp1 = if (y + 1 < h) y + 1 else h - 1
                        val rM1 = ym1 * w
                        val rP1 = yp1 * w
                        val isBoundaryAdj = (fg[rM1 + xm1] != curFg) || (fg[rM1 + x] != curFg) || (fg[rM1 + xp1] != curFg) ||
                            (fg[rowOff + xm1] != curFg) || (fg[rowOff + xp1] != curFg) ||
                            (fg[rP1 + xm1] != curFg) || (fg[rP1 + x] != curFg) || (fg[rP1 + xp1] != curFg)
                        if (isBoundaryAdj) {
                            d = -df[i]
                        }
                    }
                }
                sdf[i] = d
            }
        }
        return sdf
    }

    internal fun computeRobustBoundsArray(mask: FloatArray, w: Int, h: Int): IntArray {
        var rawMinX = w
        var rawMinY = h
        var rawMaxX = -1
        var rawMaxY = -1
        val rowMassAll = FloatArray(h)
        var totalMass = 0f

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val v = mask[rowOff + x]
                if (v > 0.15f) {
                    if (x < rawMinX) rawMinX = x
                    if (x > rawMaxX) rawMaxX = x
                    if (y < rawMinY) rawMinY = y
                    if (y > rawMaxY) rawMaxY = y
                    if (v > 0.22f) {
                        rowMassAll[y] += v
                        totalMass += v
                    }
                }
            }
        }

        if (rawMaxX < rawMinX || rawMaxY < rawMinY) {
            return intArrayOf(0, 0, w - 1, h - 1)
        }
        if (totalMass < 4f) {
            return intArrayOf(rawMinX, rawMinY, rawMaxX, rawMaxY)
        }

        var yRange = trimAxisOutliers(rowMassAll, rawMinY, rawMaxY)

        val colMass = FloatArray(w)
        var minXInY = w
        var maxXInY = -1
        for (y in yRange) {
            val rowOff = y * w
            for (x in rawMinX..rawMaxX) {
                val v = mask[rowOff + x]
                if (v > 0.22f) {
                    colMass[x] += v
                    if (x < minXInY) minXInY = x
                    if (x > maxXInY) maxXInY = x
                }
            }
        }
        if (maxXInY < minXInY) return intArrayOf(rawMinX, rawMinY, rawMaxX, rawMaxY)
        val xRange = trimAxisOutliers(colMass, minXInY, maxXInY)

        // Second pass on Y inside clean X window removes corner specks sharing only X band
        val rowMass = FloatArray(h)
        var minYInX = h
        var maxYInX = -1
        for (y in yRange) {
            val rowOff = y * w
            for (x in xRange) {
                val v = mask[rowOff + x]
                if (v > 0.22f) {
                    rowMass[y] += v
                    if (y < minYInX) minYInX = y
                    if (y > maxYInX) maxYInX = y
                }
            }
        }
        if (minYInX <= maxYInX) {
            yRange = trimAxisOutliers(rowMass, minYInX, maxYInX)
        }

        return intArrayOf(xRange.first, yRange.first, xRange.last, yRange.last)
    }

    internal fun trimAxisOutliers(mass: FloatArray, rawMin: Int, rawMax: Int): IntRange {
        data class Segment(val start: Int, var end: Int, var total: Float)
        val segments = ArrayList<Segment>(4)
        var current: Segment? = null
        var zeroGap = 0
        val minRowActive = 0.25f

        for (idx in rawMin..rawMax) {
            if (mass[idx] >= minRowActive) {
                if (current == null || zeroGap >= 3) {
                    current?.let { segments.add(it) }
                    current = Segment(idx, idx, mass[idx])
                } else {
                    current.end = idx
                    current.total += mass[idx]
                }
                zeroGap = 0
            } else if (current != null) {
                zeroGap++
            }
        }
        current?.let { segments.add(it) }

        if (segments.isEmpty()) return rawMin..rawMax
        val peakMass = segments.maxOf { it.total }
        val minKeepMass = max(6.0f, peakMass * 0.02f)

        var firstStart = -1
        var lastEnd = -1
        for (seg in segments) {
            if (seg.total >= minKeepMass) {
                if (firstStart < 0) firstStart = seg.start
                lastEnd = seg.end
            }
        }
        return if (firstStart in 0..lastEnd) firstStart..lastEnd else rawMin..rawMax
    }

    internal fun computeMaskSpan(mask: FloatArray, w: Int, h: Int): Float {
        val b = computeRobustBoundsArray(mask, w, h)
        return max((b[2] - b[0] + 2).toFloat(), (b[3] - b[1] + 2).toFloat())
    }

    internal fun computeTightBounds(mask: FloatArray, w: Int, h: Int): RectF {
        val b = computeRobustBoundsArray(mask, w, h)
        return RectF(
            max(0f, b[0] - 1f),
            max(0f, b[1] - 1f),
            min(w.toFloat(), b[2] + 2f),
            min(h.toFloat(), b[3] + 2f),
        )
    }
}
