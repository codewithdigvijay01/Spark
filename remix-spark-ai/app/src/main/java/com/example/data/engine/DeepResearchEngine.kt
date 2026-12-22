package com.example.data.engine

import com.example.data.gemini.ReasoningIntensity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.cancellation.CancellationException

/**
 * Step 12: Multi-step Deep Research orchestrator.
 *
 * Explicit 3-stage pipeline with visible `ActivityEventEngine` progress steps & cooperative cancellation:
 * 1. **Plan queries** — generates diverse sub-queries covering overview, primary evidence, and comparisons.
 * 2. **Search & read pages** — executes real web search + webpage extraction via [ResearchSandbox] at HIGH depth.
 * 3. **Synthesize with source list** — injects verified page extracts and mandatory numbered citations directive,
 *    or surfaces a clean, human-readable quota/network error message when search fails.
 */
object DeepResearchEngine {

    data class DeepResearchOutcome(
        val taskState: ResearchTaskState?,
        val synthesisPromptBlock: String,
        val errorNote: String? = null
    )

    fun planSubQueries(userQuery: String): List<String> {
        val clean = userQuery.trim().replace(Regex("\\s+"), " ")
        if (clean.isBlank()) return emptyList()
        val shortCore = clean.take(90)
        return linkedSetOf(
            shortCore,
            "$shortCore overview key facts",
            "$shortCore latest analysis sources"
        ).toList()
    }

    suspend fun runMultiStepResearch(
        researchSandbox: ResearchSandbox,
        conversationId: String,
        researchTaskId: String,
        userQuery: String,
        intent: RequestIntent,
        baseSearchDecision: SearchDecision,
        toolCallingSystem: ToolCallingSystem,
        checkpointContext: android.content.Context? = null
    ): DeepResearchOutcome {
        // Stage 1: Adaptive multi-topic research plan (no hardcoded 4/6/9 cap)
        currentCoroutineContext().ensureActive()
        if (ActivityEventEngine.isTaskCancelled(researchTaskId)) {
            throw CancellationException("Deep research cancelled")
        }
        val adaptivePlan = AdaptiveResearchPlanner.plan(
            userQuery = userQuery,
            intent = intent,
            reasoningIntensity = ReasoningIntensity.HIGH,
            explicitDepthOverride = null
        )
        val effectiveTier = if (adaptivePlan.depthTier.ordinal < ResearchDepthTier.DEEP.ordinal) {
            ResearchDepthTier.DEEP
        } else {
            adaptivePlan.depthTier
        }
        val plannedQueries = (baseSearchDecision.generatedQueries + adaptivePlan.initialQueries + planSubQueries(userQuery))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(adaptivePlan.budget.maxQueriesPerRound.coerceAtLeast(6))

        ActivityEventEngine.recordEvent(
            conversationId = conversationId,
            researchTaskId = researchTaskId,
            agentName = "DeepResearch",
            toolName = "deep_research_plan",
            operation = "Planning ${effectiveTier.displayLabel.lowercase()} (${plannedQueries.size} initial queries)",
            status = ExecutionStatus.COMPLETED,
            metadata = mapOf(
                "depthTier" to effectiveTier.wireKey,
                "queries" to plannedQueries.joinToString(" | ")
            )
        )

        // Stage 2: Search & read pages via ResearchSandbox with adaptive depth & checkpoints
        currentCoroutineContext().ensureActive()
        if (ActivityEventEngine.isTaskCancelled(researchTaskId)) {
            throw CancellationException("Deep research cancelled")
        }
        val searchEvent = ActivityEventEngine.recordEvent(
            conversationId = conversationId,
            researchTaskId = researchTaskId,
            agentName = "DeepResearch",
            toolName = "deep_research_search",
            operation = "Searching web & reading source pages",
            status = ExecutionStatus.RUNNING
        )

        val deepDecision = baseSearchDecision.copy(
            shouldSearch = true,
            generatedQueries = plannedQueries,
            requiresBrowserInspection = true
        )

        val taskState = try {
            researchSandbox.executeResearchTask(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                userQuery = userQuery,
                intent = intent,
                searchDecision = deepDecision,
                reasoningIntensity = ReasoningIntensity.HIGH,
                toolCallingSystem = toolCallingSystem,
                explicitDepthTier = effectiveTier,
                checkpointContext = checkpointContext
            )
        } catch (ce: CancellationException) {
            ActivityEventEngine.recordEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                agentName = "DeepResearch",
                toolName = "deep_research_search",
                operation = "Deep research cancelled",
                status = ExecutionStatus.CANCELLED,
                eventId = searchEvent.eventId
            )
            throw ce
        } catch (e: Exception) {
            val friendly = mapFriendlyResearchError(e)
            ActivityEventEngine.recordEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                agentName = "DeepResearch",
                toolName = "deep_research_search",
                operation = friendly,
                status = ExecutionStatus.FAILED,
                eventId = searchEvent.eventId
            )
            return DeepResearchOutcome(
                taskState = null,
                synthesisPromptBlock = "[DEEP RESEARCH NOTICE]: Live web fetching encountered an issue ($friendly). Answer honestly with your knowledge, state that live pages could not be read right now, and never fabricate source URLs.",
                errorNote = friendly
            )
        }

        currentCoroutineContext().ensureActive()
        if (ActivityEventEngine.isTaskCancelled(researchTaskId)) {
            throw CancellationException("Deep research cancelled")
        }

        val openedPages = taskState.inspectedPages.count { it.inspectionSucceeded }
        val citationCount = taskState.citations.size
        if (taskState.status == ExecutionStatus.FAILED) {
            ActivityEventEngine.recordEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                agentName = "DeepResearch",
                toolName = "deep_research_search",
                operation = "Web search providers could not be reached",
                status = ExecutionStatus.FAILED,
                eventId = searchEvent.eventId
            )
            return DeepResearchOutcome(
                taskState = taskState,
                synthesisPromptBlock = taskState.synthesizedContextForAi,
                errorNote = "Live web search failed — answering transparently without fabricated citations."
            )
        }

        ActivityEventEngine.recordEvent(
            conversationId = conversationId,
            researchTaskId = researchTaskId,
            agentName = "DeepResearch",
            toolName = "deep_research_search",
            operation = "Read $openedPages pages across ${taskState.searchQueries.size} queries",
            status = ExecutionStatus.COMPLETED,
            eventId = searchEvent.eventId
        )

        ActivityEventEngine.recordEvent(
            conversationId = conversationId,
            researchTaskId = researchTaskId,
            agentName = "DeepResearch",
            toolName = "deep_research_synthesize",
            operation = "Synthesizing report from $openedPages pages & $citationCount sources",
            status = ExecutionStatus.COMPLETED
        )

        val synthesisBlock = buildString {
            appendLine("[DEEP RESEARCH SYNTHESIS MODE]")
            appendLine("- Produce a clear, well-structured research report with an Executive Summary, Key Findings, Analysis, and a clean Sources section at the end.")
            appendLine("- Ground every factual claim in the inspected web pages below; mark any unverified detail transparently.")
            appendLine("- Include clickable Markdown citations referencing the verified sources.")
            if (taskState.synthesizedContextForAi.isNotBlank()) {
                appendLine()
                appendLine(taskState.synthesizedContextForAi)
            }
            append("[/DEEP RESEARCH SYNTHESIS MODE]")
        }

        return DeepResearchOutcome(
            taskState = taskState,
            synthesisPromptBlock = synthesisBlock
        )
    }

    fun mapFriendlyResearchError(error: Throwable): String {
        val msg = error.message.orEmpty().lowercase()
        return when {
            msg.contains("429") || msg.contains("quota") || msg.contains("rate") ->
                "Search quota reached temporarily — please try again in a moment."
            msg.contains("timeout") || msg.contains("timed out") ->
                "Source pages took too long to respond."
            msg.contains("unknownhost") || msg.contains("network") || msg.contains("offline") ->
                "No internet connection available for deep research."
            else -> "Could not read live web sources right now."
        }
    }
}
