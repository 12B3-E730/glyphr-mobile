package com.glyphrstudio.mobile.feature.rules

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

private fun formatSignedUnits(v: Double): String {
    val r = (v * 10.0).roundToInt() / 10.0
    val body = if (r == r.roundToInt().toDouble()) r.roundToInt().toString() else r.toString()
    return if (r > 0.0) "+$body" else body
}

private fun formatPlainUnits(v: Double): String {
    val r = (v * 10.0).roundToInt() / 10.0
    return if (r == r.roundToInt().toDouble()) r.roundToInt().toString() else r.toString()
}

private fun formatSlotChipLabel(slot: String): String {
    val trimmed = slot.trim()
    if (trimmed.isEmpty()) return "?"
    val cp = parseCodePointToken(trimmed)
    return if (cp != null && cp in 0x21..0x7E) String(Character.toChars(cp))
    else RulePattern.formatSlotDisplay(trimmed)
}

private fun resolveSingleTokenGlyph(token: String, project: GlyphrProject): GlyphData? {
    val t = token.trim()
    if (t.isEmpty()) return null
    project.getItem(t)?.let { return it }
    project.components.values.firstOrNull { it.name.equals(t, ignoreCase = true) }?.let { return it }
    val cp = parseCodePointToken(t) ?: if (t.codePointCount(0, t.length) == 1) t.codePointAt(0) else null
    if (cp != null && cp > 0) {
        project.getGlyphByCodePoint(cp)?.let { return it }
        return GlyphData(
            id = canonicalGlyphId(cp),
            advanceWidth = project.settings.font.resolvedDefaultAdvanceWidth()
        )
    }
    return null
}

private fun resolveSlotGlyphs(
    slots: List<String>,
    project: GlyphrProject,
    classes: Map<String, List<Int>>,
    universe: List<Int>,
    maxItems: Int = 24
): List<GlyphData> {
    val out = mutableListOf<GlyphData>()
    for (slot in slots) {
        if (out.size >= maxItems) break
        val trimmed = slot.trim()
        if (trimmed.isEmpty()) continue
        val direct = project.getItem(trimmed)
            ?: project.components.values.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
        if (direct != null) {
            out += direct
            continue
        }
        val cps = RulePattern.expandSlot(trimmed, classes, universe)
        if (cps.isNotEmpty()) {
            for (cp in cps) {
                if (out.size >= maxItems) break
                out += project.getGlyphByCodePoint(cp) ?: GlyphData(
                    id = canonicalGlyphId(cp),
                    advanceWidth = project.settings.font.resolvedDefaultAdvanceWidth()
                )
            }
        } else {
            resolveSingleTokenGlyph(trimmed, project)?.let { out += it }
        }
    }
    return out
}

private fun defaultTokenForGlyph(glyph: GlyphData): String {
    val cp = glyph.codePoint
    return when {
        cp != null && cp in 0x21..0x7E -> String(Character.toChars(cp))
        cp != null && cp > 0 -> "0x${cp.toString(16).uppercase()}"
        glyph.name.isNotBlank() && !glyph.name.contains(" ") -> glyph.name
        else -> glyph.id
    }
}

private fun pickDefaultPairTokens(project: GlyphrProject): Pair<String, String> {
    val drawn = project.glyphs.values
        .filter { it.shapes.isNotEmpty() && (it.codePoint ?: 0) > 0 }
        .sortedBy { it.codePoint ?: Int.MAX_VALUE }
    val first = drawn.getOrNull(0)?.let(::defaultTokenForGlyph) ?: "A"
    val second = drawn.getOrNull(1)?.let(::defaultTokenForGlyph) ?: first
    return first to second
}

private fun pickReferenceGlyph(project: GlyphrProject, fallback: GlyphData? = null): GlyphData? {
    val drawn = project.glyphs.values
        .filter { it.shapes.isNotEmpty() && (it.codePoint ?: 0) > 0 }
        .sortedBy { it.codePoint ?: Int.MAX_VALUE }
    return drawn.firstOrNull { fallback == null || it.id != fallback.id } ?: drawn.firstOrNull() ?: fallback
}

private fun DrawScope.drawOverlaidGlyphs(
    glyphs: List<GlyphData>,
    project: GlyphrProject,
    pathCache: GlyphPathCache,
    revision: Long,
    color: Color,
    scale: Float,
    strokePx: Float,
    isGhost: Boolean = false,
    positionFor: (GlyphData) -> Offset
) {
    val n = glyphs.size
    if (n == 0) return
    val baseFillAlpha = when {
        isGhost -> (0.28f / sqrt(n.toFloat())).coerceIn(0.08f, 0.24f)
        n == 1 -> 1f
        else -> (0.58f / sqrt(n.toFloat())).coerceIn(0.08f, 0.34f)
    }
    val strokeAlpha = when {
        isGhost -> (0.45f / sqrt(n.coerceAtMost(12).toFloat())).coerceIn(0.14f, 0.36f)
        else -> (0.85f / sqrt(n.coerceAtMost(12).toFloat())).coerceIn(0.24f, 0.62f)
    }
    val fontStrokeWidth = (strokePx / scale.coerceAtLeast(0.005f)).coerceAtLeast(0.5f)
    for (g in glyphs) {
        val geo = pathCache.get(g.id, revision, g, project)
        val pos = positionFor(g)
        withTransform({
            translate(left = pos.x, top = pos.y)
            scale(scaleX = scale, scaleY = -scale, pivot = Offset.Zero)
        }) {
            drawPath(geo.path, color = color.copy(alpha = color.alpha * baseFillAlpha))
            if (n > 1) {
                drawPath(
                    geo.path,
                    color = color.copy(alpha = color.alpha * strokeAlpha),
                    style = Stroke(width = fontStrokeWidth)
                )
            }
        }
    }
}

/**
 * Compact inline vector preview rendered inside Spacing & Kerning list cards.
 * Always shows both sides and overlays every glyph from each side simultaneously at the seam.
 */
@Composable
fun KernPairPreviewCanvas(
    data: KernGroupData,
    project: GlyphrProject,
    classes: Map<String, List<Int>>,
    universe: List<Int>,
    pathCache: GlyphPathCache,
    revision: Long,
    modifier: Modifier = Modifier
) {
    val font = project.settings.font
    val isVertical = data.featureTag.equals("vkrn", ignoreCase = true)
    val leftTokens = remember(data.leftGroup, data.sequence) {
        when {
            data.leftGroup.isNotEmpty() -> data.leftGroup
            data.sequence.isNotEmpty() -> listOf(data.sequence[0])
            else -> emptyList()
        }
    }
    val rightTokens = remember(data.rightGroup, data.sequence) {
        when {
            data.rightGroup.isNotEmpty() -> data.rightGroup
            data.sequence.size >= 2 -> listOf(data.sequence[1])
            else -> emptyList()
        }
    }
    val leftGlyphs = remember(leftTokens, revision, classes) {
        resolveSlotGlyphs(leftTokens, project, classes, universe, maxItems = 64)
    }
    val rightGlyphs = remember(rightTokens, revision, classes) {
        resolveSlotGlyphs(rightTokens, project, classes, universe, maxItems = 64)
    }
    val refRightGlyph = remember(rightGlyphs, leftGlyphs, revision) {
        if (rightGlyphs.isEmpty()) pickReferenceGlyph(project, leftGlyphs.firstOrNull()) else null
    }
    val primaryColor = MaterialTheme.colorScheme.onSurface
    val accentColor = MaterialTheme.colorScheme.primary
    val ghostColor = MaterialTheme.colorScheme.onSurfaceVariant
    val posKernColor = Color(0xFF0284C7)
    val negKernColor = Color(0xFFEA580C)
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

    Canvas(modifier = modifier.clipToBounds()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val upm = font.upm.coerceAtLeast(100).toFloat()
        val asc = font.ascent.toFloat()
        val desc = font.descent.toFloat()
        val spanY = (asc - desc).coerceAtLeast(upm * 0.6f)
        val delta = if (rightGlyphs.isEmpty() && data.deltaAdvance != 0.0) data.deltaAdvance else data.value
        val dx = data.deltaX.toFloat()
        val dy = data.deltaY.toFloat()
        val effectiveRight = if (rightGlyphs.isNotEmpty()) rightGlyphs else listOfNotNull(refRightGlyph)
        val rightIsRef = rightGlyphs.isEmpty()

        if (isVertical && leftGlyphs.isNotEmpty() && effectiveRight.isNotEmpty()) {
            val maxLH = leftGlyphs.maxOf { (it.advanceHeight ?: font.upm.toDouble()).coerceAtLeast(100.0) }.toFloat()
            val maxRH = effectiveRight.maxOf { (it.advanceHeight ?: font.upm.toDouble()).coerceAtLeast(100.0) }.toFloat()
            val totalH = (maxLH + maxRH + delta.toFloat()).coerceAtLeast(upm * 0.8f)
            val scale = minOf((h * 0.82f) / totalH, (w * 0.65f) / upm).coerceAtLeast(0.005f)
            val cx = w * 0.5f
            val seamY = (h - totalH * scale) * 0.5f + maxLH * scale
            val shiftedY = seamY + delta.toFloat() * scale

            if (abs(delta) > 0.1) {
                val bandColor = if (delta < 0) negKernColor.copy(alpha = 0.25f) else posKernColor.copy(alpha = 0.22f)
                drawRect(bandColor, Offset(4f, minOf(seamY, shiftedY)), Size(w - 8f, abs(shiftedY - seamY).coerceAtLeast(2f)))
            }
            drawOverlaidGlyphs(leftGlyphs, project, pathCache, revision, primaryColor, scale, 1.1f) { g ->
                val gH = (g.advanceHeight ?: font.upm.toDouble()).coerceAtLeast(100.0).toFloat()
                val offX = cx - g.advanceWidth.toFloat() * 0.5f * scale + (if (rightIsRef) dx * scale else 0f)
                val baseY = seamY - (gH - asc) * scale - (if (rightIsRef) dy * scale else 0f)
                Offset(offX, baseY)
            }
            drawOverlaidGlyphs(effectiveRight, project, pathCache, revision, if (rightIsRef) ghostColor else accentColor, scale, 1.1f, isGhost = rightIsRef) { g ->
                val offX = cx - g.advanceWidth.toFloat() * 0.5f * scale + (if (rightIsRef) 0f else dx * scale)
                val baseY = shiftedY + asc * scale - (if (rightIsRef) 0f else dy * scale)
                Offset(offX, baseY)
            }
            return@Canvas
        }

        val defaultAdv = font.resolvedDefaultAdvanceWidth().toFloat()
        val maxLAdv = leftGlyphs.maxOfOrNull { it.advanceWidth.toFloat() } ?: defaultAdv
        val maxRAdv = effectiveRight.maxOfOrNull { it.advanceWidth.toFloat() } ?: defaultAdv
        val totalW = (maxLAdv + delta.toFloat() + maxRAdv).coerceAtLeast(upm * 0.8f)
        val scale = minOf((h * 0.72f) / spanY, (w * 0.86f) / totalW).coerceAtLeast(0.005f)
        val seamX = (w - totalW * scale) * 0.5f + maxLAdv * scale
        val shiftedRightX = seamX + delta.toFloat() * scale
        val baselineY = h * 0.5f + ((asc + desc) * 0.5f) * scale

        drawLine(guideColor, Offset(0f, baselineY), Offset(w, baselineY), strokeWidth = 1f)

        if (abs(delta) > 0.1) {
            val bandColor = if (delta < 0) negKernColor.copy(alpha = 0.25f) else posKernColor.copy(alpha = 0.22f)
            drawRect(
                color = bandColor,
                topLeft = Offset(minOf(seamX, shiftedRightX), baselineY - asc * scale),
                size = Size(abs(shiftedRightX - seamX).coerceAtLeast(2f), spanY * scale)
            )
        }

        drawOverlaidGlyphs(leftGlyphs, project, pathCache, revision, primaryColor, scale, 1.1f) { g ->
            val tx = seamX - g.advanceWidth.toFloat() * scale + (if (rightIsRef) dx * scale else 0f)
            val ty = baselineY - (if (rightIsRef) dy * scale else 0f)
            Offset(tx, ty)
        }
        drawOverlaidGlyphs(
            effectiveRight,
            project,
            pathCache,
            revision,
            if (rightIsRef) ghostColor else accentColor,
            scale,
            1.1f,
            isGhost = rightIsRef
        ) { g ->
            val rx = shiftedRightX + (if (rightIsRef) 0f else dx * scale)
            val ry = baselineY - (if (rightIsRef) 0f else dy * scale)
            Offset(rx, ry)
        }
    }
}

/**
 * Full-screen adaptive visual kerning & positioning canvas dialog.
 * Supports pair/class kerning (GPOS 2), single shifts (GPOS 1), contextual sequences (GPOS 7/8),
 * vertical kerning (`vkrn`), direct drag-to-kern, `Shift XY` dragging, snap steps, member cycling,
 * and prev/next rule stepping.
 */
@Composable
fun KerningCanvasDialog(
    initialId: String?,
    initialData: KernGroupData?,
    allKernIds: List<String>,
    project: GlyphrProject,
    classes: Map<String, List<Int>>,
    universe: List<Int>,
    pathCache: GlyphPathCache,
    revision: Long,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        leftSlots: List<String>,
        rightSlots: List<String>,
        seqSlots: List<String>,
        backSlots: List<String>,
        aheadSlots: List<String>,
        value: Double,
        dx: Double,
        dy: Double,
        dAdv: Double,
        featureTag: String,
        closeAfter: Boolean
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onNavigateRule: ((String) -> Unit)? = null
) {
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape
    val font = project.settings.font

    // Mode: 0 = Single (GPOS 1), 1 = Pair (GPOS 2), 2 = Context / Seq (GPOS 7/8)
    val initialMode = remember(initialId, initialData) {
        when {
            initialData == null -> 1
            initialData.backtrackPattern.isNotEmpty() ||
                initialData.lookaheadPattern.isNotEmpty() ||
                initialData.sequence.size > 2 -> 2
            initialData.sequence.size == 1 && initialData.leftGroup.isEmpty() && initialData.rightGroup.isEmpty() -> 0
            else -> 1
        }
    }
    var mode by remember(initialId, initialData) { mutableIntStateOf(initialMode) }
    var featureTag by remember(initialId, initialData) { mutableStateOf(initialData?.featureTag ?: "kern") }
    val defaultPair = remember(project.glyphs.size) { pickDefaultPairTokens(project) }

    var leftSlotsText by remember(initialId, initialData) {
        mutableStateOf(
            when {
                initialData == null -> defaultPair.first
                initialData.leftGroup.isNotEmpty() -> initialData.leftGroup.joinToString(" ") { formatEditableSlot(it) }
                initialData.sequence.isNotEmpty() -> formatEditableSlot(initialData.sequence[0])
                else -> defaultPair.first
            }
        )
    }
    var rightSlotsText by remember(initialId, initialData) {
        mutableStateOf(
            when {
                initialData == null -> defaultPair.second
                initialData.rightGroup.isNotEmpty() -> initialData.rightGroup.joinToString(" ") { formatEditableSlot(it) }
                initialData.sequence.size >= 2 -> formatEditableSlot(initialData.sequence[1])
                else -> defaultPair.second
            }
        )
    }
    var seqText by remember(initialId, initialData) {
        mutableStateOf(
            if (initialData != null && initialData.sequence.isNotEmpty()) {
                formatEditableSlots(initialData.sequence)
            } else {
                "${defaultPair.first} ${defaultPair.second}"
            }
        )
    }
    var backText by remember(initialId, initialData) {
        mutableStateOf(initialData?.backtrackPattern?.let(::formatEditableSlots).orEmpty())
    }
    var aheadText by remember(initialId, initialData) {
        mutableStateOf(initialData?.lookaheadPattern?.let(::formatEditableSlots).orEmpty())
    }

    var kernValue by remember(initialId, initialData) {
        mutableDoubleStateOf(
            when {
                initialData == null -> 0.0
                initialMode == 0 && initialData.value == 0.0 -> initialData.deltaAdvance
                else -> initialData.value
            }
        )
    }
    var deltaX by remember(initialId, initialData) { mutableDoubleStateOf(initialData?.deltaX ?: 0.0) }
    var deltaY by remember(initialId, initialData) { mutableDoubleStateOf(initialData?.deltaY ?: 0.0) }

    var dragMode by remember { mutableIntStateOf(0) } // 0 = Kern/Adv, 1 = Shift XY
    var snapStep by remember { mutableIntStateOf(5) } // 1, 5, 10
    var pickerTarget by remember { mutableStateOf<String?>(null) } // "left" | "right" | "seq" | "back" | "ahead"
    var numericEditTarget by remember { mutableStateOf<String?>(null) } // "kern" | "dx" | "dy"
    var isDragging by remember { mutableStateOf(false) }

    val leftSlots = remember(leftSlotsText) { RulePattern.parseSequence(leftSlotsText) }
    val rightSlots = remember(rightSlotsText) { RulePattern.parseSequence(rightSlotsText) }
    val seqSlots = remember(seqText) { RulePattern.parseSequence(seqText) }
    val backSlots = remember(backText) { RulePattern.parseSequence(backText) }
    val aheadSlots = remember(aheadText) { RulePattern.parseSequence(aheadText) }

    val leftCandidates = remember(leftSlots, seqSlots, mode, revision, classes) {
        val src = if (mode == 2) seqSlots.take(1) else leftSlots
        resolveSlotGlyphs(src, project, classes, universe, maxItems = 128)
    }
    val rightCandidates = remember(rightSlots, seqSlots, mode, revision, classes) {
        val src = when (mode) {
            0 -> emptyList()
            2 -> if (seqSlots.size >= 2) listOf(seqSlots[1]) else emptyList()
            else -> rightSlots
        }
        resolveSlotGlyphs(src, project, classes, universe, maxItems = 128)
    }
    val backPreviewGlyphs = remember(backSlots, mode, revision, classes) {
        if (mode == 2) backSlots.map { resolveSlotGlyphs(listOf(it), project, classes, universe, 16) }
        else emptyList()
    }
    val aheadPreviewGlyphs = remember(aheadSlots, seqSlots, mode, revision, classes) {
        if (mode == 2) {
            val extraSeq = if (seqSlots.size > 2) seqSlots.drop(2) else emptyList()
            (extraSeq + aheadSlots).map { resolveSlotGlyphs(listOf(it), project, classes, universe, 16) }
        } else emptyList()
    }

    // Always show both sides on the canvas (in Single mode or when right side is empty, show a reference glyph)
    val refRightFallback = remember(rightCandidates, leftCandidates, revision) {
        if (rightCandidates.isEmpty()) pickReferenceGlyph(project, leftCandidates.firstOrNull()) else null
    }
    val effectiveRightCandidates = if (rightCandidates.isNotEmpty()) rightCandidates else listOfNotNull(refRightFallback)
    val rightIsReference = rightCandidates.isEmpty()
    val isVertical = featureTag.equals("vkrn", ignoreCase = true)

    val allInputStrings = listOf(leftSlotsText, rightSlotsText, seqText, backText, aheadText)
    val pipeError = allInputStrings.any(RulePattern::containsPipeOperator)
    val canSave = !pipeError && when (mode) {
        0 -> leftSlots.isNotEmpty()
        1 -> leftSlots.isNotEmpty() && rightSlots.isNotEmpty()
        else -> seqSlots.isNotEmpty()
    }

    val currentRuleIdx = if (initialId != null) allKernIds.indexOf(initialId) else -1

    fun snap(v: Double): Double {
        val s = snapStep.coerceAtLeast(1).toDouble()
        return (v / s).roundToInt() * s
    }

    fun commitSave(closeAfter: Boolean = true) {
        if (!canSave) return
        when (mode) {
            0 -> onSave(
                initialId,
                emptyList(),
                emptyList(),
                leftSlots.take(1),
                emptyList(),
                emptyList(),
                0.0,
                deltaX,
                deltaY,
                kernValue,
                featureTag,
                closeAfter
            )
            1 -> onSave(
                initialId,
                leftSlots,
                rightSlots,
                emptyList(),
                emptyList(),
                emptyList(),
                kernValue,
                deltaX,
                deltaY,
                0.0,
                featureTag,
                closeAfter
            )
            else -> onSave(
                initialId,
                emptyList(),
                emptyList(),
                seqSlots,
                backSlots,
                aheadSlots,
                kernValue,
                deltaX,
                deltaY,
                0.0,
                featureTag,
                closeAfter
            )
        }
    }

    // Store font units-per-pixel in a mutable ref so Canvas never restarts pointerInput mid-drag.
    val unitsPerPxRef = remember { floatArrayOf(2.0f) }

    val canvasPane: @Composable (Modifier) -> Unit = { mod ->
        val primaryInk = MaterialTheme.colorScheme.onSurface
        val accentInk = MaterialTheme.colorScheme.primary
        val ghostInk = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
        val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        val baselineColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        val posBand = Color(0xFF0284C7)
        val negBand = Color(0xFFEA580C)
        val boardBg = MaterialTheme.colorScheme.surfaceContainerLowest

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = boardBg,
            tonalElevation = 1.dp,
            modifier = mod.clip(RoundedCornerShape(22.dp))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                var rawKern by remember(initialId, kernValue, isDragging) { mutableDoubleStateOf(kernValue) }
                var rawDx by remember(initialId, deltaX, isDragging) { mutableDoubleStateOf(deltaX) }
                var rawDy by remember(initialId, deltaY, isDragging) { mutableDoubleStateOf(deltaY) }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .pointerInput(dragMode, isVertical, snapStep, mode, initialId) {
                            detectDragGestures(
                                onDragStart = {
                                    rawKern = kernValue
                                    rawDx = deltaX
                                    rawDy = deltaY
                                    isDragging = true
                                },
                                onDragEnd = { isDragging = false },
                                onDragCancel = { isDragging = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val upp = unitsPerPxRef[0].coerceAtLeast(0.1f)
                                    if (dragMode == 1) {
                                        rawDx = (rawDx + dragAmount.x * upp).coerceIn(-16000.0, 16000.0)
                                        rawDy = (rawDy - dragAmount.y * upp).coerceIn(-16000.0, 16000.0)
                                        deltaX = snap(rawDx)
                                        deltaY = snap(rawDy)
                                    } else {
                                        val d = if (isVertical) dragAmount.y * upp else dragAmount.x * upp
                                        rawKern = (rawKern + d).coerceIn(-16000.0, 16000.0)
                                        kernValue = snap(rawKern)
                                    }
                                }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas
                    val upm = font.upm.coerceAtLeast(100).toFloat()
                    val asc = font.ascent.toFloat()
                    val desc = font.descent.toFloat()
                    val cap = font.capHeight.toFloat()
                    val xh = font.xHeight.toFloat()
                    val spanY = (asc - desc).coerceAtLeast(upm * 0.6f)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))

                    val defaultAdv = font.resolvedDefaultAdvanceWidth().toFloat()
                    if (isVertical) {
                        val maxLH = leftCandidates.maxOfOrNull { (it.advanceHeight ?: font.upm.toDouble()).coerceAtLeast(100.0).toFloat() } ?: upm
                        val maxRH = effectiveRightCandidates.maxOfOrNull { (it.advanceHeight ?: font.upm.toDouble()).coerceAtLeast(100.0).toFloat() } ?: upm
                        val totalH = (maxLH + maxRH) + upm * 0.4f
                        val scale = minOf((h * 0.72f) / totalH.coerceAtLeast(upm), (w * 0.55f) / upm).coerceAtLeast(0.01f)
                        unitsPerPxRef[0] = 1f / scale
                        val cx = w * 0.5f
                        val seamY = (h - (maxLH + kernValue.toFloat() + maxRH) * scale) * 0.5f + maxLH * scale
                        val shiftedY = seamY + kernValue.toFloat() * scale

                        drawLine(baselineColor, Offset(cx, 0f), Offset(cx, h), strokeWidth = 1.6f, pathEffect = dash)
                        if (abs(kernValue) > 0.1) {
                            val col = if (kernValue < 0) negBand.copy(alpha = 0.22f) else posBand.copy(alpha = 0.18f)
                            drawRect(col, Offset(0f, minOf(seamY, shiftedY)), Size(w, abs(shiftedY - seamY).coerceAtLeast(2f)))
                        }
                        drawLine(guideColor, Offset(0f, seamY), Offset(w, seamY), strokeWidth = 1.6f, pathEffect = dash)
                        drawLine(accentInk.copy(alpha = 0.6f), Offset(0f, shiftedY), Offset(w, shiftedY), strokeWidth = 2f)

                        drawOverlaidGlyphs(leftCandidates, project, pathCache, revision, primaryInk, scale, 1.5f) { g ->
                            val gH = (g.advanceHeight ?: font.upm.toDouble()).coerceAtLeast(100.0).toFloat()
                            val offX = cx - g.advanceWidth.toFloat() * 0.5f * scale + (if (rightIsReference) deltaX.toFloat() * scale else 0f)
                            val baseY = seamY - (gH - asc) * scale - (if (rightIsReference) deltaY.toFloat() * scale else 0f)
                            Offset(offX, baseY)
                        }
                        drawOverlaidGlyphs(
                            effectiveRightCandidates,
                            project,
                            pathCache,
                            revision,
                            if (rightIsReference) ghostInk.copy(alpha = 1f) else accentInk,
                            scale,
                            1.5f,
                            isGhost = rightIsReference
                        ) { g ->
                            val offX = cx - g.advanceWidth.toFloat() * 0.5f * scale + (if (rightIsReference) 0f else deltaX.toFloat() * scale)
                            val baseY = shiftedY + asc * scale - (if (rightIsReference) 0f else deltaY.toFloat() * scale)
                            Offset(offX, baseY)
                        }
                        return@Canvas
                    }

                    // Horizontal kerning / shift rendering — ALL glyphs on BOTH sides aligned at the seam!
                    val maxLAdv = leftCandidates.maxOfOrNull { it.advanceWidth.toFloat() } ?: defaultAdv
                    val maxRAdv = effectiveRightCandidates.maxOfOrNull { it.advanceWidth.toFloat() } ?: defaultAdv
                    val backAdvSum = backPreviewGlyphs.sumOf { grp -> grp.maxOfOrNull { it.advanceWidth } ?: 0.0 }.toFloat()
                    val aheadAdvSum = aheadPreviewGlyphs.sumOf { grp -> grp.maxOfOrNull { it.advanceWidth } ?: 0.0 }.toFloat()
                    val spanX = (backAdvSum + maxLAdv + maxRAdv + aheadAdvSum + upm * 0.6f).coerceAtLeast(upm * 1.4f)
                    val scale = minOf((h * 0.64f) / spanY, (w * 0.84f) / spanX).coerceAtLeast(0.01f)
                    unitsPerPxRef[0] = 1f / scale

                    val baselineY = h * 0.54f + ((asc + desc) * 0.5f) * scale
                    val totalCoreW = (backAdvSum + maxLAdv + kernValue.toFloat() + maxRAdv + aheadAdvSum) * scale
                    val seamX = (w - totalCoreW) * 0.5f + (backAdvSum + maxLAdv) * scale
                    val shiftedRightX = seamX + kernValue.toFloat() * scale

                    // Horizontal metric lines
                    listOf(
                        Triple(asc, guideColor, dash),
                        Triple(cap, guideColor.copy(alpha = 0.45f), dash),
                        Triple(xh, guideColor.copy(alpha = 0.45f), dash),
                        Triple(0f, baselineColor, null),
                        Triple(desc, guideColor, dash)
                    ).forEach { (yVal, col, eff) ->
                        val sy = baselineY - yVal * scale
                        drawLine(col, Offset(0f, sy), Offset(w, sy), strokeWidth = if (eff == null) 2f else 1.3f, pathEffect = eff)
                    }

                    // Faint backtrack slot overlays (each aligned rightward toward the left side)
                    var bRightEdge = seamX - maxLAdv * scale
                    for (grp in backPreviewGlyphs.asReversed()) {
                        val gMaxAdv = (grp.maxOfOrNull { it.advanceWidth } ?: 0.0).toFloat()
                        drawOverlaidGlyphs(grp, project, pathCache, revision, ghostInk.copy(alpha = 1f), scale, 1.1f, isGhost = true) { g ->
                            Offset(bRightEdge - g.advanceWidth.toFloat() * scale, baselineY)
                        }
                        bRightEdge -= gMaxAdv * scale
                    }

                    // Kerning seam guides (left advance edge + shifted right origin)
                    drawLine(guideColor, Offset(seamX - maxLAdv * scale, 0f), Offset(seamX - maxLAdv * scale, h), strokeWidth = 1.2f)
                    drawLine(guideColor, Offset(seamX, 0f), Offset(seamX, h), strokeWidth = 1.6f, pathEffect = dash)
                    drawLine(accentInk.copy(alpha = if (rightIsReference) 0.4f else 0.7f), Offset(shiftedRightX, 0f), Offset(shiftedRightX, h), strokeWidth = 2f)

                    // Kern gap / overlap band
                    if (abs(kernValue) > 0.1) {
                        val bandCol = if (kernValue < 0) negBand.copy(alpha = 0.22f) else posBand.copy(alpha = 0.18f)
                        drawRect(
                            color = bandCol,
                            topLeft = Offset(minOf(seamX, shiftedRightX), baselineY - asc * scale),
                            size = Size(abs(shiftedRightX - seamX).coerceAtLeast(2f), spanY * scale)
                        )
                    }

                    // Left side: ALL glyphs aligned with their advance edge at seamX
                    if (leftCandidates.isNotEmpty()) {
                        drawOverlaidGlyphs(leftCandidates, project, pathCache, revision, primaryInk, scale, 1.5f) { g ->
                            val lx = seamX - g.advanceWidth.toFloat() * scale + (if (rightIsReference) deltaX.toFloat() * scale else 0f)
                            val ly = baselineY - (if (rightIsReference) deltaY.toFloat() * scale else 0f)
                            Offset(lx, ly)
                        }
                    } else {
                        drawRect(
                            color = guideColor.copy(alpha = 0.45f),
                            topLeft = Offset(seamX - defaultAdv * scale, baselineY - cap * scale),
                            size = Size(defaultAdv * scale, cap * scale),
                            style = Stroke(width = 2f, pathEffect = dash)
                        )
                    }

                    // Right side: ALL glyphs aligned with their origin at shiftedRightX (always shown!)
                    if (effectiveRightCandidates.isNotEmpty()) {
                        drawOverlaidGlyphs(
                            effectiveRightCandidates,
                            project,
                            pathCache,
                            revision,
                            if (rightIsReference) ghostInk.copy(alpha = 1f) else accentInk,
                            scale,
                            1.5f,
                            isGhost = rightIsReference
                        ) { g ->
                            val rx = shiftedRightX + (if (rightIsReference) 0f else deltaX.toFloat() * scale)
                            val ry = baselineY - (if (rightIsReference) 0f else deltaY.toFloat() * scale)
                            Offset(rx, ry)
                        }
                    } else {
                        drawRect(
                            color = accentInk.copy(alpha = 0.4f),
                            topLeft = Offset(shiftedRightX, baselineY - cap * scale),
                            size = Size(defaultAdv * scale, cap * scale),
                            style = Stroke(width = 2f, pathEffect = dash)
                        )
                    }

                    // Faint lookahead / trailing sequence slot overlays
                    var aLeftEdge = shiftedRightX + maxRAdv * scale
                    for (grp in aheadPreviewGlyphs) {
                        val gMaxAdv = (grp.maxOfOrNull { it.advanceWidth } ?: 0.0).toFloat()
                        drawOverlaidGlyphs(grp, project, pathCache, revision, ghostInk.copy(alpha = 1f), scale, 1.1f, isGhost = true) { _ ->
                            Offset(aLeftEdge, baselineY)
                        }
                        aLeftEdge += gMaxAdv * scale
                    }
                }

                // Live readout badge at top of canvas
                val badgeText = when {
                    dragMode == 1 -> "Δx ${formatSignedUnits(deltaX)} · Δy ${formatSignedUnits(deltaY)}"
                    mode == 0 -> "Δadv ${formatSignedUnits(kernValue)} u"
                    else -> "${if (isVertical) "VKern" else "Kern"} ${formatSignedUnits(kernValue)} u"
                }
                val badgeBg = when {
                    isDragging -> MaterialTheme.colorScheme.primary
                    kernValue < 0 && dragMode == 0 -> Color(0xFFEA580C).copy(alpha = 0.9f)
                    kernValue > 0 && dragMode == 0 -> Color(0xFF0284C7).copy(alpha = 0.9f)
                    else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f)
                }
                val badgeFg = if (isDragging || (kernValue != 0.0 && dragMode == 0)) Color.White
                else MaterialTheme.colorScheme.onSecondaryContainer
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                ) {
                    Text(
                        badgeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                // Drag hint & Snap selector along bottom of canvas
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf("Kern", "Shift XY").forEachIndexed { idx, lbl ->
                                val active = dragMode == idx
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { dragMode = idx }
                                ) {
                                    Text(
                                        lbl,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                "Snap",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, end = 2.dp)
                            )
                            listOf(1, 5, 10).forEach { s ->
                                val active = snapStep == s
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { snapStep = s }
                                ) {
                                    Text(
                                        s.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val controlsPane: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Rule mode + feature tag
            StudioSegmentedGroup(
                options = listOf("Single", "Pair", "Context"),
                selectedIndex = mode,
                onSelect = { mode = it },
                modifier = Modifier.fillMaxWidth()
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf("kern", "vkrn", "dist")) { ft ->
                    PillActionChip(ft, featureTag == ft, { featureTag = ft })
                }
            }

            // Visual slot selectors — always show both sides and every matching glyph!
            when (mode) {
                0 -> {
                    SlotSelectorCard(
                        label = "Glyph / @class (${leftCandidates.size})",
                        tokensText = leftSlotsText,
                        previewGlyphs = leftCandidates,
                        project = project,
                        pathCache = pathCache,
                        revision = revision,
                        onPick = { pickerTarget = "left" },
                        onTextChange = { leftSlotsText = it }
                    )
                }
                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SlotSelectorCard(
                            label = "Left (${leftCandidates.size})",
                            tokensText = leftSlotsText,
                            previewGlyphs = leftCandidates,
                            project = project,
                            pathCache = pathCache,
                            revision = revision,
                            onPick = { pickerTarget = "left" },
                            onTextChange = { leftSlotsText = it },
                            modifier = Modifier.weight(1f)
                        )
                        SlotSelectorCard(
                            label = "Right (${rightCandidates.size})",
                            tokensText = rightSlotsText,
                            previewGlyphs = rightCandidates,
                            project = project,
                            pathCache = pathCache,
                            revision = revision,
                            onPick = { pickerTarget = "right" },
                            onTextChange = { rightSlotsText = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> {
                    OutlinedTextField(
                        value = backText,
                        onValueChange = { backText = it },
                        label = { Text("Backtrack (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = seqText,
                            onValueChange = { seqText = it },
                            label = { Text("Sequence (e.g. f i t, @c @v)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        PillActionChip("Pick", false, { pickerTarget = "seq" })
                    }
                    OutlinedTextField(
                        value = aheadText,
                        onValueChange = { aheadText = it },
                        label = { Text("Lookahead (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Quick @class chips when classes exist
            if (classes.isNotEmpty() && mode != 2) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(classes.keys.sorted()) { clsName ->
                        PillActionChip("@$clsName", false, {
                            if (mode == 0) leftSlotsText = "@$clsName"
                            else rightSlotsText = if (rightSlotsText.isBlank()) "@$clsName" else "$rightSlotsText @$clsName"
                        })
                    }
                }
            }

            // Numeric kern value nudges
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (mode == 0) "Advance Δ" else if (isVertical) "Vertical kern" else "Kern value",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { numericEditTarget = "kern" }
                            ) {
                                Text(
                                    "${formatSignedUnits(kernValue)} u",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { kernValue = 0.0 }
                            ) {
                                Text("0", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(-20.0, -5.0, -1.0, 1.0, 5.0, 20.0).forEach { step ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { kernValue = (kernValue + step).coerceIn(-16000.0, 16000.0) }
                            ) {
                                Box(Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        if (step > 0) "+${step.toInt()}" else step.toInt().toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShiftValueChip("Δx", deltaX, Modifier.weight(1f)) { numericEditTarget = "dx" }
                        ShiftValueChip("Δy", deltaY, Modifier.weight(1f)) { numericEditTarget = "dy" }
                        if (deltaX != 0.0 || deltaY != 0.0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { deltaX = 0.0; deltaY = 0.0 }
                            ) {
                                Text("Reset XY", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                            }
                        }
                    }
                }
            }

            if (pipeError) {
                Text(
                    "Operator '|' was removed. Use '&', '^', or '!'.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initialId != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { onDelete(initialId) },
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Delete")
                    }
                }
                Button(
                    enabled = canSave,
                    onClick = { commitSave() },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text(if (initialId != null) "Save" else "Add rule")
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Compact top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (layoutInfo.isCompactLandscape) 44.dp else 52.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                        Text(
                            if (initialId != null) "Kern Canvas" else "New Kern Pair",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (currentRuleIdx >= 0 && allKernIds.size > 1 && onNavigateRule != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    commitSave(closeAfter = false)
                                    val prev = if (currentRuleIdx > 0) currentRuleIdx - 1 else allKernIds.lastIndex
                                    onNavigateRule(allKernIds[prev])
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous rule")
                            }
                            Text(
                                "${currentRuleIdx + 1}/${allKernIds.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = {
                                    commitSave(closeAfter = false)
                                    val next = (currentRuleIdx + 1) % allKernIds.size
                                    onNavigateRule(allKernIds[next])
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next rule")
                            }
                        }
                    } else {
                        StudioToneBadge(
                            text = featureTag,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }

                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        canvasPane(Modifier.weight(1.3f).fillMaxHeight())
                        controlsPane(Modifier.weight(0.95f).fillMaxHeight())
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        canvasPane(Modifier.fillMaxWidth().weight(0.46f))
                        controlsPane(Modifier.fillMaxWidth().weight(0.54f))
                    }
                }
            }
        }
    }

    pickerTarget?.let { target ->
        SlotPickerDialog(
            title = when (target) {
                "left" -> "Pick Left glyph / @class"
                "right" -> "Pick Right glyph / @class"
                else -> "Insert glyph / @class"
            },
            project = project,
            classes = classes,
            pathCache = pathCache,
            revision = revision,
            onDismiss = { pickerTarget = null },
            onSelect = { token ->
                when (target) {
                    "left" -> leftSlotsText = token
                    "right" -> rightSlotsText = token
                    "seq" -> seqText = if (seqText.isBlank()) token else "$seqText $token"
                }
                pickerTarget = null
            }
        )
    }

    numericEditTarget?.let { target ->
        val title = when (target) {
            "dx" -> "Δx Shift"
            "dy" -> "Δy Shift"
            else -> if (mode == 0) "Advance Δ" else "Kern value"
        }
        val initial = when (target) {
            "dx" -> deltaX
            "dy" -> deltaY
            else -> kernValue
        }
        var txt by remember(target, initial) { mutableStateOf(formatPlainUnits(initial)) }
        AlertDialog(
            onDismissRequest = { numericEditTarget = null },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    placeholder = { Text("e.g. -40 or 15") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = txt.trim().toDoubleOrNull()?.coerceIn(-16000.0, 16000.0)
                    if (v != null) {
                        when (target) {
                            "dx" -> deltaX = v
                            "dy" -> deltaY = v
                            else -> kernValue = v
                        }
                    }
                    numericEditTarget = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { numericEditTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SlotSelectorCard(
    label: String,
    tokensText: String,
    previewGlyphs: List<GlyphData>,
    project: GlyphrProject,
    pathCache: GlyphPathCache,
    revision: Long,
    onPick: () -> Unit,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onPick)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Pick", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = tokensText,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.labelMedium,
                modifier = Modifier.fillMaxWidth()
            )
            if (previewGlyphs.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(previewGlyphs, key = { it.id }) { g ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.size(28.dp)
                        ) {
                            if (g.shapes.isNotEmpty()) {
                                GlyphThumbnail(
                                    glyph = g,
                                    revision = revision,
                                    pathCache = pathCache,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    upm = project.settings.font.upm,
                                    ascent = project.settings.font.ascent,
                                    descent = project.settings.font.descent,
                                    project = project,
                                    modifier = Modifier.fillMaxSize().padding(3.dp)
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        g.displayChar.ifBlank { formatSlotChipLabel(g.id) }.take(2),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShiftValueChip(label: String, value: Double, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (value != 0.0) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$label ${formatSignedUnits(value)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = if (value != 0.0) FontWeight.Bold else FontWeight.Normal,
                color = if (value != 0.0) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SlotPickerDialog(
    title: String,
    project: GlyphrProject,
    classes: Map<String, List<Int>>,
    pathCache: GlyphPathCache,
    revision: Long,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val allItems = remember(revision) {
        (project.glyphs.values.sortedBy { it.codePoint ?: Int.MAX_VALUE } +
            project.ligatures.values +
            project.positionalAlternatives.values +
            project.contextualAlternatives.values)
            .filter { it.shapes.isNotEmpty() }
    }
    val q = query.trim().lowercase()
    val filteredItems = remember(allItems, q) {
        if (q.isEmpty()) allItems.take(160)
        else allItems.filter { g ->
            g.displayChar.lowercase().contains(q) ||
                g.hexLabel.lowercase().contains(q) ||
                g.name.lowercase().contains(q) ||
                g.id.lowercase().contains(q)
        }.take(160)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSegmentedGroup(
                    options = if (classes.isNotEmpty()) listOf("Glyphs", "@Classes") else listOf("Glyphs"),
                    selectedIndex = if (classes.isNotEmpty()) tab else 0,
                    onSelect = { tab = it },
                    modifier = Modifier.fillMaxWidth()
                )
                if (tab == 0 || classes.isEmpty()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Search A, U+0041, name…") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (filteredItems.isEmpty()) {
                        Text("No drawn glyphs match.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(56.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredItems, key = { it.id }) { g ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelect(defaultTokenForGlyph(g)) }
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(4.dp)
                                    ) {
                                        GlyphThumbnail(
                                            glyph = g,
                                            revision = revision,
                                            pathCache = pathCache,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            upm = project.settings.font.upm,
                                            ascent = project.settings.font.ascent,
                                            descent = project.settings.font.descent,
                                            project = project,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text(
                                            g.displayChar.ifBlank { g.name.ifBlank { g.id } }.take(4),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(96.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(classes.keys.sorted()) { name ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSelect("@$name") }
                            ) {
                                Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                                    Text("@$name", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
