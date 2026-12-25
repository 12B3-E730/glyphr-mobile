package com.glyphrstudio.mobile.core.geometry.clipper

import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Adaptive Bézier flattener and font-grade Philip Schneider cubic Bézier refitter.
 */
object BezierRefitter {

    private const val EPS = 1e-7
    private val CORNER_COS_THRESHOLD = cos(Math.toRadians(22.0)) // ~0.9272

    /**
     * Adaptively flattens a closed [PathData] contour so every chord stays within [flatness] UPM
     * of the true cubic Bézier curve.
     */
    fun flattenAdaptive(path: PathData, flatness: Double = 0.5): List<Vec2> {
        val pts = path.pathPoints
        if (pts.size < 2) return emptyList()
        val out = ArrayList<Vec2>(pts.size * 8)
        val tol = max(0.05, flatness)

        fun flattenCubic(p0: Vec2, p1: Vec2, p2: Vec2, p3: Vec2, depth: Int) {
            if (depth >= 8) {
                out.add(p3)
                return
            }
            val dx = p3.x - p0.x
            val dy = p3.y - p0.y
            val d1 = abs((p1.x - p3.x) * dy - (p1.y - p3.y) * dx)
            val d2 = abs((p2.x - p3.x) * dy - (p2.y - p3.y) * dx)
            val chordLen = hypot(dx, dy)
            val maxDev = if (chordLen > EPS) max(d1, d2) / chordLen else max(hypot(p1.x - p0.x, p1.y - p0.y), hypot(p2.x - p0.x, p2.y - p0.y))
            val withinChord = if (maxDev <= tol && chordLen > EPS) {
                val proj1 = ((p1.x - p0.x) * dx + (p1.y - p0.y) * dy) / chordLen
                val proj2 = ((p2.x - p0.x) * dx + (p2.y - p0.y) * dy) / chordLen
                proj1 in -tol..(chordLen + tol) && proj2 in -tol..(chordLen + tol)
            } else {
                true
            }
            if (maxDev <= tol && withinChord) {
                out.add(p3)
                return
            }
            // de Casteljau midpoint split
            val p01 = mid(p0, p1)
            val p12 = mid(p1, p2)
            val p23 = mid(p2, p3)
            val p012 = mid(p01, p12)
            val p123 = mid(p12, p23)
            val p0123 = mid(p012, p123)
            flattenCubic(p0, p01, p012, p0123, depth + 1)
            flattenCubic(p0123, p123, p23, p3, depth + 1)
        }

        val first = pts[0].p.coord
        out.add(Vec2(first.x, first.y))
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)
            if (!a.h2.use && !b.h1.use) {
                out.add(p3)
            } else {
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                flattenCubic(p0, p1, p2, p3, 0)
            }
        }
        // Remove duplicated closing vertex
        if (out.size >= 2 && hypot(out.first().x - out.last().x, out.first().y - out.last().y) < 1e-4) {
            out.removeAt(out.lastIndex)
        }
        return dedupClosed(out)
    }

    /**
     * Converts a closed polygon contour into a clean font-grade [PathData] using:
     * 1. Closed Ramer-Douglas-Peucker collinear pruning ([rdpEpsilon]).
     * 2. Splitting at hard corners (>22°), straight-to-curve transitions (>6 UPM), and cardinal extrema.
     * 3. Philip Schneider cubic Bézier curve fitting ([fitError]).
     */
    fun refitClosedPolygon(
        rawPoly: List<Vec2>,
        name: String = "Path",
        rdpEpsilon: Double = 0.15,
        fitError: Double = 0.35
    ): PathData {
        val poly = simplifyClosedRdp(dedupClosed(rawPoly), rdpEpsilon)
        val n = poly.size
        if (n < 3) {
            return PathData(
                name = name,
                pathPoints = poly.map {
                    PathPointData(type = "corner", p = ControlPointData(CoordData(it.x, it.y)))
                }
            )
        }

        // Identify split vertices: hard corners (>22°), straight-to-curve (>6 UPM), cardinal extrema.
        val isSplit = BooleanArray(n)
        val edgeLens = DoubleArray(n) { i ->
            val a = poly[i]; val b = poly[(i + 1) % n]
            hypot(b.x - a.x, b.y - a.y)
        }

        for (i in 0 until n) {
            val prev = poly[(i - 1 + n) % n]
            val curr = poly[i]
            val next = poly[(i + 1) % n]
            val v1x = curr.x - prev.x; val v1y = curr.y - prev.y
            val v2x = next.x - curr.x; val v2y = next.y - curr.y
            val l1 = edgeLens[(i - 1 + n) % n]
            val l2 = edgeLens[i]
            if (l1 < EPS || l2 < EPS) continue
            val t1x = v1x / l1; val t1y = v1y / l1
            val t2x = v2x / l2; val t2y = v2y / l2
            val dot = (t1x * t2x + t1y * t2y).coerceIn(-1.0, 1.0)

            // 1. Hard corner (>22°)
            if (dot < CORNER_COS_THRESHOLD) {
                isSplit[i] = true
                continue
            }
            // 2. Straight-to-curve transition (relative length jump so scaling up never fragments smooth curves)
            val ratioThreshold = max(12.0, 2.5 * min(l1, l2))
            if (max(l1, l2) > ratioThreshold && min(l1, l2) <= max(12.0, 0.4 * max(l1, l2))) {
                isSplit[i] = true
                continue
            }
            // 3. Cardinal extrema (0°, 90°, 180°, 270° where dx or dy reverses sign)
            if (v1x * v2x < -1e-6 || v1y * v2y < -1e-6) {
                isSplit[i] = true
            }
        }

        // Also catch flat cardinal extrema plateaus (e.g., two horizontal vertices at the top pole of an oval)
        for (i in 0 until n) {
            if (isSplit[i]) continue
            val prev = poly[(i - 1 + n) % n]
            val curr = poly[i]
            val next = poly[(i + 1) % n]
            val dxPrev = curr.x - prev.x; val dyPrev = curr.y - prev.y
            val dxNext = next.x - curr.x; val dyNext = next.y - curr.y
            if ((abs(dxPrev) < 1e-4 && abs(dxNext) > 1e-4) || (abs(dyPrev) < 1e-4 && abs(dyNext) > 1e-4)) {
                if (edgeLens[(i - 1 + n) % n] <= 12.0 || edgeLens[i] <= 12.0) {
                    isSplit[i] = true
                }
            }
        }

        var splitIndices = (0 until n).filter { isSplit[it] }
        if (splitIndices.size < 2) {
            // Smooth circle with no detected splits: pick 4 cardinal extremes
            val minXi = poly.indices.minBy { poly[it].x }
            val maxXi = poly.indices.maxBy { poly[it].x }
            val minYi = poly.indices.minBy { poly[it].y }
            val maxYi = poly.indices.maxBy { poly[it].y }
            splitIndices = (splitIndices + listOf(minXi, maxXi, minYi, maxYi)).distinct().sorted()
        }

        // Fit each chain between consecutive split indices into 1 line or 1+ cubic Bézier segments.
        data class FittedSeg(
            val p0: Vec2,
            val p1: Vec2?, // null => straight line
            val p2: Vec2?,
            val p3: Vec2
        )

        val segs = mutableListOf<FittedSeg>()
        for (k in splitIndices.indices) {
            val s0 = splitIndices[k]
            val s1 = splitIndices[(k + 1) % splitIndices.size]
            val chain = mutableListOf<Vec2>()
            var idx = s0
            chain.add(poly[idx])
            var guard = 0
            while (idx != s1 && guard++ <= n) {
                idx = (idx + 1) % n
                chain.add(poly[idx])
            }
            if (chain.size < 2) continue

            if (chain.size == 2 || isStraightChain(chain, tol = 0.25)) {
                segs.add(FittedSeg(chain.first(), null, null, chain.last()))
            } else {
                val leftTan = estimateEndTangent(chain, fromStart = true)
                val rightTan = estimateEndTangent(chain, fromStart = false)
                val cubics = fitCubicChain(chain, 0, chain.lastIndex, leftTan, rightTan, fitError * fitError, depth = 0)
                for (c in cubics) {
                    segs.add(FittedSeg(c.p0, c.p1, c.p2, c.p3))
                }
            }
        }

        if (segs.isEmpty()) {
            return PathData(
                name = name,
                pathPoints = poly.map {
                    PathPointData(type = "corner", p = ControlPointData(CoordData(it.x, it.y)))
                }
            )
        }

        val m = segs.size
        val pathPoints = ArrayList<PathPointData>(m)
        for (i in 0 until m) {
            val prevSeg = segs[(i - 1 + m) % m]
            val currSeg = segs[i]
            val anchor = currSeg.p0
            val hasH1 = prevSeg.p2 != null
            val hasH2 = currSeg.p1 != null
            val h1 = prevSeg.p2 ?: anchor
            val h2 = currSeg.p1 ?: anchor

            val nodeType = if (hasH1 && hasH2) {
                val inDir = normOrNull(Vec2(anchor.x - h1.x, anchor.y - h1.y))
                val outDir = normOrNull(Vec2(h2.x - anchor.x, h2.y - anchor.y))
                if (inDir != null && outDir != null && inDir.x * outDir.x + inDir.y * outDir.y > 0.985) {
                    "flat"
                } else {
                    "corner"
                }
            } else {
                "corner"
            }

            pathPoints.add(
                PathPointData(
                    type = nodeType,
                    p = ControlPointData(CoordData(anchor.x, anchor.y), use = true),
                    h1 = ControlPointData(CoordData(h1.x, h1.y), use = hasH1),
                    h2 = ControlPointData(CoordData(h2.x, h2.y), use = hasH2)
                )
            )
        }
        return PathData(name = name, pathPoints = pathPoints)
    }

    private data class Cubic(val p0: Vec2, val p1: Vec2, val p2: Vec2, val p3: Vec2)

    private fun estimateEndTangent(chain: List<Vec2>, fromStart: Boolean): Vec2 {
        val n = chain.size
        return if (fromStart) {
            val p0 = chain[0]
            var i = 1
            while (i < n - 1 && hypot(chain[i].x - p0.x, chain[i].y - p0.y) < 1e-4) i++
            normOrNull(Vec2(chain[i].x - p0.x, chain[i].y - p0.y)) ?: Vec2(1.0, 0.0)
        } else {
            val pn = chain[n - 1]
            var i = n - 2
            while (i > 0 && hypot(chain[i].x - pn.x, chain[i].y - pn.y) < 1e-4) i--
            normOrNull(Vec2(chain[i].x - pn.x, chain[i].y - pn.y)) ?: Vec2(-1.0, 0.0)
        }
    }

    private fun fitCubicChain(
        pts: List<Vec2>,
        first: Int,
        last: Int,
        tHat1: Vec2,
        tHat2: Vec2,
        maxErrorSq: Double,
        depth: Int
    ): List<Cubic> {
        val nPts = last - first + 1
        if (nPts == 2) {
            val p0 = pts[first]
            val p3 = pts[last]
            val dist = hypot(p3.x - p0.x, p3.y - p0.y) / 3.0
            return listOf(
                Cubic(
                    p0,
                    Vec2(p0.x + tHat1.x * dist, p0.y + tHat1.y * dist),
                    Vec2(p3.x + tHat2.x * dist, p3.y + tHat2.y * dist),
                    p3
                )
            )
        }

        val u = chordLengthParameterize(pts, first, last)
        var bez = generateBezier(pts, first, last, u, tHat1, tHat2)
        var (maxErr, splitIdx) = computeMaxError(pts, first, last, bez, u)
        if (maxErr < maxErrorSq) return listOf(bez)

        if (maxErr < maxErrorSq * 16.0 && depth < 6) {
            var uCur = u
            for (iter in 0 until 4) {
                val uPrime = reparameterize(pts, first, last, uCur, bez)
                val nextBez = generateBezier(pts, first, last, uPrime, tHat1, tHat2)
                val (err, sIdx) = computeMaxError(pts, first, last, nextBez, uPrime)
                if (err < maxErr) {
                    bez = nextBez
                    maxErr = err
                    splitIdx = sIdx
                    uCur = uPrime
                    if (maxErr < maxErrorSq) return listOf(bez)
                } else {
                    break
                }
            }
        }

        if (depth >= 6 || splitIdx <= first || splitIdx >= last) {
            return listOf(bez)
        }

        val tCenter = normOrNull(
            Vec2(
                pts[splitIdx - 1].x - pts[splitIdx + 1].x,
                pts[splitIdx - 1].y - pts[splitIdx + 1].y
            )
        ) ?: normOrNull(Vec2(pts[first].x - pts[last].x, pts[first].y - pts[last].y)) ?: Vec2(-1.0, 0.0)

        val left = fitCubicChain(pts, first, splitIdx, tHat1, tCenter, maxErrorSq, depth + 1)
        val right = fitCubicChain(pts, splitIdx, last, Vec2(-tCenter.x, -tCenter.y), tHat2, maxErrorSq, depth + 1)
        return left + right
    }

    private fun chordLengthParameterize(pts: List<Vec2>, first: Int, last: Int): DoubleArray {
        val count = last - first + 1
        val u = DoubleArray(count)
        for (i in 1 until count) {
            u[i] = u[i - 1] + hypot(
                pts[first + i].x - pts[first + i - 1].x,
                pts[first + i].y - pts[first + i - 1].y
            )
        }
        val total = u[count - 1]
        if (total > EPS) {
            for (i in 1 until count) u[i] /= total
        }
        return u
    }

    private fun generateBezier(
        pts: List<Vec2>,
        first: Int,
        last: Int,
        u: DoubleArray,
        tHat1: Vec2,
        tHat2: Vec2
    ): Cubic {
        val p0 = pts[first]
        val p3 = pts[last]
        var c00 = 0.0; var c01 = 0.0; var c11 = 0.0
        var x0 = 0.0; var x1 = 0.0

        val nPts = last - first + 1
        for (i in 0 until nPts) {
            val t = u[i]
            val mt = 1.0 - t
            val b0 = mt * mt * mt
            val b1 = 3.0 * t * mt * mt
            val b2 = 3.0 * t * t * mt
            val b3 = t * t * t

            val a0x = tHat1.x * b1; val a0y = tHat1.y * b1
            val a1x = tHat2.x * b2; val a1y = tHat2.y * b2
            c00 += a0x * a0x + a0y * a0y
            c01 += a0x * a1x + a0y * a1y
            c11 += a1x * a1x + a1y * a1y

            val tmpX = pts[first + i].x - (p0.x * (b0 + b1) + p3.x * (b2 + b3))
            val tmpY = pts[first + i].y - (p0.y * (b0 + b1) + p3.y * (b2 + b3))
            x0 += a0x * tmpX + a0y * tmpY
            x1 += a1x * tmpX + a1y * tmpY
        }

        val det = c00 * c11 - c01 * c01
        val segLen = hypot(p3.x - p0.x, p3.y - p0.y)
        val epsLen = 1e-6 * segLen

        var alphaL = if (abs(det) > 1e-12) (x0 * c11 - c01 * x1) / det else 0.0
        var alphaR = if (abs(det) > 1e-12) (c00 * x1 - x0 * c01) / det else 0.0

        // Guard against flipped or wildly overshot control arms
        if (alphaL < epsLen || alphaR < epsLen || alphaL > segLen * 1.25 || alphaR > segLen * 1.25) {
            val fallback = segLen / 3.0
            alphaL = fallback
            alphaR = fallback
        }
        return Cubic(
            p0,
            Vec2(p0.x + tHat1.x * alphaL, p0.y + tHat1.y * alphaL),
            Vec2(p3.x + tHat2.x * alphaR, p3.y + tHat2.y * alphaR),
            p3
        )
    }

    private fun reparameterize(pts: List<Vec2>, first: Int, last: Int, u: DoubleArray, bez: Cubic): DoubleArray {
        val out = DoubleArray(u.size)
        for (i in u.indices) {
            val p = pts[first + i]
            val t = u[i]
            val q = evalCubic(bez, t)
            val d1 = evalD1(bez, t)
            val d2 = evalD2(bez, t)
            val qmx = q.x - p.x; val qmy = q.y - p.y
            val num = qmx * d1.x + qmy * d1.y
            val den = d1.x * d1.x + d1.y * d1.y + qmx * d2.x + qmy * d2.y
            out[i] = if (abs(den) > 1e-12) (t - num / den).coerceIn(0.0, 1.0) else t
        }
        out[0] = 0.0
        out[out.lastIndex] = 1.0
        return out
    }

    private fun computeMaxError(pts: List<Vec2>, first: Int, last: Int, bez: Cubic, u: DoubleArray): Pair<Double, Int> {
        var maxSq = 0.0
        var splitIdx = (first + last) / 2
        for (i in first + 1 until last) {
            val q = evalCubic(bez, u[i - first])
            val dx = q.x - pts[i].x
            val dy = q.y - pts[i].y
            val dSq = dx * dx + dy * dy
            if (dSq >= maxSq) {
                maxSq = dSq
                splitIdx = i
            }
        }
        return maxSq to splitIdx
    }

    private fun evalCubic(c: Cubic, t: Double): Vec2 {
        val mt = 1.0 - t
        val b0 = mt * mt * mt
        val b1 = 3.0 * mt * mt * t
        val b2 = 3.0 * mt * t * t
        val b3 = t * t * t
        return Vec2(
            b0 * c.p0.x + b1 * c.p1.x + b2 * c.p2.x + b3 * c.p3.x,
            b0 * c.p0.y + b1 * c.p1.y + b2 * c.p2.y + b3 * c.p3.y
        )
    }

    private fun evalD1(c: Cubic, t: Double): Vec2 {
        val mt = 1.0 - t
        return Vec2(
            3.0 * mt * mt * (c.p1.x - c.p0.x) + 6.0 * mt * t * (c.p2.x - c.p1.x) + 3.0 * t * t * (c.p3.x - c.p2.x),
            3.0 * mt * mt * (c.p1.y - c.p0.y) + 6.0 * mt * t * (c.p2.y - c.p1.y) + 3.0 * t * t * (c.p3.y - c.p2.y)
        )
    }

    private fun evalD2(c: Cubic, t: Double): Vec2 {
        val mt = 1.0 - t
        return Vec2(
            6.0 * mt * (c.p2.x - 2.0 * c.p1.x + c.p0.x) + 6.0 * t * (c.p3.x - 2.0 * c.p2.x + c.p1.x),
            6.0 * mt * (c.p2.y - 2.0 * c.p1.y + c.p0.y) + 6.0 * t * (c.p3.y - 2.0 * c.p2.y + c.p1.y)
        )
    }

    private fun isStraightChain(chain: List<Vec2>, tol: Double): Boolean {
        val a = chain.first()
        val b = chain.last()
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < EPS) return true
        for (i in 1 until chain.lastIndex) {
            val p = chain[i]
            val d = abs((p.x - a.x) * dy - (p.y - a.y) * dx) / len
            if (d > tol) return false
        }
        return true
    }

    /**
     * Closed-ring Ramer-Douglas-Peucker simplification that preserves sharp corners and
     * never collapses a closed ring into a degenerate line.
     */
    fun simplifyClosedRdp(poly: List<Vec2>, epsilon: Double): List<Vec2> {
        val n = poly.size
        if (n <= 4 || epsilon <= 0.0) return poly

        // Rotate ring so index 0 is the sharpest corner (or leftmost vertex for smooth circles).
        var startIdx = 0
        var minDot = 2.0
        for (i in 0 until n) {
            val prev = poly[(i - 1 + n) % n]
            val curr = poly[i]
            val next = poly[(i + 1) % n]
            val d1 = normOrNull(Vec2(curr.x - prev.x, curr.y - prev.y)) ?: continue
            val d2 = normOrNull(Vec2(next.x - curr.x, next.y - curr.y)) ?: continue
            val dot = d1.x * d2.x + d1.y * d2.y
            if (dot < minDot) {
                minDot = dot
                startIdx = i
            }
        }
        val rotated = List(n) { poly[(startIdx + it) % n] }
        // Split at vertex farthest from rotated[0] so closed circles keep >= 3 points
        var farIdx = 1
        var farDist = -1.0
        for (i in 1 until n) {
            val d = hypot(rotated[i].x - rotated[0].x, rotated[i].y - rotated[0].y)
            if (d > farDist) {
                farDist = d
                farIdx = i
            }
        }
        val firstHalf = rdpOpen(rotated.subList(0, farIdx + 1), epsilon)
        val secondHalf = rdpOpen(rotated.subList(farIdx, n) + rotated[0], epsilon)
        val combined = firstHalf.dropLast(1) + secondHalf.dropLast(1)
        val cleaned = removeCollinearVertices(dedupClosed(combined), epsilon)
        return if (cleaned.size >= 3) cleaned else poly
    }

    private fun rdpOpen(pts: List<Vec2>, epsilon: Double): List<Vec2> {
        if (pts.size <= 2) return pts
        val keep = BooleanArray(pts.size)
        keep[0] = true
        keep[pts.lastIndex] = true

        fun recurse(s: Int, e: Int) {
            if (e <= s + 1) return
            val a = pts[s]; val b = pts[e]
            val dx = b.x - a.x; val dy = b.y - a.y
            val len = hypot(dx, dy)
            var maxD = -1.0
            var split = s
            for (i in s + 1 until e) {
                val p = pts[i]
                val d = if (len > EPS) abs((p.x - a.x) * dy - (p.y - a.y) * dx) / len else hypot(p.x - a.x, p.y - a.y)
                if (d > maxD) {
                    maxD = d
                    split = i
                }
            }
            if (maxD > epsilon && split > s && split < e) {
                keep[split] = true
                recurse(s, split)
                recurse(split, e)
            }
        }

        recurse(0, pts.lastIndex)
        return pts.filterIndexed { i, _ -> keep[i] }
    }

    private fun removeCollinearVertices(poly: List<Vec2>, epsilon: Double): List<Vec2> {
        var cur = poly
        var changed = true
        while (changed && cur.size > 3) {
            changed = false
            val next = ArrayList<Vec2>(cur.size)
            val m = cur.size
            var i = 0
            var droppedPrev = false
            while (i < m) {
                val prev = if (next.isNotEmpty()) next.last() else cur[(i - 1 + m) % m]
                val curr = cur[i]
                val nxt = cur[(i + 1) % m]
                val dx = nxt.x - prev.x; val dy = nxt.y - prev.y
                val len = hypot(dx, dy)
                val dist = if (len > EPS) abs((curr.x - prev.x) * dy - (curr.y - prev.y) * dx) / len else 0.0
                val along = if (len > EPS) ((curr.x - prev.x) * dx + (curr.y - prev.y) * dy) / (len * len) else -1.0
                if (!droppedPrev && dist <= epsilon && along in 0.0..1.0 && (next.size + (m - i - 1)) >= 3) {
                    changed = true
                    droppedPrev = true
                } else {
                    next.add(curr)
                    droppedPrev = false
                }
                i++
            }
            if (next.size >= 3) cur = next else break
        }
        return cur
    }

    private fun dedupClosed(poly: List<Vec2>): List<Vec2> {
        val out = ArrayList<Vec2>(poly.size)
        for (p in poly) {
            if (out.isEmpty() || hypot(p.x - out.last().x, p.y - out.last().y) > 1e-4) {
                out.add(p)
            }
        }
        if (out.size >= 2 && hypot(out.first().x - out.last().x, out.first().y - out.last().y) <= 1e-4) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    private fun mid(a: Vec2, b: Vec2) = Vec2((a.x + b.x) * 0.5, (a.y + b.y) * 0.5)
    private fun normOrNull(v: Vec2): Vec2? {
        val l = hypot(v.x, v.y)
        return if (l > EPS) Vec2(v.x / l, v.y / l) else null
    }
}
