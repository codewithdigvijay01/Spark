package com.example.data.gemini

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import com.example.data.engine.VisionService
import com.example.ui.screens.main.HomeAttachment
import com.example.ui.screens.main.SelectedTool
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerationConfig
import com.google.firebase.ai.type.HarmBlockThreshold
import com.google.firebase.ai.type.HarmCategory
import com.google.firebase.ai.type.SafetySetting
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Streaming

interface GeminiRestApiService {
    @Streaming
    @POST("v1beta/models/{model}:streamGenerateContent?alt=sse")
    suspend fun streamGenerateContent(
        @Path("model") model: String,
        @Header("x-goog-api-key") apiKey: String,
        @Body requestBody: RequestBody
    ): Response<ResponseBody>
}

data class WebSourceChip(
    val title: String,
    val uri: String,
    val domain: String,
    val snippet: String = "",
    val pageRead: Boolean = false
)

data class ResolvedInlineAttachment(
    val name: String,
    val mimeType: String,
    val base64Data: String,
    val sizeBytes: Long
)

data class ConversationTurn(
    val isUser: Boolean,
    val text: String,
    val inlineAttachments: List<ResolvedInlineAttachment> = emptyList()
)

sealed interface GeminiStreamEvent {
    data object SearchingWeb : GeminiStreamEvent
    data class ThoughtChunk(
        val thoughtSummary: String
    ) : GeminiStreamEvent
    data class CapabilityNotice(
        val code: String,
        val message: String,
        val requestedIntensity: ReasoningIntensity,
        val effectiveIntensity: ReasoningIntensity
    ) : GeminiStreamEvent
    data class TextChunk(
        val delta: String,
        val accumulatedText: String,
        val searchQueries: List<String>,
        val sources: List<WebSourceChip>
    ) : GeminiStreamEvent

    data class Completed(
        val fullText: String,
        val searchQueries: List<String>,
        val sources: List<WebSourceChip>,
        val usedWebSearch: Boolean,
        val capabilityDowngradeNotice: String? = null
    ) : GeminiStreamEvent
}

class NoInternetException(
    override val message: String = "No internet connection. Please check your network and try again."
) : IOException(message)

class UnsupportedAttachmentException(
    override val message: String = "Unsupported file"
) : IllegalArgumentException(message)

class AttachmentTooLargeException(
    override val message: String = "Attachments exceed 20MB total limit."
) : IllegalArgumentException(message)

class AllKeysExhaustedException(
    override val message: String = GeminiConstants.BUSY_ERROR_MESSAGE
) : Exception(message)

class GeminiRestClient(
    private val context: Context,
    private val keyManager: GeminiKeyManager = getSharedKeyManager(context),
    private val apiService: GeminiRestApiService = sharedApiService
) {

    private var firebaseText: FirebaseTextSource = FirebaseSdkText

    internal constructor(context: Context, text: FirebaseTextSource) : this(context) {
        firebaseText = text
    }

    companion object {
        @Volatile
        private var cachedKeyManager: GeminiKeyManager? = null

        val sharedApiService: GeminiRestApiService by lazy {
            createDefaultApiService()
        }

        fun isTeenSafeguardsActive(): Boolean {
            val ageMinor = com.example.data.account.AgeGroupProvider.ageGroup.value.isMinor
            val manualTeen = com.example.util.UiPrefs.stateFlow.value.teenSafeguardsManual
            val parentalStrict = com.example.data.family.ParentalControlsManager.isStrictContentSafetyActive(null)
            return ageMinor || manualTeen || parentalStrict
        }

        fun strictFirebaseSafetySettings(): List<SafetySetting> = listOf(
            SafetySetting(HarmCategory.HARASSMENT, HarmBlockThreshold.LOW_AND_ABOVE),
            SafetySetting(HarmCategory.HATE_SPEECH, HarmBlockThreshold.LOW_AND_ABOVE),
            SafetySetting(HarmCategory.SEXUALLY_EXPLICIT, HarmBlockThreshold.LOW_AND_ABOVE),
            SafetySetting(HarmCategory.DANGEROUS_CONTENT, HarmBlockThreshold.LOW_AND_ABOVE)
        )

        val ALLOWED_CATEGORIES = setOf(
            "general",
            "code",
            "math",
            "science",
            "writing",
            "language",
            "business",
            "study",
            "travel",
            "food",
            "entertainment"
        )

        fun inferCategoryHeuristic(text: String): String {
            val lower = text.lowercase()
            return when {
                Regex("\\b(code|coding|python|kotlin|java|javascript|typescript|react|android|html|css|sql|bug|compile|api|git|docker|regex|function|class)\\b").containsMatchIn(lower) -> "code"
                Regex("\\b(math|calculus|algebra|geometry|equation|integral|derivative|matrix|probability|statistics|theorem|solve)\\b").containsMatchIn(lower) -> "math"
                Regex("\\b(quantum|physics|chemistry|biology|atom|molecule|planet|space|universe|gravity|dna|cell|science|energy)\\b").containsMatchIn(lower) -> "science"
                Regex("\\b(write|essay|poem|story|novel|email|blog|article|draft|rewrite|grammar|letter|script|copywriting)\\b").containsMatchIn(lower) -> "writing"
                Regex("\\b(translate|spanish|french|german|hindi|japanese|chinese|english|vocabulary|pronunciation|language)\\b").containsMatchIn(lower) -> "language"
                Regex("\\b(business|startup|marketing|finance|invest|stock|revenue|pitch|resume|interview|strategy|sales|management)\\b").containsMatchIn(lower) -> "business"
                Regex("\\b(study|exam|quiz|flashcard|homework|history|lecture|course|learn|explain|summary|notes)\\b").containsMatchIn(lower) -> "study"
                Regex("\\b(travel|flight|hotel|trip|vacation|itinerary|tokyo|paris|london|visa|airport|destination)\\b").containsMatchIn(lower) -> "travel"
                Regex("\\b(food|recipe|cook|bake|dinner|breakfast|lunch|calories|diet|nutrition|restaurant|coffee|meal)\\b").containsMatchIn(lower) -> "food"
                Regex("\\b(movie|music|song|game|anime|book|show|netflix|concert|actor|sport|joke|trivia)\\b").containsMatchIn(lower) -> "entertainment"
                else -> "general"
            }
        }

        fun getSharedKeyManager(context: Context): GeminiKeyManager {
            return cachedKeyManager ?: synchronized(this) {
                cachedKeyManager ?: GeminiKeyManager(context.applicationContext).also {
                    cachedKeyManager = it
                }
            }
        }

        fun prewarm(context: Context) {
            getSharedKeyManager(context)
            sharedApiService.hashCode()
        }

        private fun createDefaultApiService(): GeminiRestApiService {
            val okHttpClient = OkHttpClient.Builder()
                .connectTimeout(25, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()

            return Retrofit.Builder()
                .baseUrl(GeminiConstants.GEMINI_BASE_URL)
                .client(okHttpClient)
                .build()
                .create(GeminiRestApiService::class.java)
        }

        fun isNetworkAvailable(context: Context): Boolean {
            return try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return true
                val network = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(network) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } catch (_: Exception) {
                true
            }
        }

        fun isSupportedMimeType(mimeType: String, fileName: String): Boolean {
            val lowerMime = mimeType.lowercase()
            val lowerName = fileName.lowercase()
            if (lowerMime.startsWith("image/")) return true
            if (lowerMime.startsWith("audio/")) return true
            if (lowerMime == "application/pdf" || lowerName.endsWith(".pdf")) return true
            if (lowerMime == "text/plain" || lowerMime == "text/markdown" || lowerMime == "text/csv" ||
                lowerName.endsWith(".txt") || lowerName.endsWith(".md") || lowerName.endsWith(".markdown") ||
                lowerName.endsWith(".csv")
            ) {
                return true
            }
            if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".webp") ||
                lowerName.endsWith(".m4a") || lowerName.endsWith(".mp3") ||
                lowerName.endsWith(".wav") || lowerName.endsWith(".aac") ||
                lowerName.endsWith(".ogg")
            ) {
                return true
            }
            return false
        }

        fun resolveSupportedMimeType(context: Context, uri: Uri, fileName: String, isImageHint: Boolean): String? {
            val resolverMime = try {
                context.contentResolver.getType(uri).orEmpty()
            } catch (_: Exception) {
                ""
            }
            val lowerName = fileName.lowercase()
            return when {
                resolverMime.startsWith("image/") -> resolverMime
                resolverMime.startsWith("audio/") -> resolverMime
                resolverMime == "application/pdf" || lowerName.endsWith(".pdf") -> "application/pdf"
                resolverMime == "text/plain" || lowerName.endsWith(".txt") ||
                    lowerName.endsWith(".md") || lowerName.endsWith(".markdown") ||
                    lowerName.endsWith(".csv") -> "text/plain"
                lowerName.endsWith(".m4a") -> "audio/mp4"
                lowerName.endsWith(".mp3") -> "audio/mpeg"
                lowerName.endsWith(".wav") -> "audio/wav"
                lowerName.endsWith(".png") -> "image/png"
                lowerName.endsWith(".webp") -> "image/webp"
                lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") -> "image/jpeg"
                isImageHint && resolverMime.isBlank() -> "image/jpeg"
                else -> null
            }
        }

        fun readInlineAttachments(
            context: Context,
            attachments: List<HomeAttachment>
        ): List<ResolvedInlineAttachment> {
            return VisionService.readAndValidateAttachments(context, attachments)
        }

        fun extractDomain(url: String, fallbackTitle: String): String {
            return try {
                val host = Uri.parse(url).host?.removePrefix("www.").orEmpty()
                if (host.isNotBlank() && !host.contains("vertexaisearch.cloud.google.com")) {
                    host
                } else if (fallbackTitle.contains(".")) {
                    fallbackTitle.trim()
                } else {
                    host.ifBlank { "web" }
                }
            } catch (_: Exception) {
                "web"
            }
        }
    }

    /**
     * Streams a response from Gemini REST API (streamGenerateContent?alt=sse) with:
     * - 3-key failover across GEMINI_KEY_1, GEMINI_KEY_2, GEMINI_KEY_3
     * - Fallback from PRIMARY_MODEL (gemini-2.5-flash) to FALLBACK_MODEL (gemini-2.5-flash-lite)
     * - Automatic retry without `google_search` tool when multimodal `inline_data` + `google_search` returns HTTP 400
     *   (relying on the verified `ResearchSandbox` ground-truth context in `extraSystemInstruction`)
     * - Seamless fallback to Firebase AI Logic (`Firebase.ai`) when REST keys fail or hit quota
     * - Last 20 messages as conversation context
     */
    /**
     * Safely bounds injected web-research context so oversized scraped pages never trigger
     * REST HTTP 400 or Firebase AI context-limit failures during final answer synthesis.
     */
    internal fun boundExtraSystemInstruction(raw: String, maxChars: Int = 22_000): String {
        val trimmed = raw.trim()
        if (trimmed.length <= maxChars) return trimmed
        return trimmed.take(maxChars) + "\n\n[Web research context bounded for synthesis.]"
    }

    /**
     * Builds ordered REST request payload candidates. When `google_search` is attached,
     * ALWAYS includes a tool-free fallback payload even for text-only turns so HTTP 400/403
     * from REST search grounding never fails output generation after websites were fetched.
     */
    internal fun buildStreamCandidatePayloads(
        baseBody: String,
        useGoogleSearch: Boolean,
        hasInlineAttachments: Boolean
    ): List<String> {
        if (!useGoogleSearch) return listOf(baseBody)
        val withTool = runCatching {
            org.json.JSONObject(baseBody).apply {
                put("tools", org.json.JSONArray().put(org.json.JSONObject().put("google_search", org.json.JSONObject())))
            }.toString()
        }.getOrDefault(baseBody)
        return if (hasInlineAttachments) {
            listOf(baseBody, withTool)
        } else {
            listOf(withTool, baseBody)
        }
    }

    fun streamChat(
        historyLast20: List<ConversationTurn>,
        selectedTool: SelectedTool?,
        webSearchEnabled: Boolean,
        extraSystemInstruction: String? = null,
        selectedModel: SparkAiModel = SparkAiModel.SPARK_PRO,
        reasoningIntensity: ReasoningIntensity = ReasoningIntensity.MEDIUM,
        hasPreFetchedWebContext: Boolean = false
    ): Flow<GeminiStreamEvent> = flow {
        if (!isNetworkAvailable(context)) {
            throw NoInternetException()
        }

        if (webSearchEnabled) {
            emit(GeminiStreamEvent.SearchingWeb)
        }

        val trimmedHistory = historyLast20.takeLast(GeminiConstants.MAX_CONTEXT_MESSAGES)
        val latestUserQuery = trimmedHistory.lastOrNull { it.isUser }?.text.orEmpty()
        val baseSystemPrompt = GeminiConstants.buildSystemPrompt(
            selectedTool = selectedTool,
            userQuery = latestUserQuery,
            reasoningIntensity = reasoningIntensity
        )
        val reasoningInstruction = reasoningIntensity.systemInstructionSuffix
        val boundedExtra = extraSystemInstruction?.takeIf { it.isNotBlank() }?.let {
            boundExtraSystemInstruction(it, maxChars = 22_000)
        }
        val compactFirebaseExtra = extraSystemInstruction?.takeIf { it.isNotBlank() }?.let {
            boundExtraSystemInstruction(it, maxChars = 14_000)
        }
        val systemPrompt = buildString {
            append(baseSystemPrompt)
            append("\n\n")
            append(reasoningInstruction)
            if (!boundedExtra.isNullOrBlank()) {
                append("\n\n")
                append(boundedExtra)
            }
        }
        val compactFirebaseSystemPrompt = buildString {
            append(baseSystemPrompt)
            append("\n\n")
            append(reasoningInstruction)
            if (!compactFirebaseExtra.isNullOrBlank()) {
                append("\n\n")
                append(compactFirebaseExtra)
            }
        }
        var hasStreamedAnyText = false
        val accumulatedText = StringBuilder()
        val collectedQueries = linkedSetOf<String>()
        val collectedSources = linkedMapOf<String, WebSourceChip>()
        val emittedThoughts = linkedSetOf<String>()
        var capabilityDowngradeNotice: String? = null
        var emittedCapabilityNotice = false

        var succeeded = false

        // Production has no client provider secrets. Avoid allocating multiple copies of
        // attachments for a REST transport that is only available to injected clients.
        if (keyManager.hasAnyConfiguredRestKey()) {
            val hasInlineAttachments = trimmedHistory.any { it.inlineAttachments.isNotEmpty() }
            // When ResearchSandbox already fetched verified web pages, synthesize directly without duplicating REST google_search tool
            val attachRestGoogleSearch = webSearchEnabled && !hasPreFetchedWebContext
            val requestJson = buildRequestJson(
                systemPrompt = systemPrompt,
                turns = trimmedHistory,
                webSearchEnabled = attachRestGoogleSearch,
                reasoningIntensity = reasoningIntensity
            )
            val requestJsonWithoutThinking = buildRequestJson(
                systemPrompt = systemPrompt,
                turns = trimmedHistory,
                webSearchEnabled = attachRestGoogleSearch && !hasInlineAttachments,
                reasoningIntensity = reasoningIntensity,
                includeThinkingConfig = false
            )
            // ALWAYS prepare a tool-free fallback whenever google_search was attached (not only for attachments!)
            val requestJsonWithoutSearchTool = if (attachRestGoogleSearch) {
                buildRequestJson(
                    systemPrompt = systemPrompt,
                    turns = trimmedHistory,
                    webSearchEnabled = false,
                    reasoningIntensity = reasoningIntensity,
                    includeThinkingConfig = false
                )
            } else {
                null
            }


            val modelsToTry = listOf(selectedModel.restPrimaryModel to false, selectedModel.restFallbackModel to true)
            for ((modelName, isFallbackModel) in modelsToTry) {
                if (succeeded || hasStreamedAnyText) break

                val keySlots = keyManager.getOrderedAvailableKeys(ignoreCooldowns = isFallbackModel)
                for (slot in keySlots) {
                    currentCoroutineContext().ensureActive()
                    if (succeeded || hasStreamedAnyText) break

                    val candidatePayloads = buildList {
                        add(requestJson)
                        add(requestJsonWithoutThinking)
                        if (requestJsonWithoutSearchTool != null) {
                            add(requestJsonWithoutSearchTool)
                        }
                    }

                    for (payloadIdx in candidatePayloads.indices) {
                        currentCoroutineContext().ensureActive()
                        if (succeeded || hasStreamedAnyText) break

                        val activeJson = candidatePayloads[payloadIdx]
                        val requestBody = activeJson.toString()
                            .toRequestBody("application/json; charset=utf-8".toMediaType())

                        val response = try {
                            apiService.streamGenerateContent(
                                model = modelName,
                                apiKey = slot.apiKey,
                                requestBody = requestBody
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: IOException) {
                            if (!isNetworkAvailable(context)) {
                                throw NoInternetException()
                            }
                            break
                        } catch (e: Exception) {
                            break
                        }

                        if (!response.isSuccessful) {
                            val code = response.code()
                            val errorBodyStr = try {
                                response.errorBody()?.string().orEmpty()
                            } catch (_: Exception) {
                                ""
                            }
                            // If HTTP 400/403 due to thinkingConfig or google_search tool rejection, try next fallback payload immediately
                            if ((code == 400 || code == 403) && payloadIdx < candidatePayloads.lastIndex &&
                                !errorBodyStr.contains("API_KEY_INVALID", ignoreCase = true)
                            ) {
                                continue
                            }
                            handleHttpErrorForKey(
                                slotIndex = slot.index,
                                httpCode = code,
                                errorBody = errorBodyStr
                            )
                            break
                        }

                        if (payloadIdx > 0 && reasoningIntensity == ReasoningIntensity.HIGH && !emittedCapabilityNotice) {
                            emittedCapabilityNotice = true
                            capabilityDowngradeNotice =
                                "Extended thinking budget was unavailable on $modelName; continuing with analytical decoding."
                            emit(
                                GeminiStreamEvent.CapabilityNotice(
                                    code = "THINKING_BUDGET_FALLBACK",
                                    message = capabilityDowngradeNotice!!,
                                    requestedIntensity = reasoningIntensity,
                                    effectiveIntensity = ReasoningIntensity.MEDIUM
                                )
                            )
                        }

                        val body = response.body() ?: continue
                        try {
                            body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                                var line: String?
                                while (reader.readLine().also { line = it } != null) {
                                    currentCoroutineContext().ensureActive()
                                    val rawLine = line?.trim() ?: continue
                                    if (!rawLine.startsWith("data:")) continue
                                    val dataPayload = rawLine.removePrefix("data:").trim()
                                    if (dataPayload.isEmpty() || dataPayload == "[DONE]") continue

                                    val parsed = parseSseChunk(
                                        jsonStr = dataPayload,
                                        collectedQueries = collectedQueries,
                                        collectedSources = collectedSources
                                    )
                                    if (parsed.thoughtSummary.isNotEmpty()) {
                                        val condensed = com.example.data.engine.ActivityHumanizer.condenseThoughtSummary(parsed.thoughtSummary)
                                        if (!condensed.isNullOrBlank() && emittedThoughts.add(condensed)) {
                                            emit(GeminiStreamEvent.ThoughtChunk(condensed))
                                        }
                                    }
                                    if (parsed.textDelta.isNotEmpty()) {
                                        hasStreamedAnyText = true
                                        accumulatedText.append(parsed.textDelta)
                                        emit(
                                            GeminiStreamEvent.TextChunk(
                                                delta = parsed.textDelta,
                                                accumulatedText = accumulatedText.toString(),
                                                searchQueries = collectedQueries.toList(),
                                                sources = collectedSources.values.toList()
                                            )
                                        )
                                    } else if (parsed.groundingUpdated && hasStreamedAnyText) {
                                        emit(
                                            GeminiStreamEvent.TextChunk(
                                                delta = "",
                                                accumulatedText = accumulatedText.toString(),
                                                searchQueries = collectedQueries.toList(),
                                                sources = collectedSources.values.toList()
                                            )
                                        )
                                    }
                                }
                            }

                            if (!hasStreamedAnyText) throw SparkChatFailure(SparkChatFailure.Reason.EMPTY)
                            succeeded = true
                            break
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (hasStreamedAnyText) {
                                // If a meaningful response was already streamed before socket close, complete gracefully instead of interrupting chat
                                if (accumulatedText.length >= 16) {
                                    succeeded = true
                                    break
                                }
                                throw e
                            }
                        }
                    }
                }
            }

        }

        if (!succeeded && !hasStreamedAnyText) {
            val researched = webSearchEnabled && hasPreFetchedWebContext
            val system = if (webSearchEnabled && !researched) {
                compactFirebaseSystemPrompt + "\nNo verified web sources were retrieved for this turn. Disclose the limitation and do not claim current web results."
            } else compactFirebaseSystemPrompt
            emitAll(firebaseResponse(
                trimmedHistory, system, selectedModel, reasoningIntensity, researched
            ))
            return@flow
        }

        if (!succeeded || accumulatedText.isEmpty()) {
            throw SparkChatFailure(SparkChatFailure.Reason.EMPTY)
        }

        emit(
            GeminiStreamEvent.Completed(
                fullText = accumulatedText.toString(),
                searchQueries = collectedQueries.toList(),
                sources = collectedSources.values.toList(),
                usedWebSearch = webSearchEnabled && (hasPreFetchedWebContext || collectedSources.isNotEmpty() || collectedQueries.isNotEmpty()),
                capabilityDowngradeNotice = capabilityDowngradeNotice
            )
        )
    }.flowOn(Dispatchers.IO)

    /**
     * Streams a response with Gemini `functionDeclarations` (e.g. `device_action`, `device_status`),
     * executing up to 4 tool-call rounds, preserving raw model `functionCall` + `thoughtSignature` parts,
     * streaming final text tokens live, and falling back to Firebase AI Logic if REST keys fail.
     */
    fun streamChatWithFunctionTools(
        historyLast20: List<ConversationTurn>,
        selectedTool: SelectedTool?,
        extraSystemInstruction: String? = null,
        selectedModel: SparkAiModel = SparkAiModel.SPARK_PRO,
        reasoningIntensity: ReasoningIntensity = ReasoningIntensity.MEDIUM,
        toolsJsonArray: JSONArray,
        firebaseTools: List<com.google.firebase.ai.type.Tool>? = null,
        onFunctionCall: suspend (name: String, args: JSONObject) -> JSONObject
    ): Flow<GeminiStreamEvent> = flow {
        if (!isNetworkAvailable(context)) {
            throw NoInternetException()
        }

        val trimmedHistory = historyLast20.takeLast(GeminiConstants.MAX_CONTEXT_MESSAGES)
        val latestUserQuery = trimmedHistory.lastOrNull { it.isUser }?.text.orEmpty()
        val baseSystemPrompt = GeminiConstants.buildSystemPrompt(
            selectedTool = selectedTool,
            userQuery = latestUserQuery,
            reasoningIntensity = reasoningIntensity
        )
        val systemPrompt = buildString {
            append(baseSystemPrompt)
            append("\n\n")
            append(reasoningIntensity.systemInstructionSuffix)
            if (!extraSystemInstruction.isNullOrBlank()) {
                append("\n\n")
                append(extraSystemInstruction)
            }
        }
        val accumulatedText = StringBuilder()
        var succeeded = false
        if (keyManager.hasAnyConfiguredRestKey()) {
            val basePayload = buildRequestJson(
                systemPrompt = systemPrompt,
                turns = trimmedHistory,
                webSearchEnabled = false,
                reasoningIntensity = reasoningIntensity,
                includeThinkingConfig = true
            )
            val workingContents = JSONArray(basePayload.optJSONArray("contents")?.toString() ?: "[]")

            val modelsToTry = listOf(
                selectedModel.restPrimaryModel to false,
                selectedModel.restFallbackModel to true
            )

            for ((modelName, isFallbackModel) in modelsToTry) {
                if (succeeded) break
                val keySlots = keyManager.getOrderedAvailableKeys(ignoreCooldowns = isFallbackModel)
                for (slot in keySlots) {
                    currentCoroutineContext().ensureActive()
                    if (succeeded) break

                    val sessionContents = JSONArray(workingContents.toString())
                    var includeThinking = true
                    var round = 0
                    var failedThisKey = false
                    accumulatedText.clear()

                    while (round < 4) {
                        round++
                        val payload = JSONObject().apply {
                            put("system_instruction", basePayload.getJSONObject("system_instruction"))
                            val genCfg = JSONObject()
                                .put("temperature", reasoningIntensity.temperature.toDouble())
                                .put("maxOutputTokens", reasoningIntensity.maxOutputTokens)
                            if (includeThinking && reasoningIntensity.thinkingBudgetTokens > 0) {
                                genCfg.put(
                                    "thinkingConfig",
                                    JSONObject()
                                        .put("thinkingBudget", reasoningIntensity.thinkingBudgetTokens)
                                        .put("includeThoughts", true)
                                )
                            }
                            put("generationConfig", genCfg)
                            put("contents", sessionContents)
                            put("tools", toolsJsonArray)
                        }

                        val requestBody = payload.toString()
                            .toRequestBody("application/json; charset=utf-8".toMediaType())
                        val response = try {
                            apiService.streamGenerateContent(
                                model = modelName,
                                apiKey = slot.apiKey,
                                requestBody = requestBody
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: IOException) {
                            if (!isNetworkAvailable(context)) throw NoInternetException()
                            failedThisKey = true
                            break
                        } catch (_: Exception) {
                            failedThisKey = true
                            break
                        }

                        if (!response.isSuccessful) {
                            val code = response.code()
                            val errBody = try { response.errorBody()?.string().orEmpty() } catch (_: Exception) { "" }
                            if (code == 400 && includeThinking && !errBody.contains("API_KEY_INVALID", ignoreCase = true)) {
                                includeThinking = false
                                round--
                                continue
                            }
                            handleHttpErrorForKey(slot.index, code, errBody)
                            failedThisKey = true
                            break
                        }

                        val body = response.body()
                        if (body == null) {
                            failedThisKey = true
                            break
                        }

                        val collectedQueries = linkedSetOf<String>()
                        val collectedSources = linkedMapOf<String, WebSourceChip>()
                        val roundModelParts = JSONArray()
                        val roundFunctionCalls = mutableListOf<ParsedFunctionCall>()

                        try {
                            body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                                var line: String?
                                while (reader.readLine().also { line = it } != null) {
                                    currentCoroutineContext().ensureActive()
                                    val rawLine = line?.trim() ?: continue
                                    if (!rawLine.startsWith("data:")) continue
                                    val dataPayload = rawLine.removePrefix("data:").trim()
                                    if (dataPayload.isEmpty() || dataPayload == "[DONE]") continue

                                    val parsed = parseSseChunk(
                                        jsonStr = dataPayload,
                                        collectedQueries = collectedQueries,
                                        collectedSources = collectedSources
                                    )
                                    for (rawPart in parsed.rawModelParts) {
                                        roundModelParts.put(rawPart)
                                    }
                                    if (parsed.functionCalls.isNotEmpty()) {
                                        roundFunctionCalls.addAll(parsed.functionCalls)
                                    }
                                    if (parsed.textDelta.isNotEmpty()) {
                                        accumulatedText.append(parsed.textDelta)
                                        emit(
                                            GeminiStreamEvent.TextChunk(
                                                delta = parsed.textDelta,
                                                accumulatedText = accumulatedText.toString(),
                                                searchQueries = emptyList(),
                                                sources = emptyList()
                                            )
                                        )
                                    }
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            if (accumulatedText.isNotEmpty()) {
                                succeeded = true
                                break
                            }
                            failedThisKey = true
                            break
                        }

                        if (roundFunctionCalls.isEmpty()) {
                            if (accumulatedText.isNotEmpty()) {
                                succeeded = true
                            } else {
                                failedThisKey = true
                            }
                            break
                        }

                        // Append model's functionCall turn (preserving thoughtSignature / raw parts)
                        sessionContents.put(
                            JSONObject()
                                .put("role", "model")
                                .put("parts", roundModelParts)
                        )

                        // Execute all requested device function calls and append functionResponse parts
                        val responseParts = JSONArray()
                        for (call in roundFunctionCalls) {
                            val toolResult = onFunctionCall(call.name, call.args)
                            responseParts.put(
                                JSONObject().put(
                                    "functionResponse",
                                    JSONObject()
                                        .put("name", call.name)
                                        .put("response", JSONObject().put("result", toolResult))
                                )
                            )
                        }
                        sessionContents.put(
                            JSONObject()
                                .put("role", "user")
                                .put("parts", responseParts)
                        )
                    }

                    if (failedThisKey && !succeeded) {
                        continue
                    }
                }
            }

        }

        // Firebase AI fallback when REST keys are exhausted
        var capabilityDowngradeNotice: String? = null
        if (!succeeded) {
            val lastUserQuery = trimmedHistory.lastOrNull { it.isUser }?.text.orEmpty()
            val parsedTool = com.example.device.GeminiDeviceToolBridge.parseNaturalPhoneCommand(lastUserQuery)
            val fallbackHistory = if (parsedTool != null && trimmedHistory.isNotEmpty()) {
                val toolResult = onFunctionCall(parsedTool.first, parsedTool.second)
                val suffix = "\n\n[VERIFIED_DEVICE_TOOL_RESULT]: $toolResult\nUse ONLY the verified device tool result above to answer honestly."
                trimmedHistory.dropLast(1) + trimmedHistory.last().copy(
                    text = trimmedHistory.last().text + suffix
                )
            } else {
                trimmedHistory
            }
            // Already-authorized device commands are executed once, outside any
            // generation retry. The model only receives their verified result.
            emitAll(firebaseResponse(
                fallbackHistory, systemPrompt, selectedModel, reasoningIntensity, false,
                if (parsedTool == null) firebaseTools else null
            ))
            return@flow
        }

        if (!succeeded || accumulatedText.isEmpty()) {
            throw SparkChatFailure(SparkChatFailure.Reason.EMPTY)
        }

        emit(
            GeminiStreamEvent.Completed(
                fullText = accumulatedText.toString(),
                searchQueries = emptyList(),
                sources = emptyList(),
                usedWebSearch = false,
                capabilityDowngradeNotice = capabilityDowngradeNotice
            )
        )
    }.flowOn(Dispatchers.IO)

    private suspend fun handleHttpErrorForKey(
        slotIndex: Int,
        httpCode: Int,
        errorBody: String
    ) {
        val isResourceExhausted = httpCode == 429 ||
            errorBody.contains("RESOURCE_EXHAUSTED", ignoreCase = true)
        val isServerUnavailable = httpCode == 500 || httpCode == 503
        val isInvalidKey = httpCode == 401 || httpCode == 403 ||
            errorBody.contains("API_KEY_INVALID", ignoreCase = true) ||
            errorBody.contains("API key not valid", ignoreCase = true)

        if (isResourceExhausted || isServerUnavailable) {
            val isDailyQuota = errorBody.contains("PerDay", ignoreCase = true) ||
                errorBody.contains("daily", ignoreCase = true) ||
                errorBody.contains("GenerateRequestsPerDay", ignoreCase = true)
            keyManager.markKeyCoolingDown(slotIndex, isDailyQuota = isDailyQuota)
        } else if (isInvalidKey) {
            keyManager.markKeyInvalid(slotIndex)
        }
    }

    private fun buildRequestJson(
        systemPrompt: String,
        turns: List<ConversationTurn>,
        webSearchEnabled: Boolean,
        reasoningIntensity: ReasoningIntensity = ReasoningIntensity.MEDIUM,
        includeThinkingConfig: Boolean = true
    ): JSONObject {
        val root = JSONObject()

        // System instruction
        val strictSafetyActive = isTeenSafeguardsActive()
        val effectiveSystemPrompt = if (strictSafetyActive) {
            "$systemPrompt\n\n[STRICT TEEN & PARENTAL SAFEGUARDS ACTIVE: Keep all responses strictly family-safe, educational, and age-appropriate. Refuse any mature, sexually explicit, violent, self-harm, or unsafe topics calmly.]"
        } else {
            systemPrompt
        }
        root.put(
            "system_instruction",
            JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", effectiveSystemPrompt))
            )
        )

        // Generation config (temperature, maxOutputTokens, and thinkingConfig tuned by ReasoningIntensity)
        val genConfig = JSONObject()
            .put("temperature", reasoningIntensity.temperature.toDouble())
            .put("maxOutputTokens", reasoningIntensity.maxOutputTokens)

        if (includeThinkingConfig && reasoningIntensity.thinkingBudgetTokens > 0) {
            genConfig.put(
                "thinkingConfig",
                JSONObject()
                    .put("thinkingBudget", reasoningIntensity.thinkingBudgetTokens)
                    .put("includeThoughts", true)
            )
        }
        root.put("generationConfig", genConfig)

        if (strictSafetyActive) {
            val safetyCategories = listOf(
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT"
            )
            val safetyArray = JSONArray()
            for (cat in safetyCategories) {
                safetyArray.put(
                    JSONObject()
                        .put("category", cat)
                        .put("threshold", "BLOCK_LOW_AND_ABOVE")
                )
            }
            root.put("safetySettings", safetyArray)
        }

        // Last 20 messages as context
        val contentsArray = JSONArray()
        for (turn in turns) {
            val partsArray = JSONArray()
            if (turn.isUser) {
                for (att in turn.inlineAttachments) {
                    if (att.base64Data.isNotEmpty()) {
                        partsArray.put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", att.mimeType)
                                    .put("data", att.base64Data)
                            )
                        )
                    }
                }
            }
            val safeText = turn.text.ifBlank {
                if (turn.inlineAttachments.isNotEmpty()) "Please analyze the attached file(s)." else "..."
            }
            partsArray.put(JSONObject().put("text", safeText))

            contentsArray.put(
                JSONObject()
                    .put("role", if (turn.isUser) "user" else "model")
                    .put("parts", partsArray)
            )
        }
        root.put("contents", contentsArray)

        // Add google_search tool when globe toggle is ON
        if (webSearchEnabled) {
            root.put(
                "tools",
                JSONArray().put(
                    JSONObject().put("google_search", JSONObject())
                )
            )
        }

        return root
    }

    private data class ParsedFunctionCall(
        val name: String,
        val args: JSONObject
    )

    private data class ParsedChunkResult(
        val textDelta: String,
        val thoughtSummary: String = "",
        val groundingUpdated: Boolean,
        val functionCalls: List<ParsedFunctionCall> = emptyList(),
        val rawModelParts: List<JSONObject> = emptyList()
    )

    private fun parseSseChunk(
        jsonStr: String,
        collectedQueries: MutableSet<String>,
        collectedSources: MutableMap<String, WebSourceChip>
    ): ParsedChunkResult {
        return try {
            val root = JSONObject(jsonStr)
            val candidates = root.optJSONArray("candidates") ?: return ParsedChunkResult("", "", false)
            if (candidates.length() == 0) return ParsedChunkResult("", "", false)

            val firstCandidate = candidates.optJSONObject(0) ?: return ParsedChunkResult("", "", false)
            val contentObj = firstCandidate.optJSONObject("content")
            val parts = contentObj?.optJSONArray("parts")
            val deltaBuilder = StringBuilder()
            val thoughtBuilder = StringBuilder()
            val functionCalls = mutableListOf<ParsedFunctionCall>()
            val rawModelParts = mutableListOf<JSONObject>()

            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val isThought = part.optBoolean("thought", false)
                    val fcObj = part.optJSONObject("functionCall")
                    if (fcObj != null) {
                        val fnName = fcObj.optString("name", "").trim()
                        val fnArgs = fcObj.optJSONObject("args") ?: JSONObject()
                        if (fnName.isNotEmpty()) {
                            functionCalls.add(ParsedFunctionCall(fnName, fnArgs))
                            rawModelParts.add(JSONObject(part.toString()))
                        }
                        continue
                    } else if (part.has("thoughtSignature")) {
                        rawModelParts.add(JSONObject(part.toString()))
                    }
                    val text = part.optString("text", "")
                    if (text.isNotEmpty()) {
                        if (isThought) {
                            thoughtBuilder.append(text)
                        } else {
                            deltaBuilder.append(text)
                        }
                    }
                }
            }

            var groundingUpdated = false
            val groundingMeta = firstCandidate.optJSONObject("groundingMetadata")
            if (groundingMeta != null) {
                val queriesArr = groundingMeta.optJSONArray("webSearchQueries")
                if (queriesArr != null) {
                    for (i in 0 until queriesArr.length()) {
                        val q = queriesArr.optString(i, "").trim()
                        if (q.isNotEmpty() && collectedQueries.add(q)) {
                            groundingUpdated = true
                        }
                    }
                }

                val chunksArr = groundingMeta.optJSONArray("groundingChunks")
                if (chunksArr != null) {
                    for (i in 0 until chunksArr.length()) {
                        val chunkObj = chunksArr.optJSONObject(i) ?: continue
                        val webObj = chunkObj.optJSONObject("web") ?: continue
                        val uri = webObj.optString("uri", "").trim()
                        val title = webObj.optString("title", "").trim().ifBlank { "Web Source" }
                        if (uri.isNotEmpty() && !collectedSources.containsKey(uri)) {
                            val domain = extractDomain(uri, title)
                            collectedSources[uri] = WebSourceChip(
                                title = title,
                                uri = uri,
                                domain = domain
                            )
                            groundingUpdated = true
                        }
                    }
                }
            }

            ParsedChunkResult(
                textDelta = deltaBuilder.toString(),
                thoughtSummary = thoughtBuilder.toString(),
                groundingUpdated = groundingUpdated,
                functionCalls = functionCalls,
                rawModelParts = rawModelParts
            )
        } catch (_: Exception) {
            ParsedChunkResult("", "", false)
        }
    }

    /**
     * Generates a concise 2-5 word past-tense activity summary title (e.g. "Researched Android Studio updates",
     * "Checked Google Calendar") via the same small, cheap Flash-Lite request used for chat titles.
     */
    suspend fun generatePastTenseActivityTitle(
        userPrompt: String,
        stepsSummary: String,
        fallbackTitle: String
    ): String {
        if (!isNetworkAvailable(context)) return fallbackTitle
        val promptSnippet = userPrompt.replace(Regex("\\s+"), " ").trim().take(180)
        val stepsSnippet = stepsSummary.replace(Regex("\\s+"), " ").trim().take(240)
        if (promptSnippet.isEmpty() && stepsSnippet.isEmpty()) return fallbackTitle

        val sysInstruction =
            "Write a short 2 to 5 word past-tense summary title for the work performed (examples: 'Researched Android Studio updates', 'Checked Google Calendar', 'Drafted email reply', 'Compared budget gaming PCs'). " +
                "No quotes, no periods, no emojis, no model or agent names. Return ONLY the 2-5 word title."
        val reqText = "User request: $promptSnippet\nSteps performed: $stepsSnippet\nPast-tense title (2-5 words):"

        try {
            val flashLiteModel = Firebase.ai.generativeModel(
                modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
                systemInstruction = content { text(sysInstruction) },
                generationConfig = generationConfig {
                    temperature = 0.2f
                    maxOutputTokens = 25
                }
            )
            val resp = withTimeout(6_000L) {
                flashLiteModel.generateContent(reqText)
            }
            val cleaned = resp.text.orEmpty()
                .replace(Regex("[\"'`.*#\\n]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val wordCount = cleaned.split(" ").filter { it.isNotBlank() }.size
            if (wordCount in 2..6) {
                return com.example.data.engine.ActivityHumanizer.sanitizeUserFacingStepText(cleaned)
                    .ifBlank { fallbackTitle }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        return fallbackTitle
    }

    data class GeneratedTitleAndCategory(
        val title: String,
        val category: String
    )

    /**
     * PART E: Generates a concise 2-4 word conversation title and category using Flash-Lite,
     * returning JSON {"title": "...", "category": "..."}.
     */
    suspend fun generateTitleAndCategory(
        userPrompt: String,
        aiReply: String
    ): GeneratedTitleAndCategory {
        val fallbackTitle = fallbackFirstWordsTitle(userPrompt)
        val fallbackCategory = inferCategoryHeuristic("$userPrompt $aiReply")
        val fallback = GeneratedTitleAndCategory(fallbackTitle, fallbackCategory)
        if (!isNetworkAvailable(context)) return fallback

        val titleSystemPrompt =
            "Generate a specific 2 to 4 word title (in the exact same language as the chat, no quotes, no emojis, no 'Quick:' prefix) " +
                "and a single topic category from: general, code, math, science, writing, language, business, study, travel, food, entertainment. " +
                "Return ONLY valid JSON in the exact format: {\"title\": \"...\", \"category\": \"...\"}"
        val snippetUser = userPrompt.replace(Regex("\\s+"), " ").trim().take(260)
        val snippetAi = aiReply.replace(Regex("\\s+"), " ").trim().take(260)
        if (snippetUser.isEmpty() && snippetAi.isEmpty()) return fallback

        val promptText =
            "User: $snippetUser\nAssistant: $snippetAi\n\n" +
                "JSON response {\"title\": \"2-4 words\", \"category\": \"one of general|code|math|science|writing|language|business|study|travel|food|entertainment\"}:"

        // 1. Try Firebase AI Logic Flash-Lite (gemini-3.5-flash-lite)
        try {
            val flashLiteModel = Firebase.ai.generativeModel(
                modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
                systemInstruction = content { text(titleSystemPrompt) },
                generationConfig = generationConfig {
                    temperature = 0.2f
                    maxOutputTokens = 60
                    responseMimeType = "application/json"
                }
            )
            val resp = withTimeout(15_000L) {
                flashLiteModel.generateContent(promptText)
            }
            val parsed = parseTitleAndCategoryJson(resp.text.orEmpty(), fallbackTitle, fallbackCategory)
            if (parsed.title.isNotBlank()) return parsed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to REST Flash-Lite keys
        }

        // 2. Fallback to REST Flash-Lite keys
        val turn = ConversationTurn(
            isUser = true,
            text = promptText
        )
        val requestJson = buildRequestJson(
            systemPrompt = titleSystemPrompt,
            turns = listOf(turn),
            webSearchEnabled = false
        )

        val keySlots = keyManager.getOrderedAvailableKeys(ignoreCooldowns = false)
        for (slot in keySlots) {
            try {
                val requestBody = requestJson.toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val response = apiService.streamGenerateContent(
                    model = GeminiConstants.FALLBACK_MODEL,
                    apiKey = slot.apiKey,
                    requestBody = requestBody
                )
                if (!response.isSuccessful) continue
                val body = response.body() ?: continue
                val builder = StringBuilder()
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val rawLine = line?.trim() ?: continue
                        if (!rawLine.startsWith("data:")) continue
                        val payload = rawLine.removePrefix("data:").trim()
                        if (payload.isEmpty() || payload == "[DONE]") continue
                        val parsed = parseSseChunk(
                            jsonStr = payload,
                            collectedQueries = mutableSetOf(),
                            collectedSources = mutableMapOf()
                        )
                        if (parsed.textDelta.isNotEmpty()) {
                            builder.append(parsed.textDelta)
                        }
                    }
                }
                val parsed = parseTitleAndCategoryJson(builder.toString(), fallbackTitle, fallbackCategory)
                if (parsed.title.isNotBlank()) return parsed
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
        }

        return fallback
    }

    suspend fun generateShortTitle(
        userPrompt: String,
        aiReply: String
    ): String {
        return generateTitleAndCategory(userPrompt, aiReply).title
    }

    private fun parseTitleAndCategoryJson(
        raw: String,
        fallbackTitle: String,
        fallbackCategory: String
    ): GeneratedTitleAndCategory {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        try {
            val startBrace = trimmed.indexOf('{')
            val endBrace = trimmed.lastIndexOf('}')
            if (startBrace >= 0 && endBrace > startBrace) {
                val jsonObj = JSONObject(trimmed.substring(startBrace, endBrace + 1))
                val rawTitle = jsonObj.optString("title", "")
                val rawCat = jsonObj.optString("category", "").trim().lowercase()
                val cleanTitle = cleanGeneratedTitle(rawTitle).ifBlank { fallbackTitle }
                val cleanCat = if (rawCat in ALLOWED_CATEGORIES) rawCat else fallbackCategory
                return GeneratedTitleAndCategory(cleanTitle, cleanCat)
            }
        } catch (_: Exception) {
        }
        val cleanTitle = cleanGeneratedTitle(trimmed).ifBlank { fallbackTitle }
        return GeneratedTitleAndCategory(cleanTitle, fallbackCategory)
    }

    /**
     * Cleans a generated title: strips quotes, emojis, markdown, and any "Quick:" / "Title:" prefix,
     * keeping 2-4 words.
     */
    fun cleanGeneratedTitle(raw: String): String {
        val withoutPrefixes = raw
            .replace("\n", " ")
            .replace(Regex("^(?i)(quick|title|topic|chat|subject|summary)\\s*:\\s*"), "")
            // Strip emojis & surrogate pairs / dingbats / symbols
            .replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+"), "")
            .replace(Regex("[\\u2600-\\u27BF\\uFE00-\\uFE0F]+"), "")
            .replace(Regex("[\"'“”‘’`*#.:;!?—–-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (withoutPrefixes.isEmpty()) return ""
        val words = withoutPrefixes.split(" ").filter { it.isNotBlank() }
        return when {
            words.isEmpty() -> ""
            words.size <= 4 -> words.joinToString(" ").take(42).trim()
            else -> words.take(4).joinToString(" ").take(42).trim()
        }
    }

    private fun fallbackFirstWordsTitle(prompt: String): String {
        val cleaned = cleanGeneratedTitle(prompt)
        if (cleaned.isEmpty()) return "New Chat"
        return cleaned
    }

    internal fun firebaseResponse(
        turns: List<ConversationTurn>,
        system: String,
        model: SparkAiModel,
        intensity: ReasoningIntensity,
        researched: Boolean,
        tools: List<com.google.firebase.ai.type.Tool>? = null
    ): Flow<GeminiStreamEvent> = flow {
        val contents = buildFirebaseFallbackContents(turns, researched)
        val safety = if (isTeenSafeguardsActive()) strictFirebaseSafetySettings() else null
        emitAll(firebaseChatEvents(intensity, researched, firebaseText) { thinking ->
            FirebaseTurn(model.firebasePrimaryModel, system, contents,
                buildFirebaseGenerationConfig(intensity, thinking), safety, tools)
        })
    }

    internal fun buildFirebaseGenerationConfig(
        reasoningIntensity: ReasoningIntensity,
        includeThinkingConfig: Boolean = true
    ): GenerationConfig {
        return generationConfig {
            temperature = reasoningIntensity.temperature
            maxOutputTokens = reasoningIntensity.maxOutputTokens
            if (includeThinkingConfig && reasoningIntensity.thinkingBudgetTokens > 0) {
                thinkingConfig = thinkingConfig {
                    thinkingBudget = reasoningIntensity.thinkingBudgetTokens
                }
            }
        }
    }

    internal fun buildFirebaseFallbackContents(
        turns: List<ConversationTurn>,
        webSearchEnabled: Boolean
    ): List<Content> {
        // A truncated window can start with a model turn. Offline retries can
        // leave an empty assistant placeholder between two user messages.
        // Never generate a substitute user message for an empty conversation.
        val valid = turns.filter { it.text.isNotBlank() || it.inlineAttachments.isNotEmpty() }
            .dropWhile { !it.isUser }
        if (valid.lastOrNull()?.isUser != true) throw SparkChatFailure(SparkChatFailure.Reason.INPUT)
        val lastIndex = valid.lastIndex
        return valid.mapIndexed { idx, turn ->
            val role = if (turn.isUser) "user" else "model"
            val attachments = turn.inlineAttachments
            val imageAttachments = attachments.filter { it.mimeType.startsWith("image/", ignoreCase = true) }
            val decodedBitmaps = try {
                if (imageAttachments.isNotEmpty()) {
                    VisionService.prepareVisionInput(
                        userQuestion = turn.text,
                        attachments = imageAttachments
                    ).images
                } else {
                    emptyList()
                }
            } catch (_: Exception) {
                emptyList()
            }

            content(role) {
                // 1. Images: prefer validated decoded Bitmap, fall back to raw inlineData bytes
                if (decodedBitmaps.isNotEmpty()) {
                    decodedBitmaps.forEachIndexed { imgIdx, validatedImg ->
                        val bmp = validatedImg.bitmap
                        if (bmp != null) {
                            image(bmp)
                        } else {
                            imageAttachments.getOrNull(imgIdx)?.let { att ->
                                val rawBytes = runCatching { Base64.decode(att.base64Data, Base64.DEFAULT) }.getOrNull()
                                if (rawBytes != null && rawBytes.isNotEmpty()) {
                                    inlineData(rawBytes, att.mimeType)
                                }
                            }
                        }
                    }
                } else {
                    imageAttachments.forEach { att ->
                        val rawBytes = runCatching { Base64.decode(att.base64Data, Base64.DEFAULT) }.getOrNull()
                        if (rawBytes != null && rawBytes.isNotEmpty()) {
                            inlineData(rawBytes, att.mimeType)
                        }
                    }
                }

                // 2. Non-image binary attachments (PDFs, audio, video, office docs) as inlineData
                attachments.filter { att ->
                    !att.mimeType.startsWith("image/", ignoreCase = true) &&
                        !isTextualMimeType(att.mimeType)
                }.forEach { binAtt ->
                    val rawBytes = runCatching { Base64.decode(binAtt.base64Data, Base64.DEFAULT) }.getOrNull()
                    if (rawBytes != null && rawBytes.isNotEmpty()) {
                        inlineData(rawBytes, binAtt.mimeType)
                    }
                }

                // 3. Text body + decoded text/plain/json/csv attachments
                val textBody = buildString {
                    if (idx == lastIndex && webSearchEnabled && turn.isUser) {
                        appendLine("[Web search & verified research active: provide up-to-date, well-sourced information]")
                    }
                    attachments.filter { isTextualMimeType(it.mimeType) }.forEach { txtAtt ->
                        val decodedText = runCatching {
                            String(Base64.decode(txtAtt.base64Data, Base64.DEFAULT), Charsets.UTF_8)
                        }.getOrDefault("")
                        if (decodedText.isNotBlank()) {
                            appendLine("Attached file (${txtAtt.name}):")
                            appendLine(decodedText.take(6000))
                            appendLine()
                        }
                    }
                    val trimmed = turn.text.trim()
                    if (trimmed.isNotEmpty()) {
                        append(trimmed)
                    } else if (attachments.isNotEmpty()) {
                        append("Please analyze the attached file(s) thoroughly.")
                    }
                }.ifBlank { " " }

                text(textBody)
            }
        }
    }

    private fun isTextualMimeType(mimeType: String): Boolean {
        val lower = mimeType.lowercase()
        return lower.startsWith("text/") ||
            lower == "application/json" ||
            lower == "application/xml" ||
            lower == "application/javascript"
    }

    /**
     * PART D: Generates 3 specific follow-up questions per answer with a Flash-Lite call
     * (JSON, max 6 words each, user's language). No generic ones like "Explain in more detail".
     */
    suspend fun generateFollowUpSuggestions(
        answerText: String,
        userPrompt: String = ""
    ): List<String> {
        val snippet = answerText.replace(Regex("\\s+"), " ").trim().take(1200)
        if (snippet.length < 20 || !isNetworkAvailable(context)) return emptyList()

        val userLangContext = if (userPrompt.isNotBlank()) {
            "User's question: ${userPrompt.replace(Regex("\\s+"), " ").trim().take(240)}\n"
        } else {
            ""
        }
        val prompt =
            "${userLangContext}AI Answer: $snippet\n\n" +
                "Generate exactly 3 specific follow-up questions about the concrete topics in this answer. " +
                "Rules:\n" +
                "1. Maximum 6 words per question.\n" +
                "2. Write in the exact same language as the user/answer.\n" +
                "3. Must be specific to the subject matter — NEVER output generic questions like 'Explain in more detail', 'Can you give an example?', 'What should I do next?', or 'Tell me more'.\n" +
                "4. Return JSON object: {\"questions\": [\"q1\", \"q2\", \"q3\"]}."

        // 1. Try Firebase AI Logic Flash-Lite (gemini-3.5-flash-lite) with structured JSON Schema
        try {
            val jsonSchema = Schema.obj(
                mapOf(
                    "questions" to Schema.array(Schema.string("A specific follow-up question, max 6 words"))
                )
            )
            val flashLiteJsonModel = Firebase.ai.generativeModel(
                modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = jsonSchema
                    temperature = 0.4f
                    maxOutputTokens = 120
                }
            )
            val response = withTimeout(20_000L) {
                flashLiteJsonModel.generateContent(prompt)
            }
            val parsed = filterSpecificFollowUps(extractQuestionsFromJson(response.text.orEmpty()))
            if (parsed.isNotEmpty()) {
                return parsed.take(3)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to REST Flash-Lite keys
        }

        // 2. Fallback to REST Flash-Lite keys with JSON output
        val contentsArray = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().apply { put("text", prompt) })
                })
            })
        }

        val requestObj = JSONObject().apply {
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.4)
                put("maxOutputTokens", 120)
                put("responseMimeType", "application/json")
            })
        }

        val requestBody = requestObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val keySlots = keyManager.getOrderedAvailableKeys(ignoreCooldowns = true)

        for (slot in keySlots) {
            try {
                val response = apiService.streamGenerateContent(
                    model = GeminiConstants.FALLBACK_MODEL,
                    apiKey = slot.apiKey,
                    requestBody = requestBody
                )
                if (response.isSuccessful) {
                    val rawStream = response.body()?.string().orEmpty()
                    val parsedQuestions = filterSpecificFollowUps(extractQuestionsFromJson(rawStream))
                    if (parsedQuestions.isNotEmpty()) {
                        return parsedQuestions.take(3)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // try next key
            }
        }

        return emptyList()
    }

    private fun filterSpecificFollowUps(rawList: List<String>): List<String> {
        val bannedGenericPhrases = listOf(
            "explain in more detail",
            "can you give an example",
            "what should i do next",
            "what are the alternatives",
            "tell me more",
            "elaborate on this",
            "give me more details"
        )
        return rawList.mapNotNull { item ->
            val cleaned = item
                .replace("\n", " ")
                .replace(Regex("[\"'“”`*]+"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.isEmpty()) return@mapNotNull null
            val lower = cleaned.lowercase().removeSuffix("?").removeSuffix(".").trim()
            if (bannedGenericPhrases.any { lower == it || lower.startsWith(it) }) {
                return@mapNotNull null
            }
            val words = cleaned.split(" ").filter { it.isNotBlank() }
            val trimmedWords = if (words.size > 6) {
                val six = words.take(6).joinToString(" ")
                if (cleaned.endsWith("?") && !six.endsWith("?")) "$six?" else six
            } else {
                cleaned
            }
            trimmedWords
        }.distinct()
    }

    private fun extractQuestionsFromJson(rawResponse: String): List<String> {
        val questions = mutableListOf<String>()
        try {
            val trimmedRaw = rawResponse.trim()
            // Direct JSON object {"questions": [...]} or JSON array [...]
            if (trimmedRaw.startsWith("{")) {
                val obj = JSONObject(trimmedRaw)
                val arr = obj.optJSONArray("questions")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val q = arr.optString(i, "").trim()
                        if (q.isNotBlank()) questions.add(q)
                    }
                    if (questions.isNotEmpty()) return questions
                }
            } else if (trimmedRaw.startsWith("[")) {
                val arr = JSONArray(trimmedRaw)
                for (i in 0 until arr.length()) {
                    val q = arr.optString(i, "").trim()
                    if (q.isNotBlank()) questions.add(q)
                }
                if (questions.isNotEmpty()) return questions
            }

            // Otherwise extract from SSE stream data: lines
            val lines = rawResponse.lines().filter { it.startsWith("data:") }
            val sb = StringBuilder()
            for (l in lines) {
                val data = l.removePrefix("data:").trim()
                if (data.isNotBlank() && data != "[DONE]") {
                    val obj = JSONObject(data)
                    val text = obj.optJSONArray("candidates")?.optJSONObject(0)
                        ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                    if (!text.isNullOrBlank()) sb.append(text)
                }
            }
            val assembled = sb.toString().trim().ifEmpty { trimmedRaw }
            if (assembled.startsWith("{")) {
                val obj = JSONObject(assembled)
                val arr = obj.optJSONArray("questions")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val q = arr.optString(i, "").trim()
                        if (q.isNotBlank()) questions.add(q)
                    }
                    if (questions.isNotEmpty()) return questions
                }
            }
            val match = Regex("\\[\\s*\"[^\\]]+\"\\s*\\]").find(assembled)
            val jsonArrayStr = match?.value.orEmpty()
            if (jsonArrayStr.isNotBlank()) {
                val arr = JSONArray(jsonArrayStr.trim())
                for (i in 0 until arr.length()) {
                    val q = arr.getString(i).trim().trim('"', '\'')
                    if (q.isNotBlank()) questions.add(q)
                }
            }
        } catch (_: Exception) {
            // Ignore parse errors
        }
        return questions
    }

    /**
     * Extracts at most 1 concise durable user fact or preference from [userPrompt] using Flash-Lite.
     * Never suggests facts about health, money, politics, religion, sexuality, or minors.
     * Returns null if no durable fact/preference is present.
     */
    suspend fun extractMemoryFactCandidate(userPrompt: String): String? {
        if (!com.example.data.memory.SparkMemoryEngine.looksLikePersonalPreferenceOrFact(userPrompt)) {
            return null
        }
        val fallbackFact = com.example.data.memory.SparkMemoryEngine.extractHeuristicFact(userPrompt)
        if (!isNetworkAvailable(context)) {
            return fallbackFact
        }

        val extractionPrompt =
            "User message: \"${userPrompt.replace("\n", " ").trim().take(360)}\"\n\n" +
                "Determine if the user explicitly stated a durable personal preference, role, tech stack, language preference, or goal that an AI assistant should remember for future chats.\n" +
                "STRICT RULES:\n" +
                "1. NEVER suggest facts about health, medical conditions, money, income, finances, politics, religion, sexuality, or minors/children.\n" +
                "2. Ignore transient one-off questions.\n" +
                "3. Keep the extracted fact concise (4 to 14 words, e.g., \"Prefers concise Kotlin and Jetpack Compose examples\").\n" +
                "4. Return JSON ONLY: {\"shouldSave\": true/false, \"fact\": \"short fact or empty\"}."

        // 1. Try Firebase AI Logic Flash-Lite
        try {
            val jsonSchema = Schema.obj(
                mapOf(
                    "shouldSave" to Schema.boolean("Whether a safe, durable fact/preference was stated"),
                    "fact" to Schema.string("Concise 4-14 word fact, or empty string")
                )
            )
            val flashLiteModel = Firebase.ai.generativeModel(
                modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = jsonSchema
                    temperature = 0.1f
                    maxOutputTokens = 80
                }
            )
            val resp = withTimeout(12_000L) {
                flashLiteModel.generateContent(extractionPrompt)
            }
            val parsed = parseExtractedMemoryFact(resp.text.orEmpty())
            if (parsed != null) return parsed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to REST Flash-Lite keys
        }

        // 2. Fallback to REST Flash-Lite with 3-key failover
        val contentsArray = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().apply { put("text", extractionPrompt) })
                })
            })
        }
        val requestObj = JSONObject().apply {
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.1)
                put("maxOutputTokens", 80)
                put("responseMimeType", "application/json")
            })
        }
        val requestBody = requestObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val keySlots = keyManager.getOrderedAvailableKeys(ignoreCooldowns = true)

        for (slot in keySlots) {
            try {
                val response = apiService.streamGenerateContent(
                    model = GeminiConstants.FALLBACK_MODEL,
                    apiKey = slot.apiKey,
                    requestBody = requestBody
                )
                if (response.isSuccessful) {
                    val rawStream = response.body()?.string().orEmpty()
                    val parsed = parseExtractedMemoryFact(rawStream)
                    if (parsed != null) return parsed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // try next key
            }
        }

        return fallbackFact
    }

    private fun parseExtractedMemoryFact(rawResponse: String): String? {
        try {
            val trimmed = rawResponse.trim()
            val candidateJson = if (trimmed.startsWith("{")) {
                trimmed
            } else {
                val lines = rawResponse.lines().filter { it.startsWith("data:") }
                val sb = StringBuilder()
                for (l in lines) {
                    val data = l.removePrefix("data:").trim()
                    if (data.isNotBlank() && data != "[DONE]") {
                        val obj = JSONObject(data)
                        val text = obj.optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                        if (!text.isNullOrBlank()) sb.append(text)
                    }
                }
                sb.toString().trim().ifEmpty { trimmed }
            }
            val startBrace = candidateJson.indexOf('{')
            val endBrace = candidateJson.lastIndexOf('}')
            if (startBrace >= 0 && endBrace > startBrace) {
                val obj = JSONObject(candidateJson.substring(startBrace, endBrace + 1))
                val shouldSave = obj.optBoolean("shouldSave", false)
                val fact = obj.optString("fact", "").trim().removeSuffix(".")
                if (!shouldSave || fact.length < 5) return null
                if (com.example.data.memory.SparkMemoryEngine.isSensitiveMemoryTopic(fact)) return null
                val alreadySaved = com.example.data.memory.SparkMemoryEngine.memories.value.any {
                    it.content.equals(fact, ignoreCase = true)
                }
                if (alreadySaved) return null
                return fact.take(140)
            }
        } catch (_: Exception) {
        }
        return null
    }

    /**
     * Executes a fast Flash-Lite or Pro unary call with 3-key failover and Firebase AI Logic fallback.
     * Supports JSON output mode, inline attachments (images/PDF/audio), URL context tool (`url_context`),
     * and YouTube video URL understanding (`file_data` with `file_uri`).
     */
    suspend fun generateQuickResponse(
        systemInstruction: String,
        userPrompt: String,
        inlineAttachments: List<ResolvedInlineAttachment> = emptyList(),
        jsonMode: Boolean = false,
        useUrlContext: Boolean = false,
        youtubeVideoUrl: String? = null,
        preferFlashLite: Boolean = true,
        maxOutputTokens: Int = 1400,
        temperature: Float = 0.3f
    ): Result<String> {
        if (!isNetworkAvailable(context)) {
            return Result.failure(NoInternetException())
        }

        // 1. Try Firebase AI Logic first when no REST-specific tools (url_context / youtube file_uri / audio) are required
        val hasSpecialRestParts = useUrlContext || !youtubeVideoUrl.isNullOrBlank() ||
            inlineAttachments.any { !it.mimeType.startsWith("image/") && it.mimeType != "text/plain" }

        if (!hasSpecialRestParts) {
            try {
                val modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL
                val fbModel = Firebase.ai.generativeModel(
                    modelName = modelName,
                    systemInstruction = content { text(systemInstruction) },
                    generationConfig = generationConfig {
                        this.temperature = temperature
                        this.maxOutputTokens = maxOutputTokens
                        if (jsonMode) {
                            this.responseMimeType = "application/json"
                        }
                    }
                )
                val turn = ConversationTurn(
                    isUser = true,
                    text = userPrompt,
                    inlineAttachments = inlineAttachments
                )
                val fbContents = buildFirebaseFallbackContents(listOf(turn), false)
                val resp = withTimeout(25_000L) {
                    fbModel.generateContent(fbContents)
                }
                val text = resp.text.orEmpty().trim()
                if (text.isNotEmpty()) {
                    return Result.success(text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Fall through to 3-key REST failover
            }
        }

        // 2. REST 3-key failover
        val candidateRequests = buildQuickCandidateRequests(
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            inlineAttachments = inlineAttachments,
            jsonMode = jsonMode,
            useUrlContext = useUrlContext,
            youtubeVideoUrl = youtubeVideoUrl,
            maxOutputTokens = maxOutputTokens,
            temperature = temperature
        )

        val models = if (preferFlashLite) {
            listOf(GeminiConstants.FALLBACK_MODEL, GeminiConstants.PRIMARY_MODEL)
        } else {
            listOf(GeminiConstants.PRIMARY_MODEL, GeminiConstants.FALLBACK_MODEL)
        }

        for (modelName in models) {
            val keySlots = keyManager.getOrderedAvailableKeys(ignoreCooldowns = true)
            for (slot in keySlots) {
                for (reqObj in candidateRequests) {
                    try {
                        val requestBody = reqObj.toString()
                            .toRequestBody("application/json; charset=utf-8".toMediaType())
                        val response = apiService.streamGenerateContent(
                            model = modelName,
                            apiKey = slot.apiKey,
                            requestBody = requestBody
                        )
                        if (!response.isSuccessful) {
                            val code = response.code()
                            val errStr = try { response.errorBody()?.string().orEmpty() } catch (_: Exception) { "" }
                            if (code == 400 && candidateRequests.size > 1 && !errStr.contains("API_KEY_INVALID", true)) {
                                continue
                            }
                            handleHttpErrorForKey(slot.index, code, errStr)
                            break
                        }
                        val body = response.body() ?: continue
                        val sb = StringBuilder()
                        body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                val rawLine = line?.trim() ?: continue
                                if (!rawLine.startsWith("data:")) continue
                                val payload = rawLine.removePrefix("data:").trim()
                                if (payload.isEmpty() || payload == "[DONE]") continue
                                val parsed = parseSseChunk(payload, mutableSetOf(), mutableMapOf())
                                if (parsed.textDelta.isNotEmpty()) {
                                    sb.append(parsed.textDelta)
                                }
                            }
                        }
                        val full = sb.toString().trim()
                        if (full.isNotEmpty()) {
                            return Result.success(full)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        continue
                    }
                }
            }
        }

        // 3. Final fallback to Firebase AI Logic even if special parts were requested
        try {
            val fbModel = Firebase.ai.generativeModel(
                modelName = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
                systemInstruction = content { text(systemInstruction) },
                generationConfig = generationConfig {
                    this.temperature = temperature
                    this.maxOutputTokens = maxOutputTokens
                    if (jsonMode) {
                        this.responseMimeType = "application/json"
                    }
                }
            )
            val resp = withTimeout(25_000L) {
                fbModel.generateContent(userPrompt)
            }
            val text = resp.text.orEmpty().trim()
            if (text.isNotEmpty()) {
                return Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }

        return Result.failure(AllKeysExhaustedException())
    }

    private fun buildQuickCandidateRequests(
        systemInstruction: String,
        userPrompt: String,
        inlineAttachments: List<ResolvedInlineAttachment>,
        jsonMode: Boolean,
        useUrlContext: Boolean,
        youtubeVideoUrl: String?,
        maxOutputTokens: Int,
        temperature: Float
    ): List<JSONObject> {
        val list = mutableListOf<JSONObject>()

        fun createBase(
            includeYoutubeFileUri: Boolean,
            includeUrlContextTool: Boolean,
            includeGoogleSearchTool: Boolean
        ): JSONObject {
            val root = JSONObject()
            root.put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
            val genConfig = JSONObject()
                .put("temperature", temperature.toDouble())
                .put("maxOutputTokens", maxOutputTokens)
            if (jsonMode && !includeUrlContextTool && !includeGoogleSearchTool) {
                genConfig.put("responseMimeType", "application/json")
            }
            root.put("generationConfig", genConfig)

            val partsArray = JSONArray()
            if (includeYoutubeFileUri && !youtubeVideoUrl.isNullOrBlank()) {
                partsArray.put(
                    JSONObject().put(
                        "file_data",
                        JSONObject()
                            .put("mime_type", "video/*")
                            .put("file_uri", youtubeVideoUrl)
                    )
                )
            }
            for (att in inlineAttachments) {
                if (att.base64Data.isNotEmpty()) {
                    partsArray.put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", att.mimeType)
                                .put("data", att.base64Data)
                        )
                    )
                }
            }
            partsArray.put(JSONObject().put("text", userPrompt))

            root.put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", partsArray)
                )
            )

            val toolsArr = JSONArray()
            if (includeUrlContextTool) {
                toolsArr.put(JSONObject().put("url_context", JSONObject()))
            }
            if (includeGoogleSearchTool) {
                toolsArr.put(JSONObject().put("google_search", JSONObject()))
            }
            if (toolsArr.length() > 0) {
                root.put("tools", toolsArr)
            }
            return root
        }

        if (!youtubeVideoUrl.isNullOrBlank()) {
            // Try native YouTube video file_data first, then url_context + google_search fallback
            list.add(createBase(includeYoutubeFileUri = true, includeUrlContextTool = false, includeGoogleSearchTool = false))
            list.add(createBase(includeYoutubeFileUri = false, includeUrlContextTool = true, includeGoogleSearchTool = true))
            list.add(createBase(includeYoutubeFileUri = false, includeUrlContextTool = false, includeGoogleSearchTool = true))
        } else if (useUrlContext) {
            // Try url_context + google_search first, then google_search, then plain
            list.add(createBase(includeYoutubeFileUri = false, includeUrlContextTool = true, includeGoogleSearchTool = true))
            list.add(createBase(includeYoutubeFileUri = false, includeUrlContextTool = false, includeGoogleSearchTool = true))
            list.add(createBase(includeYoutubeFileUri = false, includeUrlContextTool = false, includeGoogleSearchTool = false))
        } else {
            list.add(createBase(includeYoutubeFileUri = false, includeUrlContextTool = false, includeGoogleSearchTool = false))
        }

        return list
    }
}
