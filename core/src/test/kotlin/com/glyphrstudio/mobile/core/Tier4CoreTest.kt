package com.glyphrstudio.mobile.core

import com.glyphrstudio.mobile.core.fontio.Woff2Encoder
import com.glyphrstudio.mobile.core.fontio.buildAvarTable
import com.glyphrstudio.mobile.core.fontio.buildFvarTable
import com.glyphrstudio.mobile.core.fontio.buildGaspTable
import com.glyphrstudio.mobile.core.fontio.buildHvarTable
import com.glyphrstudio.mobile.core.fontio.parseSfntTables
import com.glyphrstudio.mobile.core.fontio.rebuildSfnt
import com.glyphrstudio.mobile.core.hinting.GaspRange
import com.glyphrstudio.mobile.core.hinting.analyze
import com.glyphrstudio.mobile.core.interchange.UfoGlyphsIO
import com.glyphrstudio.mobile.core.model.AppSettings
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.FontAxisData
import com.glyphrstudio.mobile.core.model.FontMasterData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphLayerData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.Gs2Json
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.NeographyData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import com.glyphrstudio.mobile.core.model.ProjectMeta
import com.glyphrstudio.mobile.core.model.ProjectSettingsWrapper
import com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler
import com.glyphrstudio.mobile.core.snapshot.ProjectDiff
import com.glyphrstudio.mobile.core.variable.checkCompatibility
import com.glyphrstudio.mobile.core.variable.fixCompatibility
import com.glyphrstudio.mobile.core.variable.instantiateStaticProject
import com.glyphrstudio.mobile.core.variable.interpolateGlyph
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class Tier4CoreTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun corner(x: Double, y: Double): PathPointData = PathPointData(
        type = "corner",
        p = ControlPointData(CoordData(x, y), use = true),
        h1 = ControlPointData(CoordData(x, y), use = false),
        h2 = ControlPointData(CoordData(x, y), use = false)
    )

    private fun rectPath(
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        name: String = "Rect",
        clockwise: Boolean = false
    ): PathData {
        val pts = if (clockwise) {
            listOf(corner(x0, y0), corner(x0, y1), corner(x1, y1), corner(x1, y0))
        } else {
            listOf(corner(x0, y0), corner(x1, y0), corner(x1, y1), corner(x0, y1))
        }
        return PathData(name = name, pathPoints = pts, isClosed = true)
    }

    private fun sampleVariableProject(): GlyphrProject {
        val wght = FontAxisData(tag = "wght", name = "Weight", min = 400.0, default = 400.0, max = 900.0)
        val regularMaster = FontMasterData(
            id = "master-reg",
            name = "Regular",
            location = mapOf("wght" to 400.0),
            ascent = 800,
            descent = -200,
            capHeight = 700,
            xHeight = 500
        )
        val boldMaster = FontMasterData(
            id = "master-bold",
            name = "Bold",
            location = mapOf("wght" to 900.0),
            ascent = 820,
            descent = -220,
            capHeight = 720,
            xHeight = 520
        )
        val glyphA = GlyphData(
            id = "glyph-0x41",
            name = "A",
            advanceWidth = 500.0,
            shapes = listOf(rectPath(50.0, 0.0, 450.0, 700.0)),
            layers = mapOf(
                "master-bold" to GlyphLayerData(
                    masterId = "master-bold",
                    advanceWidth = 700.0,
                    shapes = listOf(rectPath(100.0, 0.0, 600.0, 720.0))
                )
            )
        )
        return GlyphrProject(
            settings = ProjectSettingsWrapper(
                project = ProjectMeta(name = "VarSans"),
                font = FontMeta(family = "VarSans", style = "Regular", upm = 1000, ascent = 800, descent = -200)
            ),
            glyphs = mapOf("glyph-0x41" to glyphA),
            axes = listOf(wght),
            masters = listOf(regularMaster, boldMaster)
        )
    }

    private fun readU16BE(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)

    private fun readU32BE(data: ByteArray, off: Int): Long =
        ((data[off].toLong() and 0xFFL) shl 24) or
            ((data[off + 1].toLong() and 0xFFL) shl 16) or
            ((data[off + 2].toLong() and 0xFFL) shl 8) or
            (data[off + 3].toLong() and 0xFFL)

    private fun sum32BE(bytes: ByteArray): UInt {
        var sum = 0u
        var i = 0
        while (i < bytes.size) {
            val b0 = (bytes[i].toUInt() and 0xFFu) shl 24
            val b1 = if (i + 1 < bytes.size) (bytes[i + 1].toUInt() and 0xFFu) shl 16 else 0u
            val b2 = if (i + 2 < bytes.size) (bytes[i + 2].toUInt() and 0xFFu) shl 8 else 0u
            val b3 = if (i + 3 < bytes.size) (bytes[i + 3].toUInt() and 0xFFu) else 0u
            sum += (b0 or b1 or b2 or b3)
            i += 4
        }
        return sum
    }

    private fun makeMinimalHeadTable(): ByteArray = ByteArray(54).also { h ->
        // majorVersion = 1, minorVersion = 0
        h[1] = 1
        // magicNumber = 0x5F0F3CF5 at offset 12
        h[12] = 0x5F
        h[13] = 0x0F
        h[14] = 0x3C
        h[15] = 0xF5.toByte()
        // unitsPerEm = 1000 at offset 18
        h[18] = 0x03
        h[19] = 0xE8.toByte()
    }

    // Minimal LSB-first bit reader verifying uncompressed RFC 7932 Brotli output in WOFF2 tests.
    private fun decodeBrotliUncompressedForTest(stream: ByteArray): ByteArray {
        var bytePos = 0
        var bitBuf = 0L
        var bitCount = 0
        fun readBits(n: Int): Int {
            while (bitCount < n) {
                require(bytePos < stream.size) { "Unexpected EOF in Brotli stream" }
                bitBuf = bitBuf or ((stream[bytePos++].toLong() and 0xFFL) shl bitCount)
                bitCount += 8
            }
            val mask = (1L shl n) - 1L
            val v = (bitBuf and mask).toInt()
            bitBuf = bitBuf ushr n
            bitCount -= n
            return v
        }
        fun alignToByte() {
            val rem = bitCount and 7
            if (rem > 0) {
                bitBuf = bitBuf ushr rem
                bitCount -= rem
            }
        }
        assertEquals("Expected WBITS=0 (window size 16)", 0, readBits(1))
        val out = ByteArrayOutputStream()
        while (true) {
            val isLast = readBits(1)
            if (isLast == 1) {
                val isLastEmpty = readBits(1)
                assertEquals("Expected empty terminating meta-block", 1, isLastEmpty)
                break
            }
            val mnibbles = readBits(2)
            val mlenBits = (mnibbles + 4) * 4
            val mlen = readBits(mlenBits) + 1
            val isUncompressed = readBits(1)
            assertEquals("Expected uncompressed meta-block", 1, isUncompressed)
            alignToByte()
            var remaining = mlen
            while (remaining > 0) {
                val b = readBits(8)
                out.write(b)
                remaining--
            }
        }
        return out.toByteArray()
    }

    private fun readUIntBase128ForTest(data: ByteArray, start: Int): Pair<Long, Int> {
        var pos = start
        var accum = 0L
        repeat(5) {
            val b = data[pos++].toInt() and 0xFF
            accum = (accum shl 7) or (b and 0x7F).toLong()
            if ((b and 0x80) == 0) return accum to pos
        }
        error("UIntBase128 exceeded 5 bytes")
    }

    // -------------------------------------------------------------------------
    // 1. Gs2Json legacy defaults & round-trip
    // -------------------------------------------------------------------------

    @Test
    fun gs2Json_legacyPayloadDefaultsAndRoundTrip() {
        val legacyJson = """
            {
              "settings": {
                "project": { "name": "LegacySans" },
                "app": {},
                "font": { "family": "LegacySans", "upm": 1000 }
              },
              "glyphs": {
                "glyph-0x41": {
                  "name": "A",
                  "advanceWidth": 600,
                  "shapes": [
                    {
                      "name": "Stem",
                      "pathPoints": [
                        { "type": "corner", "p": { "coord": { "x": 0, "y": 0 }, "use": true } }
                      ]
                    },
                    {
                      "name": "AccentRef",
                      "link": "comp-accent"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val decodedLegacy = Gs2Json.decode(legacyJson)
        assertTrue(decodedLegacy.axes.isEmpty())
        assertTrue(decodedLegacy.masters.isEmpty())
        assertTrue(decodedLegacy.palette.isEmpty())
        assertTrue(decodedLegacy.settings.app.exportAutoHint)
        val legacyGlyph = decodedLegacy.glyphs["glyph-0x41"]!!
        assertTrue(legacyGlyph.layers.isEmpty())
        assertNull((legacyGlyph.shapes[0] as PathData).colorIndex)
        assertNull((legacyGlyph.shapes[1] as ComponentInstanceData).colorIndex)

        val rich = decodedLegacy.copy(
            settings = decodedLegacy.settings.copy(app = AppSettings(exportAutoHint = false)),
            axes = listOf(FontAxisData(tag = "wght", name = "Weight", min = 100.0, default = 400.0, max = 900.0)),
            masters = listOf(
                FontMasterData(id = "m-reg", name = "Regular", location = mapOf("wght" to 400.0)),
                FontMasterData(id = "m-bold", name = "Bold", location = mapOf("wght" to 900.0))
            ),
            palette = listOf("#112233FF", "#EE5500FF"),
            glyphs = mapOf(
                "glyph-0x41" to legacyGlyph.copy(
                    shapes = listOf(
                        (legacyGlyph.shapes[0] as PathData).copy(colorIndex = 0),
                        (legacyGlyph.shapes[1] as ComponentInstanceData).copy(colorIndex = 1)
                    ),
                    layers = mapOf(
                        "m-bold" to GlyphLayerData(
                            masterId = "m-bold",
                            advanceWidth = 720.0,
                            shapes = listOf(rectPath(0.0, 0.0, 620.0, 700.0).copy(colorIndex = 1))
                        )
                    )
                )
            )
        )

        val roundTripped = Gs2Json.decode(Gs2Json.encode(rich))
        assertEquals(rich.axes, roundTripped.axes)
        assertEquals(rich.masters, roundTripped.masters)
        assertEquals(rich.palette, roundTripped.palette)
        assertFalse(roundTripped.settings.app.exportAutoHint)
        val rtGlyph = roundTripped.glyphs["glyph-0x41"]!!
        assertEquals(0, (rtGlyph.shapes[0] as PathData).colorIndex)
        assertEquals(1, (rtGlyph.shapes[1] as ComponentInstanceData).colorIndex)
        assertEquals(720.0, rtGlyph.layers["m-bold"]!!.advanceWidth, 1e-6)
        assertEquals(1, (rtGlyph.layers["m-bold"]!!.shapes[0] as PathData).colorIndex)
    }

    // -------------------------------------------------------------------------
    // 2. VariableFontOps
    // -------------------------------------------------------------------------

    @Test
    fun variableFontOps_compatibilityCheckFixInterpolateAndInstantiate() {
        val project = sampleVariableProject()
        val baseGlyph = project.glyphs["glyph-0x41"]!!

        // Point count mismatch caught by checkCompatibility
        val trianglePath = PathData(
            name = "Tri",
            pathPoints = listOf(corner(0.0, 0.0), corner(400.0, 0.0), corner(200.0, 700.0)),
            isClosed = true
        )
        val mismatched = baseGlyph.copy(
            layers = mapOf(
                "master-bold" to GlyphLayerData("master-bold", 700.0, listOf(trianglePath))
            )
        )
        val mismatchIssues = checkCompatibility(mismatched, project)
        assertTrue(mismatchIssues.any { it.message.contains("point count mismatch", ignoreCase = true) })

        // Reversed winding and rotated start point detected & repaired by fixCompatibility
        val reversedRotatedBold = PathData(
            name = "Rect",
            pathPoints = listOf(
                corner(600.0, 720.0),
                corner(600.0, 0.0),
                corner(100.0, 0.0),
                corner(100.0, 720.0)
            ),
            isClosed = true
        )
        val badWindingGlyph = baseGlyph.copy(
            layers = mapOf(
                "master-bold" to GlyphLayerData("master-bold", 700.0, listOf(reversedRotatedBold))
            )
        )
        assertTrue(checkCompatibility(badWindingGlyph, project).any { it.message.contains("winding", ignoreCase = true) })
        val fixed = fixCompatibility(badWindingGlyph, project)
        assertTrue(checkCompatibility(fixed, project).isEmpty())
        val fixedFirstPt = (fixed.layers["master-bold"]!!.shapes[0] as PathData).pathPoints[0].p.coord
        assertEquals(100.0, fixedFirstPt.x, 1e-6)
        assertEquals(0.0, fixedFirstPt.y, 1e-6)

        // Exact midpoint interpolation at wght = 650 between 400 and 900
        val mid = interpolateGlyph(baseGlyph, project, mapOf("wght" to 650.0))
        assertEquals(600.0, mid.advanceWidth, 1e-6)
        val midPts = (mid.shapes[0] as PathData).pathPoints
        assertEquals(75.0, midPts[0].p.coord.x, 1e-6)
        assertEquals(525.0, midPts[1].p.coord.x, 1e-6)
        assertEquals(710.0, midPts[2].p.coord.y, 1e-6)

        // Static instantiation strips axes, masters, and glyph layers
        val staticProject = instantiateStaticProject(project, mapOf("wght" to 650.0), "Medium")
        assertTrue(staticProject.axes.isEmpty())
        assertTrue(staticProject.masters.isEmpty())
        assertEquals("Medium", staticProject.settings.font.style)
        assertEquals(810, staticProject.settings.font.ascent)
        assertEquals(-210, staticProject.settings.font.descent)
        val staticA = staticProject.glyphs["glyph-0x41"]!!
        assertTrue(staticA.layers.isEmpty())
        assertEquals(600.0, staticA.advanceWidth, 1e-6)
    }

    // -------------------------------------------------------------------------
    // 3. AutoHinter
    // -------------------------------------------------------------------------

    @Test
    fun autoHinter_analyzesZonesStemsAndGaspRanges() {
        val hollowGlyph = GlyphData(
            id = "glyph-0x4F",
            name = "O",
            advanceWidth = 600.0,
            shapes = listOf(
                rectPath(100.0, 0.0, 500.0, 700.0, name = "Outer", clockwise = false),
                rectPath(200.0, 100.0, 400.0, 600.0, name = "Inner", clockwise = true)
            )
        )
        val project = GlyphrProject(
            settings = ProjectSettingsWrapper(
                font = FontMeta(
                    family = "HintSans",
                    upm = 1000,
                    ascent = 800,
                    descent = -200,
                    capHeight = 700,
                    xHeight = 500,
                    overshoot = 20
                )
            ),
            glyphs = mapOf("glyph-0x4F" to hollowGlyph)
        )

        val profile = analyze(project)
        assertTrue(profile.blueValues.isNotEmpty())
        assertEquals(0, profile.blueValues.size % 2)
        for (i in profile.blueValues.indices step 2) {
            assertTrue(profile.blueValues[i] <= profile.blueValues[i + 1])
        }
        assertEquals(100, profile.stdHW)
        assertEquals(100, profile.stdVW)
        assertTrue(profile.gaspRanges.isNotEmpty())
        assertEquals(65535, profile.gaspRanges.last().maxPPEM)
    }

    // -------------------------------------------------------------------------
    // 4. SfntProductionTables
    // -------------------------------------------------------------------------

    @Test
    fun sfntProductionTables_rebuildAndVariableHeadersAreSpecValid() {
        val rawTables = linkedMapOf(
            "head" to makeMinimalHeadTable(),
            "cvt " to byteArrayOf(0x00, 0x05, 0x00, 0x10),
            "name" to byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x06)
        )
        val sfnt = rebuildSfnt(rawTables)
        val parsed = parseSfntTables(sfnt)
        assertEquals(setOf("head", "cvt ", "name"), parsed.keys)
        assertArrayEquals(rawTables["cvt "], parsed["cvt "])
        assertArrayEquals(rawTables["name"], parsed["name"])
        assertEquals(0xB1B0AFBAu, sum32BE(sfnt))

        val project = sampleVariableProject()
        val compiled = OpenTypeCompiler.compile(project)

        val fvar = buildFvarTable(project)
        assertTrue(fvar.size >= 16 + 20 + 8 * 2)
        assertEquals(1, readU16BE(fvar, 0))
        assertEquals(0, readU16BE(fvar, 2))
        assertEquals(16, readU16BE(fvar, 4))
        assertEquals(2, readU16BE(fvar, 6))
        assertEquals(1, readU16BE(fvar, 8))
        assertEquals(20, readU16BE(fvar, 10))
        assertEquals(2, readU16BE(fvar, 12))

        val avar = buildAvarTable(project)
        assertTrue(avar.size >= 8 + 14)
        assertEquals(1, readU16BE(avar, 0))
        assertEquals(0, readU16BE(avar, 2))
        assertEquals(1, readU16BE(avar, 6))

        val hvar = buildHvarTable(project, compiled)
        assertTrue(hvar.size >= 20)
        assertEquals(1, readU16BE(hvar, 0))
        assertEquals(0, readU16BE(hvar, 2))
        assertEquals(20L, readU32BE(hvar, 4))

        val ranges = listOf(GaspRange(8, 0x0002), GaspRange(65535, 0x000F))
        val gasp = buildGaspTable(ranges)
        assertEquals(4 + ranges.size * 4, gasp.size)
        assertEquals(1, readU16BE(gasp, 0))
        assertEquals(2, readU16BE(gasp, 2))
    }

    // -------------------------------------------------------------------------
    // 5. Woff2Encoder
    // -------------------------------------------------------------------------

    @Test
    fun woff2Encoder_emitsValidHeaderDirectoryAndBrotliStream() {
        val tables = linkedMapOf(
            "head" to makeMinimalHeadTable(),
            "glyf" to byteArrayOf(0, 1, 2, 3, 4, 5),
            "loca" to byteArrayOf(0, 0, 0, 6),
            "CUST" to byteArrayOf(0x10, 0x20, 0x30)
        )
        val sfnt = rebuildSfnt(tables, sfntVersion = 0x00010000)
        val woff2 = Woff2Encoder.encodeWoff2(sfnt)

        assertTrue(woff2.size >= 48)
        assertEquals(0, woff2.size % 4)
        assertEquals(0x774F4632L, readU32BE(woff2, 0)) // "wOF2"
        assertEquals(0x00010000L, readU32BE(woff2, 4)) // flavor
        assertEquals(woff2.size.toLong(), readU32BE(woff2, 8))
        assertEquals(tables.size, readU16BE(woff2, 12))
        assertEquals(0, readU16BE(woff2, 14)) // reserved
        assertEquals(sfnt.size.toLong(), readU32BE(woff2, 16)) // totalSfntSize
        val totalCompressedSize = readU32BE(woff2, 20).toInt()
        assertEquals(1, readU16BE(woff2, 24)) // majorVersion
        assertEquals(0, readU16BE(woff2, 26)) // minorVersion

        // Walk table directory and verify glyf/loca transformVersion = 3 & custom tag flag = 63
        var pos = 48
        val lengths = mutableListOf<Int>()
        var sawGlyf = false
        var sawLoca = false
        var sawCustom = false
        repeat(tables.size) {
            val flag = woff2[pos++].toInt() and 0xFF
            val tagIdx = flag and 0x3F
            val transform = (flag ushr 6) and 0x03
            when (tagIdx) {
                10 -> { sawGlyf = true; assertEquals(3, transform) }
                11 -> { sawLoca = true; assertEquals(3, transform) }
                63 -> {
                    val tag = String(woff2, pos, 4, Charsets.ISO_8859_1)
                    pos += 4
                    assertEquals("CUST", tag)
                    assertEquals(0, transform)
                    sawCustom = true
                }
            }
            val (origLen, nextPos) = readUIntBase128ForTest(woff2, pos)
            pos = nextPos
            lengths += origLen.toInt()
        }
        assertTrue(sawGlyf && sawLoca && sawCustom)

        // Decode embedded RFC 7932 Brotli stream and check total byte length matches directory
        val brotliBytes = woff2.copyOfRange(pos, pos + totalCompressedSize)
        val decodedPayload = decodeBrotliUncompressedForTest(brotliBytes)
        assertEquals(lengths.sum(), decodedPayload.size)
    }

    // -------------------------------------------------------------------------
    // 6. UfoGlyphsIO (UFO v3 zip & .glyphs v2)
    // -------------------------------------------------------------------------

    @Test
    fun ufoGlyphsIO_ufoZipAndGlyphsRoundTrip() {
        val curvedPath = PathData(
            name = "Curve",
            pathPoints = listOf(
                PathPointData(
                    type = "corner",
                    p = ControlPointData(CoordData(0.0, 0.0), use = true),
                    h1 = ControlPointData(CoordData(0.0, 0.0), use = false),
                    h2 = ControlPointData(CoordData(100.0, 0.0), use = true)
                ),
                PathPointData(
                    type = "flat",
                    p = ControlPointData(CoordData(200.0, 300.0), use = true),
                    h1 = ControlPointData(CoordData(200.0, 150.0), use = true),
                    h2 = ControlPointData(CoordData(100.0, 300.0), use = true)
                ),
                PathPointData(
                    type = "corner",
                    p = ControlPointData(CoordData(0.0, 300.0), use = true),
                    h1 = ControlPointData(CoordData(50.0, 300.0), use = true),
                    h2 = ControlPointData(CoordData(0.0, 0.0), use = false)
                )
            ),
            isClosed = true
        )
        val project = GlyphrProject(
            settings = ProjectSettingsWrapper(
                project = ProjectMeta(name = "InterchangeSans"),
                font = FontMeta(
                    family = "InterchangeSans",
                    style = "Regular",
                    version = "2.1",
                    upm = 1000,
                    ascent = 800,
                    descent = -200,
                    capHeight = 700,
                    xHeight = 500,
                    weight = 400,
                    designer = "Studio"
                )
            ),
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(
                    id = "glyph-0x41",
                    name = "A",
                    advanceWidth = 620.0,
                    shapes = listOf(curvedPath)
                ),
                "glyph-0x56" to GlyphData(
                    id = "glyph-0x56",
                    name = "V",
                    advanceWidth = 580.0,
                    shapes = listOf(rectPath(20.0, 0.0, 560.0, 700.0))
                )
            ),
            kerning = mapOf(
                "kern-av" to KernGroupData(
                    leftGroup = listOf("glyph-0x41"),
                    rightGroup = listOf("glyph-0x56"),
                    value = -65.0
                )
            ),
            neography = NeographyData(
                classes = mapOf("caps" to listOf(0x41, 0x56)),
                anchors = mapOf("glyph-0x41" to listOf(GlyphAnchorData("top", 310.0, 720.0, "base")))
            )
        )

        // UFO v3 zip export & re-import
        val zipBytes = UfoGlyphsIO.exportUfoZip(project)
        val entryNames = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                entryNames += e.name
                zis.closeEntry()
            }
        }
        assertTrue("font.ufo/metainfo.plist" in entryNames)
        assertTrue("font.ufo/fontinfo.plist" in entryNames)
        assertTrue("font.ufo/groups.plist" in entryNames)
        assertTrue("font.ufo/kerning.plist" in entryNames)
        assertTrue("font.ufo/features.fea" in entryNames)
        assertTrue("font.ufo/glyphs/contents.plist" in entryNames)

        val ufoImported = UfoGlyphsIO.importUfoZip(zipBytes)
        assertEquals("InterchangeSans", ufoImported.settings.font.family)
        assertEquals(1000, ufoImported.settings.font.upm)
        assertEquals(620.0, ufoImported.glyphs["glyph-0x41"]!!.advanceWidth, 1e-6)
        val ufoPath = ufoImported.glyphs["glyph-0x41"]!!.shapes[0] as PathData
        assertEquals(3, ufoPath.pathPoints.size)
        assertTrue(ufoPath.pathPoints[0].h2.use)
        assertEquals(100.0, ufoPath.pathPoints[0].h2.coord.x, 1e-6)
        assertEquals(1, ufoImported.kerning.size)
        assertEquals(-65.0, ufoImported.kerning.values.first().value, 1e-6)

        // .glyphs v2 export & re-import
        val glyphsText = UfoGlyphsIO.exportGlyphsFormat(project)
        assertTrue(glyphsText.contains("familyName = InterchangeSans;"))
        assertTrue(glyphsText.contains("unitsPerEm = 1000;"))
        assertTrue(glyphsText.contains("CURVE"))

        val glyphsImported = UfoGlyphsIO.importGlyphsFormat(glyphsText)
        assertEquals("InterchangeSans", glyphsImported.settings.font.family)
        assertEquals(1000, glyphsImported.settings.font.upm)
        assertEquals(620.0, glyphsImported.glyphs["glyph-0x41"]!!.advanceWidth, 1e-6)
        val gPath = glyphsImported.glyphs["glyph-0x41"]!!.shapes[0] as PathData
        assertEquals(3, gPath.pathPoints.size)
        assertEquals(0.0, gPath.pathPoints[0].p.coord.x, 1e-6)
        assertTrue(gPath.pathPoints[0].h2.use)
        assertEquals(100.0, gPath.pathPoints[0].h2.coord.x, 1e-6)
        assertEquals(200.0, gPath.pathPoints[1].p.coord.x, 1e-6)
        assertEquals(300.0, gPath.pathPoints[1].p.coord.y, 1e-6)
        assertNotNull(glyphsImported.glyphs["glyph-0x56"])
    }

    // -------------------------------------------------------------------------
    // 7. ProjectDiff
    // -------------------------------------------------------------------------

    @Test
    fun projectDiff_detectsAllDeltaCategoriesAndSummary() {
        val snapshot = GlyphrProject(
            settings = ProjectSettingsWrapper(font = FontMeta(family = "DiffSans", upm = 1000)),
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(id = "glyph-0x41", name = "A", advanceWidth = 500.0),
                "glyph-0x42" to GlyphData(id = "glyph-0x42", name = "B", advanceWidth = 500.0)
            ),
            ligatures = mapOf("liga-fi" to GlyphData(id = "liga-fi", name = "f_i")),
            components = mapOf("comp-dot" to GlyphData(id = "comp-dot", name = "dot")),
            kerning = mapOf("k1" to KernGroupData(listOf("glyph-0x41"), listOf("glyph-0x42"), -20.0))
        )

        val unchanged = ProjectDiff.compare(snapshot, snapshot)
        assertEquals("No changes", unchanged.summary)
        assertFalse(unchanged.metricsChanged)

        val current = snapshot.copy(
            settings = snapshot.settings.copy(font = snapshot.settings.font.copy(ascent = 850)),
            glyphs = mapOf(
                "glyph-0x41" to GlyphData(id = "glyph-0x41", name = "A", advanceWidth = 560.0),
                "glyph-0x43" to GlyphData(id = "glyph-0x43", name = "C", advanceWidth = 520.0),
                "glyph-0x44" to GlyphData(id = "glyph-0x44", name = "D", advanceWidth = 540.0)
            ),
            ligatures = emptyMap(),
            components = snapshot.components + ("comp-ring" to GlyphData(id = "comp-ring", name = "ring")),
            kerning = snapshot.kerning +
                ("k2" to KernGroupData(listOf("glyph-0x41"), listOf("glyph-0x43"), -15.0)) +
                ("k3" to KernGroupData(listOf("glyph-0x43"), listOf("glyph-0x44"), -10.0))
        )

        val diff = ProjectDiff.compare(current, snapshot)
        assertEquals(listOf("glyph-0x43", "glyph-0x44"), diff.addedGlyphs)
        assertEquals(listOf("glyph-0x42"), diff.removedGlyphs)
        assertEquals(listOf("glyph-0x41"), diff.changedGlyphs)
        assertEquals(2, diff.kerningDelta)
        assertEquals(-1, diff.ligatureDelta)
        assertEquals(1, diff.componentDelta)
        assertTrue(diff.metricsChanged)
        assertTrue(diff.summary.contains("+2 glyphs"))
        assertTrue(diff.summary.contains("-1 glyph"))
        assertTrue(diff.summary.contains("1 edited"))
        assertTrue(diff.summary.contains("+2 kern"))
        assertTrue(diff.summary.contains("-1 liga"))
        assertTrue(diff.summary.contains("+1 comp"))
        assertTrue(diff.summary.contains("metrics changed"))
    }
}
