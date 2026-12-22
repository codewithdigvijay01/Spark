package com.example.ui.screens.coding

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.*
import com.example.data.taskspine.SparkTaskSpineClient
import com.example.data.local.VibeProjectRef
import com.example.data.vibe.VibeBuildWorkspaceProject
import com.example.data.vibe.VibeConsoleEntry
import com.example.data.vibe.VibeProjectStore
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

internal enum class StudioSheet { PROJECTS, ATTACH, MODEL, DEPTH, CHECKPOINTS, RULES, STATUS, START, PLAN, REFERENCE, ANDROID, GITHUB, IMPORT }
internal data class StudioConfirmation(val title: String, val description: String, val confirm: String, val action: () -> Unit)

/** One screen state per signed-in user. No agent work or provider credentials live here. */
@Stable
internal class StudioWorkspace(val context: Context, val uid: String, val scope: CoroutineScope) {
    val client = SparkTaskSpineClient
    var endpoint by mutableStateOf(client.studioEndpoint())
    var connectionChecks by mutableStateOf(emptyList<String>())
        private set
    var catalog by mutableStateOf(StudioCatalog())
    var recent by mutableStateOf(emptyList<RecentTask>())
    var projects by mutableStateOf(emptyList<VibeProjectRef>())
    var local by mutableStateOf<VibeBuildWorkspaceProject?>(null)
    var taskId by mutableStateOf<String?>(null)
        private set
    var task by mutableStateOf<StudioTask?>(null)
        private set
    var timeline by mutableStateOf(StudioTimeline("", uid))
        private set
    var repository by mutableStateOf(StudioFiles())
    var tab by mutableStateOf(CodingWorkspaceTab.ACTIVITY)
    var sheet by mutableStateOf<StudioSheet?>(null)
    var command by mutableStateOf<StudioCommand?>(null)
    var confirmation by mutableStateOf<StudioConfirmation?>(null)
    var message by mutableStateOf<String?>(null)
    var connecting by mutableStateOf(false)
    var reconnecting by mutableStateOf(false)
    var pending by mutableStateOf<String?>(null)
    var problem by mutableStateOf<String?>(null)
    var fileError by mutableStateOf<String?>(null)
    var filesLoading by mutableStateOf(false)
    var prompt by mutableStateOf("")
    var title by mutableStateOf("")
    var rules by mutableStateOf("")
    var model by mutableStateOf("")
    var requestQa by mutableStateOf(false)
    val useQa get() = !catalog.optionalQa || requestQa
    val canReviewImage get() = catalog.qa?.let { it.enabled && it.vision } == true
    var depth by mutableStateOf(BuildDepth.STANDARD)
    var minutes by mutableIntStateOf(60)
    var tokenLimit by mutableIntStateOf(120000)
    var reference by mutableStateOf<String?>(null)
    var attached by mutableStateOf(emptyMap<String, String>())
    var console by mutableStateOf(emptyList<VibeConsoleEntry>())
    var selectedPath by mutableStateOf<String?>(null)
    var retry by mutableIntStateOf(0)
    var fileRefresh by mutableIntStateOf(0)
    var sentPrompt by mutableStateOf("")
    var flight by mutableIntStateOf(0)
    var focusRequest by mutableIntStateOf(0)
    private var draftProjectId = UUID.randomUUID().toString()
    private val prefs = context.getSharedPreferences("spark_studio_requests", Context.MODE_PRIVATE)
    val home get() = taskId == null && local == null
    val busy get() = pending != null
    val acceptsInstructions get() = task?.status in setOf("running","queued","paused","waiting_approval","pausing")
    val currentName get() = task?.recent?.name ?: local?.name ?: title.ifBlank { "New workspace" }
    val selectedModel get() = developmentModels[model] ?: "Model"
    val selectedProject get() = task?.recent?.project ?: local?.projectId ?: draftProjectId
    val sourceFiles get() = repository.files + attached
    val checkpoints get() = local?.checkpoints?.map { Snapshot(it.checkpointId, it.label, it.createdAtMs) }
        ?: task?.snapshots.orEmpty()
    val ready get() = catalog.ready(model, useQa) && !connecting && problem == null
    val cloudDescription get() = when {
        uid.isEmpty() -> "Sign in for cloud tasks"
        endpoint == null -> "Cloud setup required"
        connecting -> "Checking the workspace…"
        problem != null -> "Connection check failed"
        !catalog.worker -> "Worker offline"
        useQa && catalog.qa?.enabled != true -> "Meta QA unavailable"
        developmentModels.keys.none { catalog.ready(it) } -> "No coding model available"
        useQa -> "Meta QA · Approval required"
        else -> "Cloud available · QA off"
    }

    private fun explain(e: Exception) = when (e) {
        is SparkTaskSpineClient.StudioHttpException -> e.message ?: "Server error"
        is StudioInputError -> e.message ?: "Check the selected file."
        is SecurityException -> "File access expired. Select it again."
        is IOException -> "Connection or file transfer interrupted. Please retry."
        else -> "Could not complete this action. Check the project and try again."
    }
    fun perform(label: String, action: suspend () -> Unit) {
        if (busy) return
        pending = label
        message = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = explain(e) }
            finally { pending = null }
        }
    }

    suspend fun localProjects() {
        try {
            projects = VibeProjectStore.listProjectRefs(context)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "Could not read projects on this device." }
    }

    suspend fun discover() = supervisorScope {
        endpoint = client.studioEndpoint()
        if (uid.isBlank() || endpoint == null || connecting) return@supervisorScope
        connecting = true
        problem = null
        connectionChecks = emptyList()
        val list = async(Dispatchers.IO) {
            val (json, trace) = client.discovery(uid, "tasks")
            json.getJSONArray("tasks").entries().map(RecentTask::parse) to trace
        }
        val status = async(Dispatchers.IO) {
            val (json, trace) = client.discovery(uid, "models")
            StudioCatalog.parse(json) to trace
        }
        val failures = mutableListOf<String>()
        val checks = mutableListOf<String>()
        try {
            try {
                val (items, trace) = list.await()
                recent = items
                checks.add(trace)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failures.add("Tasks · " + explain(e)) }
            try {
                val (models, trace) = status.await()
                catalog = models
                checks.add(trace)
                if (model.isBlank()) model = developmentModels.keys.firstOrNull { catalog.ready(it) }.orEmpty()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                failures.add("Models · " + explain(e))
                catalog = StudioCatalog()
            }
            connectionChecks = checks
            problem = failures.takeIf { it.isNotEmpty() }?.joinToString("\n")
        } finally { connecting = false }
    }

    private fun update(snapshot: StudioTask) {
        if (snapshot.id != taskId || snapshot.seq < (task?.seq ?: -1L)) return
        task = snapshot
        recent = (listOf(snapshot.recent) + recent.filterNot { it.id == snapshot.id }).take(50)
    }
    private suspend fun sync(id: String) {
        val snapshot = StudioTask.parse(client.studioRequest(uid, "tasks/$id"))
        if (task == null && id == taskId) {
            model = snapshot.recent.model
            rules = snapshot.rules
        }
        update(snapshot)
    }
    internal fun accept(event: com.example.data.taskspine.SparkTaskEventRecord): Boolean {
        val previous = timeline
        timeline = previous.reduce(event)
        return timeline !== previous
    }
    suspend fun observe(id: String) = coroutineScope {
        // Coalesce summary reads during bursts of file and tool events.
        val changes = Channel<Unit>(Channel.CONFLATED)
        val reader = launch {
            for (ignored in changes) {
                delay(300)
                try { sync(id) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { reconnecting = true }
            }
        }
        var attempt = 0
        try {
            while (isActive && taskId == id) {
                try {
                    sync(id)
                    reconnecting = false
                    if (task?.finished == true && timeline.sequence >= (task?.seq ?: Long.MAX_VALUE)) break
                    client.streamRemoteEvents(context, uid, id, afterSequence = timeline.sequence, studio = true).collect { event ->
                        if (taskId != id) return@collect
                        if (accept(event) && event.eventType != "log.output") changes.trySend(Unit)
                        reconnecting = false
                        attempt = 0
                    }
                    sync(id)
                    if (task?.finished == true && timeline.sequence >= (task?.seq ?: Long.MAX_VALUE)) break
                    delay(500)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (e is SparkTaskSpineClient.StudioHttpException && e.code in setOf(401,403,404)) {
                        message = explain(e)
                        break
                    }
                    reconnecting = true
                    delay(((1000L shl attempt.coerceAtMost(5)) + (0..400).random()))
                    attempt++
                }
            }
        } finally {
            reader.cancel()
            changes.close()
        }
    }

    suspend fun loadFiles(id: String) {
        filesLoading = true
        fileError = null
        try {
            val data = withContext(Dispatchers.IO) { StudioFiles.parse(client.studioRequest(uid, "tasks/$id/files")) }
            if (id == taskId && data.sequence >= repository.sequence) repository = data
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (id == taskId) fileError = explain(e) }
        finally { if (id == taskId) filesLoading = false }
    }

    private fun reset() {
        taskId = null
        task = null
        local = null
        timeline = StudioTimeline("", uid)
        reconnecting = false
        fileError = null
        filesLoading = false
        repository = StudioFiles()
        console = emptyList()
        attached = emptyMap()
        reference = null
        command = null
        title = ""
        prompt = ""
        rules = ""
        selectedPath = null
        tab = CodingWorkspaceTab.ACTIVITY
        sheet = null
        message = null
        draftProjectId = UUID.randomUUID().toString()
    }
    fun homeScreen() {
        reset()
        scope.launch { localProjects(); discover() }
    }
    fun openCloud(id: String, initial: StudioTask? = null) {
        reset()
        taskId = id
        timeline = StudioTimeline(id, uid)
        if (initial != null) {
            model = initial.recent.model
            rules = initial.rules
            update(initial)
        }
    }
    fun openLocal(ref: VibeProjectRef, keepPrompt: Boolean) = perform("Opening project") {
        val project = VibeProjectStore.loadProject(context, ref.projectId, metadataOnly = true)
            ?: throw StudioInputError("Project unavailable.")
        openLocal(project, keepPrompt)
    }

    fun openLocal(project: VibeBuildWorkspaceProject, keepPrompt: Boolean = false) {
        val draft = prompt
        reset()
        local = project
        repository = StudioFiles(project.files, sequence = project.version.toLong())
        if (keepPrompt) prompt = draft
        val ref = VibeProjectRef(project.projectId, project.name, project.updatedAtMs)
        projects = listOf(ref) + projects.filterNot { it.projectId == project.projectId }
        tab = CodingWorkspaceTab.FILES
    }
    fun chooseDepth(next: BuildDepth) {
        depth = next
        minutes = next.minutes
        tokenLimit = next.tokens
    }

    fun requestStart() {
        if (prompt.isBlank() || busy) return
        StudioCommand.parse(prompt)?.let { parsed ->
            if (acceptsInstructions && !parsed.github) {
                message = "Stop or finish the current task before creating another project."
                return
            }
            if (parsed.verb == "android" && (attached.isNotEmpty() || reference != null)) {
                message = "Keep or remove your attachments before starting a new Android workspace."
                return
            }
            command = parsed
            prompt = ""
            sheet = if (parsed.github) StudioSheet.GITHUB else StudioSheet.ANDROID
            return
        }
        when {
            acceptsInstructions -> control("instructions", JSONObject().put("text", prompt.trim()))
            taskId != null && task?.finished != true -> message = "Wait for the current task to stop."
            !ready -> sheet = if (catalog.worker) StudioSheet.MODEL else StudioSheet.STATUS
            taskId != null && (filesLoading || repository.sequence != task?.seq || repository.sequence < timeline.lastEdit) -> {
                fileRefresh++
                message = "Refresh project files before starting a follow-up."
            }
            reference != null && (!useQa || !canReviewImage) -> message = "Enable Meta QA for image review or remove the screenshot."
            else -> {
                if (title.isBlank()) title = task?.recent?.name ?: local?.name
                    ?: prompt.trim().lineSequence().first().take(44)
                sheet = StudioSheet.START
            }
        }
    }

    fun start() = perform("Starting task") {
        if (!ready || prompt.isBlank() || title.isBlank() || acceptsInstructions) throw StudioInputError("Select an available model and name the project.")
        if (taskId != null && (task?.finished != true || repository.sequence != task?.seq)) {
            fileRefresh++
            throw StudioInputError("The project changed. Review the latest files before sending.")
        }
        val text = prompt.trim()
        val project = selectedProject
        val files = sourceFiles
        val ref = reference
        val isNew = home
        val json = JSONObject().put("name", title.trim()).put("prompt", text)
            .put("modelId", model).put("depth", depth.wire).put("minutes", minutes)
            .put("tokens", tokenLimit).put("rules", rules).put("shareApproved", true)
        if (catalog.optionalQa) json.put("qaEnabled", useQa)
        if (ref != null) {
            if (!useQa || !canReviewImage) throw StudioInputError("Visual QA is unavailable. Remove the screenshot.")
            json.put("reference", ref)
        }
        if (task?.finished == true) json.put("parentTaskId", taskId).put("parentSeq", repository.sequence)
        val key = withContext(Dispatchers.IO) {
            screenStudioText(json.getString("prompt"))
            screenStudioText(json.getString("name"))
            screenStudioText(json.getString("rules"))
            for ((path, data) in files) {
                validateStudioPath(path)
                screenStudioText(data)
            }
            json.put("files", JSONObject(files.toSortedMap()))
            prepareStudioRequest(prefs, uid, json, project, isNew)
        }
        val created = StudioTask.parse(client.studioRequest(uid, "tasks", json, key))
        prefs.edit().remove("hash-$uid").remove("id-$uid").remove("project-$uid").apply()
        sentPrompt = text
        openCloud(created.id, created)
        flight++
    }

    fun control(action: String, json: JSONObject = JSONObject()) = perform(action.humanize()) {
        val id = taskId ?: return@perform
        if (action == "instructions" || action == "edit") {
            withContext(Dispatchers.IO) { screenStudioText(json.optString(if (action == "edit") "content" else "text")) }
        }
        val updated = StudioTask.parse(client.studioRequest(uid, "tasks/$id/$action", json))
        if (taskId != id) return@perform
        update(updated)
        if (action == "checkpoint") {
            fileRefresh++
            message = "Checkpoint saved."
        }
        if (action == "instructions") {
            sentPrompt = prompt.trim()
            prompt = ""
            flight++
            message = "Instructions queued for the next safe step."
        }
        if (action == "rollback" || action == "edit") {
            fileRefresh++
            console = emptyList()
            message = if (action == "edit") "File saved. Verification required." else "Checkpoint restored."
        }
        retry++
    }
    fun ask(title: String, detail: String, button: String, action: () -> Unit) {
        confirmation = StudioConfirmation(title, detail, button, action)
    }
    fun restore(snapshot: Snapshot) {
        val revision = task?.seq
        ask("Restore checkpoint?", "Replace the current files with “${snapshot.label}”. The cloud task will need new verification.", "Restore") {
            val project = local
            if (project == null) {
                control("rollback", JSONObject().put("confirm", true).put("expectedSeq", revision).put("checkpointId", snapshot.id))
            } else perform("Restoring checkpoint") {
                checkpointLocal(project, "Before restore")
                val restored = VibeProjectStore.restoreCheckpoint(context, project.projectId, snapshot.id, metadataOnly = true)
                    ?: throw StudioInputError("Checkpoint unavailable.")
                openLocal(restored, true)
                message = "Checkpoint restored."
            }
        }
    }

    suspend fun checkpointLocal(project: VibeBuildWorkspaceProject, label: String) {
        val previous = project.checkpoints.firstOrNull()?.let {
            VibeProjectStore.checkpointFiles(context, project.projectId, it.checkpointId)
        }
        VibeProjectStore.createCheckpoint(context, project.projectId, label, project.version,
            previous.orEmpty(), project.files)
    }
    fun save(path: String, text: String?, revision: Long) {
        val project = local
        if (project == null) {
            if (text != null) control("edit", JSONObject().put("expectedSeq", revision).put("path", path).put("content", text))
            return
        }
        perform("Saving files") {
            val safe = validateStudioPath(path)
            val latest = VibeProjectStore.loadProject(context, project.projectId, metadataOnly = true)
            if (latest == null || latest.version.toLong() != revision || latest.files != project.files)
                throw StudioInputError("These files changed. Reopen the project before editing.")
            checkpointLocal(project, "Before editing $safe")
            if (text == null) {
                if (!VibeProjectStore.deleteSingleFile(context, project.projectId, safe))
                    throw StudioInputError("This file could not be removed. Reopen the project.")
            } else VibeProjectStore.saveSingleFileWithVersion(context, project.projectId, safe, text)
            val updated = VibeProjectStore.loadProject(context, project.projectId, metadataOnly = true)
                ?: throw StudioInputError("Project unavailable.")
            local = updated
            repository = StudioFiles(updated.files, sequence = updated.version.toLong())
            selectedPath = if (text == null) null else safe
            message = if (text == null) "File removed." else "Saved on this device."
        }
    }
    fun saveExport(uri: Uri, output: suspend () -> ByteArray) = perform("Saving download") {
        withContext(Dispatchers.IO) {
            val bytes = output()
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                ?: throw StudioInputError("Choose a writable destination.")
        }
        message = "Download saved."
    }
}

/** Persist only opaque identifiers and a digest, never the project, screenshot or prompt.
 * For a new workspace its random draft ID may change after process death. Recover both
 * original identifiers before submitting the identical body to the idempotent API. */
internal fun prepareStudioRequest(
    prefs: android.content.SharedPreferences, uid: String, json: JSONObject, project: String, isNew: Boolean
): String {
    if (!isNew) json.put("projectId", project)
    val signature = MessageDigest.getInstance("SHA-256").digest(json.toString().toByteArray())
        .joinToString("") { "%02x".format(it) }
    if (prefs.getString("hash-$uid", null) == signature) {
        val saved = prefs.getString("project-$uid", null)
        val key = prefs.getString("id-$uid", null)
        if (saved != null && key != null) {
            json.put("projectId", saved)
            return key
        }
    }
    val key = UUID.randomUUID().toString()
    json.put("projectId", project)
    if (!prefs.edit().putString("id-$uid", key).putString("hash-$uid", signature)
            .putString("project-$uid", project).commit()) throw StudioInputError("Unable to persist the request ID.")
    return key
}
