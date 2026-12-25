package com.glyphrstudio.mobile.feature.preview

import android.util.TypedValue
import android.widget.TextView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.core.shaper.ShapedGlyph
import com.glyphrstudio.mobile.core.shaper.ShapingTrace
import com.glyphrstudio.mobile.feature.tutorial.TutorialHelpButton
import com.glyphrstudio.mobile.feature.tutorial.TutorialTipBanner
import com.glyphrstudio.mobile.feature.tutorial.TutorialTips
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.StudioContainedLoader
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.pressScale
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache

private const val MAX_INLINE_LANDSCAPE_KEYS = 96

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypeLabScreen(
    vm: StudioViewModel,
    contentPadding: PaddingValues
) {
    val project = vm.currentProject ?: return
    val font = project.settings.font
    val context = LocalContext.current
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape

    var text by remember {
        mutableStateOf(
            project.glyphs.values
                .filter { it.shapes.isNotEmpty() && (it.codePoint ?: -1) > 0 && it.displayChar.isNotEmpty() }
                .take(8)
                .joinToString("") { it.displayChar }
        )
    }
    var showAllLandscapeKeys by remember { mutableStateOf(false) }
    var enableCalt by remember { mutableStateOf(true) }
    var enableLiga by remember { mutableStateOf(true) }
    var enableKern by remember { mutableStateOf(true) }
    var enablePos by remember { mutableStateOf(true) }
    var useHarfBuzzFont by remember { mutableStateOf(false) }
    var showSystemInput by remember { mutableStateOf(false) }
    var fontSizePx by remember { mutableFloatStateOf(110f) }
    var showTraceSheet by remember { mutableStateOf(false) }
    var showTraceInline by remember { mutableStateOf(false) }

    val dir = project.neography.writingDirection
    val (shapedLines, traces) = remember(
        vm.revision,
        text,
        enableCalt,
        enablePos,
        enableLiga,
        enableKern,
        dir
    ) {
        ScriptShaper.shapeText(text, project, enableCalt, enablePos, enableLiga, enableKern)
    }

    val drawnGlyphs = remember(vm.revision) {
        project.glyphs.values
            .filter { it.shapes.isNotEmpty() && (it.codePoint ?: -1) > 0 && it.displayChar.isNotEmpty() }
            .sortedBy { it.codePoint ?: Int.MAX_VALUE }
    }

    val dirOptions = listOf(WritingDirection.LTR, WritingDirection.RTL, WritingDirection.TTB)
    val selDirIdx = dirOptions.indexOf(dir).coerceAtLeast(0)

    val onSelectDirection: (Int) -> Unit = { idx ->
        val nextDir = dirOptions[idx]
        if (nextDir != dir) {
            useHarfBuzzFont = false
            vm.updateProject { it.copy(neography = it.neography.copy(writingDirection = nextDir)) }
        }
    }

    val onSelectPreviewEngine: (Int) -> Unit = { idx ->
        if (idx == 1) {
            useHarfBuzzFont = true
            if (vm.previewTypeface == null && !vm.isCompilingPreview) {
                vm.compilePreviewTypeface(context)
            }
        } else {
            useHarfBuzzFont = false
        }
    }

    val onVerifyTtf: () -> Unit = {
        useHarfBuzzFont = true
        vm.compilePreviewTypeface(context)
    }

    val onBackspace: () -> Unit = {
        val cps = text.codePoints().toArray()
        if (cps.isNotEmpty()) text = String(cps, 0, cps.size - 1)
    }

    val ink = MaterialTheme.colorScheme.onSurface

    val stage: @Composable (Modifier) -> Unit = { mod ->
        Surface(
            shape = RoundedCornerShape(if (isLandscape) 18.dp else 24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 2.dp,
            modifier = mod
                .clip(RoundedCornerShape(if (isLandscape) 18.dp else 24.dp))
                .clickable {
                    if (isLandscape) showTraceInline = !showTraceInline
                    else showTraceSheet = true
                }
        ) {
            AnimatedContent(
                targetState = when {
                    useHarfBuzzFont && vm.isCompilingPreview -> 1
                    useHarfBuzzFont && vm.previewTypefaceError != null -> 2
                    useHarfBuzzFont && vm.previewTypeface != null -> 3
                    text.isEmpty() -> 4
                    else -> 0
                },
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "typeStage",
                modifier = Modifier.fillMaxSize()
            ) { stageMode ->
                Box(Modifier.fillMaxSize()) {
                    when (stageMode) {
                        1 -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                StudioContainedLoader()
                            }
                        }
                        2 -> {
                            Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "Font compile failed:\n${vm.previewTypefaceError}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        3 -> {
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
                                    tv.text = text
                                    tv.typeface = tf
                                    tv.setTextColor(inkArgb)
                                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize)
                                    tv.textDirection = if (isRtl) TextView.TEXT_DIRECTION_RTL else TextView.TEXT_DIRECTION_LTR
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            if (text.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        "Tap keys below",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            StudioToneBadge(
                                text = "HarfBuzz",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                            )
                        }
                        4 -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "Tap keys below",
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
                                    val colW = fontSizePx * 1.1f
                                    shapedLines.forEach { line ->
                                        var curY = font.ascent * scale
                                        line.forEach { sg ->
                                            val vAdv = (sg.glyph?.advanceHeight ?: font.upm.toDouble()).coerceAtLeast(100.0).toFloat() * scale
                                            if (curY + vAdv * 0.3f > size.height && curY > font.ascent * scale) {
                                                colX -= colW
                                                curY = font.ascent * scale
                                            }
                                            sg.glyph?.let { g ->
                                                val cached = vm.pathCache.get(g.id, vm.revision, g, project)
                                                withTransform({
                                                    translate(colX + (sg.xOffset * scale).toFloat(), curY - (sg.yOffset * scale).toFloat())
                                                    scale(scale, -scale, Offset.Zero)
                                                }) { drawPath(cached.path, color = ink) }
                                            }
                                            curY += vAdv
                                        }
                                        colX -= colW
                                    }
                                } else {
                                    var baselineY = font.ascent * scale + 20f
                                    shapedLines.forEach { line ->
                                        if (dir == WritingDirection.RTL) {
                                            val rows = mutableListOf<MutableList<ShapedGlyph>>()
                                            var rowW = 0f
                                            var curRow = mutableListOf<ShapedGlyph>()
                                            for (sg in line) {
                                                val adv = (sg.xAdvance + sg.kernAfter).toFloat() * scale
                                                if (curRow.isNotEmpty() && rowW + adv > size.width) {
                                                    rows += curRow
                                                    curRow = mutableListOf()
                                                    rowW = 0f
                                                }
                                                curRow += sg
                                                rowW += adv
                                            }
                                            if (curRow.isNotEmpty()) rows += curRow
                                            for (row in rows) {
                                                val w = row.sumOf { it.xAdvance + it.kernAfter }.toFloat() * scale
                                                var curX = (size.width - w).coerceAtLeast(0f)
                                                for (sg in row) {
                                                    val adv = (sg.xAdvance + sg.kernAfter).toFloat() * scale
                                                    sg.glyph?.let { g ->
                                                        val cached = vm.pathCache.get(g.id, vm.revision, g, project)
                                                        withTransform({
                                                            translate(curX + (sg.xOffset * scale).toFloat(), baselineY - (sg.yOffset * scale).toFloat())
                                                            scale(scale, -scale, Offset.Zero)
                                                        }) { drawPath(cached.path, color = ink) }
                                                    }
                                                    curX += adv
                                                }
                                                baselineY += lineH
                                            }
                                        } else {
                                            var curX = 0f
                                            line.forEach { sg ->
                                                val adv = (sg.xAdvance + sg.kernAfter).toFloat() * scale
                                                if (curX + adv > size.width && curX > 0f) {
                                                    curX = 0f
                                                    baselineY += lineH
                                                }
                                                sg.glyph?.let { g ->
                                                    val cached = vm.pathCache.get(g.id, vm.revision, g, project)
                                                    withTransform({
                                                        translate(curX + (sg.xOffset * scale).toFloat(), baselineY - (sg.yOffset * scale).toFloat())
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
        }
    }

    if (isLandscape) {
        val cols = if (layoutInfo.widthDp >= 840) 7 else 6
        val visibleLandscapeKeys = if (showAllLandscapeKeys || drawnGlyphs.size <= MAX_INLINE_LANDSCAPE_KEYS) {
            drawnGlyphs
        } else {
            drawnGlyphs.take(MAX_INLINE_LANDSCAPE_KEYS)
        }
        val keyRows = remember(visibleLandscapeKeys, cols) {
            visibleLandscapeKeys.chunked(cols)
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left pane: single-row compact toolbar + full-height live stage
            Column(
                modifier = Modifier.weight(1.2f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactSegmentedToggle(
                        options = listOf("LTR", "RTL", "TTB"),
                        selectedIndex = selDirIdx,
                        onSelect = onSelectDirection,
                        modifier = Modifier.width(126.dp)
                    )
                    CompactFilterChip("calt", enableCalt, { enableCalt = !enableCalt })
                    CompactFilterChip("liga", enableLiga, { enableLiga = !enableLiga })
                    CompactFilterChip("kern", enableKern, { enableKern = !enableKern })
                    CompactFilterChip("pos", enablePos, { enablePos = !enablePos })
                    CompactFilterChip(
                        label = if (vm.isCompilingPreview) "…" else "Verify TTF",
                        selected = false,
                        onClick = onVerifyTtf,
                        outlined = true
                    )
                    CompactSegmentedToggle(
                        options = listOf("Canvas", "HB"),
                        selectedIndex = if (useHarfBuzzFont) 1 else 0,
                        onSelect = onSelectPreviewEngine,
                        modifier = Modifier.width(104.dp)
                    )
                    TutorialHelpButton(
                        onClick = { vm.openTutorial(3) },
                        modifier = Modifier.size(32.dp)
                    )
                }

                stage(Modifier.fillMaxWidth().weight(1f))
            }

            // Right pane: scrollable workstation controls + dense keypad + inline trace
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TutorialTipBanner(
                    text = TutorialTips.TYPE,
                    visible = vm.isTipVisible("type"),
                    onDismiss = { vm.dismissTip("type") },
                    onOpenGuide = { vm.openTutorial(3) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${(fontSizePx * 0.42f).toInt()}pt",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(38.dp)
                    )
                    Slider(
                        value = fontSizePx,
                        onValueChange = { fontSizePx = it },
                        valueRange = 48f..240f,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(
                            "Type text…",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall,
                    singleLine = false,
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (keyRows.isEmpty()) {
                            Text(
                                "No drawn glyphs yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                            )
                        } else {
                            keyRows.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    rowItems.forEach { glyph ->
                                        GlyphKeyCap(
                                            glyph = glyph,
                                            revision = vm.revision,
                                            pathCache = vm.pathCache,
                                            upm = font.upm,
                                            ascent = font.ascent,
                                            descent = font.descent,
                                            project = project,
                                            modifier = Modifier.weight(1f).height(40.dp),
                                            onClick = { text += glyph.displayChar }
                                        )
                                    }
                                    repeat(cols - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            if (drawnGlyphs.size > MAX_INLINE_LANDSCAPE_KEYS) {
                                Text(
                                    text = if (showAllLandscapeKeys) "Show fewer keys"
                                    else "Show all ${drawnGlyphs.size} keys",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .clip(RoundedCornerShape(50))
                                        .clickable { showAllLandscapeKeys = !showAllLandscapeKeys }
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            KeyCap("Space", Modifier.weight(2f), heightDp = 38) { text += " " }
                            IconKeyCap(StudioIcons.ReturnKey, "New line", Modifier.weight(1f), heightDp = 38) { text += "\n" }
                            IconKeyCap(StudioIcons.Backspace, "Backspace", Modifier.weight(1f), heightDp = 38, onClick = onBackspace)
                            IconKeyCap(Icons.Default.Close, "Clear", Modifier.weight(1f), heightDp = 38) { text = "" }
                        }
                    }
                }

                // Inline collapsible Shaping Trace card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showTraceInline = !showTraceInline }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Shaping trace",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                StudioToneBadge(
                                    text = if (traces.size > 1) "${dir.name} · ${traces.size}L" else dir.name,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Icon(
                                imageVector = if (showTraceInline) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (showTraceInline) "Collapse trace" else "Expand trace",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        AnimatedVisibility(
                            visible = showTraceInline,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                            ) {
                                TraceContent(
                                    text = text,
                                    traces = traces,
                                    shapingOrder = project.neography.shapingOrder
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        // Portrait stacked layout
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TutorialTipBanner(
                text = TutorialTips.TYPE,
                visible = vm.isTipVisible("type"),
                onDismiss = { vm.dismissTip("type") },
                onOpenGuide = { vm.openTutorial(3) }
            )

            StudioSegmentedGroup(
                options = listOf("LTR", "RTL", "TTB"),
                selectedIndex = selDirIdx,
                onSelect = onSelectDirection,
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { PillActionChip("Calt", enableCalt, { enableCalt = !enableCalt }) }
                    item { PillActionChip("Liga", enableLiga, { enableLiga = !enableLiga }) }
                    item { PillActionChip("Kern", enableKern, { enableKern = !enableKern }) }
                    item { PillActionChip("Pos", enablePos, { enablePos = !enablePos }) }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactSegmentedToggle(
                        options = listOf("Canvas", "HB"),
                        selectedIndex = if (useHarfBuzzFont) 1 else 0,
                        onSelect = onSelectPreviewEngine,
                        modifier = Modifier.width(114.dp)
                    )
                    OutlinedButton(
                        onClick = onVerifyTtf,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            if (vm.isCompilingPreview) "Compiling…" else "Verify TTF",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    OutlinedButton(
                        onClick = { showTraceSheet = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Trace", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            stage(Modifier.fillMaxWidth().weight(1f))

            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${(fontSizePx * 0.42f).toInt()}pt",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(40.dp)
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
                        placeholder = {
                            Text("Type with system keyboard…")
                        },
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
                            items(drawnGlyphs, key = { it.id }) { glyph ->
                                GlyphKeyCap(
                                    glyph = glyph,
                                    revision = vm.revision,
                                    pathCache = vm.pathCache,
                                    upm = font.upm,
                                    ascent = font.ascent,
                                    descent = font.descent,
                                    project = project,
                                    modifier = Modifier.widthIn(min = 46.dp).height(46.dp),
                                    onClick = { text += glyph.displayChar }
                                )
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
                            IconKeyCap(StudioIcons.Backspace, "Backspace", Modifier.weight(0.9f), onClick = onBackspace)
                            IconKeyCap(Icons.Default.Close, "Clear", Modifier.weight(0.9f)) { text = "" }
                        }
                    }
                }
            }
        }
    }

    if (showTraceSheet && !isLandscape) {
        ModalBottomSheet(onDismissRequest = { showTraceSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Shaping rule trace", style = MaterialTheme.typography.headlineMedium)
                TraceContent(
                    text = text,
                    traces = traces,
                    shapingOrder = project.neography.shapingOrder
                )
            }
        }
    }
}

@Composable
private fun CompactSegmentedToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.height(32.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                        )
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    outlined: Boolean = false
) {
    val bg = when {
        selected -> MaterialTheme.colorScheme.primary
        outlined -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        outlined -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (outlined && !selected) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    } else {
        null
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        border = border,
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GlyphKeyCap(
    glyph: GlyphData,
    revision: Long,
    pathCache: GlyphPathCache,
    upm: Int,
    ascent: Int,
    descent: Int,
    project: GlyphrProject,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
            .pressScale(interaction, 0.90f)
            .clip(RoundedCornerShape(10.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
        ) {
            GlyphThumbnail(
                glyph = glyph,
                revision = revision,
                pathCache = pathCache,
                upm = upm,
                ascent = ascent,
                descent = descent,
                project = project,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun KeyCap(
    label: String,
    modifier: Modifier,
    heightDp: Int = 44,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
            .height(heightDp.dp)
            .pressScale(interaction, 0.90f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun IconKeyCap(
    icon: ImageVector,
    description: String,
    modifier: Modifier,
    heightDp: Int = 44,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
            .height(heightDp.dp)
            .pressScale(interaction, 0.90f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun TraceContent(
    text: String,
    traces: List<ShapingTrace>,
    shapingOrder: List<String>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (text.isEmpty() || traces.isEmpty()) {
            Text(
                "Type text first to inspect the pipeline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            traces.forEachIndexed { idx, trace ->
                if (traces.size > 1) {
                    Text(
                        "Line ${idx + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TraceRow("Raw", trace.raw)
                for (stage in shapingOrder) {
                    when (stage) {
                        "calt" -> TraceRow("calt", trace.afterCalt)
                        "pos" -> TraceRow("pos", trace.afterPos)
                        "liga" -> TraceRow("liga", trace.afterLiga)
                    }
                }
            }
            StudioToneBadge(
                text = "Direction: ${traces.first().direction.name}",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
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
