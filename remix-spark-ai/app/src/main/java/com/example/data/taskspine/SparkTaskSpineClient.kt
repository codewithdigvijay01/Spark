package com.example.data.taskspine

import android.content.Context
import com.example.data.agent.SparkCloudCodingWorkspaceClient
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.remoteconfig.remoteConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Step 2 (Phase B) — Authenticated HTTP + SSE Client for the Spark Core Shared Task Spine.
 *
 * Contract endpoints (used by Phase C Vibe Coding workers & Phase D Web Research workers):
 * - POST   /v1/tasks                         (Idempotency-Key + Bearer Firebase ID token)
 * - GET    /v1/tasks/{taskId}
 * - POST   /v1/tasks/{taskId}/cancel
 * - GET    /v1/tasks/{taskId}/events?afterSeq={seq}   (text/event-stream + Last-Event-ID)
 *
 * When no hosted HTTPS endpoint is configured, every method returns
 * [SparkBackendAvailability.UNAVAILABLE] truthfully — never simulating remote runs.
 */
object SparkTaskSpineClient {

    private const val PREFS_NAME = "spark_core_task_spine"
    private const val KEY_BASE_URL = "spark_core_base_url"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .readTimeout(25, TimeUnit.SECONDS) // Studio sends a heartbeat every 10 seconds
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val restClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    fun getConfiguredEndpoint(context: Context): String? {
        val own = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BASE_URL, null)
            ?.trim()
            .orEmpty()
        if (own.startsWith("https://", ignoreCase = true) && own.length > 10) {
            return own.trimEnd('/')
        }
        return SparkCloudCodingWorkspaceClient.getConfiguredEndpoint(context)?.trimEnd('/')
    }

    fun setConfiguredEndpoint(context: Context, endpointUrl: String?) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val clean = endpointUrl?.trim().orEmpty()
        if (clean.startsWith("https://", ignoreCase = true) && clean.length > 10) {
            prefs.edit().putString(KEY_BASE_URL, clean.trimEnd('/')).apply()
        } else {
            prefs.edit().remove(KEY_BASE_URL).apply()
        }
    }

    fun getConfiguredHost(context: Context): String? {
        val url = getConfiguredEndpoint(context) ?: return null
        return runCatching { URI(url).host }.getOrNull()
    }

    fun availability(context: Context): SparkBackendAvailability =
        if (getConfiguredEndpoint(context) != null) {
            SparkBackendAvailability.CONFIGURED
        } else {
            SparkBackendAvailability.UNAVAILABLE
        }

    private suspend fun resolveBearerHeader(): String? {
        return runCatching {
            val user = Firebase.auth.currentUser ?: return null
            if (user.isAnonymous) return null
            val token = user.getIdToken(false).await()?.token ?: return null
            "Bearer $token"
        }.getOrNull()
    }

    suspend fun createRemoteTask(
        context: Context,
        request: RemoteTaskCreateRequest
    ): SparkBackendCallResult<String> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredEndpoint(context)
            ?: return@withContext SparkBackendCallResult(
                availability = SparkBackendAvailability.UNAVAILABLE,
                errorMessage = "Spark Core backend URL is not configured."
            )

        runCatching {
            val payload = JSONObject().apply {
                put("taskId", request.taskId)
                put("conversationId", request.conversationId)
                request.projectId?.let { put("projectId", it) }
                put("type", request.type.wireName)
                put("prompt", request.prompt)
                put("modelId", request.modelId)
                put("reasoningLevel", request.reasoningLevel)
                val meta = JSONObject()
                request.metadata.forEach { (k, v) -> meta.put(k, v) }
                put("metadata", meta)
            }.toString()

            val builder = Request.Builder()
                .url("$baseUrl/v1/tasks")
                .header("Accept", "application/json")
                .header("Idempotency-Key", request.idempotencyKey.ifBlank { request.taskId })
                .post(payload.toRequestBody(JSON_MEDIA))
            resolveBearerHeader()?.let { builder.header("Authorization", it) }

            restClient.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    SparkBackendCallResult(
                        availability = SparkBackendAvailability.CONFIGURED,
                        httpCode = resp.code,
                        errorMessage = "Remote task creation failed (HTTP ${resp.code}): ${body.take(300)}"
                    )
                } else {
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val remoteId = json?.optString("backendTaskId")
                        ?.takeIf { it.isNotBlank() }
                        ?: json?.optString("taskId")?.takeIf { it.isNotBlank() }
                        ?: request.taskId
                    SparkBackendCallResult(
                        availability = SparkBackendAvailability.CONFIGURED,
                        value = remoteId,
                        httpCode = resp.code
                    )
                }
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            SparkBackendCallResult(
                availability = SparkBackendAvailability.CONFIGURED,
                errorMessage = "Remote task request failed: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    suspend fun cancelRemoteTask(
        context: Context,
        backendTaskId: String,
        reason: String = "Cancelled by user"
    ): SparkBackendCallResult<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredEndpoint(context)
            ?: return@withContext SparkBackendCallResult(
                availability = SparkBackendAvailability.UNAVAILABLE,
                errorMessage = "Spark Core backend URL is not configured."
            )

        runCatching {
            val payload = JSONObject().put("reason", reason).toString()
            val builder = Request.Builder()
                .url("$baseUrl/v1/tasks/$backendTaskId/cancel")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA))
            resolveBearerHeader()?.let { builder.header("Authorization", it) }

            restClient.newCall(builder.build()).execute().use { resp ->
                SparkBackendCallResult(
                    availability = SparkBackendAvailability.CONFIGURED,
                    value = resp.isSuccessful,
                    httpCode = resp.code,
                    errorMessage = if (resp.isSuccessful) null else "HTTP ${resp.code}"
                )
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            SparkBackendCallResult(
                availability = SparkBackendAvailability.CONFIGURED,
                value = false,
                errorMessage = err.message ?: err.javaClass.simpleName
            )
        }
    }

    // Only a release or an operator can select the host that receives a Firebase ID token.
    private fun configuredOrigin(): String {
        val candidate = com.example.BuildConfig.SPARK_STUDIO_URL.ifBlank {
            runCatching { Firebase.remoteConfig.getString("spark_studio_url") }.getOrDefault("")
        }
        return candidate.trim()
    }

    fun studioEndpoint(): String? = validatedStudioUrl(configuredOrigin())

    internal fun setupIssue(candidate: String = configuredOrigin()): String {
        val host = runCatching { URI(candidate).host?.lowercase(java.util.Locale.ROOT) }.getOrNull()
        return when {
            candidate.isBlank() -> "Set spark_studio_url to the approved API origin in Firebase Remote Config."
            host != null && previewHost(host) -> "Private preview blocked ($host). It serves a web console. Use the Android API origin."
            else -> "Invalid spark_studio_url. Use the HTTPS origin only, without /console, /v1, a query or a fragment."
        }
    }

    private fun previewHost(host: String): Boolean {
        return host == "preview.chatgpt.site" || host.endsWith(".preview.chatgpt.site")
    }

    internal fun validatedStudioUrl(value: String): String? {
        val base = value.trim().trimEnd('/')
        if (!SparkCloudCodingWorkspaceClient.isValidPublicHttpsUrl(base)) return null
        val uri = runCatching { URI(base) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(java.util.Locale.ROOT) ?: return null
        // ID tokens must never be sent to numeric, local, or user-controlled hosts.
        if (previewHost(host) || !uri.rawPath.isNullOrEmpty()) return null
        val labels = host.split('.')
        if (labels.size < 2 || host.length > 253 || labels.any { it.length !in 1..63 }) return null
        if (!labels.last().matches(Regex("[a-z]{2,63}")) ||
            labels.last() in setOf("local", "internal", "localhost", "home", "invalid", "onion", "lan", "test")) return null
        return base.takeIf {
            uri.userInfo == null && uri.rawQuery == null && uri.fragment == null &&
                uri.port in listOf(-1, 443) && uri.normalize() == uri && '%' !in base && '\\' !in base
        }
    }

    private suspend fun studioBearer(uid: String): String {
        val user = Firebase.auth.currentUser?.takeIf { it.uid == uid && !it.isAnonymous }
            ?: throw IOException("Sign in to Spark to use the cloud workspace.")
        val token = user.getIdToken(false).await().token
            ?: throw IOException("Sign in to Spark again.")
        if (Firebase.auth.currentUser?.uid != uid) throw CancellationException("Account changed")
        return "Bearer $token"
    }

    private val studioClient by lazy {
        restClient.newBuilder().readTimeout(120, TimeUnit.SECONDS).callTimeout(130, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false).build()
    }

    suspend fun studioRequest(
        uid: String, route: String, payload: JSONObject? = null, key: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        studioPacket(uid, route, payload, key).json(if (payload == null) route else "POST/$route")
    }

    internal suspend fun discovery(uid: String, route: String): Pair<JSONObject, String> = withContext(Dispatchers.IO) {
        require(route == "tasks" || route == "models")
        val result = studioPacket(uid, route, null, null)
        result.json(route) to result.trace
    }

    suspend fun studioBytes(
        uid: String, route: String, payload: JSONObject? = null, key: String? = null
    ): ByteArray = withContext(Dispatchers.IO) { studioPacket(uid, route, payload, key).data }

    private suspend fun studioPacket(
        uid: String, route: String, payload: JSONObject?, key: String?
    ): StudioWire.Packet {
        val base = studioEndpoint() ?: throw IOException("Studio needs a configured HTTPS server.")
        require(route.matches(Regex("[A-Za-z0-9_/?=-]+")) && !route.startsWith("/"))
        val request = StudioWire.request("$base/v1/$route")
            .header("Authorization", studioBearer(uid))
            .header("Cache-Control", "no-store")
        key?.let { request.header("Idempotency-Key", it) }
        payload?.let { request.post(it.toString().toRequestBody(JSON_MEDIA)) }
        val call = studioClient.newCall(request.build())
        if (payload == null && route in setOf("tasks", "models", "chat/status")) {
            call.timeout().timeout(25, TimeUnit.SECONDS)
        }
        val data = suspendCancellableCoroutine<StudioWire.Packet> { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(StudioWire.network(call.request(), e))
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val contents = response.use {
                            val expected = when (route.substringBefore('?').substringAfterLast('/')) {
                                "preview" -> "image/png"
                                "download" -> "application/zip"
                                "logs" -> "text/plain"
                                else -> "application/json"
                            }
                            StudioWire.check(it, expected)
                            val source = it.body?.source() ?: throw StudioHttpException(it.code, "Empty response. " + StudioWire.trace(it))
                            val limit = 18L * 1024 * 1024
                            if (source.request(limit + 1)) throw StudioHttpException(it.code, "Response too large. " + StudioWire.trace(it))
                            val bytes = source.readByteArray()
                            if (route.endsWith("/download") || route.substringBefore('?').endsWith("/preview")) {
                                verifyStudioArtifact(bytes, it.header("X-Spark-SHA256"))
                            }
                            StudioWire.Packet(bytes, StudioWire.trace(it))
                        }
                        continuation.resume(contents)
                    } catch (e: Exception) {
                        continuation.resumeWithException(e)
                    }
                }
            })
        }
        if (Firebase.auth.currentUser?.uid != uid) throw CancellationException("Account changed")
        return data
    }

    internal fun verifyStudioArtifact(bytes: ByteArray, sha256: String?) {
        val actual = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }
        if (sha256 == null || !sha256.equals(actual, ignoreCase = true)) {
            throw StudioHttpException(502, "Could not verify the downloaded file. Please retry.")
        }
    }

    class StudioHttpException(val code: Int, message: String) : IOException(message)

    /** Stream to private cache first. An expired or mismatched artifact is never copied out. */
    internal suspend fun saveGitHubApk(context: Context, uid: String, id: String, target: android.net.Uri) =
        withContext(Dispatchers.IO) {
            val base = studioEndpoint() ?: throw IOException("Studio server unavailable.")
            require(id.matches(Regex("[a-f0-9-]{36}")) && target.scheme == "content")
            val request = StudioWire.request("$base/v1/github/runs/$id/apk")
                .header("Authorization", studioBearer(uid)).header("Cache-Control", "no-store").build()
            val file = java.io.File.createTempFile("spark-build-", ".part", context.cacheDir)
            try {
                val call = studioClient.newCall(request)
                suspendCancellableCoroutine<Unit> { waiting ->
                    waiting.invokeOnCancellation { call.cancel() }
                    call.enqueue(object : Callback {
                        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)
                        override fun onResponse(call: Call, response: Response) {
                            try {
                                response.use {
                                    StudioWire.check(it, "application/vnd.android.package-archive")
                                    val body = it.body ?: throw IOException("Empty download")
                                    val size = body.contentLength()
                                    if (size !in 100L..113246208L) throw IOException("Unexpected APK size")
                                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                                    val count = java.security.DigestInputStream(body.byteStream(), digest).use { stream ->
                                        file.outputStream().use { out -> stream.copyTo(out, 65536) }
                                    }
                                    val sha = digest.digest().joinToString("") { part -> "%02x".format(part) }
                                    if (size != count || sha != it.header("X-Spark-SHA256")) {
                                        throw StudioHttpException(502, "APK integrity check failed. No data saved.")
                                    }
                                }
                                waiting.resume(Unit)
                            } catch (e: Exception) { waiting.resumeWithException(e) }
                        }
                    })
                }
                currentCoroutineContext().ensureActive()
                if (Firebase.auth.currentUser?.uid != uid) throw CancellationException("Account changed")
                context.contentResolver.openOutputStream(target, "wt")?.use { output ->
                    file.inputStream().use { input -> input.copyTo(output, 65536) }
                } ?: throw IOException("Choose a writable location")
                Unit
            } finally { file.delete() }
        }

    fun streamRemoteEvents(
        context: Context,
        uid: String,
        taskId: String,
        backendTaskId: String = taskId,
        afterSequence: Long = 0L,
        studio: Boolean = false
    ): Flow<SparkTaskEventRecord> = callbackFlow {
        val baseUrl = (if (studio) studioEndpoint() else getConfiguredEndpoint(context))
        if (baseUrl == null) {
            close()
            return@callbackFlow
        }
        require(backendTaskId.matches(Regex("[A-Za-z0-9_-]+")))
        val builder = StudioWire.request("$baseUrl/v1/tasks/$backendTaskId/events?afterSeq=$afterSequence")
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
        if (afterSequence > 0L) builder.header("Last-Event-ID", afterSequence.toString())
        (if (studio) studioBearer(uid) else resolveBearerHeader())?.let { builder.header("Authorization", it) }
        val call = httpClient.newCall(builder.build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { close(e) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { resp ->
                        if (studio) StudioWire.check(resp, "text/event-stream")
                        else if (!resp.isSuccessful) throw StudioHttpException(resp.code, "Event stream unavailable")
                        val source = resp.body?.source() ?: throw IOException("Empty stream")
                        val frame = mutableListOf<String>()
                        var size = 0
                        while (!call.isCanceled() && !source.exhausted()) {
                            val line = source.readUtf8LineStrict(512L * 1024L)
                            size += line.length
                            if (size > 524288 || frame.size > 1024) throw IOException("Oversized event")
                            if (line.isNotEmpty()) {
                                if (!line.startsWith(":")) frame.add(line)
                                continue
                            }
                            val records = parseSseLines(frame.asSequence(), uid, taskId, afterSequence)
                            frame.clear()
                            size = 0
                            for (event in records) {
                                if (studio && (event.taskId != backendTaskId || Firebase.auth.currentUser?.uid != uid))
                                    throw IOException("Event owner mismatch")
                                if (trySendBlocking(event).isFailure) return@use
                            }
                        }
                    }
                    close()
                } catch (e: Exception) {
                    close(e)
                }
            }
        })
        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    /**
     * Pure deterministic SSE parser exposed internally for unit-testing cursor ordering,
     * multi-line data frames, heartbeats, and resilience against malformed lines.
     */
    internal fun parseSseLines(
        lines: Sequence<String>,
        uid: String,
        taskId: String,
        afterSequence: Long = 0L
    ): List<SparkTaskEventRecord> {
        val parsedList = mutableListOf<SparkTaskEventRecord>()
        var currentEvent: String? = null
        var currentId: String? = null
        val dataBuffer = StringBuilder()

        fun flush() {
            if (dataBuffer.isEmpty()) return
            val rec = SparkTaskEventRecord.fromSseFrame(
                eventName = currentEvent,
                idHeader = currentId,
                dataRaw = dataBuffer.toString().trim(),
                uid = uid,
                fallbackTaskId = taskId
            )
            currentEvent = null
            currentId = null
            dataBuffer.clear()
            if (rec != null && rec.sequence > afterSequence) {
                parsedList.add(rec)
            }
        }

        for (line in lines) {
            when {
                line.isEmpty() -> flush()
                line.startsWith(":") -> Unit
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("id:") -> currentId = line.removePrefix("id:").trim()
                line.startsWith("data:") -> {
                    if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                    dataBuffer.append(line.removePrefix("data:").trimStart())
                }
            }
        }
        flush()
        return parsedList.sortedBy { it.sequence }
    }
}
