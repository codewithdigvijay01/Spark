package com.example.data.engine

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/**
 * Real-Time Activity Event Engine.
 * Tracks actual backend operations across all agents (Planner, Search, Browser, Extraction,
 * Comparison, Vision, DataAnalysis, FinalResponse), emits SSE-formatted and typed events,
 * and enforces cooperative task cancellation.
 *
 * Never generates fake progress percentages or exposes private system instructions.
 */
object ActivityEventEngine {

    private val _liveEvents = MutableSharedFlow<ActivityEvent>(extraBufferCapacity = 128)
    val liveEvents: SharedFlow<ActivityEvent> = _liveEvents.asSharedFlow()

    private val taskEventsMap = ConcurrentHashMap<String, MutableStateFlow<List<ActivityEvent>>>()
    private val cancelledTasks = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    var spineEventMirror: ((ActivityEvent) -> Unit)? = null

    fun observeTaskEvents(researchTaskId: String): StateFlow<List<ActivityEvent>> {
        return taskEventsMap.getOrPut(researchTaskId) {
            MutableStateFlow(emptyList())
        }.asStateFlow()
    }

    fun getTaskEvents(researchTaskId: String): List<ActivityEvent> {
        return taskEventsMap[researchTaskId]?.value.orEmpty()
    }

    fun isTaskCancelled(researchTaskId: String): Boolean {
        return cancelledTasks.contains(researchTaskId)
    }

    /**
     * Records and emits a real backend execution event.
     * If the task has already been cancelled, any new PENDING/RUNNING event is automatically
     * marked CANCELLED.
     */
    fun recordEvent(
        conversationId: String,
        researchTaskId: String,
        agentName: String,
        toolName: String,
        operation: String,
        status: ExecutionStatus,
        metadata: Map<String, String> = emptyMap(),
        eventId: String = UUID.randomUUID().toString()
    ): ActivityEvent {
        val effectiveStatus = if (isTaskCancelled(researchTaskId) &&
            (status == ExecutionStatus.PENDING || status == ExecutionStatus.RUNNING)
        ) {
            ExecutionStatus.CANCELLED
        } else {
            status
        }

        val safeOperation = SandboxSecurityValidator.sanitizeUntrustedText(operation, maxChars = 180)
        val event = ActivityEvent(
            eventId = eventId,
            conversationId = conversationId,
            researchTaskId = researchTaskId,
            timestamp = System.currentTimeMillis(),
            agentName = agentName,
            toolName = toolName,
            operation = safeOperation,
            status = effectiveStatus,
            metadata = metadata
        )

        val flow = taskEventsMap.getOrPut(researchTaskId) {
            MutableStateFlow(emptyList())
        }
        flow.update { existing ->
            val index = existing.indexOfFirst { it.eventId == eventId }
            if (index >= 0) {
                existing.toMutableList().apply { set(index, event) }
            } else {
                existing + event
            }
        }
        _liveEvents.tryEmit(event)
        spineEventMirror?.invoke(event)
        return event
    }

    /**
     * Cancels an active research task and transitions any PENDING/RUNNING events to CANCELLED.
     */
    fun cancelTask(researchTaskId: String, conversationId: String = "") {
        cancelledTasks.add(researchTaskId)
        val flow = taskEventsMap[researchTaskId] ?: return
        val now = System.currentTimeMillis()
        flow.update { list ->
            list.map { ev ->
                if (ev.status == ExecutionStatus.PENDING || ev.status == ExecutionStatus.RUNNING) {
                    val cancelledEv = ev.copy(
                        status = ExecutionStatus.CANCELLED,
                        timestamp = now
                    )
                    _liveEvents.tryEmit(cancelledEv)
                    cancelledEv
                } else {
                    ev
                }
            }
        }
        if (conversationId.isNotBlank()) {
            val cancelNotice = ActivityEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                timestamp = now,
                agentName = "SandboxManager",
                toolName = "cancel_task",
                operation = "Research task cancelled by user",
                status = ExecutionStatus.CANCELLED
            )
            flow.update { it + cancelNotice }
            _liveEvents.tryEmit(cancelNotice)
        }
    }

    /**
     * Formats an [ActivityEvent] as a standard Server-Sent Events (SSE) payload frame.
     */
    fun formatAsSseFrame(event: ActivityEvent): String {
        val json = JSONObject().apply {
            put("eventId", event.eventId)
            put("conversationId", event.conversationId)
            put("researchTaskId", event.researchTaskId)
            put("timestamp", event.timestamp)
            put("agentName", event.agentName)
            put("toolName", event.toolName)
            put("operation", event.operation)
            put("status", event.status.wireName)
            val metaObj = JSONObject()
            event.metadata.forEach { (k, v) -> metaObj.put(k, v) }
            put("metadata", metaObj)
        }
        return "event: activity\ndata: $json\n\n"
    }

    fun clearTask(researchTaskId: String) {
        cancelledTasks.remove(researchTaskId)
        taskEventsMap.remove(researchTaskId)
    }
}
