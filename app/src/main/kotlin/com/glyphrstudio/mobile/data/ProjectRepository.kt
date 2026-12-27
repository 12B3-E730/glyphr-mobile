package com.glyphrstudio.mobile.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.glyphrstudio.mobile.core.model.FontMeta
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.Gs2Json
import com.glyphrstudio.mobile.core.model.ScriptTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@Serializable
private data class CachedSummary(
    val id: String,
    val name: String,
    val direction: String,
    val drawnCount: Int,
    val updatedAtMs: Long
)

data class ProjectSummary(
    val id: String,
    val name: String,
    val direction: String,
    val drawnCount: Int,
    val updatedAtMs: Long,
    val file: File
)

data class SnapshotInfo(
    val fileName: String,
    val name: String,
    val timestampMs: Long,
    val drawnCount: Int,
    val byteSize: Long
)

@Serializable
private data class SnapshotMeta(
    val fileName: String,
    val name: String,
    val timestampMs: Long,
    val drawnCount: Int,
    val byteSize: Long
)

/**
 * Crash-proof atomic .gs2 file repository with a lightweight metadata index
 * so Home screen loading doesn't re-parse megabytes of glyph paths.
 */
class ProjectRepository(private val context: Context) {

    private val indexCodec = Json { ignoreUnknownKeys = true }
    private val ioMutex = Mutex()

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
        val tmp = File(projectsDir, "_index_${UUID.randomUUID()}.json.tmp")
        runCatching {
            tmp.writeText(indexCodec.encodeToString(map.values.toList()), Charsets.UTF_8)
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
            }
        }.onFailure {
            Log.w("ProjectRepository", "Failed to write project index", it)
        }
        tmp.delete()
    }

    suspend fun listProjects(): List<ProjectSummary> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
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
                            direction = proj.neography.writingDirection.name,
                            drawnCount = proj.totalDrawnGlyphs,
                            updatedAtMs = mod
                        )
                        index[id] = entry
                        dirty = true
                        ProjectSummary(id, entry.name, entry.direction, entry.drawnCount, mod, file)
                    }.onFailure {
                        Log.w("ProjectRepository", "Unreadable project file ${file.name}", it)
                    }.getOrNull()
                }
            }.sortedByDescending { it.updatedAtMs }
            if (index.keys.retainAll(liveIds)) dirty = true
            if (dirty) writeIndex(index)
            result
        }
    }

    suspend fun loadProject(id: String): GlyphrProject? = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val safeId = sanitizeId(id)
            val file = File(projectsDir, "$safeId.gs2")
            if (!file.exists()) return@withLock null
            runCatching { Gs2Json.decode(file.readText(Charsets.UTF_8)) }
                .onFailure { Log.w("ProjectRepository", "Failed to load $safeId.gs2", it) }
                .getOrNull()
        }
    }

    suspend fun saveProjectAtomic(id: String, project: GlyphrProject): File =
        withContext(Dispatchers.IO + NonCancellable) {
            ioMutex.withLock {
                saveProjectAtomicLocked(id, project)
            }
        }

    private fun saveProjectAtomicLocked(id: String, project: GlyphrProject): File {
        val safeId = sanitizeId(id)
        val target = File(projectsDir, "$safeId.gs2")
        val tmp = File(projectsDir, "${safeId}_${UUID.randomUUID()}.gs2.tmp")
        val jsonText = Gs2Json.encode(project)
        try {
            FileOutputStream(tmp).use { out ->
                out.write(jsonText.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
            }
        } finally {
            tmp.delete()
        }
        val index = readIndex()
        index[safeId] = CachedSummary(
            id = safeId,
            name = project.settings.project.name.ifBlank { safeId },
            direction = project.neography.writingDirection.name,
            drawnCount = project.totalDrawnGlyphs,
            updatedAtMs = target.lastModified()
        )
        writeIndex(index)
        return target
    }

    private fun allocateUniqueIdLocked(base: String): String {
        val safeBase = sanitizeId(base)
        if (!File(projectsDir, "$safeBase.gs2").exists()) return safeBase
        var suffix = 2
        while (File(projectsDir, "${safeBase}_$suffix.gs2").exists()) {
            suffix++
        }
        return "${safeBase}_$suffix"
    }

    suspend fun createProject(
        name: String,
        template: ScriptTemplate,
        fontMetrics: FontMeta? = null
    ): Pair<String, GlyphrProject> =
        withContext(Dispatchers.IO + NonCancellable) {
            ioMutex.withLock {
                val raw = GlyphrProject.fromTemplate(name, template, fontMetrics)
                val id = allocateUniqueIdLocked(raw.settings.project.id)
                val proj = if (id == raw.settings.project.id) raw else raw.copy(
                    settings = raw.settings.copy(project = raw.settings.project.copy(id = id))
                )
                saveProjectAtomicLocked(id, proj)
                id to proj
            }
        }

    suspend fun deleteProject(id: String): Boolean = withContext(Dispatchers.IO + NonCancellable) {
        ioMutex.withLock {
            val safeId = sanitizeId(id)
            val ok = File(projectsDir, "$safeId.gs2").delete()
            val snapDir = snapshotsDirFor(safeId)
            if (snapDir.exists()) snapDir.deleteRecursively()
            val index = readIndex()
            if (index.remove(safeId) != null) writeIndex(index)
            ok
        }
    }

    private fun snapshotsDirFor(projectId: String): File =
        File(projectsDir, "${sanitizeId(projectId)}_snapshots")

    private fun isSafeSnapshotFileName(fileName: String): Boolean =
        fileName.isNotEmpty() &&
            fileName == File(fileName).name &&
            fileName.endsWith(".gs2") &&
            !fileName.contains('/') &&
            !fileName.contains('\\') &&
            !fileName.contains("..")

    private fun readSnapshotMeta(dir: File): MutableMap<String, SnapshotMeta> {
        val metaFile = File(dir, "_meta.json")
        if (!metaFile.exists()) return mutableMapOf()
        return runCatching {
            val list = indexCodec.decodeFromString<List<SnapshotMeta>>(metaFile.readText(Charsets.UTF_8))
            list.associateBy { it.fileName }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun writeSnapshotMeta(dir: File, map: Map<String, SnapshotMeta>) {
        val metaFile = File(dir, "_meta.json")
        val tmp = File(dir, "_meta_${UUID.randomUUID()}.json.tmp")
        runCatching {
            tmp.writeText(indexCodec.encodeToString(map.values.toList()), Charsets.UTF_8)
            if (!tmp.renameTo(metaFile)) {
                tmp.copyTo(metaFile, overwrite = true)
            }
        }.onFailure {
            Log.w("ProjectRepository", "Failed to write snapshot metadata", it)
        }
        tmp.delete()
    }

    suspend fun saveSnapshot(
        projectId: String,
        name: String,
        project: GlyphrProject
    ): SnapshotInfo = withContext(Dispatchers.IO + NonCancellable) {
        ioMutex.withLock {
            val dir = snapshotsDirFor(projectId).apply { mkdirs() }
            val ts = System.currentTimeMillis()
            val displayName = name.trim().ifBlank { "Snapshot" }
            val slug = displayName
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(40)
                .ifBlank { "snapshot" }
            var fileName = "${ts}_${slug}.gs2"
            var target = File(dir, fileName)
            var suffix = 2
            while (target.exists()) {
                fileName = "${ts}_${slug}_$suffix.gs2"
                target = File(dir, fileName)
                suffix++
            }
            val tmp = File(dir, "${fileName}_${UUID.randomUUID()}.tmp")
            val bytes = Gs2Json.encode(project).toByteArray(Charsets.UTF_8)
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(bytes)
                    out.flush()
                    out.fd.sync()
                }
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                }
            } finally {
                tmp.delete()
            }
            val meta = SnapshotMeta(
                fileName = fileName,
                name = displayName,
                timestampMs = ts,
                drawnCount = project.totalDrawnGlyphs,
                byteSize = target.length()
            )
            val allMeta = readSnapshotMeta(dir)
            allMeta[fileName] = meta
            writeSnapshotMeta(dir, allMeta)
            SnapshotInfo(
                fileName = meta.fileName,
                name = meta.name,
                timestampMs = meta.timestampMs,
                drawnCount = meta.drawnCount,
                byteSize = meta.byteSize
            )
        }
    }

    suspend fun listSnapshots(projectId: String): List<SnapshotInfo> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val dir = snapshotsDirFor(projectId)
            if (!dir.exists() || !dir.isDirectory) return@withLock emptyList()
            val metaMap = readSnapshotMeta(dir)
            var dirty = false
            val files = dir.listFiles { f -> f.isFile && f.extension == "gs2" }.orEmpty()
            val liveNames = mutableSetOf<String>()
            val result = files.mapNotNull { file ->
                val fName = file.name
                liveNames += fName
                val size = file.length()
                val cached = metaMap[fName]
                if (cached != null && cached.byteSize == size) {
                    SnapshotInfo(
                        fileName = cached.fileName,
                        name = cached.name,
                        timestampMs = cached.timestampMs,
                        drawnCount = cached.drawnCount,
                        byteSize = size
                    )
                } else {
                    val base = file.nameWithoutExtension
                    val tsPrefix = base.substringBefore('_').toLongOrNull() ?: file.lastModified()
                    val fallbackName = base.substringAfter('_', base).replace('_', ' ').ifBlank { "Snapshot" }
                    val drawn = runCatching {
                        Gs2Json.decode(file.readText(Charsets.UTF_8)).totalDrawnGlyphs
                    }.getOrDefault(0)
                    val entry = SnapshotMeta(
                        fileName = fName,
                        name = cached?.name ?: fallbackName,
                        timestampMs = cached?.timestampMs ?: tsPrefix,
                        drawnCount = drawn,
                        byteSize = size
                    )
                    metaMap[fName] = entry
                    dirty = true
                    SnapshotInfo(entry.fileName, entry.name, entry.timestampMs, entry.drawnCount, entry.byteSize)
                }
            }.sortedByDescending { it.timestampMs }
            if (metaMap.keys.retainAll(liveNames)) dirty = true
            if (dirty) writeSnapshotMeta(dir, metaMap)
            result
        }
    }

    suspend fun loadSnapshot(projectId: String, fileName: String): GlyphrProject? = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (!isSafeSnapshotFileName(fileName)) return@withLock null
            val dir = snapshotsDirFor(projectId)
            val file = File(dir, fileName)
            if (!file.exists() || !file.isFile) return@withLock null
            runCatching { Gs2Json.decode(file.readText(Charsets.UTF_8)) }
                .onFailure { Log.w("ProjectRepository", "Failed to load snapshot $fileName", it) }
                .getOrNull()
        }
    }

    suspend fun deleteSnapshot(projectId: String, fileName: String): Boolean =
        withContext(Dispatchers.IO + NonCancellable) {
            ioMutex.withLock {
                if (!isSafeSnapshotFileName(fileName)) return@withLock false
                val dir = snapshotsDirFor(projectId)
                val file = File(dir, fileName)
                val deleted = file.delete()
                if (dir.exists()) {
                    val metaMap = readSnapshotMeta(dir)
                    if (metaMap.remove(fileName) != null) writeSnapshotMeta(dir, metaMap)
                }
                deleted
            }
        }

    suspend fun renameProject(id: String, newName: String): GlyphrProject? =
        withContext(Dispatchers.IO + NonCancellable) {
            ioMutex.withLock {
                val safeId = sanitizeId(id)
                val file = File(projectsDir, "$safeId.gs2")
                if (!file.exists()) return@withLock null
                val loaded = runCatching { Gs2Json.decode(file.readText(Charsets.UTF_8)) }.getOrNull()
                    ?: return@withLock null
                val clean = newName.trim().ifBlank { loaded.settings.project.name }
                val updated = loaded.copy(
                    settings = loaded.settings.copy(
                        project = loaded.settings.project.copy(name = clean),
                        font = loaded.settings.font.copy(family = clean)
                    )
                )
                saveProjectAtomicLocked(safeId, updated)
                updated
            }
        }

    suspend fun duplicateProject(id: String): Pair<String, GlyphrProject>? =
        withContext(Dispatchers.IO + NonCancellable) {
            ioMutex.withLock {
                val safeId = sanitizeId(id)
                val file = File(projectsDir, "$safeId.gs2")
                if (!file.exists()) return@withLock null
                val loaded = runCatching { Gs2Json.decode(file.readText(Charsets.UTF_8)) }.getOrNull()
                    ?: return@withLock null
                val newId = allocateUniqueIdLocked("g2_DUP_${UUID.randomUUID().toString().take(8)}")
                val copyName = "${loaded.settings.project.name} Copy"
                val dup = loaded.copy(
                    settings = loaded.settings.copy(
                        project = loaded.settings.project.copy(name = copyName, id = newId),
                        font = loaded.settings.font.copy(family = copyName)
                    )
                )
                saveProjectAtomicLocked(newId, dup)
                newId to dup
            }
        }

    suspend fun importGs2FromUri(uri: Uri): Pair<String, GlyphrProject> = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Could not open selected file.")
        val raw = Gs2Json.decode(text)
        saveImportedProject(raw)
    }

    suspend fun saveImportedProject(project: GlyphrProject): Pair<String, GlyphrProject> =
        withContext(Dispatchers.IO + NonCancellable) {
            ioMutex.withLock {
                val uniqueId = allocateUniqueIdLocked(project.settings.project.id.ifBlank { "imp_${UUID.randomUUID().toString().take(8)}" })
                val updated = if (uniqueId == project.settings.project.id) project else project.copy(
                    settings = project.settings.copy(project = project.settings.project.copy(id = uniqueId))
                )
                saveProjectAtomicLocked(uniqueId, updated)
                uniqueId to updated
            }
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
        val file = File.createTempFile("live_preview_", ".ttf", dir)
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
        }
        // Clean older preview files without deleting the one we just wrote
        dir.listFiles()?.forEach { f ->
            if (f != file) runCatching { f.delete() }
        }
        file
    }

    suspend fun withTempFontFile(format: String, bytes: ByteArray, block: (File) -> Unit) =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "validate").apply { mkdirs() }
            val ext = format.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "ttf" }
            val file = File.createTempFile("check_", ".$ext", dir)
            try {
                FileOutputStream(file).use { out ->
                    out.write(bytes)
                    out.flush()
                }
                block(file)
            } finally {
                runCatching { file.delete() }
            }
        }

    suspend fun writeBytesToUri(uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: context.contentResolver.openOutputStream(uri, "w")
            ?: error("Could not write to destination.")
        stream.use { out ->
            out.write(bytes)
            out.flush()
        }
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
