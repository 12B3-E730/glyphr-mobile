package com.glyphrstudio.mobile

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter
import com.glyphrstudio.mobile.core.fontio.Woff2Encoder
import com.glyphrstudio.mobile.core.fontio.injectGaspTable
import com.glyphrstudio.mobile.core.fontio.injectVariableTables
import com.glyphrstudio.mobile.core.geometry.GlyphHistory
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.hinting.analyze as analyzeHinting
import com.glyphrstudio.mobile.core.interchange.UfoGlyphsIO
import com.glyphrstudio.mobile.core.metrics.MetricsOps
import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.JoiningType
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PositionalRuleData
import com.glyphrstudio.mobile.core.model.ScaleAnchor
import com.glyphrstudio.mobile.core.model.ScriptTemplate
import com.glyphrstudio.mobile.core.model.canonicalGlyphId
import com.glyphrstudio.mobile.core.model.parseCodePointToken
import com.glyphrstudio.mobile.core.shaper.ScriptShaper
import com.glyphrstudio.mobile.core.variable.instantiateStaticProject
import com.glyphrstudio.mobile.data.ProjectRepository
import com.glyphrstudio.mobile.data.ProjectSummary
import com.glyphrstudio.mobile.data.SnapshotInfo
import com.glyphrstudio.mobile.feature.tutorial.TutorialStore
import com.glyphrstudio.mobile.fontio.FontFluxEngine
import com.glyphrstudio.mobile.fontio.Gs2ToFontFlux
import com.glyphrstudio.mobile.ui.designsystem.StudioThemeMode
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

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
    data class Tutorial(val initialChapter: Int = 0) : AppScreen
}

class StudioViewModel(app: Application) : AndroidViewModel(app) {

    val repository = ProjectRepository(app)
    val pathCache = GlyphPathCache(1024)
    private val tutorialStore = TutorialStore(app)

    var hasDismissedTutorialBanner by mutableStateOf(tutorialStore.isBannerDismissed())
        private set
    var completedTutorialChapters by mutableStateOf(tutorialStore.completedChapters())
        private set
    var dismissedTips by mutableStateOf(tutorialStore.dismissedTips())
        private set
    var pendingOpenNewScript by mutableStateOf(false)

    var projects by mutableStateOf<List<ProjectSummary>>(emptyList())
        private set

    var snapshots by mutableStateOf<List<SnapshotInfo>>(emptyList())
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

    private val drawHistories = mutableMapOf<String, GlyphHistory>()
    var historyVersion by mutableIntStateOf(0)
        private set

    fun historyFor(itemId: String): GlyphHistory =
        drawHistories.getOrPut(itemId) { GlyphHistory(maxEntries = 50) }

    fun notifyHistoryChanged() {
        historyVersion++
    }

    val activeDrawHistory: GlyphHistory
        get() = historyFor((currentScreen as? AppScreen.Draw)?.itemId ?: "")

    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autosaveJob: Job? = null
    private var dirty = false
    private var reverseLinks: Map<String, Set<String>> = emptyMap()

    private fun rebuildReverseLinks(project: GlyphrProject? = currentProject) {
        reverseLinks = if (project != null) ShapeResolver.buildReverseLinkMap(project) else emptyMap()
    }

    private fun invalidateItemAndDependents(itemId: String) {
        pathCache.invalidateAll(ShapeResolver.collectDependentIds(itemId, reverseLinks))
    }

    fun invalidateItems(itemIds: Iterable<String>) {
        val all = mutableSetOf<String>()
        for (id in itemIds) {
            all += ShapeResolver.collectDependentIds(id, reverseLinks)
        }
        if (all.isNotEmpty()) pathCache.invalidateAll(all)
    }

    private fun resetProjectSession(id: String?, proj: GlyphrProject?) {
        autosaveJob?.cancel()
        autosaveJob = null
        dirty = false
        drawHistories.clear()
        historyVersion++
        pathCache.clear()
        currentProjectId = id
        currentProject = proj
        snapshots = emptyList()
        rebuildReverseLinks(proj)
        previewTypeface = null
        previewTypefaceError = null
        revision++
    }

    override fun onCleared() {
        super.onCleared()
        saveNowIfDirty()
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

    fun refreshSnapshots(projectId: String? = currentProjectId) {
        val id = projectId ?: run {
            snapshots = emptyList()
            return
        }
        viewModelScope.launch {
            val list = repository.listSnapshots(id)
            if (currentProjectId == id) {
                snapshots = list
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        if (screen is AppScreen.Draw && screen == currentScreen) return
        screenStack = screenStack + screen
    }

    fun navigateBack(): Boolean {
        if (screenStack.size <= 1) return false
        saveNowIfDirty()
        screenStack = screenStack.dropLast(1)
        historyVersion++
        return true
    }

    fun goHome() {
        saveNowIfDirty()
        screenStack = listOf(AppScreen.Home)
        refreshProjects()
    }

    fun openTutorial(initialChapter: Int = 0) {
        if (currentScreen is AppScreen.Tutorial) return
        navigateTo(AppScreen.Tutorial(initialChapter))
    }

    fun dismissTutorialBanner() {
        tutorialStore.setBannerDismissed(true)
        hasDismissedTutorialBanner = true
    }

    fun markTutorialChapterDone(index: Int, done: Boolean = true) {
        tutorialStore.setChapterCompleted(index, done)
        completedTutorialChapters = tutorialStore.completedChapters()
    }

    fun resetTutorialProgress() {
        tutorialStore.resetProgress()
        completedTutorialChapters = emptySet()
        dismissedTips = emptySet()
        hasDismissedTutorialBanner = false
    }

    fun isTipVisible(key: String): Boolean = key !in dismissedTips

    fun dismissTip(key: String) {
        tutorialStore.setTipDismissed(key, true)
        dismissedTips = tutorialStore.dismissedTips()
    }

    fun showTip(key: String) {
        tutorialStore.setTipDismissed(key, false)
        dismissedTips = tutorialStore.dismissedTips()
    }

    fun getDrawNextGlyphId(): String {
        val project = currentProject ?: return "glyph-0xE000"
        val firstRange = project.settings.project.characterRanges.firstOrNull { it.enabled && it.end >= it.begin }
        val nextCp = if (firstRange != null) {
            (firstRange.begin..firstRange.end).firstOrNull { cp ->
                val id = "glyph-0x${cp.toString(16).uppercase()}"
                project.glyphs[id]?.shapes?.isEmpty() != false
            } ?: firstRange.begin
        } else 0xE000
        return "glyph-0x${nextCp.toString(16).uppercase()}"
    }

    fun updateJoiningType(itemId: String, joiningType: JoiningType) {
        updateProject { proj ->
            val nextJoining = if (joiningType == JoiningType.NON) proj.neography.joiningTypes - itemId
            else proj.neography.joiningTypes + (itemId to joiningType)
            proj.copy(neography = proj.neography.copy(joiningTypes = nextJoining))
        }
    }

    fun openProject(id: String) {
        saveNowIfDirty()
        viewModelScope.launch {
            try {
                val loaded = repository.loadProject(id)
                if (loaded == null) {
                    statusBanner = "Could not load project."
                    return@launch
                }
                resetProjectSession(id, loaded)
                refreshSnapshots(id)
                screenStack = listOf(AppScreen.Workspace)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Open failed: ${t.message?.take(160)}"
            }
        }
    }

    fun createProject(
        name: String,
        template: ScriptTemplate,
        fontMetrics: FontMeta? = null,
        onDone: () -> Unit = {}
    ) {
        if (isCreatingProject) return
        saveNowIfDirty()
        isCreatingProject = true
        viewModelScope.launch {
            try {
                val (id, proj) = repository.createProject(name, template, fontMetrics)
                resetProjectSession(id, proj)
                refreshSnapshots(id)
                screenStack = listOf(AppScreen.Workspace)
                refreshProjects()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Create failed: ${t.message?.take(160)}"
            } finally {
                isCreatingProject = false
                onDone()
            }
        }
    }

    fun renameProject(id: String, newName: String) {
        viewModelScope.launch {
            try {
                val updated = repository.renameProject(id, newName) ?: return@launch
                if (currentProjectId == id) {
                    currentProject = updated
                    revision++
                }
                refreshProjects()
                statusBanner = "Renamed to \"${updated.settings.project.name}\""
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Rename failed: ${t.message?.take(160)}"
            }
        }
    }

    fun duplicateProject(id: String) {
        viewModelScope.launch {
            try {
                val res = repository.duplicateProject(id) ?: return@launch
                refreshProjects()
                statusBanner = "Created \"${res.second.settings.project.name}\""
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Duplicate failed: ${t.message?.take(160)}"
            }
        }
    }

    fun shareProjectGs2(context: Context, id: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val proj = repository.loadProject(id) ?: return@launch
                val safe = proj.settings.project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Script" }
                val bytes = withContext(Dispatchers.Default) {
                    com.glyphrstudio.mobile.core.model.Gs2Json.encode(proj).toByteArray(Charsets.UTF_8)
                }
                val file = repository.stageExportFile("$safe.gs2", bytes)
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(share, "Export $safe.gs2").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                app.startActivity(chooser)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Export failed: ${t.message?.take(180)}"
            }
        }
    }

    fun deleteProject(id: String) {
        if (currentProjectId == id) {
            resetProjectSession(null, null)
            screenStack = listOf(AppScreen.Home)
        }
        viewModelScope.launch {
            try {
                repository.deleteProject(id)
                refreshProjects()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Delete failed: ${t.message?.take(160)}"
            }
        }
    }

    fun importGs2(uri: Uri) {
        if (isImporting) return
        saveNowIfDirty()
        isImporting = true
        viewModelScope.launch {
            try {
                val (id, proj) = repository.importGs2FromUri(uri)
                resetProjectSession(id, proj)
                refreshSnapshots(id)
                screenStack = listOf(AppScreen.Workspace)
                refreshProjects()
                statusBanner = "Imported \"${proj.settings.project.name}\" (${proj.totalDrawnGlyphs} glyphs)"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Import failed: ${t.message?.take(220)}"
            } finally {
                isImporting = false
            }
        }
    }

    fun importAnyFile(@Suppress("UNUSED_PARAMETER") context: Context, uri: Uri) {
        if (isImporting) return
        saveNowIfDirty()
        isImporting = true
        statusBanner = "Importing font..."
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val (id, proj) = run {
                    val name = repository.queryDisplayName(uri).lowercase()
                    val bytes = repository.readBytesFromUri(uri)
                    val isZipMagic = bytes.size >= 4 &&
                        bytes[0] == 0x50.toByte() &&
                        bytes[1] == 0x4B.toByte() &&
                        bytes[2] == 0x03.toByte() &&
                        bytes[3] == 0x04.toByte()
                    val isUfoZip = name.endsWith(".ufo") || name.endsWith(".zip") || isZipMagic
                    val isGlyphs = name.endsWith(".glyphs")
                    val isFontBinary = name.endsWith(".ttf") || name.endsWith(".otf") || name.endsWith(".woff") || isFontMagic(bytes)
                    when {
                        isUfoZip -> {
                            val parsed = withContext(Dispatchers.Default) {
                                UfoGlyphsIO.importUfoZip(bytes)
                            }
                            repository.saveImportedProject(parsed)
                        }
                        isGlyphs -> {
                            val parsed = withContext(Dispatchers.Default) {
                                UfoGlyphsIO.importGlyphsFormat(bytes.toString(Charsets.UTF_8))
                            }
                            repository.saveImportedProject(parsed)
                        }
                        isFontBinary -> {
                            val fmt = detectFontFormat(name, bytes)
                            val res = FontFluxEngine.importFontBytes(app, bytes)
                            if (!res.ok) error(res.error.ifBlank { "Font parse failed" })
                            val snapshot = res.payload.ifBlank { res.format }
                            val parsed = withContext(Dispatchers.Default) {
                                FontFluxJsonImporter.toProject(snapshot, fmt)
                            }
                            repository.saveImportedProject(parsed)
                        }
                        else -> {
                            val parsed = withContext(Dispatchers.Default) {
                                val text = bytes.toString(Charsets.UTF_8)
                                com.glyphrstudio.mobile.core.model.Gs2Json.decode(text)
                            }
                            repository.saveImportedProject(parsed)
                        }
                    }
                }
                resetProjectSession(id, proj)
                refreshSnapshots(id)
                screenStack = listOf(AppScreen.Workspace)
                refreshProjects()
                val summaryParts = buildList {
                    add("${proj.totalDrawnGlyphs} glyphs")
                    if (proj.axes.isNotEmpty()) add("${proj.axes.size} axes")
                    if (proj.masters.isNotEmpty()) add("${proj.masters.size} masters")
                    if (proj.ligatures.isNotEmpty()) add("${proj.ligatures.size} liga")
                    if (proj.positionalAlternatives.isNotEmpty()) add("${proj.positionalAlternatives.size} pos")
                    if (proj.contextualAlternatives.isNotEmpty()) add("${proj.contextualAlternatives.size} calt")
                    if (proj.components.isNotEmpty()) add("${proj.components.size} comp")
                    if (proj.kerning.isNotEmpty()) add("${proj.kerning.size} kern")
                    if (proj.neography.anchors.isNotEmpty()) add("${proj.neography.anchors.values.sumOf { it.size }} anchors")
                }
                statusBanner = "Imported \"${proj.settings.project.name}\" (${summaryParts.joinToString(" · ")})"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Import failed: ${t.message?.take(220)}"
            } finally {
                isImporting = false
            }
        }
    }

    private fun detectFontFormat(lowerName: String, bytes: ByteArray): String = when {
        lowerName.endsWith(".otf") -> "otf"
        lowerName.endsWith(".woff") -> "woff"
        lowerName.endsWith(".ttf") -> "ttf"
        bytes.size >= 4 && bytes[0] == 'O'.code.toByte() && bytes[1] == 'T'.code.toByte() && bytes[2] == 'T'.code.toByte() && bytes[3] == 'O'.code.toByte() -> "otf"
        bytes.size >= 4 && bytes[0] == 'w'.code.toByte() && bytes[1] == 'O'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() -> "woff"
        else -> "ttf"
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

    fun compilePreviewTypeface(@Suppress("UNUSED_PARAMETER") context: Context) {
        val proj = currentProject ?: return
        val targetId = currentProjectId ?: return
        if (isCompilingPreview) return
        isCompilingPreview = true
        previewTypefaceError = null
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val (compiled, spec) = withContext(Dispatchers.Default) {
                    val c = Gs2ToFontFlux.compileProject(proj, "ttf")
                    c to Gs2ToFontFlux.buildSpecJson(proj, c, format = "ttf")
                }
                val res = FontFluxEngine.compileFontJson(app, spec, format = "ttf")
                if (currentProjectId != targetId) return@launch
                if (!res.ok) {
                    previewTypeface = null
                    previewTypefaceError = res.error.take(240)
                } else {
                    val file = repository.stagePreviewTtf(FontFluxEngine.decodeBytes(res))
                    val tf = Typeface.createFromFile(file)
                    if (currentProjectId != targetId) return@launch
                    previewTypeface = tf
                    val warn = if (compiled.diagnostics.isNotEmpty()) " · ${compiled.diagnostics.size} warning(s)" else ""
                    statusBanner = "HarfBuzz preview ready (${res.elapsedMs} ms$warn)"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (currentProjectId == targetId) {
                    previewTypeface = null
                    previewTypefaceError = t.message?.take(240) ?: "Failed to load typeface"
                }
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
        val canonicalId = if (itemId.startsWith("glyph-")) {
            parseCodePointToken(itemId.removePrefix("glyph-"))?.let(::canonicalGlyphId) ?: itemId
        } else itemId
        proj.getItem(canonicalId)?.let { return it }
        proj.getItem(itemId)?.let { return it }
        if (canonicalId.startsWith("glyph-")) {
            val created = GlyphData(id = canonicalId, advanceWidth = proj.settings.font.resolvedDefaultAdvanceWidth())
            updateProject { it.withUpdatedItem(created) }
            return created
        }
        return null
    }

    fun createComponent(name: String, initialShapes: List<GlyphShapeData> = emptyList(), advanceWidth: Double? = null): String? {
        val proj = currentProject ?: return null
        val slug = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "part" }
        var id = "comp-$slug-${UUID.randomUUID().toString().take(8)}"
        while (id in proj.components) {
            id = "comp-$slug-${UUID.randomUUID().toString().take(8)}"
        }
        val comp = GlyphData(
            id = id,
            name = name.trim().ifBlank { "Component ${proj.components.size + 1}" },
            advanceWidth = advanceWidth ?: proj.settings.font.resolvedDefaultAdvanceWidth(),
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
        if (pushHistory && prev != null && prev != updated) {
            historyFor(itemId).push(prev)
            historyVersion++
        }
        val nextProj = proj.withUpdatedItem(updated)
        val finalProj = if (pushHistory) {
            val (cascadedProj, changedIds) = MetricsOps.cascadeSidebearingLinks(nextProj, itemId)
            rebuildReverseLinks(cascadedProj)
            invalidateItemAndDependents(itemId)
            if (changedIds.isNotEmpty()) {
                invalidateItems(changedIds)
            }
            cascadedProj
        } else {
            invalidateItemAndDependents(itemId)
            nextProj
        }
        // Skip cancelling/launching autosave coroutine on every 120Hz drag move frame!
        updateProjectInternal({ finalProj }, scheduleSave = pushHistory)
    }

    fun applyAutoSpace(itemId: String) {
        val glyph = ensureGlyphExists(itemId) ?: return
        val proj = currentProject ?: return
        val updated = MetricsOps.autoSpaceGlyph(glyph, proj)
        if (updated == glyph) {
            statusBanner = if (glyph.shapes.isEmpty()) "Draw outlines before auto-spacing" else "Spacing unchanged"
            return
        }
        commitGlyphChange(itemId, updated)
        val afterProj = currentProject ?: proj
        val lsb = MetricsOps.computeLsb(updated, afterProj)?.roundToInt()
        val rsb = MetricsOps.computeRsb(updated, afterProj)?.roundToInt()
        val detail = if (lsb != null && rsb != null) " (LSB $lsb · RSB $rsb)" else ""
        statusBanner = "Auto-spaced ${updated.hexLabel}$detail"
    }

    fun setSidebearingLink(
        itemId: String,
        isLsb: Boolean,
        sourceId: String?,
        offset: Double = 0.0
    ): Boolean {
        val glyph = ensureGlyphExists(itemId) ?: return false
        val proj = currentProject ?: return false
        val sideLabel = if (isLsb) "LSB" else "RSB"
        if (sourceId == null) {
            val cleared = if (isLsb) glyph.copy(lsbLink = null) else glyph.copy(rsbLink = null)
            commitGlyphChange(itemId, cleared)
            statusBanner = "Unlinked $sideLabel for ${glyph.hexLabel}"
            return true
        }
        if (MetricsOps.wouldCreateSidebearingCycle(itemId, sourceId, isLsb, proj)) {
            statusBanner = "Can't link $sideLabel: would create a loop"
            return false
        }
        val source = proj.getItem(sourceId)
        if (source == null) {
            statusBanner = "Link source glyph not found"
            return false
        }
        val encoded = MetricsOps.formatSidebearingLink(sourceId, offset)
        val withLink = if (isLsb) glyph.copy(lsbLink = encoded) else glyph.copy(rsbLink = encoded)
        val sourceVal = if (isLsb) {
            MetricsOps.computeLsb(source, proj)
        } else {
            MetricsOps.computeRsb(source, proj)
        }
        val updated = if (sourceVal != null) {
            val targetVal = sourceVal + offset
            if (isLsb) MetricsOps.applyLsb(withLink, targetVal, proj)
            else MetricsOps.applyRsb(withLink, targetVal, proj)
        } else {
            withLink
        }
        commitGlyphChange(itemId, updated)
        val srcLabel = source.displayChar.ifBlank { source.hexLabel }
        val offRounded = (offset * 10.0).roundToInt() / 10.0
        val offTxt = when {
            offRounded == 0.0 -> ""
            offRounded == offRounded.roundToInt().toDouble() -> {
                val i = offRounded.roundToInt()
                if (i > 0) "+$i" else "$i"
            }
            else -> if (offRounded > 0.0) "+$offRounded" else "$offRounded"
        }
        statusBanner = "Linked $sideLabel to =$srcLabel$offTxt"
        return true
    }

    fun markDirtyAndScheduleSave() {
        dirty = true
        scheduleAutosave()
    }

    fun undoActiveGlyph(itemId: String) {
        val proj = currentProject ?: return
        val current = proj.getItem(itemId) ?: return
        val prev = historyFor(itemId).undo(current) ?: return
        if (prev.id != itemId) {
            historyFor(itemId).clear()
            historyVersion++
            return
        }
        val nextProj = proj.withUpdatedItem(prev)
        rebuildReverseLinks(nextProj)
        invalidateItemAndDependents(itemId)
        historyVersion++
        updateProject { nextProj }
    }

    fun redoActiveGlyph(itemId: String) {
        val proj = currentProject ?: return
        val current = proj.getItem(itemId) ?: return
        val next = historyFor(itemId).redo(current) ?: return
        if (next.id != itemId) {
            historyFor(itemId).clear()
            historyVersion++
            return
        }
        val nextProj = proj.withUpdatedItem(next)
        rebuildReverseLinks(nextProj)
        invalidateItemAndDependents(itemId)
        historyVersion++
        updateProject { nextProj }
    }

    fun createPositionalForms(baseCodePoints: List<Int>, positions: List<String> = listOf("initial", "medial", "final", "isolated")): Int {
        val proj = currentProject ?: return 0
        var next = proj
        val createdIds = mutableListOf<String>()
        for (cp in baseCodePoints.distinct()) {
            if (cp !in 1..0x10FFFF) continue
            val hex = "0x${cp.toString(16).uppercase()}"
            val baseGlyph = next.glyphs["glyph-$hex"]
            for (position in positions) {
                val tag = ScriptShaper.normalizeTag(position)
                val alreadyExists = next.positionalAlternatives.values.any {
                    val pos = it.positional
                    pos != null && pos.target == cp && ScriptShaper.normalizeTag(pos.position) == tag
                }
                if (alreadyExists) continue
                val id = "pos-$hex-$tag"
                val created = GlyphData(
                    id = id,
                    advanceWidth = baseGlyph?.advanceWidth ?: next.settings.font.resolvedDefaultAdvanceWidth(),
                    shapes = baseGlyph?.shapes.orEmpty(),
                    positional = PositionalRuleData(target = cp, position = position)
                )
                next = next.withUpdatedItem(created)
                createdIds += id
            }
        }
        if (createdIds.isNotEmpty()) {
            rebuildReverseLinks(next)
            invalidateItems(createdIds)
            updateProject { next }
        }
        return createdIds.size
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
            if (currentScreen == AppScreen.Draw(existing.id)) return
            screenStack = screenStack.dropLastWhile { it is AppScreen.Draw } + AppScreen.Draw(existing.id)
            historyVersion++
            return
        }
        val hex = "0x${baseCodePoint.toString(16).uppercase()}"
        val id = "pos-$hex-$tag"
        val baseGlyph = proj.glyphs["glyph-$hex"]
        val created = GlyphData(
            id = id,
            advanceWidth = baseGlyph?.advanceWidth ?: proj.settings.font.resolvedDefaultAdvanceWidth(),
            shapes = baseGlyph?.shapes.orEmpty(),
            positional = PositionalRuleData(target = baseCodePoint, position = position)
        )
        updateProject {
            val next = it.withUpdatedItem(created)
            rebuildReverseLinks(next)
            next
        }
        invalidateItemAndDependents(id)
        screenStack = screenStack.dropLastWhile { it is AppScreen.Draw } + AppScreen.Draw(id)
        historyVersion++
    }

    /** Sets advance width on all existing glyphs, ligatures, positional, and contextual items (and stores it as default). */
    fun applyAdvanceWidthToAll(advance: Double) {
        val proj = currentProject ?: return
        val clamped = advance.coerceIn(0.0, 65535.0)
        val count = proj.glyphs.size + proj.ligatures.size + proj.positionalAlternatives.size + proj.contextualAlternatives.size
        updateProject { cur ->
            cur.copy(
                settings = cur.settings.copy(
                    font = cur.settings.font.copy(defaultAdvanceWidth = clamped.toInt())
                ),
                glyphs = cur.glyphs.mapValues { (_, v) -> v.copy(advanceWidth = clamped) },
                ligatures = cur.ligatures.mapValues { (_, v) -> v.copy(advanceWidth = clamped) },
                positionalAlternatives = cur.positionalAlternatives.mapValues { (_, v) -> v.copy(advanceWidth = clamped) },
                contextualAlternatives = cur.contextualAlternatives.mapValues { (_, v) -> v.copy(advanceWidth = clamped) }
            )
        }
        statusBanner = "Set advance width to ${clamped.toInt()} on $count items"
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
        persistScope.launch {
            try {
                repository.saveProjectAtomic(id, proj)
            } catch (t: Throwable) {
                withContext(Dispatchers.Main.immediate) {
                    if (currentProjectId == id) {
                        dirty = true
                        statusBanner = "Save failed: ${t.message?.take(160)}"
                    }
                }
            }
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

    private data class ExportPayload(
        val bytes: ByteArray,
        val mimeType: String,
        val fileExtension: String,
        val elapsedMs: Long?,
        val warningCount: Int
    )

    private suspend fun buildExportPayload(
        app: Application,
        proj: GlyphrProject,
        format: String
    ): ExportPayload {
        val fmt = format.lowercase()
        return when (fmt) {
            "ufo" -> {
                val bytes = withContext(Dispatchers.Default) {
                    UfoGlyphsIO.exportUfoZip(proj)
                }
                ExportPayload(bytes, "application/zip", "ufo.zip", null, 0)
            }
            "glyphs" -> {
                val bytes = withContext(Dispatchers.Default) {
                    UfoGlyphsIO.exportGlyphsFormat(proj).toByteArray(Charsets.UTF_8)
                }
                ExportPayload(bytes, "text/plain", "glyphs", null, 0)
            }
            else -> {
                val engineFmt = if (fmt == "woff2") "ttf" else fmt
                val (compiled, spec) = withContext(Dispatchers.Default) {
                    val c = Gs2ToFontFlux.compileProject(proj, engineFmt)
                    c to Gs2ToFontFlux.buildSpecJson(proj, c, format = engineFmt)
                }
                val res = FontFluxEngine.compileFontJson(app, spec, format = engineFmt)
                if (!res.ok) error(res.error.take(220))
                val rawBytes = FontFluxEngine.decodeBytes(res)
                val finalBytes = withContext(Dispatchers.Default) {
                    val hinted = if (engineFmt == "ttf" && proj.settings.app.exportAutoHint) {
                        val profile = analyzeHinting(proj)
                        injectGaspTable(rawBytes, profile.gaspRanges)
                    } else {
                        rawBytes
                    }
                    if (fmt == "woff2") Woff2Encoder.encodeWoff2(hinted) else hinted
                }
                val mime = when (fmt) {
                    "otf" -> "font/otf"
                    "woff" -> "font/woff"
                    "woff2" -> "font/woff2"
                    else -> "font/ttf"
                }
                ExportPayload(finalBytes, mime, fmt, res.elapsedMs, compiled.diagnostics.size)
            }
        }
    }

    fun exportAndShareFont(@Suppress("UNUSED_PARAMETER") context: Context, format: String) {
        val proj = currentProject ?: return
        if (isExporting) return
        val fmt = format.lowercase()
        isExporting = true
        statusBanner = "Compiling ${fmt.uppercase()}..."
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val payload = buildExportPayload(app, proj, fmt)
                val safeName = proj.settings.font.family.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Script" }
                val fileName = "$safeName.${payload.fileExtension}"
                val file = repository.stageExportFile(fileName, payload.bytes)
                if (fmt == "ttf" || fmt == "otf") {
                    val tfCheck = runCatching { Typeface.createFromFile(file) }
                    if (tfCheck.isFailure) {
                        statusBanner = "Export warning: Typeface validation failed (${tfCheck.exceptionOrNull()?.message?.take(120)})"
                        return@launch
                    }
                }
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = payload.mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(share, "Export $fileName").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                app.startActivity(chooser)
                val timePart = payload.elapsedMs?.let { " · $it ms" } ?: ""
                val warn = if (payload.warningCount > 0) " · ${payload.warningCount} warning(s)" else ""
                statusBanner = "Exported $fileName (${payload.bytes.size} bytes$timePart$warn)"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Export failed: ${t.message?.take(220)}"
            } finally {
                isExporting = false
            }
        }
    }

    fun exportGs2ToUri(uri: Uri) {
        val proj = currentProject ?: return
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.Default) {
                    com.glyphrstudio.mobile.core.model.Gs2Json.encode(proj).toByteArray(Charsets.UTF_8)
                }
                repository.writeBytesToUri(uri, bytes)
                statusBanner = "Saved .gs2 project (${bytes.size} bytes)"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Save failed: ${t.message?.take(180)}"
            }
        }
    }

    fun exportFontToUri(@Suppress("UNUSED_PARAMETER") context: Context, uri: Uri, format: String) {
        val proj = currentProject ?: return
        if (isExporting) return
        val fmt = format.lowercase()
        isExporting = true
        statusBanner = "Compiling ${fmt.uppercase()}..."
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val payload = buildExportPayload(app, proj, fmt)
                if (fmt == "ttf" || fmt == "otf") {
                    var tfFailure: Throwable? = null
                    repository.withTempFontFile(fmt, payload.bytes) { tmp ->
                        tfFailure = runCatching { Typeface.createFromFile(tmp) }.exceptionOrNull()
                    }
                    if (tfFailure != null) {
                        statusBanner = "Export failed Typeface check: ${tfFailure?.message?.take(140)}"
                        return@launch
                    }
                }
                repository.writeBytesToUri(uri, payload.bytes)
                val timePart = payload.elapsedMs?.let { " · $it ms" } ?: ""
                val warn = if (payload.warningCount > 0) " · ${payload.warningCount} warning(s)" else ""
                statusBanner = "Saved .${payload.fileExtension} (${payload.bytes.size} bytes$timePart$warn)"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Export failed: ${t.message?.take(220)}"
            } finally {
                isExporting = false
            }
        }
    }

    fun exportVariableFontToUri(@Suppress("UNUSED_PARAMETER") context: Context, uri: Uri) {
        val proj = currentProject ?: return
        if (isExporting) return
        isExporting = true
        statusBanner = "Compiling variable TTF..."
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val (compiled, spec) = withContext(Dispatchers.Default) {
                    val c = Gs2ToFontFlux.compileProject(proj, "ttf")
                    c to Gs2ToFontFlux.buildSpecJson(proj, c, format = "ttf")
                }
                val res = FontFluxEngine.compileFontJson(app, spec, format = "ttf")
                if (!res.ok) {
                    statusBanner = "Export failed: ${res.error.take(220)}"
                    return@launch
                }
                val bytes = withContext(Dispatchers.Default) {
                    var out = injectVariableTables(FontFluxEngine.decodeBytes(res), proj, compiled)
                    if (proj.settings.app.exportAutoHint) {
                        val profile = analyzeHinting(proj)
                        out = injectGaspTable(out, profile.gaspRanges)
                    }
                    out
                }
                var tfFailure: Throwable? = null
                repository.withTempFontFile("ttf", bytes) { tmp ->
                    tfFailure = runCatching { Typeface.createFromFile(tmp) }.exceptionOrNull()
                }
                if (tfFailure != null) {
                    statusBanner = "Export failed Typeface check: ${tfFailure?.message?.take(140)}"
                    return@launch
                }
                repository.writeBytesToUri(uri, bytes)
                val warn = if (compiled.diagnostics.isNotEmpty()) " · ${compiled.diagnostics.size} warning(s)" else ""
                statusBanner = "Saved variable TTF (${bytes.size} bytes · ${res.elapsedMs} ms$warn)"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Export failed: ${t.message?.take(220)}"
            } finally {
                isExporting = false
            }
        }
    }

    fun exportStaticInstanceToUri(
        @Suppress("UNUSED_PARAMETER") context: Context,
        uri: Uri,
        location: Map<String, Double>,
        instanceName: String
    ) {
        val proj = currentProject ?: return
        if (isExporting) return
        isExporting = true
        val label = instanceName.ifBlank { "Instance" }
        statusBanner = "Compiling $label TTF..."
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                val (instProj, compiled, spec) = withContext(Dispatchers.Default) {
                    val inst = instantiateStaticProject(proj, location, instanceName)
                    val c = Gs2ToFontFlux.compileProject(inst, "ttf")
                    Triple(inst, c, Gs2ToFontFlux.buildSpecJson(inst, c, format = "ttf"))
                }
                val res = FontFluxEngine.compileFontJson(app, spec, format = "ttf")
                if (!res.ok) {
                    statusBanner = "Export failed: ${res.error.take(220)}"
                    return@launch
                }
                val rawBytes = FontFluxEngine.decodeBytes(res)
                val bytes = if (instProj.settings.app.exportAutoHint) {
                    withContext(Dispatchers.Default) {
                        val profile = analyzeHinting(instProj)
                        injectGaspTable(rawBytes, profile.gaspRanges)
                    }
                } else {
                    rawBytes
                }
                var tfFailure: Throwable? = null
                repository.withTempFontFile("ttf", bytes) { tmp ->
                    tfFailure = runCatching { Typeface.createFromFile(tmp) }.exceptionOrNull()
                }
                if (tfFailure != null) {
                    statusBanner = "Export failed Typeface check: ${tfFailure?.message?.take(140)}"
                    return@launch
                }
                repository.writeBytesToUri(uri, bytes)
                val warn = if (compiled.diagnostics.isNotEmpty()) " · ${compiled.diagnostics.size} warning(s)" else ""
                statusBanner = "Saved $label TTF (${bytes.size} bytes · ${res.elapsedMs} ms$warn)"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Export failed: ${t.message?.take(220)}"
            } finally {
                isExporting = false
            }
        }
    }

    fun saveNamedSnapshot(name: String) {
        val id = currentProjectId ?: return
        val proj = currentProject ?: return
        viewModelScope.launch {
            try {
                val info = repository.saveSnapshot(id, name, proj)
                if (currentProjectId == id) {
                    snapshots = repository.listSnapshots(id)
                }
                statusBanner = "Saved snapshot \"${info.name}\""
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Snapshot failed: ${t.message?.take(160)}"
            }
        }
    }

    fun restoreSnapshot(info: SnapshotInfo) {
        val id = currentProjectId ?: return
        viewModelScope.launch {
            try {
                val loaded = repository.loadSnapshot(id, info.fileName)
                if (loaded == null) {
                    statusBanner = "Could not load snapshot."
                    return@launch
                }
                if (currentProjectId != id) return@launch
                resetProjectSession(id, loaded)
                repository.saveProjectAtomic(id, loaded)
                if (currentProjectId == id) {
                    snapshots = repository.listSnapshots(id)
                }
                refreshProjects()
                statusBanner = "Restored snapshot \"${info.name}\""
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Restore failed: ${t.message?.take(160)}"
            }
        }
    }

    fun deleteSnapshot(info: SnapshotInfo) {
        val id = currentProjectId ?: return
        viewModelScope.launch {
            try {
                repository.deleteSnapshot(id, info.fileName)
                if (currentProjectId == id) {
                    snapshots = repository.listSnapshots(id)
                }
                statusBanner = "Deleted snapshot \"${info.name}\""
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                statusBanner = "Delete snapshot failed: ${t.message?.take(160)}"
            }
        }
    }

    suspend fun loadSnapshotProject(info: SnapshotInfo): GlyphrProject? {
        val id = currentProjectId ?: return null
        return repository.loadSnapshot(id, info.fileName)
    }
}
