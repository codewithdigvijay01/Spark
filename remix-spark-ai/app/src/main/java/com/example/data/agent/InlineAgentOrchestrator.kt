package com.example.data.agent

import android.content.Context
import android.graphics.Bitmap
import com.example.data.coding.CodingProjectZipManager
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel
import com.example.data.ultrapro.BrowserSessionState
import com.example.data.ultrapro.DataAnalysisReport
import com.example.data.ultrapro.ModelRoutingDecision
import com.example.data.ultrapro.PolicyDecisionStatus
import com.example.data.ultrapro.ProjectGuardianReport
import com.example.data.ultrapro.SafeReplayResult
import com.example.data.ultrapro.SkillValidationReport
import com.example.data.ultrapro.SparkComputerOperatorEngine
import com.example.data.ultrapro.SparkEvaluationReport
import com.example.data.ultrapro.SparkReusableSkill
import com.example.data.ultrapro.SparkSpecMap
import com.example.data.ultrapro.SparkTimeMachineEngine
import com.example.data.ultrapro.SparkTrustPolicyEngine
import com.example.data.ultrapro.TimeMachineTraceSummary
import com.example.data.ultrapro.UltraProPipelineCoordinator
import com.example.ui.components.formatElapsedWorkDuration
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class InlineTaskStepStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED,
    PAUSED,
    SKIPPED
}

data class InlineTaskStep(
    val id: String,
    val title: String,
    val status: InlineTaskStepStatus = InlineTaskStepStatus.PENDING,
    val detail: String = "",
    val agentRole: BuildAgentRole? = null
)

data class InlinePermissionPrompt(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val reason: String,
    val commandOrPackage: String,
    val ecosystem: String,
    val isResolved: Boolean = false,
    val approved: Boolean = false,
    val name: String = commandOrPackage.substringBefore('@'),
    val requiredVersion: String = commandOrPackage.substringAfter('@', "latest"),
    val installSource: String = "Trusted official registry",
    val targetEnvironment: String = "Project-local isolated sandbox",
    val diskRequirement: String = "~12 MB",
    val isRuntimeInstall: Boolean = false,
    val requiresElevatedApproval: Boolean = false
)

data class SegmentTimingState(
    val segmentIndex: Int = 1,
    val limitMs: Long = InlineAgentOrchestrator.DEFAULT_SEGMENT_LIMIT_MS,
    val elapsedInSegmentMs: Long = 0L,
    val totalElapsedMs: Long = 0L,
    val segmentsBreakdownMs: List<Long> = emptyList()
)

enum class InlineAgentStatus {
    IDLE,
    PLANNING,
    RUNNING,
    AWAITING_PERMISSION,
    PAUSED_CHECKPOINT,
    COMPLETED,
    FAILED,
    STOPPED
}

data class InlineAgentTaskState(
    val taskId: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val messageId: String,
    val prompt: String,
    val taskKind: InlineAgentTaskKind,
    val status: InlineAgentStatus = InlineAgentStatus.PLANNING,
    val activeOperationLabel: String = "Analyzing request",
    val steps: List<InlineTaskStep> = emptyList(),
    val timing: SegmentTimingState = SegmentTimingState(),
    val permissionPrompt: InlinePermissionPrompt? = null,
    val projectId: String? = null,
    val projectName: String? = null,
    val detectedStack: DetectedTechStack = DetectedTechStack.GENERAL,
    val fileChanges: List<InlineFileChangeSummary> = emptyList(),
    val executionResult: InlineProjectExecutionResult? = null,
    val zipSummary: InlineZipInspectionSummary? = null,
    val exportedZipPath: String? = null,
    val checkpointSaved: Boolean = false,
    val canContinueFromCheckpoint: Boolean = false,
    val summaryMarkdown: String = "",
    val errorMessage: String? = null,
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val taskCategory: BuildTaskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
    val taskScope: BuildTaskScope = BuildTaskScope.NEW_PROJECT,
    val agentRecords: List<AgentExecutionRecord> = emptyList(),
    val conversationalUpdates: List<BuildConversationalUpdate> = emptyList(),
    val docReferences: List<DocResearchReference> = emptyList(),
    val docsLimitationNotice: String? = null,
    val artifacts: List<BuildArtifactItem> = emptyList(),
    val attachedInstructions: List<AttachedFollowUpInstruction> = emptyList(),
    val semanticMap: SemanticProjectMap? = null,
    val provisionedRuntimes: List<BuildRuntimeEntry> = emptyList(),
    val snapshotVersion: Int = 1,
    val canRollbackSnapshot: Boolean = false,
    val specMap: SparkSpecMap? = null,
    val modelRoutingDecision: ModelRoutingDecision? = null,
    val browserSession: BrowserSessionState? = null,
    val projectGuardianReport: ProjectGuardianReport? = null,
    val dataAnalysisReport: DataAnalysisReport? = null,
    val invokedSkill: SparkReusableSkill? = null,
    val skillValidationReport: SkillValidationReport? = null,
    val evaluationReport: SparkEvaluationReport? = null,
    val connectorSummary: String? = null,
    val timeMachineSummary: TimeMachineTraceSummary? = null,
    val policyAuditSummary: String? = null
)

data class AtomicAgentCheckpoint(
    val taskId: String,
    val conversationId: String,
    val messageId: String,
    val projectId: String?,
    val projectName: String?,
    val prompt: String,
    val detectedStack: DetectedTechStack,
    val taskKind: InlineAgentTaskKind,
    val steps: List<InlineTaskStep>,
    val timing: SegmentTimingState,
    val summaryMarkdown: String,
    val savedAtMs: Long = System.currentTimeMillis(),
    val sha256Checksum: String = "",
    val taskCategory: BuildTaskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
    val taskScope: BuildTaskScope = BuildTaskScope.NEW_PROJECT,
    val terminalLogsCount: Int = 0,
    val testPassedCount: Int = 0,
    val testTotalCount: Int = 0
)

object InlineAgentOrchestrator {

    const val DEFAULT_SEGMENT_LIMIT_MS = 60L * 60L * 1000L
    private const val CHECKPOINT_DIR = "spark_inline_agent_checkpoints"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val fileWriteLocks = ConcurrentHashMap<String, Any>()

    private val _tasksFlow = MutableStateFlow<Map<String, InlineAgentTaskState>>(emptyMap())
    val tasksFlow: StateFlow<Map<String, InlineAgentTaskState>> = _tasksFlow.asStateFlow()

    private val conversationProjectMap = ConcurrentHashMap<String, String>()
    private val mirroredSpineArtifacts = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var boundAppContext: Context? = null

    fun getActiveProjectIdForConversation(conversationId: String): String? =
        conversationProjectMap[conversationId]

    fun getActiveRunningTaskForConversation(conversationId: String): InlineAgentTaskState? =
        _tasksFlow.value.values.firstOrNull {
            it.conversationId == conversationId &&
                (it.status == InlineAgentStatus.RUNNING || it.status == InlineAgentStatus.PLANNING)
        }

    fun getTask(taskId: String): InlineAgentTaskState? = _tasksFlow.value[taskId]

    fun getTaskForMessage(messageId: String): InlineAgentTaskState? =
        _tasksFlow.value.values.firstOrNull { it.messageId == messageId }

    fun resolveActiveInlineOperationLabel(state: InlineAgentTaskState): String {
        val raw = when (state.status) {
            InlineAgentStatus.PAUSED_CHECKPOINT -> "Checkpoint saved — Ready to continue."
            InlineAgentStatus.AWAITING_PERMISSION -> "Waiting for permission"
            InlineAgentStatus.STOPPED -> "Stopped"
            InlineAgentStatus.FAILED -> "Execution failed"
            InlineAgentStatus.COMPLETED -> if (state.taskKind == InlineAgentTaskKind.ADAPTIVE_RESEARCH) {
                "Research complete"
            } else {
                "Completed"
            }
            else -> {
                val runningStep = state.steps.firstOrNull { it.status == InlineTaskStepStatus.RUNNING }
                runningStep?.title ?: state.activeOperationLabel.ifBlank { "Analyzing request" }
            }
        }
        return if (raw.equals("Spark AI", ignoreCase = true)) "Working" else raw
    }

    fun resolveOverallTaskStatusLabel(state: InlineAgentTaskState): String = when (state.status) {
        InlineAgentStatus.PLANNING, InlineAgentStatus.RUNNING -> "Working"
        InlineAgentStatus.AWAITING_PERMISSION, InlineAgentStatus.PAUSED_CHECKPOINT, InlineAgentStatus.STOPPED -> "Paused"
        InlineAgentStatus.COMPLETED -> "Completed"
        InlineAgentStatus.FAILED -> "Failed"
        InlineAgentStatus.IDLE -> "Idle"
    }

    fun formatCompactSegmentBreakdown(timing: SegmentTimingState): String {
        val parts = mutableListOf<String>()
        timing.segmentsBreakdownMs.forEachIndexed { idx, segMs ->
            parts += "Segment ${idx + 1}: ${formatElapsedWorkDuration(segMs, includePrefix = false)}"
        }
        if (timing.elapsedInSegmentMs > 0L) {
            parts += "Segment ${timing.segmentIndex}: ${formatElapsedWorkDuration(timing.elapsedInSegmentMs, includePrefix = false)}"
        }
        return parts.joinToString(" · ")
    }

    fun attachInstructionToActiveTask(
        conversationId: String,
        instruction: String
    ): AttachedFollowUpInstruction? {
        val active = getActiveRunningTaskForConversation(conversationId) ?: return null
        val currentlyWriting = active.steps.any {
            it.id == "implement" && it.status == InlineTaskStepStatus.RUNNING
        }
        val policy = if (currentlyWriting) {
            FollowUpAttachmentPolicy.APPLY_AT_NEXT_CHECKPOINT
        } else {
            FollowUpAttachmentPolicy.APPLY_IMMEDIATELY
        }
        val attached = AttachedFollowUpInstruction(
            instruction = instruction.trim(),
            policy = policy
        )
        val updated = active.copy(
            attachedInstructions = active.attachedInstructions + attached,
            conversationalUpdates = active.conversationalUpdates + BuildConversationalUpdate(
                eventType = "instruction_attached",
                message = if (policy == FollowUpAttachmentPolicy.APPLY_IMMEDIATELY) {
                    "Attached your update to the active task context and applying it cleanly."
                } else {
                    "Saved your instruction to the active task; it will be applied at the next checkpoint without losing in-progress edits."
                }
            ),
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(updated)
        return attached
    }

    fun startCodingTask(
        context: Context,
        conversationId: String,
        messageId: String,
        prompt: String,
        intentResult: InlineAgentIntentResult,
        attachments: List<ResolvedInlineAttachment> = emptyList(),
        segmentLimitMs: Long = DEFAULT_SEGMENT_LIMIT_MS,
        useRemoteAi: Boolean = true,
        externalResearchEnabled: Boolean = true,
        userLockedModel: SparkAiModel? = null,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): String {
        boundAppContext = context.applicationContext
        val taskId = UUID.randomUUID().toString()
        val initialSteps = buildPlanSteps(intentResult)
        val initial = InlineAgentTaskState(
            taskId = taskId,
            conversationId = conversationId,
            messageId = messageId,
            prompt = prompt,
            taskKind = intentResult.taskKind,
            status = InlineAgentStatus.RUNNING,
            activeOperationLabel = initialSteps.firstOrNull()?.title ?: "Analyzing request",
            steps = initialSteps,
            timing = SegmentTimingState(segmentIndex = 1, limitMs = segmentLimitMs),
            detectedStack = intentResult.detectedStack,
            taskCategory = intentResult.taskCategory,
            taskScope = intentResult.taskScope,
            conversationalUpdates = listOf(
                BuildConversationalUpdate(
                    eventType = "plan_started",
                    message = if (intentResult.isUltraProSpecialized) {
                        "I've mapped your requirements and initialized the inline execution pipeline."
                    } else {
                        "I've understood the requirements. Preparing the ${intentResult.detectedStack.displayName} structure and implementation plan."
                    }
                )
            )
        )
        putTask(initial)
        onStateUpdated(initial)

        val job = scope.launch {
            runCodingPipelineInternal(
                context = context.applicationContext,
                taskId = taskId,
                intentResult = intentResult,
                attachments = attachments,
                simulatedStepElapsedMs = 0L,
                useRemoteAi = useRemoteAi,
                externalResearchEnabled = externalResearchEnabled,
                capturedScreenshot = null,
                userLockedModel = userLockedModel,
                onStateUpdated = onStateUpdated
            )
        }
        activeJobs[taskId] = job
        return taskId
    }

    suspend fun executeCodingTaskBlocking(
        context: Context,
        conversationId: String,
        messageId: String,
        prompt: String,
        intentResult: InlineAgentIntentResult,
        attachments: List<ResolvedInlineAttachment> = emptyList(),
        segmentLimitMs: Long = DEFAULT_SEGMENT_LIMIT_MS,
        simulatedStepElapsedMs: Long = 0L,
        useRemoteAi: Boolean = false,
        externalResearchEnabled: Boolean = true,
        capturedScreenshot: Bitmap? = null,
        userLockedModel: SparkAiModel? = null,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): InlineAgentTaskState {
        boundAppContext = context.applicationContext
        val taskId = UUID.randomUUID().toString()
        val initialSteps = buildPlanSteps(intentResult)
        val initial = InlineAgentTaskState(
            taskId = taskId,
            conversationId = conversationId,
            messageId = messageId,
            prompt = prompt,
            taskKind = intentResult.taskKind,
            status = InlineAgentStatus.RUNNING,
            activeOperationLabel = initialSteps.firstOrNull()?.title ?: "Analyzing request",
            steps = initialSteps,
            timing = SegmentTimingState(segmentIndex = 1, limitMs = segmentLimitMs),
            detectedStack = intentResult.detectedStack,
            taskCategory = intentResult.taskCategory,
            taskScope = intentResult.taskScope,
            conversationalUpdates = listOf(
                BuildConversationalUpdate(
                    eventType = "plan_started",
                    message = if (intentResult.isUltraProSpecialized) {
                        "I've mapped your requirements and initialized the inline execution pipeline."
                    } else {
                        "I've understood the requirements. Preparing the ${intentResult.detectedStack.displayName} implementation plan."
                    }
                )
            )
        )
        putTask(initial)
        onStateUpdated(initial)

        return runCodingPipelineInternal(
            context = context.applicationContext,
            taskId = taskId,
            intentResult = intentResult,
            attachments = attachments,
            simulatedStepElapsedMs = simulatedStepElapsedMs,
            useRemoteAi = useRemoteAi,
            externalResearchEnabled = externalResearchEnabled,
            capturedScreenshot = capturedScreenshot,
            userLockedModel = userLockedModel,
            onStateUpdated = onStateUpdated
        )
    }

    private suspend fun runCodingPipelineInternal(
        context: Context,
        taskId: String,
        intentResult: InlineAgentIntentResult,
        attachments: List<ResolvedInlineAttachment>,
        simulatedStepElapsedMs: Long,
        useRemoteAi: Boolean,
        externalResearchEnabled: Boolean,
        capturedScreenshot: Bitmap?,
        userLockedModel: SparkAiModel? = null,
        onStateUpdated: (InlineAgentTaskState) -> Unit
    ): InlineAgentTaskState {
        val startMs = System.currentTimeMillis()
        var current = _tasksFlow.value[taskId] ?: error("Task disappeared: $taskId")
        val agentRecords = mutableListOf<AgentExecutionRecord>()
        var previousFilesSnapshot: Map<String, String> = emptyMap()

        try {
            current = markStepRunning(current, "analyze")
            onStateUpdated(current)
            val analyzeStart = System.currentTimeMillis()

            val preContext = UltraProPipelineCoordinator.prepareRequestContext(
                context = context,
                taskId = taskId,
                conversationId = current.conversationId,
                prompt = current.prompt,
                intentResult = intentResult,
                projectId = current.projectId ?: conversationProjectMap[current.conversationId],
                userLockedModel = userLockedModel
            )
            val autoSkill = preContext.matchedAutoSkill?.takeIf {
                it.policyDecision.status == PolicyDecisionStatus.ALLOWED
            }?.skill
            current = current.copy(
                projectId = current.projectId ?: conversationProjectMap[current.conversationId],
                specMap = preContext.specMap,
                modelRoutingDecision = preContext.modelRouting,
                invokedSkill = autoSkill,
                policyAuditSummary = preContext.policyDecision.reason,
                timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(taskId)
            )

            // Specialized Ultra Pro inline capabilities flow through the exact same orchestrator
            if (intentResult.isUltraProSpecialized) {
                current = completeStep(
                    current,
                    "analyze",
                    "Spec: ${preContext.specMap.requirements.size} req(s) · ${preContext.modelRouting.selectedSparkModel.displayName}"
                )
                current = markStepRunning(current, "execute")
                putTask(current)
                onStateUpdated(current)

                val specialized = UltraProPipelineCoordinator.executeSpecializedModule(
                    context = context,
                    state = current,
                    attachments = attachments
                )
                current = current.copy(
                    status = specialized.status,
                    summaryMarkdown = specialized.summaryMarkdown,
                    specMap = specialized.specMap,
                    browserSession = specialized.browserSession,
                    dataAnalysisReport = specialized.dataAnalysisReport,
                    invokedSkill = specialized.forgedSkill ?: current.invokedSkill,
                    skillValidationReport = specialized.skillValidation,
                    evaluationReport = specialized.evaluationReport,
                    connectorSummary = specialized.connectorSummary,
                    permissionPrompt = specialized.permissionPrompt,
                    timeMachineSummary = specialized.timeMachineSummary,
                    updatedAtMs = System.currentTimeMillis()
                )

                if (specialized.status == InlineAgentStatus.AWAITING_PERMISSION && specialized.permissionPrompt != null) {
                    current = current.copy(
                        activeOperationLabel = "Waiting for permission",
                        steps = current.steps.map { s ->
                            if (s.id == "execute") s.copy(status = InlineTaskStepStatus.PAUSED, detail = "Awaiting domain approval") else s
                        }
                    )
                    saveAtomicCheckpoint(context, current)
                    putTask(current)
                    onStateUpdated(current)
                    return current
                }

                current = completeStep(
                    current,
                    "execute",
                    if (specialized.status == InlineAgentStatus.FAILED) "Blocked or failed" else "Module completed"
                )
                current = completeStep(
                    current,
                    "finalize",
                    "Trace recorded (${specialized.timeMachineSummary.eventCount} event(s))"
                )
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                current = current.copy(
                    status = specialized.status,
                    activeOperationLabel = if (specialized.status == InlineAgentStatus.FAILED) "Execution failed" else "Completed",
                    timing = current.timing.copy(elapsedInSegmentMs = elapsed, totalElapsedMs = elapsed),
                    updatedAtMs = System.currentTimeMillis()
                )
                saveAtomicCheckpoint(context, current)
                putTask(current)
                onStateUpdated(current)
                return current
            }

            var zipSummary: InlineZipInspectionSummary? = current.zipSummary
            if (zipSummary == null && intentResult.taskKind == InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY) {
                val zipAtt = attachments.firstOrNull {
                    it.mimeType.contains("zip", ignoreCase = true) || it.name.lowercase().endsWith(".zip")
                }
                if (zipAtt != null) {
                    val zipBytes = android.util.Base64.decode(zipAtt.base64Data, android.util.Base64.DEFAULT)
                    val existingProj = conversationProjectMap[current.conversationId]?.let { id ->
                        CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == id }
                    }
                    val inspected = InlineCodeExecutionEngine.inspectUploadedZip(
                        context = context,
                        zipName = zipAtt.name,
                        zipBytes = zipBytes,
                        existingProject = existingProj
                    ).getOrElse { err ->
                        return failTask(current, "ZIP security check failed: ${err.message}", "analyze", onStateUpdated)
                    }
                    zipSummary = inspected
                    current = current.copy(
                        zipSummary = inspected,
                        detectedStack = inspected.detectedStack
                    )
                }
            }

            val (docsRefs, docsNotice) = SecurityAndDocsEngine.gatherOfficialDocumentationReferences(
                prompt = current.prompt,
                stack = current.detectedStack,
                externalResearchEnabled = externalResearchEnabled
            )

            agentRecords += AgentExecutionRecord(
                role = BuildAgentRole.PLANNER,
                outcome = AgentExecutionOutcome.COMPLETED,
                summary = "Mapped ${current.taskCategory.displayName} (${current.taskScope.label}) for ${current.detectedStack.displayName}.",
                parallelGroup = 1,
                providerBacked = useRemoteAi,
                durationMs = (System.currentTimeMillis() - analyzeStart).coerceAtLeast(1L)
            )
            if (docsRefs.isNotEmpty()) {
                agentRecords += AgentExecutionRecord(
                    role = BuildAgentRole.RESEARCH,
                    outcome = if (externalResearchEnabled) AgentExecutionOutcome.COMPLETED else AgentExecutionOutcome.DEGRADED_FALLBACK,
                    summary = "Verified ${docsRefs.size} official/local technical reference(s).",
                    parallelGroup = 1,
                    providerBacked = false,
                    durationMs = 2L
                )
            }

            current = current.copy(
                docReferences = docsRefs,
                docsLimitationNotice = docsNotice,
                agentRecords = agentRecords.toList(),
                conversationalUpdates = current.conversationalUpdates + BuildConversationalUpdate(
                    eventType = "architecture_ready",
                    message = "Project architecture is ready."
                )
            )
            current = completeStep(current, "analyze", zipSummary?.summaryText ?: "Requirements mapped (${current.detectedStack.displayName})")
            current = advanceTimingAndCheckLimit(context, current, simulatedStepElapsedMs, startMs)
            putTask(current)
            onStateUpdated(current)
            if (current.status == InlineAgentStatus.PAUSED_CHECKPOINT) return current

            if (isStepPendingOrRunning(current, "implement")) {
                current = markStepRunning(current, "implement")
                current = current.copy(
                    conversationalUpdates = current.conversationalUpdates + BuildConversationalUpdate(
                        eventType = "implementing",
                        message = if (current.detectedStack.supportsLiveWebPreview) {
                            "I'm implementing the main interface."
                        } else {
                            "I'm implementing the ${current.detectedStack.displayName} modules and build configuration."
                        }
                    )
                )
                putTask(current)
                onStateUpdated(current)

                val implStart = System.currentTimeMillis()
                val existingProjectId = current.projectId ?: conversationProjectMap[current.conversationId]
                previousFilesSnapshot = existingProjectId?.let { pid ->
                    CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == pid }
                        ?.files?.mapValues { it.value.content }
                } ?: emptyMap()
                val nonZipAttachments = attachments.filterNot {
                    it.mimeType.contains("zip", ignoreCase = true) || it.name.lowercase().endsWith(".zip")
                }

                val latestState = _tasksFlow.value[taskId] ?: current
                val pendingAttached = latestState.attachedInstructions.filterNot { it.applied }
                val effectivePrompt = if (pendingAttached.isEmpty()) {
                    current.prompt
                } else {
                    current.prompt + "\nAdditional user instructions:\n" + pendingAttached.joinToString("\n") { "- ${it.instruction}" }
                }

                val lockKey = existingProjectId ?: current.conversationId
                val lockObj = fileWriteLocks.computeIfAbsent(lockKey) { Any() }
                val codingOutput = synchronized(lockObj) {
                    kotlinx.coroutines.runBlocking {
                        InlineCodeExecutionEngine.generateOrModifyProject(
                            context = context,
                            prompt = effectivePrompt,
                            intentResult = intentResult,
                            existingProjectId = existingProjectId,
                            uploadedZip = zipSummary,
                            textAttachments = nonZipAttachments,
                            useRemoteAi = useRemoteAi,
                            capturedPreviewScreenshot = capturedScreenshot,
                            onStageLog = { stageMsg ->
                                com.example.data.taskspine.SparkTaskSpine.appendEventAsync(
                                    context = context,
                                    taskId = taskId,
                                    type = com.example.data.taskspine.SparkTaskEventType.TOOL_CALL,
                                    stageLabel = "Vibe Coding",
                                    actor = "vibe_coding_engine",
                                    toolName = "cloud_workspace",
                                    message = stageMsg
                                )
                            }
                        )
                    }
                }
                if (com.example.data.taskspine.SparkTaskSpine.isCancelled(taskId)) {
                    throw kotlinx.coroutines.CancellationException("Task cancelled by user")
                }
                conversationProjectMap[current.conversationId] = codingOutput.projectId

                val implDuration = (System.currentTimeMillis() - implStart).coerceAtLeast(1L)
                val touchedPaths = codingOutput.fileChanges.map { it.relativePath }
                val primaryRole = when {
                    current.detectedStack.supportsLiveWebPreview -> BuildAgentRole.FRONTEND
                    current.taskCategory == BuildTaskCategory.DATABASE_WORK || current.detectedStack == DetectedTechStack.SQL -> BuildAgentRole.DATABASE
                    current.taskCategory == BuildTaskCategory.BACKEND_DEVELOPMENT -> BuildAgentRole.BACKEND
                    else -> BuildAgentRole.CODING
                }
                agentRecords += AgentExecutionRecord(
                    role = primaryRole,
                    outcome = AgentExecutionOutcome.COMPLETED,
                    summary = "Applied ${codingOutput.fileChanges.size} patch(es) with snapshot v${codingOutput.snapshotVersion}.",
                    touchedFiles = touchedPaths,
                    parallelGroup = 2,
                    providerBacked = useRemoteAi,
                    durationMs = implDuration
                )

                val markedAttached = (_tasksFlow.value[taskId]?.attachedInstructions ?: current.attachedInstructions).map {
                    if (pendingAttached.any { p -> p.id == it.id }) it.copy(applied = true) else it
                }

                current = current.copy(
                    projectId = codingOutput.projectId,
                    projectName = codingOutput.projectName,
                    detectedStack = codingOutput.stack,
                    fileChanges = codingOutput.fileChanges,
                    executionResult = codingOutput.executionResult,
                    permissionPrompt = codingOutput.permissionPromptNeeded,
                    summaryMarkdown = codingOutput.summaryMarkdown,
                    semanticMap = codingOutput.semanticMap,
                    snapshotVersion = codingOutput.snapshotVersion,
                    canRollbackSnapshot = codingOutput.snapshotVersion > 1,
                    attachedInstructions = markedAttached,
                    agentRecords = agentRecords.toList()
                )
                current = completeStep(current, "implement", "Updated ${codingOutput.fileChanges.size.coerceAtLeast(1)} file(s)")
                current = advanceTimingAndCheckLimit(context, current, simulatedStepElapsedMs, startMs)
                putTask(current)
                onStateUpdated(current)
                if (current.status == InlineAgentStatus.PAUSED_CHECKPOINT) return current
            }

            if (current.permissionPrompt != null && current.permissionPrompt?.isResolved == false) {
                current = current.copy(
                    status = InlineAgentStatus.AWAITING_PERMISSION,
                    activeOperationLabel = "Waiting for permission",
                    steps = current.steps.map { s ->
                        if (s.id == "verify") s.copy(status = InlineTaskStepStatus.PAUSED, detail = "Awaiting user approval") else s
                    },
                    conversationalUpdates = current.conversationalUpdates + BuildConversationalUpdate(
                        eventType = "permission_required",
                        message = "Approval needed to install ${current.permissionPrompt?.name ?: "required dependency"} (${current.permissionPrompt?.requiredVersion ?: "latest"})."
                    ),
                    updatedAtMs = System.currentTimeMillis()
                )
                saveAtomicCheckpoint(context, current)
                putTask(current)
                onStateUpdated(current)
                return current
            }

            if (isStepPendingOrRunning(current, "verify")) {
                current = markStepRunning(current, "verify")
                onStateUpdated(current)

                val verifyStart = System.currentTimeMillis()
                val project = current.projectId?.let { id ->
                    CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == id }
                }
                val execResult = if (project != null) {
                    current.executionResult ?: InlineCodeExecutionEngine.verifyExecuteAndRepair(
                        context = context,
                        initialProject = project,
                        stack = current.detectedStack,
                        capturedPreviewScreenshot = capturedScreenshot,
                        userRequirements = current.prompt
                    )
                } else null

                if (execResult != null) {
                    if (execResult.repairedErrors.isNotEmpty() || execResult.detectedErrors.isNotEmpty()) {
                        agentRecords += AgentExecutionRecord(
                            role = BuildAgentRole.DEBUGGING,
                            outcome = if (execResult.detectedErrors.isEmpty()) AgentExecutionOutcome.COMPLETED else AgentExecutionOutcome.FAILED,
                            summary = if (execResult.repairedErrors.isNotEmpty()) {
                                "Diagnosed & repaired ${execResult.repairedErrors.size} error(s)."
                            } else {
                                "Identified ${execResult.detectedErrors.size} unresolved error(s)."
                            },
                            parallelGroup = 3,
                            durationMs = 3L
                        )
                    }
                    agentRecords += AgentExecutionRecord(
                        role = BuildAgentRole.TESTING,
                        outcome = if (execResult.testResults.all { it.passed }) AgentExecutionOutcome.COMPLETED else AgentExecutionOutcome.FAILED,
                        summary = "${execResult.testResults.count { it.passed }}/${execResult.testResults.size} tests passed.",
                        parallelGroup = 3,
                        durationMs = execResult.testResults.sumOf { it.durationMs }.coerceAtLeast(1L)
                    )
                    execResult.visualQaReport?.let { qa ->
                        agentRecords += AgentExecutionRecord(
                            role = BuildAgentRole.VISUAL_QA,
                            outcome = AgentExecutionOutcome.COMPLETED,
                            summary = qa.summary,
                            parallelGroup = 3,
                            durationMs = 2L
                        )
                    }
                    execResult.securityAudit?.let { audit ->
                        agentRecords += AgentExecutionRecord(
                            role = BuildAgentRole.REVIEW,
                            outcome = if (audit.passed) AgentExecutionOutcome.COMPLETED else AgentExecutionOutcome.FAILED,
                            summary = audit.summary,
                            parallelGroup = 3,
                            durationMs = (System.currentTimeMillis() - verifyStart).coerceAtLeast(1L)
                        )
                    }
                }

                val qaUpdates = buildList {
                    if (execResult?.visualQaReport?.correctivePatchesApplied?.isNotEmpty() == true) {
                        add(
                            BuildConversationalUpdate(
                                eventType = "visual_qa_fix",
                                message = "I found a responsive layout issue and applied a corrective patch."
                            )
                        )
                    }
                    if (!execResult?.previewHtml.isNullOrBlank()) {
                        add(
                            BuildConversationalUpdate(
                                eventType = "preview_ready",
                                message = "I'm launching the preview."
                            )
                        )
                    }
                    add(
                        BuildConversationalUpdate(
                            eventType = "verification_done",
                            message = "Build verification completed."
                        )
                    )
                }

                val stepDetail = when {
                    execResult == null -> "Static check complete"
                    !execResult.honestLimitationNotice.isNullOrBlank() -> execResult.runtimeLabel
                    execResult.passedVerification -> "${execResult.runtimeLabel} passed (${execResult.testResults.count { it.passed }}/${execResult.testResults.size} tests)"
                    else -> "Found ${execResult.detectedErrors.size} issue(s)"
                }

                val postBuild = UltraProPipelineCoordinator.runPostBuildVerificationAndTrace(
                    context = context,
                    state = current.copy(executionResult = execResult),
                    previousFiles = previousFilesSnapshot
                )

                current = completeStep(
                    current.copy(
                        executionResult = execResult,
                        agentRecords = agentRecords.toList(),
                        conversationalUpdates = current.conversationalUpdates + qaUpdates,
                        specMap = postBuild.updatedSpecMap ?: current.specMap,
                        projectGuardianReport = postBuild.guardianReport,
                        browserSession = postBuild.browserSession ?: current.browserSession,
                        timeMachineSummary = postBuild.timeMachineSummary
                    ),
                    "verify",
                    stepDetail
                )
                current = advanceTimingAndCheckLimit(context, current, simulatedStepElapsedMs, startMs)
                putTask(current)
                onStateUpdated(current)
                if (current.status == InlineAgentStatus.PAUSED_CHECKPOINT) return current
            }

            if (isStepPendingOrRunning(current, "finalize")) {
                current = markStepRunning(current, "finalize")
                onStateUpdated(current)

                val zipFile = current.projectId?.let { pid ->
                    InlineCodeExecutionEngine.exportProjectZip(context, pid).getOrNull()
                }
                val artifacts = buildArtifactsList(current, zipFile)
                current = completeStep(
                    current.copy(
                        exportedZipPath = zipFile?.absolutePath,
                        artifacts = artifacts
                    ),
                    "finalize",
                    zipFile?.let { "Ready (${it.name})" } ?: "Completed"
                )
            }

            val finalElapsed = if (simulatedStepElapsedMs > 0L) {
                current.timing.totalElapsedMs
            } else {
                maxOf(current.timing.totalElapsedMs, System.currentTimeMillis() - startMs)
            }
            current = current.copy(
                status = InlineAgentStatus.COMPLETED,
                activeOperationLabel = "Completed",
                timing = current.timing.copy(totalElapsedMs = finalElapsed),
                updatedAtMs = System.currentTimeMillis()
            )
            saveAtomicCheckpoint(context, current)
            putTask(current)
            onStateUpdated(current)
            return current
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) {
                val stopped = current.copy(
                    status = InlineAgentStatus.STOPPED,
                    activeOperationLabel = "Stopped",
                    steps = current.steps.map { s ->
                        if (s.status == InlineTaskStepStatus.RUNNING) s.copy(status = InlineTaskStepStatus.PAUSED) else s
                    },
                    updatedAtMs = System.currentTimeMillis()
                )
                saveAtomicCheckpoint(context, stopped)
                putTask(stopped)
                onStateUpdated(stopped)
                return stopped
            }
            return failTask(current, t.message ?: "Execution failed", current.steps.firstOrNull { it.status == InlineTaskStepStatus.RUNNING }?.id, onStateUpdated)
        }
    }

    fun approvePermission(
        context: Context,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ) {
        scope.launch {
            approvePermissionBlocking(context.applicationContext, taskId, onStateUpdated)
        }
    }

    suspend fun approvePermissionBlocking(
        context: Context,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): InlineAgentTaskState? {
        val current = _tasksFlow.value[taskId] ?: return null
        val prompt = current.permissionPrompt ?: return current
        val projectId = current.projectId
        val updatedRuntimes = current.provisionedRuntimes.toMutableList()

        if (prompt.ecosystem.equals("browser_domain", ignoreCase = true)) {
            SparkTrustPolicyEngine.allowDomain(context.applicationContext, prompt.commandOrPackage)
            val resolved = current.copy(
                status = InlineAgentStatus.RUNNING,
                activeOperationLabel = "Opening approved domain ${prompt.name}",
                permissionPrompt = prompt.copy(isResolved = true, approved = true),
                updatedAtMs = System.currentTimeMillis()
            )
            putTask(resolved)
            onStateUpdated(resolved)
            val reExecuted = UltraProPipelineCoordinator.executeSpecializedModule(
                context = context.applicationContext,
                state = resolved,
                attachments = emptyList()
            )
            val finished = resolved.copy(
                status = reExecuted.status,
                activeOperationLabel = if (reExecuted.status == InlineAgentStatus.COMPLETED) "Completed" else "Updated",
                summaryMarkdown = reExecuted.summaryMarkdown,
                specMap = reExecuted.specMap,
                browserSession = reExecuted.browserSession,
                timeMachineSummary = reExecuted.timeMachineSummary,
                steps = resolved.steps.map { s ->
                    if (s.status != InlineTaskStepStatus.COMPLETED) {
                        s.copy(status = InlineTaskStepStatus.COMPLETED, detail = "Approved domain executed")
                    } else s
                },
                updatedAtMs = System.currentTimeMillis()
            )
            saveAtomicCheckpoint(context.applicationContext, finished)
            putTask(finished)
            onStateUpdated(finished)
            return finished
        }

        if (projectId != null) {
            if (prompt.isRuntimeInstall || prompt.ecosystem.equals("runtime", ignoreCase = true)) {
                val runtimeId = prompt.commandOrPackage.substringBefore('@').ifBlank { prompt.name.lowercase() }
                val entry = BuildRuntimeRegistryEngine.provisionApprovedRuntime(
                    context = context.applicationContext,
                    projectId = projectId,
                    runtimeId = runtimeId,
                    requestedVersion = prompt.requiredVersion
                )
                updatedRuntimes.removeAll { it.id == entry.id }
                updatedRuntimes += entry
            } else {
                val parts = prompt.commandOrPackage.split('@', limit = 2)
                CodingWorkspaceEngine.addApprovedDependency(
                    context = context.applicationContext,
                    projectId = projectId,
                    name = parts.getOrElse(0) { prompt.name },
                    version = parts.getOrElse(1) { prompt.requiredVersion },
                    ecosystem = prompt.ecosystem.ifBlank { "npm" }
                )
            }
        }
        val approvedState = current.copy(
            status = InlineAgentStatus.RUNNING,
            activeOperationLabel = if (prompt.isRuntimeInstall) "Provisioning ${prompt.name} environment" else "Installing ${prompt.name}",
            permissionPrompt = prompt.copy(isResolved = true, approved = true),
            provisionedRuntimes = updatedRuntimes,
            conversationalUpdates = current.conversationalUpdates + BuildConversationalUpdate(
                eventType = "permission_approved",
                message = "Approved ${prompt.name} (${prompt.requiredVersion}) in ${prompt.targetEnvironment}. Continuing build verification."
            ),
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(approvedState)
        onStateUpdated(approvedState)

        return continueRemainingSteps(context.applicationContext, approvedState, additionalSegmentMs = 0L, onStateUpdated)
    }

    fun requestBrowserTakeover(
        context: Context,
        taskId: String,
        reason: String = "User requested manual control of browser session",
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): BrowserSessionState? {
        val current = _tasksFlow.value[taskId] ?: return null
        val sessionId = current.browserSession?.sessionId ?: return null
        val updatedSession = SparkComputerOperatorEngine.requestHumanTakeover(
            context = context.applicationContext,
            sessionId = sessionId,
            reason = reason
        ) ?: return null
        val next = current.copy(
            browserSession = updatedSession,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(taskId),
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(next)
        onStateUpdated(next)
        return updatedSession
    }

    fun resumeBrowserTakeover(
        context: Context,
        taskId: String,
        resumeNote: String = "User completed manual step",
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): BrowserSessionState? {
        val current = _tasksFlow.value[taskId] ?: return null
        val sessionId = current.browserSession?.sessionId ?: return null
        val updatedSession = SparkComputerOperatorEngine.resumeAfterHumanTakeover(
            context = context.applicationContext,
            sessionId = sessionId,
            userResumeNote = resumeNote
        ) ?: return null
        val next = current.copy(
            browserSession = updatedSession,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(taskId),
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(next)
        onStateUpdated(next)
        return updatedSession
    }

    fun replaySafeTimeMachineSteps(
        context: Context,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): SafeReplayResult {
        val result = SparkTimeMachineEngine.replaySafeSteps(context.applicationContext, taskId)
        val current = _tasksFlow.value[taskId]
        if (current != null) {
            val next = current.copy(
                timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(taskId),
                conversationalUpdates = current.conversationalUpdates + BuildConversationalUpdate(
                    eventType = "time_machine_replay",
                    message = result.summary
                ),
                updatedAtMs = System.currentTimeMillis()
            )
            putTask(next)
            onStateUpdated(next)
        }
        return result
    }

    fun generateTimeMachineBugReport(taskId: String, userNote: String = ""): String =
        SparkTimeMachineEngine.generateReproducibleBugReport(taskId, userNote)

    fun denyPermission(
        context: Context,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): InlineAgentTaskState? {
        val current = _tasksFlow.value[taskId] ?: return null
        val prompt = current.permissionPrompt ?: return current
        val updated = current.copy(
            status = InlineAgentStatus.COMPLETED,
            activeOperationLabel = "Completed without package install",
            permissionPrompt = prompt.copy(isResolved = true, approved = false),
            steps = current.steps.map { step ->
                when (step.status) {
                    InlineTaskStepStatus.PAUSED, InlineTaskStepStatus.PENDING, InlineTaskStepStatus.RUNNING ->
                        step.copy(status = InlineTaskStepStatus.SKIPPED, detail = "Declined by user")
                    else -> step
                }
            },
            updatedAtMs = System.currentTimeMillis()
        )
        saveAtomicCheckpoint(context.applicationContext, updated)
        putTask(updated)
        onStateUpdated(updated)
        return updated
    }

    fun restorePreviousSnapshot(
        context: Context,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): Boolean {
        val current = _tasksFlow.value[taskId] ?: return false
        val projectId = current.projectId ?: return false
        val project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == projectId } ?: return false
        val prevSnap = project.snapshots.lastOrNull() ?: return false
        CodingWorkspaceEngine.restoreSnapshot(context.applicationContext, projectId, prevSnap.snapshotId)
        val refreshed = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == projectId }
        val updated = current.copy(
            snapshotVersion = refreshed?.let { maxOf(it.version, it.snapshots.size) } ?: current.snapshotVersion,
            conversationalUpdates = current.conversationalUpdates + BuildConversationalUpdate(
                eventType = "snapshot_restored",
                message = "Restored snapshot: ${prevSnap.label}."
            ),
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(updated)
        onStateUpdated(updated)
        return true
    }

    fun pauseTask(
        context: Context,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): InlineAgentTaskState? {
        activeJobs.remove(taskId)?.cancel()
        val current = _tasksFlow.value[taskId] ?: return null
        val paused = current.copy(
            status = InlineAgentStatus.PAUSED_CHECKPOINT,
            activeOperationLabel = "Checkpoint saved — Ready to continue.",
            checkpointSaved = true,
            canContinueFromCheckpoint = true,
            steps = current.steps.map { step ->
                if (step.status == InlineTaskStepStatus.RUNNING) step.copy(status = InlineTaskStepStatus.PAUSED, detail = "Paused by user") else step
            },
            updatedAtMs = System.currentTimeMillis()
        )
        saveAtomicCheckpoint(context.applicationContext, paused)
        putTask(paused)
        onStateUpdated(paused)
        return paused
    }

    fun continueFromCheckpoint(
        context: Context,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ) {
        val job = scope.launch {
            continueFromCheckpointBlocking(context.applicationContext, taskId, additionalElapsedMs = 0L, onStateUpdated)
        }
        activeJobs[taskId] = job
    }

    suspend fun continueFromCheckpointBlocking(
        context: Context,
        taskId: String,
        additionalElapsedMs: Long = 0L,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): InlineAgentTaskState? {
        val current = _tasksFlow.value[taskId] ?: return null
        val prevSegs = if (current.timing.elapsedInSegmentMs > 0L) {
            current.timing.segmentsBreakdownMs + current.timing.elapsedInSegmentMs
        } else {
            current.timing.segmentsBreakdownMs
        }
        val nextTiming = current.timing.copy(
            segmentIndex = prevSegs.size + 1,
            elapsedInSegmentMs = additionalElapsedMs,
            totalElapsedMs = prevSegs.sum() + additionalElapsedMs,
            segmentsBreakdownMs = prevSegs
        )
        val resumed = current.copy(
            status = InlineAgentStatus.RUNNING,
            canContinueFromCheckpoint = false,
            activeOperationLabel = current.steps.firstOrNull { it.status != InlineTaskStepStatus.COMPLETED }?.title ?: "Resuming checkpoint",
            timing = nextTiming,
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(resumed)
        onStateUpdated(resumed)

        return continueRemainingSteps(context.applicationContext, resumed, additionalSegmentMs = additionalElapsedMs, onStateUpdated)
    }

    private suspend fun continueRemainingSteps(
        context: Context,
        initialState: InlineAgentTaskState,
        additionalSegmentMs: Long,
        onStateUpdated: (InlineAgentTaskState) -> Unit
    ): InlineAgentTaskState {
        var current = initialState

        val verifyStep = current.steps.firstOrNull { it.id == "verify" }
        if (verifyStep != null && verifyStep.status != InlineTaskStepStatus.COMPLETED) {
            current = markStepRunning(current, "verify")
            onStateUpdated(current)

            val project = current.projectId?.let { id ->
                CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == id }
            }
            val exec = if (project != null) {
                InlineCodeExecutionEngine.verifyExecuteAndRepairSuspend(
                    context = context,
                    initialProject = project,
                    stack = current.detectedStack,
                    userRequirements = current.prompt
                )
            } else null

            current = completeStep(
                current.copy(executionResult = exec),
                "verify",
                exec?.runtimeLabel ?: "Verified"
            )
            putTask(current)
            onStateUpdated(current)
        }

        val finalizeStep = current.steps.firstOrNull { it.id == "finalize" }
        if (finalizeStep != null && finalizeStep.status != InlineTaskStepStatus.COMPLETED) {
            current = markStepRunning(current, "finalize")
            onStateUpdated(current)

            val zipFile = current.projectId?.let { pid ->
                InlineCodeExecutionEngine.exportProjectZip(context, pid).getOrNull()
            }
            val artifacts = buildArtifactsList(current, zipFile)
            current = completeStep(
                current.copy(
                    exportedZipPath = zipFile?.absolutePath,
                    artifacts = artifacts
                ),
                "finalize",
                zipFile?.let { "Ready (${it.name})" } ?: "Completed"
            )
        }

        val finished = current.copy(
            status = InlineAgentStatus.COMPLETED,
            activeOperationLabel = "Completed",
            canContinueFromCheckpoint = false,
            updatedAtMs = System.currentTimeMillis()
        )
        saveAtomicCheckpoint(context, finished)
        putTask(finished)
        onStateUpdated(finished)
        return finished
    }

    fun stopTask(
        context: Context? = null,
        taskId: String,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): InlineAgentTaskState? {
        activeJobs.remove(taskId)?.cancel()
        com.example.data.engine.ActivityEventEngine.cancelTask(taskId)
        val current = _tasksFlow.value[taskId] ?: return null
        val stopped = current.copy(
            status = InlineAgentStatus.STOPPED,
            activeOperationLabel = "Stopped",
            steps = current.steps.map { step ->
                if (step.status == InlineTaskStepStatus.RUNNING) {
                    step.copy(status = InlineTaskStepStatus.PAUSED, detail = "Stopped by user")
                } else {
                    step
                }
            },
            updatedAtMs = System.currentTimeMillis()
        )
        val appCtx = context?.applicationContext ?: boundAppContext
        if (context != null) {
            saveAtomicCheckpoint(context.applicationContext, stopped)
        }
        putTask(stopped)
        if (appCtx != null) {
            scope.launch {
                runCatching {
                    com.example.data.taskspine.SparkTaskSpine.cancelTask(
                        context = appCtx,
                        taskId = taskId,
                        reason = "Stopped by user"
                    )
                }
            }
        }
        onStateUpdated(stopped)
        return stopped
    }

    fun retryTask(
        context: Context,
        taskId: String,
        useRemoteAi: Boolean = true,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ) {
        val job = scope.launch {
            retryTaskBlocking(context.applicationContext, taskId, useRemoteAi = useRemoteAi, onStateUpdated = onStateUpdated)
        }
        activeJobs[taskId] = job
    }

    suspend fun retryTaskBlocking(
        context: Context,
        taskId: String,
        useRemoteAi: Boolean = false,
        onStateUpdated: (InlineAgentTaskState) -> Unit = {}
    ): InlineAgentTaskState? {
        val current = _tasksFlow.value[taskId] ?: return null
        val resetSteps = current.steps.map { step ->
            if (step.status == InlineTaskStepStatus.FAILED || step.status == InlineTaskStepStatus.PAUSED) {
                step.copy(status = InlineTaskStepStatus.PENDING, detail = "")
            } else {
                step
            }
        }
        val retrying = current.copy(
            status = InlineAgentStatus.RUNNING,
            errorMessage = null,
            activeOperationLabel = resetSteps.firstOrNull { it.status != InlineTaskStepStatus.COMPLETED }?.title ?: "Retrying",
            steps = resetSteps,
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(retrying)
        onStateUpdated(retrying)

        return continueRemainingSteps(context.applicationContext, retrying, additionalSegmentMs = 0L, onStateUpdated)
    }

    fun syncInlineResearchTask(
        conversationId: String,
        messageId: String,
        prompt: String,
        activityEvents: List<ActivityEvent>,
        isSearchingWeb: Boolean,
        isStreaming: Boolean,
        errorText: String? = null,
        workStartedAtMs: Long? = null,
        workCompletedAtMs: Long? = null
    ): InlineAgentTaskState {
        val existing = getTaskForMessage(messageId)
        val taskId = existing?.taskId ?: messageId
        val mappedSteps = if (activityEvents.isNotEmpty()) {
            activityEvents.map { ev ->
                val stepStatus = when (ev.status) {
                    ExecutionStatus.PENDING -> InlineTaskStepStatus.PENDING
                    ExecutionStatus.RUNNING -> InlineTaskStepStatus.RUNNING
                    ExecutionStatus.COMPLETED -> InlineTaskStepStatus.COMPLETED
                    ExecutionStatus.FAILED -> InlineTaskStepStatus.FAILED
                    ExecutionStatus.SKIPPED -> InlineTaskStepStatus.SKIPPED
                    ExecutionStatus.CANCELLED -> InlineTaskStepStatus.PAUSED
                }
                InlineTaskStep(
                    id = ev.eventId,
                    title = ev.operation.ifBlank { ev.toolName },
                    status = stepStatus,
                    detail = ev.metadata["provider"] ?: ev.metadata["query"].orEmpty(),
                    agentRole = BuildAgentRole.RESEARCH
                )
            }
        } else {
            listOf(
                InlineTaskStep(
                    id = "search",
                    title = if (isSearchingWeb) "Searching authoritative sources" else "Synthesizing research findings",
                    status = if (isStreaming) InlineTaskStepStatus.RUNNING else InlineTaskStepStatus.COMPLETED,
                    agentRole = BuildAgentRole.RESEARCH
                )
            )
        }

        val status = when {
            !errorText.isNullOrBlank() -> InlineAgentStatus.FAILED
            isStreaming || isSearchingWeb -> InlineAgentStatus.RUNNING
            else -> InlineAgentStatus.COMPLETED
        }
        val now = System.currentTimeMillis()
        val started = workStartedAtMs ?: existing?.startedAtMs ?: now
        val elapsed = ((workCompletedAtMs ?: now) - started).coerceAtLeast(0L)
        val activeLabel = mappedSteps.lastOrNull { it.status == InlineTaskStepStatus.RUNNING }?.title
            ?: if (status == InlineAgentStatus.COMPLETED) "Research complete" else "Searching the web"

        val state = InlineAgentTaskState(
            taskId = taskId,
            conversationId = conversationId,
            messageId = messageId,
            prompt = prompt,
            taskKind = InlineAgentTaskKind.ADAPTIVE_RESEARCH,
            status = status,
            activeOperationLabel = if (activeLabel.equals("Spark AI", ignoreCase = true)) "Searching the web" else activeLabel,
            steps = mappedSteps,
            timing = SegmentTimingState(segmentIndex = 1, elapsedInSegmentMs = elapsed, totalElapsedMs = elapsed),
            errorMessage = errorText,
            startedAtMs = started,
            updatedAtMs = now
        )
        putTask(state)
        return state
    }

    fun saveAtomicCheckpoint(context: Context, state: InlineAgentTaskState): File {
        val dir = checkpointDir(context)
        val target = File(dir, "${safeId(state.taskId)}.json")
        val tmp = File(dir, "${safeId(state.taskId)}.json.tmp")

        val payloadWithoutChecksum = JSONObject().apply {
            put("taskId", state.taskId)
            put("conversationId", state.conversationId)
            put("messageId", state.messageId)
            put("projectId", state.projectId ?: JSONObject.NULL)
            put("projectName", state.projectName ?: JSONObject.NULL)
            put("prompt", state.prompt)
            put("detectedStack", state.detectedStack.name)
            put("taskKind", state.taskKind.name)
            put("taskCategory", state.taskCategory.name)
            put("taskScope", state.taskScope.name)
            put("status", state.status.name)
            put("activeOperationLabel", state.activeOperationLabel)
            put("summaryMarkdown", state.summaryMarkdown)
            put("checkpointSaved", true)
            put("canContinueFromCheckpoint", state.canContinueFromCheckpoint)
            put("savedAtMs", System.currentTimeMillis())
            put("terminalLogsCount", state.executionResult?.terminalLogs?.size ?: 0)
            put("testPassedCount", state.executionResult?.testResults?.count { it.passed } ?: 0)
            put("testTotalCount", state.executionResult?.testResults?.size ?: 0)
            put("timing", JSONObject().apply {
                put("segmentIndex", state.timing.segmentIndex)
                put("limitMs", state.timing.limitMs)
                put("elapsedInSegmentMs", state.timing.elapsedInSegmentMs)
                put("totalElapsedMs", state.timing.totalElapsedMs)
                put("segmentsBreakdownMs", JSONArray().apply {
                    state.timing.segmentsBreakdownMs.forEach { put(it) }
                })
            })
            put("steps", JSONArray().apply {
                state.steps.forEach { step ->
                    put(JSONObject().apply {
                        put("id", step.id)
                        put("title", step.title)
                        put("status", step.status.name)
                        put("detail", step.detail)
                    })
                }
            })
        }

        val sha = CodingProjectZipManager.sha256Hex(payloadWithoutChecksum.toString())
        payloadWithoutChecksum.put("sha256Checksum", sha)
        tmp.writeText(payloadWithoutChecksum.toString(2), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
        return target
    }

    fun loadAtomicCheckpoint(context: Context, taskId: String): AtomicAgentCheckpoint? {
        val file = File(checkpointDir(context), "${safeId(taskId)}.json")
        if (!file.exists()) return null
        return runCatching {
            val raw = JSONObject(file.readText(Charsets.UTF_8))
            val storedSha = raw.optString("sha256Checksum", "")
            val cloneForHash = JSONObject(raw.toString()).apply { remove("sha256Checksum") }
            val expectedSha = CodingProjectZipManager.sha256Hex(cloneForHash.toString())
            if (storedSha.isBlank() || storedSha != expectedSha) {
                return null
            }

            val timingObj = raw.optJSONObject("timing") ?: JSONObject()
            val breakdownArr = timingObj.optJSONArray("segmentsBreakdownMs") ?: JSONArray()
            val breakdown = (0 until breakdownArr.length()).map { breakdownArr.optLong(it, 0L) }
            val timing = SegmentTimingState(
                segmentIndex = timingObj.optInt("segmentIndex", 1),
                limitMs = timingObj.optLong("limitMs", DEFAULT_SEGMENT_LIMIT_MS),
                elapsedInSegmentMs = timingObj.optLong("elapsedInSegmentMs", 0L),
                totalElapsedMs = timingObj.optLong("totalElapsedMs", 0L),
                segmentsBreakdownMs = breakdown
            )

            val stepsArr = raw.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until stepsArr.length()).mapNotNull { idx ->
                val obj = stepsArr.optJSONObject(idx) ?: return@mapNotNull null
                InlineTaskStep(
                    id = obj.optString("id"),
                    title = obj.optString("title"),
                    status = runCatching { InlineTaskStepStatus.valueOf(obj.optString("status")) }
                        .getOrDefault(InlineTaskStepStatus.PENDING),
                    detail = obj.optString("detail", "")
                )
            }

            AtomicAgentCheckpoint(
                taskId = raw.getString("taskId"),
                conversationId = raw.getString("conversationId"),
                messageId = raw.getString("messageId"),
                projectId = raw.optString("projectId").takeIf { it.isNotBlank() && it != "null" },
                projectName = raw.optString("projectName").takeIf { it.isNotBlank() && it != "null" },
                prompt = raw.optString("prompt", ""),
                detectedStack = runCatching { DetectedTechStack.valueOf(raw.optString("detectedStack")) }
                    .getOrDefault(DetectedTechStack.GENERAL),
                taskKind = runCatching { InlineAgentTaskKind.valueOf(raw.optString("taskKind")) }
                    .getOrDefault(InlineAgentTaskKind.CODING_BUILD),
                steps = steps,
                timing = timing,
                summaryMarkdown = raw.optString("summaryMarkdown", ""),
                savedAtMs = raw.optLong("savedAtMs", System.currentTimeMillis()),
                sha256Checksum = storedSha,
                taskCategory = runCatching { BuildTaskCategory.valueOf(raw.optString("taskCategory")) }
                    .getOrDefault(BuildTaskCategory.GENERAL_CONVERSATION),
                taskScope = runCatching { BuildTaskScope.valueOf(raw.optString("taskScope")) }
                    .getOrDefault(BuildTaskScope.NEW_PROJECT),
                terminalLogsCount = raw.optInt("terminalLogsCount", 0),
                testPassedCount = raw.optInt("testPassedCount", 0),
                testTotalCount = raw.optInt("testTotalCount", 0)
            )
        }.getOrNull()
    }

    fun recoverCheckpointedTasks(context: Context): List<InlineAgentTaskState> {
        val dir = checkpointDir(context)
        val recovered = mutableListOf<InlineAgentTaskState>()
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.forEach { file ->
            val taskId = file.name.removeSuffix(".json")
            val cp = loadAtomicCheckpoint(context, taskId) ?: return@forEach
            val hasRemaining = cp.steps.any { it.status != InlineTaskStepStatus.COMPLETED }
            val recoveredSteps = cp.steps.map { step ->
                if (step.status == InlineTaskStepStatus.RUNNING) {
                    step.copy(status = InlineTaskStepStatus.PAUSED, detail = "Interrupted before restart")
                } else {
                    step
                }
            }
            val state = InlineAgentTaskState(
                taskId = cp.taskId,
                conversationId = cp.conversationId,
                messageId = cp.messageId,
                prompt = cp.prompt,
                taskKind = cp.taskKind,
                status = if (hasRemaining) InlineAgentStatus.PAUSED_CHECKPOINT else InlineAgentStatus.COMPLETED,
                activeOperationLabel = if (hasRemaining) "Checkpoint saved — Ready to continue." else "Completed",
                steps = recoveredSteps,
                timing = cp.timing,
                projectId = cp.projectId,
                projectName = cp.projectName,
                detectedStack = cp.detectedStack,
                checkpointSaved = true,
                canContinueFromCheckpoint = hasRemaining,
                summaryMarkdown = cp.summaryMarkdown,
                startedAtMs = cp.savedAtMs - cp.timing.totalElapsedMs.coerceAtLeast(0L),
                updatedAtMs = cp.savedAtMs,
                taskCategory = cp.taskCategory,
                taskScope = cp.taskScope
            )
            if (cp.projectId != null) {
                conversationProjectMap[cp.conversationId] = cp.projectId
            }
            putTask(state)
            recovered += state
        }
        return recovered
    }

    fun clearForTest(context: Context) {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        conversationProjectMap.clear()
        BuildRuntimeRegistryEngine.clearApprovedRuntimesForTest()
        _tasksFlow.value = emptyMap()
        runCatching { checkpointDir(context).deleteRecursively() }
    }

    private fun buildArtifactsList(state: InlineAgentTaskState, zipFile: File?): List<BuildArtifactItem> {
        val list = mutableListOf<BuildArtifactItem>()
        if (zipFile != null && zipFile.exists()) {
            val sha = runCatching { CodingProjectZipManager.sha256Hex(zipFile.readBytes().toString(Charsets.ISO_8859_1)) }.getOrNull()
            list += BuildArtifactItem(
                kind = BuildArtifactKind.SOURCE_ZIP,
                name = zipFile.name,
                pathOrUrl = zipFile.absolutePath,
                sha256 = sha,
                sizeBytes = zipFile.length(),
                isAvailableLocally = true
            )
        }
        state.executionResult?.previewUrl?.let { url ->
            list += BuildArtifactItem(
                kind = BuildArtifactKind.LIVE_PREVIEW,
                name = "${state.projectName ?: "Web App"} Live Preview",
                pathOrUrl = url,
                isAvailableLocally = true
            )
        }
        val tests = state.executionResult?.testResults.orEmpty()
        if (tests.isNotEmpty()) {
            list += BuildArtifactItem(
                kind = BuildArtifactKind.TEST_REPORT,
                name = "Test Report (${tests.count { it.passed }}/${tests.size} passed)",
                pathOrUrl = "inline://tests/${state.taskId}",
                isAvailableLocally = true
            )
        }
        return list
    }

    private fun buildPlanSteps(intent: InlineAgentIntentResult): List<InlineTaskStep> {
        return when {
            intent.taskKind == InlineAgentTaskKind.COMPUTER_OPERATOR -> listOf(
                InlineTaskStep("analyze", "Validating domain policy & spec requirements", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("execute", "Running isolated Computer Operator browser session", agentRole = BuildAgentRole.VISUAL_QA),
                InlineTaskStep("finalize", "Capturing structure, screenshot & Time Machine trace", agentRole = BuildAgentRole.REVIEW)
            )
            intent.taskKind == InlineAgentTaskKind.DATA_ANALYSIS -> listOf(
                InlineTaskStep("analyze", "Routing model & validating dataset format", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("execute", "Cleaning data, computing stats, trends & SQL query", agentRole = BuildAgentRole.DATABASE),
                InlineTaskStep("finalize", "Generating inline chart, table & exportable CSV", agentRole = BuildAgentRole.REVIEW)
            )
            intent.taskKind == InlineAgentTaskKind.SKILL_FORGE -> listOf(
                InlineTaskStep("analyze", "Structuring skill schema, scopes & workflow", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("execute", "Validating reusable skill against test cases & policy", agentRole = BuildAgentRole.TESTING),
                InlineTaskStep("finalize", "Persisting versioned skill to Skill Forge", agentRole = BuildAgentRole.REVIEW)
            )
            intent.taskKind == InlineAgentTaskKind.EVALUATION_LAB -> listOf(
                InlineTaskStep("analyze", "Preparing deterministic benchmark & regression suite", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("execute", "Executing Spark engine benchmarks & measuring latency", agentRole = BuildAgentRole.TESTING),
                InlineTaskStep("finalize", "Recording reproducible Evaluation Lab report", agentRole = BuildAgentRole.REVIEW)
            )
            intent.taskKind == InlineAgentTaskKind.CONNECTOR_ACTION -> listOf(
                InlineTaskStep("analyze", "Validating least-privilege connector scopes & schema", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("execute", "Inspecting or importing Connector Fabric integration", agentRole = BuildAgentRole.BACKEND),
                InlineTaskStep("finalize", "Updating Connector Fabric registry & audit trail", agentRole = BuildAgentRole.REVIEW)
            )
            intent.taskKind == InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY -> listOf(
                InlineTaskStep("analyze", "Inspecting ZIP archive & Gradle/project manifests", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("implement", "Modifying ${intent.detectedStack.displayName} files", agentRole = BuildAgentRole.CODING),
                InlineTaskStep("verify", "Resolving dependencies, testing & verifying build", agentRole = BuildAgentRole.TESTING),
                InlineTaskStep("finalize", "Packaging updated project ZIP", agentRole = BuildAgentRole.REVIEW)
            )
            intent.taskKind == InlineAgentTaskKind.CODING_FOLLOW_UP -> listOf(
                InlineTaskStep("analyze", "Reading existing project files & symbols", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("implement", "Applying targeted file-level patches", agentRole = BuildAgentRole.CODING),
                InlineTaskStep("verify", "Running verification, Visual QA & tests", agentRole = BuildAgentRole.VISUAL_QA),
                InlineTaskStep("finalize", "Refreshing preview & project ZIP", agentRole = BuildAgentRole.REVIEW)
            )
            intent.detectedStack == DetectedTechStack.ANDROID -> listOf(
                InlineTaskStep("analyze", "Inspecting Android architecture & Gradle config", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("implement", "Writing Gradle & Kotlin source modules", agentRole = BuildAgentRole.CODING),
                InlineTaskStep("verify", "Resolving Gradle dependencies, checking build & tests", agentRole = BuildAgentRole.TESTING),
                InlineTaskStep("finalize", "Packaging Android project ZIP & manifests", agentRole = BuildAgentRole.REVIEW)
            )
            else -> listOf(
                InlineTaskStep("analyze", "Analyzing ${intent.detectedStack.displayName} requirements", agentRole = BuildAgentRole.PLANNER),
                InlineTaskStep("implement", "Implementing project files & dependencies", agentRole = if (intent.detectedStack.supportsLiveWebPreview) BuildAgentRole.FRONTEND else BuildAgentRole.CODING),
                InlineTaskStep("verify", "Running checks, tests & Visual QA", agentRole = BuildAgentRole.TESTING),
                InlineTaskStep("finalize", "Preparing preview & project ZIP", agentRole = BuildAgentRole.REVIEW)
            )
        }
    }

    private fun markStepRunning(state: InlineAgentTaskState, stepId: String): InlineAgentTaskState {
        val targetStep = state.steps.firstOrNull { it.id == stepId }
        val nextSteps = state.steps.map { step ->
            if (step.id == stepId) step.copy(status = InlineTaskStepStatus.RUNNING) else step
        }
        val next = state.copy(
            status = InlineAgentStatus.RUNNING,
            activeOperationLabel = targetStep?.title ?: state.activeOperationLabel,
            steps = nextSteps,
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(next)
        return next
    }

    private fun completeStep(state: InlineAgentTaskState, stepId: String, detail: String): InlineAgentTaskState {
        val nextSteps = state.steps.map { step ->
            if (step.id == stepId) step.copy(status = InlineTaskStepStatus.COMPLETED, detail = detail) else step
        }
        return state.copy(steps = nextSteps, updatedAtMs = System.currentTimeMillis())
    }

    private fun isStepPendingOrRunning(state: InlineAgentTaskState, stepId: String): Boolean {
        val step = state.steps.firstOrNull { it.id == stepId } ?: return false
        return step.status == InlineTaskStepStatus.PENDING || step.status == InlineTaskStepStatus.RUNNING
    }

    private fun advanceTimingAndCheckLimit(
        context: Context,
        state: InlineAgentTaskState,
        simulatedStepElapsedMs: Long,
        runStartMs: Long
    ): InlineAgentTaskState {
        val segElapsed = if (simulatedStepElapsedMs > 0L) {
            state.timing.elapsedInSegmentMs + simulatedStepElapsedMs
        } else {
            System.currentTimeMillis() - runStartMs
        }
        val priorTotal = state.timing.segmentsBreakdownMs.sum()
        val updatedTiming = state.timing.copy(
            elapsedInSegmentMs = segElapsed,
            totalElapsedMs = priorTotal + segElapsed
        )
        val hasRemaining = state.steps.any { it.status != InlineTaskStepStatus.COMPLETED }
        if (hasRemaining && segElapsed >= state.timing.limitMs) {
            val paused = state.copy(
                status = InlineAgentStatus.PAUSED_CHECKPOINT,
                activeOperationLabel = "Checkpoint saved — Ready to continue.",
                timing = updatedTiming,
                checkpointSaved = true,
                canContinueFromCheckpoint = true,
                updatedAtMs = System.currentTimeMillis()
            )
            saveAtomicCheckpoint(context, paused)
            return paused
        }
        return state.copy(timing = updatedTiming)
    }

    private fun failTask(
        state: InlineAgentTaskState,
        error: String,
        failedStepId: String?,
        onStateUpdated: (InlineAgentTaskState) -> Unit
    ): InlineAgentTaskState {
        val next = state.copy(
            status = InlineAgentStatus.FAILED,
            activeOperationLabel = "Execution failed",
            errorMessage = error,
            steps = state.steps.map { step ->
                if (step.id == failedStepId) step.copy(status = InlineTaskStepStatus.FAILED, detail = error) else step
            },
            updatedAtMs = System.currentTimeMillis()
        )
        putTask(next)
        onStateUpdated(next)
        return next
    }

    private fun putTask(state: InlineAgentTaskState) {
        val previous = _tasksFlow.value[state.taskId]
        _tasksFlow.value = _tasksFlow.value + (state.taskId to state)
        val appCtx = boundAppContext ?: return

        if (previous == null) {
            val spineType = when (state.taskKind) {
                InlineAgentTaskKind.ADAPTIVE_RESEARCH -> com.example.data.taskspine.SparkTaskType.WEB_RESEARCH
                InlineAgentTaskKind.DATA_ANALYSIS -> com.example.data.taskspine.SparkTaskType.DATA_ANALYSIS
                else -> com.example.data.taskspine.SparkTaskType.VIBE_CODING
            }
            com.example.data.taskspine.SparkTaskSpine.createTaskAsync(
                context = appCtx,
                taskId = state.taskId,
                conversationId = state.conversationId,
                messageId = state.messageId,
                projectId = state.projectId,
                type = spineType,
                title = state.prompt.take(160),
                idempotencyKey = "${state.conversationId}_${state.messageId}"
            )
        } else if (previous.status != state.status || previous.activeOperationLabel != state.activeOperationLabel) {
            val mappedState = when (state.status) {
                InlineAgentStatus.IDLE -> com.example.data.taskspine.SparkTaskState.QUEUED
                InlineAgentStatus.PLANNING -> com.example.data.taskspine.SparkTaskState.PLANNING
                InlineAgentStatus.RUNNING -> com.example.data.taskspine.SparkTaskState.RUNNING
                InlineAgentStatus.AWAITING_PERMISSION -> com.example.data.taskspine.SparkTaskState.AWAITING_APPROVAL
                InlineAgentStatus.PAUSED_CHECKPOINT -> com.example.data.taskspine.SparkTaskState.PAUSED
                InlineAgentStatus.COMPLETED -> com.example.data.taskspine.SparkTaskState.COMPLETED
                InlineAgentStatus.FAILED -> com.example.data.taskspine.SparkTaskState.FAILED
                InlineAgentStatus.STOPPED -> com.example.data.taskspine.SparkTaskState.CANCELLED
            }
            com.example.data.taskspine.SparkTaskSpine.transitionStateAsync(
                context = appCtx,
                taskId = state.taskId,
                newState = mappedState,
                activeStageLabel = state.activeOperationLabel.ifBlank { mappedState.label },
                actor = "inline_agent_orchestrator",
                detailMessage = state.activeOperationLabel,
                errorMessage = state.errorMessage,
                canRetry = state.status == InlineAgentStatus.FAILED || state.status == InlineAgentStatus.STOPPED || state.status == InlineAgentStatus.PAUSED_CHECKPOINT
            )
        }

        val zipPath = state.exportedZipPath
        if (!zipPath.isNullOrBlank() && mirroredSpineArtifacts.add("${state.taskId}:zip:$zipPath")) {
            com.example.data.taskspine.SparkTaskSpine.recordArtifactAsync(
                context = appCtx,
                taskId = state.taskId,
                kind = com.example.data.taskspine.SparkArtifactKind.ZIP_ARCHIVE,
                title = "${state.projectName ?: "project"}.zip",
                pathOrUrl = zipPath,
                mimeType = "application/zip"
            )
        }
        val previewHtml = state.executionResult?.previewHtml
        if (!previewHtml.isNullOrBlank() && mirroredSpineArtifacts.add("${state.taskId}:preview:${previewHtml.hashCode()}")) {
            com.example.data.taskspine.SparkTaskSpine.recordArtifactAsync(
                context = appCtx,
                taskId = state.taskId,
                kind = com.example.data.taskspine.SparkArtifactKind.PREVIEW_HTML,
                title = "${state.projectName ?: "Workspace"} Preview",
                pathOrUrl = "local-preview://workspace/${state.projectId ?: state.taskId}",
                mimeType = "text/html",
                rawBytesForHash = previewHtml.toByteArray(Charsets.UTF_8)
            )
        }
        val hostedUrl = state.executionResult?.previewUrl
        if (!hostedUrl.isNullOrBlank() && SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(hostedUrl) &&
            mirroredSpineArtifacts.add("${state.taskId}:hosted:$hostedUrl")
        ) {
            com.example.data.taskspine.SparkTaskSpine.recordArtifactAsync(
                context = appCtx,
                taskId = state.taskId,
                kind = com.example.data.taskspine.SparkArtifactKind.HOSTED_PREVIEW_URL,
                title = "${state.projectName ?: "Workspace"} Hosted Preview",
                pathOrUrl = hostedUrl,
                mimeType = "text/uri-list",
                rawBytesForHash = hostedUrl.toByteArray(Charsets.UTF_8)
            )
        }
        if (state.fileChanges.isNotEmpty()) {
            val diffSummaryKey = "${state.taskId}:diff:${state.fileChanges.hashCode()}"
            if (mirroredSpineArtifacts.add(diffSummaryKey)) {
                val combinedPatch = state.fileChanges.take(20).joinToString("\n") { ch ->
                    "=== ${ch.kind.label}: ${ch.relativePath} (+${ch.addedLines}/-${ch.removedLines}) ===\n" +
                        ch.unifiedDiffLines.take(40).joinToString("\n")
                }
                com.example.data.taskspine.SparkTaskSpine.recordArtifactAsync(
                    context = appCtx,
                    taskId = state.taskId,
                    kind = com.example.data.taskspine.SparkArtifactKind.DIFF_PATCH,
                    title = "Workspace Diff (${state.fileChanges.size} file(s))",
                    pathOrUrl = "diff://${state.projectId ?: state.taskId}/v${state.snapshotVersion}",
                    mimeType = "text/x-diff",
                    rawBytesForHash = combinedPatch.toByteArray(Charsets.UTF_8)
                )
            }
        }
        val execResult = state.executionResult
        if (execResult != null && state.status == InlineAgentStatus.COMPLETED) {
            if (execResult.terminalLogs.isNotEmpty()) {
                val logTranscript = execResult.terminalLogs.joinToString("\n") { "[${it.stream}] ${it.text}" }
                if (mirroredSpineArtifacts.add("${state.taskId}:logs:${logTranscript.hashCode()}")) {
                    com.example.data.taskspine.SparkTaskSpine.recordArtifactAsync(
                        context = appCtx,
                        taskId = state.taskId,
                        kind = com.example.data.taskspine.SparkArtifactKind.TERMINAL_LOG,
                        title = "Execution Logs (${execResult.terminalLogs.size} lines)",
                        pathOrUrl = "logs://${state.projectId ?: state.taskId}/${state.taskId}",
                        mimeType = "text/plain",
                        rawBytesForHash = logTranscript.toByteArray(Charsets.UTF_8)
                    )
                }
            }
            val tests = execResult.testResults
            val reportText = "runtime=${execResult.runtimeLabel}; passed=${execResult.passedVerification}; tests=${tests.count { it.passed }}/${tests.size}; repaired=${execResult.repairedErrors.size}"
            if (mirroredSpineArtifacts.add("${state.taskId}:verify:${reportText.hashCode()}")) {
                com.example.data.taskspine.SparkTaskSpine.recordArtifactAsync(
                    context = appCtx,
                    taskId = state.taskId,
                    kind = com.example.data.taskspine.SparkArtifactKind.VERIFICATION_REPORT,
                    title = "Verification Report (${execResult.runtimeLabel})",
                    pathOrUrl = "report://${state.projectId ?: state.taskId}/${state.taskId}",
                    mimeType = "text/plain",
                    rawBytesForHash = reportText.toByteArray(Charsets.UTF_8)
                )
            }
        }
    }

    private fun checkpointDir(context: Context): File =
        File(context.applicationContext.filesDir, CHECKPOINT_DIR).apply { mkdirs() }

    private fun safeId(id: String): String = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
}
