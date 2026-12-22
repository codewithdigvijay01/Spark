package com.example.assistant.live

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.repository.ChatRepository
import com.example.ui.screens.main.ChatSessionManager
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

data class SparkLiveUiState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isMuted: Boolean = false,
    val isSparkSpeaking: Boolean = false,
    val isListeningUser: Boolean = false,
    val activeSessionId: String? = null,
    val statusText: String = "Idle",
    val lastTranscriptPreview: String = "",
    val framesSentCount: Int = 0
)

/**
 * Foreground service powering Spark Live screen + voice sharing (`mediaProjection|microphone`).
 *
 * Key guarantees:
 * 1. Calls `startForeground(...)` with `FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION | FOREGROUND_SERVICE_TYPE_MICROPHONE`
 *    BEFORE calling `mediaProjectionManager.getMediaProjection(resultCode, resultData)`.
 * 2. Registers `mediaProjection.registerCallback(...)` BEFORE `createVirtualDisplay(...)`.
 * 3. Captures ~1 frame/sec (`ImageReader`) and only forwards frames to `SparkLiveBackend` when
 *    `ScreenFrameDiffDetector.hasScreenChanged(...)` is true.
 * 4. Supports continuous microphone speech recognition, spoken TTS replies, and instant **barge-in**
 *    (user speaking immediately interrupts Spark's voice output).
 * 5. Renders a floating bubble (`TYPE_APPLICATION_OVERLAY` when overlay permission is granted, plus
 *    rich notification actions) with **Close**, **Pause**, **Mute**, and **Open in Chat**.
 * 6. Creates a chat session in `ChatRepository` (`source = "live"`), appends all user and Spark
 *    speech transcripts in real time, and generates a summarized title when the session ends.
 *    Frames and raw audio are never saved.
 */
class SparkLiveService : Service() {

    companion object {
        private const val NOTIFICATION_ID = 4910
        private const val CHANNEL_ID = "spark_live_session_channel"

        const val ACTION_START = "com.example.assistant.live.ACTION_START"
        const val ACTION_TOGGLE_PAUSE = "com.example.assistant.live.ACTION_TOGGLE_PAUSE"
        const val ACTION_TOGGLE_MUTE = "com.example.assistant.live.ACTION_TOGGLE_MUTE"
        const val ACTION_ANALYZE_NOW = "com.example.assistant.live.ACTION_ANALYZE_NOW"
        const val ACTION_OPEN_IN_CHAT = "com.example.assistant.live.ACTION_OPEN_IN_CHAT"
        const val ACTION_STOP = "com.example.assistant.live.ACTION_STOP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_INITIAL_PROMPT = "extra_initial_prompt"
        const val EXTRA_VOICE_BRIDGE_MODE = "extra_voice_bridge_mode"

        private val _liveState = MutableStateFlow(SparkLiveUiState())
        val liveState: StateFlow<SparkLiveUiState> = _liveState.asStateFlow()

        @Volatile
        var backendFactory: ((Context) -> SparkLiveBackend)? = null

        fun start(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            initialPrompt: String? = null,
            voiceBridgeMode: Boolean = false
        ) {
            val serviceIntent = Intent(context, SparkLiveService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                if (!initialPrompt.isNullOrBlank()) {
                    putExtra(EXTRA_INITIAL_PROMPT, initialPrompt)
                }
                if (voiceBridgeMode) {
                    putExtra(EXTRA_VOICE_BRIDGE_MODE, true)
                }
            }
            SparkLiveDiag.logStartService("SparkLiveService.start", serviceIntent, isForeground = true)
            ContextCompat.startForegroundService(context, serviceIntent)
        }

        fun stop(context: Context) {
            val stopIntent = Intent(context, SparkLiveService::class.java).apply {
                action = ACTION_STOP
            }
            SparkLiveDiag.logStartService("SparkLiveService.stop", stopIntent, isForeground = false)
            context.startService(stopIntent)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var chatRepository: ChatRepository
    private lateinit var liveBackend: SparkLiveBackend

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var frameCaptureJob: Job? = null
    private var transcriptCollectorJob: Job? = null
    private var activeVoiceTurnJob: Job? = null

    private var previousFrameSignature: IntArray? = null
    @Volatile
    private var latestCapturedBitmap: Bitmap? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private var windowManager: WindowManager? = null
    private var floatingBubbleView: View? = null
    private var statusLabelView: TextView? = null
    private var subtitleLabelView: TextView? = null
    private var pauseBtnView: TextView? = null
    private var muteBtnView: TextView? = null
    private var orbControlsContainer: LinearLayout? = null
    private var orbDotIndicator: View? = null
    private var isBubbleExpanded = false
    private var isVoiceBridgeMode = false
    private var voiceOverlayCollectorJob: Job? = null

    private var activeChatSessionId: String = ""
    private val transcriptHistory = CopyOnWriteArrayList<Pair<String, String>>()
    private var messageCounter = 0
    private var isStopping = false

    private val mediaProjectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.i(SparkLiveDiag.TAG, "[PROJECTION_CALLBACK] MediaProjection onStop invoked by system")
            mainHandler.post {
                if (!isStopping) {
                    stopLiveSessionAndService()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        chatRepository = ChatRepository(applicationContext)
        liveBackend = backendFactory?.invoke(applicationContext) ?: GeminiLiveBackend(applicationContext)
        ensureNotificationChannel()
        initTextToSpeech()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        Log.i(SparkLiveDiag.TAG, "[SERVICE_CMD] onStartCommand action=$action startId=$startId")

        when (action) {
            ACTION_START -> {
                val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                    ?: Activity.RESULT_CANCELED
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent?.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val initialPrompt = intent?.getStringExtra(EXTRA_INITIAL_PROMPT)
                val voiceBridgeMode = intent?.getBooleanExtra(EXTRA_VOICE_BRIDGE_MODE, false) ?: false

                // CRITICAL: Call startForeground BEFORE getMediaProjection
                val promoted = promoteToForegroundSafely(
                    if (voiceBridgeMode) "Spark Voice · Screen shared" else "Spark Live is active"
                )
                if (!promoted) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    Log.w(SparkLiveDiag.TAG, "[SERVICE_CMD] Missing MediaProjection result token; stopping")
                    stopLiveSessionAndService()
                    return START_NOT_STICKY
                }

                startLivePipeline(resultCode, resultData, initialPrompt, voiceBridgeMode)
            }

            ACTION_TOGGLE_PAUSE -> {
                togglePauseState()
            }

            ACTION_TOGGLE_MUTE -> {
                toggleMuteState()
            }

            ACTION_ANALYZE_NOW -> {
                triggerScreenAnalysisPrompt("What is on my screen right now? Summarize it briefly.")
            }

            ACTION_OPEN_IN_CHAT -> {
                openActiveSessionInChat()
            }

            ACTION_STOP -> {
                stopLiveSessionAndService()
            }
        }

        return START_NOT_STICKY
    }

    private fun promoteToForegroundSafely(statusText: String): Boolean {
        return try {
            val notification = buildForegroundNotification(statusText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            Log.i(SparkLiveDiag.TAG, "[FGS_START] startForeground succeeded prior to getMediaProjection")
            true
        } catch (e: Exception) {
            SparkLiveDiag.recordNonFatalError("SparkLiveService.promoteToForegroundSafely", e)
            false
        }
    }

    private fun startLivePipeline(
        resultCode: Int,
        resultData: Intent,
        initialPrompt: String?,
        voiceBridgeMode: Boolean
    ) {
        try {
            // Tear down any previous projection cleanly without reusing an old token
            releaseMediaProjectionOnly()
            isVoiceBridgeMode = voiceBridgeMode

            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("MediaProjectionManager returned null MediaProjection")

            // CRITICAL Android 14+ rule: register callback BEFORE createVirtualDisplay
            projection.registerCallback(mediaProjectionCallback, mainHandler)
            mediaProjection = projection

            setupVirtualDisplayAndImageReader(projection)

            isStopping = false

            if (voiceBridgeMode) {
                activeChatSessionId = ""
                com.example.voice.RealTimeVoiceEngine.updateScreenShareStatus(sharing = true, paused = false)
                _liveState.value = SparkLiveUiState(
                    isRunning = true,
                    isPaused = false,
                    isMuted = com.example.voice.RealTimeVoiceEngine.state.value.isMuted,
                    statusText = "Screen shared · Live"
                )
                showVoiceBridgeFloatingOrbOverlay()
                updateNotification("Spark Voice · Screen shared")
                startVoiceBridgeObserver()
                startFrameSamplingLoop()
                return
            }

            val newSessionId = UUID.randomUUID().toString()
            activeChatSessionId = newSessionId
            transcriptHistory.clear()
            messageCounter = 0

            _liveState.value = SparkLiveUiState(
                isRunning = true,
                isPaused = false,
                isMuted = false,
                activeSessionId = newSessionId,
                statusText = "Listening & watching screen"
            )

            showFloatingBubbleOverlay()
            updateNotification("Listening & watching screen")

            serviceScope.launch {
                liveBackend.startSession()
                // STEP 4: Create chat at the start of Live through ChatRepository (source = "live")
                chatRepository.createSession(
                    title = "Spark Live Session",
                    lastMessagePreview = "Live screen & voice session started",
                    messageCount = 0,
                    source = "live",
                    category = "general",
                    sessionId = newSessionId
                )
                ChatSessionManager.setActiveChat(newSessionId)
                Log.i(SparkLiveDiag.TAG, "[LIVE_CHAT] Created Live chat session id=$newSessionId source=live")

                startTranscriptPersistenceCollector(newSessionId)
                startFrameSamplingLoop()
                startVoiceListeningLoop()
                com.example.data.account.AccountUsageRepository.markVoiceSessionStarted()

                // Give ImageReader a brief moment to capture the first screen frame, then greet or answer initial prompt
                delay(750L)
                val promptToRun = initialPrompt?.takeIf { it.isNotBlank() }
                    ?: "Briefly tell me what you see on my screen right now and how you can help."
                handleUserUtterance(promptToRun)
            }
        } catch (e: Exception) {
            SparkLiveDiag.recordNonFatalError("SparkLiveService.startLivePipeline", e)
            stopLiveSessionAndService()
        }
    }

    private fun startVoiceBridgeObserver() {
        voiceOverlayCollectorJob?.cancel()
        voiceOverlayCollectorJob = serviceScope.launch {
            com.example.voice.RealTimeVoiceEngine.state.collect { vState ->
                if (!isVoiceBridgeMode || isStopping) return@collect
                _liveState.value = _liveState.value.copy(
                    isMuted = vState.isMuted,
                    isSparkSpeaking = vState.isAssistantSpeaking,
                    isListeningUser = vState.isUserSpeaking,
                    statusText = when {
                        _liveState.value.isPaused -> "Paused"
                        vState.isAssistantSpeaking -> "Spark is speaking"
                        vState.isMuted -> "Muted · Watching screen"
                        else -> "Listening · Watching screen"
                    }
                )
                updateFloatingBubbleUi()
            }
        }
    }

    @SuppressLint("WrongConstant")
    private fun setupVirtualDisplayAndImageReader(projection: MediaProjection) {
        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)

        // Downscale to ~540p width for fast, low-memory 1fps analysis
        val targetWidth = 540
        val aspect = metrics.heightPixels.toFloat() / metrics.widthPixels.coerceAtLeast(1).toFloat()
        val targetHeight = ((targetWidth * aspect).toInt().coerceAtLeast(540) / 2) * 2
        val densityDpi = metrics.densityDpi

        val reader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "SparkLiveScreenCapture",
            targetWidth,
            targetHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )
        Log.i(
            SparkLiveDiag.TAG,
            "[VIRTUAL_DISPLAY] Created ${targetWidth}x${targetHeight} @ ${densityDpi}dpi"
        )
    }

    /**
     * STEP 3: ~1 frame per second, forwarded ONLY when the screen changed.
     * Frames are never saved to disk or database.
     */
    private fun startFrameSamplingLoop() {
        frameCaptureJob?.cancel()
        frameCaptureJob = serviceScope.launch(Dispatchers.Default) {
            while (isActive && !isStopping) {
                val state = _liveState.value
                if (!state.isPaused) {
                    try {
                        val bitmap = acquireLatestBitmapFromReader()
                        if (bitmap != null) {
                            val sig = ScreenFrameDiffDetector.computeSignature(bitmap)
                            val changed = ScreenFrameDiffDetector.hasScreenChanged(previousFrameSignature, sig)
                            if (changed) {
                                previousFrameSignature = sig
                                latestCapturedBitmap = bitmap
                                if (isVoiceBridgeMode) {
                                    com.example.voice.RealTimeVoiceEngine.sendScreenFrame(bitmap)
                                } else {
                                    liveBackend.onScreenFrameChanged(bitmap)
                                }
                                val nextCount = _liveState.value.framesSentCount + 1
                                _liveState.value = _liveState.value.copy(framesSentCount = nextCount)
                            } else {
                                bitmap.recycle()
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(SparkLiveDiag.TAG, "Frame capture iteration warning: ${e.message}")
                    }
                }
                delay(if (isVoiceBridgeMode) 1_000L else liveBackend.config.frameIntervalMs)
            }
        }
    }

    private fun acquireLatestBitmapFromReader(): Bitmap? {
        val reader = imageReader ?: return null
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return null

        return try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width

            val paddedWidth = image.width + rowPadding / pixelStride
            val rawBitmap = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
            buffer.rewind()
            rawBitmap.copyPixelsFromBuffer(buffer)

            if (rowPadding == 0) {
                rawBitmap
            } else {
                val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, image.width, image.height)
                rawBitmap.recycle()
                cropped
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * STEP 4: Real-time input and output transcription persistence into ChatRepository (`source = "live"`).
     */
    private fun startTranscriptPersistenceCollector(sessionId: String) {
        transcriptCollectorJob?.cancel()
        transcriptCollectorJob = serviceScope.launch {
            liveBackend.transcriptEvents.collect { event ->
                val cleanText = event.text.trim()
                if (cleanText.isEmpty()) return@collect

                transcriptHistory.add(event.role to cleanText)
                messageCounter += 1

                _liveState.value = _liveState.value.copy(
                    lastTranscriptPreview = if (event.role == "user") "You: $cleanText" else "Spark: $cleanText"
                )
                updateFloatingBubbleUi()

                withContext(Dispatchers.IO) {
                    chatRepository.saveMessage(
                        sessionId = sessionId,
                        role = event.role,
                        text = cleanText,
                        createdAtClient = event.timestampMs,
                        status = "done"
                    )
                    val firstUserPrompt = transcriptHistory.firstOrNull { it.first == "user" }?.second
                    val interimTitle = firstUserPrompt
                        ?.split(Regex("\\s+"))
                        ?.take(5)
                        ?.joinToString(" ")
                        ?.take(40)
                        ?.ifBlank { "Spark Live Session" }
                        ?: "Spark Live Session"

                    chatRepository.updateSessionSummary(
                        sessionId = sessionId,
                        title = interimTitle,
                        lastMessagePreview = cleanText.take(180),
                        messageCount = messageCounter,
                        source = "live",
                        category = "general"
                    )
                }
            }
        }
    }

    private fun handleUserUtterance(spokenText: String) {
        val cleanText = spokenText.trim()
        if (cleanText.isEmpty() || isStopping || _liveState.value.isPaused) return

        // STEP 3: Barge-in — user speaking stops Spark's current audio/generation immediately
        bargeInAndInterruptSpark()

        activeVoiceTurnJob = serviceScope.launch {
            _liveState.value = _liveState.value.copy(
                statusText = "Thinking about your screen...",
                lastTranscriptPreview = "You: $cleanText"
            )
            updateFloatingBubbleUi()
            updateNotification("Thinking about your screen...")

            val reply = liveBackend.sendUserSpeech(
                spokenText = cleanText,
                latestFrame = latestCapturedBitmap,
                onPartialSpokenReply = { partial ->
                    mainHandler.post {
                        _liveState.value = _liveState.value.copy(
                            lastTranscriptPreview = "Spark: ${partial.take(110)}"
                        )
                        updateFloatingBubbleUi()
                    }
                }
            )

            if (!isStopping && !_liveState.value.isPaused && reply.isNotBlank()) {
                speakReplyAloud(reply)
            }
        }
    }

    /**
     * Interrupts any ongoing Spark TTS voice output and in-flight generation immediately when the user speaks.
     */
    fun bargeInAndInterruptSpark() {
        liveBackend.cancelCurrentGeneration()
        activeVoiceTurnJob?.cancel()
        activeVoiceTurnJob = null
        try {
            if (tts?.isSpeaking == true) {
                tts?.stop()
                Log.i(SparkLiveDiag.TAG, "[BARGE_IN] User speech interrupted Spark TTS audio")
            }
        } catch (_: Exception) {
        }
        if (_liveState.value.isSparkSpeaking) {
            _liveState.value = _liveState.value.copy(
                isSparkSpeaking = false,
                statusText = "Listening..."
            )
            updateFloatingBubbleUi()
        }
    }

    private fun initTextToSpeech() {
        try {
            com.example.data.customize.VoiceSettingsRepository.initializeIfNeeded(applicationContext)
            tts = TextToSpeech(applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.getDefault()
                    isTtsReady = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post {
                                _liveState.value = _liveState.value.copy(
                                    isSparkSpeaking = true,
                                    statusText = "Spark is speaking..."
                                )
                                updateFloatingBubbleUi()
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                _liveState.value = _liveState.value.copy(
                                    isSparkSpeaking = false,
                                    statusText = if (_liveState.value.isPaused) "Paused" else "Listening & watching screen"
                                )
                                updateFloatingBubbleUi()
                                restartRecognizerIfNeeded()
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                _liveState.value = _liveState.value.copy(isSparkSpeaking = false)
                                updateFloatingBubbleUi()
                                restartRecognizerIfNeeded()
                            }
                        }
                    })
                }
            }
        } catch (e: Exception) {
            Log.w(SparkLiveDiag.TAG, "TTS initialization warning: ${e.message}")
        }
    }

    private fun speakReplyAloud(text: String) {
        if (_liveState.value.isMuted || _liveState.value.isPaused || !isTtsReady) {
            _liveState.value = _liveState.value.copy(
                isSparkSpeaking = false,
                statusText = if (_liveState.value.isMuted) "Muted · Screen active" else "Listening & watching screen"
            )
            updateFloatingBubbleUi()
            restartRecognizerIfNeeded()
            return
        }
        try {
            val engine = tts
            if (engine != null) {
                val vs = com.example.voice.VoicePreferences.state.value
                val targetLocale = com.example.util.TtsVoiceManager.resolvePreferredLocale(text, vs.selectedLanguageId)
                com.example.util.TtsVoiceManager.applyVoicePreferencesToEngine(
                    ttsEngine = engine,
                    voice = vs.selectedVoice,
                    tone = vs.selectedTone,
                    targetLocale = targetLocale
                )
            }
            val utteranceId = "spark_live_${System.currentTimeMillis()}"
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        } catch (_: Exception) {
        }
    }

    private fun startVoiceListeningLoop() {
        mainHandler.post {
            if (isStopping || _liveState.value.isPaused || _liveState.value.isMuted) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(applicationContext)) {
                Log.i(SparkLiveDiag.TAG, "[VOICE] SpeechRecognizer not available on device/emulator")
                return@post
            }
            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext).apply {
                        setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) {
                                _liveState.value = _liveState.value.copy(isListeningUser = true)
                                updateFloatingBubbleUi()
                            }

                            override fun onBeginningOfSpeech() {
                                // Instant barge-in when user starts speaking!
                                bargeInAndInterruptSpark()
                                _liveState.value = _liveState.value.copy(
                                    isListeningUser = true,
                                    statusText = "Listening to you..."
                                )
                                updateFloatingBubbleUi()
                            }

                            override fun onRmsChanged(rmsdB: Float) {
                                if (rmsdB > 7.5f && _liveState.value.isSparkSpeaking) {
                                    bargeInAndInterruptSpark()
                                }
                            }

                            override fun onBufferReceived(buffer: ByteArray?) {}

                            override fun onEndOfSpeech() {
                                _liveState.value = _liveState.value.copy(isListeningUser = false)
                                updateFloatingBubbleUi()
                            }

                            override fun onError(error: Int) {
                                _liveState.value = _liveState.value.copy(isListeningUser = false)
                                mainHandler.postDelayed({ restartRecognizerIfNeeded() }, 900L)
                            }

                            override fun onResults(results: Bundle?) {
                                _liveState.value = _liveState.value.copy(isListeningUser = false)
                                val spoken = results
                                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull()
                                    ?.trim()
                                    .orEmpty()
                                if (spoken.isNotEmpty()) {
                                    handleUserUtterance(spoken)
                                } else {
                                    restartRecognizerIfNeeded()
                                }
                            }

                            override fun onPartialResults(partialResults: Bundle?) {
                                val partial = partialResults
                                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull()
                                    ?.trim()
                                    .orEmpty()
                                if (partial.isNotEmpty()) {
                                    bargeInAndInterruptSpark()
                                    _liveState.value = _liveState.value.copy(
                                        lastTranscriptPreview = "You: $partial"
                                    )
                                    updateFloatingBubbleUi()
                                }
                            }

                            override fun onEvent(eventType: Int, params: Bundle?) {}
                        })
                    }
                }
                restartRecognizerIfNeeded()
            } catch (e: Exception) {
                Log.w(SparkLiveDiag.TAG, "Voice recognizer setup warning: ${e.message}")
            }
        }
    }

    private fun restartRecognizerIfNeeded() {
        mainHandler.post {
            if (isStopping || _liveState.value.isPaused || _liveState.value.isMuted) return@post
            try {
                val recognizeIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                }
                speechRecognizer?.startListening(recognizeIntent)
            } catch (_: Exception) {
            }
        }
    }

    private fun stopVoiceRecognizerOnly() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun togglePauseState() {
        val nextPaused = !_liveState.value.isPaused
        if (isVoiceBridgeMode) {
            com.example.voice.RealTimeVoiceEngine.updateScreenShareStatus(sharing = true, paused = nextPaused)
        } else if (nextPaused) {
            bargeInAndInterruptSpark()
            stopVoiceRecognizerOnly()
        } else {
            restartRecognizerIfNeeded()
        }
        val nextStatus = when {
            nextPaused -> "Paused"
            _liveState.value.isMuted -> "Muted · Screen active"
            else -> if (isVoiceBridgeMode) "Listening · Watching screen" else "Listening & watching screen"
        }
        _liveState.value = _liveState.value.copy(
            isPaused = nextPaused,
            isListeningUser = false,
            statusText = nextStatus
        )
        updateFloatingBubbleUi()
        updateNotification(nextStatus)
        Log.i(SparkLiveDiag.TAG, "[LIVE_CTRL] Toggled pause -> isPaused=$nextPaused")
    }

    fun toggleMuteState() {
        if (isVoiceBridgeMode) {
            com.example.voice.RealTimeVoiceEngine.toggleMute()
            val nextMuted = com.example.voice.RealTimeVoiceEngine.state.value.isMuted
            updateNotification(if (nextMuted) "Muted · Screen active" else "Listening · Watching screen")
            return
        }
        val nextMuted = !_liveState.value.isMuted
        if (nextMuted) {
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            stopVoiceRecognizerOnly()
        } else if (!_liveState.value.isPaused) {
            restartRecognizerIfNeeded()
        }
        val nextStatus = when {
            _liveState.value.isPaused -> "Paused"
            nextMuted -> "Muted · Screen active"
            else -> "Listening & watching screen"
        }
        _liveState.value = _liveState.value.copy(
            isMuted = nextMuted,
            isSparkSpeaking = false,
            isListeningUser = false,
            statusText = nextStatus
        )
        updateFloatingBubbleUi()
        updateNotification(nextStatus)
        Log.i(SparkLiveDiag.TAG, "[LIVE_CTRL] Toggled mute -> isMuted=$nextMuted")
    }

    fun triggerScreenAnalysisPrompt(prompt: String) {
        if (_liveState.value.isPaused) {
            togglePauseState()
        }
        if (isVoiceBridgeMode) {
            com.example.voice.RealTimeVoiceEngine.sendTypedMessage(prompt)
        } else {
            handleUserUtterance(prompt)
        }
    }

    private fun openActiveSessionInChat() {
        if (isVoiceBridgeMode) {
            val openVoiceIntent = Intent(applicationContext, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            SparkLiveDiag.logStartActivity("SparkLiveService.openVoiceOverlay", openVoiceIntent)
            startActivity(openVoiceIntent)
            return
        }
        val sessionId = activeChatSessionId
        if (sessionId.isNotBlank()) {
            ChatSessionManager.setActiveChat(sessionId)
            val openChatIntent = Intent(applicationContext, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra("extra_open_chat_session_id", sessionId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            SparkLiveDiag.logStartActivity("SparkLiveService.openActiveSessionInChat", openChatIntent)
            startActivity(openChatIntent)
        }
    }

    /**
     * Floating Live Bubble with **Close**, **Pause**, **Mute**, **Ask Screen**, and **Open in Chat**.
     * Uses `TYPE_APPLICATION_OVERLAY` when overlay permission is granted.
     */
    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun showFloatingBubbleOverlay() {
        mainHandler.post {
            removeFloatingBubbleOverlay()
            if (!Settings.canDrawOverlays(applicationContext)) {
                Log.i(SparkLiveDiag.TAG, "[BUBBLE] Overlay permission not granted; using notification controls")
                return@post
            }

            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                windowManager = wm

                val dp = { value: Int ->
                    TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        value.toFloat(),
                        resources.displayMetrics
                    ).toInt()
                }

                val rootCard = LinearLayout(applicationContext).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(24).toFloat()
                        setColor(AndroidColor.parseColor("#F50F172A"))
                        setStroke(dp(1), AndroidColor.parseColor("#33FFFFFF"))
                    }
                    elevation = dp(12).toFloat()
                }

                // Top header row: Live badge + status + Open in Chat
                val topRow = LinearLayout(applicationContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val liveBadge = TextView(applicationContext).apply {
                    text = "● LIVE"
                    setTextColor(AndroidColor.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    background = GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        intArrayOf(
                            AndroidColor.parseColor("#3B82F6"),
                            AndroidColor.parseColor("#6D3BFF")
                        )
                    ).apply {
                        cornerRadius = dp(999).toFloat()
                    }
                }
                topRow.addView(liveBadge)

                val statusTv = TextView(applicationContext).apply {
                    text = _liveState.value.statusText
                    setTextColor(AndroidColor.parseColor("#E2E8F0"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(8), 0, dp(8), 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                statusLabelView = statusTv
                topRow.addView(statusTv)

                val openChatBtn = createBubbleActionButton("Chat ↗", "#1E293B", "#93C5FD") {
                    openActiveSessionInChat()
                }
                topRow.addView(openChatBtn)

                rootCard.addView(topRow)

                // Live transcript preview line
                val subtitleTv = TextView(applicationContext).apply {
                    text = _liveState.value.lastTranscriptPreview.ifBlank {
                        "Tap 'Ask Screen' or speak aloud anytime"
                    }
                    setTextColor(AndroidColor.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(6), 0, dp(8))
                }
                subtitleLabelView = subtitleTv
                rootCard.addView(subtitleTv)

                // Controls row: Ask Screen | Pause | Mute | Close
                val controlsRow = LinearLayout(applicationContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val askScreenBtn = createBubbleActionButton("Ask Screen", "#2563EB", "#FFFFFF") {
                    triggerScreenAnalysisPrompt("Describe what is on my screen right now and any key details.")
                }
                controlsRow.addView(askScreenBtn)

                addHorizontalGap(controlsRow, dp(6))

                val pauseBtn = createBubbleActionButton(
                    if (_liveState.value.isPaused) "Resume" else "Pause",
                    "#1E293B",
                    "#F8FAFC"
                ) {
                    togglePauseState()
                }
                pauseBtnView = pauseBtn
                controlsRow.addView(pauseBtn)

                addHorizontalGap(controlsRow, dp(6))

                val muteBtn = createBubbleActionButton(
                    if (_liveState.value.isMuted) "Unmute" else "Mute",
                    "#1E293B",
                    "#F8FAFC"
                ) {
                    toggleMuteState()
                }
                muteBtnView = muteBtn
                controlsRow.addView(muteBtn)

                addHorizontalGap(controlsRow, dp(6))

                val closeBtn = createBubbleActionButton("Close", "#DC2626", "#FFFFFF") {
                    stopLiveSessionAndService()
                }
                controlsRow.addView(closeBtn)

                rootCard.addView(controlsRow)

                val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val layoutParams = WindowManager.LayoutParams(
                    dp(336),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = dp(48)
                }

                // Allow dragging the floating bubble smoothly on screen
                var initialX = 0
                var initialY = 0
                var touchX = 0f
                var touchY = 0f
                rootCard.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            initialX = layoutParams.x
                            initialY = layoutParams.y
                            touchX = event.rawX
                            touchY = event.rawY
                            false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = (event.rawX - touchX).toInt()
                            val dy = (event.rawY - touchY).toInt()
                            if (kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6) {
                                layoutParams.x = initialX + dx
                                layoutParams.y = initialY + dy
                                try {
                                    wm.updateViewLayout(rootCard, layoutParams)
                                } catch (_: Exception) {
                                }
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }

                wm.addView(rootCard, layoutParams)
                floatingBubbleView = rootCard
                Log.i(SparkLiveDiag.TAG, "[BUBBLE] Floating Live bubble attached to WindowManager")
            } catch (e: Exception) {
                SparkLiveDiag.recordNonFatalError("SparkLiveService.showFloatingBubbleOverlay", e)
            }
        }
    }

    private fun createBubbleActionButton(
        label: String,
        bgColorHex: String,
        textColorHex: String,
        onClick: () -> Unit
    ): TextView {
        val dp = { value: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                resources.displayMetrics
            ).toInt()
        }
        return TextView(applicationContext).apply {
            text = label
            setTextColor(AndroidColor.parseColor(textColorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(AndroidColor.parseColor(bgColorHex))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun addHorizontalGap(parent: LinearLayout, widthPx: Int) {
        val spacer = View(applicationContext).apply {
            layoutParams = LinearLayout.LayoutParams(widthPx, 1)
        }
        parent.addView(spacer)
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun showVoiceBridgeFloatingOrbOverlay() {
        mainHandler.post {
            removeFloatingBubbleOverlay()
            if (!Settings.canDrawOverlays(applicationContext)) {
                Log.i(SparkLiveDiag.TAG, "[BUBBLE] Overlay permission not granted; using notification controls")
                return@post
            }
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                windowManager = wm
                val dp = { value: Int ->
                    TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        value.toFloat(),
                        resources.displayMetrics
                    ).toInt()
                }

                isBubbleExpanded = false

                val rootRow = LinearLayout(applicationContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(999).toFloat()
                        setColor(AndroidColor.parseColor("#FAFFFFFF"))
                        setStroke(dp(1), AndroidColor.parseColor("#E5E5EA"))
                    }
                    elevation = dp(10).toFloat()
                }

                // Compact circular monochrome Spark Orb avatar
                val orbCircle = View(applicationContext).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(
                            AndroidColor.parseColor("#111114"),
                            AndroidColor.parseColor("#75767E"),
                            AndroidColor.parseColor("#E4E5EC")
                        )
                    ).apply {
                        shape = GradientDrawable.OVAL
                        setStroke(dp(2), AndroidColor.parseColor("#10B981"))
                    }
                }
                orbDotIndicator = orbCircle
                rootRow.addView(orbCircle)

                // Expandable minimal iOS pill controls
                val controlsWrap = LinearLayout(applicationContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), 0, dp(4), 0)
                    visibility = View.GONE
                }

                val muteBtn = createBubbleActionButton(
                    if (_liveState.value.isMuted) "Unmute" else "Mute",
                    "#F5F5F7",
                    "#171717"
                ) { toggleMuteState() }
                muteBtnView = muteBtn
                controlsWrap.addView(muteBtn)

                addHorizontalGap(controlsWrap, dp(5))

                val pauseBtn = createBubbleActionButton(
                    if (_liveState.value.isPaused) "Resume" else "Pause",
                    "#F5F5F7",
                    "#171717"
                ) { togglePauseState() }
                pauseBtnView = pauseBtn
                controlsWrap.addView(pauseBtn)

                addHorizontalGap(controlsWrap, dp(5))

                val openVoiceBtn = createBubbleActionButton("Voice", "#F5F5F7", "#171717") {
                    openActiveSessionInChat()
                }
                controlsWrap.addView(openVoiceBtn)

                addHorizontalGap(controlsWrap, dp(5))

                val stopBtn = createBubbleActionButton("Stop", "#171717", "#FFFFFF") {
                    stopLiveSessionAndService()
                }
                controlsWrap.addView(stopBtn)

                orbControlsContainer = controlsWrap
                rootRow.addView(controlsWrap)

                val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val layoutParams = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.END
                    x = dp(16)
                    y = dp(92)
                }

                var initialX = 0
                var initialY = 0
                var touchX = 0f
                var touchY = 0f
                var moved = false

                orbCircle.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            initialX = layoutParams.x
                            initialY = layoutParams.y
                            touchX = event.rawX
                            touchY = event.rawY
                            moved = false
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = (touchX - event.rawX).toInt()
                            val dy = (event.rawY - touchY).toInt()
                            if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) {
                                moved = true
                                layoutParams.x = initialX + dx
                                layoutParams.y = initialY + dy
                                try {
                                    wm.updateViewLayout(rootRow, layoutParams)
                                } catch (_: Exception) {
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (!moved) {
                                isBubbleExpanded = !isBubbleExpanded
                                controlsWrap.visibility = if (isBubbleExpanded) View.VISIBLE else View.GONE
                            }
                            true
                        }
                        else -> false
                    }
                }

                wm.addView(rootRow, layoutParams)
                floatingBubbleView = rootRow
            } catch (e: Exception) {
                SparkLiveDiag.recordNonFatalError("SparkLiveService.showVoiceBridgeFloatingOrbOverlay", e)
            }
        }
    }

    private fun updateFloatingBubbleUi() {
        mainHandler.post {
            val state = _liveState.value
            statusLabelView?.text = state.statusText
            if (state.lastTranscriptPreview.isNotBlank()) {
                subtitleLabelView?.text = state.lastTranscriptPreview
            }
            pauseBtnView?.text = if (state.isPaused) "Resume" else "Pause"
            muteBtnView?.text = if (state.isMuted) "Unmute" else "Mute"
            (orbDotIndicator?.background as? GradientDrawable)?.let { drawable ->
                val ringColor = when {
                    state.isPaused -> AndroidColor.parseColor("#F59E0B")
                    state.isMuted -> AndroidColor.parseColor("#EF4444")
                    state.isSparkSpeaking -> AndroidColor.parseColor("#171717")
                    else -> AndroidColor.parseColor("#10B981")
                }
                val strokePx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    2f,
                    resources.displayMetrics
                ).toInt()
                drawable.setStroke(strokePx, ringColor)
            }
        }
    }

    private fun removeFloatingBubbleOverlay() {
        mainHandler.post {
            val view = floatingBubbleView
            floatingBubbleView = null
            statusLabelView = null
            subtitleLabelView = null
            pauseBtnView = null
            muteBtnView = null
            orbControlsContainer = null
            orbDotIndicator = null
            if (view != null) {
                try {
                    windowManager?.removeView(view)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun stopLiveSessionAndService() {
        if (isStopping) return
        isStopping = true
        Log.i(SparkLiveDiag.TAG, "[LIVE_STOP] Stopping SparkLiveService and finalizing Live chat")

        voiceOverlayCollectorJob?.cancel()
        voiceOverlayCollectorJob = null
        frameCaptureJob?.cancel()
        frameCaptureJob = null
        activeVoiceTurnJob?.cancel()
        activeVoiceTurnJob = null
        transcriptCollectorJob?.cancel()
        transcriptCollectorJob = null

        if (isVoiceBridgeMode) {
            com.example.voice.RealTimeVoiceEngine.updateScreenShareStatus(sharing = false, paused = false)
        } else {
            com.example.data.account.AccountUsageRepository.markVoiceSessionEnded(applicationContext)
        }

        stopVoiceRecognizerOnly()
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null

        try {
            tts?.stop()
        } catch (_: Exception) {
        }

        removeFloatingBubbleOverlay()
        releaseMediaProjectionOnly()

        val finishedSessionId = activeChatSessionId
        val historySnapshot = transcriptHistory.toList()
        val finalCount = messageCounter

        _liveState.value = SparkLiveUiState(
            isRunning = false,
            activeSessionId = finishedSessionId.ifBlank { null },
            statusText = "Ended"
        )

        // Finalize session title synchronously on IO before stopping service so Chats sidebar has the final title
        if (finishedSessionId.isNotBlank()) {
            try {
                runBlocking(Dispatchers.IO) {
                    val generatedTitle = liveBackend.generateSessionTitle(historySnapshot)
                    val lastPreview = historySnapshot.lastOrNull()?.second
                        ?: "Completed Spark Live session"
                    chatRepository.updateSessionSummary(
                        sessionId = finishedSessionId,
                        title = generatedTitle,
                        lastMessagePreview = lastPreview.take(180),
                        messageCount = finalCount,
                        source = "live",
                        category = "general"
                    )
                    liveBackend.closeSession()
                }
            } catch (e: Exception) {
                SparkLiveDiag.recordNonFatalError("SparkLiveService.finalizeSessionTitle", e)
            }
        }

        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun releaseMediaProjectionOnly() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null

        val proj = mediaProjection
        mediaProjection = null
        if (proj != null) {
            try {
                proj.unregisterCallback(mediaProjectionCallback)
            } catch (_: Exception) {
            }
            try {
                proj.stop()
            } catch (_: Exception) {
            }
        }
        latestCapturedBitmap = null
        previousFrameSignature = null
    }

    override fun onDestroy() {
        if (!isStopping) {
            stopLiveSessionAndService()
        }
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Spark Live Screen & Voice",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active while Spark Live is sharing your screen and voice"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(statusText: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildForegroundNotification(statusText))
        } catch (_: Exception) {
        }
    }

    private fun buildForegroundNotification(statusText: String): Notification {
        val state = _liveState.value
        val pauseIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, SparkLiveService::class.java).apply { action = ACTION_TOGGLE_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, SparkLiveService::class.java).apply { action = ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            103,
            Intent(this, SparkLiveService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openChatIntent = PendingIntent.getService(
            this,
            104,
            Intent(this, SparkLiveService::class.java).apply { action = ACTION_OPEN_IN_CHAT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Spark Live")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openChatIntent)
            .addAction(0, if (state.isPaused) "Resume" else "Pause", pauseIntent)
            .addAction(0, if (state.isMuted) "Unmute" else "Mute", muteIntent)
            .addAction(0, "Close", stopIntent)
            .build()
    }
}
