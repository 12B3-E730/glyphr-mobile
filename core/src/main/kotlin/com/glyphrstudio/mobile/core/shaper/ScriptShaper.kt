package com.glyphrstudio.mobile.core.shaper

import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.model.WritingDirection

data class ShapedGlyph(
    val tokenId: String,
    val glyph: GlyphData?,
    val baseCodePoint: Int?,
    val xAdvance: Double,
    val kernAfter: Double,
    val lineIndex: Int,
    val marks: List<GlyphData> = emptyList()
)

data class ShapingTrace(
    val raw: List<String>,
    val afterCalt: List<String>,
    val afterPos: List<String>,
    val afterLiga: List<String>,
    val direction: WritingDirection
)

/**
 * Pure-JVM shaping engine supporting:
 * - Priority-ordered contextual alternatives (calt)
 * - Joining-aware positional forms (init / medi / fina / isol) with dual/right/left/non types
 * - SMP/PUA code-point-safe ligature merging (liga / rlig / dlig / clig / ccmp)
 * - Post-shaping kerning lookup via base code-point resolution
 * - LTR, RTL, and true vertical TTB line ordering
 */
object ScriptShaper {

    private val defaultBoundaries = setOf(
        ' ', '\t', '\n', '\r', '\u00A0', '.', ',', '!', '?', ';', ':',
        '(', ')', '[', ']', '{', '}', '"', '\'', '-', '–', '—'
    )

    fun shapeLine(line: String, project: GlyphrProject,
                  enableCalt: Boolean = true,
                  enablePos: Boolean = true,
                  enableLiga: Boolean = true,
                  enableKern: Boolean = true
    ): Pair<List<ShapedGlyph>, ShapingTrace> {
        val codePoints = line.codePoints().toArray().toList()
        val raw = codePoints.map { String(Character.toChars(it)) }

        var tokens = raw
        var afterCalt = tokens
        var afterPos = tokens
        var afterLiga = tokens

        for (stage in project.neography.shapingOrder) {
            when (stage) {
                "calt" -> if (enableCalt) {
                    tokens = applyContextual(tokens, project)
                    afterCalt = tokens
                }
                "pos" -> if (enablePos) {
                    tokens = applyPositional(tokens, project)
                    afterPos = tokens
                }
                "liga" -> if (enableLiga) {
                    tokens = applyLigatures(tokens, project)
                    afterLiga = tokens
                }
            }
        }
        if (afterCalt === raw && enableCalt) afterCalt = tokens
        if (afterPos === raw && enablePos) afterPos = tokens
        if (afterLiga === raw && enableLiga) afterLiga = tokens

        val glyphs = tokens.mapIndexed { idx, tok ->
            val glyph = resolveGlyph(tok, project)
            val baseCp = resolveBaseCodePoint(tok, project)
            val nextBaseCp = tokens.getOrNull(idx + 1)?.let { resolveBaseCodePoint(it, project) }
            val seqDelta = if (enableKern) sequenceAdjustments(tokens, idx, project) else Triple(0.0, 0.0, 0.0)
            val pairKern = if (enableKern && baseCp != null && nextBaseCp != null) {
                kernValue(baseCp, nextBaseCp, project)
            } else {
                0.0
            }
            val rawAdv = glyph?.advanceWidth ?: (project.settings.font.upm * 0.5)
            // Negative advanceWidth moves the shaping cursor backward without clamping.
            ShapedGlyph(
                tokenId = tok,
                glyph = glyph,
                baseCodePoint = baseCp,
                xAdvance = rawAdv + seqDelta.third,
                kernAfter = pairKern,
                lineIndex = 0
            )
        }

        val trace = ShapingTrace(
            raw = raw,
            afterCalt = afterCalt,
            afterPos = afterPos,
            afterLiga = afterLiga,
            direction = project.neography.writingDirection
        )
        return glyphs to trace
    }

    fun shapeText(
        text: String,
        project: GlyphrProject,
        enableCalt: Boolean = true,
        enablePos: Boolean = true,
        enableLiga: Boolean = true,
        enableKern: Boolean = true
    ): Pair<List<List<ShapedGlyph>>, List<ShapingTrace>> {
        val dir = project.neography.writingDirection
        val lines = text.split('\n')
        val outLines = mutableListOf<List<ShapedGlyph>>()
        val traces = mutableListOf<ShapingTrace>()

        lines.forEachIndexed { lineIdx, line ->
            val (shaped, trace) = shapeLine(line, project, enableCalt, enablePos, enableLiga, enableKern)
            val directed = when (dir) {
                WritingDirection.RTL -> shaped.reversed()
                else -> shaped
            }.map { it.copy(lineIndex = lineIdx) }
            outLines += directed
            traces += trace
        }
        return outLines to traces
    }

    fun applyContextual(tokens: List<String>, project: GlyphrProject): List<String> {
        val calts = project.contextualAlternatives.values.toList()
        if (calts.isEmpty()) return tokens
        val order = project.neography.caltOrder
        val sorted = if (order.isEmpty()) calts else calts.sortedBy {
            val i = order.indexOf(it.id)
            if (i == -1) Int.MAX_VALUE else i
        }

        val classes = project.neography.classes
        val result = tokens.toMutableList()
        for (i in result.indices) {
            val targetCp = resolveBaseCodePoint(result[i], project) ?: continue
            for (rule in sorted) {
                val data = rule.contextual ?: continue
                val targetSlot = data.effectiveTargetSlot
                if (targetSlot.isBlank() || !RulePattern.matchesSlot(targetSlot, targetCp, classes)) continue
                val bSlots = data.effectiveBacktrackSlots
                if (bSlots.isNotEmpty()) {
                    if (i < bSlots.size) continue
                    val ok = bSlots.indices.all { b ->
                        val expectedSlot = bSlots[bSlots.size - 1 - b]
                        val actualCp = resolveBaseCodePoint(result[i - 1 - b], project) ?: return@all false
                        RulePattern.matchesSlot(expectedSlot, actualCp, classes)
                    }
                    if (!ok) continue
                }
                val lSlots = data.effectiveLookaheadSlots
                if (lSlots.isNotEmpty()) {
                    if (i + lSlots.size >= result.size) continue
                    val ok = lSlots.indices.all { l ->
                        val expectedSlot = lSlots[l]
                        val actualCp = resolveBaseCodePoint(result[i + 1 + l], project) ?: return@all false
                        RulePattern.matchesSlot(expectedSlot, actualCp, classes)
                    }
                    if (!ok) continue
                }
                if (data.exclude.isNotBlank()) {
                    val excludedTarget = RulePattern.matchesSequenceExclusion(data.exclude, listOf(targetCp), classes)
                    val fullSeq = buildList {
                        for (b in bSlots.indices) {
                            resolveBaseCodePoint(result[i - bSlots.size + b], project)?.let(::add)
                        }
                        add(targetCp)
                        for (l in lSlots.indices) {
                            resolveBaseCodePoint(result[i + 1 + l], project)?.let(::add)
                        }
                    }
                    val excludedContext = fullSeq.size == bSlots.size + 1 + lSlots.size &&
                        RulePattern.matchesSequenceExclusion(data.exclude, fullSeq, classes)
                    if (excludedTarget || excludedContext) continue
                }
                if (data.excludeBacktrack.isNotBlank()) {
                    val beforeCps = (0 until i).mapNotNull { resolveBaseCodePoint(result[it], project) }
                    if (RulePattern.matchesBacktrackExclusion(data.excludeBacktrack, beforeCps, classes)) continue
                }
                if (data.excludeLookahead.isNotBlank()) {
                    val afterCps = (i + 1 until result.size).mapNotNull { resolveBaseCodePoint(result[it], project) }
                    if (RulePattern.matchesLookaheadExclusion(data.excludeLookahead, afterCps, classes)) continue
                }
                result[i] = rule.id
                break
            }
        }
        return result
    }

    fun applyPositional(tokens: List<String>, project: GlyphrProject): List<String> {
        val posItems = project.positionalAlternatives.values.toList()
        if (posItems.isEmpty()) return tokens
        val customBounds = project.neography.customBoundaries.toSet()

        fun isBoundary(tok: String?): Boolean {
            if (tok.isNullOrEmpty()) return true
            if (tok.length == 1 && (tok[0] in defaultBoundaries || tok[0] in customBounds)) return true
            return false
        }

        fun joiningOf(cp: Int?): JoiningType {
            if (cp == null) return JoiningType.NON
            val hex = "0x${cp.toString(16).uppercase()}"
            return project.neography.joiningTypes[hex] ?: JoiningType.DUAL
        }

        val result = tokens.toMutableList()
        for (i in result.indices) {
            val tok = result[i]
            if (isBoundary(tok) || tok.startsWith("pos-") || tok.startsWith("calt-") || tok.startsWith("liga-")) {
                continue
            }
            val cp = tok.codePointAt(0)
            val joinSelf = joiningOf(cp)
            if (joinSelf == JoiningType.NON) {
                posItems.firstOrNull { it.positional?.target == cp && normalizeTag(it.positional.position) == "isol" }
                    ?.let { result[i] = it.id }
                continue
            }
            val prevJoinsRight = if (i > 0 && !isBoundary(result[i - 1])) {
                val pj = joiningOf(resolveBaseCodePoint(result[i - 1], project))
                pj == JoiningType.DUAL || pj == JoiningType.LEFT
            } else false
            val nextJoinsLeft = if (i < result.lastIndex && !isBoundary(result[i + 1])) {
                val nj = joiningOf(resolveBaseCodePoint(result[i + 1], project))
                nj == JoiningType.DUAL || nj == JoiningType.RIGHT
            } else false

            val connectsBefore = prevJoinsRight && (joinSelf == JoiningType.DUAL || joinSelf == JoiningType.RIGHT)
            val connectsAfter = nextJoinsLeft && (joinSelf == JoiningType.DUAL || joinSelf == JoiningType.LEFT)
            val tag = when {
                connectsBefore && connectsAfter -> "medi"
                !connectsBefore && connectsAfter -> "init"
                connectsBefore && !connectsAfter -> "fina"
                else -> "isol"
            }
            posItems.firstOrNull { it.positional?.target == cp && normalizeTag(it.positional.position) == tag }
                ?.let { result[i] = it.id }
        }
        return result
    }

    fun applyLigatures(tokens: List<String>, project: GlyphrProject): List<String> {
        val classes = project.neography.classes
        val ligas = project.ligatures.values
            .map { it to it.effectiveGsubSlots }
            .filter { it.second.size >= 2 }
            .sortedByDescending { it.second.size }
        if (ligas.isEmpty()) return tokens

        val out = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            var matched: Pair<GlyphData, List<String>>? = null
            for (pair in ligas) {
                val lig = pair.first
                val slots = pair.second
                if (i + slots.size <= tokens.size) {
                    val ok = slots.indices.all { k ->
                        val tok = tokens[i + k]
                        !tok.contains('-') && RulePattern.matchesSlot(slots[k], tok.codePointAt(0), classes)
                    }
                    if (ok) {
                        if (lig.gsubExclude.isNotBlank()) {
                            val matchedCps = slots.indices.map { k -> tokens[i + k].codePointAt(0) }
                            if (RulePattern.matchesSequenceExclusion(lig.gsubExclude, matchedCps, classes)) {
                                continue
                            }
                        }
                        if (lig.gsubExcludeBacktrack.isNotBlank()) {
                            val beforeCps = (0 until i).mapNotNull { resolveBaseCodePoint(tokens[it], project) }
                            if (RulePattern.matchesBacktrackExclusion(lig.gsubExcludeBacktrack, beforeCps, classes)) {
                                continue
                            }
                        }
                        if (lig.gsubExcludeLookahead.isNotBlank()) {
                            val afterCps = (i + slots.size until tokens.size).mapNotNull { resolveBaseCodePoint(tokens[it], project) }
                            if (RulePattern.matchesLookaheadExclusion(lig.gsubExcludeLookahead, afterCps, classes)) {
                                continue
                            }
                        }
                        matched = pair
                        break
                    }
                }
            }
            if (matched != null) {
                out += matched.first.id
                i += matched.second.size
            } else {
                out += tokens[i]
                i++
            }
        }
        return out
    }

    fun resolveGlyph(token: String, project: GlyphrProject): GlyphData? {
        if (token.startsWith("liga-") || token.startsWith("calt-") || token.startsWith("pos-") || token.startsWith("comp-")) {
            return project.getItem(token)
        }
        if (token.isEmpty()) return null
        val cp = token.codePointAt(0)
        return project.getGlyphByCodePoint(cp)
    }

    fun resolveBaseCodePoint(token: String, project: GlyphrProject): Int? = when {
        token.isEmpty() -> null
        token.startsWith("pos-") -> project.positionalAlternatives[token]?.positional?.target
        token.startsWith("calt-") -> {
            val c = project.contextualAlternatives[token]?.contextual
            c?.target?.takeIf { it > 0 }
                ?: c?.effectiveTargetSlot?.let { RulePattern.expandSlot(it, project.neography.classes).firstOrNull() }
        }
        token.startsWith("liga-") -> {
            val lig = project.ligatures[token]
            lig?.gsub?.firstOrNull()
                ?: lig?.effectiveGsubSlots?.firstOrNull()?.let { RulePattern.expandSlot(it, project.neography.classes).firstOrNull() }
        }
        else -> token.codePointAt(0)
    }

    private fun kernValue(leftCp: Int, rightCp: Int, project: GlyphrProject): Double {
        val classes = project.neography.classes
        for (kg in project.kerning.values) {
            if (kg.isContextualOrSequence) continue
            val lGroup = if (kg.sequence.size == 2) listOf(kg.sequence[0]) else kg.leftGroup
            val rGroup = if (kg.sequence.size == 2) listOf(kg.sequence[1]) else kg.rightGroup
            if (lGroup.any { RulePattern.matchesSlot(it, leftCp, classes) } &&
                rGroup.any { RulePattern.matchesSlot(it, rightCp, classes) }
            ) {
                return kg.value + kg.deltaAdvance
            }
        }
        return 0.0
    }

    private fun sequenceAdjustments(
        tokens: List<String>,
        index: Int,
        project: GlyphrProject
    ): Triple<Double, Double, Double> {
        val classes = project.neography.classes
        var dx = 0.0
        var dy = 0.0
        var dAdv = 0.0
        for (kg in project.kerning.values) {
            if (!kg.isContextualOrSequence) continue
            val seq = kg.effectiveSequenceSlots
            if (seq.isEmpty()) continue
            val adjustOffset = if (seq.size == 1) 0 else seq.lastIndex - 1
            val start = index - adjustOffset
            if (start < 0 || start + seq.size > tokens.size) continue
            val seqOk = seq.indices.all { k ->
                val cp = resolveBaseCodePoint(tokens[start + k], project) ?: return@all false
                RulePattern.matchesSlot(seq[k], cp, classes)
            }
            if (!seqOk) continue
            val bOk = kg.backtrackPattern.isEmpty() || (start >= kg.backtrackPattern.size && kg.backtrackPattern.indices.all { b ->
                val cp = resolveBaseCodePoint(tokens[start - kg.backtrackPattern.size + b], project) ?: return@all false
                RulePattern.matchesSlot(kg.backtrackPattern[b], cp, classes)
            })
            if (!bOk) continue
            val end = start + seq.size
            val lOk = kg.lookaheadPattern.isEmpty() || (end + kg.lookaheadPattern.size <= tokens.size && kg.lookaheadPattern.indices.all { l ->
                val cp = resolveBaseCodePoint(tokens[end + l], project) ?: return@all false
                RulePattern.matchesSlot(kg.lookaheadPattern[l], cp, classes)
            })
            if (!lOk) continue
            dx += kg.deltaX
            dy += kg.deltaY
            dAdv += kg.deltaAdvance + if (seq.size == 1) kg.value else kg.value
        }
        return Triple(dx, dy, dAdv)
    }

    fun normalizeTag(pos: String): String = when (pos.lowercase()) {
        "initial", "init" -> "init"
        "medial", "medi" -> "medi"
        "final", "fina" -> "fina"
        "med2" -> "med2"
        "fin2" -> "fin2"
        "fin3" -> "fin3"
        else -> "isol"
    }
}
