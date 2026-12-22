package com.example.data.privacy

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow

sealed interface PrivateChatStreamEvent {
    data class Delta(val accumulatedText: String) : PrivateChatStreamEvent
    data class Completed(val finalText: String) : PrivateChatStreamEvent
    data class Failure(val message: String) : PrivateChatStreamEvent
}

/**
 * Stateless network gateway for Private Session.
 *
 * Isolation guarantees:
 * - Zero Room DAO reads or writes
 * - Zero Firestore / Firebase Storage reads or writes
 * - Zero SparkMemoryEngine / Persona / Workspace / Custom-Instructions injection
 * - Zero Web Search tool attachment (`webSearchEnabled = false`)
 * - Zero SparkReliabilityMonitor / Analytics event or prompt logging
 * - Sends ONLY the current volatile Private Session turn history over TLS (HTTPS)
 */
object PrivateChatRepository {

    @VisibleForTesting
    @Volatile
    internal var streamFactoryForTesting: ((Context, List<ConversationTurn>) -> Flow<GeminiStreamEvent>)? = null

    fun buildStatelessHistory(messages: List<SparkPrivateMessage>): List<ConversationTurn> =
        messages
            .asSequence()
            .filter { it.errorText == null && it.text.isNotBlank() }
            .toList()
            .takeLast(GeminiConstants.MAX_CONTEXT_MESSAGES)
            .map { msg ->
                ConversationTurn(
                    isUser = msg.isUser,
                    text = msg.text,
                    inlineAttachments = emptyList()
                )
            }

    fun streamStatelessReply(
        context: Context,
        conversationMessages: List<SparkPrivateMessage>
    ): Flow<PrivateChatStreamEvent> = flow {
        val appCtx = context.applicationContext ?: context
        val turns = buildStatelessHistory(conversationMessages)
        val rawFlow = streamFactoryForTesting?.invoke(appCtx, turns)
            ?: GeminiRestClient(appCtx).streamChat(
                historyLast20 = turns,
                selectedTool = null,
                webSearchEnabled = false,
                extraSystemInstruction = null,
                selectedModel = SparkAiModel.SPARK_PRO,
                reasoningIntensity = ReasoningIntensity.MEDIUM,
                hasPreFetchedWebContext = false
            )

        var lastAccumulated = ""
        rawFlow
            .catch { throwable ->
                if (throwable is CancellationException) throw throwable
                val safeMsg = throwable.message
                    ?.takeIf { it.isNotBlank() }
                    ?: "Could not reach Gemini. Check your connection and try again."
                emit(PrivateChatStreamEvent.Failure(safeMsg))
            }
            .collect { event ->
                when (event) {
                    is GeminiStreamEvent.TextChunk -> {
                        lastAccumulated = event.accumulatedText
                        emit(PrivateChatStreamEvent.Delta(event.accumulatedText))
                    }
                    is GeminiStreamEvent.Completed -> {
                        val finalOut = event.fullText.ifBlank { lastAccumulated }
                        emit(PrivateChatStreamEvent.Completed(finalOut))
                    }
                    is GeminiStreamEvent.SearchingWeb,
                    is GeminiStreamEvent.ThoughtChunk,
                    is GeminiStreamEvent.CapabilityNotice -> {
                        // Intentionally ignored in minimal stateless Private Session
                    }
                }
            }
    }
}
