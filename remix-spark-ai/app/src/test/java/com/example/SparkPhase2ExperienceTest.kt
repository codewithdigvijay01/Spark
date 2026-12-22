package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.CloudWorkspaceBackendStatus
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineAgentTaskKind
import com.example.data.agent.InlineAgentTaskState
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.agent.InlineTaskStep
import com.example.data.agent.InlineTaskStepStatus
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.example.data.agent.VibeCodingPhase
import com.example.data.agent.VibeCodingPhaseStatus
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.engine.ActivityEvent
import com.example.data.engine.ExecutionStatus
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.data.gemini.WebSourceChip
import com.example.data.local.SparkDatabase
import com.example.data.privacy.PrivateChatRepository
import com.example.data.privacy.SparkPrivateSessionManager
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.components.SparkComposerInlineModeControls
import com.example.ui.components.SparkComposerModeVisualState
import com.example.ui.components.SparkDesignTokens2
import com.example.ui.components.SparkInlineAgentCard
import com.example.ui.components.SparkPrivateSessionOverlay
import com.example.ui.components.SparkPrivateSessionPullTrigger
import com.example.ui.components.SparkProviderCapabilityRegistry
import com.example.ui.components.SparkResearchTimerRegistry
import com.example.ui.components.SparkSidebarMenuButton
import com.example.ui.components.SparkUnifiedResearchActivitySurface
import com.example.ui.components.SparkUnifiedResearchPresenter
import com.example.ui.components.resolveComposerModeVisualState
import com.example.ui.screens.main.ChatMessage
import com.example.ui.theme.SparkTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkPhase2ExperienceTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun designSystem2_warmWhiteLightAndDeepGraphiteDarkTokens_areAuthoritative() {
        assertEquals(Color(0xFFF6F4EF), SparkDesignTokens2.LightCanvas)
        assertEquals(Color(0xFFFFFFFF), SparkDesignTokens2.LightSurfaceElevated)
        assertEquals(Color(0xFF141416), SparkDesignTokens2.DarkCanvas)
        assertEquals(Color(0xFF1F2127), SparkDesignTokens2.DarkSurfaceElevated)

        val lightPalette = SparkChatSurfacePalette.forTheme(isDark = false)
        val darkPalette = SparkChatSurfacePalette.forTheme(isDark = true)
        assertEquals(SparkDesignTokens2.LightCanvas, lightPalette.canvasBackground)
        assertEquals(SparkDesignTokens2.DarkCanvas, darkPalette.canvasBackground)
    }

    @Test
    fun sharedSidebarMenuButton_rendersAndDispatchesClick() {
        var clicked = false
        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                SparkSidebarMenuButton(
                    isDark = false,
                    testTag = "test_sidebar_btn",
                    onClick = { clicked = true }
                )
            }
        }
        composeRule.onNodeWithTag("test_sidebar_btn").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test
    fun composerInlineControls_capabilityRegistryAndCombinedModeVisualState() {
        val proCaps = SparkProviderCapabilityRegistry.resolve(SparkAiModel.SPARK_PRO, isPrivateSession = false)
        assertTrue(proCaps.supportsThinkHarder)
        assertTrue(proCaps.supportsWebSearch)

        val privateCaps = SparkProviderCapabilityRegistry.resolve(SparkAiModel.SPARK_PRO, isPrivateSession = true)
        assertFalse(privateCaps.supportsThinkHarder)
        assertFalse(privateCaps.supportsWebSearch)

        assertEquals(
            SparkComposerModeVisualState.COMBINED,
            resolveComposerModeVisualState(isThinkHarderActive = true, isWebSearchActive = true)
        )
        assertEquals(
            SparkComposerModeVisualState.THINK_HARDER,
            resolveComposerModeVisualState(isThinkHarderActive = true, isWebSearchActive = false)
        )
        assertEquals(
            SparkComposerModeVisualState.WEB_SEARCH,
            resolveComposerModeVisualState(isThinkHarderActive = false, isWebSearchActive = true)
        )

        var toggledThink = false
        var toggledWeb = false
        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                SparkComposerInlineModeControls(
                    selectedModel = SparkAiModel.SPARK_PRO,
                    reasoningIntensity = ReasoningIntensity.HIGH,
                    isWebSearchEnabled = true,
                    isDark = false,
                    reduceMotion = true,
                    onToggleThinkHarder = { toggledThink = true },
                    onToggleWebSearch = { toggledWeb = true }
                )
            }
        }

        composeRule.onNodeWithTag("composer_inline_mode_controls").assertIsDisplayed()
        composeRule.onNodeWithTag("composer_inline_think_harder").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("composer_inline_web_search").assertIsDisplayed().performClick()
        assertTrue(toggledThink)
        assertTrue(toggledWeb)
    }

    @Test
    fun webSearchOutputFix_validFirebaseModelIdsAndSafeToolFallback() {
        // Ensure provisioned Firebase AI Logic model IDs are valid (never non-existent gemini-3.8-flash)
        assertEquals("gemini-2.5-flash", GeminiConstants.PRIMARY_MODEL)
        assertEquals("gemini-2.5-flash-lite", GeminiConstants.FALLBACK_MODEL)
        assertEquals("gemini-2.5-flash", GeminiConstants.FIREBASE_AI_MODEL)
        assertEquals("gemini-2.5-flash-lite", GeminiConstants.FIREBASE_FLASH_LITE_MODEL)
        assertFalse(GeminiConstants.FIREBASE_AI_MODEL.contains("3.8"))

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val client = GeminiRestClient(context)

        // When REST google_search is attached, a tool-free fallback payload MUST always be built
        // even for text-only requests so HTTP 400/403 from tools never crashes output generation.
        val payloadsWithTool = client.buildStreamCandidatePayloads(
            baseBody = "{\"contents\":[]}",
            useGoogleSearch = true,
            hasInlineAttachments = false
        )
        assertEquals(2, payloadsWithTool.size)
        assertTrue(payloadsWithTool[0].contains("google_search"))
        assertFalse(payloadsWithTool[1].contains("google_search"))

        // Pre-fetched sandbox context should be safely bounded so large scraped pages never overflow context limits
        val oversized = "A".repeat(40_000)
        val bounded = client.boundExtraSystemInstruction(oversized, maxChars = 14_000)
        assertTrue(bounded.length <= 14_120)
        assertTrue(bounded.contains("bounded for synthesis"))
    }

    @Test
    fun unifiedResearchSurface_monotonicTimerAndRealSourcesWithRetry() {
        SparkResearchTimerRegistry.clearAll()
        val key = "task_test_monotonic_1"
        val t0 = SparkResearchTimerRegistry.elapsedMs(key, isRunning = true, nowMs = 10_000L)
        assertEquals(0L, t0)
        val t1 = SparkResearchTimerRegistry.elapsedMs(key, isRunning = true, nowMs = 14_500L)
        assertEquals(4_500L, t1)
        // Finish freezes duration monotonically (never resets to 0 on stage completion)
        val tFinished = SparkResearchTimerRegistry.elapsedMs(key, isRunning = false, nowMs = 18_000L)
        assertEquals(8_000L, tFinished)
        val tLater = SparkResearchTimerRegistry.elapsedMs(key, isRunning = false, nowMs = 29_000L)
        assertEquals(8_000L, tLater)

        val message = ChatMessage(
            id = "ai_res_1",
            text = "",
            isUser = false,
            isStreaming = false,
            isSearchingWeb = true,
            webSearchQueries = listOf("android compose performance 2026"),
            groundingSources = listOf(
                WebSourceChip(title = "Android Developers", uri = "https://developer.android.com/jetpack/compose", domain = "developer.android.com"),
                WebSourceChip(title = "Kotlin Docs", uri = "https://kotlinlang.org/docs/home.html", domain = "kotlinlang.org")
            ),
            activityEvents = listOf(
                ActivityEvent(
                    eventId = "ev_1",
                    conversationId = "c1",
                    researchTaskId = "t1",
                    timestamp = 1_000L,
                    agentName = "SearchAgent",
                    toolName = "web_search",
                    operation = "Searched 2 sources",
                    status = ExecutionStatus.COMPLETED
                ),
                ActivityEvent(
                    eventId = "ev_2",
                    conversationId = "c1",
                    researchTaskId = "t1",
                    timestamp = 2_000L,
                    agentName = "BrowserAgent",
                    toolName = "browser_fetch",
                    operation = "Could not open blocked.example.com",
                    status = ExecutionStatus.FAILED
                )
            ),
            errorText = "Connection reset while generating summary"
        )

        val model = SparkUnifiedResearchPresenter.buildModel(
            message = message,
            isLiveGenerating = false,
            elapsedMs = 8_000L
        )
        assertEquals(2, model.openedSources.size)
        assertEquals(1, model.unreachableCount)
        assertEquals(1, model.queries.size)
        assertTrue(model.isError)

        var retried = false
        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                SparkUnifiedResearchActivitySurface(
                    message = message,
                    isLiveGenerating = false,
                    onRetry = { retried = true }
                )
            }
        }
        composeRule.onNodeWithTag("unified_research_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_research_header").performClick()
        composeRule.onNodeWithTag("unified_research_details").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_research_retry_btn").assertIsDisplayed().performClick()
        assertTrue(retried)
    }

    @Test
    fun privateSession_statelessZeroPersistenceWithOptionalEncryptionAndFullWipeOnExit() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = SparkDatabase.getInstance(context)
        fun countRows(table: String): Int =
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        val chatsBefore = countRows("chats")
        val messagesBefore = countRows("messages")

        try {
            PrivateChatRepository.streamFactoryForTesting = { _, turns ->
                kotlinx.coroutines.flow.flow {
                    val lastPrompt = turns.lastOrNull()?.text.orEmpty()
                    emit(GeminiStreamEvent.TextChunk("Private ", "Private ", emptyList(), emptyList()))
                    emit(GeminiStreamEvent.TextChunk("reply: $lastPrompt", "Private reply: $lastPrompt", emptyList(), emptyList()))
                    emit(GeminiStreamEvent.Completed("Private reply: $lastPrompt", emptyList(), emptyList(), usedWebSearch = false))
                }
            }

            // Default: pure RAM-only (zero encrypted scratch written)
            val ramStarted = SparkPrivateSessionManager.startSession(context)
            assertTrue(ramStarted.isActive)
            assertNotNull(ramStarted.sessionId)
            assertFalse(ramStarted.encryptedScratchExists)
            assertNull(SparkPrivateSessionManager.getActiveScratchFileForVerification())

            // Optional Keystore/ephemeral encryption mode writes encrypted scratch (never plaintext)
            val started = SparkPrivateSessionManager.startSession(context, useEncryptedSnapshot = true)
            assertTrue(started.isActive)
            val secretBytes = "Highly confidential note".toByteArray(Charsets.UTF_8)
            val encrypted = SparkPrivateSessionManager.encryptEphemeralBytes(secretBytes)
            assertNotNull(encrypted)
            assertFalse(encrypted!!.contentEquals(secretBytes))
            val decrypted = SparkPrivateSessionManager.decryptEphemeralBytes(encrypted)
            assertEquals("Highly confidential note", String(decrypted!!, Charsets.UTF_8))

            SparkPrivateSessionManager.sendMessage(context, "Keep this completely private")
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                val st = SparkPrivateSessionManager.state.value
                !st.isGenerating && st.messages.size == 2 && st.messages[1].text.contains("Private reply:")
            }

            val scratchFile = SparkPrivateSessionManager.getActiveScratchFileForVerification()
            assertNotNull(scratchFile)
            assertTrue(scratchFile!!.exists())
            assertFalse(scratchFile.readText().contains("Keep this completely private"))

            // Room DB MUST remain untouched
            assertEquals(chatsBefore, countRows("chats"))
            assertEquals(messagesBefore, countRows("messages"))

            // Request exit on non-empty session triggers confirmation dialog
            val confirmState = SparkPrivateSessionManager.requestExit(context)
            assertTrue(confirmState.showExitConfirmation)

            // Exit Private Session -> wipes memory, deletes scratch file, destroys ephemeral key
            val ended = SparkPrivateSessionManager.endSession(context)
            assertFalse(ended.isActive)
            assertTrue(ended.messages.isEmpty())
            assertNull(ended.sessionId)
            assertFalse(scratchFile.exists())
            assertNull(SparkPrivateSessionManager.decryptEphemeralBytes(encrypted))
        } finally {
            PrivateChatRepository.streamFactoryForTesting = null
            SparkPrivateSessionManager.endSession(context)
        }

        // UI check for pull trigger & overlay
        var activated = false
        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                SparkPrivateSessionPullTrigger(
                    isDark = true,
                    onActivatePrivateSession = { activated = true }
                )
            }
        }
        composeRule.onNodeWithTag("private_session_pull_trigger").assertIsDisplayed().performClick()
        assertTrue(activated)
    }

    @Test
    fun privateSessionOverlay_rendersMinimalOledChromeAndExitButton() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val activeState = SparkPrivateSessionManager.startSession(context)
        var exited = false

        composeRule.setContent {
            SparkTheme(darkTheme = true) {
                SparkPrivateSessionOverlay(
                    state = activeState,
                    onSendMessage = {},
                    onExitPrivateSession = { exited = true },
                    reduceMotion = true
                )
            }
        }

        composeRule.onNodeWithTag("private_session_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("private_session_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("private_session_info_button").assertIsDisplayed()
        composeRule.onNodeWithTag("private_session_exit_button").assertIsDisplayed().performClick()
        assertTrue(exited)
        SparkPrivateSessionManager.endSession(context)
    }

    @Test
    fun vibeCoding2_sixPhaseTimelineAndTruthfulCloudBackendUnavailable() {
        runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        SparkCloudCodingWorkspaceClient.setConfiguredEndpoint(context, null)

        val status = SparkCloudCodingWorkspaceClient.inspectBackendStatus(context)
        assertEquals(CloudWorkspaceBackendStatus.UNAVAILABLE, status.status)
        assertTrue(status.missingInfrastructure.size >= 4)

        val cmdResult = SparkCloudCodingWorkspaceClient.executeRemoteCommand(
            context = context,
            projectId = "proj_test",
            command = "npm test"
        )
        assertFalse(cmdResult.executedRemotely)
        assertEquals(CloudWorkspaceBackendStatus.UNAVAILABLE, cmdResult.backendStatus)
        assertNull(cmdResult.exitCode)
        assertNull(cmdResult.previewUrl)

        // Verify InlineCodeExecutionEngine never fabricates https://spark-sandbox.local preview URLs
        CodingWorkspaceEngine.ensureInitialized(context)
        val proj = CodingWorkspaceEngine.createProject(context, "Real Check App", DetectedTechStack.HTML_CSS_JS.codingLanguage, "Test")
        CodingWorkspaceEngine.upsertFile(context, proj.projectId, "index.html", "<!doctype html><html><body><h1>Hi</h1></body></html>")
        val updatedProj = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
        val exec = InlineCodeExecutionEngine.verifyExecuteAndRepair(
            context = context,
            initialProject = updatedProj,
            stack = DetectedTechStack.HTML_CSS_JS
        )
        assertNull(exec.previewUrl)
        assertNotNull(exec.previewHtml)
        assertNotNull(exec.honestLimitationNotice)
        assertFalse(exec.terminalLogs.any { it.text.contains("spark-sandbox.local") })

        // Verify 6-phase timeline maps all 6 phases authoritatively and renders in SparkInlineAgentCard
        val task = InlineAgentTaskState(
            taskId = "task_vibe_6phase",
            conversationId = "conv_1",
            messageId = "msg_1",
            prompt = "Build a landing page",
            taskKind = InlineAgentTaskKind.CODING_BUILD,
            status = InlineAgentStatus.COMPLETED,
            detectedStack = DetectedTechStack.HTML_CSS_JS,
            executionResult = exec,
            steps = listOf(
                InlineTaskStep("s1", "Analyze requirements", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("s2", "Plan files", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("s3", "Prepare workspace", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("s4", "Generate index.html", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("s5", "Verify project", InlineTaskStepStatus.COMPLETED),
                InlineTaskStep("s6", "Deliver preview", InlineTaskStepStatus.COMPLETED)
            )
        )
        val timeline = SparkCloudCodingWorkspaceClient.buildSixPhaseTimeline(task)
        assertEquals(6, timeline.size)
        assertEquals(VibeCodingPhase.UNDERSTAND, timeline[0].phase)
        assertEquals(VibeCodingPhase.DELIVER, timeline[5].phase)
        assertEquals(VibeCodingPhaseStatus.COMPLETED, timeline[5].status)

        composeRule.setContent {
            SparkTheme(darkTheme = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SparkInlineAgentCard(task = task)
                }
            }
        }
        composeRule.onNodeWithTag("inline_agent_header").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("vibe_coding_six_phase_timeline").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("vibe_phase_understand").assertIsDisplayed()
        composeRule.onNodeWithTag("vibe_phase_deliver").assertExists()
        composeRule.onNodeWithTag("vibe_coding_cloud_limitation_notice").performScrollTo().assertIsDisplayed()
        }
    }
}
