package com.glyphrstudio.mobile.core.geometry.clipper

import com.glyphrstudio.mobile.core.geometry.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-JVM topological 2D polygon union (FillRule.NonZero) and miter-limited offset engine.
 *
 * Designed specifically for glyph contours in font space:
 * - Resolves overlapping positive shapes and mixed CW/CCW windings cleanly.
 * - Uses Minkowski edge-rectangle + convex miter-wedge union for outward offsets and
 *   exact complement duality (`erode(P, d) = ~expand(~P, d)`) for inward offsets,
 *   guaranteeing zero swallowtails, zero spikes, and clean collapse of concave corners
 *   and colliding arms/counters.
 */
object PolygonClipper {

    private const val EPS = 1e-7
    private const val SNAP_EPS = 1e-4
    private const val MIN_LOOP_AREA = 1e-6

    private data class CellKey(val x: Long, val y: Long)

    private data class Edge(
        val a: Vec2,
        val b: Vec2,
        val minX: Double,
        val maxX: Double,
        val minY: Double,
        val maxY: Double
    )

    private data class UndirectedKey(val u: Int, val v: Int)

    private data class AtomicSeg(
        val u: Int,
        val v: Int,
        val a: Vec2,
        val b: Vec2,
        val mult: Int,
        val minX: Double,
        val maxX: Double,
        val minY: Double,
        val maxY: Double
    )

    /**
     * Computes the NonZero boolean union of [paths].
     * Returned outer contours are strictly CCW (positive signed area) and holes are CW (negative area).
     */
    fun unionNonZero(paths: List<List<Vec2>>): List<List<Vec2>> {
        val rawEdges = collectEdges(paths)
        if (rawEdges.isEmpty()) return emptyList()

        // Step 1: Collect split parameters for every edge via bbox-sorted sweep.
        val order = rawEdges.indices.sortedBy { rawEdges[it].minX }
        val splits = Array(rawEdges.size) { mutableListOf(0.0, 1.0) }

        for (oi in order.indices) {
            val i = order[oi]
            val ei = rawEdges[i]
            val dix = ei.b.x - ei.a.x
            val diy = ei.b.y - ei.a.y
            val lenI2 = dix * dix + diy * diy
            if (lenI2 < EPS * EPS) continue
            val lenI = kotlin.math.sqrt(lenI2)

            for (oj in oi + 1 until order.size) {
                val j = order[oj]
                val ej = rawEdges[j]
                if (ej.minX > ei.maxX + SNAP_EPS) break
                if (ej.maxY < ei.minY - SNAP_EPS || ej.minY > ei.maxY + SNAP_EPS) continue

                val djx = ej.b.x - ej.a.x
                val djy = ej.b.y - ej.a.y
                val lenJ2 = djx * djx + djy * djy
                if (lenJ2 < EPS * EPS) continue
                val lenJ = kotlin.math.sqrt(lenJ2)

                val cross = dix * djy - diy * djx
                val tTol = SNAP_EPS / lenI
                val uTol = SNAP_EPS / lenJ

                if (abs(cross) > 1e-8 * lenI * lenJ) {
                    val rx = ej.a.x - ei.a.x
                    val ry = ej.a.y - ei.a.y
                    val t = (rx * djy - ry * djx) / cross
                    val u = (rx * diy - ry * dix) / cross
                    if (t in -tTol..(1.0 + tTol) && u in -uTol..(1.0 + uTol)) {
                        val tc = t.coerceIn(0.0, 1.0)
                        val uc = u.coerceIn(0.0, 1.0)
                        if (tc > EPS && tc < 1.0 - EPS) splits[i].add(tc)
                        if (uc > EPS && uc < 1.0 - EPS) splits[j].add(uc)
                    }
                } else {
                    // Collinear / overlapping check
                    val distA = abs((ej.a.x - ei.a.x) * diy - (ej.a.y - ei.a.y) * dix) / lenI
                    val distB = abs((ej.b.x - ei.a.x) * diy - (ej.b.y - ei.a.y) * dix) / lenI
                    val dA2 = abs((ei.a.x - ej.a.x) * djy - (ei.a.y - ej.a.y) * djx) / lenJ
                    val dB2 = abs((ei.b.x - ej.a.x) * djy - (ei.b.y - ej.a.y) * djx) / lenJ
                    if (distA <= SNAP_EPS || distB <= SNAP_EPS || dA2 <= SNAP_EPS || dB2 <= SNAP_EPS) {
                        val t0 = ((ej.a.x - ei.a.x) * dix + (ej.a.y - ei.a.y) * diy) / lenI2
                        val t1 = ((ej.b.x - ei.a.x) * dix + (ej.b.y - ei.a.y) * diy) / lenI2
                        if (t0 > tTol && t0 < 1.0 - tTol && distA <= SNAP_EPS) splits[i].add(t0)
                        if (t1 > tTol && t1 < 1.0 - tTol && distB <= SNAP_EPS) splits[i].add(t1)

                        val u0 = ((ei.a.x - ej.a.x) * djx + (ei.a.y - ej.a.y) * djy) / lenJ2
                        val u1 = ((ei.b.x - ej.a.x) * djx + (ei.b.y - ej.a.y) * djy) / lenJ2
                        if (u0 > uTol && u0 < 1.0 - uTol && dA2 <= SNAP_EPS) splits[j].add(u0)
                        if (u1 > uTol && u1 < 1.0 - uTol && dB2 <= SNAP_EPS) splits[j].add(u1)
                    }
                }
            }
        }

        // Step 2: Canonical vertex clustering (Long cell keys prevent overflow at extreme scales).
        val vertices = mutableListOf<Vec2>()
        val grid = HashMap<CellKey, MutableList<Int>>()
        val invCell = 1.0 / SNAP_EPS

        fun intern(pt: Vec2): Int {
            val cx = kotlin.math.floor(pt.x * invCell).toLong()
            val cy = kotlin.math.floor(pt.y * invCell).toLong()
            var bestId = -1
            var bestDist = SNAP_EPS
            for (dx in -1L..1L) {
                for (dy in -1L..1L) {
                    val bucket = grid[CellKey(cx + dx, cy + dy)] ?: continue
                    for (id in bucket) {
                        val v = vertices[id]
                        val d = hypot(pt.x - v.x, pt.y - v.y)
                        if (d < bestDist) {
                            bestDist = d
                            bestId = id
                        }
                    }
                }
            }
            if (bestId >= 0) return bestId
            val id = vertices.size
            vertices.add(pt)
            grid.getOrPut(CellKey(cx, cy)) { mutableListOf() }.add(id)
            return id
        }

        // Step 3: Build atomic undirected segments with exact net signed multiplicity.
        val edgeMult = HashMap<UndirectedKey, Int>(rawEdges.size * 2)
        for (i in rawEdges.indices) {
            val e = rawEdges[i]
            val ts = splits[i]
            ts.sort()
            var prevT = ts[0]
            var prevId = intern(e.a)
            for (k in 1 until ts.size) {
                val t = ts[k]
                if (t - prevT < EPS) continue
                val pt = if (t >= 1.0 - EPS) e.b else Vec2(e.a.x + (e.b.x - e.a.x) * t, e.a.y + (e.b.y - e.a.y) * t)
                val nextId = intern(pt)
                if (nextId != prevId) {
                    if (prevId < nextId) {
                        val key = UndirectedKey(prevId, nextId)
                        edgeMult[key] = (edgeMult[key] ?: 0) + 1
                    } else {
                        val key = UndirectedKey(nextId, prevId)
                        edgeMult[key] = (edgeMult[key] ?: 0) - 1
                    }
                }
                prevT = t
                prevId = nextId
            }
        }

        val atomicSegs = ArrayList<AtomicSeg>(edgeMult.size)
        for ((key, mult) in edgeMult) {
            if (mult == 0) continue
            val a = vertices[key.u]
            val b = vertices[key.v]
            atomicSegs.add(
                AtomicSeg(
                    u = key.u,
                    v = key.v,
                    a = a,
                    b = b,
                    mult = mult,
                    minX = min(a.x, b.x),
                    maxX = max(a.x, b.x),
                    minY = min(a.y, b.y),
                    maxY = max(a.y, b.y)
                )
            )
        }
        if (atomicSegs.isEmpty()) return emptyList()

        // Sort atomic segs by maxX desc? Actually by minY for fast ray-cast winding lookups.
        val segsByMinY = atomicSegs.sortedBy { it.minY }

        fun windingAt(px: Double, py: Double): Int {
            var wn = 0
            for (s in segsByMinY) {
                if (s.minY > py) break
                if (s.maxY < py) continue
                val ax = s.a.x; val ay = s.a.y
                val bx = s.b.x; val by = s.b.y
                // Exact signed winding contribution using mult (a->b has multiplicity s.mult)
                if (ay <= py) {
                    if (by > py) {
                        val isLeft = (bx - ax) * (py - ay) - (px - ax) * (by - ay)
                        if (isLeft > 0.0) wn += s.mult
                    }
                } else {
                    if (by <= py) {
                        val isLeft = (bx - ax) * (py - ay) - (px - ax) * (by - ay)
                        if (isLeft < 0.0) wn -= s.mult
                    }
                }
            }
            return wn
        }

        // Step 4: Keep only boundary half-edges where NonZero winding transitions between 0 and != 0.
        // Orient every kept half-edge so filled ink lies on its LEFT (outer CCW, hole CW).
        val outAdj = HashMap<Int, MutableList<Int>>()
        fun addDirected(from: Int, to: Int) {
            outAdj.getOrPut(from) { mutableListOf() }.add(to)
        }

        for (sIdx in atomicSegs.indices) {
            val s = atomicSegs[sIdx]
            val dx = s.b.x - s.a.x
            val dy = s.b.y - s.a.y
            val len = hypot(dx, dy)
            if (len < EPS) continue

            val nx = -dy / len
            val ny = dx / len

            // Adaptive safe probe distance; retry shifted t if a non-incident edge lies within EPS of the midpoint.
            var mx = 0.5 * (s.a.x + s.b.x)
            var my = 0.5 * (s.a.y + s.b.y)
            var probe = min(1e-2, 0.25 * len)
            for (tSample in doubleArrayOf(0.5, 0.37, 0.63)) {
                val tx = s.a.x + dx * tSample
                val ty = s.a.y + dy * tSample
                var curProbe = min(1e-2, 0.25 * len)
                var hitZero = false
                for (oIdx in atomicSegs.indices) {
                    if (oIdx == sIdx) continue
                    val o = atomicSegs[oIdx]
                    if (tx < o.minX - curProbe || tx > o.maxX + curProbe || ty < o.minY - curProbe || ty > o.maxY + curProbe) continue
                    val d = pointToSegmentDist(tx, ty, o.a.x, o.a.y, o.b.x, o.b.y)
                    if (d <= EPS) {
                        hitZero = true
                        break
                    }
                    if (d * 0.4 < curProbe) {
                        curProbe = d * 0.4
                    }
                }
                mx = tx; my = ty; probe = curProbe
                if (!hitZero) break
            }
            probe = max(probe, 1e-7)

            val wLeft = windingAt(mx + nx * probe, my + ny * probe)
            val wRight = windingAt(mx - nx * probe, my - ny * probe)
            val inLeft = wLeft != 0
            val inRight = wRight != 0
            if (inLeft && !inRight) {
                addDirected(s.u, s.v)
            } else if (!inLeft && inRight) {
                addDirected(s.v, s.u)
            }
        }

        if (outAdj.isEmpty()) return emptyList()

        // Step 5: Trace simple closed boundary loops.
        // At pinch vertices (outDegree > 1), pick sharpest LEFT turn (largest CCW angle from back vector)
        // so ink stays strictly on the left without producing figure-8 loops.
        val used = HashSet<Long>()
        fun edgeKey(u: Int, v: Int): Long = (u.toLong() shl 32) xor (v.toLong() and 0xFFFFFFFFL)

        val loops = mutableListOf<List<Vec2>>()
        val startKeys = outAdj.keys.sorted()
        for (startU in startKeys) {
            val neighbors = outAdj[startU] ?: continue
            for (startV in neighbors) {
                if (!used.add(edgeKey(startU, startV))) continue
                val poly = mutableListOf(vertices[startU])
                var prev = startU
                var curr = startV
                var guard = 0
                val maxSteps = atomicSegs.size + 8
                while (curr != startU && guard++ < maxSteps) {
                    poly.add(vertices[curr])
                    val cands = outAdj[curr]?.filter { edgeKey(curr, it) !in used } ?: emptyList()
                    if (cands.isEmpty()) break
                    val next = if (cands.size == 1) {
                        cands[0]
                    } else {
                        val vPrev = vertices[prev]
                        val vCurr = vertices[curr]
                        val backAngle = atan2(vPrev.y - vCurr.y, vPrev.x - vCurr.x)
                        cands.maxBy { cand ->
                            val vCand = vertices[cand]
                            var ccw = atan2(vCand.y - vCurr.y, vCand.x - vCurr.x) - backAngle
                            while (ccw < 0.0) ccw += 2.0 * PI
                            while (ccw >= 2.0 * PI) ccw -= 2.0 * PI
                            ccw
                        }
                    }
                    used.add(edgeKey(curr, next))
                    prev = curr
                    curr = next
                }
                if (curr == startU && poly.size >= 3 && abs(signedArea(poly)) > MIN_LOOP_AREA) {
                    loops.add(cleanCollinearMicro(poly))
                }
            }
        }
        return loops.filter { it.size >= 3 && abs(signedArea(it)) > MIN_LOOP_AREA }
    }

    /**
     * Anisotropic topological offset supporting arbitrary independent ([dx], [dy]):
     * - Pure X or pure Y uses exact 1D Minkowski segment sweep (zero orthogonal distortion).
     * - Same-sign (X, Y) with moderate ratio uses affine-isotropic offsetting.
     * - Opposite-sign or extreme-ratio (X, Y) runs two clean distortion-free 1D/isotropic passes.
     */
    fun offsetPolygonXY(
        paths: List<List<Vec2>>,
        dx: Double,
        dy: Double,
        miterLimit: Double = 3.5
    ): List<List<Vec2>> {
        if (paths.isEmpty()) return emptyList()
        val hasX = abs(dx) >= 0.05
        val hasY = abs(dy) >= 0.05
        if (!hasX && !hasY) return paths

        val normalized = unionNonZero(paths)
        if (normalized.isEmpty()) return emptyList()

        fun offsetIsotropic(input: List<List<Vec2>>, ox: Double, oy: Double, sign: Double): List<List<Vec2>> {
            val ax = max(abs(ox), 0.05)
            val ay = max(abs(oy), 0.05)
            val invScaled = input.map { poly -> poly.map { Vec2(it.x / ax, it.y / ay) } }
            val out = offsetPolygon(invScaled, delta = sign * 1.0, miterLimit = miterLimit)
            return out.map { poly -> poly.map { Vec2(it.x * ax, it.y * ay) } }
        }

        fun offsetAxis(input: List<List<Vec2>>, amount: Double, xAxis: Boolean): List<List<Vec2>> {
            if (input.isEmpty() || abs(amount) < 0.05) return input
            val norm = unionNonZero(input)
            if (norm.isEmpty()) return emptyList()
            return if (amount > 0.0) {
                expandNormalized1D(norm, amount, xAxis)
            } else {
                erodeNormalized1D(norm, -amount, xAxis)
            }
        }

        return when {
            hasX && !hasY -> offsetAxis(normalized, dx, xAxis = true)
            !hasX && hasY -> offsetAxis(normalized, dy, xAxis = false)
            dx * dy > 0.0 -> {
                val ratio = max(abs(dx), abs(dy)) / min(abs(dx), abs(dy))
                if (ratio <= 25.0) {
                    offsetIsotropic(normalized, dx, dy, if (dx > 0.0) 1.0 else -1.0)
                } else {
                    val p1 = offsetAxis(normalized, dx, xAxis = true)
                    offsetAxis(p1, dy, xAxis = false)
                }
            }
            dx > 0.0 -> {
                val p1 = offsetAxis(normalized, dx, xAxis = true)
                offsetAxis(p1, dy, xAxis = false)
            }
            else -> {
                val p1 = offsetAxis(normalized, dy, xAxis = false)
                offsetAxis(p1, dx, xAxis = true)
            }
        }
    }

    private fun expandNormalized1D(
        contours: List<List<Vec2>>,
        absDelta: Double,
        xAxis: Boolean
    ): List<List<Vec2>> {
        val shapes = ArrayList<List<Vec2>>(contours.size * 4)
        shapes.addAll(contours)
        for (poly in contours) {
            val n = poly.size
            if (n < 3) continue
            for (i in 0 until n) {
                val a = poly[i]
                val b = poly[(i + 1) % n]
                val dx = b.x - a.x
                val dy = b.y - a.y
                if (xAxis) {
                    // Exact Minkowski sum e ⊕ [-d, +d]×{0} on outward side (sign(nx) = sign(dy))
                    if (abs(dy) < EPS) continue
                    val sx = if (dy > 0.0) absDelta else -absDelta
                    shapes.add(listOf(a, Vec2(a.x + sx, a.y), Vec2(b.x + sx, b.y), b))
                } else {
                    // Exact Minkowski sum e ⊕ {0}×[-d, +d] on outward side (sign(ny) = -sign(dx))
                    if (abs(dx) < EPS) continue
                    val sy = if (dx < 0.0) absDelta else -absDelta
                    shapes.add(listOf(a, Vec2(a.x, a.y + sy), Vec2(b.x, b.y + sy), b))
                }
            }
        }
        return unionNonZero(shapes)
    }

    private fun erodeNormalized1D(
        contours: List<List<Vec2>>,
        absDelta: Double,
        xAxis: Boolean
    ): List<List<Vec2>> {
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (poly in contours) {
            for (p in poly) {
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        if (!minX.isFinite()) return emptyList()
        val pad = absDelta * 2.0 + 20.0
        val boxMinX = minX - pad
        val boxMaxX = maxX + pad
        val boxMinY = minY - pad
        val boxMaxY = maxY + pad
        val outerBox = listOf(
            Vec2(boxMinX, boxMinY),
            Vec2(boxMaxX, boxMinY),
            Vec2(boxMaxX, boxMaxY),
            Vec2(boxMinX, boxMaxY)
        )
        val complement = ArrayList<List<Vec2>>(contours.size + 1)
        complement.add(outerBox)
        for (poly in contours) complement.add(poly.asReversed())
        val expandedComp = expandNormalized1D(complement, absDelta, xAxis)
        if (expandedComp.isEmpty()) return emptyList()

        val result = ArrayList<List<Vec2>>(expandedComp.size)
        for (poly in expandedComp) {
            var pMinX = Double.POSITIVE_INFINITY
            var pMaxX = Double.NEGATIVE_INFINITY
            for (p in poly) {
                if (p.x < pMinX) pMinX = p.x
                if (p.x > pMaxX) pMaxX = p.x
            }
            if (pMinX <= boxMinX + 1.0 && pMaxX >= boxMaxX - 1.0) continue
            result.add(poly.asReversed())
        }
        return result
    }

    /**
     * Offsets normalized closed contours (outer CCW, holes CW) by [delta] using miter-limited joins.
     * - Positive [delta] expands ink outward.
     * - Negative [delta] erodes ink inward via exact complement duality.
     */
    fun offsetPolygon(
        paths: List<List<Vec2>>,
        delta: Double,
        miterLimit: Double = 3.5
    ): List<List<Vec2>> {
        if (paths.isEmpty() || !delta.isFinite() || abs(delta) < 1e-5) return paths
        val normalized = unionNonZero(paths)
        if (normalized.isEmpty()) return emptyList()

        return if (delta > 0.0) {
            expandNormalized(normalized, delta, miterLimit)
        } else {
            erodeNormalized(normalized, -delta, miterLimit)
        }
    }

    private fun expandNormalized(
        contours: List<List<Vec2>>,
        delta: Double,
        miterLimit: Double
    ): List<List<Vec2>> {
        val shapes = ArrayList<List<Vec2>>(contours.size * 5)
        shapes.addAll(contours)

        val effMiter = max(1.0, miterLimit)
        for (poly in contours) {
            val n = poly.size
            if (n < 3) continue
            for (i in 0 until n) {
                val a = poly[i]
                val b = poly[(i + 1) % n]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val len = hypot(dx, dy)
                if (len < EPS) continue
                // Right-hand outward normal for both CCW outer and CW hole contours
                val nx = dy / len
                val ny = -dx / len
                val aOff = Vec2(a.x + nx * delta, a.y + ny * delta)
                val bOff = Vec2(b.x + nx * delta, b.y + ny * delta)
                // CCW winding (+1) rectangle covering [a -> b] shifted outward by delta
                shapes.add(listOf(a, aOff, bOff, b))
            }

            // Fill convex corners (where cross(d1, d2) > 0) with exact CCW miter-clipped wedges
            for (i in 0 until n) {
                val prev = poly[(i - 1 + n) % n]
                val curr = poly[i]
                val next = poly[(i + 1) % n]
                val d1x = curr.x - prev.x; val d1y = curr.y - prev.y
                val d2x = next.x - curr.x; val d2y = next.y - curr.y
                val l1 = hypot(d1x, d1y); val l2 = hypot(d2x, d2y)
                if (l1 < EPS || l2 < EPS) continue
                val t1x = d1x / l1; val t1y = d1y / l1
                val t2x = d2x / l2; val t2y = d2y / l2
                val cross = t1x * t2y - t1y * t2x
                if (cross <= 1e-6) continue // Concave or collinear: rectangles already overlap/meet

                val n1x = t1y; val n1y = -t1x
                val n2x = t2y; val n2y = -t2x
                val p1 = Vec2(curr.x + n1x * delta, curr.y + n1y * delta)
                val p2 = Vec2(curr.x + n2x * delta, curr.y + n2y * delta)

                // Exact miter intersection of offset lines (p1 + s*t1) and (p2 + u*t2)
                val rx = p2.x - p1.x; val ry = p2.y - p1.y
                val s = (rx * t2y - ry * t2x) / cross
                val miter = Vec2(p1.x + t1x * s, p1.y + t1y * s)
                val miterDist = hypot(miter.x - curr.x, miter.y - curr.y)

                if (miterDist <= effMiter * delta && s > -EPS) {
                    shapes.add(listOf(curr, p1, miter, p2))
                } else {
                    // SVG2 miter-clip along unit bisector at distance effMiter * delta
                    val bx = n1x + n2x; val by = n1y + n2y
                    val bl = hypot(bx, by)
                    if (bl > 1e-6) {
                        val bnx = bx / bl; val bny = by / bl
                        val clipDist = effMiter * delta
                        val cx = curr.x + bnx * clipDist
                        val cy = curr.y + bny * clipDist
                        // Intersect clip line (dot(q - c, b) = 0) with both offset rays
                        val d1 = t1x * bnx + t1y * bny
                        val d2 = t2x * bnx + t2y * bny
                        val c1 = if (abs(d1) > 1e-6) {
                            val u1 = ((cx - p1.x) * bnx + (cy - p1.y) * bny) / d1
                            if (u1 >= 0.0) Vec2(p1.x + t1x * u1, p1.y + t1y * u1) else p1
                        } else p1
                        val c2 = if (abs(d2) > 1e-6) {
                            val u2 = ((cx - p2.x) * bnx + (cy - p2.y) * bny) / d2
                            if (u2 <= 0.0) Vec2(p2.x + t2x * u2, p2.y + t2y * u2) else p2
                        } else p2
                        val wedge = mutableListOf(curr, p1)
                        if (hypot(c1.x - p1.x, c1.y - p1.y) > EPS) wedge.add(c1)
                        if (hypot(c2.x - wedge.last().x, c2.y - wedge.last().y) > EPS) wedge.add(c2)
                        if (hypot(p2.x - wedge.last().x, p2.y - wedge.last().y) > EPS) wedge.add(p2)
                        if (wedge.size >= 3 && signedArea(wedge) > 1e-6) {
                            shapes.add(wedge)
                        }
                    } else {
                        // Near-180° fallback bevel
                        if (signedArea(listOf(curr, p1, p2)) > 1e-6) {
                            shapes.add(listOf(curr, p1, p2))
                        }
                    }
                }
            }
        }
        return unionNonZero(shapes)
    }

    private fun erodeNormalized(
        contours: List<List<Vec2>>,
        absDelta: Double,
        miterLimit: Double
    ): List<List<Vec2>> {
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (poly in contours) {
            for (p in poly) {
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        if (!minX.isFinite()) return emptyList()
        val pad = absDelta * max(2.0, miterLimit) + 20.0
        val boxMinX = minX - pad
        val boxMaxX = maxX + pad
        val boxMinY = minY - pad
        val boxMaxY = maxY + pad
        val outerBox = listOf(
            Vec2(boxMinX, boxMinY),
            Vec2(boxMaxX, boxMinY),
            Vec2(boxMaxX, boxMaxY),
            Vec2(boxMinX, boxMaxY)
        )
        // Complement = CCW outerBox + reversed normalized contours
        val complement = ArrayList<List<Vec2>>(contours.size + 1)
        complement.add(outerBox)
        for (poly in contours) {
            complement.add(poly.asReversed())
        }
        val expandedComp = expandNormalized(complement, absDelta, miterLimit)
        if (expandedComp.isEmpty()) return emptyList()

        // Drop the outermost enclosing box contour and reverse remaining contours back to ink winding
        val result = ArrayList<List<Vec2>>(expandedComp.size)
        for (poly in expandedComp) {
            var pMinX = Double.POSITIVE_INFINITY
            var pMaxX = Double.NEGATIVE_INFINITY
            for (p in poly) {
                if (p.x < pMinX) pMinX = p.x
                if (p.x > pMaxX) pMaxX = p.x
            }
            if (pMinX <= boxMinX + 1.0 && pMaxX >= boxMaxX - 1.0) continue
            result.add(poly.asReversed())
        }
        return result
    }

    private fun collectEdges(paths: List<List<Vec2>>): List<Edge> {
        val out = ArrayList<Edge>()
        for (raw in paths) {
            val cleaned = cleanCollinearMicro(raw)
            if (cleaned.size < 3) continue
            for (i in cleaned.indices) {
                val a = cleaned[i]
                val b = cleaned[(i + 1) % cleaned.size]
                if (hypot(b.x - a.x, b.y - a.y) < EPS) continue
                out.add(Edge(a, b, min(a.x, b.x), max(a.x, b.x), min(a.y, b.y), max(a.y, b.y)))
            }
        }
        return out
    }

    private fun cleanCollinearMicro(poly: List<Vec2>): List<Vec2> {
        val out = ArrayList<Vec2>(poly.size)
        for (p in poly) {
            if (out.isEmpty() || hypot(p.x - out.last().x, p.y - out.last().y) > EPS) {
                out.add(p)
            }
        }
        if (out.size >= 2 && hypot(out.first().x - out.last().x, out.first().y - out.last().y) <= EPS) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    private fun pointToSegmentDist(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < EPS * EPS) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (ax + dx * t), py - (ay + dy * t))
    }

    fun signedArea(poly: List<Vec2>): Double {
        if (poly.size < 3) return 0.0
        var sum = 0.0
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum * 0.5
    }
}
