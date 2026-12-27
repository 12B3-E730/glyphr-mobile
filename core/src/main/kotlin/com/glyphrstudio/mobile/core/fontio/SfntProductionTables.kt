package com.glyphrstudio.mobile.core.fontio

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.hinting.GaspRange
import com.glyphrstudio.mobile.core.model.FontAxisData
import com.glyphrstudio.mobile.core.model.FontMasterData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.opentype.CompiledOpenType
import com.glyphrstudio.mobile.core.variable.defaultMasterId
import com.glyphrstudio.mobile.core.variable.masterLayerOf
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val SFNT_CHECKSUM_ADJUST_TARGET = 0xB1B0AFBAu
private const val GVAR_FLAG_INTERMEDIATE_REGION = 0x4000
private const val PACKED_DELTAS_ZERO = 0x80
private const val PACKED_DELTAS_WORDS = 0x40

private data class GlyfPt(val x: Int, val y: Int, val onCurve: Boolean)

private data class MasterRegion(
    val master: FontMasterData,
    val peakNorm: DoubleArray,
    val peakF2Dot14: ShortArray,
    val startF2Dot14: ShortArray,
    val endF2Dot14: ShortArray,
    val isIntermediate: Boolean
)

fun parseSfntTables(sfntBytes: ByteArray): LinkedHashMap<String, ByteArray> {
    require(sfntBytes.size >= 12) { "SFNT buffer too small (${sfntBytes.size} bytes)" }
    val numTables = readU16(sfntBytes, 4)
    val dirEnd = 12 + numTables * 16
    require(sfntBytes.size >= dirEnd) { "SFNT table directory truncated" }
    val tables = LinkedHashMap<String, ByteArray>(numTables)
    for (i in 0 until numTables) {
        val rec = 12 + i * 16
        val tag = String(sfntBytes, rec, 4, Charsets.ISO_8859_1)
        val offset = readU32(sfntBytes, rec + 8)
        val length = readU32(sfntBytes, rec + 12)
        require(offset >= 0L && length >= 0L && offset + length <= sfntBytes.size.toLong()) {
            "SFNT table '$tag' bounds out of range"
        }
        val offInt = offset.toInt()
        tables[tag] = sfntBytes.copyOfRange(offInt, offInt + length.toInt())
    }
    return tables
}

fun rebuildSfnt(tables: Map<String, ByteArray>, sfntVersion: Int = 0x00010000): ByteArray {
    val sorted = tables.entries
        .map { (k, v) -> normalizeTag(k) to v }
        .sortedBy { it.first }
    val numTables = sorted.size
    val entrySelector = if (numTables > 0) 31 - numTables.countLeadingZeroBits() else 0
    val searchRange = if (numTables > 0) (1 shl entrySelector) * 16 else 0
    val rangeShift = if (numTables > 0) numTables * 16 - searchRange else 0

    val headerSize = 12 + numTables * 16
    var cursor = headerSize
    val offsets = IntArray(numTables)
    val dataToWrite = ArrayList<ByteArray>(numTables)
    val checksums = UIntArray(numTables)
    var headOffset = -1
    var headLength = 0

    for (i in sorted.indices) {
        val (tag, rawBytes) = sorted[i]
        val bytes = if (tag == "head" && rawBytes.size >= 12) {
            rawBytes.copyOf().also {
                it[8] = 0
                it[9] = 0
                it[10] = 0
                it[11] = 0
            }
        } else {
            rawBytes
        }
        offsets[i] = cursor
        dataToWrite += bytes
        checksums[i] = tableChecksum(bytes)
        if (tag == "head") {
            headOffset = cursor
            headLength = bytes.size
        }
        val paddedLen = (bytes.size + 3) and 3.inv()
        cursor += paddedLen
    }

    val out = ByteArrayOutputStream(cursor)
    val dos = DataOutputStream(out)
    dos.writeInt(sfntVersion)
    dos.writeShort(numTables)
    dos.writeShort(searchRange)
    dos.writeShort(entrySelector)
    dos.writeShort(rangeShift)

    for (i in sorted.indices) {
        val (tag, rawBytes) = sorted[i]
        writeTag(dos, tag)
        dos.writeInt(checksums[i].toInt())
        dos.writeInt(offsets[i])
        dos.writeInt(rawBytes.size)
    }

    for (bytes in dataToWrite) {
        dos.write(bytes)
        val pad = (4 - (bytes.size and 3)) and 3
        repeat(pad) { dos.writeByte(0) }
    }
    dos.flush()

    val result = out.toByteArray()
    if (headOffset >= 0 && headLength >= 12) {
        val total = tableChecksum(result)
        val adjustment = (SFNT_CHECKSUM_ADJUST_TARGET - total).toInt()
        writeI32(result, headOffset + 8, adjustment)
    }
    return result
}

fun buildFvarTable(project: GlyphrProject): ByteArray {
    val axes = project.axes
    val defId = defaultMasterId(project)
    val defMaster = project.masters.firstOrNull { it.id == defId }
    val secondaryMasters = project.masters.filter { it.id != defId }

    val orderedInstances = buildList {
        add(defMaster)
        addAll(secondaryMasters)
    }

    val axisCount = axes.size
    val instanceCount = orderedInstances.size
    val axisSize = 20
    val instanceSize = 4 + axisCount * 4

    val out = ByteArrayOutputStream()
    val dos = DataOutputStream(out)

    // fvar v1.0 header (16 bytes)
    dos.writeShort(1) // majorVersion
    dos.writeShort(0) // minorVersion
    dos.writeShort(16) // axesArrayOffset
    dos.writeShort(2) // reserved (must be 2)
    dos.writeShort(axisCount)
    dos.writeShort(axisSize)
    dos.writeShort(instanceCount)
    dos.writeShort(instanceSize)

    // VariationAxisRecord array
    axes.forEachIndexed { idx, axis ->
        writeTag(dos, axis.tag)
        dos.writeInt(toFixed16_16(axis.min))
        dos.writeInt(toFixed16_16(axis.default))
        dos.writeInt(toFixed16_16(axis.max))
        dos.writeShort(if (axis.hidden) 0x0001 else 0)
        dos.writeShort(256 + idx)
    }

    // InstanceRecord array: default instance first, then secondary masters.
    var secondaryNameOffset = 0
    orderedInstances.forEachIndexed { idx, master ->
        val subfamilyNameId = if (idx == 0) {
            2
        } else {
            256 + axisCount + secondaryNameOffset++
        }
        dos.writeShort(subfamilyNameId)
        dos.writeShort(0) // flags
        for (axis in axes) {
            val coord = (master?.location?.get(axis.tag) ?: axis.default)
                .coerceIn(axis.min, axis.max)
            dos.writeInt(toFixed16_16(coord))
        }
    }

    dos.flush()
    return out.toByteArray()
}

fun buildAvarTable(project: GlyphrProject): ByteArray {
    val axes = project.axes
    val out = ByteArrayOutputStream()
    val dos = DataOutputStream(out)

    // avar v1.0 header (8 bytes)
    dos.writeShort(1) // majorVersion
    dos.writeShort(0) // minorVersion
    dos.writeShort(0) // reserved
    dos.writeShort(axes.size)

    // Identity segment maps [-1 -> -1, 0 -> 0, 1 -> 1] in F2Dot14 per axis.
    repeat(axes.size) {
        dos.writeShort(3) // positionMapCount
        dos.writeShort(-16384)
        dos.writeShort(-16384)
        dos.writeShort(0)
        dos.writeShort(0)
        dos.writeShort(16384)
        dos.writeShort(16384)
    }

    dos.flush()
    return out.toByteArray()
}

fun buildHvarTable(project: GlyphrProject, compiled: CompiledOpenType): ByteArray {
    val axes = project.axes
    val regions = buildMasterRegions(project)
    val glyphs = compiled.glyphs

    // Build VariationRegionList.
    val regionListOut = ByteArrayOutputStream()
    val regionDos = DataOutputStream(regionListOut)
    regionDos.writeShort(axes.size)
    regionDos.writeShort(regions.size)
    for (region in regions) {
        for (a in axes.indices) {
            regionDos.writeShort(region.startF2Dot14[a].toInt())
            regionDos.writeShort(region.peakF2Dot14[a].toInt())
            regionDos.writeShort(region.endF2Dot14[a].toInt())
        }
    }
    regionDos.flush()
    val regionListBytes = regionListOut.toByteArray()

    // Build ItemVariationData if at least one non-default variation region exists.
    val ivdBytes: ByteArray? = if (regions.isNotEmpty()) {
        val deltaRows = Array(glyphs.size) { IntArray(regions.size) }
        var needsWords = false
        for (gid in glyphs.indices) {
            val cg = glyphs[gid]
            val item = cg.sourceItemId?.let(project::getItem) ?: continue
            if (item.layers.isEmpty()) continue
            for (rIdx in regions.indices) {
                val mId = regions[rIdx].master.id
                if (mId !in item.layers) continue
                val layer = masterLayerOf(item, mId, project)
                val delta = (layer.advanceWidth.roundToInt().coerceAtLeast(0) - cg.hmtxAdvanceWidth)
                    .coerceIn(-32768, 32767)
                deltaRows[gid][rIdx] = delta
                if (delta < -128 || delta > 127) needsWords = true
            }
        }

        val ivdOut = ByteArrayOutputStream()
        val ivdDos = DataOutputStream(ivdOut)
        ivdDos.writeShort(glyphs.size) // itemCount
        ivdDos.writeShort(if (needsWords) regions.size else 0) // wordDeltaCount
        ivdDos.writeShort(regions.size) // regionIndexCount
        for (rIdx in regions.indices) {
            ivdDos.writeShort(rIdx)
        }
        for (row in deltaRows) {
            for (d in row) {
                if (needsWords) {
                    ivdDos.writeShort(d)
                } else {
                    ivdDos.writeByte(d)
                }
            }
        }
        ivdDos.flush()
        ivdOut.toByteArray()
    } else {
        null
    }

    // Build ItemVariationStore.
    val ivsOut = ByteArrayOutputStream()
    val ivsDos = DataOutputStream(ivsOut)
    ivsDos.writeShort(1) // format
    if (ivdBytes != null) {
        val regionListOffset = 12
        ivsDos.writeInt(regionListOffset)
        ivsDos.writeShort(1) // itemVariationDataCount
        ivsDos.writeInt(regionListOffset + regionListBytes.size)
        ivsDos.write(regionListBytes)
        ivsDos.write(ivdBytes)
    } else {
        val regionListOffset = 8
        ivsDos.writeInt(regionListOffset)
        ivsDos.writeShort(0) // itemVariationDataCount
        ivsDos.write(regionListBytes)
    }
    ivsDos.flush()
    val ivsBytes = ivsOut.toByteArray()

    // Build HVAR v1.0 table.
    val out = ByteArrayOutputStream()
    val dos = DataOutputStream(out)
    dos.writeShort(1) // majorVersion
    dos.writeShort(0) // minorVersion
    dos.writeInt(20) // itemVariationStoreOffset
    dos.writeInt(0) // advanceWidthMappingOffset (direct gid mapping)
    dos.writeInt(0) // lsbMappingOffset
    dos.writeInt(0) // rsbMappingOffset
    dos.write(ivsBytes)
    dos.flush()
    return out.toByteArray()
}

fun buildGvarTable(
    project: GlyphrProject,
    compiled: CompiledOpenType,
    sfntBytes: ByteArray
): ByteArray? {
    val axes = project.axes
    val regions = buildMasterRegions(project)
    if (axes.isEmpty() || regions.isEmpty() || sfntBytes.size < 12) return null

    val tables = try {
        parseSfntTables(sfntBytes)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val head = tables["head"] ?: return null
    val maxp = tables["maxp"] ?: return null
    val loca = tables["loca"] ?: return null
    val glyf = tables["glyf"] ?: return null
    if (head.size < 52 || maxp.size < 6) return null

    val indexToLocFormat = readI16(head, 50)
    val numGlyphs = readU16(maxp, 4)
    val locaEntrySize = if (indexToLocFormat == 0) 2 else 4
    if (loca.size < (numGlyphs + 1) * locaEntrySize) return null

    fun locaOffset(gid: Int): Int {
        return if (indexToLocFormat == 0) {
            readU16(loca, gid * 2) * 2
        } else {
            readU32(loca, gid * 4).toInt()
        }
    }

    val upm = project.settings.font.upm.coerceIn(16, 16384).toDouble()
    val masterProjects = regions.associate { region ->
        region.master.id to projectWithMasterShapes(project, region.master.id)
    }

    val glyphDataBlocks = Array(numGlyphs) { ByteArray(0) }
    val limit = min(numGlyphs, compiled.glyphs.size)

    for (gid in 0 until limit) {
        val cg = compiled.glyphs[gid]
        val item = cg.sourceItemId?.let(project::getItem) ?: continue
        val start = locaOffset(gid)
        val end = locaOffset(gid + 1)
        if (start < 0 || end < start || end > glyf.size) continue

        val glyfContours = if (end > start) {
            decodeGlyfSimpleContours(glyf, start, end) ?: continue
        } else {
            emptyList()
        }
        val numOutlinePts = glyfContours.sumOf { it.size }
        val totalPts = numOutlinePts + 4

        val defPaths = if (item.shapes.isNotEmpty()) {
            ShapeOps.normalizeWindingForFormat(ShapeResolver.resolvePaths(item, project), "ttf")
        } else {
            emptyList()
        }

        val tupleHeaders = mutableListOf<ByteArray>()
        val tupleDataList = mutableListOf<ByteArray>()

        for (rIdx in regions.indices) {
            val region = regions[rIdx]
            val mId = region.master.id
            val mProject = masterProjects[mId] ?: continue
            val mItem = mProject.getItem(item.id) ?: continue
            val hasOwnLayer = mId in item.layers
            val advDelta = if (hasOwnLayer) {
                (mItem.advanceWidth.roundToInt().coerceAtLeast(0) - cg.hmtxAdvanceWidth)
                    .coerceIn(-32768, 32767)
            } else {
                0
            }

            val mPaths = if (mItem.shapes.isNotEmpty()) {
                ShapeOps.normalizeWindingForFormat(ShapeResolver.resolvePaths(mItem, mProject), "ttf")
            } else {
                emptyList()
            }

            val xDeltas = IntArray(totalPts)
            val yDeltas = IntArray(totalPts)
            var matched = true

            if (numOutlinePts > 0) {
                if (!computeOutlineDeltas(glyfContours, defPaths, mPaths, upm, xDeltas, yDeltas)) {
                    matched = false
                }
            }
            if (!matched) continue

            // Phantom points: [LSB, advanceWidth, TSB, advanceHeight].
            xDeltas[numOutlinePts + 1] = advDelta

            if (xDeltas.all { it == 0 } && yDeltas.all { it == 0 }) continue

            val packedX = encodePackedDeltas(xDeltas)
            val packedY = encodePackedDeltas(yDeltas)
            val serializedSize = packedX.size + packedY.size
            if (serializedSize > 65535) continue

            val thOut = ByteArrayOutputStream()
            val thDos = DataOutputStream(thOut)
            thDos.writeShort(serializedSize)
            val flags = if (region.isIntermediate) GVAR_FLAG_INTERMEDIATE_REGION else 0
            thDos.writeShort((rIdx and 0x0FFF) or flags)
            if (region.isIntermediate) {
                for (v in region.startF2Dot14) thDos.writeShort(v.toInt())
                for (v in region.endF2Dot14) thDos.writeShort(v.toInt())
            }
            thDos.flush()

            tupleHeaders += thOut.toByteArray()
            tupleDataList += (packedX + packedY)
        }

        if (tupleHeaders.isEmpty()) continue
        val headerBytesLen = 4 + tupleHeaders.sumOf { it.size }
        if (headerBytesLen > 65535) continue

        val gvOut = ByteArrayOutputStream()
        val gvDos = DataOutputStream(gvOut)
        gvDos.writeShort(tupleHeaders.size)
        gvDos.writeShort(headerBytesLen)
        for (h in tupleHeaders) gvDos.write(h)
        for (d in tupleDataList) gvDos.write(d)
        if (gvOut.size() and 1 != 0) gvDos.writeByte(0)
        gvDos.flush()
        glyphDataBlocks[gid] = gvOut.toByteArray()
    }

    // Build sharedTuples (peak tuples from non-default masters).
    val sharedOut = ByteArrayOutputStream()
    val sharedDos = DataOutputStream(sharedOut)
    for (region in regions) {
        for (v in region.peakF2Dot14) sharedDos.writeShort(v.toInt())
    }
    sharedDos.flush()
    val sharedTuplesBytes = sharedOut.toByteArray()

    val offsetsTableSize = (numGlyphs + 1) * 4
    val sharedTuplesOffset = 20 + offsetsTableSize
    val glyphDataArrayOffset = sharedTuplesOffset + sharedTuplesBytes.size

    val out = ByteArrayOutputStream()
    val dos = DataOutputStream(out)

    // gvar v1.0 header (20 bytes)
    dos.writeShort(1) // majorVersion
    dos.writeShort(0) // minorVersion
    dos.writeShort(axes.size)
    dos.writeShort(regions.size) // sharedTupleCount
    dos.writeInt(sharedTuplesOffset)
    dos.writeShort(numGlyphs)
    dos.writeShort(1) // flags: 1 = Offset32 array
    dos.writeInt(glyphDataArrayOffset)

    var dataCursor = 0
    for (gid in 0 until numGlyphs) {
        dos.writeInt(dataCursor)
        dataCursor += glyphDataBlocks[gid].size
    }
    dos.writeInt(dataCursor)

    dos.write(sharedTuplesBytes)
    for (block in glyphDataBlocks) {
        if (block.isNotEmpty()) dos.write(block)
    }
    dos.flush()
    return out.toByteArray()
}

fun buildGaspTable(ranges: List<GaspRange>): ByteArray {
    val sorted = ranges.sortedBy { it.maxPPEM.coerceIn(0, 65535) }
    val out = ByteArrayOutputStream(4 + sorted.size * 4)
    val dos = DataOutputStream(out)
    dos.writeShort(1) // version 1 supports symmetric smoothing/gridfit flags
    dos.writeShort(sorted.size)
    for (range in sorted) {
        dos.writeShort(range.maxPPEM.coerceIn(0, 65535))
        dos.writeShort(range.behavior and 0xFFFF)
    }
    dos.flush()
    return out.toByteArray()
}

fun injectGaspTable(ttfBytes: ByteArray, ranges: List<GaspRange>): ByteArray {
    if (ranges.isEmpty() || ttfBytes.size < 12) return ttfBytes
    val sfntVersion = readI32(ttfBytes, 0)
    val tables = parseSfntTables(ttfBytes)
    tables["gasp"] = buildGaspTable(ranges)
    return rebuildSfnt(tables, sfntVersion)
}

fun injectVariableTables(
    ttfBytes: ByteArray,
    project: GlyphrProject,
    compiled: CompiledOpenType
): ByteArray {
    if (project.axes.isEmpty() || project.masters.size < 2 || ttfBytes.size < 12) return ttfBytes
    val sfntVersion = readI32(ttfBytes, 0)
    val tables = parseSfntTables(ttfBytes)
    tables["fvar"] = buildFvarTable(project)
    tables["avar"] = buildAvarTable(project)
    tables["HVAR"] = buildHvarTable(project, compiled)
    buildGvarTable(project, compiled, ttfBytes)?.let { tables["gvar"] = it }
    return rebuildSfnt(tables, sfntVersion)
}

// ---------------------------------------------------------------------------
// Internal helpers
// ---------------------------------------------------------------------------

private fun buildMasterRegions(project: GlyphrProject): List<MasterRegion> {
    val axes = project.axes
    val defId = defaultMasterId(project)
    val varMasters = project.masters.filter { it.id != defId }
    if (axes.isEmpty() || varMasters.isEmpty()) return emptyList()

    val peakNorms = varMasters.map { master ->
        DoubleArray(axes.size) { aIdx ->
            val axis = axes[aIdx]
            normalizeAxisCoord(axis, master.location[axis.tag] ?: axis.default)
        }
    }

    val validIndices = peakNorms.indices.filter { idx ->
        peakNorms[idx].any { abs(it) > 1e-6 }
    }
    if (validIndices.isEmpty()) return emptyList()

    val posPeaksByAxis = Array(axes.size) { aIdx ->
        validIndices.map { peakNorms[it][aIdx] }.filter { it > 1e-6 }.distinct().sorted()
    }
    val negPeaksByAxis = Array(axes.size) { aIdx ->
        validIndices.map { peakNorms[it][aIdx] }.filter { it < -1e-6 }.distinct().sorted()
    }

    return validIndices.map { idx ->
        val peakN = peakNorms[idx]
        val startF = ShortArray(axes.size)
        val peakF = ShortArray(axes.size)
        val endF = ShortArray(axes.size)
        var intermediate = false

        for (aIdx in axes.indices) {
            val p = peakN[aIdx]
            val pShort = toF2Dot14(p)
            peakF[aIdx] = pShort
            when {
                p > 1e-6 -> {
                    val axisPeaks = posPeaksByAxis[aIdx]
                    val prev = axisPeaks.lastOrNull { it < p - 1e-6 } ?: 0.0
                    val next = axisPeaks.firstOrNull { it > p + 1e-6 } ?: p
                    startF[aIdx] = toF2Dot14(prev)
                    endF[aIdx] = toF2Dot14(next)
                    if (prev > 1e-6 || next > p + 1e-6) intermediate = true
                }
                p < -1e-6 -> {
                    val axisPeaks = negPeaksByAxis[aIdx]
                    val prev = axisPeaks.lastOrNull { it < p - 1e-6 } ?: p
                    val next = axisPeaks.firstOrNull { it > p + 1e-6 } ?: 0.0
                    startF[aIdx] = toF2Dot14(prev)
                    endF[aIdx] = toF2Dot14(next)
                    if (prev < p - 1e-6 || next < -1e-6) intermediate = true
                }
                else -> {
                    startF[aIdx] = 0
                    endF[aIdx] = 0
                }
            }
        }

        MasterRegion(
            master = varMasters[idx],
            peakNorm = peakN,
            peakF2Dot14 = peakF,
            startF2Dot14 = startF,
            endF2Dot14 = endF,
            isIntermediate = intermediate
        )
    }
}

private fun normalizeAxisCoord(axis: FontAxisData, value: Double): Double {
    val clamped = value.coerceIn(axis.min, axis.max)
    return when {
        clamped == axis.default -> 0.0
        clamped < axis.default -> {
            val span = axis.default - axis.min
            if (span > 1e-9) ((clamped - axis.default) / span).coerceIn(-1.0, 0.0) else 0.0
        }
        else -> {
            val span = axis.max - axis.default
            if (span > 1e-9) ((clamped - axis.default) / span).coerceIn(0.0, 1.0) else 0.0
        }
    }
}

private fun projectWithMasterShapes(project: GlyphrProject, masterId: String): GlyphrProject {
    fun swapMap(map: Map<String, GlyphData>): Map<String, GlyphData> = map.mapValues { (_, g) ->
        val layer = g.layers[masterId]
        if (layer != null) g.copy(advanceWidth = layer.advanceWidth, shapes = layer.shapes) else g
    }
    return project.copy(
        glyphs = swapMap(project.glyphs),
        ligatures = swapMap(project.ligatures),
        contextualAlternatives = swapMap(project.contextualAlternatives),
        positionalAlternatives = swapMap(project.positionalAlternatives),
        components = swapMap(project.components)
    )
}

private fun decodeGlyfSimpleContours(glyf: ByteArray, locStart: Int, locEnd: Int): List<List<GlyfPt>>? {
    if (locEnd - locStart < 10) return null
    val numContours = readI16(glyf, locStart)
    if (numContours == 0) return emptyList()
    if (numContours < 0) return null

    var pos = locStart + 10
    if (pos + numContours * 2 + 2 > locEnd) return null
    val endPts = IntArray(numContours)
    for (i in 0 until numContours) {
        val v = readU16(glyf, pos)
        pos += 2
        if (i > 0 && v < endPts[i - 1]) return null
        endPts[i] = v
    }
    val numPts = endPts.last() + 1
    val instrLen = readU16(glyf, pos)
    pos += 2 + instrLen
    if (pos > locEnd) return null

    val flags = IntArray(numPts)
    var fi = 0
    while (fi < numPts) {
        if (pos >= locEnd) return null
        val flag = glyf[pos++].toInt() and 0xFF
        flags[fi++] = flag
        if ((flag and 0x08) != 0) {
            if (pos >= locEnd) return null
            val repeat = glyf[pos++].toInt() and 0xFF
            repeat(repeat) {
                if (fi >= numPts) return null
                flags[fi++] = flag
            }
        }
    }

    val xs = IntArray(numPts)
    var x = 0
    for (i in 0 until numPts) {
        val f = flags[i]
        val dx = when {
            (f and 0x02) != 0 -> {
                if (pos >= locEnd) return null
                val mag = glyf[pos++].toInt() and 0xFF
                if ((f and 0x10) != 0) mag else -mag
            }
            (f and 0x10) != 0 -> 0
            else -> {
                if (pos + 2 > locEnd) return null
                val v = readI16(glyf, pos)
                pos += 2
                v
            }
        }
        x += dx
        xs[i] = x
    }

    val ys = IntArray(numPts)
    var y = 0
    for (i in 0 until numPts) {
        val f = flags[i]
        val dy = when {
            (f and 0x04) != 0 -> {
                if (pos >= locEnd) return null
                val mag = glyf[pos++].toInt() and 0xFF
                if ((f and 0x20) != 0) mag else -mag
            }
            (f and 0x20) != 0 -> 0
            else -> {
                if (pos + 2 > locEnd) return null
                val v = readI16(glyf, pos)
                pos += 2
                v
            }
        }
        y += dy
        ys[i] = y
    }

    val contours = ArrayList<List<GlyfPt>>(numContours)
    var start = 0
    for (end in endPts) {
        if (end < start || end >= numPts) return null
        val pts = ArrayList<GlyfPt>(end - start + 1)
        for (i in start..end) {
            pts += GlyfPt(xs[i], ys[i], (flags[i] and 0x01) != 0)
        }
        contours += pts
        start = end + 1
    }
    return contours
}

private fun computeOutlineDeltas(
    glyfContours: List<List<GlyfPt>>,
    defPaths: List<PathData>,
    mPaths: List<PathData>,
    upm: Double,
    xDeltas: IntArray,
    yDeltas: IntArray
): Boolean {
    if (defPaths.size != mPaths.size || defPaths.size != glyfContours.size) return false
    for (i in defPaths.indices) {
        if (defPaths[i].pathPoints.size != mPaths[i].pathPoints.size) return false
        if (defPaths[i].isClosed != mPaths[i].isClosed) return false
    }

    // Match each glyf contour to its corresponding default path contour.
    val unusedDef = defPaths.indices.toMutableList()
    val defOrder = IntArray(glyfContours.size)
    for (c in glyfContours.indices) {
        val gPts = glyfContours[c]
        val gcx = gPts.sumOf { it.x.toDouble() } / gPts.size
        val gcy = gPts.sumOf { it.y.toDouble() } / gPts.size
        val gSpan = (gPts.maxOf { it.x } - gPts.minOf { it.x }) + (gPts.maxOf { it.y } - gPts.minOf { it.y })
        val bestListIdx = unusedDef.indices.minWithOrNull(
            compareBy<Int>(
                { idx ->
                    val b = BezierMath.pathBounds(defPaths[unusedDef[idx]])
                    if (b == null) Double.POSITIVE_INFINITY
                    else (hypot(b.centerX - gcx, b.centerY - gcy) * 100.0).roundToInt() / 100.0
                },
                { idx ->
                    val b = BezierMath.pathBounds(defPaths[unusedDef[idx]])
                    if (b == null) Double.POSITIVE_INFINITY
                    else abs((b.width + b.height) - gSpan)
                }
            )
        ) ?: return false
        defOrder[c] = unusedDef.removeAt(bestListIdx)
    }

    val exactTol = max(3.0, upm * 0.01)
    val curveTol = max(24.0, upm * 0.15)
    var baseIdx = 0

    for (c in glyfContours.indices) {
        val gPts = glyfContours[c]
        val dPath = defPaths[defOrder[c]]
        val mPath = mPaths[defOrder[c]]
        val dPts = dPath.pathPoints
        val mPts = mPath.pathPoints
        val n = dPts.size
        if (n == 0) {
            baseIdx += gPts.size
            continue
        }

        if (gPts.size == n) {
            // Exact anchor count: align possible start-point rotation and winding reversal.
            var bestRev = false
            var bestShift = 0
            var bestMaxDist = Double.POSITIVE_INFINITY
            var bestSumDist = Double.POSITIVE_INFINITY
            for (rev in booleanArrayOf(false, true)) {
                for (shift in 0 until n) {
                    var sumDist = 0.0
                    var maxDist = 0.0
                    for (k in 0 until n) {
                        val pIdx = if (rev) (shift - k + n) % n else (shift + k) % n
                        val d = hypot(
                            gPts[k].x - dPts[pIdx].p.coord.x,
                            gPts[k].y - dPts[pIdx].p.coord.y
                        )
                        sumDist += d
                        if (d > maxDist) maxDist = d
                    }
                    if (sumDist < bestSumDist) {
                        bestSumDist = sumDist
                        bestMaxDist = maxDist
                        bestRev = rev
                        bestShift = shift
                    }
                }
            }
            if (bestMaxDist <= exactTol) {
                for (k in 0 until n) {
                    val pIdx = if (bestRev) (bestShift - k + n) % n else (bestShift + k) % n
                    xDeltas[baseIdx + k] = (mPts[pIdx].p.coord.x - dPts[pIdx].p.coord.x).roundToInt()
                    yDeltas[baseIdx + k] = (mPts[pIdx].p.coord.y - dPts[pIdx].p.coord.y).roundToInt()
                }
                baseIdx += gPts.size
                continue
            }
        }

        // Fallback for quadratic-subdivided contours: project onto default cubic segments.
        val segCount = if (dPath.isClosed) n else max(1, n - 1)
        val samplesPerSeg = 16
        for (k in gPts.indices) {
            val gx = gPts[k].x.toDouble()
            val gy = gPts[k].y.toDouble()
            var bestDist = Double.POSITIVE_INFINITY
            var bestSeg = 0
            var bestT = 0.0
            for (s in 0 until segCount) {
                val a = dPts[s]
                val b = dPts[(s + 1) % n]
                val p0 = Vec2(a.p.coord.x, a.p.coord.y)
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                val p3 = Vec2(b.p.coord.x, b.p.coord.y)
                for (step in 0..samplesPerSeg) {
                    val t = step.toDouble() / samplesPerSeg
                    val pt = BezierMath.evalCubic(p0, p1, p2, p3, t)
                    val d = hypot(pt.x - gx, pt.y - gy)
                    if (d < bestDist) {
                        bestDist = d
                        bestSeg = s
                        bestT = t
                    }
                }
            }
            if (bestDist > curveTol) return false
            val defPt = evalPathSeg(dPath, bestSeg, bestT)
            val mPt = evalPathSeg(mPath, bestSeg, bestT)
            xDeltas[baseIdx + k] = (mPt.x - defPt.x).roundToInt()
            yDeltas[baseIdx + k] = (mPt.y - defPt.y).roundToInt()
        }
        baseIdx += gPts.size
    }
    return true
}

private fun evalPathSeg(path: PathData, segIdx: Int, t: Double): Vec2 {
    val pts = path.pathPoints
    val a = pts[segIdx]
    val b = pts[(segIdx + 1) % pts.size]
    val p0 = Vec2(a.p.coord.x, a.p.coord.y)
    val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
    val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
    val p3 = Vec2(b.p.coord.x, b.p.coord.y)
    return BezierMath.evalCubic(p0, p1, p2, p3, t)
}

private fun encodePackedDeltas(deltas: IntArray): ByteArray {
    val out = ByteArrayOutputStream()
    var i = 0
    val n = deltas.size
    while (i < n) {
        val d = deltas[i]
        if (d == 0) {
            var count = 0
            while (i + count < n && count < 64 && deltas[i + count] == 0) count++
            out.write((count - 1) or PACKED_DELTAS_ZERO)
            i += count
        } else if (d in -128..127) {
            var count = 0
            while (i + count < n && count < 64) {
                val v = deltas[i + count]
                if (v == 0 || v !in -128..127) break
                count++
            }
            out.write(count - 1)
            for (k in 0 until count) out.write(deltas[i + k] and 0xFF)
            i += count
        } else {
            var count = 0
            while (i + count < n && count < 64) {
                val v = deltas[i + count]
                if (v == 0 || v in -128..127) break
                count++
            }
            out.write((count - 1) or PACKED_DELTAS_WORDS)
            for (k in 0 until count) {
                val v = deltas[i + k].coerceIn(-32768, 32767)
                out.write((v ushr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            i += count
        }
    }
    return out.toByteArray()
}

private fun normalizeTag(tag: String): String =
    tag.padEnd(4, ' ').take(4)

private fun writeTag(dos: DataOutputStream, tag: String) {
    val norm = normalizeTag(tag)
    for (i in 0 until 4) dos.writeByte(norm[i].code and 0xFF)
}

private fun toFixed16_16(value: Double): Int =
    (value * 65536.0).roundToInt()

private fun toF2Dot14(value: Double): Short =
    (value.coerceIn(-2.0, 1.99993896484375) * 16384.0)
        .roundToInt()
        .coerceIn(-32768, 32767)
        .toShort()

private fun readU16(bytes: ByteArray, offset: Int): Int =
    ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

private fun readI16(bytes: ByteArray, offset: Int): Int =
    readU16(bytes, offset).toShort().toInt()

private fun readU32(bytes: ByteArray, offset: Int): Long =
    ((bytes[offset].toLong() and 0xFFL) shl 24) or
        ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
        ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
        (bytes[offset + 3].toLong() and 0xFFL)

private fun readI32(bytes: ByteArray, offset: Int): Int =
    readU32(bytes, offset).toInt()

private fun writeI32(bytes: ByteArray, offset: Int, value: Int) {
    bytes[offset] = ((value ushr 24) and 0xFF).toByte()
    bytes[offset + 1] = ((value ushr 16) and 0xFF).toByte()
    bytes[offset + 2] = ((value ushr 8) and 0xFF).toByte()
    bytes[offset + 3] = (value and 0xFF).toByte()
}

private fun tableChecksum(bytes: ByteArray): UInt {
    var sum = 0u
    val fullWords = bytes.size ushr 2
    var off = 0
    for (i in 0 until fullWords) {
        val word = ((bytes[off].toUInt() and 0xFFu) shl 24) or
            ((bytes[off + 1].toUInt() and 0xFFu) shl 16) or
            ((bytes[off + 2].toUInt() and 0xFFu) shl 8) or
            (bytes[off + 3].toUInt() and 0xFFu)
        sum += word
        off += 4
    }
    val rem = bytes.size and 3
    if (rem > 0) {
        var tail = 0u
        for (i in 0 until rem) {
            tail = tail or ((bytes[off + i].toUInt() and 0xFFu) shl (24 - i * 8))
        }
        sum += tail
    }
    return sum
}
