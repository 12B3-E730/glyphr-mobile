package com.glyphrstudio.mobile.core

import com.glyphrstudio.mobile.core.geometry.AlignMode
import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.BooleanMode
import com.glyphrstudio.mobile.core.geometry.BooleanOps
import com.glyphrstudio.mobile.core.geometry.CornerStyle
import com.glyphrstudio.mobile.core.geometry.OutlineOps
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.StrokeCap
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.geometry.clipper.BezierRefitter
import com.glyphrstudio.mobile.core.geometry.clipper.PolygonClipper
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.Gs2Json
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Tier1GeometryTest {

    private fun pathArea(path: PathData): Double =
        PolygonClipper.signedArea(BezierRefitter.flattenAdaptive(path, flatness = 0.25))

    private fun totalArea(paths: List<PathData>): Double =
        paths.sumOf { pathArea(it) }

    private fun makeOpenLine(p0: Vec2, p1: Vec2, name: String = "Line"): PathData = PathData(
        name = name,
        isClosed = false,
        pathPoints = listOf(
            PathPointData("corner", ControlPointData(p0.toCoord(), true), ControlPointData(p0.toCoord(), false), ControlPointData(p0.toCoord(), false)),
            PathPointData("corner", ControlPointData(p1.toCoord(), true), ControlPointData(p1.toCoord(), false), ControlPointData(p1.toCoord(), false))
        )
    )

    private fun makeArchPath(): PathData = PathData(
        name = "Arch",
        isClosed = false,
        pathPoints = listOf(
            PathPointData(
                type = "corner",
                p = ControlPointData(CoordData(0.0, 0.0), use = true),
                h1 = ControlPointData(CoordData(0.0, 0.0), use = false),
                h2 = ControlPointData(CoordData(0.0, 1000.0), use = true)
            ),
            PathPointData(
                type = "corner",
                p = ControlPointData(CoordData(500.0, 0.0), use = true),
                h1 = ControlPointData(CoordData(500.0, 1000.0), use = true),
                h2 = ControlPointData(CoordData(500.0, 0.0), use = false)
            )
        )
    )

    @Test
    fun booleanOpsOverlappingRectangles() {
        val a = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 100.0, "A")
        val b = ShapeOps.makeRectangle(50.0, 0.0, 100.0, 100.0, "B")

        val u = BooleanOps.union(listOf(a, b))
        assertEquals(1, u.size)
        assertEquals(15000.0, totalArea(u), 20.0)
        assertTrue(u.all { it.isClosed })

        val s = BooleanOps.apply(listOf(a, b), BooleanMode.SUBTRACT)
        assertEquals(1, s.size)
        assertEquals(5000.0, totalArea(s), 20.0)

        val inter = BooleanOps.intersect(listOf(a, b))
        assertEquals(1, inter.size)
        assertEquals(5000.0, totalArea(inter), 20.0)

        val xor = BooleanOps.exclude(listOf(a, b))
        assertEquals(2, xor.size)
        assertEquals(10000.0, totalArea(xor), 30.0)
    }

    @Test
    fun booleanSubtractCreatesHoleContour() {
        val outer = ShapeOps.makeRectangle(0.0, 0.0, 200.0, 200.0, "Outer")
        val inner = ShapeOps.makeRectangle(50.0, 50.0, 100.0, 100.0, "Inner")

        val res = BooleanOps.subtract(listOf(outer), listOf(inner))
        assertEquals(2, res.size)
        assertEquals(30000.0, totalArea(res), 30.0)
        val positive = res.count { pathArea(it) > 0.0 }
        val negative = res.count { pathArea(it) < 0.0 }
        assertEquals(1, positive)
        assertEquals(1, negative)
    }

    @Test
    fun booleanOpsPreserveOpenPathsAndIgnoreNaN() {
        val openLine = makeOpenLine(Vec2(0.0, 0.0), Vec2(100.0, 0.0))
        val badPath = ShapeOps.makeRectangle(Double.NaN, 0.0, 50.0, 50.0)
        val goodRect = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 100.0)

        val res = BooleanOps.union(listOf(goodRect, badPath, openLine))
        assertEquals(2, res.size)
        assertEquals(1, res.count { it.isClosed })
        assertEquals(1, res.count { !it.isClosed })
        assertEquals(10000.0, pathArea(res.first { it.isClosed }), 10.0)
    }

    @Test
    fun addExtremaInsertsArchPeakNode() {
        val arch = makeArchPath()
        val withExtrema = OutlineOps.addExtrema(arch)
        assertFalse(withExtrema.isClosed)
        assertEquals(3, withExtrema.pathPoints.size)
        val peak = withExtrema.pathPoints[1]
        assertEquals(250.0, peak.p.coord.x, 1e-3)
        assertEquals(750.0, peak.p.coord.y, 1e-3)
        assertTrue(peak.h1.use && peak.h2.use)
    }

    @Test
    fun correctPathDirectionNormalizesOuterAndHole() {
        val cwOuter = ShapeOps.reverseWinding(ShapeOps.makeRectangle(0.0, 0.0, 300.0, 300.0))
        val ccwInner = ShapeOps.makeRectangle(80.0, 80.0, 140.0, 140.0)
        val openLine = makeOpenLine(Vec2(10.0, 10.0), Vec2(90.0, 90.0))

        val fixed = OutlineOps.correctPathDirection(listOf(cwOuter, openLine, ccwInner))
        assertEquals(1, ShapeOps.pathWindingDirection(fixed[0]))
        assertFalse(fixed[1].isClosed)
        assertEquals(-1, ShapeOps.pathWindingDirection(fixed[2]))
    }

    @Test
    fun simplifyPathAndRoundToInteger() {
        val noisy = PathData(
            name = "Noisy",
            isClosed = true,
            pathPoints = listOf(
                PathPointData("corner", ControlPointData(CoordData(0.2, 0.4))),
                PathPointData("corner", ControlPointData(CoordData(0.6, 0.4))), // duplicate < minDist
                PathPointData("corner", ControlPointData(CoordData(50.3, 0.6))), // collinear
                PathPointData("corner", ControlPointData(CoordData(100.4, 0.2))),
                PathPointData("corner", ControlPointData(CoordData(100.4, 100.7))),
                PathPointData("corner", ControlPointData(CoordData(0.1, 100.3)))
            )
        )
        val simplified = OutlineOps.simplifyPath(noisy, minDist = 1.0, collinearAngleDeg = 1.5)
        assertEquals(4, simplified.pathPoints.size)
        val rounded = OutlineOps.roundToInteger(simplified)
        for (pt in rounded.pathPoints) {
            assertEquals(pt.p.coord.x, Math.rint(pt.p.coord.x), 0.0)
            assertEquals(pt.p.coord.y, Math.rint(pt.p.coord.y), 0.0)
        }
    }

    @Test
    fun cleanupAllPipeline() {
        val arch = ShapeOps.makeOval(0.0, 0.0, 200.0, 200.0)
        val cleaned = OutlineOps.cleanupAll(listOf(ShapeOps.reverseWinding(arch)))
        assertEquals(1, cleaned.size)
        assertEquals(1, ShapeOps.pathWindingDirection(cleaned[0]))
        for (pt in cleaned[0].pathPoints) {
            assertEquals(pt.p.coord.x, Math.rint(pt.p.coord.x), 0.0)
            assertEquals(pt.p.coord.y, Math.rint(pt.p.coord.y), 0.0)
        }
    }

    @Test
    fun expandOpenPathAllCapsAndFlatNib() {
        val line = makeOpenLine(Vec2(0.0, 0.0), Vec2(100.0, 0.0))

        val butt = OutlineOps.expandOpenPath(line, width = 20.0, cap = StrokeCap.BUTT)
        val square = OutlineOps.expandOpenPath(line, width = 20.0, cap = StrokeCap.SQUARE)
        val round = OutlineOps.expandOpenPath(line, width = 20.0, cap = StrokeCap.ROUND)
        val nib = OutlineOps.expandOpenPath(line, width = 20.0, cap = StrokeCap.BUTT, nibAngleDeg = 45.0)

        assertTrue(butt.isClosed)
        assertTrue(square.isClosed)
        assertTrue(round.isClosed)
        assertTrue(nib.isClosed)

        assertEquals(2000.0, pathArea(butt), 30.0)
        assertEquals(2400.0, pathArea(square), 30.0)
        assertEquals(2000.0 + PI * 100.0, pathArea(round), 80.0)
        assertTrue(pathArea(nib) > 1200.0 && pathArea(nib) < 1600.0)
    }

    @Test
    fun slicePathsByLineSplitsRectangleInHalf() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 400.0, 600.0, "Bar")
        val untouched = ShapeOps.makeRectangle(600.0, 0.0, 100.0, 100.0, "Aside")

        val sliced = OutlineOps.slicePathsByLine(
            listOf(rect, untouched),
            Vec2(200.0, -100.0),
            Vec2(200.0, 700.0)
        )
        assertEquals(3, sliced.size)
        val halfArea = 120000.0
        assertEquals(halfArea, abs(pathArea(sliced[0])), 200.0)
        assertEquals(halfArea, abs(pathArea(sliced[1])), 200.0)
        assertEquals(1, ShapeOps.pathWindingDirection(sliced[0]))
        assertEquals(1, ShapeOps.pathWindingDirection(sliced[1]))
        assertEquals(untouched, sliced[2])
    }

    @Test
    fun slicePathsByLinePreservesClockwiseWinding() {
        val cwRect = ShapeOps.reverseWinding(ShapeOps.makeRectangle(0.0, 0.0, 400.0, 600.0, "CwBar"))
        assertEquals(-1, ShapeOps.pathWindingDirection(cwRect))

        val sliced = OutlineOps.slicePathsByLine(
            listOf(cwRect),
            Vec2(200.0, -100.0),
            Vec2(200.0, 700.0)
        )
        assertEquals(2, sliced.size)
        assertEquals(-1, ShapeOps.pathWindingDirection(sliced[0]))
        assertEquals(-1, ShapeOps.pathWindingDirection(sliced[1]))
        assertEquals(-1, sliced[0].winding)
        assertEquals(-1, sliced[1].winding)
        assertEquals(120000.0, abs(pathArea(sliced[0])), 200.0)
        assertEquals(120000.0, abs(pathArea(sliced[1])), 200.0)
    }

    @Test
    fun splitContourOpenAndJoinOpenPaths() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 100.0)
        val opened = OutlineOps.splitContourOpen(rect, segmentIndex = 0, t = 0.5)
        assertEquals(1, opened.size)
        assertFalse(opened[0].isClosed)
        assertEquals(6, opened[0].pathPoints.size)

        val splitTwo = OutlineOps.splitContourOpen(opened[0], segmentIndex = 2, t = 0.5)
        assertEquals(2, splitTwo.size)
        assertFalse(splitTwo[0].isClosed)
        assertFalse(splitTwo[1].isClosed)

        val joined = OutlineOps.joinOpenPaths(splitTwo[0], splitTwo[1], maxGapSnap = 2.0)
        assertTrue(joined.isClosed)
        assertEquals(10000.0, abs(pathArea(joined)), 10.0)

        val l1 = makeOpenLine(Vec2(0.0, 0.0), Vec2(50.0, 0.0))
        val l2 = makeOpenLine(Vec2(51.5, 0.0), Vec2(100.0, 0.0))
        val snapped = OutlineOps.joinOpenPaths(l1, l2, maxGapSnap = 2.0)
        assertFalse(snapped.isClosed)
        assertEquals(3, snapped.pathPoints.size)
    }

    @Test
    fun slantPathShiftsTopEdgeByTan() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 500.0)
        val angle = 12.0
        val slanted = OutlineOps.slantPath(rect, angleDeg = angle, pivotX = 0.0, pivotY = 0.0)
        val expectedShift = 500.0 * tan(Math.toRadians(angle))

        val bottomLeft = slanted.pathPoints[0].p.coord
        val topLeft = slanted.pathPoints[3].p.coord
        assertEquals(0.0, bottomLeft.x, 1e-6)
        assertEquals(expectedShift, topLeft.x, 1e-4)
        assertEquals(expectedShift, OutlineOps.slantDeltaX(500.0, angle, 0.0), 1e-6)
    }

    @Test
    fun alignShapesAndDistribute() {
        val compGlyph = GlyphData(
            id = "comp-1",
            name = "Box",
            shapes = listOf(ShapeOps.makeRectangle(0.0, 0.0, 40.0, 40.0))
        )
        val project = GlyphrProject(components = mapOf("comp-1" to compGlyph))
        val shapes = listOf(
            ShapeOps.makeRectangle(0.0, 0.0, 40.0, 40.0),
            ShapeOps.makeRectangle(60.0, 20.0, 40.0, 40.0),
            ComponentInstanceData(name = "C", link = "comp-1", translateX = 200.0, translateY = 10.0)
        )

        val leftAligned = OutlineOps.alignShapes(shapes, setOf(0, 1, 2), AlignMode.LEFT, project)
        assertEquals(0.0, BezierMath.pathBounds(leftAligned[1] as PathData)!!.minX, 1e-4)
        assertEquals(0.0, (leftAligned[2] as ComponentInstanceData).translateX, 1e-4)

        val distributed = OutlineOps.alignShapes(shapes, setOf(0, 1, 2), AlignMode.DISTRIBUTE_H, project)
        val midBox = BezierMath.pathBounds(distributed[1] as PathData)!!
        assertEquals(100.0, midBox.minX, 1e-4)
    }

    @Test
    fun roundCornersAllStyles() {
        val square = ShapeOps.makeRectangle(0.0, 0.0, 200.0, 200.0)
        val baseArea = 40000.0

        val chamfer = OutlineOps.roundCorners(square, setOf(0), radius = 40.0, style = CornerStyle.CHAMFER)
        val fillet = OutlineOps.roundCorners(square, setOf(0), radius = 40.0, style = CornerStyle.FILLET)
        val inkTrap = OutlineOps.roundCorners(square, setOf(0), radius = 40.0, style = CornerStyle.INK_TRAP)

        assertEquals(5, chamfer.pathPoints.size)
        assertEquals(5, fillet.pathPoints.size)
        assertEquals(6, inkTrap.pathPoints.size)

        assertEquals(39200.0, pathArea(chamfer), 5.0)
        assertEquals(baseArea - (1600.0 - PI * 1600.0 * 0.25), pathArea(fillet), 20.0)
        assertTrue(pathArea(inkTrap) < pathArea(chamfer))
    }

    @Test
    fun nearestContourSnapPoint() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 100.0)
        val hitCorner = OutlineOps.nearestContourSnapPoint(listOf(rect), Vec2(-3.0, -4.0), maxDist = 10.0)
        assertNotNull(hitCorner)
        assertEquals(0.0, hitCorner!!.x, 1e-6)
        assertEquals(0.0, hitCorner.y, 1e-6)

        val hitMid = OutlineOps.nearestContourSnapPoint(listOf(rect), Vec2(50.0, 2.0), maxDist = 10.0)
        assertNotNull(hitMid)
        assertEquals(50.0, hitMid!!.x, 1e-6)
        assertEquals(0.0, hitMid.y, 1e-6)

        val hitEdge = OutlineOps.nearestContourSnapPoint(listOf(rect), Vec2(23.0, 2.0), maxDist = 10.0)
        assertNotNull(hitEdge)
        assertEquals(23.0, hitEdge!!.x, 1e-6)
        assertEquals(0.0, hitEdge.y, 1e-6)

        val miss = OutlineOps.nearestContourSnapPoint(listOf(rect), Vec2(50.0, 50.0), maxDist = 10.0)
        assertNull(miss)
    }

    @Test
    fun gs2JsonBackwardsCompatAndOpenPathRoundTrip() {
        val legacyJson = """
            {
              "settings": {
                "app": { "autoSave": true }
              },
              "glyphs": {
                "glyph-0x41": {
                  "id": "glyph-0x41",
                  "name": "A",
                  "shapes": [
                    {
                      "name": "LegacyPath",
                      "pathPoints": [
                        { "type": "corner", "p": { "coord": { "x": 0, "y": 0 } } },
                        { "type": "corner", "p": { "coord": { "x": 100, "y": 0 } } },
                        { "type": "corner", "p": { "coord": { "x": 50, "y": 100 } } }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val decoded = Gs2Json.decode(legacyJson)
        assertTrue(decoded.settings.app.exportRemoveOverlap)
        val legacyPath = decoded.glyphs["glyph-0x41"]!!.shapes.first() as PathData
        assertTrue(legacyPath.isClosed)

        val openPath = makeOpenLine(Vec2(10.0, 20.0), Vec2(80.0, 90.0), "OpenStroke")
        val updated = decoded.copy(
            settings = decoded.settings.copy(
                app = decoded.settings.app.copy(exportRemoveOverlap = false)
            ),
            glyphs = decoded.glyphs + (
                "glyph-0x42" to GlyphData(
                    id = "glyph-0x42",
                    name = "B",
                    shapes = listOf(openPath)
                )
            )
        )
        val roundTripped = Gs2Json.decode(Gs2Json.encode(updated))
        assertFalse(roundTripped.settings.app.exportRemoveOverlap)
        val rtOpen = roundTripped.glyphs["glyph-0x42"]!!.shapes.first() as PathData
        assertFalse(rtOpen.isClosed)
    }
}
