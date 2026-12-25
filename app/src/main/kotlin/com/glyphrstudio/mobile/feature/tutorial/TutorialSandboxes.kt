package com.glyphrstudio.mobile.feature.tutorial

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.ui.designsystem.LocalSemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun TutorialChapterSandbox(
    chapterIndex: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (chapterIndex) {
                        0 -> "Metrics preview"
                        1 -> "Vector playground"
                        2 -> "Live class DSL"
                        3 -> "Type Lab preview"
                        else -> "Format & preflight"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                StudioToneBadge(
                    text = "Try it",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            when (chapterIndex) {
                0 -> MetricsSandbox()
                1 -> VectorAnatomySandbox()
                2 -> RuleDslSandbox()
                3 -> TypeLabPreviewSandbox()
                else -> ExportPreflightSandbox()
            }
        }
    }
}

private data class MetricPreset(
    val label: String,
    val arrow: String,
    val note: String,
    val ascent: Float,
    val xHeight: Float,
    val advance: Float
)

private val METRIC_PRESETS = listOf(
    MetricPreset("LTR", "→", "Left to right · baseline aligned", 800f, 500f, 550f),
    MetricPreset("RTL", "←", "Right to left · ready for joining", 780f, 440f, 600f),
    MetricPreset("TTB", "↓", "Top to bottom · tall em-box frame", 850f, 520f, 920f),
    MetricPreset("Compact", "↔", "Lower ascent · narrower default advance", 720f, 460f, 420f)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetricsSandbox() {
    var selectedPreset by remember { mutableIntStateOf(0) }
    var ascent by remember { mutableFloatStateOf(METRIC_PRESETS[0].ascent) }
    var xHeight by remember { mutableFloatStateOf(METRIC_PRESETS[0].xHeight) }
    var advance by remember { mutableFloatStateOf(METRIC_PRESETS[0].advance) }

    val activePreset = METRIC_PRESETS[selectedPreset]
    val descent = -200f
    val upm = 1000f

    val ascColor = Color(0xFF60A5FA)
    val xhColor = Color(0xFFA78BFA)
    val baseColor = MaterialTheme.colorScheme.primary
    val descColor = Color(0xFFF59E0B)
    val advColor = Color(0xFF06B6D4)
    val ghostColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            METRIC_PRESETS.forEachIndexed { idx, preset ->
                val isSel = idx == selectedPreset
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isSel) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            selectedPreset = idx
                            ascent = preset.ascent
                            xHeight = preset.xHeight
                            advance = preset.advance
                        }
                ) {
                    Text(
                        text = "${preset.label} ${preset.arrow}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Text(
            text = activePreset.note,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                val topVal = maxOf(upm, ascent + 60f)
                val botVal = minOf(-280f, descent - 60f)
                val span = (topVal - botVal).coerceAtLeast(100f)
                fun mapY(v: Float): Float = ((topVal - v) / span) * size.height

                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                val maxBandW = size.width * 0.78f
                val bandW = ((advance / 1050f).coerceIn(0.18f, 1f)) * maxBandW
                val bandLeft = (size.width - bandW) * 0.5f
                val yAsc = mapY(ascent)
                val yXh = mapY(xHeight)
                val yBase = mapY(0f)
                val yDesc = mapY(descent)

                // Horizontal 0..Advance band
                drawRect(
                    color = advColor.copy(alpha = 0.14f),
                    topLeft = Offset(bandLeft, yAsc),
                    size = Size(bandW, abs(yDesc - yAsc))
                )
                drawLine(
                    color = advColor.copy(alpha = 0.9f),
                    start = Offset(bandLeft, 0f),
                    end = Offset(bandLeft, size.height),
                    strokeWidth = 2.4f
                )
                drawLine(
                    color = advColor.copy(alpha = 0.9f),
                    start = Offset(bandLeft + bandW, 0f),
                    end = Offset(bandLeft + bandW, size.height),
                    strokeWidth = 2.2f,
                    pathEffect = dash
                )

                // Subtle ghost stem + bowl glyph matching ascent & x-height
                val innerPad = (bandW * 0.18f).coerceAtLeast(6f)
                val bowlLeft = bandLeft + innerPad
                val bowlRight = bandLeft + bandW - innerPad
                if (bowlRight > bowlLeft + 8f) {
                    val stemW = ((bowlRight - bowlLeft) * 0.22f).coerceIn(6f, 20f)
                    // Vertical stem reaching ascent
                    drawRoundRect(
                        color = ghostColor,
                        topLeft = Offset(bowlLeft, yAsc),
                        size = Size(stemW, (yBase - yAsc).coerceAtLeast(4f)),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    // Rounded bowl matching x-height
                    drawRoundRect(
                        color = ghostColor,
                        topLeft = Offset(bowlLeft, yXh),
                        size = Size(bowlRight - bowlLeft, (yBase - yXh).coerceAtLeast(4f)),
                        cornerRadius = CornerRadius(14f, 14f)
                    )
                }

                // Vertical metric guides
                drawLine(ascColor, Offset(0f, yAsc), Offset(size.width, yAsc), strokeWidth = 2.2f, pathEffect = dash)
                drawLine(xhColor, Offset(0f, yXh), Offset(size.width, yXh), strokeWidth = 2.2f, pathEffect = dash)
                drawLine(baseColor, Offset(0f, yBase), Offset(size.width, yBase), strokeWidth = 3f)
                drawLine(descColor, Offset(0f, yDesc), Offset(size.width, yDesc), strokeWidth = 2.2f, pathEffect = dash)

                // Subtle baseline dots at 0 and Advance
                drawCircle(advColor, radius = 4.5f, center = Offset(bandLeft, yBase))
                drawCircle(advColor, radius = 4.5f, center = Offset(bandLeft + bandW, yBase))
            }
        }

        // Compact color legend row
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MetricLegendDot("Asc ${ascent.roundToInt()}", ascColor)
            MetricLegendDot("xH ${xHeight.roundToInt()}", xhColor)
            MetricLegendDot("Base 0", baseColor)
            MetricLegendDot("Desc -200", descColor)
            MetricLegendDot("0..${advance.roundToInt()}", advColor)
        }

        CompactSliderRow(
            label = "Ascent",
            valueText = ascent.roundToInt().toString(),
            value = ascent,
            range = 480f..950f,
            onValueChange = {
                ascent = it
                if (xHeight > it - 40f) xHeight = (it - 40f).coerceAtLeast(250f)
            }
        )
        CompactSliderRow(
            label = "x-Height",
            valueText = xHeight.roundToInt().toString(),
            value = xHeight,
            range = 250f..750f,
            onValueChange = { xHeight = it.coerceAtMost(ascent - 40f) }
        )
        CompactSliderRow(
            label = "Advance",
            valueText = advance.roundToInt().toString(),
            value = advance,
            range = 250f..1050f,
            onValueChange = { advance = it }
        )
    }
}

@Composable
private fun MetricLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val safeRange = if (range.endInclusive > range.start) range else range.start..(range.start + 1f)
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            StudioToneBadge(
                text = valueText,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        }
        Slider(
            value = value.coerceIn(safeRange.start, safeRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = safeRange,
            modifier = Modifier.height(30.dp)
        )
    }
}

@Composable
private fun VectorAnatomySandbox() {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var isOuterCcw by remember { mutableStateOf(true) }
    var nodeMode by remember { mutableIntStateOf(1) } // 0 = Corner, 1 = Smooth, 2 = Symmetric
    var nibAngle by remember { mutableFloatStateOf(35f) }
    var nibWidth by remember { mutableFloatStateOf(22f) }

    val ccwBlue = if (isDark) Color(0xFF38BDF8) else Color(0xFF1D4ED8)
    val cwOrange = if (isDark) Color(0xFFFB923C) else Color(0xFFEA580C)
    val targetWindingColor = if (isOuterCcw) ccwBlue else cwOrange
    val windingColor by animateColorAsState(
        targetValue = targetWindingColor,
        animationSpec = tween(220),
        label = "windingColor"
    )
    val nodeSurface = MaterialTheme.colorScheme.surfaceContainerLowest
    val inkColor = MaterialTheme.colorScheme.onSurface
    val primaryColor = MaterialTheme.colorScheme.primary
    val handleColor = MaterialTheme.colorScheme.tertiary

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Path winding demo
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isOuterCcw) "CCW outer (solid fill)" else "CW hole (cutout)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = windingColor
                        )
                        Text(
                            text = if (isOuterCcw) "Blue paths add shape mass" else "Orange paths punch clean holes",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { isOuterCcw = !isOuterCcw },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = StudioIcons.ReverseWinding,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Flip", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(98.dp)
                ) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val outerR = minOf(size.width, size.height) * 0.42f
                    val innerR = outerR * 0.54f

                    if (isOuterCcw) {
                        // Solid blue outer contour
                        drawCircle(
                            color = windingColor.copy(alpha = 0.16f),
                            radius = outerR,
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = windingColor,
                            radius = outerR,
                            center = Offset(cx, cy),
                            style = Stroke(width = 4.2f)
                        )
                    } else {
                        // EvenOdd ring showing the orange inner path cutting a hole
                        val ring = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addOval(Rect(cx - outerR, cy - outerR, cx + outerR, cy + outerR))
                            addOval(Rect(cx - innerR, cy - innerR, cx + innerR, cy + innerR))
                        }
                        drawPath(ring, color = inkColor.copy(alpha = 0.14f))
                        drawCircle(
                            color = ccwBlue.copy(alpha = 0.5f),
                            radius = outerR,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.4f)
                        )
                        drawCircle(
                            color = windingColor,
                            radius = innerR,
                            center = Offset(cx, cy),
                            style = Stroke(width = 4.2f)
                        )
                    }

                    val r = if (isOuterCcw) outerR else innerR
                    // Start-node ring at top (270 deg)
                    val startPt = Offset(cx, cy - r)
                    drawCircle(color = nodeSurface, radius = 7.5f, center = startPt)
                    drawCircle(
                        color = windingColor,
                        radius = 7.5f,
                        center = startPt,
                        style = Stroke(width = 3.2f)
                    )

                    // Filled notched arrowhead showing exact travel direction on bottom-right/left
                    val arrowAngles = listOf(145f, 325f)
                    arrowAngles.forEach { deg ->
                        val rad = deg * (PI / 180.0)
                        val px = cx + (r * cos(rad)).toFloat()
                        val py = cy + (r * sin(rad)).toFloat()
                        // Screen Y is down: CCW decreases angle, CW increases angle
                        val sign = if (isOuterCcw) -1f else 1f
                        val tx = (-sin(rad)).toFloat() * sign
                        val ty = (cos(rad)).toFloat() * sign
                        val nx = -ty
                        val ny = tx
                        val headLen = 15f
                        val headHalfW = 9f
                        val notch = 4.5f
                        val arrowPath = Path().apply {
                            moveTo(px + tx * (headLen * 0.55f), py + ty * (headLen * 0.55f))
                            lineTo(px - tx * (headLen * 0.45f) + nx * headHalfW, py - ty * (headLen * 0.45f) + ny * headHalfW)
                            lineTo(px - tx * (headLen * 0.45f - notch), py - ty * (headLen * 0.45f - notch))
                            lineTo(px - tx * (headLen * 0.45f) - nx * headHalfW, py - ty * (headLen * 0.45f) - ny * headHalfW)
                            close()
                        }
                        drawPath(arrowPath, color = windingColor)
                    }
                }
            }
        }

        // 2. Node type switcher
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Node type",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                StudioSegmentedGroup(
                    options = listOf("Corner", "Smooth", "Symmetric"),
                    selectedIndex = nodeMode,
                    onSelect = { nodeMode = it },
                    modifier = Modifier.fillMaxWidth()
                )
                val targetLeftX by animateFloatAsState(if (nodeMode == 0) 0.34f else if (nodeMode == 1) 0.38f else 0.30f, label = "lx")
                val targetLeftY by animateFloatAsState(if (nodeMode == 0) 0.60f else 0.24f, label = "ly")
                val targetRightX by animateFloatAsState(if (nodeMode == 0) 0.64f else if (nodeMode == 1) 0.78f else 0.70f, label = "rx")
                val targetRightY by animateFloatAsState(if (nodeMode == 0) 0.60f else 0.24f, label = "ry")

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val p0 = Offset(w * 0.12f, h * 0.84f)
                    val pMid = Offset(w * 0.50f, h * 0.24f)
                    val p2 = Offset(w * 0.88f, h * 0.84f)
                    val h1 = Offset(w * targetLeftX, h * targetLeftY)
                    val h2 = Offset(w * targetRightX, h * targetRightY)

                    val curve = Path().apply {
                        moveTo(p0.x, p0.y)
                        cubicTo(w * 0.18f, h * 0.56f, h1.x, h1.y, pMid.x, pMid.y)
                        cubicTo(h2.x, h2.y, w * 0.82f, h * 0.56f, p2.x, p2.y)
                    }
                    drawPath(
                        curve,
                        color = primaryColor,
                        style = Stroke(width = 4.2f, cap = StrokeCap.Round)
                    )
                    // Handle arms
                    drawLine(handleColor, pMid, h1, strokeWidth = 2.4f)
                    drawLine(handleColor, pMid, h2, strokeWidth = 2.4f)
                    drawCircle(handleColor, radius = 6f, center = h1)
                    drawCircle(handleColor, radius = 6f, center = h2)
                    // Endpoints
                    drawCircle(nodeSurface, radius = 5.5f, center = p0)
                    drawCircle(primaryColor, radius = 5.5f, center = p0, style = Stroke(2.4f))
                    drawCircle(nodeSurface, radius = 5.5f, center = p2)
                    drawCircle(primaryColor, radius = 5.5f, center = p2, style = Stroke(2.4f))

                    // Vertex shape matching Draw studio icon language
                    when (nodeMode) {
                        0 -> {
                            drawRect(
                                color = primaryColor,
                                topLeft = Offset(pMid.x - 7.5f, pMid.y - 7.5f),
                                size = Size(15f, 15f)
                            )
                        }
                        1 -> {
                            drawCircle(color = primaryColor, radius = 8f, center = pMid)
                        }
                        else -> {
                            val d = Path().apply {
                                moveTo(pMid.x, pMid.y - 9.5f)
                                lineTo(pMid.x + 9.5f, pMid.y)
                                lineTo(pMid.x, pMid.y + 9.5f)
                                lineTo(pMid.x - 9.5f, pMid.y)
                                close()
                            }
                            drawPath(d, color = primaryColor)
                        }
                    }
                }
                Text(
                    text = when (nodeMode) {
                        0 -> "Handles move freely to make sharp corners."
                        1 -> "Handles stay aligned with different lengths."
                        else -> "Handles stay aligned and equal for balanced curves."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3. Calligraphic nib ribbon preview
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Nib stroke preview",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = StudioIcons.ToolBrush,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                ) {
                    val rad = nibAngle * (PI / 180.0)
                    val dx = (cos(rad) * nibWidth * 0.5f).toFloat()
                    val dy = (-sin(rad) * nibWidth * 0.5f).toFloat()
                    val steps = 36
                    val p0 = Offset(size.width * 0.12f, size.height * 0.72f)
                    val p1 = Offset(size.width * 0.34f, size.height * 0.10f)
                    val p2 = Offset(size.width * 0.66f, size.height * 0.90f)
                    val p3 = Offset(size.width * 0.88f, size.height * 0.28f)

                    fun bezier(t: Float): Offset {
                        val u = 1f - t
                        val x = u * u * u * p0.x + 3 * u * u * t * p1.x + 3 * u * t * t * p2.x + t * t * t * p3.x
                        val y = u * u * u * p0.y + 3 * u * u * t * p1.y + 3 * u * t * t * p2.y + t * t * t * p3.y
                        return Offset(x, y)
                    }

                    val pts = (0..steps).map { i -> bezier(i / steps.toFloat()) }
                    val ribbon = Path().apply {
                        moveTo(pts.first().x + dx, pts.first().y + dy)
                        for (i in 1 until pts.size) lineTo(pts[i].x + dx, pts[i].y + dy)
                        for (i in pts.lastIndex downTo 0) lineTo(pts[i].x - dx, pts[i].y - dy)
                        close()
                    }
                    drawPath(ribbon, color = inkColor)

                    // Show active nib edge bar at end of stroke
                    val tip = pts.last()
                    drawLine(
                        color = primaryColor,
                        start = Offset(tip.x - dx * 1.25f, tip.y - dy * 1.25f),
                        end = Offset(tip.x + dx * 1.25f, tip.y + dy * 1.25f),
                        strokeWidth = 4f,
                        cap = StrokeCap.Round
                    )
                }
                CompactSliderRow(
                    label = "Angle",
                    valueText = "${nibAngle.roundToInt()}°",
                    value = nibAngle,
                    range = 0f..90f,
                    onValueChange = { nibAngle = it }
                )
                CompactSliderRow(
                    label = "Width",
                    valueText = "${nibWidth.roundToInt()} u",
                    value = nibWidth,
                    range = 8f..36f,
                    onValueChange = { nibWidth = it }
                )
            }
        }
    }
}

private val SAMPLE_DSL_CLASSES = mapOf(
    "c" to listOf('p'.code, 't'.code, 'k'.code, 's'.code),
    "v" to listOf('a'.code, 'e'.code, 'i'.code, 'o'.code)
)
private val SAMPLE_DSL_UNIVERSE = (SAMPLE_DSL_CLASSES.values.flatten()).distinct()
private val SAMPLE_DSL_PRESETS = listOf("@c", "@v", "@c & @v", "@c ! s", "(@c & @v) ! a")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleDslSandbox() {
    val semantics = LocalSemanticGlyphColors.current
    var expr by remember { mutableStateOf("@c ! s") }
    val trimmed = expr.trim()
    val errorMsg = remember(trimmed) { RulePattern.validateExpression(trimmed) }
    val slots = remember(trimmed, errorMsg) {
        if (errorMsg == null && trimmed.isNotEmpty()) RulePattern.parseSequence(trimmed) else emptyList()
    }
    val expandedSlots = remember(slots) {
        slots.map { slot ->
            slot to RulePattern.expandSlot(slot, SAMPLE_DSL_CLASSES, SAMPLE_DSL_UNIVERSE)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Sample mini-alphabet pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioToneBadge(
                text = "@c = p t k s",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
            StudioToneBadge(
                text = "@v = a e i o",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }

        // Quick preset chips
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SAMPLE_DSL_PRESETS.forEach { preset ->
                val isSel = trimmed == preset
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isSel) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { expr = preset }
                ) {
                    Text(
                        text = preset,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        OutlinedTextField(
            value = expr,
            onValueChange = { expr = it },
            singleLine = true,
            isError = errorMsg != null,
            label = { Text("Try a class expression") },
            placeholder = { Text("@c & @v") },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        // Live validation + evaluated glyph tokens
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = when {
                errorMsg != null -> MaterialTheme.colorScheme.errorContainer
                slots.isNotEmpty() -> MaterialTheme.colorScheme.surfaceContainerLowest
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    errorMsg != null -> {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    trimmed.isEmpty() -> {
                        Text(
                            text = "Tap a preset or type & (union), ^ (overlap), ! (remove).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Valid · ${slots.size} slot${if (slots.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "Live match",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        expandedSlots.forEachIndexed { idx, (slot, cps) ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (expandedSlots.size > 1) {
                                    Text(
                                        text = "Slot ${idx + 1}: ${RulePattern.formatSlotDisplay(slot)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (cps.isEmpty()) {
                                    Text(
                                        text = "No matching glyphs",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        cps.forEach { cp ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = semantics.ligatureContainer
                                            ) {
                                                Text(
                                                    text = String(Character.toChars(cp)),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    color = semantics.onLigatureContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
        }

        // Backtrack -> [Target] -> Lookahead diagram with ! exclusion pill
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Context rule layout",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioToneBadge(
                        text = "Backtrack",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    Text("→", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StudioToneBadge(
                        text = "[Target]",
                        containerColor = semantics.contextualContainer,
                        contentColor = semantics.onContextualContainer
                    )
                    Text("→", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StudioToneBadge(
                        text = "Lookahead",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioToneBadge(
                        text = "! Skip match",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Blocks unwanted swaps before or after the target.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypeLabPreviewSandbox() {
    val semantics = LocalSemanticGlyphColors.current
    var shaperMode by remember { mutableIntStateOf(1) } // 0 = Canvas, 1 = HarfBuzz TTF
    var directionIdx by remember { mutableIntStateOf(0) } // 0 = LTR, 1 = RTL, 2 = TTB
    var caltOn by remember { mutableStateOf(true) }
    var ligaOn by remember { mutableStateOf(true) }
    var kernOn by remember { mutableStateOf(true) }

    val directions = listOf("LTR" to "→", "RTL" to "←", "TTB" to "↓")
    val (dirLabel, dirArrow) = directions[directionIdx]

    val fiWord = if (ligaOn) "ﬁne" else "fine"
    val caltMark = if (caltOn) "a′b" else "ab"
    val kernPair = if (kernOn) "AV" else "A V"
    val sampleOutput = "$fiWord · $caltMark · $kernPair"
    val activeFeatures = buildList {
        if (caltOn) add("calt")
        if (ligaOn) add("liga")
        if (kernOn) add("kern")
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Direction switcher + live badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Writing direction",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            StudioToneBadge(
                text = "$dirLabel $dirArrow",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
        StudioSegmentedGroup(
            options = directions.map { (label, arrow) -> "$label $arrow" },
            selectedIndex = directionIdx,
            onSelect = { directionIdx = it },
            modifier = Modifier.fillMaxWidth()
        )

        // Interactive OpenType feature pills
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "OpenType features (tap to toggle)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FeatureTogglePill(
                    tag = "calt",
                    checked = caltOn,
                    activeContainer = semantics.contextualContainer,
                    activeContent = semantics.onContextualContainer,
                    onToggle = { caltOn = !caltOn }
                )
                FeatureTogglePill(
                    tag = "liga",
                    checked = ligaOn,
                    activeContainer = semantics.ligatureContainer,
                    activeContent = semantics.onLigatureContainer,
                    onToggle = { ligaOn = !ligaOn }
                )
                FeatureTogglePill(
                    tag = "kern",
                    checked = kernOn,
                    activeContainer = semantics.positionalContainer,
                    activeContent = semantics.onPositionalContainer,
                    onToggle = { kernOn = !kernOn }
                )
            }
        }

        // Engine comparison cards
        StudioSegmentedGroup(
            options = listOf("Canvas", "HarfBuzz TTF"),
            selectedIndex = shaperMode,
            onSelect = { shaperMode = it },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PreviewModeCard(
                title = "Canvas",
                output = sampleOutput,
                caption = "Fast live outline pass · $dirLabel",
                selected = shaperMode == 0,
                onClick = { shaperMode = 0 },
                modifier = Modifier.weight(1f)
            )
            PreviewModeCard(
                title = "HarfBuzz TTF",
                output = sampleOutput,
                caption = "Compiled font shaping · $dirLabel",
                selected = shaperMode == 1,
                onClick = { shaperMode = 1 },
                modifier = Modifier.weight(1f)
            )
        }

        // Compact multi-line shaping trace readout
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Shaping trace",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    StudioToneBadge(
                        text = if (shaperMode == 0) "Canvas" else "HarfBuzz",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Text(
                    text = "Engine: ${if (shaperMode == 0) "Canvas" else "HarfBuzz TTF"} · Flow: $dirLabel $dirArrow",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Active: ${activeFeatures.joinToString(", ").ifEmpty { "none" }}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = buildString {
                        append(if (ligaOn) "liga f+i→ﬁ" else "liga off")
                        append("  |  ")
                        append(if (caltOn) "calt a→a′" else "calt off")
                        append("  |  ")
                        append(if (kernOn) "kern A+V=-40" else "kern 0")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun FeatureTogglePill(
    tag: String,
    checked: Boolean,
    activeContainer: Color,
    activeContent: Color,
    onToggle: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (checked) activeContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "featBg_$tag"
    )
    val fg = if (checked) activeContent else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = tag,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                color = fg
            )
        }
    }
}

@Composable
private fun PreviewModeCard(
    title: String,
    output: String,
    caption: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        label = "previewBg"
    )
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg
            )
            Text(
                text = output,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = fg.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class SandboxChecklistItem(
    val id: String,
    val label: String,
    val detail: String
)

private val SANDBOX_PREFLIGHT_ITEMS = listOf(
    SandboxChecklistItem("drawn", "Drawn glyphs", "Outlines added to slots"),
    SandboxChecklistItem("ranges", "Character ranges", "Unicode blocks enabled"),
    SandboxChecklistItem("notdef", ".notdef", "Fallback box ready"),
    SandboxChecklistItem("ligatures", "Ligatures", "Inputs mapped cleanly"),
    SandboxChecklistItem("alts", "Alternates", "Context & joining targets set"),
    SandboxChecklistItem("opentype", "OpenType tables", "Rules compile cleanly"),
    SandboxChecklistItem("bounds", "Bounds & contours", "In range with ≥ 2 points")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportPreflightSandbox() {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var exportMode by remember { mutableIntStateOf(0) } // 0 = Font files, 1 = .gs2 Backup
    var checkedIds by remember {
        mutableStateOf(setOf("drawn", "ranges", "notdef", "alts", "opentype", "bounds"))
    }

    val okBg = if (isDark) Color(0xFF0B3B2E) else Color(0xFFD1FAE5)
    val okFg = if (isDark) Color(0xFF6EE7B7) else Color(0xFF065F46)
    val warnBg = if (isDark) Color(0xFF422C06) else Color(0xFFFEF3C7)
    val warnFg = if (isDark) Color(0xFFFCD34D) else Color(0xFF92400E)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StudioSegmentedGroup(
            options = listOf("TTF / OTF / WOFF", ".gs2 Backup"),
            selectedIndex = exportMode,
            onSelect = { exportMode = it },
            modifier = Modifier.fillMaxWidth()
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (exportMode == 0) {
                    Text(
                        text = "Installable font files",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Share or install in apps, editors, and websites once your checks look green.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StudioToneBadge("TTF · Apps", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        StudioToneBadge("OTF · Smooth curves", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                        StudioToneBadge("WOFF · Web", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                } else {
                    Text(
                        text = "Editable project backup",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Keeps your live components, rule classes, anchors, and font settings ready to reopen later.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StudioToneBadge("Components", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                        StudioToneBadge("Rules & classes", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        StudioToneBadge("Font settings", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Preflight checklist (tap to toggle)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            StudioToneBadge(
                text = "${checkedIds.size} / ${SANDBOX_PREFLIGHT_ITEMS.size}",
                containerColor = if (checkedIds.size == SANDBOX_PREFLIGHT_ITEMS.size) okBg else warnBg,
                contentColor = if (checkedIds.size == SANDBOX_PREFLIGHT_ITEMS.size) okFg else warnFg
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SANDBOX_PREFLIGHT_ITEMS.forEach { item ->
                val isOk = item.id in checkedIds
                val rowBg by animateColorAsState(if (isOk) okBg else warnBg, label = "pfBg_${item.id}")
                val rowFg by animateColorAsState(if (isOk) okFg else warnFg, label = "pfFg_${item.id}")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(rowBg)
                        .clickable {
                            checkedIds = if (isOk) checkedIds - item.id else checkedIds + item.id
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isOk) Icons.Default.Check else StudioIcons.Warning,
                            contentDescription = null,
                            tint = rowFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = rowFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (isOk) item.detail else "Needs review",
                        style = MaterialTheme.typography.labelSmall,
                        color = rowFg.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
