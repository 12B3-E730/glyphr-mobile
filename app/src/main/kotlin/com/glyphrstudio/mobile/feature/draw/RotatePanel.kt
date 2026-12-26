package com.glyphrstudio.mobile.feature.draw

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared rotation and slant/shear state for the non-modal floating [RotatePanel] inside Draw Studio.
 * Positive [angleDeg] rotates clockwise (matching GS2 / ShapeOps.rotate convention).
 */
data class RotateSpec(
    val angleDeg: Double = 0.0,
    val slantDeg: Double = 0.0,
    val anchor: ScaleAnchor = ScaleAnchor.CENTER
) {
    val isIdentity: Boolean get() = abs(angleDeg) < 1e-3 && abs(slantDeg) < 1e-3
}

private val ROTATE_PRESETS = listOf(-90.0, -45.0, -15.0, 0.0, 15.0, 45.0, 90.0, 180.0)
private val SLANT_PRESETS = listOf(-12.0, -8.0, 0.0, 8.0, 12.0)

private fun formatDeg(deg: Double): String {
    val rounded = deg.roundToInt()
    val body = if (abs(deg - rounded) < 0.05) rounded.toString() else String.format(Locale.US, "%.1f", deg)
    return "${if (deg > 0.05) "+" else ""}$body°"
}

@Composable
fun RotatePanel(
    title: String,
    isLinkedComponent: Boolean,
    spec: RotateSpec,
    onSpecChange: (RotateSpec) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingAngle by remember { mutableStateOf(false) }
    var editingSlant by remember { mutableStateOf(false) }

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
                    Icon(Icons.Default.Close, contentDescription = "Cancel rotate", modifier = Modifier.size(18.dp))
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ROTATE_PRESETS) { preset ->
                    val active = abs(spec.angleDeg - preset) < 0.25
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onSpecChange(spec.copy(angleDeg = preset)) }
                    ) {
                        val txt = when {
                            preset > 0 -> "+${preset.roundToInt()}°"
                            else -> "${preset.roundToInt()}°"
                        }
                        Text(
                            text = txt,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("CW+", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Slider(
                    value = spec.angleDeg.toFloat().coerceIn(-180f, 180f),
                    onValueChange = { v -> onSpecChange(spec.copy(angleDeg = v.roundToInt().toDouble())) },
                    valueRange = -180f..180f,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { editingAngle = true }
                ) {
                    val deg = spec.angleDeg.roundToInt()
                    Text(
                        text = "${if (deg > 0) "+" else ""}$deg°",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Slant / Shear",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SLANT_PRESETS) { preset ->
                        val active = abs(spec.slantDeg - preset) < 0.25
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onSpecChange(spec.copy(slantDeg = preset)) }
                        ) {
                            Text(
                                text = "${preset.roundToInt()}°",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Slant", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Slider(
                    value = spec.slantDeg.toFloat().coerceIn(-30f, 30f),
                    onValueChange = { v -> onSpecChange(spec.copy(slantDeg = v.roundToInt().toDouble())) },
                    valueRange = -30f..30f,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { editingSlant = true }
                ) {
                    Text(
                        text = formatDeg(spec.slantDeg),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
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

    if (editingAngle) {
        var txt by remember(spec.angleDeg) { mutableStateOf(spec.angleDeg.roundToInt().toString()) }
        AlertDialog(
            onDismissRequest = { editingAngle = false },
            title = { Text("Rotate angle (deg, CW+)") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    suffix = { Text("°") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    txt.trim().toDoubleOrNull()?.let { deg ->
                        val wrapped = ((deg + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
                        val finalDeg = if (abs(deg - 180.0) < 1e-4) 180.0 else wrapped
                        onSpecChange(spec.copy(angleDeg = finalDeg))
                    }
                    editingAngle = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { editingAngle = false }) { Text("Cancel") } }
        )
    }

    if (editingSlant) {
        var txt by remember(spec.slantDeg) {
            val rounded = spec.slantDeg.roundToInt()
            mutableStateOf(
                if (abs(spec.slantDeg - rounded) < 0.05) rounded.toString()
                else String.format(Locale.US, "%.1f", spec.slantDeg)
            )
        }
        AlertDialog(
            onDismissRequest = { editingSlant = false },
            title = { Text("Slant / shear angle (deg)") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    suffix = { Text("°") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    txt.trim().toDoubleOrNull()?.let { deg ->
                        onSpecChange(spec.copy(slantDeg = deg.coerceIn(-30.0, 30.0)))
                    }
                    editingSlant = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { editingSlant = false }) { Text("Cancel") } }
        )
    }
}
