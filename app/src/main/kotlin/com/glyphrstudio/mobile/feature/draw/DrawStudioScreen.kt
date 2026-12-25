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
import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.BoundingBox
import com.glyphrstudio.mobile.core.geometry.ControlKind
import com.glyphrstudio.mobile.core.geometry.ControlPointHit
import com.glyphrstudio.mobile.core.geometry.HitTesting
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.Snapping
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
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
    ANCHOR("Anchor");

    val icon: ImageVector
        get() = when (this) {
            SELECT -> StudioIcons.ToolMove
            NODE -> StudioIcons.ToolNode
            PEN -> StudioIcons.ToolPen
            BRUSH -> StudioIcons.ToolBrush
            RECT -> StudioIcons.ToolRect
            OVAL -> StudioIcons.ToolOval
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
    var nudgeStep by remember { mutableDoubleStateOf(10.0) }
    var inspectorTab by remember { mutableStateOf(0) }

    // Camera state (font units → screen pixels)
    var canvasSize by remember { mutableStateOf(IntSize(1080, 1600)) }
    var zoom by remember(itemId) { mutableFloatStateOf(0.45f) }
    var panX by remember(itemId) { mutableFloatStateOf(240f) }
    var panY by remember(itemId) { mutableFloatStateOf(900f) }
    var didAutoFit by remember(itemId, isLandscape) { mutableStateOf(false) }

    // Live stroke / pen / loupe states
    val brushSamples = remember { mutableStateListOf<Vec2>() }
    val brushHalfWidths = remember { mutableStateListOf<Double>() }
    val penPoints = remember(itemId) { mutableStateListOf<PathPointData>() }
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
        rotateSnapshot?.let { snap ->
            val current = vm.currentProject?.getItem(itemId)
            if (current != null && current != snap) {
                vm.historyFor(itemId).push(snap)
                vm.notifyHistoryChanged()
                vm.markDirtyAndScheduleSave()
            }
        }
        showRotatePanel = false
        rotateSnapshot = null
        rotateTargetIndices = emptySet()
    }

    fun commitActiveTransformPanels() {
        if (showResizePanel) applyResize()
        if (showRotatePanel) applyRotate()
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
        commitActiveTransformPanels()
        vm.ensureGlyphExists(targetId)
        if (vm.screenStack.size > 1 && vm.currentScreen is AppScreen.Draw) {
            vm.navigateBack()
        }
        vm.navigateTo(AppScreen.Draw(targetId))
    }

    fun performContextAction() {
        when (activeTool) {
            DrawTool.PEN -> {
                if (penPoints.size >= 2) {
                    val newPath = PathData(name = "Path ${glyph.shapes.size + 1}", pathPoints = penPoints.toList())
                    val newIdx = glyph.shapes.size
                    vm.commitGlyphChange(itemId, glyph.copy(shapes = glyph.shapes + newPath))
                    penPoints.clear()
                    selectedShapeIdx = newIdx
                    selectedShapeIndices = setOf(newIdx)
                    activeTool = DrawTool.NODE
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
            DrawTool.NODE -> {
                val targetIdx = selectedShapeIdx ?: glyph.shapes.indexOfLast { it is PathData && it.visible && !it.locked }
                val path = glyph.shapes.getOrNull(targetIdx) as? PathData
                if (path != null && path.visible && !path.locked && path.pathPoints.size >= 2) {
                    val segIdx = if (selectedNode?.shapeIndex == targetIdx) selectedNode!!.pointIndex else 0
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
        rotateSpec = RotateSpec(angleDeg = singleComp?.rotation ?: 0.0, anchor = ScaleAnchor.CENTER)
        showCoordPad = false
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
        val shapes = base.shapes.toMutableList()
        val isSingleComp = rotateTargetIndices.size == 1 && base.shapes.getOrNull(rotateTargetIndices.first()) is ComponentInstanceData
        rotateTargetIndices.forEach { idx ->
            when (val sh = base.shapes.getOrNull(idx)) {
                is PathData -> if (sh.visible && !sh.locked) {
                    shapes[idx] = ShapeOps.rotate(sh, nextSpec.angleDeg, cx, cy)
                }
                is ComponentInstanceData -> {
                    val rawRot = if (isSingleComp) nextSpec.angleDeg else sh.rotation + nextSpec.angleDeg
                    val wrapped = ((rawRot + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
                    val finalRot = if (kotlin.math.abs(rawRot - 180.0) < 1e-4) 180.0 else wrapped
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
                    shapes[idx] = sh.copy(
                        rotation = finalRot,
                        translateX = newTx,
                        translateY = newTy
                    )
                }
                null -> Unit
            }
        }
        vm.commitGlyphChange(itemId, base.copy(shapes = shapes), pushHistory = false)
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

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val toolNow = curToolState
                        val isStylus = down.type == PointerType.Stylus
                        var lastPos = down.position
                        var multiTouch = false
                        var moved = false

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
                        }

                        // Hold & drag marquee detection on empty canvas for both Move and Nodes
                        var earlyRelease = false
                        if ((toolNow == DrawTool.NODE && hitNode == null) || (toolNow == DrawTool.SELECT && !draggingShape)) {
                            val slop = viewConfiguration.touchSlop
                            val outcome = withTimeoutOrNull(260L) {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val pressed = ev.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) return@withTimeoutOrNull "UP"
                                    if (pressed.size >= 2) return@withTimeoutOrNull "MULTI"
                                    val ch = pressed.first()
                                    if ((ch.position - down.position).getDistance() > slop) {
                                        lastPos = ch.position
                                        panX = curPanXState + (ch.position.x - down.position.x)
                                        panY = curPanYState + (ch.position.y - down.position.y)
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
                                }
                                "MULTI" -> multiTouch = true
                                "PAN" -> prePan = true
                                null -> {
                                    inMarquee = true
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
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                if (!multiTouch) {
                                    // Clean up any partial single-finger drag or brush ribbon on pinch transition
                                    if (dragSnapshot != null && moved && (hitNode != null || draggingShape)) {
                                        vm.historyFor(itemId).push(dragSnapshot)
                                        vm.notifyHistoryChanged()
                                        vm.markDirtyAndScheduleSave()
                                        dragSnapshot = null
                                    }
                                    brushSamples.clear()
                                    brushHalfWidths.clear()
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
                                DrawTool.PEN, DrawTool.RECT, DrawTool.OVAL, DrawTool.ANCHOR -> {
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

                        if (!earlyRelease && !multiTouch && !inMarquee && !prePan) {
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
                                }
                                toolNow == DrawTool.SELECT && !draggingShape && !moved -> {
                                    if (!multiSelectMode) {
                                        selectedShapeIdx = null
                                        selectedShapeIndices = emptySet()
                                    }
                                }
                                toolNow == DrawTool.PEN && !moved -> {
                                    val snapped = curSnapFn(startFont)
                                    penPoints.add(
                                        PathPointData(
                                            type = "corner",
                                            p = ControlPointData(snapped.toCoord(), use = true),
                                            h1 = ControlPointData(snapped.toCoord(), use = false),
                                            h2 = ControlPointData(snapped.toCoord(), use = false)
                                        )
                                    )
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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

            // Main glyph shapes (resolving ComponentInstanceData too!)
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
                            for (i in pts.indices) {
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
                            val sp0 = fontToScreen(Vec2(pts[0].p.coord.x, pts[0].p.coord.y))
                            drawCircle(boardBg, radius = 8.5f * densityPx, center = sp0, style = Stroke(3.6f * densityPx))
                            drawCircle(dirTint, radius = 8.5f * densityPx, center = sp0, style = Stroke(2.0f * densityPx))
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

            // Live Pen preview polyline
            if (penPoints.isNotEmpty()) {
                for (i in 0 until penPoints.size) {
                    val sp = fontToScreen(Vec2(penPoints[i].p.coord.x, penPoints[i].p.coord.y))
                    if (i > 0) {
                        val prev = fontToScreen(Vec2(penPoints[i - 1].p.coord.x, penPoints[i - 1].p.coord.y))
                        drawLine(accentColor, prev, sp, strokeWidth = 2.6f)
                    }
                    drawCircle(boardBg, radius = 8f, center = sp)
                    drawCircle(accentColor, radius = 8f, center = sp, style = Stroke(2.6f))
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
                        val cached = vm.pathCache.get(glyph.id, vm.revision, glyph, project)
                        withTransform({
                            translate(
                                size.width * 0.5f - (loupeFont.x * magZoom).toFloat(),
                                size.height * 0.5f + (loupeFont.y * magZoom).toFloat()
                            )
                            scale(magZoom, -magZoom, Offset.Zero)
                        }) {
                            drawPath(cached.path, color = inkColor.copy(alpha = 0.85f))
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
            if (selNode != null && activeTool == DrawTool.NODE && validMultiNodes.size > 1) {
                val multiNodePoints = validMultiNodes.mapNotNull { (sIdx, pIdx) ->
                    (glyph.shapes.getOrNull(sIdx) as? PathData)?.pathPoints?.getOrNull(pIdx)?.p?.coord
                }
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
                        visible = showCoordPad && !showResizePanel && !showRotatePanel,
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
                                        if (showResizePanel) applyResize()
                                        if (showRotatePanel) applyRotate()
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
                                        if (showResizePanel) applyResize()
                                        if (showRotatePanel) applyRotate()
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
                                            if (showResizePanel) applyResize()
                                            if (showRotatePanel) applyRotate()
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
                            item {
                                IconButton(
                                    onClick = {
                                        if (showResizePanel) applyResize()
                                        if (showRotatePanel) applyRotate()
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
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { if (penPoints.isNotEmpty()) penPoints.removeAt(penPoints.lastIndex) },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(StudioIcons.Undo, contentDescription = "Remove last point", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { penPoints.clear() },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Discard path", modifier = Modifier.size(18.dp))
                        }
                    }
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
                                                .clickable {
                                                    if (showResizePanel && tool != DrawTool.SELECT) applyResize()
                                                    if (showRotatePanel && tool != DrawTool.SELECT) applyRotate()
                                                    activeTool = tool
                                                    toolHintText = tool.label
                                                }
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
                    horizontalArrangement = Arrangement.spacedBy(if (compactWidth) 6.dp else 8.dp),
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    StudioFloatingDock(expanded = true, vibrant = false) {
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
                                    .clickable {
                                        if (showResizePanel && tool != DrawTool.SELECT) applyResize()
                                        if (showRotatePanel && tool != DrawTool.SELECT) applyRotate()
                                        activeTool = tool
                                        toolHintText = tool.label
                                    }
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
                val glyphBounds = remember(glyph.id, glyph.shapes, vm.revision) {
                    BezierMath.glyphBounds(glyph, project)
                }
                var width by remember(glyph.advanceWidth) { mutableDoubleStateOf(glyph.advanceWidth) }
                var showWidthDialog by remember { mutableStateOf(false) }
                val sliderMin = minOf(-font.upm * 0.5f, width.toFloat())
                val sliderMax = maxOf(font.upm * 1.5f, defaultAdv.toFloat() * 1.5f, width.toFloat())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Width", style = MaterialTheme.typography.labelMedium)
                        val lsbTxt = glyphBounds?.let { it.minX.roundToInt().toString() } ?: "—"
                        val rsbTxt = glyphBounds?.let { (width - it.maxX).roundToInt().toString() } ?: "—"
                        Text(
                            "LSB $lsbTxt · RSB $rsbTxt",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Text("Auto width", modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                            width = defaultAdv
                            vm.commitGlyphChange(itemId, glyph.copy(advanceWidth = defaultAdv))
                        }
                    ) {
                        Text("Default (${defaultAdv.roundToInt()})", modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
                    }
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
        val poly = ArrayList<Vec2>(pts.size * 8)
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)
            if (!a.h2.use && !b.h1.use) {
                poly.add(p0)
            } else {
                val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
                val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
                for (s in 0 until 8) poly.add(BezierMath.evalCubic(p0, p1, p2, p3, s / 8.0))
            }
        }
        if (poly.size < 2) continue
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[j]
            // Point-to-segment distance check
            val vx = b.x - a.x; val vy = b.y - a.y
            val wx = pt.x - a.x; val wy = pt.y - a.y
            val lenSq = vx * vx + vy * vy
            val t = if (lenSq > 1e-8) ((wx * vx + wy * vy) / lenSq).coerceIn(0.0, 1.0) else 0.0
            val px = a.x + t * vx; val py = a.y + t * vy
            if (kotlin.math.hypot(pt.x - px, pt.y - py) <= edgeTol) return true
            val crosses = (a.y > pt.y) != (b.y > pt.y)
            if (crosses && pt.x < (b.x - a.x) * (pt.y - a.y) / ((b.y - a.y).takeIf { kotlin.math.abs(it) > 1e-9 } ?: 1e-9) + a.x) {
                inside = !inside
            }
            j = i
        }
        if (inside) return true
    }
    return false
}
