package com.example.assistant.live

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.GeminiStreamEvent
import com.example.data.gemini.ResolvedInlineAttachment
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

/**
 * Diagnostic logger for STEP 1 & STEP 2 of the Live mode investigation.
 * Logs process start time, Live button taps, session hide, every startActivity/startService call,
 * MainActivity lifecycle (onCreate / onNewIntent with hex intent flags), and Crashlytics-compatible
 * non-fatal error reports.
 */
object SparkLiveDiag {
    const val TAG = "SparkLiveDiag"

    val processStartElapsedMs: Long = SystemClock.elapsedRealtime()
    val processStartWallMs: Long = System.currentTimeMillis()
    val myPid: Int = Process.myPid()

    fun logLiveButtonTapped(source: String) {
        Log.i(
            TAG,
            "[LIVE_BTN] Tapped Live button from=$source pid=$myPid " +
                "uptimeMs=${SystemClock.elapsedRealtime() - processStartElapsedMs} " +
                "processStartWallMs=$processStartWallMs"
        )
    }

    fun logLiveButtonHandler(source: String) = logLiveButtonTapped(source)

    fun logSessionHide(source: String) {
        Log.i(
            TAG,
            "[SESSION_HIDE] Hiding assistant session from=$source pid=$myPid " +
                "uptimeMs=${SystemClock.elapsedRealtime() - processStartElapsedMs}"
        )
    }

    fun logStartActivity(caller: String, intent: Intent) {
        val component = intent.component?.flattenToShortString() ?: intent.action ?: "implicit"
        val flagsHex = "0x${Integer.toHexString(intent.flags)}"
        Log.i(
            TAG,
            "[START_ACTIVITY] caller=$caller target=$component data=${intent.data} " +
                "flags=$flagsHex pid=$myPid processStartMs=$processStartWallMs"
        )
    }

    fun logStartService(caller: String, intent: Intent, isForeground: Boolean) {
        val component = intent.component?.flattenToShortString() ?: intent.action ?: "service"
        Log.i(
            TAG,
            "[START_SERVICE] caller=$caller target=$component isForeground=$isForeground " +
                "pid=$myPid processStartMs=$processStartWallMs"
        )
    }

    fun logMainActivityLifecycle(event: String, intent: Intent?) {
        val flags = intent?.flags ?: 0
        val flagsHex = "0x${Integer.toHexString(flags)}"
        val action = intent?.action
        val data = intent?.dataString
        val openLiveExtra = intent?.getBooleanExtra("extra_open_live_mode", false) ?: false
        val openChatSessionId = intent?.getStringExtra("extra_open_chat_session_id")
        Log.i(
            TAG,
            "[MAIN_ACTIVITY] event=$event pid=$myPid processStartWallMs=$processStartWallMs " +
                "uptimeMs=${SystemClock.elapsedRealtime() - processStartElapsedMs} " +
                "action=$action data=$data flags=$flagsHex " +
                "extra_open_live_mode=$openLiveExtra extra_open_chat_session_id=$openChatSessionId"
        )
    }

    fun recordNonFatalError(stage: String, throwable: Throwable) {
        Log.e(
            TAG,
            "[LIVE_ERROR] stage=$stage pid=$myPid msg=${throwable.message}",
            throwable
        )
        // Best-effort forward to Firebase Crashlytics if present on classpath
        try {
            val clazz = Class.forName("com.google.firebase.crashlytics.FirebaseCrashlytics")
            val instance = clazz.getMethod("getInstance").invoke(null)
            clazz.getMethod("log", String::class.java)
                .invoke(instance, "SparkLive error at $stage: ${throwable.message}")
            clazz.getMethod("recordException", Throwable::class.java)
                .invoke(instance, throwable)
        } catch (_: Throwable) {
            // Crashlytics optional
        }
    }

    fun logError(stage: String, throwable: Throwable) = recordNonFatalError(stage, throwable)
}

/**
 * Configuration for a Spark Live multimodal session.
 * Input and output speech transcription are enabled so every user utterance and
 * every Spark voice response are persisted to ChatRepository in real time.
 */
data class LiveSessionConfig(
    val modelName: String = "gemini-3.8-flash",
    val inputAudioTranscriptionEnabled: Boolean = true,
    val outputAudioTranscriptionEnabled: Boolean = true,
    val frameIntervalMs: Long = 1000L,
    val systemInstruction: String = """
        You are Spark Live, a real-time voice and screen-aware AI assistant on Android.
        You receive live screenshots of what is currently on the user's screen (~1 fps when the screen changes)
        along with the user's spoken voice queries.
        Rules:
        1. Answer naturally, concisely, and conversationally for spoken voice output (1-3 clear sentences unless asked for detail).
        2. Directly reference what is visible on the screen when relevant (text, UI elements, numbers, charts, images, or apps).
        3. Do not use markdown tables or heavy formatting since your response is spoken aloud and transcribed into the live chat.
    """.trimIndent()
)

data class LiveTranscriptEvent(
    val role: String, // "user" or "model"
    val text: String,
    val isFinal: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Perceptual frame-diff detector so SparkLiveService only sends ~1 frame/sec when the screen actually changed.
 */
object ScreenFrameDiffDetector {
    private const val GRID_SIZE = 16
    private const val CHANGE_THRESHOLD = 0.035f // 3.5% average luminance shift

    fun computeSignature(bitmap: Bitmap): IntArray {
        val signature = IntArray(GRID_SIZE * GRID_SIZE)
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        var idx = 0
        for (gy in 0 until GRID_SIZE) {
            val py = ((gy + 0.5f) * h / GRID_SIZE).toInt().coerceIn(0, h - 1)
            for (gx in 0 until GRID_SIZE) {
                val px = ((gx + 0.5f) * w / GRID_SIZE).toInt().coerceIn(0, w - 1)
                val pixel = bitmap.getPixel(px, py)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                signature[idx++] = (r * 30 + g * 59 + b * 11) / 100
            }
        }
        return signature
    }

    fun hasScreenChanged(previous: IntArray?, current: IntArray): Boolean {
        if (previous == null || previous.size != current.size) return true
        var totalDiff = 0
        for (i in current.indices) {
            totalDiff += abs(current[i] - previous[i])
        }
        val normalizedDiff = totalDiff.toFloat() / (current.size * 255f)
        return normalizedDiff >= CHANGE_THRESHOLD
    }
}

/**
 * Abstraction for the Live backend so both `GeminiLiveBackend` (production Firebase AI Logic / Gemini)
 * and `MockLiveBackend` (for deterministic local testing / offline fallback) work seamlessly.
 */
interface SparkLiveBackend {
    val config: LiveSessionConfig
    val transcriptEvents: Flow<LiveTranscriptEvent>

    suspend fun startSession()
    suspend fun onScreenFrameChanged(frameBitmap: Bitmap)
    suspend fun sendUserSpeech(
        spokenText: String,
        latestFrame: Bitmap?,
        onPartialSpokenReply: (String) -> Unit = {}
    ): String
    suspend fun generateSessionTitle(transcriptHistory: List<Pair<String, String>>): String
    fun cancelCurrentGeneration()
    suspend fun closeSession()
}

/**
 * Deterministic MockLiveBackend for unit/Robolectric tests and offline fallback.
 */
class MockLiveBackend(
    override val config: LiveSessionConfig = LiveSessionConfig()
) : SparkLiveBackend {

    private val _transcriptEvents = MutableSharedFlow<LiveTranscriptEvent>(extraBufferCapacity = 32)
    override val transcriptEvents: Flow<LiveTranscriptEvent> = _transcriptEvents.asSharedFlow()

    @Volatile
    private var latestFrameSummary: String = "the current screen"
    @Volatile
    private var cancelled = false

    override suspend fun startSession() {
        cancelled = false
    }

    override suspend fun onScreenFrameChanged(frameBitmap: Bitmap) {
        latestFrameSummary = "${frameBitmap.width}x${frameBitmap.height} screen view"
    }

    override suspend fun sendUserSpeech(
        spokenText: String,
        latestFrame: Bitmap?,
        onPartialSpokenReply: (String) -> Unit
    ): String {
        cancelled = false
        val cleanUser = spokenText.trim()
        if (config.inputAudioTranscriptionEnabled && cleanUser.isNotEmpty()) {
            _transcriptEvents.emit(LiveTranscriptEvent(role = "user", text = cleanUser, isFinal = true))
        }
        if (latestFrame != null) {
            onScreenFrameChanged(latestFrame)
        }
        val reply = "I can see your $latestFrameSummary. Regarding \"$cleanUser\", everything on screen looks clear and ready."
        if (!cancelled) {
            onPartialSpokenReply(reply)
            if (config.outputAudioTranscriptionEnabled) {
                _transcriptEvents.emit(LiveTranscriptEvent(role = "model", text = reply, isFinal = true))
            }
        }
        return reply
    }

    override suspend fun generateSessionTitle(transcriptHistory: List<Pair<String, String>>): String {
        val firstUser = transcriptHistory.firstOrNull { it.first == "user" }?.second.orEmpty().trim()
        if (firstUser.isBlank()) return "Spark Live Session"
        return firstUser.split(Regex("\\s+")).take(5).joinToString(" ").take(42)
    }

    override fun cancelCurrentGeneration() {
        cancelled = true
    }

    override suspend fun closeSession() {
        cancelled = true
    }
}

/**
 * Production GeminiLiveBackend powered by Firebase AI Logic (`Firebase.ai`) with automatic fallback
 * to `GeminiRestClient` if needed. Streams multimodal screen frames + user voice speech and emits
 * real-time input/output transcriptions.
 */
class GeminiLiveBackend(
    private val appContext: Context,
    override val config: LiveSessionConfig = LiveSessionConfig()
) : SparkLiveBackend {

    private val _transcriptEvents = MutableSharedFlow<LiveTranscriptEvent>(extraBufferCapacity = 64)
    override val transcriptEvents: Flow<LiveTranscriptEvent> = _transcriptEvents.asSharedFlow()

    private val conversationTurns = mutableListOf<ConversationTurn>()

    @Volatile
    private var latestScreenBitmap: Bitmap? = null

    @Volatile
    private var isCancelled: Boolean = false

    private val generativeModel by lazy {
        try {
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = config.modelName,
                generationConfig = generationConfig {
                    temperature = 0.5f
                    maxOutputTokens = 512
                },
                systemInstruction = content {
                    val personalityBlock = com.example.data.customize.PersonalityRepository
                        .buildCurrentPromptBlock(appContext, isSpokenVoiceMode = true)
                    text(
                        if (personalityBlock.isNotBlank()) {
                            "${config.systemInstruction}\n\n$personalityBlock"
                        } else {
                            config.systemInstruction
                        }
                    )
                }
            )
        } catch (e: Exception) {
            SparkLiveDiag.recordNonFatalError("GeminiLiveBackend.initModel", e)
            null
        }
    }

    override suspend fun startSession() {
        isCancelled = false
        conversationTurns.clear()
        Log.i(SparkLiveDiag.TAG, "[LIVE_BACKEND] GeminiLiveBackend session started (model=${config.modelName})")
    }

    override suspend fun onScreenFrameChanged(frameBitmap: Bitmap) {
        latestScreenBitmap = frameBitmap
        Log.d(
            SparkLiveDiag.TAG,
            "[LIVE_BACKEND] Updated changed screen frame (${frameBitmap.width}x${frameBitmap.height})"
        )
    }

    override suspend fun sendUserSpeech(
        spokenText: String,
        latestFrame: Bitmap?,
        onPartialSpokenReply: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        isCancelled = false
        val cleanPrompt = spokenText.trim().ifEmpty { "Describe what is on my screen right now and help me with it." }

        if (config.inputAudioTranscriptionEnabled) {
            _transcriptEvents.emit(
                LiveTranscriptEvent(
                    role = "user",
                    text = cleanPrompt,
                    isFinal = true
                )
            )
        }

        val frameToUse = latestFrame ?: latestScreenBitmap
        val fullResponseBuilder = StringBuilder()

        try {
            val model = generativeModel
            if (model != null) {
                val inputContent = content("user") {
                    if (frameToUse != null && !frameToUse.isRecycled) {
                        image(frameToUse)
                    }
                    val recentContext = if (conversationTurns.isNotEmpty()) {
                        val recentText = conversationTurns.takeLast(6).joinToString("\n") { turn ->
                            val speaker = if (turn.isUser) "User" else "Spark"
                            "$speaker: ${turn.text}"
                        }
                        "Recent Live conversation:\n$recentText\n\nCurrent user voice query: $cleanPrompt"
                    } else {
                        cleanPrompt
                    }
                    text(recentContext)
                }

                model.generateContentStream(inputContent).collect { chunk ->
                    if (isCancelled) return@collect
                    val delta = chunk.text.orEmpty()
                    if (delta.isNotEmpty()) {
                        fullResponseBuilder.append(delta)
                        onPartialSpokenReply(fullResponseBuilder.toString())
                    }
                }
            }
        } catch (e: Exception) {
            SparkLiveDiag.recordNonFatalError("GeminiLiveBackend.firebaseAiStream", e)
        }

        // Fallback to GeminiRestClient if Firebase AI Logic returned empty or encountered an error
        if (fullResponseBuilder.isEmpty() && !isCancelled) {
            try {
                val inlineAttachments = if (frameToUse != null && !frameToUse.isRecycled) {
                    val out = ByteArrayOutputStream()
                    frameToUse.compress(Bitmap.CompressFormat.JPEG, 78, out)
                    val bytes = out.toByteArray()
                    val base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                    listOf(
                        ResolvedInlineAttachment(
                            name = "live_screen.jpg",
                            mimeType = "image/jpeg",
                            base64Data = base64,
                            sizeBytes = bytes.size.toLong()
                        )
                    )
                } else {
                    emptyList()
                }

                val turnsWithCurrent = conversationTurns.takeLast(6) + ConversationTurn(
                    isUser = true,
                    text = cleanPrompt,
                    inlineAttachments = inlineAttachments
                )

                val personalityBlock = com.example.data.customize.PersonalityRepository
                    .buildCurrentPromptBlock(appContext, isSpokenVoiceMode = true)
                val combinedFallbackInstruction = if (personalityBlock.isNotBlank()) {
                    "${config.systemInstruction}\n\n$personalityBlock"
                } else {
                    config.systemInstruction
                }
                GeminiRestClient(appContext).streamChat(
                    historyLast20 = turnsWithCurrent,
                    selectedTool = null,
                    webSearchEnabled = false,
                    extraSystemInstruction = combinedFallbackInstruction
                ).collect { event ->
                    if (isCancelled) return@collect
                    if (event is GeminiStreamEvent.TextChunk) {
                        fullResponseBuilder.append(event.delta)
                        onPartialSpokenReply(fullResponseBuilder.toString())
                    }
                }
            } catch (fallbackErr: Exception) {
                SparkLiveDiag.recordNonFatalError("GeminiLiveBackend.restFallback", fallbackErr)
            }
        }

        val finalReply = fullResponseBuilder.toString().trim().ifEmpty {
            if (frameToUse != null) {
                "I'm looking at your screen (${frameToUse.width}x${frameToUse.height}). Ask me anything about what's displayed here!"
            } else {
                "I'm listening in Spark Live. How can I help with what's on your screen?"
            }
        }

        conversationTurns.add(ConversationTurn(isUser = true, text = cleanPrompt))
        conversationTurns.add(ConversationTurn(isUser = false, text = finalReply))

        if (config.outputAudioTranscriptionEnabled && !isCancelled) {
            _transcriptEvents.emit(
                LiveTranscriptEvent(
                    role = "model",
                    text = finalReply,
                    isFinal = true
                )
            )
        }

        finalReply
    }

    override suspend fun generateSessionTitle(transcriptHistory: List<Pair<String, String>>): String =
        withContext(Dispatchers.IO) {
            val firstUser = transcriptHistory.firstOrNull { it.first == "user" }?.second.orEmpty().trim()
            if (firstUser.isBlank()) return@withContext "Spark Live Session"

            try {
                val sample = transcriptHistory.take(4).joinToString("\n") { (role, text) ->
                    "${if (role == "user") "User" else "Spark"}: ${text.take(120)}"
                }
                val model = generativeModel
                if (model != null) {
                    val response = model.generateContent(
                        content {
                            text("Generate a short 3 to 5 word title for this Spark Live screen-sharing conversation. Return ONLY the title text, no quotes:\n$sample")
                        }
                    )
                    val candidate = response.text?.trim()?.replace("\"", "")?.lines()?.firstOrNull()?.trim()
                    if (!candidate.isNullOrBlank() && candidate.length in 3..48) {
                        return@withContext candidate
                    }
                }
            } catch (_: Exception) {
            }

            firstUser.split(Regex("\\s+")).take(5).joinToString(" ").take(42).ifBlank { "Spark Live Session" }
        }

    override fun cancelCurrentGeneration() {
        isCancelled = true
    }

    override suspend fun closeSession() {
        isCancelled = true
        latestScreenBitmap = null
        conversationTurns.clear()
    }
}
