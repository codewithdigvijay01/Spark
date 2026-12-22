package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SparkDatabase
import com.example.data.schedule.IntegrationCategory
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.NewTaskAiParser
import com.example.data.schedule.NewTaskParseOutcome
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleQuotaConfig
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduleTimeCalculator
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.ScheduledTaskItem
import com.example.data.schedule.TaskActionPlan
import com.example.data.schedule.TaskExecutionEngine
import com.example.data.schedule.TaskExecutionStatus
import com.example.data.schedule.WorkflowExecutionMode
import com.example.data.schedule.WorkflowStepSpec
import java.time.ZonedDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduleAcceptanceTest {

    private lateinit var context: Context
    private lateinit var repository: ScheduleRepository

    @Before
    fun setUp(): Unit = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        val dao = SparkDatabase.getInstance(context).scheduleDao()
        // Clear any previous test tasks
        dao.getTasksForOwnerOnce(ScheduleRepository.GUEST_OWNER_ID).forEach {
            dao.deleteTaskById(it.taskId)
        }
        repository = ScheduleRepository(context = context)
    }

    @Test
    fun initialLoad_hasZeroFabricatedTasks_andAllIntegrationsStartDisconnected(): Unit = runBlocking {
        val tasks = repository.observeTasks(ScheduleRepository.GUEST_OWNER_ID).first()
        assertTrue("Initial task list must be empty (no fabricated tasks)", tasks.isEmpty())

        val integrations = repository.getIntegrationsOnce(ScheduleRepository.GUEST_OWNER_ID)
        assertTrue("Expected all 7 integrations registered", integrations.size >= 7)
        assertTrue(
            "No integration should be faked as connected on initial load",
            integrations.none { it.status == IntegrationConnectionStatus.CONNECTED }
        )
        // Verify WhatsApp Business shows honest UNAVAILABLE_BACKEND status
        val whatsapp = integrations.first { it.spec.id == IntegrationRegistry.ID_WHATSAPP }
        assertEquals(IntegrationConnectionStatus.UNAVAILABLE_BACKEND, whatsapp.status)
    }

    @Test
    fun newTaskAiParser_singleTask_missingTimeClarification_andMultiTaskBatch_workCorrectly(): Unit = runBlocking {
        val nowMillis = ZonedDateTime.of(2026, 11, 10, 8, 30, 0, 0, ZoneId.of("America/New_York"))
            .toInstant().toEpochMilli()

        // 1. Missing time -> asks clarification question, never invents a time
        val missingTimeOutcome = NewTaskAiParser.parseUserScheduleRequest(
            userMessage = "Remind me to upload my YouTube video",
            nowMillis = nowMillis,
            timezoneId = "America/New_York"
        )
        assertTrue(
            "Expected ClarificationRequired when time is omitted",
            missingTimeOutcome is NewTaskParseOutcome.ClarificationRequired
        )
        val clarification = missingTimeOutcome as NewTaskParseOutcome.ClarificationRequired
        assertTrue(clarification.pendingObjective.contains("Upload my YouTube video", ignoreCase = true))

        // 2. User answers with "Tomorrow at 10 AM" -> merges pending objective and produces TaskPreviewDraft
        val mergedOutcome = NewTaskAiParser.parseUserScheduleRequest(
            userMessage = "Tomorrow at 10 AM",
            pendingObjectiveFromEarlierTurn = clarification.pendingObjective,
            nowMillis = nowMillis,
            timezoneId = "America/New_York"
        )
        assertTrue(mergedOutcome is NewTaskParseOutcome.DraftsReady)
        val singleDraft = (mergedOutcome as NewTaskParseOutcome.DraftsReady).drafts.single()
        assertTrue(singleDraft.title.contains("Upload my YouTube video", ignoreCase = true))
        assertEquals("10:00 AM", ScheduleTimeCalculator.formatLocalTime(singleDraft.scheduledAtMillis, "America/New_York"))
        assertEquals("Tomorrow", ScheduleTimeCalculator.formatRelativeDate(singleDraft.scheduledAtMillis, "America/New_York", nowMillis))

        // 3. Multi-task request in one message -> generates 2 separate TaskPreviewDrafts
        val multiOutcome = NewTaskAiParser.parseUserScheduleRequest(
            userMessage = "Remind me tomorrow at 9 AM to review the slides and also tomorrow at 4 PM send an email summary to the team",
            nowMillis = nowMillis,
            timezoneId = "America/New_York"
        )
        assertTrue(multiOutcome is NewTaskParseOutcome.DraftsReady)
        val multiDrafts = (multiOutcome as NewTaskParseOutcome.DraftsReady).drafts
        assertEquals(2, multiDrafts.size)
    }

    @Test
    fun taskLifecycle_confirm_pause_resume_duplicate_edit_runNow_andDelete_worksEndToEnd(): Unit = runBlocking {
        val ownerId = ScheduleRepository.GUEST_OWNER_ID
        val now = System.currentTimeMillis()

        // Create confirmed local reminder task
        val created = repository.createConfirmedTask(
            ownerId = ownerId,
            title = "Prepare five new video ideas",
            description = "After one hour, prepare five new video ideas.",
            actionPlan = TaskActionPlan(
                objective = "Prepare five new video ideas",
                primaryToolId = "device_notification"
            ),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = now + 3600_000L,
            timezone = "UTC",
            recurrence = RecurrenceSpec(RecurrenceFrequency.NONE)
        ).getOrThrow()

        assertEquals(TaskExecutionStatus.SCHEDULED, created.executionStatus)
        assertTrue(created.isActiveTabTask)

        // Pause task -> moves to PAUSED tab
        val paused = repository.pauseTask(created.taskId).getOrThrow()
        assertEquals(TaskExecutionStatus.PAUSED, paused.executionStatus)
        assertTrue(paused.isPausedTabTask)

        // Resume task -> moves back to ACTIVE tab
        val resumed = repository.resumeTask(created.taskId).getOrThrow()
        assertEquals(TaskExecutionStatus.SCHEDULED, resumed.executionStatus)
        assertTrue(resumed.isActiveTabTask)

        // Duplicate task
        val duplicated = repository.duplicateTask(created.taskId).getOrThrow()
        assertEquals("Prepare five new video ideas (Copy)", duplicated.title)

        // Edit task
        val edited = repository.updateTask(
            resumed.copy(title = "Prepare 10 YouTube Shorts Ideas")
        ).getOrThrow()
        assertEquals("Prepare 10 YouTube Shorts Ideas", edited.title)

        // Run Now -> executes immediately and records execution timeline
        val runOutcome = repository.runTaskNow(created.taskId).getOrThrow()
        assertEquals(TaskExecutionStatus.COMPLETED, runOutcome.updatedTask.executionStatus)
        assertNotNull(runOutcome.historyRecord)
        assertTrue(runOutcome.historyRecord!!.timeline.size >= 3)

        // Delete tasks
        repository.deleteTask(created.taskId).getOrThrow()
        repository.deleteTask(duplicated.taskId).getOrThrow()
        assertNull(repository.getTaskById(created.taskId))
    }

    @Test
    fun recurringAndDstTimezoneCalculation_andMultiStepWorkflow_andIdempotency_workAccurately(): Unit = runBlocking {
        val zone = ZoneId.of("America/New_York")
        val baseZdt = ZonedDateTime.of(2026, 3, 7, 9, 0, 0, 0, zone) // Day before US spring-forward DST
        val baseMillis = baseZdt.toInstant().toEpochMilli()

        val nextDailyMillis = ScheduleTimeCalculator.computeNextExecutionEpochMillis(
            baseEpochMillis = baseMillis,
            recurrence = RecurrenceSpec(RecurrenceFrequency.DAILY),
            timezoneId = "America/New_York",
            afterEpochMillis = baseMillis + 1_000L
        )
        assertNotNull(nextDailyMillis)
        // Wall-clock local time must remain 9:00 AM even across the DST transition!
        assertEquals("9:00 AM", ScheduleTimeCalculator.formatLocalTime(nextDailyMillis!!, "America/New_York"))

        // Multi-step sequential workflow execution + idempotency
        val ownerId = ScheduleRepository.GUEST_OWNER_ID
        val workflowPlan = TaskActionPlan(
            objective = "Weekly AI Digest",
            primaryToolId = "local_note_storage",
            steps = listOf(
                WorkflowStepSpec(
                    id = "step_1",
                    title = "Save digest to local notes",
                    toolId = "local_note_storage",
                    inputQuery = "Weekly AI Digest",
                    executionMode = WorkflowExecutionMode.SEQUENTIAL
                ),
                WorkflowStepSpec(
                    id = "step_2",
                    title = "Send local notification",
                    toolId = "device_notification",
                    inputQuery = "Weekly AI Digest ready",
                    executionMode = WorkflowExecutionMode.SEQUENTIAL
                )
            )
        )

        val workflowTask = repository.createConfirmedTask(
            ownerId = ownerId,
            title = "Weekly AI Digest Workflow",
            description = "2-step workflow",
            actionPlan = workflowPlan,
            scheduleType = ScheduleType.MULTI_STEP_WORKFLOW,
            scheduledAt = System.currentTimeMillis() + 60_000L,
            timezone = "UTC",
            recurrence = RecurrenceSpec(RecurrenceFrequency.NONE)
        ).getOrThrow()

        val firstExec = TaskExecutionEngine.executeTask(context, workflowTask, forceManualRun = false)
        assertEquals(TaskExecutionStatus.COMPLETED, firstExec.updatedTask.executionStatus)

        // Second execution with same idempotencyKey without forceManualRun is deduplicated safely
        val duplicateExec = TaskExecutionEngine.executeTask(context, firstExec.updatedTask, forceManualRun = false)
        assertTrue("Duplicate idempotency slot should be skipped safely", duplicateExec.wasDuplicateSkipped)

        repository.deleteTask(workflowTask.taskId)
    }

    @Test
    fun integrationsHub_connect_expired_reconnect_andDisconnect_updatesDependentTasks(): Unit = runBlocking {
        val ownerId = "signed_in_user_test"

        // Connect Google Calendar
        val connected = repository.connectIntegration(
            ownerId = ownerId,
            integrationId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
            connectedAccountLabel = "user@example.com"
        ).getOrThrow()
        assertEquals(IntegrationConnectionStatus.CONNECTED, connected.status)
        assertTrue("Credential reference must be opaque", connected.credentialReferenceId.startsWith("cred_ref_"))

        // Create a task that depends on Google Calendar
        val calTask = repository.createConfirmedTask(
            ownerId = ownerId,
            title = "Product Review Calendar Event",
            description = "Create calendar event",
            actionPlan = TaskActionPlan(
                objective = "Product Review Calendar Event",
                primaryToolId = "google_calendar_create_event"
            ),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = System.currentTimeMillis() + 120_000L,
            requiredIntegrations = listOf(IntegrationRegistry.ID_GOOGLE_CALENDAR)
        ).getOrThrow()
        assertEquals(TaskExecutionStatus.SCHEDULED, calTask.executionStatus)

        // Disconnect Google Calendar -> dependent task transitions to AWAITING_PERMISSION
        val disconnected = repository.disconnectIntegration(ownerId, IntegrationRegistry.ID_GOOGLE_CALENDAR).getOrThrow()
        assertEquals(IntegrationConnectionStatus.DISCONNECTED, disconnected.status)

        val pausedForPerm = repository.getTaskById(calTask.taskId)
        assertEquals(TaskExecutionStatus.AWAITING_PERMISSION, pausedForPerm?.executionStatus)

        // Reconnect Google Calendar -> dependent task automatically unblocks back to SCHEDULED
        repository.connectIntegration(
            ownerId = ownerId,
            integrationId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
            connectedAccountLabel = "user@example.com"
        ).getOrThrow()

        val unblocked = repository.getTaskById(calTask.taskId)
        assertEquals(TaskExecutionStatus.SCHEDULED, unblocked?.executionStatus)

        repository.deleteTask(calTask.taskId)
    }

    @Test
    fun guestModeQuotaLimit_enforcesMaxActiveTasksCleanly(): Unit = runBlocking {
        val smallQuotaRepo = ScheduleRepository(
            context = context,
            quotaConfig = ScheduleQuotaConfig(maxActiveTasksGuest = 2, maxActiveTasksSignedInFree = 10)
        )
        val ownerId = ScheduleRepository.GUEST_OWNER_ID
        val t1 = smallQuotaRepo.createConfirmedTask(
            ownerId = ownerId,
            title = "Guest Task 1",
            description = "Reminder 1",
            actionPlan = TaskActionPlan(objective = "Reminder 1"),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = System.currentTimeMillis() + 60_000L
        ).getOrThrow()
        val t2 = smallQuotaRepo.createConfirmedTask(
            ownerId = ownerId,
            title = "Guest Task 2",
            description = "Reminder 2",
            actionPlan = TaskActionPlan(objective = "Reminder 2"),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = System.currentTimeMillis() + 120_000L
        ).getOrThrow()

        val t3Result = smallQuotaRepo.createConfirmedTask(
            ownerId = ownerId,
            title = "Guest Task 3 Exceeding Limit",
            description = "Reminder 3",
            actionPlan = TaskActionPlan(objective = "Reminder 3"),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = System.currentTimeMillis() + 180_000L
        )
        assertTrue("Expected 3rd active guest task to be rejected when maxActiveTasksGuest=2", t3Result.isFailure)

        smallQuotaRepo.deleteTask(t1.taskId)
        smallQuotaRepo.deleteTask(t2.taskId)
    }

    @Test
    fun pluginMarketplace_install_dependencyValidation_update_andToolExecution_workTogether(): Unit = runBlocking {
        val ownerId = "plugin_test_owner"
        val pluginRepo = com.example.data.plugins.PluginRepository(context = context)

        // 1. Install Spark Study Architect (SKILL + TOOL plugin with no external integration dependency)
        val studyInstall = pluginRepo.installPlugin(
            ownerId = ownerId,
            pluginId = com.example.data.plugins.PluginRegistry.ID_STUDY_ARCHITECT,
            installInitialVersion = true
        )
        assertTrue(
            "Expected Study Architect to install immediately",
            studyInstall is com.example.data.plugins.PluginInstallResult.Installed
        )
        val studyState = (studyInstall as com.example.data.plugins.PluginInstallResult.Installed).runtimeState
        assertEquals(com.example.data.plugins.PluginInstallationStatus.UPDATE_AVAILABLE, studyState.effectiveStatus)
        assertTrue(studyState.isFullyInstalledAndReady)
        assertTrue("Study Architect v1.4.0 has an available v1.5.0 update", studyState.hasUpdateAvailable)

        // 2. Update Spark Study Architect from 1.4.0 -> 1.5.0
        val updateOutcome = pluginRepo.updatePlugin(
            ownerId = ownerId,
            pluginId = com.example.data.plugins.PluginRegistry.ID_STUDY_ARCHITECT
        )
        assertTrue(updateOutcome is com.example.data.plugins.PluginInstallResult.Installed)
        val updatedStudy = (updateOutcome as com.example.data.plugins.PluginInstallResult.Installed).runtimeState
        assertEquals("1.5.0", updatedStudy.installedVersion)
        assertFalse(updatedStudy.hasUpdateAvailable)

        // 3. Attempt to install Google Workspace Productivity Suite while Google Calendar & Gmail are disconnected
        // Must NOT show INSTALLED when required dependencies/authorizations are incomplete!
        val workspaceAttempt = pluginRepo.installPlugin(
            ownerId = ownerId,
            pluginId = com.example.data.plugins.PluginRegistry.ID_GOOGLE_WORKSPACE
        )
        assertTrue(
            "Expected DependencyOrAuthorizationRequired when Google Calendar & Gmail are disconnected",
            workspaceAttempt is com.example.data.plugins.PluginInstallResult.DependencyOrAuthorizationRequired
        )
        val depResult = workspaceAttempt as com.example.data.plugins.PluginInstallResult.DependencyOrAuthorizationRequired
        assertEquals(
            com.example.data.plugins.PluginRegistry.ID_GOOGLE_WORKSPACE,
            depResult.pluginSpec.pluginId
        )

        // 4. Connect Google Calendar & Gmail in ScheduleRepository -> automatically reconciles plugin to INSTALLED
        repository.connectIntegration(
            ownerId = ownerId,
            integrationId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
            connectedAccountLabel = "owner@example.com"
        ).getOrThrow()
        repository.connectIntegration(
            ownerId = ownerId,
            integrationId = IntegrationRegistry.ID_GMAIL,
            connectedAccountLabel = "owner@example.com"
        ).getOrThrow()

        val reconciledPlugins = pluginRepo.getPluginStatesOnce(ownerId)
        val workspacePlugin = reconciledPlugins.first {
            it.spec.pluginId == com.example.data.plugins.PluginRegistry.ID_GOOGLE_WORKSPACE
        }
        assertEquals(com.example.data.plugins.PluginInstallationStatus.INSTALLED, workspacePlugin.effectiveStatus)
        assertTrue(workspacePlugin.isFullyInstalledAndReady)

        // 5. Execute Study Architect tool via PluginAgentBridge and verify real flashcard creation & audit log
        val agentOutcome = com.example.data.plugins.PluginAgentBridge.discoverAndExecuteForChat(
            context = context,
            ownerId = ownerId,
            userQuery = "@Spark Study Architect create a study flashcard deck on Quantum Computing",
            selectedToolId = "${com.example.data.plugins.PluginAgentBridge.TOOL_PREFIX_PLUGIN}${com.example.data.plugins.PluginRegistry.ID_STUDY_ARCHITECT}"
        )
        assertNotNull(agentOutcome)
        assertEquals("COMPLETED", agentOutcome?.status)
        assertTrue(agentOutcome?.outputMarkdown?.contains("Quantum Computing") == true)

        val logs = pluginRepo.observeExecutionLogs(ownerId).first()
        assertTrue("Expected plugin execution log to be recorded", logs.isNotEmpty())

        // 6. Uninstall plugins cleanly
        pluginRepo.uninstallPlugin(ownerId, com.example.data.plugins.PluginRegistry.ID_STUDY_ARCHITECT).getOrThrow()
        pluginRepo.uninstallPlugin(ownerId, com.example.data.plugins.PluginRegistry.ID_GOOGLE_WORKSPACE).getOrThrow()
    }
}
