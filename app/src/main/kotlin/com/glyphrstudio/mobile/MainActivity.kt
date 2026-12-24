package com.glyphrstudio.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.glyphrstudio.mobile.ui.designsystem.GlyphrStudioTheme
import com.glyphrstudio.mobile.ui.designsystem.StudioFloatingDock
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons

class MainActivity : ComponentActivity() {
    private val vm: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Optional debug deep-link: adb shell am start ... --es startRoute settings
        val startRoute = intent?.getStringExtra("startRoute")
        if (startRoute == "settings") {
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
                            transitionSpec = { fadeIn(tween(110)) togetherWith fadeOut(tween(90)) },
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
                                    bottom = if (vm.currentScreen == AppScreen.Workspace) 92.dp else 18.dp,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkspaceShell(vm: StudioViewModel) {
    val project = vm.currentProject ?: return
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.screenWidthDp >= 600
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Row(modifier = Modifier.fillMaxSize()) {
        if (isLandscape) {
            NavigationRail(modifier = Modifier.fillMaxHeight()) {
                WorkspaceTab.entries.forEach { tab ->
                    NavigationRailItem(
                        selected = vm.activeTab == tab,
                        onClick = { vm.activeTab = tab },
                        icon = {
                            Icon(
                                when (tab) {
                                    WorkspaceTab.GLYPHS -> StudioIcons.WorkspaceGlyphs
                                    WorkspaceTab.RULES -> StudioIcons.WorkspaceRules
                                    WorkspaceTab.TYPE -> StudioIcons.WorkspaceType
                                },
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }

        Scaffold(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                MediumFlexibleTopAppBar(
                    title = {
                        Text(
                            text = project.settings.project.name,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    subtitle = {
                        Text("${project.neography.scriptType} · ${project.neography.writingDirection.name} · ${project.totalDrawnGlyphs} drawn")
                    },
                    navigationIcon = {
                        IconButton(onClick = { vm.goHome() }) {
                            Icon(Icons.Default.Home, contentDescription = "Projects")
                        }
                    },
                    actions = {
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
            val tabStateHolder = rememberSaveableStateHolder()
            Box(modifier = Modifier.fillMaxSize()) {
                tabStateHolder.SaveableStateProvider(key = vm.activeTab.name) {
                    when (vm.activeTab) {
                        WorkspaceTab.GLYPHS -> GlyphsScreen(vm, isLandscape, padding)
                        WorkspaceTab.RULES -> RulesScreen(vm, padding)
                        WorkspaceTab.TYPE -> TypeLabScreen(vm, padding)
                    }
                }

                // Floating 3-Destination Pill Toolbar (Portrait only; Landscape uses NavigationRail)
                if (!isLandscape) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .safeDrawingPadding()
                            .padding(bottom = 14.dp, start = 16.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StudioFloatingDock(expanded = true, vibrant = false) {
                            WorkspaceTab.entries.forEach { tab ->
                                val selected = vm.activeTab == tab
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { vm.activeTab = tab }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = when (tab) {
                                                WorkspaceTab.GLYPHS -> StudioIcons.WorkspaceGlyphs
                                                WorkspaceTab.RULES -> StudioIcons.WorkspaceRules
                                                WorkspaceTab.TYPE -> StudioIcons.WorkspaceType
                                            },
                                            contentDescription = tab.label,
                                            tint = if (selected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        if (selected) {
                                            Text(
                                                text = tab.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (vm.activeTab == WorkspaceTab.GLYPHS) {
                            FloatingActionButton(
                                onClick = {
                                    val firstRange = project.settings.project.characterRanges.firstOrNull { it.enabled }
                                    val nextCp = if (firstRange != null) {
                                        (firstRange.begin..firstRange.end).firstOrNull { cp ->
                                            val id = "glyph-0x${cp.toString(16).uppercase()}"
                                            (project.glyphs[id]?.shapes?.isEmpty() != false)
                                        } ?: firstRange.begin
                                    } else 0xE000
                                    val id = "glyph-0x${nextCp.toString(16).uppercase()}"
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
    }
}
