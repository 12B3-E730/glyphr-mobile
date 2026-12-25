package com.glyphrstudio.mobile.core.fontio

import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.ContextualRuleData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * Pure-JVM converter turning a FontFlux extracted JSON snapshot (produced by `FontFlux.open()`)
 * into a native [GlyphrProject]. Imports:
 * - Mapped base glyphs (command `M`/`L`/`Q`/`C`/`Z` incl. multi-subpath AND TrueType `{x,y,onCurve}` contours with exact implied midpoints & Q→C)
 * - Unencoded glyphs (`.init`, `.alt`, `.ssXX`, ligatures, arbitrary helpers) — preserved in rules or `components` instead of being dropped
 * - Ligatures (`liga`, `rlig`, `dlig`, `clig`, `ccmp`), multiple (`Type 2`), and alternate (`Type 3`) substitutions
 * - Positional joining forms (`init`, `medi`, `fina`, `isol`, `med2`, `fin2`, `fin3`)
 * - Contextual alternates (`calt`, `rclt`, `reverse`)
 * - Flat GPOS/kern pairs, Format 2 `kerningClasses` (`@kern_L...` / `@kern_R...`), and `features.GPOS`:
 *   - Type 1 negative `advanceWidth` reconstruction (`hmtx=0` + `xAdvance < 0`)
 *   - Type 3 (`curs`), Type 4 (`mark`), Type 6 (`mkmk`) canvas anchors
 *   - Type 7/8 contextual/sequence kerning
 * - Exact `upm`, `ascent`, `descent` (incl. `0`), `capHeight`, `xHeight`, `advanceHeight`, `topSideBearing`, and `TTB` if vertical tables exist
 */
object FontFluxJsonImporter {
    private val json = Json { ignoreUnknownKeys = true }
    private val LIGATURE_FEATURES = setOf("liga", "rlig", "dlig", "clig", "ccmp")
    private val POSITIONAL_FEATURES = mapOf(
        "init" to ("init" to "initial"),
        "medi" to ("medi" to "medial"),
        "fina" to ("fina" to "final"),
        "isol" to ("isol" to "isolated"),
        "med2" to ("med2" to "med2"),
        "fin2" to ("fin2" to "fin2"),
        "fin3" to ("fin3" to "fin3")
    )
    private const val MAX_CALT_RULES = 500
    private const val MAX_EXPAND_COMBOS = 16

    private data class ParsedGlyph(
        val index: Int,
        val name: String,
        val unicode: Int?,
        val unicodes: List<Int>,
        val advanceWidth: Double,
        val advanceHeight: Double?,
        val topSideBearing: Double?,
        val shapes: List<PathData>
    )

    fun toProject(extractedJson: String, exportFormat: String = "ttf"): GlyphrProject {
        val root = json.parseToJsonElement(extractedJson) as JsonObject
        val family = (root["family"]?.jsonPrimitive?.contentOrNull
            ?: root["familyName"]?.jsonPrimitive?.contentOrNull)?.ifBlank { null } ?: "Imported Font"
        val style = root["styleName"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "Regular"
        val upm = (root["unitsPerEm"]?.jsonPrimitive?.intOrNull ?: 1000).coerceIn(16, 16384)
        val ascender = root["ascender"]?.jsonPrimitive?.intOrNull ?: (upm * 0.8).toInt()
        val rawDescender = root["descender"]?.jsonPrimitive?.intOrNull
        val descender = rawDescender ?: -(upm * 0.2).toInt()
        val capHeight = root["capHeight"]?.jsonPrimitive?.intOrNull ?: (ascender * 0.88).toInt()
        val xHeight = root["xHeight"]?.jsonPrimitive?.intOrNull ?: (ascender * 0.62).toInt()
        val hasVertical = root["hasVertical"]?.jsonPrimitive?.booleanOrNull == true

        val parsedGlyphs = mutableListOf<ParsedGlyph>()
        val glyphsMap = linkedMapOf<String, GlyphData>()
        val glyphByName = mutableMapOf<String, ParsedGlyph>()
        val nameToCodePoint = mutableMapOf<String, Int>()
        val gidToItemId = mutableMapOf<Int, String>()
        val codePoints = mutableListOf<Int>()

        val glyphsArr = root["glyphs"] as? JsonArray ?: JsonArray(emptyList())
        glyphsArr.forEachIndexed { idx, el ->
            val gObj = el as? JsonObject ?: return@forEachIndexed
            val gIdx = gObj["index"]?.jsonPrimitive?.intOrNull ?: idx
            val gName = gObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val primaryUni = gObj["unicode"]?.jsonPrimitive?.intOrNull
            val allUnis = (gObj["unicodes"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.intOrNull }
                ?.filter { it in 0..0x10FFFF }
                ?.distinct()
                .orEmpty()
                .ifEmpty { if (primaryUni != null && primaryUni in 0..0x10FFFF) listOf(primaryUni) else emptyList() }
            val unicode = primaryUni ?: allUnis.firstOrNull()
            val advance = gObj["advanceWidth"]?.jsonPrimitive?.doubleOrNull ?: 0.0
            val advH = gObj["advanceHeight"]?.jsonPrimitive?.doubleOrNull
            val tsb = gObj["topSideBearing"]?.jsonPrimitive?.doubleOrNull
            val contours = gObj["contours"] as? JsonArray ?: JsonArray(emptyList())
            val paths = contours.flatMapIndexed { cIdx, cEl ->
                parseContours(cEl as? JsonArray ?: return@flatMapIndexed emptyList(), "Path ${cIdx + 1}")
            }

            val pg = ParsedGlyph(gIdx, gName, unicode, allUnis, advance, advH, tsb, paths)
            parsedGlyphs += pg
            if (gName.isNotEmpty() && gName !in glyphByName) {
                glyphByName[gName] = pg
            }
            for (cp in allUnis) {
                val id = canonicalGlyphId(cp)
                if (gName.isNotEmpty() && gName !in nameToCodePoint) nameToCodePoint[gName] = cp
                if (cp > 0) codePoints.add(cp)
                glyphsMap[id] = GlyphData(
                    id = id,
                    name = gName,
                    advanceWidth = advance,
                    advanceHeight = advH,
                    topSideBearing = tsb,
                    shapes = paths
                )
                if (gIdx !in gidToItemId) gidToItemId[gIdx] = id
            }
        }

        // Track unencoded glyphs consumed by rules so remaining unencoded glyphs are kept in `components`
        val consumedUnencodedNames = mutableSetOf<String>()

        // -------------------------------------------------------------------
        // GSUB Substitutions: liga / rlig / dlig / clig / ccmp, multiple, alternate, pos, calt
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

        fun resolveSlotCodePoints(slotEl: JsonElement?): List<Int> {
            val arr = slotEl as? JsonArray ?: return emptyList()
            return arr.mapNotNull { g ->
                val nm = g.jsonPrimitive.contentOrNull ?: return@mapNotNull null
                nameToCodePoint[nm]
            }.distinct()
        }

        fun resolveSlots(arrEl: JsonElement?): List<List<Int>> {
            val arr = arrEl as? JsonArray ?: return emptyList()
            return arr.map { resolveSlotCodePoints(it) }
        }

        fun addLigature(feature: String, compNames: List<String>, targetName: String) {
            val compCps = compNames.mapNotNull { nameToCodePoint[it] }
            if (compCps.size < 2 || compCps.size != compNames.size) return
            val dedupKey = Triple(feature, compCps, targetName)
            if (!seenLigKeys.add(dedupKey)) return
            val targetGlyph = glyphByName[targetName]
            consumedUnencodedNames += targetName
            val baseId = "liga-" + compCps.joinToString("-") { hexToken(it) }
            val id = if (baseId !in ligaturesMap) baseId else "$baseId-$feature-${ligaturesMap.size}"
            ligaturesMap[id] = GlyphData(
                id = id,
                name = targetName,
                advanceWidth = targetGlyph?.advanceWidth ?: (upm * 0.7),
                advanceHeight = targetGlyph?.advanceHeight,
                topSideBearing = targetGlyph?.topSideBearing,
                shapes = targetGlyph?.shapes.orEmpty(),
                gsub = compCps
            )
            if (targetGlyph != null && targetGlyph.unicodes.isEmpty()) gidToItemId[targetGlyph.index] = id
            ligatureFeatures[id] = feature
        }

        fun addPositional(rawFeature: String, fromName: String, toName: String) {
            val (tag, position) = POSITIONAL_FEATURES[rawFeature] ?: return
            val targetCp = nameToCodePoint[fromName] ?: return
            if (!seenPosKeys.add(targetCp to tag)) return
            val targetGlyph = glyphByName[toName]
            consumedUnencodedNames += toName
            val id = "pos-${hexToken(targetCp)}-$tag"
            positionalMap[id] = GlyphData(
                id = id,
                name = toName,
                advanceWidth = targetGlyph?.advanceWidth ?: (upm * 0.5),
                advanceHeight = targetGlyph?.advanceHeight,
                topSideBearing = targetGlyph?.topSideBearing,
                shapes = targetGlyph?.shapes.orEmpty(),
                positional = PositionalRuleData(target = targetCp, position = position)
            )
            if (targetGlyph != null && targetGlyph.unicodes.isEmpty()) gidToItemId[targetGlyph.index] = id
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
            consumedUnencodedNames += toName
            val id = "calt-${hexToken(targetCp)}-${contextualMap.size + 1}"
            contextualMap[id] = GlyphData(
                id = id,
                name = toName,
                advanceWidth = targetGlyph?.advanceWidth ?: (upm * 0.5),
                advanceHeight = targetGlyph?.advanceHeight,
                topSideBearing = targetGlyph?.topSideBearing,
                shapes = targetGlyph?.shapes.orEmpty(),
                contextual = ContextualRuleData(
                    target = targetCp,
                    backtrack = backtrackCps,
                    lookahead = lookaheadCps,
                    backtrackPattern = backtrackPattern,
                    lookaheadPattern = lookaheadPattern
                )
            )
            if (targetGlyph != null && targetGlyph.unicodes.isEmpty()) gidToItemId[targetGlyph.index] = id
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
                "multiple" -> {
                    val fromName = sObj["from"]?.jsonPrimitive?.contentOrNull ?: continue
                    val toNames = (sObj["to"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    val fromCp = nameToCodePoint[fromName] ?: continue
                    if (toNames.isEmpty()) continue
                    val id = "liga-mult-${hexToken(fromCp)}-${ligaturesMap.size + 1}"
                    ligaturesMap[id] = GlyphData(
                        id = id,
                        name = "${fromName}_mult",
                        gsub = listOf(fromCp),
                        gsubOut = toNames
                    )
                    ligatureFeatures[id] = if (feature in LIGATURE_FEATURES) feature else "ccmp"
                }
                "alternate" -> {
                    val fromName = sObj["from"]?.jsonPrimitive?.contentOrNull ?: continue
                    val altNames = (sObj["alternates"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    val fromCp = nameToCodePoint[fromName] ?: continue
                    val gid = canonicalGlyphId(fromCp)
                    val cur = glyphsMap[gid] ?: continue
                    glyphsMap[gid] = cur.copy(alternates = (cur.alternates + altNames).distinct())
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
                                    // Do not promote contextual ligatures to unconditional global ligatures (drops backtrack/lookahead).
                                    if (bSlots.isNotEmpty() || lSlots.isNotEmpty()) continue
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

        // Preserve ALL remaining unencoded glyphs (e.g. .init, .alt, .ss01, ligatures without GSUB) in components!
        val componentsMap = linkedMapOf<String, GlyphData>()
        for (pg in parsedGlyphs) {
            if (pg.index == 0 || pg.name == ".notdef") continue
            if (pg.unicodes.isNotEmpty()) continue
            if (pg.name in consumedUnencodedNames) continue
            val safeIdPart = pg.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "gid_${pg.index}" }
            val compId = if ("comp-$safeIdPart" !in componentsMap) "comp-$safeIdPart" else "comp-$safeIdPart-${pg.index}"
            componentsMap[compId] = GlyphData(
                id = compId,
                name = pg.name.ifBlank { "gid_${pg.index}" },
                advanceWidth = pg.advanceWidth,
                advanceHeight = pg.advanceHeight,
                topSideBearing = pg.topSideBearing,
                shapes = pg.shapes
            )
            gidToItemId[pg.index] = compId
        }

        // -------------------------------------------------------------------
        // GPOS / kern flat pairs, Format 2 kerningClasses, AND features.GPOS tables!
        // -------------------------------------------------------------------
        val classesMap = linkedMapOf<String, List<Int>>()
        val kerningMap = linkedMapOf<String, KernGroupData>()
        val anchorsMap = linkedMapOf<String, MutableList<GlyphAnchorData>>()
        val seenKernKeys = mutableSetOf<Triple<List<String>, List<String>, Int>>()

        fun addKernGroup(leftTokens: List<String>, rightTokens: List<String>, value: Double, featureTag: String = "kern") {
            if (leftTokens.isEmpty() || rightTokens.isEmpty() || abs(value) < 0.5) return
            val key = Triple(leftTokens, rightTokens, kotlin.math.round(value * 100.0).toInt())
            if (!seenKernKeys.add(key)) return
            kerningMap["kern-${kerningMap.size}"] = KernGroupData(
                leftGroup = leftTokens,
                rightGroup = rightTokens,
                value = value,
                featureTag = featureTag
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
            val localLeftMap = mutableMapOf<String, String>()
            val localRightMap = mutableMapOf<String, String>()

            fun registerClasses(obj: JsonObject?, target: MutableMap<String, String>) {
                if (obj == null) return
                for ((rawName, membersEl) in obj) {
                    val cleanName = rawName.removePrefix("@")
                    val members = (membersEl as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.let(nameToCodePoint::get) }
                        ?.distinct()
                        .orEmpty()
                    if (members.isEmpty()) continue
                    val classKey = if (cleanName !in classesMap) cleanName else "${cleanName}_t$tableIdx"
                    classesMap[classKey] = members
                    target[cleanName] = "@$classKey"
                }
            }
            registerClasses(leftObj, localLeftMap)
            registerClasses(rightObj, localRightMap)

            fun resolveKernToken(tok: String, map: Map<String, String>): List<String> =
                if (tok.startsWith("@")) {
                    val clsName = tok.removePrefix("@")
                    map[clsName]?.let(::listOf).orEmpty()
                } else {
                    nameToCodePoint[tok]?.let { listOf(hexToken(it)) }.orEmpty()
                }

            val pairsArr = kcObj["pairs"] as? JsonArray ?: return@forEachIndexed
            for (pEl in pairsArr) {
                val pObj = pEl as? JsonObject ?: continue
                val leftTok = pObj["left"]?.jsonPrimitive?.contentOrNull ?: continue
                val rightTok = pObj["right"]?.jsonPrimitive?.contentOrNull ?: continue
                val value = pObj["value"]?.jsonPrimitive?.doubleOrNull ?: continue
                addKernGroup(resolveKernToken(leftTok, localLeftMap), resolveKernToken(rightTok, localRightMap), value)
            }
        }

        // Parse features.GPOS for:
        // - Type 1 negative advanceWidth reconstruction (`hmtx=0` + `xAdvance < 0`)
        // - Type 2 pair adjustments (when flat kerning wasn't emitted)
        // - Type 3 cursive entry/exit anchors
        // - Type 4 mark-to-base anchors
        // - Type 6 mark-to-mark anchors
        // - Type 7/8 contextual/sequence kerning
        val featuresObj = root["features"] as? JsonObject
        val gposObj = featuresObj?.get("GPOS") as? JsonObject
        if (gposObj != null) {
            importGposFeatures(
                gposObj = gposObj,
                parsedGlyphs = parsedGlyphs,
                gidToItemId = gidToItemId,
                glyphsMap = glyphsMap,
                componentsMap = componentsMap,
                ligaturesMap = ligaturesMap,
                positionalMap = positionalMap,
                contextualMap = contextualMap,
                kerningMap = kerningMap,
                seenKernKeys = seenKernKeys,
                anchorsMap = anchorsMap,
                hexToken = ::hexToken
            )
        }

        val hasRtlPos = positionalMap.values.any { pos ->
            val cp = pos.positional?.target ?: 0
            cp in 0x0590..0x08FF
        }
        val direction = when {
            hasVertical -> WritingDirection.TTB
            hasRtlPos -> WritingDirection.RTL
            else -> WritingDirection.LTR
        }
        val neography = NeographyData(
            writingDirection = direction,
            scriptType = when {
                hasVertical -> "logographic"
                hasRtlPos -> "abjad"
                else -> "alphabet"
            },
            classes = classesMap,
            caltOrder = caltOrder,
            ligatureFeatures = ligatureFeatures,
            anchors = anchorsMap.mapValues { it.value.distinctBy { a -> a.name } }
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
            components = componentsMap,
            kerning = kerningMap,
            neography = neography
        )
    }

    private fun extractCoverageGids(covObj: JsonObject?): List<Int> {
        if (covObj == null) return emptyList()
        val fmt = covObj["format"]?.jsonPrimitive?.intOrNull ?: return emptyList()
        return when (fmt) {
            1 -> (covObj["glyphs"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty()
            2 -> {
                val ranges = covObj["ranges"] as? JsonArray ?: return emptyList()
                buildList {
                    for (rEl in ranges) {
                        val r = rEl as? JsonObject ?: continue
                        val start = r["startGlyphID"]?.jsonPrimitive?.intOrNull ?: continue
                        val end = r["endGlyphID"]?.jsonPrimitive?.intOrNull ?: continue
                        val safeStart = start.coerceAtLeast(0)
                        val safeEnd = end.coerceAtMost(65535)
                        if (safeStart <= safeEnd) {
                            for (g in safeStart..safeEnd) add(g)
                        }
                    }
                }
            }
            else -> emptyList()
        }
    }

    private fun importGposFeatures(
        gposObj: JsonObject,
        parsedGlyphs: List<ParsedGlyph>,
        gidToItemId: Map<Int, String>,
        glyphsMap: MutableMap<String, GlyphData>,
        componentsMap: MutableMap<String, GlyphData>,
        ligaturesMap: MutableMap<String, GlyphData>,
        positionalMap: MutableMap<String, GlyphData>,
        contextualMap: MutableMap<String, GlyphData>,
        kerningMap: MutableMap<String, KernGroupData>,
        seenKernKeys: MutableSet<Triple<List<String>, List<String>, Int>>,
        anchorsMap: MutableMap<String, MutableList<GlyphAnchorData>>,
        hexToken: (Int) -> String
    ) {
        val lookupsArr = ((gposObj["lookupList"] as? JsonObject)?.get("lookups") as? JsonArray) ?: return
        val parsedByGid = parsedGlyphs.associateBy { it.index }
        val featureRecords = ((gposObj["featureList"] as? JsonObject)?.get("featureRecords") as? JsonArray).orEmpty()
        val lookupToFeat = mutableMapOf<Int, String>()
        for (frEl in featureRecords) {
            val fr = frEl as? JsonObject ?: continue
            val tag = fr["featureTag"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() ?: continue
            val idxs = ((fr["feature"] as? JsonObject)?.get("lookupListIndices") as? JsonArray).orEmpty()
            for (iEl in idxs) {
                val li = iEl.jsonPrimitive.intOrNull ?: continue
                lookupToFeat.putIfAbsent(li, tag)
            }
        }

        fun applyNegativeAdvance(gid: Int, xAdv: Double) {
            if (xAdv >= 0.0) return
            val pg = parsedByGid[gid] ?: return
            if (pg.advanceWidth != 0.0) return
            val itemId = gidToItemId[gid] ?: return
            when {
                itemId in glyphsMap -> glyphsMap[itemId] = glyphsMap[itemId]!!.copy(advanceWidth = xAdv)
                itemId in componentsMap -> componentsMap[itemId] = componentsMap[itemId]!!.copy(advanceWidth = xAdv)
                itemId in ligaturesMap -> ligaturesMap[itemId] = ligaturesMap[itemId]!!.copy(advanceWidth = xAdv)
                itemId in positionalMap -> positionalMap[itemId] = positionalMap[itemId]!!.copy(advanceWidth = xAdv)
                itemId in contextualMap -> contextualMap[itemId] = contextualMap[itemId]!!.copy(advanceWidth = xAdv)
            }
        }

        fun gidToToken(gid: Int): String? {
            val pg = parsedByGid[gid] ?: return null
            val cp = pg.unicodes.firstOrNull()
            return if (cp != null && cp > 0) hexToken(cp) else pg.name.takeIf { it.isNotBlank() }
        }

        lookupsArr.forEachIndexed { lIdx, lEl ->
            val lookup = lEl as? JsonObject ?: return@forEachIndexed
            val lType = lookup["lookupType"]?.jsonPrimitive?.intOrNull ?: return@forEachIndexed
            val featTag = lookupToFeat[lIdx] ?: "kern"
            val subtables = lookup["subtables"] as? JsonArray ?: return@forEachIndexed

            for (stEl in subtables) {
                val st = stEl as? JsonObject ?: continue
                when (lType) {
                    1 -> { // SinglePos: reconstruct negative advanceWidth from `dist`
                        val cov = extractCoverageGids(st["coverage"] as? JsonObject)
                        val fmt = st["format"]?.jsonPrimitive?.intOrNull ?: continue
                        if (fmt == 1) {
                            val vr = st["valueRecord"] as? JsonObject ?: continue
                            val xAdv = vr["xAdvance"]?.jsonPrimitive?.doubleOrNull ?: continue
                            if (featTag == "dist" && xAdv < 0.0) {
                                cov.forEach { applyNegativeAdvance(it, xAdv) }
                            }
                        } else if (fmt == 2) {
                            val recs = st["valueRecords"] as? JsonArray ?: continue
                            cov.forEachIndexed { i, gid ->
                                val vr = recs.getOrNull(i) as? JsonObject ?: return@forEachIndexed
                                val xAdv = vr["xAdvance"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                                if (featTag == "dist" && xAdv < 0.0) {
                                    applyNegativeAdvance(gid, xAdv)
                                }
                            }
                        }
                    }
                    2 -> { // PairPos Format 1 (preserve pairs not already imported via flat kerning)
                        if ((st["format"]?.jsonPrimitive?.intOrNull ?: 0) != 1) continue
                        val cov = extractCoverageGids(st["coverage"] as? JsonObject)
                        val pairSets = st["pairSets"] as? JsonArray ?: continue
                        cov.forEachIndexed { i, firstGid ->
                            val lTok = gidToToken(firstGid) ?: return@forEachIndexed
                            val recs = pairSets.getOrNull(i) as? JsonArray ?: return@forEachIndexed
                            for (rEl in recs) {
                                val rObj = rEl as? JsonObject ?: continue
                                val secondGid = rObj["secondGlyph"]?.jsonPrimitive?.intOrNull ?: continue
                                val rTok = gidToToken(secondGid) ?: continue
                                val v1 = rObj["value1"] as? JsonObject
                                val xAdv = v1?.get("xAdvance")?.jsonPrimitive?.doubleOrNull ?: 0.0
                                val dx = v1?.get("xPlacement")?.jsonPrimitive?.doubleOrNull ?: 0.0
                                val dy = v1?.get("yPlacement")?.jsonPrimitive?.doubleOrNull ?: 0.0
                                if (abs(xAdv) < 0.5 && abs(dx) < 0.5 && abs(dy) < 0.5) continue
                                val key = Triple(listOf(lTok), listOf(rTok), kotlin.math.round(xAdv * 100.0).toInt())
                                if (seenKernKeys.add(key)) {
                                    kerningMap["kern-${kerningMap.size}"] = KernGroupData(
                                        leftGroup = listOf(lTok),
                                        rightGroup = listOf(rTok),
                                        value = xAdv,
                                        deltaX = dx,
                                        deltaY = dy,
                                        featureTag = featTag.takeIf { it in setOf("kern", "vkrn", "dist") } ?: "kern"
                                    )
                                }
                            }
                        }
                    }
                    3 -> { // CursivePos -> entry/exit anchors
                        val cov = extractCoverageGids(st["coverage"] as? JsonObject)
                        val recs = st["entryExitRecords"] as? JsonArray ?: continue
                        cov.forEachIndexed { i, gid ->
                            val itemId = gidToItemId[gid] ?: return@forEachIndexed
                            val rec = recs.getOrNull(i) as? JsonObject ?: return@forEachIndexed
                            (rec["entryAnchor"] as? JsonObject)?.let { ea ->
                                val x = ea["xCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@let
                                val y = ea["yCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@let
                                anchorsMap.getOrPut(itemId) { mutableListOf() }.add(GlyphAnchorData("entry", x, y, "entry"))
                            }
                            (rec["exitAnchor"] as? JsonObject)?.let { xa ->
                                val x = xa["xCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@let
                                val y = xa["yCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@let
                                anchorsMap.getOrPut(itemId) { mutableListOf() }.add(GlyphAnchorData("exit", x, y, "exit"))
                            }
                        }
                    }
                    4 -> { // MarkBasePos -> mark (_top/_bottom) & base (top/bottom) anchors
                        val markCov = extractCoverageGids(st["markCoverage"] as? JsonObject)
                        val baseCov = extractCoverageGids(st["baseCoverage"] as? JsonObject)
                        val markArr = st["markArray"] as? JsonArray ?: continue
                        val baseArr = st["baseArray"] as? JsonArray ?: continue
                        val markCount = st["markClassCount"]?.jsonPrimitive?.intOrNull ?: 1
                        val clsNames = (0 until markCount).map { idx ->
                            when {
                                lIdx == 0 && idx == 0 -> "top"
                                lIdx == 0 && idx == 1 -> "bottom"
                                else -> "l${lIdx}_a$idx"
                            }
                        }
                        markCov.forEachIndexed { i, gid ->
                            val itemId = gidToItemId[gid] ?: return@forEachIndexed
                            val mRec = markArr.getOrNull(i) as? JsonObject ?: return@forEachIndexed
                            val cls = mRec["markClass"]?.jsonPrimitive?.intOrNull ?: 0
                            val ma = mRec["markAnchor"] as? JsonObject ?: return@forEachIndexed
                            val x = ma["xCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                            val y = ma["yCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                            val nm = "_${clsNames.getOrElse(cls) { "l${lIdx}_a$cls" }}"
                            anchorsMap.getOrPut(itemId) { mutableListOf() }.add(GlyphAnchorData(nm, x, y, "mark"))
                        }
                        baseCov.forEachIndexed { i, gid ->
                            val itemId = gidToItemId[gid] ?: return@forEachIndexed
                            val row = baseArr.getOrNull(i) as? JsonArray ?: return@forEachIndexed
                            row.forEachIndexed { cls, baEl ->
                                val ba = baEl as? JsonObject ?: return@forEachIndexed
                                val x = ba["xCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                                val y = ba["yCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                                val nm = clsNames.getOrElse(cls) { "l${lIdx}_a$cls" }
                                anchorsMap.getOrPut(itemId) { mutableListOf() }.add(GlyphAnchorData(nm, x, y, "base"))
                            }
                        }
                    }
                    6 -> { // MarkMarkPos (mkmk)
                        val m1Cov = extractCoverageGids(st["mark1Coverage"] as? JsonObject)
                        val m2Cov = extractCoverageGids(st["mark2Coverage"] as? JsonObject)
                        val m1Arr = st["mark1Array"] as? JsonArray ?: continue
                        val m2Arr = st["mark2Array"] as? JsonArray ?: continue
                        val markCount = st["markClassCount"]?.jsonPrimitive?.intOrNull ?: 1
                        val clsNames = (0 until markCount).map { idx -> "mkmk_${lIdx}_$idx" }
                        m1Cov.forEachIndexed { i, gid ->
                            val itemId = gidToItemId[gid] ?: return@forEachIndexed
                            val mRec = m1Arr.getOrNull(i) as? JsonObject ?: return@forEachIndexed
                            val cls = mRec["markClass"]?.jsonPrimitive?.intOrNull ?: 0
                            val ma = mRec["markAnchor"] as? JsonObject ?: return@forEachIndexed
                            val x = ma["xCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                            val y = ma["yCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                            val nm = "_${clsNames.getOrElse(cls) { "mkmk_${lIdx}_$cls" }}"
                            anchorsMap.getOrPut(itemId) { mutableListOf() }.add(GlyphAnchorData(nm, x, y, "mark"))
                        }
                        m2Cov.forEachIndexed { i, gid ->
                            val itemId = gidToItemId[gid] ?: return@forEachIndexed
                            val row = m2Arr.getOrNull(i) as? JsonArray ?: return@forEachIndexed
                            row.forEachIndexed { cls, maEl ->
                                val ma = maEl as? JsonObject ?: return@forEachIndexed
                                val x = ma["xCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                                val y = ma["yCoordinate"]?.jsonPrimitive?.doubleOrNull ?: return@forEachIndexed
                                val nm = clsNames.getOrElse(cls) { "mkmk_${lIdx}_$cls" }
                                anchorsMap.getOrPut(itemId) { mutableListOf() }.add(GlyphAnchorData(nm, x, y, "base"))
                            }
                        }
                    }
                    7, 8 -> { // Contextual / Chaining Contextual Positioning Format 3
                        val fmt = st["format"]?.jsonPrimitive?.intOrNull ?: continue
                        if (fmt != 3) continue
                        val inputCovs = (if (lType == 8) st["inputCoverages"] else st["coverages"]) as? JsonArray ?: continue
                        val backCovs = if (lType == 8) (st["backtrackCoverages"] as? JsonArray).orEmpty() else emptyList()
                        val aheadCovs = if (lType == 8) (st["lookaheadCoverages"] as? JsonArray).orEmpty() else emptyList()
                        val records = st["seqLookupRecords"] as? JsonArray ?: continue

                        fun covToSlot(cEl: JsonElement?): String? {
                            val gids = extractCoverageGids(cEl as? JsonObject)
                            val toks = gids.mapNotNull(::gidToToken)
                            return if (toks.isEmpty()) null else if (toks.size == 1) toks[0] else toks.joinToString(" & ")
                        }

                        val seqSlotsRaw = inputCovs.map(::covToSlot)
                        val bSlotsRaw = backCovs.reversed().map(::covToSlot)
                        val lSlotsRaw = aheadCovs.map(::covToSlot)
                        if (seqSlotsRaw.any { it == null } || bSlotsRaw.any { it == null } || lSlotsRaw.any { it == null }) continue
                        val seqSlots = seqSlotsRaw.filterNotNull()
                        val bSlots = bSlotsRaw.filterNotNull()
                        val lSlots = lSlotsRaw.filterNotNull()
                        if (seqSlots.isEmpty()) continue

                        for (recEl in records) {
                            val rec = recEl as? JsonObject ?: continue
                            val targetLookupIdx = rec["lookupListIndex"]?.jsonPrimitive?.intOrNull ?: continue
                            val targetLookup = lookupsArr.getOrNull(targetLookupIdx) as? JsonObject ?: continue
                            val tSubs = targetLookup["subtables"] as? JsonArray ?: continue
                            for (tSubEl in tSubs) {
                                val tSub = tSubEl as? JsonObject ?: continue
                                val vr = (tSub["valueRecord"] as? JsonObject)
                                    ?: (tSub["valueRecords"] as? JsonArray)?.firstOrNull() as? JsonObject
                                    ?: continue
                                val xAdv = vr["xAdvance"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                                val dx = vr["xPlacement"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                                val dy = vr["yPlacement"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                                if (xAdv != 0.0 || dx != 0.0 || dy != 0.0) {
                                    kerningMap["kern-${kerningMap.size}"] = KernGroupData(
                                        sequence = seqSlots,
                                        backtrackPattern = bSlots,
                                        lookaheadPattern = lSlots,
                                        value = xAdv,
                                        deltaX = dx,
                                        deltaY = dy,
                                        featureTag = featTag.takeIf { it in setOf("kern", "vkrn", "dist") } ?: "kern"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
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

    private fun parseContours(arr: JsonArray, name: String): List<PathData> {
        if (arr.isEmpty()) return emptyList()
        val first = arr[0] as? JsonObject ?: return emptyList()
        return if (first.containsKey("type")) {
            parseCommandContours(arr, name)
        } else {
            listOfNotNull(parsePointContour(arr, name))
        }
    }

    /** Handles single or multiple `M` subpaths, exact `Q`→`C` conversion, `C`, `L`, and closing `Z`. */
    private fun parseCommandContours(arr: JsonArray, baseName: String): List<PathData> {
        val out = mutableListOf<PathData>()
        var pts = mutableListOf<PathPointData>()

        fun flush() {
            if (pts.size >= 2 && closeEnough(pts.first().p.coord, pts.last().p.coord.x, pts.last().p.coord.y)) {
                val last = pts.removeAt(pts.lastIndex)
                if (last.h1.use) {
                    pts[0] = pts[0].copy(h1 = last.h1)
                }
            }
            if (pts.size >= 2) {
                val label = if (out.isEmpty()) baseName else "$baseName.${out.size + 1}"
                out += PathData(name = label, pathPoints = pts)
            }
            pts = mutableListOf()
        }

        for (el in arr) {
            val cmd = el as? JsonObject ?: continue
            val type = cmd["type"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: continue
            when (type) {
                "M" -> {
                    val x = cmd["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val y = cmd["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                    if (pts.isNotEmpty()) flush()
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
                "Z" -> if (pts.isNotEmpty()) flush()
            }
        }
        if (pts.isNotEmpty()) flush()
        return out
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
        if (pts.size >= 2) {
            val firstPt = pts.first().p.coord
            val lastPt = pts.last().p.coord
            if (kotlin.math.hypot(lastPt.x - firstPt.x, lastPt.y - firstPt.y) <= 1e-3 && !pts.last().h2.use) {
                if (pts.last().h1.use && !pts[0].h1.use) {
                    pts[0] = pts[0].copy(h1 = pts.last().h1)
                }
                pts.removeAt(pts.lastIndex)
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
