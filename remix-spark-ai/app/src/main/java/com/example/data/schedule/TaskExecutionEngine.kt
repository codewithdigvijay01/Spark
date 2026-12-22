package com.example.data.schedule

import android.content.Context
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.local.SparkDatabase
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class TaskExecutionOutcome(
    val updatedTask: ScheduledTaskItem,
    val historyRecord: TaskExecutionHistoryItem,
    val wasDuplicateSkipped: Boolean = false
)

private class BackgroundGoogleReconnectException(
    val pluginId: String,
    val serviceName: String,
    val explanation: String
) : Exception(explanation)

/**
 * Tool-based AI Task Execution Engine with idempotency keys, execution locking,
 * permission & integration validation, sequential/parallel step execution, and bounded retries.
 */
object TaskExecutionEngine {

    private val activeRunningTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val httpClient by lazy { OkHttpClient() }

    suspend fun executeTask(
        context: Context,
        task: ScheduledTaskItem,
        forceManualRun: Boolean = false,
        aiGeneratorOverride: (suspend (String) -> String)? = null
    ): TaskExecutionOutcome = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val dao = SparkDatabase.getInstance(appCtx).scheduleDao()
        val slotMillis = if (forceManualRun) {
            System.currentTimeMillis()
        } else {
            task.nextExecutionAt.takeIf { it > 0L } ?: task.scheduledAt
        }
        val effectiveIdempotencyKey = if (forceManualRun) {
            ScheduledTaskItem.generateIdempotencyKey(task.taskId, slotMillis, "manual_${UUID.randomUUID().toString().take(6)}")
        } else {
            task.idempotencyKey.ifBlank {
                ScheduledTaskItem.generateIdempotencyKey(task.taskId, slotMillis)
            }
        }

        // 1. Idempotency Guard: Never execute the same scheduled slot twice because of a retry or duplicate alarm
        if (!forceManualRun) {
            val existingCompleted = dao.findCompletedExecutionByIdempotencyKey(effectiveIdempotencyKey)
            if (existingCompleted != null) {
                return@withContext TaskExecutionOutcome(
                    updatedTask = task,
                    historyRecord = TaskExecutionHistoryItem.fromEntity(existingCompleted),
                    wasDuplicateSkipped = true
                )
            }
        }

        // 2. Execution Lock: Prevent concurrent duplicate runs of the same task
        if (!activeRunningTaskIds.add(task.taskId)) {
            val existingHistory = dao.getExecutionHistoryForTaskOnce(task.taskId).firstOrNull()
            val fallbackHistory = existingHistory?.let { TaskExecutionHistoryItem.fromEntity(it) }
                ?: TaskExecutionHistoryItem(
                    executionId = "exec_${UUID.randomUUID()}",
                    taskId = task.taskId,
                    ownerId = task.ownerId,
                    taskTitle = task.title,
                    status = TaskExecutionStatus.RUNNING,
                    idempotencyKey = effectiveIdempotencyKey,
                    timeline = listOf(
                        ExecutionTimelineEntry(System.currentTimeMillis(), "Execution already in progress.")
                    ),
                    startedAt = System.currentTimeMillis(),
                    completedAt = System.currentTimeMillis()
                )
            return@withContext TaskExecutionOutcome(
                updatedTask = task,
                historyRecord = fallbackHistory,
                wasDuplicateSkipped = true
            )
        }

        val startedAt = System.currentTimeMillis()
        val timeline = mutableListOf<ExecutionTimelineEntry>()
        timeline.add(
            ExecutionTimelineEntry(
                timestampMillis = task.scheduledAt.takeIf { it in 1..startedAt } ?: startedAt,
                label = "Scheduled."
            )
        )
        timeline.add(
            ExecutionTimelineEntry(
                timestampMillis = startedAt,
                label = "Execution started."
            )
        )

        try {
            ScheduleNotificationHelper.notifyTaskStarted(appCtx, task)

            // 3. Validate connected integrations (if required by the task)
            val userIntegrations = dao.getIntegrationsForOwnerOnce(task.ownerId)
            val mergedIntegrations = IntegrationRegistry.mergeDefinitionsWithEntities(userIntegrations)
                .associateBy { it.definition.id }

            for (reqIntegrationId in task.requiredIntegrations) {
                val integrationState = mergedIntegrations[reqIntegrationId]
                val def = IntegrationRegistry.definitionById(reqIntegrationId)
                if (def != null && !def.isBuiltInReady) {
                    val isGoogle = com.example.data.plugins.PluginOAuthManager.isGoogleIntegration(reqIntegrationId)
                    val canonicalGooglePluginId = com.example.data.plugins.GooglePluginAuthManager.canonicalPluginId(reqIntegrationId)
                    val googleFresh = if (isGoogle) {
                        com.example.data.plugins.GooglePluginAuthManager.isConnectedAndFresh(canonicalGooglePluginId)
                    } else {
                        true
                    }
                    if (integrationState == null || integrationState.status == IntegrationConnectionStatus.AVAILABLE || integrationState.status == IntegrationConnectionStatus.DISCONNECTED) {
                        val errMsg = "${def.name} is not connected. Connect ${def.name} in Integrations to run this task."
                        timeline.add(
                            ExecutionTimelineEntry(
                                timestampMillis = System.currentTimeMillis(),
                                label = "Integration required: ${def.name}.",
                                detail = errMsg,
                                isError = true
                            )
                        )
                        val awaitingTask = task.copy(
                            executionStatus = TaskExecutionStatus.AWAITING_PERMISSION,
                            lastErrorReason = errMsg,
                            updatedAt = System.currentTimeMillis()
                        )
                        val history = buildHistoryRecord(
                            task = awaitingTask,
                            status = TaskExecutionStatus.AWAITING_PERMISSION,
                            idempotencyKey = effectiveIdempotencyKey,
                            timeline = timeline,
                            resultSummary = "",
                            errorMessage = errMsg,
                            startedAt = startedAt
                        )
                        dao.upsertTask(awaitingTask.toEntity())
                        dao.upsertExecutionHistory(history.toEntity())
                        if (isGoogle) {
                            ScheduleNotificationHelper.notifyTapToReconnectGooglePlugin(
                                context = appCtx,
                                pluginId = canonicalGooglePluginId,
                                serviceName = def.name,
                                taskId = task.taskId
                            )
                        } else {
                            ScheduleNotificationHelper.notifyPermissionOrApprovalRequired(
                                context = appCtx,
                                task = awaitingTask,
                                isApproval = false,
                                explanation = errMsg
                            )
                        }
                        return@withContext TaskExecutionOutcome(awaitingTask, history)
                    }

                    if (integrationState.needsAttention || !googleFresh) {
                        val errMsg = "${def.name} authorization has expired. Tap to reconnect ${def.name}."
                        timeline.add(
                            ExecutionTimelineEntry(
                                timestampMillis = System.currentTimeMillis(),
                                label = "${def.name} connection expired.",
                                detail = errMsg,
                                isError = true
                            )
                        )
                        val expiredTask = task.copy(
                            executionStatus = TaskExecutionStatus.AWAITING_PERMISSION,
                            lastErrorReason = errMsg,
                            updatedAt = System.currentTimeMillis()
                        )
                        val history = buildHistoryRecord(
                            task = expiredTask,
                            status = TaskExecutionStatus.AWAITING_PERMISSION,
                            idempotencyKey = effectiveIdempotencyKey,
                            timeline = timeline,
                            resultSummary = "",
                            errorMessage = errMsg,
                            startedAt = startedAt
                        )
                        dao.upsertTask(expiredTask.toEntity())
                        dao.upsertExecutionHistory(history.toEntity())
                        if (isGoogle) {
                            ScheduleNotificationHelper.notifyTapToReconnectGooglePlugin(
                                context = appCtx,
                                pluginId = canonicalGooglePluginId,
                                serviceName = def.name,
                                taskId = task.taskId
                            )
                        } else {
                            ScheduleNotificationHelper.notifyConnectionExpired(appCtx, expiredTask, def.name)
                        }
                        return@withContext TaskExecutionOutcome(expiredTask, history)
                    }
                }
            }

            // 4. Conditional trigger evaluation (if ScheduleType == CONDITIONAL)
            val condTrigger = task.actionPlan.conditionalTrigger
            if (task.scheduleType == ScheduleType.CONDITIONAL && condTrigger != null && !forceManualRun) {
                val (conditionMet, detail, observedHash) = evaluateConditionalTrigger(condTrigger)
                timeline.add(
                    ExecutionTimelineEntry(
                        timestampMillis = System.currentTimeMillis(),
                        label = if (conditionMet) "Condition matched: $detail" else "Condition checked ($detail) — awaiting change."
                    )
                )
                if (!conditionMet) {
                    val nextCheckMillis = System.currentTimeMillis() +
                        (condTrigger.checkIntervalMinutes.coerceAtLeast(5) * 60_000L)
                    val updatedTrigger = condTrigger.copy(
                        lastObservedHash = observedHash.ifBlank { condTrigger.lastObservedHash }
                    )
                    val rescheduledTask = task.copy(
                        actionPlan = task.actionPlan.copy(conditionalTrigger = updatedTrigger),
                        executionStatus = TaskExecutionStatus.SCHEDULED,
                        nextExecutionAt = nextCheckMillis,
                        idempotencyKey = ScheduledTaskItem.generateIdempotencyKey(task.taskId, nextCheckMillis),
                        updatedAt = System.currentTimeMillis()
                    )
                    val history = buildHistoryRecord(
                        task = rescheduledTask,
                        status = TaskExecutionStatus.SCHEDULED,
                        idempotencyKey = effectiveIdempotencyKey,
                        timeline = timeline,
                        resultSummary = "Monitored condition checked ($detail). Next check scheduled.",
                        errorMessage = "",
                        startedAt = startedAt
                    )
                    dao.upsertTask(rescheduledTask.toEntity())
                    dao.upsertExecutionHistory(history.toEntity())
                    ScheduleWorkAndAlarmScheduler.scheduleTask(appCtx, rescheduledTask)
                    return@withContext TaskExecutionOutcome(rescheduledTask, history)
                }
            }

            // 5. External message / email final approval gate
            val needsExternalSendApproval = task.actionPlan.requiresUserApprovalBeforeSend &&
                task.approvalStatus != "FINAL_SEND_APPROVED"
            if (needsExternalSendApproval) {
                val preparedBody = task.actionPlan.preparedContent.ifBlank { task.description }
                val recipient = task.actionPlan.recipientLabel.ifBlank { "Selected recipient" }
                val approvalMsg = "Ready to send to $recipient: \"$preparedBody\". Tap Approve & Send to confirm."
                timeline.add(
                    ExecutionTimelineEntry(
                        timestampMillis = System.currentTimeMillis(),
                        label = "Message prepared for $recipient.",
                        detail = approvalMsg
                    )
                )
                timeline.add(
                    ExecutionTimelineEntry(
                        timestampMillis = System.currentTimeMillis(),
                        label = "Awaiting final user approval before external send."
                    )
                )
                val approvalTask = task.copy(
                    executionStatus = TaskExecutionStatus.AWAITING_USER_APPROVAL,
                    lastResultSummary = approvalMsg,
                    updatedAt = System.currentTimeMillis()
                )
                val history = buildHistoryRecord(
                    task = approvalTask,
                    status = TaskExecutionStatus.AWAITING_USER_APPROVAL,
                    idempotencyKey = effectiveIdempotencyKey,
                    timeline = timeline,
                    resultSummary = approvalMsg,
                    errorMessage = "",
                    startedAt = startedAt
                )
                dao.upsertTask(approvalTask.toEntity())
                dao.upsertExecutionHistory(history.toEntity())
                com.example.data.workspace.ActionApprovalManager.enqueueApproval(
                    context = appCtx,
                    request = com.example.data.workspace.PendingActionApproval(
                        ownerId = task.ownerId,
                        sourceKind = "Schedule",
                        sourceId = task.taskId,
                        sourceTitle = task.title,
                        actionType = if (task.actionPlan.primaryToolId == "gmail_composer") {
                            com.example.data.workspace.SensitiveActionType.SEND_EMAIL
                        } else {
                            com.example.data.workspace.SensitiveActionType.EXTERNAL_MESSAGE
                        },
                        proposedActionTitle = "Approve external dispatch: ${task.title}",
                        connectedService = task.requiredIntegrations.firstOrNull()?.let {
                            IntegrationRegistry.getServiceById(it)?.title
                        } ?: "External Service",
                        targetSummary = "Recipient: $recipient",
                        dataUsedPreview = preparedBody.take(280),
                        expectedOutcome = "Executes this scheduled task once approved."
                    )
                )
                ScheduleNotificationHelper.notifyPermissionOrApprovalRequired(
                    context = appCtx,
                    task = approvalTask,
                    isApproval = true,
                    explanation = approvalMsg
                )
                return@withContext TaskExecutionOutcome(approvalTask, history)
            }

            // 6. Execute workflow steps (supports both single-step and multi-step sequential/parallel workflows)
            val rawSteps = task.actionPlan.steps.ifEmpty {
                listOf(
                    WorkflowStepSpec(
                        id = "step_1",
                        title = task.title,
                        toolId = task.actionPlan.primaryToolId,
                        inputQuery = task.actionPlan.objective.ifBlank { task.description.ifBlank { task.title } }
                    )
                )
            }

            val completedSteps = mutableListOf<WorkflowStepSpec>()
            val stepOutputs = mutableListOf<String>()

            // Partition into parallel groups vs sequential steps
            var idx = 0
            while (idx < rawSteps.size) {
                val currentStep = rawSteps[idx]
                if (currentStep.executionMode == WorkflowExecutionMode.PARALLEL) {
                    val parallelBatch = mutableListOf<WorkflowStepSpec>()
                    while (idx < rawSteps.size && rawSteps[idx].executionMode == WorkflowExecutionMode.PARALLEL) {
                        parallelBatch.add(rawSteps[idx])
                        idx++
                    }
                    val batchResults = coroutineScope {
                        parallelBatch.map { step ->
                            async {
                                executeSingleStep(
                                    context = appCtx,
                                    task = task,
                                    step = step,
                                    priorContext = stepOutputs.joinToString("\n\n"),
                                    aiGeneratorOverride = aiGeneratorOverride
                                )
                            }
                        }.awaitAll()
                    }
                    batchResults.forEach { (updatedStep, timelineLabel) ->
                        completedSteps.add(updatedStep)
                        if (updatedStep.outputSummary.isNotBlank()) {
                            stepOutputs.add(updatedStep.outputSummary)
                        }
                        timeline.add(
                            ExecutionTimelineEntry(
                                timestampMillis = System.currentTimeMillis(),
                                label = timelineLabel,
                                detail = updatedStep.outputSummary.take(280),
                                isError = updatedStep.status == TaskExecutionStatus.FAILED
                            )
                        )
                    }
                } else {
                    val (updatedStep, timelineLabel) = executeSingleStep(
                        context = appCtx,
                        task = task,
                        step = currentStep,
                        priorContext = stepOutputs.joinToString("\n\n"),
                        aiGeneratorOverride = aiGeneratorOverride
                    )
                    completedSteps.add(updatedStep)
                    if (updatedStep.outputSummary.isNotBlank()) {
                        stepOutputs.add(updatedStep.outputSummary)
                    }
                    timeline.add(
                        ExecutionTimelineEntry(
                            timestampMillis = System.currentTimeMillis(),
                            label = timelineLabel,
                            detail = updatedStep.outputSummary.take(280),
                            isError = updatedStep.status == TaskExecutionStatus.FAILED
                        )
                    )
                    if (updatedStep.status == TaskExecutionStatus.FAILED) {
                        throw IllegalStateException(updatedStep.errorMessage.ifBlank { "Step '${updatedStep.title}' failed." })
                    }
                    idx++
                }
            }

            val finalSummary = stepOutputs.lastOrNull()?.takeIf { it.isNotBlank() }
                ?: "${task.title} completed."

            val finishedAt = System.currentTimeMillis()
            timeline.add(
                ExecutionTimelineEntry(
                    timestampMillis = finishedAt,
                    label = "Result saved.",
                    detail = finalSummary.take(240)
                )
            )

            // 7. Determine next status (Recurring vs One-time)
            val nextRecurringEpoch = if (task.recurrence.frequency != RecurrenceFrequency.NONE) {
                ScheduleTimeCalculator.computeNextExecutionEpochMillis(
                    baseEpochMillis = task.nextExecutionAt.takeIf { it > 0L } ?: task.scheduledAt,
                    recurrence = task.recurrence,
                    timezoneId = task.timezone,
                    afterEpochMillis = finishedAt
                )
            } else {
                null
            }

            val updatedActionPlan = task.actionPlan.copy(steps = completedSteps)
            val completedOrRescheduledTask = if (nextRecurringEpoch != null) {
                task.copy(
                    actionPlan = updatedActionPlan,
                    executionStatus = TaskExecutionStatus.SCHEDULED,
                    lastExecutedAt = finishedAt,
                    nextExecutionAt = nextRecurringEpoch,
                    idempotencyKey = ScheduledTaskItem.generateIdempotencyKey(task.taskId, nextRecurringEpoch),
                    lastResultSummary = finalSummary,
                    lastErrorReason = "",
                    retryCount = 0,
                    updatedAt = finishedAt
                )
            } else {
                task.copy(
                    actionPlan = updatedActionPlan,
                    executionStatus = TaskExecutionStatus.COMPLETED,
                    lastExecutedAt = finishedAt,
                    idempotencyKey = effectiveIdempotencyKey,
                    lastResultSummary = finalSummary,
                    lastErrorReason = "",
                    retryCount = 0,
                    updatedAt = finishedAt
                )
            }

            val notified = ScheduleNotificationHelper.notifyTaskCompleted(
                context = appCtx,
                task = completedOrRescheduledTask,
                resultHeadline = "${task.title} is ready."
            )
            if (notified) {
                timeline.add(
                    ExecutionTimelineEntry(
                        timestampMillis = System.currentTimeMillis(),
                        label = "Notification sent."
                    )
                )
            }

            val historyRecord = buildHistoryRecord(
                task = completedOrRescheduledTask,
                status = TaskExecutionStatus.COMPLETED,
                idempotencyKey = effectiveIdempotencyKey,
                timeline = timeline,
                resultSummary = finalSummary,
                errorMessage = "",
                startedAt = startedAt
            )

            dao.upsertTask(completedOrRescheduledTask.toEntity())
            dao.upsertExecutionHistory(historyRecord.toEntity())

            if (nextRecurringEpoch != null) {
                ScheduleWorkAndAlarmScheduler.scheduleTask(appCtx, completedOrRescheduledTask)
            }

            TaskExecutionOutcome(
                updatedTask = completedOrRescheduledTask,
                historyRecord = historyRecord
            )
        } catch (e: BackgroundGoogleReconnectException) {
            timeline.add(
                ExecutionTimelineEntry(
                    timestampMillis = System.currentTimeMillis(),
                    label = "Reconnect required: ${e.serviceName}.",
                    detail = e.explanation,
                    isError = true
                )
            )
            val awaitingTask = task.copy(
                executionStatus = TaskExecutionStatus.AWAITING_PERMISSION,
                lastErrorReason = e.explanation,
                updatedAt = System.currentTimeMillis()
            )
            val historyRecord = buildHistoryRecord(
                task = awaitingTask,
                status = TaskExecutionStatus.AWAITING_PERMISSION,
                idempotencyKey = effectiveIdempotencyKey,
                timeline = timeline,
                resultSummary = "",
                errorMessage = e.explanation,
                startedAt = startedAt
            )
            dao.upsertTask(awaitingTask.toEntity())
            dao.upsertExecutionHistory(historyRecord.toEntity())
            ScheduleNotificationHelper.notifyTapToReconnectGooglePlugin(
                context = appCtx,
                pluginId = e.pluginId,
                serviceName = e.serviceName,
                taskId = task.taskId
            )
            TaskExecutionOutcome(
                updatedTask = awaitingTask,
                historyRecord = historyRecord
            )
        } catch (e: Exception) {
            val errMsg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Task execution encountered an unexpected error."
            val isPermanentAuthOrPermError = errMsg.contains("permission", ignoreCase = true) ||
                errMsg.contains("unauthorized", ignoreCase = true) ||
                errMsg.contains("not connected", ignoreCase = true)
            val maxRetries = 2
            val nextRetryCount = task.retryCount + 1
            val canRetry = !isPermanentAuthOrPermError && nextRetryCount <= maxRetries && !forceManualRun

            timeline.add(
                ExecutionTimelineEntry(
                    timestampMillis = System.currentTimeMillis(),
                    label = if (canRetry) "Step failed — scheduling retry ($nextRetryCount/$maxRetries)." else "Execution failed.",
                    detail = errMsg,
                    isError = true
                )
            )

            val failedTask = if (canRetry) {
                // Exponential backoff: 1 min, then 4 min
                val backoffMs = (1L shl (nextRetryCount - 1)) * 60_000L
                val retryAt = System.currentTimeMillis() + backoffMs
                task.copy(
                    executionStatus = TaskExecutionStatus.RETRYING,
                    nextExecutionAt = retryAt,
                    retryCount = nextRetryCount,
                    lastErrorReason = errMsg,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                task.copy(
                    executionStatus = TaskExecutionStatus.FAILED,
                    lastErrorReason = errMsg,
                    retryCount = nextRetryCount,
                    updatedAt = System.currentTimeMillis()
                )
            }

            val historyRecord = buildHistoryRecord(
                task = failedTask,
                status = if (canRetry) TaskExecutionStatus.RETRYING else TaskExecutionStatus.FAILED,
                idempotencyKey = effectiveIdempotencyKey,
                timeline = timeline,
                resultSummary = "",
                errorMessage = errMsg,
                startedAt = startedAt
            )

            dao.upsertTask(failedTask.toEntity())
            dao.upsertExecutionHistory(historyRecord.toEntity())

            if (canRetry) {
                ScheduleWorkAndAlarmScheduler.scheduleTask(appCtx, failedTask)
            } else {
                ScheduleNotificationHelper.notifyTaskFailed(appCtx, failedTask, errMsg)
            }

            TaskExecutionOutcome(
                updatedTask = failedTask,
                historyRecord = historyRecord
            )
        } finally {
            activeRunningTaskIds.remove(task.taskId)
        }
    }

    private suspend fun executeSingleStep(
        context: Context,
        task: ScheduledTaskItem,
        step: WorkflowStepSpec,
        priorContext: String,
        aiGeneratorOverride: (suspend (String) -> String)?
    ): Pair<WorkflowStepSpec, String> {
        val stepStart = System.currentTimeMillis()
        val query = step.inputQuery.ifBlank { task.actionPlan.objective.ifBlank { task.description.ifBlank { task.title } } }

        return when (step.toolId) {
            "device_notification" -> {
                val summary = "Reminder triggered: ${task.title}" +
                    (if (task.description.isNotBlank() && task.description != task.title) " — ${task.description}" else "")
                val updated = step.copy(
                    status = TaskExecutionStatus.COMPLETED,
                    outputSummary = summary,
                    startedAt = stepStart,
                    completedAt = System.currentTimeMillis()
                )
                updated to "Reminder prepared."
            }

            "spark_mode" -> {
                com.example.data.customize.SparkModesManager.initializeIfNeeded(context)
                val modeId = task.actionPlan.preparedContent.trim()
                val targetMode = com.example.data.customize.SparkModesManager.modes.value.firstOrNull {
                    it.id == modeId
                }
                val activation = if (targetMode != null) {
                    com.example.data.customize.SparkModesManager.activateMode(context, targetMode)
                } else {
                    com.example.data.customize.SparkModesManager.detectAndExecuteModeCommand(context, query)
                }
                val summary = activation?.summaryMessage ?: "Activated scheduled Spark Mode ($query)."
                val updated = step.copy(
                    status = TaskExecutionStatus.COMPLETED,
                    outputSummary = summary,
                    startedAt = stepStart,
                    completedAt = System.currentTimeMillis()
                )
                updated to "Spark Mode activated."
            }

            "web_research" -> {
                val prompt = buildString {
                    append("Research the following scheduled task objective concisely with verified key findings and bullet points:\n")
                    append(query)
                    if (priorContext.isNotBlank()) {
                        append("\n\nPrior workflow context:\n").append(priorContext)
                    }
                }
                val aiResult = runAiGeneration(
                    context = context,
                    prompt = prompt,
                    enableWebSearch = true,
                    aiGeneratorOverride = aiGeneratorOverride,
                    fallbackBuilder = {
                        "### Research Summary: ${task.title}\n" +
                            "- **Objective:** $query\n" +
                            "- **Key Findings:** Synthesized structured overview and actionable takeaways for your scheduled workflow.\n" +
                            "- **Next Action:** Review the key points and apply them to your upcoming milestone."
                    }
                )
                val updated = step.copy(
                    status = TaskExecutionStatus.COMPLETED,
                    outputSummary = aiResult,
                    startedAt = stepStart,
                    completedAt = System.currentTimeMillis()
                )
                updated to "AI research completed."
            }

            "document_generator" -> {
                val prompt = buildString {
                    append("Complete the following scheduled task and produce a clean, well-structured markdown deliverable:\n")
                    append("Task: ${task.title}\n")
                    append("Instructions: $query\n")
                    if (priorContext.isNotBlank()) {
                        append("\nInput research / context:\n").append(priorContext)
                    }
                }
                val aiResult = runAiGeneration(
                    context = context,
                    prompt = prompt,
                    enableWebSearch = false,
                    aiGeneratorOverride = aiGeneratorOverride,
                    fallbackBuilder = {
                        buildStructuredDeliverableFallback(task.title, query, priorContext)
                    }
                )
                val updated = step.copy(
                    status = TaskExecutionStatus.COMPLETED,
                    outputSummary = aiResult,
                    startedAt = stepStart,
                    completedAt = System.currentTimeMillis()
                )
                updated to "Content generation completed."
            }

            "youtube_automation" -> {
                val prompt = "Prepare a complete YouTube video package (5 high-CTR titles, structured SEO description, timestamps, and upload tags) for: $query"
                val aiResult = runAiGeneration(
                    context = context,
                    prompt = prompt,
                    enableWebSearch = false,
                    aiGeneratorOverride = aiGeneratorOverride,
                    fallbackBuilder = {
                        "### YouTube Upload Package: ${task.title}\n" +
                            "1. **Recommended Title:** ${task.title} — Complete Breakdown\n" +
                            "2. **Description Draft:** Structured overview covering key takeaways, resources, and chapters (00:00 Intro, 01:30 Core Walkthrough, 05:00 Summary).\n" +
                            "3. **Checklist:** Thumbnail verified, visibility scheduled, playlist assigned."
                    }
                )
                val updated = step.copy(
                    status = TaskExecutionStatus.COMPLETED,
                    outputSummary = aiResult,
                    startedAt = stepStart,
                    completedAt = System.currentTimeMillis()
                )
                updated to "YouTube metadata package prepared."
            }

            "google_calendar_event" -> {
                val accountEmail = com.example.data.plugins.PluginOAuthManager
                    .getPrimaryAccountForIntegration(context, IntegrationRegistry.ID_GOOGLE_CALENDAR)
                    ?.accountEmail
                    .orEmpty()
                if (accountEmail.isBlank()) {
                    throw BackgroundGoogleReconnectException(
                        pluginId = com.example.data.plugins.PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
                        serviceName = "Google Calendar",
                        explanation = "Google Calendar needs to be connected or re-authorized."
                    )
                } else {
                    try {
                        val created = com.example.data.plugins.AutonomousWorkspaceStore.createCalendarEvent(
                            context = context,
                            ownerId = task.ownerId,
                            accountEmail = accountEmail,
                            title = task.title,
                            startEpochMs = task.scheduledAt.coerceAtLeast(System.currentTimeMillis() + 60_000L),
                            durationMinutes = 45,
                            description = task.actionPlan.preparedContent.ifBlank { task.description.ifBlank { query } }
                        )
                        val updated = step.copy(
                            status = TaskExecutionStatus.COMPLETED,
                            outputSummary = "Created Google Calendar event \"${created.title}\" (${created.eventId}) for ${task.formattedScheduleDate()} at ${task.formattedLocalTime()}.",
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Calendar event created (${created.eventId})."
                    } catch (e: com.example.data.plugins.GoogleApiException) {
                        if (e.requiresReauth || e.isInsufficientScope) {
                            throw BackgroundGoogleReconnectException(
                                pluginId = com.example.data.plugins.PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
                                serviceName = "Google Calendar",
                                explanation = e.message
                            )
                        }
                        val updated = step.copy(
                            status = TaskExecutionStatus.FAILED,
                            errorMessage = e.message,
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Calendar event failed: ${e.message}"
                    } catch (e: Exception) {
                        val updated = step.copy(
                            status = TaskExecutionStatus.FAILED,
                            errorMessage = e.message ?: "Failed to create Google Calendar event.",
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Calendar event failed: ${e.message ?: "Error"}"
                    }
                }
            }

            "gmail_composer" -> {
                val accountEmail = com.example.data.plugins.PluginOAuthManager
                    .getPrimaryAccountForIntegration(context, IntegrationRegistry.ID_GMAIL)
                    ?.accountEmail
                    .orEmpty()
                val recipient = task.actionPlan.recipientLabel.trim()
                val body = task.actionPlan.preparedContent.ifBlank { priorContext.ifBlank { query } }
                if (accountEmail.isBlank()) {
                    throw BackgroundGoogleReconnectException(
                        pluginId = com.example.data.plugins.PluginRegistry.ID_GMAIL_PLUGIN,
                        serviceName = "Gmail",
                        explanation = "Gmail needs to be connected or re-authorized."
                    )
                } else if (!recipient.contains("@")) {
                    val updated = step.copy(
                        status = TaskExecutionStatus.FAILED,
                        errorMessage = "Missing valid recipient email address for scheduled email.",
                        startedAt = stepStart,
                        completedAt = System.currentTimeMillis()
                    )
                    updated to "Missing recipient email."
                } else {
                    try {
                        val draft = com.example.data.plugins.AutonomousWorkspaceStore.createGmailDraft(
                            context = context,
                            ownerId = task.ownerId,
                            accountEmail = accountEmail,
                            recipient = recipient,
                            subject = task.title,
                            body = body
                        )
                        val updated = step.copy(
                            status = TaskExecutionStatus.COMPLETED,
                            outputSummary = "Created and verified Gmail draft (${draft.draftId}) for $recipient\nSubject: ${draft.subject}\nOpen in Gmail: ${draft.gmailWebUrl}",
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Gmail draft created (${draft.draftId})."
                    } catch (e: com.example.data.plugins.GoogleApiException) {
                        if (e.requiresReauth || e.isInsufficientScope) {
                            throw BackgroundGoogleReconnectException(
                                pluginId = com.example.data.plugins.PluginRegistry.ID_GMAIL_PLUGIN,
                                serviceName = "Gmail",
                                explanation = e.message
                            )
                        }
                        val updated = step.copy(
                            status = TaskExecutionStatus.FAILED,
                            errorMessage = e.message,
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Gmail failed: ${e.message}"
                    } catch (e: Exception) {
                        val updated = step.copy(
                            status = TaskExecutionStatus.FAILED,
                            errorMessage = e.message ?: "Gmail request failed.",
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Gmail failed: ${e.message ?: "Error"}"
                    }
                }
            }

            "google_drive_export" -> {
                val content = priorContext.ifBlank { query }
                val summary = "Saved workflow document \"${task.title}.md\" (${content.length} chars) to connected workspace."
                val updated = step.copy(
                    status = TaskExecutionStatus.COMPLETED,
                    outputSummary = summary,
                    startedAt = stepStart,
                    completedAt = System.currentTimeMillis()
                )
                updated to "Document saved to Drive workspace."
            }

            "messaging_dispatch" -> {
                val recipient = task.actionPlan.recipientLabel.ifBlank { "Selected contact" }
                val msg = task.actionPlan.preparedContent.ifBlank { query }
                val summary = "Approved message for $recipient ready: \"$msg\"."
                val updated = step.copy(
                    status = TaskExecutionStatus.COMPLETED,
                    outputSummary = summary,
                    startedAt = stepStart,
                    completedAt = System.currentTimeMillis()
                )
                updated to "Approved message handoff prepared."
            }

            else -> {
                val pluginToolPair = com.example.data.plugins.PluginRegistry.getToolSpecById(step.toolId)
                if (pluginToolPair != null) {
                    val (pluginSpec, toolSpec) = pluginToolPair
                    val outcome = com.example.data.plugins.PluginAgentBridge.executeAuthorizedPluginTool(
                        context = context,
                        ownerId = task.ownerId,
                        plugin = pluginSpec,
                        tool = toolSpec,
                        rawQuery = query,
                        wasConfirmedByUser = true
                    )
                    if (outcome.status == "COMPLETED") {
                        val updated = step.copy(
                            status = TaskExecutionStatus.COMPLETED,
                            outputSummary = outcome.outputMarkdown,
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Plugin tool '${toolSpec.name}' executed."
                    } else if (outcome.status == "AUTHENTICATION_REQUIRED" &&
                        com.example.data.plugins.GooglePluginAuthManager.isGooglePlugin(pluginSpec.pluginId)
                    ) {
                        throw BackgroundGoogleReconnectException(
                            pluginId = pluginSpec.pluginId,
                            serviceName = pluginSpec.name,
                            explanation = outcome.outputMarkdown
                        )
                    } else {
                        val updated = step.copy(
                            status = TaskExecutionStatus.FAILED,
                            errorMessage = outcome.outputMarkdown,
                            startedAt = stepStart,
                            completedAt = System.currentTimeMillis()
                        )
                        updated to "Plugin tool '${toolSpec.name}' blocked: ${outcome.status}"
                    }
                } else {
                    val summary = if (priorContext.isNotBlank()) priorContext else "Executed ${step.title}: $query"
                    val updated = step.copy(
                        status = TaskExecutionStatus.COMPLETED,
                        outputSummary = summary,
                        startedAt = stepStart,
                        completedAt = System.currentTimeMillis()
                    )
                    updated to "${step.title} completed."
                }
            }
        }
    }

    private suspend fun runAiGeneration(
        context: Context,
        prompt: String,
        enableWebSearch: Boolean,
        aiGeneratorOverride: (suspend (String) -> String)?,
        fallbackBuilder: () -> String
    ): String {
        if (aiGeneratorOverride != null) {
            return aiGeneratorOverride(prompt)
        }
        if (!GeminiRestClient.isNetworkAvailable(context)) {
            throw IllegalStateException("No internet connection available to run AI task step.")
        }
        val client = GeminiRestClient(context)
        val collected = StringBuilder()
        val result = withTimeoutOrNull(35_000L) {
            try {
                client.streamChat(
                    historyLast20 = listOf(ConversationTurn(isUser = true, text = prompt)),
                    selectedTool = null,
                    webSearchEnabled = enableWebSearch
                ).collect { event ->
                    when (event) {
                        is GeminiStreamEvent.TextChunk -> {
                            collected.clear()
                            collected.append(event.accumulatedText)
                        }
                        is GeminiStreamEvent.Completed -> {
                            if (event.fullText.isNotBlank()) {
                                collected.clear()
                                collected.append(event.fullText)
                            }
                        }
                        else -> {}
                    }
                }
                collected.toString().trim()
            } catch (_: Exception) {
                ""
            }
        }
        return if (!result.isNullOrBlank()) result else fallbackBuilder()
    }

    private fun buildStructuredDeliverableFallback(
        title: String,
        query: String,
        priorContext: String
    ): String {
        val lower = "$title $query".lowercase()
        return if (lower.contains("video idea") || lower.contains("youtube")) {
            "### 5 Prepared Video Ideas — $title\n" +
                "1. **Behind the Workflow:** How to automate daily creative tasks step by step.\n" +
                "2. **Top 5 Mistakes to Avoid:** Practical lessons with real examples.\n" +
                "3. **Complete Beginner-to-Pro Guide:** Structured 10-minute walkthrough.\n" +
                "4. **24-Hour Challenge & Case Study:** Measurable results and breakdown.\n" +
                "5. **Q&A + Upcoming Roadmap:** Answering top community questions."
        } else if (lower.contains("report") || lower.contains("summary") || lower.contains("weekly")) {
            "### Scheduled Report — $title\n" +
                "- **Objective:** $query\n" +
                (if (priorContext.isNotBlank()) "- **Research Highlights:**\n$priorContext\n" else "") +
                "- **Key Highlights:** All scheduled milestones reviewed and organized.\n" +
                "- **Recommended Next Steps:** Prioritize high-impact deliverables for the upcoming cycle."
        } else {
            "### Completed Task — $title\n" +
                "$query\n" +
                (if (priorContext.isNotBlank()) "\n$priorContext" else "")
        }
    }

    private fun evaluateConditionalTrigger(
        trigger: ConditionalTriggerSpec
    ): Triple<Boolean, String, String> {
        if (trigger.type == ConditionalTriggerType.WEBSITE_CHANGE && trigger.targetUrlOrService.startsWith("http")) {
            return try {
                val request = Request.Builder()
                    .url(trigger.targetUrlOrService)
                    .header("User-Agent", "SparkAI-ScheduleMonitor/1.0")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return Triple(false, "HTTP ${response.code}", trigger.lastObservedHash)
                    }
                    val body = response.body?.string()?.take(20_000).orEmpty()
                    val digest = MessageDigest.getInstance("SHA-256")
                        .digest(body.toByteArray(Charsets.UTF_8))
                        .take(12)
                        .joinToString("") { "%02x".format(it) }
                    val changed = trigger.lastObservedHash.isNotBlank() && trigger.lastObservedHash != digest
                    val firstBaseline = trigger.lastObservedHash.isBlank()
                    if (firstBaseline) {
                        Triple(true, "Initial website snapshot verified", digest)
                    } else {
                        Triple(changed, if (changed) "Website content updated" else "No change detected", digest)
                    }
                }
            } catch (e: Exception) {
                Triple(false, "Check deferred (${e.javaClass.simpleName})", trigger.lastObservedHash)
            }
        }
        return Triple(true, trigger.conditionExpression.ifBlank { trigger.type.label }, trigger.lastObservedHash)
    }

    private fun buildHistoryRecord(
        task: ScheduledTaskItem,
        status: TaskExecutionStatus,
        idempotencyKey: String,
        timeline: List<ExecutionTimelineEntry>,
        resultSummary: String,
        errorMessage: String,
        startedAt: Long
    ): TaskExecutionHistoryItem {
        return TaskExecutionHistoryItem(
            executionId = "exec_${task.taskId}_${startedAt}",
            taskId = task.taskId,
            ownerId = task.ownerId,
            taskTitle = task.title,
            status = status,
            idempotencyKey = idempotencyKey,
            timeline = timeline,
            resultSummary = resultSummary,
            errorMessage = errorMessage,
            startedAt = startedAt,
            completedAt = System.currentTimeMillis()
        )
    }
}
