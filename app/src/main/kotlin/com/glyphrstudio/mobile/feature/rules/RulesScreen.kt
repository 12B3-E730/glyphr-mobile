package com.glyphrstudio.mobile.feature.rules

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.AppScreen
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.ContextualRuleData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.NeographyPresets
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalSemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge

private val RULE_TABS = listOf("Forms", "Calt", "Liga", "Class", "Kern")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(
    vm: StudioViewModel,
    contentPadding: PaddingValues
) {
    val project = vm.currentProject ?: return
    val semantics = LocalSemanticGlyphColors.current
    var subTab by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    val universe = remember(vm.revision) {
        (project.glyphs.values.mapNotNull { it.codePoint }.filter { it > 0 } +
            project.neography.classes.values.flatten()).distinct()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(RULE_TABS) { idx, label ->
                PillActionChip(
                    label = label,
                    selected = subTab == idx,
                    onClick = { subTab = idx }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (subTab) {
                            0 -> "Positional forms"
                            1 -> "Contextual rules"
                            2 -> "Ligatures"
                            3 -> "Glyph classes"
                            else -> "Kerning"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Button(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Add")
                    }
                }
            }

            when (subTab) {
                0 -> {
                    val grouped = project.positionalAlternatives.values
                        .filter { it.positional != null }
                        .groupBy { it.positional!!.target }
                    if (grouped.isEmpty()) {
                        item {
                            EmptyRuleCard(
                                text = "Positional forms swap glyph shapes at word start, middle, end, or isolation. Supports @classes with & (union), | (XOR), and ! (negation/except).",
                                onAdd = { showAddDialog = true }
                            )
                        }
                    } else {
                        grouped.entries.forEach { (cp, list) ->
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
                                                        .height(72.dp)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .clickable {
                                                            vm.openOrCreatePositionalForm(cp, tag)
                                                        }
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
                                                                modifier = Modifier.size(34.dp)
                                                            )
                                                        } else {
                                                            Text(
                                                                if (match != null) "✎" else "+",
                                                                style = MaterialTheme.typography.titleMedium,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Text(
                                                            tag.uppercase(),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold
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
                1 -> {
                    val order = project.neography.caltOrder
                    val rules = project.contextualAlternatives.values.sortedBy {
                        val i = order.indexOf(it.id)
                        if (i == -1) Int.MAX_VALUE else i
                    }
                    if (rules.isEmpty()) {
                        item {
                            EmptyRuleCard(
                                text = "Contextual rules swap a glyph (or @class). Use & (union), | (XOR), ! (except), ( ), @c@v adjacency, and separate backtrack/lookahead exceptions.",
                                onAdd = { showAddDialog = true }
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
                                    .clickable { vm.navigateTo(AppScreen.Draw(rule.id)) }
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
                                    if (data.exclude.isNotBlank() || data.excludeBacktrack.isNotBlank() || data.excludeLookahead.isNotBlank()) {
                                        val tag = buildList {
                                            if (data.excludeBacktrack.isNotBlank()) add("≠back:${data.excludeBacktrack}")
                                            if (data.exclude.isNotBlank()) add("≠${data.exclude}")
                                            if (data.excludeLookahead.isNotBlank()) add("≠ahead:${data.excludeLookahead}")
                                        }.joinToString(" ")
                                        StudioToneBadge(
                                            text = tag,
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = {
                                            val ids = rules.map { it.id }.toMutableList()
                                            val tmp = ids[idx - 1]; ids[idx - 1] = ids[idx]; ids[idx] = tmp
                                            vm.updateProject { it.copy(neography = it.neography.copy(caltOrder = ids)) }
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up") }
                                    IconButton(
                                        enabled = idx < rules.lastIndex,
                                        onClick = {
                                            val ids = rules.map { it.id }.toMutableList()
                                            val tmp = ids[idx + 1]; ids[idx + 1] = ids[idx]; ids[idx] = tmp
                                            vm.updateProject { it.copy(neography = it.neography.copy(caltOrder = ids)) }
                                        },
                                        modifier = Modifier.size(32.dp)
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
                                        modifier = Modifier.size(32.dp)
                                    ) { Icon(Icons.Default.Delete, contentDescription = "Delete rule") }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    val ligas = project.ligatures.values.toList()
                    if (ligas.isEmpty()) {
                        item {
                            EmptyRuleCard(
                                text = "Ligatures combine sequences like @c@v or (@c&@v)@x. Use & (union), | (XOR), ! (except), and optional backtrack/lookahead exceptions.",
                                onAdd = { showAddDialog = true }
                            )
                        }
                    } else {
                        items(ligas, key = { it.id }) { liga ->
                            var menuOpen by remember { mutableStateOf(false) }
                            val tag = project.neography.ligatureFeatures[liga.id] ?: "liga"
                            val slots = liga.effectiveGsubSlots
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable { vm.navigateTo(AppScreen.Draw(liga.id)) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            slots.joinToString(" + ") { RulePattern.formatSlotDisplay(it) },
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        val excSummary = buildList {
                                            if (liga.gsubExcludeBacktrack.isNotBlank()) add("≠back: ${liga.gsubExcludeBacktrack}")
                                            if (liga.gsubExclude.isNotBlank()) add("≠match: ${liga.gsubExclude}")
                                            if (liga.gsubExcludeLookahead.isNotBlank()) add("≠ahead: ${liga.gsubExcludeLookahead}")
                                        }.joinToString(" · ")
                                        Text(
                                            excSummary.ifBlank { liga.id },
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
                                    IconButton(onClick = {
                                        vm.updateProject {
                                            it.copy(
                                                ligatures = it.ligatures - liga.id,
                                                neography = it.neography.copy(ligatureFeatures = it.neography.ligatureFeatures - liga.id)
                                            )
                                        }
                                    }) { Icon(Icons.Default.Delete, contentDescription = "Delete ligature") }
                                }
                            }
                        }
                    }
                }
                3 -> {
                    val classes = project.neography.classes.entries.toList()
                    if (classes.isEmpty()) {
                        item {
                            EmptyRuleCard(
                                text = "Glyph classes group letters (like @vowels). Build derived classes with & (union), | (XOR), ! (except), and ( ).",
                                onAdd = { showAddDialog = true }
                            )
                        }
                    } else {
                        items(classes, key = { it.key }) { (name, members) ->
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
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
                                            members.joinToString(" ") { String(Character.toChars(it)) },
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            "${members.size} glyph${if (members.size == 1) "" else "s"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        vm.updateProject {
                                            it.copy(neography = it.neography.copy(classes = it.neography.classes - name))
                                        }
                                    }) { Icon(Icons.Default.Delete, contentDescription = "Delete class") }
                                }
                            }
                        }
                    }
                }
                else -> {
                    val kerns = project.kerning.entries.toList()
                    if (kerns.isEmpty()) {
                        item {
                            EmptyRuleCard(
                                text = "Kerning adjusts spacing between glyphs, @classes, or expressions using & (union), | (XOR), and ! (except).",
                                onAdd = { showAddDialog = true }
                            )
                        }
                    } else {
                        items(kerns, key = { it.key }) { (kId, kg) ->
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${formatKernGroup(kg.leftGroup)}  |  ${formatKernGroup(kg.rightGroup)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("${kg.value.toInt()} u", style = MaterialTheme.typography.labelSmall)
                                            IconButton(
                                                onClick = {
                                                    vm.updateProject { it.copy(kerning = it.kerning - kId) }
                                                },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete kern")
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
                                                        val updated = kg.copy(value = kg.value + d)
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
            }
        }
    }

    if (showAddDialog) {
        AddRuleSheet(
            subTab = subTab,
            classes = project.neography.classes,
            universe = universe,
            onDismiss = { showAddDialog = false },
            onSubmitPositional = { codes ->
                showAddDialog = false
                codes.forEach { cp ->
                    listOf("isolated", "initial", "medial", "final").forEach {
                        vm.openOrCreatePositionalForm(cp, it)
                    }
                }
            },
            onSubmitContextual = { targetSlot, backtrackSlots, lookaheadSlots, excludeExpr, excBack, excLook ->
                showAddDialog = false
                val targetCodes = RulePattern.expandSlot(targetSlot, project.neography.classes, universe)
                val firstTarget = targetCodes.firstOrNull() ?: 0
                val isComplexTarget = RulePattern.isComplex(targetSlot)
                val isComplexB = backtrackSlots.any(RulePattern::isComplex)
                val isComplexL = lookaheadSlots.any(RulePattern::isComplex)
                val bSimple = backtrackSlots.mapNotNull { RulePattern.expandSlot(it, project.neography.classes, universe).firstOrNull() }
                val lSimple = lookaheadSlots.mapNotNull { RulePattern.expandSlot(it, project.neography.classes, universe).firstOrNull() }

                val idTag = if (firstTarget > 0) "0x${firstTarget.toString(16).uppercase()}" else "pat"
                val id = "calt-$idTag-${System.currentTimeMillis() % 100000}"
                val baseGlyph = if (firstTarget > 0) vm.currentProject?.getGlyphByCodePoint(firstTarget) else null
                val rule = GlyphData(
                    id = id,
                    advanceWidth = baseGlyph?.advanceWidth ?: 500.0,
                    shapes = baseGlyph?.shapes.orEmpty(),
                    contextual = ContextualRuleData(
                        target = firstTarget,
                        backtrack = bSimple,
                        lookahead = lSimple,
                        targetPattern = if (isComplexTarget) targetSlot else "",
                        backtrackPattern = if (isComplexB) backtrackSlots else emptyList(),
                        lookaheadPattern = if (isComplexL) lookaheadSlots else emptyList(),
                        exclude = excludeExpr.trim(),
                        excludeBacktrack = excBack.trim(),
                        excludeLookahead = excLook.trim()
                    )
                )
                vm.updateProject {
                    it.withUpdatedItem(rule).copy(
                        neography = it.neography.copy(caltOrder = it.neography.caltOrder + id)
                    )
                }
            },
            onSubmitLigature = { slots, excludeExpr, excBack, excLook ->
                showAddDialog = false
                val isComplex = slots.any(RulePattern::isComplex)
                val repCodes = slots.mapNotNull { RulePattern.expandSlot(it, project.neography.classes, universe).firstOrNull() }
                val id = if (!isComplex && repCodes.size == slots.size) {
                    "liga-" + repCodes.joinToString("-") { "0x${it.toString(16).uppercase()}" }
                } else {
                    "liga-pat-${System.currentTimeMillis() % 100000}"
                }
                val lig = GlyphData(
                    id = id,
                    gsub = if (repCodes.size == slots.size) repCodes else emptyList(),
                    gsubPattern = if (isComplex) slots else emptyList(),
                    gsubExclude = excludeExpr.trim(),
                    gsubExcludeBacktrack = excBack.trim(),
                    gsubExcludeLookahead = excLook.trim(),
                    advanceWidth = 700.0
                )
                vm.updateProject { it.withUpdatedItem(lig) }
            },
            onSubmitClass = { name, codes ->
                showAddDialog = false
                vm.updateProject { it.copy(neography = it.neography.copy(classes = it.neography.classes + (name to codes))) }
            },
            onSubmitKern = { l, r, v ->
                showAddDialog = false
                val id = "kern-${System.currentTimeMillis() % 100000}"
                vm.updateProject { it.copy(kerning = it.kerning + (id to KernGroupData(l, r, v))) }
            }
        )
    }
}

private fun formatKernGroup(tokens: List<String>): String =
    tokens.joinToString(", ") { RulePattern.formatSlotDisplay(it) }

@Composable
private fun EmptyRuleCard(
    text: String,
    onAdd: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onAdd,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Add")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRuleSheet(
    subTab: Int,
    classes: Map<String, List<Int>>,
    universe: List<Int>,
    onDismiss: () -> Unit,
    onSubmitPositional: (List<Int>) -> Unit,
    onSubmitContextual: (String, List<String>, List<String>, String, String, String) -> Unit,
    onSubmitLigature: (List<String>, String, String, String) -> Unit,
    onSubmitClass: (String, List<Int>) -> Unit,
    onSubmitKern: (List<String>, List<String>, Double) -> Unit
) {
    var field1 by remember { mutableStateOf("") }
    var field2 by remember { mutableStateOf("") }
    var field3 by remember { mutableStateOf("") }
    var fieldExclude by remember { mutableStateOf("") }
    var fieldExcludeBack by remember { mutableStateOf("") }
    var fieldExcludeLook by remember { mutableStateOf("") }
    var activeField by remember { mutableIntStateOf(if (subTab == 3) 2 else 1) }

    fun appendToken(token: String) {
        fun addTo(current: String): String =
            if (current.isEmpty() || current.last().isWhitespace() || current.last() == '(' || current.last() == '!') current + token
            else if (token.startsWith(" |") || token.startsWith(" &") || token == " ") current + token
            else "$current$token"

        when (activeField) {
            1 -> field1 = addTo(field1)
            2 -> field2 = addTo(field2)
            3 -> field3 = addTo(field3)
            4 -> fieldExclude = addTo(fieldExclude)
            5 -> fieldExcludeBack = addTo(fieldExcludeBack)
            6 -> fieldExcludeLook = addTo(fieldExcludeLook)
        }
    }

    val previewText = when (subTab) {
        0 -> {
            val codes = RulePattern.expandMembers(field1, classes, universe)
            if (field1.isBlank()) null else "${codes.size} glyph(s): ${codes.take(8).joinToString(" ") { String(Character.toChars(it)) }}"
        }
        1 -> {
            val tSlots = RulePattern.parseSequence(field1)
            val bSlots = RulePattern.parseSequence(field2)
            val lSlots = RulePattern.parseSequence(field3)
            val all = bSlots + tSlots + lSlots
            val unknown = all.flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                all.isEmpty() -> null
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                else -> {
                    val parts = buildList {
                        if (bSlots.isNotEmpty()) add("Back: " + bSlots.joinToString(" → ") { RulePattern.formatSlotDisplay(it) })
                        tSlots.firstOrNull()?.let {
                            val cnt = RulePattern.expandSlot(it, classes, universe).size
                            add("Target: [${RulePattern.formatSlotDisplay(it)}] ($cnt)")
                        }
                        if (lSlots.isNotEmpty()) add("Ahead: " + lSlots.joinToString(" → ") { RulePattern.formatSlotDisplay(it) })
                        if (fieldExcludeBack.isNotBlank()) add("≠Back: ${fieldExcludeBack.trim()}")
                        if (fieldExclude.isNotBlank()) add("≠Match: ${fieldExclude.trim()}")
                        if (fieldExcludeLook.isNotBlank()) add("≠Ahead: ${fieldExcludeLook.trim()}")
                    }
                    parts.joinToString("  ·  ")
                }
            }
        }
        2 -> {
            val slots = RulePattern.parseSequence(field1)
            val unknown = slots.flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                slots.isEmpty() -> null
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                else -> {
                    val combos = RulePattern.expandSequenceCombos(slots, classes, maxCombos = 256, universe = universe)
                        .filter { seq ->
                            fieldExclude.isBlank() ||
                                !RulePattern.matchesSequenceExclusion(fieldExclude, seq, classes)
                        }.size
                    val excParts = buildList {
                        if (fieldExcludeBack.isNotBlank()) add("≠back:${fieldExcludeBack.trim()}")
                        if (fieldExclude.isNotBlank()) add("≠match:${fieldExclude.trim()}")
                        if (fieldExcludeLook.isNotBlank()) add("≠ahead:${fieldExcludeLook.trim()}")
                    }.joinToString(" ")
                    val excTag = if (excParts.isNotEmpty()) "  ·  $excParts" else ""
                    "Slots (${slots.size}): " + slots.joinToString(" → ") { "[${RulePattern.formatSlotDisplay(it)}]" } + "  ($combos match${if (combos == 1) "" else "es"})$excTag"
                }
            }
        }
        3 -> {
            val slots = RulePattern.parseSequence(field2)
            val unknown = slots.flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            val codes = RulePattern.expandMembers(field2, classes, universe)
            when {
                field2.isBlank() -> null
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                else -> "${codes.size} member(s): ${codes.take(10).joinToString(" ") { String(Character.toChars(it)) }}"
            }
        }
        else -> {
            val l = RulePattern.parseSequence(field1)
            val r = RulePattern.parseSequence(field2)
            val unknown = (l + r).flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                l.isEmpty() && r.isEmpty() -> null
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                else -> {
                    val lc = l.flatMap { RulePattern.expandSlot(it, classes, universe) }.distinct().size
                    val rc = r.flatMap { RulePattern.expandSlot(it, classes, universe) }.distinct().size
                    "$lc left × $rc right (${lc * rc} pair${if (lc * rc == 1) "" else "s"})"
                }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                when (subTab) {
                    0 -> "Clone 4 positional forms"
                    1 -> "New contextual rule"
                    2 -> "New ligature"
                    3 -> "New @class"
                    else -> "New kern pair"
                },
                style = MaterialTheme.typography.headlineMedium
            )
            when (subTab) {
                0 -> OutlinedTextField(
                    field1,
                    { field1 = it },
                    label = { Text("Char, U+E000, or @c&@v / @c!@v") },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                )
                1 -> {
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Target (char, @class, & union, | XOR, ! not)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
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
                        label = { Text("Except backtrack (optional, e.g. q, @nasals)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 5 }
                    )
                    OutlinedTextField(
                        fieldExcludeLook,
                        { fieldExcludeLook = it },
                        label = { Text("Except lookahead (optional, e.g. @marks, er)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 6 }
                    )
                    OutlinedTextField(
                        fieldExclude,
                        { fieldExclude = it },
                        label = { Text("Except target / full (optional, e.g. x, kao)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 4 }
                    )
                }
                2 -> {
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Slots (e.g. fi, @c@v, (@c!@x)@v)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
                    OutlinedTextField(
                        fieldExcludeBack,
                        { fieldExcludeBack = it },
                        label = { Text("Except backtrack (optional, e.g. @stops, s)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 5 }
                    )
                    OutlinedTextField(
                        fieldExcludeLook,
                        { fieldExcludeLook = it },
                        label = { Text("Except lookahead (optional, e.g. @marks, r)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 6 }
                    )
                    OutlinedTextField(
                        fieldExclude,
                        { fieldExclude = it },
                        label = { Text("Except match (optional, e.g. qu, xi)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 4 }
                    )
                }
                3 -> {
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Class name (e.g. consonantsNoV)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
                    OutlinedTextField(
                        field2,
                        { field2 = it },
                        label = { Text("Members (e.g. aeiou, @c!@v, @c&@v, @c|@v)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 2 }
                    )
                }
                else -> {
                    OutlinedTextField(
                        field1,
                        { field1 = it },
                        label = { Text("Left (char, @class, & union, | XOR, ! not)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 1 }
                    )
                    OutlinedTextField(
                        field2,
                        { field2 = it },
                        label = { Text("Right (char, @class, & union, | XOR, ! not)") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeField = 2 }
                    )
                    OutlinedTextField(
                        field3,
                        { field3 = it },
                        label = { Text("Kern value (e.g. -40)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    PillActionChip("& Union", false, { appendToken(" & ") })
                }
                item {
                    PillActionChip("| XOR", false, { appendToken(" | ") })
                }
                item {
                    PillActionChip("! Not", false, { appendToken("!") })
                }
                item {
                    PillActionChip("(", false, { appendToken("(") })
                }
                item {
                    PillActionChip(")", false, { appendToken(")") })
                }
                if (subTab == 1 || subTab == 2 || subTab == 4) {
                    item {
                        PillActionChip("Next", false, { appendToken(" ") })
                    }
                }
                items(classes.keys.sorted()) { name ->
                    PillActionChip("@$name", false, { appendToken("@$name") })
                }
            }

            Text(
                text = "& union · | XOR (not overlap) · ! not/except (e.g. @c!@v) · adjacent/space = followed by (e.g. @c@v). Commas separate multiple exceptions.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (previewText != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (previewText.startsWith("Unknown")) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Button(
                onClick = {
                    when (subTab) {
                        0 -> RulePattern.expandMembers(field1, classes, universe).takeIf { it.isNotEmpty() }?.let(onSubmitPositional)
                        1 -> {
                            val tSlot = RulePattern.parseSequence(field1).firstOrNull()
                            if (tSlot != null && RulePattern.parseSlotExpr(tSlot) != null) {
                                onSubmitContextual(
                                    tSlot,
                                    RulePattern.parseSequence(field2),
                                    RulePattern.parseSequence(field3),
                                    fieldExclude,
                                    fieldExcludeBack,
                                    fieldExcludeLook
                                )
                            }
                        }
                        2 -> {
                            val slots = RulePattern.parseSequence(field1)
                            if (slots.size >= 2 && slots.all { RulePattern.parseSlotExpr(it) != null }) {
                                onSubmitLigature(slots, fieldExclude, fieldExcludeBack, fieldExcludeLook)
                            }
                        }
                        3 -> {
                            val clean = field1.trim().removePrefix("@").replace(Regex("[^A-Za-z0-9_]"), "")
                            if (clean.isNotEmpty()) onSubmitClass(clean, RulePattern.expandMembers(field2, classes, universe))
                        }
                        else -> {
                            val l = RulePattern.parseSequence(field1)
                            val r = RulePattern.parseSequence(field2)
                            if (l.isNotEmpty() && r.isNotEmpty()) onSubmitKern(l, r, field3.toDoubleOrNull() ?: 0.0)
                        }
                    }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Save")
            }
        }
    }
}
