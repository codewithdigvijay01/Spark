package com.example.data.taskspine

import android.content.Context
import com.example.data.engine.ActivityEventEngine
import com.example.data.local.SparkDatabase
import com.example.data.local.SparkTaskArtifactEntity
import com.example.data.local.SparkTaskEntity
import com.example.data.local.SparkTaskEventEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Step 2 (Phase B) — Spark Core Shared Task Spine.
 *
 * Authoritative durable coordinator for all Spark tasks (Chat, Web Research, Vibe Coding,
 * Deep Think, Data Analysis, Automations):
 * - Durable Room persistence (`spark_tasks`, `spark_task_events`, `spark_task_artifacts`)
 * - Strict multi-user `uid` isolation
 * - Per-task monotonic event sequences with cursor replay (`afterSequence`)
 * - Idempotent task creation to prevent duplicate runs on retries/double taps
 * - Terminal cancellation invariants (cancelled tasks cannot silently resume as RUNNING)
 * - Startup crash/process-kill recovery (in-flight tasks -> PAUSED with canRetry = true)
 */
object SparkTaskSpine {

    const val DEFAULT_LOCAL_UID = "local_user"

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Preserve emission order across Room suspensions without serializing unrelated tasks.
    private val writes = ConcurrentHashMap<Pair<String, String>, Job>()
    private fun queueWrite(taskId: String, action: suspend (String) -> Unit) {
        val owner = resolveActiveUid()
        val key = owner to taskId
        val next = synchronized(writes) {
            val previous = writes[key]
            bgScope.launch(start = CoroutineStart.LAZY) {
                previous?.join()
                action(owner)
            }.also { writes[key] = it }
        }
        next.invokeOnCompletion { writes.remove(key, next) }
        next.start()
    }

    private val tasksCache = ConcurrentHashMap<String, SparkTaskRecord>()
    private val sequenceCounters = ConcurrentHashMap<String, AtomicLong>()
    private val cancelledTaskIds = ConcurrentHashMap.newKeySet<String>()

    private val _tasksFlow = MutableStateFlow<Map<String, SparkTaskRecord>>(emptyMap())
    val tasksFlow: StateFlow<Map<String, SparkTaskRecord>> = _tasksFlow.asStateFlow()

    private val _liveEvents = MutableSharedFlow<SparkTaskEventRecord>(extraBufferCapacity = 256)
    val liveEvents: SharedFlow<SparkTaskEventRecord> = _liveEvents.asSharedFlow()

    fun resolveActiveUid(overrideUid: String? = null): String {
        if (!overrideUid.isNullOrBlank()) return overrideUid
        return runCatching {
            val user = Firebase.auth.currentUser
            if (user != null && !user.isAnonymous && user.uid.isNotBlank()) user.uid else DEFAULT_LOCAL_UID
        }.getOrDefault(DEFAULT_LOCAL_UID)
    }

    fun isCancelled(taskId: String): Boolean = cancelledTaskIds.contains(taskId)

    fun getCachedTask(taskId: String): SparkTaskRecord? = tasksCache[taskId]

    fun attachActivityBridge(context: Context) {
        val appContext = context.applicationContext
        if (ActivityEventEngine.spineEventMirror != null) return
        ActivityEventEngine.spineEventMirror = { activityEvent ->
            if (tasksCache.containsKey(activityEvent.researchTaskId)) {
                val mappedType = when (activityEvent.status) {
                    com.example.data.engine.ExecutionStatus.FAILED -> SparkTaskEventType.STEP_FAILED
                    com.example.data.engine.ExecutionStatus.CANCELLED -> SparkTaskEventType.TASK_CANCELLED
                    com.example.data.engine.ExecutionStatus.COMPLETED -> SparkTaskEventType.TOOL_RESULT
                    else -> SparkTaskEventType.TOOL_CALL
                }
                appendEventAsync(
                    context = appContext,
                    taskId = activityEvent.researchTaskId,
                    type = mappedType,
                    stageLabel = activityEvent.agentName,
                    actor = activityEvent.agentName,
                    toolName = activityEvent.toolName,
                    message = activityEvent.operation
                )
            }
        }
    }

    suspend fun createOrResumeTask(
        context: Context,
        taskId: String = UUID.randomUUID().toString(),
        conversationId: String,
        messageId: String? = null,
        projectId: String? = null,
        type: SparkTaskType,
        title: String,
        idempotencyKey: String = "",
        idempotencyWindowMs: Long = 10_000L,
        modelId: String = "",
        reasoningLevel: String = "medium",
        backendTaskId: String? = null,
        uid: String? = null
    ): SparkTaskRecord {
        val activeUid = resolveActiveUid(uid)
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        val now = System.currentTimeMillis()

        if (idempotencyKey.isNotBlank() && idempotencyWindowMs > 0L) {
            val minTs = now - idempotencyWindowMs
            val existing = dao.findRecentByIdempotencyKeyForUser(activeUid, idempotencyKey, minTs)?.toModel()
            if (existing != null && !existing.state.isTerminal) {
                tasksCache[existing.taskId] = existing
                sequenceCounters.computeIfAbsent(existing.taskId) { AtomicLong(existing.latestSequence) }
                publishTasksSnapshot()
                return existing
            }
        }

        val initial = SparkTaskRecord(
            taskId = taskId,
            uid = activeUid,
            conversationId = conversationId,
            messageId = messageId,
            projectId = projectId,
            type = type,
            state = SparkTaskState.QUEUED,
            title = title.take(180),
            activeStageLabel = "Queued",
            idempotencyKey = idempotencyKey,
            backendTaskId = backendTaskId,
            modelId = modelId,
            reasoningLevel = reasoningLevel,
            latestSequence = 0L,
            createdAtMs = now,
            updatedAtMs = now
        )
        dao.upsertTask(SparkTaskEntity.fromModel(initial))
        tasksCache[taskId] = initial
        sequenceCounters[taskId] = AtomicLong(0L)
        publishTasksSnapshot()

        appendEvent(
            context = context,
            taskId = taskId,
            type = SparkTaskEventType.TASK_CREATED,
            stageLabel = "Queued",
            actor = "task_spine",
            message = "Created ${type.wireName} task: ${title.take(120)}",
            payloadJson = JSONObject().apply {
                put("type", type.wireName)
                put("conversationId", conversationId)
                projectId?.let { put("projectId", it) }
            }.toString(),
            uid = activeUid
        )

        return tasksCache[taskId] ?: initial
    }

    suspend fun appendEvent(
        context: Context,
        taskId: String,
        type: SparkTaskEventType,
        stageLabel: String = "",
        actor: String = "orchestrator",
        toolName: String = "",
        message: String = "",
        payloadJson: String = "{}",
        explicitSequence: Long? = null,
        uid: String? = null
    ): SparkTaskEventRecord {
        val activeUid = resolveActiveUid(uid)
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        val counter = sequenceCounters.computeIfAbsent(taskId) {
            val persistedMax = runCatching {
                tasksCache[taskId]?.latestSequence ?: 0L
            }.getOrDefault(0L)
            AtomicLong(persistedMax)
        }

        // Synchronize counter with persisted DB max if counter was cold (e.g. after process restart)
        val dbMax = dao.getMaxSequenceForTask(activeUid, taskId)
        val seq = if (explicitSequence != null && explicitSequence > 0L) {
            counter.accumulateAndGet(maxOf(explicitSequence, dbMax)) { cur, candidate -> maxOf(cur, candidate) }
            explicitSequence
        } else {
            counter.accumulateAndGet(dbMax) { cur, candidate -> maxOf(cur, candidate) }
            counter.incrementAndGet()
        }

        val now = System.currentTimeMillis()
        val record = SparkTaskEventRecord(
            eventId = "${taskId}_seq_${seq}_${UUID.randomUUID().toString().take(6)}",
            uid = activeUid,
            taskId = taskId,
            sequence = seq,
            type = type,
            stageLabel = stageLabel,
            actor = actor,
            toolName = toolName,
            message = message.take(360),
            payloadJson = payloadJson,
            createdAtMs = now
        )
        dao.insertEvent(SparkTaskEventEntity.fromModel(record))
        dao.advanceLatestSequenceForUser(activeUid, taskId, seq, now)
        tasksCache[taskId]?.let { cached ->
            if (seq > cached.latestSequence) {
                tasksCache[taskId] = cached.copy(latestSequence = seq, updatedAtMs = now)
                publishTasksSnapshot()
            }
        }
        _liveEvents.tryEmit(record)
        return record
    }

    suspend fun transitionState(
        context: Context,
        taskId: String,
        newState: SparkTaskState,
        activeStageLabel: String = newState.label,
        actor: String = "orchestrator",
        detailMessage: String = "",
        errorMessage: String? = null,
        canRetry: Boolean? = null,
        uid: String? = null
    ): SparkTaskRecord? {
        val activeUid = resolveActiveUid(uid)
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        val existing = tasksCache[taskId]?.takeIf { it.uid == activeUid }
            ?: dao.getTaskForUser(activeUid, taskId)?.toModel()
            ?: return null

        // Enforce terminal cancellation invariant: a CANCELLED task cannot silently go back to RUNNING/PLANNING/COMPLETED
        if ((existing.state == SparkTaskState.CANCELLED || isCancelled(taskId)) &&
            newState != SparkTaskState.CANCELLED
        ) {
            return existing
        }

        val now = System.currentTimeMillis()
        val eventType = when (newState) {
            SparkTaskState.COMPLETED -> SparkTaskEventType.TASK_COMPLETED
            SparkTaskState.FAILED -> SparkTaskEventType.TASK_FAILED
            SparkTaskState.CANCELLED -> SparkTaskEventType.TASK_CANCELLED
            SparkTaskState.PAUSED -> SparkTaskEventType.TASK_PAUSED
            SparkTaskState.AWAITING_APPROVAL -> SparkTaskEventType.APPROVAL_REQUIRED
            else -> SparkTaskEventType.STAGE_CHANGED
        }

        val emitted = appendEvent(
            context = context,
            taskId = taskId,
            type = eventType,
            stageLabel = activeStageLabel,
            actor = actor,
            message = detailMessage.ifBlank { errorMessage ?: activeStageLabel },
            payloadJson = JSONObject().apply {
                put("previousState", existing.state.name)
                put("newState", newState.name)
                errorMessage?.let { put("errorMessage", it) }
            }.toString(),
            uid = activeUid
        )

        val resolvedCanRetry = canRetry ?: (newState == SparkTaskState.FAILED || newState == SparkTaskState.PAUSED || newState == SparkTaskState.CANCELLED)
        val resolvedCompletedAt = if (newState.isTerminal) (existing.completedAtMs ?: now) else null
        val resolvedError = errorMessage ?: if (newState == SparkTaskState.COMPLETED) null else existing.errorMessage

        val updated = existing.copy(
            state = newState,
            activeStageLabel = activeStageLabel,
            latestSequence = maxOf(existing.latestSequence, emitted.sequence),
            errorMessage = resolvedError,
            canRetry = resolvedCanRetry,
            updatedAtMs = now,
            completedAtMs = resolvedCompletedAt
        )

        dao.updateTaskStateForUser(
            uid = activeUid,
            taskId = taskId,
            state = updated.state.name,
            activeStageLabel = updated.activeStageLabel,
            latestSequence = updated.latestSequence,
            errorMessage = updated.errorMessage,
            canRetry = updated.canRetry,
            updatedAtMs = updated.updatedAtMs,
            completedAtMs = updated.completedAtMs
        )
        tasksCache[taskId] = updated
        publishTasksSnapshot()
        return updated
    }

    suspend fun recordArtifact(
        context: Context,
        taskId: String,
        kind: SparkArtifactKind,
        title: String,
        pathOrUrl: String,
        mimeType: String = "application/octet-stream",
        rawBytesForHash: ByteArray? = null,
        explicitChecksum: String = "",
        byteSize: Long = 0L,
        metadataJson: String = "{}",
        uid: String? = null
    ): SparkTaskArtifactRecord {
        val activeUid = resolveActiveUid(uid)
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        val now = System.currentTimeMillis()
        val resolvedSize = when {
            byteSize > 0L -> byteSize
            rawBytesForHash != null -> rawBytesForHash.size.toLong()
            pathOrUrl.startsWith("/") -> runCatching { File(pathOrUrl).takeIf { it.exists() }?.length() ?: 0L }.getOrDefault(0L)
            else -> 0L
        }
        val checksum = explicitChecksum.ifBlank {
            when {
                rawBytesForHash != null -> sha256Hex(rawBytesForHash)
                else -> sha256Hex("$kind|$title|$pathOrUrl".toByteArray(Charsets.UTF_8))
            }
        }
        val artifact = SparkTaskArtifactRecord(
            artifactId = UUID.randomUUID().toString(),
            uid = activeUid,
            taskId = taskId,
            kind = kind,
            title = title.take(180),
            mimeType = mimeType,
            pathOrUrl = pathOrUrl,
            sha256Checksum = checksum,
            byteSize = resolvedSize,
            metadataJson = metadataJson,
            createdAtMs = now
        )
        dao.upsertArtifact(SparkTaskArtifactEntity.fromModel(artifact))

        appendEvent(
            context = context,
            taskId = taskId,
            type = SparkTaskEventType.ARTIFACT_PRODUCED,
            stageLabel = "Artifact",
            actor = "artifact_store",
            message = "Produced ${kind.wireName}: ${artifact.title}",
            payloadJson = JSONObject().apply {
                put("artifactId", artifact.artifactId)
                put("kind", kind.wireName)
                put("title", artifact.title)
                put("pathOrUrl", artifact.pathOrUrl)
                put("sha256", artifact.sha256Checksum)
                put("byteSize", artifact.byteSize)
            }.toString(),
            uid = activeUid
        )

        return artifact
    }

    suspend fun cancelTask(
        context: Context,
        taskId: String,
        reason: String = "Cancelled by user",
        uid: String? = null
    ): SparkTaskRecord? {
        val activeUid = resolveActiveUid(uid)
        cancelledTaskIds.add(taskId)
        ActivityEventEngine.cancelTask(taskId)
        val updated = transitionState(
            context = context,
            taskId = taskId,
            newState = SparkTaskState.CANCELLED,
            activeStageLabel = "Cancelled",
            actor = "user",
            detailMessage = reason,
            canRetry = true,
            uid = activeUid
        )
        val backendId = updated?.backendTaskId
        if (!backendId.isNullOrBlank()) {
            SparkTaskSpineClient.cancelRemoteTask(context, backendId, reason)
        }
        return updated
    }

    suspend fun replayEventsAfter(
        context: Context,
        taskId: String,
        afterSequence: Long = 0L,
        uid: String? = null
    ): List<SparkTaskEventRecord> {
        val activeUid = resolveActiveUid(uid)
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        return dao.getEventsAfterSequenceForUser(activeUid, taskId, afterSequence)
            .map { it.toModel() }
    }

    suspend fun loadSnapshot(
        context: Context,
        taskId: String,
        uid: String? = null
    ): SparkTaskSnapshot? {
        val activeUid = resolveActiveUid(uid)
        writes[activeUid to taskId]?.join()
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        val task = dao.getTaskForUser(activeUid, taskId)?.toModel() ?: return null
        val events = dao.getEventsAfterSequenceForUser(activeUid, taskId, 0L).map { it.toModel() }
        val artifacts = dao.getArtifactsForTask(activeUid, taskId).map { it.toModel() }
        return SparkTaskSnapshot(
            task = task,
            events = events,
            artifacts = artifacts,
            isRemoteBacked = !task.backendTaskId.isNullOrBlank(),
            remoteBackendHost = SparkTaskSpineClient.getConfiguredHost(context)
        )
    }

    suspend fun recoverInterruptedTasksOnStartup(
        context: Context,
        uid: String? = null
    ): List<SparkTaskRecord> {
        val activeUid = resolveActiveUid(uid)
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        val inFlight = dao.getInFlightTasksForUser(activeUid).map { it.toModel() }
        val recovered = mutableListOf<SparkTaskRecord>()
        for (task in inFlight) {
            val paused = transitionState(
                context = context,
                taskId = task.taskId,
                newState = SparkTaskState.PAUSED,
                activeStageLabel = "Paused after restart",
                actor = "recovery",
                detailMessage = "Task was interrupted when the app closed. Ready to retry.",
                errorMessage = "Interrupted when app restarted. Tap Retry to resume.",
                canRetry = true,
                uid = activeUid
            )
            if (paused != null) {
                recovered.add(paused)
            }
        }
        return recovered
    }

    suspend fun clearAllForUser(context: Context, uid: String? = null) {
        val activeUid = resolveActiveUid(uid)
        val dao = SparkDatabase.getInstance(context).taskSpineDao()
        dao.deleteArtifactsForUser(activeUid)
        dao.deleteEventsForUser(activeUid)
        dao.deleteTasksForUser(activeUid)
        tasksCache.entries.removeIf { it.value.uid == activeUid }
        publishTasksSnapshot()
    }

    // ── Non-blocking fire-and-forget bridges for synchronous orchestrator hooks ───────────────

    fun createTaskAsync(
        context: Context,
        taskId: String,
        conversationId: String,
        messageId: String? = null,
        projectId: String? = null,
        type: SparkTaskType,
        title: String,
        idempotencyKey: String = ""
    ) {
        val appContext = context.applicationContext
        queueWrite(taskId) { owner ->
            runCatching {
                createOrResumeTask(
                    context = appContext,
                    uid = owner,
                    taskId = taskId,
                    conversationId = conversationId,
                    messageId = messageId,
                    projectId = projectId,
                    type = type,
                    title = title,
                    idempotencyKey = idempotencyKey
                )
            }
        }
    }

    fun transitionStateAsync(
        context: Context,
        taskId: String,
        newState: SparkTaskState,
        activeStageLabel: String = newState.label,
        actor: String = "orchestrator",
        detailMessage: String = "",
        errorMessage: String? = null,
        canRetry: Boolean? = null
    ) {
        val appContext = context.applicationContext
        queueWrite(taskId) { owner ->
            runCatching {
                transitionState(
                    context = appContext,
                    uid = owner,
                    taskId = taskId,
                    newState = newState,
                    activeStageLabel = activeStageLabel,
                    actor = actor,
                    detailMessage = detailMessage,
                    errorMessage = errorMessage,
                    canRetry = canRetry
                )
            }
        }
    }

    fun appendEventAsync(
        context: Context,
        taskId: String,
        type: SparkTaskEventType,
        stageLabel: String = "",
        actor: String = "orchestrator",
        toolName: String = "",
        message: String = "",
        payloadJson: String = "{}"
    ) {
        val appContext = context.applicationContext
        queueWrite(taskId) { owner ->
            runCatching {
                appendEvent(
                    context = appContext,
                    uid = owner,
                    taskId = taskId,
                    type = type,
                    stageLabel = stageLabel,
                    actor = actor,
                    toolName = toolName,
                    message = message,
                    payloadJson = payloadJson
                )
            }
        }
    }

    fun recordArtifactAsync(
        context: Context,
        taskId: String,
        kind: SparkArtifactKind,
        title: String,
        pathOrUrl: String,
        mimeType: String = "application/octet-stream",
        rawBytesForHash: ByteArray? = null
    ) {
        val appContext = context.applicationContext
        queueWrite(taskId) { owner ->
            runCatching {
                recordArtifact(
                    context = appContext,
                    uid = owner,
                    taskId = taskId,
                    kind = kind,
                    title = title,
                    pathOrUrl = pathOrUrl,
                    mimeType = mimeType,
                    rawBytesForHash = rawBytesForHash
                )
            }
        }
    }

    fun clearMemoryCacheForTest() {
        tasksCache.clear()
        sequenceCounters.clear()
        cancelledTaskIds.clear()
        _tasksFlow.value = emptyMap()
    }

    private fun publishTasksSnapshot() {
        _tasksFlow.value = tasksCache.toMap()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
