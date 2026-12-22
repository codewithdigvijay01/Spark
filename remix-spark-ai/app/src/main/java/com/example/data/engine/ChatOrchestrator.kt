package com.example.data.engine

import android.content.Context
import com.example.data.SparkAIOrchestrator
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.data.gemini.WebSourceChip
import com.example.data.navigation.SparkPlace
import com.example.ui.screens.main.SelectedTool
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * 1 & 9. COMPLETE CHAT ORCHESTRATOR
 * Coordinates:
 * - [IntentDetectionService]
 * - [AiModelRouter]
 * - [SearchDecisionEngine]
 * - [ToolCallingSystem]
 * - [ResearchSandbox] (Planner, SearchAgent, BrowserAgent, ExtractionAgent, ComparisonAgent, FinalResponseAgent)
 * - [VisionService]
 * - [DataAnalysisService]
 * - [CitationManager]
 * - [StructuredResponseEngine]
 * - [ActivityEventEngine]
 * - [GeminiRestClient]
 */
/**
 * Thrown when an explicit Web Search or Deep Research run fails to retrieve any verified web results.
 * Ensures the UI retains an honest error state with Retry rather than silently downgrading to an
 * ungrounded normal answer or fabricating search completion.
 */
class WebSearchFailedException(
    message: String,
    val providerError: String? = null
) : Exception(message)

class ChatOrchestrator(
    private val context: Context,
    private val restClient: GeminiRestClient = GeminiRestClient(context.applicationContext),
    private val researchSandbox: ResearchSandbox = ResearchSandbox(),
    private val toolCallingSystem: ToolCallingSystem = ToolCallingSystem(),
    private val hasAccess: (SparkPlace) -> Boolean = { true }
) {

    fun executeAndStream(
        conversationId: String,
        researchTaskId: String = UUID.randomUUID().toString(),
        historyTurns: List<ConversationTurn>,
        selectedTool: SelectedTool?,
        explicitWebSearch: Boolean,
        requestedModel: SparkAiModel,
        reasoningIntensity: ReasoningIntensity,
        activePersonaId: String = "default",
        dontUseMemoryForChat: Boolean = false,
        examMode: Boolean = false,
        webSearchStrictlyDisabled: Boolean = false,
        perMessageWebOverride: PerMessageWebOverride = if (webSearchStrictlyDisabled) PerMessageWebOverride.FORCE_OFF else if (explicitWebSearch) PerMessageWebOverride.FORCE_ON else PerMessageWebOverride.AUTO,
        explicitResearchTier: ResearchDepthTier? = null,
        deepThinkActive: Boolean = false,
        responsePlan: SparkResponsePlan? = null,
        confirmedRelayText: String? = null
    ): Flow<OrchestratorStreamEvent> = channelFlow {
        val latestUserTurn = historyTurns.lastOrNull { it.isUser }
        val userQuery = latestUserTurn?.text.orEmpty()
        val inlineAttachments = latestUserTurn?.inlineAttachments.orEmpty()
        com.example.data.taskspine.SparkTaskSpine.attachActivityBridge(context)

        // Subscribe to real-time ActivityEventEngine updates for this researchTaskId
        val eventCollectorJob = launch {
            ActivityEventEngine.observeTaskEvents(researchTaskId).collect { events ->
                val latest = events.lastOrNull() ?: return@collect
                send(
                    OrchestratorStreamEvent.ActivityUpdated(
                        latestEvent = latest,
                        allEvents = events,
                        stageSummary = latest.operation
                    )
                )
            }
        }

        val idempotencyKey = "${conversationId}_${userQuery.trim().hashCode()}_${selectedTool?.id.orEmpty()}"
        var taskPersisted = false

        try {
            currentCoroutineContext().ensureActive()

            // 1. Detect Request Intent
            val intent = IntentDetectionService.detectIntent(
                userQuery = userQuery,
                attachments = inlineAttachments,
                selectedTool = selectedTool,
                explicitWebSearch = if (webSearchStrictlyDisabled) false else explicitWebSearch
            )

            // 2. Route Model (preserves explicitly selected Spark model; upgrades cleanly for vision/Think Harder)
            val isDeepReasoningRun = deepThinkActive || reasoningIntensity == ReasoningIntensity.HIGH
            val modelRoute = AiModelRouter.route(
                requestedModel = requestedModel,
                intent = intent,
                attachments = inlineAttachments,
                deepThinkActive = isDeepReasoningRun
            )

            // 3. Evaluate Web Search Control Policy (Phase 2: cleanly separates Global Web Search,
            // Per-message override, Deep Think, Research intensity, and simple greeting/math guards)
            val uiPrefsState = com.example.util.UiPrefs.stateFlow.value
            val ownerContext = com.example.data.account.OwnerContextProvider.build(context)
            val policyDecision = WebSearchControlPolicy.resolve(
                WebSearchPolicyInput(
                    globalWebSearchEnabled = uiPrefsState.automaticWebResearch,
                    perMessageOverride = if (webSearchStrictlyDisabled) PerMessageWebOverride.FORCE_OFF else perMessageWebOverride,
                    deepThinkEnabled = deepThinkActive,
                    explicitResearchTier = explicitResearchTier,
                    selectedTool = selectedTool,
                    userQuery = userQuery,
                    detectedIntent = intent,
                    parentalWebAllowed = hasAccess(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(null)
                )
            )
            val rawSearchDecision = SearchDecisionEngine.evaluate(
                userQuery = userQuery,
                intent = intent,
                explicitWebSearch = policyDecision.shouldExecuteSearch &&
                    (perMessageWebOverride == PerMessageWebOverride.FORCE_ON || explicitWebSearch)
            )
            val effectivePlan = responsePlan ?: SparkChatIntentRouter.classifyDeterministic(
                userQuery = userQuery,
                hasImageAttachments = inlineAttachments.any { it.mimeType.startsWith("image/", ignoreCase = true) },
                attachments = inlineAttachments,
                selectedTool = selectedTool,
                globalWebSearchEnabled = uiPrefsState.automaticWebResearch,
                perMessageOverride = if (webSearchStrictlyDisabled || !policyDecision.allowExternalWeb) {
                    PerMessageWebOverride.FORCE_OFF
                } else {
                    perMessageWebOverride
                },
                parentalWebAllowed = hasAccess(SparkPlace.RESEARCH) && com.example.data.family.ParentalControlsManager.isWebSearchAllowed(null)
            )
            val isChartOrImageBypass = IntentDetectionService.extractUrlsFromText(userQuery).isEmpty() &&
                (IntentDetectionService.isChartOrUiMockupRequest(userQuery) ||
                    IntentDetectionService.isImageFollowUpRequest(userQuery) ||
                    effectivePlan.mode == SparkResponseMode.UI_PREVIEW ||
                    effectivePlan.mode == SparkResponseMode.IMAGE_GENERATION)
            val planForbidsSearch = !effectivePlan.searchAllowed ||
                effectivePlan.constraints.noSearch ||
                effectivePlan.mode == SparkResponseMode.BUILD_HANDOFF
            val useDeepResearch = !planForbidsSearch && policyDecision.allowExternalWeb &&
                policyDecision.shouldExecuteSearch && (
                    selectedTool?.id == "deep_research" ||
                        (uiPrefsState.deepResearchEnabled && uiPrefsState.automaticWebResearch && !isChartOrImageBypass) ||
                        (explicitResearchTier != null && explicitResearchTier.ordinal >= ResearchDepthTier.DEEP.ordinal)
                    )
            val searchDecision = when {
                planForbidsSearch -> rawSearchDecision.copy(
                    shouldSearch = false,
                    requiresBrowserInspection = false,
                    reason = "Intent router skipped web search for ${effectivePlan.mode.name}"
                )
                !policyDecision.allowExternalWeb || !policyDecision.shouldExecuteSearch -> rawSearchDecision.copy(
                    shouldSearch = false,
                    requiresBrowserInspection = false,
                    reason = policyDecision.reason
                )
                isChartOrImageBypass && selectedTool?.id != "deep_research" && effectivePlan.mode != SparkResponseMode.WEB_RESEARCH -> rawSearchDecision.copy(
                    shouldSearch = false,
                    requiresBrowserInspection = false,
                    reason = "Chart/UI creation or image follow-up — skipping text web search"
                )
                useDeepResearch -> rawSearchDecision.copy(
                    shouldSearch = true,
                    requiresBrowserInspection = true,
                    reason = "Deep research enabled (${policyDecision.effectiveDepthTier?.displayLabel ?: "Deep research"})"
                )
                else -> rawSearchDecision.copy(
                    shouldSearch = true,
                    reason = policyDecision.reason
                )
            }

            // 3A. Phase 3: Build DAG execution plan & persist task state (Chat never runs full project Build steps)
            val isCodingPrompt = effectivePlan.mode == SparkResponseMode.CODE_ANSWER
            val executionPlan = SparkTaskPlanner.buildPlan(
                taskId = researchTaskId,
                userQuery = userQuery,
                intent = intent,
                shouldSearchWeb = searchDecision.shouldSearch,
                hasAttachments = inlineAttachments.isNotEmpty(),
                isCodingRequest = false,
                selectedTool = selectedTool
            )
            SparkPersistentTaskOrchestrator.createTask(
                context = context,
                taskId = researchTaskId,
                conversationId = conversationId,
                idempotencyKey = idempotencyKey,
                promptPreview = userQuery,
                initialSteps = executionPlan.steps
            )
            taskPersisted = true
            SparkPersistentTaskOrchestrator.updateStage(
                context = context,
                taskId = researchTaskId,
                status = OrchestratorTaskStatus.PLANNING,
                activeLabel = when {
                    searchDecision.shouldSearch -> "Searching the web"
                    inlineAttachments.isNotEmpty() -> "Analyzing files"
                    effectivePlan.mode == SparkResponseMode.UI_PREVIEW -> "Designing interactive UI"
                    effectivePlan.mode == SparkResponseMode.CHART -> "Preparing chart"
                    isCodingPrompt -> "Drafting code answer"
                    else -> "Working"
                }
            )

            // 3B. Step 12 Fast Answers: route simple general-knowledge queries to fast model without memory/personalisation
            val useFastAnswersPath = FastAnswerRouter.shouldUseFastPath(
                fastAnswersEnabled = uiPrefsState.fastAnswersEnabled,
                userQuery = userQuery,
                attachments = inlineAttachments,
                selectedTool = selectedTool,
                explicitWebSearch = explicitWebSearch,
                deepResearchEnabled = useDeepResearch,
                shouldWebSearch = searchDecision.shouldSearch,
                reasoningIntensity = reasoningIntensity,
                historyTurnCount = historyTurns.size
            )
            val effectiveModelRoute = if (useFastAnswersPath) {
                modelRoute.copy(
                    selectedModel = SparkAiModel.SPARK_CORE,
                    restPrimaryModel = SparkAiModel.SPARK_CORE.restPrimaryModel,
                    restFallbackModel = SparkAiModel.SPARK_CORE.restFallbackModel,
                    firebasePrimaryModel = SparkAiModel.SPARK_CORE.firebasePrimaryModel,
                    firebaseFallbackModel = SparkAiModel.SPARK_CORE.firebaseFallbackModel,
                    reason = "Fast answers (simple general knowledge)"
                )
            } else {
                modelRoute
            }

            val extraSystemInstructionBuilder = StringBuilder()

            val planDirective = SparkChatIntentRouter.buildPlanSystemDirective(effectivePlan)
            if (planDirective.isNotBlank()) {
                extraSystemInstructionBuilder.appendLine(planDirective)
            }

            // Phase 2: Inject honest offline limitation notice if Web Search is OFF and user asked for live data
            if (!policyDecision.offlineLimitationNotice.isNullOrBlank()) {
                extraSystemInstructionBuilder.appendLine(policyDecision.offlineLimitationNotice)
            }

            // Phase 3D: Token-budgeted context management (compresses bloated history while preserving recent turns)
            val managedContext = SparkContextManager.buildBudgetedContext(
                historyTurns = historyTurns,
                currentUserQuery = userQuery,
                maxTokenBudget = if (deepThinkActive || useDeepResearch) 8_000 else 6_000
            )
            val budgetedHistoryTurns = managedContext.selectedTurns
            if (!managedContext.compressedSummaryBlock.isNullOrBlank()) {
                extraSystemInstructionBuilder.appendLine(managedContext.compressedSummaryBlock)
            }
            SparkPersistentTaskOrchestrator.updateStep(
                context = context,
                taskId = researchTaskId,
                stepId = "step_context",
                status = ExecutionStatus.COMPLETED,
                detail = "${budgetedHistoryTurns.size} turns (~${managedContext.estimatedTokens} tokens)"
            )

            // Step 12: Always inject OwnerContext on EVERY request (name, nickname, language, age group, country — never city)
            extraSystemInstructionBuilder.appendLine(
                com.example.data.account.OwnerContextProvider.buildSystemPromptBlock(ownerContext)
            )

            // Step 12: Visual answers directive (Minimal / Default / Rich)
            when (uiPrefsState.visualAnswersMode) {
                com.example.util.VisualAnswersMode.MINIMAL -> {
                    extraSystemInstructionBuilder.appendLine(
                        "[VISUAL ANSWERS: MINIMAL] Respond in clean plain text only. Do NOT output Markdown tables, ASCII diagrams, Mermaid charts, or visual cards."
                    )
                }
                com.example.util.VisualAnswersMode.RICH -> {
                    extraSystemInstructionBuilder.appendLine(
                        "[VISUAL ANSWERS: RICH] Enhance clarity using structured Markdown tables, organized bullet lists, clear step diagrams/visual flows, and descriptive visual explanations whenever helpful."
                    )
                }
                com.example.util.VisualAnswersMode.DEFAULT -> Unit
            }

            // Auto Smart Mode capability routing (only when no explicit tool or manual Spark Mode overrides it)
            val manualModeActive = runCatching {
                com.example.data.customize.SparkModesManager.activeState.value.activeMode != null
            }.getOrDefault(false)
            if (!useFastAnswersPath && selectedTool == null && !manualModeActive) {
                val qLower = userQuery.trim().lowercase()
                val hasImageAttachment = inlineAttachments.any {
                    it.mimeType.startsWith("image/", ignoreCase = true)
                }
                val isMathQuery = Regex("\\b(calculate|compute|integral|derivative|matrix|algebra|geometry|trigonometry|probability|statistics|equation|math|solve for|percent|percentage)\\b").containsMatchIn(qLower) ||
                    Regex("\\d+\\s*[+\\-*/^=]\\s*\\d+").containsMatchIn(qLower)
                val autoModeDirective = when {
                    hasImageAttachment ->
                        "[AUTO CAPABILITY: VISION] Inspect the attached image(s) carefully. Describe key details accurately, extract any relevant text or visual structure, and answer the user's question clearly."
                    qLower.contains("```") || Regex("\\b(code|kotlin|python|java|javascript|typescript|sql|regex|bug|debug|compile|error|stacktrace|function|algorithm|api|html|css|compose|android)\\b").containsMatchIn(qLower) ->
                        "[AUTO CAPABILITY: CODE] Act as a senior software engineer. Provide clean, idiomatic, runnable code with brief reasoning and edge-case awareness."
                    isMathQuery ->
                        "[AUTO CAPABILITY: MATH] Solve mathematically step-by-step, verify calculations carefully, and present the final answer cleanly."
                    Regex("\\b(explain|study|homework|quiz|exam|formula|theorem|solve|step by step|calculus|physics|chemistry|biology|history)\\b").containsMatchIn(qLower) ->
                        "[AUTO CAPABILITY: STUDY] Teach clearly step-by-step with intuitive analogies, structured breakdown, and a quick recap check."
                    Regex("\\b(analyze|architecture|strategy|tradeoff|trade-off|plan|design system|pros and cons|evaluate|deep dive)\\b").containsMatchIn(qLower) ->
                        "[AUTO CAPABILITY: DEEP THINK] Reason systematically, weigh trade-offs explicitly, and present a clear, decisive recommendation."
                    Regex("\\b(write|draft|email|essay|story|poem|caption|resume|cover letter|rewrite|summarize|summary|blog|script)\\b").containsMatchIn(qLower) ->
                        "[AUTO CAPABILITY: WRITING] Craft crisp, natural, audience-ready prose tailored to the requested format and tone."
                    else -> null
                }
                if (autoModeDirective != null) {
                    extraSystemInstructionBuilder.appendLine(autoModeDirective)
                }
            }

            if (!useFastAnswersPath) {
                val memoryAugmented = SparkAIOrchestrator.buildOrchestratedSystemPrompt(
                    baseInstruction = "",
                    userQuery = userQuery,
                    isDeepThinking = reasoningIntensity == ReasoningIntensity.HIGH,
                    isHomeworkOrScience = selectedTool?.id in listOf("homework_solver", "homework")
                )
                if (memoryAugmented.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(memoryAugmented.trim())
                }

                // Inject user Personality settings (Style & tone, 4 sliders, Custom instructions)
                val personalityBlock = runCatching {
                    com.example.data.customize.PersonalityRepository.buildCurrentPromptBlock(
                        context = context,
                        isSpokenVoiceMode = false
                    )
                }.getOrDefault("")
                if (personalityBlock.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(personalityBlock)
                }

                // Inject active Persona instruction & tone
                val personaBlock = com.example.data.memory.SparkMemoryEngine.buildPersonaSystemPromptBlock(
                    context = context,
                    personaId = activePersonaId
                )
                if (personaBlock.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(personaBlock)
                }
            }

            // Inject city-level approximate Location ONLY when Location sharing is ON, permission granted, and query is location-relevant
            val locationBlock = runCatching {
                com.example.data.customize.SparkLocationManager.buildLocationContextForPromptIfRelevant(
                    context = context,
                    userQuery = userQuery
                )
            }.getOrNull()
            if (!locationBlock.isNullOrBlank()) {
                extraSystemInstructionBuilder.appendLine()
                extraSystemInstructionBuilder.appendLine(locationBlock)
            }

            // Inject Phone Control tool prompt when Phone control is enabled
            val phoneControlEnabled = com.example.device.DeviceCapabilityRegistry.isPhoneControlEnabled(context)
            if (phoneControlEnabled) {
                val phoneControlPrompt = com.example.device.GeminiDeviceToolBridge.buildPhoneControlSystemPrompt(context)
                if (phoneControlPrompt.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(phoneControlPrompt)
                }
                val recentPersonForPronoun = com.example.data.customize.SparkContactsResolver
                    .resolveRecentPersonFromHistory(historyTurns)
                if (!recentPersonForPronoun.isNullOrBlank()) {
                    extraSystemInstructionBuilder.appendLine(
                        "[RECENT PERSON CONTEXT FOR CALLS]: If the user refers to a recent person using 'him', 'her', or 'them', resolve to \"$recentPersonForPronoun\"."
                    )
                }
            }

            // Resolve active Project Workspace for this conversation (if any)
            val activeProject = if (!hasAccess(SparkPlace.PROJECTS)) null else runCatching {
                com.example.data.projects.ProjectsWorkspaceEngine.getProjectForChatOnce(context, conversationId)
            }.getOrNull()

            // Inject up to 20 relevant Memory items (~800 chars, keyword-overlap ranked) + Custom Instructions
            val allowMemoryForTool = com.example.data.tools.CustomToolsEngine.shouldAllowMemoryForTool(selectedTool?.id)
            val blockAccountMemoryForProject = activeProject != null && !activeProject.useAccountMemory
            val memorySelection = if (useFastAnswersPath) {
                com.example.data.memory.MemoryPromptSelection(promptBlock = "", usedMemories = emptyList())
            } else {
                com.example.data.memory.SparkMemoryEngine.selectRelevantMemoriesForPrompt(
                    context = context,
                    userQuery = userQuery,
                    dontUseMemoryForChat = dontUseMemoryForChat || !allowMemoryForTool || blockAccountMemoryForProject
                )
            }
            if (memorySelection.promptBlock.isNotBlank()) {
                extraSystemInstructionBuilder.appendLine()
                extraSystemInstructionBuilder.appendLine(memorySelection.promptBlock)
            }

            // Inject Project Workspace context in strict priority order:
            // Custom Instructions -> Project Memory -> Uploaded Project Files
            if (activeProject != null) {
                val projectContextBlock = runCatching {
                    com.example.data.projects.ProjectsWorkspaceEngine.buildProjectContextBlock(
                        context = context,
                        project = activeProject,
                        userQuery = userQuery
                    )
                }.getOrDefault("")
                if (projectContextBlock.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(projectContextBlock)
                }
            }

            // Inject Guided Tool or Custom Tool system instruction when active
            if (uiPrefsState.customToolsEnabled && selectedTool != null) {
                com.example.data.tools.CustomToolsEngine.findBuiltInTool(selectedTool.id)?.let { builtIn ->
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine("[GUIDED TOOL DIRECTIVE: ${builtIn.name}]")
                    extraSystemInstructionBuilder.appendLine(builtIn.systemInstruction)
                }
                com.example.data.tools.CustomToolsEngine.findCustomTool(selectedTool.id)?.let { customTool ->
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(customTool.buildSystemInstruction())
                }
            }

            // Inject Installed Spark AI Plugins discovery & execute matched plugin tools
            val currentOwnerId = try {
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
                    ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            } catch (_: Exception) {
                com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
            }
            // Step 12: Space search AI tool `search_space(query)` — strictly per-user, top 5 snippets, disabled when toggle OFF
            if (!useFastAnswersPath &&
                uiPrefsState.spaceSearchEnabled &&
                com.example.data.space.SpaceSearchEngine.shouldInvokeSpaceSearchTool(userQuery)
            ) {
                val spaceHits = runCatching {
                    com.example.data.space.SpaceSearchEngine.searchSpace(
                        context = context,
                        uid = currentOwnerId,
                        query = userQuery,
                        limit = com.example.data.space.SpaceSearchEngine.MAX_MODEL_SNIPPETS
                    )
                }.getOrDefault(emptyList())
                if (spaceHits.isNotEmpty()) {
                    ActivityEventEngine.recordEvent(
                        conversationId = conversationId,
                        researchTaskId = researchTaskId,
                        agentName = "SpaceSearch",
                        toolName = "search_space",
                        operation = "Found ${spaceHits.size} matches in your Spark space",
                        status = ExecutionStatus.COMPLETED
                    )
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(
                        com.example.data.space.SpaceSearchEngine.buildToolPromptSnippetBlock(spaceHits)
                    )
                }
            }

            val installedPluginsBlock = if (useFastAnswersPath || !hasAccess(SparkPlace.PLUGINS)) "" else runCatching {
                com.example.data.plugins.PluginAgentBridge.buildInstalledPluginsDiscoveryBlock(
                    context = context,
                    ownerId = currentOwnerId
                )
            }.getOrDefault("")
            if (installedPluginsBlock.isNotBlank()) {
                extraSystemInstructionBuilder.appendLine()
                extraSystemInstructionBuilder.appendLine(installedPluginsBlock)
            }

            val recentPluginContext = historyTurns
                .dropLast(1)
                .takeLast(4)
                .joinToString("\n") { turn ->
                    val speaker = if (turn.isUser) "User" else "Spark AI"
                    "$speaker: ${turn.text.take(320)}"
                }
            val pluginOutcome = if (useFastAnswersPath || !hasAccess(SparkPlace.PLUGINS)) null else runCatching {
                com.example.data.plugins.PluginAgentBridge.discoverAndExecuteForChat(
                    context = context,
                    ownerId = currentOwnerId,
                    userQuery = userQuery,
                    selectedToolId = selectedTool?.id,
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    recentConversationContext = recentPluginContext
                )
            }.getOrNull()
            if (pluginOutcome != null) {
                extraSystemInstructionBuilder.appendLine()
                extraSystemInstructionBuilder.appendLine(pluginOutcome.systemInstructionBlock)
            }

            // Detect natural-language Spark Mode commands ("start study mode", "end mode", etc.)
            val modeCommandOutcome = runCatching {
                com.example.data.customize.SparkModesManager.detectAndExecuteModeCommand(context, userQuery)
            }.getOrNull()
            if (modeCommandOutcome != null) {
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "SparkModesEngine",
                    toolName = "spark_mode",
                    operation = modeCommandOutcome.summaryMessage,
                    status = ExecutionStatus.COMPLETED
                )
                extraSystemInstructionBuilder.appendLine()
                extraSystemInstructionBuilder.appendLine(
                    "[SPARK MODE EXECUTED]: ${modeCommandOutcome.summaryMessage} Confirm this mode change clearly and concisely to the user."
                )
            }

            // Inject active Spark Mode directive if a mode is currently active
            val activeModeBlock = com.example.data.customize.SparkModesManager.buildActiveModeSystemPromptBlock()
            if (activeModeBlock.isNotBlank()) {
                extraSystemInstructionBuilder.appendLine()
                extraSystemInstructionBuilder.appendLine(activeModeBlock)
            }

            // Inject Exam Mode directive when enabled on this chat
            if (uiPrefsState.studyToolsEnabled && examMode) {
                val examBlock = com.example.data.study.StudyToolsEngine.buildExamModeSystemInstruction(true)
                if (examBlock.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(examBlock)
                }
            }

            // Inject Document Chat directive with page citation requirements when PDF/TXT/MD/CSV documents are attached
            val docAttachments = inlineAttachments.filter { att ->
                val lowerMime = att.mimeType.lowercase()
                !lowerMime.startsWith("image/") && !lowerMime.startsWith("audio/")
            }
            if (docAttachments.isNotEmpty()) {
                val docMetas = docAttachments.map { att ->
                    com.example.data.smartinput.DocumentAttachmentMeta(
                        name = att.name,
                        mimeType = att.mimeType,
                        sizeBytes = att.sizeBytes,
                        pageCount = ((att.sizeBytes.coerceAtLeast(1L) + 2199L) / 2200L).toInt().coerceAtLeast(1)
                    )
                }
                val docBlock = com.example.data.smartinput.SmartInputEngine.buildDocumentChatSystemInstruction(docMetas)
                if (docBlock.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(docBlock)
                }
            }

            // Inject strict Language Matching (English / Hinglish / Hindi) & Conciseness Tier directive
            extraSystemInstructionBuilder.appendLine(
                LanguageAndLengthController.buildLanguageAndConcisenessDirective(
                    userQuery = userQuery,
                    intent = intent,
                    responseLength = uiPrefsState.responseLength
                )
            )

            // 4. Execute Vision Service if images are attached
            var validatedVisionInput: VisionAnalysisInput? = null
            val hasImages = inlineAttachments.any {
                it.mimeType.lowercase().startsWith("image/") ||
                    it.name.lowercase().let { n ->
                        n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
                    }
            }
            if (hasImages) {
                val toolCheck = toolCallingSystem.validateAndRegisterToolCall(
                    researchTaskId = researchTaskId,
                    toolName = "analyze_image",
                    canonicalArgumentKey = inlineAttachments.joinToString("|") { "${it.name}:${it.sizeBytes}" }
                )
                if (toolCheck.allowed) {
                    validatedVisionInput = VisionService.prepareVisionInput(
                        userQuestion = userQuery,
                        attachments = inlineAttachments,
                        conversationId = conversationId,
                        researchTaskId = researchTaskId
                    )
                    extraSystemInstructionBuilder.appendLine(
                        VisionService.buildVisionSystemInstruction(validatedVisionInput)
                    )
                }
            }

            // Inject legacy pre-stream ACTION_DIAL fallback ONLY when Phone control is OFF or this prompt is not handled via tool calling
            val actionCards = mutableListOf<StructuredCard>()
            val handleCallViaGeminiTools = phoneControlEnabled && !searchDecision.shouldSearch
            val callResolution = if (!handleCallViaGeminiTools) {
                runCatching {
                    com.example.data.customize.SparkContactsResolver.resolveCallCommand(
                        context = context,
                        userQuery = userQuery,
                        historyTurns = historyTurns
                    )
                }.getOrDefault(com.example.data.customize.CallCommandResolution.NotACallCommand)
            } else {
                com.example.data.customize.CallCommandResolution.NotACallCommand
            }

            when (callResolution) {
                is com.example.data.customize.CallCommandResolution.ReadyToDial -> {
                    val contact = callResolution.contact
                    val phone = contact.phoneNumber.orEmpty()
                    if (phone.isNotBlank()) {
                        ActivityEventEngine.recordEvent(
                            conversationId = conversationId,
                            researchTaskId = researchTaskId,
                            agentName = "ContactsEngine",
                            toolName = "contact_dial",
                            operation = "Dialing ${contact.displayName}",
                            status = ExecutionStatus.COMPLETED
                        )
                        send(
                            OrchestratorStreamEvent.ActionDialRequested(
                                contactName = contact.displayName,
                                phoneNumber = phone
                            )
                        )
                        actionCards.add(
                            StructuredCard.CallActionCard(
                                title = "Calling ${contact.displayName}",
                                subtitle = "Phone dialer ready",
                                contactName = contact.displayName,
                                phoneNumber = phone
                            )
                        )
                        extraSystemInstructionBuilder.appendLine()
                        extraSystemInstructionBuilder.appendLine(
                            "[CONTACTS CALL ACTION EXECUTED]: Matched on-device contact '${contact.displayName}' ($phone). Spark has opened the phone dialer cleanly using ACTION_DIAL. Confirm briefly in a natural Jarvis-like way and include the contact name and number."
                        )
                    }
                }
                is com.example.data.customize.CallCommandResolution.DirectNumberDial -> {
                    send(
                        OrchestratorStreamEvent.ActionDialRequested(
                            contactName = callResolution.rawNumber,
                            phoneNumber = callResolution.rawNumber
                        )
                    )
                    actionCards.add(
                        StructuredCard.CallActionCard(
                            title = "Calling ${callResolution.rawNumber}",
                            subtitle = "Phone dialer ready",
                            contactName = callResolution.rawNumber,
                            phoneNumber = callResolution.rawNumber
                        )
                    )
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(
                        "[CONTACTS CALL ACTION EXECUTED]: Opened the phone dialer for ${callResolution.rawNumber} using ACTION_DIAL. Confirm briefly."
                    )
                }
                is com.example.data.customize.CallCommandResolution.MultipleMatches -> {
                    actionCards.add(
                        StructuredCard.CallActionCard(
                            title = "Choose contact to call",
                            subtitle = "${callResolution.candidates.size} contacts matched \"${callResolution.targetName}\"",
                            candidates = callResolution.candidates.mapNotNull { c ->
                                val phone = c.phoneNumber ?: return@mapNotNull null
                                CallCandidateItem(displayName = c.displayName, phoneNumber = phone)
                            }
                        )
                    )
                    val summaryList = callResolution.candidates.joinToString(", ") {
                        "${it.displayName} (${it.phoneNumber})"
                    }
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(
                        "[CONTACTS CALL DISAMBIGUATION]: Multiple contacts matched '${callResolution.targetName}': $summaryList. Ask the user to confirm or tap the contact card shown to dial."
                    )
                }
                is com.example.data.customize.CallCommandResolution.ContactsNotConnected -> {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(
                        "[CONTACTS NOT CONNECTED]: The user asked to place a call via contacts, but Contacts access is not enabled in Spark. Tell them honestly to allow Contacts in Customize -> Contacts first, or share the phone number directly. Never pretend you dialed."
                    )
                }
                is com.example.data.customize.CallCommandResolution.NotFound -> {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(
                        "[CONTACT NOT FOUND]: Checked on-device contacts for '${callResolution.targetName}' and found no saved phone number. Tell the user honestly and offer to dial if they type the number."
                    )
                }
                is com.example.data.customize.CallCommandResolution.MissingPronounReferent -> {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(
                        "[CALL TARGET UNCLEAR]: The user said '${callResolution.pronounUsed}', and no recent person name was found in this conversation. Ask briefly who they want to call."
                    )
                }
                com.example.data.customize.CallCommandResolution.NotACallCommand -> Unit
            }

            // 5. Execute Data Analysis Engine if YouTube / numerical dashboard is requested
            var youtubeReport: YouTubeAnalyticsReport? = null
            val dataCards = mutableListOf<StructuredCard>()
            if (intent == RequestIntent.DATA_EXTRACTION_DASHBOARD) {
                val toolCheck = toolCallingSystem.validateAndRegisterToolCall(
                    researchTaskId = researchTaskId,
                    toolName = "extract_metrics",
                    canonicalArgumentKey = userQuery
                )
                if (toolCheck.allowed) {
                    youtubeReport = DataAnalysisService.analyzeYouTubeMetrics(
                        rawText = userQuery,
                        conversationId = conversationId,
                        researchTaskId = researchTaskId
                    )
                    extraSystemInstructionBuilder.appendLine(
                        DataAnalysisService.buildDataAnalysisPromptContext(youtubeReport)
                    )
                    if (hasImages) {
                        extraSystemInstructionBuilder.appendLine(
                            """
                            [SCREENSHOT ANALYTICS EXTRACTION DIRECTIVE]
                            - Carefully read all visible metrics from the attached analytics screenshot(s), including Views, Impressions, Click-through rate (CTR %), Audience retention (%), Average view duration (e.g., 0:30 or 30 sec), and Traffic Sources percentages (e.g., YouTube Search %, Channel Pages %, Browse Features %, Suggested Videos %).
                            - Include a clean Markdown comparison table (`| Metric | Result | Analysis |`) with exact numbers read from the screenshot.
                            - Organize the response with clear numbered section headings (e.g., `1. Core Metrics Overview`, `2. Traffic Sources Analysis`, `4. Audience Retention Analysis`, `5. Impressions vs Views vs CTR`, `7. Final Verdict`).
                            """.trimIndent()
                        )
                    }
                    dataCards.addAll(StructuredResponseEngine.buildCardsFromYouTubeAnalytics(youtubeReport))
                }
            }

            // 5B. STEP 5 — Execute Spark Workspace (Python & Data Sandbox) when math/code/CSV verification is needed
            val workspaceResult = try {
                SparkWorkspaceSandbox.executeIfRelevant(
                    context = context,
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    userQuery = userQuery,
                    attachments = inlineAttachments,
                    selectedToolId = selectedTool?.id
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
            if (workspaceResult != null && workspaceResult.ran) {
                if (workspaceResult.promptInjectionBlock.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(workspaceResult.promptInjectionBlock)
                }
                if (workspaceResult.structuredCards.isNotEmpty()) {
                    dataCards.addAll(workspaceResult.structuredCards)
                }
            }

            // 5C. STEP 6 — Memory Hook: When the user explicitly asks to remember a fact/preference,
            // save it via SparkMemoryEngine and emit a real MemoryEngine ActivityEvent ("Added to memory")
            val savedTurnMemoryIds = mutableListOf<String>()
            if (!dontUseMemoryForChat &&
                allowMemoryForTool &&
                !blockAccountMemoryForProject &&
                uiPrefsState.memoryAndPersonasEnabled &&
                com.example.data.memory.SparkMemoryEngine.isExplicitRememberCommand(userQuery)
            ) {
                val factToSave = com.example.data.memory.SparkMemoryEngine.extractExplicitRememberFact(userQuery)
                if (!factToSave.isNullOrBlank()) {
                    val saveResult = com.example.data.memory.SparkMemoryEngine.addMemoryChecked(
                        context = context,
                        content = factToSave,
                        category = com.example.data.memory.MemoryCategory.PREFERENCE.displayName,
                        sourceChatId = conversationId,
                        sourceChatTitle = "Chat",
                        allowGuestOverrideForTests = true
                    )
                    val savedMemory = saveResult.memory
                    if (saveResult.wasNewlySaved && savedMemory != null) {
                        savedTurnMemoryIds.add(savedMemory.id)
                        ActivityEventEngine.recordEvent(
                            conversationId = conversationId,
                            researchTaskId = researchTaskId,
                            agentName = "MemoryEngine",
                            toolName = "memory_save",
                            operation = "Added to memory",
                            status = ExecutionStatus.COMPLETED,
                            metadata = mapOf(
                                "memoryId" to savedMemory.id,
                                "memoryText" to savedMemory.content
                            )
                        )
                        extraSystemInstructionBuilder.appendLine()
                        extraSystemInstructionBuilder.appendLine(
                            "[MEMORY SAVED]: Saved '${savedMemory.content}' to the user's memory. Acknowledge naturally."
                        )
                    }
                }
            }

            // 6. Execute Deep Research (Adaptive multi-step flow) OR standard Autonomous Research Sandbox v2
            var researchTaskState: ResearchTaskState? = null
            if (useDeepResearch && hasAccess(SparkPlace.RESEARCH)) {
                SparkPersistentTaskOrchestrator.updateStage(
                    context = context,
                    taskId = researchTaskId,
                    status = OrchestratorTaskStatus.RESEARCHING,
                    activeLabel = "Searching the web",
                    checkpointNote = "Started deep web research"
                )
                SparkPersistentTaskOrchestrator.updateStep(
                    context = context,
                    taskId = researchTaskId,
                    stepId = "step_web_research",
                    status = ExecutionStatus.RUNNING,
                    detail = "Running adaptive multi-round research"
                )
                val deepOutcome = DeepResearchEngine.runMultiStepResearch(
                    researchSandbox = researchSandbox,
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    userQuery = userQuery,
                    intent = intent,
                    baseSearchDecision = searchDecision,
                    toolCallingSystem = toolCallingSystem,
                    checkpointContext = context
                )
                researchTaskState = deepOutcome.taskState
                val researchFailed = researchTaskState == null ||
                    (researchTaskState.searchResults.isEmpty() && researchTaskState.citations.isEmpty())
                SparkPersistentTaskOrchestrator.updateStep(
                    context = context,
                    taskId = researchTaskId,
                    stepId = "step_web_research",
                    status = if (researchFailed) ExecutionStatus.FAILED else ExecutionStatus.COMPLETED,
                    detail = if (researchFailed) "No web sources returned" else "${researchTaskState?.citations?.size ?: 0} sources",
                    errorMessage = if (researchFailed) "Web search providers could not retrieve results" else null
                )
                if (researchFailed) {
                    throw WebSearchFailedException(
                        message = "Web search could not retrieve verified results. Please check your connection and tap Retry.",
                        providerError = "Deep research returned 0 sources"
                    )
                }
                if (deepOutcome.synthesisPromptBlock.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(deepOutcome.synthesisPromptBlock)
                }
            } else if (searchDecision.shouldSearch && hasAccess(SparkPlace.RESEARCH)) {
                SparkPersistentTaskOrchestrator.updateStage(
                    context = context,
                    taskId = researchTaskId,
                    status = OrchestratorTaskStatus.RESEARCHING,
                    activeLabel = "Searching the web",
                    checkpointNote = "Started live web search"
                )
                SparkPersistentTaskOrchestrator.updateStep(
                    context = context,
                    taskId = researchTaskId,
                    stepId = "step_web_research",
                    status = ExecutionStatus.RUNNING,
                    detail = "Querying web providers"
                )
                var searchErrorMsg: String? = null
                researchTaskState = try {
                    researchSandbox.executeResearchTask(
                        conversationId = conversationId,
                        researchTaskId = researchTaskId,
                        userQuery = userQuery,
                        intent = intent,
                        searchDecision = searchDecision,
                        reasoningIntensity = reasoningIntensity,
                        toolCallingSystem = toolCallingSystem,
                        checkpointContext = context
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    searchErrorMsg = e.message ?: e.javaClass.simpleName
                    ActivityEventEngine.recordEvent(
                        conversationId = conversationId,
                        researchTaskId = researchTaskId,
                        agentName = "SearchAgent",
                        toolName = "web_search",
                        operation = "Web search failed: ${searchErrorMsg.take(120)}",
                        status = ExecutionStatus.FAILED,
                        metadata = mapOf("error" to searchErrorMsg.take(200))
                    )
                    null
                }
                val searchFailed = researchTaskState == null ||
                    (researchTaskState.searchResults.isEmpty() && researchTaskState.citations.isEmpty())
                SparkPersistentTaskOrchestrator.updateStep(
                    context = context,
                    taskId = researchTaskId,
                    stepId = "step_web_research",
                    status = if (searchFailed) ExecutionStatus.FAILED else ExecutionStatus.COMPLETED,
                    detail = if (searchFailed) "Web search failed" else "${researchTaskState?.citations?.size ?: 0} sources",
                    errorMessage = searchErrorMsg ?: if (searchFailed) "Search providers returned no results" else null
                )
                if (researchTaskState != null && researchTaskState.synthesizedContextForAi.isNotBlank()) {
                    extraSystemInstructionBuilder.appendLine()
                    extraSystemInstructionBuilder.appendLine(researchTaskState.synthesizedContextForAi)
                } else if (searchFailed) {
                    if (explicitWebSearch || perMessageWebOverride == PerMessageWebOverride.FORCE_ON) {
                        throw WebSearchFailedException(
                            message = if (!searchErrorMsg.isNullOrBlank()) {
                                "Web search failed (${searchErrorMsg.take(96)}). Tap Retry to try again."
                            } else {
                                "Web search could not reach search providers or returned no results. Tap Retry to try again."
                            },
                            providerError = searchErrorMsg
                        )
                    } else {
                        // Auto-routed search unavailable: disclose honestly without claiming search succeeded
                        extraSystemInstructionBuilder.appendLine()
                        extraSystemInstructionBuilder.appendLine(
                            "[LIVE WEB SEARCH UNAVAILABLE]: Live web search could not retrieve verified results (${searchErrorMsg ?: "providers unreachable"}). " +
                                "Be completely honest that live web search failed, do NOT fabricate citations or real-time facts, and suggest retrying."
                        )
                    }
                }
            }

            currentCoroutineContext().ensureActive()
            if (ActivityEventEngine.isTaskCancelled(researchTaskId)) {
                throw CancellationException("Research task $researchTaskId was cancelled")
            }

            // 7. Stream AI Response with Grounding, Vision Bitmaps, Thinking Budget, and Research Context
            val accumulatedText = StringBuilder()
            val mergedQueries = LinkedHashSet<String>()
            researchTaskState?.searchQueries.orEmpty().forEach { mergedQueries.add(it) }

            val groundingChips = LinkedHashMap<String, WebSourceChip>()
            researchTaskState?.citations?.forEach { cit ->
                groundingChips[cit.url] = WebSourceChip(
                    title = cit.title,
                    uri = cit.url,
                    domain = cit.domain,
                    snippet = cit.snippet,
                    pageRead = cit.pageRead
                )
            }

            val deepThinkingEventId = if (isDeepReasoningRun && !useFastAnswersPath) {
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "ReasoningEngine",
                    toolName = "deep_thinking",
                    operation = "Thinking deeply",
                    status = ExecutionStatus.RUNNING,
                    metadata = mapOf(
                        "model" to effectiveModelRoute.selectedModel.id,
                        "reasoningIntensity" to reasoningIntensity.id
                    )
                ).eventId
            } else {
                null
            }
            var deepThinkingCompleted = false

            SparkPersistentTaskOrchestrator.updateStage(
                context = context,
                taskId = researchTaskId,
                status = OrchestratorTaskStatus.EXECUTING,
                activeLabel = if (isDeepReasoningRun && !useFastAnswersPath) "Thinking deeply" else "Preparing final output",
                checkpointNote = "Streaming AI response"
            )

            val streamFlow = if (confirmedRelayText != null) {
                require(selectedTool == null && inlineAttachments.isEmpty() && webSearchStrictlyDisabled)
                com.example.data.gemini.SparkChatRelay.confirmedRetry(confirmedRelayText)
            } else if (!useFastAnswersPath && phoneControlEnabled && !searchDecision.shouldSearch) {
                restClient.streamChatWithFunctionTools(
                    historyLast20 = budgetedHistoryTurns,
                    selectedTool = selectedTool,
                    extraSystemInstruction = extraSystemInstructionBuilder.toString().takeIf { it.isNotBlank() },
                    selectedModel = effectiveModelRoute.selectedModel,
                    reasoningIntensity = reasoningIntensity,
                    toolsJsonArray = com.example.device.GeminiDeviceToolBridge.buildRestToolsArray(),
                    firebaseTools = listOf(com.example.device.GeminiDeviceToolBridge.buildFirebaseLiveTool()),
                    onFunctionCall = { fnName, fnArgs ->
                        val execResult = com.example.device.DeviceControlExecutor.executeFunctionCall(
                            context = context,
                            name = fnName,
                            args = fnArgs,
                            originalPrompt = userQuery
                        )
                        if (execResult.didStateChange) {
                            ActivityEventEngine.recordEvent(
                                conversationId = conversationId,
                                researchTaskId = researchTaskId,
                                agentName = "DeviceControlEngine",
                                toolName = fnName,
                                operation = execResult.message,
                                status = ExecutionStatus.COMPLETED
                            )
                        }
                        execResult.toStructuredCardOrNull()?.let { deviceCard ->
                            actionCards.add(deviceCard)
                        }
                        execResult.toJson()
                    }
                )
            } else {
                val hasVerifiedSandboxContext = researchTaskState != null &&
                    (researchTaskState.citations.isNotEmpty() || researchTaskState.searchResults.isNotEmpty())
                restClient.streamChat(
                    historyLast20 = budgetedHistoryTurns,
                    selectedTool = selectedTool,
                    webSearchEnabled = searchDecision.shouldSearch && hasAccess(SparkPlace.RESEARCH),
                    extraSystemInstruction = extraSystemInstructionBuilder.toString().takeIf { it.isNotBlank() },
                    selectedModel = effectiveModelRoute.selectedModel,
                    reasoningIntensity = if (useFastAnswersPath) ReasoningIntensity.LOW else reasoningIntensity,
                    hasPreFetchedWebContext = hasVerifiedSandboxContext
                )
            }

            streamFlow.collect { streamEvent ->
                currentCoroutineContext().ensureActive()
                if (ActivityEventEngine.isTaskCancelled(researchTaskId)) {
                    throw CancellationException("Task cancelled during streaming")
                }

                when (streamEvent) {
                    is GeminiStreamEvent.SearchingWeb -> {
                        // Already tracked by SearchAgent
                    }

                    is GeminiStreamEvent.ThoughtChunk -> {
                        ActivityEventEngine.recordEvent(
                            conversationId = conversationId,
                            researchTaskId = researchTaskId,
                            agentName = "ThoughtSummary",
                            toolName = "thought_summary",
                            operation = streamEvent.thoughtSummary,
                            status = ExecutionStatus.COMPLETED
                        )
                    }

                    is GeminiStreamEvent.CapabilityNotice -> {
                        ActivityEventEngine.recordEvent(
                            conversationId = conversationId,
                            researchTaskId = researchTaskId,
                            agentName = "ModelRouter",
                            toolName = streamEvent.code.lowercase(),
                            operation = streamEvent.message,
                            status = ExecutionStatus.COMPLETED
                        )
                    }

                    is GeminiStreamEvent.TextChunk -> {
                        if (deepThinkingEventId != null && !deepThinkingCompleted) {
                            deepThinkingCompleted = true
                            ActivityEventEngine.recordEvent(
                                conversationId = conversationId,
                                researchTaskId = researchTaskId,
                                agentName = "ReasoningEngine",
                                toolName = "deep_thinking",
                                operation = "Completed deep reasoning",
                                status = ExecutionStatus.COMPLETED,
                                eventId = deepThinkingEventId
                            )
                        }
                        accumulatedText.clear()
                        accumulatedText.append(streamEvent.accumulatedText)
                        streamEvent.searchQueries.forEach { mergedQueries.add(it) }
                        streamEvent.sources.forEach { chip ->
                            groundingChips.putIfAbsent(chip.uri, chip)
                        }
                        send(
                            OrchestratorStreamEvent.TextDelta(
                                delta = streamEvent.delta,
                                accumulatedText = streamEvent.accumulatedText,
                                searchQueries = mergedQueries.toList(),
                                sources = groundingChips.values.toList()
                            )
                        )
                    }

                    is GeminiStreamEvent.Completed -> {
                        if (deepThinkingEventId != null && !deepThinkingCompleted) {
                            deepThinkingCompleted = true
                            ActivityEventEngine.recordEvent(
                                conversationId = conversationId,
                                researchTaskId = researchTaskId,
                                agentName = "ReasoningEngine",
                                toolName = "deep_thinking",
                                operation = "Completed deep reasoning",
                                status = ExecutionStatus.COMPLETED,
                                eventId = deepThinkingEventId
                            )
                        }
                        if (accumulatedText.isEmpty() && streamEvent.fullText.isNotEmpty()) {
                            accumulatedText.append(streamEvent.fullText)
                        }
                        streamEvent.searchQueries.forEach { mergedQueries.add(it) }
                        streamEvent.sources.forEach { chip ->
                            groundingChips.putIfAbsent(chip.uri, chip)
                        }
                    }
                }
            }

            if (validatedVisionInput != null) {
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "VisionService",
                    toolName = "analyze_image",
                    operation = "Examined attached image",
                    status = ExecutionStatus.COMPLETED
                )
            }

            // §3 SH4: ONE silent auto-repair pass if a completed message still contains a MalformedBlock
            if (uiPrefsState.blocksV11Enabled && uiPrefsState.chatOutputV1Enabled && accumulatedText.isNotBlank()) {
                val initialParsed = com.example.data.chat.output.SparkBlockParser.parse(
                    raw = accumulatedText.toString(),
                    isStreaming = false
                )
                val firstBroken = initialParsed.filterIsInstance<com.example.data.chat.output.SparkContentSegment.MalformedBlock>()
                    .firstOrNull()
                if (firstBroken != null) {
                    val repairType = firstBroken.resolvedType.takeIf { it != com.example.data.chat.output.SparkBlockType.UNKNOWN }?.wireName
                        ?: firstBroken.rawType.ifBlank { "chart" }
                    val repairPrompt = com.example.data.chat.output.SparkStructuredReplyCodec.buildBlockRepairPrompt(
                        blockType = repairType,
                        reason = firstBroken.reason,
                        rawSnippet = firstBroken.rawPayload
                    )
                    val repairedRaw = runCatching {
                        val sb = StringBuilder()
                        val repairHistory = historyTurns.takeLast(4) + listOf(
                            ConversationTurn(isUser = false, text = accumulatedText.toString().take(4000)),
                            ConversationTurn(isUser = true, text = repairPrompt)
                        )
                        restClient.streamChat(
                            historyLast20 = repairHistory,
                            selectedTool = null,
                            webSearchEnabled = false,
                            extraSystemInstruction = "Return ONLY a single valid <spark-block type=\"$repairType\">...</spark-block> tag.",
                            selectedModel = SparkAiModel.SPARK_CORE,
                            reasoningIntensity = ReasoningIntensity.LOW
                        ).collect { ev ->
                            when (ev) {
                                is GeminiStreamEvent.TextChunk -> {
                                    sb.clear()
                                    sb.append(ev.accumulatedText)
                                }
                                is GeminiStreamEvent.Completed -> {
                                    if (sb.isEmpty() && ev.fullText.isNotEmpty()) sb.append(ev.fullText)
                                }
                                else -> Unit
                            }
                        }
                        sb.toString().trim()
                    }.getOrDefault("")

                    if (repairedRaw.contains("<spark-block", ignoreCase = true)) {
                        val check = com.example.data.chat.output.SparkBlockParser.parse(repairedRaw, isStreaming = false)
                        val validBlock = check.filterIsInstance<com.example.data.chat.output.SparkContentSegment.RenderedBlock>().firstOrNull()
                        if (validBlock != null) {
                            val currentText = accumulatedText.toString()
                            val tagRegex = Regex("""<spark-block\b[^>]*>[\s\S]*?(?:</spark-block>|$)""", RegexOption.IGNORE_CASE)
                            val updatedText = if (tagRegex.containsMatchIn(currentText)) {
                                tagRegex.replaceFirst(currentText, Regex.escapeReplacement(repairedRaw))
                            } else {
                                "$currentText\n\n$repairedRaw"
                            }
                            accumulatedText.clear()
                            accumulatedText.append(updatedText)
                            com.example.data.chat.output.SparkOutputAnalytics.logBlockRepaired(repairType, "silent_llm_retry")
                            send(
                                OrchestratorStreamEvent.TextDelta(
                                    delta = "",
                                    accumulatedText = updatedText,
                                    searchQueries = mergedQueries.toList(),
                                    sources = groundingChips.values.toList()
                                )
                            )
                        }
                    }
                }
            }

            // Re-extract structured dashboard metrics post-stream when screenshot or analytics response contains extracted numbers
            val fullResponseText = accumulatedText.toString()
            val shouldPostExtractAnalytics = intent == RequestIntent.DATA_EXTRACTION_DASHBOARD ||
                (hasImages && fullResponseText.contains("impressions", ignoreCase = true) &&
                    (fullResponseText.contains("ctr", ignoreCase = true) || fullResponseText.contains("retention", ignoreCase = true)))
            if (shouldPostExtractAnalytics && fullResponseText.isNotBlank()) {
                val combinedAnalyticsSource = "$userQuery\n$fullResponseText"
                val postReport = DataAnalysisService.analyzeYouTubeMetrics(
                    rawText = combinedAnalyticsSource,
                    conversationId = conversationId,
                    researchTaskId = researchTaskId
                )
                val postCards = StructuredResponseEngine.buildCardsFromYouTubeAnalytics(postReport)
                if (postCards.isNotEmpty()) {
                    dataCards.clear()
                    dataCards.addAll(postCards)
                }
            }

            // 8. Build final citations & structured response cards
            val openedPagesOnly = researchTaskState?.inspectedPages?.filter { it.inspectionSucceeded }.orEmpty()
            val finalCitations = CitationManager.buildCitations(
                searchResults = if (openedPagesOnly.isEmpty()) researchTaskState?.searchResults.orEmpty() else emptyList(),
                inspectedPages = openedPagesOnly,
                groundingSources = groundingChips.values.toList()
            )
            val finalSourceChips = CitationManager.toWebSourceChips(finalCitations)

            val allCards = mutableListOf<StructuredCard>()
            allCards.addAll(actionCards)
            val allowVisualCards = uiPrefsState.visualAnswersMode != com.example.util.VisualAnswersMode.MINIMAL
            if (allowVisualCards) {
                researchTaskState?.structuredCards?.let { allCards.addAll(it) }
                allCards.addAll(dataCards)
                allCards.addAll(
                    StructuredResponseEngine.buildEducationalVisualCards(
                        userQuery = userQuery,
                        markdownText = fullResponseText
                    )
                )
            }
            if (allowVisualCards) {
                allCards.addAll(StructuredResponseEngine.extractCodeCardsFromText(fullResponseText))
            }

            val validatedCards = allCards.mapNotNull { StructuredResponseEngine.validateAndSanitizeCard(it) }
            val finalPayload = StructuredResponsePayload(
                intent = intent,
                cards = validatedCards,
                citations = finalCitations
            )

            // Phase 3E: Deterministic Result Verification before emitting Completed
            SparkPersistentTaskOrchestrator.updateStage(
                context = context,
                taskId = researchTaskId,
                status = OrchestratorTaskStatus.VERIFYING,
                activeLabel = "Verifying results"
            )
            val currentTaskEvents = ActivityEventEngine.getTaskEvents(researchTaskId)
            val verificationReport = SparkResultVerifier.verify(
                responseText = accumulatedText.toString(),
                activityEvents = currentTaskEvents,
                verifiedSources = finalSourceChips,
                webSearchAllowed = policyDecision.allowExternalWeb
            )
            SparkPersistentTaskOrchestrator.updateStep(
                context = context,
                taskId = researchTaskId,
                stepId = "step_verify",
                status = if (verificationReport.passed) ExecutionStatus.COMPLETED else ExecutionStatus.FAILED,
                detail = verificationReport.summaryNote,
                errorMessage = if (verificationReport.passed) null else verificationReport.summaryNote
            )
            SparkPersistentTaskOrchestrator.updateStep(
                context = context,
                taskId = researchTaskId,
                stepId = "step_compose",
                status = ExecutionStatus.COMPLETED,
                detail = "${accumulatedText.length} chars"
            )
            SparkPersistentTaskOrchestrator.updateStage(
                context = context,
                taskId = researchTaskId,
                status = OrchestratorTaskStatus.COMPLETED,
                activeLabel = "Completed",
                recoverableSummary = accumulatedText.toString().take(300)
            )

            val constraintEnforcedText = SparkChatIntentRouter.enforceOutputConstraints(
                rawText = accumulatedText.toString(),
                plan = effectivePlan
            )
            if (constraintEnforcedText != accumulatedText.toString()) {
                accumulatedText.clear()
                accumulatedText.append(constraintEnforcedText)
            }

            send(
                OrchestratorStreamEvent.Completed(
                    fullText = accumulatedText.toString(),
                    searchQueries = mergedQueries.toList(),
                    sources = finalSourceChips,
                    usedWebSearch = searchDecision.shouldSearch && (finalSourceChips.isNotEmpty() || researchTaskState?.searchResults?.isNotEmpty() == true),
                    intent = intent,
                    modelRoute = effectiveModelRoute,
                    activityEvents = ActivityEventEngine.getTaskEvents(researchTaskId),
                    structuredPayload = finalPayload,
                    usedMemoryIds = (memorySelection.usedMemories.map { it.id } + savedTurnMemoryIds).distinct(),
                    isFastAnswer = useFastAnswersPath,
                    visualEvidence = researchTaskState?.visualEvidence.orEmpty(),
                    visualCapabilityNotice = researchTaskState?.visualCapabilityNotice
                )
            )
        } catch (e: CancellationException) {
            ActivityEventEngine.cancelTask(researchTaskId, conversationId)
            if (taskPersisted) {
                SparkPersistentTaskOrchestrator.updateStage(
                    context = context,
                    taskId = researchTaskId,
                    status = OrchestratorTaskStatus.CANCELLED,
                    activeLabel = "Cancelled",
                    canRetry = true
                )
            }
            throw e
        } catch (e: Exception) {
            // Ensure no RUNNING activity event remains stuck in the UI
            ActivityEventEngine.getTaskEvents(researchTaskId)
                .filter { it.status == ExecutionStatus.RUNNING }
                .forEach { runningEv ->
                    ActivityEventEngine.recordEvent(
                        conversationId = runningEv.conversationId,
                        researchTaskId = researchTaskId,
                        agentName = runningEv.agentName,
                        toolName = runningEv.toolName,
                        operation = "${runningEv.operation} (failed)",
                        status = ExecutionStatus.FAILED,
                        metadata = runningEv.metadata,
                        eventId = runningEv.eventId
                    )
                }
            if (taskPersisted) {
                SparkPersistentTaskOrchestrator.updateStage(
                    context = context,
                    taskId = researchTaskId,
                    status = OrchestratorTaskStatus.FAILED,
                    activeLabel = "Failed",
                    errorMessage = com.example.data.chat.ChatErrorClassifier.toCleanInlineMessage(null, e),
                    canRetry = true
                )
            }
            throw e
        } finally {
            toolCallingSystem.clearTask(researchTaskId)
            eventCollectorJob.cancel()
        }
    }.flowOn(Dispatchers.IO)
}
