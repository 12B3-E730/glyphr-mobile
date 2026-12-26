package com.glyphrstudio.mobile.core.geometry

import com.glyphrstudio.mobile.core.geometry.clipper.BezierRefitter
import com.glyphrstudio.mobile.core.geometry.clipper.PolygonClipper
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class StrokeCap {
    BUTT,
    ROUND,
    SQUARE
}

enum class CornerStyle {
    FILLET,
    CHAMFER,
    INK_TRAP
}

enum class AlignMode {
    LEFT,
    CENTER_H,
    RIGHT,
    TOP,
    CENTER_V,
    BOTTOM,
    DISTRIBUTE_H,
    DISTRIBUTE_V
}

/**
 * Pure-JVM contour operations for font cleanup, stroke expansion, knife/scissors editing,
 * italic slanting, shape alignment/distribution, corner rounding, and ruler snapping.
 */
object OutlineOps {

    private const val EPS = 1e-7
    private const val EXTREMA_MIN_T = 0.002
    private const val EXTREMA_MAX_T = 0.998
    private const val DEFAULT_JOIN_SNAP = 2.0

    /**
     * Inserts on-curve points at exact analytical horizontal and vertical extrema
     * (`B'_x(t) = 0` and `B'_y(t) = 0`) on every cubic Bézier segment of [path],
     * respecting [PathData.isClosed].
     */
    fun addExtrema(path: PathData): PathData {
        val pts = path.pathPoints
        if (pts.size < 2) return path
        val segCount = if (path.isClosed) pts.size else pts.size - 1
        val out = mutableListOf(pts[0])
        var closingH1: ControlPointData? = null

        for (i in 0 until segCount) {
            val nextIdx = (i + 1) % pts.size
            val a = pts[i]
            val b = pts[nextIdx]
            val isLine = !a.h2.use && !b.h1.use
            var endH1 = b.h1

            if (!isLine) {
                val p0 = Vec2(a.p.coord.x, a.p.coord.y)
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                val p3 = Vec2(b.p.coord.x, b.p.coord.y)

                val roots = mutableListOf<Double>()
                collectQuadraticRoots(p0.x, p1.x, p2.x, p3.x, roots)
                collectQuadraticRoots(p0.y, p1.y, p2.y, p3.y, roots)
                roots.sort()

                val filtered = mutableListOf<Double>()
                for (t in roots) {
                    if (t > EXTREMA_MIN_T && t < EXTREMA_MAX_T) {
                        if (filtered.isEmpty() || t - filtered.last() > EXTREMA_MIN_T) {
                            filtered.add(t)
                        }
                    }
                }

                if (filtered.isNotEmpty()) {
                    var cur = listOf(p0, p1, p2, p3)
                    var prevT = 0.0
                    for (t in filtered) {
                        val denom = 1.0 - prevT
                        if (denom <= EPS) break
                        val localT = ((t - prevT) / denom).coerceIn(EPS, 1.0 - EPS)
                        val (left, right) = BezierMath.splitCubic(cur[0], cur[1], cur[2], cur[3], localT)
                        val lastOut = out[out.lastIndex]
                        out[out.lastIndex] = lastOut.copy(
                            h2 = lastOut.h2.copy(coord = left[1].toCoord(), use = true)
                        )
                        val anchor = left[3]
                        val inDir = normOrNull(anchor - left[2])
                        val outDir = normOrNull(right[1] - anchor)
                        val nodeType = if (inDir != null && outDir != null &&
                            inDir.x * outDir.x + inDir.y * outDir.y > 0.985
                        ) {
                            "flat"
                        } else {
                            "corner"
                        }
                        out.add(
                            PathPointData(
                                type = nodeType,
                                p = ControlPointData(anchor.toCoord(), use = true),
                                h1 = ControlPointData(left[2].toCoord(), use = true),
                                h2 = ControlPointData(right[1].toCoord(), use = true)
                            )
                        )
                        cur = right
                        prevT = t
                    }
                    endH1 = b.h1.copy(coord = cur[2].toCoord(), use = true)
                }
            }

            if (i < segCount - 1) {
                out.add(b.copy(h1 = endH1))
            } else if (path.isClosed) {
                closingH1 = endH1
            } else {
                out.add(b.copy(h1 = endH1))
            }
        }

        if (path.isClosed && closingH1 != null) {
            out[0] = out[0].copy(h1 = closingH1)
        }
        return path.copy(pathPoints = out)
    }

    /**
     * Normalizes closed contours so outer contours wind CCW (`+1`) and holes wind CW (`-1`).
     * Open paths are left untouched in their original positions.
     */
    fun correctPathDirection(paths: List<PathData>): List<PathData> {
        if (paths.isEmpty()) return paths
        val closedIndices = paths.indices.filter { paths[it].isClosed && paths[it].pathPoints.size >= 3 }
        if (closedIndices.isEmpty()) return paths
        val closed = closedIndices.map { paths[it] }
        val normalized = ShapeOps.normalizeWindingForFormat(closed, "otf")
        val result = paths.toMutableList()
        closedIndices.forEachIndexed { listIdx, origIdx ->
            val p = normalized[listIdx]
            result[origIdx] = p.copy(winding = ShapeOps.pathWindingDirection(p))
        }
        return result
    }

    /**
     * Merges consecutive near-duplicate vertices closer than [minDist] and drops redundant
     * collinear straight-line on-curve vertices within [collinearAngleDeg], preserving all
     * curved Bézier handles and [PathData.isClosed].
     */
    fun simplifyPath(
        path: PathData,
        minDist: Double = 1.0,
        collinearAngleDeg: Double = 1.5
    ): PathData {
        val orig = path.pathPoints
        val minCount = if (path.isClosed) 3 else 2
        if (orig.size <= minCount) return path

        val safeMinDist = max(0.0, minDist)
        val merged = mutableListOf(orig[0])

        for (i in 1 until orig.size) {
            val curr = orig[i]
            val prev = merged.last()
            val d = vecOf(prev.p.coord).distanceTo(vecOf(curr.p.coord))
            val remainingAfter = orig.size - 1 - i
            if (safeMinDist > 0.0 && d < safeMinDist && (merged.size + remainingAfter) >= minCount) {
                val mergedType = if (prev.type == curr.type) prev.type else "corner"
                merged[merged.lastIndex] = prev.copy(type = mergedType, h2 = curr.h2)
            } else {
                merged.add(curr)
            }
        }

        if (path.isClosed && merged.size > minCount && safeMinDist > 0.0) {
            val first = merged.first()
            val last = merged.last()
            if (vecOf(first.p.coord).distanceTo(vecOf(last.p.coord)) < safeMinDist) {
                val mergedType = if (first.type == last.type) first.type else "corner"
                merged[0] = first.copy(type = mergedType, h1 = last.h1)
                merged.removeAt(merged.lastIndex)
            }
        }

        val cosTol = cos(Math.toRadians(collinearAngleDeg.coerceIn(0.0, 45.0)))
        var cur = merged
        var changed = true
        while (changed && cur.size > minCount) {
            changed = false
            val n = cur.size
            val nextList = ArrayList<PathPointData>(n)
            var droppedPrev = false
            for (i in 0 until n) {
                val canDropIndex = path.isClosed || (i in 1 until n - 1)
                val remainingIfDropped = nextList.size + (n - i - 1)
                if (canDropIndex && !droppedPrev && remainingIfDropped >= minCount) {
                    val prev = if (nextList.isNotEmpty()) nextList.last() else cur[(i - 1 + n) % n]
                    val pt = cur[i]
                    val next = cur[(i + 1) % n]
                    val bothStraight = !prev.h2.use && !pt.h1.use && !pt.h2.use && !next.h1.use
                    if (bothStraight) {
                        val d1 = normOrNull(vecOf(pt.p.coord) - vecOf(prev.p.coord))
                        val d2 = normOrNull(vecOf(next.p.coord) - vecOf(pt.p.coord))
                        if (d1 == null || d2 == null || (d1.x * d2.x + d1.y * d2.y) >= cosTol) {
                            changed = true
                            droppedPrev = true
                            continue
                        }
                    }
                }
                nextList.add(cur[i])
                droppedPrev = false
            }
            if (nextList.size >= minCount) cur = nextList else break
        }
        return path.copy(pathPoints = cur)
    }

    /**
     * Rounds all anchor (`p`) and handle (`h1`, `h2`) coordinates in [path] to integer doubles.
     */
    fun roundToInteger(path: PathData): PathData = path.copy(
        pathPoints = path.pathPoints.map { pt ->
            pt.copy(
                p = pt.p.copy(coord = roundCoord(pt.p.coord)),
                h1 = pt.h1.copy(coord = roundCoord(pt.h1.coord)),
                h2 = pt.h2.copy(coord = roundCoord(pt.h2.coord))
            )
        }
    )

    /**
     * Full contour cleanup pipeline:
     * `addExtrema` → `simplifyPath` → `roundToInteger` → `correctPathDirection`.
     */
    fun cleanupAll(paths: List<PathData>): List<PathData> =
        correctPathDirection(
            paths.map { roundToInteger(simplifyPath(addExtrema(it))) }
        )

    /**
     * Expands an open or closed centerline [path] into a closed outline contour of thickness [width].
     *
     * When [nibAngleDeg] is non-zero (mod 180°), offsets along a flat calligraphy nib axis;
     * otherwise offsets symmetrically perpendicular to the centerline with the requested [cap].
     */
    fun expandOpenPath(
        path: PathData,
        width: Double,
        cap: StrokeCap = StrokeCap.ROUND,
        nibAngleDeg: Double = 0.0
    ): PathData {
        if (path.pathPoints.size < 2 || !width.isFinite() || width <= 0.0) return path
        val rawPts = dedupPolyline(flattenPathAdaptive(path, flatness = 0.5), path.isClosed)
        if (rawPts.size < 2) return path

        val halfW = width * 0.5
        val useFlatNib = abs(nibAngleDeg % 180.0) > 1e-4
        val shapes = mutableListOf<List<Vec2>>()
        val segCount = if (path.isClosed) rawPts.size else rawPts.size - 1

        if (useFlatNib) {
            val rad = Math.toRadians(nibAngleDeg)
            val nib = Vec2(cos(rad) * halfW, sin(rad) * halfW)
            for (i in 0 until segCount) {
                var a = rawPts[i]
                var b = rawPts[(i + 1) % rawPts.size]
                val segDir = normOrNull(b - a) ?: continue
                if (!path.isClosed && cap == StrokeCap.SQUARE) {
                    if (i == 0) a = a - segDir * halfW
                    if (i == segCount - 1) b = b + segDir * halfW
                }
                val quad = listOf(a + nib, b + nib, b - nib, a - nib)
                val area = PolygonClipper.signedArea(quad)
                if (abs(area) > 1e-4) {
                    shapes.add(if (area > 0.0) quad else quad.asReversed())
                }
            }
            if (!path.isClosed && cap == StrokeCap.ROUND) {
                shapes.add(makeDiskPolygon(rawPts.first(), halfW, sides = 20))
                shapes.add(makeDiskPolygon(rawPts.last(), halfW, sides = 20))
            }
        } else {
            for (i in 0 until segCount) {
                var a = rawPts[i]
                var b = rawPts[(i + 1) % rawPts.size]
                val segDir = normOrNull(b - a) ?: continue
                if (!path.isClosed && cap == StrokeCap.SQUARE) {
                    if (i == 0) a = a - segDir * halfW
                    if (i == segCount - 1) b = b + segDir * halfW
                }
                val normal = Vec2(-segDir.y, segDir.x) * halfW
                // Strictly CCW quad: a+n -> a-n -> b-n -> b+n
                shapes.add(listOf(a + normal, a - normal, b - normal, b + normal))
            }
            if (path.isClosed) {
                for (pt in rawPts) {
                    shapes.add(makeDiskPolygon(pt, halfW, sides = 16))
                }
            } else {
                for (i in 1 until rawPts.lastIndex) {
                    shapes.add(makeDiskPolygon(rawPts[i], halfW, sides = 16))
                }
                if (cap == StrokeCap.ROUND) {
                    shapes.add(makeDiskPolygon(rawPts.first(), halfW, sides = 20))
                    shapes.add(makeDiskPolygon(rawPts.last(), halfW, sides = 20))
                }
            }
        }

        val unioned = if (shapes.isNotEmpty()) PolygonClipper.unionNonZero(shapes) else emptyList()
        val chosenPoly = unioned
            .filter { PolygonClipper.signedArea(it) > 0.0 }
            .maxByOrNull { PolygonClipper.signedArea(it) }
            ?: buildFallbackRibbon(rawPts, halfW, useFlatNib, nibAngleDeg, path.isClosed)

        if (chosenPoly.size < 3) return path

        val refit = BezierRefitter.refitClosedPolygon(
            rawPoly = chosenPoly,
            name = path.name,
            rdpEpsilon = 0.15,
            fitError = 0.35
        ).copy(isClosed = true)

        val oriented = if (ShapeOps.pathWindingDirection(refit) < 0) {
            ShapeOps.reverseWinding(refit)
        } else {
            refit
        }
        return oriented.copy(winding = 1, isClosed = true)
    }

    /**
     * Returns all `(segmentIndex, t)` intersections of line segment `[a, b]` with [path].
     */
    fun linePathIntersections(path: PathData, a: Vec2, b: Vec2): List<Pair<Int, Double>> {
        val pts = path.pathPoints
        if (pts.size < 2 || !a.x.isFinite() || !a.y.isFinite() || !b.x.isFinite() || !b.y.isFinite()) {
            return emptyList()
        }
        val abLen = a.distanceTo(b)
        if (abLen < 1e-9) return emptyList()

        val segCount = if (path.isClosed) pts.size else pts.size - 1
        val hits = mutableListOf<Pair<Int, Double>>()
        val abx = b.x - a.x
        val aby = b.y - a.y

        for (segIdx in 0 until segCount) {
            val pA = pts[segIdx]
            val pB = pts[(segIdx + 1) % pts.size]
            val p0 = vecOf(pA.p.coord)
            val p3 = vecOf(pB.p.coord)
            val segHits = mutableListOf<Double>()

            if (!pA.h2.use && !pB.h1.use) {
                intersectSegments(p0, p3, a, b)?.let { segHits.add(it) }
            } else {
                val p1 = Vec2(pA.h2.effectiveX(pA.p.coord), pA.h2.effectiveY(pA.p.coord))
                val p2 = Vec2(pB.h1.effectiveX(pB.p.coord), pB.h1.effectiveY(pB.p.coord))
                val steps = 32
                var prevT = 0.0
                var prevP = p0
                for (step in 1..steps) {
                    val curT = step.toDouble() / steps
                    val curP = BezierMath.evalCubic(p0, p1, p2, p3, curT)
                    val localT = intersectSegments(prevP, curP, a, b)
                    if (localT != null) {
                        // Refine with bisection on signed distance to line (a -> b)
                        var lo = prevT
                        var hi = curT
                        var dLo = abx * (prevP.y - a.y) - aby * (prevP.x - a.x)
                        val dHi = abx * (curP.y - a.y) - aby * (curP.x - a.x)
                        val refinedT = if (dLo * dHi <= 0.0 && abs(dHi - dLo) > 1e-12) {
                            repeat(12) {
                                val midT = (lo + hi) * 0.5
                                val mp = BezierMath.evalCubic(p0, p1, p2, p3, midT)
                                val dMid = abx * (mp.y - a.y) - aby * (mp.x - a.x)
                                if (dLo * dMid <= 0.0) {
                                    hi = midT
                                } else {
                                    lo = midT
                                    dLo = dMid
                                }
                            }
                            (lo + hi) * 0.5
                        } else {
                            prevT + (curT - prevT) * localT
                        }
                        segHits.add(refinedT.coerceIn(0.0, 1.0))
                    }
                    prevT = curT
                    prevP = curP
                }
            }

            segHits.sort()
            var lastAdded = Double.NEGATIVE_INFINITY
            for (t in segHits) {
                if (t - lastAdded > 1e-4) {
                    hits.add(segIdx to t)
                    lastAdded = t
                }
            }
        }
        return hits.sortedWith(compareBy({ it.first }, { it.second }))
    }

    /**
     * Slices each closed path intersected by line segment `[a, b]` into separate closed contours
     * using zero-gap half-plane intersection clipping. Paths not intersected by `[a, b]` (and
     * all open paths) are returned completely untouched.
     */
    fun slicePathsByLine(paths: List<PathData>, a: Vec2, b: Vec2): List<PathData> {
        if (paths.isEmpty() || !a.x.isFinite() || !a.y.isFinite() || !b.x.isFinite() || !b.y.isFinite()) {
            return paths
        }
        val abLen = a.distanceTo(b)
        if (abLen < 1e-6) return paths

        val dir = Vec2((b.x - a.x) / abLen, (b.y - a.y) / abLen)
        val leftN = Vec2(-dir.y, dir.x)
        val out = mutableListOf<PathData>()

        for (path in paths) {
            if (!path.isClosed || path.pathPoints.size < 3 || linePathIntersections(path, a, b).isEmpty()) {
                out.add(path)
                continue
            }
            val origWinding = ShapeOps.pathWindingDirection(path)
            val poly = BezierRefitter.flattenAdaptive(path, flatness = 0.5)
            val bounds = BezierMath.pathBounds(path)
            if (poly.size < 3 || bounds == null) {
                out.add(path)
                continue
            }

            val minX = min(bounds.minX, min(a.x, b.x))
            val maxX = max(bounds.maxX, max(a.x, b.x))
            val minY = min(bounds.minY, min(a.y, b.y))
            val maxY = max(bounds.maxY, max(a.y, b.y))
            val extent = max(max(maxX - minX, maxY - minY), abLen) * 4.0 + 1000.0

            val extA = a - dir * extent
            val extB = b + dir * extent
            val leftBoxRaw = listOf(extA, extB, extB + leftN * extent, extA + leftN * extent)
            val rightBoxRaw = listOf(extB, extA, extA - leftN * extent, extB - leftN * extent)
            val leftBox = if (PolygonClipper.signedArea(leftBoxRaw) >= 0.0) leftBoxRaw else leftBoxRaw.asReversed()
            val rightBox = if (PolygonClipper.signedArea(rightBoxRaw) >= 0.0) rightBoxRaw else rightBoxRaw.asReversed()

            val leftPolys = BooleanOps.booleanPolygons(listOf(poly), listOf(leftBox), BooleanMode.INTERSECT)
            val rightPolys = BooleanOps.booleanPolygons(listOf(poly), listOf(rightBox), BooleanMode.INTERSECT)

            if (leftPolys.isEmpty() || rightPolys.isEmpty()) {
                out.add(path)
            } else {
                val pieces = BooleanOps.refitPolygons(leftPolys, path.name) +
                    BooleanOps.refitPolygons(rightPolys, path.name)
                if (origWinding < 0) {
                    out.addAll(
                        pieces.map { p ->
                            ShapeOps.reverseWinding(p).copy(winding = -p.winding, isClosed = true)
                        }
                    )
                } else {
                    out.addAll(pieces)
                }
            }
        }
        return out
    }

    /**
     * Splits a contour at `(segmentIndex, t)`.
     * - If [path] is closed, opens and rotates it so the cut point becomes both endpoints
     *   of a single open path (`isClosed = false`).
     * - If [path] is already open, splits it into two open paths (`isClosed = false`).
     */
    fun splitContourOpen(path: PathData, segmentIndex: Int, t: Double): List<PathData> {
        val pts = path.pathPoints
        if (pts.size < 2) return listOf(path)
        val segCount = if (path.isClosed) pts.size else pts.size - 1
        if (segmentIndex !in 0 until segCount) return listOf(path)

        val clampedT = t.coerceIn(0.0, 1.0)
        val working: PathData
        val cutIdx: Int
        when {
            clampedT <= 1e-4 -> {
                working = path
                cutIdx = segmentIndex
            }
            clampedT >= 1.0 - 1e-4 -> {
                working = path
                cutIdx = (segmentIndex + 1) % pts.size
            }
            else -> {
                working = BezierMath.insertPointOnSegment(path, segmentIndex, clampedT)
                cutIdx = segmentIndex + 1
            }
        }

        val wpts = working.pathPoints
        val n = wpts.size
        if (path.isClosed) {
            val cutPt = wpts[cutIdx]
            val opened = ArrayList<PathPointData>(n + 1)
            opened.add(cutPt.copy(h1 = ControlPointData(cutPt.p.coord, use = false)))
            for (offset in 1 until n) {
                opened.add(wpts[(cutIdx + offset) % n])
            }
            opened.add(cutPt.copy(h2 = ControlPointData(cutPt.p.coord, use = false)))
            return listOf(working.copy(pathPoints = opened, isClosed = false))
        } else {
            if (cutIdx <= 0 || cutIdx >= n - 1) return listOf(path)
            val firstPts = wpts.subList(0, cutIdx + 1).toMutableList()
            val firstEnd = firstPts.last()
            firstPts[firstPts.lastIndex] = firstEnd.copy(h2 = ControlPointData(firstEnd.p.coord, use = false))

            val secondPts = wpts.subList(cutIdx, n).toMutableList()
            val secondStart = secondPts.first()
            secondPts[0] = secondStart.copy(h1 = ControlPointData(secondStart.p.coord, use = false))

            return listOf(
                working.copy(pathPoints = firstPts, isClosed = false),
                working.copy(pathPoints = secondPts, isClosed = false)
            )
        }
    }

    /**
     * Joins the nearest endpoints of two open paths (reversing either path as needed).
     * Endpoints closer than `max(maxGapSnap, 2.0)` merge into a single vertex. If the opposite
     * endpoints also coincide (`< 2.0`), returns a closed path (`isClosed = true`).
     */
    fun joinOpenPaths(first: PathData, second: PathData, maxGapSnap: Double = 0.0): PathData {
        if (first.pathPoints.isEmpty()) return second
        if (second.pathPoints.isEmpty()) return first

        val fPts = first.pathPoints
        val sPts = second.pathPoints
        val fStart = vecOf(fPts.first().p.coord)
        val fEnd = vecOf(fPts.last().p.coord)
        val sStart = vecOf(sPts.first().p.coord)
        val sEnd = vecOf(sPts.last().p.coord)

        data class Pairing(val d: Double, val revA: Boolean, val revB: Boolean)

        val best = listOf(
            Pairing(fEnd.distanceTo(sStart), revA = false, revB = false),
            Pairing(fEnd.distanceTo(sEnd), revA = false, revB = true),
            Pairing(fStart.distanceTo(sStart), revA = true, revB = false),
            Pairing(fStart.distanceTo(sEnd), revA = true, revB = true)
        ).minBy { it.d }

        val aPts = if (best.revA) reversePoints(fPts) else fPts
        val bPts = if (best.revB) reversePoints(sPts) else sPts
        val mergeTol = max(maxGapSnap, DEFAULT_JOIN_SNAP)

        val combined = if (best.d <= mergeTol) {
            val endA = aPts.last()
            val startB = bPts.first()
            val midCoord = if (best.d < 1e-4) {
                endA.p.coord
            } else {
                CoordData(
                    (endA.p.coord.x + startB.p.coord.x) * 0.5,
                    (endA.p.coord.y + startB.p.coord.y) * 0.5
                )
            }
            val dxA = midCoord.x - endA.p.coord.x
            val dyA = midCoord.y - endA.p.coord.y
            val dxB = midCoord.x - startB.p.coord.x
            val dyB = midCoord.y - startB.p.coord.y
            val h1 = endA.h1.copy(coord = CoordData(endA.h1.coord.x + dxA, endA.h1.coord.y + dyA))
            val h2 = startB.h2.copy(coord = CoordData(startB.h2.coord.x + dxB, startB.h2.coord.y + dyB))
            val junction = PathPointData(
                type = nodeTypeForHandles(midCoord, h1, h2),
                p = ControlPointData(midCoord, use = true),
                h1 = h1,
                h2 = h2
            )
            aPts.dropLast(1) + junction + bPts.drop(1)
        } else {
            val endA = aPts.last().let { it.copy(h2 = ControlPointData(it.p.coord, use = false)) }
            val startB = bPts.first().let { it.copy(h1 = ControlPointData(it.p.coord, use = false)) }
            aPts.dropLast(1) + endA + startB + bPts.drop(1)
        }

        if (combined.size >= 3) {
            val head = combined.first()
            val tail = combined.last()
            if (vecOf(head.p.coord).distanceTo(vecOf(tail.p.coord)) < DEFAULT_JOIN_SNAP) {
                val closedFirst = head.copy(
                    type = nodeTypeForHandles(head.p.coord, tail.h1, head.h2),
                    h1 = tail.h1
                )
                val closedPts = listOf(closedFirst) + combined.subList(1, combined.lastIndex)
                return first.copy(pathPoints = closedPts, isClosed = true)
            }
        }
        return first.copy(pathPoints = combined, isClosed = false)
    }

    /**
     * Horizontal italic shear offset `dx = (y - pivotY) * tan(angleRad)`.
     */
    fun slantDeltaX(y: Double, angleDeg: Double, pivotY: Double): Double {
        if (!y.isFinite() || !angleDeg.isFinite() || !pivotY.isFinite()) return 0.0
        val clamped = angleDeg.coerceIn(-85.0, 85.0)
        return (y - pivotY) * tan(Math.toRadians(clamped))
    }

    /**
     * Applies horizontal italic shear `x' = x + (y - pivotY) * tan(angleRad)` to all
     * anchor and handle coordinates of [path].
     */
    fun slantPath(path: PathData, angleDeg: Double, pivotX: Double, pivotY: Double): PathData {
        if (!angleDeg.isFinite() || abs(angleDeg) < 1e-6) return path
        fun shear(c: CoordData): CoordData = CoordData(c.x + slantDeltaX(c.y, angleDeg, pivotY), c.y)
        return path.copy(
            pathPoints = path.pathPoints.map { pt ->
                pt.copy(
                    p = pt.p.copy(coord = shear(pt.p.coord)),
                    h1 = pt.h1.copy(coord = shear(pt.h1.coord)),
                    h2 = pt.h2.copy(coord = shear(pt.h2.coord))
                )
            }
        )
    }

    /**
     * Aligns or distributes selected [PathData] and [ComponentInstanceData] shapes in [shapes]
     * using their resolved bounding boxes.
     */
    fun alignShapes(
        shapes: List<GlyphShapeData>,
        indices: Set<Int>,
        mode: AlignMode,
        project: GlyphrProject
    ): List<GlyphShapeData> {
        data class Entry(val index: Int, val bounds: BoundingBox)

        val entries = indices
            .filter { it in shapes.indices }
            .distinct()
            .sorted()
            .mapNotNull { idx ->
                val b = when (val shape = shapes[idx]) {
                    is PathData -> BezierMath.pathBounds(shape)
                    is ComponentInstanceData -> BezierMath.pathsBounds(
                        ShapeResolver.resolveComponentInstance(shape, project)
                    )
                }
                b?.let { Entry(idx, it) }
            }

        if (entries.isEmpty()) return shapes
        if ((mode == AlignMode.DISTRIBUTE_H || mode == AlignMode.DISTRIBUTE_V) && entries.size < 3) {
            return shapes
        }

        val groupMinX = entries.minOf { it.bounds.minX }
        val groupMaxX = entries.maxOf { it.bounds.maxX }
        val groupMinY = entries.minOf { it.bounds.minY }
        val groupMaxY = entries.maxOf { it.bounds.maxY }
        val groupCenterX = (groupMinX + groupMaxX) * 0.5
        val groupCenterY = (groupMinY + groupMaxY) * 0.5

        val shifts = HashMap<Int, Pair<Double, Double>>(entries.size)
        when (mode) {
            AlignMode.LEFT -> entries.forEach { shifts[it.index] = (groupMinX - it.bounds.minX) to 0.0 }
            AlignMode.CENTER_H -> entries.forEach { shifts[it.index] = (groupCenterX - it.bounds.centerX) to 0.0 }
            AlignMode.RIGHT -> entries.forEach { shifts[it.index] = (groupMaxX - it.bounds.maxX) to 0.0 }
            AlignMode.TOP -> entries.forEach { shifts[it.index] = 0.0 to (groupMaxY - it.bounds.maxY) }
            AlignMode.CENTER_V -> entries.forEach { shifts[it.index] = 0.0 to (groupCenterY - it.bounds.centerY) }
            AlignMode.BOTTOM -> entries.forEach { shifts[it.index] = 0.0 to (groupMinY - it.bounds.minY) }
            AlignMode.DISTRIBUTE_H -> {
                val sorted = entries.sortedBy { it.bounds.centerX }
                val totalSpan = sorted.last().bounds.maxX - sorted.first().bounds.minX
                val sumW = sorted.sumOf { it.bounds.width }
                val gap = (totalSpan - sumW) / (sorted.size - 1)
                var cursor = sorted.first().bounds.minX
                for (e in sorted) {
                    shifts[e.index] = (cursor - e.bounds.minX) to 0.0
                    cursor += e.bounds.width + gap
                }
            }
            AlignMode.DISTRIBUTE_V -> {
                val sorted = entries.sortedBy { it.bounds.centerY }
                val totalSpan = sorted.last().bounds.maxY - sorted.first().bounds.minY
                val sumH = sorted.sumOf { it.bounds.height }
                val gap = (totalSpan - sumH) / (sorted.size - 1)
                var cursor = sorted.first().bounds.minY
                for (e in sorted) {
                    shifts[e.index] = 0.0 to (cursor - e.bounds.minY)
                    cursor += e.bounds.height + gap
                }
            }
        }

        return shapes.mapIndexed { idx, shape ->
            val (dx, dy) = shifts[idx] ?: return@mapIndexed shape
            if (abs(dx) < 1e-9 && abs(dy) < 1e-9) return@mapIndexed shape
            when (shape) {
                is PathData -> ShapeOps.translate(shape, dx, dy)
                is ComponentInstanceData -> shape.copy(
                    translateX = shape.translateX + dx,
                    translateY = shape.translateY + dy
                )
            }
        }
    }

    /**
     * Replaces each selected corner vertex in [cornerIndices] with a [CornerStyle.FILLET]
     * tangent cubic arc, [CornerStyle.CHAMFER] straight bevel, or [CornerStyle.INK_TRAP]
     * inward bisector notch of size [radius]. Supports both straight and curved adjacent segments.
     */
    fun roundCorners(
        path: PathData,
        cornerIndices: Set<Int>,
        radius: Double,
        style: CornerStyle = CornerStyle.FILLET
    ): PathData {
        val pts = path.pathPoints
        val n = pts.size
        if (n < 3 || cornerIndices.isEmpty() || !radius.isFinite() || radius <= 0.0) return path

        val segCount = if (path.isClosed) n else n - 1
        val isRounded = BooleanArray(n) { i ->
            i in cornerIndices && (path.isClosed || (i in 1 until n - 1))
        }
        if (isRounded.none { it }) return path

        val segLen = DoubleArray(segCount) { s ->
            val a = pts[s]
            val b = pts[(s + 1) % n]
            segmentApproxLength(a, b)
        }

        // Compute initial tangent directions and requested trim distances at each rounded corner.
        val dIn = DoubleArray(n)
        val dOut = DoubleArray(n)
        val thetaAt = DoubleArray(n) { PI * 0.5 }
        val inBackInit = arrayOfNulls<Vec2>(n)
        val outFwdInit = arrayOfNulls<Vec2>(n)

        for (i in 0 until n) {
            if (!isRounded[i]) continue
            val prevIdx = (i - 1 + n) % n
            val nextIdx = (i + 1) % n
            val prev = pts[prevIdx]
            val curr = pts[i]
            val next = pts[nextIdx]
            val p = vecOf(curr.p.coord)

            val backRef = when {
                curr.h1.use && p.distanceTo(vecOf(curr.h1.coord)) > 1e-4 -> vecOf(curr.h1.coord)
                prev.h2.use && p.distanceTo(vecOf(prev.h2.coord)) > 1e-4 -> vecOf(prev.h2.coord)
                else -> vecOf(prev.p.coord)
            }
            val fwdRef = when {
                curr.h2.use && p.distanceTo(vecOf(curr.h2.coord)) > 1e-4 -> vecOf(curr.h2.coord)
                next.h1.use && p.distanceTo(vecOf(next.h1.coord)) > 1e-4 -> vecOf(next.h1.coord)
                else -> vecOf(next.p.coord)
            }

            val inBack = normOrNull(backRef - p)
            val outFwd = normOrNull(fwdRef - p)
            if (inBack == null || outFwd == null) {
                isRounded[i] = false
                continue
            }
            val dot = (inBack.x * outFwd.x + inBack.y * outFwd.y).coerceIn(-1.0, 1.0)
            if (abs(dot) > 0.999) {
                isRounded[i] = false
                continue
            }
            val theta = acos(dot)
            val desiredD = if (style == CornerStyle.FILLET) {
                radius / max(0.15, tan(theta * 0.5))
            } else {
                radius
            }
            thetaAt[i] = theta
            inBackInit[i] = inBack
            outFwdInit[i] = outFwd
            dIn[i] = desiredD
            dOut[i] = desiredD
        }

        // Prevent adjacent trims on the same segment from colliding.
        for (s in 0 until segCount) {
            val j = (s + 1) % n
            val len = segLen[s]
            val maxSum = len * 0.90
            val sum = dOut[s] + dIn[j]
            if (sum > maxSum && sum > EPS) {
                val factor = maxSum / sum
                if (isRounded[s]) {
                    dOut[s] *= factor
                    dIn[s] = min(dIn[s], dOut[s])
                }
                if (isRounded[j]) {
                    dIn[j] *= factor
                    dOut[j] = min(dOut[j], dIn[j])
                }
            }
        }
        // Keep corner trims symmetric per corner after cross-segment clamping.
        for (i in 0 until n) {
            if (!isRounded[i]) continue
            val m = min(dIn[i], dOut[i])
            if (m < 1e-3) {
                isRounded[i] = false
            } else {
                dIn[i] = m
                dOut[i] = m
            }
        }

        data class TrimmedSeg(
            val startPt: Vec2,
            val startH2: ControlPointData,
            val endH1: ControlPointData,
            val endPt: Vec2,
            val startTangentOut: Vec2?,
            val endTangentBack: Vec2?
        )

        val segs = Array(segCount) { s ->
            val j = (s + 1) % n
            val a = pts[s]
            val b = pts[j]
            val p0 = vecOf(a.p.coord)
            val p3 = vecOf(b.p.coord)
            val trimStart = if (isRounded[s]) dOut[s] else 0.0
            val trimEnd = if (isRounded[j]) dIn[j] else 0.0

            if (!a.h2.use && !b.h1.use) {
                val dir = normOrNull(p3 - p0)
                val sp = if (dir != null && trimStart > 0.0) p0 + dir * trimStart else p0
                val ep = if (dir != null && trimEnd > 0.0) p3 - dir * trimEnd else p3
                TrimmedSeg(
                    startPt = sp,
                    startH2 = ControlPointData(sp.toCoord(), use = false),
                    endH1 = ControlPointData(ep.toCoord(), use = false),
                    endPt = ep,
                    startTangentOut = dir,
                    endTangentBack = dir?.let { Vec2(-it.x, -it.y) }
                )
            } else {
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                val tStart = if (trimStart > 0.0) findCubicParamFromStart(p0, p1, p2, p3, trimStart) else 0.0
                val tEnd = if (trimEnd > 0.0) findCubicParamFromEnd(p0, p1, p2, p3, trimEnd) else 1.0
                val safeStart = tStart.coerceIn(0.0, 0.96)
                val safeEnd = tEnd.coerceIn(safeStart + 0.01, 1.0)

                val rightOfStart = if (safeStart > EPS) {
                    BezierMath.splitCubic(p0, p1, p2, p3, safeStart).second
                } else {
                    listOf(p0, p1, p2, p3)
                }
                val finalMid = if (safeEnd < 1.0 - EPS) {
                    val localEnd = ((safeEnd - safeStart) / (1.0 - safeStart)).coerceIn(EPS, 1.0 - EPS)
                    BezierMath.splitCubic(
                        rightOfStart[0],
                        rightOfStart[1],
                        rightOfStart[2],
                        rightOfStart[3],
                        localEnd
                    ).first
                } else {
                    rightOfStart
                }
                TrimmedSeg(
                    startPt = finalMid[0],
                    startH2 = ControlPointData(finalMid[1].toCoord(), use = true),
                    endH1 = ControlPointData(finalMid[2].toCoord(), use = true),
                    endPt = finalMid[3],
                    startTangentOut = normOrNull(finalMid[1] - finalMid[0]) ?: normOrNull(finalMid[3] - finalMid[0]),
                    endTangentBack = normOrNull(finalMid[2] - finalMid[3]) ?: normOrNull(finalMid[0] - finalMid[3])
                )
            }
        }

        val out = ArrayList<PathPointData>(n + cornerIndices.size * 2)
        for (i in 0 until n) {
            val prevSegIdx = if (i == 0) {
                if (path.isClosed) segCount - 1 else -1
            } else {
                i - 1
            }
            val nextSegIdx = if (i < segCount) i else -1

            if (!isRounded[i]) {
                val orig = pts[i]
                val h1 = if (prevSegIdx >= 0) segs[prevSegIdx].endH1 else orig.h1
                val h2 = if (nextSegIdx >= 0) segs[nextSegIdx].startH2 else orig.h2
                out.add(orig.copy(h1 = h1, h2 = h2))
                continue
            }

            val inSeg = segs[prevSegIdx]
            val outSeg = segs[nextSegIdx]
            val startPt = inSeg.endPt
            val endPt = outSeg.startPt
            val startH1 = inSeg.endH1
            val endH2 = outSeg.startH2
            val cornerP = vecOf(pts[i].p.coord)
            val inBack = inSeg.endTangentBack ?: inBackInit[i]!!
            val outFwd = outSeg.startTangentOut ?: outFwdInit[i]!!
            val theta = acos((inBack.x * outFwd.x + inBack.y * outFwd.y).coerceIn(-1.0, 1.0))

            when (style) {
                CornerStyle.CHAMFER -> {
                    out.add(
                        PathPointData(
                            type = "corner",
                            p = ControlPointData(startPt.toCoord(), use = true),
                            h1 = startH1,
                            h2 = ControlPointData(startPt.toCoord(), use = false)
                        )
                    )
                    out.add(
                        PathPointData(
                            type = "corner",
                            p = ControlPointData(endPt.toCoord(), use = true),
                            h1 = ControlPointData(endPt.toCoord(), use = false),
                            h2 = endH2
                        )
                    )
                }
                CornerStyle.FILLET -> {
                    val alpha = (PI - theta).coerceIn(0.01, PI - 0.01)
                    val dEff = 0.5 * (startPt.distanceTo(cornerP) + endPt.distanceTo(cornerP))
                    val rArc = dEff * tan(theta * 0.5)
                    val k = (4.0 / 3.0) * tan(alpha * 0.25)
                    val hLen = max(0.0, rArc * k)
                    val inTan = Vec2(-inBack.x, -inBack.y)
                    val c1 = startPt + inTan * hLen
                    val c2 = endPt - outFwd * hLen
                    out.add(
                        PathPointData(
                            type = if (startH1.use) "flat" else "corner",
                            p = ControlPointData(startPt.toCoord(), use = true),
                            h1 = startH1,
                            h2 = ControlPointData(c1.toCoord(), use = true)
                        )
                    )
                    out.add(
                        PathPointData(
                            type = if (endH2.use) "flat" else "corner",
                            p = ControlPointData(endPt.toCoord(), use = true),
                            h1 = ControlPointData(c2.toCoord(), use = true),
                            h2 = endH2
                        )
                    )
                }
                CornerStyle.INK_TRAP -> {
                    val dEff = 0.5 * (startPt.distanceTo(cornerP) + endPt.distanceTo(cornerP))
                    val bisector = normOrNull(inBack + outFwd)
                        ?: normOrNull(Vec2((startPt.x + endPt.x) * 0.5 - cornerP.x, (startPt.y + endPt.y) * 0.5 - cornerP.y))
                        ?: Vec2(0.0, 0.0)
                    val trapDepth = max(dEff * 1.15, dEff * cos(theta * 0.5) * 1.4)
                    val apex = cornerP + bisector * trapDepth
                    out.add(
                        PathPointData(
                            type = "corner",
                            p = ControlPointData(startPt.toCoord(), use = true),
                            h1 = startH1,
                            h2 = ControlPointData(startPt.toCoord(), use = false)
                        )
                    )
                    out.add(
                        PathPointData(
                            type = "corner",
                            p = ControlPointData(apex.toCoord(), use = true),
                            h1 = ControlPointData(apex.toCoord(), use = false),
                            h2 = ControlPointData(apex.toCoord(), use = false)
                        )
                    )
                    out.add(
                        PathPointData(
                            type = "corner",
                            p = ControlPointData(endPt.toCoord(), use = true),
                            h1 = ControlPointData(endPt.toCoord(), use = false),
                            h2 = endH2
                        )
                    )
                }
            }
        }
        return path.copy(pathPoints = out)
    }

    /**
     * Finds the nearest contour endpoint, segment midpoint, or point on a segment within
     * [maxDist] of [target], for Ruler and precision measurement snapping.
     */
    fun nearestContourSnapPoint(paths: List<PathData>, target: Vec2, maxDist: Double): Vec2? {
        if (paths.isEmpty() || !maxDist.isFinite() || maxDist < 0.0 ||
            !target.x.isFinite() || !target.y.isFinite()
        ) return null

        var bestPoint: Vec2? = null
        var bestDist = maxDist

        fun consider(pt: Vec2) {
            val d = pt.distanceTo(target)
            if (d <= bestDist) {
                bestDist = d
                bestPoint = pt
            }
        }

        for (path in paths) {
            if (!path.visible) continue
            val pts = path.pathPoints
            if (pts.isEmpty()) continue
            for (pt in pts) {
                consider(vecOf(pt.p.coord))
            }
            if (pts.size < 2) continue
            val segCount = if (path.isClosed) pts.size else pts.size - 1
            for (i in 0 until segCount) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                val p0 = vecOf(a.p.coord)
                val p3 = vecOf(b.p.coord)
                if (!a.h2.use && !b.h1.use) {
                    consider(Vec2((p0.x + p3.x) * 0.5, (p0.y + p3.y) * 0.5))
                    val dx = p3.x - p0.x
                    val dy = p3.y - p0.y
                    val len2 = dx * dx + dy * dy
                    if (len2 > EPS * EPS) {
                        val t = (((target.x - p0.x) * dx + (target.y - p0.y) * dy) / len2).coerceIn(0.0, 1.0)
                        consider(Vec2(p0.x + dx * t, p0.y + dy * t))
                    }
                } else {
                    val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                    val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                    consider(BezierMath.evalCubic(p0, p1, p2, p3, 0.5))

                    var bestT = 0.0
                    var segBestD = Double.POSITIVE_INFINITY
                    val steps = 24
                    for (s in 0..steps) {
                        val t = s.toDouble() / steps
                        val d = BezierMath.evalCubic(p0, p1, p2, p3, t).distanceTo(target)
                        if (d < segBestD) {
                            segBestD = d
                            bestT = t
                        }
                    }
                    var lo = max(0.0, bestT - 1.0 / steps)
                    var hi = min(1.0, bestT + 1.0 / steps)
                    repeat(8) {
                        val m1 = lo + (hi - lo) / 3.0
                        val m2 = hi - (hi - lo) / 3.0
                        val d1 = BezierMath.evalCubic(p0, p1, p2, p3, m1).distanceTo(target)
                        val d2 = BezierMath.evalCubic(p0, p1, p2, p3, m2).distanceTo(target)
                        if (d1 < d2) hi = m2 else lo = m1
                    }
                    consider(BezierMath.evalCubic(p0, p1, p2, p3, (lo + hi) * 0.5))
                }
            }
        }
        return bestPoint
    }

    // -----------------------------------------------------------------------
    // Private geometry helpers
    // -----------------------------------------------------------------------

    private fun collectQuadraticRoots(
        v0: Double,
        v1: Double,
        v2: Double,
        v3: Double,
        out: MutableList<Double>
    ) {
        val cA = -v0 + 3.0 * v1 - 3.0 * v2 + v3
        val cB = 2.0 * (v0 - 2.0 * v1 + v2)
        val cC = v1 - v0
        if (abs(cA) < 1e-12) {
            if (abs(cB) > 1e-12) out.add(-cC / cB)
        } else {
            val disc = cB * cB - 4.0 * cA * cC
            if (disc >= 0.0) {
                val s = sqrt(disc)
                out.add((-cB + s) / (2.0 * cA))
                out.add((-cB - s) / (2.0 * cA))
            }
        }
    }

    private fun flattenPathAdaptive(path: PathData, flatness: Double): List<Vec2> {
        if (path.isClosed) return BezierRefitter.flattenAdaptive(path, flatness)
        val pts = path.pathPoints
        if (pts.size < 2) return emptyList()
        val tol = max(0.05, flatness)
        val out = ArrayList<Vec2>(pts.size * 8)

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
            val maxDev = if (chordLen > EPS) max(d1, d2) / chordLen else max(p1.distanceTo(p0), p2.distanceTo(p0))
            if (maxDev <= tol) {
                out.add(p3)
                return
            }
            val (left, right) = BezierMath.splitCubic(p0, p1, p2, p3, 0.5)
            flattenCubic(left[0], left[1], left[2], left[3], depth + 1)
            flattenCubic(right[0], right[1], right[2], right[3], depth + 1)
        }

        out.add(vecOf(pts[0].p.coord))
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val p0 = vecOf(a.p.coord)
            val p3 = vecOf(b.p.coord)
            if (!a.h2.use && !b.h1.use) {
                out.add(p3)
            } else {
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                flattenCubic(p0, p1, p2, p3, 0)
            }
        }
        return out
    }

    private fun dedupPolyline(pts: List<Vec2>, isClosed: Boolean): List<Vec2> {
        val out = ArrayList<Vec2>(pts.size)
        for (p in pts) {
            if (out.isEmpty() || p.distanceTo(out.last()) > 1e-4) out.add(p)
        }
        if (isClosed && out.size >= 2 && out.first().distanceTo(out.last()) <= 1e-4) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    private fun makeDiskPolygon(center: Vec2, radius: Double, sides: Int): List<Vec2> =
        List(sides) { k ->
            val angle = (2.0 * PI * k) / sides
            Vec2(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
        }

    private fun buildFallbackRibbon(
        pts: List<Vec2>,
        halfW: Double,
        useFlatNib: Boolean,
        nibAngleDeg: Double,
        isClosed: Boolean
    ): List<Vec2> {
        val left = mutableListOf<Vec2>()
        val right = mutableListOf<Vec2>()
        val rad = Math.toRadians(nibAngleDeg)
        val nib = Vec2(cos(rad) * halfW, sin(rad) * halfW)
        val n = pts.size
        for (i in pts.indices) {
            val offset = if (useFlatNib) {
                nib
            } else {
                val prev = if (i > 0) pts[i - 1] else if (isClosed) pts[n - 1] else pts[i]
                val next = if (i < n - 1) pts[i + 1] else if (isClosed) pts[0] else pts[i]
                val dir = normOrNull(next - prev) ?: Vec2(1.0, 0.0)
                Vec2(-dir.y, dir.x) * halfW
            }
            left.add(pts[i] + offset)
            right.add(pts[i] - offset)
        }
        val poly = left + right.asReversed()
        return if (PolygonClipper.signedArea(poly) >= 0.0) poly else poly.asReversed()
    }

    private fun intersectSegments(p0: Vec2, p1: Vec2, a: Vec2, b: Vec2): Double? {
        val dpx = p1.x - p0.x
        val dpy = p1.y - p0.y
        val abx = b.x - a.x
        val aby = b.y - a.y
        val denom = dpx * aby - dpy * abx
        if (abs(denom) < 1e-10) return null
        val rx = a.x - p0.x
        val ry = a.y - p0.y
        val t = (rx * aby - ry * abx) / denom
        val u = (rx * dpy - ry * dpx) / denom
        return if (t in -1e-9..(1.0 + 1e-9) && u in -1e-9..(1.0 + 1e-9)) {
            t.coerceIn(0.0, 1.0)
        } else {
            null
        }
    }

    private fun reversePoints(pts: List<PathPointData>): List<PathPointData> =
        pts.asReversed().map { it.copy(h1 = it.h2, h2 = it.h1) }

    private fun nodeTypeForHandles(
        anchor: CoordData,
        h1: ControlPointData,
        h2: ControlPointData
    ): String {
        if (!h1.use || !h2.use) return "corner"
        val a = vecOf(anchor)
        val inDir = normOrNull(a - vecOf(h1.coord)) ?: return "corner"
        val outDir = normOrNull(vecOf(h2.coord) - a) ?: return "corner"
        return if (inDir.x * outDir.x + inDir.y * outDir.y > 0.985) "flat" else "corner"
    }

    private fun segmentApproxLength(a: PathPointData, b: PathPointData): Double {
        val p0 = vecOf(a.p.coord)
        val p3 = vecOf(b.p.coord)
        if (!a.h2.use && !b.h1.use) return p0.distanceTo(p3)
        val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
        val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
        var len = 0.0
        var prev = p0
        val steps = 16
        for (i in 1..steps) {
            val cur = BezierMath.evalCubic(p0, p1, p2, p3, i.toDouble() / steps)
            len += prev.distanceTo(cur)
            prev = cur
        }
        return len
    }

    private fun findCubicParamFromStart(
        p0: Vec2,
        p1: Vec2,
        p2: Vec2,
        p3: Vec2,
        targetDist: Double
    ): Double {
        var lo = 0.0
        var hi = 1.0
        repeat(16) {
            val mid = (lo + hi) * 0.5
            val d = BezierMath.evalCubic(p0, p1, p2, p3, mid).distanceTo(p0)
            if (d < targetDist) lo = mid else hi = mid
        }
        return (lo + hi) * 0.5
    }

    private fun findCubicParamFromEnd(
        p0: Vec2,
        p1: Vec2,
        p2: Vec2,
        p3: Vec2,
        targetDist: Double
    ): Double {
        var lo = 0.0
        var hi = 1.0
        repeat(16) {
            val mid = (lo + hi) * 0.5
            val d = BezierMath.evalCubic(p0, p1, p2, p3, mid).distanceTo(p3)
            if (d > targetDist) lo = mid else hi = mid
        }
        return (lo + hi) * 0.5
    }

    private fun roundCoord(c: CoordData): CoordData {
        fun r(v: Double): Double {
            if (!v.isFinite()) return v
            val rounded = round(v)
            return if (rounded == 0.0) 0.0 else rounded
        }
        return CoordData(r(c.x), r(c.y))
    }

    private fun vecOf(c: CoordData): Vec2 = Vec2(c.x, c.y)

    private fun normOrNull(v: Vec2): Vec2? {
        val l = hypot(v.x, v.y)
        return if (l > EPS) Vec2(v.x / l, v.y / l) else null
    }
}
