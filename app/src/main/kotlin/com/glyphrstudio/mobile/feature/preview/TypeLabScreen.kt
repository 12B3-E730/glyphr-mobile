package com.glyphrstudio.mobile.feature.preview

import android.util.TypedValue
import android.widget.TextView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.StudioContainedLoader
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypeLabScreen(
    vm: StudioViewModel,
    contentPadding: PaddingValues
) {
    val project = vm.currentProject ?: return
    val font = project.settings.font
    val context = LocalContext.current
    val isWide = LocalConfiguration.current.screenWidthDp >= 600

    var text by remember {
        mutableStateOf(
            project.glyphs.values
                .filter { it.shapes.isNotEmpty() && it.displayChar.isNotEmpty() }
                .take(8)
                .joinToString("") { it.displayChar }
        )
    }
    var enablePos by remember { mutableStateOf(true) }
    var enableCalt by remember { mutableStateOf(true) }
    var enableLiga by remember { mutableStateOf(true) }
    var enableKern by remember { mutableStateOf(true) }
    var useHarfBuzzFont by remember { mutableStateOf(false) }
    var showSystemInput by remember { mutableStateOf(false) }
    var fontSizePx by remember { mutableFloatStateOf(110f) }
    var showTraceSheet by remember { mutableStateOf(false) }

    val (shapedLines, traces) = remember(vm.revision, text, enablePos, enableCalt, enableLiga, enableKern, project.neography.writingDirection) {
        ScriptShaper.shapeText(text, project, enableCalt, enablePos, enableLiga, enableKern)
    }

    val dir = project.neography.writingDirection
    val drawnGlyphs = remember(vm.revision) {
        project.glyphs.values
            .filter { it.shapes.isNotEmpty() && it.displayChar.isNotEmpty() }
            .sortedBy { it.codePoint ?: Int.MAX_VALUE }
    }

    val ink = MaterialTheme.colorScheme.onSurface

    val controls: @Composable () -> Unit = {
        val dirOptions = listOf(WritingDirection.LTR, WritingDirection.RTL, WritingDirection.TTB)
        val selDirIdx = dirOptions.indexOf(dir).coerceAtLeast(0)
        StudioSegmentedGroup(
            options = listOf("LTR", "RTL", "TTB"),
            selectedIndex = selDirIdx,
            onSelect = { idx ->
                vm.updateProject { it.copy(neography = it.neography.copy(writingDirection = dirOptions[idx])) }
            },
            modifier = Modifier.fillMaxWidth()
        )
        // Row 1: OpenType feature toggles | Row 2: Utility actions (visually distinct outlined pills)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { PillActionChip("Pos", enablePos, { enablePos = !enablePos }) }
                item { PillActionChip("Calt", enableCalt, { enableCalt = !enableCalt }) }
                item { PillActionChip("Liga", enableLiga, { enableLiga = !enableLiga }) }
                item { PillActionChip("Kern", enableKern, { enableKern = !enableKern }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (!useHarfBuzzFont) {
                            useHarfBuzzFont = true
                            vm.compilePreviewTypeface(context)
                        } else {
                            useHarfBuzzFont = false
                        }
                    },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        if (useHarfBuzzFont) "✓ Real TTF" else "Verify TTF",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                OutlinedButton(
                    onClick = { showTraceSheet = true },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Trace", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    val stage: @Composable (Modifier) -> Unit = { mod ->
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 2.dp,
            modifier = mod
                .clip(RoundedCornerShape(24.dp))
                .clickable { showTraceSheet = true }
        ) {
            Box(Modifier.fillMaxSize()) {
                when {
                    useHarfBuzzFont && vm.isCompilingPreview -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            StudioContainedLoader()
                        }
                    }
                    useHarfBuzzFont && vm.previewTypefaceError != null -> {
                        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "Font compile failed:\n${vm.previewTypefaceError}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    useHarfBuzzFont && vm.previewTypeface != null -> {
                        val inkArgb = ink.toArgb()
                        val tf = vm.previewTypeface
                        val spSize = (fontSizePx * 0.42f).coerceIn(18f, 96f)
                        val isRtl = dir == WritingDirection.RTL
                        AndroidView(
                            factory = { ctx ->
                                TextView(ctx).apply {
                                    setPadding(42, 42, 42, 42)
                                }
                            },
                            update = { tv ->
                                tv.text = text.ifEmpty { "Tap keys below" }
                                tv.typeface = tf
                                tv.setTextColor(inkArgb)
                                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize)
                                tv.textDirection = if (isRtl) TextView.TEXT_DIRECTION_RTL else TextView.TEXT_DIRECTION_LTR
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        StudioToneBadge(
                            text = "HarfBuzz",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                        )
                    }
                    text.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Tap glyphs below",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }
                    else -> {
                        Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                            val scale = fontSizePx / font.upm.coerceAtLeast(100).toFloat()
                            val lineH = (font.ascent - font.descent + font.lineGap).coerceAtLeast(font.upm) * scale * 1.15f
                            if (dir == WritingDirection.TTB) {
                                var colX = size.width - fontSizePx * 0.7f
                                shapedLines.forEach { line ->
                                    var curY = font.ascent * scale
                                    line.forEach { sg ->
                                        sg.glyph?.let { g ->
                                            val cached = vm.pathCache.get(g.id, vm.revision, g, project)
                                            withTransform({
                                                translate(colX, curY)
                                                scale(scale, -scale, Offset.Zero)
                                            }) { drawPath(cached.path, color = ink) }
                                        }
                                        curY += lineH
                                    }
                                    colX -= fontSizePx * 1.1f
                                }
                            } else {
                                var baselineY = font.ascent * scale + 20f
                                shapedLines.forEach { line ->
                                    val lineWidth = line.sumOf { (it.xAdvance + it.kernAfter) }.toFloat() * scale
                                    var curX = if (dir == WritingDirection.RTL) {
                                        (size.width - lineWidth).coerceAtLeast(0f)
                                    } else 0f
                                    line.forEach { sg ->
                                        val adv = (sg.xAdvance + sg.kernAfter).toFloat() * scale
                                        if (dir == WritingDirection.LTR && curX + adv > size.width && curX > 0f) {
                                            curX = 0f
                                            baselineY += lineH
                                        }
                                        sg.glyph?.let { g ->
                                            val cached = vm.pathCache.get(g.id, vm.revision, g, project)
                                            withTransform({
                                                translate(curX, baselineY)
                                                scale(scale, -scale, Offset.Zero)
                                            }) { drawPath(cached.path, color = ink) }
                                        }
                                        curX += adv
                                    }
                                    baselineY += lineH
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val keyboardAndSlider: @Composable (Modifier) -> Unit = { mod ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Size: ${(fontSizePx * 0.42f).toInt()}pt",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(68.dp)
                )
                Slider(
                    value = fontSizePx,
                    onValueChange = { fontSizePx = it },
                    valueRange = 48f..240f,
                    modifier = Modifier.weight(1f)
                )
            }
            if (showSystemInput) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Type with system keyboard…") },
                    singleLine = false,
                    maxLines = 2,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(drawnGlyphs, key = { it.id }) { g ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { text += g.displayChar }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(4.dp)) {
                                    GlyphThumbnail(
                                        glyph = g,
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconKeyCap(StudioIcons.Keyboard, "System keyboard", Modifier.weight(0.9f)) {
                            showSystemInput = !showSystemInput
                        }
                        KeyCap("Space", Modifier.weight(1.8f)) { text += " " }
                        IconKeyCap(StudioIcons.ReturnKey, "New line", Modifier.weight(0.9f)) { text += "\n" }
                        IconKeyCap(StudioIcons.Backspace, "Backspace", Modifier.weight(0.9f)) {
                            val cps = text.codePoints().toArray()
                            if (cps.isNotEmpty()) text = String(cps, 0, cps.size - 1)
                        }
                        IconKeyCap(Icons.Default.Close, "Clear", Modifier.weight(0.9f)) { text = "" }
                    }
                }
            }
        }
    }

    if (isWide) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            stage(Modifier.weight(1.25f).fillMaxHeight())
            Column(
                modifier = Modifier.weight(0.95f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                controls()
                keyboardAndSlider(Modifier.fillMaxWidth())
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            controls()
            stage(Modifier.fillMaxWidth().weight(1f))
            keyboardAndSlider(Modifier.fillMaxWidth().padding(bottom = 96.dp))
        }
    }

    if (showTraceSheet) {
        ModalBottomSheet(onDismissRequest = { showTraceSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Shaping rule trace", style = MaterialTheme.typography.headlineMedium)
                val first = traces.firstOrNull()
                if (first == null) {
                    Text("Type glyphs first to inspect the pipeline.")
                } else {
                    TraceRow("Raw", first.raw)
                    TraceRow("calt", first.afterCalt)
                    TraceRow("pos", first.afterPos)
                    TraceRow("liga", first.afterLiga)
                    StudioToneBadge(
                        text = "Direction: ${first.direction.name}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyCap(label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun IconKeyCap(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun TraceRow(stage: String, tokens: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stage.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                tokens.ifEmpty { listOf("—") }.joinToString("  ·  "),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}
