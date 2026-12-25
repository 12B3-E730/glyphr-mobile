package com.glyphrstudio.mobile.feature.projects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.ScriptTemplate
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.data.ProjectSummary
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.StudioEmptyState
import com.glyphrstudio.mobile.ui.designsystem.StudioIconBadge
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioSplitButton
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.pressScale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TOTAL_TUTORIAL_CHAPTERS = 5

private data class RangeQuickOption(
    val label: String,
    val range: CharacterRangeData
) {
    val hexSpan: String
        get() = "U+${range.begin.toString(16).uppercase().padStart(4, '0')}–${range.end.toString(16).uppercase().padStart(4, '0')}"
}

private val QUICK_RANGE_OPTIONS = listOf(
    RangeQuickOption("PUA 64", CharacterRangeData("PUA 64", 0xE000, 0xE03F)),
    RangeQuickOption("PUA 256", CharacterRangeData("PUA 256", 0xE000, 0xE0FF)),
    RangeQuickOption("Basic Latin", CharacterRangeData("Basic Latin", 0x0020, 0x007E))
)

private fun buildFontTemplate(
    direction: WritingDirection,
    option: RangeQuickOption
): ScriptTemplate = ScriptTemplate(
    id = "${direction.name.lowercase()}_${option.label.lowercase().replace(' ', '_')}",
    name = "${option.label} (${direction.name})",
    subtitle = "${option.label} · ${direction.name}",
    scriptType = "custom",
    direction = direction,
    range = option.range,
    shapingOrder = listOf("calt", "liga", "pos")
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProjectsScreen(
    vm: StudioViewModel,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape

    var showNewSheet by remember { mutableStateOf(false) }
    var directionForSheet by remember { mutableStateOf(WritingDirection.LTR) }
    var rangeForSheet by remember { mutableStateOf(QUICK_RANGE_OPTIONS.first()) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    LaunchedEffect(vm.pendingOpenNewScript) {
        if (vm.pendingOpenNewScript) {
            vm.pendingOpenNewScript = false
            directionForSheet = WritingDirection.LTR
            rangeForSheet = QUICK_RANGE_OPTIONS.first()
            showNewSheet = true
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importAnyFile(context, uri)
    }

    val openNewFont: (WritingDirection, RangeQuickOption) -> Unit = { dir, range ->
        directionForSheet = dir
        rangeForSheet = range
        showNewSheet = true
    }

    val fontCountText = if (vm.projects.isEmpty()) {
        "Font design & OpenType studio"
    } else {
        "${vm.projects.size} font${if (vm.projects.size == 1) "" else "s"}"
    }

    if (isLandscape) {
        val compact = layoutInfo.isCompactLandscape
        val sidebarWidth = if (compact) 240.dp else 280.dp
        val columns = if (layoutInfo.widthDp >= 960) 3 else 2
        val completedCount = vm.completedTutorialChapters.size.coerceIn(0, TOTAL_TUTORIAL_CHAPTERS)

        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            // Left workstation sidebar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(sidebarWidth)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = if (compact) 14.dp else 18.dp, vertical = if (compact) 14.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Glyphr Mobile",
                                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            StudioToneBadge(
                                text = "v0.5",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = fontCountText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = { openNewFont(WritingDirection.LTR, QUICK_RANGE_OPTIONS.first()) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (compact) 42.dp else 46.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("New font", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (compact) 40.dp else 44.dp)
                        ) {
                            Icon(StudioIcons.ImportFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Import", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = ".gs2 · .ttf · .otf · .woff",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Compact Guide progress card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { vm.openTutorial(0) }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StudioIconBadge(
                                    icon = StudioIcons.Guide,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    size = 34.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = "Guide",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "$completedCount/$TOTAL_TUTORIAL_CHAPTERS chapters",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StudioToneBadge(
                                    text = "$completedCount/$TOTAL_TUTORIAL_CHAPTERS",
                                    containerColor = if (completedCount == TOTAL_TUTORIAL_CHAPTERS) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    contentColor = if (completedCount == TOTAL_TUTORIAL_CHAPTERS) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    }
                                )
                            }
                            LinearProgressIndicator(
                                progress = { completedCount / TOTAL_TUTORIAL_CHAPTERS.toFloat() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (compact) 40.dp else 44.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            )

            // Right fonts grid / empty state pane
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
                    )
            ) {
                if (vm.projects.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 560.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!vm.hasDismissedTutorialBanner) {
                                TutorialWelcomeCard(
                                    onStartGuide = { vm.openTutorial(0) },
                                    onDismiss = { vm.dismissTutorialBanner() }
                                )
                            }
                            StudioEmptyState(
                                icon = StudioIcons.WorkspaceGlyphs,
                                title = "Start your first font",
                                body = "Create a font project or import an existing .gs2, .ttf, .otf, or .woff file.",
                                actionLabel = "New font",
                                onAction = { openNewFont(WritingDirection.LTR, QUICK_RANGE_OPTIONS.first()) },
                                secondaryLabel = "Import",
                                onSecondary = { importLauncher.launch(arrayOf("*/*")) }
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent fonts",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${vm.projects.size} saved",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        gridItems(vm.projects, key = { it.id }) { summary ->
                            ProjectCard(
                                summary = summary,
                                compact = true,
                                onOpen = { vm.openProject(summary.id) },
                                onRename = { renameTarget = summary },
                                onDuplicate = { vm.duplicateProject(summary.id) },
                                onExportGs2 = { vm.shareProjectGs2(context, summary.id) },
                                onDelete = { deleteTarget = summary },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    } else {
        val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                LargeFlexibleTopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Glyphr Mobile", fontWeight = FontWeight.Bold)
                            StudioToneBadge(
                                text = "v0.5",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    },
                    subtitle = { Text(fontCountText) },
                    actions = {
                        IconButton(onClick = { vm.openTutorial(0) }) {
                            Icon(StudioIcons.Guide, contentDescription = "Interactive guide")
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = "App settings")
                        }
                    },
                    scrollBehavior = scrollBehavior
                )
            },
            floatingActionButton = {
                StudioSplitButton(
                    label = "New font",
                    onPrimaryClick = { openNewFont(WritingDirection.LTR, QUICK_RANGE_OPTIONS.first()) }
                ) { dismiss ->
                    QUICK_RANGE_OPTIONS.forEach { opt ->
                        DropdownMenuItem(
                            leadingIcon = {
                                StudioToneBadge(
                                    text = "LTR",
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            },
                            text = { Text(opt.label) },
                            onClick = {
                                dismiss()
                                openNewFont(WritingDirection.LTR, opt)
                            }
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        leadingIcon = { Icon(StudioIcons.ImportFile, contentDescription = null) },
                        text = { Text("Import .gs2 / .ttf / .otf / .woff") },
                        onClick = {
                            dismiss()
                            importLauncher.launch(arrayOf("*/*"))
                        }
                    )
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (vm.projects.isEmpty()) {
                    if (!vm.hasDismissedTutorialBanner) {
                        item(key = "tutorial_welcome") {
                            TutorialWelcomeCard(
                                onStartGuide = { vm.openTutorial(0) },
                                onDismiss = { vm.dismissTutorialBanner() },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                    item {
                        StudioEmptyState(
                            icon = StudioIcons.WorkspaceGlyphs,
                            title = "Start your first font",
                            body = "Create a font project or import an existing .gs2, .ttf, .otf, or .woff file.",
                            actionLabel = "New font",
                            onAction = { openNewFont(WritingDirection.LTR, QUICK_RANGE_OPTIONS.first()) },
                            secondaryLabel = "Import",
                            onSecondary = { importLauncher.launch(arrayOf("*/*")) }
                        )
                    }
                } else {
                    item {
                        Text(
                            "Recent fonts",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    items(vm.projects, key = { it.id }) { summary ->
                        ProjectCard(
                            summary = summary,
                            compact = false,
                            onOpen = { vm.openProject(summary.id) },
                            onRename = { renameTarget = summary },
                            onDuplicate = { vm.duplicateProject(summary.id) },
                            onExportGs2 = { vm.shareProjectGs2(context, summary.id) },
                            onDelete = { deleteTarget = summary },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
                item { Spacer(Modifier.height(96.dp)) }
            }
        }
    }

    if (showNewSheet) {
        NewScriptSheet(
            initialDirection = directionForSheet,
            initialRange = rangeForSheet,
            isCreating = vm.isCreatingProject,
            onDismiss = { if (!vm.isCreatingProject) showNewSheet = false },
            onCreate = { name, tpl, metrics ->
                vm.createProject(name, tpl, metrics) {
                    showNewSheet = false
                }
            }
        )
    }

    renameTarget?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename font") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    placeholder = { Text(target.name) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.renameProject(target.id, newName)
                        renameTarget = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${target.name}\"?") },
            text = { Text("This removes the saved .gs2 project from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteProject(target.id)
                        deleteTarget = null
                    }
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TutorialWelcomeCard(
    onStartGuide: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StudioIconBadge(
                    icon = StudioIcons.Guide,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 40.dp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "New to Glyphr Mobile?",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "Walk through creating a font, drawing paths, OpenType rules, and exporting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss guide banner",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onStartGuide,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Icon(StudioIcons.Guide, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start guide")
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    summary: ProjectSummary,
    compact: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onExportGs2: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val dateStr = remember(summary.updatedAtMs) {
        SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(summary.updatedAtMs))
    }
    val cardRadius = if (compact) 22.dp else 26.dp

    if (compact) {
        Surface(
            shape = RoundedCornerShape(cardRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 1.dp,
            modifier = modifier
                .fillMaxWidth()
                .pressScale(interaction, 0.975f)
                .clip(RoundedCornerShape(cardRadius))
                .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = summary.name.take(2).uppercase(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = summary.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "Font options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                text = { Text("Rename") },
                                onClick = {
                                    menuOpen = false
                                    onRename()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(StudioIcons.Duplicate, contentDescription = null) },
                                text = { Text("Duplicate") },
                                onClick = {
                                    menuOpen = false
                                    onDuplicate()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                text = { Text("Export .gs2") },
                                onClick = {
                                    menuOpen = false
                                    onExportGs2()
                                }
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuOpen = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioToneBadge(
                        text = summary.direction,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = "${summary.drawnCount} drawn · $dateStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(cardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interaction, 0.975f)
            .clip(RoundedCornerShape(cardRadius))
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = summary.name.take(2).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = summary.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioToneBadge(
                        text = summary.direction,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = "${summary.drawnCount} drawn · $dateStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Font options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        text = { Text("Rename") },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(StudioIcons.Duplicate, contentDescription = null) },
                        text = { Text("Duplicate") },
                        onClick = {
                            menuOpen = false
                            onDuplicate()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                        text = { Text("Export .gs2") },
                        onClick = {
                            menuOpen = false
                            onExportGs2()
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewScriptSheet(
    initialDirection: WritingDirection,
    initialRange: RangeQuickOption,
    isCreating: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, ScriptTemplate, FontMeta) -> Unit
) {
    val layoutInfo = LocalStudioLayoutInfo.current
    val useTwoColumnSheet = layoutInfo.heightDp < 520 && layoutInfo.widthDp >= 600
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember { mutableStateOf("") }
    var selectedDirection by remember { mutableStateOf(initialDirection) }
    var selectedRange by remember { mutableStateOf(initialRange) }
    var upmText by remember { mutableStateOf("1000") }
    var ascentText by remember { mutableStateOf("800") }
    var descentText by remember { mutableStateOf("-200") }
    var capText by remember { mutableStateOf("700") }
    var xHeightText by remember { mutableStateOf("500") }
    var advanceText by remember { mutableStateOf("550") }
    var lineGapText by remember { mutableStateOf("0") }
    var overshootText by remember { mutableStateOf("20") }
    var lastValidUpm by remember { mutableStateOf(1000) }

    fun applyUpmScale(newUpm: Int) {
        val safeNew = newUpm.coerceIn(16, 16384)
        val cur = FontMeta(
            upm = lastValidUpm,
            ascent = ascentText.trim().toIntOrNull() ?: 800,
            descent = descentText.trim().toIntOrNull() ?: -200,
            capHeight = capText.trim().toIntOrNull() ?: 700,
            xHeight = xHeightText.trim().toIntOrNull() ?: 500,
            overshoot = overshootText.trim().toIntOrNull() ?: 20,
            lineGap = lineGapText.trim().toIntOrNull() ?: 0,
            defaultAdvanceWidth = advanceText.trim().toIntOrNull() ?: 550
        ).scaledForUpm(safeNew)
        lastValidUpm = safeNew
        upmText = safeNew.toString()
        ascentText = cur.ascent.toString()
        descentText = cur.descent.toString()
        capText = cur.capHeight.toString()
        xHeightText = cur.xHeight.toString()
        advanceText = (cur.defaultAdvanceWidth ?: 550).toString()
        lineGapText = cur.lineGap.toString()
        overshootText = cur.overshoot.toString()
    }

    val parsedUpm = upmText.trim().toIntOrNull()
    val parsedAsc = ascentText.trim().toIntOrNull()
    val parsedDesc = descentText.trim().toIntOrNull()
    val parsedCap = capText.trim().toIntOrNull()
    val parsedXh = xHeightText.trim().toIntOrNull()
    val parsedAdv = advanceText.trim().toIntOrNull()
    val parsedGap = lineGapText.trim().toIntOrNull()
    val parsedOver = overshootText.trim().toIntOrNull()

    val upmValid = parsedUpm != null && parsedUpm in 16..16384
    val verticalValid = parsedAsc != null && parsedDesc != null && parsedAsc > parsedDesc
    val advanceValid = parsedAdv != null && parsedAdv in 0..65535
    val metricsError: String? = when {
        !upmValid -> "UPM must be between 16 and 16384."
        !verticalValid -> "Ascent must be greater than descent."
        !advanceValid -> "Advance width must be 0 or higher."
        parsedCap == null || parsedXh == null || parsedGap == null || parsedOver == null ->
            "Enter whole numbers for all metrics."
        else -> null
    }

    val previewUpm = (parsedUpm ?: lastValidUpm).coerceIn(16, 16384)
    val previewAsc = (parsedAsc ?: 800).toFloat()
    val previewDesc = (parsedDesc ?: -200).toFloat()
    val previewCap = (parsedCap ?: 700).toFloat()
    val previewXh = (parsedXh ?: 500).toFloat()
    val previewAdv = (parsedAdv ?: 550).coerceIn(0, 65535).toFloat()

    val submitCreate: () -> Unit = {
        val metrics = FontMeta(
            upm = parsedUpm!!.coerceIn(16, 16384),
            ascent = parsedAsc!!,
            descent = parsedDesc!!,
            capHeight = parsedCap!!,
            xHeight = parsedXh!!,
            overshoot = parsedOver!!.coerceAtLeast(0),
            lineGap = parsedGap!!,
            defaultAdvanceWidth = parsedAdv!!.coerceIn(0, 65535)
        )
        val template = buildFontTemplate(selectedDirection, selectedRange)
        onCreate(name.trim().ifBlank { "My Font" }, template, metrics)
    }

    val identityAndOptions: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Font name") },
                placeholder = { Text("My Font") },
                trailingIcon = if (name.isNotEmpty()) {
                    {
                        IconButton(onClick = { name = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear name")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Writing direction",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val directions = WritingDirection.entries
                StudioSegmentedGroup(
                    options = directions.map { it.name },
                    selectedIndex = directions.indexOf(selectedDirection).coerceAtLeast(0),
                    onSelect = { if (!isCreating) selectedDirection = directions[it] },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Character range",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        selectedRange.hexSpan,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QUICK_RANGE_OPTIONS.forEach { option ->
                        val isSel = option.label == selectedRange.label
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .clickable(enabled = !isCreating) { selectedRange = option }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val metricsCard: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(if (useTwoColumnSheet) 12.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(if (useTwoColumnSheet) 8.dp else 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Font metrics",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = !isCreating) {
                                lastValidUpm = 1000
                                upmText = "1000"
                                ascentText = "800"
                                descentText = "-200"
                                capText = "700"
                                xHeightText = "500"
                                advanceText = "550"
                                lineGapText = "0"
                                overshootText = "20"
                            }
                    ) {
                        Text(
                            "Reset",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Live preview showing vertical metric guides and default advance box
                val ascColor = Color(0xFF60A5FA)
                val capColor = Color(0xFF34D399)
                val xhColor = Color(0xFFA78BFA)
                val baseColor = MaterialTheme.colorScheme.primary
                val descColor = Color(0xFFF59E0B)
                val advFill = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                val advEdge = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (useTwoColumnSheet) 62.dp else 76.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        val topVal = maxOf(previewUpm.toFloat(), previewAsc, 100f)
                        val botVal = minOf(-(previewUpm * 0.35f), previewDesc, -50f)
                        val span = (topVal - botVal).coerceAtLeast(100f)
                        fun mapY(v: Float): Float = ((topVal - v) / span) * size.height
                        val dash = PathEffect.dashPathEffect(floatArrayOf(7f, 5f))
                        val advFrac = (previewAdv / previewUpm.toFloat()).coerceIn(0f, 1.4f)
                        val boxW = (size.height * 0.9f * advFrac).coerceIn(0f, size.width * 0.85f)
                        val boxLeft = (size.width - boxW) * 0.5f
                        val yTop = mapY(previewAsc)
                        val yBot = mapY(previewDesc)
                        drawRect(
                            color = advFill,
                            topLeft = Offset(boxLeft, minOf(yTop, yBot)),
                            size = Size(boxW, kotlin.math.abs(yBot - yTop))
                        )
                        drawLine(advEdge, Offset(boxLeft, 0f), Offset(boxLeft, size.height), strokeWidth = 2f)
                        drawLine(advEdge, Offset(boxLeft + boxW, 0f), Offset(boxLeft + boxW, size.height), strokeWidth = 2f, pathEffect = dash)
                        listOf(
                            Triple(previewAsc, ascColor, false),
                            Triple(previewCap, capColor, false),
                            Triple(previewXh, xhColor, false),
                            Triple(0f, baseColor, true),
                            Triple(previewDesc, descColor, false)
                        ).forEach { (v, col, solid) ->
                            val sy = mapY(v)
                            drawLine(
                                color = col,
                                start = Offset(0f, sy),
                                end = Offset(size.width, sy),
                                strokeWidth = if (solid) 2.5f else 1.8f,
                                pathEffect = if (solid) null else dash
                            )
                        }
                    }
                }

                // UPM presets + field
                if (useTwoColumnSheet) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "UPM",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            listOf(1000, 1024, 2048).forEach { preset ->
                                val isSel = parsedUpm == preset
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isSel) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable(enabled = !isCreating) { applyUpmScale(preset) }
                                ) {
                                    Text(
                                        preset.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSel) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = upmText,
                            onValueChange = { upmText = it },
                            label = { Text("Custom UPM", maxLines = 1) },
                            singleLine = true,
                            isError = !upmValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "UPM",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        listOf(1000, 1024, 2048).forEach { preset ->
                            val isSel = parsedUpm == preset
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isSel) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = !isCreating) { applyUpmScale(preset) }
                            ) {
                                Text(
                                    preset.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        OutlinedTextField(
                            value = upmText,
                            onValueChange = { upmText = it },
                            singleLine = true,
                            isError = !upmValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 2-column numeric metric fields
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricNumberField("Ascent", ascentText, { ascentText = it }, isError = !verticalValid, signed = true, modifier = Modifier.weight(1f))
                    MetricNumberField("Descent", descentText, { descentText = it }, isError = !verticalValid, signed = true, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricNumberField("Cap height", capText, { capText = it }, isError = parsedCap == null, signed = true, modifier = Modifier.weight(1f))
                    MetricNumberField("x-Height", xHeightText, { xHeightText = it }, isError = parsedXh == null, signed = true, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricNumberField("Advance width", advanceText, { advanceText = it }, isError = !advanceValid, signed = false, modifier = Modifier.weight(1f))
                    MetricNumberField("Line gap", lineGapText, { lineGapText = it }, isError = parsedGap == null, signed = true, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricNumberField("Overshoot", overshootText, { overshootText = it }, isError = parsedOver == null, signed = false, modifier = Modifier.weight(1f))
                    Spacer(Modifier.weight(1f))
                }
                if (metricsError != null) {
                    Text(
                        metricsError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = if (useTwoColumnSheet) 20.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (useTwoColumnSheet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("New font", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = submitCreate,
                        enabled = !isCreating && metricsError == null,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        modifier = Modifier.height(42.dp)
                    ) {
                        if (isCreating) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("Creating...")
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Create font", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(modifier = Modifier.weight(1f)) { identityAndOptions() }
                    Box(modifier = Modifier.weight(1.05f)) { metricsCard() }
                }
            } else {
                Text("New font", style = MaterialTheme.typography.headlineMedium)
                identityAndOptions()
                metricsCard()
                Button(
                    onClick = submitCreate,
                    enabled = !isCreating && metricsError == null,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (isCreating) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.size(10.dp))
                        Text("Creating...")
                    } else {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Create font")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean,
    signed: Boolean,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (signed) KeyboardType.Text else KeyboardType.Number
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    )
}
