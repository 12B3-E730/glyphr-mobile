package com.glyphrstudio.mobile.feature.draw

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.core.geometry.AlignMode
import com.glyphrstudio.mobile.core.geometry.BooleanMode
import com.glyphrstudio.mobile.core.geometry.CornerStyle
import com.glyphrstudio.mobile.core.geometry.StrokeCap
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Parameters for expanding open or closed centerline paths into filled contours.
 */
data class ExpandStrokeSpec(
    val width: Double = 40.0,
    val cap: StrokeCap = StrokeCap.ROUND,
    val nibAngleDeg: Double = 0.0
)

/**
 * Parameters for rounding, chamfering, or adding ink traps to selected corner nodes.
 */
data class CornerRoundSpec(
    val radius: Double = 24.0,
    val style: CornerStyle = CornerStyle.FILLET
)

private val NIB_ANGLE_PRESETS = listOf(0.0, 45.0, 90.0)

private fun fmtMetric(v: Double): String {
    if (!v.isFinite()) return "0"
    val r = (v * 10.0).roundToInt() / 10.0
    return if (abs(r - r.roundToInt()) < 0.05) r.roundToInt().toString()
    else String.format(Locale.US, "%.1f", r)
}

private fun fmtSignedMetric(v: Double): String {
    val body = fmtMetric(v)
    return if (v > 0.05) "+$body" else body
}

@Composable
fun ExpandStrokePanel(
    spec: ExpandStrokeSpec,
    onSpecChange: (ExpandStrokeSpec) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingWidth by remember { mutableStateOf(false) }
    var editingAngle by remember { mutableStateOf(false) }
    val widthMax = maxOf(200f, spec.width.toFloat())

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
                Text("Expand stroke", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel expand stroke", modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Width", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Slider(
                    value = spec.width.toFloat().coerceIn(2f, widthMax),
                    onValueChange = { v -> onSpecChange(spec.copy(width = v.roundToInt().toDouble())) },
                    valueRange = 2f..widthMax,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { editingWidth = true }
                ) {
                    Text(
                        text = spec.width.roundToInt().toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            StudioSegmentedGroup(
                options = listOf("Butt", "Round", "Square"),
                selectedIndex = when (spec.cap) {
                    StrokeCap.BUTT -> 0
                    StrokeCap.ROUND -> 1
                    StrokeCap.SQUARE -> 2
                },
                onSelect = { idx ->
                    val nextCap = when (idx) {
                        0 -> StrokeCap.BUTT
                        1 -> StrokeCap.ROUND
                        else -> StrokeCap.SQUARE
                    }
                    onSpecChange(spec.copy(cap = nextCap))
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Nib",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NIB_ANGLE_PRESETS.forEach { preset ->
                        val active = abs(spec.nibAngleDeg - preset) < 0.5
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onSpecChange(spec.copy(nibAngleDeg = preset)) }
                        ) {
                            Text(
                                text = "${preset.roundToInt()}°",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
                Text("Angle", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Slider(
                    value = spec.nibAngleDeg.toFloat().coerceIn(0f, 180f),
                    onValueChange = { v -> onSpecChange(spec.copy(nibAngleDeg = v.roundToInt().toDouble())) },
                    valueRange = 0f..180f,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { editingAngle = true }
                ) {
                    Text(
                        text = "${spec.nibAngleDeg.roundToInt()}°",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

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

    if (editingWidth) {
        var txt by remember(spec.width) { mutableStateOf(spec.width.roundToInt().toString()) }
        AlertDialog(
            onDismissRequest = { editingWidth = false },
            title = { Text("Stroke width") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("1..400") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    txt.trim().toDoubleOrNull()?.coerceIn(1.0, 400.0)?.let { w ->
                        onSpecChange(spec.copy(width = w))
                    }
                    editingWidth = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { editingWidth = false }) { Text("Cancel") } }
        )
    }

    if (editingAngle) {
        var txt by remember(spec.nibAngleDeg) { mutableStateOf(spec.nibAngleDeg.roundToInt().toString()) }
        AlertDialog(
            onDismissRequest = { editingAngle = false },
            title = { Text("Nib angle (deg)") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    suffix = { Text("°") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    txt.trim().toDoubleOrNull()?.coerceIn(0.0, 180.0)?.let { deg ->
                        onSpecChange(spec.copy(nibAngleDeg = deg))
                    }
                    editingAngle = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { editingAngle = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CornerRoundPanel(
    cornerCount: Int,
    spec: CornerRoundSpec,
    onSpecChange: (CornerRoundSpec) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingRadius by remember { mutableStateOf(false) }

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
                    Text("Round corners", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    StudioToneBadge(
                        text = "$cornerCount",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel round corners", modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Radius", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Slider(
                    value = spec.radius.toFloat().coerceIn(0f, 120f),
                    onValueChange = { v -> onSpecChange(spec.copy(radius = v.roundToInt().toDouble())) },
                    valueRange = 0f..120f,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { editingRadius = true }
                ) {
                    Text(
                        text = spec.radius.roundToInt().toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            StudioSegmentedGroup(
                options = listOf("Fillet", "Chamfer", "Ink Trap"),
                selectedIndex = when (spec.style) {
                    CornerStyle.FILLET -> 0
                    CornerStyle.CHAMFER -> 1
                    CornerStyle.INK_TRAP -> 2
                },
                onSelect = { idx ->
                    val nextStyle = when (idx) {
                        0 -> CornerStyle.FILLET
                        1 -> CornerStyle.CHAMFER
                        else -> CornerStyle.INK_TRAP
                    }
                    onSpecChange(spec.copy(style = nextStyle))
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                Box(modifier = Modifier.width(8.dp))
                Button(onClick = onApply) { Text("Apply") }
            }
        }
    }

    if (editingRadius) {
        var txt by remember(spec.radius) { mutableStateOf(spec.radius.roundToInt().toString()) }
        AlertDialog(
            onDismissRequest = { editingRadius = false },
            title = { Text("Corner radius (UPM)") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("0..300") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    txt.trim().toDoubleOrNull()?.coerceIn(0.0, 300.0)?.let { r ->
                        onSpecChange(spec.copy(radius = r))
                    }
                    editingRadius = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { editingRadius = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CleanupDialog(
    title: String,
    onRunExtrema: () -> Unit,
    onRunDirection: () -> Unit,
    onRunSimplify: () -> Unit,
    onRunRoundInt: () -> Unit,
    onRunAll: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(StudioIcons.Cleanup, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CleanupActionRow(
                    title = "Add extrema",
                    subtitle = "Insert nodes at horizontal & vertical tangents",
                    onClick = {
                        onRunExtrema()
                        onDismiss()
                    }
                )
                CleanupActionRow(
                    title = "Correct direction",
                    subtitle = "Normalize outer contours CCW, holes CW",
                    onClick = {
                        onRunDirection()
                        onDismiss()
                    }
                )
                CleanupActionRow(
                    title = "Simplify paths",
                    subtitle = "Merge near-duplicate & collinear straight nodes",
                    onClick = {
                        onRunSimplify()
                        onDismiss()
                    }
                )
                CleanupActionRow(
                    title = "Round to integer",
                    subtitle = "Snap anchors & handles to whole font units",
                    onClick = {
                        onRunRoundInt()
                        onDismiss()
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onRunAll()
                    onDismiss()
                }
            ) { Text("Run all") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun CleanupActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun BooleanPopoverRow(
    onApply: (BooleanMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actions = listOf(
        Triple(BooleanMode.UNION, StudioIcons.BooleanUnion, "Union"),
        Triple(BooleanMode.SUBTRACT, StudioIcons.BooleanSubtract, "Subtract"),
        Triple(BooleanMode.INTERSECT, StudioIcons.BooleanIntersect, "Intersect"),
        Triple(BooleanMode.EXCLUDE, StudioIcons.BooleanExclude, "Exclude")
    )
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        shadowElevation = 6.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            actions.forEach { (mode, icon, label) ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onApply(mode) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Close boolean bar", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun AlignBarRow(
    onAlign: (AlignMode) -> Unit,
    onDismiss: () -> Unit,
    canDistribute: Boolean = true,
    modifier: Modifier = Modifier
) {
    val alignActions = listOf(
        Triple(AlignMode.LEFT, StudioIcons.AlignLeft, "Align left"),
        Triple(AlignMode.CENTER_H, StudioIcons.AlignCenterH, "Align center horizontal"),
        Triple(AlignMode.RIGHT, StudioIcons.AlignRight, "Align right"),
        Triple(AlignMode.TOP, StudioIcons.AlignTop, "Align top"),
        Triple(AlignMode.CENTER_V, StudioIcons.AlignCenterV, "Align center vertical"),
        Triple(AlignMode.BOTTOM, StudioIcons.AlignBottom, "Align bottom")
    )
    val distributeActions = listOf(
        Triple(AlignMode.DISTRIBUTE_H, StudioIcons.DistributeH, "Distribute horizontal"),
        Triple(AlignMode.DISTRIBUTE_V, StudioIcons.DistributeV, "Distribute vertical")
    )

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        shadowElevation = 6.dp,
        modifier = modifier
    ) {
        LazyRow(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(alignActions) { (mode, icon, label) ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable { onAlign(mode) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
            items(distributeActions) { (mode, icon, label) ->
                val tint = if (canDistribute) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                Surface(
                    shape = CircleShape,
                    color = if (canDistribute) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canDistribute) { onAlign(mode) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
            item {
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close align bar", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun RulerHudPill(
    a: Vec2,
    b: Vec2,
    modifier: Modifier = Modifier
) {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val dist = hypot(dx, dy)
    val angleDeg = if (dist > 1e-6) Math.toDegrees(atan2(dy, dx)) else 0.0
    val readout = "d ${fmtMetric(dist)}  Δx ${fmtSignedMetric(dx)}  Δy ${fmtSignedMetric(dy)}  ${fmtMetric(angleDeg)}°"

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
        shadowElevation = 6.dp,
        modifier = modifier
    ) {
        Text(
            text = readout,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.inverseOnSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}
