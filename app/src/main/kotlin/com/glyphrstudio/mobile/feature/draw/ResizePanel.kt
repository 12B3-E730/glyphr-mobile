package com.glyphrstudio.mobile.feature.draw

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.core.model.ScaleAnchor
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared scale state used by both the live Draw Studio [ResizePanel]
 * and the expandable scale controls inside [InsertFromGlyphSheet].
 */
data class ResizeSpec(
    val scaleX: Double = 1.0,
    val scaleY: Double = 1.0,
    val lockAspect: Boolean = false,
    val anchor: ScaleAnchor = ScaleAnchor.BASELINE,
    val keepStrokeWidth: Boolean = false
) {
    val isIdentity: Boolean
        get() = abs(scaleX - 1.0) < 1e-4 && abs(scaleY - 1.0) < 1e-4

    val shortLabel: String
        get() {
            val px = (scaleX * 100).roundToInt()
            val py = (scaleY * 100).roundToInt()
            val pct = if (px == py) "$px%" else "${px}×${py}%"
            return if (keepStrokeWidth && !isIdentity) "LOCK $pct" else pct
        }
}

private val SCALE_PRESETS = listOf(0.5, 0.65, 0.75, 1.0, 1.25, 1.5)

/**
 * Compact reusable scaling controls with a "Keep stroke width" toggle.
 */
@Composable
fun ResizeControls(
    spec: ResizeSpec,
    onSpecChange: (ResizeSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingAxis by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(SCALE_PRESETS) { preset ->
                val active = abs(spec.scaleX - preset) < 0.005 && abs(spec.scaleY - preset) < 0.005
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onSpecChange(spec.copy(scaleX = preset, scaleY = preset)) }
                ) {
                    Text(
                        text = "${(preset * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // X scale row + aspect lock toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (spec.lockAspect) "XY" else "X",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 2.dp)
            )
            Slider(
                value = spec.scaleX.toFloat().coerceIn(0.1f, 4.0f),
                onValueChange = { v ->
                    val rounded = (v * 100f).roundToInt() / 100.0
                    onSpecChange(
                        if (spec.lockAspect) spec.copy(scaleX = rounded, scaleY = rounded)
                        else spec.copy(scaleX = rounded)
                    )
                },
                valueRange = if (spec.scaleX in 0.25..2.0) 0.25f..2.0f else 0.1f..4.0f,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { editingAxis = if (spec.lockAspect) "XY" else "X" }
            ) {
                Text(
                    text = "${(spec.scaleX * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Surface(
                shape = CircleShape,
                color = if (spec.lockAspect) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable {
                        val nextLock = !spec.lockAspect
                        onSpecChange(
                            if (nextLock) spec.copy(lockAspect = true, scaleY = spec.scaleX)
                            else spec.copy(lockAspect = false)
                        )
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (spec.lockAspect) StudioIcons.Lock else StudioIcons.Unlock,
                        contentDescription = if (spec.lockAspect) "Unlock aspect" else "Lock aspect",
                        tint = if (spec.lockAspect) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Independent Y scale row when aspect ratio is unlocked
        if (!spec.lockAspect) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Y", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Slider(
                    value = spec.scaleY.toFloat().coerceIn(0.1f, 4.0f),
                    onValueChange = { v ->
                        val rounded = (v * 100f).roundToInt() / 100.0
                        onSpecChange(spec.copy(scaleY = rounded))
                    },
                    valueRange = if (spec.scaleY in 0.25..2.0) 0.25f..2.0f else 0.1f..4.0f,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { editingAxis = "Y" }
                ) {
                    Text(
                        text = "${(spec.scaleY * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Keep stroke width toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onSpecChange(spec.copy(keepStrokeWidth = !spec.keepStrokeWidth)) }
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Keep stroke width",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Switch(
                checked = spec.keepStrokeWidth,
                onCheckedChange = { checked -> onSpecChange(spec.copy(keepStrokeWidth = checked)) }
            )
        }

        StudioSegmentedGroup(
            options = listOf("Base", "Center", "Origin"),
            selectedIndex = when (spec.anchor) {
                ScaleAnchor.BASELINE -> 0
                ScaleAnchor.CENTER -> 1
                ScaleAnchor.ORIGIN -> 2
            },
            onSelect = { idx ->
                val next = when (idx) {
                    0 -> ScaleAnchor.BASELINE
                    1 -> ScaleAnchor.CENTER
                    else -> ScaleAnchor.ORIGIN
                }
                onSpecChange(spec.copy(anchor = next))
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    val axis = editingAxis
    if (axis != null) {
        val initial = if (axis == "Y") spec.scaleY else spec.scaleX
        var txt by remember(axis, initial) { mutableStateOf((initial * 100).roundToInt().toString()) }
        AlertDialog(
            onDismissRequest = { editingAxis = null },
            title = { Text("Scale $axis (%)") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    suffix = { Text("%") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    txt.trim().toDoubleOrNull()?.let { pct ->
                        val f = (pct / 100.0).coerceIn(0.1, 4.0)
                        onSpecChange(
                            when (axis) {
                                "XY" -> spec.copy(scaleX = f, scaleY = f)
                                "Y" -> spec.copy(scaleY = f)
                                else -> spec.copy(scaleX = f)
                            }
                        )
                    }
                    editingAxis = null
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { editingAxis = null }) { Text("Cancel") } }
        )
    }
}

/**
 * Non-modal floating resize card shown right above the Draw Studio bottom bar
 * so the user sees live scaling & stroke-width preservation directly on canvas.
 */
@Composable
fun ResizePanel(
    title: String,
    isLinkedComponent: Boolean,
    spec: ResizeSpec,
    onSpecChange: (ResizeSpec) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (isLinkedComponent) {
                        StudioToneBadge(
                            text = "LIVE",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel resize", modifier = Modifier.size(18.dp))
                }
            }

            ResizeControls(spec = spec, onSpecChange = onSpecChange)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onReset) { Text("Reset") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onCancel) { Text("Cancel") }
                    Button(onClick = onApply) { Text("Apply") }
                }
            }
        }
    }
}
