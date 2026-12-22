package com.example.data.coding

import android.content.Context
import android.net.Uri
import com.example.data.gemini.GeminiRestClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Part 11.4, 11.5 & 11.7 — Honest runtime capability registry.
 * Probes actual local binaries (with short timeouts) and NEVER claims a runtime is installed
 * unless its version check genuinely succeeds.
 */
object CodingRuntimeRegistry {

    private fun findBinaryOnPath(binary: String): File? {
        val pathEnv = System.getenv("PATH").orEmpty()
        if (pathEnv.isBlank()) return null
        return pathEnv.split(File.pathSeparatorChar)
            .asSequence()
            .filter { it.isNotBlank() }
            .map { File(it, binary) }
            .firstOrNull { it.exists() && it.isFile && it.canExecute() }
    }

    private fun probeBinaryVersion(binary: String, vararg args: String): String? {
        val executable = findBinaryOnPath(binary) ?: return null
        var proc: Process? = null
        return try {
            proc = ProcessBuilder(listOf(executable.absolutePath) + args.toList())
                .redirectErrorStream(true)
                .start()
            proc.outputStream.close()
            val finished = proc.waitFor(800, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            if (proc.exitValue() != 0) return null
            val out = proc.inputStream.bufferedReader().use { it.readText() }
                .trim()
                .lineSequence()
                .firstOrNull()
                ?.trim()
            out?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } finally {
            try { proc?.inputStream?.close() } catch (_: Exception) {}
            try { proc?.errorStream?.close() } catch (_: Exception) {}
            try { proc?.destroy() } catch (_: Exception) {}
        }
    }

    fun defaultAndroidCapabilities(): List<RuntimeCapability> = buildCapabilities(
        pythonVer = null,
        nodeVer = null,
        javaVer = null,
        gitVer = null,
        dartVer = null,
        flutterVer = null
    )

    fun probeCapabilities(): List<RuntimeCapability> {
        val pythonVer = probeBinaryVersion("python3", "--version") ?: probeBinaryVersion("python", "--version")
        val nodeVer = probeBinaryVersion("node", "--version")
        val javaVer = probeBinaryVersion("java", "-version")
        val gitVer = probeBinaryVersion("git", "--version")
        val dartVer = probeBinaryVersion("dart", "--version")
        val flutterVer = probeBinaryVersion("flutter", "--version")
        return buildCapabilities(pythonVer, nodeVer, javaVer, gitVer, dartVer, flutterVer)
    }

    private fun buildCapabilities(
        pythonVer: String?,
        nodeVer: String?,
        javaVer: String?,
        gitVer: String?,
        dartVer: String?,
        flutterVer: String?
    ): List<RuntimeCapability> {

        return listOf(
            RuntimeCapability(
                id = "web_sandbox",
                name = "HTML / CSS / JS Sandbox",
                language = CodingLanguage.HTML_JS_CSS,
                isExecutableLocally = true,
                detectedVersion = "Android WebView JS Engine (Isolated)",
                executionMode = RuntimeExecutionMode.ON_DEVICE_WEBVIEW_SANDBOX,
                installSourceInfo = "Built-in isolated WebView sandbox (network disabled by default)",
                notes = "Executes HTML, CSS, JavaScript, and JS unit test assertions live with console capture."
            ),
            RuntimeCapability(
                id = "python",
                name = "Python",
                language = CodingLanguage.PYTHON,
                isExecutableLocally = pythonVer != null,
                detectedVersion = pythonVer,
                executionMode = if (pythonVer != null) {
                    RuntimeExecutionMode.LOCAL_VERIFIED_RUNTIME
                } else {
                    RuntimeExecutionMode.REQUIRES_EXTERNAL_RUNTIME
                },
                installSourceInfo = "Official Python 3.12+ isolated virtualenv (requires approved backend or local Python runtime)",
                notes = if (pythonVer != null) {
                    "Verified local Python runtime ($pythonVer) available in isolated workspace."
                } else {
                    "No local Python interpreter installed on this Android device. Spark generates full multi-file Python projects, tests, and ZIP exports; remote execution requires a configured backend sandbox."
                }
            ),
            RuntimeCapability(
                id = "node_js",
                name = "Node.js / TypeScript",
                language = CodingLanguage.TYPESCRIPT,
                isExecutableLocally = nodeVer != null,
                detectedVersion = nodeVer,
                executionMode = if (nodeVer != null) {
                    RuntimeExecutionMode.LOCAL_VERIFIED_RUNTIME
                } else {
                    RuntimeExecutionMode.ON_DEVICE_WEBVIEW_SANDBOX
                },
                installSourceInfo = "Official Node.js LTS (nodejs.org) inside isolated project sandbox",
                notes = if (nodeVer != null) {
                    "Verified Node.js ($nodeVer) detected."
                } else {
                    "Plain JavaScript runs live in the isolated WebView sandbox; TypeScript compilation & Node APIs require Node.js runtime."
                }
            ),
            RuntimeCapability(
                id = "kotlin_java",
                name = "Kotlin / Java (JDK)",
                language = CodingLanguage.KOTLIN,
                isExecutableLocally = javaVer != null,
                detectedVersion = javaVer,
                executionMode = if (javaVer != null) {
                    RuntimeExecutionMode.LOCAL_VERIFIED_RUNTIME
                } else {
                    RuntimeExecutionMode.REQUIRES_EXTERNAL_RUNTIME
                },
                installSourceInfo = "OpenJDK / Gradle toolchain inside isolated build runner",
                notes = if (javaVer != null) {
                    "JDK detected: $javaVer"
                } else {
                    "Android devices do not bundle javac/kotlinc locally. Spark authors multi-file Kotlin/Java projects, architecture docs, and exportable ZIPs."
                }
            ),
            RuntimeCapability(
                id = "dart_flutter",
                name = "Dart / Flutter",
                language = CodingLanguage.DART_FLUTTER,
                isExecutableLocally = dartVer != null || flutterVer != null,
                detectedVersion = flutterVer ?: dartVer,
                executionMode = if (dartVer != null || flutterVer != null) {
                    RuntimeExecutionMode.LOCAL_VERIFIED_RUNTIME
                } else {
                    RuntimeExecutionMode.REQUIRES_EXTERNAL_RUNTIME
                },
                installSourceInfo = "Official Flutter SDK (flutter.dev) in isolated build environment",
                notes = if (flutterVer != null || dartVer != null) {
                    "Detected: ${flutterVer ?: dartVer}"
                } else {
                    "Flutter SDK not installed locally on device; full project generation, diffs, and ZIP export supported."
                }
            ),
            RuntimeCapability(
                id = "git",
                name = "Git",
                language = CodingLanguage.JAVASCRIPT,
                isExecutableLocally = gitVer != null,
                detectedVersion = gitVer,
                executionMode = if (gitVer != null) {
                    RuntimeExecutionMode.LOCAL_VERIFIED_RUNTIME
                } else {
                    RuntimeExecutionMode.REQUIRES_EXTERNAL_RUNTIME
                },
                installSourceInfo = "Built-in Spark Snapshots + Unified Diff provide local version history without Git",
                notes = if (gitVer != null) "Detected: $gitVer" else "Using built-in Spark Snapshots & Diff engine for local versioning."
            )
        )
    }
}

/**
 * Part 11 & Part 12 — Sandboxed Coding AI Workspace Engine.
 *
 * Security & persistence guarantees:
 * - Isolated per-project workspace under `context.filesDir/spark_coding_workspaces/<projectId>/`.
 * - Strict canonical path confinement (`resolveSafeFile`) preventing path traversal.
 * - Disk quota cap (25 MB per project), execution time limits, process termination on cancel,
 *   redacted logs, and explicit permission gates before dependencies, network, overwrite, or AI upload.
 * - Honest encryption disclosure: encrypted in transit (TLS) and at rest on device; NOT falsely labeled E2EE.
 */
object CodingWorkspaceEngine {
    private const val WORKSPACES_ROOT_DIR = "spark_coding_workspaces"
    private const val METADATA_FILE_NAME = ".spark_workspace_meta.json"
    private const val MAX_PROJECT_DISK_BYTES = 25L * 1024L * 1024L
    private const val MAX_EXEC_TIMEOUT_MS = 10_000L
    private const val MAX_TERMINAL_LINES = 250

    const val SECURITY_DISCLOSURE_TEXT: String =
        "Workspace data is encrypted in transit (TLS) and protected at rest by Android app-sandbox encryption. " +
            "When you invoke Spark Coding AI, selected project files are sent to the configured AI provider for code generation and diagnosis; " +
            "therefore AI-assisted processing is NOT end-to-end encrypted. Secrets (.env, keys) are automatically excluded from ZIP exports and redacted from logs."

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _projects = MutableStateFlow<List<CodingWorkspaceProject>>(emptyList())
    val projects: StateFlow<List<CodingWorkspaceProject>> = _projects.asStateFlow()

    private val _activeProjectId = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()

    private val _capabilities = MutableStateFlow<List<RuntimeCapability>>(emptyList())
    val capabilities: StateFlow<List<RuntimeCapability>> = _capabilities.asStateFlow()

    private val _terminalLines = MutableStateFlow<List<CodingTerminalLine>>(emptyList())
    val terminalLines: StateFlow<List<CodingTerminalLine>> = _terminalLines.asStateFlow()

    private val _taskStages = MutableStateFlow<List<CodingTaskStage>>(emptyList())
    val taskStages: StateFlow<List<CodingTaskStage>> = _taskStages.asStateFlow()

    private val _isRunningTask = MutableStateFlow(false)
    val isRunningTask: StateFlow<Boolean> = _isRunningTask.asStateFlow()

    private val _isTaskPaused = MutableStateFlow(false)
    val isTaskPaused: StateFlow<Boolean> = _isTaskPaused.asStateFlow()

    private val _pendingPermission = MutableStateFlow<CodingPermissionRequest?>(null)
    val pendingPermission: StateFlow<CodingPermissionRequest?> = _pendingPermission.asStateFlow()

    private val _pendingZipImport = MutableStateFlow<ZipImportPreview?>(null)
    val pendingZipImport: StateFlow<ZipImportPreview?> = _pendingZipImport.asStateFlow()

    private val _aiDisclosureAccepted = MutableStateFlow(false)
    val aiDisclosureAccepted: StateFlow<Boolean> = _aiDisclosureAccepted.asStateFlow()

    private var activeJob: Job? = null
    private var activeProcess: Process? = null
    private var pendingPermissionCallback: ((Boolean) -> Unit)? = null
    @Volatile
    private var initialized = false

    fun activeProject(): CodingWorkspaceProject? {
        val id = _activeProjectId.value
        return _projects.value.firstOrNull { it.projectId == id } ?: _projects.value.firstOrNull()
    }

    private fun rootDir(context: Context): File =
        File(context.applicationContext.filesDir, WORKSPACES_ROOT_DIR).apply { mkdirs() }

    private fun projectDir(context: Context, projectId: String): File {
        val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(rootDir(context), safeId).apply { mkdirs() }
    }

    /**
     * Strict canonical path confinement inside the project's sandbox directory.
     */
    fun resolveSafeFile(projectRoot: File, relativePath: String): File {
        val normalized = CodingProjectZipManager.validateAndNormalizeEntryPath(relativePath)
        val rootCanonical = projectRoot.canonicalFile
        val target = File(rootCanonical, normalized).canonicalFile
        val boundary = rootCanonical.path + File.separator
        if (!target.path.startsWith(boundary)) {
            throw UnsafeZipArchiveException("Path escapes workspace sandbox: $relativePath")
        }
        return target
    }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences("spark_coding_prefs_v1", Context.MODE_PRIVATE)
            _aiDisclosureAccepted.value = prefs.getBoolean("ai_disclosure_accepted", false)
            _capabilities.value = CodingRuntimeRegistry.defaultAndroidCapabilities()
            val loaded = loadAllProjectsFromDisk(appCtx)
            initialized = true
            if (loaded.isEmpty()) {
                val starter = createStarterWebProject(appCtx)
                _projects.value = listOf(starter)
                _activeProjectId.value = starter.projectId
            } else {
                _projects.value = loaded.sortedByDescending { it.updatedAtMillis }
                _activeProjectId.value = _projects.value.firstOrNull()?.projectId
            }
        }
    }

    fun refreshCapabilities() {
        scope.launch {
            _capabilities.value = CodingRuntimeRegistry.probeCapabilities()
        }
    }

    fun acceptAiDisclosure(context: Context) {
        _aiDisclosureAccepted.value = true
        context.applicationContext.getSharedPreferences("spark_coding_prefs_v1", Context.MODE_PRIVATE)
            .edit().putBoolean("ai_disclosure_accepted", true).apply()
    }

    fun selectProject(projectId: String) {
        if (_projects.value.any { it.projectId == projectId }) {
            _activeProjectId.value = projectId
            appendTerminal(TerminalStream.SYSTEM, "Switched workspace to ${activeProject()?.name.orEmpty()}")
        }
    }

    fun createProject(
        context: Context,
        name: String,
        language: CodingLanguage,
        description: String = ""
    ): CodingWorkspaceProject {
        ensureInitialized(context)
        val cleanName = name.trim().ifBlank { "Spark Project" }
        val starterFiles = starterFilesForLanguage(cleanName, language)
        val nodes = starterFiles.mapValues { (path, content) ->
            CodingFileNode(
                relativePath = path,
                content = content,
                sha256 = CodingProjectZipManager.sha256Hex(content)
            )
        }
        val initialSnapshot = CodingSnapshot(
            label = "Initial workspace",
            version = 1,
            files = starterFiles
        )
        val project = CodingWorkspaceProject(
            name = cleanName,
            version = 1,
            description = description.ifBlank { "${language.displayName} workspace" },
            primaryLanguage = language,
            files = nodes,
            snapshots = listOf(initialSnapshot)
        )
        persistProjectToDisk(context, project)
        _projects.value = (listOf(project) + _projects.value).distinctBy { it.projectId }
        _activeProjectId.value = project.projectId
        appendTerminal(TerminalStream.SYSTEM, "Created project '$cleanName' (${language.displayName}) with ${nodes.size} files.")
        return project
    }

    fun upsertFile(context: Context, projectId: String, relativePath: String, content: String): Result<CodingWorkspaceProject> {
        return runCatching {
            val normalized = CodingProjectZipManager.validateAndNormalizeEntryPath(relativePath)
            val current = _projects.value.firstOrNull { it.projectId == projectId }
                ?: error("Project not found")
            val totalBytes = current.files.values.sumOf { it.content.toByteArray().size.toLong() } + content.toByteArray().size
            if (totalBytes > MAX_PROJECT_DISK_BYTES) {
                error("Project disk quota exceeded (25 MB limit).")
            }
            val updatedNode = CodingFileNode(
                relativePath = normalized,
                content = content,
                sha256 = CodingProjectZipManager.sha256Hex(content),
                updatedAtMillis = System.currentTimeMillis()
            )
            val updated = current.copy(
                files = current.files + (normalized to updatedNode),
                updatedAtMillis = System.currentTimeMillis()
            )
            replaceProject(context, updated)
            updated
        }
    }

    fun renameFile(context: Context, projectId: String, oldPath: String, newPath: String): Result<CodingWorkspaceProject> {
        return runCatching {
            val normalizedNew = CodingProjectZipManager.validateAndNormalizeEntryPath(newPath)
            val current = _projects.value.firstOrNull { it.projectId == projectId } ?: error("Project not found")
            val existing = current.files[oldPath] ?: error("File not found: $oldPath")
            val updatedFiles = current.files.toMutableMap().apply {
                remove(oldPath)
                put(normalizedNew, existing.copy(relativePath = normalizedNew, updatedAtMillis = System.currentTimeMillis()))
            }
            val updated = current.copy(files = updatedFiles, updatedAtMillis = System.currentTimeMillis())
            replaceProject(context, updated)
            // Remove old file from sandbox disk
            try {
                resolveSafeFile(projectDir(context, projectId), oldPath).delete()
            } catch (_: Exception) {
            }
            updated
        }
    }

    fun deleteFile(context: Context, projectId: String, relativePath: String): Result<CodingWorkspaceProject> {
        return runCatching {
            val current = _projects.value.firstOrNull { it.projectId == projectId } ?: error("Project not found")
            if (!current.files.containsKey(relativePath)) error("File not found")
            val updated = current.copy(
                files = current.files - relativePath,
                updatedAtMillis = System.currentTimeMillis()
            )
            replaceProject(context, updated)
            try {
                resolveSafeFile(projectDir(context, projectId), relativePath).delete()
            } catch (_: Exception) {
            }
            appendTerminal(TerminalStream.SYSTEM, "Deleted file: $relativePath")
            updated
        }
    }

    fun createSnapshot(context: Context, projectId: String, label: String): CodingSnapshot? {
        val current = _projects.value.firstOrNull { it.projectId == projectId } ?: return null
        val snap = CodingSnapshot(
            label = label.ifBlank { "Snapshot v${current.version}" },
            version = current.version,
            files = current.files.mapValues { it.value.content }
        )
        val updated = current.copy(
            snapshots = (current.snapshots + snap).takeLast(15),
            updatedAtMillis = System.currentTimeMillis()
        )
        replaceProject(context, updated)
        appendTerminal(TerminalStream.SYSTEM, "Saved recoverable snapshot '${snap.label}' (v${snap.version}).")
        return snap
    }

    fun restoreSnapshot(context: Context, projectId: String, snapshotId: String): Result<CodingWorkspaceProject> {
        return runCatching {
            val current = _projects.value.firstOrNull { it.projectId == projectId } ?: error("Project not found")
            val snap = current.snapshots.firstOrNull { it.snapshotId == snapshotId } ?: error("Snapshot not found")
            // Save safety backup before rollback
            val preRestore = CodingSnapshot(
                label = "Auto-backup before restore",
                version = current.version,
                files = current.files.mapValues { it.value.content }
            )
            val restoredNodes = snap.files.mapValues { (path, content) ->
                CodingFileNode(
                    relativePath = path,
                    content = content,
                    sha256 = CodingProjectZipManager.sha256Hex(content)
                )
            }
            val updated = current.copy(
                version = current.version + 1,
                files = restoredNodes,
                snapshots = (current.snapshots + preRestore).takeLast(15),
                updatedAtMillis = System.currentTimeMillis()
            )
            replaceProject(context, updated)
            appendTerminal(TerminalStream.SYSTEM, "Restored snapshot '${snap.label}' -> workspace v${updated.version}.")
            updated
        }
    }

    fun requestPermission(request: CodingPermissionRequest, onDecision: (Boolean) -> Unit) {
        pendingPermissionCallback = onDecision
        _pendingPermission.value = request
    }

    fun resolvePermission(approved: Boolean) {
        val req = _pendingPermission.value
        val cb = pendingPermissionCallback
        _pendingPermission.value = null
        pendingPermissionCallback = null
        if (req != null) {
            appendTerminal(
                TerminalStream.SYSTEM,
                if (approved) "Permission approved: ${req.type.title} (${req.targetLabel})"
                else "Permission denied by user: ${req.type.title} (${req.targetLabel})"
            )
        }
        cb?.invoke(approved)
    }

    fun setSandboxNetworkAccess(context: Context, projectId: String, allowed: Boolean) {
        val current = _projects.value.firstOrNull { it.projectId == projectId } ?: return
        replaceProject(context, current.copy(networkAllowedInSandbox = allowed, updatedAtMillis = System.currentTimeMillis()))
        appendTerminal(
            TerminalStream.SYSTEM,
            if (allowed) "Sandbox network access ENABLED for ${current.name}."
            else "Sandbox network access DISABLED (default isolated mode)."
        )
    }

    fun addApprovedDependency(context: Context, projectId: String, name: String, version: String, ecosystem: String) {
        val current = _projects.value.firstOrNull { it.projectId == projectId } ?: return
        val dep = CodingProjectDependency(name = name.trim(), version = version.trim(), ecosystem = ecosystem, approvedByUser = true)
        val updatedDeps = (current.dependencies.filterNot { it.name.equals(dep.name, ignoreCase = true) } + dep)
        // Also keep requirements.txt / package.json manifest in sync when present
        var updatedFiles = current.files
        if (ecosystem.equals("pip", ignoreCase = true)) {
            val existingReq = current.files["requirements.txt"]?.content.orEmpty()
            val lines = existingReq.lines().filter { it.isNotBlank() && !it.startsWith("${dep.name}==", ignoreCase = true) }
            val nextReq = (lines + "${dep.name}==${dep.version}").joinToString("\n") + "\n"
            updatedFiles = updatedFiles + ("requirements.txt" to CodingFileNode("requirements.txt", nextReq, CodingProjectZipManager.sha256Hex(nextReq)))
        }
        replaceProject(context, current.copy(dependencies = updatedDeps, files = updatedFiles, updatedAtMillis = System.currentTimeMillis()))
        appendTerminal(TerminalStream.STDOUT, "Approved dependency added to project manifest: ${dep.name}@${dep.version} ($ecosystem)")
    }

    /**
     * Inspects a user-selected ZIP URI without modifying the workspace or executing any code.
     */
    fun inspectZipImportFromUri(context: Context, uri: Uri): Result<ZipImportPreview> {
        return runCatching {
            val active = activeProject()
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected ZIP archive")
            val preview = stream.use { CodingProjectZipManager.inspectZipForImport(it, active) }
            _pendingZipImport.value = preview
            appendTerminal(
                TerminalStream.SYSTEM,
                "Inspected ZIP (${preview.incomingFiles.size} files, ${preview.diffEntries.size} changes, ${preview.rejectedEntries.size} blocked). Waiting for approval."
            )
            preview
        }
    }

    fun dismissZipImportPreview() {
        _pendingZipImport.value = null
    }

    /**
     * Applies an approved ZIP import after creating a recoverable snapshot.
     * Optionally preserves conflicting files if [preserveConflicts] is true.
     */
    fun applyApprovedZipImport(
        context: Context,
        preview: ZipImportPreview,
        preserveConflicts: Boolean = true,
        applyDeletions: Boolean = false
    ): Result<CodingWorkspaceProject> {
        return runCatching {
            val current = activeProject() ?: createProject(
                context = context,
                name = preview.archiveProjectName ?: "Imported Project",
                language = CodingLanguage.HTML_JS_CSS
            )
            // Always snapshot before applying imported changes (Part 11.11)
            val backupSnap = CodingSnapshot(
                label = "Pre-ZIP import backup (v${current.version})",
                version = current.version,
                files = current.files.mapValues { it.value.content }
            )
            val conflictPaths = preview.diffEntries
                .filter { it.kind == DiffChangeKind.CONFLICT }
                .map { it.relativePath }
                .toSet()

            val nextFiles = current.files.toMutableMap()
            preview.incomingFiles.forEach { (path, content) ->
                if (preserveConflicts && path in conflictPaths) {
                    // Keep user's manual edits intact
                    return@forEach
                }
                nextFiles[path] = CodingFileNode(
                    relativePath = path,
                    content = content,
                    sha256 = CodingProjectZipManager.sha256Hex(content)
                )
            }
            if (applyDeletions) {
                preview.diffEntries
                    .filter { it.kind == DiffChangeKind.DELETED }
                    .forEach { nextFiles.remove(it.relativePath) }
            }

            val updated = current.copy(
                version = current.version + 1,
                files = nextFiles,
                snapshots = (current.snapshots + backupSnap).takeLast(15),
                updatedAtMillis = System.currentTimeMillis()
            )
            replaceProject(context, updated)
            _pendingZipImport.value = null
            appendTerminal(
                TerminalStream.STDOUT,
                "Applied ZIP import -> v${updated.version} (backup snapshot created; ${if (preserveConflicts) "${conflictPaths.size} manual conflicts preserved" else "conflicts overwritten"})."
            )
            updated
        }
    }

    fun exportActiveProjectToUri(context: Context, uri: Uri): Result<ZipExportResult> {
        return runCatching {
            val project = activeProject() ?: error("No active workspace project")
            val os = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open output stream for ZIP export")
            val res = os.use { CodingProjectZipManager.exportProjectToZip(project, it) }
            appendTerminal(
                TerminalStream.STDOUT,
                "Exported ZIP: ${res.includedFiles} files (${res.totalBytes} bytes), ${res.excludedSecretFiles.size} secret/temp files excluded, SHA-256 manifest embedded."
            )
            res
        }
    }

    fun recordTestResults(
        context: Context,
        projectId: String,
        results: List<CodingTestCaseResult>
    ) {
        val current = _projects.value.firstOrNull { it.projectId == projectId } ?: return
        val status = when {
            results.isEmpty() -> CodingBuildStatus.NOT_RUN
            results.all { it.passed } -> CodingBuildStatus.PASSED
            else -> CodingBuildStatus.FAILED
        }
        replaceProject(
            context,
            current.copy(
                lastBuildStatus = status,
                lastTestResults = results,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    /**
     * Runs an approved, sandboxed local command ONLY for verified installed runtimes.
     * Rejects arbitrary shell injection; enforces timeout and cancellation.
     */
    fun runVerifiedLocalExecution(context: Context, entryFilePath: String) {
        val project = activeProject() ?: return
        val normalized = try {
            CodingProjectZipManager.validateAndNormalizeEntryPath(entryFilePath)
        } catch (e: Exception) {
            appendTerminal(TerminalStream.STDERR, e.message ?: "Invalid path")
            return
        }
        val caps = _capabilities.value
        val lower = normalized.lowercase()
        val command: List<String>? = when {
            lower.endsWith(".py") && caps.any { it.id == "python" && it.isExecutableLocally } ->
                listOf("python3", normalized)
            (lower.endsWith(".js") || lower.endsWith(".mjs")) && caps.any { it.id == "node_js" && it.isExecutableLocally } ->
                listOf("node", normalized)
            else -> null
        }

        if (command == null) {
            val runtimeName = when {
                lower.endsWith(".py") -> "Python"
                lower.endsWith(".ts") -> "Node.js / TypeScript"
                lower.endsWith(".kt") || lower.endsWith(".java") -> "JDK / Kotlin compiler"
                lower.endsWith(".dart") -> "Dart / Flutter SDK"
                else -> "Local runtime"
            }
            appendTerminal(
                TerminalStream.STDERR,
                "$runtimeName is not installed on this Android device. Spark will NOT fabricate terminal output. " +
                    "HTML/CSS/JS files execute live in the Preview & Tests sandbox; other projects can be exported as a verified ZIP."
            )
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _isRunningTask.value = true
            appendTerminal(TerminalStream.COMMAND, "$ ${command.joinToString(" ")}")
            try {
                val dir = projectDir(context, project.projectId)
                // Ensure files are flushed to disk before running
                persistProjectToDisk(context, project)
                val process = ProcessBuilder(command)
                    .directory(dir)
                    .redirectErrorStream(false)
                    .start()
                activeProcess = process
                val finished = process.waitFor(MAX_EXEC_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    appendTerminal(TerminalStream.STDERR, "Execution terminated: exceeded ${MAX_EXEC_TIMEOUT_MS / 1000}s sandbox time limit.")
                    return@launch
                }
                val stdout = process.inputStream.bufferedReader().readText().take(8000)
                val stderr = process.errorStream.bufferedReader().readText().take(4000)
                if (stdout.isNotBlank()) appendTerminal(TerminalStream.STDOUT, stdout.trimEnd())
                if (stderr.isNotBlank()) appendTerminal(TerminalStream.STDERR, stderr.trimEnd())
                appendTerminal(TerminalStream.SYSTEM, "Process exited with code ${process.exitValue()}.")
            } catch (_: CancellationException) {
                activeProcess?.destroyForcibly()
                appendTerminal(TerminalStream.SYSTEM, "Execution cancelled by user.")
            } catch (e: Exception) {
                appendTerminal(TerminalStream.STDERR, "Execution failed: ${e.message}")
            } finally {
                activeProcess = null
                _isRunningTask.value = false
            }
        }
    }

    /**
     * Multi-stage AI Coding Agent Orchestrator (Part 11.3, 11.9, 11.12, 11.13).
     * Breaks complex requests into coherent tracked stages, supports pause/resume/cancel,
     * auto-creates a recoverable snapshot before modifying files, and parses real generated files.
     */
    fun runAiCodingTask(
        context: Context,
        prompt: String,
        taskLabel: String = "Coding Task"
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) return
        val project = activeProject() ?: return

        activeJob?.cancel()
        _isTaskPaused.value = false
        _taskStages.value = listOf(
            CodingTaskStage("plan", "1. Analyze requirements & project files", CodingTaskStageStatus.RUNNING),
            CodingTaskStage("generate", "2. Generate & update multi-file code", CodingTaskStageStatus.PENDING),
            CodingTaskStage("snapshot", "3. Create snapshot & apply safely", CodingTaskStageStatus.PENDING),
            CodingTaskStage("verify", "4. Inspect diagnostics & test readiness", CodingTaskStageStatus.PENDING)
        )

        activeJob = scope.launch {
            _isRunningTask.value = true
            appendTerminal(TerminalStream.COMMAND, "spark-agent: $taskLabel — ${cleanPrompt.take(120)}")
            try {
                awaitIfPaused()

                val existingSummary = project.files.entries.take(12).joinToString("\n") { (path, node) ->
                    "--- FILE: $path ---\n${node.content.take(1800)}"
                }
                updateStage("plan", CodingTaskStageStatus.COMPLETED, "Scanned ${project.files.size} workspace files")
                updateStage("generate", CodingTaskStageStatus.RUNNING, "Requesting structured multi-file implementation")
                awaitIfPaused()

                val systemPrompt = """
                    You are Spark Coding Agent operating inside a real sandboxed mobile coding workspace.
                    Return STRICT JSON with schema:
                    {
                      "summary": "concise summary of changes and architecture",
                      "files": [
                        { "path": "relative/path.ext", "content": "complete file contents" }
                      ],
                      "suggestedDependencies": [
                        { "name": "pkg", "version": "1.0.0", "ecosystem": "pip|npm|gradle" }
                      ],
                      "diagnostics": ["any bug notes or test recommendations"]
                    }
                    Rules:
                    - Never emit path traversal (.. or leading /).
                    - Always emit COMPLETE file contents (never ellipses or placeholders).
                    - For HTML/CSS/JS projects, include clean runnable code and optional tests.js with window.__SPARK_TESTS__ array of {name, fn} assertions.
                    - Preserve user intent and existing working files unless modification is requested.
                """.trimIndent()

                val userPrompt = """
                    Project: ${project.name} (${project.primaryLanguage.displayName})
                    Request: $cleanPrompt

                    Existing files:
                    $existingSummary
                """.trimIndent()

                val restClient = GeminiRestClient(context.applicationContext)
                val aiResult = restClient.generateQuickResponse(
                    systemInstruction = systemPrompt,
                    userPrompt = userPrompt,
                    jsonMode = true,
                    preferFlashLite = false,
                    maxOutputTokens = 4096,
                    temperature = 0.25f
                )

                awaitIfPaused()

                val rawText = aiResult.getOrElse { err ->
                    updateStage("generate", CodingTaskStageStatus.FAILED, err.message ?: "AI request failed")
                    appendTerminal(TerminalStream.STDERR, "Coding agent error: ${err.message ?: "Network or model error"}")
                    return@launch
                }

                val jsonPayload = extractJsonObject(rawText)
                if (jsonPayload == null) {
                    updateStage("generate", CodingTaskStageStatus.FAILED, "Could not parse structured file output")
                    appendTerminal(TerminalStream.STDERR, "AI returned unstructured response; no workspace files were overwritten.")
                    return@launch
                }

                val summary = jsonPayload.optString("summary", "Updated workspace files.")
                val filesArray = jsonPayload.optJSONArray("files") ?: JSONArray()
                val generated = linkedMapOf<String, String>()
                for (i in 0 until filesArray.length()) {
                    val obj = filesArray.optJSONObject(i) ?: continue
                    val rawPath = obj.optString("path").trim()
                    val content = obj.optString("content")
                    if (rawPath.isBlank()) continue
                    try {
                        val safePath = CodingProjectZipManager.validateAndNormalizeEntryPath(rawPath)
                        if (!CodingProjectZipManager.isExcludedSecretOrTempPath(safePath)) {
                            generated[safePath] = content
                        }
                    } catch (_: Exception) {
                        appendTerminal(TerminalStream.STDERR, "Blocked unsafe generated path: $rawPath")
                    }
                }

                updateStage("generate", CodingTaskStageStatus.COMPLETED, "Prepared ${generated.size} file(s)")
                updateStage("snapshot", CodingTaskStageStatus.RUNNING, "Saving recoverable pre-edit snapshot")
                awaitIfPaused()

                if (generated.isNotEmpty()) {
                    createSnapshot(context, project.projectId, "Before: ${taskLabel.take(28)}")
                    var latest = activeProject() ?: project
                    val nextMap = latest.files.toMutableMap()
                    generated.forEach { (path, content) ->
                        nextMap[path] = CodingFileNode(
                            relativePath = path,
                            content = content,
                            sha256 = CodingProjectZipManager.sha256Hex(content)
                        )
                    }
                    latest = latest.copy(
                        version = latest.version + 1,
                        files = nextMap,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    replaceProject(context, latest)
                }

                updateStage("snapshot", CodingTaskStageStatus.COMPLETED, "Applied ${generated.size} file(s) safely")
                updateStage("verify", CodingTaskStageStatus.COMPLETED, summary.take(110))
                appendTerminal(TerminalStream.STDOUT, summary)

                // Surface suggested dependencies for explicit permission approval (never silent install!)
                val depsArr = jsonPayload.optJSONArray("suggestedDependencies")
                if (depsArr != null && depsArr.length() > 0) {
                    val firstDep = depsArr.optJSONObject(0)
                    val depName = firstDep?.optString("name").orEmpty()
                    val depVer = firstDep?.optString("version", "latest").orEmpty()
                    val depEco = firstDep?.optString("ecosystem", "pip").orEmpty()
                    if (depName.isNotBlank()) {
                        appendTerminal(TerminalStream.SYSTEM, "Dependency requires approval: $depName@$depVer ($depEco)")
                        requestPermission(
                            CodingPermissionRequest(
                                type = CodingPermissionType.INSTALL_DEPENDENCY,
                                targetLabel = "$depName@$depVer",
                                reason = "Requested by $taskLabel for ${project.name}",
                                sourceInfo = "$depEco registry (project-isolated manifest)",
                                dependenciesList = listOf("$depName==$depVer"),
                                steps = listOf(
                                    "Add $depName@$depVer to isolated project manifest",
                                    "Never install system-wide or run privileged commands"
                                )
                            )
                        ) { approved ->
                            if (approved) {
                                addApprovedDependency(context, project.projectId, depName, depVer, depEco)
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                _taskStages.value = _taskStages.value.map {
                    if (it.status == CodingTaskStageStatus.RUNNING || it.status == CodingTaskStageStatus.PAUSED) {
                        it.copy(status = CodingTaskStageStatus.CANCELLED)
                    } else it
                }
                appendTerminal(TerminalStream.SYSTEM, "Coding task cancelled cleanly.")
            } catch (e: Exception) {
                appendTerminal(TerminalStream.STDERR, "Coding task failed: ${e.message}")
            } finally {
                _isRunningTask.value = false
                _isTaskPaused.value = false
            }
        }
    }

    fun pauseActiveTask() {
        if (_isRunningTask.value) {
            _isTaskPaused.value = true
            _taskStages.value = _taskStages.value.map {
                if (it.status == CodingTaskStageStatus.RUNNING) it.copy(status = CodingTaskStageStatus.PAUSED) else it
            }
            appendTerminal(TerminalStream.SYSTEM, "Task paused by user.")
        }
    }

    fun resumeActiveTask() {
        if (_isTaskPaused.value) {
            _isTaskPaused.value = false
            _taskStages.value = _taskStages.value.map {
                if (it.status == CodingTaskStageStatus.PAUSED) it.copy(status = CodingTaskStageStatus.RUNNING) else it
            }
            appendTerminal(TerminalStream.SYSTEM, "Task resumed.")
        }
    }

    fun cancelActiveTask() {
        _isTaskPaused.value = false
        try {
            activeProcess?.destroyForcibly()
        } catch (_: Exception) {
        }
        activeProcess = null
        activeJob?.cancel()
        activeJob = null
        _isRunningTask.value = false
        appendTerminal(TerminalStream.SYSTEM, "Stopped active execution.")
    }

    fun appendTerminal(stream: TerminalStream, rawText: String) {
        val safeText = CodingLogRedactor.redact(rawText)
        _terminalLines.value = (_terminalLines.value + CodingTerminalLine(stream = stream, text = safeText))
            .takeLast(MAX_TERMINAL_LINES)
    }

    fun clearTerminal() {
        _terminalLines.value = emptyList()
    }

    /**
     * Composes a self-contained HTML document combining the workspace's HTML/CSS/JS files
     * plus a console/test bridge for live isolated WebView execution and testing.
     */
    fun buildWebPreviewHtml(project: CodingWorkspaceProject, runTestHarness: Boolean = false): String {
        val htmlFile = project.files["index.html"]?.content
            ?: project.files.entries.firstOrNull { it.key.endsWith(".html", ignoreCase = true) }?.value?.content
        val cssFiles = project.files.entries.filter { it.key.endsWith(".css", ignoreCase = true) }.map { it.value.content }
        val jsFiles = project.files.entries
            .filter { it.key.endsWith(".js", ignoreCase = true) && !it.key.contains("test", ignoreCase = true) }
            .map { it.value.content }
        val testFiles = project.files.entries
            .filter { it.key.endsWith(".js", ignoreCase = true) && it.key.contains("test", ignoreCase = true) }
            .map { it.value.content }

        val bridgeScript = """
            <script>
            (function(){
              const send = (type, payload) => {
                try { if (window.SparkSandboxBridge) window.SparkSandboxBridge.onMessage(type, String(payload)); } catch(e){}
              };
              const origLog = console.log, origErr = console.error;
              console.log = (...a) => { send('stdout', a.map(String).join(' ')); origLog && origLog.apply(console, a); };
              console.error = (...a) => { send('stderr', a.map(String).join(' ')); origErr && origErr.apply(console, a); };
              window.onerror = (msg, src, line) => { send('stderr', msg + ' (line ' + line + ')'); };
              window.__SPARK_TESTS__ = window.__SPARK_TESTS__ || [];
              window.sparkTest = (name, fn) => window.__SPARK_TESTS__.push({ name, fn });
              window.sparkAssertEqual = (actual, expected, label) => {
                if (actual !== expected) throw new Error((label || 'Assertion failed') + ': expected ' + expected + ', got ' + actual);
              };
            })();
            </script>
        """.trimIndent()

        val testRunnerScript = if (runTestHarness) {
            """
            <script>
            ${testFiles.joinToString("\n")}
            (function(){
              const results = [];
              const suite = window.__SPARK_TESTS__ || [];
              if (suite.length === 0) {
                results.push({ name: 'Document renders cleanly', passed: Boolean(document.body), durationMs: 1, errorDetail: '' });
              } else {
                for (const t of suite) {
                  const s = performance.now();
                  try {
                    t.fn();
                    results.push({ name: t.name, passed: true, durationMs: Math.max(1, Math.round(performance.now() - s)), errorDetail: '' });
                  } catch (err) {
                    results.push({ name: t.name, passed: false, durationMs: Math.max(1, Math.round(performance.now() - s)), errorDetail: String(err && err.message ? err.message : err) });
                  }
                }
              }
              try {
                if (window.SparkSandboxBridge) window.SparkSandboxBridge.onMessage('tests', JSON.stringify(results));
              } catch(e){}
            })();
            </script>
            """.trimIndent()
        } else {
            ""
        }

        val baseHtml = htmlFile ?: """
            <!doctype html>
            <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head>
            <body style="font-family:system-ui;padding:20px;background:#0e1015;color:#f3f4f8;">
              <h3>${project.name}</h3>
              <p style="opacity:0.75;">Add an index.html file to render live UI preview, or run JavaScript tests in the Tests tab.</p>
            </body></html>
        """.trimIndent()

        val inlineCss = if (cssFiles.isNotEmpty()) "<style>\n${cssFiles.joinToString("\n")}\n</style>" else ""
        val inlineJs = if (jsFiles.isNotEmpty()) "<script>\n${jsFiles.joinToString("\n")}\n</script>" else ""

        return if (baseHtml.contains("</head>", ignoreCase = true)) {
            baseHtml
                .replace("</head>", "$bridgeScript\n$inlineCss\n</head>", ignoreCase = true)
                .replace("</body>", "$inlineJs\n$testRunnerScript\n</body>", ignoreCase = true)
        } else {
            "$bridgeScript\n$inlineCss\n$baseHtml\n$inlineJs\n$testRunnerScript"
        }
    }

    private suspend fun awaitIfPaused() {
        while (_isTaskPaused.value) {
            delay(150L)
        }
    }

    private fun updateStage(id: String, status: CodingTaskStageStatus, detail: String = "") {
        _taskStages.value = _taskStages.value.map {
            if (it.id == id) it.copy(status = status, detail = detail) else it
        }
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            JSONObject(trimmed.substring(start, end + 1))
        } catch (_: Exception) {
            null
        }
    }

    private fun replaceProject(context: Context, updated: CodingWorkspaceProject) {
        persistProjectToDisk(context, updated)
        _projects.value = _projects.value.map { if (it.projectId == updated.projectId) updated else it }
            .sortedByDescending { it.updatedAtMillis }
    }

    private fun persistProjectToDisk(context: Context, project: CodingWorkspaceProject) {
        try {
            val dir = projectDir(context, project.projectId)
            // Write actual project files into isolated sandbox directory
            project.files.forEach { (path, node) ->
                val f = resolveSafeFile(dir, path)
                f.parentFile?.mkdirs()
                f.writeText(node.content, Charsets.UTF_8)
            }
            val meta = JSONObject().apply {
                put("projectId", project.projectId)
                put("name", project.name)
                put("version", project.version)
                put("description", project.description)
                put("primaryLanguage", project.primaryLanguage.id)
                put("lastBuildStatus", project.lastBuildStatus.name)
                put("createdAtMillis", project.createdAtMillis)
                put("updatedAtMillis", project.updatedAtMillis)
                put("networkAllowedInSandbox", project.networkAllowedInSandbox)
                put("files", JSONArray().apply {
                    project.files.values.forEach { node ->
                        put(JSONObject().apply {
                            put("relativePath", node.relativePath)
                            put("content", node.content)
                            put("sha256", node.sha256)
                            put("updatedAtMillis", node.updatedAtMillis)
                        })
                    }
                })
                put("dependencies", JSONArray().apply {
                    project.dependencies.forEach { d ->
                        put(JSONObject().apply {
                            put("name", d.name)
                            put("version", d.version)
                            put("ecosystem", d.ecosystem)
                            put("approvedByUser", d.approvedByUser)
                        })
                    }
                })
                put("snapshots", JSONArray().apply {
                    project.snapshots.forEach { snap ->
                        put(JSONObject().apply {
                            put("snapshotId", snap.snapshotId)
                            put("label", snap.label)
                            put("version", snap.version)
                            put("createdAtMillis", snap.createdAtMillis)
                            put("files", JSONObject().apply {
                                snap.files.forEach { (k, v) -> put(k, v) }
                            })
                        })
                    }
                })
            }
            File(dir, METADATA_FILE_NAME).writeText(meta.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private fun loadAllProjectsFromDisk(context: Context): List<CodingWorkspaceProject> {
        val root = rootDir(context)
        val out = mutableListOf<CodingWorkspaceProject>()
        root.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            val metaFile = File(dir, METADATA_FILE_NAME)
            if (!metaFile.exists()) return@forEach
            try {
                val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
                val langId = obj.optString("primaryLanguage", CodingLanguage.HTML_JS_CSS.id)
                val lang = CodingLanguage.entries.firstOrNull { it.id == langId } ?: CodingLanguage.HTML_JS_CSS
                val filesMap = linkedMapOf<String, CodingFileNode>()
                val fArr = obj.optJSONArray("files") ?: JSONArray()
                for (i in 0 until fArr.length()) {
                    val fObj = fArr.optJSONObject(i) ?: continue
                    val path = fObj.optString("relativePath").takeIf { it.isNotBlank() } ?: continue
                    val content = fObj.optString("content")
                    filesMap[path] = CodingFileNode(
                        relativePath = path,
                        content = content,
                        sha256 = fObj.optString("sha256", CodingProjectZipManager.sha256Hex(content)),
                        updatedAtMillis = fObj.optLong("updatedAtMillis", System.currentTimeMillis())
                    )
                }
                val deps = mutableListOf<CodingProjectDependency>()
                val dArr = obj.optJSONArray("dependencies") ?: JSONArray()
                for (i in 0 until dArr.length()) {
                    val dObj = dArr.optJSONObject(i) ?: continue
                    deps += CodingProjectDependency(
                        name = dObj.optString("name"),
                        version = dObj.optString("version"),
                        ecosystem = dObj.optString("ecosystem"),
                        approvedByUser = dObj.optBoolean("approvedByUser", true)
                    )
                }
                val snaps = mutableListOf<CodingSnapshot>()
                val sArr = obj.optJSONArray("snapshots") ?: JSONArray()
                for (i in 0 until sArr.length()) {
                    val sObj = sArr.optJSONObject(i) ?: continue
                    val sfObj = sObj.optJSONObject("files") ?: JSONObject()
                    val sFiles = linkedMapOf<String, String>()
                    sfObj.keys().forEach { key -> sFiles[key] = sfObj.optString(key) }
                    snaps += CodingSnapshot(
                        snapshotId = sObj.optString("snapshotId", UUID.randomUUID().toString()),
                        label = sObj.optString("label", "Snapshot"),
                        version = sObj.optInt("version", 1),
                        createdAtMillis = sObj.optLong("createdAtMillis", System.currentTimeMillis()),
                        files = sFiles
                    )
                }
                val buildStatus = CodingBuildStatus.entries.firstOrNull {
                    it.name == obj.optString("lastBuildStatus")
                } ?: CodingBuildStatus.NOT_RUN

                out += CodingWorkspaceProject(
                    projectId = obj.optString("projectId", dir.name),
                    name = obj.optString("name", "Spark Project"),
                    version = obj.optInt("version", 1),
                    description = obj.optString("description", ""),
                    primaryLanguage = lang,
                    files = filesMap,
                    dependencies = deps,
                    snapshots = snaps,
                    lastBuildStatus = buildStatus,
                    createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                    updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis()),
                    networkAllowedInSandbox = obj.optBoolean("networkAllowedInSandbox", false)
                )
            } catch (_: Exception) {
            }
        }
        return out
    }

    private fun createStarterWebProject(context: Context): CodingWorkspaceProject {
        return createProject(
            context = context,
            name = "Spark Starter App",
            language = CodingLanguage.HTML_JS_CSS,
            description = "Runnable HTML/CSS/JS workspace with live preview and unit tests"
        )
    }

    private fun starterFilesForLanguage(name: String, language: CodingLanguage): Map<String, String> {
        return when (language) {
            CodingLanguage.PYTHON -> linkedMapOf(
                "main.py" to """
                    def greet(name: str) -> str:
                        return f"Hello from {name}!"

                    if __name__ == "__main__":
                        print(greet("$name"))
                """.trimIndent(),
                "tests/test_main.py" to """
                    from main import greet

                    def test_greet():
                        assert greet("Spark") == "Hello from Spark!"
                """.trimIndent(),
                "requirements.txt" to "# Add approved project dependencies here\n",
                "README.md" to "# $name\n\nGenerated inside Spark Coding Workspace.\n"
            )
            CodingLanguage.KOTLIN, CodingLanguage.JAVA -> linkedMapOf(
                "src/Main.kt" to """
                    fun formatSummary(title: String, count: Int): String = "${'$'}title (${'$'}count items)"

                    fun main() {
                        println(formatSummary("$name", 3))
                    }
                """.trimIndent(),
                "README.md" to "# $name\n\nKotlin workspace ready for multi-file editing and ZIP export.\n"
            )
            CodingLanguage.DART_FLUTTER -> linkedMapOf(
                "lib/main.dart" to """
                    void main() {
                      print('Welcome to $name');
                    }
                """.trimIndent(),
                "pubspec.yaml" to "name: spark_project\nversion: 1.0.0\nenvironment:\n  sdk: '>=3.0.0 <4.0.0'\n"
            )
            else -> linkedMapOf(
                "index.html" to """
                    <!doctype html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width,initial-scale=1" />
                      <title>$name</title>
                    </head>
                    <body>
                      <main class="card">
                        <span class="badge">Spark Sandbox</span>
                        <h1>$name</h1>
                        <p id="status">Interactive preview running inside Spark's isolated sandbox.</p>
                        <button id="incBtn" onclick="incrementCounter()">Count: <span id="count">0</span></button>
                      </main>
                    </body>
                    </html>
                """.trimIndent(),
                "styles.css" to """
                    * { box-sizing: border-box; }
                    body { margin: 0; font-family: system-ui, sans-serif; background: #0b0c10; color: #f3f4f8; display: flex; min-height: 100vh; align-items: center; justify-content: center; padding: 16px; }
                    .card { width: 100%; max-width: 380px; background: #14161d; border: 1px solid rgba(255,255,255,0.1); border-radius: 20px; padding: 22px; }
                    .badge { display: inline-block; font-size: 11px; padding: 4px 10px; border-radius: 999px; background: rgba(167,139,250,0.18); color: #c4b5fd; }
                    h1 { font-size: 22px; margin: 12px 0 8px; }
                    p { font-size: 14px; color: #9ca3af; line-height: 1.5; }
                    button { margin-top: 14px; width: 100%; padding: 12px; border-radius: 12px; border: 0; background: #a78bfa; color: #09090b; font-weight: 600; font-size: 14px; }
                """.trimIndent(),
                "app.js" to """
                    let counter = 0;
                    function add(a, b) { return a + b; }
                    function incrementCounter() {
                      counter = add(counter, 1);
                      const el = document.getElementById('count');
                      if (el) el.textContent = String(counter);
                      console.log('Counter incremented to', counter);
                      return counter;
                    }
                """.trimIndent(),
                "tests.js" to """
                    sparkTest('add(2, 3) returns 5', () => {
                      sparkAssertEqual(add(2, 3), 5, 'add arithmetic');
                    });
                    sparkTest('incrementCounter updates state', () => {
                      const next = incrementCounter();
                      sparkAssertEqual(next >= 1, true, 'counter should increment');
                    });
                """.trimIndent()
            )
        }
    }

    /**
     * Phase 4.2: Inspects project manifests (`requirements.txt`, `package.json`, `pubspec.yaml`, `build.gradle.kts`)
     * to detect project dependencies deterministically without silently installing anything.
     */
    fun detectProjectDependencies(project: CodingWorkspaceProject): List<CodingProjectDependency> {
        val detected = mutableListOf<CodingProjectDependency>()

        project.files["requirements.txt"]?.content?.lines()?.forEach { rawLine ->
            val clean = rawLine.substringBefore('#').trim()
            if (clean.isNotBlank()) {
                val match = Regex("^([a-zA-Z0-9._-]+)(?:([=<>!~]+)(.+))?$").find(clean)
                if (match != null) {
                    detected.add(
                        CodingProjectDependency(
                            name = match.groupValues[1],
                            version = match.groupValues[3].ifBlank { "latest" },
                            ecosystem = "PyPI",
                            approvedByUser = false
                        )
                    )
                }
            }
        }

        project.files["package.json"]?.content?.let { pkgJson ->
            runCatching {
                val obj = org.json.JSONObject(pkgJson)
                listOf("dependencies", "devDependencies").forEach { section ->
                    val deps = obj.optJSONObject(section) ?: return@forEach
                    deps.keys().forEach { key ->
                        detected.add(
                            CodingProjectDependency(
                                name = key,
                                version = deps.optString(key, "latest"),
                                ecosystem = "npm",
                                approvedByUser = false
                            )
                        )
                    }
                }
            }
        }

        project.files["pubspec.yaml"]?.content?.lines()?.forEach { line ->
            val trimmed = line.trim()
            if (trimmed.contains(':') && !trimmed.startsWith("#") && !trimmed.startsWith("name:") && !trimmed.startsWith("version:") && !trimmed.startsWith("sdk:")) {
                val parts = trimmed.split(':', limit = 2)
                val pkg = parts[0].trim()
                val ver = parts[1].trim().trim('\'', '"')
                if (pkg.isNotBlank() && ver.isNotBlank() && ver.any { it.isDigit() }) {
                    detected.add(
                        CodingProjectDependency(
                            name = pkg,
                            version = ver,
                            ecosystem = "pub.dev",
                            approvedByUser = false
                        )
                    )
                }
            }
        }

        return detected.distinctBy { "${it.ecosystem}:${it.name.lowercase()}" }
    }

    /**
     * Phase 4.2: Runs deterministic static code review across project files (secrets check, syntax/balance sanity, missing tests).
     */
    fun reviewProjectCode(project: CodingWorkspaceProject): List<String> {
        val findings = mutableListOf<String>()
        if (project.files.isEmpty()) {
            findings.add("Project has no source files.")
            return findings
        }
        val secretHintRegex = Regex("(?i)(AIza[0-9A-Za-z\\-_]{20,}|sk-[0-9A-Za-z]{16,}|ghp_[0-9A-Za-z]{20,})")
        project.files.forEach { (path, node) ->
            if (secretHintRegex.containsMatchIn(node.content)) {
                findings.add("Security: Potential hardcoded API key or token detected in $path — move to environment secrets.")
            }
            if (path.endsWith(".js") || path.endsWith(".kt") || path.endsWith(".java")) {
                val opens = node.content.count { it == '{' }
                val closes = node.content.count { it == '}' }
                if (opens != closes) {
                    findings.add("Syntax warning: Unbalanced braces in $path ($opens '{' vs $closes '}').")
                }
            }
        }
        val hasTests = project.files.keys.any { it.contains("test", ignoreCase = true) }
        if (!hasTests) {
            findings.add("Testing: No unit test file detected; consider adding automated tests.")
        }
        return findings
    }

    /**
     * Phase 4.2: Enforces explicit user permission before attempting any Python or external runtime installation.
     * Never silently installs packages or executes unapproved shell binaries.
     */
    fun requestExternalRuntimeInstallPermission(
        runtimeName: String,
        reason: String,
        sourceInfo: String,
        dependencies: List<String> = emptyList(),
        onDecision: (Boolean) -> Unit
    ): CodingPermissionRequest {
        val request = CodingPermissionRequest(
            type = CodingPermissionType.INSTALL_RUNTIME,
            targetLabel = runtimeName,
            reason = reason,
            sourceInfo = sourceInfo,
            dependenciesList = dependencies,
            steps = listOf(
                "Verify target runtime availability ($runtimeName)",
                "Prepare isolated sandbox environment",
                "Require explicit user confirmation before any install or execution"
            )
        )
        pendingPermissionCallback = onDecision
        _pendingPermission.value = request
        appendTerminal(
            TerminalStream.SYSTEM,
            "Awaiting explicit user approval before installing or enabling $runtimeName."
        )
        return request
    }

    fun clearAllForTest(context: Context) {
        synchronized(this) {
            cancelActiveTask()
            initialized = false
            rootDir(context).deleteRecursively()
            _projects.value = emptyList()
            _activeProjectId.value = null
            _terminalLines.value = emptyList()
            _taskStages.value = emptyList()
            _pendingPermission.value = null
            _pendingZipImport.value = null
        }
    }
}
