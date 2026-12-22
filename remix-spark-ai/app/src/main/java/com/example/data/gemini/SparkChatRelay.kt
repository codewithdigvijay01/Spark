package com.example.data.gemini

import com.example.data.taskspine.SparkTaskSpineClient
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONArray
import org.json.JSONObject

/** Optional, individually confirmed retry for an eligible failed text turn.
 * No saved memory, earlier turns, tools, attachments or system prompts enter the relay.
 */
object SparkChatRelay {
    private const val MODEL = "google/gemini-2.5-flash-lite"

    fun eligible(error: String?): Boolean {
        val causes = setOf(SparkChatFailure.Reason.SETUP, SparkChatFailure.Reason.ACCESS,
            SparkChatFailure.Reason.MODEL, SparkChatFailure.Reason.TEMPORARY)
        return !error.isNullOrBlank() && causes.any { error == "Spark. " + it.detail } &&
            SparkTaskSpineClient.studioEndpoint() != null && !GeminiRestClient.isTeenSafeguardsActive()
    }

    suspend fun available(): Boolean {
        val uid = Firebase.auth.currentUser?.takeIf { !it.isAnonymous }?.uid ?: return false
        val status = try {
            SparkTaskSpineClient.studioRequest(uid, "chat/status")
        } catch (e: SparkTaskSpineClient.StudioHttpException) {
            // Existing Studio 3 deployments predate the independent availability route.
            if (e.code != 404 || e.message?.contains("application/json") != true) throw e
            SparkTaskSpineClient.studioRequest(uid, "models")
        }
        val models = status.getJSONArray("models")
        return status.optBoolean("chat") && status.getDouble("chatCap") <= 0.01 &&
            (0 until models.length()).any {
                val entry = models.getJSONObject(it)
                entry.getString("id") == MODEL && entry.optBoolean("enabled")
            }
    }

    fun confirmedRetry(text: String): Flow<GeminiStreamEvent> = flow {
        if (text.isBlank() || text.length > 16000 || GeminiRestClient.isTeenSafeguardsActive()) {
            throw SparkChatFailure(SparkChatFailure.Reason.INPUT)
        }
        val uid = Firebase.auth.currentUser?.takeIf { !it.isAnonymous }?.uid
            ?: throw SparkChatFailure(SparkChatFailure.Reason.SESSION)
        val answer = try {
            val payload = JSONObject().put("allowPaid", true).put("turns",
                JSONArray().put(JSONObject().put("role", "user").put("text", text)))
            val result = SparkTaskSpineClient.studioRequest(uid, "chat", payload)
            require(result.getString("model") == MODEL)
            result.getString("text").trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SparkTaskSpineClient.StudioHttpException) {
            throw SparkChatFailure(when (e.code) {
                401 -> SparkChatFailure.Reason.SESSION
                413, 422 -> SparkChatFailure.Reason.INPUT
                429 -> SparkChatFailure.Reason.QUOTA
                else -> SparkChatFailure.Reason.RELAY
            })
        } catch (_: Exception) {
            throw SparkChatFailure(SparkChatFailure.Reason.RELAY)
        }
        if (answer.isBlank()) throw SparkChatFailure(SparkChatFailure.Reason.EMPTY)
        emit(GeminiStreamEvent.TextChunk(answer, answer, emptyList(), emptyList()))
        emit(GeminiStreamEvent.Completed(answer, emptyList(), emptyList(), false))
    }
}
