package com.glyphrstudio.mobile.core.svg

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-JVM SVG document / path-data importer and exporter for glyph outlines.
 */
object SvgPathIO {

    private const val CIRCLE_K = 0.5522847498307936
    private const val EPS = 1e-6

    private val SVG_TAG_DETECT = Regex(
        "<(svg|path|rect|circle|ellipse|polygon|polyline|line)\\b",
        RegexOption.IGNORE_CASE
    )
    private val XML_COMMENT_REGEX = Regex("<!--[\\s\\S]*?-->")
    private val ELEMENT_REGEX = Regex(
        "<(svg|path|rect|circle|ellipse|polygon|polyline|line)\\b((?:\"[^\"]*\"|'[^']*'|[^>\"'])*)/?>",
        RegexOption.IGNORE_CASE
    )
    private val ATTR_REGEX = Regex(
        "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')"
    )
    private val LEADING_NUMBER_REGEX = Regex("^[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?")

    /**
     * Parses either a raw SVG path `d` string or an SVG markup snippet/document into font-space
     * [PathData] contours flipped to Y-up, scaled uniformly to fit [capHeight], and anchored at
     * `([targetMinX], 0.0)`.
     */
    fun parseSvgOrPath(
        input: String,
        capHeight: Double = 700.0,
        targetMinX: Double = 50.0,
        baseName: String = "SVG"
    ): List<PathData> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return emptyList()

        val rawPaths = ArrayList<PathData>()
        var viewBoxMaxY: Double? = null
        var heightAttr: Double? = null

        if (SVG_TAG_DETECT.containsMatchIn(trimmed)) {
            val cleaned = XML_COMMENT_REGEX.replace(trimmed, "")
            for (match in ELEMENT_REGEX.findAll(cleaned)) {
                val tag = match.groupValues[1].lowercase(Locale.US)
                val attrs = parseAttributes(match.groupValues[2])
                when (tag) {
                    "svg" -> {
                        attrs["viewbox"]?.let { vb ->
                            val nums = parseNumberList(vb)
                            if (nums.size >= 4 && nums[3] > 0.0) {
                                viewBoxMaxY = nums[1] + nums[3]
                            }
                        }
                        if (viewBoxMaxY == null) {
                            attrs["height"]?.let { hStr ->
                                parseLeadingNumber(hStr)?.takeIf { it > 0.0 }?.let { heightAttr = it }
                            }
                        }
                    }
                    "path" -> attrs["d"]?.let { d ->
                        rawPaths.addAll(parsePathData(d, baseName))
                    }
                    "rect" -> parseRect(attrs, baseName)?.let(rawPaths::add)
                    "circle" -> parseCircle(attrs, baseName)?.let(rawPaths::add)
                    "ellipse" -> parseEllipse(attrs, baseName)?.let(rawPaths::add)
                    "polygon" -> attrs["points"]?.let { parsePoly(it, closed = true, baseName)?.let(rawPaths::add) }
                    "polyline" -> attrs["points"]?.let { parsePoly(it, closed = false, baseName)?.let(rawPaths::add) }
                    "line" -> parseLine(attrs, baseName)?.let(rawPaths::add)
                }
            }
        } else {
            rawPaths.addAll(parsePathData(trimmed, baseName))
        }

        if (rawPaths.isEmpty()) return emptyList()
        val rawBounds = BezierMath.pathsBounds(rawPaths) ?: return emptyList()
        val refMaxY = viewBoxMaxY ?: heightAttr ?: rawBounds.maxY

        val flipped = rawPaths.map { path ->
            path.copy(
                pathPoints = path.pathPoints.map { pt ->
                    pt.copy(
                        p = pt.p.copy(coord = CoordData(pt.p.coord.x, refMaxY - pt.p.coord.y)),
                        h1 = pt.h1.copy(coord = CoordData(pt.h1.coord.x, refMaxY - pt.h1.coord.y)),
                        h2 = pt.h2.copy(coord = CoordData(pt.h2.coord.x, refMaxY - pt.h2.coord.y))
                    )
                }
            )
        }

        val flippedBounds = BezierMath.pathsBounds(flipped) ?: return emptyList()
        val scale = if (flippedBounds.height > EPS && capHeight.isFinite() && capHeight > 0.0) {
            capHeight / flippedBounds.height
        } else {
            1.0
        }

        val transformed = flipped.mapIndexed { idx, path ->
            val name = if (flipped.size == 1) baseName else "$baseName ${idx + 1}"
            fun mapCoord(c: CoordData) = CoordData(
                targetMinX + (c.x - flippedBounds.minX) * scale,
                (c.y - flippedBounds.minY) * scale
            )
            path.copy(
                name = name,
                pathPoints = path.pathPoints.map { pt ->
                    pt.copy(
                        p = pt.p.copy(coord = mapCoord(pt.p.coord)),
                        h1 = pt.h1.copy(coord = mapCoord(pt.h1.coord)),
                        h2 = pt.h2.copy(coord = mapCoord(pt.h2.coord))
                    )
                }
            )
        }

        val closedIndices = transformed.indices.filter { transformed[it].isClosed && transformed[it].pathPoints.size >= 3 }
        if (closedIndices.isEmpty()) return transformed

        val normalizedClosed = ShapeOps.normalizeWindingForFormat(closedIndices.map { transformed[it] }, "otf")
        val result = transformed.toMutableList()
        closedIndices.forEachIndexed { listIdx, origIdx ->
            val norm = normalizedClosed[listIdx]
            result[origIdx] = norm.copy(winding = ShapeOps.pathWindingDirection(norm), isClosed = true)
        }
        return result
    }

    /**
     * Serializes font-space [PathData] contours into an SVG path `d` string flipped to Y-down
     * around [ascent].
     */
    fun pathsToSvgPathData(paths: List<PathData>, ascent: Double = 800.0): String {
        val parts = ArrayList<String>(paths.size)
        for (path in paths) {
            if (!path.visible || path.pathPoints.size < 2) continue
            val pts = path.pathPoints
            val sb = StringBuilder()
            val start = pts[0]
            sb.append("M ")
                .append(fmt(start.p.coord.x))
                .append(' ')
                .append(fmt(ascent - start.p.coord.y))

            val segCount = if (path.isClosed) pts.size else pts.size - 1
            for (i in 0 until segCount) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                val isLine = !a.h2.use && !b.h1.use
                if (isLine) {
                    if (!(path.isClosed && i == segCount - 1)) {
                        sb.append(" L ")
                            .append(fmt(b.p.coord.x))
                            .append(' ')
                            .append(fmt(ascent - b.p.coord.y))
                    }
                } else {
                    val c1x = a.h2.effectiveX(a.p.coord)
                    val c1y = ascent - a.h2.effectiveY(a.p.coord)
                    val c2x = b.h1.effectiveX(b.p.coord)
                    val c2y = ascent - b.h1.effectiveY(b.p.coord)
                    val bx = b.p.coord.x
                    val by = ascent - b.p.coord.y
                    sb.append(" C ")
                        .append(fmt(c1x)).append(' ').append(fmt(c1y)).append(' ')
                        .append(fmt(c2x)).append(' ').append(fmt(c2y)).append(' ')
                        .append(fmt(bx)).append(' ').append(fmt(by))
                }
            }
            if (path.isClosed) sb.append(" Z")
            parts.add(sb.toString())
        }
        return parts.joinToString(" ")
    }

    /**
     * Renders [glyph] (resolving linked components via [ShapeResolver]) into a standalone SVG document.
     */
    fun glyphToSvgDocument(glyph: GlyphData, project: GlyphrProject): String {
        val resolved = ShapeResolver.resolvePaths(glyph, project)
        val bounds = BezierMath.pathsBounds(resolved)
        val font = project.settings.font
        val vbWidth = maxOf(glyph.advanceWidth, bounds?.maxX ?: 0.0, 100.0)
        val vbHeight = (font.ascent - font.descent).coerceAtLeast(font.upm).toDouble()
        val ascent = font.ascent.toDouble()

        val closedD = pathsToSvgPathData(resolved.filter { it.isClosed }, ascent)
        val openD = pathsToSvgPathData(resolved.filter { !it.isClosed }, ascent)

        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
            append(fmt(vbWidth)).append(' ').append(fmt(vbHeight))
            append("\" width=\"").append(fmt(vbWidth))
            append("\" height=\"").append(fmt(vbHeight)).append("\">\n")
            if (closedD.isNotEmpty()) {
                append("  <path d=\"").append(closedD).append("\" fill=\"#000000\" fill-rule=\"nonzero\"/>\n")
            }
            if (openD.isNotEmpty()) {
                append("  <path d=\"").append(openD)
                append("\" fill=\"none\" stroke=\"#000000\" stroke-width=\"12\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>\n")
            }
            append("</svg>")
        }
    }

    private fun parsePathData(d: String, baseName: String): List<PathData> {
        val reader = PathDataReader(d)
        val paths = ArrayList<PathData>()

        var currentPoints: MutableList<PathPointData>? = null
        var cur = Vec2(0.0, 0.0)
        var subpathStart = Vec2(0.0, 0.0)
        var lastCmd = ' '
        var lastCubicCtrl: Vec2? = null
        var lastQuadCtrl: Vec2? = null

        fun flushCurrent(closed: Boolean) {
            val pts = currentPoints ?: return
            currentPoints = null
            if (pts.isEmpty()) return
            if (closed && pts.size >= 2) {
                val first = pts.first()
                val last = pts.last()
                if (hypot(first.p.coord.x - last.p.coord.x, first.p.coord.y - last.p.coord.y) <= 1e-4) {
                    pts[0] = first.copy(h1 = last.h1)
                    pts.removeAt(pts.lastIndex)
                }
            }
            if (pts.size >= 2) {
                paths.add(PathData(name = baseName, pathPoints = pts.toList(), isClosed = closed))
            }
        }

        fun ensureStarted(x: Double, y: Double) {
            if (currentPoints == null) {
                currentPoints = mutableListOf(cornerPoint(x, y))
                subpathStart = Vec2(x, y)
            }
        }

        fun appendLine(target: Vec2) {
            val pts = currentPoints ?: run {
                ensureStarted(target.x, target.y)
                return
            }
            val last = pts.last()
            if (hypot(target.x - last.p.coord.x, target.y - last.p.coord.y) <= 1e-9) return
            pts.add(cornerPoint(target.x, target.y))
        }

        fun appendCubic(c1: Vec2, c2: Vec2, target: Vec2) {
            val pts = currentPoints ?: run {
                ensureStarted(cur.x, cur.y)
                currentPoints!!
            }
            val lastIdx = pts.lastIndex
            pts[lastIdx] = pts[lastIdx].copy(
                h2 = ControlPointData(c1.toCoord(), use = true)
            )
            pts.add(
                PathPointData(
                    type = "corner",
                    p = ControlPointData(target.toCoord(), use = true),
                    h1 = ControlPointData(c2.toCoord(), use = true),
                    h2 = ControlPointData(target.toCoord(), use = false)
                )
            )
        }

        var cmd = ' '
        while (true) {
            reader.skipSeparators()
            if (!reader.hasMore()) break
            val nextCmd = reader.peekCommand()
            if (nextCmd != null) {
                cmd = nextCmd
                reader.consumeChar()
            } else if (cmd == ' ') {
                break
            } else if (cmd == 'M') {
                cmd = 'L'
            } else if (cmd == 'm') {
                cmd = 'l'
            }

            when (cmd) {
                'M', 'm' -> {
                    val x = reader.readNumber() ?: break
                    val y = reader.readNumber() ?: break
                    flushCurrent(closed = false)
                    val target = if (cmd == 'm') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    currentPoints = mutableListOf(cornerPoint(target.x, target.y))
                    cur = target
                    subpathStart = target
                    lastCubicCtrl = null
                    lastQuadCtrl = null
                    lastCmd = cmd
                }
                'L', 'l' -> {
                    val x = reader.readNumber() ?: break
                    val y = reader.readNumber() ?: break
                    val target = if (cmd == 'l') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    ensureStarted(cur.x, cur.y)
                    appendLine(target)
                    cur = target
                    lastCubicCtrl = null
                    lastQuadCtrl = null
                    lastCmd = cmd
                }
                'H', 'h' -> {
                    val x = reader.readNumber() ?: break
                    val target = Vec2(if (cmd == 'h') cur.x + x else x, cur.y)
                    ensureStarted(cur.x, cur.y)
                    appendLine(target)
                    cur = target
                    lastCubicCtrl = null
                    lastQuadCtrl = null
                    lastCmd = cmd
                }
                'V', 'v' -> {
                    val y = reader.readNumber() ?: break
                    val target = Vec2(cur.x, if (cmd == 'v') cur.y + y else y)
                    ensureStarted(cur.x, cur.y)
                    appendLine(target)
                    cur = target
                    lastCubicCtrl = null
                    lastQuadCtrl = null
                    lastCmd = cmd
                }
                'C', 'c' -> {
                    val x1 = reader.readNumber() ?: break
                    val y1 = reader.readNumber() ?: break
                    val x2 = reader.readNumber() ?: break
                    val y2 = reader.readNumber() ?: break
                    val x = reader.readNumber() ?: break
                    val y = reader.readNumber() ?: break
                    val isRel = cmd == 'c'
                    val c1 = if (isRel) Vec2(cur.x + x1, cur.y + y1) else Vec2(x1, y1)
                    val c2 = if (isRel) Vec2(cur.x + x2, cur.y + y2) else Vec2(x2, y2)
                    val target = if (isRel) Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    ensureStarted(cur.x, cur.y)
                    appendCubic(c1, c2, target)
                    cur = target
                    lastCubicCtrl = c2
                    lastQuadCtrl = null
                    lastCmd = cmd
                }
                'S', 's' -> {
                    val x2 = reader.readNumber() ?: break
                    val y2 = reader.readNumber() ?: break
                    val x = reader.readNumber() ?: break
                    val y = reader.readNumber() ?: break
                    val isRel = cmd == 's'
                    val c1 = if (lastCmd == 'C' || lastCmd == 'c' || lastCmd == 'S' || lastCmd == 's') {
                        val prev = lastCubicCtrl ?: cur
                        Vec2(2.0 * cur.x - prev.x, 2.0 * cur.y - prev.y)
                    } else {
                        cur
                    }
                    val c2 = if (isRel) Vec2(cur.x + x2, cur.y + y2) else Vec2(x2, y2)
                    val target = if (isRel) Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    ensureStarted(cur.x, cur.y)
                    appendCubic(c1, c2, target)
                    cur = target
                    lastCubicCtrl = c2
                    lastQuadCtrl = null
                    lastCmd = cmd
                }
                'Q', 'q' -> {
                    val qx = reader.readNumber() ?: break
                    val qy = reader.readNumber() ?: break
                    val x = reader.readNumber() ?: break
                    val y = reader.readNumber() ?: break
                    val isRel = cmd == 'q'
                    val q = if (isRel) Vec2(cur.x + qx, cur.y + qy) else Vec2(qx, qy)
                    val target = if (isRel) Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    val c1 = Vec2(cur.x + (2.0 / 3.0) * (q.x - cur.x), cur.y + (2.0 / 3.0) * (q.y - cur.y))
                    val c2 = Vec2(target.x + (2.0 / 3.0) * (q.x - target.x), target.y + (2.0 / 3.0) * (q.y - target.y))
                    ensureStarted(cur.x, cur.y)
                    appendCubic(c1, c2, target)
                    cur = target
                    lastQuadCtrl = q
                    lastCubicCtrl = null
                    lastCmd = cmd
                }
                'T', 't' -> {
                    val x = reader.readNumber() ?: break
                    val y = reader.readNumber() ?: break
                    val isRel = cmd == 't'
                    val q = if (lastCmd == 'Q' || lastCmd == 'q' || lastCmd == 'T' || lastCmd == 't') {
                        val prev = lastQuadCtrl ?: cur
                        Vec2(2.0 * cur.x - prev.x, 2.0 * cur.y - prev.y)
                    } else {
                        cur
                    }
                    val target = if (isRel) Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    val c1 = Vec2(cur.x + (2.0 / 3.0) * (q.x - cur.x), cur.y + (2.0 / 3.0) * (q.y - cur.y))
                    val c2 = Vec2(target.x + (2.0 / 3.0) * (q.x - target.x), target.y + (2.0 / 3.0) * (q.y - target.y))
                    ensureStarted(cur.x, cur.y)
                    appendCubic(c1, c2, target)
                    cur = target
                    lastQuadCtrl = q
                    lastCubicCtrl = null
                    lastCmd = cmd
                }
                'A', 'a' -> {
                    val rx = reader.readNumber() ?: break
                    val ry = reader.readNumber() ?: break
                    val xAxisRot = reader.readNumber() ?: break
                    val largeArc = reader.readFlag() ?: break
                    val sweep = reader.readFlag() ?: break
                    val x = reader.readNumber() ?: break
                    val y = reader.readNumber() ?: break
                    val target = if (cmd == 'a') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    ensureStarted(cur.x, cur.y)
                    val segs = arcToCubics(cur, rx, ry, xAxisRot, largeArc, sweep, target)
                    if (segs.isEmpty()) {
                        appendLine(target)
                    } else {
                        for ((c1, c2, end) in segs) {
                            appendCubic(c1, c2, end)
                        }
                    }
                    cur = target
                    lastCubicCtrl = null
                    lastQuadCtrl = null
                    lastCmd = cmd
                }
                'Z', 'z' -> {
                    flushCurrent(closed = true)
                    cur = subpathStart
                    lastCubicCtrl = null
                    lastQuadCtrl = null
                    lastCmd = cmd
                    cmd = ' '
                }
                else -> break
            }
        }
        flushCurrent(closed = false)
        return paths
    }

    private fun arcToCubics(
        p0: Vec2,
        rawRx: Double,
        rawRy: Double,
        xAxisRotationDeg: Double,
        largeArc: Boolean,
        sweep: Boolean,
        p3: Vec2
    ): List<Triple<Vec2, Vec2, Vec2>> {
        if (hypot(p3.x - p0.x, p3.y - p0.y) < 1e-9) return emptyList()
        var rx = abs(rawRx)
        var ry = abs(rawRy)
        if (rx < 1e-9 || ry < 1e-9) return emptyList()

        val phi = Math.toRadians(xAxisRotationDeg % 360.0)
        val cosPhi = cos(phi)
        val sinPhi = sin(phi)

        val dx2 = (p0.x - p3.x) * 0.5
        val dy2 = (p0.y - p3.y) * 0.5
        val x1p = cosPhi * dx2 + sinPhi * dy2
        val y1p = -sinPhi * dx2 + cosPhi * dy2

        val x1p2 = x1p * x1p
        val y1p2 = y1p * y1p
        val lambda = x1p2 / (rx * rx) + y1p2 / (ry * ry)
        if (lambda > 1.0) {
            val scale = sqrt(lambda)
            rx *= scale
            ry *= scale
        }

        val rx2 = rx * rx
        val ry2 = ry * ry
        val num = max(0.0, rx2 * ry2 - rx2 * y1p2 - ry2 * x1p2)
        val den = rx2 * y1p2 + ry2 * x1p2
        val sign = if (largeArc == sweep) -1.0 else 1.0
        val coef = if (den > 1e-12) sign * sqrt(num / den) else 0.0
        val cxp = coef * (rx * y1p / ry)
        val cyp = coef * (-ry * x1p / rx)

        val cx = cosPhi * cxp - sinPhi * cyp + (p0.x + p3.x) * 0.5
        val cy = sinPhi * cxp + cosPhi * cyp + (p0.y + p3.y) * 0.5

        val ux = (x1p - cxp) / rx
        val uy = (y1p - cyp) / ry
        val vx = (-x1p - cxp) / rx
        val vy = (-y1p - cyp) / ry

        val theta1 = vectorAngle(1.0, 0.0, ux, uy)
        var dTheta = vectorAngle(ux, uy, vx, vy)
        if (!sweep && dTheta > 0.0) dTheta -= 2.0 * PI
        else if (sweep && dTheta < 0.0) dTheta += 2.0 * PI

        val segCount = ceil(abs(dTheta) / (PI * 0.5)).toInt().coerceIn(1, 4)
        val step = dTheta / segCount
        val alpha = (4.0 / 3.0) * tan(step * 0.25)

        fun mapEllipse(ex: Double, ey: Double): Vec2 = Vec2(
            cx + cosPhi * rx * ex - sinPhi * ry * ey,
            cy + sinPhi * rx * ex + cosPhi * ry * ey
        )

        val result = ArrayList<Triple<Vec2, Vec2, Vec2>>(segCount)
        var angle = theta1
        for (i in 0 until segCount) {
            val nextAngle = angle + step
            val cos1 = cos(angle)
            val sin1 = sin(angle)
            val cos2 = cos(nextAngle)
            val sin2 = sin(nextAngle)
            val c1 = mapEllipse(cos1 - alpha * sin1, sin1 + alpha * cos1)
            val c2 = mapEllipse(cos2 + alpha * sin2, sin2 - alpha * cos2)
            val end = if (i == segCount - 1) p3 else mapEllipse(cos2, sin2)
            result.add(Triple(c1, c2, end))
            angle = nextAngle
        }
        return result
    }

    private fun vectorAngle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
        val dot = ux * vx + uy * vy
        val len = hypot(ux, uy) * hypot(vx, vy)
        if (len < 1e-12) return 0.0
        val angle = acos((dot / len).coerceIn(-1.0, 1.0))
        return if (ux * vy - uy * vx < 0.0) -angle else angle
    }

    private fun parseRect(attrs: Map<String, String>, baseName: String): PathData? {
        val x = attrs["x"]?.let(::parseLeadingNumber) ?: 0.0
        val y = attrs["y"]?.let(::parseLeadingNumber) ?: 0.0
        val w = attrs["width"]?.let(::parseLeadingNumber) ?: return null
        val h = attrs["height"]?.let(::parseLeadingNumber) ?: return null
        if (w <= 0.0 || h <= 0.0) return null
        val rawRx = attrs["rx"]?.let(::parseLeadingNumber)
        val rawRy = attrs["ry"]?.let(::parseLeadingNumber)
        var rx = rawRx ?: rawRy ?: 0.0
        var ry = rawRy ?: rawRx ?: 0.0
        rx = rx.coerceIn(0.0, w * 0.5)
        ry = ry.coerceIn(0.0, h * 0.5)
        if (rx <= EPS || ry <= EPS) {
            return PathData(
                name = baseName,
                pathPoints = listOf(
                    cornerPoint(x, y),
                    cornerPoint(x + w, y),
                    cornerPoint(x + w, y + h),
                    cornerPoint(x, y + h)
                ),
                isClosed = true
            )
        }
        val kx = rx * CIRCLE_K
        val ky = ry * CIRCLE_K
        val x0 = x
        val x1 = x + w
        val y0 = y
        val y1 = y + h
        val d = "M ${fmt(x0 + rx)} ${fmt(y0)} " +
            "L ${fmt(x1 - rx)} ${fmt(y0)} " +
            "C ${fmt(x1 - rx + kx)} ${fmt(y0)} ${fmt(x1)} ${fmt(y0 + ry - ky)} ${fmt(x1)} ${fmt(y0 + ry)} " +
            "L ${fmt(x1)} ${fmt(y1 - ry)} " +
            "C ${fmt(x1)} ${fmt(y1 - ry + ky)} ${fmt(x1 - rx + kx)} ${fmt(y1)} ${fmt(x1 - rx)} ${fmt(y1)} " +
            "L ${fmt(x0 + rx)} ${fmt(y1)} " +
            "C ${fmt(x0 + rx - kx)} ${fmt(y1)} ${fmt(x0)} ${fmt(y1 - ry + ky)} ${fmt(x0)} ${fmt(y1 - ry)} " +
            "L ${fmt(x0)} ${fmt(y0 + ry)} " +
            "C ${fmt(x0)} ${fmt(y0 + ry - ky)} ${fmt(x0 + rx - kx)} ${fmt(y0)} ${fmt(x0 + rx)} ${fmt(y0)} Z"
        return parsePathData(d, baseName).firstOrNull()
    }

    private fun parseCircle(attrs: Map<String, String>, baseName: String): PathData? {
        val cx = attrs["cx"]?.let(::parseLeadingNumber) ?: 0.0
        val cy = attrs["cy"]?.let(::parseLeadingNumber) ?: 0.0
        val r = attrs["r"]?.let(::parseLeadingNumber) ?: return null
        if (r <= 0.0) return null
        return makeEllipsePath(cx, cy, r, r, baseName)
    }

    private fun parseEllipse(attrs: Map<String, String>, baseName: String): PathData? {
        val cx = attrs["cx"]?.let(::parseLeadingNumber) ?: 0.0
        val cy = attrs["cy"]?.let(::parseLeadingNumber) ?: 0.0
        val rx = attrs["rx"]?.let(::parseLeadingNumber) ?: return null
        val ry = attrs["ry"]?.let(::parseLeadingNumber) ?: return null
        if (rx <= 0.0 || ry <= 0.0) return null
        return makeEllipsePath(cx, cy, rx, ry, baseName)
    }

    private fun makeEllipsePath(cx: Double, cy: Double, rx: Double, ry: Double, baseName: String): PathData {
        val kx = rx * CIRCLE_K
        val ky = ry * CIRCLE_K
        return PathData(
            name = baseName,
            isClosed = true,
            pathPoints = listOf(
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
                ),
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
                )
            )
        )
    }

    private fun parsePoly(pointsAttr: String, closed: Boolean, baseName: String): PathData? {
        val nums = parseNumberList(pointsAttr)
        val count = nums.size / 2
        if (count < 2) return null
        val pts = List(count) { i -> cornerPoint(nums[i * 2], nums[i * 2 + 1]) }
        return PathData(name = baseName, pathPoints = pts, isClosed = closed)
    }

    private fun parseLine(attrs: Map<String, String>, baseName: String): PathData? {
        val x1 = attrs["x1"]?.let(::parseLeadingNumber) ?: 0.0
        val y1 = attrs["y1"]?.let(::parseLeadingNumber) ?: 0.0
        val x2 = attrs["x2"]?.let(::parseLeadingNumber) ?: 0.0
        val y2 = attrs["y2"]?.let(::parseLeadingNumber) ?: 0.0
        return PathData(
            name = baseName,
            pathPoints = listOf(cornerPoint(x1, y1), cornerPoint(x2, y2)),
            isClosed = false
        )
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (m in ATTR_REGEX.findAll(raw)) {
            val key = m.groupValues[1].lowercase(Locale.US)
            val value = if (m.groups[2] != null) m.groupValues[2] else m.groupValues[3]
            out[key] = value
        }
        return out
    }

    private fun parseLeadingNumber(raw: String): Double? =
        LEADING_NUMBER_REGEX.find(raw.trim())?.value?.toDoubleOrNull()?.takeIf { it.isFinite() }

    private fun parseNumberList(raw: String): List<Double> {
        val reader = PathDataReader(raw)
        val out = ArrayList<Double>()
        while (true) {
            val v = reader.readNumber() ?: break
            out.add(v)
        }
        return out
    }

    private fun cornerPoint(x: Double, y: Double): PathPointData {
        val c = CoordData(x, y)
        return PathPointData(
            type = "corner",
            p = ControlPointData(c, use = true),
            h1 = ControlPointData(c, use = false),
            h2 = ControlPointData(c, use = false)
        )
    }

    private fun fmt(value: Double): String {
        val clean = if (abs(value) < 0.005) 0.0 else value
        val s = String.format(Locale.US, "%.2f", clean)
        val trimmed = if ('.' in s) s.trimEnd('0').trimEnd('.') else s
        return if (trimmed.isEmpty() || trimmed == "-0") "0" else trimmed
    }

    private class PathDataReader(private val src: String) {
        private var pos = 0

        fun hasMore(): Boolean = pos < src.length

        fun skipSeparators() {
            while (pos < src.length) {
                val c = src[pos]
                if (c.isWhitespace() || c == ',') pos++ else break
            }
        }

        fun peekCommand(): Char? {
            if (pos >= src.length) return null
            val c = src[pos]
            return if (c in "MmZzLlHhVvCcSsQqTtAa") c else null
        }

        fun consumeChar(): Char = src[pos++]

        fun readFlag(): Boolean? {
            skipSeparators()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '0' -> {
                    pos++
                    false
                }
                '1' -> {
                    pos++
                    true
                }
                else -> null
            }
        }

        fun readNumber(): Double? {
            skipSeparators()
            if (pos >= src.length) return null
            val start = pos
            if (src[pos] == '+' || src[pos] == '-') pos++
            var hasDigits = false
            while (pos < src.length && src[pos].isDigit()) {
                hasDigits = true
                pos++
            }
            if (pos < src.length && src[pos] == '.') {
                pos++
                while (pos < src.length && src[pos].isDigit()) {
                    hasDigits = true
                    pos++
                }
            }
            if (!hasDigits) {
                pos = start
                return null
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                val expStart = pos
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                var expDigits = false
                while (pos < src.length && src[pos].isDigit()) {
                    expDigits = true
                    pos++
                }
                if (!expDigits) pos = expStart
            }
            val parsed = src.substring(start, pos).toDoubleOrNull()
            if (parsed == null || !parsed.isFinite()) {
                pos = start
                return null
            }
            return parsed
        }
    }
}
