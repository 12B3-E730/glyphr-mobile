package com.glyphrstudio.mobile.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.FontAxisData
import com.glyphrstudio.mobile.core.model.FontMasterData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphLayerData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.snapshot.ProjectDiff
import com.glyphrstudio.mobile.core.snapshot.SnapshotDiff
import com.glyphrstudio.mobile.core.variable.defaultMasterId
import com.glyphrstudio.mobile.core.variable.interpolateGlyph
import com.glyphrstudio.mobile.data.SnapshotInfo
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val CURATED_SWATCHES = listOf(
    "#111827",
    "#DC2626",
    "#EA580C",
    "#D97706",
    "#059669",
    "#0D9488",
    "#2563EB",
    "#4F46E5",
    "#7C3AED",
    "#E11D48",
    "#CA8A04",
    "#FFFFFF"
)

private data class AxisPreset(
    val tag: String,
    val name: String,
    val min: Double,
    val default: Double,
    val max: Double
)

private val AXIS_PRESETS = listOf(
    AxisPreset("wght", "Weight", 100.0, 400.0, 900.0),
    AxisPreset("wdth", "Width", 75.0, 100.0, 125.0),
    AxisPreset("opsz", "Optical Size", 6.0, 14.0, 144.0),
    AxisPreset("slnt", "Slant", -12.0, 0.0, 12.0)
)

internal fun normalizePaletteHex(raw: String): String? {
    val cleaned = raw.trim().removePrefix("#").uppercase()
    return when (cleaned.length) {
        3 -> if (cleaned.all { it.isHexDigit() }) {
            "#" + buildString {
                cleaned.forEach { append(it); append(it) }
            }
        } else null
        6 -> if (cleaned.all { it.isHexDigit() }) "#$cleaned" else null
        8 -> if (cleaned.all { it.isHexDigit() }) "#$cleaned" else null
        else -> null
    }
}

internal fun parsePaletteHexColor(raw: String): Color? {
    val norm = normalizePaletteHex(raw) ?: return null
    val hex = norm.removePrefix("#")
    return runCatching {
        val value = hex.toLong(16)
        when (hex.length) {
            6 -> Color(0xFF000000L or value)
            8 -> Color(value)
            else -> null
        }
    }.getOrNull()
}

private fun Char.isHexDigit(): Boolean =
    this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

private fun formatAxisValue(v: Double): String =
    if (abs(v - v.roundToInt()) < 1e-4) v.roundToInt().toString()
    else String.format(Locale.US, "%.1f", v)

private fun formatSnapshotSizeKb(bytes: Long): String {
    val kb = bytes / 1024.0
    return if (kb < 10.0) String.format(Locale.US, "%.1f KB", kb) else "${kb.roundToInt()} KB"
}

private fun remapShapesAfterPaletteDelete(
    shapes: List<GlyphShapeData>,
    deletedIdx: Int
): List<GlyphShapeData> = shapes.map { s ->
    when (s) {
        is PathData -> {
            val ci = s.colorIndex
            val next = when {
                ci == null -> null
                ci == deletedIdx -> null
                ci > deletedIdx -> ci - 1
                else -> ci
            }
            if (next == ci) s else s.copy(colorIndex = next)
        }
        is ComponentInstanceData -> {
            val ci = s.colorIndex
            val next = when {
                ci == null -> null
                ci == deletedIdx -> null
                ci > deletedIdx -> ci - 1
                else -> ci
            }
            if (next == ci) s else s.copy(colorIndex = next)
        }
    }
}

private fun remapGlyphMapAfterPaletteDelete(
    map: Map<String, GlyphData>,
    deletedIdx: Int
): Map<String, GlyphData> = map.mapValues { (_, g) ->
    val nextShapes = remapShapesAfterPaletteDelete(g.shapes, deletedIdx)
    val nextLayers = if (g.layers.isEmpty()) g.layers else g.layers.mapValues { (_, layer) ->
        layer.copy(shapes = remapShapesAfterPaletteDelete(layer.shapes, deletedIdx))
    }
    g.copy(shapes = nextShapes, layers = nextLayers)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaletteCard(
    vm: StudioViewModel,
    project: GlyphrProject
) {
    val palette = project.palette
    var showAddDialog by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Color palette", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    StudioToneBadge(
                        text = "${palette.size}",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }

            if (palette.isEmpty()) {
                Text(
                    "No swatches yet. Add hex colors to paint individual glyph layers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    palette.forEachIndexed { idx, hex ->
                        val parsedColor = parsePaletteHexColor(hex) ?: MaterialTheme.colorScheme.outline
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { editingIndex = idx }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(parsedColor)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                )
                                Text(
                                    text = hex.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                                Text(
                                    text = "#$idx",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        PaletteSwatchDialog(
            title = "Add swatch",
            initialHex = "#2563EB",
            onConfirm = { normalizedHex ->
                vm.updateProject { it.copy(palette = it.palette + normalizedHex) }
                showAddDialog = false
            },
            onDelete = null,
            onDismiss = { showAddDialog = false }
        )
    }

    val editIdx = editingIndex
    if (editIdx != null && editIdx in palette.indices) {
        PaletteSwatchDialog(
            title = "Edit swatch #$editIdx",
            initialHex = palette[editIdx],
            onConfirm = { normalizedHex ->
                vm.updateProject { p ->
                    if (editIdx !in p.palette.indices) p
                    else {
                        val next = p.palette.toMutableList()
                        next[editIdx] = normalizedHex
                        p.copy(palette = next)
                    }
                }
                editingIndex = null
            },
            onDelete = {
                vm.updateProject { p ->
                    if (editIdx !in p.palette.indices) p
                    else {
                        val nextPalette = p.palette.toMutableList().also { it.removeAt(editIdx) }
                        p.copy(
                            palette = nextPalette,
                            glyphs = remapGlyphMapAfterPaletteDelete(p.glyphs, editIdx),
                            ligatures = remapGlyphMapAfterPaletteDelete(p.ligatures, editIdx),
                            positionalAlternatives = remapGlyphMapAfterPaletteDelete(p.positionalAlternatives, editIdx),
                            contextualAlternatives = remapGlyphMapAfterPaletteDelete(p.contextualAlternatives, editIdx),
                            components = remapGlyphMapAfterPaletteDelete(p.components, editIdx)
                        )
                    }
                }
                editingIndex = null
            },
            onDismiss = { editingIndex = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteSwatchDialog(
    title: String,
    initialHex: String,
    onConfirm: (String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var draft by remember(initialHex) { mutableStateOf(initialHex.uppercase()) }
    val normalized = normalizePaletteHex(draft)
    val previewColor = normalized?.let(::parsePaletteHexColor)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(previewColor ?: MaterialTheme.colorScheme.surfaceContainerHighest)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("Hex color") },
                        placeholder = { Text("#RRGGBB") },
                        isError = draft.isNotBlank() && normalized == null,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    "Presets",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CURATED_SWATCHES.forEach { preset ->
                        val col = parsePaletteHexColor(preset) ?: Color.Gray
                        val selected = normalized == preset
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable { draft = preset },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = if (preset == "#FFFFFF") Color.Black else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = normalized != null,
                onClick = { if (normalized != null) onConfirm(normalized) }
            ) {
                Text(if (onDelete != null) "Save" else "Add")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MastersAndAxesCard(
    vm: StudioViewModel,
    project: GlyphrProject,
    onExportVariableTtf: (String) -> Unit,
    onExportStaticInstance: (String, Map<String, Double>, String) -> Unit
) {
    val axes = project.axes
    val masters = project.masters
    val font = project.settings.font
    val defMasterId = remember(project.masters, project.axes) {
        defaultMasterId(project)
    }

    var showAddAxisDialog by remember { mutableStateOf(false) }
    var editingAxisIndex by remember { mutableStateOf<Int?>(null) }
    var showAddMasterDialog by remember { mutableStateOf(false) }
    var previewCoords by remember(vm.currentProjectId, axes) {
        mutableStateOf(axes.associate { it.tag to it.default })
    }
    var instanceName by remember(vm.currentProjectId) { mutableStateOf("Instance") }

    val baseFile = font.family.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Font" }
    val canInterpolate = axes.isNotEmpty() && masters.size >= 2

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Masters & axes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioToneBadge(
                        text = "${axes.size} axes",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StudioToneBadge(
                        text = "${masters.size} masters",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Axes section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Variable axes", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = { showAddAxisDialog = true },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Axis", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (axes.isEmpty()) {
                Text(
                    "Add a design axis (such as wght or wdth) to define variable masters.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                axes.forEachIndexed { idx, axis ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .clickable { editingAxisIndex = idx }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioToneBadge(
                            text = axis.tag,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(axis.name.ifBlank { axis.tag }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (axis.hidden) {
                                    StudioToneBadge(
                                        text = "hidden",
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                "${formatAxisValue(axis.min)} – ${formatAxisValue(axis.max)} · default ${formatAxisValue(axis.default)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                vm.updateProject { p ->
                                    val nextAxes = p.axes.filterNot { it.tag == axis.tag }
                                    val nextMasters = p.masters.map { m ->
                                        m.copy(location = m.location - axis.tag)
                                    }
                                    p.copy(axes = nextAxes, masters = nextMasters)
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove axis", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            // Masters section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Masters", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = { showAddMasterDialog = true },
                    enabled = axes.isNotEmpty(),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Master", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (masters.isEmpty()) {
                Text(
                    if (axes.isEmpty()) "Add an axis first, then create masters."
                    else "No masters yet. Tap + Master to create the default and secondary masters.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                masters.forEach { master ->
                    val isDefault = master.id == defMasterId
                    val locText = if (master.location.isEmpty()) "Default"
                    else axes.joinToString(" · ") { ax ->
                        "${ax.tag} ${formatAxisValue(master.location[ax.tag] ?: ax.default)}"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(master.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (isDefault) {
                                    StudioToneBadge(
                                        text = "Default",
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                            Text(
                                locText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                vm.updateProject { p ->
                                    val nextMasters = p.masters.filterNot { it.id == master.id }
                                    fun stripLayer(m: Map<String, GlyphData>): Map<String, GlyphData> =
                                        m.mapValues { (_, g) ->
                                            if (master.id in g.layers) g.copy(layers = g.layers - master.id) else g
                                        }
                                    p.copy(
                                        masters = nextMasters,
                                        glyphs = stripLayer(p.glyphs),
                                        ligatures = stripLayer(p.ligatures),
                                        positionalAlternatives = stripLayer(p.positionalAlternatives),
                                        contextualAlternatives = stripLayer(p.contextualAlternatives),
                                        components = stripLayer(p.components)
                                    )
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove master", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Live instance preview & export controls
            if (canInterpolate) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                Text("Instance preview", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)

                val sampleGlyphs = remember(vm.revision, project.glyphs) {
                    project.glyphs.values
                        .filter { it.shapes.isNotEmpty() }
                        .sortedBy { it.codePoint ?: Int.MAX_VALUE }
                        .take(6)
                }
                val roundedLoc = remember(previewCoords, axes) {
                    axes.associate { ax ->
                        val v = (previewCoords[ax.tag] ?: ax.default).coerceIn(ax.min, ax.max)
                        ax.tag to v.roundToInt().toDouble()
                    }
                }
                if (sampleGlyphs.isNotEmpty()) {
                    val ink = MaterialTheme.colorScheme.onSurface
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(74.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            val upm = font.upm.coerceAtLeast(100).toFloat()
                            val scale = (size.height * 0.72f) / upm
                            val baselineY = font.ascent * scale + size.height * 0.1f
                            var curX = 0f
                            sampleGlyphs.forEach { g ->
                                val interp = interpolateGlyph(g, project, roundedLoc)
                                val resolved = ShapeResolver.resolvePaths(interp, project)
                                if (resolved.isNotEmpty()) {
                                    val path = Path()
                                    resolved.forEach { rp ->
                                        path.addPath(GlyphPathCache.buildSinglePath(rp))
                                    }
                                    withTransform({
                                        translate(curX, baselineY)
                                        scale(scale, -scale, Offset.Zero)
                                    }) {
                                        drawPath(path, color = ink)
                                    }
                                }
                                curX += interp.advanceWidth.toFloat() * scale
                            }
                        }
                    }
                }

                axes.forEach { axis ->
                    val current = (previewCoords[axis.tag] ?: axis.default).toFloat()
                    val safeMin = axis.min.toFloat()
                    val safeMax = if (axis.max.toFloat() > safeMin) axis.max.toFloat() else safeMin + 1f
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${axis.name.ifBlank { axis.tag }} (${axis.tag})", style = MaterialTheme.typography.labelMedium)
                            Text(formatAxisValue(current.toDouble()), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                        Slider(
                            value = current.coerceIn(safeMin, safeMax),
                            onValueChange = { next ->
                                previewCoords = previewCoords + (axis.tag to next.toDouble())
                            },
                            valueRange = safeMin..safeMax
                        )
                    }
                }

                OutlinedTextField(
                    value = instanceName,
                    onValueChange = { instanceName = it },
                    label = { Text("Static instance name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onExportVariableTtf("${baseFile}-VF") },
                        enabled = !vm.isExporting,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) { Text("Variable TTF", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(
                        onClick = {
                            val cleanName = instanceName.trim().ifBlank { "Instance" }
                            val safeInst = cleanName.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Instance" }
                            onExportStaticInstance("${baseFile}-$safeInst", roundedLoc, cleanName)
                        },
                        enabled = !vm.isExporting,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) { Text("Static Instance", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }

    if (showAddAxisDialog) {
        AxisEditDialog(
            title = "Add axis",
            existingTags = axes.map { it.tag }.toSet(),
            initial = FontAxisData(tag = "wght", name = "Weight", min = 100.0, default = 400.0, max = 900.0, hidden = false),
            isEditing = false,
            onConfirm = { newAxis ->
                vm.updateProject { p ->
                    val nextAxes = p.axes + newAxis
                    val nextMasters = p.masters.map { m ->
                        if (newAxis.tag in m.location) m
                        else m.copy(location = m.location + (newAxis.tag to newAxis.default))
                    }
                    p.copy(axes = nextAxes, masters = nextMasters)
                }
                previewCoords = previewCoords + (newAxis.tag to newAxis.default)
                showAddAxisDialog = false
            },
            onDismiss = { showAddAxisDialog = false }
        )
    }

    val editAxisIdx = editingAxisIndex
    if (editAxisIdx != null && editAxisIdx in axes.indices) {
        val currentAxis = axes[editAxisIdx]
        AxisEditDialog(
            title = "Edit ${currentAxis.tag}",
            existingTags = axes.filterIndexed { i, _ -> i != editAxisIdx }.map { it.tag }.toSet(),
            initial = currentAxis,
            isEditing = true,
            onConfirm = { updated ->
                vm.updateProject { p ->
                    if (editAxisIdx !in p.axes.indices) p
                    else {
                        val nextAxes = p.axes.toMutableList()
                        nextAxes[editAxisIdx] = updated
                        val nextMasters = p.masters.map { m ->
                            val curVal = m.location[currentAxis.tag] ?: updated.default
                            val clamped = curVal.coerceIn(updated.min, updated.max)
                            m.copy(location = (m.location - currentAxis.tag) + (updated.tag to clamped))
                        }
                        p.copy(axes = nextAxes, masters = nextMasters)
                    }
                }
                editingAxisIndex = null
            },
            onDismiss = { editingAxisIndex = null }
        )
    }

    if (showAddMasterDialog) {
        AddMasterDialog(
            axes = axes,
            defaultFont = font,
            defaultName = if (masters.isEmpty()) "Regular" else "Master ${masters.size + 1}",
            onConfirm = { name, location, asc, desc, capH, xH ->
                val newId = "master-" + UUID.randomUUID().toString().take(8)
                val newMaster = FontMasterData(
                    id = newId,
                    name = name,
                    location = location,
                    ascent = asc,
                    descent = desc,
                    capHeight = capH,
                    xHeight = xH
                )
                vm.updateProject { p ->
                    val isSecondary = p.masters.isNotEmpty()
                    fun copyDefaultIntoSecondary(map: Map<String, GlyphData>): Map<String, GlyphData> =
                        if (!isSecondary) map else map.mapValues { (_, g) ->
                            if (g.shapes.isEmpty()) g
                            else g.copy(
                                layers = g.layers + (
                                    newId to GlyphLayerData(
                                        masterId = newId,
                                        advanceWidth = g.advanceWidth,
                                        shapes = g.shapes
                                    )
                                )
                            )
                        }
                    p.copy(
                        masters = p.masters + newMaster,
                        glyphs = copyDefaultIntoSecondary(p.glyphs),
                        ligatures = copyDefaultIntoSecondary(p.ligatures),
                        positionalAlternatives = copyDefaultIntoSecondary(p.positionalAlternatives),
                        contextualAlternatives = copyDefaultIntoSecondary(p.contextualAlternatives),
                        components = copyDefaultIntoSecondary(p.components)
                    )
                }
                showAddMasterDialog = false
            },
            onDismiss = { showAddMasterDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AxisEditDialog(
    title: String,
    existingTags: Set<String>,
    initial: FontAxisData,
    isEditing: Boolean,
    onConfirm: (FontAxisData) -> Unit,
    onDismiss: () -> Unit
) {
    var tag by remember(initial) { mutableStateOf(initial.tag) }
    var name by remember(initial) { mutableStateOf(initial.name) }
    var minTxt by remember(initial) { mutableStateOf(formatAxisValue(initial.min)) }
    var defTxt by remember(initial) { mutableStateOf(formatAxisValue(initial.default)) }
    var maxTxt by remember(initial) { mutableStateOf(formatAxisValue(initial.max)) }
    var hidden by remember(initial) { mutableStateOf(initial.hidden) }

    val cleanTag = tag.trim().take(4)
    val minVal = minTxt.trim().toDoubleOrNull()
    val defVal = defTxt.trim().toDoubleOrNull()
    val maxVal = maxTxt.trim().toDoubleOrNull()
    val tagValid = cleanTag.length == 4 && cleanTag.all { it.code in 32..126 } && cleanTag !in existingTags
    val rangeValid = minVal != null && defVal != null && maxVal != null && minVal < maxVal && defVal in minVal..maxVal

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isEditing) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AXIS_PRESETS.forEach { preset ->
                            val selected = cleanTag == preset.tag
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        tag = preset.tag
                                        name = preset.name
                                        minTxt = formatAxisValue(preset.min)
                                        defTxt = formatAxisValue(preset.default)
                                        maxTxt = formatAxisValue(preset.max)
                                    }
                            ) {
                                Text(
                                    preset.tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = tag,
                    onValueChange = { if (it.length <= 4) tag = it },
                    label = { Text("Tag (4 chars)") },
                    isError = tag.isNotEmpty() && !tagValid,
                    singleLine = true,
                    enabled = !isEditing,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Axis name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = minTxt,
                        onValueChange = { minTxt = it },
                        label = { Text("Min") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = defTxt,
                        onValueChange = { defTxt = it },
                        label = { Text("Default") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxTxt,
                        onValueChange = { maxTxt = it },
                        label = { Text("Max") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Hidden axis", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hidden, onCheckedChange = { hidden = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = tagValid && rangeValid,
                onClick = {
                    if (tagValid && minVal != null && defVal != null && maxVal != null) {
                        onConfirm(
                            FontAxisData(
                                tag = cleanTag,
                                name = name.trim().ifBlank { cleanTag },
                                min = minVal,
                                default = defVal,
                                max = maxVal,
                                hidden = hidden
                            )
                        )
                    }
                }
            ) { Text(if (isEditing) "Save" else "Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddMasterDialog(
    axes: List<FontAxisData>,
    defaultFont: com.glyphrstudio.mobile.core.model.FontMeta,
    defaultName: String,
    onConfirm: (name: String, location: Map<String, Double>, ascent: Int, descent: Int, capHeight: Int, xHeight: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(defaultName) }
    var coordDrafts by remember(axes) {
        mutableStateOf(axes.associate { it.tag to formatAxisValue(it.default) })
    }
    var ascTxt by remember(defaultFont) { mutableStateOf(defaultFont.ascent.toString()) }
    var descTxt by remember(defaultFont) { mutableStateOf(defaultFont.descent.toString()) }
    var capTxt by remember(defaultFont) { mutableStateOf(defaultFont.capHeight.toString()) }
    var xhTxt by remember(defaultFont) { mutableStateOf(defaultFont.xHeight.toString()) }

    val parsedLocation = axes.associate { ax ->
        val parsed = coordDrafts[ax.tag]?.trim()?.toDoubleOrNull()?.coerceIn(ax.min, ax.max) ?: ax.default
        ax.tag to parsed
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add master") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Master name") },
                    placeholder = { Text("Bold") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                axes.forEach { ax ->
                    OutlinedTextField(
                        value = coordDrafts[ax.tag].orEmpty(),
                        onValueChange = { coordDrafts = coordDrafts + (ax.tag to it) },
                        label = { Text("${ax.name.ifBlank { ax.tag }} (${ax.tag}: ${formatAxisValue(ax.min)}–${formatAxisValue(ax.max)})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    "Vertical metrics",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = ascTxt,
                        onValueChange = { ascTxt = it },
                        label = { Text("Ascent") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = descTxt,
                        onValueChange = { descTxt = it },
                        label = { Text("Descent") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = capTxt,
                        onValueChange = { capTxt = it },
                        label = { Text("Cap") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = xhTxt,
                        onValueChange = { xhTxt = it },
                        label = { Text("x-Height") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    "Secondary masters start with a copy of the default master's contours.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim().ifBlank { defaultName }
                    val asc = ascTxt.trim().toIntOrNull() ?: defaultFont.ascent
                    val desc = descTxt.trim().toIntOrNull() ?: defaultFont.descent
                    val capH = capTxt.trim().toIntOrNull() ?: defaultFont.capHeight
                    val xH = xhTxt.trim().toIntOrNull() ?: defaultFont.xHeight
                    onConfirm(cleanName, parsedLocation, asc, desc, capH, xH)
                }
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SnapshotsCard(
    vm: StudioViewModel,
    project: GlyphrProject
) {
    val scope = rememberCoroutineScope()
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var restoreTarget by remember { mutableStateOf<SnapshotInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<SnapshotInfo?>(null) }
    var compareResult by remember { mutableStateOf<Pair<SnapshotInfo, SnapshotDiff>?>(null) }
    var isComparing by remember { mutableStateOf(false) }

    val snapshots = vm.snapshots

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Snapshots", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    StudioToneBadge(
                        text = "${snapshots.size}",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { showSaveDialog = true },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save snapshot")
                }
            }

            if (snapshots.isEmpty()) {
                Text(
                    "Save named local checkpoints to compare edits or restore earlier states.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                snapshots.forEach { info ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = info.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${dateFmt.format(Date(info.timestampMs))} · ${info.drawnCount} drawn · ${formatSnapshotSizeKb(info.byteSize)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { deleteTarget = info },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete snapshot",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (!isComparing) {
                                            isComparing = true
                                            scope.launch {
                                                val snap = vm.loadSnapshotProject(info)
                                                if (snap != null) {
                                                    compareResult = info to ProjectDiff.compare(project, snap)
                                                } else {
                                                    vm.statusBanner = "Could not load snapshot"
                                                }
                                                isComparing = false
                                            }
                                        }
                                    },
                                    enabled = !isComparing,
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp).weight(1f)
                                ) { Text("Compare", style = MaterialTheme.typography.labelMedium) }
                                Button(
                                    onClick = { restoreTarget = info },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp).weight(1f)
                                ) { Text("Restore", style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        val defaultSnapName = remember {
            "Checkpoint ${SimpleDateFormat("MMM d HH:mm", Locale.getDefault()).format(Date())}"
        }
        var snapName by remember { mutableStateOf(defaultSnapName) }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save snapshot") },
            text = {
                OutlinedTextField(
                    value = snapName,
                    onValueChange = { snapName = it },
                    label = { Text("Snapshot name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = snapName.trim().ifBlank { defaultSnapName }
                    vm.saveNamedSnapshot(clean)
                    showSaveDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
            }
        )
    }

    restoreTarget?.let { info ->
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            title = { Text("Restore snapshot?") },
            text = {
                Text("Replace the current project state with \"${info.name}\" (${info.drawnCount} drawn)?")
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.restoreSnapshot(info)
                    restoreTarget = null
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { restoreTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { info ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete snapshot?") },
            text = { Text("Permanently remove \"${info.name}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSnapshot(info)
                    deleteTarget = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    compareResult?.let { (info, diff) ->
        AlertDialog(
            onDismissRequest = { compareResult = null },
            title = { Text("Compare vs ${info.name}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = diff.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StudioToneBadge(
                            text = "+${diff.addedGlyphs.size} added",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        StudioToneBadge(
                            text = "-${diff.removedGlyphs.size} removed",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                        StudioToneBadge(
                            text = "~${diff.changedGlyphs.size} changed",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        StudioToneBadge(
                            text = "kern ${formatSignedDelta(diff.kerningDelta)}",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        StudioToneBadge(
                            text = "liga ${formatSignedDelta(diff.ligatureDelta)}",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        StudioToneBadge(
                            text = "comp ${formatSignedDelta(diff.componentDelta)}",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (diff.metricsChanged) {
                            StudioToneBadge(
                                text = "Metrics changed",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    if (diff.changedGlyphs.isNotEmpty()) {
                        Text("Changed glyphs", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            diff.changedGlyphs.take(48).forEach { id ->
                                StudioToneBadge(
                                    text = id.removePrefix("glyph-"),
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                    if (diff.addedGlyphs.isNotEmpty()) {
                        Text("Added glyphs", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            diff.addedGlyphs.take(48).forEach { id ->
                                StudioToneBadge(
                                    text = id.removePrefix("glyph-"),
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    if (diff.removedGlyphs.isNotEmpty()) {
                        Text("Removed glyphs", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            diff.removedGlyphs.take(48).forEach { id ->
                                StudioToneBadge(
                                    text = id.removePrefix("glyph-"),
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { compareResult = null }) { Text("Close") }
            }
        )
    }
}

private fun formatSignedDelta(delta: Int): String = if (delta > 0) "+$delta" else "$delta"
