package com.glyphrstudio.mobile.fontio

import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

/**
 * Serializes a pure-Kotlin [GlyphrProject] into a FontFlux JSON spec consumed by
 * [FontFluxEngine.compileFontJson].
 */
object Gs2ToFontFlux {

    fun uniqueGlyphName(cp: Int): String {
        val hex = cp.coerceIn(0, 0x10FFFF).toString(16).uppercase()
        return if (cp <= 0xFFFF) "uni${hex.padStart(4, '0')}" else "u${hex.padStart(6, '0')}"
    }

    fun buildSpecJson(project: GlyphrProject): String {
        val font = project.settings.font
        val upm = font.upm.coerceIn(16, 16384)
        val subs = mutableListOf<JsonObject>()
        val kerns = mutableListOf<JsonObject>()
        val glyphsArr = buildJsonArray {
            val notdef = project.glyphs["glyph-0x0"]
            add(buildGlyphJson(notdef, project, name = ".notdef", unicode = 0, upm = upm, capH = font.capHeight))

            val addedCodes = mutableSetOf(0)
            // Enabled character ranges + drawn glyphs
            project.glyphs.values.sortedBy { it.codePoint ?: Int.MAX_VALUE }.forEach { g ->
                val cp = g.codePoint ?: return@forEach
                if (cp == 0 || !addedCodes.add(cp)) return@forEach
                if (g.shapes.isEmpty() && !project.settings.app.exportUneditedItems) return@forEach
                add(buildGlyphJson(g, project, uniqueGlyphName(cp), cp, upm, font.capHeight))
            }

            // Ensure base glyphs referenced by ligatures/alternatives/kerning exist
            fun ensureCode(cp: Int) {
                if (cp > 0 && addedCodes.add(cp)) {
                    add(buildGlyphJson(null, project, uniqueGlyphName(cp), cp, upm, font.capHeight))
                }
            }

            val classes = project.neography.classes
            val universe = (project.glyphs.values.mapNotNull { it.codePoint }.filter { it > 0 } +
                classes.values.flatten()).distinct()
            if (project.settings.app.exportLigatures) {
                var ligIdx = 0
                project.ligatures.values.forEach { lig ->
                    val slots = lig.effectiveGsubSlots
                    if (slots.size < 2) return@forEach
                    val combos = RulePattern.expandSequenceCombos(slots, classes, maxCombos = 256, universe = universe)
                        .filter { seq ->
                            lig.gsubExclude.isBlank() ||
                                !RulePattern.matchesSequenceExclusion(lig.gsubExclude, seq, classes)
                        }
                    if (combos.isEmpty()) return@forEach
                    val name = if (lig.gsubPattern.any(RulePattern::isComplex) || lig.gsubExclude.isNotBlank()) {
                        "lig.pat.${++ligIdx}"
                    } else {
                        "lig." + combos.first().joinToString(".") {
                            uniqueGlyphName(it).removePrefix("uni").removePrefix("u")
                        }
                    }
                    combos.flatten().distinct().forEach(::ensureCode)
                    add(buildGlyphJson(lig, project, name, null, upm, font.capHeight))
                    val feature = project.neography.ligatureFeatures[lig.id] ?: "liga"
                    val seenComp = mutableSetOf<List<String>>()
                    for (seq in combos) {
                        val compNames = seq.map(::uniqueGlyphName)
                        if (seenComp.add(compNames)) {
                            subs += buildJsonObject {
                                put("type", "ligature")
                                put("feature", feature)
                                put("substitution", buildJsonObject {
                                    put("components", buildJsonArray { compNames.forEach { add(it) } })
                                    put("ligature", name)
                                })
                            }
                        }
                    }
                }
            }

            if (project.settings.app.exportPositionalAlternatives) {
                project.positionalAlternatives.values.forEach { pos ->
                    val data = pos.positional ?: return@forEach
                    val tag = ScriptShaper.normalizeTag(data.position)
                    val targetName = uniqueGlyphName(data.target)
                    val posName = "$targetName.$tag"
                    ensureCode(data.target)
                    add(buildGlyphJson(pos, project, posName, null, upm, font.capHeight))
                    subs += buildJsonObject {
                        put("type", "single")
                        put("feature", tag)
                        put("substitution", buildJsonObject {
                            put("from", targetName)
                            put("to", posName)
                        })
                    }
                }
            }

            if (project.settings.app.exportContextualAlternatives) {
                val order = project.neography.caltOrder
                val sortedCalts = project.contextualAlternatives.values.sortedBy {
                    val i = order.indexOf(it.id)
                    if (i == -1) Int.MAX_VALUE else i
                }
                sortedCalts.forEachIndexed { cIdx, calt ->
                    val data = calt.contextual ?: return@forEachIndexed
                    val targetCodes = RulePattern.expandSlot(data.effectiveTargetSlot, classes, universe)
                        .filter { cp ->
                            data.exclude.isBlank() ||
                                !RulePattern.matchesSequenceExclusion(data.exclude, listOf(cp), classes)
                        }
                    if (targetCodes.isEmpty()) return@forEachIndexed
                    val bSlotsCodes = data.effectiveBacktrackSlots.map { RulePattern.expandSlot(it, classes, universe) }.toMutableList()
                    val lSlotsCodes = data.effectiveLookaheadSlots.map { RulePattern.expandSlot(it, classes, universe) }.toMutableList()
                    if (bSlotsCodes.isNotEmpty() && data.excludeBacktrack.isNotBlank()) {
                        val singleB = RulePattern.splitExclusionBranches(data.excludeBacktrack).filter { it.size == 1 }
                        if (singleB.isNotEmpty()) {
                            bSlotsCodes[bSlotsCodes.lastIndex] = bSlotsCodes.last().filter { cp ->
                                singleB.none { br -> RulePattern.matchesSlot(br[0], cp, classes) }
                            }
                        }
                    }
                    if (lSlotsCodes.isNotEmpty() && data.excludeLookahead.isNotBlank()) {
                        val singleL = RulePattern.splitExclusionBranches(data.excludeLookahead).filter { it.size == 1 }
                        if (singleL.isNotEmpty()) {
                            lSlotsCodes[0] = lSlotsCodes.first().filter { cp ->
                                singleL.none { br -> RulePattern.matchesSlot(br[0], cp, classes) }
                            }
                        }
                    }
                    if (bSlotsCodes.any { it.isEmpty() } || lSlotsCodes.any { it.isEmpty() }) return@forEachIndexed

                    val caltName = if (targetCodes.size == 1 && data.backtrackPattern.isEmpty() && data.lookaheadPattern.isEmpty() && data.exclude.isBlank() && data.excludeBacktrack.isBlank() && data.excludeLookahead.isBlank()) {
                        val tName = uniqueGlyphName(targetCodes[0])
                        val bPart = if (bSlotsCodes.isNotEmpty()) {
                            ".b_" + bSlotsCodes.joinToString("_") { uniqueGlyphName(it[0]).removePrefix("uni").removePrefix("u") }
                        } else ""
                        val lPart = if (lSlotsCodes.isNotEmpty()) {
                            ".l_" + lSlotsCodes.joinToString("_") { uniqueGlyphName(it[0]).removePrefix("uni").removePrefix("u") }
                        } else ""
                        "calt.$tName$bPart$lPart"
                    } else {
                        "calt.rule.${cIdx + 1}"
                    }

                    targetCodes.forEach(::ensureCode)
                    bSlotsCodes.flatten().distinct().forEach(::ensureCode)
                    lSlotsCodes.flatten().distinct().forEach(::ensureCode)
                    add(buildGlyphJson(calt, project, caltName, null, upm, font.capHeight))

                    // If multi-slot exclusion is present and combinations are compact, emit filtered rules
                    val hasMultiExclude = (data.exclude.isNotBlank() &&
                        RulePattern.splitExclusionBranches(data.exclude).any { it.size == bSlotsCodes.size + 1 + lSlotsCodes.size }) ||
                        RulePattern.splitExclusionBranches(data.excludeBacktrack).any { it.size > 1 } ||
                        RulePattern.splitExclusionBranches(data.excludeLookahead).any { it.size > 1 }
                    if (hasMultiExclude) {
                        val allSlots = bSlotsCodes + listOf(targetCodes) + lSlotsCodes
                        var combos = listOf(emptyList<Int>())
                        var overflow = false
                        for (slot in allSlots) {
                            if (combos.size.toLong() * slot.size > 64L) {
                                overflow = true
                                break
                            }
                            combos = combos.flatMap { p -> slot.map { p + it } }
                        }
                        if (!overflow) {
                            val bLen = bSlotsCodes.size
                            for (seq in combos) {
                                if (RulePattern.matchesSequenceExclusion(data.exclude, seq, classes)) continue
                                if (RulePattern.matchesBacktrackExclusion(data.excludeBacktrack, seq.subList(0, bLen), classes)) continue
                                if (RulePattern.matchesLookaheadExclusion(data.excludeLookahead, seq.subList(bLen + 1, seq.size), classes)) continue
                                val tName = uniqueGlyphName(seq[bLen])
                                subs += buildJsonObject {
                                    put("type", "contextual")
                                    put("feature", "calt")
                                    put("backtrack", buildJsonArray {
                                        for (bi in 0 until bLen) add(buildJsonArray { add(uniqueGlyphName(seq[bi])) })
                                    })
                                    put("input", buildJsonArray { add(buildJsonArray { add(tName) }) })
                                    put("lookahead", buildJsonArray {
                                        for (li in bLen + 1 until seq.size) add(buildJsonArray { add(uniqueGlyphName(seq[li])) })
                                    })
                                    put("actions", buildJsonArray {
                                        add(buildJsonObject {
                                            put("at", 0)
                                            put("substitutions", buildJsonArray {
                                                add(buildJsonObject {
                                                    put("type", "single")
                                                    put("from", tName)
                                                    put("to", caltName)
                                                })
                                            })
                                        })
                                    })
                                }
                            }
                            return@forEachIndexed
                        }
                    }

                    val targetNames = targetCodes.map(::uniqueGlyphName)
                    subs += buildJsonObject {
                        put("type", "contextual")
                        put("feature", "calt")
                        put("backtrack", buildJsonArray {
                            bSlotsCodes.forEach { slot -> add(buildJsonArray { slot.forEach { add(uniqueGlyphName(it)) } }) }
                        })
                        put("input", buildJsonArray {
                            add(buildJsonArray { targetNames.forEach { add(it) } })
                        })
                        put("lookahead", buildJsonArray {
                            lSlotsCodes.forEach { slot -> add(buildJsonArray { slot.forEach { add(uniqueGlyphName(it)) } }) }
                        })
                        put("actions", buildJsonArray {
                            add(buildJsonObject {
                                put("at", 0)
                                put("substitutions", buildJsonArray {
                                    targetNames.forEach { tName ->
                                        add(buildJsonObject {
                                            put("type", "single")
                                            put("from", tName)
                                            put("to", caltName)
                                        })
                                    }
                                })
                            })
                        })
                    }
                }
            }

            // Expand kerning groups (including @class references!) into GPOS kern pairs
            if (project.settings.app.exportKerning) {
                val seenPairs = mutableSetOf<Pair<String, String>>()
                project.kerning.values.forEach { kg ->
                    val kVal = kg.value.roundToInt().coerceIn(-32768, 32767)
                    if (kVal == 0) return@forEach
                    val leftCodes = expandMemberCodes(kg.leftGroup, project.neography.classes, universe)
                    val rightCodes = expandMemberCodes(kg.rightGroup, project.neography.classes, universe)
                    leftCodes.forEach { lCp ->
                        ensureCode(lCp)
                        val lName = uniqueGlyphName(lCp)
                        rightCodes.forEach { rCp ->
                            ensureCode(rCp)
                            val rName = uniqueGlyphName(rCp)
                            if (seenPairs.add(lName to rName)) {
                                kerns += buildJsonObject {
                                    put("left", lName)
                                    put("right", rName)
                                    put("value", kVal)
                                }
                            }
                        }
                    }
                }
            }
        }

        val root = buildJsonObject {
            put("family", font.family.ifBlank { "GlyphrMobile" })
            put("styleName", font.style.ifBlank { "Regular" })
            put("unitsPerEm", upm)
            put("ascender", font.ascent)
            put("descender", -kotlin.math.abs(font.descent))
            put("glyphs", glyphsArr)
            put("substitutions", JsonArray(subs))
            put("kerning", JsonArray(kerns))
        }
        return root.toString()
    }

    private fun expandMemberCodes(
        tokens: List<String>,
        classes: Map<String, List<Int>>,
        universe: Collection<Int>
    ): List<Int> = tokens.flatMap { RulePattern.expandSlot(it, classes, universe) }.distinct()

    private fun buildGlyphJson(
        glyph: GlyphData?,
        project: GlyphrProject,
        name: String,
        unicode: Int?,
        upm: Int,
        capH: Int
    ): JsonObject = buildJsonObject {
        put("name", name)
        if (unicode != null) put("unicode", unicode)
        val adv = (glyph?.advanceWidth ?: (upm * 0.5)).roundToInt().coerceIn(0, 65535)
        put("advanceWidth", adv)
        put("contours", buildJsonArray {
            if (glyph != null) {
                ShapeResolver.resolvePaths(glyph, project).forEach { path ->
                    val pts = path.pathPoints
                    if (pts.size >= 2) {
                        add(buildJsonArray {
                            add(buildJsonObject {
                                put("type", "M")
                                put("x", pts[0].p.coord.x.roundToInt())
                                put("y", pts[0].p.coord.y.roundToInt())
                            })
                            for (i in pts.indices) {
                                val a = pts[i]
                                val b = pts[(i + 1) % pts.size]
                                if (!a.h2.use && !b.h1.use) {
                                    add(buildJsonObject {
                                        put("type", "L")
                                        put("x", b.p.coord.x.roundToInt())
                                        put("y", b.p.coord.y.roundToInt())
                                    })
                                } else {
                                    add(buildJsonObject {
                                        put("type", "C")
                                        put("x1", a.h2.effectiveX(a.p.coord).roundToInt())
                                        put("y1", a.h2.effectiveY(a.p.coord).roundToInt())
                                        put("x2", b.h1.effectiveX(b.p.coord).roundToInt())
                                        put("y2", b.h1.effectiveY(b.p.coord).roundToInt())
                                        put("x", b.p.coord.x.roundToInt())
                                        put("y", b.p.coord.y.roundToInt())
                                    })
                                }
                            }
                        })
                    }
                }
            } else if (name == ".notdef") {
                val h = capH.coerceAtLeast(300)
                add(buildJsonArray {
                    add(buildJsonObject { put("type", "M"); put("x", 50); put("y", 0) })
                    add(buildJsonObject { put("type", "L"); put("x", 450); put("y", 0) })
                    add(buildJsonObject { put("type", "L"); put("x", 450); put("y", h) })
                    add(buildJsonObject { put("type", "L"); put("x", 50); put("y", h) })
                    add(buildJsonObject { put("type", "L"); put("x", 50); put("y", 0) })
                })
            }
        })
    }
}
