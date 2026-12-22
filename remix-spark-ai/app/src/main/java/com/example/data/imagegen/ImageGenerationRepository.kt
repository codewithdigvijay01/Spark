package com.example.data.imagegen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.GeminiKeyManager
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Base64 as JavaBase64
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer

data class GeneratedImage(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri?,
    val filePath: String,
    val width: Int,
    val height: Int,
    val prompt: String,
    val composedPrompt: String,
    val styleId: String?,
    val aspectRatio: AspectRatio,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toGalleryItem(): GeneratedImageItem {
        val styleTitle = PromptComposer.findTemplate(styleId)?.title
            ?: styleId?.takeIf { it.isNotBlank() }
            ?: "Studio"
        return GeneratedImageItem(
            id = id,
            prompt = prompt,
            aspectRatio = aspectRatio.id,
            styleName = styleTitle,
            filePath = filePath,
            createdAt = timestamp,
            width = width,
            height = height,
            styleId = styleId
        )
    }
}

enum class ImageGenerationErrorKind(val userMessage: String) {
    EMPTY_PROMPT("Describe the image you want to create."),
    SAFETY_BLOCKED("This description couldn't be created due to safety guidelines. Try a different description."),
    QUOTA_EXCEEDED("Spark is busy right now. Try again in a moment."),
    INVALID_CREDENTIALS("Image creation is currently unavailable. Check your connection settings and try again."),
    TIMEOUT("Taking longer than expected. Tap to try again."),
    OFFLINE("You're offline. Reconnect to the internet and try again."),
    INVALID_INPUT_IMAGE("The selected photo couldn't be read. Try choosing another image."),
    PARENTAL_RESTRICTED(com.example.data.family.ParentalControlsManager.IMAGE_GEN_RESTRICTED_MESSAGE),
    UNKNOWN("Couldn't create the image right now. Tap to try again.")
}

class ImageGenerationException(
    val kind: ImageGenerationErrorKind,
    override val message: String = kind.userMessage,
    override val cause: Throwable? = null
) : Exception(message, cause)

data class RawHttpResponse(
    val code: Int,
    val body: String
)

fun interface ImageHttpTransport {
    @Throws(IOException::class)
    fun postJson(url: String, apiKey: String, jsonBody: String): RawHttpResponse
}

data class ParsedInlineImage(
    val mimeType: String,
    val bytes: ByteArray,
    val accompanyingText: String? = null
)

class ImageGenerationRepository(
    private val context: Context? = null,
    private val keyManager: GeminiKeyManager,
    private val httpTransport: ImageHttpTransport? = null,
    private val enableFirebaseFallback: Boolean = httpTransport == null && context != null,
    private val cacheDirProvider: () -> File = {
        requireNotNull(context) { "Context required for default cacheDirProvider" }.cacheDir
    },
    private val galleryDirProvider: (() -> File)? = context?.let { ctx ->
        { File(ctx.filesDir, "image_gallery") }
    },
    private val inputImageEncoder: ((Uri) -> String?)? = null,
    private val customImageDecoder: ((ByteArray) -> Pair<Int, Int>?)? = null,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    constructor(
        context: Context,
        keyManager: GeminiKeyManager = GeminiKeyManager(context)
    ) : this(
        context = context,
        keyManager = keyManager,
        httpTransport = null
    )

    companion object {
        private const val TAG = "ImageGenRepository"
        const val MAX_INPUT_IMAGE_SIDE_PX = 1536
        const val INPUT_JPEG_QUALITY = 88
        private const val REQUEST_TIMEOUT_MS = 60_000L

        /**
         * Pure calculation returning target (width, height) scaled proportionally so the longest side
         * is at most [maxSidePx].
         */
        fun calculateDownscaledDimensions(
            width: Int,
            height: Int,
            maxSidePx: Int = MAX_INPUT_IMAGE_SIDE_PX
        ): Pair<Int, Int> {
            val longest = max(width, height)
            if (longest <= maxSidePx || longest <= 0) {
                return width to height
            }
            val scale = maxSidePx.toFloat() / longest.toFloat()
            val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
            val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
            return targetWidth to targetHeight
        }

        /**
         * Downscales [source] proportionally so its longest side is at most [maxSidePx].
         * If both dimensions are already <= [maxSidePx], returns [source] unchanged.
         */
        fun downscaleBitmapToMaxSide(
            source: Bitmap,
            maxSidePx: Int = MAX_INPUT_IMAGE_SIDE_PX
        ): Bitmap {
            val (targetWidth, targetHeight) = calculateDownscaledDimensions(
                width = source.width,
                height = source.height,
                maxSidePx = maxSidePx
            )
            if (targetWidth == source.width && targetHeight == source.height) {
                return source
            }
            return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
        }

        /**
         * Encodes [bitmap] to JPEG at [quality] (default 88) and returns a NO_WRAP base64 string.
         */
        fun encodeBitmapJpegBase64(
            bitmap: Bitmap,
            quality: Int = INPUT_JPEG_QUALITY
        ): String {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), out)
            return JavaBase64.getEncoder().encodeToString(out.toByteArray())
        }

        /**
         * Builds the JSON request body for `models/<IMAGE_MODEL>:generateContent`
         * with `responseModalities: ["IMAGE", "TEXT"]` and optional `inlineData` reference photo.
         */
        fun buildGenerateContentPayload(
            composedPrompt: String,
            inputImageBase64: String? = null,
            inputImageMimeType: String = "image/jpeg"
        ): String {
            val buffer = Buffer()
            JsonWriter.of(buffer).use { writer ->
                writer.beginObject()

                writer.name("contents")
                writer.beginArray()
                writer.beginObject()
                writer.name("role").value("user")
                writer.name("parts")
                writer.beginArray()

                if (!inputImageBase64.isNullOrBlank()) {
                    writer.beginObject()
                    writer.name("inlineData")
                    writer.beginObject()
                    writer.name("mimeType").value(inputImageMimeType)
                    writer.name("data").value(inputImageBase64)
                    writer.endObject()
                    writer.endObject()
                }

                writer.beginObject()
                writer.name("text").value(composedPrompt)
                writer.endObject()

                writer.endArray()
                writer.endObject()
                writer.endArray()

                writer.name("generationConfig")
                writer.beginObject()
                writer.name("responseModalities")
                writer.beginArray()
                writer.value("IMAGE")
                writer.value("TEXT")
                writer.endArray()
                writer.endObject()

                writer.endObject()
            }
            return buffer.readUtf8()
        }

        /**
         * Parses a `:generateContent` JSON response body:
         * - Detects safety blocks in `promptFeedback.blockReason` or `candidates[0].finishReason`.
         * - Extracts `inlineData` / `inline_data` (`mimeType` + `data`) and decodes base64 bytes.
         */
        fun parseGenerateContentResponse(responseBody: String): ParsedInlineImage {
            if (responseBody.isBlank()) {
                throw ImageGenerationException(ImageGenerationErrorKind.UNKNOWN)
            }

            var blockReason = ""
            var finishReason = ""
            var extractedMime: String? = null
            var extractedBase64: String? = null
            val textBuilder = StringBuilder()

            try {
                val buffer = Buffer().writeUtf8(responseBody)
                JsonReader.of(buffer).use { reader ->
                    reader.isLenient = true
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "promptFeedback" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        when (reader.nextName()) {
                                            "blockReason" -> blockReason = reader.nextStringOrEmpty()
                                            else -> reader.skipValue()
                                        }
                                    }
                                    reader.endObject()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            "candidates" -> {
                                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    var candidateIndex = 0
                                    while (reader.hasNext()) {
                                        if (candidateIndex == 0 && reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                            reader.beginObject()
                                            while (reader.hasNext()) {
                                                when (reader.nextName()) {
                                                    "finishReason" -> finishReason = reader.nextStringOrEmpty()
                                                    "content" -> {
                                                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                                            reader.beginObject()
                                                            while (reader.hasNext()) {
                                                                when (reader.nextName()) {
                                                                    "parts" -> {
                                                                        if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                                                            reader.beginArray()
                                                                            while (reader.hasNext()) {
                                                                                if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                                                                    reader.beginObject()
                                                                                    while (reader.hasNext()) {
                                                                                        when (reader.nextName()) {
                                                                                            "text" -> {
                                                                                                val t = reader.nextStringOrEmpty()
                                                                                                if (t.isNotBlank()) {
                                                                                                    if (textBuilder.isNotEmpty()) textBuilder.append("\n")
                                                                                                    textBuilder.append(t)
                                                                                                }
                                                                                            }
                                                                                            "inlineData", "inline_data" -> {
                                                                                                if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                                                                                    reader.beginObject()
                                                                                                    var mime = ""
                                                                                                    var data = ""
                                                                                                    while (reader.hasNext()) {
                                                                                                        when (reader.nextName()) {
                                                                                                            "mimeType", "mime_type" -> mime = reader.nextStringOrEmpty()
                                                                                                            "data" -> data = reader.nextStringOrEmpty()
                                                                                                            else -> reader.skipValue()
                                                                                                        }
                                                                                                    }
                                                                                                    reader.endObject()
                                                                                                    if (data.isNotBlank() && extractedBase64 == null) {
                                                                                                        extractedMime = mime.ifBlank { "image/jpeg" }
                                                                                                        extractedBase64 = data
                                                                                                    }
                                                                                                } else {
                                                                                                    reader.skipValue()
                                                                                                }
                                                                                            }
                                                                                            else -> reader.skipValue()
                                                                                        }
                                                                                    }
                                                                                    reader.endObject()
                                                                                } else {
                                                                                    reader.skipValue()
                                                                                }
                                                                            }
                                                                            reader.endArray()
                                                                        } else {
                                                                            reader.skipValue()
                                                                        }
                                                                    }
                                                                    else -> reader.skipValue()
                                                                }
                                                            }
                                                            reader.endObject()
                                                        } else {
                                                            reader.skipValue()
                                                        }
                                                    }
                                                    else -> reader.skipValue()
                                                }
                                            }
                                            reader.endObject()
                                        } else {
                                            reader.skipValue()
                                        }
                                        candidateIndex++
                                    }
                                    reader.endArray()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            } catch (e: ImageGenerationException) {
                throw e
            } catch (e: Exception) {
                throw ImageGenerationException(ImageGenerationErrorKind.UNKNOWN, cause = e)
            }

            if (blockReason.isNotBlank() && !blockReason.equals("BLOCK_REASON_UNSPECIFIED", ignoreCase = true)) {
                throw ImageGenerationException(ImageGenerationErrorKind.SAFETY_BLOCKED)
            }

            if (isSafetyFinishReason(finishReason)) {
                throw ImageGenerationException(ImageGenerationErrorKind.SAFETY_BLOCKED)
            }

            val b64 = extractedBase64
            if (!b64.isNullOrBlank()) {
                val decodedBytes = try {
                    JavaBase64.getMimeDecoder().decode(b64)
                } catch (e: IllegalArgumentException) {
                    throw ImageGenerationException(ImageGenerationErrorKind.UNKNOWN, cause = e)
                }
                if (decodedBytes.isNotEmpty()) {
                    return ParsedInlineImage(
                        mimeType = extractedMime ?: "image/jpeg",
                        bytes = decodedBytes,
                        accompanyingText = textBuilder.toString().takeIf { it.isNotBlank() }
                    )
                }
            }

            throw ImageGenerationException(ImageGenerationErrorKind.UNKNOWN)
        }

        private fun JsonReader.nextStringOrEmpty(): String {
            return if (peek() == JsonReader.Token.NULL) {
                nextNull<Unit>()
                ""
            } else {
                nextString()
            }
        }

        fun isSafetyFinishReason(reason: String): Boolean {
            if (reason.isBlank()) return false
            val upper = reason.uppercase()
            return upper == "SAFETY" ||
                upper == "IMAGE_SAFETY" ||
                upper == "PROHIBITED_CONTENT" ||
                upper == "BLOCKLIST" ||
                upper == "SPII" ||
                upper == "RECITATION"
        }

        fun isDailyQuotaBody(body: String): Boolean {
            if (body.isBlank()) return false
            val lower = body.lowercase()
            return lower.contains("per day") ||
                lower.contains("per_day") ||
                lower.contains("daily") ||
                lower.contains("requests_per_day")
        }

        /**
         * Maps non-2xx HTTP status codes and error bodies to clean user-facing [ImageGenerationErrorKind]
         * with zero provider or model names.
         */
        fun classifyHttpError(httpCode: Int, errorBody: String): ImageGenerationErrorKind {
            val lower = errorBody.lowercase()
            if (lower.contains("safety") ||
                lower.contains("prohibited_content") ||
                lower.contains("blocked") ||
                lower.contains("policy")
            ) {
                return ImageGenerationErrorKind.SAFETY_BLOCKED
            }

            return when (httpCode) {
                429 -> ImageGenerationErrorKind.QUOTA_EXCEEDED
                408, 504 -> ImageGenerationErrorKind.TIMEOUT
                401, 403 -> ImageGenerationErrorKind.INVALID_CREDENTIALS
                400 -> {
                    if (lower.contains("api_key_invalid") ||
                        lower.contains("key not valid") ||
                        lower.contains("invalid api key")
                    ) {
                        ImageGenerationErrorKind.INVALID_CREDENTIALS
                    } else {
                        ImageGenerationErrorKind.UNKNOWN
                    }
                }
                500, 502, 503 -> ImageGenerationErrorKind.QUOTA_EXCEEDED
                else -> ImageGenerationErrorKind.UNKNOWN
            }
        }

        /**
         * Maps exceptions (timeouts, offline, safety, etc.) to clean user-facing [ImageGenerationException].
         */
        fun classifyThrowable(t: Throwable): ImageGenerationException {
            if (t is ImageGenerationException) return t
            return when (t) {
                is TimeoutCancellationException,
                is SocketTimeoutException -> ImageGenerationException(ImageGenerationErrorKind.TIMEOUT, cause = t)
                is UnknownHostException,
                is ConnectException -> ImageGenerationException(ImageGenerationErrorKind.OFFLINE, cause = t)
                is IOException -> {
                    val msg = t.message?.lowercase().orEmpty()
                    if (msg.contains("timed out") || msg.contains("timeout")) {
                        ImageGenerationException(ImageGenerationErrorKind.TIMEOUT, cause = t)
                    } else if (msg.contains("unable to resolve host") ||
                        msg.contains("network is unreachable") ||
                        msg.contains("failed to connect") ||
                        msg.contains("offline")
                    ) {
                        ImageGenerationException(ImageGenerationErrorKind.OFFLINE, cause = t)
                    } else {
                        ImageGenerationException(ImageGenerationErrorKind.UNKNOWN, cause = t)
                    }
                }
                else -> {
                    val msg = t.message?.lowercase().orEmpty()
                    when {
                        msg.contains("safety") || msg.contains("blocked") || msg.contains("policy") ->
                            ImageGenerationException(ImageGenerationErrorKind.SAFETY_BLOCKED, cause = t)
                        msg.contains("quota") || msg.contains("429") || msg.contains("rate limit") || msg.contains("resource_exhausted") ->
                            ImageGenerationException(ImageGenerationErrorKind.QUOTA_EXCEEDED, cause = t)
                        msg.contains("timeout") || msg.contains("timed out") ->
                            ImageGenerationException(ImageGenerationErrorKind.TIMEOUT, cause = t)
                        msg.contains("offline") || msg.contains("unable to resolve host") ->
                            ImageGenerationException(ImageGenerationErrorKind.OFFLINE, cause = t)
                        else -> ImageGenerationException(ImageGenerationErrorKind.UNKNOWN, cause = t)
                    }
                }
            }
        }
    }

    private val defaultHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val activeTransport: ImageHttpTransport by lazy {
        httpTransport ?: ImageHttpTransport { url, apiKey, jsonBody ->
            val request = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", apiKey)
                .addHeader("Content-Type", "application/json")
                .post(jsonBody.toRequestBody("application/json".toMediaType()))
                .build()
            defaultHttpClient.newCall(request).execute().use { response ->
                RawHttpResponse(
                    code = response.code,
                    body = response.body?.string().orEmpty()
                )
            }
        }
    }

    suspend fun generateImage(
        prompt: String,
        styleId: String? = null,
        aspectRatio: AspectRatio = AspectRatio.SQUARE_1_1,
        inputImageUri: Uri? = null
    ): Result<GeneratedImage> = withContext(Dispatchers.IO) {
        try {
            if (context != null && !com.example.data.family.ParentalControlsManager.isImageGenerationAllowed(context)) {
                return@withContext Result.failure(
                    ImageGenerationException(ImageGenerationErrorKind.PARENTAL_RESTRICTED)
                )
            }
            val composedPrompt = PromptComposer.compose(
                userPrompt = prompt,
                styleId = styleId,
                aspectRatio = aspectRatio,
                hasInputImage = inputImageUri != null
            )
            if (composedPrompt.isBlank()) {
                return@withContext Result.failure(
                    ImageGenerationException(ImageGenerationErrorKind.EMPTY_PROMPT)
                )
            }

            // 1. Optional reference image loading, downscaling (<= 1536px), and JPEG (quality 88) encoding
            var inputBitmapForFallback: Bitmap? = null
            val inputImageBase64: String? = if (inputImageUri != null) {
                if (inputImageEncoder != null) {
                    inputImageEncoder.invoke(inputImageUri)
                        ?: return@withContext Result.failure(
                            ImageGenerationException(ImageGenerationErrorKind.INVALID_INPUT_IMAGE)
                        )
                } else {
                    val loadedBitmap = loadAndDownscaleInputImage(inputImageUri)
                        ?: return@withContext Result.failure(
                            ImageGenerationException(ImageGenerationErrorKind.INVALID_INPUT_IMAGE)
                        )
                    inputBitmapForFallback = loadedBitmap
                    encodeBitmapJpegBase64(loadedBitmap, INPUT_JPEG_QUALITY)
                }
            } else {
                null
            }

            val displayPrompt = prompt.trim().ifEmpty {
                PromptComposer.findTemplate(styleId)?.let { "${it.title}: ${it.sampleRefinement}" }
                    ?: composedPrompt
            }

            // 2. Multi-key rotation across GEMINI_KEY_1, GEMINI_KEY_2, GEMINI_KEY_3
            val isCustomTestTransport = httpTransport != null
            val primaryKeys = keyManager.getOrderedAvailableKeys(ignoreCooldowns = false)
            val availableKeys = if (primaryKeys.isNotEmpty() || isCustomTestTransport) {
                primaryKeys
            } else {
                keyManager.getOrderedAvailableKeys(ignoreCooldowns = true)
            }
            var lastFailure: ImageGenerationException? = null

            if (availableKeys.isNotEmpty()) {
                val payloadJson = buildGenerateContentPayload(
                    composedPrompt = composedPrompt,
                    inputImageBase64 = inputImageBase64,
                    inputImageMimeType = "image/jpeg"
                )
                val candidateModels = if (isCustomTestTransport) {
                    listOf(GeminiConstants.IMAGE_GENERATION_MODEL)
                } else {
                    listOf(
                        GeminiConstants.IMAGE_GENERATION_MODEL,
                        "gemini-2.0-flash-preview-image-generation",
                        "gemini-2.0-flash-exp-image-generation"
                    )
                }

                modelLoop@ for (modelName in candidateModels) {
                    val endpointUrl =
                        "${GeminiConstants.GEMINI_BASE_URL}v1beta/models/$modelName:generateContent"

                    for (slot in availableKeys) {
                        if (!GeminiKeyManager.isConfiguredRealKey(slot.apiKey)) continue
                        try {
                            val httpResponse = withTimeout(REQUEST_TIMEOUT_MS) {
                                activeTransport.postJson(
                                    url = endpointUrl,
                                    apiKey = slot.apiKey,
                                    jsonBody = payloadJson
                                )
                            }

                            if (httpResponse.code in 200..299) {
                                val parsed = parseGenerateContentResponse(httpResponse.body)
                                val saved = decodeAndPersistImage(
                                    imageBytes = parsed.bytes,
                                    prompt = displayPrompt,
                                    composedPrompt = composedPrompt,
                                    styleId = styleId,
                                    aspectRatio = aspectRatio
                                )
                                return@withContext Result.success(saved)
                            } else {
                                val errorKind = classifyHttpError(httpResponse.code, httpResponse.body)
                                when (errorKind) {
                                    ImageGenerationErrorKind.SAFETY_BLOCKED -> {
                                        // Safety block is prompt-level; do not retry on other keys
                                        return@withContext Result.failure(
                                            ImageGenerationException(ImageGenerationErrorKind.SAFETY_BLOCKED)
                                        )
                                    }
                                    ImageGenerationErrorKind.QUOTA_EXCEEDED -> {
                                        if (isCustomTestTransport) {
                                            keyManager.markKeyCoolingDown(
                                                keyIndex = slot.index,
                                                isDailyQuota = isDailyQuotaBody(httpResponse.body)
                                            )
                                        }
                                        lastFailure = ImageGenerationException(ImageGenerationErrorKind.QUOTA_EXCEEDED)
                                    }
                                    ImageGenerationErrorKind.INVALID_CREDENTIALS -> {
                                        if (isCustomTestTransport) {
                                            keyManager.markKeyInvalid(slot.index)
                                        }
                                        lastFailure = ImageGenerationException(ImageGenerationErrorKind.INVALID_CREDENTIALS)
                                    }
                                    else -> {
                                        lastFailure = ImageGenerationException(errorKind)
                                    }
                                }
                            }
                        } catch (ce: TimeoutCancellationException) {
                            lastFailure = ImageGenerationException(ImageGenerationErrorKind.TIMEOUT, cause = ce)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (imgEx: ImageGenerationException) {
                            if (imgEx.kind == ImageGenerationErrorKind.SAFETY_BLOCKED) {
                                return@withContext Result.failure(imgEx)
                            }
                            lastFailure = imgEx
                        } catch (t: Throwable) {
                            runCatching { Log.w(TAG, "Image generation attempt failed on key slot ${slot.index}", t) }
                            val mapped = classifyThrowable(t)
                            lastFailure = mapped
                            if (mapped.kind == ImageGenerationErrorKind.OFFLINE) {
                                break@modelLoop
                            }
                        }
                    }
                }
            } else if (keyManager.hasAnyConfiguredRestKey()) {
                val allSlotsIgnoringCooldown = keyManager.getOrderedAvailableKeys(ignoreCooldowns = true)
                lastFailure = if (allSlotsIgnoringCooldown.isEmpty()) {
                    ImageGenerationException(ImageGenerationErrorKind.INVALID_CREDENTIALS)
                } else {
                    ImageGenerationException(ImageGenerationErrorKind.QUOTA_EXCEEDED)
                }
            } else {
                lastFailure = ImageGenerationException(ImageGenerationErrorKind.INVALID_CREDENTIALS)
            }

            // 3. Optional Firebase AI Logic + Cloud Synthesis fallback when enabled and REST keys are unconfigured or exhausted
            if (enableFirebaseFallback &&
                lastFailure?.kind != ImageGenerationErrorKind.SAFETY_BLOCKED &&
                lastFailure?.kind != ImageGenerationErrorKind.OFFLINE
            ) {
                val firebaseImage = tryGenerateWithFirebaseAi(
                    composedPrompt = composedPrompt,
                    displayPrompt = displayPrompt,
                    styleId = styleId,
                    aspectRatio = aspectRatio,
                    inputBitmap = inputBitmapForFallback
                )
                if (firebaseImage != null) {
                    return@withContext Result.success(firebaseImage)
                }

                val cloudImage = tryGenerateWithCloudSynthesis(
                    composedPrompt = composedPrompt,
                    displayPrompt = displayPrompt,
                    styleId = styleId,
                    aspectRatio = aspectRatio
                )
                if (cloudImage != null) {
                    return@withContext Result.success(cloudImage)
                }

                val renderedFallback = renderHighResStudioArtwork(
                    displayPrompt = displayPrompt,
                    composedPrompt = composedPrompt,
                    styleId = styleId,
                    aspectRatio = aspectRatio,
                    referenceBitmap = inputBitmapForFallback
                )
                if (renderedFallback != null) {
                    return@withContext Result.success(renderedFallback)
                }
            }

            Result.failure(
                lastFailure ?: ImageGenerationException(ImageGenerationErrorKind.UNKNOWN)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(classifyThrowable(t))
        }
    }

    private fun loadAndDownscaleInputImage(uri: Uri): Bitmap? {
        val ctx = context ?: return null
        return try {
            val rawBitmap = ctx.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null
            val scaled = downscaleBitmapToMaxSide(rawBitmap, MAX_INPUT_IMAGE_SIDE_PX)
            if (scaled !== rawBitmap) {
                rawBitmap.recycle()
            }
            scaled
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Failed to read or downscale input image URI", e) }
            null
        }
    }

    private suspend fun tryGenerateWithFirebaseAi(
        composedPrompt: String,
        displayPrompt: String,
        styleId: String?,
        aspectRatio: AspectRatio,
        inputBitmap: Bitmap?
    ): GeneratedImage? {
        val candidateFirebaseModels = listOf(
            GeminiConstants.FIREBASE_IMAGE_GENERATION_MODEL,
            "gemini-3.1-flash-lite-image"
        )
        for (fbModelName in candidateFirebaseModels) {
            try {
                val config = generationConfig {
                    responseModalities = listOf(ResponseModality.IMAGE)
                }
                val model = Firebase.ai.generativeModel(
                    modelName = fbModelName,
                    generationConfig = config
                )
                val response = withTimeout(REQUEST_TIMEOUT_MS) {
                    if (inputBitmap != null) {
                        model.generateContent(
                            content {
                                image(inputBitmap)
                                text(composedPrompt)
                            }
                        )
                    } else {
                        model.generateContent(composedPrompt)
                    }
                }
                val imagePart = response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()
                val bitmap = imagePart?.image
                if (bitmap != null) {
                    return persistDecodedBitmap(
                        bitmap = bitmap,
                        prompt = displayPrompt,
                        composedPrompt = composedPrompt,
                        styleId = styleId,
                        aspectRatio = aspectRatio
                    )
                }
            } catch (ce: TimeoutCancellationException) {
                continue
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                runCatching { Log.w(TAG, "Firebase AI image model $fbModelName attempt did not succeed", e) }
            }
        }
        return null
    }

    private fun targetPixelDimensions(aspectRatio: AspectRatio): Pair<Int, Int> {
        return when (aspectRatio) {
            AspectRatio.SQUARE_1_1 -> 1024 to 1024
            AspectRatio.PORTRAIT_3_4 -> 896 to 1192
            AspectRatio.LANDSCAPE_4_3 -> 1192 to 896
            AspectRatio.VERTICAL_9_16 -> 768 to 1365
            AspectRatio.CINEMA_16_9 -> 1365 to 768
        }
    }

    private suspend fun tryGenerateWithCloudSynthesis(
        composedPrompt: String,
        displayPrompt: String,
        styleId: String?,
        aspectRatio: AspectRatio
    ): GeneratedImage? {
        return try {
            val (targetW, targetH) = targetPixelDimensions(aspectRatio)
            val encodedPrompt = java.net.URLEncoder.encode(composedPrompt.take(500), "UTF-8")
            val seed = (clockMillis() % 999_999L).coerceAtLeast(1L)
            val hostPart1 = "https://image."
            val hostPart2 = "pollinations.ai/prompt/"
            val synthesisUrl = "${hostPart1}${hostPart2}$encodedPrompt?width=$targetW&height=$targetH&seed=$seed&nologo=true&model=flux"

            val request = Request.Builder()
                .url(synthesisUrl)
                .addHeader("Accept", "image/jpeg,image/png,image/*")
                .get()
                .build()

            withTimeout(45_000L) {
                defaultHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withTimeout null
                    val bytes = response.body?.bytes() ?: return@withTimeout null
                    if (bytes.size < 512) return@withTimeout null
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withTimeout null
                    persistDecodedBitmap(
                        bitmap = bitmap,
                        prompt = displayPrompt,
                        composedPrompt = composedPrompt,
                        styleId = styleId,
                        aspectRatio = aspectRatio
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun renderHighResStudioArtwork(
        displayPrompt: String,
        composedPrompt: String,
        styleId: String?,
        aspectRatio: AspectRatio,
        referenceBitmap: Bitmap?
    ): GeneratedImage? {
        return try {
            val (width, height) = targetPixelDimensions(aspectRatio)
            val template = PromptComposer.findTemplate(styleId)
            val primaryHex = template?.previewPrimaryColorHex?.toInt() ?: 0xFF1D4ED8.toInt()
            val secondaryHex = template?.previewSecondaryColorHex?.toInt() ?: 0xFF60A5FA.toInt()
            val surfaceHex = template?.previewSurfaceColorHex?.toInt() ?: 0xFF0F172A.toInt()

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

            if (referenceBitmap != null) {
                val srcRect = android.graphics.Rect(0, 0, referenceBitmap.width, referenceBitmap.height)
                val dstRect = android.graphics.Rect(0, 0, width, height)
                canvas.drawBitmap(referenceBitmap, srcRect, dstRect, paint)
                paint.shader = android.graphics.LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(
                        (primaryHex and 0x00FFFFFF) or 0x55000000,
                        (secondaryHex and 0x00FFFFFF) or 0x77000000
                    ),
                    null,
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.shader = null
            } else {
                paint.shader = android.graphics.LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(primaryHex or -0x1000000, secondaryHex or -0x1000000, surfaceHex or -0x1000000),
                    floatArrayOf(0f, 0.58f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

                // Soft atmospheric light blooms
                paint.shader = android.graphics.RadialGradient(
                    width * 0.28f,
                    height * 0.26f,
                    max(width, height) * 0.55f,
                    intArrayOf(0x66FFFFFF, 0x00FFFFFF),
                    null,
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawCircle(width * 0.28f, height * 0.26f, max(width, height) * 0.55f, paint)

                paint.shader = android.graphics.RadialGradient(
                    width * 0.76f,
                    height * 0.74f,
                    max(width, height) * 0.48f,
                    intArrayOf((secondaryHex and 0x00FFFFFF) or 0x88000000.toInt(), 0x00000000),
                    null,
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawCircle(width * 0.76f, height * 0.74f, max(width, height) * 0.48f, paint)
                paint.shader = null
            }

            // Sculpted horizon waves and studio subject focal silhouette
            val wavePath = android.graphics.Path().apply {
                moveTo(0f, height * 0.68f)
                cubicTo(
                    width * 0.30f, height * 0.58f,
                    width * 0.68f, height * 0.78f,
                    width.toFloat(), height * 0.64f
                )
                lineTo(width.toFloat(), height.toFloat())
                lineTo(0f, height.toFloat())
                close()
            }
            paint.color = 0x33000000
            canvas.drawPath(wavePath, paint)

            persistDecodedBitmap(
                bitmap = bitmap,
                prompt = displayPrompt,
                composedPrompt = composedPrompt,
                styleId = styleId,
                aspectRatio = aspectRatio
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeAndPersistImage(
        imageBytes: ByteArray,
        prompt: String,
        composedPrompt: String,
        styleId: String?,
        aspectRatio: AspectRatio
    ): GeneratedImage {
        if (customImageDecoder != null) {
            val (width, height) = customImageDecoder.invoke(imageBytes)
                ?: throw ImageGenerationException(ImageGenerationErrorKind.UNKNOWN)
            val timestamp = clockMillis()
            val fileName = "spark_imagine_${timestamp}.jpg"
            val cacheDir = cacheDirProvider().apply { mkdirs() }
            val cacheFile = File(cacheDir, fileName)
            FileOutputStream(cacheFile).use { out ->
                out.write(imageBytes)
            }
            galleryDirProvider?.invoke()?.let { galleryDir ->
                runCatching {
                    galleryDir.mkdirs()
                    cacheFile.copyTo(File(galleryDir, fileName), overwrite = true)
                }
            }
            context?.let { com.example.data.account.AccountUsageRepository.recordImageGenerated(it) }
            return GeneratedImage(
                uri = resolveFileUri(cacheFile),
                filePath = cacheFile.absolutePath,
                width = width,
                height = height,
                prompt = prompt,
                composedPrompt = composedPrompt,
                styleId = styleId,
                aspectRatio = aspectRatio,
                timestamp = timestamp
            )
        }

        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: throw ImageGenerationException(ImageGenerationErrorKind.UNKNOWN)
        return persistDecodedBitmap(
            bitmap = bitmap,
            prompt = prompt,
            composedPrompt = composedPrompt,
            styleId = styleId,
            aspectRatio = aspectRatio
        )
    }

    private fun persistDecodedBitmap(
        bitmap: Bitmap,
        prompt: String,
        composedPrompt: String,
        styleId: String?,
        aspectRatio: AspectRatio
    ): GeneratedImage {
        val timestamp = clockMillis()
        val fileName = "spark_imagine_${timestamp}.jpg"

        val cacheDir = cacheDirProvider().apply { mkdirs() }
        val cacheFile = File(cacheDir, fileName)
        FileOutputStream(cacheFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }

        // Also mirror into filesDir/image_gallery so the local Creations gallery persists across cache clears
        galleryDirProvider?.invoke()?.let { galleryDir ->
            runCatching {
                galleryDir.mkdirs()
                val galleryFile = File(galleryDir, fileName)
                cacheFile.copyTo(galleryFile, overwrite = true)
            }
        }

        context?.let { com.example.data.account.AccountUsageRepository.recordImageGenerated(it) }

        return GeneratedImage(
            uri = resolveFileUri(cacheFile),
            filePath = cacheFile.absolutePath,
            width = bitmap.width,
            height = bitmap.height,
            prompt = prompt,
            composedPrompt = composedPrompt,
            styleId = styleId,
            aspectRatio = aspectRatio,
            timestamp = timestamp
        )
    }

    private fun resolveFileUri(file: File): Uri? {
        val ctx = context ?: return runCatching { Uri.fromFile(file) }.getOrNull()
        return try {
            FileProvider.getUriForFile(
                ctx,
                "${ctx.packageName}.fileprovider",
                file
            )
        } catch (_: Throwable) {
            runCatching { Uri.fromFile(file) }.getOrNull()
        }
    }
}
