package com.example

import android.content.Context
import androidx.compose.ui.text.font.FontStyle
import androidx.test.core.app.ApplicationProvider
import com.example.data.automations.AutomationActionType
import com.example.data.automations.AutomationRunRecord
import com.example.data.automations.AutomationRunStatus
import com.example.data.automations.AutomationTriggerType
import com.example.data.automations.LiveAutomationExecution
import com.example.data.automations.SparkAutomation
import com.example.data.automations.SparkAutomationsEngine
import com.example.data.local.ProjectEntity
import com.example.data.repository.FirestoreChatSession
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.ScheduledTaskItem
import com.example.data.schedule.TaskActionPlan
import com.example.data.schedule.TaskExecutionStatus
import com.example.data.workspace.ActionApprovalManager
import com.example.data.workspace.ApprovalDecisionStatus
import com.example.data.workspace.PendingActionApproval
import com.example.data.workspace.SensitiveActionType
import com.example.ui.screens.automations.ActionInboxCategory
import com.example.ui.screens.automations.MissionControlFilter
import com.example.ui.screens.automations.MissionControlFilterLogic
import com.example.ui.screens.automations.UnifiedActionInboxAggregator
import com.example.ui.screens.main.SidebarMainFeature
import com.example.ui.screens.main.SidebarMyTool
import com.example.ui.screens.main.SidebarSearchEngine
import com.example.ui.screens.settings.SettingsDestination
import com.example.ui.screens.settings.SettingsSearchRegistry
import com.example.ui.theme.SparkFontChoice
import com.example.ui.theme.SparkTypographyConfig
import com.example.ui.theme.SparkTypographyStore
import com.example.ui.theme.SparkWeightPreference
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class SparkSidebarTypographyAutomationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkTypographyStore.resetInMemoryForTest()
        SparkTypographyStore.resetToDefault(context)
        SparkAutomationsEngine.clearStateForTest(context)
    }

    @After
    fun tearDown() {
        SparkAutomationsEngine.clearStateForTest(context)
        SparkTypographyStore.resetToDefault(context)
    }

    // -------------------------------------------------------------------------
    // PART 1: Spark Sans Typography System & Independent Profiles
    // -------------------------------------------------------------------------

    @Test
    fun sparkSansIsDefaultWithCompactAiOutputAndValidRanges() {
        val cfg = SparkTypographyStore.config.value
        assertEquals(SparkFontChoice.SPARK_SANS, cfg.fontChoice)
        assertTrue(cfg.aiResponseSizeSp in 15.0f..16.0f)
        assertTrue(cfg.sectionHeadingSizeSp in 20.0f..23.0f)
        assertTrue(cfg.mainHeadingSizeSp in 24.0f..28.0f)
        assertEquals(FontStyle.Normal, cfg.aiResponseBody.fontStyle)
        assertEquals(FontStyle.Normal, cfg.uiBody.fontStyle)
        assertEquals(FontStyle.Italic, cfg.accentSubtitle.fontStyle)
        assertTrue(cfg.fontChoice.licenseNote.contains("SIL OFL 1.1"))
    }

    @Test
    fun independentTypographyProfilesPersistAcrossRestartAndResetCleanly() {
        SparkTypographyStore.setFontChoice(context, SparkFontChoice.PLUS_JAKARTA)
        SparkTypographyStore.setWeightPreference(context, SparkWeightPreference.MEDIUM)
        SparkTypographyStore.setSubtleObliqueAccents(context, false)
        SparkTypographyStore.setUiBodySize(context, 16.5f)
        SparkTypographyStore.setUserMessageSize(context, 17.0f)
        SparkTypographyStore.setAiResponseSize(context, 14.5f)
        SparkTypographyStore.setHeadingScale(context, 1.10f)
        SparkTypographyStore.setCodeSize(context, 12.5f)

        // Simulate cold restart
        SparkTypographyStore.resetInMemoryForTest()
        SparkTypographyStore.reloadFromStorage(context)

        val restored = SparkTypographyStore.config.value
        assertEquals(SparkFontChoice.PLUS_JAKARTA, restored.fontChoice)
        assertEquals(SparkWeightPreference.MEDIUM, restored.weightPreference)
        assertFalse(restored.subtleObliqueAccents)
        assertEquals(FontStyle.Normal, restored.accentSubtitle.fontStyle)
        assertEquals(16.5f, restored.uiBodySizeSp, 0.01f)
        assertEquals(17.0f, restored.userMessageSizeSp, 0.01f)
        assertEquals(14.5f, restored.aiResponseSizeSp, 0.01f)
        assertEquals(1.10f, restored.headingScale, 0.01f)
        assertEquals(12.5f, restored.codeSizeSp, 0.01f)

        // Reset to Default
        SparkTypographyStore.resetToDefault(context)
        val afterReset = SparkTypographyStore.config.value
        assertEquals(SparkTypographyConfig(), afterReset)
    }

    @Test
    fun settingsSearchDiscoversFontTypographyScreen() {
        val hit = SettingsSearchRegistry.entries.firstOrNull {
            it.destination == SettingsDestination.FONT_TYPOGRAPHY
        }
        assertNotNull(hit)
        assertTrue(hit!!.keywords.contains("spark sans"))
        assertTrue(hit.keywords.contains("hindi"))
    }

    // -------------------------------------------------------------------------
    // PARTS 2, 3, 4: Sidebar 2.0 Structure, Explore Exclusion & Unified Search
    // -------------------------------------------------------------------------

    @Test
    fun sidebarHasExactFiveMainFeaturesWithProjectsPromotedAndExploreExcluded() {
        val mainLabels = SidebarMainFeature.entries.map { it.label }
        assertEquals(
            listOf("Schedule", "Projects", "Plugins", "Automations", "Activity Center"),
            mainLabels
        )
        assertFalse(mainLabels.any { it.equals("Explore", ignoreCase = true) })

        val toolLabels = SidebarMyTool.entries.map { it.label }
        assertTrue("Action Inbox" in toolLabels)
        assertTrue("Approvals" in toolLabels)
        assertTrue("Customize" in toolLabels)
        assertTrue("Imagine" in toolLabels)
        assertTrue("Prompt Library" in toolLabels)
        assertTrue("Saved Snippets" in toolLabels)
        assertFalse(toolLabels.any { it.equals("Explore", ignoreCase = true) })
        assertFalse(toolLabels.any { it.equals("Projects", ignoreCase = true) })
    }

    @Test
    fun sidebarUnifiedSearchCoversChatsProjectsFeaturesToolsAndSettings() {
        val sessions = listOf(
            FirestoreChatSession(id = "s1", title = "Kotlin Coroutines Deep Dive", lastMessagePreview = "StateFlow tips"),
            FirestoreChatSession(id = "s2", title = "Hindi Essay Help", lastMessagePreview = "नमस्ते भारत")
        )
        val projects = listOf(
            ProjectEntity(id = "p1", userId = "u1", name = "Spark Launch Roadmap", description = "Q3 milestones"),
            ProjectEntity(id = "p2", userId = "u1", name = "Old Archive", isArchived = true)
        )

        val chatRes = SidebarSearchEngine.search("coroutines", sessions, projects)
        assertEquals(1, chatRes.sessions.size)
        assertEquals("s1", chatRes.sessions.first().id)

        val projectRes = SidebarSearchEngine.search("roadmap", sessions, projects)
        assertEquals(1, projectRes.projects.size)
        assertEquals("p1", projectRes.projects.first().id)

        // Archived project must not pollute active search
        val archivedRes = SidebarSearchEngine.search("Old Archive", sessions, projects)
        assertTrue(archivedRes.projects.isEmpty())

        val toolRes = SidebarSearchEngine.search("inbox", sessions, projects)
        assertTrue(toolRes.tools.any { it == SidebarMyTool.ACTION_INBOX })

        val fontRes = SidebarSearchEngine.search("spark sans", sessions, projects)
        assertTrue(fontRes.tools.any { it == SidebarMyTool.FONT_TYPOGRAPHY })
        assertTrue(fontRes.settings.any { it.destination == SettingsDestination.FONT_TYPOGRAPHY })

        // Explore must never appear in search results
        val exploreRes = SidebarSearchEngine.search("explore", sessions, projects)
        assertTrue(exploreRes.features.isEmpty())
        assertTrue(exploreRes.tools.isEmpty())
    }

    // -------------------------------------------------------------------------
    // PARTS 8 & 9: Live Automation Status, Controls & Mission Control Filtering
    // -------------------------------------------------------------------------

    @Test
    fun liveAutomationSummaryAndControlsReflectRealEngineState() = runBlocking {
        val a1 = SparkAutomation(
            id = "auto_brief",
            name = "Morning Brief",
            description = "Summarize top tasks",
            triggerType = AutomationTriggerType.DAILY_SCHEDULE,
            triggerSummary = "Every day at 9:00 AM",
            aiProcessingPrompt = "Summarize tasks",
            actionType = AutomationActionType.AI_SUMMARY_NOTIFICATION,
            isActive = true
        )
        val a2 = SparkAutomation(
            id = "auto_digest",
            name = "Weekly Digest",
            description = "Digest notes",
            triggerType = AutomationTriggerType.WEEKLY_SCHEDULE,
            triggerSummary = "Weekly",
            aiProcessingPrompt = "Digest",
            actionType = AutomationActionType.AI_SUMMARY_NOTIFICATION,
            isActive = false
        )

        // Empty summary must not fabricate counts
        val emptySummary = SparkAutomationsEngine.buildSidebarSummary(emptyList(), emptySet(), emptyList())
        assertNull(emptySummary.badgeText)

        SparkAutomationsEngine.saveAutomation(context, a1)
        SparkAutomationsEngine.saveAutomation(context, a2)

        val activeSummary = SparkAutomationsEngine.buildSidebarSummary()
        assertEquals(1, activeSummary.activeCount)
        assertEquals(1, activeSummary.pausedCount)
        assertEquals("1 Active", activeSummary.badgeText)

        // Pause & Resume confirm real state
        assertTrue(SparkAutomationsEngine.pauseAutomation(context, a1.id))
        assertFalse(SparkAutomationsEngine.automations.value.first { it.id == a1.id }.isActive)
        assertEquals("2 Paused", SparkAutomationsEngine.buildSidebarSummary().badgeText)

        assertTrue(SparkAutomationsEngine.resumeAutomation(context, a1.id))
        assertTrue(SparkAutomationsEngine.automations.value.first { it.id == a1.id }.isActive)

        // Real LiveExecution step text & cancellation
        SparkAutomationsEngine.setLiveExecutionForTest(
            LiveAutomationExecution(
                automationId = a1.id,
                automationName = a1.name,
                currentStepIndex = 2,
                totalSteps = 3,
                stageLabel = "Running AI synthesis",
                logs = listOf("Step 1/3 · Validating", "Step 2/3 · Processing")
            )
        )
        assertEquals("1 Running", SparkAutomationsEngine.buildSidebarSummary().badgeText)
        assertEquals("Step 2 of 3", SparkAutomationsEngine.liveExecutions.value[a1.id]?.stepText)

        assertTrue(SparkAutomationsEngine.cancelRunningAutomation(context, a1.id))
        assertTrue(SparkAutomationsEngine.liveExecutions.value.isEmpty())
        assertTrue(SparkAutomationsEngine.runningAutomationIds.value.isEmpty())
        assertEquals(AutomationRunStatus.FAILED, SparkAutomationsEngine.runHistory.value.first().status)
    }

    @Test
    fun missionControlFiltersSeparatelyByRunningPausedFailedAndQuery() {
        val running = SparkAutomation(
            id = "a_run", name = "Live Sync", description = "sync",
            triggerType = AutomationTriggerType.MANUAL, triggerSummary = "Manual",
            aiProcessingPrompt = "sync", actionType = AutomationActionType.AI_SUMMARY_NOTIFICATION,
            isActive = true
        )
        val paused = SparkAutomation(
            id = "a_pause", name = "Night Report", description = "report",
            triggerType = AutomationTriggerType.DAILY_SCHEDULE, triggerSummary = "Daily",
            aiProcessingPrompt = "report", actionType = AutomationActionType.AI_SUMMARY_NOTIFICATION,
            isActive = false
        )
        val failed = SparkAutomation(
            id = "a_fail", name = "Inbox Alert", description = "alert",
            triggerType = AutomationTriggerType.GMAIL_UNREAD_CHECK, triggerSummary = "Gmail",
            aiProcessingPrompt = "alert", actionType = AutomationActionType.AI_SUMMARY_NOTIFICATION,
            isActive = true, lastRunStatus = AutomationRunStatus.FAILED
        )
        val all = listOf(running, paused, failed)

        assertEquals(1, MissionControlFilterLogic.filterAutomations(all, setOf("a_run"), MissionControlFilter.RUNNING, "").size)
        assertEquals(1, MissionControlFilterLogic.filterAutomations(all, emptySet(), MissionControlFilter.PAUSED, "").size)
        assertEquals(1, MissionControlFilterLogic.filterAutomations(all, emptySet(), MissionControlFilter.FAILED, "").size)
        assertEquals(1, MissionControlFilterLogic.filterAutomations(all, emptySet(), MissionControlFilter.ALL, "report").size)
    }

    // -------------------------------------------------------------------------
    // PART 10: Unified Action Inbox Aggregation (No Duplicates / No Fake Alerts)
    // -------------------------------------------------------------------------

    @Test
    fun unifiedActionInboxAggregatesRealSourcesWithoutDuplicatesOrFakeItems() {
        // Empty input produces genuinely empty inbox
        assertTrue(UnifiedActionInboxAggregator.aggregate(emptyList(), emptyList(), emptyList()).isEmpty())

        val pendingApproval = PendingActionApproval(
            id = "apr_1",
            sourceKind = "Automation",
            sourceId = "auto_1",
            sourceTitle = "Send Recap",
            actionType = SensitiveActionType.SEND_EMAIL,
            proposedActionTitle = "Send Weekly Recap Email",
            connectedService = "Gmail",
            targetSummary = "team@example.com",
            dataUsedPreview = "Recap draft",
            expectedOutcome = "Sends email",
            status = ApprovalDecisionStatus.PENDING,
            createdAtMillis = 5000L
        )
        val alreadyRejected = pendingApproval.copy(
            id = "apr_2",
            status = ApprovalDecisionStatus.REJECTED
        )
        val failedRun = AutomationRunRecord(
            runId = "run_fail_1",
            automationId = "auto_2",
            automationName = "Calendar Sync",
            triggerSummary = "Daily",
            actionLabel = "Summarize",
            pluginSummary = "Google Calendar",
            status = AutomationRunStatus.FAILED,
            resultSummary = "Network timeout",
            errorDetails = "Network timeout",
            startedAtMillis = 4000L,
            completedAtMillis = 4500L,
            canSafeRetry = true
        )
        val completedRun = AutomationRunRecord(
            runId = "run_ok_1",
            automationId = "auto_3",
            automationName = "Morning Brief",
            triggerSummary = "Daily",
            actionLabel = "Summarize",
            pluginSummary = "Spark AI",
            status = AutomationRunStatus.COMPLETED,
            resultSummary = "3 priority tasks today",
            startedAtMillis = 3000L,
            completedAtMillis = 3500L
        )
        val dismissedCompletedRun = completedRun.copy(
            runId = "run_dismissed",
            dismissedFromInbox = true
        )
        val upcomingTask = ScheduledTaskItem(
            taskId = "sched_1",
            ownerId = "guest_local",
            title = "Standup Reminder",
            description = "Prep notes",
            actionPlan = TaskActionPlan(objective = "Remind", primaryToolId = "device_notification", steps = emptyList()),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = 9000L,
            timezone = "UTC",
            recurrence = RecurrenceSpec(RecurrenceFrequency.NONE),
            executionStatus = TaskExecutionStatus.SCHEDULED,
            requiredIntegrations = emptyList(),
            nextExecutionAt = 9000L
        )

        val aggregated = UnifiedActionInboxAggregator.aggregate(
            approvals = listOf(pendingApproval, pendingApproval, alreadyRejected),
            runHistory = listOf(failedRun, completedRun, dismissedCompletedRun),
            scheduledTasks = listOf(upcomingTask)
        )

        // Exact 4 genuine items: 1 pending approval + 1 failed run + 1 upcoming schedule + 1 completed review
        assertEquals(4, aggregated.size)
        assertEquals(ActionInboxCategory.PENDING_APPROVAL, aggregated[0].category)
        assertEquals("apr_1", aggregated[0].sourceId)
        assertEquals(ActionInboxCategory.NEEDS_ATTENTION, aggregated[1].category)
        assertEquals("run_fail_1", aggregated[1].sourceId)
        assertTrue(aggregated[1].canRetry)
        assertEquals(ActionInboxCategory.UPCOMING_SCHEDULE, aggregated[2].category)
        assertEquals("sched_1", aggregated[2].sourceId)
        assertEquals(ActionInboxCategory.COMPLETED_REVIEW, aggregated[3].category)
        assertEquals("run_ok_1", aggregated[3].sourceId)
    }
}
