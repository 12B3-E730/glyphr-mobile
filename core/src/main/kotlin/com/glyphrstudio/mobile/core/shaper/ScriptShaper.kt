package com.glyphrstudio.mobile.core.shaper

import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import kotlin.math.abs

data class TraceStep(
    val stage: String,
    val ruleId: String?,
    val detail: String,
    val tokens: List<String>
)

data class ShapedGlyph(
    val tokenId: String,
    val glyph: GlyphData?,
    val baseCodePoint: Int?,
    val xAdvance: Double,
    val kernAfter: Double,
    val lineIndex: Int,
    val marks: List<GlyphData> = emptyList(),
    val xOffset: Double = 0.0,
    val yOffset: Double = 0.0
)

data class ShapingTrace(
    val raw: List<String>,
    val afterCalt: List<String>,
    val afterPos: List<String>,
    val afterLiga: List<String>,
    val direction: WritingDirection,
    val steps: List<TraceStep> = emptyList()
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

    val CORE_DEBUG_FEATURES: List<String> = listOf(
        "liga", "rlig", "clig", "dlig", "calt", "rclt", "kern", "mark", "mkmk", "curs", "vert"
    )

    val ALL_DEBUG_FEATURES: List<String> = buildList {
        addAll(CORE_DEBUG_FEATURES)
        for (i in 1..20) add("ss${i.toString().padStart(2, '0')}")
        for (i in 1..99) add("cv${i.toString().padStart(2, '0')}")
    }

    private val ALT_FEATURE_TAGS: Set<String> = buildSet {
        for (i in 1..20) add("ss${i.toString().padStart(2, '0')}")
        for (i in 1..99) add("cv${i.toString().padStart(2, '0')}")
        add("vert")
        add("vrt2")
    }

    private val defaultBoundaries = setOf(
        ' ', '\t', '\n', '\r', '\u00A0', '.', ',', '!', '?', ';', ':',
        '(', ')', '[', ']', '{', '}', '"', '\'', '-', '–', '—'
    ).map { it.code }.toSet()

    fun resolveProjectClasses(project: GlyphrProject): Map<String, List<Int>> =
        resolveClasses(project)

    fun kernValueForPair(
        leftCp: Int,
        rightCp: Int,
        project: GlyphrProject,
        classes: Map<String, List<Int>> = resolveProjectClasses(project)
    ): Double = kernValue(leftCp, rightCp, project, classes)

    private fun resolveClasses(project: GlyphrProject): Map<String, List<Int>> {
        if (project.neography.classExpressions.isEmpty()) return project.neography.classes
        val nameToCp = mutableMapOf<String, Int>()
        val cpToName = mutableMapOf<Int, String>()
        project.glyphs.values.forEach { g ->
            val cp = g.codePoint ?: return@forEach
            val nm = "uni${cp.toString(16).uppercase().padStart(4, '0')}"
            nameToCp[nm] = cp
            cpToName[cp] = nm
        }
        val eval = RulePattern.evaluateClassDefinitions(
            staticClasses = project.neography.classes,
            classExpressions = project.neography.classExpressions,
            existingGlyphNames = nameToCp.keys,
            codePointToGlyphName = { cp -> cpToName[cp] ?: "uni${cp.toString(16).uppercase().padStart(4, '0')}" },
            glyphNameToCodePoint = { nm -> nameToCp[nm] },
            universeGlyphNames = nameToCp.keys
        )
        return project.neography.classes + eval.resolvedCodePoints
    }

    private fun isItemToken(tok: String): Boolean =
        tok.startsWith("liga-") || tok.startsWith("calt-") || tok.startsWith("pos-") || tok.startsWith("comp-")

    fun shapeLine(
        line: String,
        project: GlyphrProject,
        enableCalt: Boolean = true,
        enablePos: Boolean = true,
        enableLiga: Boolean = true,
        enableKern: Boolean = true,
        enabledFeatures: Set<String>? = null
    ): Pair<List<ShapedGlyph>, ShapingTrace> {
        val codePoints = line.codePoints().toArray().toList()
        val raw = codePoints.map { String(Character.toChars(it)) }
        val classes = resolveClasses(project)
        val featSet = enabledFeatures?.map { it.lowercase() }?.toSet()
        val isRtl = project.neography.writingDirection == WritingDirection.RTL
        val caltActive = if (featSet != null) {
            if (isRtl) "rclt" in featSet else "calt" in featSet
        } else {
            enableCalt
        }
        val posActive = enablePos
        val ligaActive = enableLiga
        val kernActive = if (featSet != null) enableKern && "kern" in featSet else enableKern
        val markActive = featSet != null && "mark" in featSet
        val mkmkActive = featSet != null && "mkmk" in featSet
        val cursActive = featSet != null && "curs" in featSet

        val steps = mutableListOf<TraceStep>()
        steps += TraceStep(
            stage = "Input",
            ruleId = null,
            detail = "${raw.size} code point${if (raw.size == 1) "" else "s"}",
            tokens = raw
        )

        var tokens = raw
        var afterCalt = tokens
        var afterPos = tokens
        var afterLiga = tokens

        for (stage in project.neography.shapingOrder) {
            when (stage) {
                "calt" -> if (caltActive) {
                    tokens = applyContextualWithTrace(tokens, project, classes, if (isRtl) "rclt" else "calt", steps)
                    afterCalt = tokens
                }
                "pos" -> if (posActive) {
                    tokens = applyPositionalWithTrace(tokens, project, steps)
                    afterPos = tokens
                }
                "liga" -> if (ligaActive) {
                    tokens = applyLigaturesWithTrace(tokens, project, classes, featSet, steps)
                    afterLiga = tokens
                }
            }
        }
        if (afterCalt === raw && caltActive) afterCalt = tokens
        if (afterPos === raw && posActive) afterPos = tokens
        if (afterLiga === raw && ligaActive) afterLiga = tokens

        val baseCps = tokens.map { resolveBaseCodePoint(it, project, classes) }

        if (featSet != null && project.components.isNotEmpty()) {
            val activeAltTags = ALT_FEATURE_TAGS.filter { it in featSet }
            if (activeAltTags.isNotEmpty()) {
                val altTokens = tokens.toMutableList()
                for (i in altTokens.indices) {
                    val tok = altTokens[i]
                    val glyph = resolveGlyph(tok, project)
                    val cp = baseCps[i]
                    val candidateBases = buildList {
                        glyph?.name?.takeIf { it.isNotBlank() }?.let(::add)
                        cp?.let { c ->
                            val hex = c.toString(16).uppercase()
                            add(if (c <= 0xFFFF) "uni${hex.padStart(4, '0')}" else "u${hex.padStart(6, '0')}")
                        }
                        if (!isItemToken(tok) && tok.isNotEmpty()) add(tok)
                        if (isItemToken(tok)) add(tok)
                    }
                    for (tag in activeAltTags) {
                        val altComp = project.components.values.firstOrNull { comp ->
                            candidateBases.any { base ->
                                val target = "$base.$tag"
                                comp.name.equals(target, ignoreCase = true) ||
                                    comp.id.equals("comp-$target", ignoreCase = true) ||
                                    comp.id.equals(target, ignoreCase = true)
                            }
                        }
                        if (altComp != null) {
                            altTokens[i] = altComp.id
                            steps += TraceStep(
                                stage = tag,
                                ruleId = altComp.id,
                                detail = "$tok -> ${altComp.name.ifBlank { altComp.id }}",
                                tokens = altTokens.toList()
                            )
                            break
                        }
                    }
                }
                tokens = altTokens
            }
        }

        val seqDeltas = Array(tokens.size) { idx ->
            if (kernActive) sequenceAdjustments(tokens, idx, project, classes) else Triple(0.0, 0.0, 0.0)
        }
        val xOffsets = DoubleArray(tokens.size) { seqDeltas[it].first }
        val yOffsets = DoubleArray(tokens.size) { seqDeltas[it].second }
        val pairKerns = DoubleArray(tokens.size)

        if (kernActive) {
            for (idx in tokens.indices) {
                val baseCp = baseCps[idx] ?: continue
                val nextBaseCp = baseCps.getOrNull(idx + 1) ?: continue
                val match = kernMatch(baseCp, nextBaseCp, project, classes)
                if (match != null) {
                    pairKerns[idx] = match.second
                    if (abs(match.second) > 1e-6 || abs(match.third) > 1e-6) {
                        val dText = if (match.second >= 0.0) "+${match.second}" else "${match.second}"
                        steps += TraceStep(
                            stage = "kern",
                            ruleId = match.first,
                            detail = "${tokens[idx]}+${tokens[idx + 1]} ($dText)",
                            tokens = tokens
                        )
                    }
                }
            }
        }

        if ((cursActive || markActive || mkmkActive) && project.neography.anchors.isNotEmpty()) {
            fun anchorsFor(idx: Int): List<GlyphAnchorData> {
                val tok = tokens[idx]
                val g = resolveGlyph(tok, project)
                val byId = g?.id?.let { project.neography.anchors[it] }
                if (!byId.isNullOrEmpty()) return byId
                val byTok = project.neography.anchors[tok]
                if (!byTok.isNullOrEmpty()) return byTok
                val cp = baseCps[idx] ?: return emptyList()
                return project.neography.anchors[canonicalGlyphId(cp)].orEmpty()
            }

            val anchorLists = List(tokens.size, ::anchorsFor)
            val isMarkFlags = BooleanArray(tokens.size) { idx ->
                anchorLists[idx].any { it.resolvedKind == "mark" }
            }

            if (cursActive) {
                var cursShiftY = 0.0
                for (i in 0 until tokens.lastIndex) {
                    val exit = anchorLists[i].firstOrNull { it.resolvedKind == "exit" }
                    val entry = anchorLists[i + 1].firstOrNull { it.resolvedKind == "entry" }
                    if (exit != null && entry != null) {
                        val deltaY = exit.y - entry.y
                        cursShiftY += deltaY
                        yOffsets[i + 1] += cursShiftY
                        steps += TraceStep(
                            stage = "curs",
                            ruleId = "curs",
                            detail = "${tokens[i]}->${tokens[i + 1]} (dy=$deltaY)",
                            tokens = tokens
                        )
                    } else {
                        cursShiftY = 0.0
                    }
                }
            }

            if (markActive || mkmkActive) {
                for (i in tokens.indices) {
                    if (!isMarkFlags[i]) continue
                    val markAnchors = anchorLists[i].filter { it.resolvedKind == "mark" }
                    val prevIdx = i - 1
                    if (mkmkActive && prevIdx >= 0 && isMarkFlags[prevIdx]) {
                        val prevAnchors = anchorLists[prevIdx].filter { it.resolvedKind == "base" }
                        val matchPair = markAnchors.firstNotNullOfOrNull { mk ->
                            val cleanName = mk.name.removePrefix("_")
                            prevAnchors.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }?.let { it to mk }
                        }
                        if (matchPair != null) {
                            val (prevBase, mk) = matchPair
                            val dx = prevBase.x - mk.x
                            val dy = prevBase.y - mk.y
                            xOffsets[i] += xOffsets[prevIdx] + dx
                            yOffsets[i] += yOffsets[prevIdx] + dy
                            steps += TraceStep(
                                stage = "mkmk",
                                ruleId = "mkmk:${mk.name}",
                                detail = "${tokens[prevIdx]}+${tokens[i]} (dx=$dx, dy=$dy)",
                                tokens = tokens
                            )
                            continue
                        }
                    }
                    if (markActive) {
                        var bIdx = prevIdx
                        while (bIdx >= 0 && isMarkFlags[bIdx]) bIdx--
                        if (bIdx >= 0) {
                            val baseAnchors = anchorLists[bIdx].filter { it.resolvedKind == "base" }
                            val matchPair = markAnchors.firstNotNullOfOrNull { mk ->
                                val cleanName = mk.name.removePrefix("_")
                                baseAnchors.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }?.let { it to mk }
                            }
                            if (matchPair != null) {
                                val (baseAnchor, mk) = matchPair
                                val dx = baseAnchor.x - mk.x
                                val dy = baseAnchor.y - mk.y
                                xOffsets[i] += dx
                                yOffsets[i] += yOffsets[bIdx] + dy
                                steps += TraceStep(
                                    stage = "mark",
                                    ruleId = "mark:${mk.name}",
                                    detail = "${tokens[bIdx]}+${tokens[i]} (dx=$dx, dy=$dy)",
                                    tokens = tokens
                                )
                            }
                        }
                    }
                }
            }
        }

        val glyphs = tokens.mapIndexed { idx, tok ->
            val glyph = resolveGlyph(tok, project)
            val rawAdv = glyph?.advanceWidth ?: project.settings.font.resolvedDefaultAdvanceWidth()
            // Negative advanceWidth moves the shaping cursor backward without clamping.
            ShapedGlyph(
                tokenId = tok,
                glyph = glyph,
                baseCodePoint = baseCps[idx],
                xAdvance = rawAdv + seqDeltas[idx].third,
                kernAfter = pairKerns[idx],
                lineIndex = 0,
                xOffset = xOffsets[idx],
                yOffset = yOffsets[idx]
            )
        }

        val trace = ShapingTrace(
            raw = raw,
            afterCalt = afterCalt,
            afterPos = afterPos,
            afterLiga = afterLiga,
            direction = project.neography.writingDirection,
            steps = steps
        )
        return glyphs to trace
    }

    fun shapeText(
        text: String,
        project: GlyphrProject,
        enableCalt: Boolean = true,
        enablePos: Boolean = true,
        enableLiga: Boolean = true,
        enableKern: Boolean = true,
        enabledFeatures: Set<String>? = null
    ): Pair<List<List<ShapedGlyph>>, List<ShapingTrace>> {
        val dir = project.neography.writingDirection
        val lines = text.split('\n')
        val outLines = mutableListOf<List<ShapedGlyph>>()
        val traces = mutableListOf<ShapingTrace>()

        lines.forEachIndexed { lineIdx, line ->
            val (shaped, trace) = shapeLine(line, project, enableCalt, enablePos, enableLiga, enableKern, enabledFeatures)
            val directed = when (dir) {
                WritingDirection.RTL -> shaped.reversed()
                else -> shaped
            }.map { it.copy(lineIndex = lineIdx) }
            outLines += directed
            traces += trace
        }
        return outLines to traces
    }

    fun applyContextual(
        tokens: List<String>,
        project: GlyphrProject,
        classes: Map<String, List<Int>> = resolveClasses(project)
    ): List<String> = applyContextualWithTrace(
        tokens = tokens,
        project = project,
        classes = classes,
        stageLabel = if (project.neography.writingDirection == WritingDirection.RTL) "rclt" else "calt",
        steps = null
    )

    private fun applyContextualWithTrace(
        tokens: List<String>,
        project: GlyphrProject,
        classes: Map<String, List<Int>>,
        stageLabel: String,
        steps: MutableList<TraceStep>?
    ): List<String> {
        val calts = project.contextualAlternatives.values.toList()
        if (calts.isEmpty()) return tokens
        val order = project.neography.caltOrder
        val sorted = if (order.isEmpty()) calts else calts.sortedBy {
            val i = order.indexOf(it.id)
            if (i == -1) Int.MAX_VALUE else i
        }

        val result = tokens.toMutableList()
        for (i in result.indices) {
            val targetCp = resolveBaseCodePoint(result[i], project, classes) ?: continue
            for (rule in sorted) {
                val data = rule.contextual ?: continue
                val targetSlot = data.effectiveTargetSlot
                if (targetSlot.isBlank() || !RulePattern.matchesSlot(targetSlot, targetCp, classes)) continue
                val bSlots = data.effectiveBacktrackSlots
                if (bSlots.isNotEmpty()) {
                    if (i < bSlots.size) continue
                    val ok = bSlots.indices.all { b ->
                        val expectedSlot = bSlots[bSlots.size - 1 - b]
                        val actualCp = resolveBaseCodePoint(result[i - 1 - b], project, classes) ?: return@all false
                        RulePattern.matchesSlot(expectedSlot, actualCp, classes)
                    }
                    if (!ok) continue
                }
                val lSlots = data.effectiveLookaheadSlots
                if (lSlots.isNotEmpty()) {
                    if (i + lSlots.size >= result.size) continue
                    val ok = lSlots.indices.all { l ->
                        val expectedSlot = lSlots[l]
                        val actualCp = resolveBaseCodePoint(result[i + 1 + l], project, classes) ?: return@all false
                        RulePattern.matchesSlot(expectedSlot, actualCp, classes)
                    }
                    if (!ok) continue
                }
                if (data.exclude.isNotBlank()) {
                    val excludedTarget = RulePattern.matchesSequenceExclusion(data.exclude, listOf(targetCp), classes)
                    val fullSeq = buildList {
                        for (b in bSlots.indices) {
                            resolveBaseCodePoint(result[i - bSlots.size + b], project, classes)?.let(::add)
                        }
                        add(targetCp)
                        for (l in lSlots.indices) {
                            resolveBaseCodePoint(result[i + 1 + l], project, classes)?.let(::add)
                        }
                    }
                    val excludedContext = fullSeq.size == bSlots.size + 1 + lSlots.size &&
                        RulePattern.matchesSequenceExclusion(data.exclude, fullSeq, classes)
                    if (excludedTarget || excludedContext) continue
                }
                if (data.excludeBacktrack.isNotBlank()) {
                    val beforeCps = (0 until i).mapNotNull { resolveBaseCodePoint(result[it], project, classes) }
                    if (RulePattern.matchesBacktrackExclusion(data.excludeBacktrack, beforeCps, classes)) continue
                }
                if (data.excludeLookahead.isNotBlank()) {
                    val afterCps = (i + 1 until result.size).mapNotNull { resolveBaseCodePoint(result[it], project, classes) }
                    if (RulePattern.matchesLookaheadExclusion(data.excludeLookahead, afterCps, classes)) continue
                }
                val prev = result[i]
                result[i] = rule.id
                steps?.add(
                    TraceStep(
                        stage = stageLabel,
                        ruleId = rule.id,
                        detail = "$prev -> ${rule.id}",
                        tokens = result.toList()
                    )
                )
                break
            }
        }
        return result
    }

    fun applyPositional(tokens: List<String>, project: GlyphrProject): List<String> =
        applyPositionalWithTrace(tokens, project, steps = null)

    private fun applyPositionalWithTrace(
        tokens: List<String>,
        project: GlyphrProject,
        steps: MutableList<TraceStep>?
    ): List<String> {
        val posItems = project.positionalAlternatives.values.toList()
        if (posItems.isEmpty()) return tokens
        val customBounds = project.neography.customBoundaries.map { it.code }.toSet()

        val normalizedJoining = mutableMapOf<Int, JoiningType>()
        for ((k, v) in project.neography.joiningTypes) {
            val cleaned = k.removePrefix("glyph-")
            parseCodePointToken(cleaned)?.let { normalizedJoining[it] = v }
        }

        fun isMarkToken(tok: String?): Boolean {
            if (tok.isNullOrEmpty() || isItemToken(tok)) return false
            val cp = tok.codePointAt(0)
            val id = canonicalGlyphId(cp)
            val anchors = project.neography.anchors[id].orEmpty()
            return anchors.any { it.resolvedKind == "mark" }
        }

        fun isBoundary(tok: String?): Boolean {
            if (tok.isNullOrEmpty()) return true
            if (isItemToken(tok)) return false
            if (tok.codePointCount(0, tok.length) == 1) {
                val cp = tok.codePointAt(0)
                if (cp in defaultBoundaries || cp in customBounds) return true
            }
            return false
        }

        fun joiningOf(cp: Int?): JoiningType {
            if (cp == null) return JoiningType.NON
            return normalizedJoining[cp] ?: JoiningType.DUAL
        }

        val result = tokens.toMutableList()
        for (i in result.indices) {
            val tok = result[i]
            if (isBoundary(tok) || isItemToken(tok) || isMarkToken(tok)) {
                continue
            }
            val cp = tok.codePointAt(0)
            val joinSelf = joiningOf(cp)
            if (joinSelf == JoiningType.NON) {
                posItems.firstOrNull { it.positional?.target == cp && normalizeTag(it.positional.position) == "isol" }
                    ?.let { matchedPos ->
                        val prev = result[i]
                        result[i] = matchedPos.id
                        steps?.add(
                            TraceStep(
                                stage = "isol",
                                ruleId = matchedPos.id,
                                detail = "$prev -> ${matchedPos.id} (isol)",
                                tokens = result.toList()
                            )
                        )
                    }
                continue
            }
            var pi = i - 1
            while (pi >= 0 && isMarkToken(result[pi])) pi--
            var ni = i + 1
            while (ni < result.size && isMarkToken(result[ni])) ni++

            val prevJoinsRight = if (pi >= 0 && !isBoundary(result[pi])) {
                val pj = joiningOf(resolveBaseCodePoint(result[pi], project))
                pj == JoiningType.DUAL || pj == JoiningType.LEFT
            } else false
            val nextJoinsLeft = if (ni < result.size && !isBoundary(result[ni])) {
                val nj = joiningOf(resolveBaseCodePoint(result[ni], project))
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
                ?.let { matchedPos ->
                    val prev = result[i]
                    result[i] = matchedPos.id
                    steps?.add(
                        TraceStep(
                            stage = tag,
                            ruleId = matchedPos.id,
                            detail = "$prev -> ${matchedPos.id} ($tag)",
                            tokens = result.toList()
                        )
                    )
                }
        }
        return result
    }

    fun applyLigatures(
        tokens: List<String>,
        project: GlyphrProject,
        classes: Map<String, List<Int>> = resolveClasses(project)
    ): List<String> = applyLigaturesWithTrace(tokens, project, classes, enabledFeatures = null, steps = null)

    private fun applyLigaturesWithTrace(
        tokens: List<String>,
        project: GlyphrProject,
        classes: Map<String, List<Int>>,
        enabledFeatures: Set<String>?,
        steps: MutableList<TraceStep>?
    ): List<String> {
        fun isFeatureAllowed(ligId: String): Boolean {
            if (enabledFeatures == null) return true
            val tag = project.neography.ligatureFeatures[ligId]?.lowercase() ?: "liga"
            return tag == "ccmp" || tag in enabledFeatures
        }
        val multRules = project.ligatures.values
            .filter { it.effectiveGsubSlots.size == 1 && it.gsubOut.isNotEmpty() && isFeatureAllowed(it.id) }
        val ligas = project.ligatures.values
            .filter { isFeatureAllowed(it.id) }
            .map { it to it.effectiveGsubSlots }
            .filter { it.second.size >= 2 }
            .sortedByDescending { it.second.size }
        if (ligas.isEmpty() && multRules.isEmpty()) return tokens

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
                        !isItemToken(tok) && RulePattern.matchesSlot(slots[k], tok.codePointAt(0), classes)
                    }
                    if (ok) {
                        if (lig.gsubExclude.isNotBlank()) {
                            val matchedCps = slots.indices.map { k -> tokens[i + k].codePointAt(0) }
                            if (RulePattern.matchesSequenceExclusion(lig.gsubExclude, matchedCps, classes)) {
                                continue
                            }
                        }
                        if (lig.gsubExcludeBacktrack.isNotBlank()) {
                            val beforeCps = (0 until i).mapNotNull { resolveBaseCodePoint(tokens[it], project, classes) }
                            if (RulePattern.matchesBacktrackExclusion(lig.gsubExcludeBacktrack, beforeCps, classes)) {
                                continue
                            }
                        }
                        if (lig.gsubExcludeLookahead.isNotBlank()) {
                            val afterCps = (i + slots.size until tokens.size).mapNotNull { resolveBaseCodePoint(tokens[it], project, classes) }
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
                val lig = matched.first
                val tag = project.neography.ligatureFeatures[lig.id]?.lowercase() ?: "liga"
                val srcStr = tokens.subList(i, i + matched.second.size).joinToString("")
                out += lig.id
                val snap = out + tokens.subList(i + matched.second.size, tokens.size)
                steps?.add(
                    TraceStep(
                        stage = tag,
                        ruleId = lig.id,
                        detail = "$srcStr -> ${lig.id}",
                        tokens = snap
                    )
                )
                i += matched.second.size
            } else {
                val tok = tokens[i]
                val mult = if (!isItemToken(tok) && tok.isNotEmpty()) {
                    multRules.firstOrNull { RulePattern.matchesSlot(it.effectiveGsubSlots[0], tok.codePointAt(0), classes) }
                } else null
                if (mult != null) {
                    val inserted = mult.gsubOut.map { outTok ->
                        val cp = parseCodePointToken(outTok)
                        if (cp != null) String(Character.toChars(cp)) else outTok
                    }
                    out.addAll(inserted)
                    val tag = project.neography.ligatureFeatures[mult.id]?.lowercase() ?: "liga"
                    val snap = out + tokens.subList(i + 1, tokens.size)
                    steps?.add(
                        TraceStep(
                            stage = tag,
                            ruleId = mult.id,
                            detail = "$tok -> ${inserted.joinToString(" ")}",
                            tokens = snap
                        )
                    )
                } else {
                    out += tok
                }
                i++
            }
        }
        return out
    }

    fun resolveGlyph(token: String, project: GlyphrProject): GlyphData? {
        if (isItemToken(token) || (token.contains('.') && token in project.components)) {
            return project.getItem(token)
        }
        if (token.isEmpty()) return null
        val cp = token.codePointAt(0)
        return project.getGlyphByCodePoint(cp)
    }

    fun resolveBaseCodePoint(
        token: String,
        project: GlyphrProject,
        classes: Map<String, List<Int>> = resolveClasses(project)
    ): Int? = when {
        token.isEmpty() -> null
        token.startsWith("pos-") -> project.positionalAlternatives[token]?.positional?.target
        token.startsWith("calt-") -> {
            val c = project.contextualAlternatives[token]?.contextual
            c?.targetPattern?.takeIf { it.isNotBlank() }?.let { RulePattern.expandSlot(it, classes).firstOrNull() }
                ?: c?.target?.takeIf { it > 0 }
        }
        token.startsWith("liga-") -> {
            val lig = project.ligatures[token]
            if (lig?.gsubPattern?.isNotEmpty() == true) {
                RulePattern.expandSlot(lig.gsubPattern[0], classes).firstOrNull()
            } else {
                lig?.gsub?.firstOrNull()
                    ?: lig?.effectiveGsubSlots?.firstOrNull()?.let { RulePattern.expandSlot(it, classes).firstOrNull() }
            }
        }
        else -> token.codePointAt(0)
    }

    private fun kernValue(
        leftCp: Int,
        rightCp: Int,
        project: GlyphrProject,
        classes: Map<String, List<Int>>
    ): Double = kernMatch(leftCp, rightCp, project, classes)?.second ?: 0.0

    private fun kernMatch(
        leftCp: Int,
        rightCp: Int,
        project: GlyphrProject,
        classes: Map<String, List<Int>>
    ): Triple<String, Double, Double>? {
        var matched: Triple<String, Double, Double>? = null
        var prevNonZero = 0.0
        for ((ruleId, kg) in project.kerning) {
            if (kg.isContextualOrSequence) continue
            if (kg.featureTag.equals("vkrn", ignoreCase = true)) continue
            val lGroup = if (kg.sequence.size == 2) listOf(kg.sequence[0]) else kg.leftGroup
            val rGroup = if (kg.sequence.size == 2) listOf(kg.sequence[1]) else kg.rightGroup
            if (lGroup.isEmpty() || rGroup.isEmpty()) continue
            if (lGroup.any { RulePattern.matchesSlot(it, leftCp, classes) } &&
                rGroup.any { RulePattern.matchesSlot(it, rightCp, classes) }
            ) {
                // Last-wins matches OpenTypeCompiler pairMap overwrite order.
                val v = kg.value + kg.deltaAdvance
                val prior = prevNonZero
                if (abs(v) > 1e-6) prevNonZero = v
                matched = Triple(ruleId, v, prior)
            }
        }
        return matched
    }

    private fun sequenceAdjustments(
        tokens: List<String>,
        index: Int,
        project: GlyphrProject,
        classes: Map<String, List<Int>>
    ): Triple<Double, Double, Double> {
        var dx = 0.0
        var dy = 0.0
        var dAdv = 0.0
        for (kg in project.kerning.values) {
            val isVkrn = kg.featureTag.equals("vkrn", ignoreCase = true)
            if (!kg.isContextualOrSequence) {
                // Handle leftGroup-only single-glyph nudges
                if (kg.leftGroup.isNotEmpty() && kg.rightGroup.isEmpty() && kg.sequence.isEmpty() &&
                    (kg.deltaX != 0.0 || kg.deltaY != 0.0 || kg.deltaAdvance != 0.0 || kg.value != 0.0)
                ) {
                    val cp = resolveBaseCodePoint(tokens[index], project, classes)
                    if (cp != null && kg.leftGroup.any { RulePattern.matchesSlot(it, cp, classes) }) {
                        dx += kg.deltaX
                        dy += kg.deltaY
                        if (!isVkrn) dAdv += kg.deltaAdvance + kg.value
                    }
                }
                continue
            }
            val seq = kg.effectiveSequenceSlots
            if (seq.isEmpty()) continue
            val adjustOffset = if (seq.size == 1) 0 else seq.lastIndex - 1
            val start = index - adjustOffset
            if (start < 0 || start + seq.size > tokens.size) continue
            val seqOk = seq.indices.all { k ->
                val cp = resolveBaseCodePoint(tokens[start + k], project, classes) ?: return@all false
                RulePattern.matchesSlot(seq[k], cp, classes)
            }
            if (!seqOk) continue
            val bOk = kg.backtrackPattern.isEmpty() || (start >= kg.backtrackPattern.size && kg.backtrackPattern.indices.all { b ->
                val cp = resolveBaseCodePoint(tokens[start - kg.backtrackPattern.size + b], project, classes) ?: return@all false
                RulePattern.matchesSlot(kg.backtrackPattern[b], cp, classes)
            })
            if (!bOk) continue
            val end = start + seq.size
            val lOk = kg.lookaheadPattern.isEmpty() || (end + kg.lookaheadPattern.size <= tokens.size && kg.lookaheadPattern.indices.all { l ->
                val cp = resolveBaseCodePoint(tokens[end + l], project, classes) ?: return@all false
                RulePattern.matchesSlot(kg.lookaheadPattern[l], cp, classes)
            })
            if (!lOk) continue
            dx += kg.deltaX
            dy += kg.deltaY
            if (!isVkrn) dAdv += kg.deltaAdvance + kg.value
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
