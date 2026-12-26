package com.glyphrstudio.mobile.core.geometry

import com.glyphrstudio.mobile.core.geometry.clipper.BezierRefitter
import com.glyphrstudio.mobile.core.geometry.clipper.PolygonClipper
import com.glyphrstudio.mobile.core.model.PathData
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class BooleanMode {
    UNION,
    SUBTRACT,
    INTERSECT,
    EXCLUDE
}

/**
 * Pure-JVM general 2D polygon boolean engine for glyph contours.
 *
 * Uses normalized NonZero winding preprocessing via [PolygonClipper.unionNonZero],
 * sweep-line edge subdivision (including collinear overlaps), exact winding-classified
 * atomic sub-segments, sharpest-left-turn loop tracing, and cubic Bézier refitting via
 * [BezierRefitter.refitClosedPolygon].
 */
object BooleanOps {

    private const val EPS = 1e-7
    private const val SNAP_EPS = 1e-4
    private const val MIN_LOOP_AREA = 0.5

    private data class CellKey(val x: Long, val y: Long)

    private data class UndirectedKey(val u: Int, val v: Int)

    private data class TaggedEdge(
        val a: Vec2,
        val b: Vec2,
        val src: Int, // 0 = A, 1 = B
        val minX: Double,
        val maxX: Double,
        val minY: Double,
        val maxY: Double
    )

    private data class AtomicEdge(
        val u: Int,
        val v: Int,
        val a: Vec2,
        val b: Vec2,
        val multA: Int,
        val multB: Int,
        val minX: Double,
        val maxX: Double,
        val minY: Double,
        val maxY: Double
    )

    /**
     * Applies [mode] across [paths].
     *
     * For [BooleanMode.SUBTRACT], subtracts all closed shapes after index 0 from the first
     * closed shape (`paths[0] - paths[1..n]`). Open paths (`!isClosed`) are passed through
     * untouched. Shapes with non-finite coordinates are safely ignored.
     */
    fun apply(paths: List<PathData>, mode: BooleanMode): List<PathData> = when (mode) {
        BooleanMode.UNION -> union(paths)
        BooleanMode.SUBTRACT -> subtract(paths)
        BooleanMode.INTERSECT -> intersect(paths)
        BooleanMode.EXCLUDE -> exclude(paths)
    }

    /**
     * Computes the NonZero boolean union of closed shapes in [paths].
     * Open paths are passed through untouched.
     */
    fun union(paths: List<PathData>): List<PathData> {
        val (closed, open) = partitionPaths(paths)
        if (closed.isEmpty()) return open
        val polys = closed.mapNotNull { flattenIfValid(it) }
        if (polys.isEmpty()) return open
        val merged = PolygonClipper.unionNonZero(polys)
        val baseName = closed.first().name
        return refitPolygons(merged, baseName) + open
    }

    /**
     * Subtracts all closed shapes after index 0 from the first closed shape
     * (`paths[0] - paths[1..n]`). Open paths are passed through untouched.
     */
    fun subtract(paths: List<PathData>): List<PathData> {
        val (closed, open) = partitionPaths(paths)
        if (closed.size < 2) return closed + open
        return subtract(listOf(closed.first()), closed.drop(1)) + open
    }

    /**
     * Subtracts all closed shapes in [cutouts] from the union of closed shapes in [base].
     * Open paths in [base] are passed through untouched; open paths in [cutouts] are ignored.
     */
    fun subtract(base: List<PathData>, cutouts: List<PathData>): List<PathData> {
        val (baseClosed, baseOpen) = partitionPaths(base)
        if (baseClosed.isEmpty()) return baseOpen
        val (cutoutClosed, _) = partitionPaths(cutouts)
        val basePolys = baseClosed.mapNotNull { flattenIfValid(it) }
        if (basePolys.isEmpty()) return baseOpen
        val cutoutPolys = cutoutClosed.mapNotNull { flattenIfValid(it) }
        val resultPolys = if (cutoutPolys.isEmpty()) {
            PolygonClipper.unionNonZero(basePolys)
        } else {
            booleanPolygons(basePolys, cutoutPolys, BooleanMode.SUBTRACT)
        }
        val baseName = baseClosed.first().name
        return refitPolygons(resultPolys, baseName) + baseOpen
    }

    /**
     * Computes the pairwise boolean intersection across all closed shapes in [paths].
     * Open paths are passed through untouched.
     */
    fun intersect(paths: List<PathData>): List<PathData> {
        val (closed, open) = partitionPaths(paths)
        if (closed.isEmpty()) return open
        val polySets = closed.mapNotNull { path ->
            flattenIfValid(path)?.let { listOf(it) }
        }
        if (polySets.isEmpty()) return open
        var acc = PolygonClipper.unionNonZero(polySets[0])
        for (i in 1 until polySets.size) {
            if (acc.isEmpty()) break
            acc = booleanPolygons(acc, polySets[i], BooleanMode.INTERSECT)
        }
        val baseName = closed.first().name
        return refitPolygons(acc, baseName) + open
    }

    /**
     * Computes the symmetric difference (XOR) folded across all closed shapes in [paths].
     * Open paths are passed through untouched.
     */
    fun exclude(paths: List<PathData>): List<PathData> {
        val (closed, open) = partitionPaths(paths)
        if (closed.isEmpty()) return open
        val polySets = closed.mapNotNull { path ->
            flattenIfValid(path)?.let { listOf(it) }
        }
        if (polySets.isEmpty()) return open
        var acc = PolygonClipper.unionNonZero(polySets[0])
        for (i in 1 until polySets.size) {
            acc = booleanPolygons(acc, polySets[i], BooleanMode.EXCLUDE)
        }
        val baseName = closed.first().name
        return refitPolygons(acc, baseName) + open
    }

    /**
     * Pure polygon-level boolean operation returning normalized contours (outer CCW +1, holes CW -1).
     */
    internal fun booleanPolygons(
        rawA: List<List<Vec2>>,
        rawB: List<List<Vec2>>,
        mode: BooleanMode,
        minLoopArea: Double = MIN_LOOP_AREA
    ): List<List<Vec2>> {
        val cleanA = sanitizePolygons(rawA)
        val cleanB = sanitizePolygons(rawB)
        val setA = if (cleanA.isEmpty()) emptyList() else PolygonClipper.unionNonZero(cleanA)
        val setB = if (cleanB.isEmpty()) emptyList() else PolygonClipper.unionNonZero(cleanB)

        when (mode) {
            BooleanMode.UNION -> {
                if (setA.isEmpty()) return setB
                if (setB.isEmpty()) return setA
                return PolygonClipper.unionNonZero(setA + setB)
                    .filter { abs(PolygonClipper.signedArea(it)) >= minLoopArea }
            }
            BooleanMode.SUBTRACT -> {
                if (setA.isEmpty()) return emptyList()
                if (setB.isEmpty()) return setA.filter { abs(PolygonClipper.signedArea(it)) >= minLoopArea }
            }
            BooleanMode.INTERSECT -> {
                if (setA.isEmpty() || setB.isEmpty()) return emptyList()
            }
            BooleanMode.EXCLUDE -> {
                if (setA.isEmpty()) return setB.filter { abs(PolygonClipper.signedArea(it)) >= minLoopArea }
                if (setB.isEmpty()) return setA.filter { abs(PolygonClipper.signedArea(it)) >= minLoopArea }
            }
        }

        val boxA = polygonSetBounds(setA)
        val boxB = polygonSetBounds(setB)
        val disjoint = boxA == null || boxB == null ||
            boxA.maxX < boxB.minX - SNAP_EPS || boxB.maxX < boxA.minX - SNAP_EPS ||
            boxA.maxY < boxB.minY - SNAP_EPS || boxB.maxY < boxA.minY - SNAP_EPS
        if (disjoint) {
            return when (mode) {
                BooleanMode.SUBTRACT -> setA.filter { abs(PolygonClipper.signedArea(it)) >= minLoopArea }
                BooleanMode.INTERSECT -> emptyList()
                BooleanMode.EXCLUDE -> normalizePolygonWinding(setA + setB)
                    .filter { abs(PolygonClipper.signedArea(it)) >= minLoopArea }
                BooleanMode.UNION -> normalizePolygonWinding(setA + setB)
                    .filter { abs(PolygonClipper.signedArea(it)) >= minLoopArea }
            }
        }

        val rawEdges = ArrayList<TaggedEdge>()
        collectTaggedEdges(setA, src = 0, out = rawEdges)
        collectTaggedEdges(setB, src = 1, out = rawEdges)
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
            val lenI = sqrt(lenI2)

            for (oj in oi + 1 until order.size) {
                val j = order[oj]
                val ej = rawEdges[j]
                if (ej.minX > ei.maxX + SNAP_EPS) break
                if (ej.maxY < ei.minY - SNAP_EPS || ej.minY > ei.maxY + SNAP_EPS) continue

                val djx = ej.b.x - ej.a.x
                val djy = ej.b.y - ej.a.y
                val lenJ2 = djx * djx + djy * djy
                if (lenJ2 < EPS * EPS) continue
                val lenJ = sqrt(lenJ2)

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

        // Step 2: Canonical vertex clustering with Long grid cell keys.
        val vertices = mutableListOf<Vec2>()
        val grid = HashMap<CellKey, MutableList<Int>>()
        val invCell = 1.0 / SNAP_EPS

        fun intern(pt: Vec2): Int {
            val cx = floor(pt.x * invCell).toLong()
            val cy = floor(pt.y * invCell).toLong()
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

        // Step 3: Build deduplicated atomic undirected segments with separate signed multiplicities for A and B.
        val multAMap = HashMap<UndirectedKey, Int>(rawEdges.size * 2)
        val multBMap = HashMap<UndirectedKey, Int>(rawEdges.size * 2)
        val allKeys = LinkedHashSet<UndirectedKey>(rawEdges.size * 2)

        for (i in rawEdges.indices) {
            val e = rawEdges[i]
            val targetMap = if (e.src == 0) multAMap else multBMap
            val ts = splits[i]
            ts.sort()
            var prevT = ts[0]
            var prevId = intern(e.a)
            for (k in 1 until ts.size) {
                val t = ts[k]
                if (t - prevT < EPS) continue
                val pt = if (t >= 1.0 - EPS) {
                    e.b
                } else {
                    Vec2(e.a.x + (e.b.x - e.a.x) * t, e.a.y + (e.b.y - e.a.y) * t)
                }
                val nextId = intern(pt)
                if (nextId != prevId) {
                    if (prevId < nextId) {
                        val key = UndirectedKey(prevId, nextId)
                        targetMap[key] = (targetMap[key] ?: 0) + 1
                        allKeys.add(key)
                    } else {
                        val key = UndirectedKey(nextId, prevId)
                        targetMap[key] = (targetMap[key] ?: 0) - 1
                        allKeys.add(key)
                    }
                }
                prevT = t
                prevId = nextId
            }
        }

        val atomicSegs = ArrayList<AtomicEdge>(allKeys.size)
        for (key in allKeys) {
            val mA = multAMap[key] ?: 0
            val mB = multBMap[key] ?: 0
            if (mA == 0 && mB == 0) continue
            val a = vertices[key.u]
            val b = vertices[key.v]
            atomicSegs.add(
                AtomicEdge(
                    u = key.u,
                    v = key.v,
                    a = a,
                    b = b,
                    multA = mA,
                    multB = mB,
                    minX = min(a.x, b.x),
                    maxX = max(a.x, b.x),
                    minY = min(a.y, b.y),
                    maxY = max(a.y, b.y)
                )
            )
        }
        if (atomicSegs.isEmpty()) return emptyList()

        val segsAMinY = atomicSegs.filter { it.multA != 0 }.sortedBy { it.minY }
        val segsBMinY = atomicSegs.filter { it.multB != 0 }.sortedBy { it.minY }

        fun windingAt(segs: List<AtomicEdge>, useA: Boolean, px: Double, py: Double): Int {
            var wn = 0
            for (s in segs) {
                if (s.minY > py) break
                if (s.maxY < py) continue
                val mult = if (useA) s.multA else s.multB
                val ax = s.a.x
                val ay = s.a.y
                val bx = s.b.x
                val by = s.b.y
                if (ay <= py) {
                    if (by > py) {
                        val isLeft = (bx - ax) * (py - ay) - (px - ax) * (by - ay)
                        if (isLeft > 0.0) wn += mult
                    }
                } else {
                    if (by <= py) {
                        val isLeft = (bx - ax) * (py - ay) - (px - ax) * (by - ay)
                        if (isLeft < 0.0) wn -= mult
                    }
                }
            }
            return wn
        }

        fun matchesPredicate(inA: Boolean, inB: Boolean): Boolean = when (mode) {
            BooleanMode.UNION -> inA || inB
            BooleanMode.SUBTRACT -> inA && !inB
            BooleanMode.INTERSECT -> inA && inB
            BooleanMode.EXCLUDE -> inA xor inB
        }

        // Step 4: Classify both sides of each atomic segment and keep directed boundary half-edges
        // oriented so the target boolean region lies strictly on the LEFT (outer CCW, holes CW).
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

            val needProbeA = abs(s.multA) != 1
            val needProbeB = abs(s.multB) != 1

            var inALeft = s.multA > 0
            var inARight = s.multA < 0
            var inBLeft = s.multB > 0
            var inBRight = s.multB < 0

            if (needProbeA || needProbeB) {
                var mx = 0.5 * (s.a.x + s.b.x)
                var my = 0.5 * (s.a.y + s.b.y)
                var probe = min(1e-2, 0.25 * len)
                for (tSample in doubleArrayOf(0.5, 0.37, 0.63, 0.29, 0.71)) {
                    val tx = s.a.x + dx * tSample
                    val ty = s.a.y + dy * tSample
                    var curProbe = min(1e-2, 0.25 * len)
                    var hitZero = false
                    for (oIdx in atomicSegs.indices) {
                        if (oIdx == sIdx) continue
                        val o = atomicSegs[oIdx]
                        if (tx < o.minX - curProbe || tx > o.maxX + curProbe ||
                            ty < o.minY - curProbe || ty > o.maxY + curProbe
                        ) continue
                        val d = pointToSegmentDist(tx, ty, o.a.x, o.a.y, o.b.x, o.b.y)
                        if (d <= EPS) {
                            hitZero = true
                            break
                        }
                        if (d * 0.4 < curProbe) curProbe = d * 0.4
                    }
                    mx = tx
                    my = ty
                    probe = curProbe
                    if (!hitZero) break
                }
                probe = max(probe, 1e-7)

                val lx = mx + nx * probe
                val ly = my + ny * probe
                val rx = mx - nx * probe
                val ry = my - ny * probe

                if (needProbeA) {
                    inALeft = windingAt(segsAMinY, true, lx, ly) != 0
                    inARight = windingAt(segsAMinY, true, rx, ry) != 0
                }
                if (needProbeB) {
                    inBLeft = windingAt(segsBMinY, false, lx, ly) != 0
                    inBRight = windingAt(segsBMinY, false, rx, ry) != 0
                }
            }

            val targetLeft = matchesPredicate(inALeft, inBLeft)
            val targetRight = matchesPredicate(inARight, inBRight)
            if (targetLeft && !targetRight) {
                addDirected(s.u, s.v)
            } else if (!targetLeft && targetRight) {
                addDirected(s.v, s.u)
            }
        }

        if (outAdj.isEmpty()) return emptyList()

        // Step 5: Trace simple closed boundary loops using sharpest LEFT turn at pinch vertices.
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
                if (curr == startU && poly.size >= 3) {
                    val cleaned = cleanMicro(poly)
                    if (cleaned.size >= 3 && abs(PolygonClipper.signedArea(cleaned)) >= minLoopArea) {
                        loops.add(cleaned)
                    }
                }
            }
        }
        return normalizePolygonWinding(loops)
            .filter { it.size >= 3 && abs(PolygonClipper.signedArea(it)) >= minLoopArea }
    }

    /**
     * Normalizes closed polygons by containment depth so outers are CCW (+1) and holes are CW (-1).
     */
    internal fun normalizePolygonWinding(polys: List<List<Vec2>>): List<List<Vec2>> {
        if (polys.isEmpty()) return emptyList()
        val boxes = polys.map { poly ->
            if (poly.size < 3) null else BoundingBox(
                poly.minOf { it.x }, poly.minOf { it.y },
                poly.maxOf { it.x }, poly.maxOf { it.y }
            )
        }
        return polys.mapIndexed { idx, poly ->
            val box = boxes[idx] ?: return@mapIndexed poly
            val area = PolygonClipper.signedArea(poly)
            if (abs(area) < EPS) return@mapIndexed poly
            val samples = listOf(0, poly.size / 3, (poly.size * 2) / 3).distinct().map { i ->
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                Vec2((a.x + b.x) * 0.5, (a.y + b.y) * 0.5)
            }
            var depth = 0
            for (j in polys.indices) {
                if (j == idx) continue
                val ob = boxes[j] ?: continue
                if (ob.width * ob.height <= box.width * box.height) continue
                var hits = 0
                for (sample in samples) {
                    if (ob.contains(sample) && pointInPoly(sample, polys[j])) hits++
                }
                if (hits * 2 > samples.size) depth++
            }
            val desiredSign = if (depth % 2 == 0) 1 else -1
            val curSign = if (area > 0.0) 1 else -1
            if (curSign != desiredSign) poly.asReversed() else poly
        }
    }

    /**
     * Refits normalized polygon contours into closed cubic Bézier [PathData] objects.
     */
    internal fun refitPolygons(
        polys: List<List<Vec2>>,
        baseName: String,
        minLoopArea: Double = MIN_LOOP_AREA
    ): List<PathData> {
        val normalized = normalizePolygonWinding(polys)
        return normalized.mapNotNull { poly ->
            val area = PolygonClipper.signedArea(poly)
            if (abs(area) < minLoopArea) return@mapNotNull null
            val expectOuter = area > 0.0
            val refit = BezierRefitter.refitClosedPolygon(
                rawPoly = poly,
                name = baseName,
                rdpEpsilon = 0.15,
                fitError = 0.35
            ).copy(isClosed = true)
            if (refit.pathPoints.size < 3) return@mapNotNull null
            val refitArea = PolygonClipper.signedArea(BezierRefitter.flattenAdaptive(refit, flatness = 0.5))
            val oriented = if ((expectOuter && refitArea < 0.0) || (!expectOuter && refitArea > 0.0)) {
                ShapeOps.reverseWinding(refit)
            } else {
                refit
            }
            oriented.copy(winding = if (expectOuter) 1 else -1, isClosed = true)
        }
    }

    private fun partitionPaths(paths: List<PathData>): Pair<List<PathData>, List<PathData>> {
        val closed = mutableListOf<PathData>()
        val open = mutableListOf<PathData>()
        for (p in paths) {
            if (!hasFiniteCoords(p)) continue
            if (p.isClosed) {
                if (p.pathPoints.size >= 3) closed.add(p)
            } else {
                open.add(p)
            }
        }
        return closed to open
    }

    private fun flattenIfValid(path: PathData): List<Vec2>? {
        val poly = BezierRefitter.flattenAdaptive(path, flatness = 0.5)
            .filter { it.x.isFinite() && it.y.isFinite() }
        return if (poly.size >= 3 && abs(PolygonClipper.signedArea(poly)) > EPS) poly else null
    }

    private fun sanitizePolygons(polys: List<List<Vec2>>): List<List<Vec2>> =
        polys.mapNotNull { poly ->
            val clean = cleanMicro(poly.filter { it.x.isFinite() && it.y.isFinite() })
            if (clean.size >= 3) clean else null
        }

    private fun hasFiniteCoords(path: PathData): Boolean {
        for (pt in path.pathPoints) {
            if (!pt.p.coord.x.isFinite() || !pt.p.coord.y.isFinite()) return false
            if (pt.h1.use && (!pt.h1.coord.x.isFinite() || !pt.h1.coord.y.isFinite())) return false
            if (pt.h2.use && (!pt.h2.coord.x.isFinite() || !pt.h2.coord.y.isFinite())) return false
        }
        return true
    }

    private fun collectTaggedEdges(polys: List<List<Vec2>>, src: Int, out: MutableList<TaggedEdge>) {
        for (raw in polys) {
            val cleaned = cleanMicro(raw)
            if (cleaned.size < 3) continue
            for (i in cleaned.indices) {
                val a = cleaned[i]
                val b = cleaned[(i + 1) % cleaned.size]
                if (hypot(b.x - a.x, b.y - a.y) < EPS) continue
                out.add(
                    TaggedEdge(
                        a = a,
                        b = b,
                        src = src,
                        minX = min(a.x, b.x),
                        maxX = max(a.x, b.x),
                        minY = min(a.y, b.y),
                        maxY = max(a.y, b.y)
                    )
                )
            }
        }
    }

    private fun cleanMicro(poly: List<Vec2>): List<Vec2> {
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

    private fun polygonSetBounds(polys: List<List<Vec2>>): BoundingBox? {
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (poly in polys) {
            for (p in poly) {
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        return if (minX.isFinite()) BoundingBox(minX, minY, maxX, maxY) else null
    }

    private fun pointToSegmentDist(
        px: Double,
        py: Double,
        ax: Double,
        ay: Double,
        bx: Double,
        by: Double
    ): Double {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < EPS * EPS) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (ax + dx * t), py - (ay + dy * t))
    }

    private fun pointInPoly(pt: Vec2, poly: List<Vec2>): Boolean {
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            if (((pi.y > pt.y) != (pj.y > pt.y)) &&
                (pt.x < (pj.x - pi.x) * (pt.y - pi.y) / (pj.y - pi.y) + pi.x)
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }
}
