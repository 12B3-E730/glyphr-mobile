package com.glyphrstudio.mobile.feature.draw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.model.CustomGuideData
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.svg.SvgPathIO
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun SvgImportDialog(
    capHeight: Double,
    onPickFile: () -> Unit,
    onDismiss: () -> Unit,
    onImportPaths: (List<PathData>) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val parseResult = remember(inputText, capHeight) {
        val trimmed = inputText.trim()
        if (trimmed.isEmpty()) {
            null
        } else {
            runCatching {
                SvgPathIO.parseSvgOrPath(trimmed, capHeight = capHeight.coerceAtLeast(100.0))
            }
        }
    }
    val parsedPaths = parseResult?.getOrNull().orEmpty()
    val parseError = parseResult?.exceptionOrNull()?.message
    val nodeCount = remember(parsedPaths) { parsedPaths.sumOf { it.pathPoints.size } }
    val previewColor = MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(StudioIcons.SvgCurve, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Import SVG")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onPickFile,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(StudioIcons.SvgCurve, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open .svg file")
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Paste SVG or path d=\"…\"") },
                    placeholder = { Text("M 50 0 L 250 700 L 450 0 Z") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )

                when {
                    parseResult == null -> Text(
                        "Choose an .svg file or paste markup / path commands.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    parseError != null -> Text(
                        "Parse error: ${parseError.take(140)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    parsedPaths.isEmpty() -> Text(
                        "No valid contours found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    else -> {
                        Text(
                            "${parsedPaths.size} contour${if (parsedPaths.size == 1) "" else "s"} · $nodeCount nodes",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(88.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                                val b = BezierMath.pathsBounds(parsedPaths) ?: return@Canvas
                                val spanW = max(1f, b.width.toFloat())
                                val spanH = max(1f, b.height.toFloat())
                                val sc = min((size.width * 0.88f) / spanW, (size.height * 0.88f) / spanH)
                                withTransform({
                                    translate(size.width * 0.5f, size.height * 0.5f)
                                    scale(sc, -sc, Offset.Zero)
                                    translate(-b.centerX.toFloat(), -b.centerY.toFloat())
                                }) {
                                    parsedPaths.forEach { p ->
                                        val gp = GlyphPathCache.buildSinglePath(p)
                                        drawPath(gp, color = previewColor.copy(alpha = 0.25f))
                                        drawPath(gp, color = previewColor, style = Stroke(width = 1.6f / sc))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsedPaths.isNotEmpty(),
                onClick = { onImportPaths(parsedPaths) }
            ) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun CustomGuideDialog(
    existing: CustomGuideData?,
    defaultItalicAngle: Double,
    onDismiss: () -> Unit,
    onSave: (CustomGuideData, isGlobal: Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
    initialIsGlobal: Boolean = true
) {
    val isCreating = existing == null || existing.id.isBlank()
    val axisKeys = listOf("h", "v", "a")
    var axis by remember(existing) {
        mutableStateOf(
            when (existing?.axis?.lowercase()) {
                "v" -> "v"
                "a" -> "a"
                else -> "h"
            }
        )
    }
    var posText by remember(existing) {
        mutableStateOf(
            existing?.position?.let {
                val r = (it * 10.0).roundToInt() / 10.0
                if (r == r.roundToInt().toDouble()) r.roundToInt().toString() else r.toString()
            } ?: "0"
        )
    }
    val fallbackItalic = if (abs(defaultItalicAngle) > 0.01) defaultItalicAngle else 12.0
    var angleText by remember(existing, defaultItalicAngle) {
        val raw = if (existing?.axis == "a" && abs(existing.angleDeg) > 0.001) existing.angleDeg else fallbackItalic
        val r = (raw * 10.0).roundToInt() / 10.0
        mutableStateOf(if (r == r.roundToInt().toDouble()) r.roundToInt().toString() else r.toString())
    }
    var label by remember(existing) { mutableStateOf(existing?.label.orEmpty()) }
    var locked by remember(existing) { mutableStateOf(existing?.locked ?: false) }
    var isGlobal by remember(existing, initialIsGlobal) { mutableStateOf(initialIsGlobal) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isCreating) "New guide" else "Edit guide") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioSegmentedGroup(
                    options = listOf("H", "V", "Angled"),
                    selectedIndex = axisKeys.indexOf(axis).coerceAtLeast(0),
                    onSelect = { idx ->
                        axis = axisKeys[idx]
                        errorMsg = null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = posText,
                    onValueChange = { posText = it; errorMsg = null },
                    label = {
                        Text(
                            when (axis) {
                                "v" -> "X position"
                                "a" -> "X intercept (at y = 0)"
                                else -> "Y position"
                            }
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )

                if (axis == "a") {
                    OutlinedTextField(
                        value = angleText,
                        onValueChange = { angleText = it; errorMsg = null },
                        label = { Text("Angle (°)") },
                        placeholder = { Text("12") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (optional)") },
                    placeholder = { Text(if (axis == "a") "Italic" else if (axis == "v") "Stem" else "Overshoot") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isCreating) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Scope", style = MaterialTheme.typography.labelMedium)
                        StudioSegmentedGroup(
                            options = listOf("Global", "This glyph"),
                            selectedIndex = if (isGlobal) 0 else 1,
                            onSelect = { isGlobal = it == 0 },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Locked", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = locked, onCheckedChange = { locked = it })
                }

                if (errorMsg != null) {
                    Text(
                        errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val pos = posText.trim().toDoubleOrNull()
                    if (pos == null || !pos.isFinite()) {
                        errorMsg = "Enter a valid number for position."
                        return@TextButton
                    }
                    val angle = if (axis == "a") {
                        val a = angleText.trim().toDoubleOrNull()
                        if (a == null || !a.isFinite()) {
                            errorMsg = "Enter a valid angle in degrees."
                            return@TextButton
                        }
                        a.coerceIn(-80.0, 80.0)
                    } else 0.0
                    val guideId = existing?.id?.takeIf { it.isNotBlank() }
                        ?: "guide_${UUID.randomUUID().toString().take(8)}"
                    onSave(
                        CustomGuideData(
                            id = guideId,
                            axis = axis,
                            position = pos,
                            angleDeg = angle,
                            label = label.trim(),
                            locked = locked
                        ),
                        isGlobal
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isCreating && onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
