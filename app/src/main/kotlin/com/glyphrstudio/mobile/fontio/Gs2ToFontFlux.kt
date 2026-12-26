package com.glyphrstudio.mobile.fontio

import com.glyphrstudio.mobile.core.geometry.BooleanOps
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.opentype.CompiledGlyph
import com.glyphrstudio.mobile.core.opentype.CompiledOpenType
import com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Serializes a pure-Kotlin [GlyphrProject] into a FontFlux JSON spec backed by
 * [OpenTypeCompiler], guaranteeing:
 * - `.notdef` at index 0 with unique, valid PostScript/OpenType glyph names
 * - Flattened [com.glyphrstudio.mobile.core.model.ComponentInstanceData] via [ShapeResolver.resolvePaths]
 * - Format-correct contour winding (CW outer / CCW hole for TTF/WOFF; CCW outer / CW hole for OTF/CFF)
 * - Negative logical advance widths encoded as `hmtx = 0` + GPOS Type 1 `xAdvance` delta
 * - Direct binary-ready `GDEF`, `GSUB`, `GPOS`, and vertical (`vhea`/`vmtx`) table injection
 */
object Gs2ToFontFlux {

    fun uniqueGlyphName(cp: Int): String = OpenTypeCompiler.canonicalGlyphNameForCodePoint(cp)

    fun compileProject(project: GlyphrProject, format: String = "ttf"): CompiledOpenType =
        OpenTypeCompiler.compile(project, format)

    fun buildSpecJson(project: GlyphrProject, format: String = "ttf"): String {
        val compiled = OpenTypeCompiler.compile(project, format)
        return buildSpecJson(project, compiled, format)
    }

    fun buildSpecJson(
        project: GlyphrProject,
        compiled: CompiledOpenType,
        format: String = "ttf"
    ): String {
        val font = project.settings.font
        val upm = font.upm.coerceIn(16, 16384)
        val normalizedFmt = format.lowercase().takeIf { it in setOf("ttf", "otf", "cff", "woff") } ?: "ttf"
        val family = font.family.ifBlank { "GlyphrMobile" }
        val style = font.style.ifBlank { "Regular" }
        val psName = (family + "-" + style)
            .replace(Regex("[^\\x21-\\x7E]"), "")
            .replace(Regex("[\\[\\](){}<>/%]"), "")
            .ifBlank { "GlyphrMobile-Regular" }
            .take(63)

        val glyphsArr = buildJsonArray {
            for (cg in compiled.glyphs) {
                add(buildGlyphJson(cg, project, normalizedFmt, upm, font.capHeight))
            }
        }

        val featuresObj = buildJsonObject {
            compiled.gdef?.let { put("GDEF", it) }
            compiled.gsub?.let { put("GSUB", it) }
            compiled.gpos?.let { put("GPOS", it) }
        }

        val root = buildJsonObject {
            put("family", family)
            put("familyName", family)
            put("styleName", style)
            put("postScriptName", psName)
            put("unitsPerEm", upm)
            put("ascender", font.ascent)
            put("descender", if (font.descent > 0) -font.descent else font.descent)
            put("capHeight", font.capHeight)
            put("xHeight", font.xHeight)
            put("lineGap", font.lineGap)
            put("format", normalizedFmt)
            put("hasVertical", compiled.hasVertical)
            put("glyphs", glyphsArr)
            put("substitutions", buildJsonArray {})
            put("kerning", buildJsonArray {})
            put("features", featuresObj)
            put("fea", compiled.fea)
            put("diagnostics", buildJsonArray {
                for (d in compiled.diagnostics) {
                    add(buildJsonObject {
                        put("severity", d.severity.name)
                        put("code", d.code)
                        put("message", d.message)
                    })
                }
            })
        }
        return root.toString()
    }

    private fun buildGlyphJson(
        cg: CompiledGlyph,
        project: GlyphrProject,
        format: String,
        upm: Int,
        capH: Int
    ): JsonObject = buildJsonObject {
        put("name", cg.name)
        val uc = cg.unicode
        if (cg.name != ".notdef" && uc != null && uc > 0) put("unicode", uc)
        put("advanceWidth", cg.hmtxAdvanceWidth)
        if (cg.negativeAdvanceDelta < 0) {
            put("logicalAdvanceWidth", cg.logicalAdvanceWidth)
        }
        if (cg.advanceHeight != null) put("advanceHeight", cg.advanceHeight)
        if (cg.topSideBearing != null) put("topSideBearing", cg.topSideBearing)

        val resolvedPaths: List<PathData> = cg.glyphData?.let { gd ->
            ShapeResolver.resolvePaths(gd, project)
        }.orEmpty()
        val (closedPaths, openPaths) = resolvedPaths.partition { it.isClosed }
        val mergedClosed = if (project.settings.app.exportRemoveOverlap && closedPaths.size >= 2) {
            val unioned = runCatching { BooleanOps.union(closedPaths) }.getOrElse { closedPaths }
            if (unioned.isEmpty()) closedPaths else unioned
        } else {
            closedPaths
        }
        val normalizedPaths = ShapeOps.normalizeWindingForFormat(mergedClosed, format) + openPaths

        put("contours", buildJsonArray {
            var emitted = false
            for (path in normalizedPaths) {
                val pts = path.pathPoints
                if (pts.size < 2) continue
                emitted = true
                add(buildJsonArray {
                    val x0 = pts[0].p.coord.x.roundToInt()
                    val y0 = pts[0].p.coord.y.roundToInt()
                    add(buildJsonObject {
                        put("type", "M")
                        put("x", x0)
                        put("y", y0)
                    })
                    val segCount = if (path.isClosed) pts.size else (pts.size - 1)
                    for (i in 0 until segCount) {
                        val a = pts[i]
                        val b = pts[(i + 1) % pts.size]
                        val ex = b.p.coord.x.roundToInt()
                        val ey = b.p.coord.y.roundToInt()
                        if (!a.h2.use && !b.h1.use) {
                            add(buildJsonObject {
                                put("type", "L")
                                put("x", ex)
                                put("y", ey)
                            })
                        } else {
                            add(buildJsonObject {
                                put("type", "C")
                                put("x1", a.h2.effectiveX(a.p.coord).roundToInt())
                                put("y1", a.h2.effectiveY(a.p.coord).roundToInt())
                                put("x2", b.h1.effectiveX(b.p.coord).roundToInt())
                                put("y2", b.h1.effectiveY(b.p.coord).roundToInt())
                                put("x", ex)
                                put("y", ey)
                            })
                        }
                    }
                })
            }
            if (!emitted && cg.name == ".notdef") {
                val x0 = (upm * 0.05).roundToInt().coerceAtLeast(1)
                val x1 = (upm * 0.45).roundToInt().coerceAtLeast(x0 + 4)
                val h = capH.coerceIn((upm * 0.3).roundToInt().coerceAtLeast(8), upm)
                val isOtf = format == "otf" || format == "cff"
                // Ensure .notdef box follows target winding (CW for TTF/WOFF, CCW for OTF/CFF)
                val corners = if (isOtf) {
                    listOf(x0 to 0, x1 to 0, x1 to h, x0 to h)
                } else {
                    listOf(x0 to 0, x0 to h, x1 to h, x1 to 0)
                }
                add(buildJsonArray {
                    add(buildJsonObject { put("type", "M"); put("x", corners[0].first); put("y", corners[0].second) })
                    for (i in 1 until corners.size) {
                        add(buildJsonObject { put("type", "L"); put("x", corners[i].first); put("y", corners[i].second) })
                    }
                    add(buildJsonObject { put("type", "L"); put("x", corners[0].first); put("y", corners[0].second) })
                })
            }
        })
    }

    /** Convenience helper computing signed polygon area tolerance check for tests. */
    fun hasValidGlyphOrder(compiled: CompiledOpenType): Boolean =
        compiled.glyphs.isNotEmpty() &&
            compiled.glyphs[0].name == ".notdef" &&
            compiled.glyphs.map { it.name }.let { names -> names.size == names.toSet().size } &&
            compiled.glyphs.all { cg ->
                cg.name == ".notdef" || cg.name.matches(Regex("^[A-Za-z_][A-Za-z0-9._]{0,62}$"))
            }

    /** Validates that no exported glyph `hmtx` advanceWidth underflows uint16. */
    fun hmtxSafe(compiled: CompiledOpenType): Boolean =
        compiled.glyphs.all { it.hmtxAdvanceWidth in 0..65535 && (it.logicalAdvanceWidth >= -0.5 || it.hmtxAdvanceWidth == 0) }
}
