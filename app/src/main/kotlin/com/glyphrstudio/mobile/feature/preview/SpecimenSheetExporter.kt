package com.glyphrstudio.mobile.feature.preview

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.graphics.asAndroidPath
import androidx.core.content.FileProvider
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.data.ProjectRepository
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-typography specimen sheet exporter producing multi-page A4 PDF documents
 * and high-resolution PNG waterfall images via either compiled HarfBuzz [Typeface]
 * or direct vector outline rendering through [GlyphPathCache].
 */
object SpecimenSheetExporter {

    val WATERFALL_SIZES_PT: List<Int> = listOf(12, 14, 18, 24, 36, 48, 72, 96, 144)

    private const val PDF_PAGE_WIDTH = 595
    private const val PDF_PAGE_HEIGHT = 842
    private const val PDF_MARGIN = 36f
    private const val PDF_FOOTER_HEIGHT = 28f

    private const val PNG_WIDTH = 1440
    private const val PNG_MAX_HEIGHT = 4096
    private const val PNG_MARGIN = 64f

    private const val INK_COLOR = 0xFF111827.toInt()
    private const val MUTED_COLOR = 0xFF6B7280.toInt()
    private const val DIVIDER_COLOR = 0xFFE5E7EB.toInt()
    private const val BADGE_BG_COLOR = 0xFFF3F4F6.toInt()

    suspend fun exportAndSharePdf(
        context: Context,
        project: GlyphrProject,
        sampleText: String,
        typeface: Typeface?,
        fontFeatureSettings: String,
        repository: ProjectRepository,
        pathCache: GlyphPathCache,
        revision: Long
    ): Result<String> = try {
        val safeName = safeFileStem(project)
        val fileName = "${safeName}_specimen.pdf"
        val bytes = withContext(Dispatchers.Default) {
            renderPdfBytes(project, sampleText, typeface, fontFeatureSettings, pathCache, revision)
        }
        val file = repository.stageExportFile(fileName, bytes)
        withContext(Dispatchers.Main) {
            launchShareIntent(context, file, "application/pdf", "Share $fileName")
        }
        Result.success(fileName)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

    suspend fun exportAndSharePng(
        context: Context,
        project: GlyphrProject,
        sampleText: String,
        typeface: Typeface?,
        fontFeatureSettings: String,
        repository: ProjectRepository,
        pathCache: GlyphPathCache,
        revision: Long
    ): Result<String> = try {
        val safeName = safeFileStem(project)
        val fileName = "${safeName}_specimen.png"
        val bytes = withContext(Dispatchers.Default) {
            renderPngBytes(project, sampleText, typeface, fontFeatureSettings, pathCache, revision)
        }
        val file = repository.stageExportFile(fileName, bytes)
        withContext(Dispatchers.Main) {
            launchShareIntent(context, file, "image/png", "Share $fileName")
        }
        Result.success(fileName)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

    private fun renderPdfBytes(
        project: GlyphrProject,
        sampleText: String,
        typeface: Typeface?,
        fontFeatureSettings: String,
        pathCache: GlyphPathCache,
        revision: Long
    ): ByteArray {
        val font = project.settings.font
        val family = font.family.ifBlank { project.settings.project.name.ifBlank { "Untitled Font" } }
        val style = font.style.ifBlank { "Regular" }
        val lineText = effectiveSampleLine(sampleText, project)
        val enabledFeatures = parseEnabledFeatures(fontFeatureSettings)
        val shaped = if (typeface == null) {
            ScriptShaper.shapeLine(
                line = lineText,
                project = project,
                enableCalt = true,
                enablePos = true,
                enableLiga = true,
                enableKern = true,
                enabledFeatures = enabledFeatures
            ).first
        } else {
            emptyList()
        }

        val upm = font.upm.coerceAtLeast(100).toFloat()
        val ascRatio = (font.ascent.toFloat() / upm).coerceAtLeast(0.5f)
        val descRatio = (kotlin.math.abs(font.descent.toFloat()) / upm).coerceAtLeast(0.15f)
        val contentWidth = PDF_PAGE_WIDTH - PDF_MARGIN * 2f
        val maxY = PDF_PAGE_HEIGHT - PDF_MARGIN - PDF_FOOTER_HEIGHT

        val pdf = PdfDocument()
        try {
            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH, PDF_PAGE_HEIGHT, pageNumber).create())
            var canvas = page.canvas
            var y = drawHeader(
                canvas = canvas,
                family = family,
                style = style,
                project = project,
                lineText = lineText,
                engineLabel = if (typeface != null) "HarfBuzz" else "Vector Outlines",
                featureSummary = summarizeEnabledFeatures(fontFeatureSettings),
                left = PDF_MARGIN,
                top = PDF_MARGIN,
                width = contentWidth,
                unitScale = 1f,
                compact = false
            )

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = MUTED_COLOR
                textSize = 8.5f
                this.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = DIVIDER_COLOR
                strokeWidth = 0.75f
            }
            val textPaint = createSampleTextPaint(typeface, fontFeatureSettings)
            val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_COLOR
                this.style = Paint.Style.FILL
            }

            for (sizePt in WATERFALL_SIZES_PT) {
                val ascPx = ascRatio * sizePt
                val descPx = descRatio * sizePt
                val labelSpace = 13f
                val rowGap = 12f
                val rowHeight = labelSpace + ascPx + descPx + rowGap

                if (y + rowHeight > maxY && y > PDF_MARGIN + 60f) {
                    drawFooter(canvas, family, pageNumber, PDF_MARGIN, PDF_PAGE_HEIGHT - PDF_MARGIN + 6f, contentWidth, 1f)
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH, PDF_PAGE_HEIGHT, pageNumber).create())
                    canvas = page.canvas
                    y = drawHeader(
                        canvas = canvas,
                        family = family,
                        style = style,
                        project = project,
                        lineText = lineText,
                        engineLabel = if (typeface != null) "HarfBuzz" else "Vector Outlines",
                        featureSummary = summarizeEnabledFeatures(fontFeatureSettings),
                        left = PDF_MARGIN,
                        top = PDF_MARGIN,
                        width = contentWidth,
                        unitScale = 1f,
                        compact = true
                    )
                }

                canvas.drawText("${sizePt} pt", PDF_MARGIN, y + 8f, labelPaint)
                val baselineY = y + labelSpace + ascPx

                drawSpecimenSample(
                    canvas = canvas,
                    lineText = lineText,
                    shaped = shaped,
                    project = project,
                    pathCache = pathCache,
                    revision = revision,
                    typeface = typeface,
                    textPaint = textPaint,
                    outlinePaint = outlinePaint,
                    sizePx = sizePt.toFloat(),
                    left = PDF_MARGIN,
                    top = y + labelSpace - 2f,
                    right = PDF_MARGIN + contentWidth,
                    bottom = y + labelSpace + ascPx + descPx + 4f,
                    baselineY = baselineY
                )

                val divY = y + rowHeight - rowGap * 0.45f
                canvas.drawLine(PDF_MARGIN, divY, PDF_MARGIN + contentWidth, divY, dividerPaint)
                y += rowHeight
            }

            drawFooter(canvas, family, pageNumber, PDF_MARGIN, PDF_PAGE_HEIGHT - PDF_MARGIN + 6f, contentWidth, 1f)
            pdf.finishPage(page)

            return ByteArrayOutputStream().use { out ->
                pdf.writeTo(out)
                out.toByteArray()
            }
        } finally {
            pdf.close()
        }
    }

    private fun renderPngBytes(
        project: GlyphrProject,
        sampleText: String,
        typeface: Typeface?,
        fontFeatureSettings: String,
        pathCache: GlyphPathCache,
        revision: Long
    ): ByteArray {
        val font = project.settings.font
        val family = font.family.ifBlank { project.settings.project.name.ifBlank { "Untitled Font" } }
        val style = font.style.ifBlank { "Regular" }
        val lineText = effectiveSampleLine(sampleText, project)
        val enabledFeatures = parseEnabledFeatures(fontFeatureSettings)
        val shaped = if (typeface == null) {
            ScriptShaper.shapeLine(
                line = lineText,
                project = project,
                enableCalt = true,
                enablePos = true,
                enableLiga = true,
                enableKern = true,
                enabledFeatures = enabledFeatures
            ).first
        } else {
            emptyList()
        }

        val upm = font.upm.coerceAtLeast(100).toFloat()
        val ascRatio = (font.ascent.toFloat() / upm).coerceAtLeast(0.5f)
        val descRatio = (kotlin.math.abs(font.descent.toFloat()) / upm).coerceAtLeast(0.15f)
        val contentWidth = PNG_WIDTH - PNG_MARGIN * 2f

        val basePtToPx = 2.25f
        val fixedHeaderH = 198f
        val fixedFooterH = 56f
        val totalPts = WATERFALL_SIZES_PT.sumOf { it }.toFloat()
        val fixedRowOverhead = WATERFALL_SIZES_PT.size * 52f
        val desiredWaterfallH = totalPts * (ascRatio + descRatio) * basePtToPx + fixedRowOverhead
        val desiredTotalH = PNG_MARGIN * 2f + fixedHeaderH + desiredWaterfallH + fixedFooterH
        val ptToPx = if (desiredTotalH > PNG_MAX_HEIGHT) {
            val available = max(400f, PNG_MAX_HEIGHT - PNG_MARGIN * 2f - fixedHeaderH - fixedRowOverhead - fixedFooterH)
            (available / (totalPts * (ascRatio + descRatio))).coerceIn(0.8f, basePtToPx)
        } else {
            basePtToPx
        }

        val computedHeight = ceil(
            PNG_MARGIN * 2f + fixedHeaderH +
                totalPts * (ascRatio + descRatio) * ptToPx + fixedRowOverhead + fixedFooterH
        ).roundToInt().coerceIn(600, PNG_MAX_HEIGHT)

        val bitmap = Bitmap.createBitmap(PNG_WIDTH, computedHeight, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            var y = drawHeader(
                canvas = canvas,
                family = family,
                style = style,
                project = project,
                lineText = lineText,
                engineLabel = if (typeface != null) "HarfBuzz" else "Vector Outlines",
                featureSummary = summarizeEnabledFeatures(fontFeatureSettings),
                left = PNG_MARGIN,
                top = PNG_MARGIN,
                width = contentWidth,
                unitScale = 2.1f,
                compact = false
            )

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = MUTED_COLOR
                textSize = 20f
                this.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = DIVIDER_COLOR
                strokeWidth = 2f
            }
            val textPaint = createSampleTextPaint(typeface, fontFeatureSettings)
            val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_COLOR
                this.style = Paint.Style.FILL
            }

            for (sizePt in WATERFALL_SIZES_PT) {
                val sizePx = sizePt * ptToPx
                val ascPx = ascRatio * sizePx
                val descPx = descRatio * sizePx
                val labelSpace = 28f
                val rowGap = 24f
                val rowHeight = labelSpace + ascPx + descPx + rowGap

                canvas.drawText("${sizePt} pt", PNG_MARGIN, y + 20f, labelPaint)
                val baselineY = y + labelSpace + ascPx

                drawSpecimenSample(
                    canvas = canvas,
                    lineText = lineText,
                    shaped = shaped,
                    project = project,
                    pathCache = pathCache,
                    revision = revision,
                    typeface = typeface,
                    textPaint = textPaint,
                    outlinePaint = outlinePaint,
                    sizePx = sizePx,
                    left = PNG_MARGIN,
                    top = y + labelSpace - 4f,
                    right = PNG_MARGIN + contentWidth,
                    bottom = y + labelSpace + ascPx + descPx + 8f,
                    baselineY = baselineY
                )

                val divY = y + rowHeight - rowGap * 0.45f
                canvas.drawLine(PNG_MARGIN, divY, PNG_MARGIN + contentWidth, divY, dividerPaint)
                y += rowHeight
            }

            drawFooter(canvas, family, 1, PNG_MARGIN, computedHeight - PNG_MARGIN * 0.5f, contentWidth, 2.1f)

            return ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawHeader(
        canvas: Canvas,
        family: String,
        style: String,
        project: GlyphrProject,
        lineText: String,
        engineLabel: String,
        featureSummary: String,
        left: Float,
        top: Float,
        width: Float,
        unitScale: Float,
        compact: Boolean
    ): Float {
        val font = project.settings.font
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_COLOR
            textSize = (if (compact) 12f else 22f) * unitScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED_COLOR
            textSize = (if (compact) 8.5f else 9.5f) * unitScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_COLOR
            textSize = 8.2f * unitScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BADGE_BG_COLOR
            this.style = Paint.Style.FILL
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_COLOR
            strokeWidth = 1.2f * unitScale
        }

        if (compact) {
            val yTitle = top + 12f * unitScale
            canvas.drawText("$family — $style (cont.)", left, yTitle, titlePaint)
            val divY = yTitle + 8f * unitScale
            canvas.drawLine(left, divY, left + width, divY, dividerPaint)
            return divY + 12f * unitScale
        }

        val yTitle = top + 20f * unitScale
        canvas.drawText("$family $style", left, yTitle, titlePaint)

        val badgeW = badgeTextPaint.measureText(engineLabel) + 14f * unitScale
        val badgeH = 15f * unitScale
        val badgeLeft = left + width - badgeW
        val badgeTop = yTitle - 13f * unitScale
        canvas.drawRoundRect(
            badgeLeft,
            badgeTop,
            badgeLeft + badgeW,
            badgeTop + badgeH,
            badgeH * 0.5f,
            badgeH * 0.5f,
            badgeBgPaint
        )
        canvas.drawText(
            engineLabel,
            badgeLeft + 7f * unitScale,
            badgeTop + badgeH - 4.2f * unitScale,
            badgeTextPaint
        )

        val meta1 = "${font.upm} UPM  ·  ${project.totalDrawnGlyphs} glyphs  ·  ${project.ligatures.size} liga  ·  ${project.kerning.size} kern"
        val yMeta1 = yTitle + 15f * unitScale
        canvas.drawText(meta1, left, yMeta1, metaPaint)

        val sampleInfo = if (lineText.length > 44) lineText.take(44) + "…" else lineText
        val meta2 = "Sample: $sampleInfo  ·  Features: $featureSummary"
        val yMeta2 = yMeta1 + 12f * unitScale
        canvas.drawText(meta2, left, yMeta2, metaPaint)

        val divY = yMeta2 + 10f * unitScale
        canvas.drawLine(left, divY, left + width, divY, dividerPaint)
        return divY + 14f * unitScale
    }

    private fun drawFooter(
        canvas: Canvas,
        family: String,
        pageNumber: Int,
        left: Float,
        baselineY: Float,
        width: Float,
        unitScale: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED_COLOR
            textSize = 8f * unitScale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("$family  ·  Page $pageNumber", left, baselineY, paint)
        val rightLabel = "Glyphr Mobile"
        val rw = paint.measureText(rightLabel)
        canvas.drawText(rightLabel, left + width - rw, baselineY, paint)
    }

    private fun createSampleTextPaint(typeface: Typeface?, fontFeatureSettings: String): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_COLOR
            style = Paint.Style.FILL
            isSubpixelText = true
            this.typeface = typeface
            if (fontFeatureSettings.isNotBlank()) {
                this.fontFeatureSettings = fontFeatureSettings
            }
        }

    private fun drawSpecimenSample(
        canvas: Canvas,
        lineText: String,
        shaped: List<com.glyphrstudio.mobile.core.shaper.ShapedGlyph>,
        project: GlyphrProject,
        pathCache: GlyphPathCache,
        revision: Long,
        typeface: Typeface?,
        textPaint: Paint,
        outlinePaint: Paint,
        sizePx: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        baselineY: Float
    ) {
        val isRtl = project.neography.writingDirection == WritingDirection.RTL
        val availableWidth = (right - left).coerceAtLeast(10f)
        canvas.save()
        canvas.clipRect(left, top, right, bottom)
        if (typeface != null) {
            textPaint.textSize = sizePx
            if (isRtl) {
                val tw = textPaint.measureText(lineText)
                val x = (right - tw).coerceAtLeast(left)
                canvas.drawText(lineText, x, baselineY, textPaint)
            } else {
                canvas.drawText(lineText, left, baselineY, textPaint)
            }
        } else {
            val scale = sizePx / project.settings.font.upm.coerceAtLeast(100).toFloat()
            val ordered = if (isRtl) shaped.reversed() else shaped
            val totalW = ordered.sumOf { it.xAdvance + it.kernAfter }.toFloat() * scale
            var curX = if (isRtl) (left + availableWidth - totalW).coerceAtLeast(left) else left
            for (sg in ordered) {
                val adv = (sg.xAdvance + sg.kernAfter).toFloat() * scale
                sg.glyph?.let { g ->
                    val cached = pathCache.get(g.id, revision, g, project)
                    val androidPath = Path(cached.path.asAndroidPath())
                    canvas.save()
                    canvas.translate(
                        curX + (sg.xOffset * scale).toFloat(),
                        baselineY - (sg.yOffset * scale).toFloat()
                    )
                    canvas.scale(scale, -scale)
                    canvas.drawPath(androidPath, outlinePaint)
                    canvas.restore()
                }
                curX += adv
            }
        }
        canvas.restore()
    }

    private fun parseEnabledFeatures(settings: String): Set<String>? {
        if (settings.isBlank()) return null
        val enabled = mutableSetOf<String>()
        val regex = Regex("'([A-Za-z0-9]{4})'\\s+(\\d+)")
        for (m in regex.findAll(settings)) {
            if (m.groupValues[2].toIntOrNull() != 0) {
                enabled += m.groupValues[1]
            }
        }
        return enabled
    }

    private fun summarizeEnabledFeatures(settings: String): String {
        val enabled = parseEnabledFeatures(settings) ?: return "Default"
        if (enabled.isEmpty()) return "None"
        val sorted = enabled.sorted()
        return if (sorted.size <= 8) sorted.joinToString(" ")
        else sorted.take(7).joinToString(" ") + " +${sorted.size - 7}"
    }

    private fun effectiveSampleLine(sampleText: String, project: GlyphrProject): String {
        val clean = sampleText
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
        if (clean != null) return clean
        val drawn = project.glyphs.values
            .filter { it.shapes.isNotEmpty() && (it.codePoint ?: -1) > 0 && it.displayChar.isNotEmpty() }
            .sortedBy { it.codePoint ?: Int.MAX_VALUE }
            .take(12)
            .joinToString("") { it.displayChar }
        return drawn.ifBlank { "Hamburgefontsiv 0123456789" }
    }

    private fun safeFileStem(project: GlyphrProject): String {
        val raw = project.settings.font.family.ifBlank { project.settings.project.name }
        return raw.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Font" }
    }

    private fun launchShareIntent(context: Context, file: java.io.File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(share, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
