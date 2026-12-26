package com.glyphrstudio.mobile.core.metrics

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.clipper.BezierRefitter
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class SidebearingLink(val sourceId: String, val offset: Double = 0.0)

data class ContextString(val left: List<Int>, val right: List<Int>)

data class KernMatchInfo(
    val ruleId: String,
    val isClassRule: Boolean,
    val leftTokens: List<String>,
    val rightTokens: List<String>,
    val value: Double
)

/**
 * Pure-JVM spacing, sidebearing-link, optical auto-spacing, and kerning exception helpers.
 */
object MetricsOps {

    private val LINK_OFFSET_REGEX = Regex("^(.*?)\\s*([+-])\\s*(\\d+(?:\\.\\d+)?)$")
    private val CONTEXT_MARKERS = listOf("[x]", "[X]", "[]", "□", "|")
    private val DSL_OPERATOR_CHARS = setOf('@', '&', '^', '!', '(', ')', '|', '.', '+', ',')

    private const val MIN_ADVANCE = -32768.0
    private const val MAX_ADVANCE = 65535.0
    private const val AUTO_SPACE_BANDS = 24

    fun parseSidebearingLink(raw: String?): SidebearingLink? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val body = trimmed.removePrefix("=").trim()
        if (body.isEmpty()) return null
        val match = LINK_OFFSET_REGEX.matchEntire(body)
        if (match != null) {
            val sourceId = match.groupValues[1].trim()
            if (sourceId.isEmpty()) return null
            val sign = if (match.groupValues[2] == "-") -1.0 else 1.0
            val magnitude = match.groupValues[3].toDoubleOrNull() ?: return null
            if (!magnitude.isFinite()) return null
            val offset = sign * magnitude
            return SidebearingLink(
                sourceId = sourceId,
                offset = if (abs(offset) < 1e-12) 0.0 else offset
            )
        }
        return SidebearingLink(body, 0.0)
    }

    fun formatSidebearingLink(sourceId: String, offset: Double = 0.0): String {
        val cleanId = sourceId.trim().removePrefix("=")
        if (cleanId.isEmpty()) return ""
        if (!offset.isFinite() || abs(offset) < 1e-6) return "=$cleanId"
        val sign = if (offset < 0.0) "-" else "+"
        return "=$cleanId$sign${formatNumber(abs(offset))}"
    }

    private fun formatNumber(value: Double): String {
        val rounded = round(value)
        return if (abs(value - rounded) < 1e-6) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.6f", value).trimEnd('0').trimEnd('.').ifEmpty { "0" }
        }
    }

    fun computeLsb(glyph: GlyphData, project: GlyphrProject): Double? =
        BezierMath.glyphBounds(glyph, project)?.minX

    fun computeRsb(glyph: GlyphData, project: GlyphrProject): Double? =
        BezierMath.glyphBounds(glyph, project)?.let { glyph.advanceWidth - it.maxX }

    fun applyLsb(glyph: GlyphData, newLsb: Double, project: GlyphrProject): GlyphData {
        if (!newLsb.isFinite()) return glyph
        val bounds = BezierMath.glyphBounds(glyph, project) ?: return glyph
        val delta = newLsb - bounds.minX
        if (abs(delta) < 1e-7) return glyph
        val shiftedShapes = glyph.shapes.map { shape ->
            when (shape) {
                is PathData -> ShapeOps.translate(shape, delta, 0.0)
                is ComponentInstanceData -> shape.copy(translateX = shape.translateX + delta)
            }
        }
        val nextAdvance = (glyph.advanceWidth + delta).coerceIn(MIN_ADVANCE, MAX_ADVANCE)
        return glyph.copy(shapes = shiftedShapes, advanceWidth = nextAdvance)
    }

    fun applyRsb(glyph: GlyphData, newRsb: Double, project: GlyphrProject): GlyphData {
        if (!newRsb.isFinite()) return glyph
        val bounds = BezierMath.glyphBounds(glyph, project) ?: return glyph
        return glyph.copy(advanceWidth = (bounds.maxX + newRsb).coerceIn(MIN_ADVANCE, MAX_ADVANCE))
    }

    fun wouldCreateSidebearingCycle(
        targetId: String,
        sourceId: String,
        isLsb: Boolean,
        project: GlyphrProject
    ): Boolean {
        val canonTarget = canonicalItemId(targetId, project)
        val canonSource = canonicalItemId(sourceId, project)
        if (canonTarget == canonSource) return true
        val visited = mutableSetOf<String>()
        val stack = ArrayDeque<String>()
        stack.add(canonSource)
        while (stack.isNotEmpty()) {
            val curId = stack.removeLast()
            if (curId == canonTarget) return true
            if (!visited.add(curId)) continue
            val item = project.getItem(curId) ?: continue
            parseSidebearingLink(item.lsbLink)?.sourceId?.let { next ->
                val canonNext = canonicalItemId(next, project)
                if (canonNext == canonTarget) return true
                if (canonNext !in visited) stack.add(canonNext)
            }
            parseSidebearingLink(item.rsbLink)?.sourceId?.let { next ->
                val canonNext = canonicalItemId(next, project)
                if (canonNext == canonTarget) return true
                if (canonNext !in visited) stack.add(canonNext)
            }
        }
        return false
    }

    fun cascadeSidebearingLinks(
        project: GlyphrProject,
        changedSourceId: String
    ): Pair<GlyphrProject, Set<String>> {
        val canonChanged = canonicalItemId(changedSourceId, project)
        val allItems = allLinkableItems(project)
        val reverse = mutableMapOf<String, MutableSet<String>>()
        for (item in allItems) {
            parseSidebearingLink(item.lsbLink)?.sourceId?.let { rawSrc ->
                reverse.getOrPut(canonicalItemId(rawSrc, project)) { mutableSetOf() }.add(item.id)
            }
            parseSidebearingLink(item.rsbLink)?.sourceId?.let { rawSrc ->
                reverse.getOrPut(canonicalItemId(rawSrc, project)) { mutableSetOf() }.add(item.id)
            }
        }
        if (reverse[canonChanged].isNullOrEmpty()) return project to emptySet()

        var curProj = project
        val modifiedIds = linkedSetOf<String>()
        val queue = ArrayDeque<String>()
        val queued = mutableSetOf<String>()
        val updatesPerItem = mutableMapOf<String, Int>()
        val maxTotalUpdates = (allItems.size * 4).coerceAtLeast(64)
        val maxUpdatesPerItem = 2
        var totalUpdates = 0

        queue.addLast(canonChanged)
        queued.add(canonChanged)

        while (queue.isNotEmpty() && totalUpdates < maxTotalUpdates) {
            val srcId = queue.removeFirst()
            queued.remove(srcId)
            val dependents = reverse[srcId] ?: continue
            val srcItem = curProj.getItem(srcId) ?: continue
            val srcLsb = computeLsb(srcItem, curProj)
            val srcRsb = computeRsb(srcItem, curProj)

            for (depId in dependents) {
                if (totalUpdates >= maxTotalUpdates) break
                if (depId == canonChanged) continue
                val count = updatesPerItem[depId] ?: 0
                if (count >= maxUpdatesPerItem) continue
                val dep = curProj.getItem(depId) ?: continue
                val prevBounds = BezierMath.glyphBounds(dep, curProj)
                val prevAdv = dep.advanceWidth

                var updated = dep
                val lsbLink = parseSidebearingLink(dep.lsbLink)
                if (lsbLink != null && canonicalItemId(lsbLink.sourceId, curProj) == srcId && srcLsb != null) {
                    updated = applyLsb(updated, srcLsb + lsbLink.offset, curProj)
                }
                val rsbLink = parseSidebearingLink(dep.rsbLink)
                if (rsbLink != null && canonicalItemId(rsbLink.sourceId, curProj) == srcId && srcRsb != null) {
                    updated = applyRsb(updated, srcRsb + rsbLink.offset, curProj)
                }

                if (updated != dep) {
                    curProj = curProj.withUpdatedItem(updated)
                    modifiedIds.add(depId)
                    updatesPerItem[depId] = count + 1
                    totalUpdates++
                    val newBounds = BezierMath.glyphBounds(updated, curProj)
                    val changedMetrics = abs(updated.advanceWidth - prevAdv) > 1e-7 ||
                        prevBounds == null || newBounds == null ||
                        abs(newBounds.minX - prevBounds.minX) > 1e-7 ||
                        abs(newBounds.maxX - prevBounds.maxX) > 1e-7
                    if (changedMetrics && depId in reverse && depId !in queued) {
                        queue.addLast(depId)
                        queued.add(depId)
                    }
                }
            }
        }
        return curProj to modifiedIds
    }

    fun autoSpaceGlyph(
        glyph: GlyphData,
        project: GlyphrProject,
        baseMargin: Double = project.settings.font.upm * 0.055
    ): GlyphData {
        val paths = ShapeResolver.resolvePaths(glyph, project)
        if (paths.isEmpty()) return glyph
        val bounds = BezierMath.pathsBounds(paths) ?: return glyph
        val flattened = paths.mapNotNull { path ->
            val poly = BezierRefitter.flattenAdaptive(path, 1.0)
            if (poly.size >= 2) poly to path.isClosed else null
        }
        if (flattened.isEmpty()) return glyph

        val safeBase = baseMargin.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val height = bounds.height
        if (height < 1e-4) {
            val target = round(safeBase)
            return applyRsb(applyLsb(glyph, target, project), target, project)
        }

        val bandH = height / AUTO_SPACE_BANDS
        var leftSum = 0.0
        var rightSum = 0.0
        var validBands = 0

        for (b in 0 until AUTO_SPACE_BANDS) {
            val yLo = bounds.minY + b * bandH
            val yHi = yLo + bandH
            val yMid = 0.5 * (yLo + yHi)
            var bandMinX = Double.POSITIVE_INFINITY
            var bandMaxX = Double.NEGATIVE_INFINITY

            fun includeX(x: Double) {
                if (x < bandMinX) bandMinX = x
                if (x > bandMaxX) bandMaxX = x
            }

            for ((poly, isClosed) in flattened) {
                for (v in poly) {
                    if (v.y in yLo..yHi) includeX(v.x)
                }
                val segCount = if (isClosed) poly.size else poly.size - 1
                for (i in 0 until segCount) {
                    val a = poly[i]
                    val c = poly[(i + 1) % poly.size]
                    val segMinY = min(a.y, c.y)
                    val segMaxY = max(a.y, c.y)
                    if (segMaxY < yLo || segMinY > yHi) continue
                    val dy = c.y - a.y
                    if (abs(dy) < 1e-9) {
                        includeX(a.x)
                        includeX(c.x)
                    } else {
                        for (ys in doubleArrayOf(yLo, yMid, yHi)) {
                            if (ys in segMinY..segMaxY) {
                                val t = ((ys - a.y) / dy).coerceIn(0.0, 1.0)
                                includeX(a.x + (c.x - a.x) * t)
                            }
                        }
                    }
                }
            }

            if (bandMinX.isFinite() && bandMaxX.isFinite()) {
                leftSum += ((bandMinX - bounds.minX) / height).coerceIn(0.0, 0.45)
                rightSum += ((bounds.maxX - bandMaxX) / height).coerceIn(0.0, 0.45)
                validBands++
            }
        }

        val leftEmptiness = if (validBands > 0) leftSum / validBands else 0.0
        val rightEmptiness = if (validBands > 0) rightSum / validBands else 0.0
        val minMargin = safeBase * 0.25
        val targetLsb = round((safeBase * (1.0 - leftEmptiness * 2.5)).coerceIn(minMargin, safeBase))
        val targetRsb = round((safeBase * (1.0 - rightEmptiness * 2.5)).coerceIn(minMargin, safeBase))

        val withLsb = applyLsb(glyph, targetLsb, project)
        return applyRsb(withLsb, targetRsb, project)
    }

    fun parseContextString(raw: String): ContextString {
        if (raw.isEmpty()) return ContextString(emptyList(), emptyList())
        val found = CONTEXT_MARKERS
            .mapNotNull { marker ->
                val idx = raw.indexOf(marker)
                if (idx >= 0) idx to marker else null
            }
            .minByOrNull { it.first }
        if (found != null) {
            val (idx, marker) = found
            val left = raw.substring(0, idx).codePoints().toArray().toList()
            val right = raw.substring(idx + marker.length).codePoints().toArray().toList()
            return ContextString(left, right)
        }
        val cps = raw.codePoints().toArray().toList()
        if (cps.isEmpty()) return ContextString(emptyList(), emptyList())
        val mid = (cps.size + 1) / 2
        return ContextString(cps.subList(0, mid), cps.subList(mid, cps.size))
    }

    fun findEffectiveKernRule(
        leftCp: Int,
        rightCp: Int,
        project: GlyphrProject,
        classes: Map<String, List<Int>> = ScriptShaper.resolveProjectClasses(project)
    ): KernMatchInfo? {
        var matched: KernMatchInfo? = null
        for ((ruleId, kg) in project.kerning) {
            if (kg.isContextualOrSequence) continue
            if (kg.featureTag.equals("vkrn", ignoreCase = true)) continue
            val lGroup = if (kg.sequence.size == 2) listOf(kg.sequence[0]) else kg.leftGroup
            val rGroup = if (kg.sequence.size == 2) listOf(kg.sequence[1]) else kg.rightGroup
            if (lGroup.isEmpty() || rGroup.isEmpty()) continue
            if (lGroup.any { RulePattern.matchesSlot(it, leftCp, classes) } &&
                rGroup.any { RulePattern.matchesSlot(it, rightCp, classes) }
            ) {
                val isClass = lGroup.size > 1 || rGroup.size > 1 ||
                    lGroup.any { RulePattern.isComplex(it) || it.startsWith("@") } ||
                    rGroup.any { RulePattern.isComplex(it) || it.startsWith("@") }
                matched = KernMatchInfo(
                    ruleId = ruleId,
                    isClassRule = isClass,
                    leftTokens = lGroup,
                    rightTokens = rGroup,
                    value = kg.value + kg.deltaAdvance
                )
            }
        }
        return matched
    }

    fun upsertPairException(
        kerning: Map<String, KernGroupData>,
        leftCp: Int,
        rightCp: Int,
        value: Double,
        featureTag: String = "kern"
    ): Map<String, KernGroupData> {
        val next = LinkedHashMap<String, KernGroupData>(kerning.size + 1)
        var existingKey: String? = null
        for ((id, kg) in kerning) {
            if (isExactPairMatch(kg, leftCp, rightCp, featureTag)) {
                existingKey = id
            } else {
                next[id] = kg
            }
        }

        if (abs(value) < 1e-6) {
            val overriddenClassRule = next.values.any { kg ->
                if (kg.isContextualOrSequence) return@any false
                if (!kg.featureTag.equals(featureTag, ignoreCase = true)) return@any false
                if (abs(kg.value + kg.deltaAdvance) < 1e-6) return@any false
                val lGroup = if (kg.sequence.size == 2) listOf(kg.sequence[0]) else kg.leftGroup
                val rGroup = if (kg.sequence.size == 2) listOf(kg.sequence[1]) else kg.rightGroup
                if (lGroup.isEmpty() || rGroup.isEmpty()) return@any false
                val lMatches = lGroup.any {
                    it.startsWith("@") || RulePattern.isComplex(it) || RulePattern.matchesSlot(it, leftCp, emptyMap())
                }
                val rMatches = rGroup.any {
                    it.startsWith("@") || RulePattern.isComplex(it) || RulePattern.matchesSlot(it, rightCp, emptyMap())
                }
                lMatches && rMatches
            }
            if (!overriddenClassRule) {
                return next
            }
        }

        val lTok = formatKernToken(leftCp)
        val rTok = formatKernToken(rightCp)
        val defaultKey = buildString {
            append("pair-0x")
            append(leftCp.toString(16).uppercase())
            append("-0x")
            append(rightCp.toString(16).uppercase())
            if (!featureTag.equals("kern", ignoreCase = true)) {
                append('-')
                append(featureTag.lowercase())
            }
        }
        val key = existingKey ?: defaultKey
        next[key] = KernGroupData(
            leftGroup = listOf(lTok),
            rightGroup = listOf(rTok),
            value = if (abs(value) < 1e-6) 0.0 else value,
            featureTag = featureTag
        )
        return next
    }

    private fun formatKernToken(cp: Int): String {
        val ch = cp.toChar()
        return if (cp in 0x21..0x7E && ch !in DSL_OPERATOR_CHARS) {
            ch.toString()
        } else {
            "0x${cp.toString(16).uppercase()}"
        }
    }

    private fun parseExactSingleCodePoint(tok: String): Int? {
        if (tok.startsWith("@") || RulePattern.isComplex(tok)) return null
        val expr = RulePattern.parseSlotExpr(tok) ?: return null
        return (expr as? RulePattern.Expr.Lit)?.codePoint
    }

    private fun isExactPairMatch(
        kg: KernGroupData,
        leftCp: Int,
        rightCp: Int,
        featureTag: String
    ): Boolean {
        if (kg.isContextualOrSequence) return false
        if (!kg.featureTag.equals(featureTag, ignoreCase = true)) return false
        val lGroup = if (kg.sequence.size == 2) listOf(kg.sequence[0]) else kg.leftGroup
        val rGroup = if (kg.sequence.size == 2) listOf(kg.sequence[1]) else kg.rightGroup
        if (lGroup.size != 1 || rGroup.size != 1) return false
        return parseExactSingleCodePoint(lGroup[0]) == leftCp &&
            parseExactSingleCodePoint(rGroup[0]) == rightCp
    }

    private fun canonicalItemId(id: String, project: GlyphrProject): String =
        project.getItem(id)?.id ?: id

    private fun allLinkableItems(project: GlyphrProject): List<GlyphData> = buildList {
        addAll(project.glyphs.values)
        addAll(project.ligatures.values)
        addAll(project.positionalAlternatives.values)
        addAll(project.contextualAlternatives.values)
    }
}
