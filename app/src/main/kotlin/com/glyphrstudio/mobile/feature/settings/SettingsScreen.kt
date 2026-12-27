package com.glyphrstudio.mobile.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.validation.PreflightCheck
import com.glyphrstudio.mobile.core.validation.PreflightValidator
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.StudioContainedLoader
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioThemeMode
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.UnicodeBlockPickerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TOTAL_TUTORIAL_CHAPTERS = 5

private data class MetricEditRequest(
    val label: String,
    val initial: Int,
    val min: Int,
    val max: Int,
    val onApply: (Int) -> Unit
)

private enum class AppSettingsCategory(val label: String) {
    APPEARANCE("Appearance"),
    GUIDE("Guide"),
    ABOUT("About")
}

private enum class FontSettingsCategory(val label: String) {
    METRICS("Metrics"),
    RANGES("Ranges"),
    FONT("Font"),
    EXPORT("Export"),
    ALL("All")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    vm: StudioViewModel,
    inProject: Boolean
) {
    val context = LocalContext.current
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape
    val project = if (inProject) vm.currentProject else null

    var editMetric by remember { mutableStateOf<MetricEditRequest?>(null) }
    var showBlockPicker by remember { mutableStateOf(false) }
    var showApplyAdvanceConfirm by remember { mutableStateOf(false) }
    var selectedAppCategory by remember { mutableStateOf(AppSettingsCategory.APPEARANCE) }
    var selectedFontCategory by remember { mutableStateOf(FontSettingsCategory.METRICS) }

    val saveTtfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/ttf")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "ttf") }

    val saveOtfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/otf")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "otf") }

    val saveWoffLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/woff")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "woff") }

    val saveWoff2Launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/woff2")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "woff2") }

    val saveUfoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "ufo") }

    val saveGlyphsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "glyphs") }

    val saveVariableTtfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/ttf")
    ) { uri -> if (uri != null) vm.exportVariableFontToUri(context, uri) }

    var pendingStaticInstance by remember { mutableStateOf<Pair<Map<String, Double>, String>?>(null) }
    val saveStaticInstanceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/ttf")
    ) { uri ->
        val pending = pendingStaticInstance
        pendingStaticInstance = null
        if (uri != null && pending != null) {
            vm.exportStaticInstanceToUri(context, uri, pending.first, pending.second)
        }
    }

    val saveGs2Launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> if (uri != null) vm.exportGs2ToUri(uri) }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    if (isLandscape) {
        val compact = layoutInfo.isCompactLandscape
        val railWidth = if (compact) 190.dp else 220.dp
        val completedCount = vm.completedTutorialChapters.size.coerceIn(0, TOTAL_TUTORIAL_CHAPTERS)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            // Sleek compact 48dp top bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                        .height(48.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = { vm.navigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = if (project != null) "Font settings" else "App settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = project?.settings?.project?.name ?: "Glyphr Mobile",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    IconButton(onClick = { vm.openTutorial(0) }) {
                        Icon(StudioIcons.Guide, contentDescription = "Interactive guide")
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            // 2-pane split: category rail + centered scrollable detail pane
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(railWidth)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (project == null) {
                            SettingsRailItem(
                                label = AppSettingsCategory.APPEARANCE.label,
                                icon = StudioIcons.Tune,
                                selected = selectedAppCategory == AppSettingsCategory.APPEARANCE,
                                onClick = { selectedAppCategory = AppSettingsCategory.APPEARANCE }
                            )
                            SettingsRailItem(
                                label = AppSettingsCategory.GUIDE.label,
                                icon = StudioIcons.Guide,
                                selected = selectedAppCategory == AppSettingsCategory.GUIDE,
                                badge = "$completedCount/$TOTAL_TUTORIAL_CHAPTERS",
                                onClick = { selectedAppCategory = AppSettingsCategory.GUIDE }
                            )
                            SettingsRailItem(
                                label = AppSettingsCategory.ABOUT.label,
                                icon = Icons.Default.Settings,
                                selected = selectedAppCategory == AppSettingsCategory.ABOUT,
                                badge = "v0.5",
                                onClick = { selectedAppCategory = AppSettingsCategory.ABOUT }
                            )
                        } else {
                            SettingsRailItem(
                                label = FontSettingsCategory.METRICS.label,
                                icon = StudioIcons.Tune,
                                selected = selectedFontCategory == FontSettingsCategory.METRICS,
                                badge = "${project.settings.font.upm}",
                                onClick = { selectedFontCategory = FontSettingsCategory.METRICS }
                            )
                            SettingsRailItem(
                                label = FontSettingsCategory.RANGES.label,
                                icon = StudioIcons.WorkspaceGlyphs,
                                selected = selectedFontCategory == FontSettingsCategory.RANGES,
                                badge = "${project.settings.project.characterRanges.size}",
                                onClick = { selectedFontCategory = FontSettingsCategory.RANGES }
                            )
                            SettingsRailItem(
                                label = FontSettingsCategory.FONT.label,
                                icon = StudioIcons.WorkspaceType,
                                selected = selectedFontCategory == FontSettingsCategory.FONT,
                                badge = project.neography.writingDirection.name,
                                onClick = { selectedFontCategory = FontSettingsCategory.FONT }
                            )
                            SettingsRailItem(
                                label = FontSettingsCategory.EXPORT.label,
                                icon = Icons.Default.Share,
                                selected = selectedFontCategory == FontSettingsCategory.EXPORT,
                                onClick = { selectedFontCategory = FontSettingsCategory.EXPORT }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 6.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            SettingsRailItem(
                                label = FontSettingsCategory.ALL.label,
                                icon = StudioIcons.Grid,
                                selected = selectedFontCategory == FontSettingsCategory.ALL,
                                onClick = { selectedFontCategory = FontSettingsCategory.ALL }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 6.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            SettingsRailItem(
                                label = "Guide",
                                icon = StudioIcons.Guide,
                                selected = false,
                                badge = "$completedCount/$TOTAL_TUTORIAL_CHAPTERS",
                                onClick = { vm.openTutorial(0) }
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

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Bottom)
                        )
                ) {
                    if (project == null) {
                        AnimatedContent(
                            targetState = selectedAppCategory,
                            transitionSpec = {
                                (fadeIn(tween(150)) + slideInVertically(tween(170)) { it / 28 }) togetherWith
                                    (fadeOut(tween(100)) + slideOutVertically(tween(120)) { -it / 32 })
                            },
                            label = "appSettingsPane"
                        ) { category ->
                            CenteredSettingsPane {
                                when (category) {
                                    AppSettingsCategory.APPEARANCE -> AppearanceCard(vm)
                                    AppSettingsCategory.GUIDE -> InteractiveGuideCard(vm)
                                    AppSettingsCategory.ABOUT -> AboutCard(vm)
                                }
                            }
                        }
                    } else {
                        AnimatedContent(
                            targetState = selectedFontCategory,
                            transitionSpec = {
                                (fadeIn(tween(150)) + slideInVertically(tween(170)) { it / 28 }) togetherWith
                                    (fadeOut(tween(100)) + slideOutVertically(tween(120)) { -it / 32 })
                            },
                            label = "fontSettingsPane"
                        ) { category ->
                            CenteredSettingsPane {
                                when (category) {
                                    FontSettingsCategory.METRICS -> MetricsCard(
                                        vm = vm,
                                        project = project,
                                        onEditMetric = { editMetric = it },
                                        onRequestApplyAdvance = { showApplyAdvanceConfirm = true }
                                    )
                                    FontSettingsCategory.RANGES -> RangesCard(
                                        vm = vm,
                                        project = project,
                                        onOpenBlockPicker = { showBlockPicker = true }
                                    )
                                    FontSettingsCategory.FONT -> {
                                        FontInfoCard(vm = vm, project = project)
                                        PaletteCard(vm = vm, project = project)
                                        MastersAndAxesCard(
                                            vm = vm,
                                            project = project,
                                            onExportVariableTtf = { saveVariableTtfLauncher.launch("$it.ttf") },
                                            onExportStaticInstance = { fileBase, location, instName ->
                                                pendingStaticInstance = location to instName
                                                saveStaticInstanceLauncher.launch("$fileBase.ttf")
                                            }
                                        )
                                    }
                                    FontSettingsCategory.EXPORT -> {
                                        ExportCard(
                                            vm = vm,
                                            project = project,
                                            isDark = isDark,
                                            onSaveTtf = { saveTtfLauncher.launch("$it.ttf") },
                                            onSaveOtf = { saveOtfLauncher.launch("$it.otf") },
                                            onSaveWoff = { saveWoffLauncher.launch("$it.woff") },
                                            onSaveWoff2 = { saveWoff2Launcher.launch("$it.woff2") },
                                            onSaveUfo = { saveUfoLauncher.launch("$it.ufo.zip") },
                                            onSaveGlyphs = { saveGlyphsLauncher.launch("$it.glyphs") },
                                            onSaveVariableTtf = { saveVariableTtfLauncher.launch("$it-VF.ttf") },
                                            onShareTtf = { vm.exportAndShareFont(context, "ttf") },
                                            onSaveGs2 = { saveGs2Launcher.launch("$it.gs2") }
                                        )
                                        SnapshotsCard(vm = vm, project = project)
                                    }
                                    FontSettingsCategory.ALL -> {
                                        MetricsCard(
                                            vm = vm,
                                            project = project,
                                            onEditMetric = { editMetric = it },
                                            onRequestApplyAdvance = { showApplyAdvanceConfirm = true }
                                        )
                                        RangesCard(
                                            vm = vm,
                                            project = project,
                                            onOpenBlockPicker = { showBlockPicker = true }
                                        )
                                        FontInfoCard(vm = vm, project = project)
                                        PaletteCard(vm = vm, project = project)
                                        MastersAndAxesCard(
                                            vm = vm,
                                            project = project,
                                            onExportVariableTtf = { saveVariableTtfLauncher.launch("$it.ttf") },
                                            onExportStaticInstance = { fileBase, location, instName ->
                                                pendingStaticInstance = location to instName
                                                saveStaticInstanceLauncher.launch("$fileBase.ttf")
                                            }
                                        )
                                        ExportCard(
                                            vm = vm,
                                            project = project,
                                            isDark = isDark,
                                            onSaveTtf = { saveTtfLauncher.launch("$it.ttf") },
                                            onSaveOtf = { saveOtfLauncher.launch("$it.otf") },
                                            onSaveWoff = { saveWoffLauncher.launch("$it.woff") },
                                            onSaveWoff2 = { saveWoff2Launcher.launch("$it.woff2") },
                                            onSaveUfo = { saveUfoLauncher.launch("$it.ufo.zip") },
                                            onSaveGlyphs = { saveGlyphsLauncher.launch("$it.glyphs") },
                                            onSaveVariableTtf = { saveVariableTtfLauncher.launch("$it-VF.ttf") },
                                            onShareTtf = { vm.exportAndShareFont(context, "ttf") },
                                            onSaveGs2 = { saveGs2Launcher.launch("$it.gs2") }
                                        )
                                        SnapshotsCard(vm = vm, project = project)
                                    }
                                }
                            }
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
                        Text(
                            text = if (project != null) "Font Settings" else "App Settings",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    subtitle = if (project != null) {
                        { Text(project.settings.project.name) }
                    } else {
                        { Text("Glyphr Mobile") }
                    },
                    navigationIcon = {
                        IconButton(onClick = { vm.navigateBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (project != null) {
                            IconButton(onClick = { vm.openTutorial(0) }) {
                                Icon(StudioIcons.Guide, contentDescription = "Interactive guide")
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (project == null) {
                    item { AppearanceCard(vm) }
                    item { InteractiveGuideCard(vm) }
                    item { AboutCard(vm) }
                } else {
                    item {
                        MetricsCard(
                            vm = vm,
                            project = project,
                            onEditMetric = { editMetric = it },
                            onRequestApplyAdvance = { showApplyAdvanceConfirm = true }
                        )
                    }
                    item {
                        RangesCard(
                            vm = vm,
                            project = project,
                            onOpenBlockPicker = { showBlockPicker = true }
                        )
                    }
                    item { FontInfoCard(vm = vm, project = project) }
                    item { PaletteCard(vm = vm, project = project) }
                    item {
                        MastersAndAxesCard(
                            vm = vm,
                            project = project,
                            onExportVariableTtf = { saveVariableTtfLauncher.launch("$it.ttf") },
                            onExportStaticInstance = { fileBase, location, instName ->
                                pendingStaticInstance = location to instName
                                saveStaticInstanceLauncher.launch("$fileBase.ttf")
                            }
                        )
                    }
                    item {
                        ExportCard(
                            vm = vm,
                            project = project,
                            isDark = isDark,
                            onSaveTtf = { saveTtfLauncher.launch("$it.ttf") },
                            onSaveOtf = { saveOtfLauncher.launch("$it.otf") },
                            onSaveWoff = { saveWoffLauncher.launch("$it.woff") },
                            onSaveWoff2 = { saveWoff2Launcher.launch("$it.woff2") },
                            onSaveUfo = { saveUfoLauncher.launch("$it.ufo.zip") },
                            onSaveGlyphs = { saveGlyphsLauncher.launch("$it.glyphs") },
                            onSaveVariableTtf = { saveVariableTtfLauncher.launch("$it-VF.ttf") },
                            onShareTtf = { vm.exportAndShareFont(context, "ttf") },
                            onSaveGs2 = { saveGs2Launcher.launch("$it.gs2") }
                        )
                    }
                    item { SnapshotsCard(vm = vm, project = project) }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    if (showBlockPicker && project != null) {
        UnicodeBlockPickerSheet(
            activeRanges = project.settings.project.characterRanges,
            onAddRange = { vm.addRange(it) },
            onRemoveRange = { b, e -> vm.removeRange(b, e) },
            onDismiss = { showBlockPicker = false }
        )
    }

    if (showApplyAdvanceConfirm && project != null) {
        val adv = project.settings.font.resolvedDefaultAdvanceWidth()
        val existingCount = project.glyphs.size + project.ligatures.size +
            project.positionalAlternatives.size + project.contextualAlternatives.size
        AlertDialog(
            onDismissRequest = { showApplyAdvanceConfirm = false },
            title = { Text("Apply advance width?") },
            text = {
                Text(
                    "This sets advance width to ${adv.toInt()} on all $existingCount glyphs, ligatures, positional, and contextual rules in this font."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.applyAdvanceWidthToAll(adv)
                    showApplyAdvanceConfirm = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showApplyAdvanceConfirm = false }) { Text("Cancel") }
            }
        )
    }

    editMetric?.let { req ->
        var txt by remember(req.label) { mutableStateOf(req.initial.toString()) }
        AlertDialog(
            onDismissRequest = { editMetric = null },
            title = { Text(req.label) },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    placeholder = { Text("${req.min}..${req.max}") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = txt.trim().toIntOrNull()?.coerceIn(req.min, req.max)
                    if (parsed != null) req.onApply(parsed)
                    editMetric = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { editMetric = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CenteredSettingsPane(
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsRailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badge: String? = null,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "settingsRailBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "settingsRailFg"
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (badge != null) {
                StudioToneBadge(
                    text = badge,
                    containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AppearanceCard(vm: StudioViewModel) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val modes = StudioThemeMode.entries
            StudioSegmentedGroup(
                options = listOf("You", "Cobalt", "Paper", "OLED"),
                selectedIndex = modes.indexOf(vm.themeMode),
                onSelect = { vm.themeMode = modes[it] },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun InteractiveGuideCard(vm: StudioViewModel) {
    val completedCount = vm.completedTutorialChapters.size.coerceIn(0, TOTAL_TUTORIAL_CHAPTERS)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Interactive guide", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                StudioToneBadge(
                    text = "$completedCount/$TOTAL_TUTORIAL_CHAPTERS completed",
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
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
            )
            Text(
                text = "Walk through creating fonts, drawing contours, building OpenType rules, and exporting fonts.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { vm.openTutorial(0) },
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(StudioIcons.Guide, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open guide")
                }
                TextButton(onClick = { vm.resetTutorialProgress() }) {
                    Text("Reset tips")
                }
            }
        }
    }
}

@Composable
private fun AboutCard(vm: StudioViewModel) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("About", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Glyphr Mobile v0.5.3",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Material 3 Expressive · ${vm.projects.size} saved font${if (vm.projects.size == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MetricsCard(
    vm: StudioViewModel,
    project: GlyphrProject,
    onEditMetric: (MetricEditRequest) -> Unit,
    onRequestApplyAdvance: () -> Unit
) {
    val font = project.settings.font
    val defAdvVal = font.resolvedDefaultAdvanceWidth().toInt()
    var ascent by remember(font.ascent) { mutableFloatStateOf(font.ascent.toFloat()) }
    var cap by remember(font.capHeight) { mutableFloatStateOf(font.capHeight.toFloat()) }
    var xh by remember(font.xHeight) { mutableFloatStateOf(font.xHeight.toFloat()) }
    var desc by remember(font.descent) { mutableFloatStateOf(font.descent.toFloat()) }
    var defAdv by remember(defAdvVal) { mutableFloatStateOf(defAdvVal.toFloat()) }
    var lineGap by remember(font.lineGap) { mutableFloatStateOf(font.lineGap.toFloat()) }
    var overshoot by remember(font.overshoot) { mutableFloatStateOf(font.overshoot.toFloat()) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Metrics (${font.upm} UPM)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                        onEditMetric(
                            MetricEditRequest("Units per Em (UPM)", font.upm, 16, 16384) { newUpm ->
                                vm.updateProject {
                                    it.copy(settings = it.settings.copy(font = it.settings.font.scaledForUpm(newUpm)))
                                }
                            }
                        )
                    }
                ) {
                    Text(
                        "Edit UPM",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1000, 1024, 2048).forEach { preset ->
                    val isSel = font.upm == preset
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isSel) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                            if (font.upm != preset) {
                                vm.updateProject {
                                    it.copy(settings = it.settings.copy(font = it.settings.font.scaledForUpm(preset)))
                                }
                            }
                        }
                    ) {
                        Text(
                            preset.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Live visual metrics diagram (vertical guides + default advance box)
            val ascColor = Color(0xFF60A5FA)
            val capColor = Color(0xFF34D399)
            val xhColor = Color(0xFFA78BFA)
            val baseColor = MaterialTheme.colorScheme.primary
            val descColor = Color(0xFFF59E0B)
            val advColor = Color(0xFF06B6D4)
            val advFill = advColor.copy(alpha = 0.14f)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth().height(92.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
                    val topVal = maxOf(font.upm.toFloat(), ascent, 100f)
                    val botVal = minOf(-(font.upm * 0.45f), desc, -50f)
                    val span = (topVal - botVal).coerceAtLeast(100f)
                    fun mapY(v: Float): Float = ((topVal - v) / span) * size.height
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    val advFrac = (defAdv / font.upm.coerceAtLeast(16).toFloat()).coerceIn(0f, 1.5f)
                    val boxW = (size.height * 0.92f * advFrac).coerceIn(0f, size.width * 0.85f)
                    val boxLeft = (size.width - boxW) * 0.5f
                    val yTop = mapY(ascent)
                    val yBot = mapY(desc)
                    drawRect(
                        color = advFill,
                        topLeft = Offset(boxLeft, minOf(yTop, yBot)),
                        size = Size(boxW, kotlin.math.abs(yBot - yTop))
                    )
                    drawLine(advColor.copy(alpha = 0.8f), Offset(boxLeft, 0f), Offset(boxLeft, size.height), strokeWidth = 2f)
                    drawLine(advColor.copy(alpha = 0.8f), Offset(boxLeft + boxW, 0f), Offset(boxLeft + boxW, size.height), strokeWidth = 2f, pathEffect = dash)
                    listOf(
                        Triple(ascent, ascColor, false),
                        Triple(cap, capColor, false),
                        Triple(xh, xhColor, false),
                        Triple(0f, baseColor, true),
                        Triple(desc, descColor, false)
                    ).forEach { (v, col, solid) ->
                        val sy = mapY(v)
                        drawLine(
                            color = col,
                            start = Offset(0f, sy),
                            end = Offset(size.width, sy),
                            strokeWidth = if (solid) 3f else 2f,
                            pathEffect = if (solid) null else dash
                        )
                    }
                }
            }

            val safeUpm = font.upm.coerceAtLeast(16)
            val advMin = 0f
            val advMax = maxOf((safeUpm * 1.5f), defAdv)
            MetricSliderRow(
                label = "Default advance",
                value = defAdv.toInt(),
                dotColor = advColor,
                range = advMin..advMax,
                onValueChange = { defAdv = it },
                onCommit = { v ->
                    defAdv = v.toFloat()
                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(defaultAdvanceWidth = v))) }
                },
                onRequestExact = {
                    onEditMetric(
                        MetricEditRequest("Default advance width", defAdv.toInt(), 0, 65535) { v ->
                            defAdv = v.toFloat()
                            vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(defaultAdvanceWidth = v))) }
                        }
                    )
                }
            )
            val existingCount = project.glyphs.size + project.ligatures.size +
                project.positionalAlternatives.size + project.contextualAlternatives.size
            if (existingCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onRequestApplyAdvance)
                    ) {
                        Text(
                            "Apply ${defAdv.toInt()} to all ($existingCount)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            val ascMin = minOf((safeUpm * 0.4f), ascent)
            val ascMax = maxOf((safeUpm * 1.1f), ascent)
            MetricSliderRow(
                label = "Ascent",
                value = ascent.toInt(),
                dotColor = ascColor,
                range = ascMin..ascMax,
                onValueChange = { ascent = it },
                onCommit = { v ->
                    ascent = v.toFloat()
                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(ascent = v))) }
                },
                onRequestExact = {
                    onEditMetric(
                        MetricEditRequest("Ascent", ascent.toInt(), ascMin.toInt(), ascMax.toInt()) { v ->
                            ascent = v.toFloat()
                            vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(ascent = v))) }
                        }
                    )
                }
            )
            val capMin = minOf((safeUpm * 0.3f), cap)
            val capMax = maxOf(safeUpm.toFloat(), cap)
            MetricSliderRow(
                label = "Cap height",
                value = cap.toInt(),
                dotColor = capColor,
                range = capMin..capMax,
                onValueChange = { cap = it },
                onCommit = { v ->
                    cap = v.toFloat()
                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(capHeight = v))) }
                },
                onRequestExact = {
                    onEditMetric(
                        MetricEditRequest("Cap height", cap.toInt(), capMin.toInt(), capMax.toInt()) { v ->
                            cap = v.toFloat()
                            vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(capHeight = v))) }
                        }
                    )
                }
            )
            val xhMin = minOf((safeUpm * 0.15f), xh)
            val xhMax = maxOf((safeUpm * 0.85f), xh)
            MetricSliderRow(
                label = "x-Height",
                value = xh.toInt(),
                dotColor = xhColor,
                range = xhMin..xhMax,
                onValueChange = { xh = it },
                onCommit = { v ->
                    xh = v.toFloat()
                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(xHeight = v))) }
                },
                onRequestExact = {
                    onEditMetric(
                        MetricEditRequest("x-Height", xh.toInt(), xhMin.toInt(), xhMax.toInt()) { v ->
                            xh = v.toFloat()
                            vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(xHeight = v))) }
                        }
                    )
                }
            )
            val descMin = minOf(-(safeUpm * 0.5f), desc)
            val descMax = maxOf(0f, desc)
            MetricSliderRow(
                label = "Descent",
                value = desc.toInt(),
                dotColor = descColor,
                range = descMin..descMax,
                onValueChange = { desc = it },
                onCommit = { v ->
                    desc = v.toFloat()
                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(descent = v))) }
                },
                onRequestExact = {
                    onEditMetric(
                        MetricEditRequest("Descent", desc.toInt(), descMin.toInt(), descMax.toInt()) { v ->
                            desc = v.toFloat()
                            vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(descent = v))) }
                        }
                    )
                }
            )
            val gapMin = minOf(-(safeUpm * 0.25f), lineGap)
            val gapMax = maxOf((safeUpm * 0.5f), lineGap)
            MetricSliderRow(
                label = "Line gap",
                value = lineGap.toInt(),
                dotColor = MaterialTheme.colorScheme.outline,
                range = gapMin..gapMax,
                onValueChange = { lineGap = it },
                onCommit = { v ->
                    lineGap = v.toFloat()
                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(lineGap = v))) }
                },
                onRequestExact = {
                    onEditMetric(
                        MetricEditRequest("Line gap", lineGap.toInt(), -safeUpm, safeUpm * 2) { v ->
                            lineGap = v.toFloat()
                            vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(lineGap = v))) }
                        }
                    )
                }
            )
            val overMax = maxOf((safeUpm * 0.1f), overshoot)
            MetricSliderRow(
                label = "Overshoot",
                value = overshoot.toInt(),
                dotColor = MaterialTheme.colorScheme.tertiary,
                range = 0f..overMax,
                onValueChange = { overshoot = it },
                onCommit = { v ->
                    overshoot = v.toFloat()
                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(overshoot = v))) }
                },
                onRequestExact = {
                    onEditMetric(
                        MetricEditRequest("Overshoot", overshoot.toInt(), 0, safeUpm) { v ->
                            overshoot = v.toFloat()
                            vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(overshoot = v))) }
                        }
                    )
                }
            )
        }
    }
}

@Composable
private fun RangesCard(
    vm: StudioViewModel,
    project: GlyphrProject,
    onOpenBlockPicker: () -> Unit
) {
    val ranges = project.settings.project.characterRanges
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Character ranges", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(
                    onClick = onOpenBlockPicker,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Blocks")
                }
            }
            if (ranges.isEmpty()) {
                Text(
                    "No ranges enabled yet. Tap Blocks to search 350+ Unicode blocks or define a custom hex range.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                ranges.forEach { r ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerLowest,
                                RoundedCornerShape(14.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(r.name.ifBlank { "Custom Range" }, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "U+${r.begin.toString(16).uppercase().padStart(4, '0')}–${r.end.toString(16).uppercase().padStart(4, '0')} · ${r.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = r.enabled,
                            onCheckedChange = { v -> vm.toggleRangeEnabled(r.begin, r.end, v) }
                        )
                        IconButton(
                            onClick = { vm.removeRange(r.begin, r.end) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove range", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FontInfoCard(
    vm: StudioViewModel,
    project: GlyphrProject
) {
    val projectId = vm.currentProjectId
    var nameDraft by remember(projectId, project.settings.project.name) {
        mutableStateOf(project.settings.project.name)
    }
    var familyDraft by remember(projectId, project.settings.font.family) {
        mutableStateOf(project.settings.font.family)
    }
    val font = project.settings.font
    var showMoreInfo by remember { mutableStateOf(false) }
    var styleDraft by remember(projectId, font.style) { mutableStateOf(font.style) }
    var versionDraft by remember(projectId, font.version) { mutableStateOf(font.version) }
    var weightDraft by remember(projectId, font.weight) { mutableStateOf(font.weight.toString()) }
    var italicAngleDraft by remember(projectId, font.italicAngle) { mutableStateOf(font.italicAngle.toString()) }
    var overshootDraft by remember(projectId, font.overshoot) { mutableStateOf(font.overshoot.toString()) }
    var panoseDraft by remember(projectId, font.panose) { mutableStateOf(font.panose) }
    var designerDraft by remember(projectId, font.designer) { mutableStateOf(font.designer) }
    var licenseDraft by remember(projectId, font.license) { mutableStateOf(font.license) }
    var descriptionDraft by remember(projectId, font.description) { mutableStateOf(font.description) }
    val detailsDirty = styleDraft != font.style ||
        versionDraft != font.version ||
        weightDraft != font.weight.toString() ||
        italicAngleDraft != font.italicAngle.toString() ||
        overshootDraft != font.overshoot.toString() ||
        panoseDraft != font.panose ||
        designerDraft != font.designer ||
        licenseDraft != font.license ||
        descriptionDraft != font.description

    val directions = WritingDirection.entries
    val completedCount = vm.completedTutorialChapters.size.coerceIn(0, TOTAL_TUTORIAL_CHAPTERS)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Font", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Font name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                if (nameDraft.trim().isNotEmpty() && nameDraft.trim() != project.settings.project.name && projectId != null) {
                    Button(
                        onClick = { vm.renameProject(projectId, nameDraft.trim()) },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) { Text("Save") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = familyDraft,
                    onValueChange = { familyDraft = it },
                    label = { Text("Font family") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                if (familyDraft.trim().isNotEmpty() && familyDraft.trim() != project.settings.font.family) {
                    Button(
                        onClick = {
                            val trimmed = familyDraft.trim()
                            vm.updateProject {
                                it.copy(settings = it.settings.copy(font = it.settings.font.copy(family = trimmed)))
                            }
                        },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) { Text("Save") }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Writing direction",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StudioSegmentedGroup(
                    options = directions.map { it.name },
                    selectedIndex = directions.indexOf(project.neography.writingDirection).coerceAtLeast(0),
                    onSelect = { idx ->
                        val nextDir = directions[idx]
                        vm.updateProject {
                            it.copy(neography = it.neography.copy(writingDirection = nextDir))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioToneBadge(
                    text = "${project.totalDrawnGlyphs} drawn",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StudioToneBadge(
                    text = "${project.ligatures.size} liga",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StudioToneBadge(
                    text = "${project.components.size} comp",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StudioToneBadge(
                    text = "${project.kerning.size} kern",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showMoreInfo = !showMoreInfo }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "More font info",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = if (showMoreInfo) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (showMoreInfo) "Collapse font info" else "Expand font info",
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = showMoreInfo,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = styleDraft,
                            onValueChange = { styleDraft = it },
                            label = { Text("Style") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = versionDraft,
                            onValueChange = { versionDraft = it },
                            label = { Text("Version") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = weightDraft,
                            onValueChange = { weightDraft = it },
                            label = { Text("Weight (100–900)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = italicAngleDraft,
                            onValueChange = { italicAngleDraft = it },
                            label = { Text("Italic angle") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = overshootDraft,
                            onValueChange = { overshootDraft = it },
                            label = { Text("Overshoot") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = panoseDraft,
                            onValueChange = { panoseDraft = it },
                            label = { Text("PANOSE") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = designerDraft,
                        onValueChange = { designerDraft = it },
                        label = { Text("Designer") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = licenseDraft,
                        onValueChange = { licenseDraft = it },
                        label = { Text("License") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = descriptionDraft,
                        onValueChange = { descriptionDraft = it },
                        label = { Text("Description") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (detailsDirty) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = {
                                styleDraft = font.style
                                versionDraft = font.version
                                weightDraft = font.weight.toString()
                                italicAngleDraft = font.italicAngle.toString()
                                overshootDraft = font.overshoot.toString()
                                panoseDraft = font.panose
                                designerDraft = font.designer
                                licenseDraft = font.license
                                descriptionDraft = font.description
                            }) { Text("Reset") }
                            Spacer(Modifier.width(6.dp))
                            Button(
                                onClick = {
                                    vm.updateProject { p ->
                                        val f = p.settings.font
                                        p.copy(
                                            settings = p.settings.copy(
                                                font = f.copy(
                                                    style = styleDraft.trim().ifBlank { f.style },
                                                    version = versionDraft.trim().ifBlank { f.version },
                                                    weight = weightDraft.trim().toIntOrNull()?.coerceIn(100, 900) ?: f.weight,
                                                    italicAngle = italicAngleDraft.trim().toDoubleOrNull()?.coerceIn(-90.0, 90.0) ?: f.italicAngle,
                                                    overshoot = overshootDraft.trim().toIntOrNull()?.coerceIn(0, f.upm.coerceAtLeast(16)) ?: f.overshoot,
                                                    panose = panoseDraft.trim().ifBlank { f.panose },
                                                    designer = designerDraft.trim(),
                                                    license = licenseDraft.trim(),
                                                    description = descriptionDraft.trim()
                                                )
                                            )
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            ) { Text("Save details") }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Interactive guide", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$completedCount/$TOTAL_TUTORIAL_CHAPTERS chapters completed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { vm.openTutorial(0) },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(StudioIcons.Guide, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open guide")
                }
            }
        }
    }
}

@Composable
private fun ExportCard(
    vm: StudioViewModel,
    project: GlyphrProject,
    isDark: Boolean,
    onSaveTtf: (String) -> Unit,
    onSaveOtf: (String) -> Unit,
    onSaveWoff: (String) -> Unit,
    onSaveWoff2: (String) -> Unit,
    onSaveUfo: (String) -> Unit,
    onSaveGlyphs: (String) -> Unit,
    onSaveVariableTtf: (String) -> Unit,
    onShareTtf: () -> Unit,
    onSaveGs2: (String) -> Unit
) {
    val font = project.settings.font
    val checks by produceState(initialValue = emptyList<PreflightCheck>(), project, vm.revision) {
        value = withContext(Dispatchers.Default) { PreflightValidator.validate(project) }
    }
    val okBg = if (isDark) Color(0xFF0B3B2E) else Color(0xFFD1FAE5)
    val okFg = if (isDark) Color(0xFF6EE7B7) else Color(0xFF065F46)
    val warnBg = if (isDark) Color(0xFF422C06) else Color(0xFFFEF3C7)
    val warnFg = if (isDark) Color(0xFFFCD34D) else Color(0xFF92400E)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Export & preflight", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (vm.isExporting) StudioContainedLoader()
            }
            checks.forEach { c ->
                val rowBg by animateColorAsState(if (c.ok) okBg else warnBg, label = "checkBg")
                val rowFg by animateColorAsState(if (c.ok) okFg else warnFg, label = "checkFg")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(rowBg, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (c.ok) Icons.Default.Check else StudioIcons.Warning,
                            contentDescription = null,
                            tint = rowFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            c.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = rowFg
                        )
                    }
                    Text(
                        c.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = rowFg.copy(alpha = 0.88f)
                    )
                }
            }
            val removeOverlap = project.settings.app.exportRemoveOverlap
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .clickable {
                        vm.updateProject {
                            it.copy(
                                settings = it.settings.copy(
                                    app = it.settings.app.copy(exportRemoveOverlap = !removeOverlap)
                                )
                            )
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Remove overlap on export",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = removeOverlap,
                    onCheckedChange = { v ->
                        vm.updateProject {
                            it.copy(
                                settings = it.settings.copy(
                                    app = it.settings.app.copy(exportRemoveOverlap = v)
                                )
                            )
                        }
                    }
                )
            }
            val autoHint = project.settings.app.exportAutoHint
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .clickable {
                        vm.updateProject {
                            it.copy(
                                settings = it.settings.copy(
                                    app = it.settings.app.copy(exportAutoHint = !autoHint)
                                )
                            )
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Auto-hint on export",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = autoHint,
                    onCheckedChange = { v ->
                        vm.updateProject {
                            it.copy(
                                settings = it.settings.copy(
                                    app = it.settings.app.copy(exportAutoHint = v)
                                )
                            )
                        }
                    }
                )
            }
            val baseFile = font.family.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Font" }
            val canExportVariable = project.axes.isNotEmpty() && project.masters.size >= 2
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSaveTtf(baseFile) },
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text("TTF") }
                Button(
                    onClick = { onSaveOtf(baseFile) },
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text("OTF") }
                Button(
                    onClick = { onSaveWoff(baseFile) },
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text("WOFF") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSaveWoff2(baseFile) },
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text("WOFF2", maxLines = 1) }
                Button(
                    onClick = { onSaveUfo(baseFile) },
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text("UFO (.zip)", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Button(
                    onClick = { onSaveGlyphs(baseFile) },
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text(".glyphs", maxLines = 1) }
            }
            if (canExportVariable) {
                Button(
                    onClick = { onSaveVariableTtf(baseFile) },
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Variable TTF") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onShareTtf,
                    enabled = !vm.isExporting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text("Share TTF") }
                OutlinedButton(
                    onClick = { onSaveGs2(baseFile) },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) { Text("Save .gs2") }
            }
        }
    }
}

@Composable
private fun MetricSliderRow(
    label: String,
    value: Int,
    dotColor: Color,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onCommit: (Int) -> Unit,
    onRequestExact: () -> Unit
) {
    var liveValue by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onCommit((value - 10).coerceIn(range.start.toInt(), range.endInclusive.toInt())) }
                ) { Box(contentAlignment = Alignment.Center) { Text("-", style = MaterialTheme.typography.labelMedium) } }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onRequestExact)
                ) {
                    Text(
                        value.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onCommit((value + 10).coerceIn(range.start.toInt(), range.endInclusive.toInt())) }
                ) { Box(contentAlignment = Alignment.Center) { Text("+", style = MaterialTheme.typography.labelMedium) } }
            }
        }
        val safeRange = if (range.endInclusive > range.start) range else range.start..(range.start + 1f)
        Slider(
            value = liveValue.coerceIn(safeRange.start, safeRange.endInclusive),
            onValueChange = {
                liveValue = it
                onValueChange(it)
            },
            onValueChangeFinished = { onCommit(liveValue.toInt()) },
            valueRange = safeRange
        )
    }
}
