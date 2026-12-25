package com.glyphrstudio.mobile.core.opentype

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DiagnosticSeverity { WARNING, ERROR }

data class CompilerDiagnostic(
    val severity: DiagnosticSeverity,
    val code: String,
    val message: String
)

data class CompiledGlyph(
    val id: Int,
    val sourceItemId: String?,
    val glyphData: GlyphData?,
    val name: String,
    val unicode: Int?,
    val logicalAdvanceWidth: Double,
    val hmtxAdvanceWidth: Int,
    val negativeAdvanceDelta: Int,
    val advanceHeight: Int?,
    val topSideBearing: Int?
)

data class CompiledLookupInfo(
    val table: String, // "GSUB" | "GPOS"
    val feature: String,
    val lookupType: Int,
    val lookupFlag: Int,
    val markFilteringSet: Int?,
    val ruleCount: Int,
    val language: String? = null
)

data class CompiledOpenType(
    val glyphs: List<CompiledGlyph>,
    val resolvedClasses: Map<String, List<String>>,
    val gdef: JsonObject?,
    val gsub: JsonObject?,
    val gpos: JsonObject?,
    val hasVertical: Boolean,
    val fea: String,
    val lookupOrder: List<CompiledLookupInfo>,
    val diagnostics: List<CompilerDiagnostic>
)

/**
 * Pure-JVM intent-driven OpenType compiler producing:
 * - Sanitized glyph inventory (`.notdef` at index 0, unique valid PS/OT names, negative advance handling)
 * - Evaluated class algebra with topological cycle detection & empty-set skipping
 * - Auto-detected positional (`init`/`medi`/`fina`/`isol`/`med2`/`fin2`/`fin3`),
 *   Latin/PUA positional auto-routing into `calt`/`rclt` with `IgnoreMarks`,
 *   stylistic sets (`ss01`–`ss20`), character variants (`cv01`–`cv99`),
 *   locale forms (`loclXXX`), underscore ligatures (`a_b_c`), vertical alternates (`vert`/`vrt2`)
 * - Canvas anchor compilation into `GDEF` (`GlyphClassDef`, `LigCaretList`, `MarkAttachClassDef`,
 *   `MarkGlyphSetsDef` v1.2) and `GPOS` (`curs` Type 3, `mark` Type 4/5, `mkmk` Type 6)
 * - Multi-glyph / class sequence ligatures (`GSUB` Type 4 unrolled & longest-first, Type 2 multiple, Type 3 alternate)
 * - Pair (`GPOS` Type 2) and multi-glyph / contextual kerning (`GPOS` Type 7/8) plus single shifts (`GPOS` Type 1)
 * - `RightToLeft` flag and `GSUB` Type 8 reverse chaining when RTL
 * - Vertical metrics (`vhea`/`vmtx`) when `TTB` or vertical alternates exist
 * - Canonical lookup ordering + Adobe `.fea` source + optional raw `.fea` append/override
 */
object OpenTypeCompiler {

    const val FLAG_RIGHT_TO_LEFT = 0x0001
    const val FLAG_IGNORE_BASE_GLYPHS = 0x0002
    const val FLAG_IGNORE_LIGATURES = 0x0004
    const val FLAG_IGNORE_MARKS = 0x0008
    const val FLAG_USE_MARK_FILTERING_SET = 0x0010

    const val GDEF_BASE = 1
    const val GDEF_LIGATURE = 2
    const val GDEF_MARK = 3
    const val GDEF_COMPONENT = 4

    const val VAL_X_PLACEMENT = 0x0001
    const val VAL_Y_PLACEMENT = 0x0002
    const val VAL_X_ADVANCE = 0x0004
    const val VAL_Y_ADVANCE = 0x0008

    private val CANONICAL_GSUB_ORDER = buildList {
        add("ccmp")
        add("locl")
        add("rvrn")
        addAll(listOf("init", "medi", "fina", "isol", "med2", "fin2", "fin3"))
        addAll(listOf("calt", "rclt"))
        addAll(listOf("liga", "rlig", "clig", "dlig"))
        for (i in 1..20) add("ss${i.toString().padStart(2, '0')}")
        for (i in 1..99) add("cv${i.toString().padStart(2, '0')}")
        addAll(listOf("vert", "vrt2"))
    }

    private val CANONICAL_GPOS_ORDER = listOf("curs", "mark", "mkmk", "kern", "vkrn", "dist")

    private val POSITIONAL_SUFFIXES = setOf("init", "medi", "fina", "isol", "med2", "fin2", "fin3")
    private val JOINING_SCRIPT_TYPES = setOf("abjad", "arabic", "syriac", "joining")
    private val MARK_AWARE_EXEMPT_FEATURES = setOf("mark", "mkmk", "curs")

    fun canonicalGlyphNameForCodePoint(cp: Int): String {
        val hex = cp.coerceIn(0, 0x10FFFF).toString(16).uppercase()
        return if (cp <= 0xFFFF) "uni${hex.padStart(4, '0')}" else "u${hex.padStart(6, '0')}"
    }

    fun sanitizeGlyphName(raw: String, fallback: String): String {
        if (raw == ".notdef") return ".notdef"
        val cleaned = raw.trim()
            .replace(' ', '_')
            .replace(Regex("[^A-Za-z0-9._]"), "_")
            .trim('_')
        val candidate = if (cleaned.isEmpty()) fallback else cleaned
        if (candidate.isEmpty()) return "glyph"
        val validStart = if (candidate[0].isDigit() || candidate[0] == '.') "g_$candidate" else candidate
        return validStart.take(63)
    }

    private fun uniqueName(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var i = 1
        while (true) {
            val suffix = ".$i"
            val cand = base.take(63 - suffix.length) + suffix
            if (used.add(cand)) return cand
            i++
        }
    }

    private fun isLatinOrPua(cp: Int): Boolean =
        cp in 0x0000..0x024F ||
            cp in 0x1E00..0x1EFF ||
            cp in 0x2C60..0x2C7F ||
            cp in 0xA720..0xA7FF ||
            cp in 0xAB30..0xAB6F ||
            cp in 0xE000..0xF8FF ||
            cp in 0xF0000..0xFFFFD ||
            cp in 0x100000..0x10FFFD ||
            cp in 0x10780..0x107BF ||
            cp in 0x1DF00..0x1DFFF

    private fun isJoiningScriptCodePoint(cp: Int): Boolean =
        cp in 0x0600..0x06FF || // Arabic
            cp in 0x0700..0x074F || // Syriac
            cp in 0x0750..0x077F || // Arabic Supplement
            cp in 0x07C0..0x07FF || // N'Ko
            cp in 0x0840..0x085F || // Mandaic
            cp in 0x0870..0x08FF || // Arabic Extended-A/B
            cp in 0x1800..0x18AF    // Mongolian

    private data class LookupDraft(
        val table: String,
        val feature: String,
        val script: String = "DFLT",
        val language: String? = null,
        val lookupType: Int,
        var lookupFlag: Int = 0,
        var markFilteringSet: Int? = null,
        val subtables: List<JsonObject>,
        val feaLines: List<String>,
        val ruleCount: Int
    )

    private data class ValueDelta(
        val xPlace: Int = 0,
        val yPlace: Int = 0,
        val xAdv: Int = 0,
        val yAdv: Int = 0
    ) {
        val valueFormat: Int
            get() {
                var f = 0
                if (xPlace != 0) f = f or VAL_X_PLACEMENT
                if (yPlace != 0) f = f or VAL_Y_PLACEMENT
                if (xAdv != 0) f = f or VAL_X_ADVANCE
                if (yAdv != 0) f = f or VAL_Y_ADVANCE
                return f
            }
        val isZero: Boolean get() = valueFormat == 0

        fun toJson(format: Int = valueFormat): JsonObject = buildJsonObject {
            if (format and VAL_X_PLACEMENT != 0) put("xPlacement", xPlace)
            if (format and VAL_Y_PLACEMENT != 0) put("yPlacement", yPlace)
            if (format and VAL_X_ADVANCE != 0) put("xAdvance", xAdv)
            if (format and VAL_Y_ADVANCE != 0) put("yAdvance", yAdv)
        }
    }

    fun compile(project: GlyphrProject, format: String = "ttf"): CompiledOpenType {
        val font = project.settings.font
        val upm = font.upm.coerceIn(16, 16384)
        val defaultAdvance = font.resolvedDefaultAdvanceWidth()
        val isRtl = project.neography.writingDirection == WritingDirection.RTL
        val isTtb = project.neography.writingDirection == WritingDirection.TTB
        val diagnostics = mutableListOf<CompilerDiagnostic>()

        // -------------------------------------------------------------------
        // 1. Build sanitized glyph inventory (.notdef ALWAYS at index 0)
        // -------------------------------------------------------------------
        val glyphs = mutableListOf<CompiledGlyph>()
        val usedNames = mutableSetOf(".notdef")
        val nameToGid = linkedMapOf<String, Int>()
        val cpToGid = linkedMapOf<Int, Int>()
        val cpToName = linkedMapOf<Int, String>()
        val itemIdToGid = linkedMapOf<String, Int>()
        val itemIdToName = linkedMapOf<String, String>()
        val ligComponentCountByGid = linkedMapOf<Int, Int>()
        val gdefClassByGid = linkedMapOf<Int, Int>()

        fun addGlyph(
            sourceItemId: String?,
            glyphData: GlyphData?,
            preferredName: String,
            unicode: Int?,
            fallbackAdvance: Double = defaultAdvance
        ): CompiledGlyph {
            val logicalAdv = glyphData?.advanceWidth ?: fallbackAdvance
            val roundedAdv = logicalAdv.roundToInt()
            val hmtxAdv: Int
            val negDelta: Int
            if (roundedAdv < 0) {
                hmtxAdv = 0
                negDelta = roundedAdv.coerceIn(-32768, -1)
            } else {
                hmtxAdv = roundedAdv.coerceIn(0, 65535)
                negDelta = 0
            }
            val finalName = if (preferredName == ".notdef" && glyphs.isEmpty()) {
                ".notdef"
            } else {
                uniqueName(sanitizeGlyphName(preferredName, "gid_${glyphs.size}"), usedNames)
            }
            val gid = glyphs.size
            val g = CompiledGlyph(
                id = gid,
                sourceItemId = sourceItemId,
                glyphData = glyphData,
                name = finalName,
                unicode = unicode,
                logicalAdvanceWidth = logicalAdv,
                hmtxAdvanceWidth = hmtxAdv,
                negativeAdvanceDelta = negDelta,
                advanceHeight = glyphData?.advanceHeight?.roundToInt()?.coerceIn(0, 65535),
                topSideBearing = glyphData?.topSideBearing?.roundToInt()?.coerceIn(-32768, 32767)
            )
            glyphs += g
            nameToGid[finalName] = gid
            if (unicode != null && unicode > 0 && unicode !in cpToGid) {
                cpToGid[unicode] = gid
                cpToName[unicode] = finalName
            }
            if (sourceItemId != null && sourceItemId !in itemIdToGid) {
                itemIdToGid[sourceItemId] = gid
                itemIdToName[sourceItemId] = finalName
            }
            return g
        }

        // Index 0: .notdef
        val notdef = project.glyphs["glyph-0x0"]
        addGlyph(notdef?.id, notdef, ".notdef", 0, fallbackAdvance = defaultAdvance)

        // Encoded base glyphs
        project.glyphs.values.sortedBy { it.codePoint ?: Int.MAX_VALUE }.forEach { g ->
            val cp = g.codePoint ?: return@forEach
            if (cp == 0 || cp in cpToGid) return@forEach
            if (g.shapes.isEmpty() && !project.settings.app.exportUneditedItems) return@forEach
            val prefName = if (g.name.isNotBlank() && g.name != ".notdef") {
                sanitizeGlyphName(g.name, canonicalGlyphNameForCodePoint(cp))
            } else {
                canonicalGlyphNameForCodePoint(cp)
            }
            val cg = addGlyph(g.id, g, prefName, cp)
            gdefClassByGid[cg.id] = GDEF_BASE
        }

        fun ensureCodePoint(cp: Int): CompiledGlyph {
            cpToGid[cp]?.let { return glyphs[it] }
            val pref = canonicalGlyphNameForCodePoint(cp)
            val cg = addGlyph(null, null, pref, cp, fallbackAdvance = defaultAdvance)
            gdefClassByGid[cg.id] = GDEF_BASE
            return cg
        }

        // Unencoded components (which may carry semantic suffixes like .init, .alt, .ss01, .vert, or a_b_c ligatures)
        val rawAliasToGid = mutableMapOf<String, Int>()
        project.components.values.forEach { comp ->
            val rawName = comp.name.trim()
            val pref = sanitizeGlyphName(rawName, comp.id)
            val cg = addGlyph(comp.id, comp, pref, null, fallbackAdvance = comp.advanceWidth)
            if (rawName.isNotEmpty()) rawAliasToGid[rawName] = cg.id
        }

        // Map friendly codepoint lookup: check raw name aliases first, then canonical uniXXXX
        val rawBaseNameToCp = mutableMapOf<String, Int>()
        for (g in glyphs) {
            val cp = g.unicode ?: continue
            if (cp <= 0) continue
            rawBaseNameToCp[g.name] = cp
            rawBaseNameToCp[canonicalGlyphNameForCodePoint(cp)] = cp
            if (cp in 0x21..0x7E) rawBaseNameToCp[cp.toChar().toString()] = cp
        }

        fun resolveBaseGlyphName(rawBase: String): String? {
            if (rawBase in nameToGid) return rawBase
            val cp = rawBaseNameToCp[rawBase]
                ?: if (rawBase.length == 1) rawBase.codePointAt(0) else null
            return if (cp != null) cpToName[cp] else null
        }

        // -------------------------------------------------------------------
        // 2. Evaluate Class Algebra DSL (cycle detection + empty-set skipping)
        // -------------------------------------------------------------------
        val staticClasses = project.neography.classes
        val classExprs = project.neography.classExpressions
        val preExistingNames = nameToGid.keys.toSet()

        // Allow .suffix lookups by either the glyph's actual name or uniXXXX.suffix
        val classResult = RulePattern.evaluateClassDefinitions(
            staticClasses = staticClasses,
            classExpressions = classExprs,
            existingGlyphNames = preExistingNames,
            codePointToGlyphName = { cp -> cpToName[cp] ?: ensureCodePoint(cp).name },
            glyphNameToCodePoint = { nm -> glyphs.getOrNull(nameToGid[nm] ?: -1)?.unicode },
            universeGlyphNames = glyphs.filter { (it.unicode ?: 0) > 0 }.map { it.name }
        )
        classResult.warnings.forEach { msg ->
            diagnostics += CompilerDiagnostic(
                severity = DiagnosticSeverity.WARNING,
                code = when {
                    msg.startsWith("Cyclic") -> "CLASS_CYCLE"
                    msg.contains("removed operator '|'") -> "REMOVED_PIPE_OPERATOR"
                    msg.contains("empty") -> "EMPTY_CLASS"
                    else -> "CLASS_WARNING"
                },
                message = msg
            )
        }
        val resolvedGlyphClasses = classResult.resolvedGlyphNames
        val resolvedCpClasses = classResult.resolvedCodePoints
        val universeCps = (glyphs.mapNotNull { it.unicode }.filter { it > 0 } + resolvedCpClasses.values.flatten()).distinct()
        val universeNames = glyphs.filter { (it.unicode ?: 0) > 0 }.map { it.name }.distinct()

        // -------------------------------------------------------------------
        // 3. Register ligature, positional, and contextual item glyphs
        // -------------------------------------------------------------------
        val ligatureEntries = mutableListOf<Triple<GlyphData, CompiledGlyph, List<List<String>>>>()
        if (project.settings.app.exportLigatures) {
            var ligIdx = 0
            project.ligatures.values.forEach { lig ->
                val slots = lig.effectiveGsubSlots
                // GSUB Type 2 (1-to-many multiple substitution)
                if (slots.size == 1 && lig.gsubOut.isNotEmpty()) {
                    if (RulePattern.containsPipeOperator(slots[0])) {
                        diagnostics += CompilerDiagnostic(
                            DiagnosticSeverity.WARNING,
                            "REMOVED_PIPE_OPERATOR",
                            "Multiple substitution ${lig.id} uses removed operator '|' and was skipped."
                        )
                        return@forEach
                    }
                    val srcNames = RulePattern.expandSlotToGlyphNames(
                        slots[0], resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames
                    )
                    if (srcNames.isNotEmpty()) {
                        val cg = addGlyph(lig.id, lig, lig.name.ifBlank { "lig.mult.${++ligIdx}" }, null, lig.advanceWidth)
                        ligatureEntries += Triple(lig, cg, listOf(srcNames))
                    }
                    return@forEach
                }
                if (slots.size < 2) return@forEach
                // Check for removed '|' operator
                if (slots.any(RulePattern::containsPipeOperator) || RulePattern.containsPipeOperator(lig.gsubExclude)) {
                    diagnostics += CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "REMOVED_PIPE_OPERATOR",
                        "Ligature ${lig.id} uses removed operator '|' and was skipped."
                    )
                    return@forEach
                }
                val nameCombos = RulePattern.expandSequenceCombosToNames(
                    slots = slots,
                    glyphClasses = resolvedGlyphClasses,
                    existingGlyphNames = nameToGid.keys,
                    codePointToGlyphName = { cp -> cpToName[cp] ?: ensureCodePoint(cp).name },
                    maxCombos = 512,
                    universeGlyphNames = universeNames
                ).filter { seqNames ->
                    if (lig.gsubExclude.isBlank()) return@filter true
                    val seqCps = seqNames.mapNotNull { nm -> glyphs.getOrNull(nameToGid[nm] ?: -1)?.unicode }
                    seqCps.size != seqNames.size || !RulePattern.matchesSequenceExclusion(lig.gsubExclude, seqCps, resolvedCpClasses)
                }
                if (nameCombos.isEmpty()) {
                    diagnostics += CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "EMPTY_LIGATURE",
                        "Ligature ${lig.id} expanded to zero matching glyph sequences and was skipped."
                    )
                    return@forEach
                }
                val prefName = if (lig.name.isNotBlank()) {
                    lig.name
                } else if (lig.gsubPattern.any(RulePattern::isComplex) || lig.gsubExclude.isNotBlank()) {
                    "lig.pat.${++ligIdx}"
                } else {
                    "lig." + nameCombos.first().joinToString("_") {
                        it.removePrefix("uni").removePrefix("u")
                    }
                }
                val cg = addGlyph(lig.id, lig, prefName, null, lig.advanceWidth)
                gdefClassByGid[cg.id] = GDEF_LIGATURE
                ligComponentCountByGid[cg.id] = nameCombos.maxOf { it.size }
                // Ensure component glyphs exist
                nameCombos.flatten().distinct().forEach { nm ->
                    if (nm !in nameToGid) {
                        val cp = rawBaseNameToCp[nm]
                        if (cp != null) ensureCodePoint(cp)
                    }
                }
                ligatureEntries += Triple(lig, cg, nameCombos)
            }
        }

        val posEntries = mutableListOf<Triple<String, Int, CompiledGlyph>>() // (tag, baseCp, posGlyph)
        if (project.settings.app.exportPositionalAlternatives) {
            project.positionalAlternatives.values.forEach { pos ->
                val data = pos.positional ?: return@forEach
                if (data.target <= 0) return@forEach
                val baseCg = ensureCodePoint(data.target)
                val tag = normalizePositionalTag(data.position)
                val prefName = pos.name.ifBlank { "${baseCg.name}.$tag" }
                val cg = addGlyph(pos.id, pos, prefName, null, pos.advanceWidth)
                gdefClassByGid[cg.id] = GDEF_BASE
                posEntries += Triple(tag, data.target, cg)
            }
        }

        val caltEntries = mutableListOf<Pair<GlyphData, CompiledGlyph>>()
        if (project.settings.app.exportContextualAlternatives) {
            val order = project.neography.caltOrder
            val sortedCalts = project.contextualAlternatives.values.sortedBy {
                val i = order.indexOf(it.id)
                if (i == -1) Int.MAX_VALUE else i
            }
            sortedCalts.forEachIndexed { cIdx, calt ->
                val data = calt.contextual ?: return@forEachIndexed
                if (RulePattern.containsPipeOperator(data.effectiveTargetSlot) ||
                    data.effectiveBacktrackSlots.any(RulePattern::containsPipeOperator) ||
                    data.effectiveLookaheadSlots.any(RulePattern::containsPipeOperator) ||
                    RulePattern.containsPipeOperator(data.exclude) ||
                    RulePattern.containsPipeOperator(data.excludeBacktrack) ||
                    RulePattern.containsPipeOperator(data.excludeLookahead)
                ) {
                    diagnostics += CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "REMOVED_PIPE_OPERATOR",
                        "Contextual rule ${calt.id} uses removed operator '|' and was skipped."
                    )
                    return@forEachIndexed
                }
                val prefName = calt.name.ifBlank {
                    val t = data.target
                    if (t > 0 && data.backtrackPattern.isEmpty() && data.lookaheadPattern.isEmpty()) {
                        "calt.${canonicalGlyphNameForCodePoint(t)}.${cIdx + 1}"
                    } else {
                        "calt.rule.${cIdx + 1}"
                    }
                }
                val cg = addGlyph(calt.id, calt, prefName, null, calt.advanceWidth)
                gdefClassByGid[cg.id] = GDEF_BASE
                caltEntries += calt to cg
            }
        }

        // -------------------------------------------------------------------
        // 4. Resolve Canvas Anchors -> GDEF classes & mark attachment groups
        // -------------------------------------------------------------------
        val anchorsByGid = linkedMapOf<Int, MutableList<GlyphAnchorData>>()
        for ((itemId, anchorList) in project.neography.anchors) {
            if (anchorList.isEmpty()) continue
            val gid = itemIdToGid[itemId] ?: run {
                val cp = if (itemId.startsWith("glyph-")) itemId.removePrefix("glyph-").let {
                    com.glyphrstudio.mobile.core.model.parseCodePointToken(it)
                } else null
                if (cp != null) cpToGid[cp] else nameToGid[itemId]
            } ?: continue
            anchorsByGid.getOrPut(gid) { mutableListOf() }.addAll(anchorList)
        }

        val markAnchorNames = sortedSetOf<String>()
        val markGids = sortedSetOf<Int>()
        val markAttachClassByGid = linkedMapOf<Int, Int>() // gid -> 1..N
        val markFilteringGidsByClass = linkedMapOf<String, MutableSet<Int>>()

        for ((gid, list) in anchorsByGid) {
            val hasMark = list.any { it.resolvedKind == "mark" || it.name.startsWith("_") }
            val hasEntryExit = list.any {
                it.resolvedKind == "entry" || it.resolvedKind == "exit" ||
                    it.name.equals("entry", ignoreCase = true) || it.name.equals("exit", ignoreCase = true)
            }
            if (hasMark) {
                markGids += gid
                gdefClassByGid[gid] = GDEF_MARK
                val primaryAnchor = list.first { it.resolvedKind == "mark" || it.name.startsWith("_") }
                val baseAnchorName = primaryAnchor.name.removePrefix("_").lowercase().ifBlank { "top" }
                markAnchorNames += baseAnchorName
                markFilteringGidsByClass.getOrPut(baseAnchorName) { sortedSetOf() }.add(gid)
            } else if (hasEntryExit && gdefClassByGid[gid] != GDEF_LIGATURE) {
                gdefClassByGid[gid] = GDEF_BASE
            }
        }
        val markClassIndexByName = markAnchorNames.withIndex().associate { (i, nm) -> nm to i }
        for ((anchorName, gidSet) in markFilteringGidsByClass) {
            val cls = (markClassIndexByName[anchorName] ?: 0) + 1 // GDEF MarkAttachClass starts at 1
            for (gid in gidSet) markAttachClassByGid[gid] = cls
        }

        // -------------------------------------------------------------------
        // 5. Auto-detect semantic suffixes on unencoded component glyphs
        // -------------------------------------------------------------------
        val autoPosByTag = linkedMapOf<String, MutableList<Pair<Int, Int>>>() // tag -> (baseGid, subGid)
        val autoPuaPositional = mutableListOf<Triple<String, Int, Int>>() // (tag, baseGid, subGid)
        val autoAlternatesByFeature = linkedMapOf<String, MutableList<Pair<Int, Int>>>() // ssXX/cvXX -> (baseGid, subGid)
        val autoAltMulti = linkedMapOf<Int, MutableList<Int>>() // baseGid -> [.alt1, .alt2, ...]
        val autoLoclByLang = linkedMapOf<String, MutableList<Pair<Int, Int>>>() // langTag -> (baseGid, subGid)
        val autoLigaByCompSeq = mutableListOf<Pair<List<Int>, Int>>() // ([g1, g2, ...], ligGid)
        val autoVertByFeature = linkedMapOf<String, MutableList<Pair<Int, Int>>>() // vert/vrt2 -> (baseGid, subGid)
        val referencedAsRuleGlyph = mutableSetOf<Int>()

        for (cg in glyphs) {
            if (cg.id == 0 || cg.unicode != null || cg.sourceItemId == null || !cg.sourceItemId.startsWith("comp-")) continue
            val nm = cg.name
            val dotIdx = nm.indexOf('.')
            if (dotIdx > 0 && dotIdx < nm.lastIndex) {
                val basePart = nm.substring(0, dotIdx)
                val suffix = nm.substring(dotIdx + 1)
                val baseName = resolveBaseGlyphName(basePart)
                val baseGid = baseName?.let { nameToGid[it] }
                if (baseGid != null) {
                    val baseCp = glyphs[baseGid].unicode
                    val sufLow = suffix.lowercase()
                    when {
                        sufLow in POSITIONAL_SUFFIXES -> {
                            referencedAsRuleGlyph += cg.id
                            val forceJoining = baseCp != null && isJoiningScriptCodePoint(baseCp)
                            if (baseCp != null && isLatinOrPua(baseCp) && !forceJoining) {
                                autoPuaPositional += Triple(sufLow, baseGid, cg.id)
                            } else if (project.neography.scriptType.lowercase() in JOINING_SCRIPT_TYPES && (baseCp == null || !isLatinOrPua(baseCp))) {
                                autoPosByTag.getOrPut(sufLow) { mutableListOf() }.add(baseGid to cg.id)
                            } else {
                                autoPuaPositional += Triple(sufLow, baseGid, cg.id)
                            }
                        }
                        sufLow == "alt" || sufLow.matches(Regex("alt\\d+")) -> {
                            referencedAsRuleGlyph += cg.id
                            autoAltMulti.getOrPut(baseGid) { mutableListOf() }.add(cg.id)
                        }
                        sufLow.matches(Regex("ss(0[1-9]|1[0-9]|20)")) -> {
                            referencedAsRuleGlyph += cg.id
                            autoAlternatesByFeature.getOrPut(sufLow) { mutableListOf() }.add(baseGid to cg.id)
                        }
                        sufLow.matches(Regex("cv(0[1-9]|[1-9][0-9])")) -> {
                            referencedAsRuleGlyph += cg.id
                            autoAlternatesByFeature.getOrPut(sufLow) { mutableListOf() }.add(baseGid to cg.id)
                        }
                        sufLow.startsWith("locl") && suffix.length >= 7 -> {
                            referencedAsRuleGlyph += cg.id
                            val lang = suffix.substring(4, 7).uppercase().padEnd(4, ' ')
                            autoLoclByLang.getOrPut(lang) { mutableListOf() }.add(baseGid to cg.id)
                        }
                        sufLow == "vert" || sufLow == "vrt2" -> {
                            referencedAsRuleGlyph += cg.id
                            autoVertByFeature.getOrPut(sufLow) { mutableListOf() }.add(baseGid to cg.id)
                        }
                    }
                    continue
                }
            }
            // Underscore ligature name detection: e.g. a_b_c or f_i
            if ('_' in nm && !nm.startsWith("_")) {
                val parts = nm.split('_').filter { it.isNotEmpty() }
                if (parts.size >= 2) {
                    val partGids = parts.mapNotNull { resolveBaseGlyphName(it)?.let(nameToGid::get) }
                    if (partGids.size == parts.size) {
                        referencedAsRuleGlyph += cg.id
                        gdefClassByGid[cg.id] = GDEF_LIGATURE
                        ligComponentCountByGid[cg.id] = partGids.size
                        autoLigaByCompSeq += partGids to cg.id
                    }
                }
            }
        }

        // Route explicit positionalAlternatives: joining script -> direct tag; non-joining/Latin/PUA -> calt/rclt!
        val scriptIsJoining = project.neography.scriptType.lowercase() in JOINING_SCRIPT_TYPES
        for ((tag, baseCp, posCg) in posEntries) {
            val baseGid = cpToGid[baseCp] ?: continue
            val isJoining = scriptIsJoining || isJoiningScriptCodePoint(baseCp)
            if (!isJoining) {
                autoPuaPositional += Triple(tag, baseGid, posCg.id)
            } else {
                autoPosByTag.getOrPut(tag) { mutableListOf() }.add(baseGid to posCg.id)
            }
        }

        // Classify remaining unencoded component glyphs as GDEF Component (class 4)
        for (cg in glyphs) {
            if (cg.id == 0 || cg.unicode != null) continue
            if (cg.id !in gdefClassByGid && cg.id !in referencedAsRuleGlyph) {
                gdefClassByGid[cg.id] = GDEF_COMPONENT
            }
        }

        // -------------------------------------------------------------------
        // 6. Build GSUB Lookups (helper lookups collected at tail for Type 5/6/7/8)
        // -------------------------------------------------------------------
        val gsubLookups = mutableListOf<LookupDraft>()
        val gsubHelperLookups = mutableListOf<JsonObject>() // unreferenced helper lookups appended at end
        val normalizedJoiningTypes = mutableMapOf<Int, JoiningType>()
        for ((k, v) in project.neography.joiningTypes) {
            parseCodePointToken(k.removePrefix("glyph-"))?.let { normalizedJoiningTypes[it] = v }
        }
        fun joinTypeForBaseGid(baseGid: Int): JoiningType {
            val cp = glyphs.getOrNull(baseGid)?.unicode ?: return JoiningType.DUAL
            return normalizedJoiningTypes[cp] ?: JoiningType.DUAL
        }
        val joinsBeforeSet = sortedSetOf<Int>()
        val joinsAfterSet = sortedSetOf<Int>()
        for ((tag, baseGid, subGid) in autoPuaPositional) {
            val jt = joinTypeForBaseGid(baseGid)
            if (jt == JoiningType.NON) continue
            // A preceding glyph connects into the current glyph if it joins forward (DUAL or LEFT).
            if ((jt == JoiningType.DUAL || jt == JoiningType.LEFT) && tag in setOf("init", "medi", "med2")) {
                joinsBeforeSet += baseGid
                joinsBeforeSet += subGid
            }
            // A following glyph connects back into the current glyph if it joins backward (DUAL or RIGHT).
            if ((jt == JoiningType.DUAL || jt == JoiningType.RIGHT) && tag in setOf("medi", "fina", "med2", "fin2", "fin3")) {
                joinsAfterSet += baseGid
                joinsAfterSet += subGid
            }
            if (jt == JoiningType.DUAL || jt == JoiningType.LEFT) joinsBeforeSet += baseGid
            if (jt == JoiningType.DUAL || jt == JoiningType.RIGHT) joinsAfterSet += baseGid
        }
        for ((_, pairs) in autoPosByTag) {
            for ((b, s) in pairs) {
                val jt = joinTypeForBaseGid(b)
                if (jt != JoiningType.NON) {
                    joinsBeforeSet += b; joinsBeforeSet += s
                    joinsAfterSet += b; joinsAfterSet += s
                }
            }
        }
        val baseGidsWithPos = (joinsBeforeSet + joinsAfterSet).distinct().sorted()
        val allJoiningBases = baseGidsWithPos
        val joinsBeforeGids = if (joinsBeforeSet.isNotEmpty()) joinsBeforeSet.toList() else allJoiningBases
        val joinsAfterGids = if (joinsAfterSet.isNotEmpty()) joinsAfterSet.toList() else allJoiningBases

        // 6a. Helper: SingleSubst (Type 1)
        fun makeSingleSubstSubtable(pairs: List<Pair<Int, Int>>): JsonObject? {
            val clean = pairs.distinctBy { it.first }.sortedBy { it.first }
            if (clean.isEmpty()) return null
            return buildJsonObject {
                put("format", 2)
                put("coverage", coverageJson(clean.map { it.first }))
                put("substituteGlyphIDs", buildJsonArray { clean.forEach { add(it.second) } })
            }
        }

        // Helper: LigatureSubst (Type 4) — strictly sorted LONGEST sequence first!
        fun makeLigatureSubtable(rules: List<Pair<List<Int>, Int>>): Pair<JsonObject?, List<String>> {
            val clean = rules.filter { it.first.size >= 2 }
                .distinctBy { it.first }
                .sortedWith(compareByDescending<Pair<List<Int>, Int>> { it.first.size }.thenBy { it.first.first() })
            if (clean.isEmpty()) return null to emptyList()

            val byFirst = sortedMapOf<Int, MutableList<Pair<List<Int>, Int>>>()
            for (r in clean) byFirst.getOrPut(r.first[0]) { mutableListOf() }.add(r)
            val firstGids = byFirst.keys.toList()
            val ligSets = buildJsonArray {
                for (first in firstGids) {
                    val items = byFirst[first]!!.sortedByDescending { it.first.size }
                    add(buildJsonArray {
                        for ((seq, ligGid) in items) {
                            add(buildJsonObject {
                                put("ligatureGlyph", ligGid)
                                put("componentCount", seq.size)
                                put("componentGlyphIDs", buildJsonArray {
                                    for (k in 1 until seq.size) add(seq[k])
                                })
                            })
                        }
                    })
                }
            }
            val subtable = buildJsonObject {
                put("format", 1)
                put("coverage", coverageJson(firstGids))
                put("ligatureSets", ligSets)
            }
            val feaLines = clean.map { (seq, ligGid) ->
                "sub ${seq.joinToString(" ") { glyphs[it].name }} by ${glyphs[ligGid].name};"
            }
            return subtable to feaLines
        }

        fun lookupUsesMarkGlyphs(gids: Collection<Int>): Boolean = gids.any { it in markGids }

        // Direct positional features (Arabic/Syriac/joining)
        for ((tag, pairs) in autoPosByTag) {
            val st = makeSingleSubstSubtable(pairs) ?: continue
            val allGids = pairs.flatMap { listOf(it.first, it.second) }
            val flag = if (lookupUsesMarkGlyphs(allGids)) 0 else FLAG_IGNORE_MARKS
            gsubLookups += LookupDraft(
                table = "GSUB",
                feature = tag,
                lookupType = 1,
                lookupFlag = flag,
                subtables = listOf(st),
                feaLines = pairs.sortedBy { it.first }.distinctBy { it.first }
                    .map { (f, t) -> "sub ${glyphs[f].name} by ${glyphs[t].name};" },
                ruleCount = pairs.distinctBy { it.first }.size
            )
        }

        // Auto-routed Latin/PUA positional forms -> calt / rclt (Chaining Contextual GSUB 6 or Reverse GSUB 8) with IgnoreMarks!
        if (autoPuaPositional.isNotEmpty() && allJoiningBases.isNotEmpty()) {
            val targetFeature = if (isRtl) "rclt" else "calt"
            val mediPairs = autoPuaPositional.filter { it.first == "medi" || it.first == "med2" }.map { it.second to it.third }
                .filter { joinTypeForBaseGid(it.first) == JoiningType.DUAL }
            val initPairs = autoPuaPositional.filter { it.first == "init" }.map { it.second to it.third }
                .filter { joinTypeForBaseGid(it.first) in setOf(JoiningType.DUAL, JoiningType.LEFT) }
            val finaPairs = autoPuaPositional.filter { it.first == "fina" || it.first == "fin2" || it.first == "fin3" }.map { it.second to it.third }
                .filter { joinTypeForBaseGid(it.first) in setOf(JoiningType.DUAL, JoiningType.RIGHT) }
            val isolPairs = autoPuaPositional.filter { it.first == "isol" }.map { it.second to it.third }

            val allGidsInvolved = autoPuaPositional.flatMap { listOf(it.second, it.third) }
            val flag = if (lookupUsesMarkGlyphs(allGidsInvolved)) 0 else FLAG_IGNORE_MARKS

            fun addChainedPos(tagName: String, pairs: List<Pair<Int, Int>>, useBack: Boolean, useAhead: Boolean) {
                if (pairs.isEmpty()) return
                val helperIdxOffset = gsubHelperLookups.size
                val clean = pairs.distinctBy { it.first }.sortedBy { it.first }
                if (isRtl && tagName == "init" && !useBack && useAhead) {
                    // Emit GSUB Type 8 (Reverse Chaining Contextual Single) for RTL backward lookahead!
                    val sub = buildJsonObject {
                        put("format", 1)
                        put("coverage", coverageJson(clean.map { it.first }))
                        put("backtrackCoverages", buildJsonArray {})
                        put("lookaheadCoverages", buildJsonArray { add(coverageJson(joinsAfterGids)) })
                        put("substituteGlyphIDs", buildJsonArray { clean.forEach { add(it.second) } })
                    }
                    gsubLookups += LookupDraft(
                        table = "GSUB",
                        feature = targetFeature,
                        lookupType = 8,
                        lookupFlag = flag,
                        subtables = listOf(sub),
                        feaLines = clean.map { (b, s) ->
                            "rsub ${glyphs[b].name}' @__joining by ${glyphs[s].name};"
                        },
                        ruleCount = clean.size
                    )
                    return
                }
                val singleSt = makeSingleSubstSubtable(clean) ?: return
                gsubHelperLookups += buildJsonObject {
                    put("lookupType", 1)
                    put("lookupFlag", flag)
                    put("subtables", buildJsonArray { add(singleSt) })
                }
                val chainedSub = buildJsonObject {
                    put("format", 3)
                    put("backtrackCoverages", buildJsonArray {
                        if (useBack) add(coverageJson(joinsBeforeGids))
                    })
                    put("inputCoverages", buildJsonArray {
                        add(coverageJson(clean.map { it.first }))
                    })
                    put("lookaheadCoverages", buildJsonArray {
                        if (useAhead) add(coverageJson(joinsAfterGids))
                    })
                    put("seqLookupRecords", buildJsonArray {
                        add(buildJsonObject {
                            put("sequenceIndex", 0)
                            // Sentinel encoded as negative index -(helperIdxOffset + 1); resolved after canonical sort!
                            put("lookupListIndex", -(helperIdxOffset + 1))
                        })
                    })
                }
                val feaLines = clean.map { (b, s) ->
                    val bStr = if (useBack) "@__joining " else ""
                    val aStr = if (useAhead) " @__joining" else ""
                    "sub $bStr${glyphs[b].name}'$aStr by ${glyphs[s].name};"
                }
                gsubLookups += LookupDraft(
                    table = "GSUB",
                    feature = targetFeature,
                    lookupType = 6,
                    lookupFlag = flag,
                    subtables = listOf(chainedSub),
                    feaLines = feaLines,
                    ruleCount = clean.size
                )
            }

            // Order matters: medi -> init -> fina -> isol
            addChainedPos("medi", mediPairs, useBack = true, useAhead = true)
            addChainedPos("init", initPairs, useBack = false, useAhead = true)
            addChainedPos("fina", finaPairs, useBack = true, useAhead = false)
            if (isolPairs.isNotEmpty()) {
                val cleanIsol = isolPairs.distinctBy { it.first }.sortedBy { it.first }
                val st = makeSingleSubstSubtable(cleanIsol)
                if (st != null) {
                    gsubLookups += LookupDraft(
                        table = "GSUB",
                        feature = targetFeature,
                        lookupType = 1,
                        lookupFlag = flag,
                        subtables = listOf(st),
                        feaLines = cleanIsol.map { (b, s) -> "sub ${glyphs[b].name} by ${glyphs[s].name};" },
                        ruleCount = cleanIsol.size
                    )
                }
            }
        }

        // Explicit contextual alternatives (GSUB Type 6 / Type 8)
        for ((calt, caltCg) in caltEntries) {
            val data = calt.contextual ?: continue
            val targetNames = RulePattern.expandSlotToGlyphNames(
                data.effectiveTargetSlot, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames
            ).filter { nm ->
                if (data.exclude.isBlank()) return@filter true
                val cp = glyphs.getOrNull(nameToGid[nm] ?: -1)?.unicode ?: return@filter true
                !RulePattern.matchesSequenceExclusion(data.exclude, listOf(cp), resolvedCpClasses)
            }
            if (targetNames.isEmpty()) {
                diagnostics += CompilerDiagnostic(DiagnosticSeverity.WARNING, "EMPTY_CALT", "Contextual rule ${calt.id} matched no target glyphs and was skipped.")
                continue
            }
            val bSlots = data.effectiveBacktrackSlots.map { slot ->
                RulePattern.expandSlotToGlyphNames(slot, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames)
            }.toMutableList()
            val lSlots = data.effectiveLookaheadSlots.map { slot ->
                RulePattern.expandSlotToGlyphNames(slot, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames)
            }.toMutableList()
            if (bSlots.isNotEmpty() && data.excludeBacktrack.isNotBlank()) {
                val singleB = RulePattern.splitExclusionBranches(data.excludeBacktrack).filter { it.size == 1 }
                if (singleB.isNotEmpty()) {
                    bSlots[bSlots.lastIndex] = bSlots.last().filter { nm ->
                        val cp = glyphs.getOrNull(nameToGid[nm] ?: -1)?.unicode ?: return@filter true
                        singleB.none { br -> RulePattern.matchesSlot(br[0], cp, resolvedCpClasses) }
                    }
                }
            }
            if (lSlots.isNotEmpty() && data.excludeLookahead.isNotBlank()) {
                val singleL = RulePattern.splitExclusionBranches(data.excludeLookahead).filter { it.size == 1 }
                if (singleL.isNotEmpty()) {
                    lSlots[0] = lSlots.first().filter { nm ->
                        val cp = glyphs.getOrNull(nameToGid[nm] ?: -1)?.unicode ?: return@filter true
                        singleL.none { br -> RulePattern.matchesSlot(br[0], cp, resolvedCpClasses) }
                    }
                }
            }
            if (bSlots.any { it.isEmpty() } || lSlots.any { it.isEmpty() }) {
                diagnostics += CompilerDiagnostic(DiagnosticSeverity.WARNING, "EMPTY_CONTEXT", "Contextual rule ${calt.id} has empty backtrack/lookahead and was skipped.")
                continue
            }
            val tGids = targetNames.mapNotNull(nameToGid::get).distinct().sorted()
            val bGidSlots = bSlots.map { s -> s.mapNotNull(nameToGid::get).distinct().sorted() }
            val lGidSlots = lSlots.map { s -> s.mapNotNull(nameToGid::get).distinct().sorted() }
            val allGids = tGids + bGidSlots.flatten() + lGidSlots.flatten() + listOf(caltCg.id)
            val flag = if (lookupUsesMarkGlyphs(allGids)) 0 else FLAG_IGNORE_MARKS
            val featureTag = if (isRtl && bGidSlots.isEmpty() && lGidSlots.isNotEmpty()) "rclt" else "calt"

            if (isRtl && bGidSlots.size <= 1 && lGidSlots.isNotEmpty()) {
                val revSub = buildJsonObject {
                    put("format", 1)
                    put("coverage", coverageJson(tGids))
                    put("backtrackCoverages", buildJsonArray {
                        bGidSlots.reversed().forEach { add(coverageJson(it)) }
                    })
                    put("lookaheadCoverages", buildJsonArray {
                        lGidSlots.forEach { add(coverageJson(it)) }
                    })
                    put("substituteGlyphIDs", buildJsonArray { tGids.forEach { add(caltCg.id) } })
                }
                gsubLookups += LookupDraft(
                    table = "GSUB",
                    feature = featureTag,
                    lookupType = 8,
                    lookupFlag = flag,
                    subtables = listOf(revSub),
                    feaLines = listOf("rsub ${targetNames.joinToString(" ")}' by ${caltCg.name};"),
                    ruleCount = tGids.size
                )
            } else {
                val helperOffset = gsubHelperLookups.size
                val singleSt = makeSingleSubstSubtable(tGids.map { it to caltCg.id }) ?: continue
                gsubHelperLookups += buildJsonObject {
                    put("lookupType", 1)
                    put("lookupFlag", flag)
                    put("subtables", buildJsonArray { add(singleSt) })
                }
                // In OpenType ChainingContext Format 3, backtrackCoverages is ordered nearest-first (reversed!)
                val sub = buildJsonObject {
                    put("format", 3)
                    put("backtrackCoverages", buildJsonArray {
                        bGidSlots.reversed().forEach { add(coverageJson(it)) }
                    })
                    put("inputCoverages", buildJsonArray { add(coverageJson(tGids)) })
                    put("lookaheadCoverages", buildJsonArray {
                        lGidSlots.forEach { add(coverageJson(it)) }
                    })
                    put("seqLookupRecords", buildJsonArray {
                        add(buildJsonObject {
                            put("sequenceIndex", 0)
                            put("lookupListIndex", -(helperOffset + 1))
                        })
                    })
                }
                val bFea = if (bGidSlots.isEmpty()) "" else bGidSlots.joinToString(" ") { "[${it.joinToString(" ") { g -> glyphs[g].name }}]" } + " "
                val lFea = if (lGidSlots.isEmpty()) "" else " " + lGidSlots.joinToString(" ") { "[${it.joinToString(" ") { g -> glyphs[g].name }}]" }
                val tFea = if (tGids.size == 1) glyphs[tGids[0]].name else "[${tGids.joinToString(" ") { glyphs[it].name }}]"
                gsubLookups += LookupDraft(
                    table = "GSUB",
                    feature = featureTag,
                    lookupType = 6,
                    lookupFlag = flag,
                    subtables = listOf(sub),
                    feaLines = listOf("sub $bFea$tFea'$lFea by ${caltCg.name};"),
                    ruleCount = tGids.size
                )
            }
        }

        // Explicit & auto-detected Ligatures (GSUB Type 4 sorted longest-first, Type 2 multiple)
        val ligaRulesByFeature = linkedMapOf<String, MutableList<Pair<List<Int>, Int>>>()
        val multRulesByFeature = linkedMapOf<String, MutableList<Pair<Int, List<Int>>>>()
        for ((lig, ligCg, combos) in ligatureEntries) {
            val feat = (project.neography.ligatureFeatures[lig.id] ?: "liga").lowercase()
            if (lig.effectiveGsubSlots.size == 1 && lig.gsubOut.isNotEmpty()) {
                val outGids = lig.gsubOut.mapNotNull { tok ->
                    nameToGid[tok]
                        ?: parseCodePointToken(tok)?.let { cp -> cpToGid[cp] ?: ensureCodePoint(cp).id }
                        ?: resolveBaseGlyphName(tok)?.let(nameToGid::get)
                }
                if (outGids.isEmpty()) {
                    diagnostics += CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "EMPTY_LIGATURE",
                        "Multiple substitution ${lig.id} output resolved to no glyphs and was skipped."
                    )
                } else {
                    for (srcName in combos[0]) {
                        val srcGid = nameToGid[srcName] ?: continue
                        multRulesByFeature.getOrPut(feat) { mutableListOf() }.add(srcGid to outGids)
                    }
                }
                continue
            }
            for (seqNames in combos) {
                val seqGids = seqNames.mapNotNull(nameToGid::get)
                if (seqGids.size >= 2 && seqGids.size == seqNames.size) {
                    ligaRulesByFeature.getOrPut(feat) { mutableListOf() }.add(seqGids to ligCg.id)
                }
            }
        }
        // Underscore auto-detected ligatures (a_b_c -> liga)
        for (entry in autoLigaByCompSeq) {
            ligaRulesByFeature.getOrPut("liga") { mutableListOf() }.add(entry)
        }

        for ((feat, rules) in multRulesByFeature) {
            val clean = rules.distinctBy { it.first }.sortedBy { it.first }
            val sub = buildJsonObject {
                put("format", 1)
                put("coverage", coverageJson(clean.map { it.first }))
                put("sequences", buildJsonArray {
                    clean.forEach { (_, outSeq) -> add(buildJsonArray { outSeq.forEach { add(it) } }) }
                })
            }
            val allGids = clean.flatMap { listOf(it.first) + it.second }
            gsubLookups += LookupDraft(
                table = "GSUB",
                feature = feat,
                lookupType = 2,
                lookupFlag = if (lookupUsesMarkGlyphs(allGids)) 0 else FLAG_IGNORE_MARKS,
                subtables = listOf(sub),
                feaLines = clean.map { (src, seq) ->
                    "sub ${glyphs[src].name} by ${seq.joinToString(" ") { glyphs[it].name }};"
                },
                ruleCount = clean.size
            )
        }

        for ((feat, rules) in ligaRulesByFeature) {
            val (sub, feaLines) = makeLigatureSubtable(rules)
            if (sub != null) {
                val allGids = rules.flatMap { it.first + it.second }
                gsubLookups += LookupDraft(
                    table = "GSUB",
                    feature = feat,
                    lookupType = 4,
                    lookupFlag = if (lookupUsesMarkGlyphs(allGids)) 0 else FLAG_IGNORE_MARKS,
                    subtables = listOf(sub),
                    feaLines = feaLines,
                    ruleCount = rules.distinctBy { it.first }.size
                )
            }
        }

        // Alternates: .alt (single -> ss01 Type 1; multiple -> ss01 Type 3 Alternate!)
        if (autoAltMulti.isNotEmpty()) {
            val multiEntries = autoAltMulti.entries.filter { it.value.size >= 2 }.sortedBy { it.key }
            val singleEntries = autoAltMulti.entries.filter { it.value.size == 1 }.map { it.key to it.value[0] }
            if (multiEntries.isNotEmpty()) {
                val sub = buildJsonObject {
                    put("format", 1)
                    put("coverage", coverageJson(multiEntries.map { it.key }))
                    put("alternateSets", buildJsonArray {
                        multiEntries.forEach { (_, alts) -> add(buildJsonArray { alts.forEach { add(it) } }) }
                    })
                }
                val altFlag = if (lookupUsesMarkGlyphs(multiEntries.flatMap { listOf(it.key) + it.value })) 0 else FLAG_IGNORE_MARKS
                gsubLookups += LookupDraft(
                    table = "GSUB",
                    feature = "ss01",
                    lookupType = 3,
                    lookupFlag = altFlag,
                    subtables = listOf(sub),
                    feaLines = multiEntries.map { (base, alts) ->
                        "sub ${glyphs[base].name} from [${alts.joinToString(" ") { glyphs[it].name }}];"
                    },
                    ruleCount = multiEntries.size
                )
            }
            if (singleEntries.isNotEmpty()) {
                autoAlternatesByFeature.getOrPut("ss01") { mutableListOf() }.addAll(singleEntries)
            }
        }

        // Stylistic sets (ss01..ss20) and character variants (cv01..cv99)
        for ((feat, pairs) in autoAlternatesByFeature) {
            val st = makeSingleSubstSubtable(pairs) ?: continue
            gsubLookups += LookupDraft(
                table = "GSUB",
                feature = feat,
                lookupType = 1,
                lookupFlag = 0,
                subtables = listOf(st),
                feaLines = pairs.sortedBy { it.first }.distinctBy { it.first }
                    .map { (f, t) -> "sub ${glyphs[f].name} by ${glyphs[t].name};" },
                ruleCount = pairs.distinctBy { it.first }.size
            )
        }

        // Locale forms (.loclXXX -> locl under language XXX)
        for ((langTag, pairs) in autoLoclByLang) {
            val st = makeSingleSubstSubtable(pairs) ?: continue
            gsubLookups += LookupDraft(
                table = "GSUB",
                feature = "locl",
                script = "latn",
                language = langTag,
                lookupType = 1,
                lookupFlag = 0,
                subtables = listOf(st),
                feaLines = listOf("language ${langTag.trim()};") +
                    pairs.sortedBy { it.first }.distinctBy { it.first }
                        .map { (f, t) -> "sub ${glyphs[f].name} by ${glyphs[t].name};" },
                ruleCount = pairs.distinctBy { it.first }.size
            )
        }

        // Vertical alternates (.vert / .vrt2)
        for ((feat, pairs) in autoVertByFeature) {
            val st = makeSingleSubstSubtable(pairs) ?: continue
            gsubLookups += LookupDraft(
                table = "GSUB",
                feature = feat,
                lookupType = 1,
                lookupFlag = 0,
                subtables = listOf(st),
                feaLines = pairs.sortedBy { it.first }.distinctBy { it.first }
                    .map { (f, t) -> "sub ${glyphs[f].name} by ${glyphs[t].name};" },
                ruleCount = pairs.distinctBy { it.first }.size
            )
        }

        // -------------------------------------------------------------------
        // 7. Build GPOS Lookups (curs, mark, mkmk, kern, vkrn, dist, neg advance!)
        // -------------------------------------------------------------------
        val gposLookups = mutableListOf<LookupDraft>()
        val gposHelperLookups = mutableListOf<JsonObject>()

        // 7a. Cursive attachment (GPOS Type 3 `curs`)
        val cursiveGids = anchorsByGid.entries.filter { (_, list) ->
            list.any { it.resolvedKind == "entry" || it.resolvedKind == "exit" }
        }.sortedBy { it.key }
        if (cursiveGids.isNotEmpty()) {
            val sub = buildJsonObject {
                put("format", 1)
                put("coverage", coverageJson(cursiveGids.map { it.key }))
                put("entryExitRecords", buildJsonArray {
                    for ((_, list) in cursiveGids) {
                        val entry = list.firstOrNull { it.resolvedKind == "entry" }
                        val exit = list.firstOrNull { it.resolvedKind == "exit" }
                        add(buildJsonObject {
                            if (entry != null) put("entryAnchor", anchorJson(entry.x.roundToInt(), entry.y.roundToInt()))
                            if (exit != null) put("exitAnchor", anchorJson(exit.x.roundToInt(), exit.y.roundToInt()))
                        })
                    }
                })
            }
            gposLookups += LookupDraft(
                table = "GPOS",
                feature = "curs",
                lookupType = 3,
                lookupFlag = (if (isRtl) FLAG_RIGHT_TO_LEFT else 0) or FLAG_IGNORE_MARKS,
                subtables = listOf(sub),
                feaLines = cursiveGids.map { (gid, list) ->
                    val e = list.firstOrNull { it.resolvedKind == "entry" }
                    val x = list.firstOrNull { it.resolvedKind == "exit" }
                    val eStr = e?.let { "<anchor ${it.x.roundToInt()} ${it.y.roundToInt()}>" } ?: "<anchor NULL>"
                    val xStr = x?.let { "<anchor ${it.x.roundToInt()} ${it.y.roundToInt()}>" } ?: "<anchor NULL>"
                    "pos cursive ${glyphs[gid].name} $eStr $xStr;"
                },
                ruleCount = cursiveGids.size
            )
        }

        // 7b. Mark-to-Base (GPOS Type 4 `mark`), Mark-to-Ligature (GPOS Type 5 `mark`), Mark-to-Mark (GPOS Type 6 `mkmk`)
        if (markAnchorNames.isNotEmpty()) {
            val markClassCount = markAnchorNames.size
            val markEntries = markGids.mapNotNull { gid ->
                val ma = anchorsByGid[gid]?.firstOrNull { it.resolvedKind == "mark" || it.name.startsWith("_") } ?: return@mapNotNull null
                val clsName = ma.name.removePrefix("_").lowercase().ifBlank { "top" }
                val clsIdx = markClassIndexByName[clsName] ?: 0
                Triple(gid, clsIdx, ma)
            }.sortedBy { it.first }

            val baseEntries = anchorsByGid.entries.filter { (gid, list) ->
                gid !in markGids && gdefClassByGid[gid] != GDEF_LIGATURE &&
                    list.any { it.resolvedKind == "base" && !it.name.startsWith("_") }
            }.sortedBy { it.key }

            if (markEntries.isNotEmpty() && baseEntries.isNotEmpty()) {
                val sub = buildJsonObject {
                    put("format", 1)
                    put("markCoverage", coverageJson(markEntries.map { it.first }))
                    put("baseCoverage", coverageJson(baseEntries.map { it.key }))
                    put("markClassCount", markClassCount)
                    put("markArray", buildJsonArray {
                        markEntries.forEach { (_, clsIdx, ma) ->
                            add(buildJsonObject {
                                put("markClass", clsIdx)
                                put("markAnchor", anchorJson(ma.x.roundToInt(), ma.y.roundToInt()))
                            })
                        }
                    })
                    put("baseArray", buildJsonArray {
                        baseEntries.forEach { (_, list) ->
                            add(buildJsonArray {
                                for (clsName in markAnchorNames) {
                                    val ba = list.firstOrNull { it.name.equals(clsName, ignoreCase = true) }
                                    if (ba != null) add(anchorJson(ba.x.roundToInt(), ba.y.roundToInt()))
                                    else add(JsonPrimitive(null as String?))
                                }
                            })
                        }
                    })
                }
                gposLookups += LookupDraft(
                    table = "GPOS",
                    feature = "mark",
                    lookupType = 4,
                    lookupFlag = if (project.neography.useMarkFilteringSets) FLAG_USE_MARK_FILTERING_SET else 0,
                    markFilteringSet = if (project.neography.useMarkFilteringSets) 0 else null,
                    subtables = listOf(sub),
                    feaLines = baseEntries.map { (gid, list) ->
                        val firstA = list.first { it.resolvedKind == "base" && !it.name.startsWith("_") }
                        "pos base ${glyphs[gid].name} <anchor ${firstA.x.roundToInt()} ${firstA.y.roundToInt()}> mark @MARK_${firstA.name.lowercase()};"
                    },
                    ruleCount = baseEntries.size
                )
            }

            // GPOS Type 5 Mark-to-Ligature
            val ligBaseEntries = anchorsByGid.entries.filter { (gid, list) ->
                gdefClassByGid[gid] == GDEF_LIGATURE &&
                    list.any { it.resolvedKind == "base" && !it.name.startsWith("_") }
            }.sortedBy { it.key }
            if (markEntries.isNotEmpty() && ligBaseEntries.isNotEmpty()) {
                val sub = buildJsonObject {
                    put("format", 1)
                    put("markCoverage", coverageJson(markEntries.map { it.first }))
                    put("ligatureCoverage", coverageJson(ligBaseEntries.map { it.key }))
                    put("markClassCount", markClassCount)
                    put("markArray", buildJsonArray {
                        markEntries.forEach { (_, clsIdx, ma) ->
                            add(buildJsonObject {
                                put("markClass", clsIdx)
                                put("markAnchor", anchorJson(ma.x.roundToInt(), ma.y.roundToInt()))
                            })
                        }
                    })
                    put("ligatureArray", buildJsonArray {
                        ligBaseEntries.forEach { (gid, list) ->
                            val compCount = (ligComponentCountByGid[gid] ?: 2).coerceAtLeast(2)
                            add(buildJsonArray {
                                for (cIdx in 0 until compCount) {
                                    add(buildJsonArray {
                                        for (clsName in markAnchorNames) {
                                            val ba = list.firstOrNull {
                                                it.name.equals("${clsName}_${cIdx + 1}", ignoreCase = true) ||
                                                    (cIdx == 0 && it.name.equals(clsName, ignoreCase = true))
                                            }
                                            if (ba != null) add(anchorJson(ba.x.roundToInt(), ba.y.roundToInt()))
                                            else add(JsonPrimitive(null as String?))
                                        }
                                    })
                                }
                            })
                        }
                    })
                }
                gposLookups += LookupDraft(
                    table = "GPOS",
                    feature = "mark",
                    lookupType = 5,
                    lookupFlag = 0,
                    subtables = listOf(sub),
                    feaLines = ligBaseEntries.map { (gid, _) -> "pos ligature ${glyphs[gid].name} ...;" },
                    ruleCount = ligBaseEntries.size
                )
            }

            // GPOS Type 6 Mark-to-Mark (mkmk): marks carrying base anchor too
            val mark2Entries = anchorsByGid.entries.filter { (gid, list) ->
                gid in markGids && list.any { it.resolvedKind == "base" && !it.name.startsWith("_") }
            }.sortedBy { it.key }
            if (markEntries.isNotEmpty() && mark2Entries.isNotEmpty()) {
                val sub = buildJsonObject {
                    put("format", 1)
                    put("mark1Coverage", coverageJson(markEntries.map { it.first }))
                    put("mark2Coverage", coverageJson(mark2Entries.map { it.key }))
                    put("markClassCount", markClassCount)
                    put("mark1Array", buildJsonArray {
                        markEntries.forEach { (_, clsIdx, ma) ->
                            add(buildJsonObject {
                                put("markClass", clsIdx)
                                put("markAnchor", anchorJson(ma.x.roundToInt(), ma.y.roundToInt()))
                            })
                        }
                    })
                    put("mark2Array", buildJsonArray {
                        mark2Entries.forEach { (_, list) ->
                            add(buildJsonArray {
                                for (clsName in markAnchorNames) {
                                    val ba = list.firstOrNull { it.name.equals(clsName, ignoreCase = true) }
                                    if (ba != null) add(anchorJson(ba.x.roundToInt(), ba.y.roundToInt()))
                                    else add(JsonPrimitive(null as String?))
                                }
                            })
                        }
                    })
                }
                gposLookups += LookupDraft(
                    table = "GPOS",
                    feature = "mkmk",
                    lookupType = 6,
                    lookupFlag = 0,
                    subtables = listOf(sub),
                    feaLines = mark2Entries.map { (gid, list) ->
                        val ba = list.first { it.resolvedKind == "base" && !it.name.startsWith("_") }
                        "pos mark ${glyphs[gid].name} <anchor ${ba.x.roundToInt()} ${ba.y.roundToInt()}> mark @MARK_${ba.name.lowercase()};"
                    },
                    ruleCount = mark2Entries.size
                )
            }
        }

        // 7c. Negative advanceWidth -> GPOS Type 1 SinglePos in `dist` (avoids uint16 hmtx underflow!)
        val negAdvGlyphs = glyphs.filter { it.negativeAdvanceDelta < 0 }.sortedBy { it.id }
        if (negAdvGlyphs.isNotEmpty()) {
            val sub = buildJsonObject {
                put("format", 2)
                put("coverage", coverageJson(negAdvGlyphs.map { it.id }))
                put("valueFormat", VAL_X_ADVANCE)
                put("valueCount", negAdvGlyphs.size)
                put("valueRecords", buildJsonArray {
                    negAdvGlyphs.forEach { g ->
                        add(ValueDelta(xAdv = g.negativeAdvanceDelta).toJson(VAL_X_ADVANCE))
                    }
                })
            }
            gposLookups += LookupDraft(
                table = "GPOS",
                feature = "dist",
                lookupType = 1,
                lookupFlag = 0,
                subtables = listOf(sub),
                feaLines = negAdvGlyphs.map { g -> "pos ${g.name} <0 0 ${g.negativeAdvanceDelta} 0>;" },
                ruleCount = negAdvGlyphs.size
            )
        }

        // 7d. Kerning & Spacing/Shift rules -> GPOS Type 1 / Type 2 / Type 7 / Type 8
        if (project.settings.app.exportKerning) {
            val pairMapByFeature = linkedMapOf<String, LinkedHashMap<Pair<Int, Int>, ValueDelta>>()
            val singleMapByFeature = linkedMapOf<String, LinkedHashMap<Int, ValueDelta>>()

            for ((kId, kg) in project.kerning) {
                val feat = kg.featureTag.lowercase().takeIf { it in setOf("kern", "vkrn", "dist") } ?: "kern"
                val isVkrn = feat == "vkrn"
                val kVal = kg.value.roundToInt().coerceIn(-32768, 32767)
                val dx = kg.deltaX.roundToInt().coerceIn(-32768, 32767)
                val dy = kg.deltaY.roundToInt().coerceIn(-32768, 32767)
                val dAdv = (kg.deltaAdvance.roundToInt() + if (kg.sequence.size == 1) kVal else 0).coerceIn(-32768, 32767)

                val allTokens = kg.leftGroup + kg.rightGroup + kg.sequence + kg.backtrackPattern + kg.lookaheadPattern
                if (allTokens.any(RulePattern::containsPipeOperator)) {
                    diagnostics += CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "REMOVED_PIPE_OPERATOR",
                        "Spacing/kern rule $kId uses removed operator '|' and was skipped."
                    )
                    continue
                }

                // Multi-glyph (>2) sequence or contextual kerning -> GPOS Type 7 / Type 8!
                if (kg.isContextualOrSequence) {
                    val seqSlots = kg.effectiveSequenceSlots.ifEmpty { kg.sequence }
                    if (seqSlots.isEmpty()) continue
                    val inputGidSlots = seqSlots.map { slot ->
                        RulePattern.expandSlotToGlyphNames(
                            slot, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames
                        ).mapNotNull(nameToGid::get).distinct().sorted()
                    }
                    val backGidSlots = kg.backtrackPattern.map { slot ->
                        RulePattern.expandSlotToGlyphNames(
                            slot, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames
                        ).mapNotNull(nameToGid::get).distinct().sorted()
                    }
                    val aheadGidSlots = kg.lookaheadPattern.map { slot ->
                        RulePattern.expandSlotToGlyphNames(
                            slot, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames
                        ).mapNotNull(nameToGid::get).distinct().sorted()
                    }
                    if (inputGidSlots.any { it.isEmpty() } || backGidSlots.any { it.isEmpty() } || aheadGidSlots.any { it.isEmpty() }) {
                        diagnostics += CompilerDiagnostic(
                            DiagnosticSeverity.WARNING,
                            "EMPTY_KERN_RULE",
                            "Contextual kern rule $kId matched no glyphs and was skipped."
                        )
                        continue
                    }

                    val rawAdv = if (kg.sequence.size == 1) dAdv else (kVal + kg.deltaAdvance.roundToInt()).coerceIn(-32768, 32767)
                    val targetDelta = ValueDelta(
                        xPlace = dx,
                        yPlace = dy,
                        xAdv = if (isVkrn) 0 else rawAdv,
                        yAdv = if (isVkrn) rawAdv else 0
                    )
                    if (targetDelta.isZero) continue

                    // Apply adjustment to last glyph of sequence (or index 0 for single-glyph nudge)
                    val adjustIdx = if (inputGidSlots.size == 1) 0 else inputGidSlots.lastIndex - 1
                    val targetGids = inputGidSlots[adjustIdx].sorted()
                    val helperOffset = gposHelperLookups.size
                    val fmt = targetDelta.valueFormat
                    gposHelperLookups += buildJsonObject {
                        put("lookupType", 1)
                        put("lookupFlag", 0)
                        put("subtables", buildJsonArray {
                            add(buildJsonObject {
                                put("format", 1)
                                put("coverage", coverageJson(targetGids))
                                put("valueFormat", fmt)
                                put("valueRecord", targetDelta.toJson(fmt))
                            })
                        })
                    }

                    val hasContext = backGidSlots.isNotEmpty() || aheadGidSlots.isNotEmpty()
                    val ctxSub = if (hasContext) {
                        // GPOS Type 8 Chaining Contextual Positioning Format 3
                        buildJsonObject {
                            put("format", 3)
                            put("backtrackCoverages", buildJsonArray {
                                backGidSlots.reversed().forEach { add(coverageJson(it)) }
                            })
                            put("inputCoverages", buildJsonArray {
                                inputGidSlots.forEach { add(coverageJson(it)) }
                            })
                            put("lookaheadCoverages", buildJsonArray {
                                aheadGidSlots.forEach { add(coverageJson(it)) }
                            })
                            put("seqLookupRecords", buildJsonArray {
                                add(buildJsonObject {
                                    put("sequenceIndex", adjustIdx)
                                    put("lookupListIndex", -(helperOffset + 1))
                                })
                            })
                        }
                    } else {
                        // GPOS Type 7 Contextual Positioning Format 3
                        buildJsonObject {
                            put("format", 3)
                            put("coverages", buildJsonArray {
                                inputGidSlots.forEach { add(coverageJson(it)) }
                            })
                            put("seqLookupRecords", buildJsonArray {
                                add(buildJsonObject {
                                    put("sequenceIndex", adjustIdx)
                                    put("lookupListIndex", -(helperOffset + 1))
                                })
                            })
                        }
                    }
                    val seqFea = inputGidSlots.mapIndexed { idx, slot ->
                        val tok = if (slot.size == 1) glyphs[slot[0]].name else "[${slot.joinToString(" ") { glyphs[it].name }}]"
                        if (idx == adjustIdx) "$tok'" else tok
                    }.joinToString(" ")
                    val backFea = if (backGidSlots.isEmpty()) "" else backGidSlots.joinToString(" ") { "[${it.joinToString(" ") { g -> glyphs[g].name }}]" } + " "
                    val aheadFea = if (aheadGidSlots.isEmpty()) "" else " " + aheadGidSlots.joinToString(" ") { "[${it.joinToString(" ") { g -> glyphs[g].name }}]" }
                    gposLookups += LookupDraft(
                        table = "GPOS",
                        feature = feat,
                        lookupType = if (hasContext) 8 else 7,
                        lookupFlag = 0,
                        subtables = listOf(ctxSub),
                        feaLines = listOf("pos $backFea$seqFea$aheadFea <${targetDelta.xPlace} ${targetDelta.yPlace} ${targetDelta.xAdv} 0>;"),
                        ruleCount = 1
                    )
                    continue
                }

                // Standard 2-item pair -> GPOS Type 2 (PairPos)
                val leftSlots = if (kg.sequence.size == 2) listOf(kg.sequence[0]) else kg.leftGroup
                val rightSlots = if (kg.sequence.size == 2) listOf(kg.sequence[1]) else kg.rightGroup
                if (leftSlots.isEmpty() || rightSlots.isEmpty()) {
                    // Single-glyph positioning nudge fallback
                    if (kg.leftGroup.isNotEmpty() && (dx != 0 || dy != 0 || dAdv != 0)) {
                        val delta = ValueDelta(
                            xPlace = dx,
                            yPlace = dy,
                            xAdv = if (isVkrn) 0 else dAdv,
                            yAdv = if (isVkrn) dAdv else 0
                        )
                        val gids = kg.leftGroup.flatMap {
                            RulePattern.expandSlotToGlyphNames(it, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames)
                        }.mapNotNull(nameToGid::get).distinct()
                        val map = singleMapByFeature.getOrPut(feat) { linkedMapOf() }
                        gids.forEach { map[it] = delta }
                    }
                    continue
                }

                val pairRawAdv = (kVal + kg.deltaAdvance.roundToInt()).coerceIn(-32768, 32767)
                val pairDelta = ValueDelta(
                    xPlace = dx,
                    yPlace = dy,
                    xAdv = if (isVkrn) 0 else pairRawAdv,
                    yAdv = if (isVkrn) pairRawAdv else 0
                )
                if (pairDelta.isZero) continue
                val lGids = leftSlots.flatMap {
                    RulePattern.expandSlotToGlyphNames(it, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames)
                }.mapNotNull(nameToGid::get).distinct()
                val rGids = rightSlots.flatMap {
                    RulePattern.expandSlotToGlyphNames(it, resolvedGlyphClasses, nameToGid.keys, { cp -> cpToName[cp] ?: ensureCodePoint(cp).name }, universeNames)
                }.mapNotNull(nameToGid::get).distinct()
                val map = pairMapByFeature.getOrPut(feat) { linkedMapOf() }
                for (lg in lGids) {
                    for (rg in rGids) {
                        map[lg to rg] = pairDelta
                    }
                }
            }

            // Emit single adjustments
            for ((feat, singleMap) in singleMapByFeature) {
                val sorted = singleMap.entries.sortedBy { it.key }
                if (sorted.isEmpty()) continue
                var vf = 0
                sorted.forEach { vf = vf or it.value.valueFormat }
                val sub = buildJsonObject {
                    put("format", 2)
                    put("coverage", coverageJson(sorted.map { it.key }))
                    put("valueFormat", vf)
                    put("valueCount", sorted.size)
                    put("valueRecords", buildJsonArray { sorted.forEach { add(it.value.toJson(vf)) } })
                }
                gposLookups += LookupDraft(
                    table = "GPOS",
                    feature = feat,
                    lookupType = 1,
                    lookupFlag = 0,
                    subtables = listOf(sub),
                    feaLines = sorted.map { (g, d) -> "pos ${glyphs[g].name} <${d.xPlace} ${d.yPlace} ${d.xAdv} 0>;" },
                    ruleCount = sorted.size
                )
            }

            // Emit GPOS Type 2 PairPos Format 1
            for ((feat, pairMap) in pairMapByFeature) {
                if (pairMap.isEmpty()) continue
                var vf1 = 0
                pairMap.values.forEach { vf1 = vf1 or it.valueFormat }
                val byFirst = sortedMapOf<Int, MutableList<Pair<Int, ValueDelta>>>()
                for ((pair, delta) in pairMap) {
                    byFirst.getOrPut(pair.first) { mutableListOf() }.add(pair.second to delta)
                }
                val firstGids = byFirst.keys.toList()
                val pairSets = buildJsonArray {
                    for (first in firstGids) {
                        val records = byFirst[first]!!.sortedBy { it.first }
                        add(buildJsonArray {
                            for ((second, delta) in records) {
                                add(buildJsonObject {
                                    put("secondGlyph", second)
                                    put("value1", delta.toJson(vf1))
                                })
                            }
                        })
                    }
                }
                val sub = buildJsonObject {
                    put("format", 1)
                    put("coverage", coverageJson(firstGids))
                    put("valueFormat1", vf1)
                    put("valueFormat2", 0)
                    put("pairSets", pairSets)
                }
                gposLookups += LookupDraft(
                    table = "GPOS",
                    feature = feat,
                    lookupType = 2,
                    lookupFlag = 0,
                    subtables = listOf(sub),
                    feaLines = pairMap.entries.sortedWith(compareBy({ it.key.first }, { it.key.second }))
                        .map { (p, d) ->
                            if (d.xPlace == 0 && d.yPlace == 0) "pos ${glyphs[p.first].name} ${glyphs[p.second].name} ${d.xAdv};"
                            else "pos ${glyphs[p.first].name} ${glyphs[p.second].name} <${d.xPlace} ${d.yPlace} ${d.xAdv} 0>;"
                        },
                    ruleCount = pairMap.size
                )
            }
        }

        // -------------------------------------------------------------------
        // 8. Optional raw `.fea` fallback (append OR full override)
        // -------------------------------------------------------------------
        val rawFea = project.neography.rawFea.trim()
        val effectiveGsubDrafts = if (rawFea.isNotEmpty() && project.neography.rawFeaOverride) {
            gsubHelperLookups.clear()
            mutableListOf()
        } else {
            gsubLookups
        }
        val effectiveGposDrafts = if (rawFea.isNotEmpty() && project.neography.rawFeaOverride) {
            gposHelperLookups.clear()
            mutableListOf()
        } else {
            gposLookups
        }

        if (rawFea.isNotEmpty()) {
            parseRawFeaIntoDrafts(
                rawFea = rawFea,
                nameToGid = nameToGid,
                resolvedClasses = resolvedGlyphClasses,
                gsubDrafts = effectiveGsubDrafts,
                gposDrafts = effectiveGposDrafts,
                diagnostics = diagnostics
            )
        }

        // -------------------------------------------------------------------
        // 9. Canonical Lookup Ordering & Table Assembly (GSUB, GPOS, GDEF)
        // -------------------------------------------------------------------
        val sortedGsub = effectiveGsubDrafts.sortedBy {
            val i = CANONICAL_GSUB_ORDER.indexOf(it.feature)
            if (i == -1) 10_000 else i
        }
        val sortedGpos = effectiveGposDrafts.sortedBy {
            val i = CANONICAL_GPOS_ORDER.indexOf(it.feature)
            if (i == -1) 10_000 else i
        }

        // Resolve negative helper lookup indices now that canonical order is finalized
        val gsubHelperBase = sortedGsub.size
        val gposHelperBase = sortedGpos.size

        fun remapHelperIndices(sub: JsonObject, base: Int): JsonObject {
            val records = sub["seqLookupRecords"] as? JsonArray ?: return sub
            val patched = JsonArray(records.map { el ->
                val obj = el as? JsonObject ?: return@map el
                val idx = (obj["lookupListIndex"] as? JsonPrimitive)?.content?.toIntOrNull() ?: return@map el
                if (idx < 0) {
                    buildJsonObject {
                        for ((k, v) in obj) {
                            if (k == "lookupListIndex") put(k, base + (-idx - 1)) else put(k, v)
                        }
                    }
                } else obj
            })
            return buildJsonObject {
                for ((k, v) in sub) {
                    if (k == "seqLookupRecords") put(k, patched) else put(k, v)
                }
            }
        }

        val gsubTable = buildLayoutTableJson(
            majorVersion = 1,
            minorVersion = 0,
            drafts = sortedGsub.map { d -> d.copy(subtables = d.subtables.map { remapHelperIndices(it, gsubHelperBase) }) },
            extraLookups = gsubHelperLookups,
            isRtl = isRtl
        )
        val gposTable = buildLayoutTableJson(
            majorVersion = 1,
            minorVersion = 0,
            drafts = sortedGpos.map { d -> d.copy(subtables = d.subtables.map { remapHelperIndices(it, gposHelperBase) }) },
            extraLookups = gposHelperLookups,
            isRtl = isRtl
        )

        // -------------------------------------------------------------------
        // 10. Build GDEF Table (GlyphClassDef, LigCaretList, MarkAttachClassDef, MarkGlyphSetsDef)
        // -------------------------------------------------------------------
        val gdefTable = buildGdefJson(
            glyphs = glyphs,
            project = project,
            gdefClassByGid = gdefClassByGid,
            ligComponentCountByGid = ligComponentCountByGid,
            markAttachClassByGid = markAttachClassByGid,
            markFilteringGidsByClass = markFilteringGidsByClass,
            useMarkFilteringSets = project.neography.useMarkFilteringSets
        )

        val hasVertical = isTtb || autoVertByFeature.isNotEmpty() || glyphs.any { it.advanceHeight != null }
        val finalizedGlyphs = if (hasVertical) {
            glyphs.map { cg ->
                if (cg.advanceHeight != null && cg.topSideBearing != null) cg
                else {
                    val b = cg.glyphData?.let { BezierMath.glyphBounds(it, project) }
                    val yMax = b?.maxY?.roundToInt() ?: font.ascent
                    cg.copy(
                        advanceHeight = cg.advanceHeight ?: upm,
                        topSideBearing = cg.topSideBearing ?: (font.ascent - yMax)
                    )
                }
            }
        } else {
            glyphs
        }

        val lookupOrder = buildList {
            sortedGsub.forEach { d ->
                add(CompiledLookupInfo("GSUB", d.feature, d.lookupType, d.lookupFlag, d.markFilteringSet, d.ruleCount, d.language))
            }
            sortedGpos.forEach { d ->
                add(CompiledLookupInfo("GPOS", d.feature, d.lookupType, d.lookupFlag, d.markFilteringSet, d.ruleCount, d.language))
            }
        }

        // -------------------------------------------------------------------
        // 11. Emit clean Adobe `.fea` source (with rawFea appended or override)
        // -------------------------------------------------------------------
        val feaSource = if (rawFea.isNotEmpty() && project.neography.rawFeaOverride) {
            rawFea
        } else {
            buildFeaText(
                resolvedClasses = resolvedGlyphClasses,
                allJoiningBases = allJoiningBases.map { glyphs[it].name },
                markFilteringGidsByClass = markFilteringGidsByClass.mapValues { (_, s) -> s.map { glyphs[it].name } },
                gdefClassByGid = gdefClassByGid,
                glyphs = finalizedGlyphs,
                gsubDrafts = sortedGsub,
                gposDrafts = sortedGpos,
                rawFeaAppend = rawFea
            )
        }

        return CompiledOpenType(
            glyphs = finalizedGlyphs,
            resolvedClasses = resolvedGlyphClasses,
            gdef = gdefTable,
            gsub = gsubTable,
            gpos = gposTable,
            hasVertical = hasVertical,
            fea = feaSource,
            lookupOrder = lookupOrder,
            diagnostics = diagnostics
        )
    }

    private fun normalizePositionalTag(pos: String): String = when (pos.lowercase()) {
        "initial", "init" -> "init"
        "medial", "medi" -> "medi"
        "final", "fina" -> "fina"
        "med2" -> "med2"
        "fin2" -> "fin2"
        "fin3" -> "fin3"
        else -> "isol"
    }

    private fun coverageJson(gids: List<Int>): JsonObject {
        val sorted = gids.distinct().sorted()
        return buildJsonObject {
            put("format", 1)
            put("glyphs", buildJsonArray { sorted.forEach { add(it) } })
        }
    }

    private fun classDefJson(gidToClass: Map<Int, Int>): JsonObject {
        val sorted = gidToClass.entries.sortedBy { it.key }
        val ranges = mutableListOf<Triple<Int, Int, Int>>()
        for ((gid, cls) in sorted) {
            val prev = ranges.lastOrNull()
            if (prev != null && prev.second + 1 == gid && prev.third == cls) {
                ranges[ranges.lastIndex] = Triple(prev.first, gid, cls)
            } else {
                ranges += Triple(gid, gid, cls)
            }
        }
        return buildJsonObject {
            put("format", 2)
            put("ranges", buildJsonArray {
                for ((start, end, cls) in ranges) {
                    add(buildJsonObject {
                        put("startGlyphID", start)
                        put("endGlyphID", end)
                        put("class", cls)
                    })
                }
            })
        }
    }

    private fun anchorJson(x: Int, y: Int): JsonObject = buildJsonObject {
        put("format", 1)
        put("xCoordinate", x.coerceIn(-32768, 32767))
        put("yCoordinate", y.coerceIn(-32768, 32767))
    }

    private fun buildLayoutTableJson(
        majorVersion: Int,
        minorVersion: Int,
        drafts: List<LookupDraft>,
        extraLookups: List<JsonObject>,
        isRtl: Boolean
    ): JsonObject? {
        if (drafts.isEmpty() && extraLookups.isEmpty()) return null

        // Group feature tags -> lookup indices; keep script/lang mapping
        val featureRecords = mutableListOf<Pair<String, MutableList<Int>>>()
        val featIndexByKey = mutableMapOf<Triple<String, String?, String>, Int>()
        val scriptLangToFeats = sortedMapOf<String, MutableMap<String?, MutableList<Int>>>()

        drafts.forEachIndexed { idx, d ->
            val key = Triple(d.script, d.language, d.feature)
            val fIdx = featIndexByKey.getOrPut(key) {
                val createdIdx = featureRecords.size
                featureRecords += d.feature to mutableListOf()
                createdIdx
            }
            featureRecords[fIdx].second.add(idx)
            scriptLangToFeats
                .getOrPut(d.script) { linkedMapOf() }
                .getOrPut(d.language) { mutableListOf() }
                .let { list -> if (fIdx !in list) list += fIdx }
        }

        // OpenType requires FeatureList sorted by featureTag alphabetically (remap indices!)
        val order = featureRecords.indices.sortedBy { featureRecords[it].first }
        val oldToNew = IntArray(featureRecords.size)
        order.forEachIndexed { newIdx, oldIdx -> oldToNew[oldIdx] = newIdx }

        // Ensure DFLT always exists so HarfBuzz picks up features for PUA and neutral scripts,
        // and inherit DFLT defaultLangSys features into non-DFLT scripts (e.g. latn from .loclXXX)
        // because HarfBuzz does NOT fall back from latn to DFLT.
        if ("DFLT" !in scriptLangToFeats) {
            val allDefault = featureRecords.indices.filter { oldIdx ->
                scriptLangToFeats.values.any { m -> oldIdx in m[null].orEmpty() }
            }
            if (allDefault.isNotEmpty()) {
                scriptLangToFeats["DFLT"] = linkedMapOf(null to allDefault.toMutableList())
            }
        }
        val dfltBaseOldIdxs = scriptLangToFeats["DFLT"]?.get(null).orEmpty()
        val scriptsJson = buildJsonArray {
            for ((scriptTag, langMap) in scriptLangToFeats) {
                val inheritedBase = if (scriptTag == "DFLT") langMap[null].orEmpty() else (langMap[null].orEmpty() + dfltBaseOldIdxs)
                val defIdxs = inheritedBase.map { oldToNew[it] }.distinct().sorted()
                val langRecords = langMap.entries.filter { it.key != null }.sortedBy { it.key!! }
                add(buildJsonObject {
                    put("scriptTag", scriptTag.padEnd(4, ' ').take(4))
                    put("script", buildJsonObject {
                        if (defIdxs.isNotEmpty()) {
                            put("defaultLangSys", buildJsonObject {
                                put("lookupOrderOffset", 0)
                                put("requiredFeatureIndex", 65535)
                                put("featureIndices", buildJsonArray { defIdxs.forEach { add(it) } })
                            })
                        }
                        put("langSysRecords", buildJsonArray {
                            for ((langTag, idxs) in langRecords) {
                                val mapped = (idxs + inheritedBase).map { oldToNew[it] }.distinct().sorted()
                                add(buildJsonObject {
                                    put("langSysTag", langTag!!.padEnd(4, ' ').take(4))
                                    put("langSys", buildJsonObject {
                                        put("lookupOrderOffset", 0)
                                        put("requiredFeatureIndex", 65535)
                                        put("featureIndices", buildJsonArray { mapped.forEach { add(it) } })
                                    })
                                })
                            }
                        })
                    })
                })
            }
        }

        val featuresJson = buildJsonArray {
            for (oldIdx in order) {
                val (tag, idxs) = featureRecords[oldIdx]
                add(buildJsonObject {
                    put("featureTag", tag.padEnd(4, ' ').take(4))
                    put("feature", buildJsonObject {
                        put("lookupListIndices", buildJsonArray { idxs.forEach { add(it) } })
                    })
                })
            }
        }

        val lookupsJson = buildJsonArray {
            for (d in drafts) {
                add(buildJsonObject {
                    put("lookupType", d.lookupType)
                    put("lookupFlag", d.lookupFlag)
                    if (d.markFilteringSet != null) put("markFilteringSet", d.markFilteringSet!!)
                    put("subtables", buildJsonArray { d.subtables.forEach { add(it) } })
                })
            }
            for (hl in extraLookups) add(hl)
        }

        return buildJsonObject {
            put("majorVersion", majorVersion)
            put("minorVersion", minorVersion)
            put("scriptList", buildJsonObject { put("scriptRecords", scriptsJson) })
            put("featureList", buildJsonObject { put("featureRecords", featuresJson) })
            put("lookupList", buildJsonObject { put("lookups", lookupsJson) })
        }
    }

    private fun buildGdefJson(
        glyphs: List<CompiledGlyph>,
        project: GlyphrProject,
        gdefClassByGid: Map<Int, Int>,
        ligComponentCountByGid: Map<Int, Int>,
        markAttachClassByGid: Map<Int, Int>,
        markFilteringGidsByClass: Map<String, Set<Int>>,
        useMarkFilteringSets: Boolean
    ): JsonObject? {
        if (gdefClassByGid.isEmpty() && markAttachClassByGid.isEmpty() && ligComponentCountByGid.isEmpty()) return null
        val emitSets = useMarkFilteringSets && markFilteringGidsByClass.isNotEmpty()
        val minor = if (emitSets) 2 else 0
        val allMarkGids = markFilteringGidsByClass.values.flatten().distinct().sorted()

        val ligCarets = ligComponentCountByGid.entries
            .filter { (_, count) -> count >= 2 }
            .sortedBy { it.key }
        val ligCaretJson = if (ligCarets.isNotEmpty()) {
            buildJsonObject {
                put("coverage", coverageJson(ligCarets.map { it.key }))
                put("ligGlyphs", buildJsonArray {
                    for ((gid, count) in ligCarets) {
                        val manual = glyphs[gid].glyphData?.ligCarets.orEmpty()
                        val coords = if (manual.isNotEmpty()) {
                            manual
                        } else {
                            val adv = glyphs[gid].logicalAdvanceWidth.takeIf { it > 0 } ?: (project.settings.font.upm * 0.6)
                            (1 until count).map { i -> ((adv * i) / count).roundToInt() }
                        }
                        add(buildJsonArray {
                            for (coord in coords) {
                                add(buildJsonObject {
                                    put("format", 1)
                                    put("coordinate", coord.coerceIn(-32768, 32767))
                                })
                            }
                        })
                    }
                })
            }
        } else null

        return buildJsonObject {
            put("majorVersion", 1)
            put("minorVersion", minor)
            if (gdefClassByGid.isNotEmpty()) put("glyphClassDef", classDefJson(gdefClassByGid))
            if (ligCaretJson != null) put("ligCaretList", ligCaretJson)
            if (markAttachClassByGid.isNotEmpty()) put("markAttachClassDef", classDefJson(markAttachClassByGid))
            if (emitSets) {
                put("markGlyphSetsDef", buildJsonObject {
                    put("format", 1)
                    put("coverages", buildJsonArray {
                        // Index 0 covers all marks so multi-group mark lookups never drop a class.
                        add(coverageJson(allMarkGids))
                        if (markFilteringGidsByClass.size > 1) {
                            for ((_, gidSet) in markFilteringGidsByClass) {
                                add(coverageJson(gidSet.toList()))
                            }
                        }
                    })
                })
            }
        }
    }

    private fun buildFeaText(
        resolvedClasses: Map<String, List<String>>,
        allJoiningBases: List<String>,
        markFilteringGidsByClass: Map<String, List<String>>,
        gdefClassByGid: Map<Int, Int>,
        glyphs: List<CompiledGlyph>,
        gsubDrafts: List<LookupDraft>,
        gposDrafts: List<LookupDraft>,
        rawFeaAppend: String
    ): String = buildString {
        appendLine("# Auto-generated by Glyphr Mobile OpenType Compiler")
        appendLine("languagesystem DFLT dflt;")
        appendLine("languagesystem latn dflt;")
        appendLine()

        // Named classes (empty classes already skipped!)
        for ((name, names) in resolvedClasses) {
            appendLine("@$name = [${names.joinToString(" ")}];")
        }
        if (allJoiningBases.isNotEmpty()) {
            appendLine("@__joining = [${allJoiningBases.joinToString(" ")}];")
        }
        for ((anchor, names) in markFilteringGidsByClass) {
            appendLine("@MARK_$anchor = [${names.joinToString(" ")}];")
        }
        if (markFilteringGidsByClass.isNotEmpty()) {
            val allNames = markFilteringGidsByClass.values.flatten().distinct()
            appendLine("@MARK_ALL = [${allNames.joinToString(" ")}];")
        }
        if (resolvedClasses.isNotEmpty() || allJoiningBases.isNotEmpty() || markFilteringGidsByClass.isNotEmpty()) {
            appendLine()
        }

        // GDEF summary block
        if (gdefClassByGid.isNotEmpty()) {
            val bases = gdefClassByGid.filterValues { it == GDEF_BASE }.keys.sorted().map { glyphs[it].name }
            val ligs = gdefClassByGid.filterValues { it == GDEF_LIGATURE }.keys.sorted().map { glyphs[it].name }
            val marks = gdefClassByGid.filterValues { it == GDEF_MARK }.keys.sorted().map { glyphs[it].name }
            val comps = gdefClassByGid.filterValues { it == GDEF_COMPONENT }.keys.sorted().map { glyphs[it].name }
            appendLine("table GDEF {")
            appendLine("  GlyphClassDef [${bases.joinToString(" ")}], [${ligs.joinToString(" ")}], [${marks.joinToString(" ")}], [${comps.joinToString(" ")}];")
            appendLine("} GDEF;")
            appendLine()
        }

        fun emitDrafts(drafts: List<LookupDraft>) {
            val byFeature = LinkedHashMap<String, MutableList<LookupDraft>>()
            drafts.forEach { byFeature.getOrPut(it.feature) { mutableListOf() }.add(it) }
            for ((feat, list) in byFeature) {
                appendLine("feature $feat {")
                for (d in list) {
                    val flags = buildList {
                        if (d.lookupFlag and FLAG_RIGHT_TO_LEFT != 0) add("RightToLeft")
                        if (d.lookupFlag and FLAG_IGNORE_BASE_GLYPHS != 0) add("IgnoreBaseGlyphs")
                        if (d.lookupFlag and FLAG_IGNORE_LIGATURES != 0) add("IgnoreLigatures")
                        if (d.lookupFlag and FLAG_IGNORE_MARKS != 0) add("IgnoreMarks")
                        if (d.lookupFlag and FLAG_USE_MARK_FILTERING_SET != 0 && d.markFilteringSet != null) {
                            val idx = d.markFilteringSet!!
                            val clsName = if (idx == 0) "@MARK_ALL"
                            else "@MARK_${markFilteringGidsByClass.keys.elementAtOrNull(idx - 1) ?: "ALL"}"
                            add("UseMarkFilteringSet $clsName")
                        }
                    }
                    if (flags.isNotEmpty()) appendLine("  lookupflag ${flags.joinToString(" ")};")
                    for (ln in d.feaLines) appendLine("  $ln")
                }
                appendLine("} $feat;")
                appendLine()
            }
        }
        emitDrafts(gsubDrafts)
        emitDrafts(gposDrafts)
        if (rawFeaAppend.isNotBlank()) {
            appendLine("# --- Custom raw .fea ---")
            appendLine(rawFeaAppend)
        }
    }.trimEnd()

    /**
     * Lightweight raw `.fea` parser supporting common user rules:
     * - `@name = [g1 g2 ...];`
     * - `feature tag { ... } tag;`
     * - `lookupflag IgnoreMarks | RightToLeft | ...;`
     * - `sub g1 g2 by g3;` (Type 4), `sub g1 by g2 g3;` (Type 2), `sub g1 from [g2 g3];` (Type 3), `sub g1 by g2;` (Type 1)
     * - `pos g1 g2 -40;` (Type 2), `pos g1 <dx dy dadv 0>;` (Type 1)
     */
    private fun parseRawFeaIntoDrafts(
        rawFea: String,
        nameToGid: Map<String, Int>,
        resolvedClasses: Map<String, List<String>>,
        gsubDrafts: MutableList<LookupDraft>,
        gposDrafts: MutableList<LookupDraft>,
        diagnostics: MutableList<CompilerDiagnostic>
    ) {
        val localClasses = resolvedClasses.toMutableMap()
        val gidToName = nameToGid.entries.associate { (k, v) -> v to k }
        var currentFeature: String? = null
        var braceDepth = 0
        var currentFlag = 0
        val rawSubPairs = mutableMapOf<Pair<String, Int>, MutableList<Pair<Int, Int>>>()
        val rawMultRules = mutableMapOf<Pair<String, Int>, MutableList<Pair<Int, List<Int>>>>()
        val rawAltRules = mutableMapOf<Pair<String, Int>, MutableList<Pair<Int, List<Int>>>>()
        val rawLigaRules = mutableMapOf<Pair<String, Int>, MutableList<Pair<List<Int>, Int>>>()
        val rawPosPairs = mutableMapOf<Pair<String, Int>, MutableList<Triple<Int, Int, Int>>>()
        val rawSinglePos = mutableMapOf<Pair<String, Int>, MutableList<Pair<Int, ValueDelta>>>()

        fun tokenizeFeaList(raw: String): List<String> {
            val out = mutableListOf<String>()
            var i = 0
            while (i < raw.length) {
                while (i < raw.length && raw[i].isWhitespace()) i++
                if (i >= raw.length) break
                if (raw[i] == '[') {
                    val end = raw.indexOf(']', i + 1)
                    if (end >= 0) {
                        out += raw.substring(i, end + 1)
                        i = end + 1
                    } else {
                        out += raw.substring(i)
                        break
                    }
                } else {
                    val start = i
                    while (i < raw.length && !raw[i].isWhitespace()) i++
                    out += raw.substring(start, i)
                }
            }
            return out
        }

        fun resolveTokens(tok: String, visited: MutableSet<String> = mutableSetOf()): List<Int> =
            when {
                tok.startsWith("@") -> {
                    val cName = tok.removePrefix("@")
                    if (!visited.add(cName)) {
                        diagnostics += CompilerDiagnostic(
                            DiagnosticSeverity.WARNING,
                            "CLASS_CYCLE",
                            "Cyclic class reference @$cName in raw .fea was skipped."
                        )
                        emptyList()
                    } else {
                        val res = localClasses[cName].orEmpty().flatMap { resolveTokens(it, visited) }
                        visited.remove(cName)
                        res
                    }
                }
                tok.startsWith("[") && tok.endsWith("]") ->
                    tokenizeFeaList(tok.substring(1, tok.lastIndex).trim()).flatMap { resolveTokens(it, visited) }
                else -> listOfNotNull(nameToGid[tok])
            }

        for (rawLine in rawFea.lines()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val classMatch = Regex("^@([A-Za-z0-9_]+)\\s*=\\s*\\[([^]]*)];?$").matchEntire(line)
            if (classMatch != null) {
                val cName = classMatch.groupValues[1]
                val members = classMatch.groupValues[2].trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (members.isEmpty()) {
                    diagnostics += CompilerDiagnostic(DiagnosticSeverity.WARNING, "RAW_FEA_EMPTY_CLASS", "Raw .fea class @$cName is empty and was skipped.")
                } else {
                    localClasses[cName] = members
                }
                continue
            }
            val featOpen = Regex("^feature\\s+([A-Za-z0-9]{4})\\s*\\{").find(line)
            if (featOpen != null) {
                currentFeature = featOpen.groupValues[1]
                braceDepth = 1
                currentFlag = 0
                continue
            }
            if (Regex("^lookup\\s+[A-Za-z0-9_.]+\\s*\\{").containsMatchIn(line) && currentFeature != null) {
                braceDepth++
                continue
            }
            if (line.startsWith("}") && currentFeature != null) {
                braceDepth--
                if (braceDepth <= 0) {
                    currentFeature = null
                    braceDepth = 0
                    currentFlag = 0
                }
                continue
            }
            if (line.startsWith("lookupflag ")) {
                currentFlag = 0
                if ("IgnoreMarks" in line) currentFlag = currentFlag or FLAG_IGNORE_MARKS
                if ("IgnoreBaseGlyphs" in line) currentFlag = currentFlag or FLAG_IGNORE_BASE_GLYPHS
                if ("IgnoreLigatures" in line) currentFlag = currentFlag or FLAG_IGNORE_LIGATURES
                if ("RightToLeft" in line) currentFlag = currentFlag or FLAG_RIGHT_TO_LEFT
                continue
            }
            val feat = currentFeature ?: continue
            val key = feat to currentFlag
            val subFromMatch = Regex("^sub\\s+(\\S+)\\s+from\\s+\\[([^]]*)];?$").matchEntire(line)
            if (subFromMatch != null) {
                val srcGids = resolveTokens(subFromMatch.groupValues[1])
                val alts = tokenizeFeaList(subFromMatch.groupValues[2].trim()).flatMap { resolveTokens(it) }
                if (srcGids.isNotEmpty() && alts.isNotEmpty()) {
                    srcGids.forEach { rawAltRules.getOrPut(key) { mutableListOf() }.add(it to alts) }
                }
                continue
            }
            val subMatch = Regex("^sub\\s+(.+?)\\s+by\\s+(.+?);?$").matchEntire(line)
            if (subMatch != null) {
                val lhsToks = tokenizeFeaList(subMatch.groupValues[1].trim())
                val rhsToks = tokenizeFeaList(subMatch.groupValues[2].trim())
                if (lhsToks.size >= 2 && rhsToks.size == 1) {
                    val outGid = resolveTokens(rhsToks[0]).firstOrNull()
                    if (outGid != null) {
                        val seqSlots = lhsToks.map { resolveTokens(it) }
                        if (seqSlots.all { it.isNotEmpty() }) {
                            var acc = listOf(emptyList<Int>())
                            for (s in seqSlots) acc = acc.flatMap { p -> s.map { p + it } }.take(256)
                            acc.forEach { rawLigaRules.getOrPut(key) { mutableListOf() }.add(it to outGid) }
                        }
                    }
                } else if (lhsToks.size == 1 && rhsToks.size >= 2) {
                    val lGids = resolveTokens(lhsToks[0])
                    val outGids = rhsToks.flatMap { resolveTokens(it) }
                    if (outGids.size >= 2) {
                        lGids.forEach { rawMultRules.getOrPut(key) { mutableListOf() }.add(it to outGids) }
                    }
                } else if (lhsToks.size == 1 && rhsToks.size == 1) {
                    val lGids = resolveTokens(lhsToks[0])
                    val rGid = resolveTokens(rhsToks[0]).firstOrNull()
                    if (rGid != null) {
                        lGids.forEach { rawSubPairs.getOrPut(key) { mutableListOf() }.add(it to rGid) }
                    }
                }
                continue
            }
            val posPairMatch = Regex("^pos\\s+(\\[[^]]*]|\\S+)\\s+(\\[[^]]*]|\\S+)\\s+(-?\\d+);?$").matchEntire(line)
            if (posPairMatch != null) {
                val lGids = resolveTokens(posPairMatch.groupValues[1])
                val rGids = resolveTokens(posPairMatch.groupValues[2])
                val v = posPairMatch.groupValues[3].toIntOrNull() ?: continue
                for (lg in lGids) for (rg in rGids) {
                    rawPosPairs.getOrPut(key) { mutableListOf() }.add(Triple(lg, rg, v))
                }
                continue
            }
            val posSingleMatch = Regex("^pos\\s+(\\[[^]]*]|\\S+)\\s+<(-?\\d+)\\s+(-?\\d+)\\s+(-?\\d+)\\s+(-?\\d+)>;?$").matchEntire(line)
            if (posSingleMatch != null) {
                val gids = resolveTokens(posSingleMatch.groupValues[1])
                val delta = ValueDelta(
                    xPlace = posSingleMatch.groupValues[2].toIntOrNull() ?: 0,
                    yPlace = posSingleMatch.groupValues[3].toIntOrNull() ?: 0,
                    xAdv = posSingleMatch.groupValues[4].toIntOrNull() ?: 0,
                    yAdv = posSingleMatch.groupValues[5].toIntOrNull() ?: 0
                )
                if (!delta.isZero) gids.forEach { rawSinglePos.getOrPut(key) { mutableListOf() }.add(it to delta) }
            }
        }

        for ((featFlag, pairs) in rawSubPairs) {
            val (feat, flag) = featFlag
            val clean = pairs.distinctBy { it.first }.sortedBy { it.first }
            if (clean.isEmpty()) continue
            gsubDrafts += LookupDraft(
                table = "GSUB",
                feature = feat,
                lookupType = 1,
                lookupFlag = flag,
                subtables = listOf(buildJsonObject {
                    put("format", 2)
                    put("coverage", coverageJson(clean.map { it.first }))
                    put("substituteGlyphIDs", buildJsonArray { clean.forEach { add(it.second) } })
                }),
                feaLines = clean.map { (f, t) -> "sub ${gidToName[f] ?: f} by ${gidToName[t] ?: t};" },
                ruleCount = clean.size
            )
        }
        for ((featFlag, rules) in rawMultRules) {
            val (feat, flag) = featFlag
            val clean = rules.distinctBy { it.first }.sortedBy { it.first }
            if (clean.isEmpty()) continue
            gsubDrafts += LookupDraft(
                table = "GSUB",
                feature = feat,
                lookupType = 2,
                lookupFlag = flag,
                subtables = listOf(buildJsonObject {
                    put("format", 1)
                    put("coverage", coverageJson(clean.map { it.first }))
                    put("sequences", buildJsonArray { clean.forEach { (_, seq) -> add(buildJsonArray { seq.forEach { add(it) } }) } })
                }),
                feaLines = emptyList(),
                ruleCount = clean.size
            )
        }
        for ((featFlag, rules) in rawAltRules) {
            val (feat, flag) = featFlag
            val clean = rules.distinctBy { it.first }.sortedBy { it.first }
            if (clean.isEmpty()) continue
            gsubDrafts += LookupDraft(
                table = "GSUB",
                feature = feat,
                lookupType = 3,
                lookupFlag = flag,
                subtables = listOf(buildJsonObject {
                    put("format", 1)
                    put("coverage", coverageJson(clean.map { it.first }))
                    put("alternateSets", buildJsonArray { clean.forEach { (_, alts) -> add(buildJsonArray { alts.forEach { add(it) } }) } })
                }),
                feaLines = emptyList(),
                ruleCount = clean.size
            )
        }
        for ((featFlag, rules) in rawLigaRules) {
            val (feat, flag) = featFlag
            val clean = rules.distinctBy { it.first }.sortedByDescending { it.first.size }
            val byFirst = sortedMapOf<Int, MutableList<Pair<List<Int>, Int>>>()
            clean.forEach { byFirst.getOrPut(it.first[0]) { mutableListOf() }.add(it) }
            gsubDrafts += LookupDraft(
                table = "GSUB",
                feature = feat,
                lookupType = 4,
                lookupFlag = flag,
                subtables = listOf(buildJsonObject {
                    put("format", 1)
                    put("coverage", coverageJson(byFirst.keys.toList()))
                    put("ligatureSets", buildJsonArray {
                        for ((_, list) in byFirst) {
                            add(buildJsonArray {
                                for ((seq, lig) in list.sortedByDescending { it.first.size }) {
                                    add(buildJsonObject {
                                        put("ligatureGlyph", lig)
                                        put("componentCount", seq.size)
                                        put("componentGlyphIDs", buildJsonArray {
                                            for (k in 1 until seq.size) add(seq[k])
                                        })
                                    })
                                }
                            })
                        }
                    })
                }),
                feaLines = emptyList(),
                ruleCount = clean.size
            )
        }
        for ((featFlag, entries) in rawSinglePos) {
            val (feat, flag) = featFlag
            val clean = entries.distinctBy { it.first }.sortedBy { it.first }
            var vf = 0
            clean.forEach { vf = vf or it.second.valueFormat }
            gposDrafts += LookupDraft(
                table = "GPOS",
                feature = feat,
                lookupType = 1,
                lookupFlag = flag,
                subtables = listOf(buildJsonObject {
                    put("format", 2)
                    put("coverage", coverageJson(clean.map { it.first }))
                    put("valueFormat", vf)
                    put("valueCount", clean.size)
                    put("valueRecords", buildJsonArray { clean.forEach { add(it.second.toJson(vf)) } })
                }),
                feaLines = emptyList(),
                ruleCount = clean.size
            )
        }
        for ((featFlag, triples) in rawPosPairs) {
            val (feat, flag) = featFlag
            val byFirst = sortedMapOf<Int, MutableList<Pair<Int, Int>>>()
            triples.distinctBy { it.first to it.second }.forEach { (l, r, v) ->
                byFirst.getOrPut(l) { mutableListOf() }.add(r to v)
            }
            gposDrafts += LookupDraft(
                table = "GPOS",
                feature = feat,
                lookupType = 2,
                lookupFlag = flag,
                subtables = listOf(buildJsonObject {
                    put("format", 1)
                    put("coverage", coverageJson(byFirst.keys.toList()))
                    put("valueFormat1", VAL_X_ADVANCE)
                    put("valueFormat2", 0)
                    put("pairSets", buildJsonArray {
                        for ((_, list) in byFirst) {
                            add(buildJsonArray {
                                for ((r, v) in list.sortedBy { it.first }) {
                                    add(buildJsonObject {
                                        put("secondGlyph", r)
                                        put("value1", ValueDelta(xAdv = v).toJson(VAL_X_ADVANCE))
                                    })
                                }
                            })
                        }
                    })
                }),
                feaLines = emptyList(),
                ruleCount = triples.size
            )
        }
    }
}
