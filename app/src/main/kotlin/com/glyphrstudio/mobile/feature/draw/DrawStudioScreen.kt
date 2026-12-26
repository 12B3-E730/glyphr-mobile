package com.glyphrstudio.mobile.feature.draw

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.glyphrstudio.mobile.ui.designsystem.StudioMotion
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.AppScreen
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.geometry.AlignMode
import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.BooleanMode
import com.glyphrstudio.mobile.core.geometry.BooleanOps
import com.glyphrstudio.mobile.core.geometry.BoundingBox
import com.glyphrstudio.mobile.core.geometry.ControlKind
import com.glyphrstudio.mobile.core.geometry.ControlPointHit
import com.glyphrstudio.mobile.core.geometry.HitTesting
import com.glyphrstudio.mobile.core.geometry.OutlineOps
import com.glyphrstudio.mobile.core.geometry.SegmentHit
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.Snapping
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.metrics.MetricsOps
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import com.glyphrstudio.mobile.core.model.ScaleAnchor
import com.glyphrstudio.mobile.core.model.SymmetryMode
import com.glyphrstudio.mobile.core.model.WritingDirection
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.feature.tutorial.TutorialTipBanner
import com.glyphrstudio.mobile.feature.tutorial.TutorialTips
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.LocalStudioLayoutInfo
import com.glyphrstudio.mobile.ui.designsystem.StudioFloatingDock
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.designsystem.StudioVerticalFloatingDock
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class DrawTool(val label: String) {
    SELECT("Move"),
    NODE("Nodes"),
    PEN("Pen"),
    BRUSH("Nib"),
    RECT("Rect"),
    OVAL("Oval"),
    KNIFE("Knife"),
    SCISSORS("Split"),
    RULER("Ruler"),
    ANCHOR("Anchor");

    val icon: ImageVector
        get() = when (this) {
            SELECT -> StudioIcons.ToolMove
            NODE -> StudioIcons.ToolNode
            PEN -> StudioIcons.ToolPen
            BRUSH -> StudioIcons.ToolBrush
            RECT -> StudioIcons.ToolRect
            OVAL -> StudioIcons.ToolOval
            KNIFE -> StudioIcons.ToolKnife
            SCISSORS -> StudioIcons.ToolScissors
            RULER -> StudioIcons.ToolRuler
            ANCHOR -> StudioIcons.ToolAnchor
        }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DrawStudioScreen(
    vm: StudioViewModel,
    itemId: String
) {
    val project = vm.currentProject ?: return
    val glyph = vm.ensureGlyphExists(itemId) ?: return
    val font = project.settings.font
    val haptics = LocalHapticFeedback.current
    val densityPx = LocalDensity.current.density
    val touchSlopPx = LocalViewConfiguration.current.touchSlop
    val layoutInfo = LocalStudioLayoutInfo.current
    val isLandscape = layoutInfo.isLandscape
    val isCompactLandscape = layoutInfo.isCompactLandscape
    val itemHistory = vm.historyFor(itemId)
    // Read reactive historyVersion so Undo/Redo button enabled states always recompose immediately.
    val historyVer = vm.historyVersion
    val canUndo = remember(itemId, historyVer) { itemHistory.canUndo }
    val canRedo = remember(itemId, historyVer) { itemHistory.canRedo }

    var activeTool by remember { mutableStateOf(DrawTool.NODE) }
    var selectedShapeIdx by remember(itemId) { mutableStateOf<Int?>(null) }
    var selectedShapeIndices by remember(itemId) { mutableStateOf<Set<Int>>(emptySet()) }
    var multiSelectMode by remember(itemId) { mutableStateOf(false) }
    var selectedNode by remember(itemId) { mutableStateOf<ControlPointHit?>(null) }
    var selectedNodes by remember(itemId) { mutableStateOf<Set<Pair<Int, Int>>>(emptySet()) }
    var marqueeStartFont by remember(itemId) { mutableStateOf<Vec2?>(null) }
    var marqueeEndFont by remember(itemId) { mutableStateOf<Vec2?>(null) }
    var marqueeActive by remember(itemId) { mutableStateOf(false) }
    var activeAnchorName by remember { mutableStateOf("top") }
    var showInspector by remember(layoutInfo.layout) { mutableStateOf(layoutInfo.autoOpenInspector) }
    var showFilmstrip by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showFormsToggle by remember(itemId) { mutableStateOf(false) }
    var showCoordPad by remember(itemId) { mutableStateOf(false) }
    var showInsertSheet by remember { mutableStateOf(false) }
    var showMakeComponentDialog by remember { mutableStateOf(false) }
    var showResizePanel by remember(itemId) { mutableStateOf(false) }
    var resizeSpec by remember(itemId) { mutableStateOf(ResizeSpec()) }
    var resizeSnapshot by remember(itemId) { mutableStateOf<GlyphData?>(null) }
    var resizeTargetIndices by remember(itemId) { mutableStateOf<Set<Int>>(emptySet()) }
    var showRotatePanel by remember(itemId) { mutableStateOf(false) }
    var rotateSpec by remember(itemId) { mutableStateOf(RotateSpec()) }
    var rotateSnapshot by remember(itemId) { mutableStateOf<GlyphData?>(null) }
    var rotateTargetIndices by remember(itemId) { mutableStateOf<Set<Int>>(emptySet()) }
    var showBooleanBar by remember(itemId) { mutableStateOf(false) }
    var showAlignBar by remember(itemId) { mutableStateOf(false) }
    var showCleanupDialog by remember(itemId) { mutableStateOf(false) }
    var cleanupSelectedOnly by remember(itemId) { mutableStateOf(false) }
    var showExpandPanel by remember(itemId) { mutableStateOf(false) }
    var expandSpec by remember(itemId) { mutableStateOf(ExpandStrokeSpec()) }
    var expandSnapshot by remember(itemId) { mutableStateOf<GlyphData?>(null) }
    var expandTargetIndices by remember(itemId) { mutableStateOf<Set<Int>>(emptySet()) }
    var showCornerRoundPanel by remember(itemId) { mutableStateOf(false) }
    var cornerRoundSpec by remember(itemId) { mutableStateOf(CornerRoundSpec()) }
    var cornerRoundSnapshot by remember(itemId) { mutableStateOf<GlyphData?>(null) }
    var cornerRoundShapeIdx by remember(itemId) { mutableStateOf<Int?>(null) }
    var cornerRoundNodeIndices by remember(itemId) { mutableStateOf<Set<Int>>(emptySet()) }
    var nudgeStep by remember { mutableDoubleStateOf(10.0) }
    var inspectorTab by remember { mutableStateOf(0) }
    var showContextBar by remember { mutableStateOf(false) }
    var contextPattern by remember { mutableStateOf("") }
    var showCustomContextDialog by remember { mutableStateOf(false) }
    val neighborHitRects = remember { mutableListOf<Pair<String, Rect>>() }
    var lastNeighborTapTime by remember(itemId) { mutableLongStateOf(0L) }
    var lastNeighborTapId by remember(itemId) { mutableStateOf<String?>(null) }

    // Camera state (font units → screen pixels)
    var canvasSize by remember { mutableStateOf(IntSize(1080, 1600)) }
    var zoom by remember(itemId) { mutableFloatStateOf(0.45f) }
    var panX by remember(itemId) { mutableFloatStateOf(240f) }
    var panY by remember(itemId) { mutableFloatStateOf(900f) }
    var didAutoFit by remember(itemId, isLandscape) { mutableStateOf(false) }

    // Live stroke / pen / knife / ruler / loupe states
    val brushSamples = remember { mutableStateListOf<Vec2>() }
    val brushHalfWidths = remember { mutableStateListOf<Double>() }
    val penPoints = remember(itemId) { mutableStateListOf<PathPointData>() }
    var penPreviewNode by remember(itemId) { mutableStateOf<PathPointData?>(null) }
    var knifeStartFont by remember(itemId) { mutableStateOf<Vec2?>(null) }
    var knifeEndFont by remember(itemId) { mutableStateOf<Vec2?>(null) }
    var rulerStartFont by remember(itemId) { mutableStateOf<Vec2?>(null) }
    var rulerEndFont by remember(itemId) { mutableStateOf<Vec2?>(null) }
    var dragLoupeScreenPos by remember { mutableStateOf<Offset?>(null) }
    var dragLoupeFontPos by remember { mutableStateOf<Vec2?>(null) }
    var dragLoupeKind by remember { mutableStateOf<ControlKind?>(null) }

    val appIsDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isDarkBoard = when (project.neography.canvasTheme) {
        "dark" -> true
        "light" -> false
        else -> appIsDark
    }
    val boardBg = if (isDarkBoard) Color(0xFF0E121A) else Color(0xFFFBFCFE)
    val inkColor = if (isDarkBoard) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val guideColor = if (isDarkBoard) Color(0xFF475569) else Color(0xFFCBD5E1)
    val accentColor = MaterialTheme.colorScheme.primary
    val compAccent = MaterialTheme.colorScheme.tertiary
    var showNibConfig by remember { mutableStateOf(false) }
    var toolHintText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toolHintText) {
        if (toolHintText != null) {
            delay(1100)
            toolHintText = null
        }
    }

    fun fitView(sz: IntSize) {
        if (sz.width <= 0 || sz.height <= 0) return
        val bounds = BezierMath.glyphBounds(glyph, project)
        val minX: Double
        val maxX: Double
        val minY: Double
        val maxY: Double
        if (bounds != null && bounds.isValid && (bounds.width > 1.0 || bounds.height > 1.0)) {
            minX = min(min(0.0, glyph.advanceWidth), bounds.minX)
            maxX = max(max(0.0, glyph.advanceWidth), bounds.maxX)
            minY = bounds.minY
            maxY = bounds.maxY
        } else {
            minX = min(0.0, glyph.advanceWidth)
            maxX = max(glyph.advanceWidth, font.upm * 0.4)
            minY = font.descent.toDouble()
            maxY = font.ascent.toDouble()
        }
        val spanW = max(font.upm * 0.16, maxX - minX).toFloat()
        val spanH = max(font.upm * 0.16, maxY - minY).toFloat()
        val fitZoom = min(sz.width * 0.64f / spanW, sz.height * 0.52f / spanH)
        zoom = fitZoom.coerceIn(0.08f, 6f)
        val cx = ((minX + maxX) * 0.5).toFloat()
        val cy = ((minY + maxY) * 0.5).toFloat()
        panX = sz.width * 0.5f - cx * zoom
        panY = sz.height * 0.5f + cy * zoom
        didAutoFit = true
    }

    fun screenToFont(pt: Offset): Vec2 = Vec2(
        ((pt.x - panX) / zoom).toDouble(),
        ((panY - pt.y) / zoom).toDouble()
    )

    fun fontToScreen(p: Vec2): Offset = Offset(
        (panX + p.x * zoom).toFloat(),
        (panY - p.y * zoom).toFloat()
    )

    val gridStep = remember(font.upm, project.settings.app.guides.gridDivisions) {
        font.upm.toDouble() / project.settings.app.guides.gridDivisions.coerceAtLeast(1)
    }

    fun commitSnap(raw: Vec2): Vec2 {
        val guides = project.settings.app.guides
        val res = Snapping.snap(
            raw = raw,
            gridStep = gridStep,
            snapToGrid = guides.gridSnap,
            guideYs = listOf(0.0, font.xHeight.toDouble(), font.capHeight.toDouble(), font.ascent.toDouble(), font.descent.toDouble()),
            guideXs = listOf(0.0, glyph.advanceWidth),
            guideThreshold = 18.0 / zoom
        )
        return res.point
    }

    val baseCodePoint = glyph.codePoint ?: glyph.positional?.target ?: glyph.contextual?.target
    val posTag = glyph.positional?.position?.let { ScriptShaper.normalizeTag(it) }
    val hasPosVariants = remember(vm.revision, baseCodePoint) {
        baseCodePoint != null && project.positionalAlternatives.values.any { it.positional?.target == baseCodePoint }
    }
    val isRtlOrJoining = project.neography.writingDirection == WritingDirection.RTL
    val showFormsStrip = baseCodePoint != null && baseCodePoint > 0 &&
        (glyph.positional != null || hasPosVariants || isRtlOrJoining || showFormsToggle)

    fun cancelResize() {
        resizeSnapshot?.let { snap ->
            vm.commitGlyphChange(itemId, snap, pushHistory = false)
        }
        showResizePanel = false
        resizeSnapshot = null
        resizeTargetIndices = emptySet()
    }

    fun applyResize() {
        resizeSnapshot?.let { snap ->
            val current = vm.currentProject?.getItem(itemId)
            if (current != null && current != snap) {
                vm.historyFor(itemId).push(snap)
                vm.notifyHistoryChanged()
                vm.markDirtyAndScheduleSave()
            }
        }
        showResizePanel = false
        resizeSnapshot = null
        resizeTargetIndices = emptySet()
    }

    fun cancelRotate() {
        rotateSnapshot?.let { snap ->
            vm.commitGlyphChange(itemId, snap, pushHistory = false)
        }
        showRotatePanel = false
        rotateSnapshot = null
        rotateTargetIndices = emptySet()
    }

    fun applyRotate() {
        val snap = rotateSnapshot
        val didFlatten = snap != null && abs(rotateSpec.slantDeg) > 0.01 &&
            rotateTargetIndices.any { snap.shapes.getOrNull(it) is ComponentInstanceData }
        snap?.let { s ->
            val current = vm.currentProject?.getItem(itemId)
            if (current != null && current != s) {
                vm.historyFor(itemId).push(s)
                vm.notifyHistoryChanged()
                vm.markDirtyAndScheduleSave()
                if (didFlatten) {
                    vm.statusBanner = "Flattened linked component to apply slant"
                }
            }
        }
        showRotatePanel = false
        rotateSnapshot = null
        rotateTargetIndices = emptySet()
    }

    fun cancelExpand() {
        expandSnapshot?.let { snap ->
            vm.commitGlyphChange(itemId, snap, pushHistory = false)
        }
        showExpandPanel = false
        expandSnapshot = null
        expandTargetIndices = emptySet()
    }

    fun applyExpand() {
        expandSnapshot?.let { snap ->
            val current = vm.currentProject?.getItem(itemId)
            if (current != null && current != snap) {
                vm.historyFor(itemId).push(snap)
                vm.notifyHistoryChanged()
                vm.markDirtyAndScheduleSave()
            }
        }
        showExpandPanel = false
        expandSnapshot = null
        expandTargetIndices = emptySet()
    }

    fun cancelCornerRound() {
        cornerRoundSnapshot?.let { snap ->
            vm.commitGlyphChange(itemId, snap, pushHistory = false)
        }
        showCornerRoundPanel = false
        cornerRoundSnapshot = null
        cornerRoundShapeIdx = null
        cornerRoundNodeIndices = emptySet()
    }

    fun applyCornerRound() {
        cornerRoundSnapshot?.let { snap ->
            val current = vm.currentProject?.getItem(itemId)
            if (current != null && current != snap) {
                vm.historyFor(itemId).push(snap)
                vm.notifyHistoryChanged()
                vm.markDirtyAndScheduleSave()
                selectedNode = null
                selectedNodes = emptySet()
            }
        }
        showCornerRoundPanel = false
        cornerRoundSnapshot = null
        cornerRoundShapeIdx = null
        cornerRoundNodeIndices = emptySet()
    }

    fun commitActiveTransformPanels() {
        if (showResizePanel) applyResize()
        if (showRotatePanel) applyRotate()
        if (showExpandPanel) applyExpand()
        if (showCornerRoundPanel) applyCornerRound()
    }

    fun selectTool(tool: DrawTool) {
        if (tool != DrawTool.SELECT) {
            if (showResizePanel) applyResize()
            if (showRotatePanel) applyRotate()
            if (showExpandPanel) applyExpand()
            showBooleanBar = false
            showAlignBar = false
        }
        if (tool != DrawTool.NODE && showCornerRoundPanel) applyCornerRound()
        if (tool != DrawTool.RULER) {
            rulerStartFont = null
            rulerEndFont = null
        }
        knifeStartFont = null
        knifeEndFont = null
        penPreviewNode = null
        activeTool = tool
        toolHintText = tool.label
    }

    fun commitPenPath(closed: Boolean) {
        if (penPoints.size < 2) return
        val current = vm.currentProject?.getItem(itemId) ?: glyph
        val newPath = PathData(
            name = "Path ${current.shapes.size + 1}",
            pathPoints = penPoints.toList(),
            isClosed = closed
        )
        val newIdx = current.shapes.size
        vm.commitGlyphChange(itemId, current.copy(shapes = current.shapes + newPath))
        penPoints.clear()
        penPreviewNode = null
        selectedShapeIdx = newIdx
        selectedShapeIndices = setOf(newIdx)
        activeTool = DrawTool.NODE
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun previewExpand(nextSpec: ExpandStrokeSpec) {
        expandSpec = nextSpec
        val base = expandSnapshot ?: return
        val shapes = base.shapes.toMutableList()
        expandTargetIndices.forEach { idx ->
            val p = base.shapes.getOrNull(idx) as? PathData ?: return@forEach
            if (p.visible && !p.locked && p.pathPoints.size >= 2) {
                shapes[idx] = OutlineOps.expandOpenPath(p, nextSpec.width, nextSpec.cap, nextSpec.nibAngleDeg)
            }
        }
        vm.commitGlyphChange(itemId, base.copy(shapes = shapes), pushHistory = false)
    }

    fun openExpandFor(indices: Set<Int>) {
        commitActiveTransformPanels()
        val current = vm.currentProject?.getItem(itemId) ?: return
        val valid = indices.filter { idx ->
            val sh = current.shapes.getOrNull(idx)
            sh is PathData && sh.visible && !sh.locked && sh.pathPoints.size >= 2
        }.toSet()
        if (valid.isEmpty()) return
        val initialSpec = ExpandStrokeSpec(width = vm.nibWidth.roundToInt().toDouble().coerceIn(8.0, 200.0))
        expandSnapshot = current
        expandTargetIndices = valid
        expandSpec = initialSpec
        showCoordPad = false
        showBooleanBar = false
        showAlignBar = false
        activeTool = DrawTool.SELECT
        selectedShapeIndices = valid
        selectedShapeIdx = valid.maxOrNull()
        showExpandPanel = true
        previewExpand(initialSpec)
    }

    fun previewCornerRound(nextSpec: CornerRoundSpec) {
        cornerRoundSpec = nextSpec
        val base = cornerRoundSnapshot ?: return
        val sIdx = cornerRoundShapeIdx ?: return
        val path = base.shapes.getOrNull(sIdx) as? PathData ?: return
        val updated = OutlineOps.roundCorners(path, cornerRoundNodeIndices, nextSpec.radius, nextSpec.style)
        val shapes = base.shapes.toMutableList()
        shapes[sIdx] = updated
        vm.commitGlyphChange(itemId, base.copy(shapes = shapes), pushHistory = false)
    }

    fun openCornerRoundFor(shapeIdx: Int, cornerIndices: Set<Int>) {
        commitActiveTransformPanels()
        val current = vm.currentProject?.getItem(itemId) ?: return
        val path = current.shapes.getOrNull(shapeIdx) as? PathData ?: return
        if (!path.visible || path.locked || path.pathPoints.size < 3 || cornerIndices.isEmpty()) return
        val initialSpec = CornerRoundSpec()
        cornerRoundSnapshot = current
        cornerRoundShapeIdx = shapeIdx
        cornerRoundNodeIndices = cornerIndices
        cornerRoundSpec = initialSpec
        showCoordPad = false
        showCornerRoundPanel = true
        previewCornerRound(initialSpec)
    }

    fun applyBoolean(mode: BooleanMode) {
        commitActiveTransformPanels()
        val latest = vm.currentProject?.getItem(itemId) ?: return
        val targetIndices = selectedShapeIndices.filter { idx ->
            val sh = latest.shapes.getOrNull(idx)
            sh is PathData && sh.visible && !sh.locked && sh.isClosed && sh.pathPoints.size >= 3
        }.sorted()
        if (targetIndices.size < 2) {
            vm.statusBanner = "Select 2+ closed paths for Boolean ops"
            return
        }
        val targetPaths = targetIndices.map { latest.shapes[it] as PathData }
        val resultPaths = BooleanOps.apply(targetPaths, mode)
        val tagged = latest.shapes.mapIndexed { i, sh -> i to sh }.toMutableList()
        val insertAt = targetIndices.first()
        val removeSet = targetIndices.toSet()
        tagged.removeAll { it.first in removeSet }
        val safeInsert = insertAt.coerceIn(0, tagged.size)
        tagged.addAll(safeInsert, resultPaths.map { -1 to it })
        val nextShapes = mutableListOf<GlyphShapeData>()
        val nextSel = mutableSetOf<Int>()
        tagged.forEachIndexed { newIdx, (origIdx, sh) ->
            nextShapes.add(sh)
            if (origIdx == -1) nextSel.add(newIdx)
        }
        selectedShapeIndices = nextSel
        selectedShapeIdx = nextSel.maxOrNull()
        selectedNode = null
        selectedNodes = emptySet()
        showBooleanBar = false
        vm.commitGlyphChange(itemId, latest.copy(shapes = nextShapes))
        val modeLabel = when (mode) {
            BooleanMode.UNION -> "Union"
            BooleanMode.SUBTRACT -> "Subtract"
            BooleanMode.INTERSECT -> "Intersect"
            BooleanMode.EXCLUDE -> "Exclude"
        }
        vm.statusBanner = "$modeLabel complete (${resultPaths.size} path${if (resultPaths.size == 1) "" else "s"})"
    }

    fun applyAlign(mode: AlignMode) {
        commitActiveTransformPanels()
        val latest = vm.currentProject?.getItem(itemId) ?: return
        val projNow = vm.currentProject ?: return
        val indices = selectedShapeIndices.filter { i ->
            val sh = latest.shapes.getOrNull(i)
            sh is ComponentInstanceData || (sh is PathData && sh.visible && !sh.locked)
        }.toSet()
        if ((mode == AlignMode.DISTRIBUTE_H || mode == AlignMode.DISTRIBUTE_V) && indices.size < 3) {
            vm.statusBanner = "Select 3+ shapes to distribute"
            return
        }
        val aligned = OutlineOps.alignShapes(latest.shapes, indices, mode, projNow)
        if (aligned != latest.shapes) {
            vm.commitGlyphChange(itemId, latest.copy(shapes = aligned))
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun joinSelectedOpenPaths() {
        commitActiveTransformPanels()
        val latest = vm.currentProject?.getItem(itemId) ?: return
        val sorted = selectedShapeIndices.filter { it in latest.shapes.indices }.sorted()
        if (sorted.size != 2) return
        val first = latest.shapes[sorted[0]] as? PathData ?: return
        val second = latest.shapes[sorted[1]] as? PathData ?: return
        if (!first.visible || first.locked || first.isClosed || !second.visible || second.locked || second.isClosed) return
        val joined = OutlineOps.joinOpenPaths(first, second, maxGapSnap = 40.0)
        val shapes = latest.shapes.toMutableList()
        shapes[sorted[0]] = joined
        shapes.removeAt(sorted[1])
        selectedShapeIndices = setOf(sorted[0])
        selectedShapeIdx = sorted[0]
        selectedNode = null
        selectedNodes = emptySet()
        vm.commitGlyphChange(itemId, latest.copy(shapes = shapes))
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        vm.statusBanner = if (joined.isClosed) "Joined into closed contour" else "Joined open paths"
    }

    fun runCleanup(action: String, selectedOnly: Boolean) {
        commitActiveTransformPanels()
        val latest = vm.currentProject?.getItem(itemId) ?: return
        val targetIndices = if (selectedOnly) {
            val selSet = buildSet {
                addAll(selectedShapeIndices)
                selectedNode?.shapeIndex?.let(::add)
                selectedNodes.forEach { add(it.first) }
            }
            selSet.filter { idx ->
                val sh = latest.shapes.getOrNull(idx)
                sh is PathData && sh.visible && !sh.locked
            }.sorted()
        } else {
            latest.shapes.indices.filter { idx ->
                val sh = latest.shapes[idx]
                sh is PathData && sh.visible && !sh.locked
            }
        }
        if (targetIndices.isEmpty()) {
            vm.statusBanner = "No unlocked paths to clean"
            return
        }
        val origPaths = targetIndices.map { latest.shapes[it] as PathData }
        val cleaned = when (action) {
            "extrema" -> origPaths.map(OutlineOps::addExtrema)
            "direction" -> OutlineOps.correctPathDirection(origPaths)
            "simplify" -> origPaths.map { OutlineOps.simplifyPath(it) }
            "round" -> origPaths.map(OutlineOps::roundToInteger)
            else -> OutlineOps.cleanupAll(origPaths)
        }
        val shapes = latest.shapes.toMutableList()
        var changed = false
        targetIndices.forEachIndexed { k, sIdx ->
            if (cleaned[k] != shapes[sIdx]) {
                shapes[sIdx] = cleaned[k]
                changed = true
            }
        }
        if (changed) {
            selectedNode = null
            selectedNodes = emptySet()
            vm.commitGlyphChange(itemId, latest.copy(shapes = shapes))
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        val label = when (action) {
            "extrema" -> "Extrema added"
            "direction" -> "Path direction corrected"
            "simplify" -> "Paths simplified"
            "round" -> "Coordinates rounded"
            else -> "Cleanup complete"
        }
        vm.statusBanner = if (changed) label else "Already clean"
    }

    val navNeighbors: Pair<String?, String?> = remember(itemId, vm.revision) {
        when {
            itemId in project.components -> {
                val ids = project.components.keys.sorted()
                val idx = ids.indexOf(itemId)
                if (idx < 0 || ids.size < 2) null to null
                else ids[(idx - 1 + ids.size) % ids.size] to ids[(idx + 1) % ids.size]
            }
            itemId in project.positionalAlternatives -> {
                val ids = project.positionalAlternatives.values
                    .sortedWith(
                        compareBy(
                            { it.positional?.target ?: Int.MAX_VALUE },
                            { it.positional?.position.orEmpty() },
                            { it.id }
                        )
                    )
                    .map { it.id }
                val idx = ids.indexOf(itemId)
                if (idx < 0 || ids.size < 2) null to null
                else ids[(idx - 1 + ids.size) % ids.size] to ids[(idx + 1) % ids.size]
            }
            itemId in project.contextualAlternatives -> {
                val ids = project.contextualAlternatives.keys.sorted()
                val idx = ids.indexOf(itemId)
                if (idx < 0 || ids.size < 2) null to null
                else ids[(idx - 1 + ids.size) % ids.size] to ids[(idx + 1) % ids.size]
            }
            itemId in project.ligatures -> {
                val ids = project.ligatures.keys.sorted()
                val idx = ids.indexOf(itemId)
                if (idx < 0 || ids.size < 2) null to null
                else ids[(idx - 1 + ids.size) % ids.size] to ids[(idx + 1) % ids.size]
            }
            else -> {
                val cp = glyph.codePoint
                val enabledRanges = project.settings.project.characterRanges
                    .filter { it.enabled && it.end >= it.begin }
                val containingRange = if (cp != null) enabledRanges.firstOrNull { it.contains(cp) } else null
                if (cp != null && containingRange != null && (containingRange.end - containingRange.begin) > 1024) {
                    val prevCp = if (cp > containingRange.begin) cp - 1 else containingRange.end
                    val nextCp = if (cp < containingRange.end) cp + 1 else containingRange.begin
                    canonicalGlyphId(prevCp) to canonicalGlyphId(nextCp)
                } else {
                    val ids = buildSet<String> {
                        enabledRanges.forEach { r ->
                            val count = (r.end - r.begin + 1).coerceAtMost(1024)
                            for (c in r.begin until (r.begin + count)) {
                                add(canonicalGlyphId(c))
                            }
                        }
                        project.glyphs.values
                            .sortedBy { it.codePoint ?: Int.MAX_VALUE }
                            .forEach { add(it.id) }
                        add(itemId)
                    }.sortedBy { id ->
                        project.glyphs[id]?.codePoint
                            ?: parseCodePointToken(id.removePrefix("glyph-"))
                            ?: Int.MAX_VALUE
                    }
                    val idx = ids.indexOf(itemId)
                    if (idx < 0 || ids.size < 2) null to null
                    else ids[(idx - 1 + ids.size) % ids.size] to ids[(idx + 1) % ids.size]
                }
            }
        }
    }

    fun openSiblingGlyph(targetId: String) {
        if (targetId == itemId) return
        lastNeighborTapId = null
        lastNeighborTapTime = 0L
        neighborHitRects.clear()
        commitActiveTransformPanels()
        vm.ensureGlyphExists(targetId)
        if (vm.screenStack.size > 1 && vm.currentScreen is AppScreen.Draw) {
            vm.navigateBack()
        }
        vm.navigateTo(AppScreen.Draw(targetId))
    }

    fun performContextAction() {
        when (activeTool) {
            DrawTool.PEN -> commitPenPath(closed = true)
            DrawTool.NODE -> {
                val targetIdx = selectedShapeIdx ?: glyph.shapes.indexOfLast { it is PathData && it.visible && !it.locked }
                val path = glyph.shapes.getOrNull(targetIdx) as? PathData
                if (path != null && path.visible && !path.locked && path.pathPoints.size >= 2) {
                    val maxSeg = if (path.isClosed) path.pathPoints.size - 1 else path.pathPoints.size - 2
                    val rawSeg = if (selectedNode?.shapeIndex == targetIdx) selectedNode!!.pointIndex else 0
                    val segIdx = rawSeg.coerceIn(0, maxSeg.coerceAtLeast(0))
                    val updated = BezierMath.insertPointOnSegment(path, segIdx, 0.5)
                    if (updated != path) {
                        val shapes = glyph.shapes.toMutableList()
                        shapes[targetIdx] = updated
                        vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                    }
                }
            }
            else -> showInspector = !showInspector
        }
    }

    fun openRotateFor(indices: Set<Int>) {
        commitActiveTransformPanels()
        val current = vm.currentProject?.getItem(itemId) ?: return
        val valid = indices.filter { idx ->
            val sh = current.shapes.getOrNull(idx)
            sh is ComponentInstanceData || (sh is PathData && sh.visible && !sh.locked)
        }.toSet()
        if (valid.isEmpty()) return
        rotateSnapshot = current
        rotateTargetIndices = valid
        val singleComp = if (valid.size == 1) current.shapes[valid.first()] as? ComponentInstanceData else null
        rotateSpec = RotateSpec(angleDeg = singleComp?.rotation ?: 0.0, slantDeg = 0.0, anchor = ScaleAnchor.CENTER)
        showCoordPad = false
        showBooleanBar = false
        showAlignBar = false
        activeTool = DrawTool.SELECT
        selectedShapeIndices = valid
        selectedShapeIdx = valid.maxOrNull()
        showRotatePanel = true
    }

    fun previewRotate(nextSpec: RotateSpec) {
        rotateSpec = nextSpec
        val base = rotateSnapshot ?: return
        val projNow = vm.currentProject ?: return
        val targetPaths = rotateTargetIndices.flatMap { idx ->
            when (val sh = base.shapes.getOrNull(idx)) {
                is PathData -> listOf(sh)
                is ComponentInstanceData -> ShapeResolver.resolveComponentInstance(sh, projNow)
                null -> emptyList()
            }
        }
        val bounds = BezierMath.pathsBounds(targetPaths)
        val cx = when (nextSpec.anchor) {
            ScaleAnchor.ORIGIN -> 0.0
            ScaleAnchor.BASELINE, ScaleAnchor.CENTER -> bounds?.centerX ?: 0.0
        }
        val cy = when (nextSpec.anchor) {
            ScaleAnchor.ORIGIN -> 0.0
            ScaleAnchor.BASELINE -> bounds?.minY ?: 0.0
            ScaleAnchor.CENTER -> bounds?.centerY ?: 0.0
        }
        val applySlant = abs(nextSpec.slantDeg) > 0.01
        val isSingleComp = rotateTargetIndices.size == 1 && base.shapes.getOrNull(rotateTargetIndices.first()) is ComponentInstanceData
        val nextShapes = mutableListOf<GlyphShapeData>()
        val nextSel = mutableSetOf<Int>()
        base.shapes.forEachIndexed { idx, sh ->
            if (idx !in rotateTargetIndices) {
                nextShapes.add(sh)
                return@forEachIndexed
            }
            when (sh) {
                is PathData -> {
                    if (sh.visible && !sh.locked) {
                        val rotated = if (abs(nextSpec.angleDeg) > 1e-4) ShapeOps.rotate(sh, nextSpec.angleDeg, cx, cy) else sh
                        val finalPath = if (applySlant) OutlineOps.slantPath(rotated, nextSpec.slantDeg, cx, cy) else rotated
                        nextSel.add(nextShapes.size)
                        nextShapes.add(finalPath)
                    } else {
                        nextShapes.add(sh)
                    }
                }
                is ComponentInstanceData -> {
                    val rawRot = if (isSingleComp) nextSpec.angleDeg else sh.rotation + nextSpec.angleDeg
                    val wrapped = ((rawRot + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
                    val finalRot = if (abs(rawRot - 180.0) < 1e-4) 180.0 else wrapped
                    // Compensate translation so multi-shape / non-center pivot rotates the component about (cx, cy) too
                    var newTx = sh.translateX
                    var newTy = sh.translateY
                    if (!isSingleComp || nextSpec.anchor != ScaleAnchor.CENTER) {
                        val compBounds = BezierMath.pathsBounds(ShapeResolver.resolveComponentInstance(sh, projNow))
                        if (compBounds != null) {
                            val dDeg = if (isSingleComp) finalRot - sh.rotation else nextSpec.angleDeg
                            val rad = Math.toRadians(-dDeg)
                            val dx = compBounds.centerX - cx
                            val dy = compBounds.centerY - cy
                            val rotX = cx + dx * cos(rad) - dy * sin(rad)
                            val rotY = cy + dx * sin(rad) + dy * cos(rad)
                            newTx += rotX - compBounds.centerX
                            newTy += rotY - compBounds.centerY
                        }
                    }
                    val rotatedComp = sh.copy(
                        rotation = finalRot,
                        translateX = newTx,
                        translateY = newTy
                    )
                    if (applySlant) {
                        val resolved = ShapeResolver.resolveComponentInstance(rotatedComp, projNow)
                        if (resolved.isNotEmpty()) {
                            resolved.forEach { rp ->
                                nextSel.add(nextShapes.size)
                                nextShapes.add(OutlineOps.slantPath(rp, nextSpec.slantDeg, cx, cy))
                            }
                        } else {
                            nextSel.add(nextShapes.size)
                            nextShapes.add(rotatedComp)
                        }
                    } else {
                        nextSel.add(nextShapes.size)
                        nextShapes.add(rotatedComp)
                    }
                }
            }
        }
        selectedShapeIndices = nextSel
        selectedShapeIdx = nextSel.maxOrNull()
        vm.commitGlyphChange(itemId, base.copy(shapes = nextShapes), pushHistory = false)
    }

    fun openResizeFor(indices: Set<Int>) {
        commitActiveTransformPanels()
        val current = vm.currentProject?.getItem(itemId) ?: return
        val valid = indices.filter { idx ->
            val sh = current.shapes.getOrNull(idx)
            sh is ComponentInstanceData || (sh is PathData && sh.visible && !sh.locked)
        }.toSet()
        if (valid.isEmpty()) return
        resizeSnapshot = current
        resizeTargetIndices = valid
        val singleComp = if (valid.size == 1) current.shapes[valid.first()] as? ComponentInstanceData else null
        resizeSpec = if (singleComp != null) {
            ResizeSpec(
                scaleX = singleComp.scaleX,
                scaleY = singleComp.scaleY,
                lockAspect = false,
                anchor = singleComp.scaleAnchor,
                keepStrokeWidth = singleComp.keepStrokeWidth
            )
        } else {
            ResizeSpec()
        }
        showCoordPad = false
        showBooleanBar = false
        showAlignBar = false
        activeTool = DrawTool.SELECT
        selectedShapeIndices = valid
        selectedShapeIdx = valid.maxOrNull()
        showResizePanel = true
    }

    fun previewResize(nextSpec: ResizeSpec) {
        resizeSpec = nextSpec
        val base = resizeSnapshot ?: return
        val shapes = base.shapes.toMutableList()
        val isSingleComp = resizeTargetIndices.size == 1 && base.shapes.getOrNull(resizeTargetIndices.first()) is ComponentInstanceData
        val keptCompOrigIndices = resizeTargetIndices
            .filter { base.shapes.getOrNull(it) is ComponentInstanceData }
            .toSet()
        // Update linked components first while original indices are intact
        keptCompOrigIndices.forEach { idx ->
            val sh = base.shapes[idx] as ComponentInstanceData
            val nextSx = if (isSingleComp) nextSpec.scaleX else sh.scaleX * nextSpec.scaleX
            val nextSy = if (isSingleComp) nextSpec.scaleY else sh.scaleY * nextSpec.scaleY
            shapes[idx] = sh.copy(
                scaleX = nextSx.coerceIn(0.1, 4.0),
                scaleY = nextSy.coerceIn(0.1, 4.0),
                scaleAnchor = nextSpec.anchor,
                keepStrokeWidth = if (isSingleComp) nextSpec.keepStrokeWidth else (sh.keepStrokeWidth || nextSpec.keepStrokeWidth)
            )
        }
        val pathIndices = resizeTargetIndices.filter { idx ->
            val sh = base.shapes.getOrNull(idx)
            sh is PathData && sh.visible && !sh.locked
        }.sorted()
        if (pathIndices.isNotEmpty()) {
            val origPaths = pathIndices.map { base.shapes[it] as PathData }
            val scaledPaths = ShapeOps.scalePaths(
                paths = origPaths,
                scaleX = nextSpec.scaleX,
                scaleY = nextSpec.scaleY,
                anchor = nextSpec.anchor,
                keepStrokeWidth = nextSpec.keepStrokeWidth
            )
            if (scaledPaths.size == pathIndices.size) {
                pathIndices.forEachIndexed { k, sIdx ->
                    shapes[sIdx] = scaledPaths[k]
                }
            } else {
                // Track kept component slots by original index (never value equality!)
                val tagged = shapes.mapIndexed { i, sh -> i to sh }.toMutableList()
                val insertAt = pathIndices.first()
                pathIndices.asReversed().forEach { tagged.removeAt(it) }
                val newEntries = scaledPaths.map { -1 to it }
                tagged.addAll(insertAt, newEntries)
                shapes.clear()
                val nextSelected = mutableSetOf<Int>()
                tagged.forEachIndexed { newIdx, (origIdx, sh) ->
                    shapes.add(sh)
                    if (origIdx == -1 || origIdx in keptCompOrigIndices) nextSelected.add(newIdx)
                }
                selectedShapeIndices = nextSelected
                selectedShapeIdx = nextSelected.maxOrNull()
            }
        }
        vm.commitGlyphChange(itemId, base.copy(shapes = shapes), pushHistory = false)
    }

    // Keep latest dynamic state readable inside pointerInput without cancelling active gestures!
    val curToolState by rememberUpdatedState(activeTool)
    val curZoomState by rememberUpdatedState(zoom)
    val curPanXState by rememberUpdatedState(panX)
    val curPanYState by rememberUpdatedState(panY)
    val curSnapFn by rememberUpdatedState<(Vec2) -> Vec2> { commitSnap(it) }
    val curNibWidth by rememberUpdatedState(vm.nibWidth)
    val curNibAngle by rememberUpdatedState(vm.nibAngleDeg)
    val curNibPressure by rememberUpdatedState(vm.nibUsePressure)
    val curFontUpm by rememberUpdatedState(font.upm)
    val curContextPattern by rememberUpdatedState(contextPattern)
    val curOpenSiblingGlyph by rememberUpdatedState<(String) -> Unit> { openSiblingGlyph(it) }
    val parsedContext = remember(contextPattern) {
        if (contextPattern.isBlank()) null else MetricsOps.parseContextString(contextPattern)
    }
    val hasActiveContext = parsedContext != null
    val contextClasses = remember(vm.revision, hasActiveContext) {
        if (hasActiveContext) ScriptShaper.resolveProjectClasses(project) else emptyMap()
    }

    val draftingCanvas: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
        // -------------------------------------------------------------------
        // Full-screen Hardware-Accelerated Compose Drafting Canvas
        // -------------------------------------------------------------------
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { sz ->
                    val prev = canvasSize
                    canvasSize = sz
                    if (!didAutoFit) {
                        fitView(sz)
                    } else if (isLandscape && prev.width > 0 && sz.width > 0 && prev.width != sz.width) {
                        panX += (sz.width - prev.width) * 0.5f
                    }
                }
                .pointerInput(itemId) {
                    fun curScreenToFont(pt: Offset): Vec2 = Vec2(
                        ((pt.x - curPanXState) / curZoomState).toDouble(),
                        ((curPanYState - pt.y) / curZoomState).toDouble()
                    )

                    fun curFontToScreen(p: Vec2): Offset = Offset(
                        (curPanXState + p.x * curZoomState).toFloat(),
                        (curPanYState - p.y * curZoomState).toFloat()
                    )

                    fun snapRulerPoint(raw: Vec2, g: GlyphData): Vec2 {
                        val projNow = vm.currentProject ?: return raw
                        val visiblePaths = ShapeResolver.resolvePaths(g, projNow)
                        return OutlineOps.nearestContourSnapPoint(visiblePaths, raw, 18.0 / curZoomState) ?: raw
                    }

                    fun checkNeighborDoubleTap(tapPos: Offset, tapTimeMs: Long) {
                        if (curContextPattern.isBlank() || neighborHitRects.isEmpty()) {
                            lastNeighborTapId = null
                            return
                        }
                        val hit = neighborHitRects.lastOrNull { (_, rect) -> rect.contains(tapPos) }
                        if (hit == null) {
                            lastNeighborTapId = null
                            return
                        }
                        val nbId = hit.first
                        if (lastNeighborTapId == nbId && (tapTimeMs - lastNeighborTapTime) in 0L..350L) {
                            lastNeighborTapId = null
                            lastNeighborTapTime = 0L
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            curOpenSiblingGlyph(nbId)
                        } else {
                            lastNeighborTapId = nbId
                            lastNeighborTapTime = tapTimeMs
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val toolNow = curToolState
                        val isStylus = down.type == PointerType.Stylus
                        var lastPos = down.position
                        var multiTouch = false
                        var moved = false

                        // Multi-finger quick tap tracking (2-finger = Undo, 3-finger = Redo)
                        val downTimeMs = down.uptimeMillis
                        var lastEventTimeMs = downTimeMs
                        var maxPointerCount = 1
                        var multiTapCanceled = false
                        var maxMultiMovePx = 0f
                        val pointerDownPositions = mutableMapOf(down.id to down.position)
                        var prePinchZoom = curZoomState
                        var prePinchPanX = curPanXState
                        var prePinchPanY = curPanYState
                        var pendingPinchDragSnapshot: GlyphData? = null

                        val startFont = curScreenToFont(down.position)
                        val currentGlyph = vm.currentProject?.getItem(itemId) ?: return@awaitEachGesture

                        var hitNode: ControlPointHit? = null
                        var draggingShape = false
                        var dragSnapshot: GlyphData? = null
                        var dragStartAnchor: Vec2? = null
                        var dragStartBounds: BoundingBox? = null
                        var inMarquee = false
                        var prePan = false
                        var baseNodesForMarquee = emptySet<Pair<Int, Int>>()
                        var baseShapesForMarquee = emptySet<Int>()

                        // Tier 1 tool-specific gesture states
                        val penAnchor = if (toolNow == DrawTool.PEN) curSnapFn(startFont) else startFont
                        val penCloseToFirst = if (toolNow == DrawTool.PEN && penPoints.size >= 2) {
                            val firstS = curFontToScreen(Vec2(penPoints[0].p.coord.x, penPoints[0].p.coord.y))
                            hypot((down.position.x - firstS.x).toDouble(), (down.position.y - firstS.y).toDouble()) <= 28.0 * densityPx
                        } else false
                        val rulerDownSnapped = if (toolNow == DrawTool.RULER) snapRulerPoint(startFont, currentGlyph) else startFont

                        if (toolNow == DrawTool.NODE) {
                            val candidate = HitTesting.findControlPoint(currentGlyph, startFont, curZoomState.toDouble(), isStylus)
                            val candidatePath = candidate?.let { currentGlyph.shapes.getOrNull(it.shapeIndex) as? PathData }
                            if (candidate != null && candidatePath != null && candidatePath.visible && !candidatePath.locked) {
                                hitNode = candidate
                                selectedNode = hitNode
                                selectedShapeIdx = hitNode.shapeIndex
                                val pair = candidate.shapeIndex to candidate.pointIndex
                                val keepMulti = candidate.kind == ControlKind.P && pair in selectedNodes && selectedNodes.size > 1
                                if (!keepMulti) {
                                    selectedNodes = setOf(pair)
                                }
                                dragStartAnchor = candidatePath.pathPoints.getOrNull(candidate.pointIndex)?.p?.coord?.let { Vec2(it.x, it.y) }
                                dragSnapshot = currentGlyph
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        } else if (toolNow == DrawTool.SELECT) {
                            val projNow = vm.currentProject ?: return@awaitEachGesture
                            val edgeTol = 28.0 / curZoomState
                            val padTol = 32.0 / curZoomState
                            var hitIdx = -1
                            // Pass 1: top-down exact point-in-polygon or near-edge hit
                            for (i in currentGlyph.shapes.indices.reversed()) {
                                val paths = when (val s = currentGlyph.shapes[i]) {
                                    is PathData -> if (s.visible && !s.locked) listOf(s) else emptyList()
                                    is ComponentInstanceData -> ShapeResolver.resolveComponentInstance(s, projNow)
                                }
                                if (paths.isNotEmpty() && hitTestPaths(paths, startFont, edgeTol)) {
                                    hitIdx = i
                                    break
                                }
                            }
                            // Pass 2: fallback to smallest-area padded bounding box containing startFont
                            if (hitIdx < 0) {
                                var bestArea = Double.POSITIVE_INFINITY
                                for (i in currentGlyph.shapes.indices) {
                                    val b = when (val s = currentGlyph.shapes[i]) {
                                        is PathData -> if (s.visible && !s.locked) BezierMath.pathBounds(s) else null
                                        is ComponentInstanceData -> BezierMath.pathsBounds(ShapeResolver.resolveComponentInstance(s, projNow))
                                    }
                                    if (b != null && b.contains(startFont, padTol)) {
                                        val area = b.width * b.height
                                        if (area < bestArea) {
                                            bestArea = area
                                            hitIdx = i
                                        }
                                    }
                                }
                            }
                            if (hitIdx >= 0) {
                                val nextSel = if (multiSelectMode) {
                                    if (hitIdx in selectedShapeIndices) selectedShapeIndices - hitIdx else selectedShapeIndices + hitIdx
                                } else {
                                    if (hitIdx in selectedShapeIndices && selectedShapeIndices.size > 1) selectedShapeIndices
                                    else setOf(hitIdx)
                                }
                                selectedShapeIndices = nextSel
                                selectedShapeIdx = nextSel.lastOrNull()
                                selectedNode = null
                                selectedNodes = emptySet()
                                draggingShape = nextSel.isNotEmpty()
                                dragSnapshot = currentGlyph
                                dragStartBounds = if (nextSel.isNotEmpty()) {
                                    BezierMath.pathsBounds(
                                        nextSel.flatMap { i ->
                                            when (val sh = currentGlyph.shapes.getOrNull(i)) {
                                                is PathData -> listOf(sh)
                                                is ComponentInstanceData -> ShapeResolver.resolveComponentInstance(sh, projNow)
                                                null -> emptyList()
                                            }
                                        }
                                    )
                                } else null
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        } else if (toolNow == DrawTool.BRUSH) {
                            brushSamples.clear()
                            brushHalfWidths.clear()
                            val p = (down.pressure.takeIf { it > 0.01f } ?: 0.55f).toDouble()
                            val factor = if (curNibPressure) (0.45 + p * 0.9) else 1.0
                            brushSamples.add(startFont)
                            brushHalfWidths.add((curNibWidth * 0.5) * factor)
                        } else if (toolNow == DrawTool.KNIFE) {
                            knifeStartFont = startFont
                            knifeEndFont = startFont
                        }

                        // Hold & drag marquee detection on empty canvas for both Move and Nodes
                        var earlyRelease = false
                        if ((toolNow == DrawTool.NODE && hitNode == null) || (toolNow == DrawTool.SELECT && !draggingShape)) {
                            val slop = viewConfiguration.touchSlop
                            val outcome = withTimeoutOrNull(260L) {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val evTime = ev.changes.maxOfOrNull { it.uptimeMillis } ?: lastEventTimeMs
                                    lastEventTimeMs = evTime
                                    val pressed = ev.changes.filter { it.pressed }
                                    pressed.forEach { c ->
                                        if (c.id !in pointerDownPositions) pointerDownPositions[c.id] = c.position
                                        val d = (c.position - pointerDownPositions[c.id]!!).getDistance()
                                        if (d > maxMultiMovePx) maxMultiMovePx = d
                                    }
                                    if (maxMultiMovePx > touchSlopPx * 2.5f) multiTapCanceled = true
                                    if (pressed.isEmpty()) return@withTimeoutOrNull "UP"
                                    if (pressed.size >= 2) {
                                        maxPointerCount = max(maxPointerCount, pressed.size)
                                        if (maxPointerCount >= 4) multiTapCanceled = true
                                        prePinchZoom = curZoomState
                                        prePinchPanX = curPanXState
                                        prePinchPanY = curPanYState
                                        return@withTimeoutOrNull "MULTI"
                                    }
                                    val ch = pressed.first()
                                    if ((ch.position - down.position).getDistance() > slop) {
                                        lastPos = ch.position
                                        panX = curPanXState + (ch.position.x - down.position.x)
                                        panY = curPanYState + (ch.position.y - down.position.y)
                                        multiTapCanceled = true
                                        ch.consume()
                                        return@withTimeoutOrNull "PAN"
                                    }
                                    ch.consume()
                                }
                            }
                            when (outcome) {
                                "UP" -> {
                                    earlyRelease = true
                                    if (toolNow == DrawTool.NODE) {
                                        selectedNode = null
                                        selectedNodes = emptySet()
                                    } else if (toolNow == DrawTool.SELECT && !multiSelectMode) {
                                        selectedShapeIdx = null
                                        selectedShapeIndices = emptySet()
                                    }
                                    checkNeighborDoubleTap(down.position, downTimeMs)
                                }
                                "MULTI" -> multiTouch = true
                                "PAN" -> prePan = true
                                null -> {
                                    inMarquee = true
                                    multiTapCanceled = true
                                    marqueeActive = true
                                    marqueeStartFont = startFont
                                    marqueeEndFont = startFont
                                    baseNodesForMarquee = if (multiSelectMode) selectedNodes else emptySet()
                                    baseShapesForMarquee = if (multiSelectMode) selectedShapeIndices else emptySet()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                        }

                        val shapeDragStartFont = startFont
                        var shapeDragCurrent = currentGlyph

                        while (!earlyRelease) {
                            val event = awaitPointerEvent()
                            val evTime = event.changes.maxOfOrNull { it.uptimeMillis } ?: lastEventTimeMs
                            lastEventTimeMs = evTime
                            val pressed = event.changes.filter { it.pressed }
                            pressed.forEach { c ->
                                if (c.id !in pointerDownPositions) pointerDownPositions[c.id] = c.position
                                val d = (c.position - pointerDownPositions[c.id]!!).getDistance()
                                if (d > maxMultiMovePx) maxMultiMovePx = d
                            }
                            if (maxMultiMovePx > touchSlopPx * 2.5f) multiTapCanceled = true
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                maxPointerCount = max(maxPointerCount, pressed.size)
                                if (maxPointerCount >= 4) multiTapCanceled = true
                                if (!multiTouch) {
                                    prePinchZoom = curZoomState
                                    prePinchPanX = curPanXState
                                    prePinchPanY = curPanYState
                                    // Defer history push until we know whether this is a 2/3-finger tap or a real edit+pinch
                                    if (dragSnapshot != null && moved && (hitNode != null || draggingShape)) {
                                        pendingPinchDragSnapshot = dragSnapshot
                                    }
                                    brushSamples.clear()
                                    brushHalfWidths.clear()
                                    penPreviewNode = null
                                    knifeStartFont = null
                                    knifeEndFont = null
                                }
                                multiTouch = true
                                inMarquee = false
                                marqueeActive = false
                                marqueeStartFont = null
                                marqueeEndFont = null
                                dragLoupeScreenPos = null
                                dragLoupeFontPos = null
                                val zChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val zOld = curZoomState
                                val newZoom = (zOld * zChange).coerceIn(0.06f, 8f)
                                val scaleRatio = newZoom / zOld
                                val centroid = pressed.fold(Offset.Zero) { acc, c -> acc + c.position } / pressed.size.toFloat()
                                panX = centroid.x - (centroid.x - curPanXState) * scaleRatio + panChange.x
                                panY = centroid.y - (centroid.y - curPanYState) * scaleRatio + panChange.y
                                zoom = newZoom
                                event.changes.forEach { it.consume() }
                                continue
                            }

                            if (multiTouch) continue
                            val ch = pressed.first()
                            val pos = ch.position
                            if ((pos - down.position).getDistance() > touchSlopPx) moved = true
                            val fPos = curScreenToFont(pos)

                            if (inMarquee) {
                                marqueeEndFont = fPos
                                val box = BoundingBox(
                                    minX = min(startFont.x, fPos.x),
                                    minY = min(startFont.y, fPos.y),
                                    maxX = max(startFont.x, fPos.x),
                                    maxY = max(startFont.y, fPos.y)
                                )
                                val projNow = vm.currentProject
                                if (toolNow == DrawTool.SELECT && projNow != null) {
                                    val hits = mutableSetOf<Int>()
                                    currentGlyph.shapes.forEachIndexed { sIdx, sh ->
                                        val b = when (sh) {
                                            is PathData -> if (sh.visible && !sh.locked) BezierMath.pathBounds(sh) else null
                                            is ComponentInstanceData -> BezierMath.pathsBounds(ShapeResolver.resolveComponentInstance(sh, projNow))
                                        }
                                        if (b != null && b.intersects(box)) hits.add(sIdx)
                                    }
                                    val combined = baseShapesForMarquee + hits
                                    selectedShapeIndices = combined
                                    selectedShapeIdx = combined.lastOrNull()
                                } else if (toolNow == DrawTool.NODE) {
                                    val hits = mutableSetOf<Pair<Int, Int>>()
                                    currentGlyph.shapes.forEachIndexed { sIdx, sh ->
                                        if (sh is PathData && sh.visible && !sh.locked) {
                                            sh.pathPoints.forEachIndexed { pIdx, pt ->
                                                if (box.contains(Vec2(pt.p.coord.x, pt.p.coord.y))) {
                                                    hits.add(sIdx to pIdx)
                                                }
                                            }
                                        }
                                    }
                                    val combined = baseNodesForMarquee + hits
                                    selectedNodes = combined
                                    val lastPair = combined.lastOrNull()
                                    selectedNode = lastPair?.let { ControlPointHit(it.first, it.second, ControlKind.P, 0.0) }
                                    selectedShapeIdx = lastPair?.first
                                }
                                ch.consume()
                                lastPos = pos
                                continue
                            }

                            when (toolNow) {
                                DrawTool.NODE -> {
                                    if (hitNode != null && dragSnapshot != null) {
                                        val snapped = curSnapFn(fPos)
                                        val anchorStart = dragStartAnchor
                                        if (hitNode.kind == ControlKind.P && selectedNodes.size > 1 && anchorStart != null && (hitNode.shapeIndex to hitNode.pointIndex) in selectedNodes) {
                                            val dx = snapped.x - anchorStart.x
                                            val dy = snapped.y - anchorStart.y
                                            val shapes = dragSnapshot.shapes.toMutableList()
                                            val grouped = selectedNodes.groupBy { it.first }
                                            for ((sIdx, pairs) in grouped) {
                                                val path = shapes.getOrNull(sIdx) as? PathData ?: continue
                                                if (!path.visible || path.locked) continue
                                                val pts = path.pathPoints.toMutableList()
                                                for ((_, pIdx) in pairs) {
                                                    val origPt = pts.getOrNull(pIdx) ?: continue
                                                    pts[pIdx] = ShapeOps.moveControlPoint(
                                                        origPt,
                                                        ControlKind.P,
                                                        Vec2(origPt.p.coord.x + dx, origPt.p.coord.y + dy)
                                                    )
                                                }
                                                shapes[sIdx] = path.copy(pathPoints = pts)
                                            }
                                            shapeDragCurrent = dragSnapshot.copy(shapes = shapes)
                                            vm.commitGlyphChange(itemId, shapeDragCurrent, pushHistory = false)
                                            dragLoupeScreenPos = pos
                                            dragLoupeFontPos = snapped
                                            dragLoupeKind = ControlKind.P
                                        } else {
                                            val sIdx = hitNode.shapeIndex
                                            val pIdx = hitNode.pointIndex
                                            val shapes = dragSnapshot.shapes.toMutableList()
                                            val path = shapes[sIdx] as? PathData
                                            if (path != null && pIdx in path.pathPoints.indices) {
                                                val pts = path.pathPoints.toMutableList()
                                                val pt = pts[pIdx]
                                                val updatedPt = ShapeOps.moveControlPoint(pt, hitNode.kind, snapped)
                                                pts[pIdx] = updatedPt
                                                shapes[sIdx] = path.copy(pathPoints = pts)
                                                shapeDragCurrent = dragSnapshot.copy(shapes = shapes)
                                                vm.commitGlyphChange(itemId, shapeDragCurrent, pushHistory = false)
                                                dragLoupeScreenPos = pos
                                                dragLoupeFontPos = snapped
                                                dragLoupeKind = hitNode.kind
                                            }
                                        }
                                        ch.consume()
                                    } else {
                                        panX = curPanXState + (pos.x - lastPos.x)
                                        panY = curPanYState + (pos.y - lastPos.y)
                                        ch.consume()
                                    }
                                }
                                DrawTool.SELECT -> {
                                    if (draggingShape && selectedShapeIndices.isNotEmpty() && dragSnapshot != null) {
                                        val rawDx = fPos.x - shapeDragStartFont.x
                                        val rawDy = fPos.y - shapeDragStartFont.y
                                        val origB = dragStartBounds
                                        val (dx, dy) = if (origB != null) {
                                            val snapped = curSnapFn(Vec2(origB.minX + rawDx, origB.minY + rawDy))
                                            (snapped.x - origB.minX) to (snapped.y - origB.minY)
                                        } else {
                                            rawDx to rawDy
                                        }
                                        val shapes = dragSnapshot.shapes.toMutableList()
                                        var changed = false
                                        for (sIdx in selectedShapeIndices) {
                                            when (val sh = dragSnapshot.shapes.getOrNull(sIdx)) {
                                                is PathData -> if (!sh.locked) {
                                                    shapes[sIdx] = ShapeOps.translate(sh, dx, dy)
                                                    changed = true
                                                }
                                                is ComponentInstanceData -> {
                                                    shapes[sIdx] = sh.copy(translateX = sh.translateX + dx, translateY = sh.translateY + dy)
                                                    changed = true
                                                }
                                                null -> Unit
                                            }
                                        }
                                        if (changed) {
                                            shapeDragCurrent = dragSnapshot.copy(shapes = shapes)
                                            vm.commitGlyphChange(itemId, shapeDragCurrent, pushHistory = false)
                                        }
                                        ch.consume()
                                    } else {
                                        panX = curPanXState + (pos.x - lastPos.x)
                                        panY = curPanYState + (pos.y - lastPos.y)
                                        ch.consume()
                                    }
                                }
                                DrawTool.BRUSH -> {
                                    val p = (ch.pressure.takeIf { it > 0.01f } ?: 0.55f).toDouble()
                                    val factor = if (curNibPressure) (0.45 + p * 0.9) else 1.0
                                    if (brushSamples.isEmpty() || brushSamples.last().distanceTo(fPos) > 6.0 / curZoomState) {
                                        brushSamples.add(fPos)
                                        brushHalfWidths.add((curNibWidth * 0.5) * factor)
                                    }
                                    ch.consume()
                                }
                                DrawTool.PEN -> {
                                    if (moved && !penCloseToFirst) {
                                        val dx = fPos.x - penAnchor.x
                                        val dy = fPos.y - penAnchor.y
                                        penPreviewNode = PathPointData(
                                            type = "symmetric",
                                            p = ControlPointData(penAnchor.toCoord(), use = true),
                                            h1 = ControlPointData(CoordData(penAnchor.x - dx, penAnchor.y - dy), use = true),
                                            h2 = ControlPointData(CoordData(penAnchor.x + dx, penAnchor.y + dy), use = true)
                                        )
                                        dragLoupeScreenPos = pos
                                        dragLoupeFontPos = fPos
                                        dragLoupeKind = ControlKind.H2
                                    }
                                    ch.consume()
                                }
                                DrawTool.KNIFE -> {
                                    knifeEndFont = fPos
                                    if (moved) {
                                        dragLoupeScreenPos = pos
                                        dragLoupeFontPos = fPos
                                        dragLoupeKind = ControlKind.P
                                    }
                                    ch.consume()
                                }
                                DrawTool.RULER -> {
                                    if (moved) {
                                        val snappedEnd = snapRulerPoint(fPos, currentGlyph)
                                        rulerStartFont = rulerDownSnapped
                                        rulerEndFont = snappedEnd
                                        dragLoupeScreenPos = pos
                                        dragLoupeFontPos = snappedEnd
                                        dragLoupeKind = ControlKind.P
                                    }
                                    ch.consume()
                                }
                                DrawTool.SCISSORS -> {
                                    if (moved) {
                                        panX = curPanXState + (pos.x - lastPos.x)
                                        panY = curPanYState + (pos.y - lastPos.y)
                                    }
                                    ch.consume()
                                }
                                DrawTool.RECT, DrawTool.OVAL, DrawTool.ANCHOR -> {
                                    ch.consume()
                                }
                            }
                            lastPos = pos
                        }

                        dragLoupeScreenPos = null
                        dragLoupeFontPos = null
                        dragLoupeKind = null
                        marqueeActive = false
                        marqueeStartFont = null
                        marqueeEndFont = null

                        val isMultiTap = !prePan &&
                            maxPointerCount in 2..3 &&
                            !multiTapCanceled &&
                            (lastEventTimeMs - downTimeMs) <= 320L &&
                            maxMultiMovePx < touchSlopPx * 2.5f

                        if (isMultiTap) {
                            zoom = prePinchZoom
                            panX = prePinchPanX
                            panY = prePinchPanY
                            pendingPinchDragSnapshot?.let { snap ->
                                vm.commitGlyphChange(itemId, snap, pushHistory = false)
                            }
                            pendingPinchDragSnapshot = null
                            knifeStartFont = null
                            knifeEndFont = null
                            penPreviewNode = null
                            commitActiveTransformPanels()
                            if (maxPointerCount == 2) {
                                vm.undoActiveGlyph(itemId)
                                toolHintText = "Undo"
                            } else {
                                vm.redoActiveGlyph(itemId)
                                toolHintText = "Redo"
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (pendingPinchDragSnapshot != null) {
                            vm.historyFor(itemId).push(pendingPinchDragSnapshot!!)
                            vm.notifyHistoryChanged()
                            vm.markDirtyAndScheduleSave()
                            pendingPinchDragSnapshot = null
                        }

                        val knifeA = knifeStartFont
                        val knifeB = knifeEndFont
                        knifeStartFont = null
                        knifeEndFont = null
                        val draggedPenNode = penPreviewNode
                        penPreviewNode = null

                        if (!isMultiTap && !earlyRelease && !multiTouch && !inMarquee && !prePan) {
                            when {
                                toolNow == DrawTool.NODE && hitNode != null && moved && dragSnapshot != null -> {
                                    vm.historyFor(itemId).push(dragSnapshot)
                                    vm.notifyHistoryChanged()
                                    vm.markDirtyAndScheduleSave()
                                }
                                toolNow == DrawTool.SELECT && draggingShape && moved && dragSnapshot != null -> {
                                    vm.historyFor(itemId).push(dragSnapshot)
                                    vm.notifyHistoryChanged()
                                    vm.markDirtyAndScheduleSave()
                                }
                                toolNow == DrawTool.NODE && hitNode == null && !moved -> {
                                    selectedNode = null
                                    selectedNodes = emptySet()
                                    if (maxPointerCount == 1) checkNeighborDoubleTap(down.position, downTimeMs)
                                }
                                toolNow == DrawTool.SELECT && !draggingShape && !moved -> {
                                    if (!multiSelectMode) {
                                        selectedShapeIdx = null
                                        selectedShapeIndices = emptySet()
                                    }
                                    if (maxPointerCount == 1) checkNeighborDoubleTap(down.position, downTimeMs)
                                }
                                toolNow == DrawTool.PEN -> {
                                    if (penCloseToFirst && !moved) {
                                        commitPenPath(closed = true)
                                    } else if (draggedPenNode != null) {
                                        penPoints.add(draggedPenNode)
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (!moved) {
                                        penPoints.add(
                                            PathPointData(
                                                type = "corner",
                                                p = ControlPointData(penAnchor.toCoord(), use = true),
                                                h1 = ControlPointData(penAnchor.toCoord(), use = false),
                                                h2 = ControlPointData(penAnchor.toCoord(), use = false)
                                            )
                                        )
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                toolNow == DrawTool.KNIFE && moved && knifeA != null && knifeB != null &&
                                    knifeA.distanceTo(knifeB) > 12.0 / curZoomState -> {
                                    val selectedClosed = selectedShapeIndices.filter { idx ->
                                        val p = currentGlyph.shapes.getOrNull(idx) as? PathData
                                        p != null && p.visible && !p.locked && p.isClosed && p.pathPoints.size >= 3
                                    }.sorted()
                                    val targetIndices = if (selectedClosed.isNotEmpty()) {
                                        selectedClosed
                                    } else {
                                        currentGlyph.shapes.indices.filter { idx ->
                                            val p = currentGlyph.shapes[idx] as? PathData
                                            p != null && p.visible && !p.locked && p.isClosed && p.pathPoints.size >= 3
                                        }
                                    }
                                    if (targetIndices.isNotEmpty()) {
                                        val targetPaths = targetIndices.map { currentGlyph.shapes[it] as PathData }
                                        val sliced = OutlineOps.slicePathsByLine(targetPaths, knifeA, knifeB)
                                        if (sliced != targetPaths) {
                                            val removeSet = targetIndices.toSet()
                                            val tagged = currentGlyph.shapes.mapIndexed { i, sh -> i to sh }.toMutableList()
                                            val insertAt = targetIndices.first()
                                            tagged.removeAll { it.first in removeSet }
                                            val safeInsert = insertAt.coerceIn(0, tagged.size)
                                            tagged.addAll(safeInsert, sliced.map { -1 to it })
                                            val nextShapes = mutableListOf<GlyphShapeData>()
                                            val nextSel = mutableSetOf<Int>()
                                            tagged.forEachIndexed { newIdx, (origIdx, sh) ->
                                                nextShapes.add(sh)
                                                if (origIdx == -1) nextSel.add(newIdx)
                                            }
                                            selectedShapeIndices = nextSel
                                            selectedShapeIdx = nextSel.maxOrNull()
                                            selectedNode = null
                                            selectedNodes = emptySet()
                                            vm.commitGlyphChange(itemId, currentGlyph.copy(shapes = nextShapes))
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            vm.statusBanner = "Sliced into ${sliced.size} contour${if (sliced.size == 1) "" else "s"}"
                                        }
                                    }
                                }
                                toolNow == DrawTool.SCISSORS && !moved -> {
                                    val maxDist = 36.0 / curZoomState
                                    var bestShapeIdx = -1
                                    var bestHit: SegmentHit? = null
                                    currentGlyph.shapes.forEachIndexed { sIdx, sh ->
                                        if (sh is PathData && sh.visible && !sh.locked && sh.pathPoints.size >= 2) {
                                            val hit = nearestSegmentOnPath(sh, startFont)
                                            if (hit != null && hit.distance <= maxDist && (bestHit == null || hit.distance < bestHit!!.distance)) {
                                                bestShapeIdx = sIdx
                                                bestHit = hit
                                            }
                                        }
                                    }
                                    if (bestShapeIdx >= 0 && bestHit != null) {
                                        val origPath = currentGlyph.shapes[bestShapeIdx] as PathData
                                        val split = OutlineOps.splitContourOpen(origPath, bestHit!!.segmentIndex, bestHit!!.t)
                                        if (split.size == 1 && split[0] == origPath) {
                                            vm.statusBanner = "Tap away from endpoints to split"
                                        } else {
                                            val shapes = currentGlyph.shapes.toMutableList()
                                            shapes.removeAt(bestShapeIdx)
                                            shapes.addAll(bestShapeIdx, split)
                                            val nextSel = (bestShapeIdx until bestShapeIdx + split.size).toSet()
                                            selectedShapeIndices = nextSel
                                            selectedShapeIdx = nextSel.maxOrNull()
                                            selectedNode = null
                                            selectedNodes = emptySet()
                                            vm.commitGlyphChange(itemId, currentGlyph.copy(shapes = shapes))
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            vm.statusBanner = if (origPath.isClosed) "Opened contour" else "Split into ${split.size} paths"
                                        }
                                    } else {
                                        vm.statusBanner = "Tap near a path outline to split"
                                        if (maxPointerCount == 1) checkNeighborDoubleTap(down.position, downTimeMs)
                                    }
                                }
                                toolNow == DrawTool.KNIFE && !moved -> {
                                    if (maxPointerCount == 1) checkNeighborDoubleTap(down.position, downTimeMs)
                                }
                                toolNow == DrawTool.RULER && !moved -> {
                                    rulerStartFont = null
                                    rulerEndFont = null
                                    if (maxPointerCount == 1) checkNeighborDoubleTap(down.position, downTimeMs)
                                }
                                toolNow == DrawTool.BRUSH && brushSamples.size >= 2 -> {
                                    val ribbon = BezierMath.strokeToRibbonPath(
                                        brushSamples.toList(),
                                        brushHalfWidths.toList(),
                                        nibAngleRad = Math.toRadians(curNibAngle.toDouble()),
                                        name = "Nib ${currentGlyph.shapes.size + 1}"
                                    )
                                    if (ribbon != null) {
                                        val newIdx = currentGlyph.shapes.size
                                        vm.commitGlyphChange(itemId, currentGlyph.copy(shapes = currentGlyph.shapes + ribbon))
                                        selectedShapeIdx = newIdx
                                        selectedShapeIndices = setOf(newIdx)
                                    }
                                    brushSamples.clear()
                                    brushHalfWidths.clear()
                                }
                                toolNow == DrawTool.RECT -> {
                                    val endFont = curScreenToFont(lastPos)
                                    val w = if (moved) endFont.x - startFont.x else curFontUpm * 0.25
                                    val h = if (moved) endFont.y - startFont.y else curFontUpm * 0.35
                                    val rect = ShapeOps.makeRectangle(startFont.x, startFont.y, w, h, "Rect ${currentGlyph.shapes.size + 1}")
                                    val newIdx = currentGlyph.shapes.size
                                    vm.commitGlyphChange(itemId, currentGlyph.copy(shapes = currentGlyph.shapes + rect))
                                    selectedShapeIdx = newIdx
                                    selectedShapeIndices = setOf(newIdx)
                                }
                                toolNow == DrawTool.OVAL -> {
                                    val endFont = curScreenToFont(lastPos)
                                    val w = if (moved) endFont.x - startFont.x else curFontUpm * 0.28
                                    val h = if (moved) endFont.y - startFont.y else curFontUpm * 0.28
                                    val oval = ShapeOps.makeOval(startFont.x, startFont.y, w, h, "Oval ${currentGlyph.shapes.size + 1}")
                                    val newIdx = currentGlyph.shapes.size
                                    vm.commitGlyphChange(itemId, currentGlyph.copy(shapes = currentGlyph.shapes + oval))
                                    selectedShapeIdx = newIdx
                                    selectedShapeIndices = setOf(newIdx)
                                }
                                toolNow == DrawTool.ANCHOR -> {
                                    val target = curSnapFn(curScreenToFont(lastPos))
                                    val aName = activeAnchorName
                                    val kind = when {
                                        aName.startsWith("_") -> "mark"
                                        aName.equals("entry", ignoreCase = true) -> "entry"
                                        aName.equals("exit", ignoreCase = true) -> "exit"
                                        else -> "base"
                                    }
                                    vm.setOrUpdateAnchor(itemId, GlyphAnchorData(name = aName, x = target.x, y = target.y, kind = kind))
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    }
                }
        ) {
            val guides = project.settings.app.guides

            // Fine grid
            if (guides.gridShow) {
                val stepPx = (gridStep * zoom).toFloat()
                if (stepPx >= 12f) {
                    val startX = ((0f - panX) / stepPx).toInt() - 1
                    val endX = ((size.width - panX) / stepPx).toInt() + 1
                    val startY = ((0f - panY) / stepPx).toInt() - 1
                    val endY = ((size.height - panY) / stepPx).toInt() + 1
                    val gc = guideColor.copy(alpha = 0.22f)
                    for (gx in startX..endX) {
                        val x = panX + gx * stepPx
                        drawLine(gc, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                    for (gy in startY..endY) {
                        val y = panY + gy * stepPx
                        drawLine(gc, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                }
            }

            // Metric guides (solid baseline + subtle dashed vertical metrics)
            val metricDash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
            listOf(
                0.0 to accentColor.copy(alpha = 0.55f),
                font.xHeight.toDouble() to guideColor.copy(alpha = 0.7f),
                font.capHeight.toDouble() to guideColor.copy(alpha = 0.7f),
                font.ascent.toDouble() to guideColor.copy(alpha = 0.45f),
                font.descent.toDouble() to guideColor.copy(alpha = 0.45f)
            ).forEach { (fy, color) ->
                val sy = (panY - fy * zoom).toFloat()
                drawLine(
                    color = color,
                    start = Offset(0f, sy),
                    end = Offset(size.width, sy),
                    strokeWidth = if (fy == 0.0) 2.2f else 1.3f,
                    pathEffect = if (fy == 0.0) null else metricDash
                )
            }
            val leftX = panX
            val rightX = (panX + glyph.advanceWidth * zoom).toFloat()
            val negAdvance = glyph.advanceWidth < 0.0
            drawLine(accentColor.copy(alpha = 0.45f), Offset(leftX, 0f), Offset(leftX, size.height), strokeWidth = 1.6f)
            drawLine(
                color = if (negAdvance) Color(0xFFD97706).copy(alpha = 0.78f) else accentColor.copy(alpha = 0.45f),
                start = Offset(rightX, 0f),
                end = Offset(rightX, size.height),
                strokeWidth = if (negAdvance) 2.2f else 1.6f,
                pathEffect = if (negAdvance) metricDash else null
            )

            // Symmetry guide
            val sym = project.neography.guideSettings.symmetryMode
            if (sym != SymmetryMode.NONE) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                val sc = Color(0xFF7C3AED).copy(alpha = 0.7f)
                if (sym == SymmetryMode.VERTICAL || sym == SymmetryMode.RADIAL) {
                    val cx = (panX + glyph.advanceWidth * 0.5 * zoom).toFloat()
                    drawLine(sc, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2f, pathEffect = dash)
                }
                if (sym == SymmetryMode.HORIZONTAL || sym == SymmetryMode.RADIAL) {
                    val cy = (panY - font.capHeight * 0.5 * zoom).toFloat()
                    drawLine(sc, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 2f, pathEffect = dash)
                }
            }

            // Ghost base glyph when editing positional or contextual forms
            if (project.neography.guideSettings.showGhostBase && (glyph.positional != null || glyph.contextual != null)) {
                val bcp = glyph.positional?.target ?: glyph.contextual?.target
                if (bcp != null) {
                    val baseGlyph = project.getGlyphByCodePoint(bcp)
                    if (baseGlyph != null && baseGlyph.shapes.isNotEmpty()) {
                        val ghost = vm.pathCache.get(baseGlyph.id, vm.revision, baseGlyph, project)
                        withTransform({
                            translate(panX, panY)
                            scale(zoom, -zoom, Offset.Zero)
                        }) {
                            drawPath(ghost.path, color = inkColor.copy(alpha = 0.14f))
                        }
                    }
                }
            }

            // In-context flanking neighbor glyphs with live kerning
            neighborHitRects.clear()
            if (parsedContext != null) {
                val activeCp = baseCodePoint
                var leftCursorX = 0.0
                var rightCp = activeCp
                for (cp in parsedContext.left.asReversed()) {
                    val nb = project.getGlyphByCodePoint(cp) ?: continue
                    val kern = if (rightCp != null) {
                        ScriptShaper.kernValueForPair(cp, rightCp, project, contextClasses)
                    } else 0.0
                    leftCursorX -= nb.advanceWidth + kern
                    val nbX = leftCursorX
                    if (nb.shapes.isNotEmpty()) {
                        val cachedNb = vm.pathCache.get(nb.id, vm.revision, nb, project)
                        withTransform({
                            translate(panX, panY)
                            scale(zoom, -zoom, Offset.Zero)
                            translate(nbX.toFloat(), 0f)
                        }) {
                            drawPath(cachedNb.path, color = inkColor.copy(alpha = 0.28f))
                        }
                        val minNbX = min(nbX, nbX + nb.advanceWidth)
                        val maxNbX = max(nbX, nbX + nb.advanceWidth)
                        val tl = fontToScreen(Vec2(minNbX, font.ascent.toDouble()))
                        val br = fontToScreen(Vec2(maxNbX, font.descent.toDouble()))
                        neighborHitRects.add(
                            nb.id to Rect(
                                left = min(tl.x, br.x),
                                top = min(tl.y, br.y),
                                right = max(tl.x, br.x),
                                bottom = max(tl.y, br.y)
                            )
                        )
                    }
                    rightCp = cp
                }

                var rightCursorX = glyph.advanceWidth
                var leftCp = activeCp
                for (cp in parsedContext.right) {
                    val nb = project.getGlyphByCodePoint(cp) ?: continue
                    val kern = if (leftCp != null) {
                        ScriptShaper.kernValueForPair(leftCp, cp, project, contextClasses)
                    } else 0.0
                    rightCursorX += kern
                    val nbX = rightCursorX
                    if (nb.shapes.isNotEmpty()) {
                        val cachedNb = vm.pathCache.get(nb.id, vm.revision, nb, project)
                        withTransform({
                            translate(panX, panY)
                            scale(zoom, -zoom, Offset.Zero)
                            translate(nbX.toFloat(), 0f)
                        }) {
                            drawPath(cachedNb.path, color = inkColor.copy(alpha = 0.28f))
                        }
                        val minNbX = min(nbX, nbX + nb.advanceWidth)
                        val maxNbX = max(nbX, nbX + nb.advanceWidth)
                        val tl = fontToScreen(Vec2(minNbX, font.ascent.toDouble()))
                        val br = fontToScreen(Vec2(maxNbX, font.descent.toDouble()))
                        neighborHitRects.add(
                            nb.id to Rect(
                                left = min(tl.x, br.x),
                                top = min(tl.y, br.y),
                                right = max(tl.x, br.x),
                                bottom = max(tl.y, br.y)
                            )
                        )
                    }
                    rightCursorX += nb.advanceWidth
                    leftCp = cp
                }
            }

            // Main glyph shapes (resolving ComponentInstanceData & respecting open paths!)
            val resolvedPaths = ShapeResolver.resolvePaths(glyph, project)
            val hasOpenPaths = resolvedPaths.any { !it.isClosed }
            if (!hasOpenPaths) {
                val cached = vm.pathCache.get(glyph.id, vm.revision, glyph, project)
                withTransform({
                    translate(panX, panY)
                    scale(zoom, -zoom, Offset.Zero)
                }) {
                    if (project.settings.app.canvasDisplayModeFilled) {
                        drawPath(cached.path, color = inkColor.copy(alpha = 0.9f))
                    } else {
                        drawPath(cached.path, color = inkColor, style = Stroke(width = 2.4f / zoom))
                    }
                }
            } else {
                val closedCompound = Path()
                val openCompound = Path()
                for (rp in resolvedPaths) {
                    val target = if (rp.isClosed) closedCompound else openCompound
                    target.addPath(GlyphPathCache.buildSinglePath(rp))
                }
                withTransform({
                    translate(panX, panY)
                    scale(zoom, -zoom, Offset.Zero)
                }) {
                    if (project.settings.app.canvasDisplayModeFilled) {
                        drawPath(closedCompound, color = inkColor.copy(alpha = 0.9f))
                    } else {
                        drawPath(closedCompound, color = inkColor, style = Stroke(width = 2.4f / zoom))
                    }
                    drawPath(
                        openCompound,
                        color = inkColor.copy(alpha = 0.92f),
                        style = Stroke(width = 3.0f / zoom, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            // Selected shape outline, linked component dashed box & Bézier node overlay
            val compDash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            glyph.shapes.forEachIndexed { sIdx, shape ->
                val isSelShape = sIdx == selectedShapeIdx || sIdx in selectedShapeIndices
                if (shape is ComponentInstanceData && isSelShape) {
                    val b = BezierMath.pathsBounds(ShapeResolver.resolveComponentInstance(shape, project))
                    if (b != null) {
                        val tl = fontToScreen(Vec2(b.minX, b.maxY))
                        val br = fontToScreen(Vec2(b.maxX, b.minY))
                        drawRect(
                            color = compAccent,
                            topLeft = tl - Offset(6f, 6f),
                            size = Size((br.x - tl.x) + 12f, (br.y - tl.y) + 12f),
                            style = Stroke(width = 2.4f, pathEffect = compDash)
                        )
                    }
                } else if (shape is PathData && shape.visible) {
                    if (isSelShape || activeTool == DrawTool.NODE) {
                        val outline = GlyphPathCache.buildSinglePath(shape)
                        val windDir = ShapeOps.pathWindingDirection(shape)
                        // High-contrast, colorblind-safe direction colors tuned directly to board polarity:
                        // CCW (+1, outer in font space) = blue/sky; CW (-1, hole in font space) = vivid orange.
                        val dirTint = if (windDir < 0) {
                            if (isDarkBoard) Color(0xFFFB923C) else Color(0xFFEA580C)
                        } else {
                            if (isDarkBoard) Color(0xFF38BDF8) else Color(0xFF1D4ED8)
                        }
                        withTransform({
                            translate(panX, panY)
                            scale(zoom, -zoom, Offset.Zero)
                        }) {
                            drawPath(
                                outline,
                                color = if (isSelShape) dirTint else dirTint.copy(alpha = 0.45f),
                                style = Stroke(width = if (isSelShape) 2.6f / zoom else 1.35f / zoom)
                            )
                        }
                        // Path direction filled arrowheads & start-node ring (dp-scaled + boardBg halo for legibility)
                        val pts = shape.pathPoints
                        if (pts.size >= 2) {
                            val arrowLen = 10.5f * densityPx
                            val arrowHalfW = 5.0f * densityPx
                            val haloW = 3.0f * densityPx
                            val minSegPx = (22f * densityPx).toDouble()
                            val candidates = mutableListOf<Triple<Double, Vec2, Vec2>>()
                            val segCount = if (shape.isClosed) pts.size else pts.size - 1
                            for (i in 0 until segCount) {
                                val a = pts[i]
                                val b = pts[(i + 1) % pts.size]
                                val p0 = Vec2(a.p.coord.x, a.p.coord.y)
                                val p3 = Vec2(b.p.coord.x, b.p.coord.y)
                                val sa = fontToScreen(p0)
                                val sb = fontToScreen(p3)
                                val chordPx = hypot((sb.x - sa.x).toDouble(), (sb.y - sa.y).toDouble())
                                val midPt: Vec2
                                val tan: Vec2
                                if (!a.h2.use && !b.h1.use) {
                                    midPt = Vec2((p0.x + p3.x) * 0.5, (p0.y + p3.y) * 0.5)
                                    tan = Vec2(p3.x - p0.x, p3.y - p0.y)
                                } else {
                                    val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                                    val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                                    midPt = BezierMath.evalCubic(p0, p1, p2, p3, 0.5)
                                    tan = Vec2(
                                        0.75 * (p1.x - p0.x) + 1.5 * (p2.x - p1.x) + 0.75 * (p3.x - p2.x),
                                        0.75 * (p1.y - p0.y) + 1.5 * (p2.y - p1.y) + 0.75 * (p3.y - p2.y)
                                    )
                                }
                                if (hypot(tan.x, tan.y) >= 1e-4) {
                                    candidates.add(Triple(chordPx, midPt, tan))
                                }
                            }
                            val toDraw = candidates.filter { it.first >= minSegPx }.ifEmpty {
                                listOfNotNull(candidates.maxByOrNull { it.first })
                            }
                            for ((_, midPt, tan) in toDraw) {
                                val tLen = hypot(tan.x, tan.y)
                                if (tLen < 1e-4) continue
                                val ux = (tan.x / tLen).toFloat()
                                val uy = (-tan.y / tLen).toFloat() // screen Y inverted
                                val nx = -uy
                                val ny = ux
                                val center = fontToScreen(midPt)
                                val tip = center + Offset(ux * (arrowLen * 0.55f), uy * (arrowLen * 0.55f))
                                val base = tip - Offset(ux * arrowLen, uy * arrowLen)
                                val notch = tip - Offset(ux * (arrowLen * 0.78f), uy * (arrowLen * 0.78f))
                                val leftWing = base + Offset(nx * arrowHalfW, ny * arrowHalfW)
                                val rightWing = base - Offset(nx * arrowHalfW, ny * arrowHalfW)
                                val arrowPath = Path().apply {
                                    moveTo(tip.x, tip.y)
                                    lineTo(leftWing.x, leftWing.y)
                                    lineTo(notch.x, notch.y)
                                    lineTo(rightWing.x, rightWing.y)
                                    close()
                                }
                                drawPath(
                                    arrowPath,
                                    color = boardBg,
                                    style = Stroke(width = haloW, join = StrokeJoin.Round, cap = StrokeCap.Round)
                                )
                                drawPath(arrowPath, color = dirTint)
                            }
                            if (shape.isClosed) {
                                val sp0 = fontToScreen(Vec2(pts[0].p.coord.x, pts[0].p.coord.y))
                                drawCircle(boardBg, radius = 8.5f * densityPx, center = sp0, style = Stroke(3.6f * densityPx))
                                drawCircle(dirTint, radius = 8.5f * densityPx, center = sp0, style = Stroke(2.0f * densityPx))
                            } else {
                                val spStart = fontToScreen(Vec2(pts.first().p.coord.x, pts.first().p.coord.y))
                                val spEnd = fontToScreen(Vec2(pts.last().p.coord.x, pts.last().p.coord.y))
                                for (ep in listOf(spStart, spEnd)) {
                                    drawCircle(boardBg, radius = 7.0f * densityPx, center = ep)
                                    drawCircle(dirTint, radius = 7.0f * densityPx, center = ep, style = Stroke(2.2f * densityPx))
                                }
                            }
                        }
                    }
                    if (activeTool == DrawTool.NODE && !shape.locked) {
                        shape.pathPoints.forEachIndexed { pIdx, pt ->
                            val sp = fontToScreen(Vec2(pt.p.coord.x, pt.p.coord.y))
                            if (pt.h1.use) {
                                val sh1 = fontToScreen(Vec2(pt.h1.coord.x, pt.h1.coord.y))
                                val selH1 = selectedNode?.shapeIndex == sIdx && selectedNode?.pointIndex == pIdx && selectedNode?.kind == ControlKind.H1
                                drawLine(accentColor.copy(alpha = 0.55f), sp, sh1, strokeWidth = if (selH1) 2.5f else 1.8f)
                                if (selH1) drawCircle(accentColor.copy(alpha = 0.24f), radius = 15f, center = sh1)
                                drawCircle(if (selH1) accentColor else boardBg, radius = 6.5f, center = sh1)
                                drawCircle(accentColor, radius = 6.5f, center = sh1, style = Stroke(2.2f))
                            }
                            if (pt.h2.use) {
                                val sh2 = fontToScreen(Vec2(pt.h2.coord.x, pt.h2.coord.y))
                                val selH2 = selectedNode?.shapeIndex == sIdx && selectedNode?.pointIndex == pIdx && selectedNode?.kind == ControlKind.H2
                                drawLine(accentColor.copy(alpha = 0.55f), sp, sh2, strokeWidth = if (selH2) 2.5f else 1.8f)
                                if (selH2) drawCircle(accentColor.copy(alpha = 0.24f), radius = 15f, center = sh2)
                                drawCircle(if (selH2) accentColor else boardBg, radius = 6.5f, center = sh2)
                                drawCircle(accentColor, radius = 6.5f, center = sh2, style = Stroke(2.2f))
                            }
                            val isSelNode = (sIdx to pIdx) in selectedNodes ||
                                (selectedNode?.shapeIndex == sIdx && selectedNode?.pointIndex == pIdx)
                            if (isSelNode) {
                                drawCircle(accentColor.copy(alpha = 0.24f), radius = 20f, center = sp)
                            }
                            if (pt.type == "corner") {
                                drawRect(
                                    color = if (isSelNode) accentColor else boardBg,
                                    topLeft = sp - Offset(9f, 9f),
                                    size = Size(18f, 18f)
                                )
                                drawRect(
                                    color = accentColor,
                                    topLeft = sp - Offset(9f, 9f),
                                    size = Size(18f, 18f),
                                    style = Stroke(2.6f)
                                )
                            } else {
                                drawCircle(if (isSelNode) accentColor else boardBg, radius = 9f, center = sp)
                                drawCircle(accentColor, radius = 9f, center = sp, style = Stroke(2.6f))
                            }
                        }
                    }
                }
            }

            // Live Pen preview (cubic Bézier segments + pulled handles + close-target ring)
            val allPenPts = buildList {
                addAll(penPoints)
                penPreviewNode?.let(::add)
            }
            if (allPenPts.isNotEmpty()) {
                val previewPath = Path()
                val firstPt = fontToScreen(Vec2(allPenPts[0].p.coord.x, allPenPts[0].p.coord.y))
                previewPath.moveTo(firstPt.x, firstPt.y)
                for (i in 0 until allPenPts.size - 1) {
                    val a = allPenPts[i]
                    val b = allPenPts[i + 1]
                    val sb = fontToScreen(Vec2(b.p.coord.x, b.p.coord.y))
                    if (!a.h2.use && !b.h1.use) {
                        previewPath.lineTo(sb.x, sb.y)
                    } else {
                        val c1 = fontToScreen(Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord)))
                        val c2 = fontToScreen(Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord)))
                        previewPath.cubicTo(c1.x, c1.y, c2.x, c2.y, sb.x, sb.y)
                    }
                }
                if (allPenPts.size >= 2) {
                    drawPath(previewPath, color = accentColor, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                allPenPts.forEachIndexed { idx, node ->
                    val sp = fontToScreen(Vec2(node.p.coord.x, node.p.coord.y))
                    if (node.h1.use) {
                        val sh1 = fontToScreen(Vec2(node.h1.coord.x, node.h1.coord.y))
                        drawLine(accentColor.copy(alpha = 0.6f), sp, sh1, strokeWidth = 1.8f)
                        drawCircle(boardBg, radius = 5.5f, center = sh1)
                        drawCircle(accentColor, radius = 5.5f, center = sh1, style = Stroke(2f))
                    }
                    if (node.h2.use) {
                        val sh2 = fontToScreen(Vec2(node.h2.coord.x, node.h2.coord.y))
                        drawLine(accentColor.copy(alpha = 0.6f), sp, sh2, strokeWidth = 1.8f)
                        drawCircle(boardBg, radius = 5.5f, center = sh2)
                        drawCircle(accentColor, radius = 5.5f, center = sh2, style = Stroke(2f))
                    }
                    if (idx == 0 && penPoints.size >= 2) {
                        drawCircle(accentColor.copy(alpha = 0.22f), radius = 16f, center = sp)
                    }
                    if (node.type == "corner") {
                        drawRect(color = boardBg, topLeft = sp - Offset(7f, 7f), size = Size(14f, 14f))
                        drawRect(color = accentColor, topLeft = sp - Offset(7f, 7f), size = Size(14f, 14f), style = Stroke(2.4f))
                    } else {
                        drawCircle(boardBg, radius = 8f, center = sp)
                        drawCircle(accentColor, radius = 8f, center = sp, style = Stroke(2.6f))
                    }
                }
            }

            // Live Knife cut line + intersection preview dots
            val kA = knifeStartFont
            val kB = knifeEndFont
            if (kA != null && kB != null && kA.distanceTo(kB) > 1e-3) {
                val sa = fontToScreen(kA)
                val sb = fontToScreen(kB)
                val knifeColor = if (isDarkBoard) Color(0xFFF87171) else Color(0xFFDC2626)
                drawLine(
                    color = knifeColor,
                    start = sa,
                    end = sb,
                    strokeWidth = 2.8f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    cap = StrokeCap.Round
                )
                drawCircle(boardBg, radius = 6f, center = sa)
                drawCircle(knifeColor, radius = 6f, center = sa, style = Stroke(2.2f))
                drawCircle(boardBg, radius = 6f, center = sb)
                drawCircle(knifeColor, radius = 6f, center = sb, style = Stroke(2.2f))
                val selectedClosed = selectedShapeIndices.filter { idx ->
                    val p = glyph.shapes.getOrNull(idx) as? PathData
                    p != null && p.visible && !p.locked && p.isClosed && p.pathPoints.size >= 3
                }
                val targets = if (selectedClosed.isNotEmpty()) {
                    selectedClosed.map { glyph.shapes[it] as PathData }
                } else {
                    glyph.shapes.filterIsInstance<PathData>().filter { it.visible && !it.locked && it.isClosed && it.pathPoints.size >= 3 }
                }
                targets.forEach { target ->
                    OutlineOps.linePathIntersections(target, kA, kB).forEach { (segIdx, t) ->
                        val hp = fontToScreen(evalPathPoint(target, segIdx, t))
                        drawCircle(boardBg, radius = 7.5f, center = hp)
                        drawCircle(knifeColor, radius = 5.0f, center = hp)
                    }
                }
            }

            // Live Ruler measurement line + delta legs
            val rA = rulerStartFont
            val rB = rulerEndFont
            if (rA != null && rB != null) {
                val sa = fontToScreen(rA)
                val sb = fontToScreen(rB)
                val sc = fontToScreen(Vec2(rB.x, rA.y))
                val rulerColor = if (isDarkBoard) Color(0xFF38BDF8) else Color(0xFF0284C7)
                val deltaDash = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                drawLine(rulerColor.copy(alpha = 0.45f), sa, sc, strokeWidth = 1.6f, pathEffect = deltaDash)
                drawLine(rulerColor.copy(alpha = 0.45f), sc, sb, strokeWidth = 1.6f, pathEffect = deltaDash)
                drawLine(rulerColor, sa, sb, strokeWidth = 2.6f, cap = StrokeCap.Round)
                for (ep in listOf(sa, sb)) {
                    drawCircle(boardBg, radius = 7f, center = ep)
                    drawCircle(rulerColor, radius = 7f, center = ep, style = Stroke(2.4f))
                }
            }

            // Live slanted calligraphic Nib ribbon preview
            if (activeTool == DrawTool.BRUSH && brushSamples.size >= 2) {
                val rad = Math.toRadians(vm.nibAngleDeg.toDouble())
                val nx = cos(rad)
                val ny = sin(rad)
                val previewPath = androidx.compose.ui.graphics.Path()
                val leftPts = brushSamples.mapIndexed { i, pt ->
                    val hw = brushHalfWidths.getOrElse(i) { vm.nibWidth * 0.5 }
                    fontToScreen(Vec2(pt.x + nx * hw, pt.y + ny * hw))
                }
                val rightPts = brushSamples.mapIndexed { i, pt ->
                    val hw = brushHalfWidths.getOrElse(i) { vm.nibWidth * 0.5 }
                    fontToScreen(Vec2(pt.x - nx * hw, pt.y - ny * hw))
                }
                previewPath.moveTo(leftPts.first().x, leftPts.first().y)
                for (i in 1 until leftPts.size) previewPath.lineTo(leftPts[i].x, leftPts[i].y)
                for (i in rightPts.lastIndex downTo 0) previewPath.lineTo(rightPts[i].x, rightPts[i].y)
                previewPath.close()
                drawPath(previewPath, color = accentColor.copy(alpha = 0.55f))
            }

            // Canvas anchors (Builder #3: mark / mkmk / curs / Mark-to-Ligature)
            val glyphAnchors = project.neography.anchors[itemId].orEmpty()
            if (glyphAnchors.isNotEmpty()) {
                val baseAnchorColor = accentColor
                val markAnchorColor = Color(0xFF0EA5E9)
                val cursAnchorColor = Color(0xFFD97706)
                glyphAnchors.forEach { anc ->
                    val sp = fontToScreen(Vec2(anc.x, anc.y))
                    val c = when (anc.resolvedKind) {
                        "mark" -> markAnchorColor
                        "entry", "exit" -> cursAnchorColor
                        else -> baseAnchorColor
                    }
                    val r = 10f
                    val diamond = androidx.compose.ui.graphics.Path().apply {
                        moveTo(sp.x, sp.y - r)
                        lineTo(sp.x + r, sp.y)
                        lineTo(sp.x, sp.y + r)
                        lineTo(sp.x - r, sp.y)
                        close()
                    }
                    drawPath(diamond, color = if (anc.name.equals(activeAnchorName, true) && activeTool == DrawTool.ANCHOR) c else boardBg)
                    drawPath(diamond, color = c, style = Stroke(2.6f))
                    drawLine(c.copy(alpha = 0.6f), Offset(sp.x - r - 6f, sp.y), Offset(sp.x + r + 6f, sp.y), strokeWidth = 1.5f)
                    drawLine(c.copy(alpha = 0.6f), Offset(sp.x, sp.y - r - 6f), Offset(sp.x, sp.y + r + 6f), strokeWidth = 1.5f)
                }
            }

            // Hold-and-drag marquee selection box (Move & Nodes)
            val mStart = marqueeStartFont
            val mEnd = marqueeEndFont
            if (marqueeActive && mStart != null && mEnd != null) {
                val p1 = fontToScreen(mStart)
                val p2 = fontToScreen(mEnd)
                val tl = Offset(min(p1.x, p2.x), min(p1.y, p2.y))
                val sz = Size(max(2f, kotlin.math.abs(p2.x - p1.x)), max(2f, kotlin.math.abs(p2.y - p1.y)))
                drawRect(color = accentColor.copy(alpha = 0.14f), topLeft = tl, size = sz)
                drawRect(
                    color = accentColor,
                    topLeft = tl,
                    size = sz,
                    style = Stroke(width = 2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f)))
                )
            }
        }

        // -------------------------------------------------------------------
        // Floating Touch Magnifier Loupe + Live Coordinate HUD
        // -------------------------------------------------------------------
        val loupePos = dragLoupeScreenPos
        val loupeFont = dragLoupeFontPos
        if (loupePos != null && loupeFont != null) {
            val loupeSizePx = (88f * densityPx).roundToInt()
            val padPx = (8f * densityPx).roundToInt()
            val lLeft = (loupePos.x - loupeSizePx * 0.5f).roundToInt()
                .coerceIn(padPx, (canvasSize.width - loupeSizePx - padPx).coerceAtLeast(padPx))
            val lTop = (loupePos.y - loupeSizePx - 44f * densityPx).roundToInt()
                .coerceAtLeast(((if (isLandscape) 8f else 68f) * densityPx).roundToInt())
            Column(
                modifier = Modifier.offset { IntOffset(lLeft, lTop) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    shadowElevation = 8.dp,
                    color = boardBg,
                    modifier = Modifier.size(88.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val magZoom = zoom * 2.1f
                        val lResolved = ShapeResolver.resolvePaths(glyph, project)
                        val lOpen = lResolved.any { !it.isClosed }
                        withTransform({
                            translate(
                                size.width * 0.5f - (loupeFont.x * magZoom).toFloat(),
                                size.height * 0.5f + (loupeFont.y * magZoom).toFloat()
                            )
                            scale(magZoom, -magZoom, Offset.Zero)
                        }) {
                            if (!lOpen) {
                                val cached = vm.pathCache.get(glyph.id, vm.revision, glyph, project)
                                drawPath(cached.path, color = inkColor.copy(alpha = 0.85f))
                            } else {
                                lResolved.forEach { rp ->
                                    val sp = GlyphPathCache.buildSinglePath(rp)
                                    if (rp.isClosed) {
                                        drawPath(sp, color = inkColor.copy(alpha = 0.85f))
                                    } else {
                                        drawPath(sp, color = inkColor.copy(alpha = 0.9f), style = Stroke(width = 3.0f / magZoom, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                    }
                                }
                            }
                        }
                        drawLine(accentColor.copy(alpha = 0.5f), Offset(size.width * 0.5f, 0f), Offset(size.width * 0.5f, size.height), 1.4f)
                        drawLine(accentColor.copy(alpha = 0.5f), Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 1.4f)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
                    shadowElevation = 4.dp
                ) {
                    val tag = dragLoupeKind?.name ?: "P"
                    Text(
                        text = "$tag  ${formatCoord(loupeFont.x)}, ${formatCoord(loupeFont.y)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
        }
    }

    val moreMenuDropdown: @Composable () -> Unit = {
        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
            DropdownMenuItem(
                leadingIcon = { Icon(StudioIcons.Component, contentDescription = null) },
                text = { Text("Insert / Link glyph") },
                onClick = {
                    showMoreMenu = false
                    showInsertSheet = true
                }
            )
            if (vm.shapeClipboard.isNotEmpty()) {
                DropdownMenuItem(
                    leadingIcon = { Icon(StudioIcons.Paste, contentDescription = null) },
                    text = { Text("Paste") },
                    onClick = {
                        showMoreMenu = false
                        commitActiveTransformPanels()
                        val range = vm.pasteClipboardInto(itemId)
                        if (range != null) {
                            activeTool = DrawTool.SELECT
                            selectedShapeIndices = range.toSet()
                            selectedShapeIdx = range.last
                        }
                    }
                )
            }
            DropdownMenuItem(
                leadingIcon = { Icon(StudioIcons.DarkBoard, contentDescription = null) },
                text = { Text("Canvas: Auto") },
                onClick = {
                    showMoreMenu = false
                    vm.updateProject { it.copy(neography = it.neography.copy(canvasTheme = "auto")) }
                }
            )
            DropdownMenuItem(
                leadingIcon = { Icon(StudioIcons.DarkBoard, contentDescription = null) },
                text = { Text(if (isDarkBoard) "Canvas: Light" else "Canvas: Dark") },
                onClick = {
                    showMoreMenu = false
                    vm.updateProject {
                        it.copy(neography = it.neography.copy(canvasTheme = if (isDarkBoard) "light" else "dark"))
                    }
                }
            )
            if (baseCodePoint != null && baseCodePoint > 0) {
                DropdownMenuItem(
                    leadingIcon = { Icon(StudioIcons.Forms, contentDescription = null) },
                    text = { Text(if (showFormsStrip) "Hide forms" else "Forms") },
                    onClick = {
                        showMoreMenu = false
                        showFormsToggle = !showFormsToggle
                    }
                )
            }
            DropdownMenuItem(
                leadingIcon = { Icon(StudioIcons.Help, contentDescription = null) },
                text = { Text("Guide") },
                onClick = {
                    showMoreMenu = false
                    vm.openTutorial(1)
                }
            )
        }
    }

    val topDrawerOverlays: @Composable () -> Unit = {
        TutorialTipBanner(
            text = TutorialTips.DRAW,
            visible = vm.isTipVisible("draw"),
            onDismiss = { vm.dismissTip("draw") },
            onOpenGuide = { vm.openTutorial(1) }
        )

        // Floating in-context preset strip
        AnimatedVisibility(visible = showContextBar, enter = fadeIn(), exit = fadeOut()) {
            val presets = listOf("Off" to "", "nn[x]nn" to "nn[x]nn", "HH[x]HH" to "HH[x]HH", "oo[x]oo" to "oo[x]oo")
            val isCustomActive = contextPattern.isNotBlank() && presets.none { it.second == contextPattern }
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                shadowElevation = 3.dp
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presets.forEach { (label, pat) ->
                        val active = if (pat.isEmpty()) contextPattern.isBlank() else contextPattern == pat
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    contextPattern = pat
                                    if (pat.isEmpty()) {
                                        neighborHitRects.clear()
                                        lastNeighborTapId = null
                                    }
                                }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isCustomActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { showCustomContextDialog = true }
                    ) {
                        Text(
                            text = if (isCustomActive) contextPattern.take(14) else "Custom",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isCustomActive) FontWeight.Bold else FontWeight.Medium,
                            color = if (isCustomActive) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Collapsible Glyph Filmstrip (all project glyphs — no 48-glyph cap!)
        AnimatedVisibility(visible = showFilmstrip, enter = fadeIn(), exit = fadeOut()) {
            val neighborIds = remember(vm.revision) {
                project.glyphs.values
                    .sortedBy { it.codePoint ?: Int.MAX_VALUE }
                    .map { it.id }
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 4.dp
            ) {
                LazyRow(
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(neighborIds, key = { it }) { id ->
                        val g = project.glyphs[id] ?: return@items
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (id == itemId) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier
                                .size(if (isCompactLandscape) 42.dp else 50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showFilmstrip = false
                                    if (id != itemId) openSiblingGlyph(id)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(4.dp)) {
                                if (g.shapes.isNotEmpty()) {
                                    GlyphThumbnail(
                                        glyph = g,
                                        revision = vm.revision,
                                        pathCache = vm.pathCache,
                                        upm = font.upm,
                                        ascent = font.ascent,
                                        descent = font.descent,
                                        project = project,
                                        modifier = Modifier.size(if (isCompactLandscape) 28.dp else 34.dp)
                                    )
                                } else {
                                    Text(
                                        text = g.displayChar.ifEmpty { "◇" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Positional Form Switcher (only shown when relevant or toggled)
        AnimatedVisibility(visible = showFormsStrip, enter = fadeIn(), exit = fadeOut()) {
            val bcp = baseCodePoint ?: return@AnimatedVisibility
            val options = listOf("Base", "Isol", "Init", "Medi", "Fina")
            val curIdx = when (posTag) {
                "isol" -> 1
                "init" -> 2
                "medi" -> 3
                "fina" -> 4
                else -> 0
            }
            StudioSegmentedGroup(
                options = options,
                selectedIndex = curIdx,
                onSelect = { idx ->
                    commitActiveTransformPanels()
                    when (idx) {
                        0 -> {
                            val gId = canonicalGlyphId(bcp)
                            if (gId != itemId) openSiblingGlyph(gId)
                        }
                        1 -> vm.openOrCreatePositionalForm(bcp, "isolated")
                        2 -> vm.openOrCreatePositionalForm(bcp, "initial")
                        3 -> vm.openOrCreatePositionalForm(bcp, "medial")
                        4 -> vm.openOrCreatePositionalForm(bcp, "final")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    val contextualBottomOverlays: @Composable () -> Unit = {
            // Contextual Node Actions + Precision Readout/Nudge Pad
            val selNode = selectedNode
            val validMultiNodes = selectedNodes.filter { (sIdx, pIdx) ->
                val p = glyph.shapes.getOrNull(sIdx) as? PathData
                p != null && p.visible && !p.locked && pIdx in p.pathPoints.indices
            }
            if (activeTool == DrawTool.NODE && showCornerRoundPanel) {
                CornerRoundPanel(
                    cornerCount = cornerRoundNodeIndices.size,
                    spec = cornerRoundSpec,
                    onSpecChange = { previewCornerRound(it) },
                    onCancel = { cancelCornerRound() },
                    onApply = { applyCornerRound() }
                )
            } else if (selNode != null && activeTool == DrawTool.NODE && validMultiNodes.size > 1) {
                val multiNodePoints = validMultiNodes.mapNotNull { (sIdx, pIdx) ->
                    (glyph.shapes.getOrNull(sIdx) as? PathData)?.pathPoints?.getOrNull(pIdx)?.p?.coord
                }
                val multiCornerShape = validMultiNodes.map { it.first }.distinct().singleOrNull()
                val multiCornerIndices = if (multiCornerShape != null) {
                    val p = glyph.shapes.getOrNull(multiCornerShape) as? PathData
                    if (p != null && p.visible && !p.locked && p.pathPoints.size >= 3) {
                        validMultiNodes.map { it.second }.filter { idx ->
                            val pt = p.pathPoints.getOrNull(idx)
                            pt != null && pt.type == "corner" && (p.isClosed || idx in 1 until p.pathPoints.lastIndex)
                        }.toSet()
                    } else emptySet()
                } else emptySet()
                val mnMinX = multiNodePoints.minOfOrNull { it.x }
                val mnMinY = multiNodePoints.minOfOrNull { it.y }
                fun shiftMultiNodes(dx: Double, dy: Double) {
                    val shapes = glyph.shapes.toMutableList()
                    validMultiNodes.groupBy { it.first }.forEach { (sIdx, pairs) ->
                        val p = shapes.getOrNull(sIdx) as? PathData ?: return@forEach
                        val pts = p.pathPoints.toMutableList()
                        pairs.forEach { (_, pIdx) ->
                            val pt = pts.getOrNull(pIdx) ?: return@forEach
                            pts[pIdx] = ShapeOps.moveControlPoint(pt, ControlKind.P, Vec2(pt.p.coord.x + dx, pt.p.coord.y + dy))
                        }
                        shapes[sIdx] = p.copy(pathPoints = pts)
                    }
                    vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                AnimatedVisibility(visible = showCoordPad, enter = fadeIn(), exit = fadeOut()) {
                    ShapePrecisionPad(
                        boundsText = "${validMultiNodes.size} nodes",
                        currentX = mnMinX,
                        currentY = mnMinY,
                        onMoveTo = if (mnMinX != null && mnMinY != null) {
                            { tx, ty -> shiftMultiNodes(tx - mnMinX, ty - mnMinY) }
                        } else null,
                        step = nudgeStep,
                        onStepChange = { nudgeStep = it },
                        onNudge = { dx, dy -> shiftMultiNodes(dx, dy) },
                        onClose = { showCoordPad = false }
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (showCoordPad) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { showCoordPad = !showCoordPad }
                        ) {
                            Text(
                                text = "${validMultiNodes.size} nodes",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (showCoordPad) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        listOf(
                            Triple("corner", StudioIcons.NodeCorner, "Corner"),
                            Triple("flat", StudioIcons.NodeSmooth, "Smooth"),
                            Triple("symmetric", StudioIcons.NodeSymmetric, "Symmetric")
                        ).forEach { (type, icon, desc) ->
                            Surface(
                                shape = CircleShape,
                                color = Color.Transparent,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val latest = vm.currentProject?.getItem(itemId) ?: glyph
                                        val shapes = latest.shapes.toMutableList()
                                        validMultiNodes.groupBy { it.first }.forEach { (sIdx, pairs) ->
                                            val p = shapes.getOrNull(sIdx) as? PathData ?: return@forEach
                                            val pts = p.pathPoints.toMutableList()
                                            pairs.forEach { (_, pIdx) ->
                                                val pt = pts.getOrNull(pIdx) ?: return@forEach
                                                pts[pIdx] = ShapeOps.setPointType(pt, type)
                                            }
                                            shapes[sIdx] = p.copy(pathPoints = pts)
                                        }
                                        vm.commitGlyphChange(itemId, latest.copy(shapes = shapes))
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = desc,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
                        if (multiCornerShape != null && multiCornerIndices.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { openCornerRoundFor(multiCornerShape, multiCornerIndices) }
                            ) {
                                Text(
                                    text = "Round",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                cleanupSelectedOnly = true
                                showCleanupDialog = true
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(StudioIcons.Cleanup, contentDescription = "Clean up path", modifier = Modifier.size(20.dp))
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f))
                        )
                        IconButton(
                            onClick = {
                                val latest = vm.currentProject?.getItem(itemId) ?: glyph
                                val shapes = latest.shapes.toMutableList()
                                var changed = false
                                validMultiNodes.groupBy { it.first }.forEach { (sIdx, pairs) ->
                                    val p = shapes.getOrNull(sIdx) as? PathData ?: return@forEach
                                    val idxs = pairs.map { it.second }.sortedDescending()
                                    val pts = p.pathPoints.toMutableList()
                                    for (i in idxs) {
                                        if (pts.size > 2 && i in pts.indices) {
                                            pts.removeAt(i)
                                            changed = true
                                        }
                                    }
                                    shapes[sIdx] = p.copy(pathPoints = pts)
                                }
                                if (changed) {
                                    selectedNode = null
                                    selectedNodes = emptySet()
                                    showCoordPad = false
                                    vm.commitGlyphChange(itemId, latest.copy(shapes = shapes))
                                }
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete selected nodes", modifier = Modifier.size(21.dp))
                        }
                    }
                }
            } else if (selNode != null && activeTool == DrawTool.NODE) {
                val path = glyph.shapes.getOrNull(selNode.shapeIndex) as? PathData
                val pt = path?.pathPoints?.getOrNull(selNode.pointIndex)
                if (path != null && pt != null) {
                    val activeCoord = when (selNode.kind) {
                        ControlKind.P -> pt.p.coord
                        ControlKind.H1 -> pt.h1.coord
                        ControlKind.H2 -> pt.h2.coord
                    }
                    AnimatedVisibility(visible = showCoordPad, enter = fadeIn(), exit = fadeOut()) {
                        NodePrecisionPad(
                            path = path,
                            pointIndex = selNode.pointIndex,
                            kind = selNode.kind,
                            step = nudgeStep,
                            onStepChange = { nudgeStep = it },
                            onSelectPoint = { nextIdx, nextKind ->
                                selectedNode = ControlPointHit(selNode.shapeIndex, nextIdx, nextKind, 0.0)
                                selectedNodes = setOf(selNode.shapeIndex to nextIdx)
                            },
                            onToggleHandle = { handleKind ->
                                val pts = path.pathPoints.toMutableList()
                                val updatedPt = when (handleKind) {
                                    ControlKind.H1 -> pt.copy(
                                        h1 = pt.h1.copy(
                                            coord = if (!pt.h1.use && pt.h1.coord == pt.p.coord) CoordData(pt.p.coord.x - 60.0, pt.p.coord.y) else pt.h1.coord,
                                            use = !pt.h1.use
                                        )
                                    )
                                    ControlKind.H2 -> pt.copy(
                                        h2 = pt.h2.copy(
                                            coord = if (!pt.h2.use && pt.h2.coord == pt.p.coord) CoordData(pt.p.coord.x + 60.0, pt.p.coord.y) else pt.h2.coord,
                                            use = !pt.h2.use
                                        )
                                    )
                                    else -> pt
                                }
                                pts[selNode.pointIndex] = updatedPt
                                val shapes = glyph.shapes.toMutableList()
                                shapes[selNode.shapeIndex] = path.copy(pathPoints = pts)
                                vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                            },
                            onMoveTo = { newVec ->
                                val pts = path.pathPoints.toMutableList()
                                pts[selNode.pointIndex] = ShapeOps.moveControlPoint(pt, selNode.kind, newVec)
                                val shapes = glyph.shapes.toMutableList()
                                shapes[selNode.shapeIndex] = path.copy(pathPoints = pts)
                                vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onClose = { showCoordPad = false }
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (showCoordPad) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showCoordPad = !showCoordPad }
                            ) {
                                Text(
                                    text = "${selNode.kind.name} ${formatCoord(activeCoord.x)},${formatCoord(activeCoord.y)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (showCoordPad) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                            listOf(
                                Triple("corner", StudioIcons.NodeCorner, "Corner"),
                                Triple("flat", StudioIcons.NodeSmooth, "Smooth"),
                                Triple("symmetric", StudioIcons.NodeSymmetric, "Symmetric")
                            ).forEach { (type, icon, desc) ->
                                val active = pt.type == type
                                Surface(
                                    shape = CircleShape,
                                    color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val pts = path.pathPoints.toMutableList()
                                            pts[selNode.pointIndex] = ShapeOps.setPointType(pt, type)
                                            val shapes = glyph.shapes.toMutableList()
                                            shapes[selNode.shapeIndex] = path.copy(pathPoints = pts)
                                            vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = desc,
                                            tint = if (active) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                            val canRoundSingle = pt.type == "corner" &&
                                path.pathPoints.size >= 3 &&
                                (path.isClosed || selNode.pointIndex in 1 until path.pathPoints.lastIndex)
                            if (canRoundSingle) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { openCornerRoundFor(selNode.shapeIndex, setOf(selNode.pointIndex)) }
                                ) {
                                    Text(
                                        text = "Round",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    cleanupSelectedOnly = true
                                    showCleanupDialog = true
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(StudioIcons.Cleanup, contentDescription = "Clean up path", modifier = Modifier.size(20.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f))
                            )
                            IconButton(
                                onClick = {
                                    if (path.pathPoints.size > 2) {
                                        val pts = path.pathPoints.toMutableList().apply { removeAt(selNode.pointIndex) }
                                        val shapes = glyph.shapes.toMutableList()
                                        shapes[selNode.shapeIndex] = path.copy(pathPoints = pts)
                                        selectedNode = null
                                        selectedNodes = emptySet()
                                        showCoordPad = false
                                        vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                                    }
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete node", modifier = Modifier.size(21.dp))
                            }
                        }
                    }
                }
            } else if (activeTool == DrawTool.SELECT) {
                val activeIndices = selectedShapeIndices.filter { it in glyph.shapes.indices }.sorted()
                val selShapes = activeIndices.map { glyph.shapes[it] }
                val combinedBounds = remember(vm.revision, activeIndices) {
                    if (selShapes.isEmpty()) null
                    else BezierMath.pathsBounds(
                        selShapes.flatMap { sh ->
                            when (sh) {
                                is PathData -> listOf(sh)
                                is ComponentInstanceData -> ShapeResolver.resolveComponentInstance(sh, project)
                            }
                        }
                    )
                }
                if (activeIndices.isNotEmpty()) {
                    AnimatedVisibility(
                        visible = showResizePanel,
                        enter = slideInVertically { it / 2 } + fadeIn(),
                        exit = slideOutVertically { it / 2 } + fadeOut()
                    ) {
                        val hasLinked = resizeTargetIndices.any { resizeSnapshot?.shapes?.getOrNull(it) is ComponentInstanceData }
                        ResizePanel(
                            title = if (hasLinked && resizeTargetIndices.size == 1) "Resize component" else "Resize",
                            isLinkedComponent = hasLinked,
                            spec = resizeSpec,
                            onSpecChange = { previewResize(it) },
                            onReset = { previewResize(ResizeSpec(anchor = resizeSpec.anchor)) },
                            onCancel = { cancelResize() },
                            onApply = { applyResize() }
                        )
                    }
                    AnimatedVisibility(
                        visible = showRotatePanel,
                        enter = slideInVertically { it / 2 } + fadeIn(),
                        exit = slideOutVertically { it / 2 } + fadeOut()
                    ) {
                        val hasLinked = rotateTargetIndices.any { rotateSnapshot?.shapes?.getOrNull(it) is ComponentInstanceData }
                        RotatePanel(
                            title = if (hasLinked && rotateTargetIndices.size == 1) "Rotate component" else "Rotate",
                            isLinkedComponent = hasLinked,
                            spec = rotateSpec,
                            onSpecChange = { previewRotate(it) },
                            onReset = { previewRotate(RotateSpec(angleDeg = 0.0, anchor = rotateSpec.anchor)) },
                            onCancel = { cancelRotate() },
                            onApply = { applyRotate() }
                        )
                    }
                    AnimatedVisibility(
                        visible = showExpandPanel,
                        enter = slideInVertically { it / 2 } + fadeIn(),
                        exit = slideOutVertically { it / 2 } + fadeOut()
                    ) {
                        ExpandStrokePanel(
                            spec = expandSpec,
                            onSpecChange = { previewExpand(it) },
                            onReset = { previewExpand(ExpandStrokeSpec()) },
                            onCancel = { cancelExpand() },
                            onApply = { applyExpand() }
                        )
                    }
                    AnimatedVisibility(
                        visible = showBooleanBar && activeIndices.size >= 2,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        BooleanPopoverRow(
                            onApply = { mode -> applyBoolean(mode) },
                            onDismiss = { showBooleanBar = false }
                        )
                    }
                    AnimatedVisibility(
                        visible = showAlignBar && activeIndices.size >= 2,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        AlignBarRow(
                            onAlign = { mode -> applyAlign(mode) },
                            onDismiss = { showAlignBar = false },
                            canDistribute = activeIndices.size >= 3
                        )
                    }
                    AnimatedVisibility(
                        visible = showCoordPad && !showResizePanel && !showRotatePanel && !showExpandPanel && !showBooleanBar && !showAlignBar,
                        enter = slideInVertically { it / 2 } + fadeIn(),
                        exit = slideOutVertically { it / 2 } + fadeOut()
                    ) {
                        fun shiftShapes(dx: Double, dy: Double) {
                            val shapes = glyph.shapes.toMutableList()
                            activeIndices.forEach { i ->
                                when (val sh = shapes[i]) {
                                    is PathData -> if (!sh.locked) shapes[i] = ShapeOps.translate(sh, dx, dy)
                                    is ComponentInstanceData -> shapes[i] = sh.copy(translateX = sh.translateX + dx, translateY = sh.translateY + dy)
                                }
                            }
                            vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        ShapePrecisionPad(
                            boundsText = if (combinedBounds != null) {
                                "${activeIndices.size} sel · ${formatCoord(combinedBounds.width)}×${formatCoord(combinedBounds.height)}"
                            } else "${activeIndices.size} selected",
                            currentX = combinedBounds?.minX,
                            currentY = combinedBounds?.minY,
                            onMoveTo = combinedBounds?.let { b ->
                                { tx, ty -> shiftShapes(tx - b.minX, ty - b.minY) }
                            },
                            step = nudgeStep,
                            onStepChange = { nudgeStep = it },
                            onNudge = { dx, dy -> shiftShapes(dx, dy) },
                            onClose = { showCoordPad = false }
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                    tonalElevation = 6.dp
                ) {
                    LazyRow(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (activeIndices.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (multiSelectMode) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { multiSelectMode = !multiSelectMode }
                                ) {
                                    Text(
                                        "Multi",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (multiSelectMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            if (glyph.shapes.isNotEmpty()) {
                                item {
                                    IconButton(
                                        onClick = {
                                            val selectable = glyph.shapes.indices.filter { i ->
                                                val sh = glyph.shapes[i]
                                                sh is ComponentInstanceData || (sh is PathData && sh.visible && !sh.locked)
                                            }.toSet()
                                            selectedShapeIndices = selectable
                                            selectedShapeIdx = selectable.maxOrNull()
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(StudioIcons.SelectAll, contentDescription = "Select all", modifier = Modifier.size(21.dp))
                                    }
                                }
                            }
                            item {
                                IconButton(
                                    onClick = { showInsertSheet = true },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(StudioIcons.Component, contentDescription = "Insert or copy from glyph", modifier = Modifier.size(21.dp))
                                }
                            }
                            if (vm.shapeClipboard.isNotEmpty()) {
                                item {
                                    IconButton(
                                        onClick = {
                                            val range = vm.pasteClipboardInto(itemId)
                                            if (range != null) {
                                                selectedShapeIndices = range.toSet()
                                                selectedShapeIdx = range.last
                                            }
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(StudioIcons.Paste, contentDescription = "Paste shapes", modifier = Modifier.size(21.dp))
                                    }
                                }
                            }
                        } else {
                            if (combinedBounds != null) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (showCoordPad) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { showCoordPad = !showCoordPad }
                                    ) {
                                        Text(
                                            text = "${formatCoord(combinedBounds.minX)},${formatCoord(combinedBounds.minY)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (showCoordPad) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                            item {
                                IconButton(
                                    onClick = {
                                        vm.copyShapesToClipboard(itemId, selShapes)
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(StudioIcons.Copy, contentDescription = "Copy", modifier = Modifier.size(21.dp)) }
                            }
                            if (vm.shapeClipboard.isNotEmpty()) {
                                item {
                                    IconButton(
                                        onClick = {
                                            val range = vm.pasteClipboardInto(itemId)
                                            if (range != null) {
                                                selectedShapeIndices = range.toSet()
                                                selectedShapeIdx = range.last
                                            }
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) { Icon(StudioIcons.Paste, contentDescription = "Paste", modifier = Modifier.size(21.dp)) }
                                }
                            }
                            item {
                                IconButton(
                                    onClick = {
                                        commitActiveTransformPanels()
                                        showBooleanBar = false
                                        showAlignBar = false
                                        val latest = vm.currentProject?.getItem(itemId) ?: glyph
                                        val shapes = latest.shapes.toMutableList()
                                        activeIndices.forEach { i ->
                                            when (val sh = shapes.getOrNull(i)) {
                                                is PathData -> if (sh.visible && !sh.locked) shapes[i] = ShapeOps.flipHorizontal(sh)
                                                is ComponentInstanceData -> shapes[i] = sh.copy(isFlippedEW = !sh.isFlippedEW)
                                                null -> Unit
                                            }
                                        }
                                        vm.commitGlyphChange(itemId, latest.copy(shapes = shapes))
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(StudioIcons.FlipH, contentDescription = "Flip horizontal", modifier = Modifier.size(21.dp)) }
                            }
                            item {
                                IconButton(
                                    onClick = {
                                        commitActiveTransformPanels()
                                        showBooleanBar = false
                                        showAlignBar = false
                                        val latest = vm.currentProject?.getItem(itemId) ?: glyph
                                        val shapes = latest.shapes.toMutableList()
                                        activeIndices.forEach { i ->
                                            when (val sh = shapes.getOrNull(i)) {
                                                is PathData -> if (sh.visible && !sh.locked) shapes[i] = ShapeOps.flipVertical(sh)
                                                is ComponentInstanceData -> shapes[i] = sh.copy(isFlippedNS = !sh.isFlippedNS)
                                                null -> Unit
                                            }
                                        }
                                        vm.commitGlyphChange(itemId, latest.copy(shapes = shapes))
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(StudioIcons.FlipV, contentDescription = "Flip vertical", modifier = Modifier.size(21.dp)) }
                            }
                            item {
                                val dirs = activeIndices.mapNotNull { i ->
                                    (glyph.shapes.getOrNull(i) as? PathData)?.let(ShapeOps::pathWindingDirection)
                                }.filter { it != 0 }.distinct()
                                val singleCompRev = if (activeIndices.size == 1) {
                                    (glyph.shapes.getOrNull(activeIndices.first()) as? ComponentInstanceData)?.reverseWinding
                                } else null
                                val dirLabel = when {
                                    dirs.size == 1 && dirs[0] > 0 -> "CCW"
                                    dirs.size == 1 && dirs[0] < 0 -> "CW"
                                    singleCompRev == true -> "REV"
                                    else -> null
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (dirs.size == 1 && dirs[0] < 0) MaterialTheme.colorScheme.tertiaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            commitActiveTransformPanels()
                                            showBooleanBar = false
                                            showAlignBar = false
                                            val latest = vm.currentProject?.getItem(itemId) ?: glyph
                                            val shapes = latest.shapes.toMutableList()
                                            activeIndices.forEach { i ->
                                                when (val sh = shapes.getOrNull(i)) {
                                                    is PathData -> if (!sh.locked) shapes[i] = ShapeOps.reverseWinding(sh)
                                                    is ComponentInstanceData -> shapes[i] = sh.copy(reverseWinding = !sh.reverseWinding)
                                                    null -> Unit
                                                }
                                            }
                                            vm.commitGlyphChange(itemId, latest.copy(shapes = shapes))
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            StudioIcons.ReverseWinding,
                                            contentDescription = "Flip path direction",
                                            tint = if (dirs.size == 1 && dirs[0] < 0) MaterialTheme.colorScheme.onTertiaryContainer
                                            else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        if (dirLabel != null) {
                                            Text(
                                                text = dirLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (dirs.size == 1 && dirs[0] < 0) MaterialTheme.colorScheme.onTertiaryContainer
                                                else MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                            item {
                                Surface(
                                    shape = CircleShape,
                                    color = if (showRotatePanel) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (showRotatePanel) cancelRotate()
                                            else openRotateFor(activeIndices.toSet())
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            StudioIcons.RotateCW,
                                            contentDescription = "Rotate",
                                            tint = if (showRotatePanel) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                            item {
                                Surface(
                                    shape = CircleShape,
                                    color = if (showResizePanel) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (showResizePanel) cancelResize()
                                            else openResizeFor(activeIndices.toSet())
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            StudioIcons.Resize,
                                            contentDescription = "Resize",
                                            tint = if (showResizePanel) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                            if (activeIndices.size >= 2) {
                                item {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (showBooleanBar) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                val next = !showBooleanBar
                                                if (next) {
                                                    commitActiveTransformPanels()
                                                    showAlignBar = false
                                                    showCoordPad = false
                                                }
                                                showBooleanBar = next
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                StudioIcons.BooleanUnion,
                                                contentDescription = "Boolean ops",
                                                tint = if (showBooleanBar) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                }
                                item {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (showAlignBar) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                val next = !showAlignBar
                                                if (next) {
                                                    commitActiveTransformPanels()
                                                    showBooleanBar = false
                                                    showCoordPad = false
                                                }
                                                showAlignBar = next
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                StudioIcons.AlignLeft,
                                                contentDescription = "Align and distribute",
                                                tint = if (showAlignBar) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            val canJoinTwoOpen = activeIndices.size == 2 && activeIndices.all { idx ->
                                val sh = glyph.shapes.getOrNull(idx)
                                sh is PathData && sh.visible && !sh.locked && !sh.isClosed
                            }
                            if (canJoinTwoOpen) {
                                item {
                                    IconButton(
                                        onClick = { joinSelectedOpenPaths() },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(StudioIcons.JoinPaths, contentDescription = "Join open paths", modifier = Modifier.size(21.dp))
                                    }
                                }
                            }
                            val hasSelectedEditablePath = activeIndices.any { idx ->
                                val sh = glyph.shapes.getOrNull(idx)
                                sh is PathData && sh.visible && !sh.locked && sh.pathPoints.size >= 2
                            }
                            if (hasSelectedEditablePath) {
                                item {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (showExpandPanel) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (showExpandPanel) cancelExpand()
                                                else openExpandFor(activeIndices.toSet())
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                StudioIcons.ExpandStroke,
                                                contentDescription = "Expand stroke",
                                                tint = if (showExpandPanel) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                }
                                item {
                                    IconButton(
                                        onClick = {
                                            cleanupSelectedOnly = true
                                            showCleanupDialog = true
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(StudioIcons.Cleanup, contentDescription = "Clean up selected paths", modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                            item {
                                IconButton(
                                    onClick = {
                                        commitActiveTransformPanels()
                                        showBooleanBar = false
                                        showAlignBar = false
                                        val latest = vm.currentProject?.getItem(itemId) ?: glyph
                                        val validSel = activeIndices.mapNotNull { latest.shapes.getOrNull(it) }
                                        val dups = validSel.map { sh ->
                                            when (sh) {
                                                is PathData -> ShapeOps.translate(sh, 36.0, 36.0).copy(name = "${sh.name} copy")
                                                is ComponentInstanceData -> sh.copy(translateX = sh.translateX + 36.0, translateY = sh.translateY + 36.0)
                                            }
                                        }
                                        val start = latest.shapes.size
                                        vm.commitGlyphChange(itemId, latest.copy(shapes = latest.shapes + dups))
                                        selectedShapeIndices = (start until start + dups.size).toSet()
                                        selectedShapeIdx = start + dups.size - 1
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(StudioIcons.Duplicate, contentDescription = "Duplicate", modifier = Modifier.size(21.dp)) }
                            }
                            item {
                                IconButton(
                                    onClick = { showMakeComponentDialog = true },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(StudioIcons.Component, contentDescription = "Make component", modifier = Modifier.size(21.dp)) }
                            }
                            item {
                                IconButton(
                                    onClick = {
                                        commitActiveTransformPanels()
                                        showBooleanBar = false
                                        showAlignBar = false
                                        val latest = vm.currentProject?.getItem(itemId) ?: glyph
                                        val toDelete = activeIndices.filter { i ->
                                            val sh = latest.shapes.getOrNull(i)
                                            sh is ComponentInstanceData || (sh is PathData && !sh.locked)
                                        }.toSet()
                                        if (toDelete.isEmpty()) return@IconButton
                                        val next = latest.shapes.filterIndexed { i, _ -> i !in toDelete }
                                        selectedShapeIdx = null
                                        selectedShapeIndices = emptySet()
                                        selectedNode = null
                                        selectedNodes = emptySet()
                                        showCoordPad = false
                                        vm.commitGlyphChange(itemId, latest.copy(shapes = next))
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(Icons.Default.Delete, contentDescription = "Delete selected", modifier = Modifier.size(21.dp)) }
                            }
                        }
                    }
                }
            } else if (activeTool == DrawTool.PEN && penPoints.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (penPoints.size >= 2) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { commitPenPath(closed = true) }
                            ) {
                                Text(
                                    text = "Close",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { commitPenPath(closed = false) }
                            ) {
                                Text(
                                    text = "Open",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { if (penPoints.isNotEmpty()) penPoints.removeAt(penPoints.lastIndex) },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(StudioIcons.Undo, contentDescription = "Remove last point", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                penPoints.clear()
                                penPreviewNode = null
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Discard path", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            } else if (activeTool == DrawTool.RULER) {
                val rA = rulerStartFont
                val rB = rulerEndFont
                if (rA != null && rB != null) {
                    RulerHudPill(a = rA, b = rB)
                }
            } else if (activeTool == DrawTool.ANCHOR) {
                val anchorNames = listOf("top", "bottom", "_top", "_bottom", "entry", "exit")
                val existing = project.neography.anchors[itemId].orEmpty()
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    shadowElevation = 4.dp
                ) {
                    LazyRow(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(anchorNames.size) { idx ->
                            val nm = anchorNames[idx]
                            val sel = activeAnchorName == nm
                            val present = existing.any { it.name.equals(nm, true) }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = when {
                                    sel -> MaterialTheme.colorScheme.primary
                                    present -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { activeAnchorName = nm }
                            ) {
                                Text(
                                    text = if (present) "$nm •" else nm,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (existing.any { it.name.equals(activeAnchorName, true) }) {
                            item {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable {
                                        vm.removeAnchor(itemId, activeAnchorName)
                                    }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Remove anchor",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeTool == DrawTool.BRUSH) {
                NibConfigControls(
                    width = vm.nibWidth,
                    angleDeg = vm.nibAngleDeg,
                    usePressure = vm.nibUsePressure,
                    expanded = showNibConfig,
                    onToggleExpanded = { showNibConfig = !showNibConfig },
                    onWidthChange = { vm.nibWidth = it },
                    onAngleChange = { vm.nibAngleDeg = it },
                    onPressureChange = { vm.nibUsePressure = it }
                )
            }

            // Brief fading tool-name label when switching tools
            AnimatedVisibility(visible = toolHintText != null, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.9f),
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = toolHintText.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(boardBg)
    ) {
        if (isLandscape) {
            val topBarHeight = if (isCompactLandscape) 42.dp else 48.dp
            val topIconBtnSize = if (isCompactLandscape) 34.dp else 40.dp
            val topIconSize = if (isCompactLandscape) 19.dp else 21.dp
            val railBtnSize = if (isCompactLandscape) 34.dp else 38.dp
            val railIconSize = if (isCompactLandscape) 18.dp else 21.dp
            val railFabSize = if (isCompactLandscape) 40.dp else 46.dp
            val (prevGlyphId, nextGlyphId) = navNeighbors

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                // Thin Landscape Studio Top Utility Strip
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    tonalElevation = 3.dp,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(topBarHeight)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { commitActiveTransformPanels(); vm.navigateBack() },
                            modifier = Modifier.size(topIconBtnSize)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                modifier = Modifier.size(topIconSize)
                            )
                        }
                        IconButton(
                            onClick = { prevGlyphId?.let(::openSiblingGlyph) },
                            enabled = prevGlyphId != null,
                            modifier = Modifier.size(if (isCompactLandscape) 30.dp else 34.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous glyph",
                                modifier = Modifier.size(topIconSize)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f))
                                .clickable { showFilmstrip = !showFilmstrip }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GlyphThumbnail(
                                glyph = glyph,
                                revision = vm.revision,
                                pathCache = vm.pathCache,
                                upm = font.upm,
                                ascent = font.ascent,
                                descent = font.descent,
                                project = project,
                                modifier = Modifier.size(if (isCompactLandscape) 20.dp else 24.dp)
                            )
                            Text(
                                text = glyph.hexLabel,
                                style = if (isCompactLandscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { nextGlyphId?.let(::openSiblingGlyph) },
                            enabled = nextGlyphId != null,
                            modifier = Modifier.size(if (isCompactLandscape) 30.dp else 34.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next glyph",
                                modifier = Modifier.size(topIconSize)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = { commitActiveTransformPanels(); vm.undoActiveGlyph(itemId) },
                            enabled = canUndo,
                            modifier = Modifier.size(topIconBtnSize)
                        ) {
                            Icon(StudioIcons.Undo, contentDescription = "Undo", modifier = Modifier.size(topIconSize))
                        }
                        IconButton(
                            onClick = { commitActiveTransformPanels(); vm.redoActiveGlyph(itemId) },
                            enabled = canRedo,
                            modifier = Modifier.size(topIconBtnSize)
                        ) {
                            Icon(StudioIcons.Redo, contentDescription = "Redo", modifier = Modifier.size(topIconSize))
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (showContextBar) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .size(topIconBtnSize)
                                .clip(CircleShape)
                                .clickable { showContextBar = !showContextBar }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    StudioIcons.ContextStrip,
                                    contentDescription = "Context strip",
                                    tint = if (showContextBar) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(topIconSize)
                                )
                            }
                        }
                        if (baseCodePoint != null && baseCodePoint > 0 && (hasPosVariants || isRtlOrJoining)) {
                            IconButton(
                                onClick = { showFormsToggle = !showFormsToggle },
                                modifier = Modifier.size(topIconBtnSize)
                            ) {
                                Icon(
                                    StudioIcons.Forms,
                                    contentDescription = "Positional forms",
                                    tint = if (showFormsStrip) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(topIconSize)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (showInspector) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .size(topIconBtnSize)
                                .clip(CircleShape)
                                .clickable { showInspector = !showInspector }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    StudioIcons.Tune,
                                    contentDescription = "Metrics, layers & guides",
                                    tint = if (showInspector) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(topIconSize)
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showMoreMenu = true },
                                modifier = Modifier.size(topIconBtnSize)
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More", modifier = Modifier.size(topIconSize))
                            }
                            moreMenuDropdown()
                        }
                    }
                }

                // 3-Pane Landscape Studio Body: [Left Rail] | [Central Canvas + Overlays] | [Right Docked Inspector]
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    // Slim Scrollable Left Tool Rail (zero clipping on 360dp-tall phones)
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(min = layoutInfo.railWidthDp.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f))
                            .padding(
                                horizontal = if (isCompactLandscape) 2.dp else 4.dp,
                                vertical = if (isCompactLandscape) 4.dp else 8.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                StudioVerticalFloatingDock(expanded = true, vibrant = false) {
                                    DrawTool.entries.forEach { tool ->
                                        val active = tool == activeTool
                                        Surface(
                                            shape = if (active) CircleShape else RoundedCornerShape(12.dp),
                                            color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            modifier = Modifier
                                                .size(railBtnSize)
                                                .clip(if (active) CircleShape else RoundedCornerShape(12.dp))
                                                .clickable { selectTool(tool) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = tool.icon,
                                                    contentDescription = tool.label,
                                                    tint = if (active) MaterialTheme.colorScheme.onPrimary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(railIconSize)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(if (isCompactLandscape) 4.dp else 6.dp))
                        FloatingActionButton(
                            onClick = ::performContextAction,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(railFabSize)
                        ) {
                            Icon(
                                imageVector = when (activeTool) {
                                    DrawTool.PEN -> Icons.Default.Check
                                    DrawTool.NODE -> Icons.Default.Add
                                    else -> StudioIcons.Tune
                                },
                                contentDescription = when (activeTool) {
                                    DrawTool.PEN -> "Finish path"
                                    DrawTool.NODE -> "Add node"
                                    else -> "Inspector"
                                },
                                modifier = Modifier.size(railIconSize)
                            )
                        }
                    }

                    // Central Unobstructed Canvas Pane (all floating overlays constrained strictly inside here!)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds()
                    ) {
                        draftingCanvas()

                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .widthIn(max = 640.dp)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            topDrawerOverlays()
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = if (isCompactLandscape) 6.dp else 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            contextualBottomOverlays()
                        }
                    }

                    // Landscape Docked Right Inspector Pane
                    AnimatedVisibility(
                        visible = showInspector,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.98f),
                            tonalElevation = 4.dp,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(layoutInfo.inspectorWidthDp.dp)
                        ) {
                            InspectorPanelContent(
                                vm = vm,
                                project = project,
                                glyph = glyph,
                                itemId = itemId,
                                inspectorTab = inspectorTab,
                                onTabChange = { inspectorTab = it },
                                selectedShapeIdx = selectedShapeIdx,
                                onSelectShape = {
                                    selectedShapeIdx = it
                                    selectedShapeIndices = if (it != null) setOf(it) else emptySet()
                                    selectedNode = null
                                    selectedNodes = emptySet()
                                },
                                onOpenResize = { idx -> openResizeFor(setOf(idx)) },
                                onOpenCleanup = {
                                    cleanupSelectedOnly = false
                                    showCleanupDialog = true
                                },
                                onClose = { showInspector = false },
                                isCompact = isCompactLandscape
                            )
                        }
                    }
                }
            }
        } else {
            // Portrait Full-Bleed Canvas + Floating Chrome
            draftingCanvas()

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { commitActiveTransformPanels(); vm.navigateBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .clickable { showFilmstrip = !showFilmstrip }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlyphThumbnail(
                                glyph = glyph,
                                revision = vm.revision,
                                pathCache = vm.pathCache,
                                upm = font.upm,
                                ascent = font.ascent,
                                descent = font.descent,
                                project = project,
                                modifier = Modifier.size(26.dp)
                            )
                            Text(
                                text = glyph.hexLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { commitActiveTransformPanels(); vm.undoActiveGlyph(itemId) },
                            enabled = canUndo
                        ) {
                            Icon(StudioIcons.Undo, contentDescription = "Undo")
                        }
                        IconButton(
                            onClick = { commitActiveTransformPanels(); vm.redoActiveGlyph(itemId) },
                            enabled = canRedo
                        ) {
                            Icon(StudioIcons.Redo, contentDescription = "Redo")
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (showContextBar) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { showContextBar = !showContextBar }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    StudioIcons.ContextStrip,
                                    contentDescription = "Context strip",
                                    tint = if (showContextBar) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        if (baseCodePoint != null && baseCodePoint > 0 && (hasPosVariants || isRtlOrJoining)) {
                            IconButton(onClick = { showFormsToggle = !showFormsToggle }) {
                                Icon(
                                    StudioIcons.Forms,
                                    contentDescription = "Positional forms",
                                    tint = if (showFormsStrip) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { showInspector = true }) {
                            Icon(StudioIcons.Tune, contentDescription = "Metrics, layers & guides")
                        }
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More")
                            }
                            moreMenuDropdown()
                        }
                    }
                }
                topDrawerOverlays()
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                contextualBottomOverlays()

                val compactWidth = layoutInfo.widthDp < 400
                val toolBtnSize = if (compactWidth) 36.dp else 40.dp
                val toolIconSize = if (compactWidth) 19.dp else 22.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compactWidth) 6.dp else 8.dp, Alignment.CenterHorizontally),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                ) {
                    StudioFloatingDock(
                        expanded = true,
                        vibrant = false,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            DrawTool.entries.forEach { tool ->
                                val active = tool == activeTool
                                val toolBg by animateColorAsState(
                                    if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    animationSpec = StudioMotion.colorSpring,
                                    label = "toolBg"
                                )
                                val toolFg by animateColorAsState(
                                    if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = StudioMotion.colorSpring,
                                    label = "toolFg"
                                )
                                Surface(
                                    shape = if (active) CircleShape else RoundedCornerShape(12.dp),
                                    color = toolBg,
                                    modifier = Modifier
                                        .size(toolBtnSize)
                                        .clip(if (active) CircleShape else RoundedCornerShape(12.dp))
                                        .clickable { selectTool(tool) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = tool.icon,
                                            contentDescription = tool.label,
                                            tint = toolFg,
                                            modifier = Modifier.size(toolIconSize)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    FloatingActionButton(
                        onClick = ::performContextAction,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = when (activeTool) {
                                DrawTool.PEN -> Icons.Default.Check
                                DrawTool.NODE -> Icons.Default.Add
                                else -> StudioIcons.Tune
                            },
                            contentDescription = when (activeTool) {
                                DrawTool.PEN -> "Finish path"
                                DrawTool.NODE -> "Add node"
                                else -> "Inspector"
                            }
                        )
                    }
                }
            }
        }
    }

    if (showInspector && !isLandscape) {
        ModalBottomSheet(onDismissRequest = { showInspector = false }) {
            InspectorPanelContent(
                vm = vm,
                project = project,
                glyph = glyph,
                itemId = itemId,
                inspectorTab = inspectorTab,
                onTabChange = { inspectorTab = it },
                selectedShapeIdx = selectedShapeIdx,
                onSelectShape = {
                    selectedShapeIdx = it
                    selectedShapeIndices = if (it != null) setOf(it) else emptySet()
                },
                onOpenResize = { idx ->
                    showInspector = false
                    openResizeFor(setOf(idx))
                },
                onOpenCleanup = {
                    showInspector = false
                    cleanupSelectedOnly = false
                    showCleanupDialog = true
                },
                onClose = null
            )
        }
    }

    if (showInsertSheet) {
        InsertFromGlyphSheet(
            targetItemId = itemId,
            project = project,
            revision = vm.revision,
            pathCache = vm.pathCache,
            onInsert = { srcId, asLinked, spec ->
                showInsertSheet = false
                commitActiveTransformPanels()
                val range = vm.insertFromItem(
                    targetItemId = itemId,
                    sourceItemId = srcId,
                    asLinkedComponent = asLinked,
                    scaleX = spec.scaleX,
                    scaleY = spec.scaleY,
                    scaleAnchor = spec.anchor,
                    keepStrokeWidth = spec.keepStrokeWidth
                )
                if (range != null) {
                    activeTool = DrawTool.SELECT
                    selectedShapeIndices = range.toSet()
                    selectedShapeIdx = range.last
                }
            },
            onDismiss = { showInsertSheet = false }
        )
    }

    if (showMakeComponentDialog) {
        var compName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMakeComponentDialog = false },
            title = { Text("Save as component") },
            text = {
                OutlinedTextField(
                    value = compName,
                    onValueChange = { compName = it },
                    label = { Text("Component name") },
                    placeholder = { Text("Radical") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        commitActiveTransformPanels()
                        val indices = selectedShapeIndices.ifEmpty { selectedShapeIdx?.let { setOf(it) }.orEmpty() }
                        val label = compName.trim().ifBlank { "Component ${project.components.size + 1}" }
                        val id = vm.extractSelectionToComponent(itemId, indices, label)
                        showMakeComponentDialog = false
                        if (id != null) {
                            val updatedGlyph = vm.currentProject?.getItem(itemId)
                            val newIdx = updatedGlyph?.shapes?.lastIndex
                            selectedShapeIdx = newIdx
                            selectedShapeIndices = if (newIdx != null && newIdx >= 0) setOf(newIdx) else emptySet()
                        }
                    }
                ) { Text("Create & Link") }
            },
            dismissButton = {
                TextButton(onClick = { showMakeComponentDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCustomContextDialog) {
        var draft by remember(contextPattern) { mutableStateOf(contextPattern.ifBlank { "nn[x]nn" }) }
        AlertDialog(
            onDismissRequest = { showCustomContextDialog = false },
            title = { Text("Context pattern") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("Pattern") },
                        placeholder = { Text("nn[x]nn") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Use [x] to mark the active glyph.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val next = draft.trim()
                    contextPattern = next
                    if (next.isEmpty()) {
                        neighborHitRects.clear()
                        lastNeighborTapId = null
                    }
                    showCustomContextDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomContextDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCleanupDialog) {
        CleanupDialog(
            title = if (cleanupSelectedOnly) "Clean up selected" else "Clean up glyph",
            onRunExtrema = { runCleanup("extrema", cleanupSelectedOnly) },
            onRunDirection = { runCleanup("direction", cleanupSelectedOnly) },
            onRunSimplify = { runCleanup("simplify", cleanupSelectedOnly) },
            onRunRoundInt = { runCleanup("round", cleanupSelectedOnly) },
            onRunAll = { runCleanup("all", cleanupSelectedOnly) },
            onDismiss = { showCleanupDialog = false }
        )
    }
}

@Composable
private fun InspectorPanelContent(
    vm: StudioViewModel,
    project: com.glyphrstudio.mobile.core.model.GlyphrProject,
    glyph: GlyphData,
    itemId: String,
    inspectorTab: Int,
    onTabChange: (Int) -> Unit,
    selectedShapeIdx: Int?,
    onSelectShape: (Int?) -> Unit,
    onOpenResize: (Int) -> Unit,
    onOpenCleanup: () -> Unit,
    onClose: (() -> Unit)?,
    isCompact: Boolean = false
) {
    val font = project.settings.font
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = if (isCompact) 10.dp else 16.dp,
                vertical = if (isCompact) 10.dp else 14.dp
            )
            .padding(bottom = if (onClose == null) 14.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                glyph.hexLabel,
                style = if (isCompact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close inspector")
                }
            }
        }
        StudioSegmentedGroup(
            options = listOf("Metrics", "Layers", "Guides"),
            selectedIndex = inspectorTab.coerceIn(0, 2),
            onSelect = onTabChange,
            modifier = Modifier.fillMaxWidth()
        )
        when (inspectorTab) {
            0 -> {
                val defaultAdv = font.resolvedDefaultAdvanceWidth()
                val lsbValue = remember(glyph.id, glyph.shapes, glyph.advanceWidth, vm.revision) {
                    MetricsOps.computeLsb(glyph, project)
                }
                val rsbValue = remember(glyph.id, glyph.shapes, glyph.advanceWidth, vm.revision) {
                    MetricsOps.computeRsb(glyph, project)
                }
                val parsedLsbLink = remember(glyph.lsbLink) { MetricsOps.parseSidebearingLink(glyph.lsbLink) }
                val parsedRsbLink = remember(glyph.rsbLink) { MetricsOps.parseSidebearingLink(glyph.rsbLink) }
                var width by remember(glyph.advanceWidth) { mutableDoubleStateOf(glyph.advanceWidth) }
                var showWidthDialog by remember { mutableStateOf(false) }
                var showLsbDialog by remember { mutableStateOf(false) }
                var showRsbDialog by remember { mutableStateOf(false) }
                var linkDialogIsLsb by remember { mutableStateOf<Boolean?>(null) }
                val sliderMin = minOf(-font.upm * 0.5f, width.toFloat())
                val sliderMax = maxOf(font.upm * 1.5f, defaultAdv.toFloat() * 1.5f, width.toFloat())

                // 3-column metrics strip: LSB | RSB | Advance (each >= 48dp touch height)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isCompact) 4.dp else 6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (parsedLsbLink != null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showLsbDialog = true }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                "LSB",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (parsedLsbLink != null) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                lsbValue?.roundToInt()?.toString() ?: "—",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (parsedLsbLink != null) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (parsedRsbLink != null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showRsbDialog = true }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                "RSB",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (parsedRsbLink != null) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                rsbValue?.roundToInt()?.toString() ?: "—",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (parsedRsbLink != null) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showWidthDialog = true }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                "Advance",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                maxLines = 1
                            )
                            Text(
                                width.roundToInt().toString(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Sidebearing link chips for LSB and RSB
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isCompact) 4.dp else 6.dp)
                ) {
                    val lsbLinked = parsedLsbLink != null
                    val rsbLinked = parsedRsbLink != null
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (lsbLinked) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .clickable { linkDialogIsLsb = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                StudioIcons.LinkIcon,
                                contentDescription = "Link LSB",
                                tint = if (lsbLinked) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = formatSidebearingLinkBadge(glyph.lsbLink, project, "Link LSB"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (lsbLinked) FontWeight.Bold else FontWeight.Medium,
                                color = if (lsbLinked) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (rsbLinked) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .clickable { linkDialogIsLsb = false }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                StudioIcons.LinkIcon,
                                contentDescription = "Link RSB",
                                tint = if (rsbLinked) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = formatSidebearingLinkBadge(glyph.rsbLink, project, "Link RSB"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (rsbLinked) FontWeight.Bold else FontWeight.Medium,
                                color = if (rsbLinked) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Width", style = MaterialTheme.typography.labelMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(28.dp).clip(CircleShape).clickable {
                                val next = (width - 10.0).coerceAtLeast(-32768.0)
                                width = next
                                vm.commitGlyphChange(itemId, glyph.copy(advanceWidth = next))
                            }
                        ) { Box(contentAlignment = Alignment.Center) { Text("-", style = MaterialTheme.typography.labelMedium) } }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { showWidthDialog = true }
                        ) {
                            Text(
                                width.roundToInt().toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(28.dp).clip(CircleShape).clickable {
                                val next = (width + 10.0).coerceAtMost(65535.0)
                                width = next
                                vm.commitGlyphChange(itemId, glyph.copy(advanceWidth = next))
                            }
                        ) { Box(contentAlignment = Alignment.Center) { Text("+", style = MaterialTheme.typography.labelMedium) } }
                    }
                }
                Slider(
                    value = width.toFloat().coerceIn(sliderMin, sliderMax),
                    onValueChange = { width = it.toDouble() },
                    onValueChangeFinished = {
                        vm.commitGlyphChange(itemId, glyph.copy(advanceWidth = width))
                    },
                    valueRange = sliderMin..sliderMax
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                            val b = BezierMath.glyphBounds(glyph, project)
                            val fit = ((b?.maxX ?: 400.0) + 60.0).coerceAtLeast(0.0)
                            width = fit
                            vm.commitGlyphChange(itemId, glyph.copy(advanceWidth = fit))
                        }
                    ) {
                        Text(
                            "Auto width",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                            width = defaultAdv
                            vm.commitGlyphChange(itemId, glyph.copy(advanceWidth = defaultAdv))
                        }
                    ) {
                        Text(
                            "Default (${defaultAdv.roundToInt()})",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                            vm.applyAutoSpace(itemId)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                StudioIcons.AutoSpace,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "Auto-Space",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (showLsbDialog) {
                    var txt by remember(lsbValue) { mutableStateOf(lsbValue?.roundToInt()?.toString().orEmpty()) }
                    AlertDialog(
                        onDismissRequest = { showLsbDialog = false },
                        title = { Text("Left sidebearing (LSB)") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = txt,
                                    onValueChange = { txt = it },
                                    singleLine = true,
                                    placeholder = { Text("0") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    if (lsbValue == null) "Draw outlines to apply LSB shifts."
                                    else "Shifts outlines horizontally and keeps RSB constant.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                txt.trim().toDoubleOrNull()?.coerceIn(-32768.0, 32768.0)?.let { v ->
                                    val updated = MetricsOps.applyLsb(glyph, v, project)
                                    width = updated.advanceWidth
                                    vm.commitGlyphChange(itemId, updated)
                                }
                                showLsbDialog = false
                            }) { Text("Apply") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showLsbDialog = false }) { Text("Cancel") }
                        }
                    )
                }
                if (showRsbDialog) {
                    var txt by remember(rsbValue) { mutableStateOf(rsbValue?.roundToInt()?.toString().orEmpty()) }
                    AlertDialog(
                        onDismissRequest = { showRsbDialog = false },
                        title = { Text("Right sidebearing (RSB)") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = txt,
                                    onValueChange = { txt = it },
                                    singleLine = true,
                                    placeholder = { Text("0") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    if (rsbValue == null) "Draw outlines to adjust RSB."
                                    else "Updates advance width without shifting outlines.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                txt.trim().toDoubleOrNull()?.coerceIn(-32768.0, 32768.0)?.let { v ->
                                    val updated = MetricsOps.applyRsb(glyph, v, project)
                                    width = updated.advanceWidth
                                    vm.commitGlyphChange(itemId, updated)
                                }
                                showRsbDialog = false
                            }) { Text("Apply") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showRsbDialog = false }) { Text("Cancel") }
                        }
                    )
                }
                if (showWidthDialog) {
                    var txt by remember(width) { mutableStateOf(width.roundToInt().toString()) }
                    AlertDialog(
                        onDismissRequest = { showWidthDialog = false },
                        title = { Text("Advance width") },
                        text = {
                            OutlinedTextField(
                                value = txt,
                                onValueChange = { txt = it },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                txt.trim().toDoubleOrNull()?.coerceIn(-32768.0, 65535.0)?.let { v ->
                                    width = v
                                    vm.commitGlyphChange(itemId, glyph.copy(advanceWidth = v))
                                }
                                showWidthDialog = false
                            }) { Text("Apply") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showWidthDialog = false }) { Text("Cancel") }
                        }
                    )
                }
                val activeLinkSide = linkDialogIsLsb
                if (activeLinkSide != null) {
                    SidebearingLinkDialog(
                        targetItemId = itemId,
                        isLsb = activeLinkSide,
                        currentLinkRaw = if (activeLinkSide) glyph.lsbLink else glyph.rsbLink,
                        project = project,
                        revision = vm.revision,
                        pathCache = vm.pathCache,
                        onApply = { srcId, offset ->
                            vm.setSidebearingLink(itemId, activeLinkSide, srcId, offset)
                        },
                        onUnlink = {
                            vm.setSidebearingLink(itemId, activeLinkSide, null, 0.0)
                        },
                        onDismiss = { linkDialogIsLsb = null }
                    )
                }
                if (itemId !in project.components) {
                    val curJoining = project.neography.joiningTypes[itemId] ?: JoiningType.NON
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Joining", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 4.dp else 6.dp)
                        ) {
                            JoiningType.entries.forEach { jt ->
                                val active = jt == curJoining
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            if (jt != curJoining) {
                                                vm.updateJoiningType(itemId, jt)
                                            }
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = jt.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                if (glyph.shapes.isEmpty()) {
                    Text("Empty — draw with Pen, Nib, Rect, or Oval.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val hasUnlockedPaths = glyph.shapes.any { it is PathData && it.visible && !it.locked }
                    if (hasUnlockedPaths) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onOpenCleanup)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    StudioIcons.Cleanup,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    "Clean up glyph",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    val thumbTint = MaterialTheme.colorScheme.onSurface
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                    glyph.shapes.forEachIndexed { idx, s ->
                        val path = s as? PathData
                        val comp = s as? ComponentInstanceData
                        val isVis = path?.visible ?: true
                        val isLock = path?.locked ?: false
                        val layerPaths = if (path != null) listOf(path) else if (comp != null) ShapeResolver.resolveComponentInstance(comp, project) else emptyList()
                        val layerBtnSize = if (isCompact) 24.dp else 28.dp
                        val layerArrowSize = if (isCompact) 22.dp else 26.dp
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (idx == selectedShapeIdx) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer
                                )
                                .clickable { onSelectShape(idx) }
                                .padding(horizontal = if (isCompact) 6.dp else 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 3.dp else 6.dp)
                        ) {
                            // Shape preview thumbnail (supports both PathData and linked ComponentInstanceData!)
                            Box(
                                modifier = Modifier
                                    .size(if (isCompact) 26.dp else 32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                                contentAlignment = Alignment.Center
                            ) {
                                if (layerPaths.isNotEmpty()) {
                                    Canvas(modifier = Modifier.size(if (isCompact) 20.dp else 24.dp)) {
                                        val b = BezierMath.pathsBounds(layerPaths) ?: return@Canvas
                                        val span = max(1f, max(b.width.toFloat(), b.height.toFloat()))
                                        val sc = (size.minDimension * 0.85f) / span
                                        withTransform({
                                            translate(size.width * 0.5f, size.height * 0.5f)
                                            scale(sc, -sc, Offset.Zero)
                                            translate(-b.centerX.toFloat(), -b.centerY.toFloat())
                                        }) {
                                            layerPaths.forEach { lp ->
                                                drawPath(GlyphPathCache.buildSinglePath(lp), color = thumbTint.copy(alpha = if (isVis) 0.9f else 0.25f))
                                            }
                                        }
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    s.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isVis) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                                if (comp != null) {
                                    val px = (comp.scaleX * 100).roundToInt()
                                    val py = (comp.scaleY * 100).roundToInt()
                                    val scaled = kotlin.math.abs(comp.scaleX - 1.0) > 1e-3 || kotlin.math.abs(comp.scaleY - 1.0) > 1e-3
                                    val badgeText = when {
                                        !scaled -> "LINK"
                                        comp.keepStrokeWidth -> "LOCK ${if (px == py) "$px%" else "${px}×${py}%"}"
                                        else -> if (px == py) "$px%" else "${px}×${py}%"
                                    }
                                    StudioToneBadge(
                                        text = badgeText,
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.clickable { onOpenResize(idx) }
                                    )
                                } else if (path != null) {
                                    val dir = ShapeOps.pathWindingDirection(path)
                                    if (dir != 0) {
                                        val isCw = dir < 0
                                        StudioToneBadge(
                                            text = if (isCw) "CW" else "CCW",
                                            containerColor = if (isCw) MaterialTheme.colorScheme.tertiaryContainer
                                            else MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = if (isCw) MaterialTheme.colorScheme.onTertiaryContainer
                                            else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.clickable {
                                                if (!path.locked) {
                                                    val shapes = glyph.shapes.toMutableList()
                                                    shapes[idx] = ShapeOps.reverseWinding(path)
                                                    vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            if (comp != null) {
                                IconButton(
                                    onClick = { vm.navigateTo(AppScreen.Draw(comp.link)) },
                                    modifier = Modifier.size(layerArrowSize)
                                ) {
                                    Icon(StudioIcons.LinkIcon, contentDescription = "Edit linked source", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        val flat = ShapeResolver.resolveComponentInstance(comp, project)
                                        if (flat.isNotEmpty()) {
                                            val shapes = glyph.shapes.toMutableList()
                                            shapes.removeAt(idx)
                                            shapes.addAll(idx, flat)
                                            vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                                            onSelectShape(idx)
                                        }
                                    },
                                    modifier = Modifier.size(layerBtnSize)
                                ) {
                                    Icon(StudioIcons.Unlink, contentDescription = "Unlink to paths", modifier = Modifier.size(18.dp))
                                }
                            } else if (path != null) {
                                IconButton(
                                    onClick = {
                                        val shapes = glyph.shapes.toMutableList()
                                        shapes[idx] = path.copy(visible = !path.visible)
                                        vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                                    },
                                    modifier = Modifier.size(layerBtnSize)
                                ) {
                                    Icon(
                                        if (isVis) StudioIcons.Eye else StudioIcons.EyeOff,
                                        contentDescription = if (isVis) "Hide layer" else "Show layer",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val shapes = glyph.shapes.toMutableList()
                                        shapes[idx] = path.copy(locked = !path.locked)
                                        vm.commitGlyphChange(itemId, glyph.copy(shapes = shapes))
                                    },
                                    modifier = Modifier.size(layerBtnSize)
                                ) {
                                    Icon(
                                        if (isLock) StudioIcons.Lock else StudioIcons.Unlock,
                                        contentDescription = if (isLock) "Unlock layer" else "Lock layer",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(
                                enabled = idx > 0,
                                onClick = {
                                    val next = glyph.shapes.toMutableList()
                                    val tmp = next[idx - 1]; next[idx - 1] = next[idx]; next[idx] = tmp
                                    onSelectShape(idx - 1)
                                    vm.commitGlyphChange(itemId, glyph.copy(shapes = next))
                                },
                                modifier = Modifier.size(layerArrowSize)
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move layer up", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                enabled = idx < glyph.shapes.lastIndex,
                                onClick = {
                                    val next = glyph.shapes.toMutableList()
                                    val tmp = next[idx + 1]; next[idx + 1] = next[idx]; next[idx] = tmp
                                    onSelectShape(idx + 1)
                                    vm.commitGlyphChange(itemId, glyph.copy(shapes = next))
                                },
                                modifier = Modifier.size(layerArrowSize)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move layer down", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = {
                                    val next = glyph.shapes.toMutableList().apply { removeAt(idx) }
                                    onSelectShape(null)
                                    vm.commitGlyphChange(itemId, glyph.copy(shapes = next))
                                },
                                modifier = Modifier.size(layerBtnSize)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete layer", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    }
                }
            }
            2 -> {
                val guides = project.settings.app.guides
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Grid")
                    Switch(
                        checked = guides.gridShow,
                        onCheckedChange = { v ->
                            vm.updateProject { it.copy(settings = it.settings.copy(app = it.settings.app.copy(guides = guides.copy(gridShow = v)))) }
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Snap")
                    Switch(
                        checked = guides.gridSnap,
                        onCheckedChange = { v ->
                            vm.updateProject { it.copy(settings = it.settings.copy(app = it.settings.app.copy(guides = guides.copy(gridSnap = v)))) }
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Outline mode")
                    Switch(
                        checked = !project.settings.app.canvasDisplayModeFilled,
                        onCheckedChange = { v ->
                            vm.updateProject { it.copy(settings = it.settings.copy(app = it.settings.app.copy(canvasDisplayModeFilled = !v))) }
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ghost base")
                    Switch(
                        checked = project.neography.guideSettings.showGhostBase,
                        onCheckedChange = { v ->
                            vm.updateProject { it.copy(neography = it.neography.copy(guideSettings = it.neography.guideSettings.copy(showGhostBase = v))) }
                        }
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Symmetry", style = MaterialTheme.typography.labelMedium)
                    val modes = SymmetryMode.entries
                    StudioSegmentedGroup(
                        options = listOf("Off", "V", "H", "4×"),
                        selectedIndex = modes.indexOf(project.neography.guideSettings.symmetryMode),
                        onSelect = { idx ->
                            vm.updateProject {
                                it.copy(neography = it.neography.copy(guideSettings = it.neography.guideSettings.copy(symmetryMode = modes[idx])))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun formatSidebearingLinkBadge(
    raw: String?,
    project: com.glyphrstudio.mobile.core.model.GlyphrProject,
    fallback: String
): String {
    val parsed = MetricsOps.parseSidebearingLink(raw) ?: return fallback
    val src = project.getItem(parsed.sourceId)
    val label = src?.displayChar?.takeIf { it.isNotBlank() }
        ?: src?.hexLabel
        ?: parsed.sourceId.removePrefix("glyph-")
    val off = parsed.offset
    val offStr = when {
        abs(off) < 1e-4 -> ""
        off == off.roundToInt().toDouble() -> {
            val i = off.roundToInt()
            if (i > 0) "+$i" else "$i"
        }
        else -> if (off > 0) "+${formatCoord(off)}" else formatCoord(off)
    }
    return "=$label$offStr"
}

@Composable
private fun SidebearingLinkDialog(
    targetItemId: String,
    isLsb: Boolean,
    currentLinkRaw: String?,
    project: com.glyphrstudio.mobile.core.model.GlyphrProject,
    revision: Long,
    pathCache: GlyphPathCache,
    onApply: (sourceId: String, offset: Double) -> Boolean,
    onUnlink: () -> Unit,
    onDismiss: () -> Unit
) {
    val parsed = remember(currentLinkRaw) { MetricsOps.parseSidebearingLink(currentLinkRaw) }
    val font = project.settings.font
    var query by remember { mutableStateOf("") }
    var selectedSourceId by remember(currentLinkRaw) { mutableStateOf(parsed?.sourceId) }
    var offsetText by remember(currentLinkRaw) {
        mutableStateOf(parsed?.offset?.let { if (abs(it) < 1e-4) "0" else formatCoord(it) } ?: "0")
    }
    var cycleError by remember { mutableStateOf<String?>(null) }

    val drawnItems = remember(revision, targetItemId) {
        buildList {
            addAll(project.glyphs.values.sortedBy { it.codePoint ?: Int.MAX_VALUE })
            addAll(project.ligatures.values.sortedBy { it.id })
            addAll(project.positionalAlternatives.values.sortedBy { it.id })
            addAll(project.contextualAlternatives.values.sortedBy { it.id })
        }.filter { it.id != targetItemId && it.shapes.isNotEmpty() }
    }
    val filteredItems = remember(drawnItems, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) drawnItems
        else drawnItems.filter { g ->
            g.displayChar.lowercase().contains(q) ||
                g.hexLabel.lowercase().contains(q) ||
                g.name.lowercase().contains(q) ||
                g.id.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isLsb) "Link LSB" else "Link RSB") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search glyphs") },
                    singleLine = true,
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filteredItems.isEmpty()) {
                    Text(
                        "No drawn glyphs match.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 56.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 196.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredItems, key = { it.id }) { item ->
                            val selected = item.id == selectedSourceId
                            val label = item.displayChar.ifBlank { item.hexLabel.take(6) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedSourceId = item.id
                                        cycleError = if (MetricsOps.wouldCreateSidebearingCycle(targetItemId, item.id, isLsb, project)) {
                                            "Would create a circular link."
                                        } else null
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    GlyphThumbnail(
                                        glyph = item,
                                        revision = revision,
                                        pathCache = pathCache,
                                        upm = font.upm,
                                        ascent = font.ascent,
                                        descent = font.descent,
                                        project = project,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = offsetText,
                    onValueChange = { offsetText = it },
                    label = { Text("Offset (-200..200)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(-20, -10, 0, 10, 20).forEach { preset ->
                        val label = if (preset > 0) "+$preset" else "$preset"
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { offsetText = preset.toString() }
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                if (cycleError != null) {
                    Text(
                        cycleError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedSourceId != null,
                onClick = {
                    val srcId = selectedSourceId ?: return@TextButton
                    val off = (offsetText.trim().toDoubleOrNull() ?: 0.0).coerceIn(-200.0, 200.0)
                    if (onApply(srcId, off)) {
                        onDismiss()
                    } else {
                        cycleError = "Would create a circular link."
                    }
                }
            ) { Text("Apply") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (parsed != null) {
                    TextButton(onClick = {
                        onUnlink()
                        onDismiss()
                    }) {
                        Text("Unlink", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

private fun formatCoord(v: Double): String {
    val r = (v * 10.0).roundToInt() / 10.0
    return if (r == r.roundToInt().toDouble()) r.roundToInt().toString() else r.toString()
}

@Composable
private fun NodePrecisionPad(
    path: PathData,
    pointIndex: Int,
    kind: ControlKind,
    step: Double,
    onStepChange: (Double) -> Unit,
    onSelectPoint: (Int, ControlKind) -> Unit,
    onToggleHandle: (ControlKind) -> Unit,
    onMoveTo: (Vec2) -> Unit,
    onClose: () -> Unit
) {
    val pt = path.pathPoints.getOrNull(pointIndex) ?: return
    val activeCp = when (kind) {
        ControlKind.P -> pt.p
        ControlKind.H1 -> pt.h1
        ControlKind.H2 -> pt.h2
    }
    var xText by remember(path.name, pointIndex, kind, activeCp.coord.x) { mutableStateOf(formatCoord(activeCp.coord.x)) }
    var yText by remember(path.name, pointIndex, kind, activeCp.coord.y) { mutableStateOf(formatCoord(activeCp.coord.y)) }

    fun applyTyped() {
        val nx = xText.trim().toDoubleOrNull() ?: activeCp.coord.x
        val ny = yText.trim().toDoubleOrNull() ?: activeCp.coord.y
        onMoveTo(Vec2(nx, ny))
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Prev/Next node stepper + P/H1/H2 selector + close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = {
                        val prev = if (pointIndex > 0) pointIndex - 1 else path.pathPoints.lastIndex
                        onSelectPoint(prev, ControlKind.P)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous node", modifier = Modifier.size(18.dp))
                }
                Text(
                    text = "${pointIndex + 1}/${path.pathPoints.size}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = {
                        val next = (pointIndex + 1) % path.pathPoints.size
                        onSelectPoint(next, ControlKind.P)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next node", modifier = Modifier.size(18.dp))
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                ) {
                    ControlKind.entries.forEach { k ->
                        val active = k == kind
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onSelectPoint(pointIndex, k) }
                        ) {
                            Text(
                                text = k.name,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                if (kind != ControlKind.P) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (activeCp.use) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onToggleHandle(kind) }
                    ) {
                        Text(
                            text = if (activeCp.use) "ON" else "OFF",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (activeCp.use) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(16.dp))
                }
            }

            // Row 2: Direct X / Y numeric entry + Apply checkmark
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = xText,
                    onValueChange = { xText = it },
                    label = { Text("X") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { applyTyped() }),
                    textStyle = MaterialTheme.typography.labelSmall,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = yText,
                    onValueChange = { yText = it },
                    label = { Text("Y") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { applyTyped() }),
                    textStyle = MaterialTheme.typography.labelSmall,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable { applyTyped() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Apply coordinates",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Row 3: Step selector (1 / 10 / 50) + directional arrow nudges
            NudgeRow(
                step = step,
                onStepChange = onStepChange,
                onNudge = { dx, dy -> onMoveTo(Vec2(activeCp.coord.x + dx, activeCp.coord.y + dy)) }
            )
        }
    }
}

@Composable
private fun ShapePrecisionPad(
    boundsText: String,
    currentX: Double? = null,
    currentY: Double? = null,
    onMoveTo: ((Double, Double) -> Unit)? = null,
    step: Double,
    onStepChange: (Double) -> Unit,
    onNudge: (Double, Double) -> Unit,
    onClose: () -> Unit
) {
    var xText by remember(boundsText, currentX) { mutableStateOf(currentX?.let(::formatCoord).orEmpty()) }
    var yText by remember(boundsText, currentY) { mutableStateOf(currentY?.let(::formatCoord).orEmpty()) }
    fun applyTyped() {
        val cb = onMoveTo ?: return
        val nx = xText.trim().toDoubleOrNull() ?: currentX ?: return
        val ny = yText.trim().toDoubleOrNull() ?: currentY ?: return
        cb(nx, ny)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(boundsText, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(16.dp))
                }
            }
            if (currentX != null && currentY != null && onMoveTo != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = xText,
                        onValueChange = { xText = it },
                        label = { Text("X") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { applyTyped() }),
                        textStyle = MaterialTheme.typography.labelSmall,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = yText,
                        onValueChange = { yText = it },
                        label = { Text("Y") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { applyTyped() }),
                        textStyle = MaterialTheme.typography.labelSmall,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable { applyTyped() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Apply coordinates",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            NudgeRow(step = step, onStepChange = onStepChange, onNudge = onNudge)
        }
    }
}

@Composable
private fun NudgeRow(
    step: Double,
    onStepChange: (Double) -> Unit,
    onNudge: (Double, Double) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1.0, 10.0, 50.0).forEach { s ->
                val active = step == s
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onStepChange(s) }
                ) {
                    Text(
                        text = s.roundToInt().toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (active) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            NudgeButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Left") { onNudge(-step, 0.0) }
            NudgeButton(Icons.Default.KeyboardArrowDown, "Down") { onNudge(0.0, -step) }
            NudgeButton(Icons.Default.KeyboardArrowUp, "Up") { onNudge(0.0, step) }
            NudgeButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Right") { onNudge(step, 0.0) }
        }
    }
}

@Composable
private fun NudgeButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun NibConfigControls(
    width: Float,
    angleDeg: Float,
    usePressure: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onWidthChange: (Float) -> Unit,
    onAngleChange: (Float) -> Unit,
    onPressureChange: (Boolean) -> Unit
) {
    val swatchColor = MaterialTheme.colorScheme.primary
    var showNibWidthDialog by remember { mutableStateOf(false) }
    val nibSliderMax = maxOf(120f, width)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Width", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { showNibWidthDialog = true }
                            ) {
                                Text(
                                    width.roundToInt().toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                        IconButton(onClick = onToggleExpanded, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close nib panel", modifier = Modifier.size(16.dp))
                        }
                    }
                    Slider(
                        value = width.coerceIn(1f, nibSliderMax),
                        onValueChange = onWidthChange,
                        valueRange = 1f..nibSliderMax
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Angle ${angleDeg.roundToInt()}°", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(0f, 35f, 45f, 90f).forEach { preset ->
                                val active = kotlin.math.abs(angleDeg - preset) < 1f
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onAngleChange(preset) }
                                ) {
                                    Text(
                                        "${preset.roundToInt()}°",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    Slider(
                        value = angleDeg,
                        onValueChange = onAngleChange,
                        valueRange = 0f..180f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Pressure", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = usePressure, onCheckedChange = onPressureChange)
                    }
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
            tonalElevation = 6.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onToggleExpanded)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Canvas(modifier = Modifier.size(22.dp)) {
                    val rad = Math.toRadians(angleDeg.toDouble())
                    val r = (width / 120f).coerceIn(0.32f, 1f) * size.minDimension * 0.45f
                    val dx = (cos(rad) * r).toFloat()
                    val dy = (-sin(rad) * r).toFloat()
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    drawLine(
                        color = swatchColor,
                        start = Offset(cx - dx, cy - dy),
                        end = Offset(cx + dx, cy + dy),
                        strokeWidth = 5f,
                        cap = StrokeCap.Round
                    )
                }
                Text(
                    text = "${width.roundToInt()} · ${angleDeg.roundToInt()}°${if (usePressure) " · P" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                    contentDescription = "Configure nib",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
    if (showNibWidthDialog) {
        var txt by remember(width) { mutableStateOf(width.roundToInt().toString()) }
        AlertDialog(
            onDismissRequest = { showNibWidthDialog = false },
            title = { Text("Nib width") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("1..300") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    txt.trim().toFloatOrNull()?.coerceIn(1f, 300f)?.let(onWidthChange)
                    showNibWidthDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showNibWidthDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun hitTestPaths(paths: List<PathData>, pt: Vec2, edgeTol: Double): Boolean {
    for (path in paths) {
        val pts = path.pathPoints
        if (pts.size < 2) continue
        val segCount = if (path.isClosed) pts.size else pts.size - 1
        val poly = ArrayList<Vec2>(pts.size * 8)
        for (i in 0 until segCount) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)
            if (!a.h2.use && !b.h1.use) {
                poly.add(p0)
                if (!path.isClosed && i == segCount - 1) poly.add(p3)
            } else {
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                for (s in 0 until 8) poly.add(BezierMath.evalCubic(p0, p1, p2, p3, s / 8.0))
                if (!path.isClosed && i == segCount - 1) poly.add(p3)
            }
        }
        if (poly.size < 2) continue
        if (path.isClosed) {
            var inside = false
            var j = poly.lastIndex
            for (i in poly.indices) {
                val a = poly[i]
                val b = poly[j]
                val vx = b.x - a.x; val vy = b.y - a.y
                val wx = pt.x - a.x; val wy = pt.y - a.y
                val lenSq = vx * vx + vy * vy
                val t = if (lenSq > 1e-8) ((wx * vx + wy * vy) / lenSq).coerceIn(0.0, 1.0) else 0.0
                val px = a.x + t * vx; val py = a.y + t * vy
                if (hypot(pt.x - px, pt.y - py) <= edgeTol) return true
                val crosses = (a.y > pt.y) != (b.y > pt.y)
                if (crosses && pt.x < (b.x - a.x) * (pt.y - a.y) / ((b.y - a.y).takeIf { abs(it) > 1e-9 } ?: 1e-9) + a.x) {
                    inside = !inside
                }
                j = i
            }
            if (inside) return true
        } else {
            for (i in 0 until poly.size - 1) {
                val a = poly[i]
                val b = poly[i + 1]
                val vx = b.x - a.x; val vy = b.y - a.y
                val wx = pt.x - a.x; val wy = pt.y - a.y
                val lenSq = vx * vx + vy * vy
                val t = if (lenSq > 1e-8) ((wx * vx + wy * vy) / lenSq).coerceIn(0.0, 1.0) else 0.0
                val px = a.x + t * vx; val py = a.y + t * vy
                if (hypot(pt.x - px, pt.y - py) <= edgeTol) return true
            }
        }
    }
    return false
}

private fun nearestSegmentOnPath(path: PathData, target: Vec2): SegmentHit? {
    val pts = path.pathPoints
    if (pts.size < 2) return null
    val segCount = if (path.isClosed) pts.size else pts.size - 1
    var bestDist = Double.POSITIVE_INFINITY
    var bestIdx = 0
    var bestT = 0.5
    for (i in 0 until segCount) {
        val a = pts[i]
        val b = pts[(i + 1) % pts.size]
        val p0 = Vec2(a.p.coord.x, a.p.coord.y)
        val p3 = Vec2(b.p.coord.x, b.p.coord.y)
        if (!a.h2.use && !b.h1.use) {
            val dx = p3.x - p0.x
            val dy = p3.y - p0.y
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq > 1e-8) (((target.x - p0.x) * dx + (target.y - p0.y) * dy) / lenSq).coerceIn(0.0, 1.0) else 0.0
            val d = target.distanceTo(Vec2(p0.x + dx * t, p0.y + dy * t))
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
                bestT = t
            }
        } else {
            val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
            val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
            for (step in 1..23) {
                val t = step / 24.0
                val d = BezierMath.evalCubic(p0, p1, p2, p3, t).distanceTo(target)
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                    bestT = t
                }
            }
        }
    }
    return if (bestDist.isFinite()) SegmentHit(segmentIndex = bestIdx, t = bestT, distance = bestDist) else null
}

private fun evalPathPoint(path: PathData, segmentIndex: Int, t: Double): Vec2 {
    val pts = path.pathPoints
    val segCount = if (path.isClosed) pts.size else pts.size - 1
    if (pts.size < 2 || segmentIndex !in 0 until segCount) return Vec2(0.0, 0.0)
    val a = pts[segmentIndex]
    val b = pts[(segmentIndex + 1) % pts.size]
    val p0 = Vec2(a.p.coord.x, a.p.coord.y)
    val p3 = Vec2(b.p.coord.x, b.p.coord.y)
    return if (!a.h2.use && !b.h1.use) {
        Vec2(p0.x + (p3.x - p0.x) * t, p0.y + (p3.y - p0.y) * t)
    } else {
        val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
        val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
        BezierMath.evalCubic(p0, p1, p2, p3, t)
    }
}
