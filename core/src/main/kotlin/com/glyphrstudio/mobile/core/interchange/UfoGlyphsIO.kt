package com.glyphrstudio.mobile.core.interchange

import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.NeographyData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import com.glyphrstudio.mobile.core.model.ProjectMeta
import com.glyphrstudio.mobile.core.model.ProjectSettingsWrapper
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-JVM interchange for UFO v3 zip archives (`*.ufo.zip`) and Glyphs v2 OpenStep plist files (`*.glyphs`).
 */
object UfoGlyphsIO {

    private const val UFO_ROOT = "font.ufo/"
    private const val KERN1_PREFIX = "public.kern1."
    private const val KERN2_PREFIX = "public.kern2."
    private const val DEFAULT_MASTER_ID = "master-regular"

    private val WINDOWS_RESERVED_NAMES = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    )

    // =========================================================================
    // UFO v3 Export
    // =========================================================================

    /**
     * Exports [project] as a valid UFO v3 archive rooted at `font.ufo/`.
     */
    fun exportUfoZip(project: GlyphrProject): ByteArray {
        val font = project.settings.font
        val (nameById, cpToName, itemRecords) = buildGlyphInventory(project)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun putText(path: String, text: String) {
                val entry = ZipEntry(UFO_ROOT + path)
                zos.putNextEntry(entry)
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            // 1. metainfo.plist
            val metainfo = linkedMapOf<String, Any>(
                "creator" to "com.glyphrstudio.mobile",
                "formatVersion" to 3
            )
            putText("metainfo.plist", encodeXmlPlist(metainfo))

            // 2. fontinfo.plist
            val (verMajor, verMinor) = parseMajorMinor(font.version)
            val fontinfo = linkedMapOf<String, Any>(
                "familyName" to font.family,
                "styleName" to font.style,
                "unitsPerEm" to font.upm,
                "ascender" to font.ascent,
                "descender" to font.descent,
                "capHeight" to font.capHeight,
                "xHeight" to font.xHeight,
                "italicAngle" to font.italicAngle,
                "openTypeOS2WeightClass" to font.weight,
                "versionMajor" to verMajor,
                "versionMinor" to verMinor
            )
            if (font.designer.isNotBlank()) fontinfo["openTypeNameDesigner"] = font.designer
            if (font.license.isNotBlank()) fontinfo["openTypeNameLicense"] = font.license
            if (font.description.isNotBlank()) fontinfo["openTypeNameDescription"] = font.description
            putText("fontinfo.plist", encodeXmlPlist(fontinfo))

            // 3. groups.plist
            val groups = linkedMapOf<String, List<String>>()
            for ((className, cps) in project.neography.classes) {
                if (className.isBlank() || cps.isEmpty()) continue
                val key = if (className.startsWith(KERN1_PREFIX) || className.startsWith(KERN2_PREFIX)) {
                    className
                } else {
                    KERN1_PREFIX + className
                }
                val members = cps.map { cp ->
                    cpToName[cp] ?: OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)
                }.distinct()
                if (members.isNotEmpty()) {
                    groups[key] = members
                }
            }

            // 4. kerning.plist
            val kerning = linkedMapOf<String, MutableMap<String, Any>>()
            for ((_, kern) in project.kerning) {
                if (kern.value == 0.0 || kern.leftGroup.isEmpty() || kern.rightGroup.isEmpty()) continue
                val leftKeys = expandKernGroupTokens(kern.leftGroup, KERN1_PREFIX, nameById, cpToName, groups, project)
                val rightKeys = expandKernGroupTokens(kern.rightGroup, KERN2_PREFIX, nameById, cpToName, groups, project)
                val numValue: Any = if (abs(kern.value - kern.value.roundToInt()) < 1e-6) {
                    kern.value.roundToInt()
                } else {
                    kern.value
                }
                for (lk in leftKeys) {
                    val inner = kerning.getOrPut(lk) { linkedMapOf() }
                    for (rk in rightKeys) {
                        inner[rk] = numValue
                    }
                }
            }
            putText("groups.plist", encodeXmlPlist(groups))
            putText("kerning.plist", encodeXmlPlist(kerning))

            // 5. features.fea
            val fea = OpenTypeCompiler.compile(project).fea
            putText("features.fea", fea)

            // 6. glyphs/contents.plist & glyphs/*.glif
            val contents = linkedMapOf<String, String>()
            val usedLowerFiles = mutableSetOf<String>()
            for (rec in itemRecords) {
                val fileName = allocateGlifFileName(rec.ufoName, usedLowerFiles)
                contents[rec.ufoName] = fileName
                val anchors = project.neography.anchors[rec.glyph.id].orEmpty()
                val glifXml = buildGlifXml(rec.ufoName, rec.glyph, anchors, nameById, cpToName)
                putText("glyphs/$fileName", glifXml)
            }
            putText("glyphs/contents.plist", encodeXmlPlist(contents))
        }
        return baos.toByteArray()
    }

    // =========================================================================
    // UFO v3 Import
    // =========================================================================

    /**
     * Imports a UFO v3 zip archive, reconstructing font metadata, glyphs, outlines,
     * components, anchors, classes, kerning, and feature code.
     */
    fun importUfoZip(zipBytes: ByteArray): GlyphrProject {
        val entries = readZipEntries(zipBytes)
        val rootPrefix = detectUfoRootPrefix(entries.keys)

        fun getText(relativePath: String): String? {
            val target = (rootPrefix + relativePath).lowercase(Locale.ROOT)
            val exact = entries.entries.firstOrNull { it.key.lowercase(Locale.ROOT) == target }
            return exact?.value?.toString(Charsets.UTF_8)
        }

        // 1. fontinfo.plist
        val fontInfoMap = getText("fontinfo.plist")?.let(::parseXmlPlist) as? Map<*, *> ?: emptyMap<String, Any>()
        val verMajor = fontInfoMap["versionMajor"].asIntOrNull()
        val verMinor = fontInfoMap["versionMinor"].asIntOrNull()
        val versionStr = when {
            verMajor != null && verMinor != null -> "$verMajor.$verMinor"
            verMajor != null -> "$verMajor.0"
            else -> "1.0"
        }
        val upm = (fontInfoMap["unitsPerEm"].asIntOrNull() ?: 1000).coerceIn(16, 16384)
        val familyName = fontInfoMap["familyName"].asStringOrNull()?.takeIf { it.isNotBlank() } ?: "Imported Font"
        val styleName = fontInfoMap["styleName"].asStringOrNull()?.takeIf { it.isNotBlank() } ?: "Regular"
        val fontMeta = FontMeta(
            family = familyName,
            style = styleName,
            version = versionStr,
            description = fontInfoMap["openTypeNameDescription"].asStringOrNull().orEmpty(),
            upm = upm,
            ascent = fontInfoMap["ascender"].asIntOrNull() ?: (upm * 0.8).roundToInt(),
            descent = fontInfoMap["descender"].asIntOrNull() ?: -(upm * 0.2).roundToInt(),
            capHeight = fontInfoMap["capHeight"].asIntOrNull() ?: (upm * 0.7).roundToInt(),
            xHeight = fontInfoMap["xHeight"].asIntOrNull() ?: (upm * 0.5).roundToInt(),
            italicAngle = fontInfoMap["italicAngle"].asDoubleOrNull() ?: 0.0,
            weight = fontInfoMap["openTypeOS2WeightClass"].asIntOrNull() ?: 400,
            designer = fontInfoMap["openTypeNameDesigner"].asStringOrNull().orEmpty(),
            license = fontInfoMap["openTypeNameLicense"].asStringOrNull().orEmpty()
        )

        // 2. Discover .glif files via glyphs/contents.plist (fallback to scanning glyphs/*.glif)
        val contentsMap = getText("glyphs/contents.plist")?.let(::parseXmlPlist) as? Map<*, *>
        val glifSources = linkedListOfPairs(contentsMap, entries, rootPrefix)

        // First pass: parse GLIF XML to know every glyph name -> itemId and unicode
        val parsedGlifs = glifSources.mapNotNull { (hintName, xml) ->
            parseGlifXml(xml, hintName)
        }

        val ufoNameToItemId = linkedMapOf<String, String>()
        val ufoNameToCodePoint = linkedMapOf<String, Int>()
        for (g in parsedGlifs) {
            val itemId = if (g.codePoint != null) {
                canonicalGlyphId(g.codePoint)
            } else {
                "comp-${sanitizeComponentKey(g.name)}"
            }
            ufoNameToItemId[g.name] = itemId
            if (g.codePoint != null) {
                ufoNameToCodePoint[g.name] = g.codePoint
            }
        }

        // Second pass: resolve component links and assemble maps
        val glyphs = linkedMapOf<String, GlyphData>()
        val components = linkedMapOf<String, GlyphData>()
        val anchorsMap = linkedMapOf<String, MutableList<GlyphAnchorData>>()

        for (g in parsedGlifs) {
            val itemId = ufoNameToItemId[g.name] ?: continue
            val resolvedShapes = g.shapes.map { shape ->
                when (shape) {
                    is ComponentInstanceData -> {
                        val linkedId = ufoNameToItemId[shape.link] ?: "comp-${sanitizeComponentKey(shape.link)}"
                        shape.copy(link = linkedId)
                    }
                    else -> shape
                }
            }
            val data = GlyphData(
                id = itemId,
                name = g.name,
                advanceWidth = g.advanceWidth,
                shapes = resolvedShapes
            )
            if (g.codePoint != null) {
                glyphs[itemId] = data
            } else {
                components[itemId] = data
            }
            if (g.anchors.isNotEmpty()) {
                anchorsMap.getOrPut(itemId) { mutableListOf() }.addAll(g.anchors)
            }
        }

        // 3. groups.plist
        val rawGroups = getText("groups.plist")?.let(::parseXmlPlist) as? Map<*, *> ?: emptyMap<String, Any>()
        val classes = linkedMapOf<String, List<Int>>()
        val groupKeyToClassName = linkedMapOf<String, String>()
        for ((rawKey, rawVal) in rawGroups) {
            val key = rawKey?.toString() ?: continue
            val memberNames = (rawVal as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
            val cleanClass = stripKernPrefix(key)
            groupKeyToClassName[key] = cleanClass
            val cps = memberNames.mapNotNull { resolveUfoNameToCodePoint(it, ufoNameToCodePoint) }.distinct()
            if (cps.isNotEmpty()) {
                classes[cleanClass] = cps
            }
        }

        // 4. kerning.plist
        val rawKerning = getText("kerning.plist")?.let(::parseXmlPlist) as? Map<*, *> ?: emptyMap<String, Any>()
        val kerning = linkedMapOf<String, KernGroupData>()
        var kernIdx = 0
        for ((rawLeft, rawRightDict) in rawKerning) {
            val leftKey = rawLeft?.toString() ?: continue
            val rightDict = rawRightDict as? Map<*, *> ?: continue
            val leftToken = if (leftKey.startsWith(KERN1_PREFIX) || leftKey.startsWith(KERN2_PREFIX)) {
                "@" + (groupKeyToClassName[leftKey] ?: stripKernPrefix(leftKey))
            } else {
                ufoNameToItemId[leftKey] ?: resolveUfoNameToCodePoint(leftKey, ufoNameToCodePoint)?.let(::canonicalGlyphId) ?: leftKey
            }
            for ((rawRight, rawVal) in rightDict) {
                val rightKey = rawRight?.toString() ?: continue
                val value = rawVal.asDoubleOrNull() ?: continue
                val rightToken = if (rightKey.startsWith(KERN1_PREFIX) || rightKey.startsWith(KERN2_PREFIX)) {
                    "@" + (groupKeyToClassName[rightKey] ?: stripKernPrefix(rightKey))
                } else {
                    ufoNameToItemId[rightKey] ?: resolveUfoNameToCodePoint(rightKey, ufoNameToCodePoint)?.let(::canonicalGlyphId) ?: rightKey
                }
                kerning["kern-${++kernIdx}"] = KernGroupData(
                    leftGroup = listOf(leftToken),
                    rightGroup = listOf(rightToken),
                    value = value
                )
            }
        }

        // 5. features.fea
        val rawFea = getText("features.fea").orEmpty()

        val ranges = buildCharacterRanges(glyphs.values.mapNotNull { it.codePoint })
        return GlyphrProject(
            settings = ProjectSettingsWrapper(
                project = ProjectMeta(
                    name = familyName,
                    characterRanges = ranges
                ),
                font = fontMeta
            ),
            glyphs = glyphs,
            components = components,
            kerning = kerning,
            neography = NeographyData(
                classes = classes,
                anchors = anchorsMap,
                rawFea = rawFea,
                rawFeaOverride = false
            )
        )
    }

    // =========================================================================
    // .glyphs v2 Export
    // =========================================================================

    /**
     * Exports [project] to OpenStep plist `.glyphs` v2 format.
     */
    fun exportGlyphsFormat(project: GlyphrProject): String {
        val font = project.settings.font
        val (nameById, cpToName, itemRecords) = buildGlyphInventory(project)
        val (verMajor, verMinor) = parseMajorMinor(font.version)

        val root = linkedMapOf<String, Any>()
        root[".appVersion"] = "3200"
        root["familyName"] = font.family
        root["unitsPerEm"] = font.upm
        root["versionMajor"] = verMajor
        root["versionMinor"] = verMinor
        if (font.designer.isNotBlank()) root["designer"] = font.designer
        if (font.license.isNotBlank()) root["license"] = font.license
        if (font.description.isNotBlank()) root["description"] = font.description

        val master = linkedMapOf<String, Any>(
            "id" to DEFAULT_MASTER_ID,
            "name" to font.style.ifBlank { "Regular" },
            "ascender" to font.ascent,
            "descender" to font.descent,
            "capHeight" to font.capHeight,
            "xHeight" to font.xHeight,
            "italicAngle" to font.italicAngle,
            "weightValue" to font.weight
        )
        root["fontMaster"] = listOf(master)

        // classes
        val classList = mutableListOf<Map<String, Any>>()
        val classNames = mutableSetOf<String>()
        for ((clsName, cps) in project.neography.classes) {
            if (clsName.isBlank() || cps.isEmpty()) continue
            classNames += clsName
            val code = cps.joinToString(" ") { cp ->
                cpToName[cp] ?: OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)
            }
            classList += linkedMapOf("name" to clsName, "code" to code)
        }
        if (classList.isNotEmpty()) {
            root["classes"] = classList
        }

        // kerning
        val masterKern = linkedMapOf<String, MutableMap<String, Any>>()
        for ((_, kern) in project.kerning) {
            if (kern.value == 0.0 || kern.leftGroup.isEmpty() || kern.rightGroup.isEmpty()) continue
            val leftKeys = kern.leftGroup.flatMap { tok ->
                when {
                    tok.startsWith("@") -> listOf("@MMK_L_${tok.removePrefix("@")}")
                    else -> listOf(resolveTokenToGlyphName(tok, nameById, cpToName, project))
                }
            }
            val rightKeys = kern.rightGroup.flatMap { tok ->
                when {
                    tok.startsWith("@") -> listOf("@MMK_R_${tok.removePrefix("@")}")
                    else -> listOf(resolveTokenToGlyphName(tok, nameById, cpToName, project))
                }
            }
            val numVal: Any = if (abs(kern.value - kern.value.roundToInt()) < 1e-6) {
                kern.value.roundToInt()
            } else {
                kern.value
            }
            for (lk in leftKeys) {
                val inner = masterKern.getOrPut(lk) { linkedMapOf() }
                for (rk in rightKeys) {
                    inner[rk] = numVal
                }
            }
        }
        if (masterKern.isNotEmpty()) {
            root["kerning"] = linkedMapOf(DEFAULT_MASTER_ID to masterKern)
        }

        // features
        val fea = OpenTypeCompiler.compile(project).fea.trim()
        if (fea.isNotEmpty()) {
            root["features"] = listOf(
                linkedMapOf("name" to "fea", "code" to fea)
            )
        }

        // glyphs
        val glyphsList = mutableListOf<Map<String, Any>>()
        for (rec in itemRecords) {
            val gDict = linkedMapOf<String, Any>()
            gDict["glyphname"] = rec.ufoName
            val cp = rec.glyph.codePoint
            if (cp != null && cp >= 0) {
                gDict["unicode"] = cp.toString(16).uppercase(Locale.ROOT).padStart(4, '0')
            }

            val layer = linkedMapOf<String, Any>()
            layer["layerId"] = DEFAULT_MASTER_ID
            layer["width"] = formatNumberValue(rec.glyph.advanceWidth)

            val paths = mutableListOf<Map<String, Any>>()
            val comps = mutableListOf<Map<String, Any>>()
            for (shape in rec.glyph.shapes) {
                when (shape) {
                    is PathData -> {
                        if (shape.pathPoints.isEmpty()) continue
                        val nodeStrings = pathToGlyphsNodes(shape)
                        paths += linkedMapOf(
                            "closed" to if (shape.isClosed) 1 else 0,
                            "nodes" to nodeStrings
                        )
                    }
                    is ComponentInstanceData -> {
                        val baseName = resolveComponentTargetName(shape.link, nameById, cpToName)
                        val m = componentToAffine(shape)
                        val transform = "{${formatNum(m.xx)}, ${formatNum(m.xy)}, ${formatNum(m.yx)}, ${formatNum(m.yy)}, ${formatNum(m.dx)}, ${formatNum(m.dy)}}"
                        comps += linkedMapOf(
                            "name" to baseName,
                            "transform" to transform
                        )
                    }
                }
            }
            if (paths.isNotEmpty()) layer["paths"] = paths
            if (comps.isNotEmpty()) layer["components"] = comps

            val anchors = project.neography.anchors[rec.glyph.id].orEmpty()
            if (anchors.isNotEmpty()) {
                layer["anchors"] = anchors.map { a ->
                    linkedMapOf(
                        "name" to a.name,
                        "position" to "{${formatNum(a.x)}, ${formatNum(a.y)}}"
                    )
                }
            }

            gDict["layers"] = listOf(layer)
            glyphsList += gDict
        }
        root["glyphs"] = glyphsList

        return encodeOpenStepPlist(root)
    }

    // =========================================================================
    // .glyphs v2 Import
    // =========================================================================

    /**
     * Parses an OpenStep plist `.glyphs` file into a [GlyphrProject].
     */
    fun importGlyphsFormat(text: String): GlyphrProject {
        val root = OpenStepPlistParser(text).parse() as? Map<*, *> ?: emptyMap<String, Any>()

        val familyName = root["familyName"].asStringOrNull()?.takeIf { it.isNotBlank() } ?: "Imported Font"
        val upm = (root["unitsPerEm"].asIntOrNull() ?: 1000).coerceIn(16, 16384)
        val verMajor = root["versionMajor"].asIntOrNull() ?: 1
        val verMinor = root["versionMinor"].asIntOrNull() ?: 0

        val masters = (root["fontMaster"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        val firstMaster = masters.firstOrNull()
        val masterId = firstMaster?.get("id").asStringOrNull() ?: DEFAULT_MASTER_ID
        val styleName = firstMaster?.get("name").asStringOrNull()?.takeIf { it.isNotBlank() } ?: "Regular"

        val fontMeta = FontMeta(
            family = familyName,
            style = styleName,
            version = "$verMajor.$verMinor",
            description = root["description"].asStringOrNull().orEmpty(),
            upm = upm,
            ascent = firstMaster?.get("ascender").asIntOrNull() ?: (upm * 0.8).roundToInt(),
            descent = firstMaster?.get("descender").asIntOrNull() ?: -(upm * 0.2).roundToInt(),
            capHeight = firstMaster?.get("capHeight").asIntOrNull() ?: (upm * 0.7).roundToInt(),
            xHeight = firstMaster?.get("xHeight").asIntOrNull() ?: (upm * 0.5).roundToInt(),
            italicAngle = firstMaster?.get("italicAngle").asDoubleOrNull() ?: 0.0,
            weight = firstMaster?.get("weightValue").asIntOrNull() ?: 400,
            designer = root["designer"].asStringOrNull().orEmpty(),
            license = root["license"].asStringOrNull().orEmpty()
        )

        val rawGlyphs = (root["glyphs"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        val nameToItemId = linkedMapOf<String, String>()
        val nameToCp = linkedMapOf<String, Int>()

        // First pass: map glyph names to canonical IDs and code points
        data class RawGlyphEntry(val name: String, val cp: Int?, val dict: Map<*, *>)
        val entries = rawGlyphs.mapIndexedNotNull { idx, dict ->
            val gName = dict["glyphname"].asStringOrNull()?.takeIf { it.isNotBlank() } ?: "glyph_$idx"
            val cp = parseGlyphsUnicode(dict["unicode"])
            val id = if (cp != null) canonicalGlyphId(cp) else "comp-${sanitizeComponentKey(gName)}"
            nameToItemId[gName] = id
            if (cp != null) nameToCp[gName] = cp
            RawGlyphEntry(gName, cp, dict)
        }

        // Second pass: reconstruct glyphs, outlines, components, anchors
        val glyphs = linkedMapOf<String, GlyphData>()
        val components = linkedMapOf<String, GlyphData>()
        val anchorsMap = linkedMapOf<String, MutableList<GlyphAnchorData>>()
        val defaultWidth = fontMeta.resolvedDefaultAdvanceWidth()

        for (entry in entries) {
            val itemId = nameToItemId[entry.name] ?: continue
            val layerList = (entry.dict["layers"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            val layer = layerList.firstOrNull { it["layerId"].asStringOrNull() == masterId }
                ?: layerList.firstOrNull()

            val width = layer?.get("width").asDoubleOrNull() ?: defaultWidth
            val shapes = mutableListOf<GlyphShapeData>()

            val rawPaths = (layer?.get("paths") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            rawPaths.forEachIndexed { pIdx, pDict ->
                val closedVal = pDict["closed"].asIntOrNull()
                val isClosed = closedVal == null || closedVal != 0
                val nodeStrings = (pDict["nodes"] as? List<*>).orEmpty().mapNotNull { it?.toString() }
                val path = glyphsNodesToPath(nodeStrings, isClosed, "Path ${pIdx + 1}")
                if (path != null) shapes += path
            }

            val rawComps = (layer?.get("components") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            rawComps.forEach { cDict ->
                val refName = cDict["name"].asStringOrNull()?.takeIf { it.isNotBlank() } ?: return@forEach
                val linkedId = nameToItemId[refName] ?: "comp-${sanitizeComponentKey(refName)}"
                val mat = parseGlyphsTransform(cDict["transform"].asStringOrNull())
                shapes += componentFromAffine(refName, linkedId, mat)
            }

            val rawAnchors = (layer?.get("anchors") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            if (rawAnchors.isNotEmpty()) {
                val parsedAnchors = rawAnchors.mapNotNull { aDict ->
                    val aName = aDict["name"].asStringOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val pos = parseBraceVector(aDict["position"].asStringOrNull()) ?: return@mapNotNull null
                    if (pos.size < 2) return@mapNotNull null
                    GlyphAnchorData(
                        name = aName,
                        x = pos[0],
                        y = pos[1],
                        kind = if (aName.startsWith("_")) "mark" else "base"
                    )
                }
                if (parsedAnchors.isNotEmpty()) {
                    anchorsMap.getOrPut(itemId) { mutableListOf() }.addAll(parsedAnchors)
                }
            }

            val gData = GlyphData(
                id = itemId,
                name = entry.name,
                advanceWidth = width,
                shapes = shapes
            )
            if (entry.cp != null) {
                glyphs[itemId] = gData
            } else {
                components[itemId] = gData
            }
        }

        // classes
        val classes = linkedMapOf<String, List<Int>>()
        val rawClasses = (root["classes"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        for (cDict in rawClasses) {
            val cName = cDict["name"].asStringOrNull()?.takeIf { it.isNotBlank() } ?: continue
            val code = cDict["code"].asStringOrNull().orEmpty()
            val cps = code.split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .mapNotNull { resolveUfoNameToCodePoint(it, nameToCp) }
                .distinct()
            if (cps.isNotEmpty()) classes[cName] = cps
        }

        // kerning
        val kerning = linkedMapOf<String, KernGroupData>()
        val rawKerningRoot = root["kerning"] as? Map<*, *>
        val masterKernMap = when {
            rawKerningRoot == null -> null
            rawKerningRoot[masterId] is Map<*, *> -> rawKerningRoot[masterId] as? Map<*, *>
            else -> rawKerningRoot.values.firstOrNull { it is Map<*, *> } as? Map<*, *>
        }
        var kernIdx = 0
        if (masterKernMap != null) {
            for ((rawLeft, rawRightObj) in masterKernMap) {
                val leftKey = rawLeft?.toString() ?: continue
                val rightMap = rawRightObj as? Map<*, *> ?: continue
                val leftTok = if (leftKey.startsWith("@MMK_L_")) {
                    "@" + leftKey.removePrefix("@MMK_L_")
                } else {
                    nameToItemId[leftKey] ?: resolveUfoNameToCodePoint(leftKey, nameToCp)?.let(::canonicalGlyphId) ?: leftKey
                }
                for ((rawRight, rawVal) in rightMap) {
                    val rightKey = rawRight?.toString() ?: continue
                    val value = rawVal.asDoubleOrNull() ?: continue
                    val rightTok = if (rightKey.startsWith("@MMK_R_")) {
                        "@" + rightKey.removePrefix("@MMK_R_")
                    } else {
                        nameToItemId[rightKey] ?: resolveUfoNameToCodePoint(rightKey, nameToCp)?.let(::canonicalGlyphId) ?: rightKey
                    }
                    kerning["kern-${++kernIdx}"] = KernGroupData(
                        leftGroup = listOf(leftTok),
                        rightGroup = listOf(rightTok),
                        value = value
                    )
                }
            }
        }

        // features
        val rawFeatures = (root["features"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        val feaCode = rawFeatures.joinToString("\n\n") { f ->
            val fName = f["name"].asStringOrNull().orEmpty()
            val code = f["code"].asStringOrNull().orEmpty().trim()
            when {
                code.isEmpty() -> ""
                fName == "fea" || code.startsWith("feature ") || code.startsWith("#") || code.startsWith("languagesystem ") -> code
                fName.length == 4 -> "feature $fName {\n$code\n} $fName;"
                else -> code
            }
        }.trim()

        val ranges = buildCharacterRanges(glyphs.values.mapNotNull { it.codePoint })
        return GlyphrProject(
            settings = ProjectSettingsWrapper(
                project = ProjectMeta(
                    name = familyName,
                    characterRanges = ranges
                ),
                font = fontMeta
            ),
            glyphs = glyphs,
            components = components,
            kerning = kerning,
            neography = NeographyData(
                classes = classes,
                anchors = anchorsMap,
                rawFea = feaCode,
                rawFeaOverride = false
            )
        )
    }

    // =========================================================================
    // Shared Glyph Inventory & Naming Helpers
    // =========================================================================

    private data class ExportGlyphRecord(val ufoName: String, val glyph: GlyphData)

    private data class GlyphInventory(
        val nameById: Map<String, String>,
        val cpToName: Map<Int, String>,
        val records: List<ExportGlyphRecord>
    )

    private fun buildGlyphInventory(project: GlyphrProject): GlyphInventory {
        val usedNames = mutableSetOf<String>()
        val nameById = linkedMapOf<String, String>()
        val cpToName = linkedMapOf<Int, String>()
        val records = mutableListOf<ExportGlyphRecord>()

        fun allocate(base: String): String {
            val clean = OpenTypeCompiler.sanitizeGlyphName(base, "glyph")
            if (usedNames.add(clean)) return clean
            var i = 1
            while (true) {
                val cand = "${clean.take(59)}.$i"
                if (usedNames.add(cand)) return cand
                i++
            }
        }

        // Encoded base glyphs sorted by code point
        project.glyphs.values.sortedBy { it.codePoint ?: Int.MAX_VALUE }.forEach { g ->
            val cp = g.codePoint
            val fallback = if (cp != null) {
                if (cp == 0) ".notdef" else OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)
            } else {
                g.id
            }
            val pref = g.name.trim().takeIf { it.isNotEmpty() } ?: fallback
            val name = if (pref == ".notdef" && usedNames.add(".notdef")) ".notdef" else allocate(pref)
            nameById[g.id] = name
            if (cp != null && cp !in cpToName) cpToName[cp] = name
            records += ExportGlyphRecord(name, g)
        }

        // Unencoded reusable components
        project.components.values.forEach { comp ->
            val pref = comp.name.trim().takeIf { it.isNotEmpty() } ?: comp.id
            val name = allocate(pref)
            nameById[comp.id] = name
            records += ExportGlyphRecord(name, comp)
        }

        // Extra unencoded glyphs (ligatures, contextual, positional)
        (project.ligatures.values + project.contextualAlternatives.values + project.positionalAlternatives.values).forEach { item ->
            val pref = item.name.trim().takeIf { it.isNotEmpty() } ?: item.id
            val name = allocate(pref)
            nameById[item.id] = name
            records += ExportGlyphRecord(name, item)
        }

        return GlyphInventory(nameById, cpToName, records)
    }

    private fun allocateGlifFileName(glyphName: String, usedLower: MutableSet<String>): String {
        val sb = StringBuilder()
        for ((idx, ch) in glyphName.withIndex()) {
            when {
                idx == 0 && ch == '.' -> sb.append('_')
                ch in 'A'..'Z' -> {
                    sb.append(ch)
                    sb.append('_')
                }
                ch in "\"*+/:<>?[\\]|" || ch.code < 0x20 || ch.code == 0x7F -> sb.append('_')
                else -> sb.append(ch)
            }
        }
        var stem = sb.toString().ifBlank { "glyph" }
        if (stem.uppercase(Locale.ROOT) in WINDOWS_RESERVED_NAMES) {
            stem = "_$stem"
        }
        var candidate = "$stem.glif"
        if (usedLower.add(candidate.lowercase(Locale.ROOT))) {
            return candidate
        }
        var i = 1
        while (true) {
            candidate = "${stem}_$i.glif"
            if (usedLower.add(candidate.lowercase(Locale.ROOT))) {
                return candidate
            }
            i++
        }
    }

    private fun expandKernGroupTokens(
        tokens: List<String>,
        prefix: String,
        nameById: Map<String, String>,
        cpToName: Map<Int, String>,
        groups: MutableMap<String, List<String>>,
        project: GlyphrProject
    ): List<String> = tokens.map { tok ->
        if (tok.startsWith("@")) {
            val clsName = tok.removePrefix("@")
            val key = prefix + clsName
            if (key !in groups) {
                val cps = project.neography.classes[clsName].orEmpty()
                if (cps.isNotEmpty()) {
                    groups[key] = cps.map { cp ->
                        cpToName[cp] ?: OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)
                    }.distinct()
                }
            }
            key
        } else {
            resolveTokenToGlyphName(tok, nameById, cpToName, project)
        }
    }.distinct()

    private fun resolveTokenToGlyphName(
        token: String,
        nameById: Map<String, String>,
        cpToName: Map<Int, String>,
        project: GlyphrProject
    ): String {
        nameById[token]?.let { return it }
        if (token.startsWith("glyph-")) {
            parseCodePointToken(token.removePrefix("glyph-"))?.let { cp ->
                return cpToName[cp] ?: OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)
            }
        }
        parseCodePointToken(token)?.takeIf { token.startsWith("0x", true) || token.startsWith("U+", true) }?.let { cp ->
            return cpToName[cp] ?: OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)
        }
        if (token.length == 1) {
            val cp = token.codePointAt(0)
            cpToName[cp]?.let { return it }
            project.getGlyphByCodePoint(cp)?.let { g -> nameById[g.id]?.let { return it } }
        }
        return token
    }

    private fun resolveComponentTargetName(
        link: String,
        nameById: Map<String, String>,
        cpToName: Map<Int, String>
    ): String {
        nameById[link]?.let { return it }
        if (link.startsWith("glyph-")) {
            parseCodePointToken(link.removePrefix("glyph-"))?.let { cp ->
                return cpToName[cp] ?: OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)
            }
        }
        return link.removePrefix("comp-").ifBlank { link }
    }

    private fun resolveUfoNameToCodePoint(name: String, nameToCp: Map<String, Int>): Int? {
        nameToCp[name]?.let { return it }
        if (name.startsWith("uni") && name.length == 7) {
            name.substring(3).toIntOrNull(16)?.let { return it }
        }
        if (name.startsWith("u") && name.length in 5..7 && name.substring(1).all { it.isHex() }) {
            name.substring(1).toIntOrNull(16)?.let { return it }
        }
        if (name.length == 1) return name.codePointAt(0)
        return null
    }

    private fun stripKernPrefix(key: String): String =
        key.removePrefix(KERN1_PREFIX).removePrefix(KERN2_PREFIX).removePrefix("@")

    private fun sanitizeComponentKey(name: String): String =
        name.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "component" }

    private fun parseMajorMinor(version: String): Pair<Int, Int> {
        val parts = version.trim().split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: 1
        val minor = parts.getOrNull(1)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
        return major to minor
    }

    private fun buildCharacterRanges(codePoints: List<Int>): List<CharacterRangeData> {
        if (codePoints.isEmpty()) return listOf(CharacterRangeData("Basic Latin", 0x0020, 0x007E))
        val minCp = codePoints.minOrNull() ?: 0x20
        val maxCp = codePoints.maxOrNull() ?: 0x7E
        return listOf(CharacterRangeData("Imported", minCp, maxCp))
    }

    // =========================================================================
    // GLIF v2 Export & Import
    // =========================================================================

    private data class GlifPoint(
        val x: Double,
        val y: Double,
        val type: String?, // null = offcurve, otherwise move | line | curve | qcurve
        val smooth: Boolean
    )

    private data class ParsedGlif(
        val name: String,
        val advanceWidth: Double,
        val codePoint: Int?,
        val anchors: List<GlyphAnchorData>,
        val shapes: List<GlyphShapeData>
    )

    private fun buildGlifXml(
        ufoName: String,
        glyph: GlyphData,
        anchors: List<GlyphAnchorData>,
        nameById: Map<String, String>,
        cpToName: Map<Int, String>
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<glyph name=\"").append(escapeXml(ufoName)).append("\" format=\"2\">\n")
        sb.append("  <advance width=\"").append(formatNum(glyph.advanceWidth)).append("\"/>\n")
        val cp = glyph.codePoint
        if (cp != null && cp >= 0) {
            sb.append("  <unicode hex=\"").append(cp.toString(16).uppercase(Locale.ROOT).padStart(4, '0')).append("\"/>\n")
        }
        for (a in anchors) {
            sb.append("  <anchor x=\"").append(formatNum(a.x))
                .append("\" y=\"").append(formatNum(a.y))
                .append("\" name=\"").append(escapeXml(a.name))
                .append("\"/>\n")
        }
        if (glyph.shapes.isNotEmpty()) {
            sb.append("  <outline>\n")
            for (shape in glyph.shapes) {
                when (shape) {
                    is PathData -> {
                        if (shape.pathPoints.isEmpty()) continue
                        sb.append("    <contour>\n")
                        for (pt in pathToGlifPoints(shape)) {
                            sb.append("      <point x=\"").append(formatNum(pt.x))
                                .append("\" y=\"").append(formatNum(pt.y)).append("\"")
                            if (pt.type != null) {
                                sb.append(" type=\"").append(pt.type).append("\"")
                                if (pt.smooth) sb.append(" smooth=\"yes\"")
                            }
                            sb.append("/>\n")
                        }
                        sb.append("    </contour>\n")
                    }
                    is ComponentInstanceData -> {
                        val base = resolveComponentTargetName(shape.link, nameById, cpToName)
                        val m = componentToAffine(shape)
                        sb.append("    <component base=\"").append(escapeXml(base)).append("\"")
                        if (abs(m.xx - 1.0) > 1e-6) sb.append(" xScale=\"").append(formatNum(m.xx)).append("\"")
                        if (abs(m.xy) > 1e-6) sb.append(" xyScale=\"").append(formatNum(m.xy)).append("\"")
                        if (abs(m.yx) > 1e-6) sb.append(" yxScale=\"").append(formatNum(m.yx)).append("\"")
                        if (abs(m.yy - 1.0) > 1e-6) sb.append(" yScale=\"").append(formatNum(m.yy)).append("\"")
                        if (abs(m.dx) > 1e-6) sb.append(" xOffset=\"").append(formatNum(m.dx)).append("\"")
                        if (abs(m.dy) > 1e-6) sb.append(" yOffset=\"").append(formatNum(m.dy)).append("\"")
                        sb.append("/>\n")
                    }
                }
            }
            sb.append("  </outline>\n")
        }
        sb.append("</glyph>\n")
        return sb.toString()
    }

    private fun pathToGlifPoints(path: PathData): List<GlifPoint> {
        val pts = path.pathPoints
        val n = pts.size
        if (n == 0) return emptyList()
        val out = mutableListOf<GlifPoint>()

        fun isSmooth(pt: PathPointData): Boolean = pt.type == "flat" || pt.type == "symmetric"

        if (!path.isClosed) {
            out += GlifPoint(pts[0].p.coord.x, pts[0].p.coord.y, "move", isSmooth(pts[0]))
            for (i in 0 until n - 1) {
                val a = pts[i]
                val b = pts[i + 1]
                if (a.h2.use || b.h1.use) {
                    out += GlifPoint(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord), null, false)
                    out += GlifPoint(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord), null, false)
                    out += GlifPoint(b.p.coord.x, b.p.coord.y, "curve", isSmooth(b))
                } else {
                    out += GlifPoint(b.p.coord.x, b.p.coord.y, "line", isSmooth(b))
                }
            }
            return out
        }

        // Closed contour: GLIF v2 has no "move"; each on-curve point's type reflects its incoming segment.
        val prev0 = pts[n - 1]
        val incoming0IsCurve = prev0.h2.use || pts[0].h1.use
        out += GlifPoint(pts[0].p.coord.x, pts[0].p.coord.y, if (incoming0IsCurve) "curve" else "line", isSmooth(pts[0]))
        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            val segIsCurve = a.h2.use || b.h1.use
            if (segIsCurve) {
                out += GlifPoint(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord), null, false)
                out += GlifPoint(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord), null, false)
            }
            if (i < n - 1) {
                out += GlifPoint(b.p.coord.x, b.p.coord.y, if (segIsCurve) "curve" else "line", isSmooth(b))
            }
        }
        return out
    }

    private fun parseGlifXml(xml: String, hintName: String): ParsedGlif? {
        val glyphTag = findXmlTags(xml, "glyph").firstOrNull()
        val glyphName = glyphTag?.attrs?.get("name")?.takeIf { it.isNotBlank() } ?: hintName
        val advanceWidth = findXmlTags(xml, "advance").firstOrNull()?.attrs?.get("width")?.toDoubleOrNull() ?: 500.0
        val codePoint = findXmlTags(xml, "unicode").firstOrNull()?.attrs?.get("hex")?.toIntOrNull(16)

        val anchors = findXmlTags(xml, "anchor").mapNotNull { tag ->
            val x = tag.attrs["x"]?.toDoubleOrNull() ?: return@mapNotNull null
            val y = tag.attrs["y"]?.toDoubleOrNull() ?: return@mapNotNull null
            val name = tag.attrs["name"]?.takeIf { it.isNotBlank() } ?: "anchor"
            GlyphAnchorData(
                name = name,
                x = x,
                y = y,
                kind = if (name.startsWith("_")) "mark" else "base"
            )
        }

        val shapes = mutableListOf<GlyphShapeData>()
        var contourIdx = 0
        val contourRegex = Regex("<contour\\b[^>]*>([\\s\\S]*?)</contour>", RegexOption.IGNORE_CASE)
        for (match in contourRegex.findAll(xml)) {
            val body = match.groupValues[1]
            val pts = findXmlTags(body, "point").mapNotNull { tag ->
                val x = tag.attrs["x"]?.toDoubleOrNull() ?: return@mapNotNull null
                val y = tag.attrs["y"]?.toDoubleOrNull() ?: return@mapNotNull null
                val type = tag.attrs["type"]?.lowercase(Locale.ROOT)
                val smooth = tag.attrs["smooth"].equals("yes", ignoreCase = true) ||
                    tag.attrs["smooth"].equals("true", ignoreCase = true)
                GlifPoint(x, y, type, smooth)
            }
            val path = glifPointsToPath(pts, "Path ${++contourIdx}")
            if (path != null) shapes += path
        }

        for (tag in findXmlTags(xml, "component")) {
            val base = tag.attrs["base"]?.takeIf { it.isNotBlank() } ?: continue
            val m = AffineMatrix(
                xx = tag.attrs["xScale"]?.toDoubleOrNull() ?: 1.0,
                xy = tag.attrs["xyScale"]?.toDoubleOrNull() ?: 0.0,
                yx = tag.attrs["yxScale"]?.toDoubleOrNull() ?: 0.0,
                yy = tag.attrs["yScale"]?.toDoubleOrNull() ?: 1.0,
                dx = tag.attrs["xOffset"]?.toDoubleOrNull() ?: 0.0,
                dy = tag.attrs["yOffset"]?.toDoubleOrNull() ?: 0.0
            )
            shapes += componentFromAffine(base, base, m)
        }

        return ParsedGlif(
            name = glyphName,
            advanceWidth = advanceWidth,
            codePoint = codePoint,
            anchors = anchors,
            shapes = shapes
        )
    }

    private fun glifPointsToPath(points: List<GlifPoint>, name: String): PathData? {
        if (points.isEmpty()) return null
        val isOpen = points.first().type == "move"
        val isClosed = !isOpen

        val onCurveIndices = points.indices.filter { points[it].type != null }
        if (onCurveIndices.isEmpty()) return null

        val result = onCurveIndices.map { idx ->
            val pt = points[idx]
            PathPointData(
                type = if (pt.smooth) "flat" else "corner",
                p = ControlPointData(CoordData(pt.x, pt.y), use = true),
                h1 = ControlPointData(CoordData(pt.x, pt.y), use = false),
                h2 = ControlPointData(CoordData(pt.x, pt.y), use = false)
            )
        }.toMutableList()

        val segCount = if (isClosed) onCurveIndices.size else onCurveIndices.size - 1
        for (s in 0 until segCount) {
            val fromOnIdx = onCurveIndices[s]
            val toOnIdx = onCurveIndices[(s + 1) % onCurveIndices.size]
            val offs = mutableListOf<GlifPoint>()
            var k = (fromOnIdx + 1) % points.size
            var guard = 0
            while (k != toOnIdx && guard < points.size) {
                if (points[k].type == null) offs += points[k]
                k = (k + 1) % points.size
                guard++
            }
            if (offs.isEmpty()) continue
            val nextS = (s + 1) % result.size
            val a = result[s].p.coord
            val b = result[nextS].p.coord
            when {
                offs.size >= 2 -> {
                    val h2Coord = CoordData(offs[0].x, offs[0].y)
                    val h1Coord = CoordData(offs[offs.lastIndex].x, offs[offs.lastIndex].y)
                    result[s] = result[s].copy(h2 = ControlPointData(h2Coord, use = true))
                    result[nextS] = result[nextS].copy(h1 = ControlPointData(h1Coord, use = true))
                }
                offs.size == 1 -> {
                    // Elevate quadratic off-curve control point to cubic handles
                    val q = offs[0]
                    val h2Coord = CoordData(a.x + (2.0 / 3.0) * (q.x - a.x), a.y + (2.0 / 3.0) * (q.y - a.y))
                    val h1Coord = CoordData(b.x + (2.0 / 3.0) * (q.x - b.x), b.y + (2.0 / 3.0) * (q.y - b.y))
                    result[s] = result[s].copy(h2 = ControlPointData(h2Coord, use = true))
                    result[nextS] = result[nextS].copy(h1 = ControlPointData(h1Coord, use = true))
                }
            }
        }

        return PathData(name = name, pathPoints = result, isClosed = isClosed)
    }

    // =========================================================================
    // .glyphs v2 Contour Conversion Helpers
    // =========================================================================

    private fun pathToGlyphsNodes(path: PathData): List<String> {
        val pts = path.pathPoints
        val n = pts.size
        if (n == 0) return emptyList()
        val nodes = mutableListOf<String>()

        fun smoothTag(pt: PathPointData): String =
            if (pt.type == "flat" || pt.type == "symmetric") " SMOOTH" else ""

        if (!path.isClosed) {
            nodes += "${formatNum(pts[0].p.coord.x)} ${formatNum(pts[0].p.coord.y)} LINE${smoothTag(pts[0])}"
            for (i in 0 until n - 1) {
                val a = pts[i]
                val b = pts[i + 1]
                if (a.h2.use || b.h1.use) {
                    nodes += "${formatNum(a.h2.effectiveX(a.p.coord))} ${formatNum(a.h2.effectiveY(a.p.coord))} OFFCURVE"
                    nodes += "${formatNum(b.h1.effectiveX(b.p.coord))} ${formatNum(b.h1.effectiveY(b.p.coord))} OFFCURVE"
                    nodes += "${formatNum(b.p.coord.x)} ${formatNum(b.p.coord.y)} CURVE${smoothTag(b)}"
                } else {
                    nodes += "${formatNum(b.p.coord.x)} ${formatNum(b.p.coord.y)} LINE${smoothTag(b)}"
                }
            }
            return nodes
        }

        // Official Glyphs v2 closed path ordering: segments from pts[0]->pts[1]->...->pts[0], ending on pts[0].
        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            if (a.h2.use || b.h1.use) {
                nodes += "${formatNum(a.h2.effectiveX(a.p.coord))} ${formatNum(a.h2.effectiveY(a.p.coord))} OFFCURVE"
                nodes += "${formatNum(b.h1.effectiveX(b.p.coord))} ${formatNum(b.h1.effectiveY(b.p.coord))} OFFCURVE"
                nodes += "${formatNum(b.p.coord.x)} ${formatNum(b.p.coord.y)} CURVE${smoothTag(b)}"
            } else {
                nodes += "${formatNum(b.p.coord.x)} ${formatNum(b.p.coord.y)} LINE${smoothTag(b)}"
            }
        }
        return nodes
    }

    private fun glyphsNodesToPath(nodeStrings: List<String>, isClosed: Boolean, name: String): PathData? {
        if (nodeStrings.isEmpty()) return null
        val parsed = nodeStrings.mapNotNull { raw ->
            val parts = raw.trim().split(Regex("\\s+"))
            if (parts.size < 3) return@mapNotNull null
            val x = parts[0].toDoubleOrNull() ?: return@mapNotNull null
            val y = parts[1].toDoubleOrNull() ?: return@mapNotNull null
            val kind = parts[2].uppercase(Locale.ROOT)
            val smooth = parts.size >= 4 && parts[3].equals("SMOOTH", ignoreCase = true)
            val glifType = when (kind) {
                "OFFCURVE" -> null
                "LINE" -> "line"
                "CURVE" -> "curve"
                "QCURVE" -> "qcurve"
                "MOVE" -> "move"
                else -> "line"
            }
            GlifPoint(x, y, glifType, smooth)
        }
        if (parsed.isEmpty()) return null

        val effectiveClosed = isClosed && parsed.first().type != "move"
        val onCurveIndices = parsed.indices.filter { parsed[it].type != null }
        if (onCurveIndices.isEmpty()) return null

        val result = onCurveIndices.map { idx ->
            val pt = parsed[idx]
            PathPointData(
                type = if (pt.smooth) "flat" else "corner",
                p = ControlPointData(CoordData(pt.x, pt.y), use = true),
                h1 = ControlPointData(CoordData(pt.x, pt.y), use = false),
                h2 = ControlPointData(CoordData(pt.x, pt.y), use = false)
            )
        }.toMutableList()

        val segCount = if (effectiveClosed) onCurveIndices.size else onCurveIndices.size - 1
        for (s in 0 until segCount) {
            val fromIdx = onCurveIndices[s]
            val toIdx = onCurveIndices[(s + 1) % onCurveIndices.size]
            val offs = mutableListOf<GlifPoint>()
            var k = (fromIdx + 1) % parsed.size
            var guard = 0
            while (k != toIdx && guard < parsed.size) {
                if (parsed[k].type == null) offs += parsed[k]
                k = (k + 1) % parsed.size
                guard++
            }
            if (offs.isEmpty()) continue
            val nextS = (s + 1) % result.size
            val a = result[s].p.coord
            val b = result[nextS].p.coord
            when {
                offs.size >= 2 -> {
                    result[s] = result[s].copy(h2 = ControlPointData(CoordData(offs[0].x, offs[0].y), use = true))
                    result[nextS] = result[nextS].copy(h1 = ControlPointData(CoordData(offs[offs.lastIndex].x, offs[offs.lastIndex].y), use = true))
                }
                offs.size == 1 -> {
                    val q = offs[0]
                    val h2Coord = CoordData(a.x + (2.0 / 3.0) * (q.x - a.x), a.y + (2.0 / 3.0) * (q.y - a.y))
                    val h1Coord = CoordData(b.x + (2.0 / 3.0) * (q.x - b.x), b.y + (2.0 / 3.0) * (q.y - b.y))
                    result[s] = result[s].copy(h2 = ControlPointData(h2Coord, use = true))
                    result[nextS] = result[nextS].copy(h1 = ControlPointData(h1Coord, use = true))
                }
            }
        }

        // For closed paths exported in Glyphs v2 order (last node is pts[0]), rotate so start matches pts[0].
        val ordered = if (effectiveClosed && result.size > 1 && parsed.last().type != null) {
            listOf(result.last()) + result.dropLast(1)
        } else {
            result
        }
        return PathData(name = name, pathPoints = ordered, isClosed = effectiveClosed)
    }

    // =========================================================================
    // Component Affine Transform Helpers
    // =========================================================================

    private data class AffineMatrix(
        val xx: Double = 1.0,
        val xy: Double = 0.0,
        val yx: Double = 0.0,
        val yy: Double = 1.0,
        val dx: Double = 0.0,
        val dy: Double = 0.0
    )

    private fun componentToAffine(c: ComponentInstanceData): AffineMatrix {
        val sx = if (c.isFlippedEW) -c.scaleX else c.scaleX
        val sy = if (c.isFlippedNS) -c.scaleY else c.scaleY
        val rad = Math.toRadians(c.rotation)
        val cosA = cos(rad)
        val sinA = sin(rad)
        return AffineMatrix(
            xx = sx * cosA,
            xy = sx * sinA,
            yx = -sy * sinA,
            yy = sy * cosA,
            dx = c.translateX,
            dy = c.translateY
        )
    }

    private fun componentFromAffine(name: String, link: String, m: AffineMatrix): ComponentInstanceData {
        val sx = hypot(m.xx, m.xy).let { if (it < 1e-9) 1.0 else it }
        val sy = hypot(m.yx, m.yy).let { if (it < 1e-9) 1.0 else it }
        val det = m.xx * m.yy - m.xy * m.yx
        val flipNS = det < 0.0
        val rotDeg = Math.toDegrees(atan2(m.xy, m.xx))
        return ComponentInstanceData(
            name = name,
            link = link,
            translateX = m.dx,
            translateY = m.dy,
            scaleX = sx,
            scaleY = sy,
            isFlippedNS = flipNS,
            rotation = if (abs(rotDeg) < 1e-6) 0.0 else rotDeg
        )
    }

    private fun parseGlyphsTransform(raw: String?): AffineMatrix {
        val nums = parseBraceVector(raw) ?: return AffineMatrix()
        return if (nums.size >= 6) {
            AffineMatrix(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5])
        } else {
            AffineMatrix()
        }
    }

    private fun parseBraceVector(raw: String?): List<Double>? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removePrefix("{").removeSuffix("}")
        return cleaned.split(',').mapNotNull { it.trim().toDoubleOrNull() }
    }

    private fun parseGlyphsUnicode(raw: Any?): Int? {
        val s = raw?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            s.startsWith("0x", ignoreCase = true) || s.startsWith("U+", ignoreCase = true) ->
                s.substring(2).toIntOrNull(16)
            else -> s.toIntOrNull(16)
        }?.takeIf { it in 0..0x10FFFF }
    }

    // =========================================================================
    // ZIP Helpers
    // =========================================================================

    private fun readZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            val buf = ByteArray(8192)
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    val normalized = entry.name.replace('\\', '/')
                    val content = ByteArrayOutputStream()
                    while (true) {
                        val read = zis.read(buf)
                        if (read <= 0) break
                        content.write(buf, 0, read)
                    }
                    out[normalized] = content.toByteArray()
                }
                zis.closeEntry()
            }
        }
        return out
    }

    private fun detectUfoRootPrefix(entryNames: Set<String>): String {
        val marker = entryNames.firstOrNull { name ->
            val low = name.lowercase(Locale.ROOT)
            low.endsWith("fontinfo.plist") || low.endsWith("metainfo.plist") || low.endsWith("glyphs/contents.plist")
        } ?: return ""
        val slashIdx = when {
            marker.lowercase(Locale.ROOT).endsWith("glyphs/contents.plist") ->
                marker.length - "glyphs/contents.plist".length
            else -> marker.lastIndexOf('/') + 1
        }
        return if (slashIdx > 0) marker.substring(0, slashIdx) else ""
    }

    private fun linkedListOfPairs(
        contentsMap: Map<*, *>?,
        entries: Map<String, ByteArray>,
        rootPrefix: String
    ): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val lowerMap = entries.entries.associate { it.key.lowercase(Locale.ROOT) to it.value }
        if (!contentsMap.isNullOrEmpty()) {
            for ((rawName, rawFile) in contentsMap) {
                val glyphName = rawName?.toString() ?: continue
                val fileName = rawFile?.toString() ?: continue
                val path = (rootPrefix + "glyphs/" + fileName).lowercase(Locale.ROOT)
                val xml = lowerMap[path]?.toString(Charsets.UTF_8) ?: continue
                out += glyphName to xml
            }
            return out
        }
        val glifPrefix = (rootPrefix + "glyphs/").lowercase(Locale.ROOT)
        for ((path, bytes) in entries) {
            val low = path.lowercase(Locale.ROOT)
            if (low.startsWith(glifPrefix) && low.endsWith(".glif")) {
                val base = path.substringAfterLast('/').removeSuffix(".glif")
                out += base to bytes.toString(Charsets.UTF_8)
            }
        }
        return out
    }

    // =========================================================================
    // Lightweight Pure-Kotlin XML & XML Plist Codec
    // =========================================================================

    private data class XmlTag(val name: String, val attrs: Map<String, String>)

    private val ATTR_REGEX = Regex("""([A-Za-z_:][A-Za-z0-9_.:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)')""")

    private fun findXmlTags(xml: String, tagName: String): List<XmlTag> {
        val regex = Regex("""<$tagName\b([^>]*?)/?>""", RegexOption.IGNORE_CASE)
        return regex.findAll(xml).map { m ->
            val attrText = m.groupValues[1]
            val attrs = linkedMapOf<String, String>()
            for (am in ATTR_REGEX.findAll(attrText)) {
                val k = am.groupValues[1]
                val v = if (am.groups[2] != null) am.groupValues[2] else am.groupValues[3]
                attrs[k] = unescapeXml(v)
            }
            XmlTag(tagName, attrs)
        }.toList()
    }

    private fun encodeXmlPlist(root: Any): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n")
        sb.append("<plist version=\"1.0\">\n")
        writeXmlPlistValue(sb, root, 0)
        sb.append("</plist>\n")
        return sb.toString()
    }

    private fun writeXmlPlistValue(sb: StringBuilder, value: Any?, indent: Int) {
        val pad = "  ".repeat(indent)
        when (value) {
            is Map<*, *> -> {
                if (value.isEmpty()) {
                    sb.append(pad).append("<dict/>\n")
                    return
                }
                sb.append(pad).append("<dict>\n")
                for ((k, v) in value) {
                    sb.append(pad).append("  <key>").append(escapeXml(k.toString())).append("</key>\n")
                    writeXmlPlistValue(sb, v, indent + 1)
                }
                sb.append(pad).append("</dict>\n")
            }
            is List<*> -> {
                if (value.isEmpty()) {
                    sb.append(pad).append("<array/>\n")
                    return
                }
                sb.append(pad).append("<array>\n")
                for (item in value) {
                    writeXmlPlistValue(sb, item, indent + 1)
                }
                sb.append(pad).append("</array>\n")
            }
            is Boolean -> sb.append(pad).append(if (value) "<true/>\n" else "<false/>\n")
            is Int, is Long -> sb.append(pad).append("<integer>").append(value).append("</integer>\n")
            is Double, is Float -> sb.append(pad).append("<real>").append(formatNum((value as Number).toDouble())).append("</real>\n")
            else -> sb.append(pad).append("<string>").append(escapeXml(value?.toString().orEmpty())).append("</string>\n")
        }
    }

    private fun parseXmlPlist(xml: String): Any? {
        val startIdx = xml.indexOf("<plist", ignoreCase = true)
        val bodyStart = if (startIdx >= 0) xml.indexOf('>', startIdx) + 1 else 0
        val parser = XmlPlistParser(xml, bodyStart)
        return parser.parseValue()
    }

    private class XmlPlistParser(private val s: String, private var pos: Int) {

        fun parseValue(): Any? {
            while (pos < s.length) {
                skipWsAndComments()
                if (pos >= s.length || s[pos] != '<') return null
                if (s.startsWith("</", pos)) return null
                if (s.startsWith("<?", pos) || s.startsWith("<!", pos)) {
                    val end = s.indexOf('>', pos)
                    if (end < 0) return null
                    pos = end + 1
                    continue
                }
                val tagEnd = s.indexOf('>', pos)
                if (tagEnd < 0) return null
                val rawTag = s.substring(pos + 1, tagEnd).trim()
                val selfClosing = rawTag.endsWith("/")
                val tagName = rawTag.removeSuffix("/").trim().substringBefore(' ').lowercase(Locale.ROOT)
                pos = tagEnd + 1

                return when (tagName) {
                    "dict" -> if (selfClosing) linkedMapOf<String, Any?>() else parseDict()
                    "array" -> if (selfClosing) mutableListOf<Any?>() else parseArray()
                    "string" -> if (selfClosing) "" else unescapeXml(readTextUntilEnd("string"))
                    "integer" -> if (selfClosing) 0 else readTextUntilEnd("integer").trim().toLongOrNull()?.let {
                        if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else it
                    } ?: 0
                    "real" -> if (selfClosing) 0.0 else readTextUntilEnd("real").trim().toDoubleOrNull() ?: 0.0
                    "true" -> true
                    "false" -> false
                    "key" -> if (selfClosing) "" else unescapeXml(readTextUntilEnd("key"))
                    "data", "date" -> if (selfClosing) "" else readTextUntilEnd(tagName).trim()
                    "plist" -> parseValue()
                    else -> {
                        if (!selfClosing) readTextUntilEnd(tagName)
                        null
                    }
                }
            }
            return null
        }

        private fun parseDict(): Map<String, Any?> {
            val map = linkedMapOf<String, Any?>()
            while (pos < s.length) {
                skipWsAndComments()
                if (s.startsWith("</dict", pos, ignoreCase = true)) {
                    val end = s.indexOf('>', pos)
                    pos = if (end >= 0) end + 1 else s.length
                    break
                }
                val key = parseValue()?.toString() ?: break
                val value = parseValue()
                map[key] = value
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            val list = mutableListOf<Any?>()
            while (pos < s.length) {
                skipWsAndComments()
                if (s.startsWith("</array", pos, ignoreCase = true)) {
                    val end = s.indexOf('>', pos)
                    pos = if (end >= 0) end + 1 else s.length
                    break
                }
                val value = parseValue() ?: break
                list += value
            }
            return list
        }

        private fun readTextUntilEnd(tagName: String): String {
            val closeToken = "</$tagName"
            val closeIdx = s.indexOf(closeToken, pos, ignoreCase = true)
            if (closeIdx < 0) {
                val rest = s.substring(pos)
                pos = s.length
                return rest
            }
            val text = s.substring(pos, closeIdx)
            val end = s.indexOf('>', closeIdx)
            pos = if (end >= 0) end + 1 else s.length
            return text
        }

        private fun skipWsAndComments() {
            while (pos < s.length) {
                while (pos < s.length && s[pos].isWhitespace()) pos++
                if (s.startsWith("<!--", pos)) {
                    val end = s.indexOf("-->", pos + 4)
                    pos = if (end >= 0) end + 3 else s.length
                } else {
                    break
                }
            }
        }
    }

    // =========================================================================
    // OpenStep Plist Codec (.glyphs v2)
    // =========================================================================

    private fun encodeOpenStepPlist(root: Map<String, Any>): String {
        val sb = StringBuilder()
        writeOpenStepValue(sb, root, 0)
        sb.append("\n")
        return sb.toString()
    }

    private fun writeOpenStepValue(sb: StringBuilder, value: Any?, indent: Int) {
        val pad = "  ".repeat(indent)
        when (value) {
            is Map<*, *> -> {
                sb.append("{\n")
                for ((k, v) in value) {
                    sb.append(pad).append("  ")
                        .append(quoteOpenStep(k.toString()))
                        .append(" = ")
                    writeOpenStepValue(sb, v, indent + 1)
                    sb.append(";\n")
                }
                sb.append(pad).append("}")
            }
            is List<*> -> {
                if (value.isEmpty()) {
                    sb.append("()")
                    return
                }
                sb.append("(\n")
                value.forEachIndexed { idx, item ->
                    sb.append(pad).append("  ")
                    writeOpenStepValue(sb, item, indent + 1)
                    if (idx < value.lastIndex) sb.append(",")
                    sb.append("\n")
                }
                sb.append(pad).append(")")
            }
            is Int, is Long -> sb.append(value.toString())
            is Double, is Float -> sb.append(formatNum((value as Number).toDouble()))
            is Boolean -> sb.append(if (value) "1" else "0")
            else -> sb.append(quoteOpenStep(value?.toString().orEmpty()))
        }
    }

    private fun quoteOpenStep(s: String): String {
        if (s.isNotEmpty() && s.all { it.isLetterOrDigit() || it == '_' }) {
            return s
        }
        val sb = StringBuilder("\"")
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private class OpenStepPlistParser(private val s: String) {
        private var pos = 0

        fun parse(): Any? {
            skipTrivia()
            return parseValue()
        }

        private fun parseValue(): Any? {
            skipTrivia()
            if (pos >= s.length) return null
            return when (s[pos]) {
                '{' -> parseDict()
                '(' -> parseArray()
                '"' -> parseQuotedString()
                '<' -> parseDataLiteral()
                else -> parseUnquotedString()
            }
        }

        private fun parseDict(): Map<String, Any?> {
            pos++ // '{'
            val map = linkedMapOf<String, Any?>()
            while (pos < s.length) {
                skipTrivia()
                if (pos >= s.length) break
                if (s[pos] == '}') {
                    pos++
                    break
                }
                val key = when (s[pos]) {
                    '"' -> parseQuotedString()
                    else -> parseUnquotedString()
                }
                skipTrivia()
                if (pos < s.length && s[pos] == '=') {
                    pos++
                }
                val value = parseValue()
                map[key] = value
                skipTrivia()
                if (pos < s.length && s[pos] == ';') {
                    pos++
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            pos++ // '('
            val list = mutableListOf<Any?>()
            while (pos < s.length) {
                skipTrivia()
                if (pos >= s.length) break
                if (s[pos] == ')') {
                    pos++
                    break
                }
                val value = parseValue()
                list += value
                skipTrivia()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                }
            }
            return list
        }

        private fun parseQuotedString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val ch = s[pos++]
                if (ch == '"') break
                if (ch == '\\' && pos < s.length) {
                    when (val esc = s[pos++]) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        'U', 'u' -> {
                            val end = (pos + 4).coerceAtMost(s.length)
                            val hex = s.substring(pos, end)
                            val cp = hex.toIntOrNull(16)
                            if (cp != null) {
                                sb.append(cp.toChar())
                                pos = end
                            } else {
                                sb.append(esc)
                            }
                        }
                        in '0'..'7' -> {
                            var oct = esc.toString()
                            var count = 0
                            while (count < 2 && pos < s.length && s[pos] in '0'..'7') {
                                oct += s[pos++]
                                count++
                            }
                            sb.append(oct.toInt(8).toChar())
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun parseDataLiteral(): String {
            pos++ // '<'
            val start = pos
            while (pos < s.length && s[pos] != '>') pos++
            val value = s.substring(start, pos).trim()
            if (pos < s.length && s[pos] == '>') pos++
            return value
        }

        private fun parseUnquotedString(): String {
            val start = pos
            while (pos < s.length) {
                val ch = s[pos]
                if (ch.isWhitespace() || ch in "{}()=,;\"") break
                if (ch == '/' && pos + 1 < s.length && (s[pos + 1] == '/' || s[pos + 1] == '*')) break
                pos++
            }
            return s.substring(start, pos)
        }

        private fun skipTrivia() {
            while (pos < s.length) {
                when {
                    s[pos].isWhitespace() -> pos++
                    s[pos] == '/' && pos + 1 < s.length && s[pos + 1] == '/' -> {
                        pos += 2
                        while (pos < s.length && s[pos] != '\n') pos++
                    }
                    s[pos] == '/' && pos + 1 < s.length && s[pos + 1] == '*' -> {
                        pos += 2
                        val end = s.indexOf("*/", pos)
                        pos = if (end >= 0) end + 2 else s.length
                    }
                    else -> return
                }
            }
        }
    }

    // =========================================================================
    // Scalar & Escaping Utilities
    // =========================================================================

    private fun formatNumberValue(v: Double): Any =
        if (abs(v - v.roundToInt()) < 1e-6) v.roundToInt() else v

    private fun formatNum(v: Double): String {
        val rounded = v.roundToInt()
        if (abs(v - rounded) < 1e-6) return rounded.toString()
        return String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
    }

    private fun escapeXml(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun unescapeXml(s: String): String {
        if ('&' !in s) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '&') {
                val semi = s.indexOf(';', i + 1)
                if (semi > i) {
                    val entity = s.substring(i + 1, semi)
                    val decoded = when {
                        entity == "amp" -> "&"
                        entity == "lt" -> "<"
                        entity == "gt" -> ">"
                        entity == "quot" -> "\""
                        entity == "apos" -> "'"
                        entity.startsWith("#x", ignoreCase = true) ->
                            entity.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                        entity.startsWith("#") ->
                            entity.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) }
                        else -> null
                    }
                    if (decoded != null) {
                        sb.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
            }
            sb.append(s[i++])
        }
        return sb.toString()
    }

    private fun Any?.asStringOrNull(): String? = when (this) {
        null -> null
        is String -> this
        else -> toString()
    }

    private fun Any?.asIntOrNull(): Int? = when (this) {
        null -> null
        is Int -> this
        is Long -> this.toInt()
        is Double -> this.roundToInt()
        is Float -> this.roundToInt()
        is String -> trim().toIntOrNull() ?: trim().toDoubleOrNull()?.roundToInt()
        else -> toString().trim().toIntOrNull()
    }

    private fun Any?.asDoubleOrNull(): Double? = when (this) {
        null -> null
        is Number -> this.toDouble()
        is String -> trim().toDoubleOrNull()
        else -> toString().trim().toDoubleOrNull()
    }

    private fun Char.isHex(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}
