package com.example.data.chat

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

enum class ChatErrorCategory {
    NETWORK_UNAVAILABLE,
    AUTHENTICATION_REQUIRED,
    RATE_LIMITED,
    QUOTA_EXHAUSTED,
    INVALID_ATTACHMENT,
    MODEL_UNAVAILABLE,
    SERVER_ERROR
}

data class ClassifiedChatError(
    val category: ChatErrorCategory,
    val userTitle: String,
    val userMessage: String,
    val primaryActionLabel: String = "Retry",
    val isRetryable: Boolean = true
)

/**
 * Maps raw API/network/model exceptions into clean, actionable, user-facing error states.
 * Never exposes stack traces, API keys, bearer tokens, or raw JSON error dumps to the UI.
 */
object ChatErrorClassifier {

    fun classify(rawMessage: String?, throwable: Throwable? = null): ClassifiedChatError {
        if (throwable is com.example.data.gemini.SparkChatFailure) return throwable.classified()
        val combined = buildString {
            if (!rawMessage.isNullOrBlank()) append(rawMessage).append(' ')
            if (throwable?.message != null) append(throwable.message)
        }.lowercase(Locale.US)

        return when {
            throwable is UnknownHostException ||
                throwable is SocketTimeoutException ||
                (throwable is IOException && (combined.contains("unable to resolve") || combined.contains("timeout") || combined.contains("offline"))) ||
                combined.contains("no internet") ||
                combined.contains("network unavailable") ||
                combined.contains("failed to connect") ||
                combined.contains("unable to resolve host") ||
                combined.contains("offline") -> ClassifiedChatError(
                category = ChatErrorCategory.NETWORK_UNAVAILABLE,
                userTitle = "No internet connection",
                userMessage = "Check your connection and tap Retry to continue.",
                primaryActionLabel = "Retry",
                isRetryable = true
            )

            combined.contains("401") ||
                combined.contains("403") ||
                combined.contains("unauthenticated") ||
                combined.contains("app check") ||
                combined.contains("sign in required") ||
                combined.contains("permission_denied") ||
                combined.contains("api key not valid") -> ClassifiedChatError(
                category = ChatErrorCategory.AUTHENTICATION_REQUIRED,
                userTitle = "Authentication required",
                userMessage = "Your session needs to be refreshed or signed in again before Spark can respond.",
                primaryActionLabel = "Retry",
                isRetryable = true
            )

            combined.contains("429") ||
                combined.contains("rate limit") ||
                combined.contains("too many requests") -> ClassifiedChatError(
                category = ChatErrorCategory.RATE_LIMITED,
                userTitle = "Too many requests",
                userMessage = "Spark is receiving high traffic right now. Wait a few seconds and try again.",
                primaryActionLabel = "Retry",
                isRetryable = true
            )

            combined.contains("quota") ||
                combined.contains("resource_exhausted") ||
                combined.contains("billing") ||
                combined.contains("daily limit") -> ClassifiedChatError(
                category = ChatErrorCategory.QUOTA_EXHAUSTED,
                userTitle = "API quota reached",
                userMessage = "Your current AI usage quota has been reached. Try again later or switch models.",
                primaryActionLabel = "Retry",
                isRetryable = false
            )

            combined.contains("attachment") ||
                combined.contains("unsupported mime") ||
                combined.contains("invalid image") ||
                combined.contains("payload too large") ||
                combined.contains("file too large") ||
                combined.contains("413") -> ClassifiedChatError(
                category = ChatErrorCategory.INVALID_ATTACHMENT,
                userTitle = "Attachment could not be processed",
                userMessage = "Try a smaller file or a supported image, PDF, or text format.",
                primaryActionLabel = "Try again",
                isRetryable = false
            )

            combined.contains("model not found") ||
                combined.contains("model unavailable") ||
                combined.contains("503") ||
                combined.contains("overloaded") -> ClassifiedChatError(
                category = ChatErrorCategory.MODEL_UNAVAILABLE,
                userTitle = "Model temporarily unavailable",
                userMessage = "The selected model is briefly unavailable. Retry in a moment or switch to Spark Auto.",
                primaryActionLabel = "Retry",
                isRetryable = true
            )

            else -> ClassifiedChatError(
                category = ChatErrorCategory.SERVER_ERROR,
                userTitle = "Something went wrong",
                userMessage = "Spark couldn't complete this response right now. Tap Retry to try again.",
                primaryActionLabel = "Retry",
                isRetryable = true
            )
        }
    }

    fun toCleanInlineMessage(rawMessage: String?, throwable: Throwable? = null): String {
        val c = classify(rawMessage, throwable)
        return "${c.userTitle}. ${c.userMessage}"
    }
}
