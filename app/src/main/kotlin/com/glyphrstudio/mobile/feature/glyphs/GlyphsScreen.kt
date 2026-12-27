package com.glyphrstudio.mobile.feature.glyphs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.AppScreen
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.batch.BatchGlyphOps
import com.glyphrstudio.mobile.core.batch.BatchMetricsMode
import com.glyphrstudio.mobile.core.metrics.MetricsOps
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalSemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.SemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.UnicodeBlockPickerSheet
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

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

private data class RangeCoverage(
    val drawnInRanges: Int,
    val totalRangeSlots: Int
) {
    val completionFraction: Float
        get() = if (totalRangeSlots > 0) {
            (drawnInRanges.toFloat() / totalRangeSlots.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

private fun isPrivateUseCodePoint(cp: Int): Boolean =
    cp in 0xE000..0xF8FF || cp in 0xF0000..0x10FFFF

private fun codePointLabel(cp: Int): String =
    if (cp in 0x21..0x7E) String(Character.toChars(cp))
    else "U+${cp.toString(16).uppercase().padStart(4, '0')}"

private fun supportsJoining(itemId: String): Boolean =
    !itemId.startsWith("comp-") && !itemId.startsWith("liga-")

private fun codePointMatchesQuery(cp: Int, id: String, q: String): Boolean {
    if (q.isEmpty()) return true
    val lbl = codePointLabel(cp).lowercase()
    val hex = cp.toString(16).lowercase()
    val uHexPadded = "u+${hex.padStart(4, '0')}"
    val uHex = "u+$hex"
    val xHex = "0x$hex"
    return lbl.contains(q) || id.lowercase().contains(q) ||
        uHexPadded.contains(q) || uHex.contains(q) || xHex.contains(q)
}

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
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape
    val showInspectorPane = isLandscape && layoutInfo.widthDp >= 840
    val sidebarWidth = if (layoutInfo.widthDp >= 840) 216.dp else 196.dp
    val haptic = LocalHapticFeedback.current

    val semantics = LocalSemanticGlyphColors.current
    val cmpBg = MaterialTheme.colorScheme.tertiaryContainer
    val cmpFg = MaterialTheme.colorScheme.onTertiaryContainer
    val drawnBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val emptyBg = MaterialTheme.colorScheme.surfaceContainer
    val inkColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val revision = vm.revision
    val pathCache = vm.pathCache

    val enabledRanges = remember(project.settings.project.characterRanges) {
        project.settings.project.characterRanges.filter { it.enabled && it.end >= it.begin }
    }

    val coverage = remember(revision, enabledRanges) {
        if (enabledRanges.isEmpty()) {
            RangeCoverage(drawnInRanges = 0, totalRangeSlots = 0)
        } else {
            val sorted = enabledRanges
                .map { it.begin to it.end }
                .sortedBy { it.first }
            val merged = ArrayList<Pair<Int, Int>>(sorted.size)
            for ((start, end) in sorted) {
                val last = merged.lastOrNull()
                if (last != null && start.toLong() <= last.second.toLong() + 1L) {
                    merged[merged.lastIndex] = last.first to maxOf(last.second, end)
                } else {
                    merged.add(start to end)
                }
            }
            val totalLong = merged.sumOf { (s, e) -> e.toLong() - s.toLong() + 1L }
            val total = totalLong.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val drawn = if (totalLong <= 20_000L) {
                val seen = HashSet<Int>()
                for (g in project.glyphs.values) {
                    if (g.shapes.isNotEmpty()) {
                        val cp = g.codePoint
                        if (cp != null && merged.any { (s, e) -> cp in s..e }) {
                            seen.add(cp)
                        }
                    }
                }
                seen.size
            } else {
                var count = 0
                for (g in project.glyphs.values) {
                    if (g.shapes.isNotEmpty()) {
                        val cp = g.codePoint
                        if (cp != null && merged.any { (s, e) -> cp in s..e }) {
                            count++
                        }
                    }
                }
                count.coerceAtMost(total)
            }
            RangeCoverage(drawnInRanges = drawn, totalRangeSlots = total)
        }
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

    val sectionCounts = remember(
        enabledRanges,
        unmappedGlyphs.size,
        project.components.size,
        project.positionalAlternatives.size,
        project.contextualAlternatives.size,
        project.ligatures.size
    ) {
        buildList {
            enabledRanges.forEach { add(it.size) }
            if (unmappedGlyphs.isNotEmpty()) add(unmappedGlyphs.size)
            if (project.components.isNotEmpty()) add(project.components.size)
            if (project.positionalAlternatives.isNotEmpty()) add(project.positionalAlternatives.size)
            if (project.contextualAlternatives.isNotEmpty()) add(project.contextualAlternatives.size)
            if (project.ligatures.isNotEmpty()) add(project.ligatures.size)
        }
    }

    var selectedSection by remember(vm.currentProjectId) { mutableIntStateOf(0) }
    val safeSection = selectedSection.coerceIn(0, (sectionLabels.size - 1).coerceAtLeast(0))
    var filterIdx by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var showBlockPicker by remember { mutableStateOf(false) }
    var showNewComponentDialog by remember { mutableStateOf(false) }
    var inspectedItemId by remember(vm.currentProjectId) { mutableStateOf<String?>(null) }
    var multiSelectMode by remember(vm.currentProjectId) { mutableStateOf(false) }
    var selectedIds by remember(vm.currentProjectId) { mutableStateOf<Set<String>>(emptySet()) }
    var activeBatchDialog by remember(vm.currentProjectId) { mutableStateOf<String?>(null) }
    var isRunningBatch by remember(vm.currentProjectId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val posTargets = remember(project.positionalAlternatives) {
        project.positionalAlternatives.values.mapNotNull { it.positional?.target }.toSet()
    }
    val caltTargets = remember(project.contextualAlternatives) {
        project.contextualAlternatives.values.mapNotNull { it.contextual?.target?.takeIf { cp -> cp > 0 } }.toSet()
    }
    val ligaTargets = remember(project.ligatures) {
        project.ligatures.values.flatMap { it.gsub }.toSet()
    }

    val activeRange = if (safeSection < enabledRanges.size) enabledRanges[safeSection] else null
    val q = search.trim().lowercase()
    val directRange = if (filterIdx == 0 && q.isEmpty()) activeRange else null

    val onOpenGlyph = remember(vm) {
        { id: String ->
            vm.ensureGlyphExists(id)
            vm.navigateTo(AppScreen.Draw(id))
        }
    }

    val onToggleMultiSelect = remember(multiSelectMode) {
        {
            if (multiSelectMode) {
                multiSelectMode = false
                selectedIds = emptySet()
            } else {
                multiSelectMode = true
            }
        }
    }

    val onTileClick = remember(vm, multiSelectMode) {
        { id: String ->
            if (multiSelectMode) {
                selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
            } else {
                onOpenGlyph(id)
            }
        }
    }

    val onLongPressGlyph = remember(haptic, isLandscape) {
        { id: String ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (isLandscape) {
                inspectedItemId = id
            }
            multiSelectMode = true
            selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
        }
    }

    val onSelectDrawnInSection: () -> Unit = {
        val sectionDrawn = if (activeRange != null) {
            project.glyphs.values
                .filter { g -> g.shapes.isNotEmpty() && g.codePoint?.let(activeRange::contains) == true }
                .map { it.id }
                .toSet()
        } else {
            when (sectionLabels.getOrNull(safeSection)) {
                "Other" -> unmappedGlyphs.filter { it.shapes.isNotEmpty() }.map { it.id }.toSet()
                "Components" -> project.components.values.filter { it.shapes.isNotEmpty() }.map { it.id }.toSet()
                "Positional" -> project.positionalAlternatives.values.filter { it.shapes.isNotEmpty() }.map { it.id }.toSet()
                "Contextual" -> project.contextualAlternatives.values.filter { it.shapes.isNotEmpty() }.map { it.id }.toSet()
                else -> project.ligatures.values.filter { it.shapes.isNotEmpty() }.map { it.id }.toSet()
            }
        }
        selectedIds = if (sectionDrawn.isNotEmpty()) {
            sectionDrawn
        } else {
            project.glyphs.values.filter { it.shapes.isNotEmpty() }.map { it.id }.toSet()
        }
    }

    fun runBatchMutation(
        targetIds: Set<String>,
        cascadeMetrics: Boolean = false,
        step: (GlyphrProject, String) -> Pair<GlyphrProject, Set<String>>
    ) {
        if (isRunningBatch || targetIds.isEmpty()) return
        val snapshot = vm.currentProject ?: return
        val snapshotProjectId = vm.currentProjectId
        isRunningBatch = true
        scope.launch {
            try {
                val (nextProj, changedIds) = withContext(Dispatchers.Default) {
                    var cur = snapshot
                    val changed = linkedSetOf<String>()
                    for (id in targetIds) {
                        val (updatedProj, ids) = step(cur, id)
                        cur = updatedProj
                        changed.addAll(ids)
                    }
                    if (cascadeMetrics && changed.isNotEmpty()) {
                        val cascaded = linkedSetOf<String>()
                        for (srcId in changed.toList()) {
                            val (cascProj, deps) = MetricsOps.cascadeSidebearingLinks(cur, srcId)
                            cur = cascProj
                            cascaded.addAll(deps)
                        }
                        changed.addAll(cascaded)
                    }
                    cur to changed
                }
                if (vm.currentProjectId == snapshotProjectId) {
                    if (changedIds.isNotEmpty()) {
                        vm.updateProject { nextProj }
                        vm.invalidateItems(changedIds)
                        vm.pathCache.invalidateAll(changedIds)
                    }
                    vm.statusBanner = if (changedIds.isNotEmpty()) {
                        "Updated ${changedIds.size} glyph(s)"
                    } else {
                        "No glyphs changed"
                    }
                }
            } finally {
                isRunningBatch = false
            }
        }
    }

    val slots = remember(revision, safeSection, filterIdx, q, directRange, semantics, cmpBg, cmpFg) {
        if (directRange != null) {
            emptyList()
        } else if (activeRange != null) {
            when (filterIdx) {
                1 -> project.glyphs.values
                    .asSequence()
                    .filter { g -> g.shapes.isNotEmpty() && g.codePoint?.let(activeRange::contains) == true }
                    .sortedBy { it.codePoint ?: Int.MAX_VALUE }
                    .filter { g ->
                        val cp = g.codePoint ?: return@filter false
                        codePointMatchesQuery(cp, g.id, q) || g.name.lowercase().contains(q)
                    }
                    .map { g -> buildCodePointSlot(g.codePoint!!, project, posTargets, caltTargets, ligaTargets, semantics) }
                    .toList()
                3 -> (posTargets + caltTargets + ligaTargets)
                    .asSequence()
                    .filter(activeRange::contains)
                    .sorted()
                    .filter { cp ->
                        codePointMatchesQuery(cp, canonicalGlyphId(cp), q)
                    }
                    .map { cp -> buildCodePointSlot(cp, project, posTargets, caltTargets, ligaTargets, semantics) }
                    .toList()
                else -> (activeRange.begin..activeRange.end)
                    .asSequence()
                    .filter { cp ->
                        val id = canonicalGlyphId(cp)
                        val g = project.glyphs[id]
                        val drawn = g != null && g.shapes.isNotEmpty()
                        val matchFilter = if (filterIdx == 2) !drawn else true
                        if (!matchFilter) return@filter false
                        codePointMatchesQuery(cp, id, q) ||
                            (g != null && g.name.lowercase().contains(q))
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
                    else {
                        GridSlot(
                            g.id,
                            g.name.ifBlank { g.id },
                            g.displayChar.ifEmpty { "◇" },
                            g,
                            null,
                            Color.Transparent,
                            Color.Transparent
                        )
                    }
                }
                "Components" -> project.components.values.map {
                    GridSlot(
                        it.id,
                        it.name.ifBlank { it.id },
                        "◇",
                        it,
                        "CMP",
                        cmpBg,
                        cmpFg
                    )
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
                matchFilter && (
                    q.isEmpty() ||
                        slot.label.lowercase().contains(q) ||
                        slot.id.lowercase().contains(q) ||
                        (slot.glyph != null && slot.glyph.name.lowercase().contains(q))
                    )
            }
        }
    }

    val font = project.settings.font
    val gridState = rememberLazyGridState()
    var filtersVisible by remember { mutableStateOf(true) }

    LaunchedEffect(gridState, isLandscape) {
        if (isLandscape) {
            filtersVisible = true
            return@LaunchedEffect
        }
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

    val resolvedInspectedId = remember(inspectedItemId, revision, safeSection, slots, activeRange) {
        inspectedItemId
            ?: slots.firstOrNull()?.id
            ?: project.glyphs.values.firstOrNull { it.shapes.isNotEmpty() }?.id
            ?: activeRange?.let { canonicalGlyphId(it.begin) }
    }

    val gridMinCell = if (isLandscape) layoutInfo.gridMinCellDp.dp else if (isWide) 84.dp else 78.dp
    val gridPadding = if (isLandscape) {
        PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 16.dp)
    } else {
        PaddingValues(bottom = if (multiSelectMode) 204.dp else 128.dp)
    }

    val glyphGridContent: @Composable (Modifier) -> Unit = { gridModifier ->
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = gridMinCell),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = gridPadding,
            modifier = gridModifier
        ) {
            if (directRange != null) {
                items(
                    count = directRange.size,
                    key = { index -> directRange.begin + index },
                    contentType = { index ->
                        val g = project.glyphs[canonicalGlyphId(directRange.begin + index)]
                        if (g != null && g.shapes.isNotEmpty()) 1 else 0
                    }
                ) { index ->
                    val cp = directRange.begin + index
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
                        isInspected = showInspectorPane && id == resolvedInspectedId,
                        selectionMode = multiSelectMode,
                        isSelected = id in selectedIds,
                        badge = badge,
                        badgeBg = badgeBg,
                        badgeFg = badgeFg,
                        tileBg = if (isDrawn) drawnBg else emptyBg,
                        inkColor = inkColor,
                        mutedColor = mutedColor,
                        accentColor = primaryColor,
                        revision = revision,
                        pathCache = pathCache,
                        project = project,
                        upm = font.upm,
                        ascent = font.ascent,
                        descent = font.descent,
                        onClickId = onTileClick,
                        onLongClickId = onLongPressGlyph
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
                        isInspected = showInspectorPane && slot.id == resolvedInspectedId,
                        selectionMode = multiSelectMode,
                        isSelected = slot.id in selectedIds,
                        badge = slot.badge,
                        badgeBg = slot.badgeBg,
                        badgeFg = slot.badgeFg,
                        tileBg = if (isDrawn) drawnBg else emptyBg,
                        inkColor = inkColor,
                        mutedColor = mutedColor,
                        accentColor = primaryColor,
                        revision = revision,
                        pathCache = pathCache,
                        project = project,
                        upm = font.upm,
                        ascent = font.ascent,
                        descent = font.descent,
                        onClickId = onTileClick,
                        onLongClickId = onLongPressGlyph
                    )
                }
            }
        }
    }

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            LandscapeFilterSidebar(
                search = search,
                onSearchChange = { search = it },
                coverage = coverage,
                sectionLabels = sectionLabels,
                sectionCounts = sectionCounts,
                selectedSection = safeSection,
                onSelectSection = { selectedSection = it },
                filterIdx = filterIdx,
                onSelectFilter = { filterIdx = it },
                multiSelectMode = multiSelectMode,
                onToggleMultiSelect = onToggleMultiSelect,
                onAddBlock = { showBlockPicker = true },
                onAddComponent = { showNewComponentDialog = true },
                modifier = Modifier
                    .width(sidebarWidth)
                    .fillMaxHeight()
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                glyphGridContent(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                AnimatedVisibility(
                    visible = multiSelectMode,
                    enter = expandVertically() + slideInVertically { it / 2 },
                    exit = shrinkVertically() + slideOutVertically { it / 2 }
                ) {
                    BatchActionBar(
                        selectedCount = selectedIds.size,
                        isBusy = isRunningBatch,
                        onSelectDrawn = onSelectDrawnInSection,
                        onClear = { selectedIds = emptySet() },
                        onDone = onToggleMultiSelect,
                        onAction = { activeBatchDialog = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            if (showInspectorPane) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                )
                GlyphQuickInspectorPane(
                    itemId = resolvedInspectedId,
                    project = project,
                    revision = revision,
                    pathCache = pathCache,
                    onDraw = onOpenGlyph,
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                )
            }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = search,
                                onValueChange = { search = it },
                                placeholder = { Text("Search U+E000, A, name…") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = if (search.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { search = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear")
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (multiSelectMode) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onToggleMultiSelect)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = StudioIcons.MultiSelect,
                                        contentDescription = if (multiSelectMode) "Exit multi-select" else "Select",
                                        tint = if (multiSelectMode) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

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

                glyphGridContent(Modifier.fillMaxSize())
            }

            AnimatedVisibility(
                visible = multiSelectMode,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(contentPadding)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 88.dp)
            ) {
                BatchActionBar(
                    selectedCount = selectedIds.size,
                    isBusy = isRunningBatch,
                    onSelectDrawn = onSelectDrawnInSection,
                    onClear = { selectedIds = emptySet() },
                    onDone = onToggleMultiSelect,
                    onAction = { activeBatchDialog = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    when (activeBatchDialog) {
        "transform" -> BatchTransformDialog(
            count = selectedIds.size,
            onDismiss = { activeBatchDialog = null },
            onApply = { scaleX, scaleY, keepStroke, slantDeg, shiftX, shiftY ->
                val ids = selectedIds
                activeBatchDialog = null
                runBatchMutation(ids) { cur, id ->
                    val g = cur.getItem(id) ?: return@runBatchMutation cur to emptySet()
                    val updated = BatchGlyphOps.transformGlyph(
                        glyph = g,
                        project = cur,
                        scaleX = scaleX,
                        scaleY = scaleY,
                        keepStrokeWidth = keepStroke,
                        slantDeg = slantDeg,
                        shiftX = shiftX,
                        shiftY = shiftY
                    )
                    if (updated != g) cur.withUpdatedItem(updated) to setOf(id)
                    else cur to emptySet()
                }
            }
        )
        "outline" -> BatchOutlineDialog(
            count = selectedIds.size,
            onDismiss = { activeBatchDialog = null },
            onApply = { removeOverlap, addExtrema, fixWinding, roundInteger ->
                val ids = selectedIds
                activeBatchDialog = null
                runBatchMutation(ids) { cur, id ->
                    val g = cur.getItem(id) ?: return@runBatchMutation cur to emptySet()
                    val updated = BatchGlyphOps.outlineCleanupGlyph(
                        glyph = g,
                        project = cur,
                        removeOverlap = removeOverlap,
                        addExtrema = addExtrema,
                        fixWinding = fixWinding,
                        roundInteger = roundInteger
                    )
                    if (updated != g) cur.withUpdatedItem(updated) to setOf(id)
                    else cur to emptySet()
                }
            }
        )
        "metrics" -> BatchMetricsDialog(
            count = selectedIds.size,
            onDismiss = { activeBatchDialog = null },
            onApply = { mode, value ->
                val ids = selectedIds
                activeBatchDialog = null
                runBatchMutation(ids, cascadeMetrics = true) { cur, id ->
                    val g = cur.getItem(id) ?: return@runBatchMutation cur to emptySet()
                    val updated = BatchGlyphOps.metricsGlyph(
                        glyph = g,
                        project = cur,
                        mode = mode,
                        value = value
                    )
                    if (updated != g) cur.withUpdatedItem(updated) to setOf(id)
                    else cur to emptySet()
                }
            }
        )
        "composite" -> BatchCompositeDialog(
            project = project,
            selectedIds = selectedIds,
            pathCache = pathCache,
            revision = revision,
            onDismiss = { activeBatchDialog = null },
            onGenerate = { targets, preferredAnchor ->
                activeBatchDialog = null
                val targetSet = targets.map { it.first }.toSet()
                val targetMap = targets.associateBy { it.first }
                runBatchMutation(targetSet) { cur, tid ->
                    val (_, baseId, markId) = targetMap[tid] ?: return@runBatchMutation cur to emptySet()
                    val generated = BatchGlyphOps.generateCompositeGlyph(
                        targetId = tid,
                        baseId = baseId,
                        markId = markId,
                        project = cur,
                        preferredAnchor = preferredAnchor
                    )
                    if (generated != null) cur.withUpdatedItem(generated) to setOf(tid)
                    else cur to emptySet()
                }
            }
        )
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

@Composable
private fun LandscapeFilterSidebar(
    search: String,
    onSearchChange: (String) -> Unit,
    coverage: RangeCoverage,
    sectionLabels: List<String>,
    sectionCounts: List<Int>,
    selectedSection: Int,
    onSelectSection: (Int) -> Unit,
    filterIdx: Int,
    onSelectFilter: (Int) -> Unit,
    multiSelectMode: Boolean,
    onToggleMultiSelect: () -> Unit,
    onAddBlock: () -> Unit,
    onAddComponent: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Glyphs",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 2.dp)
            )
            Surface(
                shape = CircleShape,
                color = if (multiSelectMode) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleMultiSelect)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = StudioIcons.MultiSelect,
                        contentDescription = if (multiSelectMode) "Exit multi-select" else "Select",
                        tint = if (multiSelectMode) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = onSearchChange,
            placeholder = { Text("Search…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = if (search.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Clear",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            } else null,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        )

        // Compact coverage bar
        val pct = (coverage.completionFraction * 100f).roundToInt()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${coverage.drawnInRanges} / ${coverage.totalRangeSlots}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(coverage.completionFraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }

        // Quick actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SidebarCompactChip(
                label = "+ Block",
                selected = false,
                onClick = onAddBlock,
                modifier = Modifier.weight(1f)
            )
            SidebarCompactChip(
                label = "+ Comp",
                selected = false,
                onClick = onAddComponent,
                modifier = Modifier.weight(1f)
            )
        }

        // Filter 2x2 grid for compact sidebars
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = "Filter",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                SidebarCompactChip(
                    label = FilterOptions[0],
                    selected = filterIdx == 0,
                    onClick = { onSelectFilter(0) },
                    modifier = Modifier.weight(1f)
                )
                SidebarCompactChip(
                    label = FilterOptions[1],
                    selected = filterIdx == 1,
                    onClick = { onSelectFilter(1) },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                SidebarCompactChip(
                    label = FilterOptions[2],
                    selected = filterIdx == 2,
                    onClick = { onSelectFilter(2) },
                    modifier = Modifier.weight(1f)
                )
                SidebarCompactChip(
                    label = FilterOptions[3],
                    selected = filterIdx == 3,
                    onClick = { onSelectFilter(3) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Vertical section / range list
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Sections",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            sectionLabels.forEachIndexed { idx, label ->
                val selected = selectedSection == idx
                val count = sectionCounts.getOrNull(idx) ?: 0
                val bg = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainer
                val fg = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .clickable { onSelectSection(idx) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (count > 0) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = fg.copy(alpha = if (selected) 0.85f else 0.65f),
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarCompactChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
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

@Composable
private fun GlyphQuickInspectorPane(
    itemId: String?,
    project: GlyphrProject,
    revision: Long,
    pathCache: GlyphPathCache,
    onDraw: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val font = project.settings.font
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Inspector",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (itemId == null) {
            Text(
                text = "Long-press a tile to select & preview it here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }

        val item = project.getItem(itemId)
        val joining = project.neography.joiningTypes[itemId] ?: JoiningType.NON
        val isDrawn = item != null && item.shapes.isNotEmpty()
        val cp = item?.codePoint ?: if (itemId.startsWith("glyph-")) {
            parseCodePointToken(itemId.removePrefix("glyph-"))
        } else null
        val hexText = if (cp != null) "U+${cp.toString(16).uppercase().padStart(4, '0')}" else item?.hexLabel ?: itemId
        val fallback = if (!isDrawn && cp != null && cp in 0x21..0x10FFFF && !isPrivateUseCodePoint(cp)) {
            String(Character.toChars(cp))
        } else ""
        val advWidth = (item?.advanceWidth ?: font.resolvedDefaultAdvanceWidth()).roundToInt()

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (isDrawn) MaterialTheme.colorScheme.surfaceContainerLowest
            else MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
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
                        modifier = Modifier.size(76.dp)
                    )
                } else if (fallback.isNotEmpty()) {
                    Text(
                        text = fallback,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    )
                } else {
                    Text(
                        text = "Empty",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val displayName = item?.name.orEmpty().ifBlank { hexText }
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = hexText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            InspectorRow("Advance", "$advWidth")
            if (supportsJoining(itemId)) {
                InspectorRow("Joining", joining.name)
            }
            InspectorRow("Shapes", "${item?.shapes?.size ?: 0}")
        }

        Button(
            onClick = { onDraw(itemId) },
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = StudioIcons.ToolPen,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("Draw", fontWeight = FontWeight.SemiBold)
        }

        Text(
            text = "Long-press any tile to select & inspect.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun BatchActionBar(
    selectedCount: Int,
    isBusy: Boolean,
    onSelectDrawn: () -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
    onAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasSelection = selectedCount > 0 && !isBusy
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$selectedCount selected",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isBusy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TextButton(
                        enabled = !isBusy,
                        onClick = onSelectDrawn,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Drawn", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        enabled = selectedCount > 0 && !isBusy,
                        onClick = onClear,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        enabled = !isBusy,
                        onClick = onDone,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Done", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BatchBarPill(
                    label = "Transform",
                    icon = StudioIcons.Resize,
                    enabled = hasSelection,
                    onClick = { onAction("transform") }
                )
                BatchBarPill(
                    label = "Outline",
                    icon = StudioIcons.Cleanup,
                    enabled = hasSelection,
                    onClick = { onAction("outline") }
                )
                BatchBarPill(
                    label = "Metrics",
                    icon = StudioIcons.AutoSpace,
                    enabled = hasSelection,
                    onClick = { onAction("metrics") }
                )
                BatchBarPill(
                    label = "Composite",
                    icon = StudioIcons.Component,
                    enabled = !isBusy,
                    onClick = { onAction("composite") }
                )
            }
        }
    }
}

@Composable
private fun BatchBarPill(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        modifier = Modifier.height(40.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun InspectorRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * Flat, single-layer clipped tile (no Surface elevation shadow pass or double clip)
 * with zero unstable ViewModel capture for smooth 60–120 fps grid scrolling.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlyphTile(
    id: String,
    label: String,
    fallbackChar: String,
    glyph: GlyphData?,
    isDrawn: Boolean,
    isInspected: Boolean,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    badge: String?,
    badgeBg: Color,
    badgeFg: Color,
    tileBg: Color,
    inkColor: Color,
    mutedColor: Color,
    accentColor: Color,
    revision: Long,
    pathCache: GlyphPathCache,
    project: GlyphrProject,
    upm: Int,
    ascent: Int,
    descent: Int,
    onClickId: (String) -> Unit,
    onLongClickId: (String) -> Unit
) {
    val borderMod = when {
        selectionMode && isSelected -> Modifier.border(2.dp, accentColor, TileShape)
        isInspected -> Modifier.border(1.5.dp, accentColor, TileShape)
        else -> Modifier
    }
    Box(
        modifier = Modifier
            .aspectRatio(0.92f)
            .clip(TileShape)
            .background(tileBg)
            .then(borderMod)
            .combinedClickable(
                onClick = { onClickId(id) },
                onLongClick = { onLongClickId(id) }
            )
            .padding(5.dp)
    ) {
        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) accentColor
                        else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f)
                    )
                    .border(
                        width = if (isSelected) 0.dp else 1.5.dp,
                        color = if (isSelected) Color.Transparent else mutedColor.copy(alpha = 0.5f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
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
            Spacer(Modifier.height(1.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (glyph != null && glyph.shapes.isNotEmpty()) {
                    GlyphThumbnail(
                        glyph = glyph,
                        revision = revision,
                        pathCache = pathCache,
                        tint = inkColor,
                        upm = upm,
                        ascent = ascent,
                        descent = descent,
                        project = project,
                        modifier = Modifier.size(44.dp)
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
                        modifier = Modifier.size(32.dp),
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
