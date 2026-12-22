package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.gemini.*
import com.google.firebase.ai.type.TextPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Drives the app's Firebase request/stream reducer. The SDK transport alone is replaced. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkStudioChatTest {
    private fun configValue(turn: FirebaseTurn, name: String): Any? =
        turn.generation.javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(turn.generation)

    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun replies(
        model: SparkAiModel = SparkAiModel.SPARK_PRO,
        researched: Boolean = false, source: FirebaseTextSource
    ) = GeminiRestClient(ctx, source).firebaseResponse(
        listOf(ConversationTurn(true, "Hi")), "Spark chat", model, ReasoningIntensity.HIGH, researched
    )

    @Test fun ordinaryAndPrivateTextUseGeminiAndOnlyCompleteAfterAnAnswer() = runBlocking {
        SparkAiModel.entries.forEach { model ->
            val events = replies(model) { request ->
                assertEquals("gemini-2.5-flash-lite", request.model)
                assertEquals("Spark chat", request.system)
                assertEquals("user", request.messages.single().role)
                assertEquals("Hi", request.messages.single().parts.filterIsInstance<TextPart>().single().text)
                assertNull(request.tools)
                assertTrue((configValue(request, "maxOutputTokens") as Int) > ReasoningIntensity.HIGH.thinkingBudgetTokens)
                flowOf("Hel", "", "lo")
            }.toList()
            assertEquals(listOf("Hel", "Hello"), events.filterIsInstance<GeminiStreamEvent.TextChunk>().map { it.accumulatedText })
            val result = events.last() as GeminiStreamEvent.Completed
            assertEquals("Hello", result.fullText)
            assertFalse(result.usedWebSearch)
            assertTrue(result.searchQueries.isEmpty())
        }
    }

    @Test fun unsupportedThinkingRetriesOnceAndKeepsTheSameModelAndWebEvidence() = runBlocking {
        val attempts = mutableListOf<FirebaseTurn>()
        val results = replies(researched = true) { turn ->
            attempts.add(turn)
            if (attempts.size == 1) flow { throw Exception("400 invalid thinking_budget") } else flowOf("Result")
        }.toList()
        assertEquals(2, attempts.size)
        assertEquals(attempts.first().model, attempts.last().model)
        assertNotNull(configValue(attempts.first(), "thinkingConfig"))
        assertNull(configValue(attempts.last(), "thinkingConfig"))
        assertSame(attempts.first().messages, attempts.last().messages)
        assertEquals(1, results.filterIsInstance<GeminiStreamEvent.CapabilityNotice>().size)
        assertTrue((results.last() as GeminiStreamEvent.Completed).usedWebSearch)
    }

    @Test fun accessQuotaSafetyBlankAndMidStreamFailuresNeverRepeatOrLeakDetails() = runBlocking {
        val cases = listOf(
            "403 Requests from this Android app are blocked" to SparkChatFailure.Reason.ACCESS,
            "429 Too many requests" to SparkChatFailure.Reason.QUOTA,
            "SAFETY blocked" to SparkChatFailure.Reason.SAFETY,
            "404 Model unavailable" to SparkChatFailure.Reason.MODEL,
            "400 invalid thinking_budget after response" to SparkChatFailure.Reason.INPUT,
            "" to SparkChatFailure.Reason.EMPTY
        )
        cases.forEach { (message, reason) ->
            var calls = 0
            val result = runCatching {
                replies {
                    calls++
                    flow {
                        if ("after response" in message) emit("partial")
                        if (message.isNotEmpty()) throw Exception("$message diagnostic_value")
                        emit("   ")
                    }
                }.toList()
            }.exceptionOrNull()
            assertEquals(1, calls)
            assertTrue(result is SparkChatFailure)
            assertEquals(reason, (result as SparkChatFailure).reason)
            assertFalse(result.message.orEmpty().contains("diagnostic_value"))
        }
    }

    @Test fun cancellationAndCollectorFailuresRemainTransparent() = runBlocking {
        val error = CancellationException("user stopped")
        assertSame(error, runCatching {
            replies { flow { throw error } }.toList()
        }.exceptionOrNull())
        val closed = IllegalStateException("collector closed")
        assertSame(closed, runCatching { replies { flowOf("Hi") }.collect { throw closed } }.exceptionOrNull())
    }

    @Test fun typedFirebaseFailuresKeepTheirCategoryEvenWithoutEnglishDiagnostics() {
        val types = mapOf(
            "APINotConfiguredException" to SparkChatFailure.Reason.SETUP,
            "ServiceDisabledException" to SparkChatFailure.Reason.SETUP,
            "InvalidAPIKeyException" to SparkChatFailure.Reason.ACCESS,
            "PermissionMissingException" to SparkChatFailure.Reason.ACCESS,
            "QuotaExceededException" to SparkChatFailure.Reason.QUOTA,
            "ContentBlockedException" to SparkChatFailure.Reason.SAFETY
        )
        for ((name, reason) in types) {
            val error = Class.forName("com.google.firebase.ai.type." + name)
                .getDeclaredConstructor(String::class.java, Throwable::class.java)
                .newInstance("private payload", null) as Throwable
            val translated = SparkChatFailure.from(Exception("400 invalid thinking_budget", error))
            assertEquals(name, reason, translated.reason)
            assertFalse(translated.message.orEmpty().contains("private payload"))
            assertFalse(SparkChatFailure.retryWithoutThinking(error))
        }
    }

    @Test fun retryIgnoresOrphanedResponsesAndDoesNotInventAPrompt() {
        val client = GeminiRestClient(ctx)
        val user = ConversationTurn(true, "A real question")
        val model = ConversationTurn(false, "Answer from an earlier turn")
        val result = client.buildFirebaseFallbackContents(
            listOf(model, user, ConversationTurn(false, "  ")), false)
        assertEquals(listOf("user"), result.map { it.role })
        assertEquals("A real question", result.single().parts.filterIsInstance<TextPart>().single().text)
        for (turns in listOf(emptyList(), listOf(model), listOf(user, model))) {
            val failure = assertThrows(SparkChatFailure::class.java) {
                client.buildFirebaseFallbackContents(turns, false)
            }
            assertEquals(SparkChatFailure.Reason.INPUT, failure.reason)
        }
    }
}
