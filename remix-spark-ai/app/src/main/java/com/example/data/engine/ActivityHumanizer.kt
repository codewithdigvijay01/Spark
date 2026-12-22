package com.example.data.engine

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import java.net.URI
import java.util.Locale
import okio.Buffer

/**
 * STEP 1 — REAL ACTIVITY EVENT STREAM & HUMANIZER
 *
 * Typed domain representation of real operations during a turn:
 * SearchStarted, SourceOpened(url, title), SourcesRead(n), ThoughtSummary(text),
 * PluginCalled(plugin, summary), CodeRan(summary), MemorySaved(id), AnswerStarted, Stopped, Failed.
 *
 * - Pure, unit-testable functions turning events into short human sentences (no extra model call).
 * - Merges bursts ("Read 6 pages" instead of six lines).
 * - Caps visible steps per run (~12).
 * - Never includes banned words (Intent Router, Planner Agent, Search Agent, Browser Agent, Synthesis Agent,
 *   5 agents, detect_intent, web_search, HTTP 200, Completed/Running pills, Preparing response...,
 *   Processing, Initializing, Loading..., calendar.events.write, verified, Google LLC, Spark Verified Connector).
 */
sealed interface RealActivityStepEvent {
    data class SearchStarted(val queryCount: Int = 1) : RealActivityStepEvent
    data class SourceOpened(val url: String, val title: String, val domain: String) : RealActivityStepEvent
    data class SourcesRead(val count: Int, val domains: List<String> = emptyList()) : RealActivityStepEvent
    data class ThoughtSummary(val text: String) : RealActivityStepEvent
    data class PluginCalled(
        val pluginId: String,
        val pluginName: String,
        val summary: String,
        val accountEmail: String? = null
    ) : RealActivityStepEvent
    data class CodeRan(val summary: String, val code: String = "", val output: String = "") : RealActivityStepEvent
    data class MemorySaved(val memoryId: String, val previewText: String = "") : RealActivityStepEvent
    data object AnswerStarted : RealActivityStepEvent
    data object Stopped : RealActivityStepEvent
    data class Failed(val reason: String) : RealActivityStepEvent
}

enum class HumanizedStepKind {
    SEARCH,
    SOURCES_READ,
    THOUGHT,
    PLUGIN,
    CODE,
    MEMORY,
    ANSWER_READY,
    STOPPED,
    ERROR
}

enum class HumanizedStepDotState {
    DONE,
    ACTIVE,
    ERROR
}

data class SourceDomainChip(
    val url: String,
    val title: String,
    val domain: String,
    val snippet: String = "",
    val pageRead: Boolean = false
)

data class HumanizedTimelineStep(
    val id: String,
    val kind: HumanizedStepKind,
    val primaryText: String,
    val secondaryText: String? = null,
    val dotState: HumanizedStepDotState = HumanizedStepDotState.DONE,
    val sourceChips: List<SourceDomainChip> = emptyList(),
    val pluginId: String? = null,
    val pluginName: String? = null,
    val connectedEmail: String? = null,
    val codeSnippet: String? = null,
    val codeOutput: String? = null,
    val memoryId: String? = null
)

data class CompactRunActivitySummary(
    val title: String,
    val secondaryLine: String,
    val inlineRunningText: String?,
    val steps: List<HumanizedTimelineStep>,
    val sources: List<SourceDomainChip>,
    val connectedAccountEmail: String? = null,
    val isRunning: Boolean = false,
    val isStopped: Boolean = false,
    val isPartialBudget: Boolean = false,
    val hasError: Boolean = false,
    val errorText: String? = null,
    val elapsedMs: Long? = null
) {
    val hasMeaningfulWork: Boolean
        get() = steps.isNotEmpty() || sources.isNotEmpty()
}

object ActivityHumanizer {

    const val MAX_VISIBLE_STEPS = 12

    private val BANNED_PATTERNS = listOf(
        Regex("(?i)\\b(intent\\s*router|planner\\s*agent|search\\s*agent|browser\\s*agent|synthesis\\s*agent|extraction\\s*agent|comparison\\s*agent|research\\s*team|live\\s*activity)\\b"),
        Regex("(?i)\\b(detect_intent|web_search|browser_inspect|extract_product_specs|compare_products|generate_structured_cards)\\b"),
        Regex("(?i)\\bhttp\\s*[0-9]{3}\\b"),
        Regex("(?i)\\b(preparing\\s+response|initializing|processing|loading)\\.*"),
        Regex("(?i)\\b(authenticity\\s+verified|permissions\\s+verified|spark\\s+verified\\s+connector|verified\\s+execution\\s+timeline|write\\s*·\\s*verified|google\\s+llc)\\b"),
        Regex("(?i)\\b(calendar\\.events\\.[a-z]+|gmail\\.[a-z.]+|drive\\.[a-z.]+)\\b")
    )

    fun sanitizeUserFacingStepText(raw: String): String {
        var text = raw.trim()
        for (pattern in BANNED_PATTERNS) {
            text = text.replace(pattern, "").trim()
        }
        text = text
            .replace(Regex("\\(\\s*\\)"), "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '·', '-', ':', ',')
        return text
    }

    fun extractCleanDomain(url: String): String {
        return try {
            val host = URI(url.trim()).host?.lowercase(Locale.US)?.removePrefix("www.").orEmpty()
            host.ifBlank { "web" }
        } catch (_: Exception) {
            url.substringAfter("://").substringBefore("/").removePrefix("www.").lowercase(Locale.US).ifBlank { "web" }
        }
    }

    /**
     * Condenses a raw thought summary from the model into one short human sentence (max ~110 chars).
     */
    fun condenseThoughtSummary(rawThought: String): String? {
        val cleaned = rawThought
            .replace(Regex("[*_#`>~]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length < 8) return null
        val firstSentence = cleaned.split(Regex("(?<=[.!?])\\s+"))
            .firstOrNull { it.length >= 8 }
            ?: cleaned
        val sanitized = sanitizeUserFacingStepText(firstSentence)
        if (sanitized.isBlank()) return null
        return if (sanitized.length > 110) {
            sanitized.take(107).trimEnd() + "…"
        } else {
            sanitized
        }
    }

    /**
     * Converts low-level [ActivityEvent] records + grounding sources into a clean, burst-merged
     * [CompactRunActivitySummary] with <= 12 human steps and zero banned jargon.
     */
    fun buildSummary(
        events: List<ActivityEvent>,
        sources: List<SourceDomainChip> = emptyList(),
        isStreaming: Boolean = false,
        hasAnswerStarted: Boolean = false,
        customTitle: String? = null,
        userQueryHint: String = "",
        errorMessage: String? = null
    ): CompactRunActivitySummary {
        val steps = mutableListOf<HumanizedTimelineStep>()
        val openedSourcesMap = LinkedHashMap<String, SourceDomainChip>()
        var searchCount = 0
        var isSearchActive = false
        var isReadingPagesActive = false
        var activeReadingCount = 0
        var partialBudgetReached = false
        var isStopped = false
        var hasError = !errorMessage.isNullOrBlank()
        var connectedEmail: String? = null

        // Collect all explicitly opened pages from BrowserAgent / UrlContextFetcher
        val browserOpeningUrls = LinkedHashSet<String>()
        val browserCompletedChips = LinkedHashMap<String, SourceDomainChip>()

        for (ev in events) {
            if (ev.status == ExecutionStatus.CANCELLED || ev.toolName == "cancel_task") {
                isStopped = true
            }
            if (ev.metadata["budgetReached"] == "true") {
                partialBudgetReached = true
            }
            val urlMeta = ev.metadata["url"].orEmpty()
            val domainMeta = ev.metadata["domain"].orEmpty().ifBlank {
                if (urlMeta.isNotBlank()) extractCleanDomain(urlMeta) else ""
            }
            val titleMeta = ev.metadata["title"].orEmpty().ifBlank { domainMeta }

            if (ev.toolName == "browser_inspect" || ev.agentName == "BrowserAgent") {
                val stage = ev.metadata["stage"].orEmpty()
                if (ev.status == ExecutionStatus.RUNNING || stage == "opening_started") {
                    if (urlMeta.isNotBlank()) browserOpeningUrls.add(urlMeta)
                    isReadingPagesActive = true
                } else if (ev.status == ExecutionStatus.COMPLETED &&
                    (stage == "opened" || stage == "content_extracted" || stage == "page_read")
                ) {
                    val key = urlMeta.ifBlank { domainMeta }
                    if (key.isNotBlank()) {
                        val chip = SourceDomainChip(
                            url = urlMeta.ifBlank { "https://$domainMeta" },
                            title = titleMeta.ifBlank { domainMeta },
                            domain = domainMeta.ifBlank { extractCleanDomain(urlMeta) },
                            snippet = ev.metadata["snippet"].orEmpty().take(250),
                            pageRead = true
                        )
                        browserCompletedChips[key] = chip
                        openedSourcesMap[chip.url] = chip
                    }
                }
            }
        }

        // Also merge any external grounding sources
        for (src in sources) {
            if (src.url.isNotBlank()) {
                if (src.pageRead) browserCompletedChips.putIfAbsent(src.url, src)
                openedSourcesMap.putIfAbsent(src.url, src)
            }
        }

        // 1. Search step (merged across rounds)
        val searchEvents = events.filter { it.toolName == "web_search" || it.agentName == "SearchAgent" }
        if (searchEvents.isNotEmpty()) {
            searchCount = searchEvents.size
            isSearchActive = searchEvents.any { it.status == ExecutionStatus.RUNNING } && browserCompletedChips.isEmpty()
            val queryPreview = searchEvents.lastOrNull()?.metadata?.get("queryPreview")?.takeIf { it.isNotBlank() }
            val label = when {
                isSearchActive -> "Searching the web"
                searchCount > 1 -> "Searched the web ($searchCount rounds)"
                else -> "Searched the web"
            }
            steps.add(
                HumanizedTimelineStep(
                    id = "step_search",
                    kind = HumanizedStepKind.SEARCH,
                    primaryText = label,
                    secondaryText = queryPreview,
                    dotState = if (isSearchActive && isStreaming && !hasAnswerStarted) {
                        HumanizedStepDotState.ACTIVE
                    } else {
                        HumanizedStepDotState.DONE
                    }
                )
            )
        }

        // 2. Merged "Read N pages" step (burst merged instead of N separate lines)
        val totalReadCount = browserCompletedChips.size
        activeReadingCount = (browserOpeningUrls.size - browserCompletedChips.size).coerceAtLeast(
            if (isReadingPagesActive && totalReadCount == 0) 1 else 0
        )
        val stillReading = isStreaming && !hasAnswerStarted && activeReadingCount > 0 && browserCompletedChips.size < browserOpeningUrls.size

        if (stillReading || totalReadCount > 0) {
            val chipsToDisplay = if (browserCompletedChips.isNotEmpty()) {
                browserCompletedChips.values.toList()
            } else {
                openedSourcesMap.values.toList()
            }
            val primaryLabel = when {
                stillReading && totalReadCount == 0 -> {
                    val count = browserOpeningUrls.size.coerceAtLeast(1)
                    if (count == 1) "Reading 1 page" else "Reading $count pages"
                }
                stillReading && totalReadCount > 0 -> {
                    "Reading ${browserOpeningUrls.size} pages ($totalReadCount read)"
                }
                totalReadCount == 1 -> "Read 1 page"
                else -> "Read $totalReadCount pages"
            }
            steps.add(
                HumanizedTimelineStep(
                    id = "step_sources_read",
                    kind = HumanizedStepKind.SOURCES_READ,
                    primaryText = primaryLabel,
                    secondaryText = chipsToDisplay.map { it.domain }.distinct().take(4).joinToString(" · ").takeIf { it.isNotBlank() },
                    dotState = if (stillReading) HumanizedStepDotState.ACTIVE else HumanizedStepDotState.DONE,
                    sourceChips = chipsToDisplay.take(8)
                )
            )
        }

        // 3. Thought summaries (condensed to 1 short sentence each, max 3)
        val thoughtEvents = events.filter { it.toolName == "thought_summary" || it.agentName == "ThoughtSummary" }
        val distinctThoughts = LinkedHashSet<String>()
        for (tEv in thoughtEvents) {
            val condensed = condenseThoughtSummary(tEv.operation) ?: continue
            distinctThoughts.add(condensed)
        }
        distinctThoughts.take(3).forEachIndexed { idx, thoughtSentence ->
            val isLastActiveThought = isStreaming && !hasAnswerStarted && idx == distinctThoughts.size.coerceAtMost(3) - 1
            steps.add(
                HumanizedTimelineStep(
                    id = "step_thought_$idx",
                    kind = HumanizedStepKind.THOUGHT,
                    primaryText = thoughtSentence,
                    dotState = if (isLastActiveThought) HumanizedStepDotState.ACTIVE else HumanizedStepDotState.DONE
                )
            )
        }

        // 4. Plugin steps (plain human words, connected email only inside sheet)
        val pluginEvents = events.filter {
            it.agentName == "PluginEngine" ||
                it.agentName == "PluginRuntime" ||
                it.metadata.containsKey("pluginId") ||
                it.metadata.containsKey("pluginName")
        }
        val seenPluginLines = LinkedHashSet<String>()
        for (pEv in pluginEvents) {
            val pluginId = pEv.metadata["pluginId"].orEmpty()
            val pluginName = pEv.metadata["pluginName"].orEmpty().ifBlank {
                when {
                    pluginId.contains("calendar") -> "Google Calendar"
                    pluginId.contains("gmail") -> "Gmail"
                    pluginId.contains("drive") -> "Google Drive"
                    else -> "Plugin"
                }
            }
            val email = pEv.metadata["accountEmail"]?.takeIf { it.isNotBlank() }
            if (email != null) connectedEmail = email

            val plainStep = humanizePluginEvent(pEv, pluginName) ?: continue
            if (!seenPluginLines.add(plainStep)) continue

            val isRunningStep = pEv.status == ExecutionStatus.RUNNING && isStreaming && !hasAnswerStarted
            val isErrorStep = pEv.status == ExecutionStatus.FAILED
            if (isErrorStep) hasError = true

            steps.add(
                HumanizedTimelineStep(
                    id = "step_plugin_${pEv.eventId}",
                    kind = HumanizedStepKind.PLUGIN,
                    primaryText = plainStep,
                    dotState = when {
                        isErrorStep -> HumanizedStepDotState.ERROR
                        isRunningStep -> HumanizedStepDotState.ACTIVE
                        else -> HumanizedStepDotState.DONE
                    },
                    pluginId = pluginId,
                    pluginName = pluginName,
                    connectedEmail = email
                )
            )
        }

        // 5. Vision / Image / Analytics steps if used
        val visionEvents = events.filter { it.toolName == "analyze_image" || it.agentName == "VisionService" }
        if (visionEvents.isNotEmpty()) {
            val isVisionRunning = visionEvents.any { it.status == ExecutionStatus.RUNNING } && isStreaming && !hasAnswerStarted
            steps.add(
                HumanizedTimelineStep(
                    id = "step_vision",
                    kind = HumanizedStepKind.THOUGHT,
                    primaryText = if (isVisionRunning) "Examining attached image" else "Examined attached image",
                    dotState = if (isVisionRunning) HumanizedStepDotState.ACTIVE else HumanizedStepDotState.DONE
                )
            )
        }

        // 6. Python Sandbox / Code Execution steps
        val codeEvents = events.filter { it.toolName == "python_sandbox" || it.agentName == "SparkWorkspace" }
        codeEvents.forEachIndexed { idx, cEv ->
            val isCodeRunning = cEv.status == ExecutionStatus.RUNNING && isStreaming && !hasAnswerStarted
            val isCodeError = cEv.status == ExecutionStatus.FAILED
            steps.add(
                HumanizedTimelineStep(
                    id = "step_code_$idx",
                    kind = HumanizedStepKind.CODE,
                    primaryText = if (isCodeRunning) "Running Python script" else "Ran a Python script",
                    secondaryText = sanitizeUserFacingStepText(cEv.operation).takeIf {
                        it.isNotBlank() && !it.equals("Ran a Python script", ignoreCase = true)
                    },
                    dotState = when {
                        isCodeError -> HumanizedStepDotState.ERROR
                        isCodeRunning -> HumanizedStepDotState.ACTIVE
                        else -> HumanizedStepDotState.DONE
                    },
                    codeSnippet = cEv.metadata["code"],
                    codeOutput = cEv.metadata["output"]
                )
            )
        }

        // 7. Memory saved step (Step 6 hook)
        val memoryEvents = events.filter { it.toolName == "memory_save" || it.agentName == "MemoryEngine" }
        memoryEvents.forEachIndexed { idx, mEv ->
            val memId = mEv.metadata["memoryId"].orEmpty()
            val memPreview = mEv.metadata["memoryText"].orEmpty().ifBlank { mEv.operation }
            steps.add(
                HumanizedTimelineStep(
                    id = "step_memory_$idx",
                    kind = HumanizedStepKind.MEMORY,
                    primaryText = "Added to memory",
                    secondaryText = memPreview.takeIf { it.isNotBlank() && !it.equals("Added to memory", ignoreCase = true) },
                    dotState = HumanizedStepDotState.DONE,
                    memoryId = memId.ifBlank { null }
                )
            )
        }

        // Cap visible intermediate steps so total stays <= MAX_VISIBLE_STEPS (12)
        val cappedSteps = if (steps.size > MAX_VISIBLE_STEPS - 1) {
            steps.take(MAX_VISIBLE_STEPS - 1).toMutableList()
        } else {
            steps.toMutableList()
        }

        // Terminal row when finished or stopped or errored
        if (cappedSteps.isNotEmpty()) {
            when {
                hasError && !errorMessage.isNullOrBlank() -> {
                    cappedSteps.add(
                        HumanizedTimelineStep(
                            id = "step_failed",
                            kind = HumanizedStepKind.ERROR,
                            primaryText = sanitizeUserFacingStepText(errorMessage).ifBlank { "Stopped due to an error" },
                            dotState = HumanizedStepDotState.ERROR
                        )
                    )
                }
                isStopped -> {
                    cappedSteps.add(
                        HumanizedTimelineStep(
                            id = "step_stopped",
                            kind = HumanizedStepKind.STOPPED,
                            primaryText = "Stopped",
                            dotState = HumanizedStepDotState.DONE
                        )
                    )
                }
                !isStreaming -> {
                    cappedSteps.add(
                        HumanizedTimelineStep(
                            id = "step_answer_ready",
                            kind = HumanizedStepKind.ANSWER_READY,
                            primaryText = "Answer ready",
                            secondaryText = if (partialBudgetReached) "Answered with verified sources found within limit" else null,
                            dotState = HumanizedStepDotState.DONE
                        )
                    )
                }
            }
        }

        // A completed response must retain the provider's exact citation order.
        val allSources = if (sources.isNotEmpty()) sources.distinctBy { it.url } else openedSourcesMap.values.toList()
        val actionStepCount = cappedSteps.count { it.kind != HumanizedStepKind.ANSWER_READY }

        val activeInlineStep = if (isStreaming && !hasAnswerStarted) {
            cappedSteps.lastOrNull { it.dotState == HumanizedStepDotState.ACTIVE }?.primaryText
                ?: cappedSteps.lastOrNull()?.primaryText
        } else {
            null
        }

        val resolvedTitle = when {
            !customTitle.isNullOrBlank() -> sanitizeUserFacingStepText(customTitle)
            isStopped -> "Stopped early"
            hasError -> "Couldn't finish task"
            else -> buildFallbackPastTenseTitle(
                steps = cappedSteps,
                userQueryHint = userQueryHint
            )
        }

        val secondarySummaryLine = when {
            isStreaming -> {
                activeInlineStep
                    ?: cappedSteps.lastOrNull { it.kind != HumanizedStepKind.ANSWER_READY }?.primaryText
                    ?: buildCountsSubtitle(actionStepCount, allSources.size)
            }
            else -> buildCountsSubtitle(actionStepCount, allSources.size)
        }

        return CompactRunActivitySummary(
            title = resolvedTitle,
            secondaryLine = secondarySummaryLine,
            inlineRunningText = activeInlineStep,
            steps = cappedSteps,
            sources = allSources,
            connectedAccountEmail = connectedEmail,
            isRunning = isStreaming,
            isStopped = isStopped,
            isPartialBudget = partialBudgetReached,
            hasError = hasError,
            errorText = errorMessage
        )
    }

    private fun buildCountsSubtitle(stepCount: Int, sourceCount: Int): String {
        val stepPart = if (stepCount == 1) "1 step" else "$stepCount steps"
        return if (sourceCount > 0) {
            val sourcePart = if (sourceCount == 1) "1 source" else "$sourceCount sources"
            "$stepPart · $sourcePart"
        } else {
            stepPart
        }
    }

    /**
     * Converts a plugin event into plain human words without scope strings or fake verification claims.
     */
    private fun humanizePluginEvent(ev: ActivityEvent, pluginName: String): String? {
        val eventType = ev.metadata["eventType"].orEmpty()
        val rawOp = ev.operation.removePrefix("$pluginName:").trim()

        // Skip internal noisy/banned verification or discovery steps
        if (eventType in setOf("task_started", "plugin_discovered", "plugin_verified", "permission_verified", "installation_started", "installation_completed")) {
            return null
        }

        return when (eventType) {
            "authentication_completed" -> "Connected to $pluginName"
            "authentication_required" -> "Needs your permission to connect $pluginName"
            "tool_started" -> {
                when {
                    rawOp.contains("calendar", ignoreCase = true) && rawOp.contains("event", ignoreCase = true) ->
                        "Looking at your calendar events"
                    rawOp.contains("inbox", ignoreCase = true) || rawOp.contains("email", ignoreCase = true) ->
                        "Checking your messages in $pluginName"
                    rawOp.contains("draft", ignoreCase = true) ->
                        "Preparing a draft in $pluginName"
                    rawOp.contains("drive", ignoreCase = true) || rawOp.contains("file", ignoreCase = true) ->
                        "Searching your files in $pluginName"
                    else -> sanitizeUserFacingStepText(rawOp).ifBlank { "Checking $pluginName" }
                }
            }
            "tool_completed", "task_completed" -> {
                when {
                    rawOp.contains("title and duration", ignoreCase = true) || rawOp.contains("title & duration", ignoreCase = true) ->
                        "Needs a title and duration from you"
                    rawOp.contains("Confirmation required", ignoreCase = true) || rawOp.contains("Awaiting", ignoreCase = true) ->
                        "Waiting for your confirmation"
                    rawOp.contains("tomorrow", ignoreCase = true) ->
                        "Looked at tomorrow's events"
                    rawOp.contains("upcoming", ignoreCase = true) || (pluginName.contains("Calendar") && rawOp.contains("checked", ignoreCase = true)) ->
                        "Checked your calendar"
                    pluginName.contains("Calendar") && rawOp.contains("scheduled", ignoreCase = true) ->
                        "Scheduled your event in Google Calendar"
                    pluginName.contains("Gmail") && rawOp.contains("draft", ignoreCase = true) ->
                        "Drafted an email in Gmail"
                    pluginName.contains("Gmail") && rawOp.contains("summarized", ignoreCase = true) ->
                        "Checked your recent emails"
                    else -> {
                        val cleaned = sanitizeUserFacingStepText(rawOp)
                            .replace(Regex("\\([^)]*@[^)]*\\)"), "") // Strip inline email from step text; email goes in sheet header/row
                            .trim()
                        cleaned.ifBlank { "Checked $pluginName" }
                    }
                }
            }
            "tool_failed" -> "Couldn't complete $pluginName action"
            else -> {
                if (rawOp.contains("Authenticity", ignoreCase = true) ||
                    rawOp.contains("Permissions", ignoreCase = true) ||
                    rawOp.contains("Finding the required", ignoreCase = true) ||
                    rawOp.contains("COMPLETED", ignoreCase = true) ||
                    rawOp.contains("SKILL_APPLIED", ignoreCase = true) ||
                    rawOp.contains("CLARIFICATION_REQUIRED", ignoreCase = true)
                ) {
                    null
                } else {
                    val cleaned = sanitizeUserFacingStepText(rawOp)
                        .replace(Regex("\\([^)]*@[^)]*\\)"), "")
                        .trim()
                    cleaned.takeIf { it.isNotBlank() }
                }
            }
        }
    }

    /**
     * Generates a clean 2-5 word past-tense title from real events when the model title hasn't arrived yet.
     */
    fun buildFallbackPastTenseTitle(
        steps: List<HumanizedTimelineStep>,
        userQueryHint: String
    ): String {
        val pluginStep = steps.firstOrNull { it.kind == HumanizedStepKind.PLUGIN }
        if (pluginStep != null) {
            val pName = pluginStep.pluginName ?: "Plugin"
            val pText = pluginStep.primaryText.lowercase(Locale.US)
            return when {
                pText.contains("draft") -> "Drafted a reply"
                pText.contains("scheduled") -> "Scheduled calendar event"
                pName.contains("Calendar", ignoreCase = true) -> "Checked Google Calendar"
                pName.contains("Gmail", ignoreCase = true) -> "Checked Gmail"
                pName.contains("Drive", ignoreCase = true) -> "Checked Google Drive"
                else -> "Used $pName"
            }
        }

        val codeStep = steps.firstOrNull { it.kind == HumanizedStepKind.CODE }
        if (codeStep != null) {
            return "Ran a Python script"
        }

        val hasSearchOrRead = steps.any { it.kind == HumanizedStepKind.SEARCH || it.kind == HumanizedStepKind.SOURCES_READ }
        if (hasSearchOrRead) {
            // §5 S2 (E3 fix): Single source of truth — count cleaned & deduped sources so activity row matches Sources strip & sheet
            val cleanedCount = com.example.data.chat.output.SparkSourceFilter.cleanAndDedupe(
                steps.flatMap { it.sourceChips }.map { chip ->
                    com.example.data.chat.output.RawSourceInput(
                        title = chip.title,
                        url = chip.url,
                        snippet = chip.domain
                    )
                }
            ).size
            return if (cleanedCount > 0) {
                "Searched the web · $cleanedCount ${if (cleanedCount == 1) "source" else "sources"}"
            } else {
                "Searched the web"
            }
        }

        val hasMemory = steps.any { it.kind == HumanizedStepKind.MEMORY }
        if (hasMemory) {
            return "Saved to memory"
        }

        val hasThought = steps.any { it.kind == HumanizedStepKind.THOUGHT }
        if (hasThought) {
            return "Thought through answer"
        }

        return "Completed request"
    }

    private fun extractShortTopicWords(query: String, maxWords: Int = 3): String {
        val stopWords = setOf(
            "what", "is", "are", "the", "latest", "research", "about", "tell", "me", "please",
            "can", "you", "find", "search", "for", "how", "to", "in", "of", "and", "or", "a", "an",
            "features", "updates", "explain", "compare", "check", "my", "on", "with"
        )
        val tokens = query
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.length >= 2 && it.lowercase(Locale.US) !in stopWords }
            .take(maxWords)
        return tokens.joinToString(" ")
    }

    /**
     * Serializes a [CompactRunActivitySummary] to a compact JSON object string so it can be stored
     * additively inside `MessageEntity.variants` without any Room migration.
     */
    fun serializeCompactSummaryToJson(summary: CompactRunActivitySummary): String {
        if (!summary.hasMeaningfulWork) return "[]"
        val buffer = Buffer()
        JsonWriter.of(buffer).use { writer ->
            writer.beginArray()
            writer.beginObject()
            writer.name("_type").value("spark_activity_summary_v2")
            writer.name("title").value(summary.title)
            writer.name("secondaryLine").value(summary.secondaryLine)
            summary.connectedAccountEmail?.let { writer.name("connectedAccountEmail").value(it) }
            summary.elapsedMs?.let { writer.name("elapsedMs").value(it.toString()) }
            writer.name("isStopped").value(summary.isStopped)
            writer.name("isPartialBudget").value(summary.isPartialBudget)

            writer.name("steps").beginArray()
            summary.steps.forEach { step ->
                writer.beginObject()
                writer.name("id").value(step.id)
                writer.name("kind").value(step.kind.name)
                writer.name("primaryText").value(step.primaryText)
                step.secondaryText?.let { writer.name("secondaryText").value(it) }
                writer.name("dotState").value(step.dotState.name)
                step.pluginId?.let { writer.name("pluginId").value(it) }
                step.pluginName?.let { writer.name("pluginName").value(it) }
                step.connectedEmail?.let { writer.name("connectedEmail").value(it) }
                step.codeSnippet?.let { writer.name("codeSnippet").value(it) }
                step.codeOutput?.let { writer.name("codeOutput").value(it) }
                step.memoryId?.let { writer.name("memoryId").value(it) }
                if (step.sourceChips.isNotEmpty()) {
                    writer.name("sourceChips").beginArray()
                    step.sourceChips.forEach { chip ->
                        writer.beginObject()
                        writer.name("url").value(chip.url)
                        writer.name("title").value(chip.title)
                        writer.name("domain").value(chip.domain)
                        if (chip.snippet.isNotBlank()) writer.name("snippet").value(chip.snippet.take(250))
                        if (chip.pageRead) writer.name("pageRead").value(true)
                        writer.endObject()
                    }
                    writer.endArray()
                }
                writer.endObject()
            }
            writer.endArray()

            writer.name("sources").beginArray()
            summary.sources.forEach { src ->
                writer.beginObject()
                writer.name("url").value(src.url)
                writer.name("title").value(src.title)
                writer.name("domain").value(src.domain)
                if (src.snippet.isNotBlank()) writer.name("snippet").value(src.snippet.take(250))
                if (src.pageRead) writer.name("pageRead").value(true)
                writer.endObject()
            }
            writer.endArray()

            writer.endObject()
            writer.endArray()
        }
        return buffer.readUtf8()
    }

    /**
     * Parses a persisted [CompactRunActivitySummary] from `MessageEntity.variants` if present.
     */
    fun parseCompactSummaryFromJson(variantsJson: String): CompactRunActivitySummary? {
        if (variantsJson.isBlank() || variantsJson == "[]") return null
        return try {
            val buffer = Buffer().writeUtf8(variantsJson)
            JsonReader.of(buffer).use { reader ->
                if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) return null
                reader.beginArray()
                var parsedSummary: CompactRunActivitySummary? = null
                while (reader.hasNext()) {
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    reader.beginObject()
                    var type = ""
                    var title = "Completed request"
                    var secondaryLine = ""
                    var connectedEmail: String? = null
                    var isStopped = false
                    var isPartial = false
                    val steps = mutableListOf<HumanizedTimelineStep>()
                    val sources = mutableListOf<SourceDomainChip>()
                    var elapsed: Long? = null

                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "_type" -> type = reader.nextStringOrEmpty()
                            "title" -> title = reader.nextStringOrEmpty().ifBlank { "Completed request" }
                            "secondaryLine" -> secondaryLine = reader.nextStringOrEmpty()
                            "connectedAccountEmail" -> connectedEmail = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                            "isStopped" -> isStopped = reader.nextBooleanOrFalse()
                            "elapsedMs" -> elapsed = reader.nextStringOrEmpty().toLongOrNull()?.takeIf { it >= 0 }
                            "isPartialBudget" -> isPartial = reader.nextBooleanOrFalse()
                            "steps" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    var idx = 0
                                    while (reader.hasNext()) {
                                        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                                            reader.skipValue()
                                            continue
                                        }
                                        reader.beginObject()
                                        var id = "step_${idx++}"
                                        var kindStr = "THOUGHT"
                                        var primaryText = ""
                                        var secondaryText: String? = null
                                        var dotStateStr = "DONE"
                                        var pluginId: String? = null
                                        var pluginName: String? = null
                                        var stepEmail: String? = null
                                        var codeSnippet: String? = null
                                        var codeOutput: String? = null
                                        var memoryId: String? = null
                                        val chips = mutableListOf<SourceDomainChip>()

                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "id" -> id = reader.nextStringOrEmpty().ifBlank { id }
                                                "kind" -> kindStr = reader.nextStringOrEmpty().ifBlank { "THOUGHT" }
                                                "primaryText" -> primaryText = reader.nextStringOrEmpty()
                                                "secondaryText" -> secondaryText = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                                                "dotState" -> dotStateStr = reader.nextStringOrEmpty().ifBlank { "DONE" }
                                                "pluginId" -> pluginId = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                                                "pluginName" -> pluginName = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                                                "connectedEmail" -> stepEmail = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                                                "codeSnippet" -> codeSnippet = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                                                "codeOutput" -> codeOutput = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                                                "memoryId" -> memoryId = reader.nextStringOrEmpty().takeIf { it.isNotBlank() }
                                                "sourceChips" -> {
                                                    if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                                        reader.beginArray()
                                                        while (reader.hasNext()) {
                                                            parseSourceChipObject(reader)?.let { chips.add(it) }
                                                        }
                                                        reader.endArray()
                                                    } else {
                                                        reader.skipValue()
                                                    }
                                                }
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()

                                        val kind = runCatching { HumanizedStepKind.valueOf(kindStr) }
                                            .getOrDefault(HumanizedStepKind.THOUGHT)
                                        val dotState = runCatching { HumanizedStepDotState.valueOf(dotStateStr) }
                                            .getOrDefault(HumanizedStepDotState.DONE)
                                        steps.add(
                                            HumanizedTimelineStep(
                                                id = id,
                                                kind = kind,
                                                primaryText = primaryText,
                                                secondaryText = secondaryText,
                                                dotState = dotState,
                                                sourceChips = chips,
                                                pluginId = pluginId,
                                                pluginName = pluginName,
                                                connectedEmail = stepEmail,
                                                codeSnippet = codeSnippet,
                                                codeOutput = codeOutput,
                                                memoryId = memoryId
                                            )
                                        )
                                    }
                                    reader.endArray()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            "sources" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        parseSourceChipObject(reader)?.let { sources.add(it) }
                                    }
                                    reader.endArray()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()

                    if (type == "spark_activity_summary_v2" && parsedSummary == null) {
                        parsedSummary = CompactRunActivitySummary(
                            title = title,
                            secondaryLine = secondaryLine,
                            inlineRunningText = null,
                            steps = steps,
                            sources = sources,
                            connectedAccountEmail = connectedEmail,
                            isRunning = false,
                            isStopped = isStopped,
                            isPartialBudget = isPartial,
                            elapsedMs = elapsed
                        )
                    }
                }
                reader.endArray()
                parsedSummary
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonReader.nextStringOrEmpty(): String {
        return when (peek()) {
            JsonReader.Token.STRING, JsonReader.Token.NUMBER -> nextString()
            JsonReader.Token.NULL -> {
                nextNull<Unit>()
                ""
            }
            else -> {
                skipValue()
                ""
            }
        }
    }

    private fun JsonReader.nextBooleanOrFalse(): Boolean {
        return when (peek()) {
            JsonReader.Token.BOOLEAN -> nextBoolean()
            else -> {
                skipValue()
                false
            }
        }
    }

    private fun parseSourceChipObject(reader: JsonReader): SourceDomainChip? {
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return null
        }
        reader.beginObject()
        var url = ""
        var title = ""
        var domain = ""
        var snippet = ""
        var pageRead = false
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "url" -> url = reader.nextStringOrEmpty()
                "title" -> title = reader.nextStringOrEmpty()
                "domain" -> domain = reader.nextStringOrEmpty()
                "snippet" -> snippet = reader.nextStringOrEmpty().take(250)
                "pageRead" -> pageRead = reader.nextBooleanOrFalse()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (url.isBlank()) return null
        val fallbackDomain = extractCleanDomain(url)
        return SourceDomainChip(
            url = url,
            title = title.ifBlank { fallbackDomain },
            domain = domain.ifBlank { fallbackDomain },
            snippet = snippet,
            pageRead = pageRead
        )
    }
}
