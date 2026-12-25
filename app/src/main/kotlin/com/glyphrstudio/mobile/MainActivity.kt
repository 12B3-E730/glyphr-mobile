package com.glyphrstudio.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.glyphrstudio.mobile.feature.draw.DrawStudioScreen
import com.glyphrstudio.mobile.feature.glyphs.GlyphsScreen
import com.glyphrstudio.mobile.feature.preview.TypeLabScreen
import com.glyphrstudio.mobile.feature.projects.ProjectsScreen
import com.glyphrstudio.mobile.feature.rules.RulesScreen
import com.glyphrstudio.mobile.feature.settings.SettingsScreen
import com.glyphrstudio.mobile.feature.tutorial.TutorialHelpButton
import com.glyphrstudio.mobile.feature.tutorial.TutorialScreen
import com.glyphrstudio.mobile.ui.designsystem.GlyphrStudioTheme
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.StudioFloatingDock
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioMotion
import com.glyphrstudio.mobile.ui.designsystem.pressScale
import com.glyphrstudio.mobile.ui.designsystem.rememberStudioLayoutInfo

class MainActivity : ComponentActivity() {
    private val vm: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null && intent?.getStringExtra("startRoute") == "settings" && vm.currentScreen !is AppScreen.Settings) {
            vm.navigateTo(AppScreen.Settings(inProject = false))
        }

        setContent {
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) {
                        vm.saveNowIfDirty()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            val layoutInfo = rememberStudioLayoutInfo()
            CompositionLocalProvider(LocalStudioLayoutInfo provides layoutInfo) {
                GlyphrStudioTheme(mode = vm.themeMode) {
                    val snackbar = remember { SnackbarHostState() }
                    LaunchedEffect(vm.statusBanner) {
                        vm.statusBanner?.let { msg ->
                            snackbar.showSnackbar(msg)
                            vm.statusBanner = null
                        }
                    }

                    BackHandler(enabled = vm.screenStack.size > 1) {
                        vm.navigateBack()
                    }

                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AnimatedContent(
                                targetState = vm.currentScreen,
                                transitionSpec = {
                                    when {
                                        targetState is AppScreen.Draw ->
                                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.96f, animationSpec = tween(200))) togetherWith
                                                fadeOut(tween(120))
                                        initialState is AppScreen.Draw ->
                                            fadeIn(tween(140)) togetherWith
                                                (fadeOut(tween(160)) + scaleOut(targetScale = 0.96f, animationSpec = tween(160)))
                                        targetState is AppScreen.Settings || targetState is AppScreen.Workspace || targetState is AppScreen.Tutorial ->
                                            (fadeIn(tween(160)) + slideInHorizontally(tween(200)) { it / 12 }) togetherWith
                                                (fadeOut(tween(120)) + slideOutHorizontally(tween(160)) { -it / 16 })
                                        else ->
                                            (fadeIn(tween(160)) + slideInHorizontally(tween(200)) { -it / 12 }) togetherWith
                                                (fadeOut(tween(120)) + slideOutHorizontally(tween(160)) { it / 16 })
                                    }
                                },
                                label = "screen"
                            ) { screen ->
                                when (screen) {
                                    AppScreen.Home -> ProjectsScreen(
                                        vm = vm,
                                        onOpenSettings = { vm.navigateTo(AppScreen.Settings(inProject = false)) }
                                    )
                                    AppScreen.Workspace -> WorkspaceShell(vm)
                                    is AppScreen.Draw -> DrawStudioScreen(vm, screen.itemId)
                                    is AppScreen.Settings -> SettingsScreen(vm, screen.inProject)
                                    is AppScreen.Tutorial -> TutorialScreen(vm, screen.initialChapter)
                                }
                            }
                            if (vm.isImporting || vm.isExporting) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .fillMaxWidth()
                                        .safeDrawingPadding()
                                )
                            }
                            SnackbarHost(
                                hostState = snackbar,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .safeDrawingPadding()
                                    .padding(
                                        bottom = if (vm.currentScreen == AppScreen.Workspace && !layoutInfo.isLandscape) 92.dp else 14.dp,
                                        start = 16.dp,
                                        end = 16.dp
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: WorkspaceTab): ImageVector = when (tab) {
    WorkspaceTab.GLYPHS -> StudioIcons.WorkspaceGlyphs
    WorkspaceTab.RULES -> StudioIcons.WorkspaceRules
    WorkspaceTab.TYPE -> StudioIcons.WorkspaceType
}

private fun tabGuideChapter(tab: WorkspaceTab): Int = when (tab) {
    WorkspaceTab.GLYPHS -> 1
    WorkspaceTab.RULES -> 2
    WorkspaceTab.TYPE -> 3
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkspaceShell(vm: StudioViewModel) {
    val project = vm.currentProject ?: return
    val context = LocalContext.current
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape
    val tabStateHolder = rememberSaveableStateHolder()

    if (isLandscape) {
        // Pro landscape workstation shell: slim branded rail, NO flexible top app bar.
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(layoutInfo.railWidthDp.dp + 0.dp)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            ) {
                val compactRail = layoutInfo.isCompactLandscape
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = if (compactRail) 6.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Brand / project home pill
                    val monogram = project.settings.project.name.trim().firstOrNull()?.uppercase() ?: "G"
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .size(if (compactRail) 36.dp else 42.dp)
                            .clip(CircleShape)
                            .clickable { vm.goHome() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = monogram,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    // Primary workspace destinations (scrollable for short phone screens)
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compactRail) 4.dp else 8.dp)
                    ) {
                        WorkspaceTab.entries.forEach { tab ->
                            val selected = vm.activeTab == tab
                            val bg by animateColorAsState(
                                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                animationSpec = StudioMotion.colorSpring,
                                label = "railBg"
                            )
                            val fg by animateColorAsState(
                                if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = StudioMotion.colorSpring,
                                label = "railFg"
                            )
                            val interaction = remember { MutableInteractionSource() }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .pressScale(interaction, 0.92f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(interactionSource = interaction, indication = null) { vm.activeTab = tab }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(width = if (compactRail) 40.dp else 48.dp, height = if (compactRail) 34.dp else 36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(bg)
                                ) {
                                    Icon(
                                        imageVector = tabIcon(tab),
                                        contentDescription = tab.label,
                                        tint = fg,
                                        modifier = Modifier.size(if (compactRail) 19.dp else 21.dp)
                                    )
                                }
                                if (!compactRail) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                }
                            }
                        }
                    }

                    // Bottom compact utility actions
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compactRail) 0.dp else 2.dp)
                    ) {
                        val iconBtnSize = if (compactRail) 34.dp else 38.dp
                        val iconSize = if (compactRail) 18.dp else 20.dp
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .size(iconBtnSize)
                                .clip(CircleShape)
                                .clickable {
                                    val id = vm.getDrawNextGlyphId()
                                    vm.ensureGlyphExists(id)
                                    vm.navigateTo(AppScreen.Draw(id))
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Draw next glyph",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                        }
                        IconButton(
                            onClick = { vm.openTutorial(tabGuideChapter(vm.activeTab)) },
                            modifier = Modifier.size(iconBtnSize)
                        ) {
                            Icon(StudioIcons.Guide, contentDescription = "Guide", modifier = Modifier.size(iconSize))
                        }
                        IconButton(
                            onClick = { vm.exportAndShareFont(context, "ttf") },
                            modifier = Modifier.size(iconBtnSize)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Export TTF", modifier = Modifier.size(iconSize))
                        }
                        IconButton(
                            onClick = { vm.navigateTo(AppScreen.Settings(inProject = true)) },
                            modifier = Modifier.size(iconBtnSize)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Font settings", modifier = Modifier.size(iconSize))
                        }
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
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
            ) {
                AnimatedContent(
                    targetState = vm.activeTab,
                    transitionSpec = {
                        val forward = targetState.ordinal > initialState.ordinal
                        (fadeIn(tween(150)) + slideInHorizontally(tween(180)) { if (forward) it / 14 else -it / 14 }) togetherWith
                            (fadeOut(tween(100)) + slideOutHorizontally(tween(140)) { if (forward) -it / 18 else it / 18 })
                    },
                    label = "workspaceTabLandscape"
                ) { tab ->
                    tabStateHolder.SaveableStateProvider(key = tab.name) {
                        val zeroPad = PaddingValues(0.dp)
                        when (tab) {
                            WorkspaceTab.GLYPHS -> GlyphsScreen(vm, true, zeroPad)
                            WorkspaceTab.RULES -> RulesScreen(vm, zeroPad)
                            WorkspaceTab.TYPE -> TypeLabScreen(vm, zeroPad)
                        }
                    }
                }
            }
        }
        return
    }

    // Portrait layout with MediumFlexibleTopAppBar + 4-destination floating pill dock
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = {
                    Text(
                        text = project.settings.project.name,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text("${project.neography.writingDirection.name} · ${project.settings.font.upm} UPM · ${project.totalDrawnGlyphs} drawn")
                },
                navigationIcon = {
                    IconButton(onClick = { vm.goHome() }) {
                        Icon(Icons.Default.Home, contentDescription = "Projects")
                    }
                },
                actions = {
                    TutorialHelpButton(onClick = { vm.openTutorial(tabGuideChapter(vm.activeTab)) })
                    IconButton(onClick = { vm.exportAndShareFont(context, "ttf") }) {
                        Icon(Icons.Default.Share, contentDescription = "Export TTF")
                    }
                    IconButton(onClick = { vm.navigateTo(AppScreen.Settings(inProject = true)) }) {
                        Icon(Icons.Default.Settings, contentDescription = "Font settings")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = vm.activeTab,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    (fadeIn(tween(160)) + slideInHorizontally(tween(190)) { if (forward) it / 10 else -it / 10 }) togetherWith
                        (fadeOut(tween(110)) + slideOutHorizontally(tween(150)) { if (forward) -it / 14 else it / 14 })
                },
                label = "workspaceTab"
            ) { tab ->
                tabStateHolder.SaveableStateProvider(key = tab.name) {
                    when (tab) {
                        WorkspaceTab.GLYPHS -> GlyphsScreen(vm, false, padding)
                        WorkspaceTab.RULES -> RulesScreen(vm, padding)
                        WorkspaceTab.TYPE -> TypeLabScreen(vm, padding)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(bottom = 14.dp, start = 12.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioFloatingDock(expanded = true, vibrant = false) {
                    WorkspaceTab.entries.forEach { tab ->
                        val selected = vm.activeTab == tab
                        val bg by animateColorAsState(
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            animationSpec = StudioMotion.colorSpring,
                            label = "dockBg"
                        )
                        val fg by animateColorAsState(
                            if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            animationSpec = StudioMotion.colorSpring,
                            label = "dockFg"
                        )
                        val interaction = remember { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = bg,
                            modifier = Modifier
                                .pressScale(interaction, 0.92f)
                                .clip(RoundedCornerShape(50))
                                .clickable(interactionSource = interaction, indication = null) { vm.activeTab = tab }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (selected) 14.dp else 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = tabIcon(tab),
                                    contentDescription = tab.label,
                                    tint = fg,
                                    modifier = Modifier.size(18.dp)
                                )
                                AnimatedVisibility(
                                    visible = selected,
                                    enter = fadeIn(tween(140)),
                                    exit = fadeOut(tween(90))
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = fg,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = vm.activeTab == WorkspaceTab.GLYPHS,
                    enter = scaleIn(initialScale = 0.7f, animationSpec = tween(180)) + fadeIn(tween(140)),
                    exit = scaleOut(targetScale = 0.7f, animationSpec = tween(130)) + fadeOut(tween(90))
                ) {
                    FloatingActionButton(
                        onClick = {
                            val id = vm.getDrawNextGlyphId()
                            vm.ensureGlyphExists(id)
                            vm.navigateTo(AppScreen.Draw(id))
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Draw next glyph")
                    }
                }
            }
        }
    }
}
