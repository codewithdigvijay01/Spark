package com.example.data.aera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/**
 * Single-session Aera voice call controller (v2 — real AI replies, continuous loop, instant barge-in).
 *
 * Key fixes:
 * - All SpeechRecognizer creation/start/stop/destroy runs strictly on Looper.getMainLooper() (fixes crashes).
 * - Connects directly to AeraAiClient using the user's on-device API key (never hardcoded in APK).
 * - Auto-resumes listening after TTS finishes so conversations flow hands-free.
 * - Instant interrupt: tapping mic/avatar or saying "ruk" / "stop" stops TTS & cancels in-flight AI calls immediately.
 * - Releases mic, TTS, wake lock, audio focus, callbacks, and timer immediately on End.
 */
class AeraCallController(
    private val context: Context,
    private val repository: AeraRepository,
    private val capabilities: AeraCapabilityRegistry,
    private val aiClient: AeraAiClient,
    private val scope: CoroutineScope,
    private val onSummaryReady: (AeraCallSummary) -> Unit,
    private val onTranscriptTurn: (isUser: Boolean, text: String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var timerJob: Job? = null
    private var activeReplyJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null
    private var proximityLock: PowerManager.WakeLock? = null

    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private val _sessionId = MutableStateFlow<String?>(null)
    val sessionId: StateFlow<String?> = _sessionId.asStateFlow()

    private val _callState = MutableStateFlow(AeraCallState.ENDED)
    val callState: StateFlow<AeraCallState> = _callState.asStateFlow()

    private val _presentation = MutableStateFlow(AeraCallPresentation.FULL)
    val presentation: StateFlow<AeraCallPresentation> = _presentation.asStateFlow()

    private val _elapsedSeconds = MutableStateFlow(0)
    val elapsedSeconds: StateFlow<Int> = _elapsedSeconds.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerOn = MutableStateFlow(true)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _statusDetail = MutableStateFlow("")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<AeraVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<AeraVoiceOption>> = _availableVoices.asStateFlow()

    private var callUiVisible: Boolean = true
    private var activeVoiceMode: AeraVoiceMode = AeraVoiceMode.GOOGLE_VOICE
    private var consecutiveSttErrors: Int = 0
    private val sessionTranscript = mutableListOf<Pair<Boolean, String>>()
    private val sessionActions = mutableListOf<String>()

    init {
        initTts()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }

    private fun initTts() {
        runOnMain {
            runCatching {
                tts = TextToSpeech(context.applicationContext) { status ->
                    ttsReady = (status == TextToSpeech.SUCCESS)
                    if (ttsReady) {
                        loadInstalledVoices()
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                if (_isActive.value) {
                                    _callState.value = AeraCallState.SPEAKING
                                    _audioLevel.value = 0.65f
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                _audioLevel.value = 0f
                                if (utteranceId?.startsWith("reply_") == true &&
                                    _isActive.value && !_isMuted.value && _callState.value != AeraCallState.PAUSED
                                ) {
                                    _callState.value = AeraCallState.LISTENING
                                    // Smooth continuous turn-taking loop
                                    mainHandler.postDelayed({
                                        if (_isActive.value && !_isMuted.value && _callState.value == AeraCallState.LISTENING) {
                                            startListeningOnce()
                                        }
                                    }, 220L)
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                _audioLevel.value = 0f
                                if (_isActive.value && !_isMuted.value) {
                                    _statusDetail.value = "TTS playback skipped; listening..."
                                    _callState.value = AeraCallState.LISTENING
                                    mainHandler.postDelayed({ startListeningOnce() }, 350L)
                                }
                            }
                        })
                    }
                }
            }
        }
    }

    private fun loadInstalledVoices() {
        val engine = tts ?: return
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val filtered = voices.filter { v ->
            val tag = v.locale.toLanguageTag().lowercase()
            tag.startsWith("hi") || tag.startsWith("en-in") || tag.startsWith("en-us") || tag.startsWith("en-gb")
        }.sortedByDescending { !it.isNetworkConnectionRequired }.take(24)

        _availableVoices.value = filtered.map { v ->
            AeraVoiceOption(
                id = v.name,
                displayName = "${v.locale.displayLanguage} (${v.locale.country.ifBlank { "default" }}) · ${v.name.takeLast(14)}",
                localeTag = v.locale.toLanguageTag(),
                isOfflineInstalled = !v.isNetworkConnectionRequired,
                styleHint = if (v.isNetworkConnectionRequired) "Online voice" else "Offline installed"
            )
        }
    }

    fun previewVoice(voiceId: String, displayName: String) {
        val engine = tts ?: return
        if (!ttsReady) return
        applySelectedVoice(voiceId)
        val phrase = "Namaste, main $displayName hoon. Bolo, kya madad karoon?"
        engine.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "preview_${System.currentTimeMillis()}")
    }

    private fun applySelectedVoice(voiceId: String) {
        val engine = tts ?: return
        if (voiceId.isBlank()) {
            engine.language = Locale("en", "IN")
            return
        }
        val match = runCatching { engine.voices?.firstOrNull { it.name == voiceId } }.getOrNull()
        if (match != null) {
            engine.voice = match
        } else {
            engine.language = Locale("en", "IN")
        }
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startCall(profile: AeraProfile) {
        if (_isActive.value) {
            _presentation.value = AeraCallPresentation.FULL
            return
        }
        activeVoiceMode = profile.voiceMode
        consecutiveSttErrors = 0
        sessionTranscript.clear()
        sessionActions.clear()
        _elapsedSeconds.value = 0
        _sessionId.value = UUID.randomUUID().toString()
        _isMuted.value = false
        _presentation.value = AeraCallPresentation.FULL
        _isActive.value = true
        _callState.value = AeraCallState.CONNECTING

        if (!hasMicPermission()) {
            _callState.value = AeraCallState.FAILED
            _statusDetail.value = "Microphone permission is required to start Aera Call."
            return
        }

        requestAudioFocus()
        applySpeakerRouting(_isSpeakerOn.value)
        updateProximityWakeLock()
        startTimer()

        val hasKey = repository.loadApiKey().isNotBlank()
        _statusDetail.value = when {
            hasKey && activeVoiceMode == AeraVoiceMode.CLOUD_LIVE ->
                "Fast AI Call active · tap mic/avatar anytime to interrupt"
            hasKey ->
                "Google Voice + AI active · listening..."
            else ->
                "Local mode (add API key in Aera Settings → AI Backend for smart replies)"
        }
        _callState.value = AeraCallState.LISTENING
        startListeningOnce()
    }

    /** Instant interrupt: stops TTS & in-flight AI request and listens right away. */
    fun interruptAndListen() {
        if (!_isActive.value) return
        activeReplyJob?.cancel()
        activeReplyJob = null
        runCatching { tts?.stop() }
        _audioLevel.value = 0f
        if (_isMuted.value) {
            _isMuted.value = false
        }
        _callState.value = AeraCallState.LISTENING
        _statusDetail.value = "Listening — go ahead..."
        startListeningOnce()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (_isActive.value && _callState.value != AeraCallState.ENDED && _callState.value != AeraCallState.FAILED) {
                delay(1000L)
                if (_callState.value != AeraCallState.PAUSED) {
                    _elapsedSeconds.value += 1
                }
            }
        }
    }

    fun startListeningOnce() {
        runOnMain {
            if (!_isActive.value || _isMuted.value) return@runOnMain
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _statusDetail.value = "Speech recognition unavailable on this device. Type in chat below."
                return@runOnMain
            }
            stopListeningInternal()
            runCatching {
                val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
                speechRecognizer = recognizer
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (_isActive.value && !_isMuted.value) {
                            _callState.value = AeraCallState.LISTENING
                        }
                    }

                    override fun onBeginningOfSpeech() {
                        if (_isActive.value) _callState.value = AeraCallState.LISTENING
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        if (_isActive.value && !_isMuted.value) {
                            _audioLevel.value = ((rmsdB + 2f) / 10f).coerceIn(0f, 1f)
                        }
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _audioLevel.value = 0f
                        if (_isActive.value) _callState.value = AeraCallState.PROCESSING
                    }

                    override fun onError(error: Int) {
                        _audioLevel.value = 0f
                        if (!_isActive.value || _isMuted.value) return
                        consecutiveSttErrors += 1
                        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            _statusDetail.value = "Listening... (tap avatar if paused)"
                            if (consecutiveSttErrors <= 6) {
                                mainHandler.postDelayed({
                                    if (_isActive.value && !_isMuted.value && _callState.value != AeraCallState.SPEAKING) {
                                        startListeningOnce()
                                    }
                                }, 450L)
                            }
                        } else {
                            _statusDetail.value = when (error) {
                                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                    "Weak network for STT — tap mic to retry or type in chat."
                                SpeechRecognizer.ERROR_AUDIO ->
                                    "Mic busy — paused."
                                else ->
                                    "Voice input paused (code $error) — tap mic to continue."
                            }
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        consecutiveSttErrors = 0
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (text.isNotBlank() && _isActive.value) {
                            handleSpokenTurn(text)
                        } else if (_isActive.value && !_isMuted.value) {
                            mainHandler.postDelayed({ startListeningOnce() }, 300L)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                recognizer.startListening(intent)
            }.onFailure {
                _statusDetail.value = "Could not start microphone recognition."
            }
        }
    }

    private fun handleSpokenTurn(userText: String) {
        sessionTranscript += true to userText
        onTranscriptTurn(true, userText)
        _callState.value = AeraCallState.PROCESSING

        val lower = userText.lowercase()
        // Explicit instant stop/interrupt command
        if ((lower.contains("ruk") || lower.contains("stop") || lower.contains("chup")) &&
            (lower.length < 28 || lower.contains("suno"))
        ) {
            interruptAndListen()
            return
        }

        // First check allowlisted device/app actions (torch, alarm, hotspot, WhatsApp draft, project status)
        val actionResult = capabilities.handleNaturalCommand(userText)
        if (actionResult != null) {
            sessionActions += "${actionResult.action}: ${actionResult.message}"
            sessionTranscript += false to actionResult.message
            onTranscriptTurn(false, actionResult.message)
            speakReply(actionResult.message)
            return
        }

        // Otherwise call the configured real AI backend
        val apiKey = repository.loadApiKey()
        val model = repository.loadAiModel()
        val profile = repository.loadProfile()
        val status = repository.readActiveProjectStatus()
        val projectSummary = "${status.name} | status=${status.buildStatus} | step=${status.currentStep}"

        if (apiKey.isBlank()) {
            val fallback = "Add your API key in Aera Settings → AI Backend so I can answer everything live. Abhi project ${status.name} ka status ${status.buildStatus} hai."
            sessionTranscript += false to fallback
            onTranscriptTurn(false, fallback)
            speakReply(fallback)
            return
        }

        _statusDetail.value = "Thinking ($model)..."
        activeReplyJob?.cancel()
        activeReplyJob = scope.launch {
            val result = aiClient.generateReply(
                apiKey = apiKey,
                model = model,
                agentName = profile.displayName,
                userText = userText,
                history = sessionTranscript.dropLast(1),
                projectContext = projectSummary,
                voiceMode = true
            )
            if (!_isActive.value) return@launch
            when (result) {
                is AeraAiClient.AiResult.Success -> {
                    _statusDetail.value = "${result.model} · ${result.latencyMs}ms"
                    sessionTranscript += false to result.text
                    onTranscriptTurn(false, result.text)
                    speakReply(result.text)
                }
                is AeraAiClient.AiResult.Error -> {
                    _statusDetail.value = result.message
                    sessionTranscript += false to result.message
                    onTranscriptTurn(false, result.message)
                    speakReply("Connection issue aaya. Please check Aera Settings.")
                }
            }
        }
    }

    private fun speakReply(text: String) {
        if (!ttsReady || tts == null) {
            _statusDetail.value = "Local TTS unavailable; reply shown in chat."
            if (_isActive.value && !_isMuted.value) {
                _callState.value = AeraCallState.LISTENING
                mainHandler.postDelayed({ startListeningOnce() }, 400L)
            }
            return
        }
        val profile = repository.loadProfile()
        applySelectedVoice(profile.googleVoiceId)
        tts?.setSpeechRate(1.06f)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply_${System.currentTimeMillis()}")
    }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        if (next) {
            runOnMain { stopListeningInternal() }
            activeReplyJob?.cancel()
            runCatching { tts?.stop() }
            _audioLevel.value = 0f
            _callState.value = AeraCallState.MUTED
            _statusDetail.value = "Muted"
        } else {
            _callState.value = AeraCallState.LISTENING
            _statusDetail.value = "Listening..."
            startListeningOnce()
        }
    }

    fun toggleSpeaker() {
        val next = !_isSpeakerOn.value
        _isSpeakerOn.value = next
        applySpeakerRouting(next)
        updateProximityWakeLock()
    }

    fun setPresentation(mode: AeraCallPresentation) {
        _presentation.value = mode
        updateProximityWakeLock()
    }

    fun setCallUiVisible(visible: Boolean) {
        callUiVisible = visible
        updateProximityWakeLock()
    }

    @Suppress("DEPRECATION")
    private fun applySpeakerRouting(speaker: Boolean) {
        runCatching {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager?.isSpeakerphoneOn = speaker
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS) {
                        if (_isActive.value) _callState.value = AeraCallState.PAUSED
                    }
                }
                .build()
            focusRequest = req
            runCatching { am.requestAudioFocus(req) }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
            focusRequest = null
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun updateProximityWakeLock() {
        val shouldHold = _isActive.value &&
            callUiVisible &&
            !_isSpeakerOn.value &&
            _presentation.value == AeraCallPresentation.FULL &&
            _callState.value != AeraCallState.ENDED &&
            _callState.value != AeraCallState.FAILED
        if (shouldHold) {
            if (proximityLock == null) {
                val pm = powerManager ?: return
                if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                    proximityLock = pm.newWakeLock(
                        PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                        "spark:aera_proximity"
                    )
                }
            }
            runCatching { if (proximityLock?.isHeld == false) proximityLock?.acquire() }
        } else {
            releaseProximityWakeLock()
        }
    }

    private fun releaseProximityWakeLock() {
        runCatching {
            if (proximityLock?.isHeld == true) proximityLock?.release()
        }
    }

    private fun stopListeningInternal() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun endCall() {
        val sid = _sessionId.value
        val duration = _elapsedSeconds.value
        val wasActive = _isActive.value
        val retention = repository.loadProfile().transcriptRetentionEnabled

        activeReplyJob?.cancel()
        activeReplyJob = null
        runOnMain { stopListeningInternal() }
        runCatching { tts?.stop() }
        timerJob?.cancel()
        timerJob = null
        releaseProximityWakeLock()
        abandonAudioFocus()
        runCatching { audioManager?.mode = AudioManager.MODE_NORMAL }

        _isActive.value = false
        _audioLevel.value = 0f
        _callState.value = AeraCallState.ENDED
        _statusDetail.value = ""

        if (wasActive && sid != null) {
            val transcriptStatus = when {
                !retention -> AeraTranscriptStatus.UNAVAILABLE
                sessionTranscript.isEmpty() -> AeraTranscriptStatus.PARTIAL
                else -> AeraTranscriptStatus.COMPLETE
            }
            val keyPoints = if (retention && sessionTranscript.isNotEmpty()) {
                sessionTranscript.filter { it.first }.map { it.second }.takeLast(4)
            } else {
                emptyList()
            }
            val summary = AeraCallSummary(
                sessionId = sid,
                durationSeconds = duration,
                keyPoints = keyPoints,
                decisions = emptyList(),
                nextSteps = if (sessionActions.isNotEmpty()) listOf("Review completed/pending actions above.") else emptyList(),
                actionOutcomes = sessionActions.toList(),
                transcriptStatus = transcriptStatus,
                summaryState = if (retention) AeraSummaryState.READY else AeraSummaryState.FAILED,
                errorNote = if (!retention) "Transcript retention is turned off." else if (duration == 0) "Call ended before active conversation." else null
            )
            onSummaryReady(summary)
        }
        _sessionId.value = null
    }

    fun dispose() {
        endCall()
        runOnMain {
            runCatching { tts?.shutdown() }
            tts = null
        }
    }
}
