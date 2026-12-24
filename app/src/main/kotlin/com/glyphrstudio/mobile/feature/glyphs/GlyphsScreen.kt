package com.glyphrstudio.mobile.feature.glyphs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.AppScreen
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalSemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.SemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.UnicodeBlockPickerSheet
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache

private val TileShape = RoundedCornerShape(16.dp)
private val FilterOptions = listOf("All", "Drawn", "Empty", "Rules")
private const val MAX_EMPTY_SCAN = 2048

private data class GridSlot(
    val id: String,
    val label: String,
    val fallbackChar: String,
    val glyph: GlyphData?,
    val badge: String?,
    val badgeBg: Color,
    val badgeFg: Color
)

private fun isPrivateUseCodePoint(cp: Int): Boolean =
    cp in 0xE000..0xF8FF || cp in 0xF0000..0x10FFFF

private fun codePointLabel(cp: Int): String =
    if (cp in 0x21..0x7E) String(Character.toChars(cp))
    else "U+${cp.toString(16).uppercase().padStart(4, '0')}"

private fun buildCodePointSlot(
    cp: Int,
    project: GlyphrProject,
    posTargets: Set<Int>,
    caltTargets: Set<Int>,
    ligaTargets: Set<Int>,
    semantics: SemanticGlyphColors
): GridSlot {
    val id = canonicalGlyphId(cp)
    val glyph = project.glyphs[id]
    val badge: String?
    val bg: Color
    val fg: Color
    when {
        cp in posTargets -> {
            badge = "P"; bg = semantics.positionalContainer; fg = semantics.onPositionalContainer
        }
        cp in caltTargets -> {
            badge = "C"; bg = semantics.contextualContainer; fg = semantics.onContextualContainer
        }
        cp in ligaTargets -> {
            badge = "L"; bg = semantics.ligatureContainer; fg = semantics.onLigatureContainer
        }
        else -> {
            badge = null; bg = Color.Transparent; fg = Color.Transparent
        }
    }
    val isDrawn = glyph != null && glyph.shapes.isNotEmpty()
    // Never render raw Android system-font fallback glyphs (CJK) for empty PUA slots
    val fallback = if (!isDrawn && cp in 0x21..0x10FFFF && !isPrivateUseCodePoint(cp)) {
        String(Character.toChars(cp))
    } else ""
    val label = if (cp in 0x21..0x7E && fallback.isNotEmpty()) fallback else codePointLabel(cp)
    return GridSlot(id, label, fallback, glyph, badge, bg, fg)
}

@Composable
fun GlyphsScreen(
    vm: StudioViewModel,
    isWide: Boolean,
    contentPadding: PaddingValues
) {
    val project = vm.currentProject ?: return
    val semantics = LocalSemanticGlyphColors.current
    val cmpBg = MaterialTheme.colorScheme.tertiaryContainer
    val cmpFg = MaterialTheme.colorScheme.onTertiaryContainer
    val drawnBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val emptyBg = MaterialTheme.colorScheme.surfaceContainer
    val inkColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val revision = vm.revision
    val pathCache = vm.pathCache

    val enabledRanges = remember(project.settings.project.characterRanges) {
        project.settings.project.characterRanges.filter { it.enabled && it.end >= it.begin }
    }

    val unmappedGlyphs = remember(revision, enabledRanges) {
        project.glyphs.values
            .filter { g ->
                val cp = g.codePoint
                cp == null || enabledRanges.none { r -> r.contains(cp) }
            }
            .sortedBy { it.codePoint ?: Int.MAX_VALUE }
    }

    val sectionLabels = remember(
        enabledRanges,
        unmappedGlyphs.size,
        project.components.size,
        project.positionalAlternatives.size,
        project.contextualAlternatives.size,
        project.ligatures.size
    ) {
        buildList {
            enabledRanges.forEach { add(it.name.ifBlank { "Range" }) }
            if (unmappedGlyphs.isNotEmpty()) add("Other")
            if (project.components.isNotEmpty()) add("Components")
            if (project.positionalAlternatives.isNotEmpty()) add("Positional")
            if (project.contextualAlternatives.isNotEmpty()) add("Contextual")
            if (project.ligatures.isNotEmpty()) add("Ligatures")
        }
    }

    var selectedSection by remember(vm.currentProjectId) { mutableIntStateOf(0) }
    val safeSection = selectedSection.coerceIn(0, (sectionLabels.size - 1).coerceAtLeast(0))
    var filterIdx by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var showBlockPicker by remember { mutableStateOf(false) }
    var showNewComponentDialog by remember { mutableStateOf(false) }

    val posTargets = remember(project.positionalAlternatives) {
        project.positionalAlternatives.values.mapNotNull { it.positional?.target }.toSet()
    }
    val caltTargets = remember(project.contextualAlternatives) {
        project.contextualAlternatives.values.mapNotNull { it.contextual?.target }.toSet()
    }
    val ligaTargets = remember(project.ligatures) {
        project.ligatures.values.flatMap { it.gsub }.toSet()
    }

    val activeRange = if (safeSection < enabledRanges.size) enabledRanges[safeSection] else null
    val q = search.trim().lowercase()
    val useDirectRangeGrid = activeRange != null && filterIdx == 0 && q.isEmpty()

    val onOpenGlyph = remember(vm) {
        { id: String ->
            vm.ensureGlyphExists(id)
            vm.navigateTo(AppScreen.Draw(id))
        }
    }

    val slots = remember(revision, safeSection, filterIdx, q, useDirectRangeGrid) {
        if (useDirectRangeGrid) {
            emptyList()
        } else if (activeRange != null) {
            when (filterIdx) {
                1 -> project.glyphs.values
                    .asSequence()
                    .filter { g -> g.shapes.isNotEmpty() && g.codePoint?.let(activeRange::contains) == true }
                    .sortedBy { it.codePoint ?: Int.MAX_VALUE }
                    .map { g -> buildCodePointSlot(g.codePoint!!, project, posTargets, caltTargets, ligaTargets, semantics) }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.id.lowercase().contains(q) }
                    .toList()
                3 -> (posTargets + caltTargets + ligaTargets)
                    .asSequence()
                    .filter(activeRange::contains)
                    .sorted()
                    .map { cp -> buildCodePointSlot(cp, project, posTargets, caltTargets, ligaTargets, semantics) }
                    .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.id.lowercase().contains(q) }
                    .toList()
                else -> (activeRange.begin..activeRange.end)
                    .asSequence()
                    .filter { cp ->
                        val g = project.glyphs[canonicalGlyphId(cp)]
                        val drawn = g != null && g.shapes.isNotEmpty()
                        val matchFilter = if (filterIdx == 2) !drawn else true
                        if (!matchFilter) return@filter false
                        if (q.isEmpty()) true
                        else {
                            val lbl = codePointLabel(cp).lowercase()
                            lbl.contains(q) || canonicalGlyphId(cp).lowercase().contains(q)
                        }
                    }
                    .take(MAX_EMPTY_SCAN)
                    .map { cp -> buildCodePointSlot(cp, project, posTargets, caltTargets, ligaTargets, semantics) }
                    .toList()
            }
        } else {
            val raw: List<GridSlot> = when (sectionLabels.getOrNull(safeSection)) {
                "Other" -> unmappedGlyphs.map { g ->
                    val cp = g.codePoint
                    if (cp != null) buildCodePointSlot(cp, project, posTargets, caltTargets, ligaTargets, semantics)
                    else GridSlot(g.id, g.name.ifBlank { g.id }, g.displayChar.ifEmpty { "◇" }, g, null, Color.Transparent, Color.Transparent)
                }
                "Components" -> project.components.values.map {
                    GridSlot(it.id, it.name.ifBlank { it.id }, "◇", it, "CMP", cmpBg, cmpFg)
                }
                "Positional" -> project.positionalAlternatives.values.map {
                    GridSlot(
                        it.id,
                        it.positional?.position?.take(4)?.uppercase() ?: "POS",
                        it.displayChar.ifEmpty { "◇" },
                        it,
                        "POS",
                        semantics.positionalContainer,
                        semantics.onPositionalContainer
                    )
                }
                "Contextual" -> project.contextualAlternatives.values.map {
                    GridSlot(
                        it.id,
                        it.hexLabel,
                        it.displayChar.ifEmpty { "◇" },
                        it,
                        "ALT",
                        semantics.contextualContainer,
                        semantics.onContextualContainer
                    )
                }
                else -> project.ligatures.values.map {
                    GridSlot(
                        it.id,
                        it.id.removePrefix("liga-"),
                        "ﬁ",
                        it,
                        "LIG",
                        semantics.ligatureContainer,
                        semantics.onLigatureContainer
                    )
                }
            }
            raw.filter { slot ->
                val drawn = slot.glyph != null && slot.glyph.shapes.isNotEmpty()
                val matchFilter = when (filterIdx) {
                    1 -> drawn
                    2 -> !drawn
                    3 -> slot.badge != null
                    else -> true
                }
                matchFilter && (q.isEmpty() || slot.label.lowercase().contains(q) || slot.id.lowercase().contains(q))
            }
        }
    }

    val font = project.settings.font
    val gridState = rememberLazyGridState()
    var filtersVisible by remember { mutableStateOf(true) }

    LaunchedEffect(gridState) {
        var prevIdx = 0
        var prevOffset = 0
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (idx, off) ->
                val scrollingDown = idx > prevIdx || (idx == prevIdx && off > prevOffset + 24)
                val scrollingUp = idx < prevIdx || (idx == prevIdx && off < prevOffset - 24)
                if (idx == 0 && off < 16) {
                    filtersVisible = true
                } else if (scrollingDown) {
                    filtersVisible = false
                } else if (scrollingUp) {
                    filtersVisible = true
                }
                prevIdx = idx
                prevOffset = off
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = filtersVisible,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search U+E000…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(sectionLabels) { idx, label ->
                        PillActionChip(
                            label = label,
                            selected = safeSection == idx,
                            onClick = { selectedSection = idx }
                        )
                    }
                    item {
                        PillActionChip(
                            label = "+ Block",
                            selected = false,
                            onClick = { showBlockPicker = true }
                        )
                    }
                    item {
                        PillActionChip(
                            label = "+ Comp",
                            selected = false,
                            onClick = { showNewComponentDialog = true }
                        )
                    }
                }

                StudioSegmentedGroup(
                    options = FilterOptions,
                    selectedIndex = filterIdx,
                    onSelect = { filterIdx = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = if (isWide) 84.dp else 78.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 128.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (filterIdx == 0 && q.isEmpty() && activeRange != null) {
                items(
                    count = activeRange.size,
                    key = { index -> activeRange.begin + index },
                    contentType = { index ->
                        val g = project.glyphs[canonicalGlyphId(activeRange.begin + index)]
                        if (g != null && g.shapes.isNotEmpty()) 1 else 0
                    }
                ) { index ->
                    val cp = activeRange.begin + index
                    val id = canonicalGlyphId(cp)
                    val glyph = project.glyphs[id]
                    val isDrawn = glyph != null && glyph.shapes.isNotEmpty()
                    val badge = when {
                        cp in posTargets -> "P"
                        cp in caltTargets -> "C"
                        cp in ligaTargets -> "L"
                        else -> null
                    }
                    val badgeBg = when (badge) {
                        "P" -> semantics.positionalContainer
                        "C" -> semantics.contextualContainer
                        "L" -> semantics.ligatureContainer
                        else -> Color.Transparent
                    }
                    val badgeFg = when (badge) {
                        "P" -> semantics.onPositionalContainer
                        "C" -> semantics.onContextualContainer
                        "L" -> semantics.onLigatureContainer
                        else -> Color.Transparent
                    }
                    val label = remember(cp) { codePointLabel(cp) }
                    val fallback = remember(cp, isDrawn) {
                        if (!isDrawn && cp in 0x21..0x10FFFF && !isPrivateUseCodePoint(cp)) {
                            String(Character.toChars(cp))
                        } else ""
                    }
                    GlyphTile(
                        id = id,
                        label = label,
                        fallbackChar = fallback,
                        glyph = glyph,
                        isDrawn = isDrawn,
                        badge = badge,
                        badgeBg = badgeBg,
                        badgeFg = badgeFg,
                        tileBg = if (isDrawn) drawnBg else emptyBg,
                        inkColor = inkColor,
                        mutedColor = mutedColor,
                        revision = revision,
                        pathCache = pathCache,
                        project = project,
                        upm = font.upm,
                        ascent = font.ascent,
                        descent = font.descent,
                        onClickId = onOpenGlyph
                    )
                }
            } else {
                items(
                    items = slots,
                    key = { it.id },
                    contentType = { if (it.glyph != null && it.glyph.shapes.isNotEmpty()) 1 else 0 }
                ) { slot ->
                    val isDrawn = slot.glyph != null && slot.glyph.shapes.isNotEmpty()
                    GlyphTile(
                        id = slot.id,
                        label = slot.label,
                        fallbackChar = slot.fallbackChar,
                        glyph = slot.glyph,
                        isDrawn = isDrawn,
                        badge = slot.badge,
                        badgeBg = slot.badgeBg,
                        badgeFg = slot.badgeFg,
                        tileBg = if (isDrawn) drawnBg else emptyBg,
                        inkColor = inkColor,
                        mutedColor = mutedColor,
                        revision = revision,
                        pathCache = pathCache,
                        project = project,
                        upm = font.upm,
                        ascent = font.ascent,
                        descent = font.descent,
                        onClickId = onOpenGlyph
                    )
                }
            }
        }
    }

    if (showBlockPicker) {
        UnicodeBlockPickerSheet(
            activeRanges = project.settings.project.characterRanges,
            onAddRange = { vm.addRange(it) },
            onRemoveRange = { b, e -> vm.removeRange(b, e) },
            onDismiss = { showBlockPicker = false }
        )
    }

    if (showNewComponentDialog) {
        var compName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewComponentDialog = false },
            title = { Text("New component") },
            text = {
                OutlinedTextField(
                    value = compName,
                    onValueChange = { compName = it },
                    label = { Text("Component / radical name") },
                    placeholder = { Text("Stem") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = vm.createComponent(compName.ifBlank { "Component ${project.components.size + 1}" })
                        showNewComponentDialog = false
                        if (id != null) vm.navigateTo(AppScreen.Draw(id))
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewComponentDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Flat, single-layer clipped tile (no Surface elevation shadow pass or double clip)
 * with zero unstable ViewModel capture for smooth 60–120 fps grid scrolling.
 */
@Composable
private fun GlyphTile(
    id: String,
    label: String,
    fallbackChar: String,
    glyph: GlyphData?,
    isDrawn: Boolean,
    badge: String?,
    badgeBg: Color,
    badgeFg: Color,
    tileBg: Color,
    inkColor: Color,
    mutedColor: Color,
    revision: Long,
    pathCache: GlyphPathCache,
    project: GlyphrProject,
    upm: Int,
    ascent: Int,
    descent: Int,
    onClickId: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(0.92f)
            .clip(TileShape)
            .background(tileBg)
            .clickable { onClickId(id) }
            .padding(6.dp)
    ) {
        if (badge != null) {
            StudioToneBadge(
                text = badge,
                containerColor = badgeBg,
                contentColor = badgeFg,
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(2.dp))
            if (isDrawn && glyph != null) {
                GlyphThumbnail(
                    glyph = glyph,
                    revision = revision,
                    pathCache = pathCache,
                    tint = inkColor,
                    upm = upm,
                    ascent = ascent,
                    descent = descent,
                    project = project,
                    modifier = Modifier.size(46.dp)
                )
            } else if (fallbackChar.isNotEmpty()) {
                Text(
                    text = fallbackChar,
                    style = MaterialTheme.typography.headlineMedium,
                    color = mutedColor.copy(alpha = 0.42f)
                )
            } else {
                // Clean dashed empty-slot placeholder (no random CJK fallback characters!)
                Box(
                    modifier = Modifier.size(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRoundRect(
                            color = mutedColor.copy(alpha = 0.25f),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                            style = Stroke(
                                width = 1.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
                            )
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = mutedColor.copy(alpha = 0.35f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = mutedColor,
                fontWeight = if (isDrawn) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
