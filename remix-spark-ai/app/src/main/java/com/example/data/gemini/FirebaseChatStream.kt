package com.example.data.gemini

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerationConfig
import com.google.firebase.ai.type.SafetySetting
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** The Firebase SDK manages access. The client never takes an AI provider key. */
internal data class FirebaseTurn(
    val model: String,
    val system: String,
    val messages: List<Content>,
    val generation: GenerationConfig,
    val safety: List<SafetySetting>?,
    val tools: List<Tool>?
)

internal fun interface FirebaseTextSource {
    fun stream(turn: FirebaseTurn): Flow<String>
}

internal object FirebaseSdkText : FirebaseTextSource {
    override fun stream(turn: FirebaseTurn): Flow<String> {
        val model = Firebase.ai.generativeModel(
            modelName = turn.model,
            generationConfig = turn.generation,
            safetySettings = turn.safety,
            systemInstruction = content { text(turn.system) },
            tools = turn.tools
        )
        return model.generateContentStream(turn.messages).map { response ->
            val finish = response.candidates.firstOrNull()?.finishReason?.name
            if (response.promptFeedback?.blockReason != null ||
                finish in setOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "RECITATION", "SPII", "IMAGE_SAFETY")) {
                throw SparkChatFailure(SparkChatFailure.Reason.SAFETY)
            }
            if (finish == "MAX_TOKENS") throw SparkChatFailure(SparkChatFailure.Reason.TRUNCATED)
            response.text.orEmpty()
        }
    }
}

/**
 * Single text stream for ordinary, private and device-assisted conversations.
 * Only a rejected thinking parameter is retried, and only before any output.
 * Flow.catch stays upstream so subscriber exceptions and cancellation propagate.
 */
internal fun firebaseChatEvents(
    intensity: ReasoningIntensity,
    researched: Boolean,
    transport: FirebaseTextSource,
    turn: (withThinking: Boolean) -> FirebaseTurn
): Flow<GeminiStreamEvent> = flow {
    val output = StringBuilder()
    var withThinking = intensity.thinkingBudgetTokens > 0
    var notice: String? = null
    while (true) {
        currentCoroutineContext().ensureActive()
        var retry = false
        flow { emitAll(transport.stream(turn(withThinking))) }
            .catch { error ->
                if (error is CancellationException || error !is Exception) throw error
                if (output.isEmpty() && withThinking && SparkChatFailure.retryWithoutThinking(error)) {
                    retry = true
                } else throw SparkChatFailure.from(error)
            }.collect { delta ->
                currentCoroutineContext().ensureActive()
                if (delta.isNotEmpty()) {
                    output.append(delta)
                    emit(GeminiStreamEvent.TextChunk(delta, output.toString(), emptyList(), emptyList()))
                }
            }
        if (!retry) break
        withThinking = false
        if (intensity == ReasoningIntensity.HIGH) {
            notice = "Extended thinking was unavailable. Continuing with the standard Gemini configuration."
            emit(GeminiStreamEvent.CapabilityNotice(
                "FIREBASE_THINKING_FALLBACK", notice, intensity, ReasoningIntensity.MEDIUM
            ))
        }
    }
    if (output.isBlank()) throw SparkChatFailure(SparkChatFailure.Reason.EMPTY)
    emit(GeminiStreamEvent.Completed(output.toString(), emptyList(), emptyList(), researched, notice))
}
