package com.glyphrstudio.mobile.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Parses a Unicode code point from strings like "0x4F", "0x004f", "U+E000", or "79".
 */
fun parseCodePointToken(raw: String): Int? {
    val s = raw.trim()
    if (s.isEmpty()) return null
    val parsed = when {
        s.startsWith("0x", ignoreCase = true) -> s.substring(2).toIntOrNull(16)
        s.startsWith("U+", ignoreCase = true) -> s.substring(2).toIntOrNull(16)
        else -> s.toIntOrNull() ?: s.toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
    }
    return parsed?.takeIf { it in 0..0x10FFFF }
}

/**
 * Canonical glyph key format used across Glyphr Mobile ("glyph-0x41", "glyph-0xE000").
 */
fun canonicalGlyphId(codePoint: Int): String =
    "glyph-0x${codePoint.toString(16).uppercase()}"

/**
 * Parses Glyphr Studio 2 character range bounds which may be hex strings ("0x20", "U+E000")
 * or plain/floating numbers (32, 32.0). Encodes canonically as uppercase hex strings ("0x20").
 */
object HexOrIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("HexOrInt", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Int {
        val raw = if (decoder is JsonDecoder) {
            val el = decoder.decodeJsonElement()
            if (el is JsonPrimitive) el.contentOrNull ?: "0" else "0"
        } else {
            decoder.decodeString()
        }
        return parseCodePointToken(raw) ?: 0
    }

    override fun serialize(encoder: Encoder, value: Int) {
        encoder.encodeString("0x${value.toString(16).uppercase()}")
    }
}

/**
 * Parses ligature gsub arrays containing integers ([112, 39]) or hex strings (["0x70", "0x27"]).
 */
object GsubListSerializer : KSerializer<List<Int>> {
    private val delegate = ListSerializer(Int.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): List<Int> {
        if (decoder !is JsonDecoder) return delegate.deserialize(decoder)
        val el = decoder.decodeJsonElement()
        if (el !is JsonArray) return emptyList()
        return el.mapNotNull { item ->
            val p = item as? JsonPrimitive ?: return@mapNotNull null
            p.intOrNull ?: p.contentOrNull?.let { s ->
                parseCodePointToken(s) ?: s.takeIf { it.codePointCount(0, it.length) == 1 }?.codePointAt(0)
            }
        }
    }

    override fun serialize(encoder: Encoder, value: List<Int>) {
        delegate.serialize(encoder, value)
    }
}

/**
 * Safely deserializes WritingDirection, falling back to LTR for unknown/legacy values
 * such as removed "boustrophedon".
 */
object WritingDirectionSerializer : KSerializer<WritingDirection> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("WritingDirection", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): WritingDirection {
        val raw = if (decoder is JsonDecoder) {
            val el = decoder.decodeJsonElement()
            (el as? JsonPrimitive)?.contentOrNull
        } else {
            decoder.decodeString()
        }?.lowercase()?.trim()
        return when (raw) {
            "rtl" -> WritingDirection.RTL
            "ttb" -> WritingDirection.TTB
            else -> WritingDirection.LTR
        }
    }

    override fun serialize(encoder: Encoder, value: WritingDirection) {
        val name = when (value) {
            WritingDirection.LTR -> "ltr"
            WritingDirection.RTL -> "rtl"
            WritingDirection.TTB -> "ttb"
        }
        encoder.encodeString(name)
    }
}

/**
 * Polymorphic serializer for Glyphr Studio 2 shapes without requiring a "type" discriminator:
 * objects containing "link" deserialize as ComponentInstanceData; otherwise PathData.
 */
object GlyphShapeSerializer : KSerializer<GlyphShapeData> {
    override val descriptor: SerialDescriptor =
        buildJsonObjectDescriptor("GlyphShapeData")

    override fun deserialize(decoder: Decoder): GlyphShapeData {
        require(decoder is JsonDecoder)
        val obj = decoder.decodeJsonElement().jsonObject
        val isComponent = obj.containsKey("link") || obj["objType"]?.jsonPrimitive?.contentOrNull == "ComponentInstance"
        return if (isComponent) {
            decoder.json.decodeFromJsonElement(ComponentInstanceData.serializer(), obj)
        } else {
            decoder.json.decodeFromJsonElement(PathData.serializer(), obj)
        }
    }

    override fun serialize(encoder: Encoder, value: GlyphShapeData) {
        require(encoder is JsonEncoder)
        val el: JsonElement = when (value) {
            is PathData -> encoder.json.encodeToJsonElement(PathData.serializer(), value)
            is ComponentInstanceData -> encoder.json.encodeToJsonElement(ComponentInstanceData.serializer(), value)
        }
        encoder.encodeJsonElement(el)
    }
}

private fun buildJsonObjectDescriptor(name: String): SerialDescriptor =
    JsonObject.serializer().descriptor

@Serializable
data class GlyphrProject(
    val settings: ProjectSettingsWrapper = ProjectSettingsWrapper(),
    val glyphs: Map<String, GlyphData> = emptyMap(),
    val ligatures: Map<String, GlyphData> = emptyMap(),
    val contextualAlternatives: Map<String, GlyphData> = emptyMap(),
    val positionalAlternatives: Map<String, GlyphData> = emptyMap(),
    val components: Map<String, GlyphData> = emptyMap(),
    val kerning: Map<String, KernGroupData> = emptyMap(),
    val neography: NeographyData = NeographyData(),
    val extras: Map<String, JsonElement> = emptyMap(),
    val axes: List<FontAxisData> = emptyList(),
    val masters: List<FontMasterData> = emptyList(),
    val palette: List<String> = emptyList()
) {
    fun getItem(id: String): GlyphData? = when {
        id.startsWith("glyph-") -> glyphs[id] ?: run {
            val cp = parseCodePointToken(id.removePrefix("glyph-"))
            if (cp != null) glyphs[canonicalGlyphId(cp)] else null
        }
        id.startsWith("liga-") -> ligatures[id]
        id.startsWith("calt-") -> contextualAlternatives[id]
        id.startsWith("pos-") -> positionalAlternatives[id]
        id.startsWith("comp-") -> components[id]
        else -> glyphs[id] ?: components[id] ?: ligatures[id] ?: contextualAlternatives[id] ?: positionalAlternatives[id]
    }

    fun getGlyphByCodePoint(cp: Int): GlyphData? = glyphs[canonicalGlyphId(cp)]

    fun withUpdatedItem(item: GlyphData): GlyphrProject = when {
        item.id.startsWith("glyph-") -> copy(glyphs = glyphs + (item.id to item))
        item.id.startsWith("liga-") -> copy(ligatures = ligatures + (item.id to item))
        item.id.startsWith("calt-") -> copy(contextualAlternatives = contextualAlternatives + (item.id to item))
        item.id.startsWith("pos-") -> copy(positionalAlternatives = positionalAlternatives + (item.id to item))
        item.id.startsWith("comp-") -> copy(components = components + (item.id to item))
        item.id in glyphs -> copy(glyphs = glyphs + (item.id to item))
        item.id in components -> copy(components = components + (item.id to item))
        item.id in ligatures -> copy(ligatures = ligatures + (item.id to item))
        item.id in contextualAlternatives -> copy(contextualAlternatives = contextualAlternatives + (item.id to item))
        item.id in positionalAlternatives -> copy(positionalAlternatives = positionalAlternatives + (item.id to item))
        else -> this
    }

    val totalDrawnGlyphs: Int
        get() = glyphs.values.count { it.shapes.isNotEmpty() }

    companion object {
        fun fromTemplate(
            name: String,
            template: ScriptTemplate,
            fontMetrics: FontMeta? = null
        ): GlyphrProject {
            val cleanName = name.ifBlank { "My Script" }
            val id = "g2_" + (1..10).map { "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".random() }.joinToString("")
            val baseFont = fontMetrics ?: FontMeta()
            val safeUpm = baseFont.upm.coerceIn(16, 16384)
            val resolvedFont = baseFont.copy(
                family = cleanName,
                style = baseFont.style.ifBlank { "Regular" },
                upm = safeUpm,
                defaultAdvanceWidth = (baseFont.defaultAdvanceWidth ?: kotlin.math.round(safeUpm * 0.55).toInt())
                    .coerceIn(0, 65535)
            )
            return GlyphrProject(
                settings = ProjectSettingsWrapper(
                    project = ProjectMeta(
                        name = cleanName,
                        id = id,
                        latestVersion = "2.10.9",
                        initialVersion = "2.10.9",
                        exportFormat = "ttf",
                        characterRanges = listOf(template.range)
                    ),
                    font = resolvedFont
                ),
                neography = NeographyData(
                    writingDirection = template.direction,
                    scriptType = template.scriptType,
                    shapingOrder = template.shapingOrder
                )
            )
        }
    }
}

@Serializable
data class ProjectSettingsWrapper(
    val project: ProjectMeta = ProjectMeta(),
    val app: AppSettings = AppSettings(),
    val font: FontMeta = FontMeta()
)

@Serializable
data class ProjectMeta(
    val name: String = "My Script",
    val latestVersion: String = "2.10.9",
    val initialVersion: String = "2.10.9",
    val id: String = "g2_DEFAULT",
    val exportFormat: String = "ttf",
    val characterRanges: List<CharacterRangeData> = listOf(
        CharacterRangeData(name = "My Script (PUA 64)", begin = 0xE000, end = 0xE03F)
    )
)

@Serializable
data class CharacterRangeData(
    val name: String = "",
    @Serializable(with = HexOrIntSerializer::class) val begin: Int = 0x20,
    @Serializable(with = HexOrIntSerializer::class) val end: Int = 0x7F,
    val enabled: Boolean = true
) {
    val size: Int get() = (end - begin + 1).coerceAtLeast(0)
    fun contains(codePoint: Int): Boolean = codePoint in begin..end
}

@Serializable
data class AppSettings(
    val stopPageNavigation: Boolean = true,
    val autoSave: Boolean = true,
    val canvasDisplayModeFilled: Boolean = true,
    val showNonCharPoints: Boolean = false,
    val exportLigatures: Boolean = true,
    val exportContextualAlternatives: Boolean = true,
    val exportPositionalAlternatives: Boolean = true,
    val exportKerning: Boolean = true,
    val exportUneditedItems: Boolean = true,
    val exportRemoveOverlap: Boolean = true,
    val guides: GuideSettings = GuideSettings(),
    val livePreviews: List<JsonObject> = emptyList(),
    val exportAutoHint: Boolean = true
)

@Serializable
data class CustomGuideData(
    val id: String = "",
    val axis: String = "h", // "h" horizontal | "v" vertical | "a" angled/italic
    val position: Double = 0.0,
    val angleDeg: Double = 0.0, // clockwise from vertical for "a" (matches italic slant)
    val label: String = "",
    val locked: Boolean = false
)

@Serializable
data class GuideSettings(
    val drawGuidesOnTop: Boolean = false,
    val systemShowGuides: Boolean = true,
    val systemShowLabels: Boolean = false,
    val systemTransparency: Int = 70,
    val systemGuides: List<String> = listOf("baseline", "leftSide", "rightSide"),
    val gridShow: Boolean = true,
    val gridTransparency: Int = 90,
    val gridDivisions: Int = 20,
    val gridSnap: Boolean = true,
    val showOvershoot: Boolean = true,
    val showCurvatureComb: Boolean = false,
    val curvatureCombScale: Double = 1.0,
    val customGuides: List<CustomGuideData> = emptyList()
)

@Serializable
data class FontMeta(
    val family: String = "My Script",
    val style: String = "Regular",
    val version: String = "1.0",
    val description: String = "",
    val panose: String = "0 0 0 0 0 0 0 0 0 0",
    val upm: Int = 1000,
    val ascent: Int = 800,
    val descent: Int = -200,
    val capHeight: Int = 700,
    val xHeight: Int = 500,
    val overshoot: Int = 20,
    val lineGap: Int = 0,
    val defaultAdvanceWidth: Int? = null,
    val weight: Int = 400,
    val italicAngle: Double = 0.0,
    val designer: String = "",
    val license: String = ""
) {
    /** Universal default advance width used for new glyphs, rules, and uncreated glyphs in shaping/export. */
    fun resolvedDefaultAdvanceWidth(): Double =
        (defaultAdvanceWidth ?: kotlin.math.round(upm.coerceIn(16, 16384) * 0.55).toInt()).toDouble()

    /** Returns a copy of these metrics proportionally scaled to [newUpm]. */
    fun scaledForUpm(newUpm: Int): FontMeta {
        val safeOld = upm.coerceAtLeast(16).toDouble()
        val safeNew = newUpm.coerceIn(16, 16384)
        val ratio = safeNew / safeOld
        fun s(v: Int) = kotlin.math.round(v * ratio).toInt()
        val curAdv = defaultAdvanceWidth ?: kotlin.math.round(safeOld * 0.55).toInt()
        return copy(
            upm = safeNew,
            ascent = s(ascent),
            descent = s(descent),
            capHeight = s(capHeight),
            xHeight = s(xHeight),
            overshoot = s(overshoot).coerceAtLeast(0),
            lineGap = s(lineGap),
            defaultAdvanceWidth = s(curAdv).coerceIn(0, 65535)
        )
    }
}

@Serializable
data class FontAxisData(
    val tag: String = "wght",
    val name: String = "Weight",
    val min: Double = 100.0,
    val default: Double = 400.0,
    val max: Double = 900.0,
    val hidden: Boolean = false
)

@Serializable
data class FontMasterData(
    val id: String = "master-regular",
    val name: String = "Regular",
    val location: Map<String, Double> = emptyMap(),
    val ascent: Int? = null,
    val descent: Int? = null,
    val capHeight: Int? = null,
    val xHeight: Int? = null
)

@Serializable
data class GlyphLayerData(
    val masterId: String = "",
    val advanceWidth: Double = 500.0,
    val shapes: List<@Serializable(with = GlyphShapeSerializer::class) GlyphShapeData> = emptyList()
)

@Serializable
data class GlyphData(
    val id: String = "",
    val name: String = "",
    val advanceWidth: Double = 500.0,
    val shapes: List<@Serializable(with = GlyphShapeSerializer::class) GlyphShapeData> = emptyList(),
    @Serializable(with = GsubListSerializer::class) val gsub: List<Int> = emptyList(),
    val gsubPattern: List<String> = emptyList(),
    val gsubOut: List<String> = emptyList(),
    val alternates: List<String> = emptyList(),
    val ligCarets: List<Int> = emptyList(),
    val advanceHeight: Double? = null,
    val topSideBearing: Double? = null,
    val gsubExclude: String = "",
    val gsubExcludeBacktrack: String = "",
    val gsubExcludeLookahead: String = "",
    val contextual: ContextualRuleData? = null,
    val positional: PositionalRuleData? = null,
    val lsbLink: String? = null,
    val rsbLink: String? = null,
    val customGuides: List<CustomGuideData> = emptyList(),
    val layers: Map<String, GlyphLayerData> = emptyMap()
) {
    val effectiveGsubSlots: List<String>
        get() = gsubPattern.ifEmpty { gsub.map { "0x${it.toString(16).uppercase()}" } }

    val codePoint: Int?
        get() = if (id.startsWith("glyph-")) {
            parseCodePointToken(id.removePrefix("glyph-"))
        } else {
            null
        }

    val displayChar: String
        get() {
            val cp = codePoint ?: positional?.target?.takeIf { it > 0 } ?: contextual?.target?.takeIf { it > 0 }
            return if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else ""
        }

    val hexLabel: String
        get() {
            val cp = codePoint ?: positional?.target?.takeIf { it > 0 } ?: contextual?.target?.takeIf { it > 0 }
            return if (cp != null && cp in 0..0x10FFFF) "U+${cp.toString(16).uppercase().padStart(4, '0')}" else id
        }
}

@Serializable
data class ContextualRuleData(
    val target: Int = 0,
    val backtrack: List<Int> = emptyList(),
    val lookahead: List<Int> = emptyList(),
    val targetPattern: String = "",
    val backtrackPattern: List<String> = emptyList(),
    val lookaheadPattern: List<String> = emptyList(),
    val exclude: String = "",
    val excludeBacktrack: String = "",
    val excludeLookahead: String = ""
) {
    val effectiveTargetSlot: String
        get() = targetPattern.ifBlank { if (target > 0) "0x${target.toString(16).uppercase()}" else "" }

    val effectiveBacktrackSlots: List<String>
        get() = backtrackPattern.ifEmpty { backtrack.map { "0x${it.toString(16).uppercase()}" } }

    val effectiveLookaheadSlots: List<String>
        get() = lookaheadPattern.ifEmpty { lookahead.map { "0x${it.toString(16).uppercase()}" } }
}

@Serializable
data class PositionalRuleData(
    val target: Int = 0,
    val position: String = "initial" // initial | medial | final | isolated
)

@Serializable(with = GlyphShapeSerializer::class)
sealed interface GlyphShapeData {
    val name: String
}

@Serializable
data class PathData(
    override val name: String = "Path",
    val pathPoints: List<PathPointData> = emptyList(),
    val winding: Int = 0,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val isClosed: Boolean = true,
    val colorIndex: Int? = null
) : GlyphShapeData

@Serializable
enum class ScaleAnchor {
    @SerialName("baseline") BASELINE,
    @SerialName("center") CENTER,
    @SerialName("origin") ORIGIN
}

@Serializable
data class ComponentInstanceData(
    override val name: String = "Component Instance",
    val link: String = "",
    val translateX: Double = 0.0,
    val translateY: Double = 0.0,
    val resizeWidth: Double = 0.0,
    val resizeHeight: Double = 0.0,
    val isFlippedNS: Boolean = false,
    val isFlippedEW: Boolean = false,
    val reverseWinding: Boolean = false,
    val rotation: Double = 0.0,
    val rotateFirst: Boolean = false,
    val scaleX: Double = 1.0,
    val scaleY: Double = 1.0,
    val scaleAnchor: ScaleAnchor = ScaleAnchor.CENTER,
    val keepStrokeWidth: Boolean = false,
    val colorIndex: Int? = null
) : GlyphShapeData

@Serializable
data class PathPointData(
    val type: String = "corner", // corner | flat | symmetric
    val p: ControlPointData = ControlPointData(),
    val h1: ControlPointData = ControlPointData(use = false),
    val h2: ControlPointData = ControlPointData(use = false)
)

@Serializable
data class ControlPointData(
    val coord: CoordData = CoordData(),
    val use: Boolean = true,
    val xLock: Boolean = false,
    val yLock: Boolean = false
) {
    fun effectiveX(anchor: CoordData): Double = if (use) coord.x else anchor.x
    fun effectiveY(anchor: CoordData): Double = if (use) coord.y else anchor.y
}

@Serializable
data class CoordData(
    val x: Double = 0.0,
    val y: Double = 0.0
)

@Serializable
data class KernGroupData(
    val leftGroup: List<String> = emptyList(),
    val rightGroup: List<String> = emptyList(),
    val value: Double = 0.0,
    /** Multi-glyph or class sequence (e.g. `["f", "i"]` or `["@c", "@v", "@x"]`). When >2 items or contextual, compiles to GPOS Type 7/8. */
    val sequence: List<String> = emptyList(),
    val backtrackPattern: List<String> = emptyList(),
    val lookaheadPattern: List<String> = emptyList(),
    /** Optional conditional positioning nudges (`dist`/`kern`/`vkrn`). */
    val deltaX: Double = 0.0,
    val deltaY: Double = 0.0,
    val deltaAdvance: Double = 0.0,
    /** OpenType GPOS feature tag: `"kern"`, `"vkrn"`, or `"dist"`. */
    val featureTag: String = "kern"
) {
    val isContextualOrSequence: Boolean
        get() = sequence.size > 2 || backtrackPattern.isNotEmpty() || lookaheadPattern.isNotEmpty() ||
            (sequence.size == 1 && (value != 0.0 || deltaX != 0.0 || deltaY != 0.0 || deltaAdvance != 0.0))

    val effectiveSequenceSlots: List<String>
        get() = sequence.ifEmpty {
            if (leftGroup.size == 1 && rightGroup.size == 1) listOf(leftGroup[0], rightGroup[0])
            else emptyList()
        }
}

// ---------------------------------------------------------------------------
// Neography Extension (stored under top-level "neography" for upstream GS2 safety)
// ---------------------------------------------------------------------------

@Serializable(with = WritingDirectionSerializer::class)
enum class WritingDirection {
    @SerialName("ltr") LTR,
    @SerialName("rtl") RTL,
    @SerialName("ttb") TTB
}

@Serializable
enum class JoiningType {
    @SerialName("dual") DUAL,
    @SerialName("right") RIGHT,
    @SerialName("left") LEFT,
    @SerialName("non") NON
}

@Serializable
enum class SymmetryMode {
    @SerialName("none") NONE,
    @SerialName("vertical") VERTICAL,
    @SerialName("horizontal") HORIZONTAL,
    @SerialName("radial") RADIAL
}

@Serializable
data class GlyphAnchorData(
    val name: String = "top",
    val x: Double = 250.0,
    val y: Double = 720.0,
    val kind: String = "base" // base | mark | entry | exit
) {
    val resolvedKind: String
        get() = when {
            name.startsWith("_") -> "mark"
            name.equals("entry", ignoreCase = true) -> "entry"
            name.equals("exit", ignoreCase = true) -> "exit"
            else -> kind
        }
}

@Serializable
data class NeographyGuideSettings(
    val joiningHeight: Double? = null,
    val symmetryMode: SymmetryMode = SymmetryMode.NONE,
    val showGhostBase: Boolean = true
)

@Serializable
data class NeographyData(
    val writingDirection: WritingDirection = WritingDirection.LTR,
    val scriptType: String = "custom",
    val shapingOrder: List<String> = listOf("calt", "pos", "liga"),
    val classes: Map<String, List<Int>> = emptyMap(),
    val classExpressions: Map<String, String> = emptyMap(),
    val joiningTypes: Map<String, JoiningType> = emptyMap(),
    val ligatureFeatures: Map<String, String> = emptyMap(),
    val caltOrder: List<String> = emptyList(),
    val anchors: Map<String, List<GlyphAnchorData>> = emptyMap(),
    val customBoundaries: String = "",
    val guideSettings: NeographyGuideSettings = NeographyGuideSettings(),
    val canvasTheme: String = "auto",
    val rawFea: String = "",
    val rawFeaOverride: Boolean = false,
    val useMarkFilteringSets: Boolean = true
)

data class ScriptTemplate(
    val id: String,
    val name: String,
    val subtitle: String,
    val scriptType: String,
    val direction: WritingDirection,
    val range: CharacterRangeData,
    val shapingOrder: List<String>
)

object NeographyPresets {
    val RANGE_PRESETS = listOf(
        CharacterRangeData("My Script (PUA 64)", 0xE000, 0xE03F),
        CharacterRangeData("My Script (PUA 256)", 0xE000, 0xE0FF),
        CharacterRangeData("Private Use Area (BMP)", 0xE000, 0xF8FF),
        CharacterRangeData("Supplementary PUA-A", 0xF0000, 0xFFFFD),
        CharacterRangeData("Basic Latin", 0x0020, 0x007E)
    )

    val SCRIPT_TEMPLATES = listOf(
        ScriptTemplate(
            id = "alphabet",
            name = "Alphabet",
            subtitle = "LTR letters · optional ligatures & kern",
            scriptType = "alphabet",
            direction = WritingDirection.LTR,
            range = CharacterRangeData("My Script (PUA 64)", 0xE000, 0xE03F),
            shapingOrder = listOf("calt", "liga", "pos")
        ),
        ScriptTemplate(
            id = "abjad",
            name = "Abjad / Cursive",
            subtitle = "RTL joining · init/medi/fina/isol",
            scriptType = "abjad",
            direction = WritingDirection.RTL,
            range = CharacterRangeData("My Script (PUA 64)", 0xE000, 0xE03F),
            shapingOrder = listOf("pos", "calt", "liga")
        ),
        ScriptTemplate(
            id = "abugida",
            name = "Abugida / Marks",
            subtitle = "Consonants + combining vowel anchors",
            scriptType = "abugida",
            direction = WritingDirection.LTR,
            range = CharacterRangeData("My Script (PUA 256)", 0xE000, 0xE0FF),
            shapingOrder = listOf("calt", "liga", "pos")
        ),
        ScriptTemplate(
            id = "syllabary",
            name = "Syllabary",
            subtitle = "256 slots + reusable radical components",
            scriptType = "syllabary",
            direction = WritingDirection.LTR,
            range = CharacterRangeData("My Script (PUA 256)", 0xE000, 0xE0FF),
            shapingOrder = listOf("liga", "calt", "pos")
        ),
        ScriptTemplate(
            id = "logographic",
            name = "Logographic",
            subtitle = "Vertical/PUA block from radicals",
            scriptType = "logographic",
            direction = WritingDirection.TTB,
            range = CharacterRangeData("Private Use Area (BMP)", 0xE000, 0xF8FF),
            shapingOrder = listOf("calt", "liga", "pos")
        ),
        ScriptTemplate(
            id = "latin",
            name = "Basic Latin",
            subtitle = "Type your script on a regular keyboard",
            scriptType = "alphabet",
            direction = WritingDirection.LTR,
            range = CharacterRangeData("Basic Latin", 0x0020, 0x007E),
            shapingOrder = listOf("calt", "liga", "pos")
        )
    )

    val LIGATURE_FEATURES = listOf("liga", "rlig", "dlig", "clig", "ccmp")
}

/**
 * Lossless-friendly .gs2 codec preserving unknown top-level keys from upstream Glyphr Studio 2.
 */
object Gs2Json {
    val codec: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = false
        prettyPrint = false
    }

    private val knownTopKeys = setOf(
        "settings",
        "glyphs",
        "ligatures",
        "contextualAlternatives",
        "positionalAlternatives",
        "components",
        "kerning",
        "neography",
        "axes",
        "masters",
        "palette"
    )

    private fun sanitizeControlPoint(el: JsonElement?): JsonElement? {
        if (el !is JsonObject) return null
        return if (!el.containsKey("coord") && (el.containsKey("x") || el.containsKey("y"))) {
            buildJsonObject {
                put("coord", buildJsonObject {
                    el["x"]?.let { put("x", it) }
                    el["y"]?.let { put("y", it) }
                })
                el["use"]?.let { put("use", it) }
                el["xLock"]?.let { put("xLock", it) }
                el["yLock"]?.let { put("yLock", it) }
            }
        } else {
            el
        }
    }

    private fun sanitizeShape(el: JsonElement): JsonObject? {
        if (el !is JsonObject) return null
        val isComp = el.containsKey("link") || el["objType"]?.jsonPrimitive?.contentOrNull == "ComponentInstance"
        if (isComp) {
            return buildJsonObject {
                for ((k, v) in el) {
                    if (v !is JsonNull && k != "relativeScale" && k != "strokeKeep") put(k, v)
                }
                if (!el.containsKey("keepStrokeWidth") && el["relativeScale"]?.jsonPrimitive?.booleanOrNull == true) {
                    put("keepStrokeWidth", JsonPrimitive(true))
                }
            }
        }
        val rawPoints = el["pathPoints"] as? JsonArray ?: JsonArray(emptyList())
        val cleanPoints = buildJsonArray {
            for (ptEl in rawPoints) {
                if (ptEl !is JsonObject) continue
                add(buildJsonObject {
                    ptEl["type"]?.takeIf { it !is JsonNull }?.let { put("type", it) }
                    sanitizeControlPoint(ptEl["p"])?.let { put("p", it) }
                    sanitizeControlPoint(ptEl["h1"])?.let { put("h1", it) }
                    sanitizeControlPoint(ptEl["h2"])?.let { put("h2", it) }
                })
            }
        }
        return buildJsonObject {
            for ((k, v) in el) {
                if (k == "pathPoints") {
                    put("pathPoints", cleanPoints)
                } else if (v !is JsonNull) {
                    put(k, v)
                }
            }
        }
    }

    private fun sanitizeGlyphMap(el: JsonElement?, canonicalizeGlyphKeys: Boolean): JsonObject {
        if (el !is JsonObject) return JsonObject(emptyMap())
        return buildJsonObject {
            for ((rawKey, rawVal) in el) {
                if (rawVal !is JsonObject) continue
                val key = if (canonicalizeGlyphKeys && rawKey.startsWith("glyph-")) {
                    parseCodePointToken(rawKey.removePrefix("glyph-"))?.let(::canonicalGlyphId) ?: rawKey
                } else if (canonicalizeGlyphKeys && parseCodePointToken(rawKey) != null) {
                    canonicalGlyphId(parseCodePointToken(rawKey)!!)
                } else {
                    rawKey
                }
                val cleanObj = buildJsonObject {
                    for ((k, v) in rawVal) {
                        when {
                            v is JsonNull -> Unit
                            k == "id" && canonicalizeGlyphKeys -> put("id", key)
                            k == "shapes" && v is JsonArray -> put("shapes", buildJsonArray {
                                for (s in v) sanitizeShape(s)?.let(::add)
                            })
                            else -> put(k, v)
                        }
                    }
                    if (!rawVal.containsKey("id") || rawVal["id"] is JsonNull) {
                        put("id", key)
                    }
                }
                put(key, cleanObj)
            }
        }
    }

    private fun parseGsubFromLigatureId(id: String): List<Int> {
        if (!id.startsWith("liga-")) return emptyList()
        val parts = id.removePrefix("liga-").split('-').filter { it.isNotEmpty() }
        return parts.flatMap { tok ->
            if (tok.startsWith("0x", ignoreCase = true) || tok.startsWith("U+", ignoreCase = true)) {
                listOfNotNull(parseCodePointToken(tok))
            } else {
                tok.codePoints().toArray().toList()
            }
        }
    }

    private fun parseContextualFromId(id: String): ContextualRuleData? {
        if (!id.startsWith("calt-")) return null
        val tokens = id.removePrefix("calt-").split('-').filter { it.isNotEmpty() }
        val target = tokens.firstOrNull()?.let(::parseCodePointToken) ?: return null
        return ContextualRuleData(target = target)
    }

    private fun parsePositionalFromId(id: String): PositionalRuleData? {
        if (!id.startsWith("pos-")) return null
        val parts = id.removePrefix("pos-").split('-').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val target = parseCodePointToken(parts[0]) ?: return null
        val pos = when (parts[1].lowercase()) {
            "init", "initial" -> "initial"
            "medi", "medial" -> "medial"
            "fina", "final" -> "final"
            else -> "isolated"
        }
        return PositionalRuleData(target = target, position = pos)
    }

    fun decode(rawJson: String): GlyphrProject {
        val cleaned = rawJson.removePrefix("\uFEFF").trimStart()
        val root = codec.parseToJsonElement(cleaned).jsonObject
        val sanitizedRoot = buildJsonObject {
            for ((k, v) in root) {
                when {
                    k == "glyphs" -> put("glyphs", sanitizeGlyphMap(v, canonicalizeGlyphKeys = true))
                    k == "ligatures" -> put("ligatures", sanitizeGlyphMap(v, canonicalizeGlyphKeys = false))
                    k == "components" -> put("components", sanitizeGlyphMap(v, canonicalizeGlyphKeys = false))
                    k == "contextualAlternatives" -> put("contextualAlternatives", sanitizeGlyphMap(v, canonicalizeGlyphKeys = false))
                    k == "positionalAlternatives" -> put("positionalAlternatives", sanitizeGlyphMap(v, canonicalizeGlyphKeys = false))
                    k == "kerning" && v is JsonNull -> put("kerning", JsonObject(emptyMap()))
                    k == "neography" && v is JsonNull -> Unit
                    else -> put(k, v)
                }
            }
            if (!root.containsKey("contextualAlternatives") && root.containsKey("contextualAlternates")) {
                put("contextualAlternatives", sanitizeGlyphMap(root["contextualAlternates"], canonicalizeGlyphKeys = false))
            }
            if (!root.containsKey("positionalAlternatives") && root.containsKey("positionalAlternates")) {
                put("positionalAlternatives", sanitizeGlyphMap(root["positionalAlternates"], canonicalizeGlyphKeys = false))
            }
        }

        val base = codec.decodeFromJsonElement(GlyphrProject.serializer(), sanitizedRoot)
        val extras = root.filterKeys {
            it !in knownTopKeys && it != "contextualAlternates" && it != "positionalAlternates"
        }

        // Reconstruct missing metadata from upstream-style IDs (matches src/project_data/glyph.js)
        val fixedLigas = base.ligatures.mapValues { (k, lig) ->
            val withId = if (lig.id.isBlank()) lig.copy(id = k) else lig
            if (withId.gsub.isEmpty() && withId.gsubPattern.isEmpty()) withId.copy(gsub = parseGsubFromLigatureId(withId.id)) else withId
        }
        val fixedCalts = base.contextualAlternatives.mapValues { (k, c) ->
            val withId = if (c.id.isBlank()) c.copy(id = k) else c
            if (withId.contextual == null) withId.copy(contextual = parseContextualFromId(withId.id)) else withId
        }
        val fixedPos = base.positionalAlternatives.mapValues { (k, p) ->
            val withId = if (p.id.isBlank()) p.copy(id = k) else p
            if (withId.positional == null) withId.copy(positional = parsePositionalFromId(withId.id)) else withId
        }

        return base.copy(
            ligatures = fixedLigas,
            contextualAlternatives = fixedCalts,
            positionalAlternatives = fixedPos,
            extras = extras
        )
    }

    fun encode(project: GlyphrProject): String {
        if (project.extras.isEmpty()) {
            return codec.encodeToString(GlyphrProject.serializer(), project)
        }
        val baseObj = codec.encodeToJsonElement(GlyphrProject.serializer(), project.copy(extras = emptyMap())).jsonObject
        val merged = buildJsonObject {
            for ((k, v) in baseObj) {
                if (k != "extras") put(k, v)
            }
            for ((k, v) in project.extras) {
                if (k !in knownTopKeys) put(k, v)
            }
        }
        return codec.encodeToString(JsonObject.serializer(), merged)
    }
}
