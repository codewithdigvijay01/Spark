package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import com.example.data.sync.SyncEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ActivityDetectionConfig
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerSetupComplete
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

enum class VoiceEngineConnectionState {
    IDLE,
    CONNECTING,
    ACTIVE,
    RECONNECTING,
    ERROR
}

data class VoiceTranscriptTurn(
    val id: String = java.util.UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class RealTimeVoiceState(
    val isSessionOpen: Boolean = false,
    val connectionState: VoiceEngineConnectionState = VoiceEngineConnectionState.IDLE,
    val isMuted: Boolean = false,
    val isAssistantSpeaking: Boolean = false,
    val isAssistantThinking: Boolean = false,
    val isUserSpeaking: Boolean = false,
    val isManualCaptureHold: Boolean = false,
    val isScreenSharing: Boolean = false,
    val isScreenPaused: Boolean = false,
    val framesSharedCount: Int = 0,
    val micLevel: Float = 0f,
    val speakerLevel: Float = 0f,
    val activeVoiceId: String = VoiceCatalog.DEFAULT_MALE_VOICE_ID,
    val activeModelName: String = "",
    val previewingVoiceId: String? = null,
    val availableRoutes: List<AudioOutputRoute> = listOf(AudioOutputRoute.SPEAKER, AudioOutputRoute.PHONE),
    val partialInputTranscript: String = "",
    val partialOutputTranscript: String = "",
    val transcriptTurns: List<VoiceTranscriptTurn> = emptyList(),
    val errorMessage: String? = null,
    val previewErrorMessage: String? = null,
    val statusHint: String = "Connecting..."
) {
    fun toOrbVisualState(): VoiceOrbVisualState = when {
        connectionState == VoiceEngineConnectionState.ERROR -> VoiceOrbVisualState.ERROR
        connectionState == VoiceEngineConnectionState.CONNECTING ||
            connectionState == VoiceEngineConnectionState.RECONNECTING -> VoiceOrbVisualState.CONNECTING
        isAssistantSpeaking -> VoiceOrbVisualState.SPEAKING
        isAssistantThinking -> VoiceOrbVisualState.THINKING
        isMuted -> VoiceOrbVisualState.MUTED
        isUserSpeaking || micLevel > 0.06f -> VoiceOrbVisualState.LISTENING
        connectionState == VoiceEngineConnectionState.ACTIVE -> VoiceOrbVisualState.LISTENING
        else -> VoiceOrbVisualState.IDLE
    }
}

/**
 * Genuine bidirectional real-time speech-to-speech engine powered by Firebase AI Logic Live API.
 *
 * Uses raw 16kHz PCM mono mic capture (`AudioRecord` with `VOICE_COMMUNICATION`, AEC & NoiseSuppressor),
 * streams 24kHz PCM mono AI audio directly into `AudioTrack`, supports real-time server + client barge-in
 * interruption, instant voice/language switching, Bluetooth/Earpiece/Speaker routing, and live screen frames.
 */
@OptIn(PublicPreviewAPI::class)
object RealTimeVoiceEngine {

    private const val TAG = "SparkRealtimeVoice"
    private const val SAMPLE_RATE_IN = 16_000
    private const val SAMPLE_RATE_OUT = 24_000
    private const val MIC_CHUNK_SHORTS = 640 // 40ms @ 16kHz
    private const val BARGE_IN_RMS_THRESHOLD = 0.23f
    private const val MAX_RECONNECT_ATTEMPTS = 3

    private val LIVE_MODELS = listOf(
        "gemini-2.5-flash-native-audio-preview-12-2025",
        "gemini-3.1-flash-live-preview",
        "gemini-2.5-flash-native-audio-preview-09-2025"
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(RealTimeVoiceState())
    val state: StateFlow<RealTimeVoiceState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var audioRouter: VoiceAudioRouter? = null

    @Volatile
    private var liveSession: LiveSession? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var echoCanceler: AcousticEchoCanceler? = null

    @Volatile
    private var noiseSuppressor: NoiseSuppressor? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    private var audioOutChannel = Channel<ByteArray>(Channel.UNLIMITED)
    private val playbackEpoch = AtomicLong(0L)
    private var speakerIdleTimerJob: Job? = null

    private var connectJob: Job? = null
    private var receiveJob: Job? = null
    private var micJob: Job? = null
    private var playbackJob: Job? = null
    private var routesObserverJob: Job? = null
    private var previewJob: Job? = null
    private var previewTrack: AudioTrack? = null

    @Volatile
    private var isManualPttActive = false

    @Volatile
    private var onFinalTurnCommitted: ((Boolean, String) -> Unit)? = null

    fun setTurnCommittedListener(listener: ((isUser: Boolean, text: String) -> Unit)?) {
        onFinalTurnCommitted = listener
    }

    fun startSession(
        context: Context,
        startMuted: Boolean = false
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!com.example.data.family.ParentalControlsManager.isVoiceAllowed(ctx)) {
            _state.value = _state.value.copy(
                isSessionOpen = false,
                connectionState = VoiceEngineConnectionState.ERROR,
                errorMessage = com.example.data.family.ParentalControlsManager.VOICE_RESTRICTED_MESSAGE,
                statusHint = com.example.data.family.ParentalControlsManager.VOICE_RESTRICTED_MESSAGE
            )
            return
        }
        VoicePreferences.init(ctx)

        if (audioRouter == null) {
            audioRouter = VoiceAudioRouter(ctx)
        }
        observeAudioRoutes()

        val settings = VoicePreferences.state.value
        if (_state.value.isSessionOpen &&
            _state.value.connectionState == VoiceEngineConnectionState.ACTIVE &&
            liveSession != null
        ) {
            // Session already live — just sync mute/audio route cleanly
            if (_state.value.isMuted != startMuted) {
                setMuted(startMuted)
            }
            audioRouter?.applyRoute(settings.audioOutputRoute)
            return
        }

        VoiceSoundEngine.playOpenChime(ctx)
        audioRouter?.startAudioSession(settings.audioOutputRoute)

        _state.value = _state.value.copy(
            isSessionOpen = true,
            connectionState = VoiceEngineConnectionState.CONNECTING,
            isMuted = startMuted,
            isAssistantSpeaking = false,
            isAssistantThinking = false,
            isUserSpeaking = false,
            activeVoiceId = settings.selectedVoiceId,
            errorMessage = null,
            statusHint = "Connecting to Spark Live..."
        )

        launchConnectionPipeline(preserveTranscript = _state.value.transcriptTurns.isNotEmpty())
    }

    fun closeSession(playChime: Boolean = true) {
        val ctx = appContext
        if (playChime && ctx != null && _state.value.isSessionOpen) {
            VoiceSoundEngine.playCloseChime(ctx)
        }
        stopPreview()
        teardownActiveLivePipeline(keepScreenShareState = false)
        audioRouter?.stopAudioSession()
        _state.value = RealTimeVoiceState(
            availableRoutes = audioRouter?.availableRoutes?.value
                ?: listOf(AudioOutputRoute.SPEAKER, AudioOutputRoute.PHONE)
        )
    }

    fun reconnectWithCurrentSettings() {
        val ctx = appContext ?: return
        val settings = VoicePreferences.state.value
        _state.value = _state.value.copy(
            connectionState = VoiceEngineConnectionState.RECONNECTING,
            activeVoiceId = settings.selectedVoiceId,
            errorMessage = null,
            statusHint = "Switching to ${settings.selectedVoice.displayName}..."
        )
        audioRouter?.applyRoute(settings.audioOutputRoute)
        teardownActiveLivePipeline(keepScreenShareState = true)
        launchConnectionPipeline(preserveTranscript = true)
    }

    fun retryConnection() {
        val ctx = appContext ?: return
        startSession(ctx, startMuted = _state.value.isMuted)
    }

    fun setMuted(muted: Boolean) {
        val ctx = appContext
        val previous = _state.value.isMuted
        if (previous == muted) return
        if (ctx != null) {
            VoiceSoundEngine.playMutePulse(ctx, muted)
        }
        _state.value = _state.value.copy(
            isMuted = muted,
            isUserSpeaking = if (muted) false else _state.value.isUserSpeaking,
            micLevel = if (muted) 0f else _state.value.micLevel,
            statusHint = when {
                _state.value.isScreenSharing && muted -> "Screen shared · Mic muted"
                _state.value.isScreenSharing -> "Screen shared · Listening"
                muted -> "Microphone muted"
                VoicePreferences.state.value.automaticListening -> "Listening"
                else -> "Tap orb to talk"
            }
        )
    }

    fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    fun setManualPushToTalk(active: Boolean) {
        val session = liveSession ?: return
        if (_state.value.isMuted) return
        if (active == isManualPttActive) return
        isManualPttActive = active
        _state.value = _state.value.copy(
            isManualCaptureHold = active,
            statusHint = if (active) "Listening..." else "Thinking..."
        )
        scope.launch {
            try {
                if (active) {
                    interruptPlaybackImmediately()
                    session.sendStartActivityRealtime()
                } else {
                    session.sendStopActivityRealtime()
                }
            } catch (e: Exception) {
                Log.w(TAG, "PTT signal error: ${e.message}")
            }
        }
    }

    fun onOrbTapped() {
        val ctx = appContext ?: return
        VoiceSoundEngine.playTapTick(ctx)
        val st = _state.value
        when {
            st.connectionState == VoiceEngineConnectionState.ERROR -> retryConnection()
            st.isAssistantSpeaking && VoicePreferences.state.value.interruptAssistant -> {
                interruptPlaybackImmediately()
                scope.launch {
                    try {
                        liveSession?.sendStartActivityRealtime()
                        if (VoicePreferences.state.value.automaticListening) {
                            delay(80L)
                            liveSession?.sendStopActivityRealtime()
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            st.isMuted -> setMuted(false)
            !VoicePreferences.state.value.automaticListening -> {
                setManualPushToTalk(!isManualPttActive)
            }
        }
    }

    fun applyAudioOutputRoute(route: AudioOutputRoute) {
        val ctx = appContext ?: return
        VoicePreferences.setAudioOutputRoute(ctx, route)
        audioRouter?.applyRoute(route)
    }

    fun sendTypedMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val session = liveSession
        if (session == null || _state.value.connectionState != VoiceEngineConnectionState.ACTIVE) {
            _state.value = _state.value.copy(errorMessage = "Voice session is connecting. Try again in a moment.")
            return
        }

        interruptPlaybackImmediately()
        commitTranscriptTurn(isUser = true, text = clean)
        _state.value = _state.value.copy(
            isAssistantThinking = true,
            partialInputTranscript = "",
            partialOutputTranscript = "",
            statusHint = "Thinking..."
        )

        scope.launch {
            try {
                session.send(
                    content("user") { text(clean) },
                    true
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed sending typed message to LiveSession", e)
                _state.value = _state.value.copy(
                    isAssistantThinking = false,
                    errorMessage = e.localizedMessage ?: "Failed to send message."
                )
            }
        }
    }

    fun updateScreenShareStatus(sharing: Boolean, paused: Boolean = false) {
        _state.value = _state.value.copy(
            isScreenSharing = sharing,
            isScreenPaused = paused,
            framesSharedCount = if (!sharing) 0 else _state.value.framesSharedCount,
            statusHint = when {
                sharing && paused -> "Screen sharing paused"
                sharing && _state.value.isMuted -> "Screen shared · Mic muted"
                sharing -> "Screen shared · Listening"
                _state.value.isMuted -> "Microphone muted"
                else -> "Listening"
            }
        )
    }

    fun sendScreenFrame(bitmap: Bitmap) {
        val session = liveSession ?: return
        if (_state.value.connectionState != VoiceEngineConnectionState.ACTIVE ||
            !_state.value.isScreenSharing ||
            _state.value.isScreenPaused
        ) {
            return
        }
        scope.launch(Dispatchers.Default) {
            try {
                val maxDim = 768
                val w = bitmap.width
                val h = bitmap.height
                val scaled: Bitmap = if (w > maxDim || h > maxDim) {
                    val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (w * ratio).toInt().coerceAtLeast(1),
                        (h * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    bitmap
                }
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 68, baos)
                if (scaled !== bitmap) {
                    scaled.recycle()
                }
                val bytes = baos.toByteArray()
                if (bytes.isNotEmpty()) {
                    session.sendVideoRealtime(InlineData(bytes, "image/jpeg"))
                    _state.value = _state.value.copy(
                        framesSharedCount = _state.value.framesSharedCount + 1
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "sendScreenFrame warning: ${e.message}")
            }
        }
    }

    fun clearTranscript() {
        _state.value = _state.value.copy(
            transcriptTurns = emptyList(),
            partialInputTranscript = "",
            partialOutputTranscript = ""
        )
    }

    /**
     * Plays a real Gemini Live HD audio sample for the requested voice option (`Orus` / `Sulafat`).
     * Does NOT substitute standard Android TTS; surfaces real errors cleanly if offline.
     */
    fun previewVoice(context: Context, voice: VoiceOption) {
        val ctx = context.applicationContext
        appContext = ctx
        if (_state.value.previewingVoiceId == voice.id) {
            stopPreview()
            return
        }
        stopPreview()

        if (!SyncEngine.checkConnectivity(ctx)) {
            _state.value = _state.value.copy(
                previewErrorMessage = "Internet connection required to preview ${voice.displayName}."
            )
            return
        }

        _state.value = _state.value.copy(
            previewingVoiceId = voice.id,
            previewErrorMessage = null
        )

        previewJob = scope.launch {
            var tempSession: LiveSession? = null
            var localTrack: AudioTrack? = null
            try {
                val settings = VoicePreferences.state.value
                val config = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    speechConfig = SpeechConfig(voice = Voice(voice.id))
                }

                tempSession = connectFirstWorkingModel(
                    config = config,
                    systemInstructionText = "Read ONLY the user's sentence aloud naturally. ${settings.selectedTone.liveStyleHint} ${settings.selectedLanguage.instructionHint}",
                    enablePhoneTools = false
                )

                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE_OUT,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(SAMPLE_RATE_OUT)

                localTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE_OUT)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                previewTrack = localTrack
                localTrack.play()

                tempSession.send(
                    content("user") {
                        text("Say briefly and naturally: \"${voice.previewPrompt}\"")
                    },
                    true
                )

                withTimeout(15_000L) {
                    tempSession.receive().collect { msg ->
                        if (msg is LiveServerContent) {
                            val parts = msg.content?.parts.orEmpty()
                            for (part in parts) {
                                if (part is InlineDataPart &&
                                    part.mimeType.startsWith("audio/pcm", ignoreCase = true)
                                ) {
                                    val bytes = part.inlineData
                                    if (bytes.isNotEmpty()) {
                                        localTrack.write(bytes, 0, bytes.size)
                                    }
                                }
                            }
                            if (msg.turnComplete) {
                                // Allow final hardware audio buffer drain
                                delay(450L)
                                throw CancellationException("Preview finished")
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                if (ce.message != "Preview finished") throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Voice preview failed for ${voice.id}", e)
                _state.value = _state.value.copy(
                    previewErrorMessage = e.localizedMessage ?: "Couldn't preview ${voice.displayName}."
                )
            } finally {
                try {
                    tempSession?.close()
                } catch (_: Exception) {
                }
                try {
                    localTrack?.stop()
                    localTrack?.release()
                } catch (_: Exception) {
                }
                previewTrack = null
                _state.value = _state.value.copy(previewingVoiceId = null)
            }
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        try {
            previewTrack?.stop()
            previewTrack?.release()
        } catch (_: Exception) {
        }
        previewTrack = null
        if (_state.value.previewingVoiceId != null) {
            _state.value = _state.value.copy(previewingVoiceId = null)
        }
    }

    fun clearPreviewError() {
        _state.value = _state.value.copy(previewErrorMessage = null)
    }

    private fun launchConnectionPipeline(preserveTranscript: Boolean) {
        connectJob?.cancel()
        connectJob = scope.launch {
            val ctx = appContext ?: return@launch
            if (!SyncEngine.checkConnectivity(ctx)) {
                _state.value = _state.value.copy(
                    connectionState = VoiceEngineConnectionState.ERROR,
                    errorMessage = "You're offline. Check your internet connection and tap Retry.",
                    statusHint = "Offline"
                )
                return@launch
            }

            var attempt = 0
            while (isActive && _state.value.isSessionOpen) {
                try {
                    val settings = VoicePreferences.state.value
                    val liveConfig = buildLiveGenerationConfig(settings)
                    val sysPrompt = buildSystemInstruction(settings, preserveTranscript)

                    val connected = withTimeout(18_000L) {
                        connectFirstWorkingModel(liveConfig, sysPrompt)
                    }
                    liveSession = connected

                    ensureAudioOutputPipeline()
                    startReceiveLoop(connected)
                    startMicrophoneCaptureLoop(connected)
                    com.example.data.account.AccountUsageRepository.markVoiceSessionStarted()

                    _state.value = _state.value.copy(
                        connectionState = VoiceEngineConnectionState.ACTIVE,
                        activeVoiceId = settings.selectedVoiceId,
                        errorMessage = null,
                        statusHint = when {
                            _state.value.isScreenSharing -> "Screen shared · Listening"
                            _state.value.isMuted -> "Microphone muted"
                            settings.automaticListening -> "Listening"
                            else -> "Tap orb to talk"
                        }
                    )
                    return@launch
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.e(TAG, "Gemini Live connection attempt $attempt failed", e)
                    attempt++
                    if (!_state.value.isSessionOpen || attempt >= MAX_RECONNECT_ATTEMPTS) {
                        _state.value = _state.value.copy(
                            connectionState = VoiceEngineConnectionState.ERROR,
                            errorMessage = e.localizedMessage
                                ?: "Unable to connect to Spark Real-Time Voice. Please retry.",
                            statusHint = "Connection unavailable"
                        )
                        return@launch
                    }
                    _state.value = _state.value.copy(
                        connectionState = VoiceEngineConnectionState.RECONNECTING,
                        statusHint = "Reconnecting ($attempt/$MAX_RECONNECT_ATTEMPTS)..."
                    )
                    delay(1_100L * attempt)
                }
            }
        }
    }

    private suspend fun connectFirstWorkingModel(
        config: com.google.firebase.ai.type.LiveGenerationConfig,
        systemInstructionText: String,
        enablePhoneTools: Boolean = true
    ): LiveSession {
        var lastError: Exception? = null
        val ai = Firebase.ai(backend = GenerativeBackend.googleAI())
        val phoneControlTools: List<Tool>? = if (enablePhoneTools) {
            val ctx = appContext
            if (ctx != null && com.example.device.DeviceCapabilityRegistry.isPhoneControlEnabled(ctx)) {
                listOf(com.example.device.GeminiDeviceToolBridge.buildFirebaseLiveTool())
            } else {
                null
            }
        } else {
            null
        }
        for (modelName in LIVE_MODELS) {
            try {
                val model = ai.liveModel(
                    modelName = modelName,
                    generationConfig = config,
                    systemInstruction = content { text(systemInstructionText) },
                    tools = phoneControlTools
                )
                val session = model.connect()
                _state.value = _state.value.copy(activeModelName = modelName)
                Log.i(TAG, "Connected LiveSession with model=$modelName")
                return session
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                // Retry once without tools in case a preview voice model rejects tool declarations
                if (phoneControlTools != null) {
                    try {
                        val fallbackModel = ai.liveModel(
                            modelName = modelName,
                            generationConfig = config,
                            systemInstruction = content { text(systemInstructionText) }
                        )
                        val session = fallbackModel.connect()
                        _state.value = _state.value.copy(activeModelName = modelName)
                        Log.i(TAG, "Connected LiveSession without tools with model=$modelName")
                        return session
                    } catch (ce2: CancellationException) {
                        throw ce2
                    } catch (e2: Exception) {
                        lastError = e2
                    }
                } else {
                    lastError = e
                }
                Log.w(TAG, "Model $modelName unavailable/failed: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("No Gemini Live voice model available.")
    }

    private fun buildLiveGenerationConfig(settings: VoiceSettingsState) = liveGenerationConfig {
        responseModality = ResponseModality.AUDIO
        speechConfig = SpeechConfig(voice = Voice(settings.selectedVoiceId))
        inputAudioTranscription = AudioTranscriptionConfig()
        outputAudioTranscription = AudioTranscriptionConfig()
        realtimeInputConfig = RealtimeInputConfig.builder().apply {
            activityHandling = if (settings.interruptAssistant) {
                RealtimeInputConfig.ActivityHandling.INTERRUPT
            } else {
                RealtimeInputConfig.ActivityHandling.NO_INTERRUPT
            }
            automaticActivityDetection = if (settings.automaticListening) {
                ActivityDetectionConfig.builder().build()
            } else {
                ActivityDetectionConfig.disabled()
            }
        }.build()
    }

    private fun buildSystemInstruction(
        settings: VoiceSettingsState,
        preserveTranscript: Boolean
    ): String {
        val recentHistory = if (preserveTranscript && _state.value.transcriptTurns.isNotEmpty()) {
            val summary = _state.value.transcriptTurns.takeLast(6).joinToString("\n") { turn ->
                val who = if (turn.isUser) "User" else "Spark"
                "$who: ${turn.text}"
            }
            "\n\nContinue seamlessly from this ongoing conversation without repeating greetings:\n$summary"
        } else {
            ""
        }

        val personalityBlock = appContext?.let { ctx ->
            com.example.data.customize.PersonalityRepository.buildCurrentPromptBlock(
                context = ctx,
                isSpokenVoiceMode = true
            )
        }.orEmpty()

        val phoneControlBlock = appContext?.let { ctx ->
            com.example.device.GeminiDeviceToolBridge.buildPhoneControlSystemPrompt(ctx)
        }.orEmpty()

        return buildString {
            append("You are Spark, an intelligent, human-like real-time voice assistant. ")
            append(settings.selectedTone.liveStyleHint)
            append(" Speak concisely and naturally in a conversational tone suitable for spoken audio—avoid markdown formatting, bullet characters, or robotic phrasing. ")
            append(settings.selectedLanguage.instructionHint)
            append(" When screen frames are provided, observe what is on the user's screen accurately and answer naturally.")
            if (phoneControlBlock.isNotBlank()) {
                append("\n\n")
                append(phoneControlBlock)
            }
            if (personalityBlock.isNotBlank()) {
                append("\n\n")
                append(personalityBlock)
            }
            append(recentHistory)
        }
    }

    private fun startReceiveLoop(session: LiveSession) {
        receiveJob?.cancel()
        val inputBuffer = StringBuilder()
        val outputBuffer = StringBuilder()

        receiveJob = scope.launch {
            try {
                session.receive().collect { message ->
                    when (message) {
                        is LiveServerSetupComplete -> {
                            Log.i(TAG, "LiveServerSetupComplete")
                        }
                        is LiveServerGoAway -> {
                            Log.w(TAG, "LiveServerGoAway received; seamlessly reconnecting")
                            if (_state.value.isSessionOpen) {
                                flushTranscriptBuffers(inputBuffer, outputBuffer)
                                teardownActiveLivePipeline(keepScreenShareState = true)
                                launchConnectionPipeline(preserveTranscript = true)
                            }
                        }
                        is LiveServerToolCall -> {
                            val calls = message.functionCalls
                            if (calls.isNotEmpty()) {
                                val ctx = appContext
                                scope.launch {
                                    try {
                                        val lastSpoken = inputBuffer.toString().ifBlank {
                                            _state.value.transcriptTurns.lastOrNull { it.isUser }?.text.orEmpty()
                                        }
                                        val summaries = calls.map { call ->
                                            val parsed = com.example.device.GeminiDeviceToolBridge
                                                .parseNaturalPhoneCommand(lastSpoken, call.name)
                                            val argsJson = parsed?.second ?: JSONObject()
                                            val result = if (ctx != null) {
                                                com.example.device.DeviceControlExecutor.executeFunctionCall(
                                                    context = ctx,
                                                    name = call.name,
                                                    args = argsJson,
                                                    originalPrompt = lastSpoken
                                                ).toJson()
                                            } else {
                                                JSONObject().put("success", false).put("message", "Context unavailable")
                                            }
                                            "[TOOL_RESULT ${call.name}]: $result"
                                        }
                                        session.send(
                                            content("user") {
                                                text(summaries.joinToString("\n"))
                                            },
                                            true
                                        )
                                    } catch (e: Exception) {
                                        Log.w(TAG, "LiveServerToolCall handling failed: ${e.message}")
                                    }
                                }
                            }
                        }
                        is LiveServerContent -> {
                            if (message.interrupted) {
                                interruptPlaybackImmediately()
                                flushTranscriptBuffers(inputBuffer, outputBuffer)
                            }

                            val inChunk = message.inputTranscription?.text.orEmpty()
                            if (inChunk.isNotEmpty()) {
                                inputBuffer.append(inChunk)
                                _state.value = _state.value.copy(
                                    isUserSpeaking = true,
                                    partialInputTranscript = inputBuffer.toString().trim()
                                )
                            }

                            val outChunk = message.outputTranscription?.text.orEmpty()
                            if (outChunk.isNotEmpty()) {
                                if (inputBuffer.isNotEmpty()) {
                                    commitTranscriptTurn(isUser = true, text = inputBuffer.toString())
                                    inputBuffer.clear()
                                }
                                outputBuffer.append(outChunk)
                                _state.value = _state.value.copy(
                                    isUserSpeaking = false,
                                    isAssistantThinking = false,
                                    partialInputTranscript = "",
                                    partialOutputTranscript = outputBuffer.toString().trim()
                                )
                            }

                            val parts = message.content?.parts.orEmpty()
                            for (part in parts) {
                                if (part is InlineDataPart &&
                                    part.mimeType.startsWith("audio/pcm", ignoreCase = true)
                                ) {
                                    val audioBytes = part.inlineData
                                    if (audioBytes.isNotEmpty()) {
                                        if (inputBuffer.isNotEmpty()) {
                                            commitTranscriptTurn(isUser = true, text = inputBuffer.toString())
                                            inputBuffer.clear()
                                        }
                                        audioOutChannel.trySend(audioBytes)
                                    }
                                }
                            }

                            if (message.turnComplete || message.generationComplete) {
                                flushTranscriptBuffers(inputBuffer, outputBuffer)
                                _state.value = _state.value.copy(
                                    isAssistantThinking = false,
                                    isUserSpeaking = false
                                )
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "LiveSession receive stream ended: ${e.message}")
                if (_state.value.isSessionOpen && _state.value.connectionState != VoiceEngineConnectionState.ERROR) {
                    _state.value = _state.value.copy(
                        connectionState = VoiceEngineConnectionState.RECONNECTING,
                        statusHint = "Reconnecting..."
                    )
                    teardownActiveLivePipeline(keepScreenShareState = true)
                    launchConnectionPipeline(preserveTranscript = true)
                }
            }
        }
    }

    private fun flushTranscriptBuffers(inputBuffer: StringBuilder, outputBuffer: StringBuilder) {
        if (inputBuffer.isNotEmpty()) {
            commitTranscriptTurn(isUser = true, text = inputBuffer.toString())
            inputBuffer.clear()
        }
        if (outputBuffer.isNotEmpty()) {
            commitTranscriptTurn(isUser = false, text = outputBuffer.toString())
            outputBuffer.clear()
        }
        _state.value = _state.value.copy(
            partialInputTranscript = "",
            partialOutputTranscript = ""
        )
    }

    private fun commitTranscriptTurn(isUser: Boolean, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val currentList = _state.value.transcriptTurns
        // Avoid duplicate consecutive identical lines
        val last = currentList.lastOrNull()
        if (last != null && last.isUser == isUser && last.text == clean) return

        val next = (currentList + VoiceTranscriptTurn(isUser = isUser, text = clean)).takeLast(40)
        _state.value = _state.value.copy(transcriptTurns = next)
        try {
            onFinalTurnCommitted?.invoke(isUser, clean)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicrophoneCaptureLoop(session: LiveSession) {
        micJob?.cancel()
        releaseAudioRecord()

        micJob = scope.launch {
            val minBufBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE_IN,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(MIC_CHUNK_SHORTS * 4)

            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE_IN,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBufBytes * 2
                )
            } catch (e: Exception) {
                Log.e(TAG, "AudioRecord creation failed", e)
                _state.value = _state.value.copy(
                    connectionState = VoiceEngineConnectionState.ERROR,
                    errorMessage = "Microphone could not be started (${e.localizedMessage ?: "Permission denied"})."
                )
                return@launch
            }

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                _state.value = _state.value.copy(
                    connectionState = VoiceEngineConnectionState.ERROR,
                    errorMessage = "Microphone hardware failed to initialize."
                )
                return@launch
            }

            audioRecord = recorder
            attachMicAudioEffects(recorder.audioSessionId)

            val shortBuf = ShortArray(MIC_CHUNK_SHORTS)
            val byteBuf = ByteArray(MIC_CHUNK_SHORTS * 2)
            var consecutiveBargeFrames = 0

            try {
                recorder.startRecording()
                while (isActive && _state.value.isSessionOpen) {
                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read <= 0) {
                        delay(10L)
                        continue
                    }

                    val st = _state.value
                    val settings = VoicePreferences.state.value
                    val captureAllowed = !st.isMuted &&
                        (settings.automaticListening || isManualPttActive)

                    if (!captureAllowed) {
                        consecutiveBargeFrames = 0
                        if (st.micLevel != 0f || st.isUserSpeaking) {
                            _state.value = _state.value.copy(micLevel = 0f, isUserSpeaking = false)
                        }
                        continue
                    }

                    val rmsNorm = computeNormalizedRms(shortBuf, read)
                    val userActive = rmsNorm > 0.08f
                    if (st.isAssistantSpeaking && settings.interruptAssistant) {
                        if (rmsNorm > BARGE_IN_RMS_THRESHOLD) {
                            consecutiveBargeFrames++
                            if (consecutiveBargeFrames >= 2) {
                                interruptPlaybackImmediately()
                                consecutiveBargeFrames = 0
                            }
                        } else {
                            consecutiveBargeFrames = 0
                        }
                    } else {
                        consecutiveBargeFrames = 0
                    }

                    _state.value = _state.value.copy(
                        micLevel = (st.micLevel * 0.55f + rmsNorm * 0.45f).coerceIn(0f, 1f),
                        isUserSpeaking = userActive
                    )

                    // Pack little-endian PCM 16-bit and stream live
                    val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                    bb.clear()
                    for (i in 0 until read) {
                        bb.putShort(shortBuf[i])
                    }
                    val packet = byteBuf.copyOf(read * 2)
                    try {
                        session.sendAudioRealtime(InlineData(packet, "audio/pcm"))
                    } catch (_: Exception) {
                        // Receive loop handles reconnect cleanly
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Mic loop ended: ${e.message}")
            } finally {
                releaseAudioRecord()
            }
        }
    }

    private fun attachMicAudioEffects(audioSessionId: Int) {
        if (!VoicePreferences.state.value.noiseSuppression) return
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(audioSessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {
        }
    }

    private fun ensureAudioOutputPipeline() {
        playbackJob?.cancel()
        audioOutChannel.close()
        audioOutChannel = Channel(Channel.UNLIMITED)

        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE_OUT,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE_OUT / 2)

        releaseAudioTrack()
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE_OUT)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = track
        track.play()

        val currentEpoch = playbackEpoch.incrementAndGet()
        playbackJob = scope.launch {
            try {
                for (pcmBytes in audioOutChannel) {
                    if (!isActive || !_state.value.isSessionOpen) break
                    if (playbackEpoch.get() != currentEpoch) continue

                    val outRms = computeNormalizedRmsFromBytes(pcmBytes)
                    _state.value = _state.value.copy(
                        isAssistantSpeaking = true,
                        isAssistantThinking = false,
                        speakerLevel = (_state.value.speakerLevel * 0.45f + outRms * 0.55f).coerceIn(0f, 1f),
                        statusHint = if (_state.value.isScreenSharing) "Speaking · Screen shared" else "Speaking"
                    )
                    scheduleSpeakerIdleReset()

                    try {
                        track.write(pcmBytes, 0, pcmBytes.size)
                    } catch (e: Exception) {
                        Log.w(TAG, "AudioTrack write warning: ${e.message}")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                releaseAudioTrack()
            }
        }
    }

    private fun scheduleSpeakerIdleReset() {
        speakerIdleTimerJob?.cancel()
        speakerIdleTimerJob = scope.launch {
            delay(360L)
            if (_state.value.isAssistantSpeaking) {
                _state.value = _state.value.copy(
                    isAssistantSpeaking = false,
                    speakerLevel = 0f,
                    statusHint = when {
                        _state.value.isScreenSharing && _state.value.isMuted -> "Screen shared · Mic muted"
                        _state.value.isScreenSharing -> "Screen shared · Listening"
                        _state.value.isMuted -> "Microphone muted"
                        VoicePreferences.state.value.automaticListening -> "Listening"
                        else -> "Tap orb to talk"
                    }
                )
            }
        }
    }

    private fun interruptPlaybackImmediately() {
        speakerIdleTimerJob?.cancel()
        playbackEpoch.incrementAndGet()
        // Drain pending unread audio chunks instantaneously
        while (audioOutChannel.tryReceive().isSuccess) {
            // discard
        }
        try {
            audioTrack?.let { tr ->
                if (tr.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    tr.pause()
                    tr.flush()
                    tr.play()
                }
            }
        } catch (_: Exception) {
        }
        _state.value = _state.value.copy(
            isAssistantSpeaking = false,
            isAssistantThinking = false,
            speakerLevel = 0f,
            statusHint = when {
                _state.value.isScreenSharing -> "Screen shared · Listening"
                _state.value.isMuted -> "Microphone muted"
                else -> "Listening"
            }
        )
    }

    private fun teardownActiveLivePipeline(keepScreenShareState: Boolean) {
        com.example.data.account.AccountUsageRepository.markVoiceSessionEnded(appContext)
        connectJob?.cancel()
        connectJob = null
        receiveJob?.cancel()
        receiveJob = null
        micJob?.cancel()
        micJob = null
        playbackJob?.cancel()
        playbackJob = null
        speakerIdleTimerJob?.cancel()
        speakerIdleTimerJob = null
        isManualPttActive = false

        val sessionToClose = liveSession
        liveSession = null
        if (sessionToClose != null) {
            scope.launch {
                try {
                    sessionToClose.close()
                } catch (_: Exception) {
                }
            }
        }

        releaseAudioRecord()
        releaseAudioTrack()
        audioOutChannel.close()
        audioOutChannel = Channel(Channel.UNLIMITED)

        if (!keepScreenShareState) {
            _state.value = _state.value.copy(
                isScreenSharing = false,
                isScreenPaused = false,
                framesSharedCount = 0
            )
        }
    }

    private fun releaseAudioRecord() {
        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        }
        echoCanceler = null
        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null
        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (_: Exception) {
        }
        audioRecord = null
    }

    private fun releaseAudioTrack() {
        try {
            audioTrack?.let { tr ->
                tr.pause()
                tr.flush()
                tr.stop()
                tr.release()
            }
        } catch (_: Exception) {
        }
        audioTrack = null
    }

    private fun observeAudioRoutes() {
        if (routesObserverJob?.isActive == true) return
        val router = audioRouter ?: return
        routesObserverJob = scope.launch {
            router.availableRoutes.collect { routes ->
                _state.value = _state.value.copy(availableRoutes = routes)
            }
        }
    }

    private fun computeNormalizedRms(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / count)
        // Map typical voice RMS (250..6500) smoothly into 0f..1f
        return ((rms - 180.0) / 5200.0).toFloat().coerceIn(0f, 1f)
    }

    private fun computeNormalizedRmsFromBytes(bytes: ByteArray): Float {
        val sampleCount = bytes.size / 2
        if (sampleCount <= 0) return 0f
        var sumSq = 0.0
        val step = (sampleCount / 64).coerceAtLeast(1)
        var counted = 0
        var idx = 0
        while (idx + 1 < bytes.size) {
            val lo = bytes[idx].toInt() and 0xFF
            val hi = bytes[idx + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toDouble()
            sumSq += sample * sample
            counted++
            idx += step * 2
        }
        if (counted == 0) return 0f
        val rms = sqrt(sumSq / counted)
        return (abs(rms - 120.0) / 6800.0).toFloat().coerceIn(0f, 1f)
    }
}
