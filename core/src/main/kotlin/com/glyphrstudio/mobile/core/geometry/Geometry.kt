package com.glyphrstudio.mobile.core.geometry

import com.glyphrstudio.mobile.core.geometry.clipper.BezierRefitter
import com.glyphrstudio.mobile.core.geometry.clipper.PolygonClipper
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import com.glyphrstudio.mobile.core.model.ScaleAnchor
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Double) = Vec2(x * s, y * s)
    fun distanceTo(o: Vec2): Double = hypot(x - o.x, y - o.y)
    fun toCoord() = CoordData(x, y)
}

data class BoundingBox(
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double
) {
    val width: Double get() = max(0.0, maxX - minX)
    val height: Double get() = max(0.0, maxY - minY)
    val centerX: Double get() = (minX + maxX) * 0.5
    val centerY: Double get() = (minY + maxY) * 0.5
    val isValid: Boolean get() = minX <= maxX && minY <= maxY

    fun contains(p: Vec2, padding: Double = 0.0): Boolean =
        p.x in (minX - padding)..(maxX + padding) && p.y in (minY - padding)..(maxY + padding)

    fun intersects(other: BoundingBox): Boolean =
        maxX >= other.minX && minX <= other.maxX && maxY >= other.minY && minY <= other.maxY
}

object BezierMath {
    fun evalCubic(p0: Vec2, p1: Vec2, p2: Vec2, p3: Vec2, t: Double): Vec2 {
        val u = 1.0 - t
        val uu = u * u
        val tt = t * t
        val uuu = uu * u
        val ttt = tt * t
        return Vec2(
            uuu * p0.x + 3.0 * uu * t * p1.x + 3.0 * u * tt * p2.x + ttt * p3.x,
            uuu * p0.y + 3.0 * uu * t * p1.y + 3.0 * u * tt * p2.y + ttt * p3.y
        )
    }

    /**
     * Subdivides a cubic Bézier curve at t ∈ [0, 1] via de Casteljau's algorithm.
     * Returns pair of (leftSegment, rightSegment) control-point quads.
     */
    fun splitCubic(
        p0: Vec2,
        p1: Vec2,
        p2: Vec2,
        p3: Vec2,
        t: Double
    ): Pair<List<Vec2>, List<Vec2>> {
        val p01 = lerp(p0, p1, t)
        val p12 = lerp(p1, p2, t)
        val p23 = lerp(p2, p3, t)
        val p012 = lerp(p01, p12, t)
        val p123 = lerp(p12, p23, t)
        val p0123 = lerp(p012, p123, t)
        return listOf(p0, p01, p012, p0123) to listOf(p0123, p123, p23, p3)
    }

    private fun lerp(a: Vec2, b: Vec2, t: Double): Vec2 =
        Vec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    /**
     * Computes exact bounding box of a closed path by sampling each cubic segment densely
     * plus including all anchor coordinates.
     */
    fun pathBounds(path: PathData): BoundingBox? {
        val pts = path.pathPoints
        if (pts.isEmpty()) return null
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY

        fun include(x: Double, y: Double) {
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }

        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            include(p0.x, p0.y)
            if (!a.h2.use && !b.h1.use) continue
            val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
            val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)
            // Exact analytical cubic extrema for each axis: B'(t) = 3(a*t^2 + 2b*t + c) = 0
            fun includeExtrema(v0: Double, v1: Double, v2: Double, v3: Double) {
                val cA = -v0 + 3.0 * v1 - 3.0 * v2 + v3
                val cB = 2.0 * (v0 - 2.0 * v1 + v2)
                val cC = v1 - v0
                val ts = mutableListOf<Double>()
                if (abs(cA) < 1e-12) {
                    if (abs(cB) > 1e-12) {
                        val t = -cC / cB
                        if (t > 0.0 && t < 1.0) ts.add(t)
                    }
                } else {
                    val disc = cB * cB - 4.0 * cA * cC
                    if (disc >= 0.0) {
                        val s = sqrt(disc)
                        val t1 = (-cB + s) / (2.0 * cA)
                        val t2 = (-cB - s) / (2.0 * cA)
                        if (t1 > 0.0 && t1 < 1.0) ts.add(t1)
                        if (t2 > 0.0 && t2 < 1.0) ts.add(t2)
                    }
                }
                for (t in ts) {
                    val pt = evalCubic(p0, p1, p2, p3, t)
                    include(pt.x, pt.y)
                }
            }
            includeExtrema(p0.x, p1.x, p2.x, p3.x)
            includeExtrema(p0.y, p1.y, p2.y, p3.y)
        }
        return BoundingBox(minX, minY, maxX, maxY)
    }

    fun glyphBounds(glyph: GlyphData, project: GlyphrProject? = null): BoundingBox? {
        val paths = if (project != null) {
            ShapeResolver.resolvePaths(glyph, project)
        } else {
            glyph.shapes.filterIsInstance<PathData>().filter { it.visible }
        }
        return pathsBounds(paths)
    }

    fun pathsBounds(paths: List<PathData>): BoundingBox? {
        var acc: BoundingBox? = null
        paths.forEach { shape ->
            val b = pathBounds(shape) ?: return@forEach
            acc = if (acc == null) b else BoundingBox(
                min(acc!!.minX, b.minX),
                min(acc!!.minY, b.minY),
                max(acc!!.maxX, b.maxX),
                max(acc!!.maxY, b.maxY)
            )
        }
        return acc
    }

    /**
     * Finds the nearest segment and parameter t ∈ (0, 1) to a target point.
     */
    fun nearestPointOnPath(path: PathData, target: Vec2): SegmentHit? {
        val pts = path.pathPoints
        if (pts.size < 2) return null
        var bestDist = Double.POSITIVE_INFINITY
        var bestIdx = 0
        var bestT = 0.5
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
            val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)
            for (step in 1..23) {
                val t = step / 24.0
                val d = evalCubic(p0, p1, p2, p3, t).distanceTo(target)
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                    bestT = t
                }
            }
        }
        return SegmentHit(segmentIndex = bestIdx, t = bestT, distance = bestDist)
    }

    /**
     * Inserts a new PathPoint into a path by subdividing the given segment at t.
     */
    fun insertPointOnSegment(path: PathData, segmentIndex: Int, t: Double): PathData {
        val pts = path.pathPoints.toMutableList()
        if (pts.size < 2 || segmentIndex !in pts.indices) return path
        val nextIdx = (segmentIndex + 1) % pts.size
        val a = pts[segmentIndex]
        val b = pts[nextIdx]
        val p0 = Vec2(a.p.coord.x, a.p.coord.y)
        val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
        val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
        val p3 = Vec2(b.p.coord.x, b.p.coord.y)
        val (left, right) = splitCubic(p0, p1, p2, p3, t)
        val isLine = !a.h2.use && !b.h1.use

        pts[segmentIndex] = a.copy(
            h2 = if (isLine) a.h2 else ControlPointData(left[1].toCoord(), use = true)
        )
        pts[nextIdx] = b.copy(
            h1 = if (isLine) b.h1 else ControlPointData(right[2].toCoord(), use = true)
        )
        val newPt = PathPointData(
            type = if (isLine) "corner" else "flat",
            p = ControlPointData(left[3].toCoord(), use = true),
            h1 = ControlPointData(left[2].toCoord(), use = !isLine),
            h2 = ControlPointData(right[1].toCoord(), use = !isLine)
        )
        pts.add(segmentIndex + 1, newPt)
        return path.copy(pathPoints = pts)
    }

    /**
     * Simplifies a freehand polyline into a smooth closed or open PathData (Ramer-Douglas-Peucker
     * + gentle tangent handles). Ideal for finger/stylus calligraphy sketching.
     */
    fun simplifyStroke(points: List<Vec2>, epsilon: Double = 14.0): List<Vec2> =
        simplifyStrokeIndices(points, epsilon).map { points[it] }

    fun simplifyStrokeIndices(points: List<Vec2>, epsilon: Double = 14.0): List<Int> {
        if (points.size <= 2) return points.indices.toList()
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true

        fun perpendicularDist(p: Vec2, a: Vec2, b: Vec2): Double {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy)
            if (len < 1e-6) return p.distanceTo(a)
            return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
        }

        fun rdp(start: Int, end: Int) {
            var maxD = 0.0
            var idx = start
            for (i in (start + 1) until end) {
                val d = perpendicularDist(points[i], points[start], points[end])
                if (d > maxD) {
                    maxD = d
                    idx = i
                }
            }
            if (maxD > epsilon && idx != start) {
                keep[idx] = true
                rdp(start, idx)
                rdp(idx, end)
            }
        }

        rdp(0, points.lastIndex)
        return points.indices.filter { keep[it] }
    }

    fun strokeToRibbonPath(
        samples: List<Vec2>,
        halfWidths: List<Double>,
        nibAngleRad: Double = Math.toRadians(35.0),
        name: String = "Brush Stroke"
    ): PathData? {
        val keptIndices = simplifyStrokeIndices(samples, epsilon = 10.0)
        if (keptIndices.size < 2) return null
        val nx = kotlin.math.cos(nibAngleRad)
        val ny = kotlin.math.sin(nibAngleRad)
        val leftSide = mutableListOf<Vec2>()
        val rightSide = mutableListOf<Vec2>()
        for (origIdx in keptIndices) {
            val pt = samples[origIdx]
            val hw = if (halfWidths.isNotEmpty()) halfWidths[origIdx.coerceAtMost(halfWidths.lastIndex)] else 28.0
            leftSide.add(Vec2(pt.x + nx * hw, pt.y + ny * hw))
            rightSide.add(Vec2(pt.x - nx * hw, pt.y - ny * hw))
        }
        val outline = leftSide + rightSide.reversed()
        val pts = outline.map { p ->
            PathPointData(
                type = "corner",
                p = ControlPointData(p.toCoord(), use = true),
                h1 = ControlPointData(p.toCoord(), use = false),
                h2 = ControlPointData(p.toCoord(), use = false)
            )
        }
        return PathData(name = name, pathPoints = pts)
    }
}

data class SegmentHit(val segmentIndex: Int, val t: Double, val distance: Double)

enum class ControlKind { P, H1, H2 }

data class ControlPointHit(
    val shapeIndex: Int,
    val pointIndex: Int,
    val kind: ControlKind,
    val distance: Double
)

object HitTesting {
    const val TOUCH_RADIUS_PX = 56.0
    const val STYLUS_RADIUS_PX = 24.0

    fun findControlPoint(
        glyph: GlyphData,
        fontPoint: Vec2,
        zoomPxPerFontUnit: Double,
        isStylus: Boolean = false
    ): ControlPointHit? {
        val screenRadius = if (isStylus) STYLUS_RADIUS_PX else TOUCH_RADIUS_PX
        val maxFontDist = screenRadius / max(0.01, zoomPxPerFontUnit)
        var best: ControlPointHit? = null

        glyph.shapes.forEachIndexed { sIdx, shape ->
            if (shape is PathData && shape.visible && !shape.locked) {
                shape.pathPoints.forEachIndexed { pIdx, pt ->
                    val anchor = Vec2(pt.p.coord.x, pt.p.coord.y)
                    val dp = anchor.distanceTo(fontPoint)
                    if (dp <= maxFontDist && (best == null || dp < best!!.distance)) {
                        best = ControlPointHit(sIdx, pIdx, ControlKind.P, dp)
                    }
                    if (pt.h1.use) {
                        val h1 = Vec2(pt.h1.coord.x, pt.h1.coord.y)
                        val d1 = h1.distanceTo(fontPoint)
                        if (d1 <= maxFontDist && (best == null || d1 < best!!.distance)) {
                            best = ControlPointHit(sIdx, pIdx, ControlKind.H1, d1)
                        }
                    }
                    if (pt.h2.use) {
                        val h2 = Vec2(pt.h2.coord.x, pt.h2.coord.y)
                        val d2 = h2.distanceTo(fontPoint)
                        if (d2 <= maxFontDist && (best == null || d2 < best!!.distance)) {
                            best = ControlPointHit(sIdx, pIdx, ControlKind.H2, d2)
                        }
                    }
                }
            }
        }
        return best
    }
}

object Snapping {
    data class SnapResult(val point: Vec2, val snappedX: Boolean, val snappedY: Boolean)

    fun snap(
        raw: Vec2,
        gridStep: Double,
        snapToGrid: Boolean,
        guideYs: List<Double> = emptyList(),
        guideXs: List<Double> = emptyList(),
        guideThreshold: Double = 16.0
    ): SnapResult {
        var x = raw.x
        var y = raw.y
        var sx = false
        var sy = false

        if (snapToGrid && gridStep > 0.0) {
            x = Math.round(x / gridStep) * gridStep
            y = Math.round(y / gridStep) * gridStep
            sx = true
            sy = true
        }
        guideXs.minByOrNull { abs(it - raw.x) }?.let { gx ->
            if (abs(gx - raw.x) <= guideThreshold) {
                x = gx
                sx = true
            }
        }
        guideYs.minByOrNull { abs(it - raw.y) }?.let { gy ->
            if (abs(gy - raw.y) <= guideThreshold) {
                y = gy
                sy = true
            }
        }
        return SnapResult(Vec2(x, y), sx, sy)
    }
}

object ShapeOps {
    fun makeRectangle(x: Double, y: Double, w: Double, h: Double, name: String = "Rectangle"): PathData {
        val x0 = min(x, x + w)
        val x1 = max(x, x + w)
        val y0 = min(y, y + h)
        val y1 = max(y, y + h)
        val corners = listOf(Vec2(x0, y0), Vec2(x1, y0), Vec2(x1, y1), Vec2(x0, y1))
        return PathData(
            name = name,
            pathPoints = corners.map { c ->
                PathPointData(
                    type = "corner",
                    p = ControlPointData(c.toCoord(), use = true),
                    h1 = ControlPointData(c.toCoord(), use = false),
                    h2 = ControlPointData(c.toCoord(), use = false)
                )
            }
        )
    }

    fun makeOval(x: Double, y: Double, w: Double, h: Double, name: String = "Oval"): PathData {
        val cx = x + w * 0.5
        val cy = y + h * 0.5
        val rx = abs(w) * 0.5
        val ry = abs(h) * 0.5
        val k = 0.5522847498 // cubic approximation constant
        val kx = rx * k
        val ky = ry * k
        return PathData(
            name = name,
            // CCW (+1) in font space (top -> left -> bottom -> right) to match makeRectangle
            pathPoints = listOf(
                PathPointData(
                    type = "symmetric",
                    p = ControlPointData(CoordData(cx, cy + ry), use = true),
                    h1 = ControlPointData(CoordData(cx + kx, cy + ry), use = true),
                    h2 = ControlPointData(CoordData(cx - kx, cy + ry), use = true)
                ),
                PathPointData(
                    type = "symmetric",
                    p = ControlPointData(CoordData(cx - rx, cy), use = true),
                    h1 = ControlPointData(CoordData(cx - rx, cy + ky), use = true),
                    h2 = ControlPointData(CoordData(cx - rx, cy - ky), use = true)
                ),
                PathPointData(
                    type = "symmetric",
                    p = ControlPointData(CoordData(cx, cy - ry), use = true),
                    h1 = ControlPointData(CoordData(cx - kx, cy - ry), use = true),
                    h2 = ControlPointData(CoordData(cx + kx, cy - ry), use = true)
                ),
                PathPointData(
                    type = "symmetric",
                    p = ControlPointData(CoordData(cx + rx, cy), use = true),
                    h1 = ControlPointData(CoordData(cx + rx, cy - ky), use = true),
                    h2 = ControlPointData(CoordData(cx + rx, cy + ky), use = true)
                )
            )
        )
    }

    fun translate(path: PathData, dx: Double, dy: Double): PathData = path.copy(
        pathPoints = path.pathPoints.map { pt ->
            pt.copy(
                p = pt.p.copy(coord = CoordData(pt.p.coord.x + dx, pt.p.coord.y + dy)),
                h1 = pt.h1.copy(coord = CoordData(pt.h1.coord.x + dx, pt.h1.coord.y + dy)),
                h2 = pt.h2.copy(coord = CoordData(pt.h2.coord.x + dx, pt.h2.coord.y + dy))
            )
        }
    )

    fun flipHorizontal(path: PathData): PathData {
        val b = BezierMath.pathBounds(path) ?: return path
        val cx = b.centerX
        val mirrored = path.copy(
            pathPoints = path.pathPoints.map { pt ->
                pt.copy(
                    p = pt.p.copy(coord = CoordData(2 * cx - pt.p.coord.x, pt.p.coord.y)),
                    h1 = pt.h1.copy(coord = CoordData(2 * cx - pt.h1.coord.x, pt.h1.coord.y)),
                    h2 = pt.h2.copy(coord = CoordData(2 * cx - pt.h2.coord.x, pt.h2.coord.y))
                )
            }
        )
        return reverseWinding(mirrored)
    }

    fun flipVertical(path: PathData): PathData {
        val b = BezierMath.pathBounds(path) ?: return path
        val cy = b.centerY
        val mirrored = path.copy(
            pathPoints = path.pathPoints.map { pt ->
                pt.copy(
                    p = pt.p.copy(coord = CoordData(pt.p.coord.x, 2 * cy - pt.p.coord.y)),
                    h1 = pt.h1.copy(coord = CoordData(pt.h1.coord.x, 2 * cy - pt.h1.coord.y)),
                    h2 = pt.h2.copy(coord = CoordData(pt.h2.coord.x, 2 * cy - pt.h2.coord.y))
                )
            }
        )
        return reverseWinding(mirrored)
    }

    /**
     * Returns `+1` if [path] winds counter-clockwise (standard outer contour in font space),
     * `-1` if clockwise (standard hole contour), or `0` if degenerate.
     */
    fun pathWindingDirection(path: PathData): Int {
        if (path.pathPoints.size < 3) return 0
        val area = signedArea(flattenContour(path, curveSteps = 8))
        return when {
            area > 1e-3 -> 1
            area < -1e-3 -> -1
            else -> 0
        }
    }

    fun reverseWinding(path: PathData): PathData {
        if (path.pathPoints.size < 2) return path
        val rev = path.pathPoints.reversed().map { pt ->
            pt.copy(h1 = pt.h2, h2 = pt.h1)
        }
        return path.copy(pathPoints = rev)
    }

    /**
     * Normalizes contour winding order for the target binary font format using containment depth:
     * - **TTF / WOFF (`glyf`)**: outer contours = CW (`-1`), holes = CCW (`+1`).
     * - **OTF / CFF (`CFF `)**: outer contours = CCW (`+1`), holes = CW (`-1`).
     */
    fun normalizeWindingForFormat(paths: List<PathData>, format: String): List<PathData> {
        if (paths.isEmpty()) return paths
        val targetOuterSign = if (format.equals("otf", ignoreCase = true) || format.equals("cff", ignoreCase = true)) {
            1 // CCW outer for CFF/OTF
        } else {
            -1 // CW outer for TrueType/TTF/WOFF
        }
        val polys = paths.map { if (it.pathPoints.size >= 3) flattenContour(it, curveSteps = 8) else emptyList() }
        val boxes = polys.map { poly ->
            if (poly.isEmpty()) null else BoundingBox(
                poly.minOf { it.x }, poly.minOf { it.y },
                poly.maxOf { it.x }, poly.maxOf { it.y }
            )
        }

        fun pointInPoly(pt: Vec2, poly: List<Vec2>): Boolean {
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

        return paths.mapIndexed { idx, path ->
            val poly = polys[idx]
            val box = boxes[idx]
            if (poly.size < 3 || box == null) return@mapIndexed path
            val area = signedArea(poly)
            if (abs(area) < 1e-3) return@mapIndexed path
            // Vote across up to 3 distributed edge midpoints so touching vertices don't skew depth
            val samples = listOf(0, poly.size / 3, (poly.size * 2) / 3).distinct().map { i ->
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                Vec2((a.x + b.x) * 0.5, (a.y + b.y) * 0.5)
            }
            var depth = 0
            for (j in paths.indices) {
                if (j == idx) continue
                val ob = boxes[j] ?: continue
                if (ob.width * ob.height < box.width * box.height) continue
                var hits = 0
                for (sample in samples) {
                    if (ob.contains(sample) && pointInPoly(sample, polys[j])) hits++
                }
                if (hits * 2 > samples.size) depth++
            }
            val desiredSign = if (depth % 2 == 0) targetOuterSign else -targetOuterSign
            val curSign = if (area > 0) 1 else -1
            if (curSign != desiredSign) reverseWinding(path) else path
        }
    }

    fun rotate(path: PathData, angleDeg: Double, cx: Double, cy: Double): PathData {
        if (abs(angleDeg) < 1e-6) return path
        // Upstream GS2 rotates clockwise for positive degrees (angle * -1 in standard math)
        val rad = Math.toRadians(-angleDeg)
        val c = cos(rad)
        val s = sin(rad)
        fun rot(coord: CoordData): CoordData {
            val dx = coord.x - cx
            val dy = coord.y - cy
            return CoordData(cx + dx * c - dy * s, cy + dx * s + dy * c)
        }
        return path.copy(
            pathPoints = path.pathPoints.map { pt ->
                pt.copy(
                    p = pt.p.copy(coord = rot(pt.p.coord)),
                    h1 = pt.h1.copy(coord = rot(pt.h1.coord)),
                    h2 = pt.h2.copy(coord = rot(pt.h2.coord))
                )
            }
        )
    }

    fun resize(paths: List<PathData>, resizeWidth: Double, resizeHeight: Double): List<PathData> {
        if (abs(resizeWidth) < 1e-6 && abs(resizeHeight) < 1e-6) return paths
        val bounds = BezierMath.pathsBounds(paths) ?: return paths
        val curW = bounds.width
        val curH = bounds.height
        val sx = if (abs(resizeWidth) > 1e-6 && curW > 1e-6) (curW + resizeWidth) / curW else 1.0
        val sy = if (abs(resizeHeight) > 1e-6 && curH > 1e-6) (curH + resizeHeight) / curH else 1.0
        val anchorX = bounds.minX
        val anchorY = bounds.minY
        fun sc(coord: CoordData): CoordData = CoordData(
            anchorX + (coord.x - anchorX) * sx,
            anchorY + (coord.y - anchorY) * sy
        )
        val shouldReverse = sx * sy < 0.0
        return paths.map { path ->
            val scaled = path.copy(
                pathPoints = path.pathPoints.map { pt ->
                    pt.copy(
                        p = pt.p.copy(coord = sc(pt.p.coord)),
                        h1 = pt.h1.copy(coord = sc(pt.h1.coord)),
                        h2 = pt.h2.copy(coord = sc(pt.h2.coord))
                    )
                }
            )
            if (shouldReverse) reverseWinding(scaled) else scaled
        }
    }

    /**
     * Scales [paths] around [anchor] either affinely ([keepStrokeWidth] = false)
     * or via the 4-stage Topological Polygon Offset Engine ([keepStrokeWidth] = true):
     * Adaptive Flatten -> NonZero Union -> Affine-Isotropic Offset -> Extrema-Aware Cubic Refit.
     */
    fun scalePaths(
        paths: List<PathData>,
        scaleX: Double,
        scaleY: Double,
        anchor: ScaleAnchor = ScaleAnchor.CENTER,
        keepStrokeWidth: Boolean = false
    ): List<PathData> {
        if (paths.isEmpty()) return paths
        val sx = scaleX.coerceIn(0.1, 4.0)
        val sy = scaleY.coerceIn(0.1, 4.0)
        if (abs(sx - 1.0) < 1e-5 && abs(sy - 1.0) < 1e-5) return paths
        val bounds = BezierMath.pathsBounds(paths) ?: return paths
        val ax = when (anchor) {
            ScaleAnchor.ORIGIN -> 0.0
            ScaleAnchor.BASELINE, ScaleAnchor.CENTER -> bounds.centerX
        }
        val ay = when (anchor) {
            ScaleAnchor.ORIGIN -> 0.0
            ScaleAnchor.BASELINE -> bounds.minY
            ScaleAnchor.CENTER -> bounds.centerY
        }

        val targetScaledBounds = BoundingBox(
            minX = ax + (bounds.minX - ax) * sx,
            minY = ay + (bounds.minY - ay) * sy,
            maxX = ax + (bounds.maxX - ax) * sx,
            maxY = ay + (bounds.maxY - ay) * sy
        )

        fun scaleBy(input: List<PathData>, fx: Double, fy: Double): List<PathData> = input.map { path ->
            fun sc(coord: CoordData): CoordData = CoordData(
                ax + (coord.x - ax) * fx,
                ay + (coord.y - ay) * fy
            )
            path.copy(
                pathPoints = path.pathPoints.map { pt ->
                    pt.copy(
                        p = pt.p.copy(coord = sc(pt.p.coord)),
                        h1 = pt.h1.copy(coord = sc(pt.h1.coord)),
                        h2 = pt.h2.copy(coord = sc(pt.h2.coord))
                    )
                }
            )
        }

        if (!keepStrokeWidth) return scaleBy(paths, sx, sy)

        // Stage 1: Adaptive flatten (0.5 UPM) + NonZero union + stroke estimation + solid-blob bypass
        val flattened = paths.mapNotNull { path ->
            val poly = BezierRefitter.flattenAdaptive(path, flatness = 0.5)
            if (poly.size >= 3) poly else null
        }
        if (flattened.isEmpty()) return scaleBy(paths, sx, sy)

        val unioned = PolygonClipper.unionNonZero(flattened)
        if (unioned.isEmpty()) return scaleBy(paths, sx, sy)

        val (rawStemX, rawStemY, rawStemD) = estimateStrokeFromPolygons(unioned, bounds)

        // Solid-blob bypass: single convex holeless polygon that is genuinely thick/blob-like
        // (prevents skipping tilted narrow parallelogram bars whose axis-aligned bbox is squareish!)
        if (unioned.size == 1 && isSolidBlobPolygon(unioned[0], paths, rawStemD)) {
            return scaleBy(paths, sx, sy)
        }

        if (rawStemX <= 0.0 && rawStemY <= 0.0) {
            return scaleBy(paths, sx, sy)
        }

        // Stage 2: Skeleton pre-shrink to hit exact target bounding box across full scale range (0.1x..4.0x)
        val sxSkel = if (rawStemX > 0.0 && bounds.width > rawStemX * 1.5) {
            ((bounds.width * sx - rawStemX) / (bounds.width - rawStemX))
                .coerceIn(0.02, max(4.0, 2.5 * sx))
        } else sx

        val sySkel = if (rawStemY > 0.0 && bounds.height > rawStemY * 1.5) {
            ((bounds.height * sy - rawStemY) / (bounds.height - rawStemY))
                .coerceIn(0.02, max(4.0, 2.5 * sy))
        } else sy

        val scaledPolys = unioned.map { poly ->
            poly.map { p -> Vec2(ax + (p.x - ax) * sxSkel, ay + (p.y - ay) * sySkel) }
        }

        val dx = if (rawStemX > 0.0) 0.5 * rawStemX * (1.0 - sxSkel) else 0.0
        val dy = if (rawStemY > 0.0) 0.5 * rawStemY * (1.0 - sySkel) else 0.0
        if (abs(dx) < 0.05 && abs(dy) < 0.05) {
            return scaleBy(paths, sx, sy)
        }

        // Stage 3: Distortion-free anisotropic topological offset with safe erosion guard
        // for disjoint thin features (e.g. dot over an "i" when scaling strongly upward).
        var effDx = dx
        var effDy = dy
        if ((dx < 0.0 || dy < 0.0) && unioned.size > 1) {
            val outerSpansX = mutableListOf<Double>()
            val outerSpansY = mutableListOf<Double>()
            for (poly in scaledPolys) {
                if (PolygonClipper.signedArea(poly) > 0.0) {
                    val pw = poly.maxOf { it.x } - poly.minOf { it.x }
                    val ph = poly.maxOf { it.y } - poly.minOf { it.y }
                    if (pw > 1.0) outerSpansX.add(pw)
                    if (ph > 1.0) outerSpansY.add(ph)
                }
            }
            if (outerSpansX.size > 1 && effDx < 0.0) {
                val minIslandW = outerSpansX.min()
                effDx = max(effDx, -minIslandW * 0.44)
            }
            if (outerSpansY.size > 1 && effDy < 0.0) {
                val minIslandH = outerSpansY.min()
                effDy = max(effDy, -minIslandH * 0.44)
            }
        }

        var offsetPolys = PolygonClipper.offsetPolygonXY(scaledPolys, effDx, effDy, miterLimit = 3.5)
        if (offsetPolys.isEmpty()) {
            offsetPolys = PolygonClipper.offsetPolygonXY(scaledPolys, effDx * 0.5, effDy * 0.5, miterLimit = 3.5)
        }

        if (offsetPolys.isEmpty()) return scaleBy(paths, sx, sy)

        // Stage 4: Font-grade cubic Bézier refit + winding normalization + anchor alignment
        val defaultName = paths.firstOrNull()?.name ?: "Path"
        val refitPaths = offsetPolys.mapIndexed { idx, poly ->
            val expectOuter = PolygonClipper.signedArea(poly) >= 0.0
            val baseName = if (offsetPolys.size == paths.size) paths[idx].name else defaultName
            val refit = BezierRefitter.refitClosedPolygon(
                rawPoly = poly,
                name = baseName,
                rdpEpsilon = 0.15,
                fitError = 0.35
            )
            val refitArea = signedArea(flattenContour(refit, curveSteps = 8))
            if ((expectOuter && refitArea < 0.0) || (!expectOuter && refitArea > 0.0)) {
                reverseWinding(refit)
            } else {
                refit
            }
        }.filter { it.pathPoints.size >= 3 }

        if (refitPaths.isEmpty()) return scaleBy(paths, sx, sy)

        val compBounds = BezierMath.pathsBounds(refitPaths) ?: return refitPaths
        val shiftX = when (anchor) {
            ScaleAnchor.ORIGIN, ScaleAnchor.BASELINE, ScaleAnchor.CENTER -> targetScaledBounds.centerX - compBounds.centerX
        }
        val shiftY = when (anchor) {
            ScaleAnchor.ORIGIN, ScaleAnchor.CENTER -> targetScaledBounds.centerY - compBounds.centerY
            ScaleAnchor.BASELINE -> targetScaledBounds.minY - compBounds.minY
        }
        return if (abs(shiftX) < 1e-4 && abs(shiftY) < 1e-4) refitPaths
        else refitPaths.map { translate(it, shiftX, shiftY) }
    }

    // -----------------------------------------------------------------------
    // Topological offset helpers: solid-blob bypass & inward raycast estimator
    // -----------------------------------------------------------------------

    private fun isSolidBlobPolygon(
        poly: List<Vec2>,
        origPaths: List<PathData>,
        measuredThickness: Double
    ): Boolean {
        val n = poly.size
        if (n < 3) return false
        var sign = 0.0
        for (i in 0 until n) {
            val prev = poly[(i - 1 + n) % n]
            val curr = poly[i]
            val next = poly[(i + 1) % n]
            val d1x = curr.x - prev.x; val d1y = curr.y - prev.y
            val d2x = next.x - curr.x; val d2y = next.y - curr.y
            val l1 = hypot(d1x, d1y); val l2 = hypot(d2x, d2y)
            if (l1 < 1e-6 || l2 < 1e-6) continue
            val cross = d1x * d2y - d1y * d2x
            val tol = 1e-3 * l1 * l2
            if (abs(cross) <= tol) continue
            if (sign == 0.0) sign = if (cross > 0.0) 1.0 else -1.0
            else if (cross * sign < 0.0) return false
        }
        if (sign == 0.0) return false

        var minX = Double.POSITIVE_INFINITY; var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
        for (p in poly) {
            if (p.x < minX) minX = p.x; if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y; if (p.y > maxY) maxY = p.y
        }
        val w = maxX - minX
        val h = maxY - minY
        val maxDim = max(w, h)
        if (maxDim < 1e-6) return false
        val aspect = min(w, h) / maxDim
        // Only bypass squareish convex shapes if their opposing-wall thickness is genuinely blob-like
        // (tilted skinny parallelogram bars have bbox aspect > 0.65 but thin measuredThickness!)
        if (aspect > 0.65 && (measuredThickness <= 0.0 || measuredThickness >= 0.55 * maxDim)) {
            return true
        }

        // Holeless smooth oval bypass (e.g. wide/flat ellipse)
        return origPaths.size == 1 &&
            origPaths[0].pathPoints.size >= 3 &&
            origPaths[0].pathPoints.all { it.h1.use && it.h2.use }
    }

    private fun estimateStrokeFromPolygons(
        contours: List<List<Vec2>>,
        bounds: BoundingBox
    ): Triple<Double, Double, Double> {
        val maxSpan = max(bounds.width, bounds.height)
        if (maxSpan < 1e-4) return Triple(0.0, 0.0, 0.0)
        val rejectSpan = 0.85 * maxSpan
        val minHitDist = max(2.0, 0.008 * maxSpan)

        data class PolySeg(
            val contourIdx: Int,
            val localIdx: Int,
            val contourSize: Int,
            val a: Vec2,
            val b: Vec2,
            val len: Double,
            val nx: Double,
            val ny: Double,
            val cumStart: Double
        )

        val allSegs = ArrayList<PolySeg>()
        var totalLen = 0.0
        contours.forEachIndexed { cIdx, poly ->
            val n = poly.size
            if (n < 3) return@forEachIndexed
            val cleaned = ArrayList<Vec2>(n)
            for (p in poly) {
                if (cleaned.isEmpty() || hypot(p.x - cleaned.last().x, p.y - cleaned.last().y) > 1e-4) {
                    cleaned.add(p)
                }
            }
            if (cleaned.size >= 2 && hypot(cleaned.first().x - cleaned.last().x, cleaned.first().y - cleaned.last().y) <= 1e-4) {
                cleaned.removeAt(cleaned.lastIndex)
            }
            val m = cleaned.size
            if (m < 3) return@forEachIndexed
            for (i in 0 until m) {
                val a = cleaned[i]
                val b = cleaned[(i + 1) % m]
                val len = hypot(b.x - a.x, b.y - a.y)
                if (len < 1e-4) continue
                // Left-hand normal points inward into ink for both CCW outer and CW hole contours
                val nx = -(b.y - a.y) / len
                val ny = (b.x - a.x) / len
                allSegs.add(PolySeg(cIdx, i, m, a, b, len, nx, ny, totalLen))
                totalLen += len
            }
        }
        if (allSegs.isEmpty() || totalLen < 1e-4) return Triple(0.0, 0.0, 0.0)

        val xRuns = mutableListOf<Double>()
        val yRuns = mutableListOf<Double>()
        val dRuns = mutableListOf<Double>()

        val sampleCount = 96
        var segCursor = 0
        for (s in 0 until sampleCount) {
            val targetDist = ((s + 0.5) / sampleCount) * totalLen
            while (segCursor < allSegs.lastIndex && allSegs[segCursor].cumStart + allSegs[segCursor].len < targetDist) {
                segCursor++
            }
            val seg = allSegs[segCursor]
            val localT = ((targetDist - seg.cumStart) / seg.len).coerceIn(0.0, 1.0)
            val ox = seg.a.x + (seg.b.x - seg.a.x) * localT + seg.nx * 0.02
            val oy = seg.a.y + (seg.b.y - seg.a.y) * localT + seg.ny * 0.02

            var bestT = Double.POSITIVE_INFINITY
            var bestOppDot = 0.0
            for (other in allSegs) {
                if (other.contourIdx == seg.contourIdx) {
                    val dIdx = abs(other.localIdx - seg.localIdx)
                    if (dIdx == 0 || dIdx == 1 || dIdx == seg.contourSize - 1) continue
                }
                val ex = other.b.x - other.a.x
                val ey = other.b.y - other.a.y
                val denom = seg.nx * ey - seg.ny * ex
                if (abs(denom) < 1e-7) continue
                val rx = other.a.x - ox
                val ry = other.a.y - oy
                val t = (rx * ey - ry * ex) / denom
                val u = (rx * seg.ny - ry * seg.nx) / denom
                if (t > minHitDist && t < bestT && u in 0.0..1.0) {
                    bestT = t
                    bestOppDot = seg.nx * other.nx + seg.ny * other.ny
                }
            }

            // Require opposing wall to face back toward ray origin (filters corner grazes & side walls)
            if (bestT.isFinite() && bestT < rejectSpan && bestOppDot < -0.25) {
                val anx = abs(seg.nx)
                val any = abs(seg.ny)
                dRuns.add(bestT)
                if (anx >= 0.55) xRuns.add(bestT)
                if (any >= 0.55) yRuns.add(bestT)
            }
        }

        fun percentile40(values: MutableList<Double>): Double? {
            if (values.isEmpty()) return null
            values.sort()
            val idx = ((values.size - 1) * 0.40).toInt().coerceIn(0, values.lastIndex)
            return values[idx]
        }

        val dP = percentile40(dRuns) ?: 0.0
        val stemX = percentile40(xRuns) ?: if (yRuns.isEmpty() || xRuns.isEmpty()) dP.takeIf { it > 0.0 && yRuns.isEmpty() } else null
        val stemY = percentile40(yRuns) ?: if (xRuns.isEmpty() && dP > 0.0) dP else null
        return Triple(stemX ?: 0.0, stemY ?: 0.0, dP)
    }

    private fun intersectLines(p1: Vec2, d1: Vec2, p2: Vec2, d2: Vec2): Vec2? {
        val cross = d1.x * d2.y - d1.y * d2.x
        if (abs(cross) < 1e-5) return null
        val t = ((p2.x - p1.x) * d2.y - (p2.y - p1.y) * d2.x) / cross
        return Vec2(p1.x + d1.x * t, p1.y + d1.y * t)
    }

    private fun flattenContour(path: PathData, curveSteps: Int = 6): List<Vec2> {
        val pts = path.pathPoints
        if (pts.size < 2) return emptyList()
        val poly = ArrayList<Vec2>(pts.size * curveSteps)
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)
            if (!a.h2.use && !b.h1.use) {
                poly.add(p0)
            } else {
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                for (s in 0 until curveSteps) {
                    poly.add(BezierMath.evalCubic(p0, p1, p2, p3, s.toDouble() / curveSteps))
                }
            }
        }
        return poly
    }

    private fun signedArea(poly: List<Vec2>): Double = PolygonClipper.signedArea(poly)

    private fun normalizeVecOrNull(v: Vec2): Vec2? {
        val l = hypot(v.x, v.y)
        return if (l > 1e-6) Vec2(v.x / l, v.y / l) else null
    }

    /**
     * Moves an anchor (P) or Bézier handle (H1/H2) while preserving corner/flat/symmetric rules:
     * - Moving P shifts H1 and H2 by the same delta.
     * - Moving H1/H2 on a "flat" point keeps the opposite handle collinear (preserving its length).
     * - Moving H1/H2 on a "symmetric" point mirrors the opposite handle across P at equal length.
     */
    fun moveControlPoint(point: PathPointData, kind: ControlKind, target: Vec2): PathPointData {
        val anchor = Vec2(point.p.coord.x, point.p.coord.y)
        return when (kind) {
            ControlKind.P -> {
                val dx = target.x - anchor.x
                val dy = target.y - anchor.y
                point.copy(
                    p = point.p.copy(coord = target.toCoord(), use = true),
                    h1 = point.h1.copy(coord = CoordData(point.h1.coord.x + dx, point.h1.coord.y + dy)),
                    h2 = point.h2.copy(coord = CoordData(point.h2.coord.x + dx, point.h2.coord.y + dy))
                )
            }
            ControlKind.H1 -> {
                val v = target - anchor
                val len = hypot(v.x, v.y)
                val nextH2 = when {
                    point.type == "symmetric" && len > 1e-4 -> {
                        point.h2.copy(coord = (anchor - v).toCoord(), use = true)
                    }
                    point.type == "flat" && len > 1e-4 && point.h2.use -> {
                        val curLen2 = hypot(point.h2.coord.x - anchor.x, point.h2.coord.y - anchor.y)
                        val scale = curLen2 / len
                        point.h2.copy(coord = Vec2(anchor.x - v.x * scale, anchor.y - v.y * scale).toCoord())
                    }
                    else -> point.h2
                }
                point.copy(
                    h1 = point.h1.copy(coord = target.toCoord(), use = true),
                    h2 = nextH2
                )
            }
            ControlKind.H2 -> {
                val v = target - anchor
                val len = hypot(v.x, v.y)
                val nextH1 = when {
                    point.type == "symmetric" && len > 1e-4 -> {
                        point.h1.copy(coord = (anchor - v).toCoord(), use = true)
                    }
                    point.type == "flat" && len > 1e-4 && point.h1.use -> {
                        val curLen1 = hypot(point.h1.coord.x - anchor.x, point.h1.coord.y - anchor.y)
                        val scale = curLen1 / len
                        point.h1.copy(coord = Vec2(anchor.x - v.x * scale, anchor.y - v.y * scale).toCoord())
                    }
                    else -> point.h1
                }
                point.copy(
                    h1 = nextH1,
                    h2 = point.h2.copy(coord = target.toCoord(), use = true)
                )
            }
        }
    }

    /**
     * Converts a path point to "corner", "flat", or "symmetric" with sensible default handles.
     */
    fun setPointType(point: PathPointData, newType: String, defaultHandleLen: Double = 60.0): PathPointData {
        val anchor = Vec2(point.p.coord.x, point.p.coord.y)
        return when (newType) {
            "corner" -> point.copy(type = "corner")
            "flat" -> {
                val rawH1 = if (point.h1.use) Vec2(point.h1.coord.x, point.h1.coord.y) - anchor else null
                val rawH2 = if (point.h2.use) Vec2(point.h2.coord.x, point.h2.coord.y) - anchor else null
                val dirVec = when {
                    rawH1 != null && hypot(rawH1.x, rawH1.y) > 1e-6 -> rawH1
                    rawH2 != null && hypot(rawH2.x, rawH2.y) > 1e-6 -> Vec2(-rawH2.x, -rawH2.y)
                    else -> Vec2(-defaultHandleLen, 0.0)
                }
                val dLen = hypot(dirVec.x, dirVec.y)
                val dir = Vec2(dirVec.x / dLen, dirVec.y / dLen)
                val len1 = max(10.0, if (rawH1 != null && hypot(rawH1.x, rawH1.y) > 1e-6) hypot(rawH1.x, rawH1.y) else defaultHandleLen)
                val h2Len = max(10.0, if (rawH2 != null && hypot(rawH2.x, rawH2.y) > 1e-6) hypot(rawH2.x, rawH2.y) else defaultHandleLen)
                point.copy(
                    type = "flat",
                    h1 = point.h1.copy(coord = (anchor + dir * len1).toCoord(), use = true),
                    h2 = point.h2.copy(coord = (anchor - dir * h2Len).toCoord(), use = true)
                )
            }
            "symmetric" -> {
                val rawH1 = if (point.h1.use) Vec2(point.h1.coord.x, point.h1.coord.y) - anchor else null
                val rawH2 = if (point.h2.use) Vec2(point.h2.coord.x, point.h2.coord.y) - anchor else null
                val dirVec = when {
                    rawH1 != null && hypot(rawH1.x, rawH1.y) > 1e-6 -> rawH1
                    rawH2 != null && hypot(rawH2.x, rawH2.y) > 1e-6 -> Vec2(-rawH2.x, -rawH2.y)
                    else -> Vec2(-defaultHandleLen, 0.0)
                }
                val dLen = hypot(dirVec.x, dirVec.y)
                val len = max(10.0, dLen)
                val dir = Vec2(dirVec.x / dLen, dirVec.y / dLen)
                point.copy(
                    type = "symmetric",
                    h1 = point.h1.copy(coord = (anchor + dir * len).toCoord(), use = true),
                    h2 = point.h2.copy(coord = (anchor - dir * len).toCoord(), use = true)
                )
            }
            else -> point
        }
    }
}

/**
 * Recursively resolves PathData and linked ComponentInstanceData shapes into flat PathData lists,
 * matching upstream Glyphr Studio 2 component transforms (with cycle protection).
 */
object ShapeResolver {
    /**
     * Builds a reverse dependency index mapping each linked source item ID to the set of
     * item IDs (glyphs, components, ligatures, positional/contextual alternates) that directly
     * reference it via [ComponentInstanceData].
     */
    fun buildReverseLinkMap(project: GlyphrProject): Map<String, Set<String>> {
        val reverse = mutableMapOf<String, MutableSet<String>>()
        fun scan(items: Collection<GlyphData>) {
            for (item in items) {
                for (s in item.shapes) {
                    if (s is ComponentInstanceData && s.link.isNotBlank()) {
                        reverse.getOrPut(s.link) { mutableSetOf() }.add(item.id)
                    }
                }
            }
        }
        scan(project.glyphs.values)
        scan(project.components.values)
        scan(project.ligatures.values)
        scan(project.positionalAlternatives.values)
        scan(project.contextualAlternatives.values)
        return reverse
    }

    /**
     * Returns [sourceId] plus all items that directly or transitively link to [sourceId]
     * (cycle-safe BFS). Used to invalidate dependent cached paths whenever a source changes.
     */
    fun collectDependentIds(sourceId: String, reverseLinks: Map<String, Set<String>>): Set<String> {
        val visited = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(sourceId)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (!visited.add(cur)) continue
            val dependents = reverseLinks[cur] ?: continue
            for (dep in dependents) {
                if (dep !in visited) queue.add(dep)
            }
        }
        return visited
    }

    fun collectDependentIds(sourceId: String, project: GlyphrProject): Set<String> =
        collectDependentIds(sourceId, buildReverseLinkMap(project))

    /**
     * Returns true if linking [sourceId] inside [targetGlyphId] would introduce a cycle.
     */
    fun wouldCreateCycle(targetGlyphId: String, sourceId: String, project: GlyphrProject): Boolean {
        if (targetGlyphId == sourceId) return true
        val visited = mutableSetOf<String>()
        val stack = ArrayDeque<String>()
        stack.add(sourceId)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            if (cur == targetGlyphId) return true
            if (!visited.add(cur)) continue
            val item = project.getItem(cur) ?: continue
            for (s in item.shapes) {
                if (s is ComponentInstanceData && s.link.isNotBlank()) {
                    stack.add(s.link)
                }
            }
        }
        return false
    }

    /**
     * Resolves a single [ComponentInstanceData] into flat transformed [PathData] outlines.
     */
    fun resolveComponentInstance(
        shape: ComponentInstanceData,
        project: GlyphrProject,
        maxDepth: Int = 8,
        visited: Set<String> = emptySet()
    ): List<PathData> {
        if (maxDepth <= 0 || shape.link.isBlank() || shape.link in visited) return emptyList()
        val target = project.getItem(shape.link) ?: return emptyList()
        var linked = resolvePaths(target, project, maxDepth - 1, visited + shape.link)
        if (linked.isEmpty()) return emptyList()
        val initialBounds = BezierMath.pathsBounds(linked)
        if (shape.rotateFirst && initialBounds != null && abs(shape.rotation) > 1e-6) {
            linked = linked.map { ShapeOps.rotate(it, shape.rotation, initialBounds.centerX, initialBounds.centerY) }
        }
        if (shape.isFlippedEW) {
            val b = BezierMath.pathsBounds(linked)
            if (b != null) {
                val cx = b.centerX
                linked = linked.map { path ->
                    path.copy(
                        pathPoints = path.pathPoints.map { pt ->
                            pt.copy(
                                p = pt.p.copy(coord = CoordData(2 * cx - pt.p.coord.x, pt.p.coord.y)),
                                h1 = pt.h1.copy(coord = CoordData(2 * cx - pt.h1.coord.x, pt.h1.coord.y)),
                                h2 = pt.h2.copy(coord = CoordData(2 * cx - pt.h2.coord.x, pt.h2.coord.y))
                            )
                        }
                    )
                }
            }
        }
        if (shape.isFlippedNS) {
            val b = BezierMath.pathsBounds(linked)
            if (b != null) {
                val cy = b.centerY
                linked = linked.map { path ->
                    path.copy(
                        pathPoints = path.pathPoints.map { pt ->
                            pt.copy(
                                p = pt.p.copy(coord = CoordData(pt.p.coord.x, 2 * cy - pt.p.coord.y)),
                                h1 = pt.h1.copy(coord = CoordData(pt.h1.coord.x, 2 * cy - pt.h1.coord.y)),
                                h2 = pt.h2.copy(coord = CoordData(pt.h2.coord.x, 2 * cy - pt.h2.coord.y))
                            )
                        }
                    )
                }
            }
        }
        if (shape.isFlippedEW xor shape.isFlippedNS) {
            linked = linked.map(ShapeOps::reverseWinding)
        }
        if (abs(shape.scaleX - 1.0) > 1e-5 || abs(shape.scaleY - 1.0) > 1e-5) {
            linked = ShapeOps.scalePaths(
                paths = linked,
                scaleX = shape.scaleX,
                scaleY = shape.scaleY,
                anchor = shape.scaleAnchor,
                keepStrokeWidth = shape.keepStrokeWidth
            )
        }
        if (abs(shape.translateX) > 1e-6 || abs(shape.translateY) > 1e-6) {
            linked = linked.map { ShapeOps.translate(it, shape.translateX, shape.translateY) }
        }
        if (abs(shape.resizeWidth) > 1e-6 || abs(shape.resizeHeight) > 1e-6) {
            linked = ShapeOps.resize(linked, shape.resizeWidth, shape.resizeHeight)
        }
        if (shape.reverseWinding) {
            linked = linked.map(ShapeOps::reverseWinding)
        }
        if (!shape.rotateFirst && abs(shape.rotation) > 1e-6) {
            val b = BezierMath.pathsBounds(linked)
            if (b != null) {
                linked = linked.map { ShapeOps.rotate(it, shape.rotation, b.centerX, b.centerY) }
            }
        }
        return linked
    }

    fun resolvePaths(
        glyph: GlyphData,
        project: GlyphrProject,
        maxDepth: Int = 8,
        visited: Set<String> = setOf(glyph.id)
    ): List<PathData> {
        if (maxDepth <= 0) return emptyList()
        val out = mutableListOf<PathData>()
        for (shape in glyph.shapes) {
            when (shape) {
                is PathData -> if (shape.visible) out.add(shape)
                is ComponentInstanceData -> {
                    out.addAll(resolveComponentInstance(shape, project, maxDepth, visited))
                }
            }
        }
        return out
    }
}

/**
 * Bounded per-glyph immutable snapshot undo/redo stack (capped at [maxEntries]).
 */
class GlyphHistory(private val maxEntries: Int = 50) {
    private val undoStack = ArrayDeque<GlyphData>()
    private val redoStack = ArrayDeque<GlyphData>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    fun push(previousState: GlyphData) {
        if (undoStack.lastOrNull() == previousState) return
        undoStack.addLast(previousState)
        if (undoStack.size > maxEntries) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(currentState: GlyphData): GlyphData? {
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeLast()
        redoStack.addLast(currentState)
        return prev
    }

    fun redo(currentState: GlyphData): GlyphData? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(currentState)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
