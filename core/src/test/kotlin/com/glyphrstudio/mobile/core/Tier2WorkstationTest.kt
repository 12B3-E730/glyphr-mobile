package com.glyphrstudio.mobile.core

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.metrics.ContextString
import com.glyphrstudio.mobile.core.metrics.MetricsOps
import com.glyphrstudio.mobile.core.metrics.SidebearingLink
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ContextualRuleData
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.Gs2Json
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.NeographyData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class Tier2WorkstationTest {

    private fun rectGlyph(
        id: String,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        advanceWidth: Double = x + w + 50.0,
        name: String = id,
        lsbLink: String? = null,
        rsbLink: String? = null
    ): GlyphData = GlyphData(
        id = id,
        name = name,
        advanceWidth = advanceWidth,
        shapes = listOf(ShapeOps.makeRectangle(x, y, w, h)),
        lsbLink = lsbLink,
        rsbLink = rsbLink
    )

    @Test
    fun gs2JsonLegacyDefaultsAndRoundTripForSidebearingLinks() {
        val legacyJson = """
            {
              "glyphs": {
                "glyph-0x41": {
                  "id": "glyph-0x41",
                  "name": "A",
                  "advanceWidth": 600,
                  "shapes": []
                }
              }
            }
        """.trimIndent()
        val legacyProj = Gs2Json.decode(legacyJson)
        val legacyGlyph = legacyProj.glyphs["glyph-0x41"]
        assertNotNull(legacyGlyph)
        assertNull(legacyGlyph!!.lsbLink)
        assertNull(legacyGlyph.rsbLink)

        val linked = legacyGlyph.copy(lsbLink = "=glyph-0x4F+10", rsbLink = "=glyph-0x4F-5.5")
        val encoded = Gs2Json.encode(legacyProj.withUpdatedItem(linked))
        val decoded = Gs2Json.decode(encoded)
        val roundTripped = decoded.glyphs["glyph-0x41"]!!
        assertEquals("=glyph-0x4F+10", roundTripped.lsbLink)
        assertEquals("=glyph-0x4F-5.5", roundTripped.rsbLink)
    }

    @Test
    fun parseAndFormatSidebearingLinks() {
        assertEquals(SidebearingLink("glyph-0x4F", 0.0), MetricsOps.parseSidebearingLink("=glyph-0x4F"))
        assertEquals(SidebearingLink("glyph-0x4F", 0.0), MetricsOps.parseSidebearingLink("glyph-0x4F"))
        assertEquals(SidebearingLink("glyph-0x4F", 10.0), MetricsOps.parseSidebearingLink("=glyph-0x4F+10"))
        assertEquals(SidebearingLink("glyph-0x4F", -5.5), MetricsOps.parseSidebearingLink("=glyph-0x4F-5.5"))
        assertEquals(SidebearingLink("glyph-0x4F", 12.0), MetricsOps.parseSidebearingLink("  glyph-0x4F + 12  "))
        assertEquals(SidebearingLink("comp-my-stem", 0.0), MetricsOps.parseSidebearingLink("=comp-my-stem"))
        assertEquals(SidebearingLink("comp-my-stem", -4.0), MetricsOps.parseSidebearingLink("=comp-my-stem-4"))
        assertEquals(SidebearingLink("pos-0x41-init", 0.0), MetricsOps.parseSidebearingLink("=pos-0x41-init"))
        assertEquals(SidebearingLink("pos-0x41-init", 3.5), MetricsOps.parseSidebearingLink("pos-0x41-init + 3.5"))
        assertNull(MetricsOps.parseSidebearingLink(null))
        assertNull(MetricsOps.parseSidebearingLink(""))
        assertNull(MetricsOps.parseSidebearingLink("   "))
        assertNull(MetricsOps.parseSidebearingLink("="))
        assertNull(MetricsOps.parseSidebearingLink("=+10"))

        assertEquals("=glyph-0x4F", MetricsOps.formatSidebearingLink("glyph-0x4F", 0.0))
        assertEquals("=glyph-0x4F+10", MetricsOps.formatSidebearingLink("glyph-0x4F", 10.0))
        assertEquals("=glyph-0x4F-5.5", MetricsOps.formatSidebearingLink("glyph-0x4F", -5.5))
        assertEquals("=comp-my-stem-12", MetricsOps.formatSidebearingLink("=comp-my-stem", -12.0))
    }

    @Test
    fun applyLsbShiftsPathsAndComponentsAndPreservesRsb() {
        val stem = GlyphData(
            id = "comp-stem",
            name = "stem",
            advanceWidth = 100.0,
            shapes = listOf(ShapeOps.makeRectangle(0.0, 0.0, 80.0, 500.0))
        )
        val composite = GlyphData(
            id = "glyph-0x48",
            name = "H",
            advanceWidth = 420.0,
            shapes = listOf(
                ShapeOps.makeRectangle(40.0, 0.0, 80.0, 500.0),
                ComponentInstanceData(name = "Right Stem", link = "comp-stem", translateX = 280.0, translateY = 0.0)
            )
        )
        val project = GlyphrProject(
            glyphs = mapOf(composite.id to composite),
            components = mapOf(stem.id to stem)
        )
        val origRsb = MetricsOps.computeRsb(composite, project)!!
        assertEquals(40.0, MetricsOps.computeLsb(composite, project)!!, 1e-4)
        assertEquals(60.0, origRsb, 1e-4)

        val shifted = MetricsOps.applyLsb(composite, 90.0, project)
        val path = shifted.shapes[0] as PathData
        val comp = shifted.shapes[1] as ComponentInstanceData
        assertEquals(90.0, BezierMath.pathBounds(path)!!.minX, 1e-4)
        assertEquals(330.0, comp.translateX, 1e-4)
        assertEquals(470.0, shifted.advanceWidth, 1e-4)
        assertEquals(90.0, MetricsOps.computeLsb(shifted, project)!!, 1e-4)
        assertEquals(origRsb, MetricsOps.computeRsb(shifted, project)!!, 1e-4)

        val withNewRsb = MetricsOps.applyRsb(shifted, 25.0, project)
        assertEquals(90.0, MetricsOps.computeLsb(withNewRsb, project)!!, 1e-4)
        assertEquals(25.0, MetricsOps.computeRsb(withNewRsb, project)!!, 1e-4)
        assertEquals(435.0, withNewRsb.advanceWidth, 1e-4)
    }

    @Test
    fun cascadeSidebearingLinksHandlesDirectTransitiveAndCycles() {
        val gO = rectGlyph("glyph-0x4F", x = 80.0, y = 0.0, w = 300.0, h = 700.0, advanceWidth = 450.0)
        val gC = rectGlyph(
            "glyph-0x43", x = 10.0, y = 0.0, w = 280.0, h = 700.0, advanceWidth = 310.0,
            lsbLink = "=glyph-0x4F+10", rsbLink = "=glyph-0x4F-5"
        )
        val gG = rectGlyph(
            "glyph-0x47", x = 20.0, y = 0.0, w = 320.0, h = 700.0, advanceWidth = 380.0,
            lsbLink = "=glyph-0x43+5"
        )
        val project = GlyphrProject(
            glyphs = mapOf(gO.id to gO, gC.id to gC, gG.id to gG)
        )
        val (updated, modified) = MetricsOps.cascadeSidebearingLinks(project, gO.id)
        assertEquals(setOf("glyph-0x43", "glyph-0x47"), modified)
        assertEquals(90.0, MetricsOps.computeLsb(updated.glyphs["glyph-0x43"]!!, updated)!!, 1e-4)
        assertEquals(65.0, MetricsOps.computeRsb(updated.glyphs["glyph-0x43"]!!, updated)!!, 1e-4)
        assertEquals(95.0, MetricsOps.computeLsb(updated.glyphs["glyph-0x47"]!!, updated)!!, 1e-4)

        // Pre-existing cycle must terminate cleanly without modifying changed source
        val cycA = rectGlyph("glyph-0x41", x = 50.0, y = 0.0, w = 200.0, h = 500.0, advanceWidth = 300.0, lsbLink = "=glyph-0x42+5")
        val cycB = rectGlyph("glyph-0x42", x = 10.0, y = 0.0, w = 200.0, h = 500.0, advanceWidth = 260.0, lsbLink = "=glyph-0x41+5")
        val cycProj = GlyphrProject(glyphs = mapOf(cycA.id to cycA, cycB.id to cycB))
        val (cycOut, cycModified) = MetricsOps.cascadeSidebearingLinks(cycProj, cycA.id)
        assertEquals(setOf("glyph-0x42"), cycModified)
        assertEquals(50.0, MetricsOps.computeLsb(cycOut.glyphs["glyph-0x41"]!!, cycOut)!!, 1e-4)
        assertEquals(55.0, MetricsOps.computeLsb(cycOut.glyphs["glyph-0x42"]!!, cycOut)!!, 1e-4)
    }

    @Test
    fun wouldCreateSidebearingCycleDetectsSelfAndIndirectLoops() {
        val gA = rectGlyph("glyph-0x41", 0.0, 0.0, 100.0, 500.0, lsbLink = "=glyph-0x42")
        val gB = rectGlyph("glyph-0x42", 0.0, 0.0, 100.0, 500.0, rsbLink = "=glyph-0x43")
        val gC = rectGlyph("glyph-0x43", 0.0, 0.0, 100.0, 500.0)
        val project = GlyphrProject(glyphs = mapOf(gA.id to gA, gB.id to gB, gC.id to gC))

        assertTrue(MetricsOps.wouldCreateSidebearingCycle("glyph-0x41", "glyph-0x41", true, project))
        assertTrue(MetricsOps.wouldCreateSidebearingCycle("glyph-0x43", "glyph-0x41", true, project))
        assertFalse(MetricsOps.wouldCreateSidebearingCycle("glyph-0x41", "glyph-0x43", true, project))
    }

    @Test
    fun autoSpaceGlyphBalancesMarginsAndTightensRoundShapes() {
        val rect = rectGlyph("glyph-0x48", x = 120.0, y = 0.0, w = 400.0, h = 700.0, advanceWidth = 800.0)
        val oval = GlyphData(
            id = "glyph-0x4F",
            name = "O",
            advanceWidth = 800.0,
            shapes = listOf(ShapeOps.makeOval(120.0, 0.0, 500.0, 700.0))
        )
        val empty = GlyphData(id = "glyph-0x20", name = "space", advanceWidth = 250.0)
        val project = GlyphrProject(glyphs = mapOf(rect.id to rect, oval.id to oval, empty.id to empty))

        val spacedEmpty = MetricsOps.autoSpaceGlyph(empty, project)
        assertEquals(empty, spacedEmpty)

        val spacedRect = MetricsOps.autoSpaceGlyph(rect, project, baseMargin = 60.0)
        val rectLsb = MetricsOps.computeLsb(spacedRect, project)!!
        val rectRsb = MetricsOps.computeRsb(spacedRect, project)!!
        assertEquals(60.0, rectLsb, 1e-4)
        assertEquals(60.0, rectRsb, 1e-4)
        assertEquals(rectLsb, rectRsb, 1e-4)

        val spacedOval = MetricsOps.autoSpaceGlyph(oval, project, baseMargin = 60.0)
        val ovalLsb = MetricsOps.computeLsb(spacedOval, project)!!
        val ovalRsb = MetricsOps.computeRsb(spacedOval, project)!!
        assertTrue("Expected integer rounded LSB, got $ovalLsb", abs(ovalLsb - kotlin.math.round(ovalLsb)) < 1e-6)
        assertEquals(ovalLsb, ovalRsb, 1e-4)
        assertTrue("Oval margin ($ovalLsb) should be tighter than rectangle margin ($rectLsb)", ovalLsb < rectLsb)
        assertTrue("Oval margin ($ovalLsb) should stay >= 25% of baseMargin", ovalLsb >= 15.0)
    }

    @Test
    fun parseContextStringHandlesMarkersAndFallback() {
        assertEquals(
            ContextString(listOf('n'.code, 'n'.code), listOf('n'.code, 'n'.code)),
            MetricsOps.parseContextString("nn[x]nn")
        )
        assertEquals(
            ContextString(listOf('H'.code, 'H'.code), listOf('H'.code, 'H'.code)),
            MetricsOps.parseContextString("HH[x]HH")
        )
        assertEquals(
            ContextString(emptyList(), listOf('a'.code, 'b'.code)),
            MetricsOps.parseContextString("[x]ab")
        )
        assertEquals(
            ContextString(listOf('n'.code), listOf('n'.code)),
            MetricsOps.parseContextString("nn")
        )
        assertEquals(
            ContextString(listOf('a'.code), emptyList()),
            MetricsOps.parseContextString("a")
        )
        assertEquals(
            ContextString(listOf('a'.code), listOf('b'.code)),
            MetricsOps.parseContextString("a|b")
        )
        assertEquals(
            ContextString(listOf('a'.code), listOf('b'.code)),
            MetricsOps.parseContextString("a□b")
        )
        assertEquals(
            ContextString(emptyList(), emptyList()),
            MetricsOps.parseContextString("")
        )
    }

    @Test
    fun kernRuleLookupAndPairExceptionOverrideLastWins() {
        val classes = mapOf(
            "leftA" to listOf('A'.code, 'B'.code),
            "rightV" to listOf('V'.code, 'W'.code)
        )
        val initialKerning = linkedMapOf(
            "pair-old" to KernGroupData(leftGroup = listOf("A"), rightGroup = listOf("V"), value = -10.0),
            "cls-av" to KernGroupData(leftGroup = listOf("@leftA"), rightGroup = listOf("@rightV"), value = -50.0)
        )
        val project0 = GlyphrProject(
            kerning = initialKerning,
            neography = NeographyData(classes = classes)
        )
        val clsMatch = MetricsOps.findEffectiveKernRule('A'.code, 'V'.code, project0, classes)
        assertNotNull(clsMatch)
        assertEquals("cls-av", clsMatch!!.ruleId)
        assertTrue(clsMatch.isClassRule)
        assertEquals(-50.0, clsMatch.value, 1e-6)

        // Upsert exception moves it to the end so last-wins overrides the class rule
        val updatedKern = MetricsOps.upsertPairException(initialKerning, 'A'.code, 'V'.code, -25.0)
        assertEquals("pair-old", updatedKern.keys.last())
        val project1 = project0.copy(kerning = updatedKern)
        val excMatch = MetricsOps.findEffectiveKernRule('A'.code, 'V'.code, project1, classes)
        assertNotNull(excMatch)
        assertEquals("pair-old", excMatch!!.ruleId)
        assertFalse(excMatch.isClassRule)
        assertEquals(-25.0, excMatch.value, 1e-6)
        assertEquals(-25.0, ScriptShaper.kernValueForPair('A'.code, 'V'.code, project1), 1e-6)
        assertEquals(-50.0, ScriptShaper.kernValueForPair('B'.code, 'V'.code, project1), 1e-6)

        // Zero-value exception overrides the class rule to 0 instead of dropping out
        val zeroedKern = MetricsOps.upsertPairException(updatedKern, 'A'.code, 'V'.code, 0.0)
        val project2 = project0.copy(kerning = zeroedKern)
        assertEquals(0.0, ScriptShaper.kernValueForPair('A'.code, 'V'.code, project2), 1e-6)
        assertEquals(-50.0, ScriptShaper.kernValueForPair('B'.code, 'W'.code, project2), 1e-6)

        // Zero-value with no class rule removes the exception cleanly
        val standalone = mapOf(
            "p-xy" to KernGroupData(leftGroup = listOf("X"), rightGroup = listOf("Y"), value = -15.0)
        )
        assertTrue(MetricsOps.upsertPairException(standalone, 'X'.code, 'Y'.code, 0.0).isEmpty())
    }

    @Test
    fun scriptShaperEnabledFeaturesAndTraceSteps() {
        val gA = rectGlyph("glyph-0x41", 0.0, 0.0, 400.0, 700.0, advanceWidth = 500.0, name = "A")
        val gB = rectGlyph("glyph-0x42", 0.0, 0.0, 400.0, 700.0, advanceWidth = 500.0, name = "B")
        val gF = rectGlyph("glyph-0x66", 0.0, 0.0, 300.0, 700.0, advanceWidth = 350.0, name = "f")
        val gI = rectGlyph("glyph-0x69", 0.0, 0.0, 150.0, 700.0, advanceWidth = 220.0, name = "i")
        val gM = rectGlyph("glyph-0x301", 0.0, 500.0, 100.0, 120.0, advanceWidth = 0.0, name = "acute")
        val gM2 = rectGlyph("glyph-0x302", 0.0, 620.0, 100.0, 120.0, advanceWidth = 0.0, name = "circumflex")
        val ligaFi = GlyphData(
            id = "liga-fi",
            name = "fi",
            advanceWidth = 520.0,
            gsub = listOf('f'.code, 'i'.code)
        )
        val ligaAb = GlyphData(
            id = "liga-ab",
            name = "AB",
            advanceWidth = 800.0,
            gsub = listOf('A'.code, 'B'.code)
        )
        val caltA = GlyphData(
            id = "calt-0x41-beforeB",
            name = "A.alt",
            advanceWidth = 480.0,
            contextual = ContextualRuleData(target = 'A'.code, lookahead = listOf('B'.code))
        )
        val compSs01 = GlyphData(
            id = "comp-uni0041.ss01",
            name = "uni0041.ss01",
            advanceWidth = 540.0
        )
        val project = GlyphrProject(
            glyphs = mapOf(
                gA.id to gA, gB.id to gB, gF.id to gF, gI.id to gI,
                gM.id to gM, gM2.id to gM2
            ),
            ligatures = mapOf(ligaFi.id to ligaFi, ligaAb.id to ligaAb),
            contextualAlternatives = mapOf(caltA.id to caltA),
            components = mapOf(compSs01.id to compSs01),
            kerning = mapOf(
                "kern-AB" to KernGroupData(leftGroup = listOf("A"), rightGroup = listOf("B"), value = -40.0)
            ),
            neography = NeographyData(
                writingDirection = WritingDirection.LTR,
                shapingOrder = listOf("calt", "pos", "liga"),
                ligatureFeatures = mapOf("liga-fi" to "liga", "liga-ab" to "dlig"),
                anchors = mapOf(
                    canonicalGlyphId('A'.code) to listOf(GlyphAnchorData("top", 250.0, 700.0, "base")),
                    canonicalGlyphId(0x301) to listOf(
                        GlyphAnchorData("_top", 50.0, 500.0, "mark"),
                        GlyphAnchorData("top", 50.0, 620.0, "base")
                    ),
                    canonicalGlyphId(0x302) to listOf(GlyphAnchorData("_top", 50.0, 620.0, "mark"))
                )
            )
        )

        assertTrue("ss01" in ScriptShaper.ALL_DEBUG_FEATURES)
        assertTrue("cv99" in ScriptShaper.ALL_DEBUG_FEATURES)
        assertTrue("dlig" in ScriptShaper.CORE_DEBUG_FEATURES)

        // Enable only liga: liga-fi fires, dlig liga-ab does NOT fire, kern does NOT fire, calt does NOT fire
        val (ligaOnly, ligaTrace) = ScriptShaper.shapeLine("fiAB", project, enabledFeatures = setOf("liga"))
        assertEquals(listOf("liga-fi", "A", "B"), ligaOnly.map { it.tokenId })
        assertEquals(0.0, ligaOnly[1].kernAfter, 1e-6)
        assertTrue(ligaTrace.steps.any { it.stage == "liga" && it.ruleId == "liga-fi" })
        assertFalse(ligaTrace.steps.any { it.ruleId == "liga-ab" })
        assertFalse(ligaTrace.steps.any { it.ruleId == "kern-AB" })

        // Enable dlig + kern: dlig fires, liga-fi does NOT fire, kern trace records ruleId
        val (dligOnly, dligTrace) = ScriptShaper.shapeLine("fiAB", project, enabledFeatures = setOf("dlig", "kern"))
        assertEquals(listOf("f", "i", "liga-ab"), dligOnly.map { it.tokenId })
        assertTrue(dligTrace.steps.any { it.stage == "dlig" && it.ruleId == "liga-ab" })
        assertFalse(dligTrace.steps.any { it.ruleId == "liga-fi" })

        val (kerned, kernTrace) = ScriptShaper.shapeLine("AB", project, enabledFeatures = setOf("kern"))
        assertEquals(-40.0, kerned[0].kernAfter, 1e-6)
        assertTrue(kernTrace.steps.any { it.stage == "kern" && it.ruleId == "kern-AB" })

        // Enable ss01 + kern: component alt substitutes A while kerning still matches base A+B
        val (ss01Glyphs, ss01Trace) = ScriptShaper.shapeLine("AB", project, enabledFeatures = setOf("ss01", "kern"))
        assertEquals(listOf("comp-uni0041.ss01", "B"), ss01Glyphs.map { it.tokenId })
        assertEquals(540.0, ss01Glyphs[0].xAdvance, 1e-6)
        assertEquals(-40.0, ss01Glyphs[0].kernAfter, 1e-6)
        assertTrue(ss01Trace.steps.any { it.stage == "ss01" && it.ruleId == "comp-uni0041.ss01" })

        // Enable calt: trace includes fired calt rule ID
        val (caltGlyphs, caltTrace) = ScriptShaper.shapeLine("AB", project, enabledFeatures = setOf("calt"))
        assertEquals("calt-0x41-beforeB", caltGlyphs[0].tokenId)
        assertTrue(caltTrace.steps.any { it.stage == "calt" && it.ruleId == "calt-0x41-beforeB" })

        // Enable mark + mkmk: anchor offsets apply and trace steps record them
        val stacked = "A\u0301\u0302"
        val (marked, markTrace) = ScriptShaper.shapeLine(stacked, project, enabledFeatures = setOf("mark", "mkmk"))
        assertEquals(200.0, marked[1].xOffset, 1e-6)
        assertEquals(200.0, marked[1].yOffset, 1e-6)
        assertEquals(200.0, marked[2].xOffset, 1e-6)
        assertEquals(200.0, marked[2].yOffset, 1e-6)
        assertTrue(markTrace.steps.any { it.stage == "mark" })
        assertTrue(markTrace.steps.any { it.stage == "mkmk" })
    }
}
