package com.example.data.gemini

import com.example.data.chat.ChatErrorCategory
import com.example.data.chat.ClassifiedChatError
import com.google.firebase.ai.type.APINotConfiguredException
import com.google.firebase.ai.type.ContentBlockedException
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.InvalidLocationException
import com.google.firebase.ai.type.PermissionMissingException
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale

/** Only these static messages may leave the provider boundary, including activity logs. */
class SparkChatFailure(val reason: Reason) : Exception(reason.detail) {
    enum class Reason(val detail: String, val retry: Boolean = true) {
        SAFETY("Gemini blocked this request. Try a different question.", false),
        ACCESS("Firebase AI access was denied. Check AI Logic, app restrictions and App Check.", false),
        MODEL("Gemini 2.5 Flash-Lite is unavailable for this project. Check model access.", false),
        LOCATION("Gemini is unavailable in the current region.", false),
        QUOTA("Gemini's usage limit was reached. Try again after the limit resets."),
        SETUP("Enable Firebase AI Logic and the Gemini Developer API for this Firebase project.", false),
        SESSION("Your Spark session expired. Sign in again."),
        CONNECTION("The connection to Gemini failed. Check your connection and retry."),
        TIMEOUT("Gemini took too long to reply. Please retry."),
        INPUT("Gemini couldn't read this request. Try a shorter message or smaller file."),
        TRUNCATED("Gemini reached the response limit. Ask for a shorter answer or split the request."),
        EMPTY("Gemini returned no text. Retry or rephrase your question."),
        TEMPORARY("Gemini is temporarily unavailable. Please retry shortly."),
        RELAY("The chat server couldn't complete that request. Check server access and quota."),
        UNKNOWN("Gemini couldn't process the request. Retry or check Firebase AI Logic.")
    }

    fun classified() = ClassifiedChatError(
        category = when (reason) {
            Reason.ACCESS, Reason.SETUP, Reason.SESSION -> ChatErrorCategory.AUTHENTICATION_REQUIRED
            Reason.QUOTA -> ChatErrorCategory.QUOTA_EXHAUSTED
            Reason.CONNECTION, Reason.TIMEOUT -> ChatErrorCategory.NETWORK_UNAVAILABLE
            Reason.MODEL, Reason.LOCATION, Reason.TEMPORARY -> ChatErrorCategory.MODEL_UNAVAILABLE
            Reason.INPUT -> ChatErrorCategory.INVALID_ATTACHMENT
            else -> ChatErrorCategory.SERVER_ERROR
        },
        userTitle = "Spark",
        userMessage = reason.detail,
        isRetryable = reason.retry
    )

    companion object {
        private fun diagnostic(e: Throwable): String =
            generateSequence(e) { it.cause }.take(5).joinToString(" ") {
                it.javaClass.simpleName + " " + it.message.orEmpty().take(3000)
            }.lowercase(Locale.ROOT)

        fun from(e: Throwable): SparkChatFailure {
            if (e is SparkChatFailure) return e
            // SDK errors are sometimes localized and lack an HTTP status. Prefer
            // their stable types over words and numbers in provider diagnostics.
            val chain = generateSequence(e) { it.cause }.take(5).toList()
            if (chain.any { it is ContentBlockedException || it is PromptBlockedException })
                return SparkChatFailure(Reason.SAFETY)
            for (cause in chain) {
                val reason = when (cause) {
                    is SparkChatFailure -> return cause
                    is APINotConfiguredException, is ServiceDisabledException -> Reason.SETUP
                    is InvalidAPIKeyException, is PermissionMissingException -> Reason.ACCESS
                    is UnsupportedUserLocationException, is InvalidLocationException -> Reason.LOCATION
                    is QuotaExceededException -> Reason.QUOTA
                    is RequestTimeoutException, is SocketTimeoutException -> Reason.TIMEOUT
                    is ResponseStoppedException -> when (cause.response.candidates.firstOrNull()?.finishReason?.name) {
                        "MAX_TOKENS" -> Reason.TRUNCATED
                        "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "RECITATION", "SPII", "IMAGE_SAFETY" -> Reason.SAFETY
                        else -> null
                    }
                    else -> null
                }
                if (reason != null) return SparkChatFailure(reason)
            }
            val hint = diagnostic(e)
            fun has(vararg values: String) = values.any { it in hint }
            return SparkChatFailure(when {
                has("safety", "promptblockedexception", "contentblockedexception", "prohibited", "harmcategory", "recitation", "blocked by the safety") -> Reason.SAFETY
                has("unsupported user location", "user location is not supported", "unsupported region") -> Reason.LOCATION
                has("api has not been used", "service_disabled", "api is disabled", "firebase ai logic sdk has not", "enable the firebase") -> Reason.SETUP
                has("429", "resource_exhausted", "resource exhausted", "quota", "billing", "rate limit", "too many requests") -> Reason.QUOTA
                has("appcheck", "app check", "permission_denied", "permission denied", "403", "api key", "forbidden") -> Reason.ACCESS
                has("401", "unauthenticated") -> Reason.SESSION
                has("404", "not_found", "not found", "model unavailable", "unsupported model") -> Reason.MODEL
                has("400", "413", "invalid_argument", "invalid argument", "too large") -> Reason.INPUT
                has("500", "502", "503", "overloaded", "unavailable") -> Reason.TEMPORARY
                has("timed out", "timeout", "deadline_exceeded") -> Reason.TIMEOUT
                e is IOException || has("unknownhost", "network", "connection", "unable to resolve") -> Reason.CONNECTION
                else -> Reason.UNKNOWN
            })
        }

        fun retryWithoutThinking(e: Throwable): Boolean {
            if (from(e).reason != Reason.INPUT) return false
            val hint = diagnostic(e)
            return "thinking" in hint || "thinking_budget" in hint
        }
    }
}
