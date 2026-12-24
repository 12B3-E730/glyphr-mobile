package com.glyphrstudio.mobile.core.fontio

import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.ContextualRuleData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.NeographyData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import com.glyphrstudio.mobile.core.model.PositionalRuleData
import com.glyphrstudio.mobile.core.model.ProjectMeta
import com.glyphrstudio.mobile.core.model.ProjectSettingsWrapper
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * Pure-JVM converter turning a FontFlux extracted JSON snapshot (produced by FontFlux.open())
 * into a native [GlyphrProject]. Imports:
 * - Mapped base glyphs (command M/L/Q/C/Z & TrueType {x,y,onCurve} contours with exact Q->C)
 * - Unmapped alternate/ligature glyph outlines matched through GSUB substitutions
 * - Ligatures (`liga`, `rlig`, `dlig`, `clig`, `ccmp`)
 * - Positional joining forms (`init`, `medi`, `fina`, `isol`)
 * - Contextual alternates (`calt`, `rclt`, `reverse`)
 * - Flat GPOS/kern pairs AND GPOS Format 2 `kerningClasses` (`@kern_L...` / `@kern_R...`)
 */
object FontFluxJsonImporter {
    private val json = Json { ignoreUnknownKeys = true }
    private val LIGATURE_FEATURES = setOf("liga", "rlig", "dlig", "clig", "ccmp")
    private val POSITIONAL_FEATURES = mapOf(
        "init" to ("init" to "initial"),
        "medi" to ("medi" to "medial"),
        "fina" to ("fina" to "final"),
        "isol" to ("isol" to "isolated")
    )
    private const val MAX_CALT_RULES = 500
    private const val MAX_EXPAND_COMBOS = 16

    private data class ParsedGlyph(
        val name: String,
        val unicode: Int?,
        val advanceWidth: Double,
        val shapes: List<PathData>
    )

    fun toProject(extractedJson: String, exportFormat: String = "ttf"): GlyphrProject {
        val root = json.parseToJsonElement(extractedJson) as JsonObject
        val family = root["family"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "Imported Font"
        val style = root["styleName"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "Regular"
        val upm = (root["unitsPerEm"]?.jsonPrimitive?.intOrNull ?: 1000).coerceIn(16, 16384)
        val ascender = root["ascender"]?.jsonPrimitive?.intOrNull ?: (upm * 0.8).toInt()
        val descender = root["descender"]?.jsonPrimitive?.intOrNull ?: -(upm * 0.2).toInt()
        val capHeight = root["capHeight"]?.jsonPrimitive?.intOrNull ?: (ascender * 0.88).toInt()
        val xHeight = root["xHeight"]?.jsonPrimitive?.intOrNull ?: (ascender * 0.62).toInt()

        val glyphsMap = linkedMapOf<String, GlyphData>()
        val glyphByName = mutableMapOf<String, ParsedGlyph>()
        val nameToCodePoint = mutableMapOf<String, Int>()
        val codePoints = mutableListOf<Int>()

        val glyphsArr = root["glyphs"] as? JsonArray ?: JsonArray(emptyList())
        for (el in glyphsArr) {
            val gObj = el as? JsonObject ?: continue
            val gName = gObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val unicode = gObj["unicode"]?.jsonPrimitive?.intOrNull
            val advance = gObj["advanceWidth"]?.jsonPrimitive?.doubleOrNull ?: (upm * 0.5)
            val contours = gObj["contours"] as? JsonArray ?: JsonArray(emptyList())
            val paths = contours.mapIndexedNotNull { idx, cEl ->
                parseContour(cEl as? JsonArray ?: return@mapIndexedNotNull null, "Path ${idx + 1}")
            }

            if (gName.isNotEmpty()) {
                glyphByName[gName] = ParsedGlyph(gName, unicode, advance, paths)
            }
            if (unicode != null && unicode in 0..0x10FFFF) {
                val id = canonicalGlyphId(unicode)
                if (gName.isNotEmpty()) nameToCodePoint[gName] = unicode
                if (unicode > 0) codePoints.add(unicode)
                glyphsMap[id] = GlyphData(
                    id = id,
                    name = gName,
                    advanceWidth = advance,
                    shapes = paths
                )
            }
        }

        // -------------------------------------------------------------------
        // GSUB Substitutions: liga / rlig / dlig / clig / ccmp, pos, calt
        // -------------------------------------------------------------------
        val ligaturesMap = linkedMapOf<String, GlyphData>()
        val ligatureFeatures = linkedMapOf<String, String>()
        val seenLigKeys = mutableSetOf<Triple<String, List<Int>, String>>()

        val positionalMap = linkedMapOf<String, GlyphData>()
        val seenPosKeys = mutableSetOf<Pair<Int, String>>()

        val contextualMap = linkedMapOf<String, GlyphData>()
        val caltOrder = mutableListOf<String>()
        val seenCaltKeys = mutableSetOf<String>()

        fun hexToken(cp: Int): String = "0x${cp.toString(16).uppercase()}"

        fun resolveSlotCodePoints(slotEl: kotlinx.serialization.json.JsonElement?): List<Int> {
            val arr = slotEl as? JsonArray ?: return emptyList()
            return arr.mapNotNull { g ->
                val nm = g.jsonPrimitive.contentOrNull ?: return@mapNotNull null
                nameToCodePoint[nm]
            }.distinct()
        }

        fun resolveSlots(arrEl: kotlinx.serialization.json.JsonElement?): List<List<Int>> {
            val arr = arrEl as? JsonArray ?: return emptyList()
            return arr.map { resolveSlotCodePoints(it) }
        }

        fun addLigature(feature: String, compNames: List<String>, targetName: String) {
            val compCps = compNames.mapNotNull { nameToCodePoint[it] }
            if (compCps.size < 2 || compCps.size != compNames.size) return
            val dedupKey = Triple(feature, compCps, targetName)
            if (!seenLigKeys.add(dedupKey)) return
            val targetGlyph = glyphByName[targetName]
            val baseId = "liga-" + compCps.joinToString("-") { hexToken(it) }
            val id = if (baseId !in ligaturesMap) baseId else "$baseId-$feature-${ligaturesMap.size}"
            ligaturesMap[id] = GlyphData(
                id = id,
                name = targetName,
                advanceWidth = targetGlyph?.advanceWidth ?: (upm * 0.7),
                shapes = targetGlyph?.shapes.orEmpty(),
                gsub = compCps
            )
            ligatureFeatures[id] = feature
        }

        fun addPositional(rawFeature: String, fromName: String, toName: String) {
            val (tag, position) = POSITIONAL_FEATURES[rawFeature] ?: return
            val targetCp = nameToCodePoint[fromName] ?: return
            if (!seenPosKeys.add(targetCp to tag)) return
            val targetGlyph = glyphByName[toName]
            val id = "pos-${hexToken(targetCp)}-$tag"
            positionalMap[id] = GlyphData(
                id = id,
                name = toName,
                advanceWidth = targetGlyph?.advanceWidth ?: (upm * 0.5),
                shapes = targetGlyph?.shapes.orEmpty(),
                positional = PositionalRuleData(target = targetCp, position = position)
            )
        }

        fun addContextualRule(
            targetCp: Int,
            backtrackCps: List<Int>,
            lookaheadCps: List<Int>,
            toName: String,
            backtrackPattern: List<String> = emptyList(),
            lookaheadPattern: List<String> = emptyList()
        ) {
            if (contextualMap.size >= MAX_CALT_RULES) return
            val key = "$targetCp|${backtrackPattern.ifEmpty { backtrackCps.map { it.toString() } }.joinToString(",")}|${lookaheadPattern.ifEmpty { lookaheadCps.map { it.toString() } }.joinToString(",")}|$toName"
            if (!seenCaltKeys.add(key)) return
            val targetGlyph = glyphByName[toName]
            val id = "calt-${hexToken(targetCp)}-${contextualMap.size + 1}"
            contextualMap[id] = GlyphData(
                id = id,
                name = toName,
                advanceWidth = targetGlyph?.advanceWidth ?: (upm * 0.5),
                shapes = targetGlyph?.shapes.orEmpty(),
                contextual = ContextualRuleData(
                    target = targetCp,
                    backtrack = backtrackCps,
                    lookahead = lookaheadCps,
                    backtrackPattern = backtrackPattern,
                    lookaheadPattern = lookaheadPattern
                )
            )
            caltOrder += id
        }

        fun slotToOrPattern(slots: List<List<Int>>): List<String> =
            slots.map { slot -> slot.joinToString(" & ") { hexToken(it) } }

        fun expandSlots(slots: List<List<Int>>): List<List<Int>> {
            if (slots.isEmpty()) return listOf(emptyList())
            if (slots.any { it.isEmpty() }) return emptyList()
            var total = 1L
            for (s in slots) {
                total *= s.size
                if (total > MAX_EXPAND_COMBOS) {
                    return listOf(slots.map { it.first() })
                }
            }
            var acc = listOf<List<Int>>(emptyList())
            for (s in slots) {
                acc = acc.flatMap { prefix -> s.map { prefix + it } }
            }
            return acc
        }

        val subsArr = root["substitutions"] as? JsonArray ?: JsonArray(emptyList())
        for (el in subsArr) {
            val sObj = el as? JsonObject ?: continue
            val type = sObj["type"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: continue
            val feature = sObj["feature"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
            when (type) {
                "ligature" -> {
                    val comps = (sObj["components"] as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    val ligName = sObj["ligature"]?.jsonPrimitive?.contentOrNull ?: continue
                    val feat = if (feature in LIGATURE_FEATURES) feature else "liga"
                    addLigature(feat, comps, ligName)
                }
                "single" -> {
                    if (feature in POSITIONAL_FEATURES) {
                        val fromName = sObj["from"]?.jsonPrimitive?.contentOrNull ?: continue
                        val toName = sObj["to"]?.jsonPrimitive?.contentOrNull ?: continue
                        addPositional(feature, fromName, toName)
                    }
                }
                "reverse" -> {
                    val fromName = sObj["from"]?.jsonPrimitive?.contentOrNull ?: continue
                    val toName = sObj["to"]?.jsonPrimitive?.contentOrNull ?: continue
                    val targetCp = nameToCodePoint[fromName] ?: continue
                    val bSlots = resolveSlots(sObj["backtrack"])
                    val lSlots = resolveSlots(sObj["lookahead"])
                    if (bSlots.any { it.isEmpty() } || lSlots.any { it.isEmpty() }) continue
                    if (bSlots.any { it.size > 1 } || lSlots.any { it.size > 1 }) {
                        addContextualRule(
                            targetCp = targetCp,
                            backtrackCps = bSlots.map { it.first() },
                            lookaheadCps = lSlots.map { it.first() },
                            toName = toName,
                            backtrackPattern = slotToOrPattern(bSlots),
                            lookaheadPattern = slotToOrPattern(lSlots)
                        )
                    } else {
                        val bCombos = expandSlots(bSlots)
                        val lCombos = expandSlots(lSlots)
                        for (bc in bCombos) {
                            for (lc in lCombos) {
                                addContextualRule(targetCp, bc, lc, toName)
                            }
                        }
                    }
                }
                "contextual" -> {
                    val bSlots = resolveSlots(sObj["backtrack"])
                    val lSlots = resolveSlots(sObj["lookahead"])
                    val actions = sObj["actions"] as? JsonArray ?: continue
                    if (bSlots.any { it.isEmpty() } || lSlots.any { it.isEmpty() }) continue
                    val hasMultiSlot = bSlots.any { it.size > 1 } || lSlots.any { it.size > 1 }
                    val bCombos = if (hasMultiSlot) emptyList() else expandSlots(bSlots)
                    val lCombos = if (hasMultiSlot) emptyList() else expandSlots(lSlots)
                    for (actEl in actions) {
                        val act = actEl as? JsonObject ?: continue
                        val actSubs = act["substitutions"] as? JsonArray ?: continue
                        for (asEl in actSubs) {
                            val sub = asEl as? JsonObject ?: continue
                            val subType = sub["type"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: continue
                            when (subType) {
                                "single" -> {
                                    val fromName = sub["from"]?.jsonPrimitive?.contentOrNull ?: continue
                                    val toName = sub["to"]?.jsonPrimitive?.contentOrNull ?: continue
                                    val targetCp = nameToCodePoint[fromName] ?: continue
                                    if (hasMultiSlot) {
                                        addContextualRule(
                                            targetCp = targetCp,
                                            backtrackCps = bSlots.map { it.first() },
                                            lookaheadCps = lSlots.map { it.first() },
                                            toName = toName,
                                            backtrackPattern = slotToOrPattern(bSlots),
                                            lookaheadPattern = slotToOrPattern(lSlots)
                                        )
                                    } else {
                                        if (bCombos.isEmpty() || lCombos.isEmpty()) continue
                                        for (bc in bCombos) {
                                            for (lc in lCombos) {
                                                addContextualRule(targetCp, bc, lc, toName)
                                            }
                                        }
                                    }
                                }
                                "ligature" -> {
                                    val comps = (sub["components"] as? JsonArray)
                                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                                    val ligName = sub["ligature"]?.jsonPrimitive?.contentOrNull ?: continue
                                    addLigature(if (feature in LIGATURE_FEATURES) feature else "clig", comps, ligName)
                                }
                            }
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------------------
        // GPOS / kern flat pairs AND Format 2 kerningClasses (@class groups!)
        // -------------------------------------------------------------------
        val classesMap = linkedMapOf<String, List<Int>>()
        val kerningMap = linkedMapOf<String, KernGroupData>()
        val seenKernKeys = mutableSetOf<Triple<List<String>, List<String>, Int>>()

        fun addKernGroup(leftTokens: List<String>, rightTokens: List<String>, value: Double) {
            if (leftTokens.isEmpty() || rightTokens.isEmpty() || abs(value) < 0.5) return
            val key = Triple(leftTokens, rightTokens, value.toInt())
            if (!seenKernKeys.add(key)) return
            kerningMap["kern-${kerningMap.size}"] = KernGroupData(
                leftGroup = leftTokens,
                rightGroup = rightTokens,
                value = value
            )
        }

        val kernArr = root["kerning"] as? JsonArray ?: JsonArray(emptyList())
        for (kEl in kernArr) {
            val kObj = kEl as? JsonObject ?: continue
            val leftName = kObj["left"]?.jsonPrimitive?.contentOrNull ?: continue
            val rightName = kObj["right"]?.jsonPrimitive?.contentOrNull ?: continue
            val value = kObj["value"]?.jsonPrimitive?.doubleOrNull ?: continue
            val lCp = nameToCodePoint[leftName] ?: continue
            val rCp = nameToCodePoint[rightName] ?: continue
            addKernGroup(listOf(hexToken(lCp)), listOf(hexToken(rCp)), value)
        }

        val kernClassesArr = root["kerningClasses"] as? JsonArray ?: JsonArray(emptyList())
        kernClassesArr.forEachIndexed { tableIdx, kcEl ->
            val kcObj = kcEl as? JsonObject ?: return@forEachIndexed
            val leftObj = kcObj["leftClasses"] as? JsonObject
            val rightObj = kcObj["rightClasses"] as? JsonObject
            val localClassMap = mutableMapOf<String, String>()

            fun registerClasses(obj: JsonObject?) {
                if (obj == null) return
                for ((rawName, membersEl) in obj) {
                    val members = (membersEl as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.let(nameToCodePoint::get) }
                        ?.distinct()
                        .orEmpty()
                    if (members.isEmpty()) continue
                    val classKey = if (rawName !in classesMap) rawName else "${rawName}_t$tableIdx"
                    classesMap[classKey] = members
                    localClassMap[rawName] = "@$classKey"
                }
            }
            registerClasses(leftObj)
            registerClasses(rightObj)

            fun resolveKernToken(tok: String): List<String> {
                return if (tok.startsWith("@")) {
                    val clsName = tok.removePrefix("@")
                    val ref = localClassMap[clsName] ?: return emptyList()
                    listOf(ref)
                } else {
                    val cp = nameToCodePoint[tok] ?: return emptyList()
                    listOf(hexToken(cp))
                }
            }

            val pairsArr = kcObj["pairs"] as? JsonArray ?: return@forEachIndexed
            for (pEl in pairsArr) {
                val pObj = pEl as? JsonObject ?: continue
                val leftTok = pObj["left"]?.jsonPrimitive?.contentOrNull ?: continue
                val rightTok = pObj["right"]?.jsonPrimitive?.contentOrNull ?: continue
                val value = pObj["value"]?.jsonPrimitive?.doubleOrNull ?: continue
                addKernGroup(resolveKernToken(leftTok), resolveKernToken(rightTok), value)
            }
        }

        val hasRtlPos = positionalMap.values.any { pos ->
            val cp = pos.positional?.target ?: 0
            cp in 0x0590..0x08FF
        }
        val neography = NeographyData(
            writingDirection = if (hasRtlPos) WritingDirection.RTL else WritingDirection.LTR,
            scriptType = if (hasRtlPos) "abjad" else "alphabet",
            classes = classesMap,
            caltOrder = caltOrder,
            ligatureFeatures = ligatureFeatures
        )

        val ranges = buildCharacterRanges(codePoints)
        val projId = "imp_" + family.replace(Regex("[^A-Za-z0-9]"), "_").take(18) + "_" + (System.currentTimeMillis() % 10000)

        return GlyphrProject(
            settings = ProjectSettingsWrapper(
                project = ProjectMeta(
                    name = family,
                    id = projId,
                    exportFormat = exportFormat.lowercase().takeIf { it in setOf("ttf", "otf", "woff") } ?: "ttf",
                    characterRanges = ranges
                ),
                font = FontMeta(
                    family = family,
                    style = style,
                    upm = upm,
                    ascent = ascender,
                    descent = if (descender > 0) -descender else descender,
                    capHeight = capHeight,
                    xHeight = xHeight
                )
            ),
            glyphs = glyphsMap,
            ligatures = ligaturesMap,
            contextualAlternatives = contextualMap,
            positionalAlternatives = positionalMap,
            kerning = kerningMap,
            neography = neography
        )
    }

    private fun buildCharacterRanges(rawCodePoints: List<Int>): List<CharacterRangeData> {
        if (rawCodePoints.isEmpty()) {
            return listOf(CharacterRangeData("Imported", 0x20, 0x7E))
        }
        val sorted = rawCodePoints.distinct().sorted()
        val ranges = mutableListOf<CharacterRangeData>()
        var start = sorted.first()
        var end = start
        for (i in 1 until sorted.size) {
            val cp = sorted[i]
            // Merge nearby code points (gap <= 16) into clean contiguous ranges
            if (cp - end <= 16) {
                end = cp
            } else {
                ranges += rangeForBounds(start, end)
                start = cp
                end = cp
            }
        }
        ranges += rangeForBounds(start, end)
        return ranges
    }

    private fun rangeForBounds(start: Int, end: Int): CharacterRangeData {
        val label = when {
            start >= 0x20 && end <= 0x7F -> "Basic Latin"
            start >= 0xA0 && end <= 0xFF -> "Latin-1"
            start >= 0xE000 && end <= 0xF8FF -> "PUA"
            start >= 0xF0000 -> "SMP PUA-A"
            else -> "U+${start.toString(16).uppercase()}–${end.toString(16).uppercase()}"
        }
        return CharacterRangeData(label, start, end, enabled = true)
    }

    private fun parseContour(arr: JsonArray, name: String): PathData? {
        if (arr.isEmpty()) return null
        val first = arr[0] as? JsonObject ?: return null
        return if (first.containsKey("type")) {
            parseCommandContour(arr, name)
        } else {
            parsePointContour(arr, name)
        }
    }

    private fun parseCommandContour(arr: JsonArray, name: String): PathData? {
        val pts = mutableListOf<PathPointData>()
        for (el in arr) {
            val cmd = el as? JsonObject ?: continue
            val type = cmd["type"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: continue
            when (type) {
                "M" -> {
                    val x = cmd["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val y = cmd["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                    pts += cornerPoint(x, y)
                }
                "L" -> {
                    val x = cmd["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val y = cmd["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                    if (pts.isEmpty() || !closeEnough(pts.last().p.coord, x, y)) {
                        pts += cornerPoint(x, y)
                    }
                }
                "Q" -> {
                    val qx = cmd["x1"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val qy = cmd["y1"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val ex = cmd["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val ey = cmd["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                    if (pts.isEmpty()) {
                        pts += cornerPoint(ex, ey)
                    } else {
                        val prev = pts.last()
                        val p0 = prev.p.coord
                        val c1 = CoordData(p0.x + (2.0 / 3.0) * (qx - p0.x), p0.y + (2.0 / 3.0) * (qy - p0.y))
                        val c2 = CoordData(ex + (2.0 / 3.0) * (qx - ex), ey + (2.0 / 3.0) * (qy - ey))
                        pts[pts.lastIndex] = prev.copy(h2 = ControlPointData(c1, use = true))
                        pts += PathPointData(
                            type = "corner",
                            p = ControlPointData(CoordData(ex, ey), use = true),
                            h1 = ControlPointData(c2, use = true),
                            h2 = ControlPointData(CoordData(ex, ey), use = false)
                        )
                    }
                }
                "C" -> {
                    val x1 = cmd["x1"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val y1 = cmd["y1"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val x2 = cmd["x2"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val y2 = cmd["y2"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val ex = cmd["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val ey = cmd["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                    if (pts.isEmpty()) {
                        pts += cornerPoint(ex, ey)
                    } else {
                        val prev = pts.last()
                        pts[pts.lastIndex] = prev.copy(h2 = ControlPointData(CoordData(x1, y1), use = true))
                        pts += PathPointData(
                            type = "corner",
                            p = ControlPointData(CoordData(ex, ey), use = true),
                            h1 = ControlPointData(CoordData(x2, y2), use = true),
                            h2 = ControlPointData(CoordData(ex, ey), use = false)
                        )
                    }
                }
                "Z" -> Unit
            }
        }
        // Merge duplicate closing point back into point 0 (preserving its incoming h1 handle!)
        if (pts.size >= 2 && closeEnough(pts.first().p.coord, pts.last().p.coord.x, pts.last().p.coord.y)) {
            val last = pts.removeAt(pts.lastIndex)
            if (last.h1.use) {
                pts[0] = pts[0].copy(h1 = last.h1)
            }
        }
        return if (pts.size >= 2) PathData(name = name, pathPoints = pts) else null
    }

    private fun parsePointContour(arr: JsonArray, name: String): PathData? {
        data class RawPt(val x: Double, val y: Double, val onCurve: Boolean)
        val raw = arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val x = o["x"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val y = o["y"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val onCurve = o["onCurve"]?.jsonPrimitive?.booleanOrNull ?: true
            RawPt(x, y, onCurve)
        }
        if (raw.size < 2) return null

        // Insert implied on-curve midpoints between consecutive off-curve points (TrueType rule)
        val expanded = mutableListOf<RawPt>()
        for (i in raw.indices) {
            val cur = raw[i]
            val next = raw[(i + 1) % raw.size]
            expanded += cur
            if (!cur.onCurve && !next.onCurve) {
                expanded += RawPt((cur.x + next.x) * 0.5, (cur.y + next.y) * 0.5, true)
            }
        }
        val firstOn = expanded.indexOfFirst { it.onCurve }
        if (firstOn < 0) return null
        val ordered = expanded.drop(firstOn) + expanded.take(firstOn)
        val pts = mutableListOf<PathPointData>()
        var i = 0
        while (i < ordered.size) {
            val start = ordered[i]
            val next = ordered[(i + 1) % ordered.size]
            if (pts.isEmpty()) pts += cornerPoint(start.x, start.y)
            if (next.onCurve) {
                if (i + 1 < ordered.size) pts += cornerPoint(next.x, next.y)
                i += 1
            } else {
                val endIdx = (i + 2) % ordered.size
                val end = ordered[endIdx]
                val p0 = pts.last().p.coord
                val c1 = CoordData(p0.x + (2.0 / 3.0) * (next.x - p0.x), p0.y + (2.0 / 3.0) * (next.y - p0.y))
                val c2 = CoordData(end.x + (2.0 / 3.0) * (next.x - end.x), end.y + (2.0 / 3.0) * (next.y - end.y))
                pts[pts.lastIndex] = pts.last().copy(h2 = ControlPointData(c1, use = true))
                if (endIdx == 0) {
                    pts[0] = pts[0].copy(h1 = ControlPointData(c2, use = true))
                    break
                } else {
                    pts += PathPointData(
                        type = "corner",
                        p = ControlPointData(CoordData(end.x, end.y), use = true),
                        h1 = ControlPointData(c2, use = true),
                        h2 = ControlPointData(CoordData(end.x, end.y), use = false)
                    )
                    i += 2
                }
            }
        }
        return if (pts.size >= 2) PathData(name = name, pathPoints = pts) else null
    }

    private fun cornerPoint(x: Double, y: Double) = PathPointData(
        type = "corner",
        p = ControlPointData(CoordData(x, y), use = true),
        h1 = ControlPointData(CoordData(x, y), use = false),
        h2 = ControlPointData(CoordData(x, y), use = false)
    )

    private fun closeEnough(a: CoordData, x: Double, y: Double): Boolean =
        abs(a.x - x) < 0.01 && abs(a.y - y) < 0.01
}
