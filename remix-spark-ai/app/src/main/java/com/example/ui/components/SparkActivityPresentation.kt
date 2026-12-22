package com.example.ui.components

import androidx.compose.runtime.Immutable
import com.example.data.chat.output.SparkSourceFilter
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.HumanizedStepDotState
import com.example.data.engine.HumanizedStepKind
import com.example.data.engine.SandboxSecurityValidator
import com.example.data.gemini.WebSourceChip
import com.example.ui.screens.main.ChatMessage

@Immutable
data class SparkActivityStepItem(
    val id: String,
    val phaseLabel: String,
    val narration: String,
    val detail: String? = null,
    val isCompleted: Boolean,
    val isActive: Boolean,
    val isFailed: Boolean = false
)

@Immutable
data class SparkActivityPresentation(
    val liveActionLabel: String,
    val collapsedSummaryLabel: String,
    val narrationLine: String?,
    val elapsedSeconds: Int,
    val isRunning: Boolean,
    val isStoppedEarly: Boolean,
    val isSearchFailedOffline: Boolean,
    val queries: List<String>,
    val sources: List<WebSourceChip>,
    val steps: List<SparkActivityStepItem>,
    val unavailable: Int,
    val durationKnown: Boolean
) {
    val hasWebEvidence get() = sources.isNotEmpty() || queries.isNotEmpty() || isSearchFailedOffline || unavailable > 0
}

/** Only observed events and the final source list are eligible for the activity view. */
object SparkActivityPresentationBuilder {
    fun duration(message: ChatMessage, now: Long): Long {
        if (!message.isStreaming) message.persistedActivitySummary?.elapsedMs?.let { return it }
        val start = message.workStartedAtMs
            ?: message.activityEvents.minOfOrNull { it.timestamp }
            ?: return -1
        val end = if (message.isStreaming) now else message.workCompletedAtMs
            ?: message.activityEvents.maxOfOrNull { it.timestamp }?.takeIf { it > start }
            ?: return -1
        return (end - start).takeIf { it >= 0 } ?: -1
    }

    private fun safeSource(source: WebSourceChip): WebSourceChip? {
        val url = SandboxSecurityValidator.validateExternalUrl(source.uri)
        if (!url.isSafe || SparkSourceFilter.isJunkSource(source.title.ifBlank { url.host }, source.uri, source.snippet)) return null
        return source.copy(domain = url.host, title = source.title.ifBlank { url.host }, snippet = source.snippet.take(250))
    }

    private fun eventSource(event: ActivityEvent): WebSourceChip? {
        val data = event.metadata
        if (event.toolName != "browser_inspect" || event.status != ExecutionStatus.COMPLETED ||
            data["stage"] !in setOf("page_read", "content_extracted")) return null
        return safeSource(WebSourceChip(
            title = data["title"].orEmpty(),
            uri = data["url"] ?: return null,
            domain = "",
            snippet = data["snippet"].orEmpty(),
            pageRead = true
        ))
    }

    private fun step(event: ActivityEvent, running: Boolean): SparkActivityStepItem {
        val data = event.metadata
        val category = when (event.toolName) {
            "web_search" -> "Web search"
            "browser_inspect" -> if (data["cached"] == "true") "Cached page" else "Page"
            "product_extraction", "product_comparison" -> "Analysis"
            "deep_thinking" -> "Planning"
            "cancel_task" -> "Stopped"
            else -> "Activity"
        }
        val op = event.operation.trim().take(180)
        val label = when {
            op.isBlank() || op.equals("Preparing", true) -> category
            event.toolName == "browser_inspect" && data["cached"] == "true" -> "Used cached page from ${data["domain"].orEmpty()}"
            else -> op
        }
        return SparkActivityStepItem(
            id = event.eventId,
            phaseLabel = category,
            narration = label,
            detail = (data["queryPreview"] ?: data["query"] ?: data["domain"])?.take(160)
                ?.takeUnless { it.isBlank() || label.contains(it, ignoreCase = true) },
            isCompleted = event.status == ExecutionStatus.COMPLETED,
            isActive = running && event.status == ExecutionStatus.RUNNING,
            isFailed = event.status == ExecutionStatus.FAILED
        )
    }

    fun build(message: ChatMessage, elapsedMs: Long): SparkActivityPresentation {
        val seconds = (elapsedMs.coerceAtLeast(0) / 1_000L).toInt()
        val duration = when {
            elapsedMs < 0 -> ""
            seconds == 0 -> "under 1s"
            seconds < 60 -> "${seconds}s"
            else -> "${seconds / 60}m ${seconds % 60}s"
        }
        val events = message.activityEvents.distinctBy { it.eventId }
        val summary = message.persistedActivitySummary
        val stopped = !message.isStreaming && (message.status == "interrupted" || summary?.isStopped == true)
        val running = message.isStreaming
        val sources = if (message.groundingSources.isNotEmpty()) {
            message.groundingSources.mapNotNull(::safeSource)
        } else {
            events.mapNotNull(::eventSource)
        }.distinctBy { SparkSourceFilter.canonicalizeUrl(it.uri) }
        val queries = (message.webSearchQueries + events.filter { it.toolName == "web_search" }
            .mapNotNull { it.metadata["queryPreview"] ?: it.metadata["query"] })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val failedPages = events.count { it.toolName == "browser_inspect" && it.status == ExecutionStatus.FAILED }
        val failed = !running && !stopped && sources.isEmpty() && (events.any {
            it.toolName.contains("search") && it.status == ExecutionStatus.FAILED
        } || (message.usedWebSearch && message.errorText?.contains("network", ignoreCase = true) == true))
        val steps = if (events.isNotEmpty()) {
            events.map { step(it, running) }
        } else summary?.steps.orEmpty().filter { it.kind != HumanizedStepKind.THOUGHT }.map {
            SparkActivityStepItem(
                it.id, "Activity", it.primaryText, it.secondaryText,
                isCompleted = it.dotState == HumanizedStepDotState.DONE,
                isActive = running && it.dotState == HumanizedStepDotState.ACTIVE,
                isFailed = it.dotState == HumanizedStepDotState.ERROR
            )
        }
        val work = if (duration.isNotEmpty()) "Worked for $duration" else "Activity"
        val result = when {
            stopped -> if (duration.isEmpty()) "Stopped" else "Stopped after $duration"
            failed && message.text.isBlank() -> "Web search failed"
            failed -> "Answered without web results"
            !message.errorText.isNullOrBlank() -> "Response interrupted"
            sources.isNotEmpty() -> "$work · ${sources.size} ${if (sources.size == 1) "source" else "sources"}"
            else -> work
        }
        val active = steps.lastOrNull { it.isActive }
        val live = when {
            !running -> result
            active != null -> active.narration
            message.text.isNotEmpty() -> "Writing answer"
            message.isSearchingWeb -> "Searching websites"
            else -> "Preparing answer"
        }
        return SparkActivityPresentation(
            liveActionLabel = live,
            collapsedSummaryLabel = result,
            narrationLine = if (running) queries.lastOrNull()?.takeUnless { live.contains(it) } else null,
            elapsedSeconds = seconds,
            isRunning = running,
            isStoppedEarly = stopped,
            isSearchFailedOffline = failed,
            queries = queries,
            sources = sources,
            steps = steps,
            unavailable = failedPages,
            durationKnown = elapsedMs >= 0L
        )
    }
}
