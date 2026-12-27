package com.glyphrstudio.mobile.core

import com.glyphrstudio.mobile.core.batch.BatchGlyphOps
import com.glyphrstudio.mobile.core.batch.BatchMetricsMode
import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.CurvatureComb
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.metrics.MetricsOps
import com.glyphrstudio.mobile.core.model.AppSettings
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.CustomGuideData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.Gs2Json
import com.glyphrstudio.mobile.core.model.GuideSettings
import com.glyphrstudio.mobile.core.model.NeographyData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.ProjectSettingsWrapper
import com.glyphrstudio.mobile.core.svg.SvgPathIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.round

class Tier3CoreTest {

    // -----------------------------------------------------------------------
    // Model defaults & round-trip serialization
    // -----------------------------------------------------------------------

    @Test
    fun legacyJsonLoadsSafeGuideAndReferenceDefaults() {
        val legacyJson = """
            {
              "settings": {
                "app": { "guides": { "gridShow": true } }
              },
              "glyphs": {
                "glyph-0x41": { "id": "glyph-0x41", "advanceWidth": 500, "shapes": [] }
              }
            }
        """.trimIndent()
        val project = Gs2Json.decode(legacyJson)
        val guides = project.settings.app.guides
        assertTrue(guides.showOvershoot)
        assertFalse(guides.showCurvatureComb)
        assertEquals(1.0, guides.curvatureCombScale, 1e-9)
        assertTrue(guides.customGuides.isEmpty())

        val glyph = project.glyphs["glyph-0x41"]
        assertNotNull(glyph)
        assertTrue(glyph!!.customGuides.isEmpty())
    }

    @Test
    fun customGuidesRoundTrip() {
        val projectGuide = CustomGuideData(
            id = "g-italic",
            axis = "a",
            position = 120.0,
            angleDeg = 12.0,
            label = "Slant",
            locked = true
        )
        val glyphGuide = CustomGuideData(
            id = "g-stem",
            axis = "v",
            position = 80.0,
            label = "Stem",
            locked = false
        )
        val original = GlyphrProject(
            settings = ProjectSettingsWrapper(
                app = AppSettings(
                    guides = GuideSettings(
                        showOvershoot = false,
                        showCurvatureComb = true,
                        curvatureCombScale = 1.8,
                        customGuides = listOf(projectGuide)
                    )
                )
            ),
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(
                    id = "glyph-0x41",
                    advanceWidth = 600.0,
                    customGuides = listOf(glyphGuide)
                )
            )
        )

        val decoded = Gs2Json.decode(Gs2Json.encode(original))
        val guides = decoded.settings.app.guides
        assertFalse(guides.showOvershoot)
        assertTrue(guides.showCurvatureComb)
        assertEquals(1.8, guides.curvatureCombScale, 1e-9)
        assertEquals(listOf(projectGuide), guides.customGuides)

        val decodedGlyph = decoded.glyphs["glyph-0x41"]!!
        assertEquals(listOf(glyphGuide), decodedGlyph.customGuides)
    }

    // -----------------------------------------------------------------------
    // SvgPathIO
    // -----------------------------------------------------------------------

    @Test
    fun parseRawSvgCommandsIncludingCompactNegativesAndArcFlags() {
        val d = "M0,0H40v20l-10-10C20,10 15,20 10,20S0,15 0,10Q0,5 5,5T10,0A5 5 0 0120 0Z"
        val paths = SvgPathIO.parseSvgOrPath(d, capHeight = 700.0, targetMinX = 50.0, baseName = "Glyph")
        assertEquals(1, paths.size)
        val p = paths[0]
        assertTrue(p.isClosed)
        assertTrue(p.pathPoints.size >= 8)
        val bounds = BezierMath.pathBounds(p)!!
        assertEquals(50.0, bounds.minX, 1e-3)
        assertEquals(0.0, bounds.minY, 1e-3)
        assertEquals(700.0, bounds.height, 1e-3)
    }

    @Test
    fun parseFullSvgDocumentSupportsBasicShapesAndOpenPolyline() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200">
              <rect x="10" y="10" width="60" height="80"/>
              <circle cx="120" cy="50" r="20"/>
              <ellipse cx="120" cy="120" rx="30" ry="15"/>
              <polygon points="10,120 60,120 35,170"/>
              <polyline points="80,170 120,150 160,170"/>
            </svg>
        """.trimIndent()
        val paths = SvgPathIO.parseSvgOrPath(svg, capHeight = 700.0, targetMinX = 50.0, baseName = "Shape")
        assertEquals(5, paths.size)
        assertTrue(paths[0].isClosed)
        assertTrue(paths[1].isClosed)
        assertTrue(paths[2].isClosed)
        assertTrue(paths[3].isClosed)
        assertFalse(paths[4].isClosed)
        assertEquals(1, ShapeOps.pathWindingDirection(paths[0]))
        val bounds = BezierMath.pathsBounds(paths)!!
        assertEquals(50.0, bounds.minX, 1e-2)
        assertEquals(0.0, bounds.minY, 1e-2)
        assertEquals(700.0, bounds.height, 1e-2)
    }

    @Test
    fun svgPathDataAndDocumentRoundTrip() {
        val rect = ShapeOps.makeRectangle(50.0, 0.0, 200.0, 700.0, name = "Stem")
        val oval = ShapeOps.makeOval(300.0, 100.0, 200.0, 400.0, name = "Bowl")
        val openLine = SvgPathIO.parseSvgOrPath("M 0 0 L 100 100").first().copy(isClosed = false)
        val project = GlyphrProject(
            settings = ProjectSettingsWrapper(font = FontMeta(upm = 1000, ascent = 800, descent = -200))
        )
        val glyph = GlyphData(
            id = "glyph-0x42",
            advanceWidth = 600.0,
            shapes = listOf(rect, oval, openLine)
        )

        val d = SvgPathIO.pathsToSvgPathData(listOf(rect, oval), ascent = 800.0)
        assertTrue(d.contains("M "))
        assertTrue(d.contains("C "))
        assertTrue(d.contains("Z"))

        val reimported = SvgPathIO.parseSvgOrPath(d, capHeight = 700.0, targetMinX = 50.0)
        assertEquals(2, reimported.size)
        val b = BezierMath.pathsBounds(reimported)!!
        assertEquals(50.0, b.minX, 1.0)
        assertEquals(0.0, b.minY, 1.0)
        assertEquals(700.0, b.height, 1.0)

        val doc = SvgPathIO.glyphToSvgDocument(glyph, project)
        assertTrue(doc.contains("<svg xmlns=\"http://www.w3.org/2000/svg\""))
        assertTrue(doc.contains("fill=\"#000000\""))
        assertTrue(doc.contains("stroke=\"#000000\""))
    }

    // -----------------------------------------------------------------------
    // CurvatureComb & Angled Guide Snap
    // -----------------------------------------------------------------------

    @Test
    fun curvatureCombCurvesOvalAndIgnoresRectangle() {
        val oval = ShapeOps.makeOval(100.0, 0.0, 400.0, 600.0)
        val ovalComb = CurvatureComb.computeForPath(oval, samplesPerCurve = 12, scale = 1.0)
        assertEquals(4, ovalComb.size)
        assertTrue(ovalComb.all { seg -> seg.ticks.isNotEmpty() })
        assertTrue(ovalComb.flatMap { it.ticks }.all { it.curvature > 0.0 })

        val rect = ShapeOps.makeRectangle(100.0, 0.0, 400.0, 600.0)
        val rectComb = CurvatureComb.computeForPath(rect)
        assertTrue(rectComb.isEmpty())
    }

    @Test
    fun angledGuideSnapMatchesItalicLine() {
        val guide = CustomGuideData(id = "ital", axis = "a", position = 100.0, angleDeg = 12.0)
        val onLine = Vec2(100.0 + 300.0 * kotlin.math.tan(Math.toRadians(12.0)), 300.0)
        assertEquals(0.0, CurvatureComb.distanceToAngledGuide(onLine, guide), 1e-6)

        val near = Vec2(onLine.x + 6.0, onLine.y)
        val snapped = CurvatureComb.snapToAngledGuide(near, guide, threshold = 10.0)
        assertNotNull(snapped)
        assertEquals(0.0, CurvatureComb.distanceToAngledGuide(snapped!!, guide), 1e-6)

        val far = Vec2(onLine.x + 25.0, onLine.y)
        assertNull(CurvatureComb.snapToAngledGuide(far, guide, threshold = 10.0))
    }

    // -----------------------------------------------------------------------
    // BatchGlyphOps
    // -----------------------------------------------------------------------

    @Test
    fun transformGlyphScalesSlantsAndShifts() {
        val rect = ShapeOps.makeRectangle(100.0, 0.0, 200.0, 400.0)
        val glyph = GlyphData(id = "glyph-0x41", advanceWidth = 500.0, shapes = listOf(rect))
        val project = GlyphrProject(glyphs = mapOf(glyph.id to glyph))

        val transformed = BatchGlyphOps.transformGlyph(
            glyph = glyph,
            project = project,
            scaleX = 1.5,
            scaleY = 0.5,
            slantDeg = 10.0,
            shiftX = 20.0,
            shiftY = 30.0
        )
        val b = BezierMath.glyphBounds(transformed, project)!!
        assertEquals(130.0, b.minY, 0.5)
        assertEquals(330.0, b.maxY, 0.5)
        assertTrue(b.width > 300.0)
    }

    @Test
    fun outlineCleanupMergesOverlapsFixesWindingAndRounds() {
        val r1 = ShapeOps.makeRectangle(50.3, 0.2, 200.0, 400.0)
        val r2 = ShapeOps.makeRectangle(150.7, 0.2, 200.0, 400.0)
        val cwR2 = ShapeOps.reverseWinding(r2)
        val glyph = GlyphData(id = "glyph-0x48", advanceWidth = 500.0, shapes = listOf(r1, cwR2))
        val project = GlyphrProject(glyphs = mapOf(glyph.id to glyph))

        val cleaned = BatchGlyphOps.outlineCleanupGlyph(
            glyph = glyph,
            project = project,
            removeOverlap = true,
            addExtrema = true,
            fixWinding = true,
            roundInteger = true
        )
        val paths = cleaned.shapes.filterIsInstance<PathData>()
        assertEquals(1, paths.size)
        assertEquals(1, ShapeOps.pathWindingDirection(paths[0]))
        for (pt in paths[0].pathPoints) {
            assertEquals(round(pt.p.coord.x), pt.p.coord.x, 1e-9)
            assertEquals(round(pt.p.coord.y), pt.p.coord.y, 1e-9)
        }
    }

    @Test
    fun metricsGlyphAppliesAllSpacingModes() {
        val rect = ShapeOps.makeRectangle(50.0, 0.0, 200.0, 500.0)
        val glyph = GlyphData(id = "glyph-0x49", advanceWidth = 320.0, shapes = listOf(rect))
        val project = GlyphrProject(glyphs = mapOf(glyph.id to glyph))

        val setLsb = BatchGlyphOps.metricsGlyph(glyph, project, BatchMetricsMode.SET_LSB, 80.0)
        assertEquals(80.0, MetricsOps.computeLsb(setLsb, project)!!, 1e-4)

        val shiftLsb = BatchGlyphOps.metricsGlyph(glyph, project, BatchMetricsMode.SHIFT_LSB, -10.0)
        assertEquals(40.0, MetricsOps.computeLsb(shiftLsb, project)!!, 1e-4)

        val setRsb = BatchGlyphOps.metricsGlyph(glyph, project, BatchMetricsMode.SET_RSB, 90.0)
        assertEquals(90.0, MetricsOps.computeRsb(setRsb, project)!!, 1e-4)

        val shiftRsb = BatchGlyphOps.metricsGlyph(glyph, project, BatchMetricsMode.SHIFT_RSB, 30.0)
        assertEquals(100.0, MetricsOps.computeRsb(shiftRsb, project)!!, 1e-4)

        val setAdv = BatchGlyphOps.metricsGlyph(glyph, project, BatchMetricsMode.SET_ADVANCE, 444.0)
        assertEquals(444.0, setAdv.advanceWidth, 1e-6)

        val shiftAdv = BatchGlyphOps.metricsGlyph(glyph, project, BatchMetricsMode.SHIFT_ADVANCE, -20.0)
        assertEquals(300.0, shiftAdv.advanceWidth, 1e-6)

        val spaced = BatchGlyphOps.metricsGlyph(glyph, project, BatchMetricsMode.AUTO_SPACE)
        assertTrue(spaced.advanceWidth > 200.0)
        assertNotNull(MetricsOps.computeLsb(spaced, project))
    }

    @Test
    fun generateCompositeGlyphUsesAnchorsAndFallbackCentering() {
        val base = GlyphData(
            id = "glyph-0x41",
            name = "A",
            advanceWidth = 500.0,
            shapes = listOf(ShapeOps.makeRectangle(50.0, 0.0, 400.0, 700.0))
        )
        val mark = GlyphData(
            id = "glyph-0x301",
            name = "acute",
            advanceWidth = 0.0,
            shapes = listOf(ShapeOps.makeRectangle(0.0, 600.0, 100.0, 120.0))
        )
        val anchoredProject = GlyphrProject(
            glyphs = mapOf(base.id to base, mark.id to mark),
            neography = NeographyData(
                anchors = mapOf(
                    base.id to listOf(GlyphAnchorData(name = "top", x = 250.0, y = 710.0, kind = "base")),
                    mark.id to listOf(GlyphAnchorData(name = "_top", x = 40.0, y = 600.0, kind = "mark"))
                )
            )
        )

        val composite = BatchGlyphOps.generateCompositeGlyph("glyph-0xC1", base.id, mark.id, anchoredProject)
        assertNotNull(composite)
        assertEquals(500.0, composite!!.advanceWidth, 1e-6)
        assertEquals(2, composite.shapes.size)
        val markInst = composite.shapes[1] as ComponentInstanceData
        assertEquals(210.0, markInst.translateX, 1e-6)
        assertEquals(110.0, markInst.translateY, 1e-6)
        assertTrue(ShapeResolver.resolvePaths(composite, anchoredProject).size == 2)

        val unanchoredProject = GlyphrProject(glyphs = mapOf(base.id to base, mark.id to mark))
        val fallback = BatchGlyphOps.generateCompositeGlyph("glyph-0xC1", base.id, mark.id, unanchoredProject)
        assertNotNull(fallback)
        val fbMark = fallback!!.shapes[1] as ComponentInstanceData
        assertEquals(200.0, fbMark.translateX, 1e-6) // base centerX 250 - mark centerX 50
        assertEquals(140.0, fbMark.translateY, 1e-6) // base maxY 700 + 40 - mark minY 600
    }
}
