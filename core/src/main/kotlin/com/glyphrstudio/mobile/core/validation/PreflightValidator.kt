package com.glyphrstudio.mobile.core.validation

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler
import kotlin.math.abs

data class PreflightCheck(
    val id: String,
    val label: String,
    val ok: Boolean,
    val detail: String
)

object PreflightValidator {
    fun validate(project: GlyphrProject): List<PreflightCheck> {
        val checks = mutableListOf<PreflightCheck>()
        val drawn = project.glyphs.values.count { it.shapes.isNotEmpty() }
        val enabledRangeList = project.settings.project.characterRanges.filter { it.enabled && it.end >= it.begin }
        val enabledRanges = enabledRangeList.size
        val enabledSlotTotal = enabledRangeList.sumOf { it.size }
        val totalSlots = maxOf(enabledSlotTotal, project.glyphs.size)
        val hasNotdef = project.glyphs.containsKey("glyph-0x0")

        checks += PreflightCheck(
            id = "drawn",
            label = "Drawn glyphs",
            ok = drawn > 0,
            detail = "$drawn of $totalSlots have outlines"
        )
        checks += PreflightCheck(
            id = "ranges",
            label = "Character ranges",
            ok = enabledRanges > 0,
            detail = "$enabledRanges enabled"
        )
        checks += PreflightCheck(
            id = "notdef",
            label = ".notdef fallback",
            ok = true,
            detail = if (hasNotdef) "Custom .notdef present" else "Auto-generated on export"
        )

        val brokenLigas = project.ligatures.values.count {
            it.effectiveGsubSlots.size < 2 && !(it.effectiveGsubSlots.size == 1 && it.gsubOut.isNotEmpty())
        }
        checks += PreflightCheck(
            id = "ligatures",
            label = "Ligature rules",
            ok = brokenLigas == 0,
            detail = if (brokenLigas > 0) "$brokenLigas incomplete" else "${project.ligatures.size} valid"
        )

        val brokenCalt = project.contextualAlternatives.values.count { it.contextual?.effectiveTargetSlot.isNullOrBlank() }
        val brokenPos = project.positionalAlternatives.values.count {
            (it.positional?.target ?: 0) <= 0 || it.positional?.position.isNullOrBlank()
        }
        checks += PreflightCheck(
            id = "alts",
            label = "Contextual & positional",
            ok = brokenCalt + brokenPos == 0,
            detail = if (brokenCalt + brokenPos > 0) {
                "${brokenCalt + brokenPos} missing target"
            } else {
                "${project.contextualAlternatives.size} calt · ${project.positionalAlternatives.size} pos"
            }
        )

        val compiled = OpenTypeCompiler.compile(project)
        val pipeWarnings = compiled.diagnostics.count { it.code == "REMOVED_PIPE_OPERATOR" }
        val cycleWarnings = compiled.diagnostics.count { it.code == "CLASS_CYCLE" }
        val errorCount = compiled.diagnostics.count { it.severity == com.glyphrstudio.mobile.core.opentype.DiagnosticSeverity.ERROR }
        val emptyRuleCount = compiled.diagnostics.count {
            it.code in setOf("EMPTY_LIGATURE", "EMPTY_CALT", "EMPTY_CONTEXT", "EMPTY_KERN_RULE", "RAW_FEA_EMPTY_CLASS")
        }
        val emptyWarnings = compiled.diagnostics.count { it.code == "EMPTY_CLASS" }
        checks += PreflightCheck(
            id = "opentype",
            label = "OpenType compiler",
            ok = pipeWarnings == 0 && cycleWarnings == 0 && errorCount == 0,
            detail = when {
                pipeWarnings > 0 -> "$pipeWarnings use removed '|'"
                cycleWarnings > 0 -> "$cycleWarnings class cycle(s)"
                errorCount > 0 -> "$errorCount compiler error(s)"
                emptyRuleCount > 0 -> "${compiled.lookupOrder.size} lookups · $emptyRuleCount skipped rule(s)"
                emptyWarnings > 0 -> "${compiled.lookupOrder.size} lookups · $emptyWarnings empty class"
                else -> "${compiled.lookupOrder.size} lookup(s)" + if (compiled.hasVertical) " · vert" else ""
            }
        )

        val allItems = project.glyphs.values +
            project.ligatures.values +
            project.components.values +
            project.positionalAlternatives.values +
            project.contextualAlternatives.values

        val upm = project.settings.font.upm.toDouble().coerceAtLeast(100.0)
        val extremeGlyphs = allItems.count { g ->
            val b = BezierMath.glyphBounds(g, project) ?: return@count false
            abs(b.minX) > upm * 3 || abs(b.maxX) > upm * 3 || abs(b.minY) > upm * 3 || abs(b.maxY) > upm * 3
        }
        checks += PreflightCheck(
            id = "bounds",
            label = "Coordinate sanity",
            ok = extremeGlyphs == 0,
            detail = if (extremeGlyphs > 0) "$extremeGlyphs glyph(s) exceed 3× UPM" else "All contours in bounds"
        )

        val tinyPaths = allItems.sumOf { g ->
            g.shapes.count { it is PathData && it.pathPoints.size < 2 }
        }
        checks += PreflightCheck(
            id = "contours",
            label = "Contour integrity",
            ok = tinyPaths == 0,
            detail = if (tinyPaths > 0) "$tinyPaths degenerate path(s)" else "All paths have ≥ 2 points"
        )

        return checks
    }
}
