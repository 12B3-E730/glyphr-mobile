package com.glyphrstudio.mobile.data

import android.content.Context
import android.net.Uri
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.Gs2Json
import com.glyphrstudio.mobile.core.model.ScriptTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
private data class CachedSummary(
    val id: String,
    val name: String,
    val scriptType: String,
    val direction: String,
    val drawnCount: Int,
    val updatedAtMs: Long
)

data class ProjectSummary(
    val id: String,
    val name: String,
    val scriptType: String,
    val direction: String,
    val drawnCount: Int,
    val updatedAtMs: Long,
    val file: File
)

/**
 * Crash-proof atomic .gs2 file repository with a lightweight metadata index
 * so Home screen loading doesn't re-parse megabytes of glyph paths.
 */
class ProjectRepository(private val context: Context) {

    private val indexCodec = Json { ignoreUnknownKeys = true }

    private val projectsDir: File by lazy {
        File(context.filesDir, "projects").apply { mkdirs() }
    }

    private val indexFile: File by lazy {
        File(projectsDir, "_index.json")
    }

    private val exportCacheDir: File by lazy {
        File(context.cacheDir, "exports").apply { mkdirs() }
    }

    private fun readIndex(): MutableMap<String, CachedSummary> {
        if (!indexFile.exists()) return mutableMapOf()
        return runCatching {
            val list = indexCodec.decodeFromString<List<CachedSummary>>(indexFile.readText(Charsets.UTF_8))
            list.associateBy { it.id }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun writeIndex(map: Map<String, CachedSummary>) {
        runCatching {
            val tmp = File(projectsDir, "_index.json.tmp")
            tmp.writeText(indexCodec.encodeToString(map.values.toList()), Charsets.UTF_8)
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    suspend fun listProjects(): List<ProjectSummary> = withContext(Dispatchers.IO) {
        val index = readIndex()
        var dirty = false
        val files = projectsDir.listFiles { f -> f.isFile && f.extension == "gs2" }.orEmpty()
        val liveIds = mutableSetOf<String>()
        val result = files.mapNotNull { file ->
            val id = file.nameWithoutExtension
            liveIds += id
            val mod = file.lastModified()
            val cached = index[id]
            if (cached != null && cached.updatedAtMs == mod) {
                ProjectSummary(
                    id = id,
                    name = cached.name,
                    scriptType = cached.scriptType,
                    direction = cached.direction,
                    drawnCount = cached.drawnCount,
                    updatedAtMs = mod,
                    file = file
                )
            } else {
                runCatching {
                    val proj = Gs2Json.decode(file.readText(Charsets.UTF_8))
                    val entry = CachedSummary(
                        id = id,
                        name = proj.settings.project.name.ifBlank { id },
                        scriptType = proj.neography.scriptType,
                        direction = proj.neography.writingDirection.name,
                        drawnCount = proj.totalDrawnGlyphs,
                        updatedAtMs = mod
                    )
                    index[id] = entry
                    dirty = true
                    ProjectSummary(id, entry.name, entry.scriptType, entry.direction, entry.drawnCount, mod, file)
                }.getOrNull()
            }
        }.sortedByDescending { it.updatedAtMs }
        if (index.keys.retainAll(liveIds)) dirty = true
        if (dirty) writeIndex(index)
        result
    }

    suspend fun loadProject(id: String): GlyphrProject? = withContext(Dispatchers.IO) {
        val file = File(projectsDir, "$id.gs2")
        if (!file.exists()) return@withContext null
        runCatching { Gs2Json.decode(file.readText(Charsets.UTF_8)) }.getOrNull()
    }

    suspend fun saveProjectAtomic(id: String, project: GlyphrProject): File =
        withContext(Dispatchers.IO) {
            val safeId = sanitizeId(id)
            val target = File(projectsDir, "$safeId.gs2")
            val tmp = File(projectsDir, "$safeId.gs2.tmp")
            val jsonText = Gs2Json.encode(project)
            FileOutputStream(tmp).use { out ->
                out.write(jsonText.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val index = readIndex()
            index[safeId] = CachedSummary(
                id = safeId,
                name = project.settings.project.name.ifBlank { safeId },
                scriptType = project.neography.scriptType,
                direction = project.neography.writingDirection.name,
                drawnCount = project.totalDrawnGlyphs,
                updatedAtMs = target.lastModified()
            )
            writeIndex(index)
            target
        }

    suspend fun createProject(name: String, template: ScriptTemplate): Pair<String, GlyphrProject> {
        val proj = GlyphrProject.fromTemplate(name, template)
        val id = proj.settings.project.id
        saveProjectAtomic(id, proj)
        return id to proj
    }

    suspend fun deleteProject(id: String): Boolean = withContext(Dispatchers.IO) {
        val safeId = sanitizeId(id)
        val ok = File(projectsDir, "$safeId.gs2").delete()
        val index = readIndex()
        if (index.remove(safeId) != null) writeIndex(index)
        ok
    }

    suspend fun renameProject(id: String, newName: String): GlyphrProject? {
        val loaded = loadProject(id) ?: return null
        val clean = newName.trim().ifBlank { loaded.settings.project.name }
        val updated = loaded.copy(
            settings = loaded.settings.copy(
                project = loaded.settings.project.copy(name = clean),
                font = loaded.settings.font.copy(family = clean)
            )
        )
        saveProjectAtomic(id, updated)
        return updated
    }

    suspend fun duplicateProject(id: String): Pair<String, GlyphrProject>? {
        val loaded = loadProject(id) ?: return null
        val newId = "g2_DUP_${System.currentTimeMillis() % 1000000}"
        val copyName = "${loaded.settings.project.name} Copy"
        val dup = loaded.copy(
            settings = loaded.settings.copy(
                project = loaded.settings.project.copy(name = copyName, id = newId),
                font = loaded.settings.font.copy(family = copyName)
            )
        )
        saveProjectAtomic(newId, dup)
        return newId to dup
    }

    suspend fun importGs2FromUri(uri: Uri): Pair<String, GlyphrProject> = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Could not open selected file.")
        val project = Gs2Json.decode(text)
        val baseId = sanitizeId(project.settings.project.id.ifBlank { "imp_${System.currentTimeMillis()}" })
        saveProjectAtomic(baseId, project)
        baseId to project
    }

    suspend fun saveImportedProject(project: GlyphrProject): Pair<String, GlyphrProject> {
        val baseId = sanitizeId(project.settings.project.id.ifBlank { "imp_${System.currentTimeMillis()}" })
        saveProjectAtomic(baseId, project)
        return baseId to project
    }

    suspend fun readBytesFromUri(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected file.")
    }

    fun queryDisplayName(uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull().orEmpty()
    }

    suspend fun stagePreviewTtf(bytes: ByteArray): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "preview").apply { mkdirs() }
        val file = File(dir, "live_preview_${System.currentTimeMillis()}.ttf")
        // Keep only the latest preview file
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
        }
        file
    }

    suspend fun writeBytesToUri(uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: error("Could not write to destination.")
    }

    suspend fun stageExportFile(fileName: String, bytes: ByteArray): File = withContext(Dispatchers.IO) {
        val file = File(exportCacheDir, fileName)
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
        }
        file
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "script_${System.currentTimeMillis()}" }
}
