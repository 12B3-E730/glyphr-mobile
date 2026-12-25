package com.glyphrstudio.mobile

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter
import com.glyphrstudio.mobile.core.geometry.GlyphHistory
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PositionalRuleData
import com.glyphrstudio.mobile.core.model.ScaleAnchor
import com.glyphrstudio.mobile.core.model.ScriptTemplate
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.data.ProjectRepository
import com.glyphrstudio.mobile.data.ProjectSummary
import com.glyphrstudio.mobile.fontio.FontFluxEngine
import com.glyphrstudio.mobile.fontio.Gs2ToFontFlux
import com.glyphrstudio.mobile.ui.designsystem.StudioThemeMode
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class WorkspaceTab(val label: String) {
    GLYPHS("Glyphs"),
    RULES("Rules"),
    TYPE("Type")
}

sealed interface AppScreen {
    data object Home : AppScreen
    data object Workspace : AppScreen
    data class Draw(val itemId: String) : AppScreen
    data class Settings(val inProject: Boolean = false) : AppScreen
}

class StudioViewModel(app: Application) : AndroidViewModel(app) {

    val repository = ProjectRepository(app)
    val pathCache = GlyphPathCache(1024)

    var projects by mutableStateOf<List<ProjectSummary>>(emptyList())
        private set

    var currentProjectId by mutableStateOf<String?>(null)
        private set

    var currentProject by mutableStateOf<GlyphrProject?>(null)
        private set

    var screenStack by mutableStateOf<List<AppScreen>>(listOf(AppScreen.Home))
        private set

    val currentScreen: AppScreen
        get() = screenStack.lastOrNull() ?: AppScreen.Home

    var activeTab by mutableStateOf(WorkspaceTab.GLYPHS)
    var themeMode by mutableStateOf(StudioThemeMode.DYNAMIC)
    var nibWidth by mutableFloatStateOf(32f)
    var nibAngleDeg by mutableFloatStateOf(35f)
    var nibUsePressure by mutableStateOf(true)
    var shapeClipboard by mutableStateOf<List<GlyphShapeData>>(emptyList())
        private set
    var shapeClipboardSourceId by mutableStateOf<String?>(null)
        private set
    var revision by mutableLongStateOf(1L)
        private set

    var statusBanner by mutableStateOf<String?>(null)
    var isImporting by mutableStateOf(false)
        private set
    var isCreatingProject by mutableStateOf(false)
        private set
    var isExporting by mutableStateOf(false)
        private set
    var previewTypeface by mutableStateOf<Typeface?>(null)
        private set
    var previewTypefaceError by mutableStateOf<String?>(null)
        private set
    var isCompilingPreview by mutableStateOf(false)
        private set

    var activeDrawHistory = GlyphHistory(maxEntries = 50)
    private var autosaveJob: Job? = null
    private var dirty = false
    private var reverseLinks: Map<String, Set<String>> = emptyMap()

    private fun rebuildReverseLinks(project: GlyphrProject? = currentProject) {
        reverseLinks = if (project != null) ShapeResolver.buildReverseLinkMap(project) else emptyMap()
    }

    private fun invalidateItemAndDependents(itemId: String) {
        pathCache.invalidateAll(ShapeResolver.collectDependentIds(itemId, reverseLinks))
    }

    init {
        viewModelScope.launch {
            refreshProjects()
        }
    }

    fun refreshProjects() {
        viewModelScope.launch {
            projects = repository.listProjects()
        }
    }

    fun navigateTo(screen: AppScreen) {
        if (screen is AppScreen.Draw) {
            activeDrawHistory.clear()
        }
        screenStack = screenStack + screen
    }

    fun navigateBack(): Boolean {
        if (screenStack.size <= 1) return false
        saveNowIfDirty()
        screenStack = screenStack.dropLast(1)
        return true
    }

    fun goHome() {
        saveNowIfDirty()
        screenStack = listOf(AppScreen.Home)
        refreshProjects()
    }

    fun openProject(id: String) {
        viewModelScope.launch {
            val loaded = repository.loadProject(id) ?: return@launch
            pathCache.clear()
            currentProjectId = id
            currentProject = loaded
            rebuildReverseLinks(loaded)
            revision++
            screenStack = listOf(AppScreen.Workspace)
        }
    }

    fun createProject(name: String, template: ScriptTemplate, onDone: () -> Unit = {}) {
        if (isCreatingProject) return
        isCreatingProject = true
        viewModelScope.launch {
            try {
                val (id, proj) = repository.createProject(name, template)
                pathCache.clear()
                currentProjectId = id
                currentProject = proj
                rebuildReverseLinks(proj)
                previewTypeface = null
                previewTypefaceError = null
                revision++
                screenStack = listOf(AppScreen.Workspace)
                refreshProjects()
            } finally {
                isCreatingProject = false
                onDone()
            }
        }
    }

    fun renameProject(id: String, newName: String) {
        viewModelScope.launch {
            val updated = repository.renameProject(id, newName) ?: return@launch
            if (currentProjectId == id) currentProject = updated
            refreshProjects()
            statusBanner = "Renamed to \"${updated.settings.project.name}\""
        }
    }

    fun duplicateProject(id: String) {
        viewModelScope.launch {
            val res = repository.duplicateProject(id) ?: return@launch
            refreshProjects()
            statusBanner = "Created \"${res.second.settings.project.name}\""
        }
    }

    fun shareProjectGs2(context: Context, id: String) {
        viewModelScope.launch {
            val proj = repository.loadProject(id) ?: return@launch
            val safe = proj.settings.project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Script" }
            val bytes = com.glyphrstudio.mobile.core.model.Gs2Json.encode(proj).toByteArray(Charsets.UTF_8)
            val file = repository.stageExportFile("$safe.gs2", bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(share, "Export $safe.gs2"))
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            repository.deleteProject(id)
            refreshProjects()
        }
    }

    fun importGs2(uri: Uri) {
        viewModelScope.launch {
            isImporting = true
            try {
                runCatching { repository.importGs2FromUri(uri) }
                    .onSuccess { (id, proj) ->
                        pathCache.clear()
                        currentProjectId = id
                        currentProject = proj
                        rebuildReverseLinks(proj)
                        previewTypeface = null
                        previewTypefaceError = null
                        revision++
                        screenStack = listOf(AppScreen.Workspace)
                        refreshProjects()
                        statusBanner = "Imported \"${proj.settings.project.name}\" (${proj.totalDrawnGlyphs} glyphs)"
                    }
                    .onFailure { statusBanner = "Import failed: ${it.message}" }
            } finally {
                isImporting = false
            }
        }
    }

    fun importAnyFile(context: Context, uri: Uri) {
        if (isImporting) return
        isImporting = true
        statusBanner = "Importing font..."
        viewModelScope.launch {
            try {
                runCatching {
                    val name = repository.queryDisplayName(uri).lowercase()
                    val bytes = repository.readBytesFromUri(uri)
                    val isFontBinary = name.endsWith(".ttf") || name.endsWith(".otf") || name.endsWith(".woff") || isFontMagic(bytes)
                    if (isFontBinary) {
                        val fmt = when {
                            name.endsWith(".otf") -> "otf"
                            name.endsWith(".woff") -> "woff"
                            else -> "ttf"
                        }
                        val res = FontFluxEngine.importFontBytes(context, bytes)
                        if (!res.ok) error(res.error.ifBlank { "Font parse failed" })
                        val snapshot = res.payload.ifBlank { res.format }
                        val proj = FontFluxJsonImporter.toProject(snapshot, fmt)
                        repository.saveImportedProject(proj)
                    } else {
                        val text = bytes.toString(Charsets.UTF_8)
                        val proj = com.glyphrstudio.mobile.core.model.Gs2Json.decode(text)
                        repository.saveImportedProject(proj)
                    }
                }.onSuccess { (id, proj) ->
                    pathCache.clear()
                    currentProjectId = id
                    currentProject = proj
                    rebuildReverseLinks(proj)
                    previewTypeface = null
                    previewTypefaceError = null
                    revision++
                    screenStack = listOf(AppScreen.Workspace)
                    refreshProjects()
                    val summaryParts = buildList {
                        add("${proj.totalDrawnGlyphs} glyphs")
                        if (proj.ligatures.isNotEmpty()) add("${proj.ligatures.size} liga")
                        if (proj.positionalAlternatives.isNotEmpty()) add("${proj.positionalAlternatives.size} pos")
                        if (proj.contextualAlternatives.isNotEmpty()) add("${proj.contextualAlternatives.size} calt")
                        if (proj.components.isNotEmpty()) add("${proj.components.size} comp")
                        if (proj.kerning.isNotEmpty()) add("${proj.kerning.size} kern")
                        if (proj.neography.anchors.isNotEmpty()) add("${proj.neography.anchors.values.sumOf { it.size }} anchors")
                    }
                    statusBanner = "Imported \"${proj.settings.project.name}\" (${summaryParts.joinToString(" · ")})"
                }.onFailure {
                    statusBanner = "Import failed: ${it.message?.take(220)}"
                }
            } finally {
                isImporting = false
            }
        }
    }

    private fun isFontMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        // TTF (00 01 00 00), true, OTTO, wOFF
        return (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) ||
            (b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code) ||
            (b0 == 'w'.code && b1 == 'O'.code && b2 == 'F'.code && b3 == 'F'.code) ||
            (b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code)
    }

    fun compilePreviewTypeface(context: Context) {
        val proj = currentProject ?: return
        if (isCompilingPreview) return
        isCompilingPreview = true
        previewTypefaceError = null
        viewModelScope.launch {
            try {
                val compiled = Gs2ToFontFlux.compileProject(proj, "ttf")
                val spec = Gs2ToFontFlux.buildSpecJson(proj, compiled, format = "ttf")
                val res = FontFluxEngine.compileFontJson(context, spec, format = "ttf")
                if (!res.ok) {
                    previewTypeface = null
                    previewTypefaceError = res.error.take(240)
                } else {
                    val file = repository.stagePreviewTtf(FontFluxEngine.decodeBytes(res))
                    previewTypeface = Typeface.createFromFile(file)
                    val warn = if (compiled.diagnostics.isNotEmpty()) " · ${compiled.diagnostics.size} warning(s)" else ""
                    statusBanner = "HarfBuzz preview ready (${res.elapsedMs} ms$warn)"
                }
            } catch (t: Throwable) {
                previewTypeface = null
                previewTypefaceError = t.message?.take(240) ?: "Failed to load typeface"
            } finally {
                isCompilingPreview = false
            }
        }
    }

    fun updateProject(transform: (GlyphrProject) -> GlyphrProject) =
        updateProjectInternal(transform, scheduleSave = true)

    private fun updateProjectInternal(transform: (GlyphrProject) -> GlyphrProject, scheduleSave: Boolean) {
        val proj = currentProject ?: return
        currentProject = transform(proj)
        revision++
        dirty = true
        if (scheduleSave) scheduleAutosave()
    }

    fun ensureGlyphExists(itemId: String): GlyphData? {
        val proj = currentProject ?: return null
        proj.getItem(itemId)?.let { return it }
        if (itemId.startsWith("glyph-")) {
            val created = GlyphData(id = itemId, advanceWidth = (proj.settings.font.upm * 0.55))
            updateProject { it.withUpdatedItem(created) }
            return created
        }
        return null
    }

    fun createComponent(name: String, initialShapes: List<GlyphShapeData> = emptyList(), advanceWidth: Double? = null): String? {
        val proj = currentProject ?: return null
        val slug = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "part" }
        val id = "comp-$slug-${System.currentTimeMillis() % 100000}"
        val comp = GlyphData(
            id = id,
            name = name.trim().ifBlank { "Component ${proj.components.size + 1}" },
            advanceWidth = advanceWidth ?: (proj.settings.font.upm * 0.55),
            shapes = initialShapes
        )
        updateProject { it.withUpdatedItem(comp) }
        return id
    }

    fun copyShapesToClipboard(sourceItemId: String, shapes: List<GlyphShapeData>) {
        if (shapes.isEmpty()) return
        shapeClipboard = shapes
        shapeClipboardSourceId = sourceItemId
        statusBanner = "Copied ${shapes.size} shape${if (shapes.size == 1) "" else "s"}"
    }

    /**
     * Pastes shapes from [shapeClipboard] into [targetItemId].
     * Applies a slight offset only when pasting into the same glyph it was copied from.
     */
    fun pasteClipboardInto(targetItemId: String): IntRange? {
        val proj = currentProject ?: return null
        val target = ensureGlyphExists(targetItemId) ?: return null
        val copied = shapeClipboard
        if (copied.isEmpty()) return null
        val sameGlyph = shapeClipboardSourceId == targetItemId
        val delta = if (sameGlyph) 36.0 else 0.0
        val pasted = copied.mapNotNull { s ->
            when (s) {
                is PathData -> if (delta != 0.0) ShapeOps.translate(s, delta, delta) else s
                is ComponentInstanceData -> {
                    if (ShapeResolver.wouldCreateCycle(targetItemId, s.link, proj)) null
                    else s.copy(translateX = s.translateX + delta, translateY = s.translateY + delta)
                }
            }
        }
        if (pasted.isEmpty()) {
            statusBanner = "Cannot paste cyclic component link"
            return null
        }
        val start = target.shapes.size
        commitGlyphChange(targetItemId, target.copy(shapes = target.shapes + pasted))
        return start until (start + pasted.size)
    }

    /**
     * Inserts shapes from [sourceItemId] into [targetItemId]:
     * - [asLinkedComponent] = true: adds a live linked [ComponentInstanceData] carrying
     *   parametric scale / keep-stroke-width parameters so future source edits stay scaled.
     * - [asLinkedComponent] = false: flattens and copies independent [PathData] outlines
     *   (scaled at copy time if scale != 1.0).
     */
    fun insertFromItem(
        targetItemId: String,
        sourceItemId: String,
        asLinkedComponent: Boolean,
        scaleX: Double = 1.0,
        scaleY: Double = 1.0,
        scaleAnchor: ScaleAnchor = ScaleAnchor.BASELINE,
        keepStrokeWidth: Boolean = false
    ): IntRange? {
        val proj = currentProject ?: return null
        val target = ensureGlyphExists(targetItemId) ?: return null
        val source = proj.getItem(sourceItemId) ?: return null
        val hasScale = kotlin.math.abs(scaleX - 1.0) > 1e-4 || kotlin.math.abs(scaleY - 1.0) > 1e-4
        return if (asLinkedComponent) {
            if (ShapeResolver.wouldCreateCycle(targetItemId, sourceItemId, proj)) {
                statusBanner = "Can't link: would create a loop"
                return null
            }
            val label = source.name.ifBlank { source.hexLabel }
            val inst = ComponentInstanceData(
                name = label,
                link = sourceItemId,
                scaleX = scaleX.coerceIn(0.1, 4.0),
                scaleY = scaleY.coerceIn(0.1, 4.0),
                scaleAnchor = scaleAnchor,
                keepStrokeWidth = keepStrokeWidth
            )
            val idx = target.shapes.size
            commitGlyphChange(targetItemId, target.copy(shapes = target.shapes + inst))
            val tag = if (hasScale) {
                val pct = (scaleX * 100).toInt()
                if (keepStrokeWidth) " (lock $pct%)" else " ($pct%)"
            } else ""
            statusBanner = "Linked $label$tag"
            idx..idx
        } else {
            val rawResolved = ShapeResolver.resolvePaths(source, proj)
            if (rawResolved.isEmpty()) {
                statusBanner = "Source glyph has no outlines"
                return null
            }
            val resolved = if (hasScale) {
                ShapeOps.scalePaths(rawResolved, scaleX, scaleY, scaleAnchor, keepStrokeWidth)
            } else rawResolved
            val idx = target.shapes.size
            commitGlyphChange(targetItemId, target.copy(shapes = target.shapes + resolved))
            statusBanner = "Copied ${resolved.size} outline${if (resolved.size == 1) "" else "s"}"
            idx until (idx + resolved.size)
        }
    }

    /**
     * Extracts selected shape(s) inside [itemId] into a new reusable component and replaces
     * them in place with a single linked [ComponentInstanceData].
     */
    fun extractSelectionToComponent(itemId: String, selectedIndices: Set<Int>, componentName: String): String? {
        val proj = currentProject ?: return null
        val glyph = proj.getItem(itemId) ?: return null
        val valid = selectedIndices.filter { it in glyph.shapes.indices }.sorted()
        if (valid.isEmpty()) return null
        val extracted = valid.map { glyph.shapes[it] }
        val compId = createComponent(componentName, extracted, advanceWidth = glyph.advanceWidth) ?: return null
        val remaining = glyph.shapes.filterIndexed { idx, _ -> idx !in valid }
        val inst = ComponentInstanceData(name = componentName.trim().ifBlank { "Component" }, link = compId)
        commitGlyphChange(itemId, glyph.copy(shapes = remaining + inst))
        statusBanner = "Saved component \"$componentName\""
        return compId
    }

    fun commitGlyphChange(itemId: String, updated: GlyphData, pushHistory: Boolean = true) {
        val proj = currentProject ?: return
        val prev = proj.getItem(itemId)
        if (pushHistory && prev != null) {
            activeDrawHistory.push(prev)
        }
        val nextProj = proj.withUpdatedItem(updated)
        if (pushHistory) {
            rebuildReverseLinks(nextProj)
        }
        invalidateItemAndDependents(itemId)
        // Skip cancelling/launching autosave coroutine on every 120Hz drag move frame!
        updateProjectInternal({ nextProj }, scheduleSave = pushHistory)
    }

    fun markDirtyAndScheduleSave() {
        dirty = true
        scheduleAutosave()
    }

    fun undoActiveGlyph(itemId: String) {
        val proj = currentProject ?: return
        val current = proj.getItem(itemId) ?: return
        val prev = activeDrawHistory.undo(current) ?: return
        val nextProj = proj.withUpdatedItem(prev)
        rebuildReverseLinks(nextProj)
        invalidateItemAndDependents(itemId)
        updateProject { nextProj }
    }

    fun redoActiveGlyph(itemId: String) {
        val proj = currentProject ?: return
        val current = proj.getItem(itemId) ?: return
        val next = activeDrawHistory.redo(current) ?: return
        val nextProj = proj.withUpdatedItem(next)
        rebuildReverseLinks(nextProj)
        invalidateItemAndDependents(itemId)
        updateProject { nextProj }
    }

    fun openOrCreatePositionalForm(baseCodePoint: Int, position: String) {
        val proj = currentProject ?: return
        val tag = ScriptShaper.normalizeTag(position)
        val existing = proj.positionalAlternatives.values.firstOrNull {
            val pos = it.positional
            pos != null &&
                pos.target == baseCodePoint &&
                ScriptShaper.normalizeTag(pos.position) == tag
        }
        if (existing != null) {
            screenStack = screenStack.dropLastWhile { it is AppScreen.Draw } + AppScreen.Draw(existing.id)
            activeDrawHistory.clear()
            return
        }
        val hex = "0x${baseCodePoint.toString(16).uppercase()}"
        val id = "pos-$hex-$tag"
        val baseGlyph = proj.glyphs["glyph-$hex"]
        val created = GlyphData(
            id = id,
            advanceWidth = baseGlyph?.advanceWidth ?: (proj.settings.font.upm * 0.55),
            shapes = baseGlyph?.shapes.orEmpty(),
            positional = PositionalRuleData(target = baseCodePoint, position = position)
        )
        updateProject {
            val next = it.withUpdatedItem(created)
            rebuildReverseLinks(next)
            next
        }
        screenStack = screenStack.dropLastWhile { it is AppScreen.Draw } + AppScreen.Draw(id)
        activeDrawHistory.clear()
    }

    fun addRange(range: CharacterRangeData) {
        updateProject { proj ->
            val cur = proj.settings.project.characterRanges
            if (cur.any { it.begin == range.begin && it.end == range.end }) {
                proj.copy(
                    settings = proj.settings.copy(
                        project = proj.settings.project.copy(
                            characterRanges = cur.map {
                                if (it.begin == range.begin && it.end == range.end) it.copy(enabled = true) else it
                            }
                        )
                    )
                )
            } else proj.copy(
                settings = proj.settings.copy(
                    project = proj.settings.project.copy(characterRanges = cur + range)
                )
            )
        }
    }

    fun toggleRangeEnabled(begin: Int, end: Int, enabled: Boolean) {
        updateProject { proj ->
            proj.copy(
                settings = proj.settings.copy(
                    project = proj.settings.project.copy(
                        characterRanges = proj.settings.project.characterRanges.map { r ->
                            if (r.begin == begin && r.end == end) r.copy(enabled = enabled) else r
                        }
                    )
                )
            )
        }
    }

    fun removeRange(begin: Int, end: Int) {
        updateProject { proj ->
            proj.copy(
                settings = proj.settings.copy(
                    project = proj.settings.project.copy(
                        characterRanges = proj.settings.project.characterRanges.filterNot {
                            it.begin == begin && it.end == end
                        }
                    )
                )
            )
        }
    }

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(2000)
            saveNowIfDirty()
        }
    }

    fun saveNowIfDirty() {
        val id = currentProjectId ?: return
        val proj = currentProject ?: return
        if (!dirty) return
        dirty = false
        viewModelScope.launch {
            repository.saveProjectAtomic(id, proj)
        }
    }

    fun setOrUpdateAnchor(itemId: String, anchor: GlyphAnchorData) {
        updateProject { proj ->
            val list = proj.neography.anchors[itemId].orEmpty()
            val idx = list.indexOfFirst { it.name.equals(anchor.name, ignoreCase = true) }
            val nextList = if (idx >= 0) {
                list.toMutableList().also { it[idx] = anchor }
            } else {
                list + anchor
            }
            proj.copy(neography = proj.neography.copy(anchors = proj.neography.anchors + (itemId to nextList)))
        }
    }

    fun removeAnchor(itemId: String, anchorName: String) {
        updateProject { proj ->
            val list = proj.neography.anchors[itemId].orEmpty()
            val nextList = list.filterNot { it.name.equals(anchorName, ignoreCase = true) }
            val nextMap = if (nextList.isEmpty()) proj.neography.anchors - itemId
            else proj.neography.anchors + (itemId to nextList)
            proj.copy(neography = proj.neography.copy(anchors = nextMap))
        }
    }

    fun exportAndShareFont(context: Context, format: String) {
        val proj = currentProject ?: return
        if (isExporting) return
        isExporting = true
        statusBanner = "Compiling ${format.uppercase()}..."
        viewModelScope.launch {
            try {
                val compiled = Gs2ToFontFlux.compileProject(proj, format)
                val spec = Gs2ToFontFlux.buildSpecJson(proj, compiled, format = format)
                val res = FontFluxEngine.compileFontJson(context, spec, format = format)
                if (!res.ok) {
                    statusBanner = "Export failed: ${res.error.take(220)}"
                } else {
                    val bytes = FontFluxEngine.decodeBytes(res)
                    val safeName = proj.settings.font.family.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Script" }
                    val fileName = "$safeName.$format"
                    val file = repository.stageExportFile(fileName, bytes)
                    if (format == "ttf" || format == "otf") {
                        val tfCheck = runCatching { Typeface.createFromFile(file) }
                        if (tfCheck.isFailure) {
                            statusBanner = "Export warning: Typeface validation failed (${tfCheck.exceptionOrNull()?.message?.take(120)})"
                            return@launch
                        }
                    }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = when (format) {
                            "otf" -> "font/otf"
                            "woff" -> "font/woff"
                            else -> "font/ttf"
                        }
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(share, "Export $fileName"))
                    val warn = if (compiled.diagnostics.isNotEmpty()) " · ${compiled.diagnostics.size} warning(s)" else ""
                    statusBanner = "Exported $fileName (${bytes.size} bytes · ${res.elapsedMs} ms$warn)"
                }
            } finally {
                isExporting = false
            }
        }
    }

    fun exportGs2ToUri(uri: Uri) {
        val proj = currentProject ?: return
        viewModelScope.launch {
            val bytes = com.glyphrstudio.mobile.core.model.Gs2Json.encode(proj).toByteArray(Charsets.UTF_8)
            repository.writeBytesToUri(uri, bytes)
            statusBanner = "Saved .gs2 project (${bytes.size} bytes)"
        }
    }

    fun exportFontToUri(context: Context, uri: Uri, format: String) {
        val proj = currentProject ?: return
        if (isExporting) return
        isExporting = true
        statusBanner = "Compiling ${format.uppercase()}..."
        viewModelScope.launch {
            try {
                val compiled = Gs2ToFontFlux.compileProject(proj, format)
                val spec = Gs2ToFontFlux.buildSpecJson(proj, compiled, format = format)
                val res = FontFluxEngine.compileFontJson(context, spec, format = format)
                if (!res.ok) {
                    statusBanner = "Export failed: ${res.error.take(220)}"
                } else {
                    val bytes = FontFluxEngine.decodeBytes(res)
                    if (format == "ttf" || format == "otf") {
                        val tmp = repository.stagePreviewTtf(bytes)
                        val tfCheck = runCatching { Typeface.createFromFile(tmp) }
                        if (tfCheck.isFailure) {
                            statusBanner = "Export failed Typeface check: ${tfCheck.exceptionOrNull()?.message?.take(140)}"
                            return@launch
                        }
                    }
                    repository.writeBytesToUri(uri, bytes)
                    val warn = if (compiled.diagnostics.isNotEmpty()) " · ${compiled.diagnostics.size} warning(s)" else ""
                    statusBanner = "Saved .$format (${bytes.size} bytes · ${res.elapsedMs} ms$warn)"
                }
            } finally {
                isExporting = false
            }
        }
    }
}
