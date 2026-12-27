package com.glyphrstudio.mobile.feature.glyphs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.core.batch.BatchGlyphOps
import com.glyphrstudio.mobile.core.batch.BatchMetricsMode
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlin.math.abs
import kotlin.math.roundToInt

private val DialogShape = RoundedCornerShape(28.dp)

@Composable
fun BatchTransformDialog(
    count: Int,
    onDismiss: () -> Unit,
    onApply: (
        scaleX: Double,
        scaleY: Double,
        keepStroke: Boolean,
        slantDeg: Double,
        shiftX: Double,
        shiftY: Double
    ) -> Unit
) {
    var scaleXText by remember { mutableStateOf("100") }
    var scaleYText by remember { mutableStateOf("100") }
    var linkXY by remember { mutableStateOf(true) }
    var keepStroke by remember { mutableStateOf(false) }
    var slantDeg by remember { mutableFloatStateOf(0f) }
    var slantText by remember { mutableStateOf("0") }
    var shiftXText by remember { mutableStateOf("0") }
    var shiftYText by remember { mutableStateOf("0") }

    val parsedScaleX = scaleXText.trim().toDoubleOrNull()
    val parsedScaleY = scaleYText.trim().toDoubleOrNull()
    val parsedSlant = slantText.trim().toDoubleOrNull()
    val parsedShiftX = shiftXText.trim().toDoubleOrNull()
    val parsedShiftY = shiftYText.trim().toDoubleOrNull()
    val isValid = count > 0 &&
        parsedScaleX != null && parsedScaleX.isFinite() && parsedScaleX in 5.0..1000.0 &&
        parsedScaleY != null && parsedScaleY.isFinite() && parsedScaleY in 5.0..1000.0 &&
        parsedSlant != null && parsedSlant.isFinite() && parsedSlant in -30.0..30.0 &&
        parsedShiftX != null && parsedShiftX.isFinite() &&
        parsedShiftY != null && parsedShiftY.isFinite()

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = {
            Text(
                text = "Transform $count glyph${if (count == 1) "" else "s"}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = scaleXText,
                        onValueChange = { next ->
                            scaleXText = next
                            if (linkXY) scaleYText = next
                        },
                        label = { Text("Scale X (%)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = scaleYText,
                        onValueChange = { next ->
                            scaleYText = next
                            if (linkXY) scaleXText = next
                        },
                        label = { Text("Scale Y (%)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                BatchSwitchRow(
                    title = "Link X / Y scale",
                    subtitle = "Keep horizontal and vertical scaling proportional",
                    checked = linkXY,
                    onCheckedChange = { enabled ->
                        linkXY = enabled
                        if (enabled) scaleYText = scaleXText
                    }
                )

                BatchSwitchRow(
                    title = "Keep stroke width",
                    subtitle = "Preserve apparent stroke thickness while scaling",
                    checked = keepStroke,
                    onCheckedChange = { keepStroke = it }
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Slant (°)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedTextField(
                            value = slantText,
                            onValueChange = { raw ->
                                slantText = raw
                                raw.trim().toFloatOrNull()?.let { v ->
                                    slantDeg = v.coerceIn(-30f, 30f)
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(88.dp)
                        )
                    }
                    Slider(
                        value = slantDeg,
                        onValueChange = { v ->
                            slantDeg = v
                            slantText = formatCompactNumber((v * 2f).roundToInt() / 2.0)
                        },
                        valueRange = -30f..30f
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = shiftXText,
                        onValueChange = { shiftXText = it },
                        label = { Text("Shift X") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = shiftYText,
                        onValueChange = { shiftYText = it },
                        label = { Text("Shift Y") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val sx = (parsedScaleX ?: 100.0).coerceIn(5.0, 1000.0) / 100.0
                    val sy = (parsedScaleY ?: 100.0).coerceIn(5.0, 1000.0) / 100.0
                    val sl = (parsedSlant ?: 0.0).coerceIn(-30.0, 30.0)
                    val dx = (parsedShiftX ?: 0.0).coerceIn(-10000.0, 10000.0)
                    val dy = (parsedShiftY ?: 0.0).coerceIn(-10000.0, 10000.0)
                    onApply(sx, sy, keepStroke, sl, dx, dy)
                },
                shape = RoundedCornerShape(50)
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        scaleXText = "100"
                        scaleYText = "100"
                        slantDeg = 0f
                        slantText = "0"
                        shiftXText = "0"
                        shiftYText = "0"
                    }
                ) {
                    Text("Reset")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun BatchOutlineDialog(
    count: Int,
    onDismiss: () -> Unit,
    onApply: (
        removeOverlap: Boolean,
        addExtrema: Boolean,
        fixWinding: Boolean,
        roundInteger: Boolean
    ) -> Unit
) {
    var removeOverlap by remember { mutableStateOf(false) }
    var addExtrema by remember { mutableStateOf(false) }
    var fixWinding by remember { mutableStateOf(true) }
    var roundInteger by remember { mutableStateOf(false) }

    val anySelected = removeOverlap || addExtrema || fixWinding || roundInteger

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = {
            Text(
                text = "Outline cleanup ($count)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BatchSwitchRow(
                    title = "Remove overlap",
                    subtitle = "Merge overlapping paths into clean outlines",
                    checked = removeOverlap,
                    onCheckedChange = { removeOverlap = it }
                )
                BatchSwitchRow(
                    title = "Add extrema",
                    subtitle = "Insert nodes at curve extrema points",
                    checked = addExtrema,
                    onCheckedChange = { addExtrema = it }
                )
                BatchSwitchRow(
                    title = "Fix winding",
                    subtitle = "Normalize outer contours CCW and holes CW",
                    checked = fixWinding,
                    onCheckedChange = { fixWinding = it }
                )
                BatchSwitchRow(
                    title = "Round to integer",
                    subtitle = "Snap points and handles to whole font units",
                    checked = roundInteger,
                    onCheckedChange = { roundInteger = it }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = count > 0 && anySelected,
                onClick = { onApply(removeOverlap, addExtrema, fixWinding, roundInteger) },
                shape = RoundedCornerShape(50)
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private val MetricsModeLabels = listOf(
    BatchMetricsMode.SET_LSB to "Set LSB",
    BatchMetricsMode.SHIFT_LSB to "Shift LSB",
    BatchMetricsMode.SET_RSB to "Set RSB",
    BatchMetricsMode.SHIFT_RSB to "Shift RSB",
    BatchMetricsMode.SET_ADVANCE to "Set Adv",
    BatchMetricsMode.SHIFT_ADVANCE to "Shift Adv",
    BatchMetricsMode.AUTO_SPACE to "Auto-Space"
)

@Composable
fun BatchMetricsDialog(
    count: Int,
    onDismiss: () -> Unit,
    onApply: (mode: BatchMetricsMode, value: Double) -> Unit
) {
    var mode by remember { mutableStateOf(BatchMetricsMode.AUTO_SPACE) }
    var valueText by remember { mutableStateOf("40") }

    val isAutoSpace = mode == BatchMetricsMode.AUTO_SPACE
    val parsedValue = valueText.trim().toDoubleOrNull()
    val isValid = count > 0 && (isAutoSpace || (parsedValue != null && parsedValue.isFinite()))

    val presets = when (mode) {
        BatchMetricsMode.SET_LSB, BatchMetricsMode.SET_RSB -> listOf(0, 20, 40, 60, 80)
        BatchMetricsMode.SHIFT_LSB, BatchMetricsMode.SHIFT_RSB, BatchMetricsMode.SHIFT_ADVANCE ->
            listOf(-20, -10, 10, 20)
        BatchMetricsMode.SET_ADVANCE -> listOf(400, 500, 600, 700, 1000)
        BatchMetricsMode.AUTO_SPACE -> emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = {
            Text(
                text = "Batch metrics ($count)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Clean 2-column chip layout + full-width Auto-Space chip
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (pair in MetricsModeLabels.take(6).chunked(2)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pair.forEach { (m, label) ->
                                ModeSelectPill(
                                    label = label,
                                    selected = mode == m,
                                    onClick = {
                                        val prevAuto = mode == BatchMetricsMode.AUTO_SPACE
                                        mode = m
                                        if (prevAuto || valueText.isBlank()) {
                                            valueText = when (m) {
                                                BatchMetricsMode.SET_LSB, BatchMetricsMode.SET_RSB -> "40"
                                                BatchMetricsMode.SET_ADVANCE -> "500"
                                                else -> "0"
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    ModeSelectPill(
                        label = "Auto-Space",
                        selected = isAutoSpace,
                        onClick = { mode = BatchMetricsMode.AUTO_SPACE },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (isAutoSpace) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Computes balanced optical sidebearings for each drawn glyph and updates any linked glyphs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = valueText,
                        onValueChange = { valueText = it },
                        label = {
                            Text(
                                when (mode) {
                                    BatchMetricsMode.SET_LSB -> "Target LSB (units)"
                                    BatchMetricsMode.SHIFT_LSB -> "Shift LSB Δ (units)"
                                    BatchMetricsMode.SET_RSB -> "Target RSB (units)"
                                    BatchMetricsMode.SHIFT_RSB -> "Shift RSB Δ (units)"
                                    BatchMetricsMode.SET_ADVANCE -> "Target Advance (units)"
                                    BatchMetricsMode.SHIFT_ADVANCE -> "Shift Advance Δ (units)"
                                    BatchMetricsMode.AUTO_SPACE -> ""
                                }
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (presets.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val isShift = mode == BatchMetricsMode.SHIFT_LSB ||
                                mode == BatchMetricsMode.SHIFT_RSB ||
                                mode == BatchMetricsMode.SHIFT_ADVANCE
                            presets.forEach { preset ->
                                val label = if (isShift && preset > 0) "+$preset" else "$preset"
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { valueText = preset.toString() }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "Cascades updates to glyphs linked via LSB/RSB expressions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val v = if (isAutoSpace) 0.0 else (parsedValue ?: 0.0).coerceIn(-32768.0, 65535.0)
                    onApply(mode, v)
                },
                shape = RoundedCornerShape(50)
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private enum class CompositePickerTarget {
    SINGLE_TARGET,
    SINGLE_BASE,
    SINGLE_MARK,
    BATCH_BASE,
    BATCH_MARK
}

private data class ParsedRecipeResult(
    val targets: List<Triple<String, String, String>>,
    val errors: List<String>
)

@Composable
fun BatchCompositeDialog(
    project: GlyphrProject,
    selectedIds: Set<String>,
    pathCache: GlyphPathCache,
    revision: Long,
    onDismiss: () -> Unit,
    onGenerate: (targets: List<Triple<String, String, String>>, preferredAnchor: String?) -> Unit
) {
    val allItems = remember(revision) {
        buildList {
            addAll(project.glyphs.values.sortedBy { it.codePoint ?: Int.MAX_VALUE })
            addAll(project.components.values.sortedBy { it.id })
            addAll(project.positionalAlternatives.values.sortedBy { it.id })
            addAll(project.contextualAlternatives.values.sortedBy { it.id })
            addAll(project.ligatures.values.sortedBy { it.id })
        }
    }
    val drawnItems = remember(allItems) { allItems.filter { it.shapes.isNotEmpty() } }
    val drawnMarkFirst = remember(drawnItems, revision) {
        drawnItems.sortedByDescending { item ->
            val ancs = project.neography.anchors[item.id].orEmpty()
            ancs.any { it.resolvedKind == "mark" || it.name.startsWith("_") }
        }
    }

    val defaultTarget = remember(selectedIds) {
        selectedIds.firstOrNull() ?: "glyph-0xE000"
    }
    val defaultBase = remember(selectedIds, drawnItems, defaultTarget) {
        selectedIds.firstOrNull { id -> id != defaultTarget && project.getItem(id)?.shapes?.isNotEmpty() == true }
            ?: drawnItems.firstOrNull { it.id != defaultTarget }?.id
            ?: drawnItems.firstOrNull()?.id
            ?: ""
    }
    val defaultMark = remember(drawnMarkFirst, defaultBase) {
        drawnMarkFirst.firstOrNull { it.id != defaultBase }?.id
            ?: drawnMarkFirst.firstOrNull()?.id
            ?: ""
    }

    var modeIdx by remember { mutableIntStateOf(if (selectedIds.size > 1) 1 else 0) }
    var targetId by remember { mutableStateOf(defaultTarget) }
    var baseId by remember { mutableStateOf(defaultBase) }
    var markId by remember { mutableStateOf(defaultMark) }
    var batchBaseId by remember { mutableStateOf(defaultBase) }
    var batchMarkId by remember { mutableStateOf(defaultMark) }
    var preferredAnchor by remember { mutableStateOf<String?>(null) }
    var replaceExisting by remember { mutableStateOf(false) }
    var recipeText by remember {
        val initial = if (selectedIds.size > 1 && defaultBase.isNotEmpty() && defaultMark.isNotEmpty()) {
            val baseTok = formatRecipeToken(defaultBase, project)
            val markTok = formatRecipeToken(defaultMark, project)
            selectedIds.joinToString("\n") { tid ->
                "${formatRecipeToken(tid, project)}=$baseTok+$markTok"
            }
        } else ""
        mutableStateOf(initial)
    }
    var activePicker by remember { mutableStateOf<CompositePickerTarget?>(null) }

    val availableAnchors = remember(baseId, markId, batchBaseId, batchMarkId, modeIdx, revision) {
        val names = linkedSetOf("top", "bottom")
        val relevantIds = if (modeIdx == 0) listOf(baseId, markId) else listOf(batchBaseId, batchMarkId)
        for (id in relevantIds) {
            if (id.isBlank()) continue
            project.neography.anchors[id].orEmpty().forEach { anc ->
                val clean = anc.name.removePrefix("_").trim()
                if (clean.isNotEmpty()) names.add(clean)
            }
        }
        names.toList()
    }

    val singleMatch = remember(baseId, markId, preferredAnchor, revision) {
        if (baseId.isNotBlank() && markId.isNotBlank()) {
            BatchGlyphOps.findMatchingAnchorPair(baseId, markId, project, preferredAnchor)
        } else null
    }
    val singleTargetHasOutlines = remember(targetId, revision) {
        project.getItem(targetId)?.shapes?.isNotEmpty() == true
    }

    val parsedBatch = remember(recipeText, batchMarkId, revision) {
        parseBatchRecipes(recipeText, batchMarkId, project)
    }
    val batchExistingCount = remember(parsedBatch.targets, revision) {
        parsedBatch.targets.count { (tid, _, _) ->
            project.getItem(tid)?.shapes?.isNotEmpty() == true
        }
    }
    val effectiveTargets = remember(
        modeIdx,
        targetId,
        baseId,
        markId,
        parsedBatch.targets,
        replaceExisting,
        revision
    ) {
        if (modeIdx == 0) {
            if (targetId.isBlank() || baseId.isBlank() || markId.isBlank()) emptyList()
            else if (singleTargetHasOutlines && !replaceExisting) emptyList()
            else listOf(Triple(targetId, baseId, markId))
        } else {
            if (replaceExisting) parsedBatch.targets
            else parsedBatch.targets.filter { (tid, _, _) ->
                project.getItem(tid)?.shapes?.isEmpty() != false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = {
            Text(
                text = "Generate composites",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioSegmentedGroup(
                    options = listOf("Single", "Batch"),
                    selectedIndex = modeIdx,
                    onSelect = { modeIdx = it },
                    modifier = Modifier.fillMaxWidth()
                )

                if (modeIdx == 0) {
                    GlyphSlotPickerRow(
                        label = "Target",
                        itemId = targetId,
                        placeholder = "Select target slot",
                        project = project,
                        pathCache = pathCache,
                        revision = revision,
                        onClick = { activePicker = CompositePickerTarget.SINGLE_TARGET }
                    )
                    GlyphSlotPickerRow(
                        label = "Base",
                        itemId = baseId,
                        placeholder = "Select base glyph",
                        project = project,
                        pathCache = pathCache,
                        revision = revision,
                        onClick = { activePicker = CompositePickerTarget.SINGLE_BASE }
                    )
                    GlyphSlotPickerRow(
                        label = "Mark",
                        itemId = markId,
                        placeholder = "Select mark glyph",
                        project = project,
                        pathCache = pathCache,
                        revision = revision,
                        onClick = { activePicker = CompositePickerTarget.SINGLE_MARK }
                    )

                    AnchorSelectorRow(
                        anchors = availableAnchors,
                        selected = preferredAnchor,
                        onSelect = { preferredAnchor = it }
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (singleMatch != null) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (singleMatch != null) {
                                val (baseAnc, markAnc) = singleMatch
                                val dx = (baseAnc.x - markAnc.x).roundToInt()
                                val dy = (baseAnc.y - markAnc.y).roundToInt()
                                Text(
                                    text = "Anchor match: ${baseAnc.name} ↔ ${markAnc.name}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Mark offset (Δx $dx, Δy $dy)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            } else {
                                Text(
                                    text = "No matching anchor pair found for this base & mark.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (singleTargetHasOutlines) {
                        ReplaceExistingRow(
                            count = 1,
                            checked = replaceExisting,
                            onCheckedChange = { replaceExisting = it }
                        )
                    }
                } else {
                    GlyphSlotPickerRow(
                        label = "Default base",
                        itemId = batchBaseId,
                        placeholder = "Select base glyph",
                        project = project,
                        pathCache = pathCache,
                        revision = revision,
                        onClick = { activePicker = CompositePickerTarget.BATCH_BASE }
                    )
                    GlyphSlotPickerRow(
                        label = "Default mark",
                        itemId = batchMarkId,
                        placeholder = "Select mark glyph",
                        project = project,
                        pathCache = pathCache,
                        revision = revision,
                        onClick = { activePicker = CompositePickerTarget.BATCH_MARK }
                    )

                    AnchorSelectorRow(
                        anchors = availableAnchors,
                        selected = preferredAnchor,
                        onSelect = { preferredAnchor = it }
                    )

                    if (selectedIds.isNotEmpty() && batchBaseId.isNotBlank() && batchMarkId.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                val baseTok = formatRecipeToken(batchBaseId, project)
                                val markTok = formatRecipeToken(batchMarkId, project)
                                recipeText = selectedIds.joinToString("\n") { tid ->
                                    "${formatRecipeToken(tid, project)}=$baseTok+$markTok"
                                }
                            },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = StudioIcons.Component,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Fill ${selectedIds.size} selected target${if (selectedIds.size == 1) "" else "s"}")
                        }
                    }

                    OutlinedTextField(
                        value = recipeText,
                        onValueChange = { recipeText = it },
                        label = { Text("Recipes (one per line)") },
                        placeholder = { Text("0xC0=A+grave\n0xE010=0xE000+0xE001") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    val skipCount = if (replaceExisting) 0 else batchExistingCount
                    val statusSummary = buildString {
                        append("${effectiveTargets.size} ready")
                        if (skipCount > 0) append(" · $skipCount existing skipped")
                        if (parsedBatch.errors.isNotEmpty()) append(" · ${parsedBatch.errors.size} invalid")
                    }
                    Text(
                        text = statusSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (parsedBatch.errors.isNotEmpty()) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (parsedBatch.errors.isNotEmpty()) {
                        Text(
                            text = parsedBatch.errors.take(2).joinToString("\n"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (batchExistingCount > 0) {
                        ReplaceExistingRow(
                            count = batchExistingCount,
                            checked = replaceExisting,
                            onCheckedChange = { replaceExisting = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = effectiveTargets.isNotEmpty(),
                onClick = { onGenerate(effectiveTargets, preferredAnchor) },
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    if (effectiveTargets.size <= 1) "Generate"
                    else "Generate (${effectiveTargets.size})"
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    val pickerTarget = activePicker
    if (pickerTarget != null) {
        val allowEmpty = pickerTarget == CompositePickerTarget.SINGLE_TARGET
        val isMark = pickerTarget == CompositePickerTarget.SINGLE_MARK ||
            pickerTarget == CompositePickerTarget.BATCH_MARK
        val itemsList = when {
            allowEmpty -> buildList {
                selectedIds.forEach { id ->
                    add(
                        project.getItem(id) ?: GlyphData(
                            id = id,
                            advanceWidth = project.settings.font.resolvedDefaultAdvanceWidth()
                        )
                    )
                }
                val existingSet = selectedIds.toMutableSet()
                allItems.forEach { item ->
                    if (existingSet.add(item.id)) add(item)
                }
            }
            isMark -> drawnMarkFirst
            else -> drawnItems
        }
        val currentSelection = when (pickerTarget) {
            CompositePickerTarget.SINGLE_TARGET -> targetId
            CompositePickerTarget.SINGLE_BASE -> baseId
            CompositePickerTarget.SINGLE_MARK -> markId
            CompositePickerTarget.BATCH_BASE -> batchBaseId
            CompositePickerTarget.BATCH_MARK -> batchMarkId
        }
        val pickerTitle = when (pickerTarget) {
            CompositePickerTarget.SINGLE_TARGET -> "Choose target slot"
            CompositePickerTarget.SINGLE_BASE, CompositePickerTarget.BATCH_BASE -> "Choose base glyph"
            CompositePickerTarget.SINGLE_MARK, CompositePickerTarget.BATCH_MARK -> "Choose mark glyph"
        }
        CompositeGlyphPickerDialog(
            title = pickerTitle,
            items = itemsList,
            selectedId = currentSelection,
            allowCustomCodePoint = allowEmpty,
            highlightMarks = isMark,
            project = project,
            pathCache = pathCache,
            revision = revision,
            onPick = { pickedId ->
                when (pickerTarget) {
                    CompositePickerTarget.SINGLE_TARGET -> targetId = pickedId
                    CompositePickerTarget.SINGLE_BASE -> baseId = pickedId
                    CompositePickerTarget.SINGLE_MARK -> markId = pickedId
                    CompositePickerTarget.BATCH_BASE -> batchBaseId = pickedId
                    CompositePickerTarget.BATCH_MARK -> batchMarkId = pickedId
                }
                activePicker = null
            },
            onDismiss = { activePicker = null }
        )
    }
}

@Composable
private fun BatchSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun ModeSelectPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReplaceExistingRow(
    count: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = if (checked) 0.55f else 0.35f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = onCheckedChange)
            Text(
                text = "Replace existing outlines ($count)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun AnchorSelectorRow(
    anchors: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = "Anchor",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PillActionChip(
                label = "Auto",
                selected = selected == null,
                onClick = { onSelect(null) }
            )
            anchors.forEach { ancName ->
                PillActionChip(
                    label = ancName,
                    selected = selected.equals(ancName, ignoreCase = true),
                    onClick = { onSelect(ancName) }
                )
            }
        }
    }
}

@Composable
private fun GlyphSlotPickerRow(
    label: String,
    itemId: String,
    placeholder: String,
    project: GlyphrProject,
    pathCache: GlyphPathCache,
    revision: Long,
    onClick: () -> Unit
) {
    val item = remember(itemId, revision) { project.getItem(itemId) }
    val font = project.settings.font
    val display = formatItemDisplayLabel(itemId, item)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                if (item != null && item.shapes.isNotEmpty()) {
                    GlyphThumbnail(
                        glyph = item,
                        revision = revision,
                        pathCache = pathCache,
                        tint = MaterialTheme.colorScheme.onSurface,
                        upm = font.upm,
                        ascent = font.ascent,
                        descent = font.descent,
                        project = project,
                        modifier = Modifier.size(30.dp)
                    )
                } else {
                    Text(
                        text = if (itemId.isBlank()) "—" else "∅",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (itemId.isBlank()) placeholder else display,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (itemId.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Pick",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun CompositeGlyphPickerDialog(
    title: String,
    items: List<GlyphData>,
    selectedId: String,
    allowCustomCodePoint: Boolean,
    highlightMarks: Boolean,
    project: GlyphrProject,
    pathCache: GlyphPathCache,
    revision: Long,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val font = project.settings.font

    val filtered = remember(items, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) items
        else items.filter { g ->
            val label = formatItemDisplayLabel(g.id, g).lowercase()
            g.id.lowercase().contains(q) ||
                g.name.lowercase().contains(q) ||
                g.hexLabel.lowercase().contains(q) ||
                g.displayChar.lowercase().contains(q) ||
                label.contains(q)
        }
    }

    val customSlotId = remember(query, allowCustomCodePoint, revision) {
        if (!allowCustomCodePoint) null
        else resolveGlyphToken(query, project, allowEmptySlot = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(if (allowCustomCodePoint) "Search or U+00C0…" else "Search glyph or U+E000…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                )

                if (customSlotId != null && items.none { it.id == customSlotId }) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(customSlotId) }
                    ) {
                        Text(
                            text = "Use slot ${formatItemDisplayLabel(customSlotId, project.getItem(customSlotId))}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                if (filtered.isEmpty()) {
                    Text(
                        text = if (allowCustomCodePoint) "No matching glyph. Enter a code point like 0xC0 or U+E010."
                        else "No drawn glyphs match.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 62.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            val isSelected = item.id == selectedId
                            val isMarkItem = highlightMarks &&
                                project.neography.anchors[item.id].orEmpty().any {
                                    it.resolvedKind == "mark" || it.name.startsWith("_")
                                }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                                border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPick(item.id) }
                            ) {
                                Box(modifier = Modifier.padding(4.dp)) {
                                    if (isMarkItem) {
                                        StudioToneBadge(
                                            text = "M",
                                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.align(Alignment.TopEnd)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(32.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (item.shapes.isNotEmpty()) {
                                                GlyphThumbnail(
                                                    glyph = item,
                                                    revision = revision,
                                                    pathCache = pathCache,
                                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                                    else MaterialTheme.colorScheme.onSurface,
                                                    upm = font.upm,
                                                    ascent = font.ascent,
                                                    descent = font.descent,
                                                    project = project,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            } else {
                                                Text(
                                                    text = "∅",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                        }
                                        Text(
                                            text = shortSlotLabel(item.id, item),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

private fun formatCompactNumber(value: Double): String {
    val r = (value * 10.0).roundToInt() / 10.0
    return if (abs(r - r.roundToInt().toDouble()) < 1e-6) {
        r.roundToInt().toString()
    } else {
        r.toString()
    }
}

private fun shortSlotLabel(id: String, item: GlyphData?): String {
    val cp = item?.codePoint ?: if (id.startsWith("glyph-")) {
        parseCodePointToken(id.removePrefix("glyph-"))
    } else null
    return when {
        cp != null && cp in 0x21..0x7E -> String(Character.toChars(cp))
        cp != null -> cp.toString(16).uppercase().padStart(4, '0')
        !item?.name.isNullOrBlank() -> item!!.name.take(6)
        else -> id.removePrefix("glyph-").take(6)
    }
}

private fun formatItemDisplayLabel(id: String, item: GlyphData?): String {
    val cp = item?.codePoint ?: if (id.startsWith("glyph-")) {
        parseCodePointToken(id.removePrefix("glyph-"))
    } else null
    val hex = if (cp != null) "U+${cp.toString(16).uppercase().padStart(4, '0')}" else id
    val name = item?.name.orEmpty().trim()
    val ch = if (cp != null && cp in 0x21..0x7E) String(Character.toChars(cp)) else ""
    return when {
        ch.isNotEmpty() && name.isNotEmpty() -> "$ch · $name ($hex)"
        ch.isNotEmpty() -> "$ch ($hex)"
        name.isNotEmpty() -> "$name ($hex)"
        else -> hex
    }
}

private fun formatRecipeToken(id: String, project: GlyphrProject): String {
    val item = project.getItem(id)
    val cp = item?.codePoint ?: if (id.startsWith("glyph-")) {
        parseCodePointToken(id.removePrefix("glyph-"))
    } else null
    return when {
        cp != null && cp in 0x21..0x7E -> String(Character.toChars(cp))
        cp != null -> "0x${cp.toString(16).uppercase().padStart(4, '0')}"
        else -> id
    }
}

private fun resolveGlyphToken(
    raw: String,
    project: GlyphrProject,
    allowEmptySlot: Boolean
): String? {
    val token = raw.trim()
    if (token.isEmpty()) return null
    if (project.getItem(token) != null) return token

    val stripped = token.removePrefix("glyph-")
    parseCodePointToken(stripped)?.let { cp ->
        if (cp in 0..0x10FFFF) {
            val cid = canonicalGlyphId(cp)
            if (allowEmptySlot || project.getItem(cid) != null) return cid
        }
    }

    val byName = project.glyphs.values.firstOrNull { it.name.equals(token, ignoreCase = true) }
        ?: project.components.values.firstOrNull { it.name.equals(token, ignoreCase = true) }
        ?: project.ligatures.values.firstOrNull { it.name.equals(token, ignoreCase = true) }
        ?: project.positionalAlternatives.values.firstOrNull { it.name.equals(token, ignoreCase = true) }
        ?: project.contextualAlternatives.values.firstOrNull { it.name.equals(token, ignoreCase = true) }
    if (byName != null) return byName.id

    if (token.codePointCount(0, token.length) == 1) {
        val cp = token.codePointAt(0)
        val cid = canonicalGlyphId(cp)
        if (allowEmptySlot || project.getItem(cid) != null) return cid
    }
    return null
}

private fun parseBatchRecipes(
    raw: String,
    defaultMarkId: String,
    project: GlyphrProject
): ParsedRecipeResult {
    val targets = mutableListOf<Triple<String, String, String>>()
    val errors = mutableListOf<String>()
    raw.lineSequence().forEachIndexed { idx, line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEachIndexed
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx <= 0 || eqIdx == trimmed.lastIndex) {
            errors.add("Line ${idx + 1}: use target=base+mark")
            return@forEachIndexed
        }
        val targetTok = trimmed.substring(0, eqIdx).trim()
        val rhs = trimmed.substring(eqIdx + 1).trim()
        val plusParts = rhs.split('+').map { it.trim() }.filter { it.isNotEmpty() }
        if (plusParts.size !in 1..2) {
            errors.add("Line ${idx + 1}: expected base+mark")
            return@forEachIndexed
        }
        val targetId = resolveGlyphToken(targetTok, project, allowEmptySlot = true)
        val baseId = resolveGlyphToken(plusParts[0], project, allowEmptySlot = false)
        val markId = if (plusParts.size == 2) {
            resolveGlyphToken(plusParts[1], project, allowEmptySlot = false)
        } else {
            defaultMarkId.takeIf { it.isNotBlank() && project.getItem(it) != null }
        }
        when {
            targetId == null -> errors.add("Line ${idx + 1}: unknown target '$targetTok'")
            baseId == null -> errors.add("Line ${idx + 1}: unknown base '${plusParts[0]}'")
            markId == null -> errors.add("Line ${idx + 1}: missing or unknown mark")
            else -> targets.add(Triple(targetId, baseId, markId))
        }
    }
    return ParsedRecipeResult(targets = targets, errors = errors)
}
