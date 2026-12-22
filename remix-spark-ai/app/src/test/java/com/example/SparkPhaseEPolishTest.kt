package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.context.SparkThinkHarderStore
import com.example.data.engine.ActivityEvent
import com.example.data.engine.AiModelRouter
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.RequestIntent
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel
import com.example.ui.components.ChatGenerationStatus
import com.example.ui.components.SparkChatHomeGreetingHelper
import com.example.ui.components.SparkComposerModeVisualState
import com.example.ui.components.SparkProviderCapabilityRegistry
import com.example.ui.components.resolveAuthoritativeGenerationStatus
import com.example.ui.components.resolveComposerModeVisualState
import com.example.ui.screens.main.ChatMessage
import com.example.ui.screens.main.ChatViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SparkPhaseEPolishTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkThinkHarderStore.clearAllForTest(context)
        context.getSharedPreferences("spark_sidebar_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        SparkThinkHarderStore.clearAllForTest(context)
    }

    @Test
    fun aiModelRouter_honorsSparkCoreModelIds_andUpgradesCleanlyForThinkHarderOrVision() {
        val coreRoute = AiModelRouter.route(
            requestedModel = SparkAiModel.SPARK_CORE,
            intent = RequestIntent.NORMAL_CHAT,
            attachments = emptyList(),
            deepThinkActive = false
        )
        assertEquals(SparkAiModel.SPARK_CORE, coreRoute.selectedModel)
        assertEquals(GeminiConstants.FALLBACK_MODEL, coreRoute.restPrimaryModel)
        assertEquals(GeminiConstants.FIREBASE_FLASH_LITE_MODEL, coreRoute.firebasePrimaryModel)

        val deepThinkRoute = AiModelRouter.route(
            requestedModel = SparkAiModel.SPARK_CORE,
            intent = RequestIntent.NORMAL_CHAT,
            attachments = emptyList(),
            deepThinkActive = true
        )
        assertEquals(SparkAiModel.SPARK_PRO, deepThinkRoute.selectedModel)
        assertEquals(GeminiConstants.PRIMARY_MODEL, deepThinkRoute.restPrimaryModel)
        assertTrue(deepThinkRoute.reason.contains("Think Harder", ignoreCase = true))

        val visionRoute = AiModelRouter.route(
            requestedModel = SparkAiModel.SPARK_CORE,
            intent = RequestIntent.NORMAL_CHAT,
            attachments = listOf(
                ResolvedInlineAttachment(
                    name = "diagram.png",
                    mimeType = "image/png",
                    base64Data = "iVBORw0KGgo=",
                    sizeBytes = 64L
                )
            ),
            deepThinkActive = false
        )
        assertEquals(SparkAiModel.SPARK_PRO, visionRoute.selectedModel)
        assertTrue(visionRoute.requiresVision)
    }

    @Test
    fun chatViewModel_toggleThinkHarder_preservesBaseReasoningIntensity_andScopesCleanly() {
        val vm = ChatViewModel()
        vm.setReasoningIntensity(ReasoningIntensity.LOW, context)
        assertEquals(ReasoningIntensity.LOW, vm.reasoningIntensity.value)

        // Turning Think Harder ON should enable task-scoped Think Harder without clobbering base LOW intensity
        vm.toggleThinkHarderForCurrentTask(context)
        assertTrue(SparkThinkHarderStore.state.value.enabled)
        assertEquals(ReasoningIntensity.LOW, vm.reasoningIntensity.value)
        assertEquals(
            ReasoningIntensity.HIGH,
            SparkThinkHarderStore.state.value.resolveEffectiveIntensity(
                baseIntensity = vm.reasoningIntensity.value,
                model = SparkAiModel.SPARK_PRO
            )
        )

        // Turning Think Harder OFF restores effective reasoning back to base LOW cleanly
        vm.toggleThinkHarderForCurrentTask(context)
        assertFalse(SparkThinkHarderStore.state.value.enabled)
        assertEquals(ReasoningIntensity.LOW, vm.reasoningIntensity.value)
    }

    @Test
    fun generationStatus_accuratelyReflectsDeepThinkingVisualInspectionStreamingAndFailure() {
        val deepThinkingMsg = ChatMessage(
            id = "m_think",
            isUser = false,
            text = "",
            isStreaming = true,
            activityEvents = listOf(
                ActivityEvent(
                    conversationId = "c1",
                    researchTaskId = "t1",
                    agentName = "ReasoningEngine",
                    toolName = "deep_thinking",
                    operation = "Thinking deeply",
                    status = ExecutionStatus.RUNNING
                )
            )
        )
        val thinkStatus = resolveAuthoritativeGenerationStatus(deepThinkingMsg)
        assertTrue(thinkStatus is ChatGenerationStatus.DeepThinking)
        assertEquals("Thinking deeply", thinkStatus.label)

        val visualMsg = ChatMessage(
            id = "m_vis",
            isUser = false,
            text = "",
            isStreaming = true,
            activityEvents = listOf(
                ActivityEvent(
                    conversationId = "c1",
                    researchTaskId = "t1",
                    agentName = "VisualResearchEngine",
                    toolName = "visual_analysis",
                    operation = "Inspecting webpage visuals",
                    status = ExecutionStatus.RUNNING
                )
            )
        )
        val visualStatus = resolveAuthoritativeGenerationStatus(visualMsg)
        assertTrue(visualStatus is ChatGenerationStatus.VisualInspection)
        assertEquals("Inspecting webpage visuals", visualStatus.label)

        val streamingMsg = deepThinkingMsg.copy(
            text = "Here is the answer",
            activityEvents = listOf(
                deepThinkingMsg.activityEvents.first().copy(status = ExecutionStatus.COMPLETED)
            )
        )
        assertEquals(ChatGenerationStatus.Generating, resolveAuthoritativeGenerationStatus(streamingMsg))

        val failedMsg = streamingMsg.copy(errorText = "Network timeout")
        assertTrue(resolveAuthoritativeGenerationStatus(failedMsg) is ChatGenerationStatus.Failed)
    }

    @Test
    fun homeGreetingAndComposerCapabilities_behaveTruthfullyAcrossModes() {
        assertEquals("Good morning, Alex", SparkChatHomeGreetingHelper.buildGreeting("Alex", hourOfDay = 9))
        assertEquals("Good evening", SparkChatHomeGreetingHelper.buildGreeting("Guest", hourOfDay = 19))
        assertEquals("Hello", SparkChatHomeGreetingHelper.buildGreeting("", hourOfDay = 2))

        val normalCaps = SparkProviderCapabilityRegistry.resolve(SparkAiModel.SPARK_PRO, isPrivateSession = false)
        assertTrue(normalCaps.supportsThinkHarder)
        assertTrue(normalCaps.supportsWebSearch)

        val privateCaps = SparkProviderCapabilityRegistry.resolve(SparkAiModel.SPARK_PRO, isPrivateSession = true)
        assertFalse(privateCaps.supportsThinkHarder)
        assertFalse(privateCaps.supportsWebSearch)
        assertNotNull(privateCaps.unavailableReason)

        assertEquals(
            SparkComposerModeVisualState.COMBINED,
            resolveComposerModeVisualState(isThinkHarderActive = true, isWebSearchActive = true)
        )
    }
}
