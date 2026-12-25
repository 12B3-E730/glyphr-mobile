package com.glyphrstudio.mobile.core

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.GlyphHistory
import com.glyphrstudio.mobile.core.geometry.HitTesting
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.Snapping
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ContextualRuleData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.Gs2Json
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.NeographyData
import com.glyphrstudio.mobile.core.model.NeographyPresets
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import com.glyphrstudio.mobile.core.model.PositionalRuleData
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.core.validation.PreflightValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreEngineTest {

    @Test
    fun gs2RoundTripPreservesHexRangesAndNeographyAndExtras() {
        val raw = """
            {
              "settings": {
                "project": {
                  "name": "HlewegastizTest",
                  "characterRanges": [{"name":"Basic Latin","begin":"0x20","end":"0x7F"}]
                },
                "font": {"family":"Hlewegastiz","upm":2048,"ascent":1550,"descent":-440}
              },
              "glyphs": {
                "glyph-0x41": {"id":"glyph-0x41"},
                "glyph-0x50": {
                  "id":"glyph-0x50",
                  "advanceWidth":320,
                  "shapes":[{"name":"P1","pathPoints":[
                    {"type":"corner","p":{"coord":{"x":0,"y":0}},"h1":{"coord":{"x":-10,"y":0},"use":false},"h2":{"coord":{"x":10,"y":0},"use":false}},
                    {"type":"symmetric","p":{"coord":{"x":100,"y":200}},"h1":{"coord":{"x":80,"y":200}},"h2":{"coord":{"x":120,"y":200}}}
                  ]}]
                }
              },
              "unknownFutureKey": {"hello":"world"}
            }
        """.trimIndent()

        val decoded = Gs2Json.decode(raw)
        assertEquals(0x20, decoded.settings.project.characterRanges.first().begin)
        assertEquals(0x7F, decoded.settings.project.characterRanges.first().end)
        assertEquals(2, decoded.glyphs.size)
        assertTrue(decoded.extras.containsKey("unknownFutureKey"))

        val updated = decoded.copy(
            neography = NeographyData(
                writingDirection = WritingDirection.RTL,
                scriptType = "abjad",
                classes = mapOf("vowels" to listOf(0x61, 0x65)),
                joiningTypes = mapOf("0x628" to JoiningType.RIGHT)
            )
        )
        val encoded = Gs2Json.encode(updated)
        val reloaded = Gs2Json.decode(encoded)
        assertEquals(WritingDirection.RTL, reloaded.neography.writingDirection)
        assertEquals(listOf(0x61, 0x65), reloaded.neography.classes["vowels"])
        assertEquals(JoiningType.RIGHT, reloaded.neography.joiningTypes["0x628"])
        assertTrue(reloaded.extras.containsKey("unknownFutureKey"))
    }

    @Test
    fun geometryBoundsSplitHitTestSnapAndHistoryWork() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 200.0, 400.0)
        val b = BezierMath.pathBounds(rect)!!
        assertEquals(200.0, b.width, 0.01)
        assertEquals(400.0, b.height, 0.01)

        val split = BezierMath.insertPointOnSegment(rect, 0, 0.5)
        assertEquals(5, split.pathPoints.size)

        val glyph = GlyphData(id = "glyph-0x41", shapes = listOf(rect))
        val hitTouch = HitTesting.findControlPoint(glyph, Vec2(10.0, 8.0), zoomPxPerFontUnit = 1.0, isStylus = false)
        assertNotNull(hitTouch)
        val missStylus = HitTesting.findControlPoint(glyph, Vec2(40.0, 40.0), zoomPxPerFontUnit = 1.0, isStylus = true)
        assertEquals(null, missStylus)

        val snap = Snapping.snap(Vec2(98.0, 103.0), gridStep = 50.0, snapToGrid = true)
        assertEquals(100.0, snap.point.x, 0.001)
        assertEquals(100.0, snap.point.y, 0.001)

        val history = GlyphHistory(maxEntries = 3)
        history.push(glyph)
        val g2 = glyph.copy(advanceWidth = 600.0)
        history.push(g2)
        val undone = history.undo(glyph.copy(advanceWidth = 700.0))
        assertEquals(600.0, undone?.advanceWidth)
        assertTrue(history.canRedo)
    }

    @Test
    fun shaperHandlesSmpLigaturesJoiningOrderAndDirections() {
        val cp1 = 0xF0001
        val cp2 = 0xF0002
        val base = GlyphrProject.fromTemplate("Test", NeographyPresets.SCRIPT_TEMPLATES[1])
        val project = base.copy(
            ligatures = mapOf(
                "liga-smp" to GlyphData(id = "liga-smp", advanceWidth = 700.0, gsub = listOf(cp1, cp2))
            ),
            positionalAlternatives = mapOf(
                "pos-s-init" to GlyphData(id = "pos-s-init", positional = PositionalRuleData(0x73, "initial")),
                "pos-s-fina" to GlyphData(id = "pos-s-fina", positional = PositionalRuleData(0x73, "final"))
            ),
            contextualAlternatives = mapOf(
                "calt-e-1" to GlyphData(id = "calt-e-1", contextual = ContextualRuleData(0x65, backtrack = listOf(0x64))),
                "calt-e-2" to GlyphData(id = "calt-e-2", contextual = ContextualRuleData(0x65, backtrack = listOf(0x64)))
            ),
            neography = NeographyData(
                writingDirection = WritingDirection.RTL,
                shapingOrder = listOf("calt", "pos", "liga"),
                caltOrder = listOf("calt-e-2", "calt-e-1")
            )
        )

        val smpText = String(Character.toChars(cp1)) + String(Character.toChars(cp2))
        val (smpLine, _) = ScriptShaper.shapeLine(smpText, project)
        assertEquals(listOf("liga-smp"), smpLine.map { it.tokenId })

        val (caltLine, _) = ScriptShaper.shapeLine("de", project)
        assertEquals("calt-e-2", caltLine[1].tokenId)

        val (posLine, _) = ScriptShaper.shapeLine("sa as.", project)
        assertEquals("pos-s-init", posLine[0].tokenId)
        assertEquals("pos-s-fina", posLine[4].tokenId)

        val (lines, _) = ScriptShaper.shapeText("ab\ncd", project)
        assertEquals(listOf("b", "a"), lines[0].map { it.tokenId })
        assertEquals(listOf("d", "c"), lines[1].map { it.tokenId })
    }

    @Test
    fun gs2ImportNormalizesIdsAliasesBomsNullsAndComponents() {
        val raw = "\uFEFF" + """
            {
              "settings": { "project": { "name": "Quirky", "characterRanges": [] } },
              "glyphs": {
                "glyph-0x004f": {
                  "advanceWidth": null,
                  "shapes": [
                    { "link": "comp-rad", "translateX": 50, "translateY": 20 }
                  ]
                },
                "glyph-0x61": {
                  "id": "glyph-0x61",
                  "shapes": [
                    { "name": "P", "pathPoints": [
                      { "p": { "x": 0, "y": 0 }, "h1": null, "h2": null },
                      { "p": { "x": 100, "y": 100 } }
                    ]}
                  ]
                }
              },
              "components": {
                "comp-rad": {
                  "name": "Rad",
                  "shapes": [
                    { "name": "Rect", "pathPoints": [
                      { "type": "corner", "p": { "coord": { "x": 0, "y": 0 } } },
                      { "type": "corner", "p": { "coord": { "x": 40, "y": 0 } } },
                      { "type": "corner", "p": { "coord": { "x": 40, "y": 80 } } }
                    ]}
                  ]
                }
              },
              "ligatures": {
                "liga-p-0x27": { "gsub": ["0x70", "0x27"], "shapes": [] },
                "liga-a-b": { "shapes": [] }
              },
              "contextualAlternates": {
                "calt-0x41-1": { "shapes": [] }
              },
              "neography": { "writingDirection": "boustrophedon" }
            }
        """.trimIndent()

        val proj = Gs2Json.decode(raw)
        assertEquals(WritingDirection.LTR, proj.neography.writingDirection)
        assertNotNull(proj.glyphs["glyph-0x4F"])
        assertNotNull(proj.glyphs["glyph-0x61"])
        assertEquals(2, proj.glyphs["glyph-0x61"]?.shapes?.firstOrNull()?.let { (it as com.glyphrstudio.mobile.core.model.PathData).pathPoints.size })
        assertEquals(listOf(0x70, 0x27), proj.ligatures["liga-p-0x27"]?.gsub)
        assertEquals(listOf('a'.code, 'b'.code), proj.ligatures["liga-a-b"]?.gsub)
        assertEquals(0x41, proj.contextualAlternatives["calt-0x41-1"]?.contextual?.target)

        val resolved = ShapeResolver.resolvePaths(proj.glyphs["glyph-0x4F"]!!, proj)
        assertEquals(1, resolved.size)
        val bounds = BezierMath.pathsBounds(resolved)!!
        assertEquals(50.0, bounds.minX, 0.01)
        assertEquals(20.0, bounds.minY, 0.01)

        // Cycle protection
        val cyclic = proj.copy(
            components = mapOf(
                "comp-a" to GlyphData(id = "comp-a", shapes = listOf(ComponentInstanceData(link = "comp-b"))),
                "comp-b" to GlyphData(id = "comp-b", shapes = listOf(ComponentInstanceData(link = "comp-a")))
            )
        )
        assertTrue(ShapeResolver.resolvePaths(cyclic.components["comp-a"]!!, cyclic).isEmpty())
    }

    @Test
    fun preflightFlagsEmptyProjectAndDegeneratePaths() {
        val proj = GlyphrProject.fromTemplate("Empty", NeographyPresets.SCRIPT_TEMPLATES[0])
        val checks = PreflightValidator.validate(proj)
        assertFalse(checks.first { it.id == "drawn" }.ok)
        assertTrue(checks.first { it.id == "ranges" }.ok)
    }

    @Test
    fun realWorldHlewegastizRangeAndShapesParseCleanly() {
        val stream = javaClass.classLoader.getResourceAsStream("hlewegastiz.gs2") ?: return
        val raw = stream.bufferedReader().use { it.readText() }
        val proj = Gs2Json.decode(raw)
        assertEquals("Hlewegastiz", proj.settings.project.name)
        assertEquals(23, proj.glyphs.size)
        assertEquals(21, proj.totalDrawnGlyphs)
        assertEquals(6, proj.ligatures.size)
        assertTrue(proj.glyphs.values.all { g ->
            g.shapes.all { s -> s !is com.glyphrstudio.mobile.core.model.PathData || s.pathPoints.size >= 2 }
        })
    }

    @Test
    fun fontFluxJsonImporterHandlesCommandAndTrueTypeContoursAndKerning() {
        val sample = """
            {
              "family": "ImportedSans",
              "styleName": "Regular",
              "unitsPerEm": 1000,
              "ascender": 800,
              "descender": -200,
              "glyphs": [
                {
                  "name": ".notdef",
                  "unicode": 0,
                  "advanceWidth": 500,
                  "contours": []
                },
                {
                  "name": "A",
                  "unicode": 65,
                  "advanceWidth": 600,
                  "contours": [[
                    {"type":"M","x":0,"y":0},
                    {"type":"Q","x1":150,"y1":500,"x":300,"y":700},
                    {"type":"L","x":600,"y":0},
                    {"type":"Z"}
                  ]]
                },
                {
                  "name": "V",
                  "unicode": 86,
                  "advanceWidth": 600,
                  "contours": [[
                    {"x":0,"y":700,"onCurve":true},
                    {"x":300,"y":0,"onCurve":false},
                    {"x":600,"y":700,"onCurve":true}
                  ]]
                }
              ],
              "kerning": [{"left":"A","right":"V","value":-45}]
            }
        """.trimIndent()

        val proj = com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter.toProject(sample, "ttf")
        assertEquals("ImportedSans", proj.settings.font.family)
        assertEquals(2, proj.totalDrawnGlyphs)
        val glyphA = proj.getGlyphByCodePoint(65)!!
        val pathA = glyphA.shapes.first() as com.glyphrstudio.mobile.core.model.PathData
        assertEquals(3, pathA.pathPoints.size)
        assertTrue(pathA.pathPoints[0].h2.use)
        val glyphV = proj.getGlyphByCodePoint(86)!!
        assertEquals(1, glyphV.shapes.size)
        assertEquals(1, proj.kerning.size)
        assertEquals(-45.0, proj.kerning.values.first().value, 0.01)
    }

    @Test
    fun moveControlPointPreservesFlatAndSymmetricHandles() {
        val sym = com.glyphrstudio.mobile.core.model.PathPointData(
            type = "symmetric",
            p = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(100.0, 100.0), use = true),
            h1 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(60.0, 100.0), use = true),
            h2 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(140.0, 100.0), use = true)
        )
        val movedSym = ShapeOps.moveControlPoint(sym, com.glyphrstudio.mobile.core.geometry.ControlKind.H1, Vec2(100.0, 150.0))
        assertEquals(100.0, movedSym.h2.coord.x, 0.01)
        assertEquals(50.0, movedSym.h2.coord.y, 0.01)

        val flat = sym.copy(type = "flat")
        val movedFlat = ShapeOps.moveControlPoint(flat, com.glyphrstudio.mobile.core.geometry.ControlKind.H1, Vec2(100.0, 200.0))
        // Opposite handle keeps original length (40) along opposite vector (0, -1) -> (100, 60)
        assertEquals(100.0, movedFlat.h2.coord.x, 0.01)
        assertEquals(60.0, movedFlat.h2.coord.y, 0.01)

        // Move P shifts H1 & H2
        val movedP = ShapeOps.moveControlPoint(sym, com.glyphrstudio.mobile.core.geometry.ControlKind.P, Vec2(110.0, 120.0))
        assertEquals(70.0, movedP.h1.coord.x, 0.01)
        assertEquals(120.0, movedP.h1.coord.y, 0.01)
        assertEquals(150.0, movedP.h2.coord.x, 0.01)
        assertEquals(120.0, movedP.h2.coord.y, 0.01)
    }

    @Test
    fun unicodeBlocksCatalogContainsAndSearchesStandardBlocks() {
        assertTrue(com.glyphrstudio.mobile.core.model.UnicodeBlocks.all.size >= 300)
        assertTrue(com.glyphrstudio.mobile.core.model.UnicodeBlocks.search("arabic").isNotEmpty())
        assertTrue(com.glyphrstudio.mobile.core.model.UnicodeBlocks.search("0xE000").any { it.begin == 0xE000 })
        assertTrue(com.glyphrstudio.mobile.core.model.UnicodeBlocks.search("", onlyPua = true).isNotEmpty())
    }

    @Test
    fun shapeResolverDetectsComponentCycles() {
        val base = GlyphrProject.fromTemplate("Cyc", NeographyPresets.SCRIPT_TEMPLATES[0])
        val proj = base.copy(
            components = mapOf(
                "comp-a" to GlyphData(id = "comp-a", shapes = listOf(ComponentInstanceData(link = "comp-b"))),
                "comp-b" to GlyphData(id = "comp-b")
            )
        )
        assertTrue(ShapeResolver.wouldCreateCycle("comp-b", "comp-a", proj))
        assertTrue(ShapeResolver.wouldCreateCycle("comp-a", "comp-a", proj))
        assertFalse(ShapeResolver.wouldCreateCycle("glyph-0x41", "comp-a", proj))
    }

    @Test
    fun shapeResolverCollectsDirectAndTransitiveDependents() {
        val base = GlyphrProject.fromTemplate("Deps", NeographyPresets.SCRIPT_TEMPLATES[0])
        val proj = base.copy(
            components = mapOf(
                "comp-root" to GlyphData(id = "comp-root", shapes = listOf(ShapeOps.makeRectangle(0.0, 0.0, 40.0, 40.0))),
                "comp-mid" to GlyphData(id = "comp-mid", shapes = listOf(ComponentInstanceData(link = "comp-root")))
            ),
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(id = "glyph-0x41", shapes = listOf(ComponentInstanceData(link = "comp-mid"))),
                "glyph-0x42" to GlyphData(id = "glyph-0x42", shapes = listOf(ComponentInstanceData(link = "comp-root"))),
                "glyph-0x43" to GlyphData(id = "glyph-0x43", shapes = listOf(ShapeOps.makeRectangle(0.0, 0.0, 40.0, 40.0)))
            )
        )
        val deps = ShapeResolver.collectDependentIds("comp-root", proj)
        assertEquals(setOf("comp-root", "comp-mid", "glyph-0x41", "glyph-0x42"), deps)
        assertFalse("glyph-0x43" in deps)
    }

    @Test
    fun componentStandardAndKeepStrokeScalingReflectSourceChanges() {
        // Square ring ("O"): outer 400x400 CCW, inner 280x280 CW -> 60-unit stems
        val outer = ShapeOps.makeRectangle(0.0, 0.0, 400.0, 400.0, "Outer")
        val inner = ShapeOps.reverseWinding(ShapeOps.makeRectangle(60.0, 60.0, 280.0, 280.0, "Inner"))
        val comp = GlyphData(id = "comp-ring", shapes = listOf(outer, inner))
        val stdInst = ComponentInstanceData(
            name = "StdSmall",
            link = "comp-ring",
            scaleX = 0.6,
            scaleY = 0.6,
            scaleAnchor = com.glyphrstudio.mobile.core.model.ScaleAnchor.BASELINE,
            keepStrokeWidth = false
        )
        val lockInst = stdInst.copy(name = "LockSmall", keepStrokeWidth = true)
        val proj = GlyphrProject.fromTemplate("Scale", NeographyPresets.SCRIPT_TEMPLATES[0]).copy(
            components = mapOf("comp-ring" to comp)
        )

        val stdPaths = ShapeResolver.resolveComponentInstance(stdInst, proj)
        val stdOuter = BezierMath.pathBounds(stdPaths[0])!!
        val stdInner = BezierMath.pathBounds(stdPaths[1])!!
        val stdStem = stdInner.minX - stdOuter.minX
        assertEquals(240.0, stdOuter.width, 0.5)
        assertEquals(36.0, stdStem, 0.5)

        val lockPaths = ShapeResolver.resolveComponentInstance(lockInst, proj)
        val lockSorted = lockPaths.sortedByDescending { kotlin.math.abs(testSignedArea(it)) }
        val lockOuter = BezierMath.pathBounds(lockSorted[0])!!
        val lockInner = BezierMath.pathBounds(lockSorted[1])!!
        val lockStem = lockInner.minX - lockOuter.minX
        assertEquals(60.0, lockStem, 3.0)
        assertEquals(0.0, lockOuter.minY, 0.5)

        // When source grows wider, parametric resized instance reflects the updated width scaled
        val widerOuter = ShapeOps.makeRectangle(0.0, 0.0, 500.0, 400.0, "Outer")
        val updatedProj = proj.copy(components = mapOf("comp-ring" to comp.copy(shapes = listOf(widerOuter, inner))))
        val updatedStdOuter = BezierMath.pathBounds(ShapeResolver.resolveComponentInstance(stdInst, updatedProj)[0])!!
        assertEquals(300.0, updatedStdOuter.width, 0.5)

        // Single tall vertical bar keeps its stroke width when scaled down with keepStrokeWidth = true
        val bar = listOf(ShapeOps.makeRectangle(0.0, 0.0, 100.0, 500.0, "Bar"))
        val lockBar = BezierMath.pathsBounds(
            ShapeOps.scalePaths(bar, 0.6, 0.6, com.glyphrstudio.mobile.core.model.ScaleAnchor.BASELINE, keepStrokeWidth = true)
        )!!
        assertEquals(100.0, lockBar.width, 3.0)
        assertEquals(300.0, lockBar.height, 1.0)

        // Legacy .gs2 relativeScale=true migrates cleanly to keepStrokeWidth=true
        val legacyJson = """
            {"settings":{"font":{"name":"Legacy"}},"glyphs":{"0x41":{"shapes":[
                {"link":"comp-ring","scaleX":0.6,"scaleY":0.6,"relativeScale":true,"strokeKeep":0.85}
            ]}}}
        """.trimIndent()
        val migrated = com.glyphrstudio.mobile.core.model.Gs2Json.decode(legacyJson)
        val migratedInst = migrated.getGlyphByCodePoint(0x41)!!.shapes[0] as ComponentInstanceData
        assertTrue(migratedInst.keepStrokeWidth)
    }

    private fun testSignedArea(path: com.glyphrstudio.mobile.core.model.PathData): Double {
        val pts = path.pathPoints
        if (pts.size < 2) return 0.0
        val poly = mutableListOf<Vec2>()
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
                for (s in 0 until 12) poly.add(BezierMath.evalCubic(p0, p1, p2, p3, s / 12.0))
            }
        }
        var sum = 0.0
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum * 0.5
    }

    private fun hasSelfIntersection(path: com.glyphrstudio.mobile.core.model.PathData): Boolean {
        val pts = path.pathPoints
        if (pts.size < 3) return false
        val poly = mutableListOf<Vec2>()
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)
            if (!a.h2.use && !b.h1.use) {
                if (poly.isEmpty() || p0.distanceTo(poly.last()) > 1e-3) poly.add(p0)
            } else {
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                for (s in 0 until 16) {
                    val v = BezierMath.evalCubic(p0, p1, p2, p3, s / 16.0)
                    if (poly.isEmpty() || v.distanceTo(poly.last()) > 1e-3) poly.add(v)
                }
            }
        }
        if (poly.size < 4) return false
        fun segCross(a1: Vec2, a2: Vec2, b1: Vec2, b2: Vec2): Boolean {
            val r = a2 - a1; val s = b2 - b1
            val denom = r.x * s.y - r.y * s.x
            if (kotlin.math.abs(denom) < 1e-7) return false
            val qmp = b1 - a1
            val t = (qmp.x * s.y - qmp.y * s.x) / denom
            val u = (qmp.x * r.y - qmp.y * r.x) / denom
            return t > 1e-3 && t < 1.0 - 1e-3 && u > 1e-3 && u < 1.0 - 1e-3
        }
        val n = poly.size
        for (i in 0 until n) {
            for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue
                if (segCross(poly[i], poly[(i + 1) % n], poly[j], poly[(j + 1) % n])) return true
            }
        }
        return false
    }

    private fun hasNoBadCoords(path: com.glyphrstudio.mobile.core.model.PathData): Boolean =
        path.pathPoints.all { pt ->
            pt.p.coord.x.isFinite() && pt.p.coord.y.isFinite() &&
                pt.h1.coord.x.isFinite() && pt.h1.coord.y.isFinite() &&
                pt.h2.coord.x.isFinite() && pt.h2.coord.y.isFinite()
        }

    @Test
    fun normalScaleKeepStrokeWidthPreservesRingAndOvalCleanly() {
        val sqRing = listOf(
            ShapeOps.makeRectangle(0.0, 0.0, 400.0, 400.0, "Outer"),
            ShapeOps.reverseWinding(ShapeOps.makeRectangle(60.0, 60.0, 280.0, 280.0, "Inner"))
        )
        val ovalRing = listOf(
            ShapeOps.makeOval(0.0, 0.0, 400.0, 400.0, "Outer"),
            ShapeOps.reverseWinding(ShapeOps.makeOval(60.0, 60.0, 280.0, 280.0, "Inner"))
        )

        for ((label, ring) in listOf("square" to sqRing, "oval" to ovalRing)) {
            for (s in listOf(0.6, 1.5)) {
                val res = ShapeOps.scalePaths(
                    ring,
                    s,
                    s,
                    com.glyphrstudio.mobile.core.model.ScaleAnchor.CENTER,
                    keepStrokeWidth = true
                )
                assertEquals("$label ring@$s contour count", 2, res.size)
                val sorted = res.sortedByDescending { kotlin.math.abs(testSignedArea(it)) }
                val outer = sorted[0]
                val inner = sorted[1]
                assertTrue("$label outer bad coords@$s", hasNoBadCoords(outer))
                assertTrue("$label inner bad coords@$s", hasNoBadCoords(inner))
                assertFalse("$label outer self-intersects@$s", hasSelfIntersection(outer))
                assertFalse("$label inner self-intersects@$s", hasSelfIntersection(inner))

                val ob = BezierMath.pathBounds(outer)!!
                val ib = BezierMath.pathBounds(inner)!!
                val target = 400.0 * s
                assertEquals("$label outer width@$s", target, ob.width, 3.0)
                assertEquals("$label outer height@$s", target, ob.height, 3.0)
                val stemL = ib.minX - ob.minX
                val stemR = ob.maxX - ib.maxX
                val stemB = ib.minY - ob.minY
                val stemT = ob.maxY - ib.maxY
                assertEquals("$label stemL@$s", 60.0, stemL, 3.0)
                assertEquals("$label stemR@$s", 60.0, stemR, 3.0)
                assertEquals("$label stemB@$s", 60.0, stemB, 3.0)
                assertEquals("$label stemT@$s", 60.0, stemT, 3.0)
            }
        }
    }

    @Test
    fun normalScaleKeepStrokeWidthHandlesConcaveRoundedCornersWithoutSpikes() {
        val r = 20.0
        val k = 0.5522847498 * r
        val lShape = com.glyphrstudio.mobile.core.model.PathData(
            name = "LFillet20",
            pathPoints = listOf(
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(0.0, 0.0))),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(360.0, 0.0))),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(360.0, 80.0))),
                com.glyphrstudio.mobile.core.model.PathPointData(
                    "corner",
                    com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0 + r, 80.0)),
                    h1 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0 + r, 80.0), use = false),
                    h2 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0 + r - k, 80.0), use = true)
                ),
                com.glyphrstudio.mobile.core.model.PathPointData(
                    "corner",
                    com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 80.0 + r)),
                    h1 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 80.0 + r - k), use = true),
                    h2 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 80.0 + r), use = false)
                ),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 360.0))),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(0.0, 360.0)))
            )
        )
        val res = ShapeOps.scalePaths(
            listOf(lShape),
            0.5,
            0.5,
            com.glyphrstudio.mobile.core.model.ScaleAnchor.BASELINE,
            keepStrokeWidth = true
        )
        assertEquals(1, res.size)
        val p = res.first()
        assertTrue(hasNoBadCoords(p))
        assertTrue("Expected positive area, got ${testSignedArea(p)}", testSignedArea(p) > 0.0)
        assertFalse("Concave fillet produced self-intersection", hasSelfIntersection(p))
        val b = BezierMath.pathBounds(p)!!
        assertEquals(180.0, b.width, 3.0)
        assertEquals(180.0, b.height, 3.0)
    }

    @Test
    fun normalScaleKeepStrokeWidthHandlesFlippedLinkedComponent() {
        val k = 0.5522847498 * 20.0
        val lShape = com.glyphrstudio.mobile.core.model.PathData(
            name = "LComp",
            pathPoints = listOf(
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(0.0, 0.0))),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(360.0, 0.0))),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(360.0, 80.0))),
                com.glyphrstudio.mobile.core.model.PathPointData(
                    "corner",
                    com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(100.0, 80.0)),
                    h1 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(100.0, 80.0), use = false),
                    h2 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(100.0 - k, 80.0), use = true)
                ),
                com.glyphrstudio.mobile.core.model.PathPointData(
                    "corner",
                    com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 100.0)),
                    h1 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 100.0 - k), use = true),
                    h2 = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 100.0), use = false)
                ),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(80.0, 360.0))),
                com.glyphrstudio.mobile.core.model.PathPointData("corner", com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(0.0, 360.0)))
            )
        )
        val comp = GlyphData(id = "comp-l", shapes = listOf(lShape))
        val proj = GlyphrProject.fromTemplate("Flip", NeographyPresets.SCRIPT_TEMPLATES[0]).copy(
            components = mapOf("comp-l" to comp)
        )
        val unflipped = ShapeResolver.resolveComponentInstance(
            ComponentInstanceData(link = "comp-l", scaleX = 0.6, scaleY = 0.6, keepStrokeWidth = true),
            proj
        ).first()
        val flipped = ShapeResolver.resolveComponentInstance(
            ComponentInstanceData(link = "comp-l", isFlippedEW = true, scaleX = 0.6, scaleY = 0.6, keepStrokeWidth = true),
            proj
        ).first()

        assertTrue(hasNoBadCoords(flipped))
        assertFalse(hasSelfIntersection(flipped))
        val bu = BezierMath.pathBounds(unflipped)!!
        val bf = BezierMath.pathBounds(flipped)!!
        assertEquals(bu.width, bf.width, 1.0)
        assertEquals(bu.height, bf.height, 1.0)
        assertEquals(kotlin.math.abs(testSignedArea(unflipped)), kotlin.math.abs(testSignedArea(flipped)), 200.0)
    }

    @Test
    fun normalScaleKeepStrokeWidthWorksAcrossWideScaleRange() {
        val sqRing = listOf(
            ShapeOps.makeRectangle(0.0, 0.0, 400.0, 400.0, "Outer"),
            ShapeOps.reverseWinding(ShapeOps.makeRectangle(60.0, 60.0, 280.0, 280.0, "Inner"))
        )
        val cases = listOf(
            0.35 to 0.35,
            0.5 to 0.5,
            1.5 to 1.5,
            2.0 to 2.0,
            3.0 to 3.0,
            4.0 to 4.0,
            0.4 to 1.0,
            2.5 to 1.0,
            1.0 to 3.0,
            0.5 to 2.0,
            2.0 to 0.5
        )
        for ((sx, sy) in cases) {
            val res = ShapeOps.scalePaths(
                sqRing,
                sx,
                sy,
                com.glyphrstudio.mobile.core.model.ScaleAnchor.CENTER,
                keepStrokeWidth = true
            )
            assertEquals("ring@($sx,$sy) contours", 2, res.size)
            val sorted = res.sortedByDescending { kotlin.math.abs(testSignedArea(it)) }
            val ob = BezierMath.pathBounds(sorted[0])!!
            val ib = BezierMath.pathBounds(sorted[1])!!
            assertTrue("bad coords@($sx,$sy)", hasNoBadCoords(sorted[0]) && hasNoBadCoords(sorted[1]))
            assertFalse("self-intersect outer@($sx,$sy)", hasSelfIntersection(sorted[0]))
            assertFalse("self-intersect inner@($sx,$sy)", hasSelfIntersection(sorted[1]))
            assertEquals("outer W@($sx,$sy)", 400.0 * sx, ob.width, 4.0)
            assertEquals("outer H@($sx,$sy)", 400.0 * sy, ob.height, 4.0)
            assertEquals("stemX@($sx,$sy)", 60.0, ib.minX - ob.minX, 4.0)
            assertEquals("stemY@($sx,$sy)", 60.0, ib.minY - ob.minY, 4.0)
        }

        // Tall vertical bar across extreme scales including 4.0x
        val bar = listOf(ShapeOps.makeRectangle(0.0, 0.0, 100.0, 500.0, "Bar"))
        for (s in listOf(0.3, 2.5, 4.0)) {
            val res = ShapeOps.scalePaths(bar, s, s, com.glyphrstudio.mobile.core.model.ScaleAnchor.BASELINE, keepStrokeWidth = true)
            val b = BezierMath.pathsBounds(res)!!
            assertEquals("bar W@$s", 100.0, b.width, 4.0)
            assertEquals("bar H@$s", 500.0 * s, b.height, 4.0)
        }

        // Circular oval ring at large scale (2.0x and 3.0x) and shrink (0.4x)
        val ovalRing = listOf(
            ShapeOps.makeOval(0.0, 0.0, 400.0, 400.0, "Outer"),
            ShapeOps.reverseWinding(ShapeOps.makeOval(60.0, 60.0, 280.0, 280.0, "Inner"))
        )
        for (s in listOf(0.4, 2.0, 3.0)) {
            val res = ShapeOps.scalePaths(ovalRing, s, s, com.glyphrstudio.mobile.core.model.ScaleAnchor.CENTER, keepStrokeWidth = true)
            assertEquals("oval@($s) contours", 2, res.size)
            val sorted = res.sortedByDescending { kotlin.math.abs(testSignedArea(it)) }
            val ob = BezierMath.pathBounds(sorted[0])!!
            val ib = BezierMath.pathBounds(sorted[1])!!
            assertFalse("oval outer self-intersect@$s", hasSelfIntersection(sorted[0]))
            assertFalse("oval inner self-intersect@$s", hasSelfIntersection(sorted[1]))
            assertEquals("oval W@$s", 400.0 * s, ob.width, 4.0)
            assertEquals("oval stem@$s", 60.0, ib.minX - ob.minX, 4.0)
        }
    }

    @Test
    fun rulePatternSupportsClassesAndOrTogetherAcrossRules() {
        val classes = mapOf(
            "c" to listOf('b'.code, 'd'.code, 'h'.code, 'y'.code),
            "v" to listOf('a'.code, 'e'.code, 'o'.code, 'y'.code),
            "x" to listOf('h'.code, 'o'.code)
        )
        val rp = com.glyphrstudio.mobile.core.model.RulePattern

        // Adjacency (@c@v), parentheses, & (Union), ^ (Intersection), ! (Negation / Diff)
        assertEquals(listOf("@c", "@v"), rp.parseSequence("@c@v"))
        assertEquals(listOf("(@c&@v)", "@x"), rp.parseSequence("(@c&@v)@x"))
        assertEquals(listOf("@c", "(@v!@x)"), rp.parseSequence("@c(@v!@x)"))
        assertEquals(listOf("f", "i"), rp.parseSequence("fi"))
        assertEquals(listOf("U+E000", "U+E001"), rp.parseSequence("U+E000U+E001"))

        // Set semantics: & = union, ^ = intersection, ! = difference/negation; '|' removed
        assertEquals(listOf('b'.code, 'd'.code, 'h'.code, 'y'.code, 'a'.code, 'e'.code, 'o'.code), rp.expandSlot("@c&@v", classes))
        assertEquals(listOf('y'.code), rp.expandSlot("@c^@v", classes))
        assertTrue(rp.matchesSlot("@c^@v", 'y'.code, classes))
        assertFalse(rp.matchesSlot("@c^@v", 'b'.code, classes))
        assertEquals(listOf('b'.code, 'd'.code, 'h'.code), rp.expandSlot("@c!@v", classes))
        assertEquals(listOf('b'.code, 'd'.code, 'y'.code, 'a'.code, 'e'.code), rp.expandSlot("(@c&@v)!@x", classes))
        assertEquals(listOf('b'.code, 'd'.code), rp.expandSlot("@c!@v!@x", classes))
        assertEquals(null, rp.parseSlotExpr("@c|@v"))
        assertEquals(emptyList<String>(), rp.parseSequence("@c|@v"))

        // End-to-end shaping: ligature (@c!@v)@v, calt with (@c&@v), kern with (@c&@v)!@x
        val lig = GlyphData(
            id = "liga-pat-1",
            gsubPattern = listOf("@c!@v", "@v")
        )
        val calt = GlyphData(
            id = "calt-pat-1",
            contextual = com.glyphrstudio.mobile.core.model.ContextualRuleData(
                targetPattern = "@v!@x",
                backtrackPattern = listOf("@c!@v"),
                lookaheadPattern = listOf("@c&@v")
            )
        )
        val kern = com.glyphrstudio.mobile.core.model.KernGroupData(
            leftGroup = listOf("@c!@v"),
            rightGroup = listOf("@v!@x"),
            value = -35.0
        )
        val proj = GlyphrProject.fromTemplate("Logic", NeographyPresets.SCRIPT_TEMPLATES[0]).copy(
            neography = NeographyData(
                classes = classes,
                shapingOrder = listOf("calt", "pos", "liga"),
                caltOrder = listOf("calt-pat-1")
            ),
            ligatures = mapOf(lig.id to lig),
            contextualAlternatives = mapOf(calt.id to calt),
            kerning = mapOf("kern-1" to kern)
        )

        // Ligature (@c!@v)@v matches "ba" and "hy", NOT "ya" (y is in @v) or "bd"
        assertEquals(listOf("liga-pat-1"), ScriptShaper.shapeLine("ba", proj, enableCalt = false).first.map { it.tokenId })
        assertEquals(listOf("liga-pat-1"), ScriptShaper.shapeLine("hy", proj, enableCalt = false).first.map { it.tokenId })
        assertEquals(listOf("y", "a"), ScriptShaper.shapeLine("ya", proj, enableCalt = false).first.map { it.tokenId })
        assertEquals(listOf("b", "d"), ScriptShaper.shapeLine("bd", proj, enableCalt = false).first.map { it.tokenId })

        // Calt matches "bay", NOT "yay" (y excluded by @c!@v!) or "boy" (o excluded by @v!@x!)
        assertEquals(listOf("b", "calt-pat-1", "y"), ScriptShaper.shapeLine("bay", proj, enableLiga = false).first.map { it.tokenId })
        assertEquals(listOf("y", "a", "y"), ScriptShaper.shapeLine("yay", proj, enableLiga = false).first.map { it.tokenId })
        assertEquals(listOf("b", "o", "y"), ScriptShaper.shapeLine("boy", proj, enableLiga = false).first.map { it.tokenId })

        // Kerning matches "ba", NOT "bo" (o in @x) or "ya" (y in @v)
        assertEquals(-35.0, ScriptShaper.shapeLine("ba", proj, enableCalt = false, enableLiga = false).first[0].kernAfter, 1e-6)
        assertEquals(0.0, ScriptShaper.shapeLine("bo", proj, enableCalt = false, enableLiga = false).first[0].kernAfter, 1e-6)
        assertEquals(0.0, ScriptShaper.shapeLine("ya", proj, enableCalt = false, enableLiga = false).first[0].kernAfter, 1e-6)

        // GS2 round-trip preserves pattern fields
        val decoded = com.glyphrstudio.mobile.core.model.Gs2Json.decode(com.glyphrstudio.mobile.core.model.Gs2Json.encode(proj))
        assertEquals(listOf("@c!@v", "@v"), decoded.ligatures["liga-pat-1"]!!.gsubPattern)
        assertEquals("@v!@x", decoded.contextualAlternatives["calt-pat-1"]!!.contextual!!.targetPattern)
        assertEquals(listOf("@c!@v"), decoded.contextualAlternatives["calt-pat-1"]!!.contextual!!.backtrackPattern)
        assertEquals(listOf("@c&@v"), decoded.contextualAlternatives["calt-pat-1"]!!.contextual!!.lookaheadPattern)
    }

    @Test
    fun normalScaleKeepStrokeWidthHandlesTiltedBarsNotchesAndDisjointDots() {
        // 1. Tilted narrow bar (bbox aspect > 0.65) must NOT be falsely bypassed as a solid blob
        val horizBar = ShapeOps.makeRectangle(0.0, 0.0, 300.0, 60.0, "Bar")
        val tilted = ShapeOps.rotate(horizBar, 35.0, 150.0, 30.0)
        val tiltedBounds = BezierMath.pathBounds(tilted)!!
        assertTrue("Expected tilted bbox aspect > 0.65", minOf(tiltedBounds.width, tiltedBounds.height) / maxOf(tiltedBounds.width, tiltedBounds.height) > 0.65)
        val tiltedScaled = ShapeOps.scalePaths(listOf(tilted), 2.0, 2.0, com.glyphrstudio.mobile.core.model.ScaleAnchor.CENTER, keepStrokeWidth = true)
        assertEquals(1, tiltedScaled.size)
        val stdArea = kotlin.math.abs(testSignedArea(ShapeOps.scalePaths(listOf(tilted), 2.0, 2.0, com.glyphrstudio.mobile.core.model.ScaleAnchor.CENTER, keepStrokeWidth = false).first()))
        val lockArea = kotlin.math.abs(testSignedArea(tiltedScaled.first()))
        // Affine 2x quadruples area (4x); keep-stroke-width keeps ~2x thickness-locked area!
        assertTrue("Tilted bar was falsely bypassed (lockArea=$lockArea, stdArea=$stdArea)", lockArea < stdArea * 0.78)
        assertFalse(hasSelfIntersection(tiltedScaled.first()))

        // 2. Disjoint dot over stem ("i") must NOT vanish when scaling strongly upward (2.5x)
        val stem = ShapeOps.makeRectangle(0.0, 0.0, 60.0, 300.0, "Stem")
        val dot = ShapeOps.makeRectangle(10.0, 340.0, 40.0, 40.0, "Dot")
        val iScaled = ShapeOps.scalePaths(listOf(stem, dot), 2.5, 2.5, com.glyphrstudio.mobile.core.model.ScaleAnchor.BASELINE, keepStrokeWidth = true)
        assertEquals("Disjoint dot vanished at 2.5x", 2, iScaled.size)
        assertTrue(iScaled.all { testSignedArea(it) > 0.0 && hasNoBadCoords(it) })

        // 3. Stem with tiny 10-unit decorative notch must preserve real 80-unit stem, not lock to 10
        fun pt(x: Double, y: Double) = com.glyphrstudio.mobile.core.model.PathPointData(
            type = "corner",
            p = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(x, y))
        )
        val notchedStem = com.glyphrstudio.mobile.core.model.PathData(
            name = "Notched",
            pathPoints = listOf(
                pt(0.0, 0.0), pt(80.0, 0.0), pt(80.0, 400.0), pt(45.0, 400.0),
                pt(45.0, 390.0), pt(35.0, 390.0), pt(35.0, 400.0), pt(0.0, 400.0)
            )
        )
        val notchedUp = ShapeOps.scalePaths(listOf(notchedStem), 2.0, 2.0, com.glyphrstudio.mobile.core.model.ScaleAnchor.BASELINE, keepStrokeWidth = true)
        assertEquals(1, notchedUp.size)
        val nb = BezierMath.pathBounds(notchedUp.first())!!
        assertEquals("Notch poisoned stem estimate", 80.0, nb.width, 6.0)
        assertFalse(hasSelfIntersection(notchedUp.first()))

        // 4. CW-wound ring scales identically across 0.6x and 2.0x
        val cwRing = listOf(
            ShapeOps.reverseWinding(ShapeOps.makeRectangle(0.0, 0.0, 400.0, 400.0, "Outer")),
            ShapeOps.makeRectangle(60.0, 60.0, 280.0, 280.0, "Inner")
        )
        for (s in listOf(0.6, 2.0)) {
            val res = ShapeOps.scalePaths(cwRing, s, s, com.glyphrstudio.mobile.core.model.ScaleAnchor.CENTER, keepStrokeWidth = true)
            assertEquals(2, res.size)
            val sorted = res.sortedByDescending { kotlin.math.abs(testSignedArea(it)) }
            val ob = BezierMath.pathBounds(sorted[0])!!
            val ib = BezierMath.pathBounds(sorted[1])!!
            assertEquals(400.0 * s, ob.width, 4.0)
            assertEquals(60.0, ib.minX - ob.minX, 4.0)
        }
    }

    @Test
    fun rulePatternSupportsNotAndRuleExclusionsAcrossRules() {
        val classes = mapOf(
            "c" to listOf('b'.code, 'd'.code, 'm'.code, 'n'.code, 'q'.code, 'x'.code),
            "nasals" to listOf('m'.code, 'n'.code),
            "v" to listOf('a'.code, 'e'.code, 'i'.code, 'o'.code, 'u'.code)
        )
        val universe = (classes.values.flatten() + listOf('y'.code)).distinct()
        val rp = com.glyphrstudio.mobile.core.model.RulePattern

        // Difference (!), unary NOT (!), and comma-separated exclusion branches
        assertEquals(listOf('b'.code, 'd'.code, 'q'.code, 'x'.code), rp.expandSlot("@c!@nasals", classes))
        assertEquals(listOf('b'.code, 'd'.code, 'q'.code, 'x'.code, 'y'.code), rp.expandSlot("!(@v&@nasals)", classes, universe))
        assertTrue(rp.matchesSlot("!(a&e)", 'i'.code, classes))
        assertFalse(rp.matchesSlot("!(a&e)", 'a'.code, classes))
        assertTrue(rp.matchesSequenceExclusion("qu, xi", listOf('q'.code, 'u'.code), classes))
        assertFalse(rp.matchesSequenceExclusion("qu, xi", listOf('q'.code, 'a'.code), classes))
        assertTrue(rp.matchesBacktrackExclusion("st, n", listOf('a'.code, 's'.code, 't'.code), classes))
        assertTrue(rp.matchesBacktrackExclusion("st, n", listOf('n'.code), classes))
        assertFalse(rp.matchesBacktrackExclusion("st, n", listOf('a'.code, 's'.code), classes))
        assertTrue(rp.matchesLookaheadExclusion("er, @nasals", listOf('e'.code, 'r'.code), classes))
        assertTrue(rp.matchesLookaheadExclusion("er, @nasals", listOf('m'.code), classes))
        assertFalse(rp.matchesLookaheadExclusion("er, @nasals", listOf('e'.code, 'a'.code), classes))

        // Ligature @c@v EXCEPT match "qu, xi", EXCEPT backtrack "s", EXCEPT lookahead "r"
        val lig = GlyphData(
            id = "liga-exc-1",
            gsubPattern = listOf("@c", "@v"),
            gsubExclude = "qu, xi",
            gsubExcludeBacktrack = "s",
            gsubExcludeLookahead = "r"
        )
        // Calt target @v, EXCEPT backtrack "@nasals, st", EXCEPT lookahead "z, @nasals", EXCEPT target "u"
        val calt = GlyphData(
            id = "calt-exc-1",
            contextual = com.glyphrstudio.mobile.core.model.ContextualRuleData(
                targetPattern = "@v",
                exclude = "u",
                excludeBacktrack = "@nasals, st",
                excludeLookahead = "z, @nasals"
            )
        )
        // Kern between non-nasal consonants and non-nasals
        val kern = com.glyphrstudio.mobile.core.model.KernGroupData(
            leftGroup = listOf("@c!@nasals"),
            rightGroup = listOf("!@nasals"),
            value = -25.0
        )
        val proj = GlyphrProject.fromTemplate("Exclude", NeographyPresets.SCRIPT_TEMPLATES[0]).copy(
            neography = NeographyData(
                classes = classes,
                shapingOrder = listOf("calt", "pos", "liga"),
                caltOrder = listOf("calt-exc-1")
            ),
            ligatures = mapOf(lig.id to lig),
            contextualAlternatives = mapOf(calt.id to calt),
            kerning = mapOf("kern-1" to kern)
        )

        // Ligature checks
        assertEquals(listOf("liga-exc-1"), ScriptShaper.shapeLine("ba", proj, enableCalt = false).first.map { it.tokenId })
        assertEquals(listOf("q", "u"), ScriptShaper.shapeLine("qu", proj, enableCalt = false).first.map { it.tokenId })
        assertEquals(listOf("x", "i"), ScriptShaper.shapeLine("xi", proj, enableCalt = false).first.map { it.tokenId })
        assertEquals(listOf("s", "b", "a"), ScriptShaper.shapeLine("sba", proj, enableCalt = false).first.map { it.tokenId })
        assertEquals(listOf("b", "a", "r"), ScriptShaper.shapeLine("bar", proj, enableCalt = false).first.map { it.tokenId })

        // Calt checks (backtrack AND lookahead exceptions work independently!)
        assertEquals(listOf("b", "calt-exc-1", "b"), ScriptShaper.shapeLine("bab", proj, enableLiga = false).first.map { it.tokenId })
        assertEquals(listOf("n", "a", "b"), ScriptShaper.shapeLine("nab", proj, enableLiga = false).first.map { it.tokenId })
        assertEquals(listOf("s", "t", "a", "b"), ScriptShaper.shapeLine("stab", proj, enableLiga = false).first.map { it.tokenId })
        assertEquals(listOf("b", "a", "z"), ScriptShaper.shapeLine("baz", proj, enableLiga = false).first.map { it.tokenId })
        assertEquals(listOf("b", "a", "m"), ScriptShaper.shapeLine("bam", proj, enableLiga = false).first.map { it.tokenId })
        assertEquals(listOf("b", "u", "b"), ScriptShaper.shapeLine("bub", proj, enableLiga = false).first.map { it.tokenId })

        // Kern checks
        assertEquals(-25.0, ScriptShaper.shapeLine("ba", proj, enableCalt = false, enableLiga = false).first[0].kernAfter, 1e-6)
        assertEquals(0.0, ScriptShaper.shapeLine("na", proj, enableCalt = false, enableLiga = false).first[0].kernAfter, 1e-6)
        assertEquals(0.0, ScriptShaper.shapeLine("bn", proj, enableCalt = false, enableLiga = false).first[0].kernAfter, 1e-6)

        // GS2 round-trip preserves all exclusion fields
        val decoded = com.glyphrstudio.mobile.core.model.Gs2Json.decode(com.glyphrstudio.mobile.core.model.Gs2Json.encode(proj))
        assertEquals("qu, xi", decoded.ligatures["liga-exc-1"]!!.gsubExclude)
        assertEquals("s", decoded.ligatures["liga-exc-1"]!!.gsubExcludeBacktrack)
        assertEquals("r", decoded.ligatures["liga-exc-1"]!!.gsubExcludeLookahead)
        assertEquals("u", decoded.contextualAlternatives["calt-exc-1"]!!.contextual!!.exclude)
        assertEquals("@nasals, st", decoded.contextualAlternatives["calt-exc-1"]!!.contextual!!.excludeBacktrack)
        assertEquals("z, @nasals", decoded.contextualAlternatives["calt-exc-1"]!!.contextual!!.excludeLookahead)
    }

    @Test
    fun rotateAndPathWindingDirectionWorkCleanly() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 200.0, 100.0, "Rect")
        assertEquals(1, ShapeOps.pathWindingDirection(rect))
        val flipped = ShapeOps.reverseWinding(rect)
        assertEquals(-1, ShapeOps.pathWindingDirection(flipped))
        assertEquals(1, ShapeOps.pathWindingDirection(ShapeOps.reverseWinding(flipped)))

        val rotated90 = ShapeOps.rotate(rect, 90.0, 100.0, 50.0)
        val rb = BezierMath.pathBounds(rotated90)!!
        assertEquals(100.0, rb.width, 0.5)
        assertEquals(200.0, rb.height, 0.5)
        assertEquals(1, ShapeOps.pathWindingDirection(rotated90))

        val rotated360 = ShapeOps.rotate(rect, 360.0, 100.0, 50.0)
        val b360 = BezierMath.pathBounds(rotated360)!!
        assertEquals(200.0, b360.width, 0.1)
        assertEquals(100.0, b360.height, 0.1)

        val line = com.glyphrstudio.mobile.core.model.PathData(
            pathPoints = listOf(
                com.glyphrstudio.mobile.core.model.PathPointData(p = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(0.0, 0.0))),
                com.glyphrstudio.mobile.core.model.PathPointData(p = com.glyphrstudio.mobile.core.model.ControlPointData(com.glyphrstudio.mobile.core.model.CoordData(100.0, 0.0)))
            )
        )
        assertEquals(0, ShapeOps.pathWindingDirection(line))
    }

    @Test
    fun fontFluxJsonImporterImportsLigaPosCaltAndClassKerning() {
        val sample = """
            {
              "family": "OpenTypeTest",
              "styleName": "Regular",
              "unitsPerEm": 1000,
              "ascender": 800,
              "descender": -200,
              "glyphs": [
                {"name": ".notdef", "unicode": 0, "advanceWidth": 500, "contours": []},
                {"name": "A", "unicode": 65, "advanceWidth": 600, "contours": [[{"type":"M","x":0,"y":0},{"type":"L","x":300,"y":700},{"type":"L","x":600,"y":0}]]},
                {"name": "V", "unicode": 86, "advanceWidth": 600, "contours": [[{"type":"M","x":0,"y":700},{"type":"L","x":300,"y":0},{"type":"L","x":600,"y":700}]]},
                {"name": "f", "unicode": 102, "advanceWidth": 300, "contours": [[{"type":"M","x":0,"y":0},{"type":"L","x":200,"y":0},{"type":"L","x":200,"y":700}]]},
                {"name": "i", "unicode": 105, "advanceWidth": 250, "contours": [[{"type":"M","x":0,"y":0},{"type":"L","x":100,"y":0},{"type":"L","x":100,"y":500}]]},
                {"name": "f_i", "unicode": null, "advanceWidth": 520, "contours": [[{"type":"M","x":0,"y":0},{"type":"L","x":400,"y":0},{"type":"L","x":400,"y":700}]]},
                {"name": "f.alt", "unicode": null, "advanceWidth": 320, "contours": [[{"type":"M","x":0,"y":0},{"type":"L","x":220,"y":0},{"type":"L","x":220,"y":680}]]},
                {"name": "beh", "unicode": 1576, "advanceWidth": 600, "contours": [[{"type":"M","x":0,"y":0},{"type":"L","x":500,"y":0},{"type":"L","x":500,"y":300}]]},
                {"name": "beh.init", "unicode": null, "advanceWidth": 450, "contours": [[{"type":"M","x":0,"y":0},{"type":"L","x":350,"y":0},{"type":"L","x":350,"y":300}]]}
              ],
              "substitutions": [
                {"type":"ligature","feature":"liga","components":["f","i"],"ligature":"f_i"},
                {"type":"single","feature":"init","from":"beh","to":"beh.init"},
                {
                  "type":"contextual",
                  "feature":"calt",
                  "backtrack":[["A"]],
                  "input":[["f"]],
                  "lookahead":[["V"]],
                  "actions":[{"at":0,"substitutions":[{"type":"single","from":"f","to":"f.alt"}]}]
                },
                {
                  "type":"reverse",
                  "feature":"rclt",
                  "from":"f",
                  "to":"f.alt",
                  "backtrack":[["i"]],
                  "lookahead":[["A"]]
                }
              ],
              "kerning": [{"left":"A","right":"V","value":-50}],
              "kerningClasses": [{
                "leftClasses": {"kern_L0": ["A", "f"]},
                "rightClasses": {"kern_R0": ["V", "i"]},
                "pairs": [{"left":"@kern_L0","right":"@kern_R0","value":-30}]
              }]
            }
        """.trimIndent()

        val proj = com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter.toProject(sample, "otf")
        // Base glyphs retained
        assertEquals(5, proj.totalDrawnGlyphs)
        // Ligature + unmapped outline retained
        assertEquals(1, proj.ligatures.size)
        val lig = proj.ligatures.values.first()
        assertEquals(listOf('f'.code, 'i'.code), lig.gsub)
        assertEquals(1, lig.shapes.size)
        assertEquals("liga", proj.neography.ligatureFeatures[lig.id])
        // Positional rule + unmapped outline + RTL auto-detection
        assertEquals(1, proj.positionalAlternatives.size)
        val pos = proj.positionalAlternatives.values.first()
        assertEquals(1576, pos.positional?.target)
        assertEquals("initial", pos.positional?.position)
        assertEquals(1, pos.shapes.size)
        assertEquals(WritingDirection.RTL, proj.neography.writingDirection)
        // Contextual & reverse rules + unmapped outline + caltOrder
        assertEquals(2, proj.contextualAlternatives.size)
        assertEquals(2, proj.neography.caltOrder.size)
        val firstCalt = proj.contextualAlternatives[proj.neography.caltOrder[0]]!!
        assertEquals('f'.code, firstCalt.contextual?.target)
        assertEquals(listOf('A'.code), firstCalt.contextual?.backtrack)
        assertEquals(listOf('V'.code), firstCalt.contextual?.lookahead)
        assertEquals(1, firstCalt.shapes.size)
        // Flat kern pair + Format 2 class kerning imported into neography.classes
        assertEquals(2, proj.kerning.size)
        assertEquals(listOf('A'.code, 'f'.code), proj.neography.classes["kern_L0"])
        assertEquals(listOf('V'.code, 'i'.code), proj.neography.classes["kern_R0"])
        assertTrue(proj.kerning.values.any { it.leftGroup == listOf("@kern_L0") && it.rightGroup == listOf("@kern_R0") && it.value == -30.0 })
    }

    // -----------------------------------------------------------------------
    // OpenType Compiler, Class Algebra DSL, Negative Advance & Font I/O Tests
    // -----------------------------------------------------------------------

    @Test
    fun classAlgebraDslEvaluatesUnionDifferenceIntersectionSuffixAndRejectsPipe() {
        val rp = com.glyphrstudio.mobile.core.model.RulePattern
        val staticClasses = mapOf(
            "a" to listOf('k'.code, 't'.code, 'a'.code, 'e'.code),
            "c" to listOf('k'.code, 't'.code),
            "v" to listOf('a'.code, 'e'.code),
            "b" to listOf('t'.code, 'e'.code, 'z'.code)
        )
        val existingGlyphs = setOf("k", "t", "a", "e", "z", "k.init", "t.init")
        val cpToName = { cp: Int -> cp.toChar().toString() }
        val nameToCp = { nm: String -> if (nm.length == 1) nm[0].code else null }

        val res = rp.evaluateClassDefinitions(
            staticClasses = staticClasses,
            classExpressions = mapOf(
                "u" to "@c&@v",
                "d" to "@a!@c",
                "i" to "@a^@b",
                "ci" to "@c.init",
                "empty" to "@c^@v",
                "cycA" to "@cycB",
                "cycB" to "@cycA",
                "badPipe" to "@c|@v"
            ),
            existingGlyphNames = existingGlyphs,
            codePointToGlyphName = cpToName,
            glyphNameToCodePoint = nameToCp
        )

        assertEquals(listOf("k", "t", "a", "e"), res.resolvedGlyphNames["u"])
        assertEquals(listOf("a", "e"), res.resolvedGlyphNames["d"])
        assertEquals(listOf("t", "e"), res.resolvedGlyphNames["i"])
        assertEquals(listOf("k.init", "t.init"), res.resolvedGlyphNames["ci"])
        assertFalse("empty" in res.resolvedGlyphNames)
        assertTrue("empty" in res.emptyClasses)
        assertTrue(res.cycles.isNotEmpty())
        assertFalse("badPipe" in res.resolvedGlyphNames)
        assertTrue(res.warnings.any { it.contains("'|'") })

        // Verify direct parser strictly rejects '|'
        assertTrue(rp.containsPipeOperator("@c|@v"))
        assertEquals(null, rp.parseSlotExpr("@c|@v"))
        assertEquals(emptyList<String>(), rp.parseSequence("@c|@v"))
        assertNotNull(rp.validateExpression("@c|@v"))
    }

    @Test
    fun cartesianLigatureUnrollsAndSortsLongestFirst() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 400.0, 600.0)
        val proj = GlyphrProject.fromTemplate("CartLig", NeographyPresets.SCRIPT_TEMPLATES[5]).copy(
            glyphs = mapOf(
                "glyph-0x6B" to GlyphData(id = "glyph-0x6B", name = "k", advanceWidth = 500.0, shapes = listOf(rect)),
                "glyph-0x74" to GlyphData(id = "glyph-0x74", name = "t", advanceWidth = 400.0, shapes = listOf(rect)),
                "glyph-0x61" to GlyphData(id = "glyph-0x61", name = "a", advanceWidth = 480.0, shapes = listOf(rect)),
                "glyph-0x65" to GlyphData(id = "glyph-0x65", name = "e", advanceWidth = 460.0, shapes = listOf(rect)),
                "glyph-0x6E" to GlyphData(id = "glyph-0x6E", name = "n", advanceWidth = 500.0, shapes = listOf(rect))
            ),
            neography = NeographyData(
                classes = mapOf(
                    "c" to listOf('k'.code, 't'.code),
                    "v" to listOf('a'.code, 'e'.code)
                )
            ),
            ligatures = mapOf(
                "liga-cv" to GlyphData(
                    id = "liga-cv",
                    name = "lig_cv",
                    gsubPattern = listOf("@c", "@v"),
                    advanceWidth = 700.0,
                    shapes = listOf(rect)
                ),
                "liga-kan" to GlyphData(
                    id = "liga-kan",
                    name = "lig_kan",
                    gsub = listOf('k'.code, 'a'.code, 'n'.code),
                    advanceWidth = 900.0,
                    shapes = listOf(rect)
                )
            )
        )

        val compiled = com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.compile(proj, "ttf")
        val subLines = compiled.fea.lines().map { it.trim() }.filter { it.startsWith("sub ") && it.endsWith(";") }
        // 3-glyph sequence "k a n" MUST appear before 2-glyph unrolled rules "k a", "t a", "k e", "t e"
        val idxKan = subLines.indexOf("sub k a n by lig_kan;")
        val idxKa = subLines.indexOf("sub k a by lig_cv;")
        val idxTa = subLines.indexOf("sub t a by lig_cv;")
        val idxKe = subLines.indexOf("sub k e by lig_cv;")
        val idxTe = subLines.indexOf("sub t e by lig_cv;")
        assertTrue("Missing sub k a n: $subLines", idxKan >= 0)
        assertTrue("Expected unrolled Cartesian pairs: $subLines", idxKa >= 0 && idxTa >= 0 && idxKe >= 0 && idxTe >= 0)
        assertTrue("Expected longest-first order (kan=$idxKan before ka=$idxKa)", idxKan < idxKa)
    }

    @Test
    fun puaPositionalSuffixesAutoRouteIntoCaltWithIgnoreMarks() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 400.0, 500.0)
        val cp = 0xE001
        val proj = GlyphrProject.fromTemplate("PuaPos", NeographyPresets.SCRIPT_TEMPLATES[0]).copy(
            glyphs = mapOf(
                "glyph-0xE001" to GlyphData(id = "glyph-0xE001", name = "uniE001", advanceWidth = 500.0, shapes = listOf(rect))
            ),
            components = mapOf(
                "comp-init" to GlyphData(id = "comp-init", name = "uniE001.init", advanceWidth = 480.0, shapes = listOf(rect)),
                "comp-medi" to GlyphData(id = "comp-medi", name = "uniE001.medi", advanceWidth = 460.0, shapes = listOf(rect)),
                "comp-fina" to GlyphData(id = "comp-fina", name = "uniE001.fina", advanceWidth = 470.0, shapes = listOf(rect)),
                "comp-isol" to GlyphData(id = "comp-isol", name = "uniE001.isol", advanceWidth = 500.0, shapes = listOf(rect))
            ),
            neography = NeographyData(writingDirection = WritingDirection.LTR, scriptType = "alphabet")
        )
        assertEquals(0xE001, cp)
        val compiled = com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.compile(proj, "ttf")
        val caltLookups = compiled.lookupOrder.filter { it.table == "GSUB" && (it.feature == "calt" || it.feature == "rclt") }
        assertTrue("Expected PUA positional forms auto-routed to calt/rclt: ${compiled.lookupOrder}", caltLookups.isNotEmpty())
        assertTrue(
            "Expected IgnoreMarks lookupflag on auto-routed calt/rclt lookups",
            caltLookups.all { it.lookupFlag and com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.FLAG_IGNORE_MARKS != 0 }
        )
        assertTrue(compiled.fea.contains("feature calt {"))
        assertTrue(compiled.fea.contains("lookupflag IgnoreMarks;"))
    }

    @Test
    fun sequenceKernCompilesToContextualGpos() {
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 400.0, 600.0)
        val proj = GlyphrProject.fromTemplate("SeqKern", NeographyPresets.SCRIPT_TEMPLATES[5]).copy(
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(id = "glyph-0x41", name = "A", advanceWidth = 600.0, shapes = listOf(rect)),
                "glyph-0x56" to GlyphData(id = "glyph-0x56", name = "V", advanceWidth = 600.0, shapes = listOf(rect)),
                "glyph-0x66" to GlyphData(id = "glyph-0x66", name = "f", advanceWidth = 300.0, shapes = listOf(rect)),
                "glyph-0x69" to GlyphData(id = "glyph-0x69", name = "i", advanceWidth = 250.0, shapes = listOf(rect)),
                "glyph-0x74" to GlyphData(id = "glyph-0x74", name = "t", advanceWidth = 350.0, shapes = listOf(rect))
            ),
            kerning = mapOf(
                "k-pair" to com.glyphrstudio.mobile.core.model.KernGroupData(
                    leftGroup = listOf("A"),
                    rightGroup = listOf("V"),
                    value = -50.0
                ),
                "k-seq3" to com.glyphrstudio.mobile.core.model.KernGroupData(
                    sequence = listOf("f", "i", "t"),
                    value = -30.0
                ),
                "k-ctx" to com.glyphrstudio.mobile.core.model.KernGroupData(
                    sequence = listOf("f", "i"),
                    lookaheadPattern = listOf("t"),
                    value = -20.0
                )
            )
        )

        val compiled = com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.compile(proj, "ttf")
        val gposLookups = compiled.lookupOrder.filter { it.table == "GPOS" }
        assertTrue("Expected GPOS Type 2 pair lookup: $gposLookups", gposLookups.any { it.lookupType == 2 && it.feature == "kern" })
        assertTrue("Expected GPOS Type 7/8 contextual lookup: $gposLookups", gposLookups.any { it.lookupType in setOf(7, 8) && it.feature == "kern" })
        assertTrue(gposLookups.any { it.lookupType == 7 })
        assertTrue(gposLookups.any { it.lookupType == 8 })
    }

    @Test
    fun negativeAdvanceWidthRoundTripsInShaperAndExportSpec() {
        val rect = ShapeOps.makeRectangle(-120.0, 0.0, 120.0, 500.0)
        val proj = GlyphrProject.fromTemplate("NegAdv", NeographyPresets.SCRIPT_TEMPLATES[5]).copy(
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(id = "glyph-0x41", name = "A", advanceWidth = 500.0, shapes = listOf(rect)),
                "glyph-0x42" to GlyphData(id = "glyph-0x42", name = "B", advanceWidth = -180.0, shapes = listOf(rect))
            )
        )
        // Shaper cursor moves backward for negative advanceWidth
        val (shaped, _) = ScriptShaper.shapeLine("AB", proj)
        assertEquals(500.0, shaped[0].xAdvance, 1e-6)
        assertEquals(-180.0, shaped[1].xAdvance, 1e-6)
        assertEquals(320.0, shaped.sumOf { it.xAdvance + it.kernAfter }, 1e-6)

        // OpenType compiler emits hmtx=0 (no uint16 underflow) + GPOS Type 1 dist xAdvance = -180
        val compiled = com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.compile(proj, "ttf")
        val cgB = compiled.glyphs.first { it.name == "B" }
        assertEquals(0, cgB.hmtxAdvanceWidth)
        assertEquals(-180, cgB.negativeAdvanceDelta)
        assertTrue(compiled.lookupOrder.any { it.table == "GPOS" && it.feature == "dist" && it.lookupType == 1 })
        assertTrue(compiled.fea.contains("pos B <0 0 -180 0>;"))

        // Importing the compiled GPOS + hmtx=0 reconstructs logical -180.0 advanceWidth!
        val snapshot = """
            {
              "family": "NegAdv",
              "styleName": "Regular",
              "unitsPerEm": 1000,
              "ascender": 800,
              "descender": -200,
              "glyphs": [
                {"index":0,"name":".notdef","unicode":0,"advanceWidth":500,"contours":[]},
                {"index":1,"name":"A","unicode":65,"advanceWidth":500,"contours":[]},
                {"index":2,"name":"B","unicode":66,"advanceWidth":0,"contours":[]}
              ],
              "features": { "GPOS": ${compiled.gpos} }
            }
        """.trimIndent()
        val reimported = com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter.toProject(snapshot, "ttf")
        assertEquals(-180.0, reimported.getGlyphByCodePoint(66)!!.advanceWidth, 1e-6)
    }

    @Test
    fun fontImportAndExportRoundTripPreservesContoursMetricsAndRules() {
        val outer = ShapeOps.makeRectangle(0.0, 0.0, 500.0, 700.0, "Outer")
        val inner = ShapeOps.makeRectangle(100.0, 100.0, 300.0, 500.0, "Inner")
        // Verify format-specific winding normalization: TTF CW outer / CCW hole; OTF CCW outer / CW hole
        val ttfNorm = ShapeOps.normalizeWindingForFormat(listOf(outer, inner), "ttf")
        assertEquals(-1, ShapeOps.pathWindingDirection(ttfNorm[0]))
        assertEquals(1, ShapeOps.pathWindingDirection(ttfNorm[1]))
        val otfNorm = ShapeOps.normalizeWindingForFormat(listOf(outer, inner), "otf")
        assertEquals(1, ShapeOps.pathWindingDirection(otfNorm[0]))
        assertEquals(-1, ShapeOps.pathWindingDirection(otfNorm[1]))

        val comp = GlyphData(id = "comp-alt", name = "A.ss01", advanceWidth = 580.0, shapes = listOf(outer))
        val proj = GlyphrProject.fromTemplate("RoundTrip", NeographyPresets.SCRIPT_TEMPLATES[5]).copy(
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(id = "glyph-0x41", name = "A", advanceWidth = 600.0, shapes = listOf(outer, inner)),
                "glyph-0x56" to GlyphData(id = "glyph-0x56", name = "V", advanceWidth = 580.0, shapes = listOf(outer)),
                "glyph-0x301" to GlyphData(id = "glyph-0x301", name = "acutecomb", advanceWidth = 0.0, shapes = listOf(inner))
            ),
            components = mapOf("comp-alt" to comp),
            ligatures = mapOf(
                "liga-av" to GlyphData(id = "liga-av", name = "A_V", gsub = listOf(0x41, 0x56), advanceWidth = 900.0, shapes = listOf(outer))
            ),
            kerning = mapOf(
                "k-av" to com.glyphrstudio.mobile.core.model.KernGroupData(leftGroup = listOf("A"), rightGroup = listOf("V"), value = -40.0)
            ),
            neography = NeographyData(
                anchors = mapOf(
                    "glyph-0x41" to listOf(com.glyphrstudio.mobile.core.model.GlyphAnchorData("top", 250.0, 720.0, "base")),
                    "glyph-0x301" to listOf(com.glyphrstudio.mobile.core.model.GlyphAnchorData("_top", 150.0, 500.0, "mark"))
                )
            )
        )

        val compiled = com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.compile(proj, "ttf")
        assertEquals(".notdef", compiled.glyphs[0].name)
        assertEquals(compiled.glyphs.size, compiled.glyphs.map { it.name }.toSet().size)
        assertNotNull(compiled.gdef)
        assertNotNull(compiled.gsub)
        assertNotNull(compiled.gpos)
        assertTrue(compiled.lookupOrder.any { it.feature == "liga" && it.lookupType == 4 })
        assertTrue(compiled.lookupOrder.any { it.feature == "ss01" && it.lookupType == 1 })
        assertTrue(compiled.lookupOrder.any { it.feature == "mark" && it.lookupType == 4 })
        assertTrue(compiled.lookupOrder.any { it.feature == "kern" && it.lookupType == 2 })

        // Re-import JSON snapshot carrying contours (Q + C), unencoded glyph, metrics (descent = 0 preserved), and GPOS
        val snapshot = """
            {
              "family": "RoundTrip",
              "styleName": "Regular",
              "unitsPerEm": 1000,
              "ascender": 800,
              "descender": 0,
              "glyphs": [
                {"index":0,"name":".notdef","unicode":0,"advanceWidth":500,"contours":[]},
                {"index":1,"name":"A","unicode":65,"advanceWidth":600,"contours":[
                  [{"type":"M","x":0,"y":0},{"type":"L","x":0,"y":700},{"type":"L","x":500,"y":700},{"type":"L","x":500,"y":0},{"type":"Z"}],
                  [{"type":"M","x":100,"y":100},{"type":"L","x":400,"y":100},{"type":"L","x":400,"y":600},{"type":"L","x":100,"y":600},{"type":"Z"}]
                ]},
                {"index":2,"name":"V","unicode":86,"advanceWidth":580,"contours":[
                  [{"x":0,"y":700,"onCurve":false},{"x":290,"y":0,"onCurve":false},{"x":580,"y":700,"onCurve":false}]
                ]},
                {"index":3,"name":"acutecomb","unicode":769,"advanceWidth":0,"contours":[
                  [{"type":"M","x":100,"y":600},{"type":"C","x1":150,"y1":700,"x2":200,"y2":750,"x":250,"y":700},{"type":"Z"}]
                ]},
                {"index":4,"name":"A.ss01","unicode":null,"advanceWidth":580,"contours":[
                  [{"type":"M","x":0,"y":0},{"type":"L","x":500,"y":0},{"type":"L","x":500,"y":700},{"type":"Z"}]
                ]}
              ],
              "substitutions": [
                {"type":"ligature","feature":"liga","components":["A","V"],"ligature":"A_V"}
              ],
              "features": { "GPOS": ${compiled.gpos} }
            }
        """.trimIndent()
        val reimported = com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter.toProject(snapshot, "otf")
        assertEquals("RoundTrip", reimported.settings.font.family)
        assertEquals(0, reimported.settings.font.descent)
        assertEquals(2, reimported.getGlyphByCodePoint(65)!!.shapes.size)
        assertEquals(1, reimported.getGlyphByCodePoint(86)!!.shapes.size) // all-off-curve contour preserved!
        assertEquals(0.0, reimported.getGlyphByCodePoint(769)!!.advanceWidth, 1e-6)
        assertTrue("Unencoded glyph A.ss01 must be preserved in components", reimported.components.values.any { it.name == "A.ss01" })
        assertTrue("GPOS anchors must round-trip", reimported.neography.anchors.isNotEmpty())
        assertTrue("GPOS kerning must round-trip", reimported.kerning.isNotEmpty())
    }

    @Test
    fun auditRegressionsOpenTypeCompiler() {
        val sq = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 100.0)
        val proj = GlyphrProject(
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(id = "glyph-0x41", name = "A", advanceWidth = 500.0, shapes = listOf(sq)),
                "glyph-0x42" to GlyphData(id = "glyph-0x42", name = "B", advanceWidth = 500.0, shapes = listOf(sq)),
                "glyph-0x43" to GlyphData(id = "glyph-0x43", name = "C", advanceWidth = 500.0, shapes = listOf(sq)),
                "glyph-0x73" to GlyphData(id = "glyph-0x73", name = "s", advanceWidth = 400.0, shapes = listOf(sq))
            ),
            components = mapOf(
                "comp-a-init" to GlyphData(id = "comp-a-init", name = "A.init", advanceWidth = 500.0, shapes = listOf(sq)),
                "comp-a-medi" to GlyphData(id = "comp-a-medi", name = "A.medi", advanceWidth = 500.0, shapes = listOf(sq)),
                "comp-a-fina" to GlyphData(id = "comp-a-fina", name = "A.fina", advanceWidth = 500.0, shapes = listOf(sq)),
                "comp-s-trk" to GlyphData(id = "comp-s-trk", name = "s.loclTRK", advanceWidth = 400.0, shapes = listOf(sq))
            ),
            kerning = mapOf(
                "k-v" to com.glyphrstudio.mobile.core.model.KernGroupData(
                    leftGroup = listOf("0x41"), rightGroup = listOf("0x42"), value = -50.0, featureTag = "vkrn"
                ),
                "k-h" to com.glyphrstudio.mobile.core.model.KernGroupData(
                    leftGroup = listOf("0x41"), rightGroup = listOf("0x43"), value = -40.0, featureTag = "kern"
                )
            ),
            neography = NeographyData(
                joiningTypes = mapOf("0x43" to JoiningType.NON),
                rawFea = """
                    @cy1 = [@cy2];
                    @cy2 = [@cy1];
                    feature liga {
                      lookup inner_lk {
                        lookupflag IgnoreMarks;
                        sub @cy1 by s;
                        sub [A B] C by s;
                      } inner_lk;
                    } liga;
                """.trimIndent()
            )
        )
        val compiled = com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.compile(proj, "ttf")
        // 1. Cyclic raw .fea class must warn instead of StackOverflowError
        assertTrue(compiled.diagnostics.any { it.code == "CLASS_CYCLE" })
        // 2. Non-joining C must not appear in joining lookahead; A.medi must appear in calt backtrack/lookahead
        val mediGid = compiled.glyphs.first { it.name == "A.medi" }.id
        val cGid = compiled.glyphs.first { it.name == "C" }.id
        val caltLookups = compiled.gsub!!["lookupList"]!!.let { it as kotlinx.serialization.json.JsonObject }["lookups"]!!
            .let { it as kotlinx.serialization.json.JsonArray }
            .map { it as kotlinx.serialization.json.JsonObject }
            .filter { (it["lookupType"] as kotlinx.serialization.json.JsonPrimitive).content == "6" }
        assertTrue("Chained calt lookup expected", caltLookups.isNotEmpty())
        val firstSub = (caltLookups.first()["subtables"] as kotlinx.serialization.json.JsonArray).first() as kotlinx.serialization.json.JsonObject
        val backCov = (firstSub["backtrackCoverages"] as kotlinx.serialization.json.JsonArray).first() as kotlinx.serialization.json.JsonObject
        val backGids = (backCov["glyphs"] as kotlinx.serialization.json.JsonArray).map { it.toString().toInt() }
        assertTrue("Joining backtrack must include A.medi substitute GID", mediGid in backGids)
        assertFalse("Non-joining C must be excluded from joining backtrack", cGid in backGids)
        // 3. latn script must inherit DFLT features when .loclTRK is present
        val scriptRecs = (compiled.gsub!!["scriptList"] as kotlinx.serialization.json.JsonObject)["scriptRecords"] as kotlinx.serialization.json.JsonArray
        val latn = scriptRecs.map { it as kotlinx.serialization.json.JsonObject }
            .first { (it["scriptTag"] as kotlinx.serialization.json.JsonPrimitive).content == "latn" }["script"] as kotlinx.serialization.json.JsonObject
        val latnDefFeats = ((latn["defaultLangSys"] as kotlinx.serialization.json.JsonObject)["featureIndices"] as kotlinx.serialization.json.JsonArray)
        assertTrue("latn defaultLangSys must inherit DFLT features", latnDefFeats.size >= 2)
        // 4. vkrn writes yAdvance (valueFormat1 = 8), not xAdvance (4)
        val gposLookups = ((compiled.gpos!!["lookupList"] as kotlinx.serialization.json.JsonObject)["lookups"] as kotlinx.serialization.json.JsonArray)
            .map { it as kotlinx.serialization.json.JsonObject }
        val vkrnSub = gposLookups.flatMap { (it["subtables"] as kotlinx.serialization.json.JsonArray).map { s -> s as kotlinx.serialization.json.JsonObject } }
            .first { (it["valueFormat1"] as kotlinx.serialization.json.JsonPrimitive).content == "8" }
        assertNotNull(vkrnSub)
        // 5. Raw .fea inline [A B] C by s survived nested lookup and preserved IgnoreMarks (8)
        assertTrue(compiled.lookupOrder.any { it.feature == "liga" && it.lookupType == 4 })
        val rawLiga = (compiled.gsub!!["lookupList"] as kotlinx.serialization.json.JsonObject)["lookups"]!!
            .let { it as kotlinx.serialization.json.JsonArray }
            .map { it as kotlinx.serialization.json.JsonObject }
            .first { (it["lookupType"] as kotlinx.serialization.json.JsonPrimitive).content == "4" }
        assertEquals("8", (rawLiga["lookupFlag"] as kotlinx.serialization.json.JsonPrimitive).content)
        // 6. sanitizeGlyphName must not crash on all-punctuation input
        assertEquals("glyph", com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.sanitizeGlyphName("___", ""))
    }

    @Test
    fun auditRegressionsShaperGeometryImporterAndModel() {
        // Geometry: makeOval matches makeRectangle CCW (+1); flip preserves winding; exact cubic extrema
        val oval = ShapeOps.makeOval(0.0, 0.0, 100.0, 100.0)
        assertEquals(1, ShapeOps.pathWindingDirection(oval))
        val rect = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 100.0)
        assertEquals(1, ShapeOps.pathWindingDirection(ShapeOps.flipHorizontal(rect)))
        assertEquals(1, ShapeOps.pathWindingDirection(ShapeOps.flipVertical(rect)))
        val arch = PathData(
            pathPoints = listOf(
                PathPointData("corner", ControlPointData(CoordData(0.0, 0.0), true), ControlPointData(CoordData(0.0, 0.0), false), ControlPointData(CoordData(0.0, 1000.0), true)),
                PathPointData("corner", ControlPointData(CoordData(100.0, 0.0), true), ControlPointData(CoordData(100.0, 1000.0), true), ControlPointData(CoordData(100.0, 0.0), false))
            )
        )
        assertEquals(750.0, BezierMath.pathBounds(arch)!!.maxY, 1e-3)
        // NaN offset safety
        val poly = listOf(listOf(Vec2(0.0, 0.0), Vec2(100.0, 0.0), Vec2(100.0, 100.0), Vec2(0.0, 100.0)))
        assertEquals(poly, com.glyphrstudio.mobile.core.geometry.clipper.PolygonClipper.offsetPolygon(poly, Double.NaN))
        // Ribbon preserves halfWidths from original unsimplified samples
        val samples = (0..20).map { Vec2(it * 20.0, 0.0) }
        val hws = (0..20).map { if (it == 20) 60.0 else 5.0 }
        val ribbon = BezierMath.strokeToRibbonPath(samples, hws, nibAngleRad = Math.PI / 2.0)!!
        assertTrue(BezierMath.pathBounds(ribbon)!!.maxY >= 59.0)
        // Model & UnicodeBlocks
        assertNull(com.glyphrstudio.mobile.core.model.parseCodePointToken("NaN"))
        assertTrue(com.glyphrstudio.mobile.core.model.UnicodeBlocks.search("", onlyPua = true).none { "surrogate" in it.name.lowercase() })
        assertTrue(RulePattern.parseSequence("a ) b").isEmpty())
        assertTrue(RulePattern.parseSequence("a &").isEmpty())
        assertTrue(RulePattern.parseSequence("@").isEmpty())
        // Shaper: classExpressions + hyphen ligature + vkrn ignored horizontally
        val shProj = GlyphrProject(
            glyphs = mapOf(
                "glyph-0x2D" to GlyphData(id = "glyph-0x2D", advanceWidth = 300.0),
                "glyph-0x3E" to GlyphData(id = "glyph-0x3E", advanceWidth = 400.0),
                "glyph-0x61" to GlyphData(id = "glyph-0x61", advanceWidth = 500.0),
                "glyph-0x62" to GlyphData(id = "glyph-0x62", advanceWidth = 500.0)
            ),
            ligatures = mapOf(
                "liga-0x2D-0x3E" to GlyphData(id = "liga-0x2D-0x3E", gsub = listOf('-'.code, '>'.code), advanceWidth = 600.0)
            ),
            kerning = mapOf(
                "k-v" to com.glyphrstudio.mobile.core.model.KernGroupData(
                    leftGroup = listOf("@all"), rightGroup = listOf("0x62"), value = -90.0, featureTag = "vkrn"
                )
            ),
            neography = NeographyData(
                classes = mapOf("c1" to listOf('a'.code)),
                classExpressions = mapOf("all" to "@c1 & 0x62")
            )
        )
        val (arrow, _) = ScriptShaper.shapeLine("->", shProj)
        assertEquals(listOf("liga-0x2D-0x3E"), arrow.map { it.tokenId })
        val (ab, _) = ScriptShaper.shapeLine("ab", shProj)
        assertEquals(0.0, ab[0].kernAfter, 1e-6)
        // Importer: colliding Format 2 kerningClasses left/right class names stay distinct
        val kcSnap = """
            {
              "family": "KernCls",
              "unitsPerEm": 1000,
              "ascender": 800,
              "descender": -200,
              "glyphs": [
                {"index":0,"name":".notdef","advanceWidth":500,"contours":[]},
                {"index":1,"name":"A","unicode":65,"advanceWidth":500,"contours":[]},
                {"index":2,"name":"a","unicode":97,"advanceWidth":500,"contours":[]}
              ],
              "kerningClasses": [{
                "leftClasses": {"1": ["A"]},
                "rightClasses": {"1": ["a"]},
                "pairs": [{"left": "@1", "right": "@1", "value": -55}]
              }]
            }
        """.trimIndent()
        val kcProj = com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter.toProject(kcSnap, "ttf")
        val pair = kcProj.kerning.values.first()
        assertNotEquals(pair.leftGroup, pair.rightGroup)
        val lCls = pair.leftGroup.first().removePrefix("@")
        val rCls = pair.rightGroup.first().removePrefix("@")
        assertEquals(listOf(65), kcProj.neography.classes[lCls])
        assertEquals(listOf(97), kcProj.neography.classes[rCls])
    }

    @Test
    fun classDefinitionsSupportSpaceAndCommaListsAndFastGs2Encode() {
        val sq = ShapeOps.makeRectangle(0.0, 0.0, 100.0, 100.0)
        val proj = GlyphrProject(
            glyphs = mapOf(
                "glyph-0x61" to GlyphData(id = "glyph-0x61", name = "a", advanceWidth = 500.0, shapes = listOf(sq)),
                "glyph-0x65" to GlyphData(id = "glyph-0x65", name = "e", advanceWidth = 500.0, shapes = listOf(sq)),
                "glyph-0x69" to GlyphData(id = "glyph-0x69", name = "i", advanceWidth = 300.0, shapes = listOf(sq)),
                "glyph-0x6F" to GlyphData(id = "glyph-0x6F", name = "o", advanceWidth = 500.0, shapes = listOf(sq)),
                "glyph-0x75" to GlyphData(id = "glyph-0x75", name = "u", advanceWidth = 500.0, shapes = listOf(sq))
            ),
            neography = NeographyData(
                classes = mapOf(
                    "vowels" to listOf('a'.code, 'e'.code, 'i'.code, 'o'.code, 'u'.code),
                    "comma_v" to listOf('a'.code, 'e'.code, 'i'.code)
                ),
                classExpressions = mapOf(
                    "vowels" to "a e i o u",
                    "comma_v" to "a, e, i",
                    "combo" to "@comma_v & o"
                )
            )
        )
        val compiled = com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler.compile(proj, "ttf")
        assertEquals(5, compiled.resolvedClasses["vowels"]?.size)
        assertEquals(3, compiled.resolvedClasses["comma_v"]?.size)
        assertEquals(4, compiled.resolvedClasses["combo"]?.size)
        // Fast Gs2Json.encode path (no extras) round-trips cleanly
        val encoded = Gs2Json.encode(proj)
        val decoded = Gs2Json.decode(encoded)
        assertEquals(5, decoded.glyphs.size)
        assertEquals("a e i o u", decoded.neography.classExpressions["vowels"])
    }

    @Test
    fun fontMetricsAndDefaultAdvanceApplyUniversally() {
        val custom = FontMeta(
            upm = 2048,
            ascent = 1600,
            descent = -448,
            capHeight = 1420,
            xHeight = 1040,
            overshoot = 32,
            lineGap = 120,
            defaultAdvanceWidth = 1200
        )
        val tpl = NeographyPresets.SCRIPT_TEMPLATES.first()
        val proj = GlyphrProject.fromTemplate("MetricTest", tpl, custom)
        assertEquals(2048, proj.settings.font.upm)
        assertEquals(1600, proj.settings.font.ascent)
        assertEquals(-448, proj.settings.font.descent)
        assertEquals(1420, proj.settings.font.capHeight)
        assertEquals(1040, proj.settings.font.xHeight)
        assertEquals(32, proj.settings.font.overshoot)
        assertEquals(1200, proj.settings.font.defaultAdvanceWidth)
        assertEquals(120.0, proj.settings.font.lineGap.toDouble(), 1e-6)

        val roundTripped = Gs2Json.decode(Gs2Json.encode(proj))
        assertEquals(1200, roundTripped.settings.font.defaultAdvanceWidth)
        assertEquals(1200.0, roundTripped.settings.font.resolvedDefaultAdvanceWidth(), 1e-6)

        // Backwards compatibility: old project without defaultAdvanceWidth uses 55% of UPM
        val legacy = Gs2Json.decode("""{"settings":{"font":{"upm":2000,"ascent":1600,"descent":-400}}}""")
        assertNull(legacy.settings.font.defaultAdvanceWidth)
        assertEquals(1100.0, legacy.settings.font.resolvedDefaultAdvanceWidth(), 1e-6)

        // Scaling preserves proportions including advance width
        val scaled = custom.scaledForUpm(1024)
        assertEquals(1024, scaled.upm)
        assertEquals(800, scaled.ascent)
        assertEquals(-224, scaled.descent)
        assertEquals(600, scaled.defaultAdvanceWidth)

        // Shaper uses universal default advance width for uncreated glyphs
        val (shaped, _) = ScriptShaper.shapeLine("A", proj)
        assertEquals(1200.0, shaped.first().xAdvance, 1e-6)
    }

}
