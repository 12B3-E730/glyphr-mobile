package com.glyphrstudio.mobile.feature.tutorial

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.AppScreen
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.WorkspaceTab
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioMotion
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.pressScale
import kotlinx.coroutines.launch

@Composable
fun TutorialScreen(
    vm: StudioViewModel,
    initialChapter: Int = 0
) {
    val chapters = TutorialContent.chapters
    val safeInitial = initialChapter.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
    var activeChapterIdx by rememberSaveable { mutableIntStateOf(safeInitial) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val layoutInfo = LocalStudioLayoutInfo.current
    val completed = vm.completedTutorialChapters
    val hasProject = vm.currentProject != null
    val scope = rememberCoroutineScope()

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact top bar shared by portrait & landscape
            TutorialTopBar(
                completedCount = completed.size,
                totalCount = chapters.size,
                compact = layoutInfo.isCompactLandscape,
                onBack = { vm.navigateBack() },
                onResetClick = { showResetConfirm = true }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            )

            if (layoutInfo.isLandscape) {
                val safeIdx = activeChapterIdx.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                val currentChapter = chapters[safeIdx]
                val isDone = currentChapter.index in completed

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // Left chapter rail
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .weight(0.34f)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    horizontal = if (layoutInfo.isCompactLandscape) 8.dp else 12.dp,
                                    vertical = if (layoutInfo.isCompactLandscape) 8.dp else 12.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(if (layoutInfo.isCompactLandscape) 6.dp else 8.dp)
                        ) {
                            chapters.forEachIndexed { idx, ch ->
                                val selected = idx == safeIdx
                                val chDone = ch.index in completed
                                val bg by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent,
                                    animationSpec = StudioMotion.colorSpring,
                                    label = "railItemBg_$idx"
                                )
                                val fg by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    animationSpec = StudioMotion.colorSpring,
                                    label = "railItemFg_$idx"
                                )
                                val interaction = remember { MutableInteractionSource() }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pressScale(interaction, 0.97f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(bg)
                                        .clickable(interactionSource = interaction, indication = null) {
                                            activeChapterIdx = idx
                                        }
                                        .padding(
                                            horizontal = 10.dp,
                                            vertical = if (layoutInfo.isCompactLandscape) 8.dp else 10.dp
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    chDone -> MaterialTheme.colorScheme.tertiaryContainer
                                                    selected -> MaterialTheme.colorScheme.primary
                                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (chDone) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Done",
                                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (layoutInfo.isCompactLandscape) ch.shortTitle else ch.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = fg,
                                            maxLines = if (layoutInfo.isCompactLandscape) 1 else 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (layoutInfo.isCompactLandscape) {
                                            Text(
                                                text = ch.title,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = fg.copy(alpha = 0.72f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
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

                    // Right lesson + sandbox pane
                    val lessonScrollState = rememberScrollState()
                    LaunchedEffect(safeIdx) {
                        lessonScrollState.scrollTo(0)
                    }
                    Column(
                        modifier = Modifier
                            .weight(0.66f)
                            .fillMaxHeight()
                            .verticalScroll(lessonScrollState)
                            .padding(
                                horizontal = if (layoutInfo.isCompactLandscape) 14.dp else 20.dp,
                                vertical = if (layoutInfo.isCompactLandscape) 10.dp else 16.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TutorialLessonCard(
                            chapter = currentChapter,
                            totalCount = chapters.size,
                            isDone = isDone,
                            hasProject = hasProject,
                            onCtaClick = { handleCta(vm, currentChapter) }
                        )
                        TutorialChapterSandbox(chapterIndex = currentChapter.index)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { if (safeIdx > 0) activeChapterIdx = safeIdx - 1 },
                                enabled = safeIdx > 0,
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Prev")
                            }
                            FilledTonalButton(
                                onClick = { vm.markTutorialChapterDone(currentChapter.index, !isDone) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                if (isDone) {
                                    Icon(StudioIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Done")
                                } else {
                                    Text("Mark done")
                                }
                            }
                            Button(
                                onClick = {
                                    if (safeIdx < chapters.lastIndex) activeChapterIdx = safeIdx + 1
                                    else vm.navigateBack()
                                },
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(if (safeIdx < chapters.lastIndex) "Next" else "Close")
                                if (safeIdx < chapters.lastIndex) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            } else {
                // Portrait pager experience
                val pagerState = rememberPagerState(
                    initialPage = activeChapterIdx.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)),
                    pageCount = { chapters.size }
                )

                LaunchedEffect(pagerState.currentPage) {
                    activeChapterIdx = pagerState.currentPage
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    val chapter = chapters[page]
                    val isDone = chapter.index in completed
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TutorialLessonCard(
                            chapter = chapter,
                            totalCount = chapters.size,
                            isDone = isDone,
                            hasProject = hasProject,
                            onCtaClick = { handleCta(vm, chapter) }
                        )
                        TutorialChapterSandbox(chapterIndex = chapter.index)
                        Spacer(Modifier.height(8.dp))
                    }
                }

                // Bottom progress dots + Prev / Mark done / Next bar
                val currentChapter = chapters[pagerState.currentPage]
                val isDone = currentChapter.index in completed
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Animated progress dots
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            chapters.forEachIndexed { idx, ch ->
                                val isSelected = idx == pagerState.currentPage
                                val chDone = ch.index in completed
                                val dotWidth by animateDpAsState(
                                    targetValue = if (isSelected) 22.dp else 8.dp,
                                    animationSpec = tween(220),
                                    label = "dotW_$idx"
                                )
                                val dotColor by animateColorAsState(
                                    targetValue = when {
                                        isSelected -> MaterialTheme.colorScheme.primary
                                        chDone -> MaterialTheme.colorScheme.tertiary
                                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    animationSpec = StudioMotion.colorSpring,
                                    label = "dotC_$idx"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(width = dotWidth, height = 8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(idx) }
                                        }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (pagerState.currentPage > 0) {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                    }
                                },
                                enabled = pagerState.currentPage > 0,
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Prev")
                            }
                            FilledTonalButton(
                                onClick = { vm.markTutorialChapterDone(currentChapter.index, !isDone) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                if (isDone) {
                                    Icon(StudioIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Done", maxLines = 1)
                                } else {
                                    Text("Mark done", maxLines = 1)
                                }
                            }
                            Button(
                                onClick = {
                                    if (pagerState.currentPage < chapters.lastIndex) {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                    } else {
                                        vm.navigateBack()
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(if (pagerState.currentPage < chapters.lastIndex) "Next" else "Close")
                                if (pagerState.currentPage < chapters.lastIndex) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset guide progress?") },
            text = { Text("This clears your completed chapters and brings back dismissed tips.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.resetTutorialProgress()
                        showResetConfirm = false
                    }
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TutorialTopBar(
    completedCount: Int,
    totalCount: Int,
    compact: Boolean,
    onBack: () -> Unit,
    onResetClick: () -> Unit
) {
    val allDone = completedCount >= totalCount && totalCount > 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 46.dp else 54.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(if (compact) 38.dp else 44.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back"
            )
        }
        Icon(
            imageVector = StudioIcons.Guide,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = "Guide",
            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        StudioToneBadge(
            text = "$completedCount / $totalCount",
            containerColor = if (allDone) MaterialTheme.colorScheme.tertiaryContainer
            else MaterialTheme.colorScheme.primaryContainer,
            contentColor = if (allDone) MaterialTheme.colorScheme.onTertiaryContainer
            else MaterialTheme.colorScheme.onPrimaryContainer
        )
        TextButton(
            onClick = onResetClick,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text("Reset", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TutorialLessonCard(
    chapter: TutorialChapter,
    totalCount: Int,
    isDone: Boolean,
    hasProject: Boolean,
    onCtaClick: () -> Unit
) {
    val ctaBlocked = chapter.requiresProject && !hasProject
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioToneBadge(
                    text = "Step ${chapter.index + 1} of $totalCount",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                if (isDone) {
                    StudioToneBadge(
                        text = "Completed",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = chapter.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chapter.keyPoints.forEach { point ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            text = point,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            val label = chapter.ctaLabel
            if (label != null && chapter.cta != TutorialCta.NONE) {
                Button(
                    onClick = onCtaClick,
                    enabled = !ctaBlocked,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (ctaBlocked) "$label · open a font first" else label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun handleCta(vm: StudioViewModel, chapter: TutorialChapter) {
    if (chapter.requiresProject && vm.currentProject == null) return
    when (chapter.cta) {
        TutorialCta.NONE -> Unit
        TutorialCta.NEW_SCRIPT -> {
            vm.pendingOpenNewScript = true
            vm.goHome()
        }
        TutorialCta.OPEN_GLYPHS -> {
            vm.activeTab = WorkspaceTab.GLYPHS
            if (vm.currentProject != null) vm.navigateTo(AppScreen.Workspace) else vm.goHome()
        }
        TutorialCta.OPEN_RULES -> {
            vm.activeTab = WorkspaceTab.RULES
            if (vm.currentProject != null) vm.navigateTo(AppScreen.Workspace) else vm.goHome()
        }
        TutorialCta.OPEN_TYPE -> {
            vm.activeTab = WorkspaceTab.TYPE
            if (vm.currentProject != null) vm.navigateTo(AppScreen.Workspace) else vm.goHome()
        }
        TutorialCta.OPEN_SETTINGS -> {
            vm.navigateTo(AppScreen.Settings(inProject = vm.currentProject != null))
        }
    }
}
