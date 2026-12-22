package com.example.data.aera

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Low-latency external AI client for Aera Chat & Aera Voice Calls.
 *
 * Security:
 * - Never hardcodes any API key in source code or APKs.
 * - Uses the user-configured key from Aera Settings (stored privately on device)
 *   or an optional custom backend proxy URL.
 */
class AeraAiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    sealed class AiResult {
        data class Success(val text: String, val model: String, val latencyMs: Long) : AiResult()
        data class Error(val message: String, val isAuthOrQuota: Boolean = false) : AiResult()
    }

    suspend fun generateReply(
        apiKey: String,
        model: String,
        agentName: String,
        userText: String,
        history: List<Pair<Boolean, String>>,
        projectContext: String,
        voiceMode: Boolean
    ): AiResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext AiResult.Error(
                "No Aera API key configured. Open Aera Settings → AI Backend to add your Gemini API key securely on device.",
                isAuthOrQuota = true
            )
        }
        val cleanModel = model.trim().ifBlank { DEFAULT_FAST_MODEL }
        val startMs = System.currentTimeMillis()

        val systemPrompt = buildString {
            append("You are $agentName, a warm, fast, helpful personal assistant inside the Spark AI Android app. ")
            append("Match the user's language (Hindi, Hinglish, or English). ")
            if (voiceMode) {
                append("This is a live voice call: keep replies crisp, natural, conversational, and concise (1-3 short sentences max, no markdown bullets, no emojis). ")
            } else {
                append("Be concise, practical, and clear. ")
            }
            if (projectContext.isNotBlank()) {
                append("Verified local project snapshot: $projectContext")
            }
        }

        val contents = JSONArray().apply {
            history.takeLast(8).forEach { (isUser, text) ->
                if (text.isNotBlank()) {
                    put(
                        JSONObject().apply {
                            put("role", if (isUser) "user" else "model")
                            put("parts", JSONArray().put(JSONObject().put("text", text)))
                        }
                    )
                }
            }
            put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", userText)))
                }
            )
        }

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", contents)
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.65)
                    put("maxOutputTokens", if (voiceMode) 180 else 512)
                }
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$cleanKey"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val code = response.code
                    val errMsg = runCatching {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                    val friendly = when (code) {
                        400, 401, 403 -> "API key rejected or invalid (HTTP $code). ${errMsg ?: "Check Aera Settings → AI Backend."}"
                        429 -> "Quota or rate limit reached (HTTP 429). Try again shortly."
                        else -> "Aera backend error (HTTP $code). ${errMsg ?: ""}".trim()
                    }
                    return@withContext AiResult.Error(friendly, isAuthOrQuota = code in listOf(401, 403, 429))
                }

                val root = JSONObject(rawBody)
                val replyText = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                    .orEmpty()

                if (replyText.isBlank()) {
                    AiResult.Error("Empty reply returned by model ($cleanModel).")
                } else {
                    AiResult.Success(
                        text = replyText,
                        model = cleanModel,
                        latencyMs = System.currentTimeMillis() - startMs
                    )
                }
            }
        }.getOrElse { err ->
            AiResult.Error("Network error: ${err.message ?: "could not reach AI backend"}")
        }
    }

    companion object {
        const val DEFAULT_FAST_MODEL = "gemini-2.5-flash"
        val SUGGESTED_MODELS = listOf(
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-2.5-pro"
        )
    }
}
