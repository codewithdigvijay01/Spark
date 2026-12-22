package com.example.data.vibe

import android.content.Context
import android.net.Uri
import com.example.data.agent.FileIntelligenceEngine
import com.example.data.coding.CodingProjectZipManager
import com.example.data.local.SparkDatabase
import com.example.data.local.VibeBuildDao
import com.example.data.local.VibeProjectRef
import com.example.data.local.VibeCheckpointEntity
import com.example.data.local.VibeFileVersionEntity
import com.example.data.local.VibeProjectEntity
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Durable Tier 1 Build storage:
 * - Atomic app-private project files under `filesDir/spark_vibe_projects/<projectId>/`
 * - Room persistence for project metadata, versioned file history, checkpoints, and UI turn state
 * - Strict canonical path confinement + ZIP archive export/import
 */
object VibeProjectStore {

    private const val PROJECTS_ROOT = "spark_vibe_projects"
    private const val MAX_ZIP_UNCOMPRESSED_BYTES = 24L * 1024L * 1024L

    fun projectDir(context: Context, projectId: String): File {
        val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }
        return File(File(context.applicationContext.filesDir, PROJECTS_ROOT), safeId).apply { mkdirs() }
    }

    fun resolveSafePath(baseDir: File, relativePath: String): File {
        val clean = CodingProjectZipManager.validateAndNormalizeEntryPath(relativePath)
        val baseCanonical = baseDir.canonicalFile
        val target = File(baseCanonical, clean).canonicalFile
        val basePath = baseCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        if (!target.path.startsWith(basePath) && target.path != baseCanonical.path) {
            throw SecurityException("Path traversal blocked: $relativePath")
        }
        return target
    }

    fun atomicWriteFile(baseDir: File, relativePath: String, content: String): File {
        val target = resolveSafePath(baseDir, relativePath)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.${UUID.randomUUID().toString().take(6)}.tmp")
        // The new file is on the same filesystem. A failed write or rename leaves
        // the original in place, including when the phone runs out of space.
        try {
            FileOutputStream(tmp).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.flush()
                fos.fd.sync()
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
        return target
    }

    fun readDiskFiles(context: Context, projectId: String): LinkedHashMap<String, String> {
        val dir = projectDir(context, projectId)
        val result = linkedMapOf<String, String>()
        if (!dir.exists()) return result
        val basePath = dir.canonicalFile.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        dir.walkTopDown()
            .filter { it.isFile && (!it.name.startsWith(".") || it.name == ".gitignore" || it.name == ".editorconfig") &&
                !it.name.endsWith(".tmp") }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.canonicalPath.removePrefix(basePath).replace(File.separatorChar, '/')
                if (rel.isNotBlank() && !CodingProjectZipManager.isExcludedSecretOrTempPath(rel)) {
                    result[rel] = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                }
            }
        return result
    }

    suspend fun listProjectRefs(context: Context): List<VibeProjectRef> =
        SparkDatabase.getInstance(context).vibeBuildDao().listProjectRefs()

    suspend fun loadAllProjects(context: Context): List<VibeBuildWorkspaceProject> = withContext(Dispatchers.IO) {
        listProjectRefs(context).mapNotNull { loadProject(context, it.projectId) }
    }

    suspend fun loadProject(
        context: Context, projectId: String, metadataOnly: Boolean = false
    ): VibeBuildWorkspaceProject? = withContext(Dispatchers.IO) {
        val dao = SparkDatabase.getInstance(context).vibeBuildDao()
        val entity = dao.getProject(projectId) ?: return@withContext null
        val diskFiles = readDiskFiles(context, projectId)
        val checkpoints = dao.checkpointHeaders(projectId).map { row ->
            val snapshot = if (metadataOnly) emptyMap()
                else dao.snapshotFiles(projectId, row.checkpointId).orEmpty()
            row.toModel(snapshot)
        }
        val stack = VibeStackKind.entries.firstOrNull { it.name == entity.stack } ?: VibeStackKind.HTML_CSS_JS
        val tier = VibeRuntimeTier.entries.firstOrNull { it.name == entity.runtimeTier } ?: VibeRuntimeTier.TIER1_LOCAL
        VibeBuildWorkspaceProject(
            projectId = entity.projectId,
            name = entity.name,
            description = entity.description,
            stack = stack,
            version = entity.version,
            files = diskFiles,
            dependencies = parseDependenciesFromFiles(diskFiles),
            checkpoints = checkpoints,
            planSteps = decodePlanSteps(entity.activePlanJson),
            timelineEvents = decodeTimelineEvents(entity.timelineJson),
            buildSummary = decodeBuildSummary(entity.buildSummaryJson),
            isCompleted = entity.isCompleted,
            runtimeTier = tier,
            updatedAtMs = entity.updatedAtMs
        )
    }

    suspend fun saveProjectState(
        context: Context,
        project: VibeBuildWorkspaceProject,
        writeFilesToDisk: Boolean = true
    ): VibeBuildWorkspaceProject = withContext(Dispatchers.IO) {
        val dir = projectDir(context, project.projectId)
        if (writeFilesToDisk) {
            val currentOnDisk = readDiskFiles(context, project.projectId)
            val planned = project.files.keys.map { path ->
                val normalized = CodingProjectZipManager.validateAndNormalizeEntryPath(path)
                resolveSafePath(dir, normalized)
                normalized
            }.toSet()
            require(planned.size == project.files.size) { "Conflicting project paths" }
            project.files.forEach { (relPath, content) ->
                val clean = CodingProjectZipManager.validateAndNormalizeEntryPath(relPath)
                if (!CodingProjectZipManager.isExcludedSecretOrTempPath(clean) && currentOnDisk[clean] != content)
                    atomicWriteFile(dir, clean, content)
            }
            // Remove outdated files only after all replacements are on disk.
            currentOnDisk.keys.filterNot { it in planned }.forEach { oldPath ->
                check(resolveSafePath(dir, oldPath).delete()) { "Could not remove old file" }
            }
        }
        val dao = SparkDatabase.getInstance(context).vibeBuildDao()
        val now = System.currentTimeMillis()
        dao.upsertProject(
            VibeProjectEntity(
                projectId = project.projectId,
                name = project.name,
                description = project.description,
                stack = project.stack.name,
                runtimeTier = project.runtimeTier.name,
                version = project.version,
                activePlanJson = encodePlanSteps(project.planSteps),
                timelineJson = encodeTimelineEvents(project.timelineEvents),
                buildSummaryJson = encodeBuildSummary(project.buildSummary),
                activeTaskId = null,
                isCompleted = project.isCompleted,
                createdAtMs = project.updatedAtMs.takeIf { it > 0L } ?: now,
                updatedAtMs = now
            )
        )
        project.copy(updatedAtMs = now)
    }

    suspend fun saveSingleFileWithVersion(
        context: Context,
        projectId: String,
        relativePath: String,
        content: String,
        authorKind: String = "USER"
    ): VibeFileVersionEntity = withContext(Dispatchers.IO) {
        val clean = CodingProjectZipManager.validateAndNormalizeEntryPath(relativePath)
        val dir = projectDir(context, projectId)
        atomicWriteFile(dir, clean, content)

        val dao = SparkDatabase.getInstance(context).vibeBuildDao()
        val nextVer = dao.getLatestFileVersionNumber(projectId, clean) + 1
        val versionEntity = VibeFileVersionEntity(
            versionId = UUID.randomUUID().toString(),
            projectId = projectId,
            relativePath = clean,
            versionNumber = nextVer,
            sha256 = sha256Hex(content),
            content = content,
            authorKind = authorKind,
            createdAtMs = System.currentTimeMillis()
        )
        dao.insertFileVersion(versionEntity)

        dao.getProject(projectId)?.let { existing ->
            dao.upsertProject(
                existing.copy(
                    version = existing.version + 1,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
        versionEntity
    }

    suspend fun deleteSingleFile(
        context: Context,
        projectId: String,
        relativePath: String
    ): Boolean = withContext(Dispatchers.IO) {
        val clean = CodingProjectZipManager.validateAndNormalizeEntryPath(relativePath)
        val dir = projectDir(context, projectId)
        val file = resolveSafePath(dir, clean)
        val deleted = if (file.exists()) file.delete() else false
        if (deleted) {
            val dao = SparkDatabase.getInstance(context).vibeBuildDao()
            dao.getProject(projectId)?.let { existing ->
                dao.upsertProject(existing.copy(version = existing.version + 1, updatedAtMs = System.currentTimeMillis()))
            }
        }
        deleted
    }

    suspend fun createCheckpoint(
        context: Context,
        projectId: String,
        label: String,
        version: Int,
        previousFiles: Map<String, String>,
        currentFiles: Map<String, String>,
        summary: String = ""
    ): VibeCheckpointItem = withContext(Dispatchers.IO) {
        val diffs = computeDiffStats(previousFiles, currentFiles)
        val snapshotObj = JSONObject()
        currentFiles.toSortedMap().forEach { (k, v) -> snapshotObj.put(k, v) }
        val checkpointId = "ckpt_${UUID.randomUUID().toString().take(10)}"
        val entity = VibeCheckpointEntity(
            checkpointId = checkpointId,
            projectId = projectId,
            label = label,
            version = version,
            filesChangedCount = diffs.first,
            addedLines = diffs.second,
            removedLines = diffs.third,
            summary = summary,
            filesSnapshotJson = snapshotObj.toString(),
            createdAtMs = System.currentTimeMillis()
        )
        SparkDatabase.getInstance(context).vibeBuildDao().insertCheckpoint(entity)
        entity.toModel(currentFiles.toMap())
    }

    suspend fun restoreCheckpoint(
        context: Context,
        projectId: String,
        checkpointId: String,
        metadataOnly: Boolean = false
    ): VibeBuildWorkspaceProject? = withContext(Dispatchers.IO) {
        val restoredFiles = checkpointFiles(context, projectId, checkpointId) ?: return@withContext null
        val currentProj = loadProject(context, projectId, metadataOnly) ?: return@withContext null
        val updated = currentProj.copy(
            files = restoredFiles,
            version = currentProj.version + 1,
            updatedAtMs = System.currentTimeMillis()
        )
        saveProjectState(context, updated, writeFilesToDisk = true)
    }

    suspend fun deleteProject(context: Context, projectId: String) = withContext(Dispatchers.IO) {
        val dao = SparkDatabase.getInstance(context).vibeBuildDao()
        dao.deleteCheckpointsForProject(projectId)
        dao.deleteFileVersionsForProject(projectId)
        dao.deleteProject(projectId)
        runCatching { projectDir(context, projectId).deleteRecursively() }
    }

    fun exportProjectZipBytes(
        projectName: String,
        files: Map<String, String>,
        dependencies: List<VibeDependency> = emptyList()
    ): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            val manifest = JSONObject().apply {
                put("projectName", projectName)
                put("exportedAtMs", System.currentTimeMillis())
                put("fileCount", files.size)
                put("dependencies", JSONArray().apply {
                    dependencies.forEach { d ->
                        put(JSONObject().put("name", d.name).put("version", d.version).put("ecosystem", d.ecosystem))
                    }
                })
            }
            zos.putNextEntry(ZipEntry("spark-manifest.json"))
            zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            files.toSortedMap().forEach { (path, content) ->
                val clean = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(path) }.getOrNull() ?: return@forEach
                if (!CodingProjectZipManager.isExcludedSecretOrTempPath(clean)) {
                    zos.putNextEntry(ZipEntry(clean))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
        }
        return bos.toByteArray()
    }

    suspend fun exportProjectZipToUri(
        context: Context,
        project: VibeBuildWorkspaceProject,
        uri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = exportProjectZipBytes(project.name, project.files, project.dependencies)
            context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                out.write(bytes)
                out.flush()
            } ?: error("Cannot open output stream for ZIP")
            project.files.size
        }
    }

    /** Stream every entry, including skipped files, through the same expansion budget.
     * Never turn an arbitrary binary or a credentials file into a text prompt.
     */
    fun parseZipFiles(input: InputStream): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val names = hashSetOf<String>()
        var expanded = 0L
        var count = 0
        var sparkArchive = false
        val buffer = ByteArray(8192)
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= 3000) { "Too many ZIP entries" }
                if (entry.name == "spark-manifest.json") sparkArchive = true
                val path = if (entry.isDirectory) null else runCatching {
                    CodingProjectZipManager.validateAndNormalizeEntryPath(entry.name)
                }.getOrNull()?.takeIf {
                    it != "spark-manifest.json" && it.length <= 240 &&
                        it.split('/').all { part -> part.length <= 100 && (!part.startsWith('.') ||
                            part == ".gitignore" || part == ".editorconfig") } &&
                        !CodingProjectZipManager.isExcludedSecretOrTempPath(it) &&
                        !Regex("""(?i)(^|/)(google-services\.json|gradle\.properties|GoogleService-Info\.plist|\.npmrc|\.netrc|\.ssh|\.aws|vendor|dist|target|coverage|__MACOSX)(/|$)|credential|service[-_]?account|private[-_]?key|\.(csv|db|sqlite|log|tsv|png|jpe?g|gif|webp|avif|pdf|mp[34]|woff2?|ttf|class|zip|jar|apk|so|dex|exe|dll|bin)$""").containsMatchIn(it)
                }
                val bytes = if (path != null) ByteArrayOutputStream() else null
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    expanded += n
                    require(expanded <= MAX_ZIP_UNCOMPRESSED_BYTES) { "ZIP expansion limit exceeded" }
                    require(bytes == null || bytes.size() + n <= 1024 * 1024) { "Source file exceeds 1 MiB" }
                    bytes?.write(buffer, 0, n)
                }
                if (path != null && bytes != null) {
                    val text = bytes.toString("UTF-8")
                    if ('\u0000' !in text && '\uFFFD' !in text) {
                        require(out.size < 1500 && names.add(path.lowercase())) { "Duplicate paths or too many files" }
                        out[path] = text.replace("\r\n", "\n")
                    }
                }
                zip.closeEntry()
            }
        }
        // Reject a file that is also a directory before creating anything on disk.
        for (path in names) {
            var parent = path.substringBeforeLast('/', "")
            while (parent.isNotEmpty()) {
                require(parent !in names) { "Conflicting ZIP paths" }
                parent = parent.substringBeforeLast('/', "")
            }
        }
        // Repository exports usually wrap a complete project in a single branch
        // folder. Unwrap only recognized roots, never an ordinary src/ directory
        // or a project explicitly exported by Spark.
        if (!sparkArchive && out.isNotEmpty()) {
            val root = out.keys.first().substringBefore('/', "")
            val prefix = "$root/"
            val markers = listOf("index.html", "package.json", "settings.gradle", "settings.gradle.kts",
                "pyproject.toml", "requirements.txt", "pom.xml", "Cargo.toml", "go.mod")
            if (root.isNotEmpty() && out.keys.all { it.startsWith(prefix) } && markers.any { prefix + it in out })
                return out.mapKeys { it.key.removePrefix(prefix) }
        }
        return out
    }

    suspend fun importZipIntoProject(
        context: Context,
        projectName: String,
        zipInputStream: InputStream
    ): VibeBuildWorkspaceProject = withContext(Dispatchers.IO) {
        val importedFiles = parseZipFiles(zipInputStream)
        require(importedFiles.isNotEmpty()) { "No supported source files in ZIP" }
        val stack = VibeStackKind.inferFromFiles(importedFiles)
        val projectId = "vibe_${UUID.randomUUID()}"
        val proj = VibeBuildWorkspaceProject(
            projectId = projectId,
            name = projectName.trim().ifBlank { "Imported Project" },
            description = "Imported from ZIP archive (${importedFiles.size} files)",
            stack = stack,
            version = 1,
            files = importedFiles,
            dependencies = parseDependenciesFromFiles(importedFiles),
            isCompleted = importedFiles.isNotEmpty()
        )
        val saved = saveProjectState(context, proj, writeFilesToDisk = true)
        val ckpt = createCheckpoint(
            context = context,
            projectId = saved.projectId,
            label = "Imported ZIP baseline",
            version = 1,
            previousFiles = emptyMap(),
            currentFiles = importedFiles,
            summary = "Imported ${importedFiles.size} files"
        )
        saved.copy(checkpoints = listOf(ckpt))
    }

    fun computeDiffStats(
        before: Map<String, String>,
        after: Map<String, String>
    ): Triple<Int, Int, Int> {
        var changed = 0
        var added = 0
        var removed = 0
        val allKeys = (before.keys + after.keys).sorted()
        for (path in allKeys) {
            val prev = before[path]
            val next = after[path]
            if (prev == next) continue
            changed++
            when {
                prev == null && next != null -> added += next.lines().size
                prev != null && next == null -> removed += prev.lines().size
                prev != null && next != null -> {
                    val diff = FileIntelligenceEngine.computeUnifiedDiffLines(prev, next, maxLines = 400)
                    added += diff.count { it.startsWith("+") }
                    removed += diff.count { it.startsWith("-") }
                }
            }
        }
        return Triple(changed, added, removed)
    }

    fun parseDependenciesFromFiles(files: Map<String, String>): List<VibeDependency> {
        val deps = mutableListOf<VibeDependency>()
        files["package.json"]?.let { pkg ->
            runCatching {
                val obj = JSONObject(pkg).optJSONObject("dependencies")
                obj?.keys()?.forEach { name ->
                    deps += VibeDependency(name = name, version = obj.optString(name, "latest"), ecosystem = "npm")
                }
            }
        }
        files["requirements.txt"]?.let { req ->
            req.lines().map { it.trim().substringBefore('#').trim() }
                .filter { it.isNotBlank() }
                .forEach { line ->
                    val name = line.substringBefore("==").substringBefore(">=").trim()
                    val ver = line.substringAfter("==", "latest").trim()
                    if (name.isNotBlank()) deps += VibeDependency(name = name, version = ver, ecosystem = "pip")
                }
        }
        return deps.distinctBy { "${it.ecosystem}:${it.name}" }
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun checkpointFiles(
        context: Context, projectId: String, checkpointId: String
    ): Map<String, String>? = withContext(Dispatchers.IO) {
        SparkDatabase.getInstance(context).vibeBuildDao().snapshotFiles(projectId, checkpointId)
    }

    private suspend fun VibeBuildDao.snapshotFiles(projectId: String, checkpointId: String): Map<String, String>? {
        val stream = ByteArrayOutputStream()
        val limit = 256 * 1024
        while (true) {
            val part = checkpointSlice(projectId, checkpointId, stream.size() + 1, limit) ?: return null
            stream.write(part)
            if (part.size < limit) break
        }
        // Decode only after joining the bytes, including multi-byte characters at boundaries.
        // A malformed checkpoint must fail before the first disk change.
        val obj = JSONObject(stream.toString("UTF-8"))
        val snapshot = linkedMapOf<String, String>()
        obj.keys().forEach { key ->
            require(CodingProjectZipManager.validateAndNormalizeEntryPath(key) == key && obj.get(key) is String)
            snapshot[key] = obj.getString(key)
        }
        return snapshot
    }

    private fun VibeCheckpointEntity.toModel(snapshot: Map<String, String>): VibeCheckpointItem {
        return VibeCheckpointItem(
            checkpointId = checkpointId,
            projectId = projectId,
            label = label,
            version = version,
            filesChangedCount = filesChangedCount,
            addedLines = addedLines,
            removedLines = removedLines,
            summary = summary,
            filesSnapshot = snapshot,
            createdAtMs = createdAtMs
        )
    }

    private fun encodePlanSteps(steps: List<VibePlanStep>): String {
        val arr = JSONArray()
        steps.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("status", s.status.name)
                    put("detail", s.detail)
                }
            )
        }
        return arr.toString()
    }

    private fun decodePlanSteps(raw: String): List<VibePlanStep> {
        if (raw.isBlank() || raw == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                VibePlanStep(
                    id = obj.optString("id"),
                    title = obj.optString("title"),
                    status = VibePlanStepStatus.entries.firstOrNull { it.name == obj.optString("status") }
                        ?: VibePlanStepStatus.PENDING,
                    detail = obj.optString("detail")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeTimelineEvents(events: List<VibeTimelineEvent>): String {
        val arr = JSONArray()
        events.takeLast(120).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("kind", e.kind.name)
                    put("title", e.title)
                    put("detail", e.detail)
                    e.filePath?.let { put("filePath", it) }
                    put("addedLines", e.addedLines)
                    put("removedLines", e.removedLines)
                    put("diffLines", JSONArray(e.diffLines.take(80)))
                    e.checkpointId?.let { put("checkpointId", it) }
                    put("timestampMs", e.timestampMs)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeTimelineEvents(raw: String): List<VibeTimelineEvent> {
        if (raw.isBlank() || raw == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val diffArr = obj.optJSONArray("diffLines")
                val diffs = if (diffArr != null) {
                    (0 until diffArr.length()).map { diffArr.optString(it) }
                } else emptyList()
                VibeTimelineEvent(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    kind = VibeTimelineEventKind.entries.firstOrNull { it.name == obj.optString("kind") }
                        ?: VibeTimelineEventKind.THINKING_TEXT,
                    title = obj.optString("title"),
                    detail = obj.optString("detail"),
                    filePath = obj.optString("filePath").takeIf { it.isNotBlank() },
                    addedLines = obj.optInt("addedLines", 0),
                    removedLines = obj.optInt("removedLines", 0),
                    diffLines = diffs,
                    checkpointId = obj.optString("checkpointId").takeIf { it.isNotBlank() },
                    timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeBuildSummary(summary: VibeBuildSummary?): String {
        if (summary == null) return "{}"
        return JSONObject().apply {
            put("projectName", summary.projectName)
            put("bullets", JSONArray(summary.bullets))
            put("isPythonProject", summary.isPythonProject)
            put("changedFiles", JSONArray().apply {
                summary.changedFiles.forEach { fc ->
                    put(JSONObject().apply {
                        put("path", fc.path)
                        put("action", fc.action)
                        put("addedLines", fc.addedLines)
                        put("removedLines", fc.removedLines)
                        put("diffLines", JSONArray(fc.diffLines.take(60)))
                    })
                }
            })
        }.toString()
    }

    private fun decodeBuildSummary(raw: String): VibeBuildSummary? {
        if (raw.isBlank() || raw == "{}") return null
        return runCatching {
            val obj = JSONObject(raw)
            val name = obj.optString("projectName")
            if (name.isBlank()) return@runCatching null
            val bArr = obj.optJSONArray("bullets") ?: JSONArray()
            val bullets = (0 until bArr.length()).map { bArr.optString(it) }.filter { it.isNotBlank() }
            val fArr = obj.optJSONArray("changedFiles") ?: JSONArray()
            val files = (0 until fArr.length()).mapNotNull { i ->
                val f = fArr.optJSONObject(i) ?: return@mapNotNull null
                val dArr = f.optJSONArray("diffLines")
                val diffs = if (dArr != null) (0 until dArr.length()).map { dArr.optString(it) } else emptyList()
                VibeFileChangeItem(
                    path = f.optString("path"),
                    action = f.optString("action", "Edited"),
                    addedLines = f.optInt("addedLines", 0),
                    removedLines = f.optInt("removedLines", 0),
                    diffLines = diffs
                )
            }
            VibeBuildSummary(
                projectName = name,
                bullets = bullets,
                changedFiles = files,
                isPythonProject = obj.optBoolean("isPythonProject", false)
            )
        }.getOrNull()
    }
}
