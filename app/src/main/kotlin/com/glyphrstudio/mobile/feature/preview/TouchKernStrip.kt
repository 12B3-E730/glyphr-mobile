package com.glyphrstudio.mobile.feature.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.metrics.MetricsOps
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.core.shaper.ShapedGlyph
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import kotlin.math.abs
import kotlin.math.roundToInt

private val KERN_PRESET_STRINGS = listOf("AVATAR", "To", "Wa", "VA", "Yo", "hhnn")
private val SNAP_STEPS = listOf(1, 5, 10)
private val POS_KERN_COLOR = Color(0xFF0284C7)
private val NEG_KERN_COLOR = Color(0xFFEA580C)

private data class KernPairSlot(
    val pairIndex: Int,
    val leftIndex: Int,
    val rightIndex: Int,
    val leftCp: Int,
    val rightCp: Int,
    val leftGlyph: ShapedGlyph,
    val rightGlyph: ShapedGlyph,
    val kernValue: Double
)

private data class PairHitGeometry(
    val pairIndex: Int,
    val leftCp: Int,
    val rightCp: Int,
    val seamX: Float,
    val rightStartX: Float,
    val rightEndX: Float,
    val leftCenterX: Float
)

private class StripGestureRefs {
    var pairs: List<PairHitGeometry> = emptyList()
    var currentScale: Float = 0.5f
    var lockedScale: Float? = null
    var dragPairIndex: Int = -1
    var dragLeftCp: Int = 0
    var dragRightCp: Int = 0
    var dragStartValue: Double = 0.0
    var dragAccumPx: Float = 0f
    var dragLastCommitted: Double = Double.NaN
    var dragUseException: Boolean = true
}

private fun formatKernNumber(v: Double): String {
    val r = (v * 10.0).roundToInt() / 10.0
    val body = if (r == r.roundToInt().toDouble()) r.roundToInt().toString() else r.toString()
    return if (r > 0.0) "+$body" else body
}

private fun formatCodePointBadge(cp: Int): String =
    when {
        cp in 0x21..0x7E -> String(Character.toChars(cp))
        cp in 0x20..0xFFFF -> "U+${cp.toString(16).uppercase().padStart(4, '0')}"
        else -> "U+${cp.toString(16).uppercase()}"
    }

private fun formatRuleSide(tokens: List<String>): String {
    val mapped = tokens.map { raw ->
        val t = raw.trim()
        if (t.startsWith("@")) t
        else {
            val cp = parseCodePointToken(t)
            if (cp != null) formatCodePointBadge(cp) else t
        }
    }
    return if (mapped.size <= 3) mapped.joinToString("/")
    else "${mapped.take(2).joinToString("/")}+${mapped.size - 2}"
}

private fun defaultStripTextForProject(project: GlyphrProject): String {
    val drawnCps = project.glyphs.values
        .filter { it.shapes.isNotEmpty() && (it.codePoint ?: -1) > 0 }
        .mapNotNull { it.codePoint }
        .toSet()
    val matchingPreset = KERN_PRESET_STRINGS.firstOrNull { preset ->
        preset.codePoints().allMatch { it in drawnCps }
    }
    if (matchingPreset != null) return matchingPreset
    val fallback = project.glyphs.values
        .filter { it.shapes.isNotEmpty() && (it.codePoint ?: -1) > 0 && it.displayChar.isNotEmpty() }
        .sortedBy { it.codePoint ?: Int.MAX_VALUE }
        .take(6)
        .joinToString("") { it.displayChar }
    return fallback.ifBlank { "AVATAR" }
}

@Composable
fun TouchKernStrip(
    vm: StudioViewModel,
    project: GlyphrProject,
    isLandscape: Boolean,
    onOpenFullKernCanvas: (String?) -> Unit
) {
    val font = project.settings.font
    val classes = remember(vm.revision, project.neography.classes, project.neography.classExpressions) {
        ScriptShaper.resolveProjectClasses(project)
    }
    val drawnGlyphs = remember(vm.revision) {
        project.glyphs.values
            .filter { it.shapes.isNotEmpty() && (it.codePoint ?: -1) > 0 && it.displayChar.isNotEmpty() }
            .sortedBy { it.codePoint ?: Int.MAX_VALUE }
    }

    var stripText by remember(vm.currentProjectId) {
        mutableStateOf(defaultStripTextForProject(project))
    }
    var activePairIndex by remember { mutableIntStateOf(0) }
    var snapStep by remember { mutableIntStateOf(5) }
    // 0 = Class, 1 = Exception
    var editMode by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragPreviewValue by remember { mutableFloatStateOf(0f) }

    val (shapedLine, _) = remember(vm.revision, stripText, classes) {
        ScriptShaper.shapeLine(
            line = stripText,
            project = project,
            enableCalt = true,
            enablePos = true,
            enableLiga = true,
            enableKern = true
        )
    }

    val pairs = remember(shapedLine, vm.revision, classes) {
        val out = mutableListOf<KernPairSlot>()
        for (i in 0 until shapedLine.size - 1) {
            val l = shapedLine[i]
            val r = shapedLine[i + 1]
            val lcp = l.baseCodePoint ?: continue
            val rcp = r.baseCodePoint ?: continue
            val kVal = ScriptShaper.kernValueForPair(lcp, rcp, project, classes)
            out += KernPairSlot(
                pairIndex = out.size,
                leftIndex = i,
                rightIndex = i + 1,
                leftCp = lcp,
                rightCp = rcp,
                leftGlyph = l,
                rightGlyph = r,
                kernValue = kVal
            )
        }
        out
    }

    val safePairIndex = if (pairs.isEmpty()) -1 else activePairIndex.coerceIn(0, pairs.lastIndex)
    val activePair = pairs.getOrNull(safePairIndex)
    val activeMatch = remember(activePair, vm.revision, project.kerning, classes) {
        activePair?.let {
            MetricsOps.findEffectiveKernRule(it.leftCp, it.rightCp, project, classes)
        }
    }

    LaunchedEffect(activePair?.leftCp, activePair?.rightCp, activeMatch?.ruleId, activeMatch?.isClassRule) {
        if (!isDragging) {
            editMode = if (activeMatch?.isClassRule == true) 0 else 1
        }
    }

    val applyKernValue: (Int, Int, Double, Boolean) -> Unit = { leftCp, rightCp, newValue, useException ->
        val rounded = (newValue * 10.0).roundToInt() / 10.0
        vm.updateProject { proj ->
            val currentClasses = ScriptShaper.resolveProjectClasses(proj)
            val effective = MetricsOps.findEffectiveKernRule(leftCp, rightCp, proj, currentClasses)
            val nextKerning = if (!useException && effective != null && effective.isClassRule) {
                val existing = proj.kerning[effective.ruleId]
                if (existing != null) {
                    proj.kerning + (effective.ruleId to existing.copy(value = rounded))
                } else {
                    MetricsOps.upsertPairException(proj.kerning, leftCp, rightCp, rounded, featureTag = "kern")
                }
            } else {
                MetricsOps.upsertPairException(proj.kerning, leftCp, rightCp, rounded, featureTag = "kern")
            }
            proj.copy(kerning = nextKerning)
        }
    }

    val unitsPerPxRef = remember { floatArrayOf(2f) }
    val gestureRefs = remember { StripGestureRefs() }

    val latestPairs by rememberUpdatedState(pairs)
    val latestSafePairIdx by rememberUpdatedState(safePairIndex)
    val latestSnapStep by rememberUpdatedState(snapStep)
    val latestEditMode by rememberUpdatedState(editMode)
    val latestApplyKern by rememberUpdatedState(applyKernValue)
    val latestProject by rememberUpdatedState(project)
    val latestClasses by rememberUpdatedState(classes)

    val displayedValue = when {
        isDragging -> dragPreviewValue.toDouble()
        activePair != null -> activePair.kernValue
        else -> 0.0
    }

    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    val seamColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    val presetRow: @Composable () -> Unit = {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(KERN_PRESET_STRINGS) { preset ->
                val isSelected = stripText == preset
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            stripText = preset
                            activePairIndex = 0
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = preset,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    val canvasCard: @Composable (Modifier) -> Unit = { mod ->
        Surface(
            shape = RoundedCornerShape(if (isLandscape) 18.dp else 24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 2.dp,
            modifier = mod
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (shapedLine.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Enter text or tap glyphs below to kern pairs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    val hitList = gestureRefs.pairs
                                    if (hitList.isEmpty()) return@detectTapGestures
                                    val picked = hitList.minByOrNull { h ->
                                        val distToSeam = abs(offset.x - h.seamX)
                                        val insideRight = offset.x in h.rightStartX..h.rightEndX
                                        if (insideRight) distToSeam * 0.45f else distToSeam
                                    }
                                    if (picked != null) {
                                        activePairIndex = picked.pairIndex
                                    }
                                }
                            }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { startOffset ->
                                        val hitList = gestureRefs.pairs
                                        val pairList = latestPairs
                                        if (hitList.isEmpty() || pairList.isEmpty()) return@detectHorizontalDragGestures
                                        val activeHit = hitList.firstOrNull { it.pairIndex == latestSafePairIdx }
                                        val targetHit = when {
                                            activeHit != null && startOffset.x >= activeHit.seamX - 18f && startOffset.x <= activeHit.rightEndX + 24f -> activeHit
                                            else -> hitList.firstOrNull { startOffset.x in (it.seamX - 12f)..it.rightEndX }
                                                ?: activeHit
                                                ?: hitList.minByOrNull { abs(startOffset.x - it.seamX) }
                                        } ?: return@detectHorizontalDragGestures

                                        val slot = pairList.getOrNull(targetHit.pairIndex) ?: return@detectHorizontalDragGestures
                                        activePairIndex = slot.pairIndex
                                        val eff = MetricsOps.findEffectiveKernRule(
                                            slot.leftCp,
                                            slot.rightCp,
                                            latestProject,
                                            latestClasses
                                        )
                                        gestureRefs.lockedScale = gestureRefs.currentScale
                                        gestureRefs.dragPairIndex = slot.pairIndex
                                        gestureRefs.dragLeftCp = slot.leftCp
                                        gestureRefs.dragRightCp = slot.rightCp
                                        gestureRefs.dragStartValue = slot.kernValue
                                        gestureRefs.dragAccumPx = 0f
                                        gestureRefs.dragLastCommitted = slot.kernValue
                                        gestureRefs.dragUseException =
                                            latestEditMode == 1 || eff?.isClassRule != true
                                        dragPreviewValue = slot.kernValue.toFloat()
                                        isDragging = true
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        if (gestureRefs.dragPairIndex < 0) return@detectHorizontalDragGestures
                                        change.consume()
                                        gestureRefs.dragAccumPx += dragAmount
                                        val step = latestSnapStep.coerceAtLeast(1).toDouble()
                                        val raw = gestureRefs.dragStartValue + gestureRefs.dragAccumPx * unitsPerPxRef[0]
                                        val quantized = (raw / step).roundToInt() * step
                                        dragPreviewValue = quantized.toFloat()
                                        if (quantized != gestureRefs.dragLastCommitted) {
                                            gestureRefs.dragLastCommitted = quantized
                                            latestApplyKern(
                                                gestureRefs.dragLeftCp,
                                                gestureRefs.dragRightCp,
                                                quantized,
                                                gestureRefs.dragUseException
                                            )
                                        }
                                    },
                                    onDragEnd = {
                                        gestureRefs.dragPairIndex = -1
                                        gestureRefs.lockedScale = null
                                        isDragging = false
                                    },
                                    onDragCancel = {
                                        gestureRefs.dragPairIndex = -1
                                        gestureRefs.lockedScale = null
                                        isDragging = false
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
                        val spanY = (asc - desc).coerceAtLeast(upm * 0.6f)

                        val liveKerns = DoubleArray(shapedLine.size) { idx ->
                            val sg = shapedLine[idx]
                            val next = shapedLine.getOrNull(idx + 1)
                            val lcp = sg.baseCodePoint
                            val rcp = next?.baseCodePoint
                            if (lcp != null && rcp != null) {
                                ScriptShaper.kernValueForPair(lcp, rcp, project, classes)
                            } else 0.0
                        }

                        val totalUnits = shapedLine.indices.sumOf { idx ->
                            shapedLine[idx].xAdvance + liveKerns[idx]
                        }.toFloat().coerceAtLeast(upm * 0.9f)

                        val autoScale = minOf((h * 0.60f) / spanY, (w * 0.88f) / totalUnits)
                            .coerceAtLeast(0.005f)
                        val scale = gestureRefs.lockedScale ?: autoScale
                        gestureRefs.currentScale = scale
                        unitsPerPxRef[0] = 1f / scale.coerceAtLeast(0.005f)

                        val baselineY = h * 0.54f + ((asc + desc) * 0.5f) * scale
                        val renderedW = totalUnits * scale
                        val startX = (w - renderedW) * 0.5f

                        // Baseline and metric guides
                        drawLine(
                            color = guideColor,
                            start = Offset(0f, baselineY),
                            end = Offset(w, baselineY),
                            strokeWidth = 1.5f
                        )
                        val ascY = baselineY - asc * scale
                        val descY = baselineY - desc * scale
                        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                        drawLine(guideColor.copy(alpha = 0.45f), Offset(0f, ascY), Offset(w, ascY), 1f, pathEffect = dash)
                        drawLine(guideColor.copy(alpha = 0.45f), Offset(0f, descY), Offset(w, descY), 1f, pathEffect = dash)

                        val starts = FloatArray(shapedLine.size)
                        val rawEnds = FloatArray(shapedLine.size)
                        val shiftedStarts = FloatArray(shapedLine.size)
                        var curX = startX
                        for (i in shapedLine.indices) {
                            starts[i] = curX
                            val advPx = shapedLine[i].xAdvance.toFloat() * scale
                            val kernPx = liveKerns[i].toFloat() * scale
                            rawEnds[i] = curX + advPx
                            shiftedStarts[i] = rawEnds[i] + kernPx
                            curX = shiftedStarts[i]
                        }

                        // Highlight active kern band behind glyphs
                        val activeSlot = pairs.getOrNull(safePairIndex)
                        if (activeSlot != null) {
                            val lIdx = activeSlot.leftIndex
                            val seamX = rawEnds[lIdx]
                            val nextStart = shiftedStarts[lIdx]
                            if (abs(nextStart - seamX) > 0.5f) {
                                val bandColor = if (nextStart < seamX) {
                                    NEG_KERN_COLOR.copy(alpha = 0.24f)
                                } else {
                                    POS_KERN_COLOR.copy(alpha = 0.22f)
                                }
                                drawRect(
                                    color = bandColor,
                                    topLeft = Offset(minOf(seamX, nextStart), ascY - 6f),
                                    size = Size(abs(nextStart - seamX).coerceAtLeast(2f), (descY - ascY) + 12f)
                                )
                            }
                            drawLine(
                                color = accent.copy(alpha = 0.72f),
                                start = Offset(seamX, ascY - 12f),
                                end = Offset(seamX, descY + 12f),
                                strokeWidth = 2.5f
                            )
                        }

                        // Subtle seam markers between every adjacent glyph pair
                        val hitBoxes = mutableListOf<PairHitGeometry>()
                        for (slot in pairs) {
                            val lIdx = slot.leftIndex
                            val rIdx = slot.rightIndex
                            val seamX = rawEnds[lIdx]
                            if (slot.pairIndex != safePairIndex) {
                                drawLine(
                                    color = seamColor,
                                    start = Offset(seamX, ascY),
                                    end = Offset(seamX, descY),
                                    strokeWidth = 1f,
                                    pathEffect = dash
                                )
                            }
                            val rStart = shiftedStarts[lIdx]
                            val rEnd = rawEnds[rIdx]
                            val lCenter = (starts[lIdx] + rawEnds[lIdx]) * 0.5f
                            hitBoxes += PairHitGeometry(
                                pairIndex = slot.pairIndex,
                                leftCp = slot.leftCp,
                                rightCp = slot.rightCp,
                                seamX = seamX,
                                rightStartX = minOf(seamX, rStart),
                                rightEndX = maxOf(rEnd, rStart + 24f),
                                leftCenterX = lCenter
                            )
                        }
                        gestureRefs.pairs = hitBoxes

                        // Draw glyphs
                        for (i in shapedLine.indices) {
                            val sg = shapedLine[i]
                            val g = sg.glyph ?: continue
                            val cached = vm.pathCache.get(g.id, vm.revision, g, project)
                            val glyphColor = when {
                                activeSlot != null && i == activeSlot.rightIndex -> accent
                                activeSlot != null && i == activeSlot.leftIndex -> ink
                                else -> ink.copy(alpha = 0.52f)
                            }
                            withTransform({
                                translate(
                                    left = starts[i] + (sg.xOffset * scale).toFloat(),
                                    top = baselineY - (sg.yOffset * scale).toFloat()
                                )
                                scale(scale, -scale, Offset.Zero)
                            }) {
                                drawPath(cached.path, color = glyphColor)
                            }
                        }
                    }
                }

                if (activePair != null) {
                    val valueColor = when {
                        displayedValue < -0.05 -> NEG_KERN_COLOR
                        displayedValue > 0.05 -> POS_KERN_COLOR
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isDragging) accent else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = formatKernNumber(displayedValue),
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = if (isDragging) MaterialTheme.colorScheme.onPrimary else valueColor,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }

                    Text(
                        text = if (isDragging) "Release to lock" else "Tap seam · drag right glyph",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                    )
                }
            }
        }
    }

    val controlsPanel: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Active pair readout + Rule type badge + Class/Exception toggle
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = activePair?.let {
                                    "${formatCodePointBadge(it.leftCp)}  ${formatCodePointBadge(it.rightCp)}"
                                } ?: "No pair selected",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val badgeText = when {
                                activeMatch == null -> "NONE"
                                activeMatch.isClassRule -> {
                                    val l = formatRuleSide(activeMatch.leftTokens)
                                    val r = formatRuleSide(activeMatch.rightTokens)
                                    "CLASS · $l + $r"
                                }
                                else -> "EXCEPTION"
                            }
                            val badgeBg = when {
                                activeMatch == null -> MaterialTheme.colorScheme.surfaceContainerHighest
                                activeMatch.isClassRule -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.primaryContainer
                            }
                            val badgeFg = when {
                                activeMatch == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                activeMatch.isClassRule -> MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            }
                            StudioToneBadge(
                                text = badgeText,
                                containerColor = badgeBg,
                                contentColor = badgeFg
                            )
                        }
                    }

                    StudioSegmentedGroup(
                        options = listOf("Class", "Exception"),
                        selectedIndex = editMode,
                        onSelect = { editMode = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    )

                    if (editMode == 0 && activeMatch?.isClassRule != true) {
                        Text(
                            text = "No class rule matches this pair — edits create a pair exception.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (editMode == 1 && activeMatch?.isClassRule == true) {
                        Text(
                            text = "Saving creates a single-pair exception overriding the class rule.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Snap step selector + Kern Canvas button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Snap",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SNAP_STEPS.forEach { step ->
                            val selected = snapStep == step
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .widthIn(min = 48.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { snapStep = step }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Text(
                                        "$step",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { onOpenFullKernCanvas(activeMatch?.ruleId) },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = StudioIcons.AutoSpace,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Kern Canvas", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // 48dp touch-target nudge buttons
            val canNudge = activePair != null
            val nudgeBy: (Double) -> Unit = { delta ->
                activePair?.let { pair ->
                    val useExc = editMode == 1 || activeMatch?.isClassRule != true
                    applyKernValue(pair.leftCp, pair.rightCp, pair.kernValue + delta, useExc)
                }
            }
            val resetZero: () -> Unit = {
                activePair?.let { pair ->
                    val useExc = editMode == 1 || activeMatch?.isClassRule != true
                    applyKernValue(pair.leftCp, pair.rightCp, 0.0, useExc)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                NudgeKey("-50", enabled = canNudge, modifier = Modifier.weight(1f)) { nudgeBy(-50.0) }
                NudgeKey("-10", enabled = canNudge, modifier = Modifier.weight(1f)) { nudgeBy(-10.0) }
                NudgeKey("-1", enabled = canNudge, modifier = Modifier.weight(1f)) { nudgeBy(-1.0) }
                NudgeKey("0", enabled = canNudge, accent = true, modifier = Modifier.weight(0.85f), onClick = resetZero)
                NudgeKey("+1", enabled = canNudge, modifier = Modifier.weight(1f)) { nudgeBy(1.0) }
                NudgeKey("+10", enabled = canNudge, modifier = Modifier.weight(1f)) { nudgeBy(10.0) }
                NudgeKey("+50", enabled = canNudge, modifier = Modifier.weight(1f)) { nudgeBy(50.0) }
            }

            // Custom strip text input + drawn-glyph tap strip (supports PUA and any Unicode range)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = stripText,
                            onValueChange = { stripText = it.replace("\n", "") },
                            placeholder = { Text("Custom pair or word…", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val cps = stripText.codePoints().toArray()
                                    if (cps.isNotEmpty()) stripText = String(cps, 0, cps.size - 1)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(StudioIcons.Backspace, contentDescription = "Backspace", modifier = Modifier.size(20.dp))
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { stripText = "" }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    if (drawnGlyphs.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(drawnGlyphs, key = { it.id }) { glyph ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { stripText += glyph.displayChar }
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(4.dp)) {
                                        GlyphThumbnail(
                                            glyph = glyph,
                                            revision = vm.revision,
                                            pathCache = vm.pathCache,
                                            upm = font.upm,
                                            ascent = font.ascent,
                                            descent = font.descent,
                                            project = project,
                                            modifier = Modifier.size(30.dp)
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

    if (isLandscape) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1.15f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presetRow()
                canvasCard(Modifier.fillMaxWidth().weight(1f))
            }
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp)
            ) {
                controlsPanel(Modifier.fillMaxWidth())
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            presetRow()
            canvasCard(Modifier.fillMaxWidth().height(190.dp))
            controlsPanel(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun NudgeKey(
    label: String,
    enabled: Boolean,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
        accent -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        accent -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        tonalElevation = if (enabled) 1.dp else 0.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1
            )
        }
    }
}
