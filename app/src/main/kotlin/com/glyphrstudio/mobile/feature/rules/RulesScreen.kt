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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.AppScreen
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.ContextualRuleData
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.KernGroupData
import com.glyphrstudio.mobile.core.model.NeographyPresets
import com.glyphrstudio.mobile.core.model.RulePattern
import com.glyphrstudio.mobile.core.opentype.OpenTypeCompiler
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalSemanticGlyphColors
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge

private val RULE_TABS = listOf("Sequence", "Context", "Anchors", "Spacing", "Classes", "FEA")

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
    val compiledPreview = remember(vm.revision, subTab) {
        if (subTab == 4 || subTab == 5) OpenTypeCompiler.compile(project) else null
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
            if (subTab != 5) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (subTab) {
                                0 -> "Sequence → Glyph"
                                1 -> "Context Swap & Forms"
                                2 -> "Anchor Drop"
                                3 -> "Spacing & Shift"
                                else -> "Glyph Classes"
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
            }

            when (subTab) {
                0 -> { // Builder #1: Sequence -> Glyph (liga, rlig, dlig, clig, ccmp, GSUB Type 2/4)
                    val ligas = project.ligatures.values.toList()
                    if (ligas.isEmpty()) {
                        item {
                            EmptyRuleCard(
                                text = "Combine multi-glyph or @class sequences (like fi, tsh, or @c@v) into one glyph — or map 1 glyph to many (GSUB Type 2). Cartesian @c@v rules unroll longest-first automatically.",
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
                                    }) { Icon(Icons.Default.Delete, contentDescription = "Delete sequence rule") }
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
                                onAdd = { showAddDialog = true }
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
                                    .clickable { vm.navigateTo(AppScreen.Draw(itemId)) }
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
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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
                                    }
                                }
                            }
                        }
                    }
                }
                3 -> { // Builder #4: Spacing & Shift (kern, vkrn, dist, GPOS 1/2/7/8)
                    val kerns = project.kerning.entries.toList()
                    if (kerns.isEmpty()) {
                        item {
                            EmptyRuleCard(
                                text = "Pair kerning (GPOS Type 2), 3+ glyph or contextual sequences (GPOS Type 7/8), and Δx / Δy / Δadv shifts (kern / vkrn / dist). Use @classes with &, ^, !, or .suffix.",
                                onAdd = { showAddDialog = true }
                            )
                        }
                    } else {
                        items(kerns, key = { it.key }) { (kId, kg) ->
                            val isSeq = kg.isContextualOrSequence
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
                                        val title = if (kg.sequence.isNotEmpty()) {
                                            val b = if (kg.backtrackPattern.isNotEmpty()) "${kg.backtrackPattern.joinToString(" ")} › " else ""
                                            val a = if (kg.lookaheadPattern.isNotEmpty()) " › ${kg.lookaheadPattern.joinToString(" ")}" else ""
                                            b + kg.sequence.joinToString(" ") { RulePattern.formatSlotDisplay(it) } + a
                                        } else {
                                            "${formatKernGroup(kg.leftGroup)}  +  ${formatKernGroup(kg.rightGroup)}"
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(title, style = MaterialTheme.typography.titleMedium)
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
                                            Text("${kg.value.toInt()} u", style = MaterialTheme.typography.labelSmall)
                                            IconButton(
                                                onClick = { vm.updateProject { it.copy(kerning = it.kerning - kId) } },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete spacing rule")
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
                                onAdd = { showAddDialog = true }
                            )
                        }
                    } else {
                        items(classNames, key = { it }) { name ->
                            val members = project.neography.classes[name].orEmpty()
                            val expr = project.neography.classExpressions[name].orEmpty()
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
                                            if (expr.isNotBlank()) expr
                                            else members.joinToString(" ") { String(Character.toChars(it)) },
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        val count = compiledPreview?.resolvedClasses?.get(name)?.size ?: members.size
                                        Text(
                                            "$count glyph${if (count == 1) "" else "s"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        vm.updateProject {
                                            it.copy(
                                                neography = it.neography.copy(
                                                    classes = it.neography.classes - name,
                                                    classExpressions = it.neography.classExpressions - name
                                                )
                                            )
                                        }
                                    }) { Icon(Icons.Default.Delete, contentDescription = "Delete class") }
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
    }

    if (showAddDialog) {
        AddRuleSheet(
            subTab = subTab,
            classes = project.neography.classes,
            universe = universe,
            onDismiss = { showAddDialog = false },
            onSubmitSequence = { slots, outGlyphs, featureTag, excMatch, excBack, excLook ->
                showAddDialog = false
                val isComplex = slots.any(RulePattern::isComplex)
                val repCodes = slots.mapNotNull { RulePattern.expandSlot(it, project.neography.classes, universe).firstOrNull() }
                val id = if (!isComplex && repCodes.size == slots.size && outGlyphs.isEmpty()) {
                    "liga-" + repCodes.joinToString("-") { "0x${it.toString(16).uppercase()}" }
                } else {
                    "liga-pat-${System.currentTimeMillis() % 100000}"
                }
                val lig = GlyphData(
                    id = id,
                    gsub = if (repCodes.size == slots.size) repCodes else emptyList(),
                    gsubPattern = if (isComplex || outGlyphs.isNotEmpty()) slots else emptyList(),
                    gsubOut = outGlyphs,
                    gsubExclude = excMatch.trim(),
                    gsubExcludeBacktrack = excBack.trim(),
                    gsubExcludeLookahead = excLook.trim(),
                    advanceWidth = 700.0
                )
                vm.updateProject {
                    it.withUpdatedItem(lig).copy(
                        neography = it.neography.copy(ligatureFeatures = it.neography.ligatureFeatures + (id to featureTag))
                    )
                }
            },
            onSubmitContextual = { targetSlot, backtrackSlots, lookaheadSlots, excMatch, excBack, excLook, createPosForms ->
                showAddDialog = false
                if (createPosForms) {
                    val codes = RulePattern.expandSlot(targetSlot, project.neography.classes, universe)
                    codes.forEach { cp ->
                        listOf("isolated", "initial", "medial", "final").forEach {
                            vm.openOrCreatePositionalForm(cp, it)
                        }
                    }
                    return@AddRuleSheet
                }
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
                        exclude = excMatch.trim(),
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
            onSubmitAnchor = { glyphToken, anchorName, x, y ->
                showAddDialog = false
                val cp = RulePattern.expandSlot(glyphToken, project.neography.classes, universe).firstOrNull()
                val itemId = when {
                    cp != null -> com.glyphrstudio.mobile.core.model.canonicalGlyphId(cp)
                    else -> glyphToken.trim()
                }
                if (itemId.isNotBlank()) {
                    val kind = when {
                        anchorName.startsWith("_") -> "mark"
                        anchorName.equals("entry", true) -> "entry"
                        anchorName.equals("exit", true) -> "exit"
                        else -> "base"
                    }
                    vm.setOrUpdateAnchor(itemId, GlyphAnchorData(name = anchorName.trim(), x = x, y = y, kind = kind))
                }
            },
            onSubmitSpacing = { leftSlots, rightSlots, seqSlots, backSlots, aheadSlots, valNum, dx, dy, dAdv, featTag ->
                showAddDialog = false
                val id = "kern-${System.currentTimeMillis() % 100000}"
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
                showAddDialog = false
                vm.updateProject {
                    val nextClasses = if (codes.isNotEmpty()) it.neography.classes + (name to codes) else it.neography.classes - name
                    val nextExprs = it.neography.classExpressions + (name to rawExpr.trim())
                    it.copy(neography = it.neography.copy(classes = nextClasses, classExpressions = nextExprs))
                }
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
    onSubmitSequence: (List<String>, List<String>, String, String, String, String) -> Unit,
    onSubmitContextual: (String, List<String>, List<String>, String, String, String, Boolean) -> Unit,
    onSubmitAnchor: (String, String, Double, Double) -> Unit,
    onSubmitSpacing: (List<String>, List<String>, List<String>, List<String>, List<String>, Double, Double, Double, Double, String) -> Unit,
    onSubmitClass: (String, String, List<Int>) -> Unit
) {
    var field1 by remember { mutableStateOf("") }
    var field2 by remember { mutableStateOf("") }
    var field3 by remember { mutableStateOf("") }
    var field4 by remember { mutableStateOf("") }
    var fieldExclude by remember { mutableStateOf("") }
    var fieldExcludeBack by remember { mutableStateOf("") }
    var fieldExcludeLook by remember { mutableStateOf("") }
    var featureTag by remember { mutableStateOf(if (subTab == 3) "kern" else "liga") }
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
            val unknown = slots.flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                slots.isEmpty() -> null
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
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
            val l = RulePattern.parseSequence(field2)
            val unknown = (seq + l).flatMap { RulePattern.findUnknownClasses(it, classes) }.distinct()
            when {
                unknown.isNotEmpty() -> "Unknown class: ${unknown.joinToString { "@$it" }}"
                seq.size > 2 -> "Contextual GPOS Type 7/8 (${seq.size}-glyph sequence)"
                seq.size == 2 -> "Pair GPOS Type 2"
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
                    0 -> "Sequence → Glyph"
                    1 -> "Context Swap"
                    2 -> "Add Anchor"
                    3 -> "Spacing & Shift"
                    else -> "New @class"
                },
                style = MaterialTheme.typography.headlineMedium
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Create 4 positional forms (init/medi/fina/isol)", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = createPosForms, onCheckedChange = { createPosForms = it })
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

            Button(
                enabled = !pipeError,
                onClick = {
                    when (subTab) {
                        0 -> {
                            val slots = RulePattern.parseSequence(field1)
                            val outList = field2.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                            if ((slots.size >= 2 || (slots.size == 1 && outList.isNotEmpty())) &&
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
                            } else if (seqSlots.isNotEmpty()) {
                                onSubmitSpacing(emptyList(), emptyList(), seqSlots, backSlots, aheadSlots, kVal, dx, dy, 0.0, featureTag)
                            }
                        }
                        else -> {
                            val clean = field1.trim().removePrefix("@").replace(Regex("[^A-Za-z0-9_]"), "")
                            if (clean.isNotEmpty() && !RulePattern.containsPipeOperator(field2)) {
                                onSubmitClass(clean, field2, RulePattern.expandMembers(field2, classes, universe))
                            }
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
