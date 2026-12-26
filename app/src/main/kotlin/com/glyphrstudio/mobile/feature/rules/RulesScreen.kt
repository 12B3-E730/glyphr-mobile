package com.glyphrstudio.mobile.feature.rules

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.AppScreen
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.ContextualRuleData
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.NeographyPresets
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.opentype.CompiledLookupInfo
import com.glyphrstudio.mobile.core.opentype.CompiledOpenType
import com.glyphrstudio.mobile.core.opentype.CompilerDiagnostic
import com.glyphrstudio.mobile.core.opentype.DiagnosticSeverity
import com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.feature.tutorial.TutorialHelpButton
import com.glyphrstudio.mobile.feature.tutorial.TutorialTipBanner
import com.glyphrstudio.mobile.feature.tutorial.TutorialTips
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalSemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.SemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.StudioEmptyState
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioMotion
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val RULE_TABS = listOf("Sequence", "Context", "Anchors", "Spacing", "Classes", "FEA")

private sealed interface RuleEditTarget {
    data class Sequence(val liga: GlyphData, val featureTag: String) : RuleEditTarget
    data class Context(val rule: GlyphData) : RuleEditTarget
    data class Anchor(val itemId: String, val anchor: GlyphAnchorData) : RuleEditTarget
    data class Spacing(val id: String, val data: KernGroupData) : RuleEditTarget
    data class GlyphClass(val name: String, val expr: String, val members: List<Int>) : RuleEditTarget
}

internal fun formatEditableSlot(raw: String): String {
    val trimmed = raw.trim()
    val cp = com.glyphrstudio.mobile.core.model.parseCodePointToken(trimmed)
    return if (cp != null && cp in 0x21..0x7E) String(Character.toChars(cp)) else trimmed
}

internal fun formatEditableSlots(slots: List<String>): String =
    slots.joinToString(" ") { formatEditableSlot(it) }

private fun formatEditableCodes(codes: List<Int>): String =
    codes.filter { it in 0..0x10FFFF }.joinToString(" ") { cp ->
        if (cp in 0x21..0x7E) String(Character.toChars(cp))
        else "U+${cp.toString(16).uppercase().padStart(4, '0')}"
    }

private fun ruleTabTitle(tab: Int): String = when (tab) {
    0 -> "Sequence → Glyph"
    1 -> "Context Swap & Forms"
    2 -> "Anchor Drop"
    3 -> "Spacing & Shift"
    4 -> "Glyph Classes"
    else -> "Raw .fea & Output"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(
    vm: StudioViewModel,
    contentPadding: PaddingValues
) {
    val project = vm.currentProject ?: return
    val semantics = LocalSemanticGlyphColors.current
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape
    var subTab by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<RuleEditTarget?>(null) }
    var showKernCanvas by remember { mutableStateOf(false) }
    var activeKernId by remember { mutableStateOf<String?>(null) }
    var anchorPresetItemId by remember { mutableStateOf<String?>(null) }

    val universe = remember(vm.revision) {
        (project.glyphs.values.mapNotNull { it.codePoint }.filter { it > 0 } +
            project.neography.classes.values.flatten()).distinct()
    }
    // Compile preview off the main thread so huge fonts never freeze the Rules screen!
    val shouldCompile = isLandscape || subTab == 4 || subTab == 5
    val compiledPreview by produceState<CompiledOpenType?>(initialValue = null, vm.revision, shouldCompile) {
        value = if (shouldCompile) {
            withContext(Dispatchers.Default) { OpenTypeCompiler.compile(project) }
        } else null
    }
    val tabCounts = remember(vm.revision) {
        listOf(
            project.ligatures.size,
            project.contextualAlternatives.size + project.positionalAlternatives.size,
            project.neography.anchors.values.sumOf { it.size },
            project.kerning.size,
            (project.neography.classes.keys + project.neography.classExpressions.keys).distinct().size,
            0
        )
    }
    val tipVisible = vm.isTipVisible("rules")
    val onOpenAdd: () -> Unit = {
        if (subTab == 5) subTab = 0
        if (subTab == 3) {
            activeKernId = null
            showKernCanvas = true
        } else {
            anchorPresetItemId = null
            editTarget = null
            showAddDialog = true
        }
    }
    val onEditTarget: (RuleEditTarget) -> Unit = { target ->
        if (target is RuleEditTarget.Spacing) {
            activeKernId = target.id
            showKernCanvas = true
        } else {
            anchorPresetItemId = null
            editTarget = target
            showAddDialog = true
        }
    }
    val onAddAnchorForItem: (String) -> Unit = { itemId ->
        anchorPresetItemId = itemId
        editTarget = null
        subTab = 2
        showAddDialog = true
    }
    val mergedClassKeys = remember(project.neography.classes, project.neography.classExpressions, compiledPreview) {
        val out = linkedMapOf<String, List<Int>>()
        out.putAll(project.neography.classes)
        project.neography.classExpressions.filterValues { it.isNotBlank() }.keys.forEach { k ->
            out.putIfAbsent(k, emptyList())
        }
        val cpByName = compiledPreview?.glyphs
            ?.mapNotNull { g -> g.unicode?.takeIf { it > 0 }?.let { g.name to it } }
            ?.toMap()
            .orEmpty()
        compiledPreview?.resolvedClasses?.forEach { (k, names) ->
            if (names.isNotEmpty() && out[k].isNullOrEmpty()) {
                val cps = names.mapNotNull { cpByName[it] }.distinct()
                if (cps.isNotEmpty()) out[k] = cps
            }
        }
        out
    }

    if (isLandscape) {
        val railWidth = if (layoutInfo.isCompactLandscape) 164.dp else 184.dp
        val inspectorWidth = if (layoutInfo.isCompactLandscape) 240.dp else 300.dp
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            RulesLandscapeRail(
                subTab = subTab,
                tabCounts = tabCounts,
                diagnosticCount = compiledPreview?.diagnostics?.size ?: 0,
                errorCount = compiledPreview?.diagnostics?.count { it.severity == DiagnosticSeverity.ERROR } ?: 0,
                semantics = semantics,
                compact = layoutInfo.isCompactLandscape,
                width = railWidth,
                onSelectTab = { subTab = it },
                onAdd = onOpenAdd,
                onOpenGuide = { vm.openTutorial(2) }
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
                AnimatedVisibility(
                    visible = tipVisible,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Spacer(Modifier.height(8.dp))
                }
                TutorialTipBanner(
                    text = TutorialTips.RULES,
                    visible = tipVisible,
                    onDismiss = { vm.dismissTip("rules") },
                    onOpenGuide = { vm.openTutorial(2) },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                AnimatedContent(
                    targetState = subTab,
                    transitionSpec = {
                        val forward = targetState > initialState
                        (fadeIn(tween(150)) + slideInHorizontally(tween(180)) { if (forward) it / 8 else -it / 8 }) togetherWith
                            (fadeOut(tween(110)) + slideOutHorizontally(tween(140)) { if (forward) -it / 10 else it / 10 })
                    },
                    label = "ruleTabLandscape",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { currentTab ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rulesTabItems(
                            currentTab = currentTab,
                            showHeaderAddButton = false,
                            project = project,
                            vm = vm,
                            semantics = semantics,
                            compiledPreview = compiledPreview,
                            mergedClasses = mergedClassKeys,
                            universe = universe,
                            onAdd = onOpenAdd,
                            onEdit = onEditTarget,
                            onAddAnchorForItem = onAddAnchorForItem
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            )
            RulesInspectorPane(
                compiledPreview = compiledPreview,
                semantics = semantics,
                compact = layoutInfo.isCompactLandscape,
                width = inspectorWidth,
                onOpenFea = { subTab = 5 }
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(RULE_TABS) { idx, label ->
                        PillActionChip(
                            label = label,
                            selected = subTab == idx,
                            onClick = { subTab = idx },
                            count = tabCounts[idx].takeIf { it > 0 && idx != 5 }
                        )
                    }
                }
                TutorialHelpButton(
                    onClick = { vm.openTutorial(2) },
                    modifier = Modifier.size(36.dp)
                )
            }
            AnimatedVisibility(
                visible = tipVisible,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Spacer(Modifier.height(8.dp))
            }
            TutorialTipBanner(
                text = TutorialTips.RULES,
                visible = tipVisible,
                onDismiss = { vm.dismissTip("rules") },
                onOpenGuide = { vm.openTutorial(2) }
            )
            Spacer(Modifier.height(10.dp))

            AnimatedContent(
                targetState = subTab,
                transitionSpec = {
                    val forward = targetState > initialState
                    (fadeIn(tween(150)) + slideInHorizontally(tween(180)) { if (forward) it / 8 else -it / 8 }) togetherWith
                        (fadeOut(tween(110)) + slideOutHorizontally(tween(140)) { if (forward) -it / 10 else it / 10 })
                },
                label = "ruleTab",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { currentTab ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rulesTabItems(
                        currentTab = currentTab,
                        showHeaderAddButton = true,
                        project = project,
                        vm = vm,
                        semantics = semantics,
                        compiledPreview = compiledPreview,
                        mergedClasses = mergedClassKeys,
                        universe = universe,
                        onAdd = onOpenAdd,
                        onEdit = onEditTarget,
                        onAddAnchorForItem = onAddAnchorForItem
                    )
                }
            }
        }
    }

    if (showKernCanvas) {
        val allKernIds = remember(project.kerning) { project.kerning.keys.toList() }
        val currentKernData = activeKernId?.let { project.kerning[it] }
        KerningCanvasDialog(
            initialId = activeKernId,
            initialData = currentKernData,
            allKernIds = allKernIds,
            project = project,
            classes = mergedClassKeys,
            universe = universe,
            pathCache = vm.pathCache,
            revision = vm.revision,
            onDismiss = { showKernCanvas = false; activeKernId = null },
            onSave = { existingId, leftSlots, rightSlots, seqSlots, backSlots, aheadSlots, valNum, dx, dy, dAdv, featTag, closeAfter ->
                val id = existingId ?: "kern-${java.util.UUID.randomUUID().toString().take(8)}"
                val kg = KernGroupData(
                    leftGroup = leftSlots,
                    rightGroup = rightSlots,
                    value = valNum,
                    sequence = seqSlots,
                    backtrackPattern = backSlots,
                    lookaheadPattern = aheadSlots,
                    deltaX = dx,
                    deltaY = dy,
                    deltaAdvance = dAdv,
                    featureTag = featTag
                )
                vm.updateProject { it.copy(kerning = it.kerning + (id to kg)) }
                if (closeAfter) {
                    showKernCanvas = false
                    activeKernId = null
                }
            },
            onDelete = { id ->
                vm.updateProject { it.copy(kerning = it.kerning - id) }
                showKernCanvas = false
                activeKernId = null
            },
            onNavigateRule = { nextId ->
                activeKernId = nextId
            }
        )
    }

    if (showAddDialog) {
        val editing = editTarget
        val activeSheetTab = when (editing) {
            is RuleEditTarget.Sequence -> 0
            is RuleEditTarget.Context -> 1
            is RuleEditTarget.Anchor -> 2
            is RuleEditTarget.Spacing -> 3
            is RuleEditTarget.GlyphClass -> 4
            null -> subTab
        }
        AddRuleSheet(
            subTab = activeSheetTab,
            editTarget = editing,
            initialAnchorItemId = anchorPresetItemId,
            classes = mergedClassKeys,
            universe = universe,
            onDismiss = { showAddDialog = false; editTarget = null; anchorPresetItemId = null },
            onDelete = { target ->
                showAddDialog = false
                editTarget = null
                anchorPresetItemId = null
                when (target) {
                    is RuleEditTarget.Sequence -> vm.updateProject {
                        it.copy(
                            ligatures = it.ligatures - target.liga.id,
                            neography = it.neography.copy(ligatureFeatures = it.neography.ligatureFeatures - target.liga.id)
                        )
                    }
                    is RuleEditTarget.Context -> vm.updateProject {
                        it.copy(
                            contextualAlternatives = it.contextualAlternatives - target.rule.id,
                            neography = it.neography.copy(caltOrder = it.neography.caltOrder - target.rule.id)
                        )
                    }
                    is RuleEditTarget.Anchor -> vm.removeAnchor(target.itemId, target.anchor.name)
                    is RuleEditTarget.Spacing -> vm.updateProject { it.copy(kerning = it.kerning - target.id) }
                    is RuleEditTarget.GlyphClass -> vm.updateProject {
                        it.copy(
                            neography = it.neography.copy(
                                classes = it.neography.classes - target.name,
                                classExpressions = it.neography.classExpressions - target.name
                            )
                        )
                    }
                }
            },
            onSubmitSequence = { slots, outGlyphs, featureTag, excMatch, excBack, excLook ->
                val existing = (editing as? RuleEditTarget.Sequence)?.liga
                showAddDialog = false
                editTarget = null
                val isComplex = slots.any(RulePattern::isComplex)
                val repCodes = slots.mapNotNull { RulePattern.expandSlot(it, project.neography.classes, universe).firstOrNull() }
                val hasExclusions = excMatch.isNotBlank() || excBack.isNotBlank() || excLook.isNotBlank()
                val id = existing?.id ?: run {
                    val detId = if (!isComplex && repCodes.size == slots.size && outGlyphs.isEmpty() && !hasExclusions) {
                        "liga-" + repCodes.joinToString("-") { "0x${it.toString(16).uppercase()}" }
                    } else null
                    if (detId != null && detId !in project.ligatures) detId
                    else "liga-pat-${java.util.UUID.randomUUID().toString().take(8)}"
                }
                val lig = (existing ?: GlyphData(id = id, advanceWidth = project.settings.font.resolvedDefaultAdvanceWidth())).copy(
                    id = id,
                    gsub = if (repCodes.size == slots.size) repCodes else emptyList(),
                    gsubPattern = if (isComplex || outGlyphs.isNotEmpty() || hasExclusions) slots else emptyList(),
                    gsubOut = outGlyphs,
                    gsubExclude = excMatch.trim(),
                    gsubExcludeBacktrack = excBack.trim(),
                    gsubExcludeLookahead = excLook.trim()
                )
                vm.updateProject {
                    it.withUpdatedItem(lig).copy(
                        neography = it.neography.copy(ligatureFeatures = it.neography.ligatureFeatures + (id to featureTag))
                    )
                }
            },
            onSubmitContextual = { targetSlot, backtrackSlots, lookaheadSlots, excMatch, excBack, excLook, createPosForms ->
                val existing = (editing as? RuleEditTarget.Context)?.rule
                showAddDialog = false
                editTarget = null
                if (createPosForms && existing == null) {
                    val codes = RulePattern.expandSlot(targetSlot, project.neography.classes, universe)
                    val created = vm.createPositionalForms(codes)
                    vm.statusBanner = if (created > 0) "Created $created positional form(s)" else "Positional forms already exist"
                    return@AddRuleSheet
                }
                val targetCodes = RulePattern.expandSlot(targetSlot, project.neography.classes, universe)
                val firstTarget = targetCodes.firstOrNull() ?: 0
                val isComplexTarget = RulePattern.isComplex(targetSlot)
                val isComplexB = backtrackSlots.any(RulePattern::isComplex)
                val isComplexL = lookaheadSlots.any(RulePattern::isComplex)
                val bSimple = backtrackSlots.mapNotNull { RulePattern.expandSlot(it, project.neography.classes, universe).firstOrNull() }
                val lSimple = lookaheadSlots.mapNotNull { RulePattern.expandSlot(it, project.neography.classes, universe).firstOrNull() }

                val id = existing?.id ?: run {
                    val idTag = if (firstTarget > 0) "0x${firstTarget.toString(16).uppercase()}" else "pat"
                    "calt-$idTag-${java.util.UUID.randomUUID().toString().take(8)}"
                }
                val baseGlyph = existing ?: (if (firstTarget > 0) vm.currentProject?.getGlyphByCodePoint(firstTarget) else null)
                val rule = (existing ?: GlyphData(
                    id = id,
                    advanceWidth = baseGlyph?.advanceWidth ?: project.settings.font.resolvedDefaultAdvanceWidth(),
                    shapes = baseGlyph?.shapes.orEmpty()
                )).copy(
                    id = id,
                    contextual = ContextualRuleData(
                        target = firstTarget,
                        backtrack = bSimple,
                        lookahead = lSimple,
                        targetPattern = if (isComplexTarget) targetSlot else "",
                        backtrackPattern = if (isComplexB) backtrackSlots else emptyList(),
                        lookaheadPattern = if (isComplexL) lookaheadSlots else emptyList(),
                        exclude = excMatch.trim(),
                        excludeBacktrack = excBack.trim(),
                        excludeLookahead = excLook.trim()
                    )
                )
                vm.updateProject {
                    val nextOrder = if (id in it.neography.caltOrder) it.neography.caltOrder else it.neography.caltOrder + id
                    it.withUpdatedItem(rule).copy(
                        neography = it.neography.copy(caltOrder = nextOrder)
                    )
                }
            },
            onSubmitAnchor = { glyphToken, anchorName, x, y ->
                val existingAnc = editing as? RuleEditTarget.Anchor
                showAddDialog = false
                editTarget = null
                val trimmed = glyphToken.trim()
                val cp = RulePattern.expandSlot(trimmed, project.neography.classes, universe).firstOrNull()
                val compMatch = project.components.values.firstOrNull {
                    it.id == trimmed || it.name.equals(trimmed, ignoreCase = true)
                }
                val itemId = when {
                    existingAnc != null && (trimmed == existingAnc.itemId || trimmed.equals(project.getItem(existingAnc.itemId)?.name, true)) -> existingAnc.itemId
                    compMatch != null -> compMatch.id
                    cp != null -> canonicalGlyphId(cp)
                    project.getItem(trimmed) != null -> trimmed
                    else -> ""
                }
                if (itemId.isNotBlank()) {
                    val cleanName = anchorName.trim()
                    if (existingAnc != null && (existingAnc.itemId != itemId || !existingAnc.anchor.name.equals(cleanName, ignoreCase = true))) {
                        vm.removeAnchor(existingAnc.itemId, existingAnc.anchor.name)
                    }
                    val kind = when {
                        cleanName.startsWith("_") -> "mark"
                        cleanName.equals("entry", true) -> "entry"
                        cleanName.equals("exit", true) -> "exit"
                        else -> "base"
                    }
                    vm.setOrUpdateAnchor(itemId, GlyphAnchorData(name = cleanName, x = x, y = y, kind = kind))
                } else {
                    vm.statusBanner = "No glyph or component found for \"$trimmed\""
                }
            },
            onSubmitSpacing = { leftSlots, rightSlots, seqSlots, backSlots, aheadSlots, valNum, dx, dy, dAdv, featTag ->
                val existingId = (editing as? RuleEditTarget.Spacing)?.id
                showAddDialog = false
                editTarget = null
                val id = existingId ?: "kern-${java.util.UUID.randomUUID().toString().take(8)}"
                val kg = if (seqSlots.isNotEmpty() || backSlots.isNotEmpty() || aheadSlots.isNotEmpty()) {
                    KernGroupData(
                        leftGroup = leftSlots,
                        rightGroup = rightSlots,
                        value = valNum,
                        sequence = seqSlots,
                        backtrackPattern = backSlots,
                        lookaheadPattern = aheadSlots,
                        deltaX = dx,
                        deltaY = dy,
                        deltaAdvance = dAdv,
                        featureTag = featTag
                    )
                } else {
                    KernGroupData(
                        leftGroup = leftSlots,
                        rightGroup = rightSlots,
                        value = valNum,
                        deltaX = dx,
                        deltaY = dy,
                        deltaAdvance = dAdv,
                        featureTag = featTag
                    )
                }
                vm.updateProject { it.copy(kerning = it.kerning + (id to kg)) }
            },
            onSubmitClass = { name, rawExpr, codes ->
                val oldName = (editing as? RuleEditTarget.GlyphClass)?.name
                showAddDialog = false
                editTarget = null
                vm.updateProject {
                    val baseClasses = if (oldName != null && oldName != name) it.neography.classes - oldName else it.neography.classes
                    val baseExprs = if (oldName != null && oldName != name) it.neography.classExpressions - oldName else it.neography.classExpressions
                    val nextClasses = if (codes.isNotEmpty()) baseClasses + (name to codes) else baseClasses - name
                    val nextExprs = baseExprs + (name to rawExpr.trim())
                    it.copy(neography = it.neography.copy(classes = nextClasses, classExpressions = nextExprs))
                }
            }
        )
    }
}

@Composable
private fun RulesLandscapeRail(
    subTab: Int,
    tabCounts: List<Int>,
    diagnosticCount: Int,
    errorCount: Int,
    semantics: SemanticGlyphColors,
    compact: Boolean,
    width: Dp,
    onSelectTab: (Int) -> Unit,
    onAdd: () -> Unit,
    onOpenGuide: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = if (compact) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Rules",
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TutorialHelpButton(
                    onClick = onOpenGuide,
                    modifier = Modifier.size(if (compact) 30.dp else 34.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
            ) {
                RULE_TABS.forEachIndexed { idx, label ->
                    val selected = subTab == idx
                    val bg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        animationSpec = StudioMotion.colorSpring,
                        label = "ruleRailBg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = StudioMotion.colorSpring,
                        label = "ruleRailFg"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    val badgeCount = if (idx == 5) diagnosticCount else tabCounts[idx]
                    val badgeBg = when {
                        idx == 5 && errorCount > 0 -> MaterialTheme.colorScheme.errorContainer
                        idx == 5 && diagnosticCount > 0 -> semantics.positionalContainer
                        selected -> fg.copy(alpha = 0.22f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                    val badgeFg = when {
                        idx == 5 && errorCount > 0 -> MaterialTheme.colorScheme.onErrorContainer
                        idx == 5 && diagnosticCount > 0 -> semantics.onPositionalContainer
                        selected -> fg
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScale(interaction, 0.96f)
                            .clip(RoundedCornerShape(50))
                            .background(bg)
                            .clickable(interactionSource = interaction, indication = null) {
                                onSelectTab(idx)
                            }
                            .padding(
                                horizontal = if (compact) 10.dp else 12.dp,
                                vertical = if (compact) 7.dp else 9.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (badgeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(badgeBg)
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = badgeCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeFg,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAdd,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = if (compact) 6.dp else 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 36.dp else 40.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text(
                    text = "Add",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RulesInspectorPane(
    compiledPreview: CompiledOpenType?,
    semantics: SemanticGlyphColors,
    compact: Boolean,
    width: Dp,
    onOpenFea: () -> Unit
) {
    val lookups = compiledPreview?.lookupOrder.orEmpty()
    val diagnostics = compiledPreview?.diagnostics.orEmpty()
    val gsubCount = lookups.count { it.table == "GSUB" }
    val gposCount = lookups.count { it.table == "GPOS" }
    val errorCount = diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
    val warnCount = diagnostics.count { it.severity == DiagnosticSeverity.WARNING }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
        ) {
            // 1. Compiler Summary
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(if (compact) 10.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Inspector",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        val statusText = when {
                            compiledPreview == null -> "Compiling"
                            errorCount > 0 -> "$errorCount err"
                            warnCount > 0 -> "$warnCount warn"
                            else -> "Ready"
                        }
                        val (statusBg, statusFg) = when {
                            compiledPreview == null -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
                            errorCount > 0 -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                            warnCount > 0 -> semantics.positionalContainer to semantics.onPositionalContainer
                            else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                        }
                        StudioToneBadge(statusText, statusBg, statusFg)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        InspectorMetricTile(
                            label = "Lookups",
                            value = lookups.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        InspectorMetricTile(
                            label = "GSUB",
                            value = gsubCount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        InspectorMetricTile(
                            label = "GPOS",
                            value = gposCount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        InspectorMetricTile(
                            label = "Errors",
                            value = errorCount.toString(),
                            containerColor = if (errorCount > 0) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (errorCount > 0) MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        InspectorMetricTile(
                            label = "Warnings",
                            value = warnCount.toString(),
                            containerColor = if (warnCount > 0) semantics.positionalContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (warnCount > 0) semantics.onPositionalContainer
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (compiledPreview?.hasVertical == true) {
                        StudioToneBadge(
                            text = "vhea / vmtx active",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // 2. Live Diagnostics
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(if (compact) 10.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Diagnostics",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (diagnostics.isNotEmpty()) {
                            StudioToneBadge(
                                text = diagnostics.size.toString(),
                                containerColor = if (errorCount > 0) MaterialTheme.colorScheme.errorContainer
                                else semantics.positionalContainer,
                                contentColor = if (errorCount > 0) MaterialTheme.colorScheme.onErrorContainer
                                else semantics.onPositionalContainer
                            )
                        }
                    }
                    when {
                        compiledPreview == null -> {
                            Text(
                                text = "Compiling OpenType preview…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        diagnostics.isEmpty() -> {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = StudioIcons.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "All rules clean",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                        else -> {
                            diagnostics.forEach { d ->
                                DiagnosticItemRow(d, semantics)
                            }
                        }
                    }
                }
            }

            // 3. Quick Class DSL Cheat-Sheet (NO pipe operator!)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(if (compact) 10.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Class DSL",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    ClassDslRow("@class", "named glyph set")
                    ClassDslRow("&", "union (combine)")
                    ClassDslRow("^", "intersect (overlap)")
                    ClassDslRow("!", "diff / exclude")
                    ClassDslRow("(...)", "group expression")
                    ClassDslRow("a, b", "exclusion branches")
                    ClassDslRow(".init", "positional suffix")
                    ClassDslRow("@c@v", "sequence product")
                }
            }

            // 4. Live Lookup Order Mini-Preview
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(if (compact) 10.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Lookup Order",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "FEA →",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onOpenFea)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (lookups.isEmpty()) {
                        Text(
                            text = "No compiled lookups yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        lookups.forEachIndexed { idx, lk ->
                            LookupOrderMiniRow(index = idx + 1, lookup = lk, semantics = semantics)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DiagnosticItemRow(
    diag: CompilerDiagnostic,
    semantics: SemanticGlyphColors
) {
    val isError = diag.severity == DiagnosticSeverity.ERROR
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else semantics.positionalContainer
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else semantics.onPositionalContainer
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = StudioIcons.Warning,
                contentDescription = null,
                tint = fg,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(14.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = diag.code,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = diag.message,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg
                )
            }
        }
    }
}

@Composable
private fun ClassDslRow(
    token: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.width(64.dp)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = token,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
        Text(
            text = description,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LookupOrderMiniRow(
    index: Int,
    lookup: CompiledLookupInfo,
    semantics: SemanticGlyphColors
) {
    val isGsub = lookup.table == "GSUB"
    val tableBg = if (isGsub) semantics.ligatureContainer else semantics.contextualContainer
    val tableFg = if (isGsub) semantics.onLigatureContainer else semantics.onContextualContainer
    val ignoreMarks = lookup.lookupFlag and OpenTypeCompiler.FLAG_IGNORE_MARKS != 0
    val rtl = lookup.lookupFlag and OpenTypeCompiler.FLAG_RIGHT_TO_LEFT != 0
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "$index.",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            StudioToneBadge(lookup.table, tableBg, tableFg)
            Text(
                text = "${lookup.feature} T${lookup.lookupType}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (ignoreMarks) {
                Text(
                    text = "IM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (rtl) {
                Text(
                    text = "RTL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "${lookup.ruleCount}r",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun LazyListScope.rulesTabItems(
    currentTab: Int,
    showHeaderAddButton: Boolean,
    project: GlyphrProject,
    vm: StudioViewModel,
    semantics: SemanticGlyphColors,
    compiledPreview: CompiledOpenType?,
    mergedClasses: Map<String, List<Int>>,
    universe: List<Int>,
    onAdd: () -> Unit,
    onEdit: (RuleEditTarget) -> Unit,
    onAddAnchorForItem: (String) -> Unit
) {
    if (currentTab != 5) {
        item(key = "section_header_$currentTab") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ruleTabTitle(currentTab),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (showHeaderAddButton) {
                    Button(
                        onClick = onAdd,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Add")
                    }
                }
            }
        }
    }

    when (currentTab) {
        0 -> { // Builder #1: Sequence -> Glyph (liga, rlig, dlig, clig, ccmp, GSUB Type 2/4)
            val ligas = project.ligatures.values.toList()
            if (ligas.isEmpty()) {
                item {
                    EmptyRuleCard(
                        text = "Combine multi-glyph or @class sequences (like fi, tsh, or @c@v) into one glyph — or map 1 glyph to many.",
                        onAdd = onAdd
                    )
                }
            } else {
                items(ligas, key = { it.id }) { liga ->
                    var menuOpen by remember { mutableStateOf(false) }
                    val tag = project.neography.ligatureFeatures[liga.id] ?: "liga"
                    val slots = liga.effectiveGsubSlots
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .pressScale(interaction, 0.98f)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(interactionSource = interaction, indication = null) {
                                onEdit(RuleEditTarget.Sequence(liga, tag))
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { vm.navigateTo(AppScreen.Draw(liga.id)) }
                                    .padding(4.dp)
                            ) {
                                GlyphThumbnail(
                                    glyph = liga,
                                    revision = vm.revision,
                                    pathCache = vm.pathCache,
                                    tint = semantics.onLigatureContainer,
                                    upm = project.settings.font.upm,
                                    ascent = project.settings.font.ascent,
                                    descent = project.settings.font.descent,
                                    project = project,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                val title = if (liga.gsubOut.isNotEmpty()) {
                                    "${slots.joinToString(" ") { RulePattern.formatSlotDisplay(it) }} → ${liga.gsubOut.joinToString(" ")}"
                                } else {
                                    slots.joinToString(" + ") { RulePattern.formatSlotDisplay(it) }
                                }
                                Text(title, style = MaterialTheme.typography.titleMedium)
                                val excSummary = buildList {
                                    if (liga.gsubExcludeBacktrack.isNotBlank()) add("≠back: ${liga.gsubExcludeBacktrack}")
                                    if (liga.gsubExclude.isNotBlank()) add("≠match: ${liga.gsubExclude}")
                                    if (liga.gsubExcludeLookahead.isNotBlank()) add("≠ahead: ${liga.gsubExcludeLookahead}")
                                }.joinToString(" · ")
                                Text(
                                    excSummary.ifBlank { "Tap to edit · thumbnail to draw" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (excSummary.isNotBlank()) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                StudioToneBadge(
                                    text = tag,
                                    containerColor = semantics.ligatureContainer,
                                    contentColor = semantics.onLigatureContainer,
                                    modifier = Modifier.clickable { menuOpen = true }
                                )
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    NeographyPresets.LIGATURE_FEATURES.forEach { ft ->
                                        DropdownMenuItem(
                                            text = { Text(ft) },
                                            onClick = {
                                                menuOpen = false
                                                vm.updateProject {
                                                    it.copy(neography = it.neography.copy(ligatureFeatures = it.neography.ligatureFeatures + (liga.id to ft)))
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onEdit(RuleEditTarget.Sequence(liga, tag)) },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.Edit, contentDescription = "Edit rule", modifier = Modifier.size(18.dp)) }
                            IconButton(
                                onClick = {
                                    vm.updateProject {
                                        it.copy(
                                            ligatures = it.ligatures - liga.id,
                                            neography = it.neography.copy(ligatureFeatures = it.neography.ligatureFeatures - liga.id)
                                        )
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.Delete, contentDescription = "Delete sequence rule", modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
        1 -> { // Builder #2: Context Swap (calt, rclt, clig, GSUB 5/6/8) + Positional forms
            val order = project.neography.caltOrder
            val rules = project.contextualAlternatives.values.sortedBy {
                val i = order.indexOf(it.id)
                if (i == -1) Int.MAX_VALUE else i
            }
            val posGrouped = project.positionalAlternatives.values
                .filter { it.positional != null }
                .groupBy { it.positional!!.target }

            if (rules.isEmpty() && posGrouped.isEmpty()) {
                item {
                    EmptyRuleCard(
                        text = "Swap targets using optional Backtrack / Lookahead (@classes with & union, ^ intersection, ! difference, .suffix). Latin & PUA positional forms auto-route into calt/rclt with IgnoreMarks.",
                        onAdd = onAdd
                    )
                }
            } else {
                items(rules, key = { it.id }) { rule ->
                    val data = rule.contextual ?: ContextualRuleData()
                    val idx = rules.indexOf(rule)
                    val bSlots = data.effectiveBacktrackSlots
                    val tSlot = data.effectiveTargetSlot
                    val lSlots = data.effectiveLookaheadSlots
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { onEdit(RuleEditTarget.Context(rule)) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LazyRow(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                itemsIndexed(bSlots) { bIdx, slot ->
                                    StudioToneBadge(
                                        RulePattern.formatSlotDisplay(slot),
                                        MaterialTheme.colorScheme.surfaceContainerHighest,
                                        MaterialTheme.colorScheme.onSurface
                                    )
                                    if (bIdx < bSlots.lastIndex) {
                                        Text("+", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                item {
                                    StudioToneBadge(
                                        "[${if (tSlot.isNotBlank()) RulePattern.formatSlotDisplay(tSlot) else "?"}]",
                                        semantics.contextualContainer,
                                        semantics.onContextualContainer
                                    )
                                }
                                itemsIndexed(lSlots) { lIdx, slot ->
                                    if (lIdx > 0) {
                                        Text("+", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    StudioToneBadge(
                                        RulePattern.formatSlotDisplay(slot),
                                        MaterialTheme.colorScheme.surfaceContainerHighest,
                                        MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            Text("→", style = MaterialTheme.typography.titleMedium)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { vm.navigateTo(AppScreen.Draw(rule.id)) }
                                    .padding(2.dp)
                            ) {
                                GlyphThumbnail(
                                    glyph = rule,
                                    revision = vm.revision,
                                    pathCache = vm.pathCache,
                                    tint = semantics.onContextualContainer,
                                    upm = project.settings.font.upm,
                                    ascent = project.settings.font.ascent,
                                    descent = project.settings.font.descent,
                                    project = project,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            IconButton(
                                onClick = { onEdit(RuleEditTarget.Context(rule)) },
                                modifier = Modifier.size(30.dp)
                            ) { Icon(Icons.Default.Edit, contentDescription = "Edit rule", modifier = Modifier.size(16.dp)) }
                            IconButton(
                                enabled = idx > 0,
                                onClick = {
                                    val ids = rules.map { it.id }.toMutableList()
                                    val tmp = ids[idx - 1]; ids[idx - 1] = ids[idx]; ids[idx] = tmp
                                    vm.updateProject { it.copy(neography = it.neography.copy(caltOrder = ids)) }
                                },
                                modifier = Modifier.size(30.dp)
                            ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up") }
                            IconButton(
                                enabled = idx < rules.lastIndex,
                                onClick = {
                                    val ids = rules.map { it.id }.toMutableList()
                                    val tmp = ids[idx + 1]; ids[idx + 1] = ids[idx]; ids[idx] = tmp
                                    vm.updateProject { it.copy(neography = it.neography.copy(caltOrder = ids)) }
                                },
                                modifier = Modifier.size(30.dp)
                            ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down") }
                            IconButton(
                                onClick = {
                                    vm.updateProject {
                                        it.copy(
                                            contextualAlternatives = it.contextualAlternatives - rule.id,
                                            neography = it.neography.copy(caltOrder = it.neography.caltOrder - rule.id)
                                        )
                                    }
                                },
                                modifier = Modifier.size(30.dp)
                            ) { Icon(Icons.Default.Delete, contentDescription = "Delete rule") }
                        }
                    }
                }

                if (posGrouped.isNotEmpty()) {
                    item {
                        Text(
                            "Positional Forms (init / medi / fina / isol)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    posGrouped.entries.forEach { (cp, list) ->
                        item(key = "pos_$cp") {
                            val hex = "0x${cp.toString(16).uppercase()}"
                            val joinType = project.neography.joiningTypes[hex] ?: JoiningType.DUAL
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                                text = if (cp in 0..0x10FFFF) String(Character.toChars(cp)) else "◇",
                                                style = MaterialTheme.typography.titleLarge
                                            )
                                            StudioToneBadge(
                                                text = "U+${cp.toString(16).uppercase().padStart(4, '0')}",
                                                containerColor = semantics.positionalContainer,
                                                contentColor = semantics.onPositionalContainer
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            StudioToneBadge(
                                                text = joinType.name,
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.clickable {
                                                    val modes = JoiningType.entries
                                                    val next = modes[(modes.indexOf(joinType) + 1) % modes.size]
                                                    vm.updateProject {
                                                        it.copy(neography = it.neography.copy(joiningTypes = it.neography.joiningTypes + (hex to next)))
                                                    }
                                                }
                                            )
                                            IconButton(onClick = {
                                                val removeIds = list.map { it.id }.toSet()
                                                vm.invalidateItems(removeIds)
                                                vm.updateProject {
                                                    it.copy(positionalAlternatives = it.positionalAlternatives.filterKeys { k -> k !in removeIds })
                                                }
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete positional forms")
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf("isol", "init", "medi", "fina").forEach { tag ->
                                            val match = list.firstOrNull {
                                                ScriptShaper.normalizeTag(it.positional!!.position) == tag
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = if (match != null) semantics.positionalContainer
                                                else MaterialTheme.colorScheme.surfaceContainer,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(70.dp)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .clickable { vm.openOrCreatePositionalForm(cp, tag) }
                                            ) {
                                                Column(
                                                    modifier = Modifier.fillMaxSize().padding(6.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    if (match != null && match.shapes.isNotEmpty()) {
                                                        GlyphThumbnail(
                                                            glyph = match,
                                                            revision = vm.revision,
                                                            pathCache = vm.pathCache,
                                                            tint = semantics.onPositionalContainer,
                                                            upm = project.settings.font.upm,
                                                            ascent = project.settings.font.ascent,
                                                            descent = project.settings.font.descent,
                                                            project = project,
                                                            modifier = Modifier.size(32.dp)
                                                        )
                                                    } else {
                                                        Text(
                                                            if (match != null) "✎" else "+",
                                                            style = MaterialTheme.typography.titleMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Text(tag.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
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
        }
        2 -> { // Builder #3: Anchor Drop overview (compiles mark, mkmk, curs + GDEF)
            val entries = project.neography.anchors.entries.filter { it.value.isNotEmpty() }
            if (entries.isEmpty()) {
                item {
                    EmptyRuleCard(
                        text = "Drop top, bottom, _top, _bottom, entry, or exit anchors directly on the Draw canvas (Anchor tool) or tap Add here. The compiler auto-builds GDEF, curs, mark, mkmk, and Mark-to-Ligature.",
                        onAdd = onAdd
                    )
                }
            } else {
                items(entries, key = { it.key }) { (itemId, anchors) ->
                    val g = project.getItem(itemId)
                    val role = when {
                        anchors.any { it.resolvedKind == "mark" } -> "Mark"
                        g != null && itemId.startsWith("liga-") -> "Ligature"
                        anchors.any { it.resolvedKind == "entry" || it.resolvedKind == "exit" } -> "Cursive"
                        else -> "Base"
                    }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { if (g != null) vm.navigateTo(AppScreen.Draw(itemId)) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(g?.displayChar?.ifBlank { g.name.ifBlank { itemId } } ?: itemId, style = MaterialTheme.typography.titleMedium)
                                    StudioToneBadge(
                                        role,
                                        MaterialTheme.colorScheme.tertiaryContainer,
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                                Text("Edit on canvas →", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(anchors, key = { "${itemId}_${it.name}" }) { anc ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable { onEdit(RuleEditTarget.Anchor(itemId, anc)) }
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text("${anc.name} (${anc.x.toInt()}, ${anc.y.toInt()})", style = MaterialTheme.typography.labelSmall)
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Remove ${anc.name}",
                                                modifier = Modifier.size(14.dp).clickable { vm.removeAnchor(itemId, anc.name) }
                                            )
                                        }
                                    }
                                }
                                item(key = "${itemId}_add_anc") {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onAddAnchorForItem(itemId) }
                                    ) {
                                        Text(
                                            "+ Anchor",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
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
        3 -> { // Builder #4: Spacing & Shift (kern, vkrn, dist, GPOS 1/2/7/8) with visual Kern Canvas
            val kerns = project.kerning.entries.toList()
            if (kerns.isEmpty()) {
                item {
                    EmptyRuleCard(
                        text = "Pair kerning (GPOS Type 2), 3+ glyph or contextual sequences (GPOS Type 7/8), and Δx / Δy / Δadv shifts (kern / vkrn / dist). Tap Add to open the interactive Kern Canvas.",
                        onAdd = onAdd
                    )
                }
            } else {
                items(kerns, key = { it.key }) { (kId, kg) ->
                    val isSeq = kg.isContextualOrSequence
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .pressScale(interaction, 0.98f)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(interactionSource = interaction, indication = null) {
                                onEdit(RuleEditTarget.Spacing(kId, kg))
                            }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    modifier = Modifier.size(width = 86.dp, height = 50.dp)
                                ) {
                                    KernPairPreviewCanvas(
                                        data = kg,
                                        project = project,
                                        classes = mergedClasses,
                                        universe = universe,
                                        pathCache = vm.pathCache,
                                        revision = vm.revision,
                                        modifier = Modifier.fillMaxSize().padding(4.dp)
                                    )
                                }
                                val title = if (kg.sequence.isNotEmpty()) {
                                    val b = if (kg.backtrackPattern.isNotEmpty()) "${kg.backtrackPattern.joinToString(" ")} › " else ""
                                    val a = if (kg.lookaheadPattern.isNotEmpty()) " › ${kg.lookaheadPattern.joinToString(" ")}" else ""
                                    b + kg.sequence.joinToString(" ") { RulePattern.formatSlotDisplay(it) } + a
                                } else {
                                    "${formatKernGroup(kg.leftGroup)}  +  ${formatKernGroup(kg.rightGroup)}"
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val shifts = buildList {
                                        add(kg.featureTag)
                                        if (isSeq) add("GPOS ${if (kg.backtrackPattern.isNotEmpty() || kg.lookaheadPattern.isNotEmpty()) 8 else 7}")
                                        else add("GPOS 2")
                                        if (kg.deltaX != 0.0) add("Δx ${kg.deltaX.toInt()}")
                                        if (kg.deltaY != 0.0) add("Δy ${kg.deltaY.toInt()}")
                                        if (kg.deltaAdvance != 0.0) add("Δadv ${kg.deltaAdvance.toInt()}")
                                    }.joinToString(" · ")
                                    Text(shifts, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val displayVal = if (kg.sequence.size == 1 && kg.value == 0.0) kg.deltaAdvance else kg.value
                                    StudioToneBadge(
                                        text = "${if (displayVal > 0) "+" else ""}${displayVal.toInt()} u",
                                        containerColor = when {
                                            displayVal < 0 -> MaterialTheme.colorScheme.errorContainer
                                            displayVal > 0 -> MaterialTheme.colorScheme.primaryContainer
                                            else -> MaterialTheme.colorScheme.secondaryContainer
                                        },
                                        contentColor = when {
                                            displayVal < 0 -> MaterialTheme.colorScheme.onErrorContainer
                                            displayVal > 0 -> MaterialTheme.colorScheme.onPrimaryContainer
                                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                                        }
                                    )
                                    IconButton(
                                        onClick = { onEdit(RuleEditTarget.Spacing(kId, kg)) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Open Kern Canvas", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { vm.updateProject { it.copy(kerning = it.kerning - kId) } },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete spacing rule", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(-20.0, -5.0, 5.0, 20.0).forEach { d ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                val updated = if (kg.sequence.size == 1 && kg.value == 0.0) {
                                                    kg.copy(deltaAdvance = kg.deltaAdvance + d)
                                                } else {
                                                    kg.copy(value = kg.value + d)
                                                }
                                                vm.updateProject { it.copy(kerning = it.kerning + (kId to updated)) }
                                            }
                                    ) {
                                        Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                            Text(if (d > 0) "+${d.toInt()}" else "${d.toInt()}", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        4 -> { // Named @classes with Class Algebra DSL
            val classNames = (project.neography.classes.keys + project.neography.classExpressions.keys).distinct().sorted()
            val warnings = compiledPreview?.diagnostics.orEmpty().filter {
                it.code in setOf("CLASS_CYCLE", "EMPTY_CLASS", "REMOVED_PIPE_OPERATOR", "CLASS_WARNING")
            }
            if (warnings.isNotEmpty()) {
                items(warnings.size) { i ->
                    val w = warnings[i]
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            w.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
            if (classNames.isEmpty()) {
                item {
                    EmptyRuleCard(
                        text = "Define @classes using & (union), ! (difference), ^ (intersection), .suffix (e.g. @c.init), or @c@v (Cartesian product).",
                        onAdd = onAdd
                    )
                }
            } else {
                items(classNames, key = { it }) { name ->
                    val members = project.neography.classes[name].orEmpty()
                    val expr = project.neography.classExpressions[name].orEmpty()
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .pressScale(interaction, 0.98f)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(interactionSource = interaction, indication = null) {
                                onEdit(RuleEditTarget.GlyphClass(name, expr, members))
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StudioToneBadge(
                                "@$name",
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (expr.isNotBlank()) expr
                                    else members.filter { it in 0..0x10FFFF }.joinToString(" ") { String(Character.toChars(it)) },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                val resolvedCount = compiledPreview?.resolvedClasses?.get(name)?.size
                                val hasHardWarn = warnings.any {
                                    "@$name" in it.message && it.code in setOf("CLASS_CYCLE", "REMOVED_PIPE_OPERATOR")
                                }
                                val countText = when {
                                    hasHardWarn -> "Skipped (fix warning)"
                                    resolvedCount != null -> "$resolvedCount glyph${if (resolvedCount == 1) "" else "s"}"
                                    members.isNotEmpty() -> "${members.size} glyph${if (members.size == 1) "" else "s"}"
                                    expr.isNotBlank() -> "Dynamic class"
                                    else -> "0 glyphs"
                                }
                                Text(
                                    countText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasHardWarn) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onEdit(RuleEditTarget.GlyphClass(name, expr, members)) },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.Edit, contentDescription = "Edit class", modifier = Modifier.size(18.dp)) }
                            IconButton(
                                onClick = {
                                    vm.updateProject {
                                        it.copy(
                                            neography = it.neography.copy(
                                                classes = it.neography.classes - name,
                                                classExpressions = it.neography.classExpressions - name
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.Delete, contentDescription = "Delete class", modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
        else -> { // Raw .fea Fallback + Compiled Preview + Diagnostics
            item {
                val comp = compiledPreview
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Raw .fea override", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (project.neography.rawFeaOverride) "Replaces auto-generated lookups"
                                    else "Appended after auto-generated features",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = project.neography.rawFeaOverride,
                                onCheckedChange = { v ->
                                    vm.updateProject { it.copy(neography = it.neography.copy(rawFeaOverride = v)) }
                                }
                            )
                        }
                        OutlinedTextField(
                            value = project.neography.rawFea,
                            onValueChange = { txt ->
                                vm.updateProject { it.copy(neography = it.neography.copy(rawFea = txt)) }
                            },
                            placeholder = { Text("feature liga {\n  sub f i by f_i;\n} liga;") },
                            minLines = 5,
                            maxLines = 12,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (comp != null && comp.diagnostics.isNotEmpty()) {
                            comp.diagnostics.forEach { d ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "${d.code}: ${d.message}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                val comp = compiledPreview
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Generated OpenType (${comp?.lookupOrder?.size ?: 0} lookups${if (comp?.hasVertical == true) " · vhea/vmtx" else ""})",
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (comp != null && comp.lookupOrder.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(comp.lookupOrder) { lk ->
                                    StudioToneBadge(
                                        "${lk.feature} T${lk.lookupType}${if (lk.lookupFlag and OpenTypeCompiler.FLAG_IGNORE_MARKS != 0) " IM" else ""}",
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                        Text(
                            text = comp?.fea.orEmpty().ifBlank { "# No OpenType features yet" },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun formatKernGroup(tokens: List<String>): String =
    tokens.joinToString(", ") { RulePattern.formatSlotDisplay(it) }

@Composable
private fun EmptyRuleCard(
    text: String,
    onAdd: () -> Unit
) {
    StudioEmptyState(
        icon = StudioIcons.WorkspaceRules,
        title = "Nothing here yet",
        body = text,
        actionLabel = "Add",
        onAction = onAdd
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRuleSheet(
    subTab: Int,
    editTarget: RuleEditTarget?,
    initialAnchorItemId: String? = null,
    classes: Map<String, List<Int>>,
    universe: List<Int>,
    onDismiss: () -> Unit,
    onDelete: (RuleEditTarget) -> Unit,
    onSubmitSequence: (List<String>, List<String>, String, String, String, String) -> Unit,
    onSubmitContextual: (String, List<String>, List<String>, String, String, String, Boolean) -> Unit,
    onSubmitAnchor: (String, String, Double, Double) -> Unit,
    onSubmitSpacing: (List<String>, List<String>, List<String>, List<String>, List<String>, Double, Double, Double, Double, String) -> Unit,
    onSubmitClass: (String, String, List<Int>) -> Unit
) {
    var field1 by remember(editTarget, subTab, initialAnchorItemId) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Sequence -> formatEditableSlots(editTarget.liga.effectiveGsubSlots)
                is RuleEditTarget.Context -> formatEditableSlot(editTarget.rule.contextual?.effectiveTargetSlot.orEmpty())
                is RuleEditTarget.Anchor -> editTarget.itemId
                is RuleEditTarget.Spacing -> {
                    val kg = editTarget.data
                    if (kg.sequence.isNotEmpty()) formatEditableSlots(kg.sequence)
                    else formatEditableSlots(kg.leftGroup + kg.rightGroup)
                }
                is RuleEditTarget.GlyphClass -> editTarget.name
                null -> if (subTab == 2 && initialAnchorItemId != null) initialAnchorItemId else ""
            }
        )
    }
    var field2 by remember(editTarget, subTab) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Sequence -> editTarget.liga.gsubOut.joinToString(" ")
                is RuleEditTarget.Context -> formatEditableSlots(editTarget.rule.contextual?.effectiveBacktrackSlots.orEmpty())
                is RuleEditTarget.Anchor -> editTarget.anchor.name
                is RuleEditTarget.Spacing -> {
                    val kg = editTarget.data
                    val num = if (kg.sequence.size == 1 && kg.value == 0.0) kg.deltaAdvance else kg.value
                    if (num == num.toLong().toDouble()) num.toLong().toString() else num.toString()
                }
                is RuleEditTarget.GlyphClass -> editTarget.expr.ifBlank { formatEditableCodes(editTarget.members) }
                null -> ""
            }
        )
    }
    var field3 by remember(editTarget, subTab) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Context -> formatEditableSlots(editTarget.rule.contextual?.effectiveLookaheadSlots.orEmpty())
                is RuleEditTarget.Anchor -> {
                    val x = editTarget.anchor.x
                    if (x == x.toLong().toDouble()) x.toLong().toString() else x.toString()
                }
                is RuleEditTarget.Spacing -> {
                    val dx = editTarget.data.deltaX
                    if (dx == 0.0) "" else if (dx == dx.toLong().toDouble()) dx.toLong().toString() else dx.toString()
                }
                else -> ""
            }
        )
    }
    var field4 by remember(editTarget, subTab) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Anchor -> {
                    val y = editTarget.anchor.y
                    if (y == y.toLong().toDouble()) y.toLong().toString() else y.toString()
                }
                is RuleEditTarget.Spacing -> {
                    val dy = editTarget.data.deltaY
                    if (dy == 0.0) "" else if (dy == dy.toLong().toDouble()) dy.toLong().toString() else dy.toString()
                }
                else -> ""
            }
        )
    }
    var fieldExclude by remember(editTarget, subTab) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Sequence -> editTarget.liga.gsubExclude
                is RuleEditTarget.Context -> editTarget.rule.contextual?.exclude.orEmpty()
                else -> ""
            }
        )
    }
    var fieldExcludeBack by remember(editTarget, subTab) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Sequence -> editTarget.liga.gsubExcludeBacktrack
                is RuleEditTarget.Context -> editTarget.rule.contextual?.excludeBacktrack.orEmpty()
                is RuleEditTarget.Spacing -> formatEditableSlots(editTarget.data.backtrackPattern)
                else -> ""
            }
        )
    }
    var fieldExcludeLook by remember(editTarget, subTab) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Sequence -> editTarget.liga.gsubExcludeLookahead
                is RuleEditTarget.Context -> editTarget.rule.contextual?.excludeLookahead.orEmpty()
                is RuleEditTarget.Spacing -> formatEditableSlots(editTarget.data.lookaheadPattern)
                else -> ""
            }
        )
    }
    var featureTag by remember(editTarget, subTab) {
        mutableStateOf(
            when (editTarget) {
                is RuleEditTarget.Sequence -> editTarget.featureTag
                is RuleEditTarget.Spacing -> editTarget.data.featureTag
                else -> if (subTab == 3) "kern" else "liga"
            }
        )
    }
    var createPosForms by remember { mutableStateOf(false) }
    var activeField by remember { mutableIntStateOf(if (subTab == 4) 2 else 1) }

    fun appendToken(token: String) {
        fun addTo(current: String): String =
            if (current.isEmpty() || current.last().isWhitespace() || current.last() == '(' || current.last() == '!') current + token
            else if (token.startsWith(" &") || token.startsWith(" ^") || token.startsWith(".") || token == " ") current + token
            else "$current$token"

        when (activeField) {
            1 -> field1 = addTo(field1)
            2 -> field2 = addTo(field2)
            3 -> field3 = addTo(field3)
            4 -> field4 = addTo(field4)
            5 -> fieldExcludeBack = addTo(fieldExcludeBack)
            6 -> fieldExcludeLook = addTo(fieldExcludeLook)
            7 -> fieldExclude = addTo(fieldExclude)
        }
    }

    val pipeError = listOf(field1, field2, field3, field4, fieldExclude, fieldExcludeBack, fieldExcludeLook)
        .any(RulePattern::containsPipeOperator)

    val previewText: String? = when {
        pipeError -> "Operator '|' was removed. Use '&' (union), '^' (intersection), or '!' (difference)."
        subTab == 0 -> {
            val slots = RulePattern.parseSequence(field1)
            val outList = field2.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val unknown = slots.flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                slots.isEmpty() -> null
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                outList.isNotEmpty() && slots.size > 1 -> "1→many output requires a single input glyph/class"
                else -> {
                    val combos = RulePattern.expandSequenceCombos(slots, classes, maxCombos = 256, universe = universe).size
                    "Slots: ${slots.joinToString(" → ") { RulePattern.formatSlotDisplay(it) }} ($combos unrolled rule${if (combos == 1) "" else "s"})"
                }
            }
        }
        subTab == 1 -> {
            val tSlots = RulePattern.parseSequence(field1)
            val bSlots = RulePattern.parseSequence(field2)
            val lSlots = RulePattern.parseSequence(field3)
            val unknown = (bSlots + tSlots + lSlots).flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                tSlots.isEmpty() && bSlots.isEmpty() && lSlots.isEmpty() -> null
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                else -> buildList {
                    if (bSlots.isNotEmpty()) add("Back: " + bSlots.joinToString(" → ") { RulePattern.formatSlotDisplay(it) })
                    tSlots.firstOrNull()?.let { add("Target: [${RulePattern.formatSlotDisplay(it)}]") }
                    if (lSlots.isNotEmpty()) add("Ahead: " + lSlots.joinToString(" → ") { RulePattern.formatSlotDisplay(it) })
                }.joinToString("  ·  ")
            }
        }
        subTab == 3 -> {
            val seq = RulePattern.parseSequence(field1)
            val back = RulePattern.parseSequence(fieldExcludeBack)
            val ahead = RulePattern.parseSequence(fieldExcludeLook)
            val unknown = (seq + back + ahead).flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                back.isNotEmpty() || ahead.isNotEmpty() -> "Contextual GPOS Type 8"
                seq.size > 2 -> "Contextual GPOS Type 7 (${seq.size}-glyph sequence)"
                seq.size == 2 -> "Pair GPOS Type 2"
                seq.size == 1 -> "Single shift GPOS Type 1"
                else -> null
            }
        }
        subTab == 4 -> {
            if (field2.isBlank()) null
            else {
                val codes = RulePattern.expandMembers(field2, classes, universe)
                if (codes.isEmpty()) "Evaluates dynamically at compile time (supports .suffix & @c@v)"
                else "${codes.size} codepoint(s)"
            }
        }
        else -> null
    }

    val compactLandscape = LocalStudioLayoutInfo.current.isCompactLandscape
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (compactLandscape) 16.dp else 20.dp)
                .padding(bottom = if (compactLandscape) 20.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 8.dp else 10.dp)
        ) {
            val prefix = if (editTarget != null) "Edit " else ""
            Text(
                when (subTab) {
                    0 -> "${prefix}Sequence → Glyph"
                    1 -> "${prefix}Context Swap"
                    2 -> if (editTarget != null) "Edit Anchor" else "Add Anchor"
                    3 -> "${prefix}Spacing & Shift"
                    else -> if (editTarget != null) "Edit @class" else "New @class"
                },
                style = if (compactLandscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium
            )
            when (subTab) {
                0 -> { // Sequence -> Glyph
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(NeographyPresets.LIGATURE_FEATURES) { ft ->
                            PillActionChip(ft, featureTag == ft, { featureTag = ft })
                        }
                    }
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Input sequence (e.g. fi, tsh, @c@v, (@c!@x)@v)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
                    OutlinedTextField(
                        field2,
                        { field2 = it },
                        label = { Text("Optional 1→many output (GSUB 2, space-separated)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 2 }
                    )
                    OutlinedTextField(
                        fieldExcludeBack,
                        { fieldExcludeBack = it },
                        label = { Text("Except backtrack (optional)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 5 }
                    )
                    OutlinedTextField(
                        fieldExcludeLook,
                        { fieldExcludeLook = it },
                        label = { Text("Except lookahead (optional)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 6 }
                    )
                    OutlinedTextField(
                        fieldExclude,
                        { fieldExclude = it },
                        label = { Text("Except match (optional, e.g. qu, xi)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 7 }
                    )
                }
                1 -> { // Context Swap / Positional forms
                    if (editTarget == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Create 4 positional forms (init/medi/fina/isol)", style = MaterialTheme.typography.labelMedium)
                            Switch(checked = createPosForms, onCheckedChange = { createPosForms = it })
                        }
                    }
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Target (char, @class, & union, ^ intersect, ! diff)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
                    if (!createPosForms) {
                        OutlinedTextField(
                            field2,
                            { field2 = it },
                            label = { Text("Backtrack slots (optional, e.g. @c@v)") },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 2 }
                        )
                        OutlinedTextField(
                            field3,
                            { field3 = it },
                            label = { Text("Lookahead slots (optional, e.g. @v)") },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 3 }
                        )
                        OutlinedTextField(
                            fieldExcludeBack,
                            { fieldExcludeBack = it },
                            label = { Text("Except backtrack (optional)") },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 5 }
                        )
                        OutlinedTextField(
                            fieldExcludeLook,
                            { fieldExcludeLook = it },
                            label = { Text("Except lookahead (optional)") },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 6 }
                        )
                        OutlinedTextField(
                            fieldExclude,
                            { fieldExclude = it },
                            label = { Text("Except target/full (optional)") },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 7 }
                        )
                    }
                }
                2 -> { // Anchor Drop
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Glyph (char, U+E000, or component name)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("top", "bottom", "_top", "_bottom", "entry", "exit")) { anc ->
                            PillActionChip(anc, field2 == anc, { field2 = anc })
                        }
                    }
                    OutlinedTextField(
                        field2,
                        { field2 = it },
                        label = { Text("Anchor name (e.g. top, _top, entry, exit)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(field3, { field3 = it }, label = { Text("X (e.g. 250)") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(field4, { field4 = it }, label = { Text("Y (e.g. 720)") }, modifier = Modifier.weight(1f))
                    }
                }
                3 -> { // Spacing & Shift
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("kern", "vkrn", "dist")) { ft ->
                            PillActionChip(ft, featureTag == ft, { featureTag = ft })
                        }
                    }
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Pair or sequence (e.g. A V, f i t, @c @v)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
                    OutlinedTextField(
                        fieldExcludeBack,
                        { fieldExcludeBack = it },
                        label = { Text("Backtrack context (optional)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 5 }
                    )
                    OutlinedTextField(
                        fieldExcludeLook,
                        { fieldExcludeLook = it },
                        label = { Text("Lookahead context (optional)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 6 }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(field2, { field2 = it }, label = { Text("Kern / Δadv") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(field3, { field3 = it }, label = { Text("Δx") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(field4, { field4 = it }, label = { Text("Δy") }, modifier = Modifier.weight(1f))
                    }
                }
                else -> { // Class Algebra DSL
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Class name (e.g. vowels)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
                    OutlinedTextField(
                        field2,
                        { field2 = it },
                        label = { Text("Expression (e.g. @a!@c, @c&@v, @a^@b, @c.init)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 2 }
                    )
                }
            }

            if (subTab != 2) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { PillActionChip("& Union", false, { appendToken(" & ") }) }
                    item { PillActionChip("^ Intersect", false, { appendToken(" ^ ") }) }
                    item { PillActionChip("! Diff", false, { appendToken("!") }) }
                    item { PillActionChip(".init", false, { appendToken(".init") }) }
                    item { PillActionChip(".medi", false, { appendToken(".medi") }) }
                    item { PillActionChip(".fina", false, { appendToken(".fina") }) }
                    item { PillActionChip("(", false, { appendToken("(") }) }
                    item { PillActionChip(")", false, { appendToken(")") }) }
                    item { PillActionChip("Next", false, { appendToken(" ") }) }
                    items(classes.keys.sorted()) { name ->
                        PillActionChip("@$name", false, { appendToken("@$name") })
                    }
                }
                Text(
                    text = "& union · ^ intersection · ! difference · .suffix transform (e.g. @c.init) · @c@v sequence / Cartesian product.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (previewText != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (pipeError || previewText.startsWith("Unknown")) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pipeError || previewText.startsWith("Unknown")) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            val validationError: String? = when {
                pipeError -> "Operator '|' was removed. Use '&', '^', or '!'."
                subTab == 0 -> {
                    val slots = RulePattern.parseSequence(field1)
                    val outList = field2.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    when {
                        slots.isEmpty() -> "Enter at least one glyph or @class."
                        slots.any { RulePattern.parseSlotExpr(it) == null } -> "Invalid syntax in input sequence."
                        outList.isEmpty() && slots.size < 2 -> "Use 2+ glyphs for a ligature, or enter a 1→many output."
                        outList.isNotEmpty() && slots.size > 1 -> "1→many output requires a single input slot."
                        else -> null
                    }
                }
                subTab == 1 -> {
                    val tSlot = RulePattern.parseSequence(field1).firstOrNull()
                    when {
                        tSlot == null -> "Enter a target glyph or @class."
                        RulePattern.parseSlotExpr(tSlot) == null -> "Invalid syntax in target slot."
                        else -> null
                    }
                }
                subTab == 2 -> if (field1.isBlank()) "Enter a glyph, U+codepoint, or component name." else null
                subTab == 4 -> {
                    val clean = field1.trim().removePrefix("@").replace(Regex("[^A-Za-z0-9_]"), "")
                    when {
                        clean.isEmpty() -> "Enter a valid class name (letters, digits, _)."
                        field2.isBlank() -> "Enter class members or expression."
                        else -> null
                    }
                }
                else -> null
            }

            if (validationError != null && (field1.isNotEmpty() || field2.isNotEmpty())) {
                Text(
                    validationError,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editTarget != null) {
                    OutlinedButton(
                        onClick = { onDelete(editTarget) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.height(50.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Delete")
                    }
                }
                Button(
                    enabled = validationError == null,
                    onClick = {
                        when (subTab) {
                            0 -> {
                                val slots = RulePattern.parseSequence(field1)
                                val outList = field2.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                                if (((slots.size >= 2 && outList.isEmpty()) || (slots.size == 1 && outList.isNotEmpty())) &&
                                    slots.all { RulePattern.parseSlotExpr(it) != null }
                                ) {
                                    onSubmitSequence(slots, outList, featureTag, fieldExclude, fieldExcludeBack, fieldExcludeLook)
                                }
                            }
                            1 -> {
                                val tSlot = RulePattern.parseSequence(field1).firstOrNull()
                                if (tSlot != null && RulePattern.parseSlotExpr(tSlot) != null) {
                                    onSubmitContextual(
                                        tSlot,
                                        RulePattern.parseSequence(field2),
                                        RulePattern.parseSequence(field3),
                                        fieldExclude,
                                        fieldExcludeBack,
                                        fieldExcludeLook,
                                        createPosForms
                                    )
                                }
                            }
                            2 -> {
                                val ancName = field2.trim().ifBlank { "top" }
                                val ax = field3.trim().toDoubleOrNull() ?: 250.0
                                val ay = field4.trim().toDoubleOrNull() ?: 720.0
                                if (field1.isNotBlank()) onSubmitAnchor(field1, ancName, ax, ay)
                            }
                            3 -> {
                                val seqSlots = RulePattern.parseSequence(field1)
                                val backSlots = RulePattern.parseSequence(fieldExcludeBack)
                                val aheadSlots = RulePattern.parseSequence(fieldExcludeLook)
                                val kVal = field2.trim().toDoubleOrNull() ?: 0.0
                                val dx = field3.trim().toDoubleOrNull() ?: 0.0
                                val dy = field4.trim().toDoubleOrNull() ?: 0.0
                                if (seqSlots.size == 2 && backSlots.isEmpty() && aheadSlots.isEmpty()) {
                                    onSubmitSpacing(listOf(seqSlots[0]), listOf(seqSlots[1]), emptyList(), emptyList(), emptyList(), kVal, dx, dy, 0.0, featureTag)
                                } else if (seqSlots.size == 1) {
                                    onSubmitSpacing(emptyList(), emptyList(), seqSlots, backSlots, aheadSlots, 0.0, dx, dy, kVal, featureTag)
                                } else if (seqSlots.isNotEmpty()) {
                                    onSubmitSpacing(emptyList(), emptyList(), seqSlots, backSlots, aheadSlots, kVal, dx, dy, 0.0, featureTag)
                                }
                            }
                            else -> {
                                val clean = field1.trim().removePrefix("@").replace(Regex("[^A-Za-z0-9_]"), "")
                                if (clean.isNotEmpty() && field2.isNotBlank() && !RulePattern.containsPipeOperator(field2)) {
                                    onSubmitClass(clean, field2, RulePattern.expandMembers(field2, classes, universe))
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Text(if (editTarget != null) "Save changes" else "Save")
                }
            }
        }
    }
}
