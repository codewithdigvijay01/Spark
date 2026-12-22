package com.example.util

import android.content.ContentValues
import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as AndroidTtsVoice
import android.util.Log
import com.example.voice.VoiceCatalog
import com.example.voice.VoiceCategory
import com.example.voice.VoiceLanguageOption
import com.example.voice.VoiceOption
import com.example.voice.VoicePreferences
import com.example.voice.VoiceToneOption
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ListenPillStatus {
    Ready,
    Preparing,
    Playing,
    Error
}

data class VoicePlayerState(
    val isPreparing: Boolean = false,
    val prepProgress: Int = 0,
    val activeMessageId: String? = null,
    val activeSnippet: String = "",
    val isPlaying: Boolean = false,
    val hasError: Boolean = false,
    val errorMessageId: String? = null,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isVisible: Boolean = false,
    val showMissingDataDialog: Boolean = false
)

object TtsVoiceManager {
    private const val TAG = "TtsVoiceManager"
    const val MAX_AUTO_PREPARE_CHARS = 2500
    const val MAX_CACHE_BYTES: Long = 50L * 1024L * 1024L // 50MB LRU cache

    private var tts: TextToSpeech? = null
    private var isTtsInitialized = false
    private var pendingInitCallbacks = mutableListOf<() -> Unit>()

    private var mediaPlayer: MediaPlayer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedAppContext: Context? = null

    @Volatile
    private var activeBgSynthesisJob: Job? = null

    @Volatile
    private var bgSynthesizingMessageId: String? = null

    @Volatile
    private var playWhenBgReadyMessageId: String? = null

    @Volatile
    private var activeTempChunkFiles: MutableList<File> = mutableListOf()

    private val _playerState = MutableStateFlow(VoicePlayerState())
    val playerState: StateFlow<VoicePlayerState> = _playerState.asStateFlow()

    private val progressUpdater = object : Runnable {
        override fun run() {
            val mp = mediaPlayer
            if (mp != null) {
                try {
                    if (mp.isPlaying) {
                        val current = mp.currentPosition.toLong()
                        val total = mp.duration.toLong()
                        _playerState.value = _playerState.value.copy(
                            currentPositionMs = current,
                            durationMs = if (total > 0) total else _playerState.value.durationMs
                        )
                        mainHandler.postDelayed(this, 200)
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun initTts(context: Context, onReady: (() -> Unit)? = null) {
        if (isTtsInitialized && tts != null) {
            onReady?.invoke()
            return
        }
        if (onReady != null) {
            pendingInitCallbacks.add(onReady)
        }
        if (tts == null) {
            val appContext = context.applicationContext
            cachedAppContext = appContext
            mainHandler.post {
                if (tts != null) return@post
                tts = TextToSpeech(appContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        isTtsInitialized = true
                        val callbacks = ArrayList(pendingInitCallbacks)
                        pendingInitCallbacks.clear()
                        callbacks.forEach { it.invoke() }
                    } else {
                        Log.e(TAG, "TTS Initialization failed with status: $status")
                        val activeId = _playerState.value.activeMessageId
                        _playerState.value = _playerState.value.copy(
                            isPreparing = false,
                            hasError = activeId != null,
                            errorMessageId = activeId,
                            showMissingDataDialog = true
                        )
                    }
                }
            }
        }
    }

    /**
     * Cleans raw text of markdown formatting, emojis, and code blocks before feeding to TTS.
     */
    fun cleanTextForSpeech(rawText: String): String {
        return rawText
            .replace(Regex("```[\\s\\S]*?```"), " Code snippet omitted. ")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\[([^\\]]+)\\]\\([^\\)]+\\)"), "$1")
            .replace(Regex("!\\[[^\\]]*\\]\\([^\\)]+\\)"), "")
            .replace(Regex("(?m)^#{1,6}\\s+"), "")
            .replace(Regex("[*_~]{1,3}"), "")
            .replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
            .replace(Regex("\\|"), " ")
            .replace(Regex("[\\p{So}\\p{Sk}\\p{Cs}]"), "")
            .replace(Regex("\\[sticker:[^\\]]+\\]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun isDevanagari(text: String): Boolean {
        return text.any { it in '\u0900'..'\u097F' }
    }

    /**
     * Enforces a 50MB LRU cache in `cacheDir/tts` based on file lastModified timestamp.
     */
    fun enforceLruCache(ttsDir: File, maxBytes: Long = MAX_CACHE_BYTES) {
        try {
            if (!ttsDir.exists()) return
            val wavFiles = ttsDir.listFiles { file ->
                file.isFile && file.name.endsWith(".wav") && !file.name.startsWith("temp_")
            }?.toMutableList() ?: return

            var totalBytes = wavFiles.sumOf { it.length() }
            if (totalBytes <= maxBytes) return

            // Sort oldest first (least recently used)
            wavFiles.sortBy { it.lastModified() }
            for (file in wavFiles) {
                if (totalBytes <= maxBytes) break
                val len = file.length()
                if (file.delete()) {
                    totalBytes -= len
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun buildCacheFile(context: Context, ttsDir: File, messageId: String): File {
        VoicePreferences.init(context.applicationContext)
        val vs = VoicePreferences.state.value
        val vKey = vs.selectedVoiceId.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        val tKey = vs.selectedToneId.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        val lKey = vs.selectedLanguageId.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        return File(ttsDir, "${messageId}_${vKey}_${tKey}_${lKey}.wav")
    }

    fun resolvePreferredLocale(text: String, languageId: String): Locale {
        return when (languageId.lowercase(Locale.US)) {
            "hi" -> Locale("hi", "IN")
            "hinglish" -> if (isDevanagari(text)) Locale("hi", "IN") else Locale("en", "IN")
            "en-in", "en" -> Locale("en", "IN")
            "auto" -> if (isDevanagari(text)) Locale("hi", "IN") else Locale.US
            else -> runCatching { Locale.forLanguageTag(languageId) }.getOrNull()
                ?.takeIf { it.language.isNotBlank() }
                ?: if (isDevanagari(text)) Locale("hi", "IN") else Locale.US
        }
    }

    fun applyVoicePreferencesToEngine(
        ttsEngine: TextToSpeech,
        voice: VoiceOption,
        tone: VoiceToneOption,
        targetLocale: Locale
    ): Int {
        var langResult = ttsEngine.setLanguage(targetLocale)
        if ((langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) &&
            targetLocale.language == "en"
        ) {
            langResult = ttsEngine.setLanguage(Locale.US)
        }
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            langResult = ttsEngine.setLanguage(Locale.getDefault())
        }

        try {
            val voices = ttsEngine.voices.orEmpty()
            if (voices.isNotEmpty()) {
                val wantFemale = voice.category == VoiceCategory.FEMALE
                val maleHints = listOf("male", "-m-", "#male", "iol", "iom", "rjs", "esd", "inm", "gba", "gbb", "en-in-x-end", "en-us-x-iol", "hi-in-x-hid", "hi-in-x-hie")
                val femaleHints = listOf("female", "-f-", "#female", "sfg", "tpf", "iob", "inf", "en-in-x-ahp", "en-in-x-enc", "hi-in-x-hia", "hi-in-x-hic")

                val matchingLocaleVoices = voices.filter { v ->
                    v.locale != null &&
                        v.locale.language.equals(targetLocale.language, ignoreCase = true) &&
                        !v.isNetworkConnectionRequired
                }.ifEmpty {
                    voices.filter { v ->
                        v.locale != null && v.locale.language.equals(targetLocale.language, ignoreCase = true)
                    }
                }

                val genderScored: AndroidTtsVoice? = matchingLocaleVoices.maxByOrNull { v ->
                    val nameLower = v.name.lowercase(Locale.US)
                    var score = 0
                    if (v.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 3
                    if (!v.isNetworkConnectionRequired) score += 2
                    val looksFemale = femaleHints.any { nameLower.contains(it) }
                    val looksMale = maleHints.any { nameLower.contains(it) }
                    if (wantFemale && looksFemale) score += 10
                    if (!wantFemale && looksMale) score += 10
                    if (wantFemale && looksMale) score -= 5
                    if (!wantFemale && looksFemale) score -= 5
                    score
                }
                if (genderScored != null) {
                    ttsEngine.voice = genderScored
                }
            }
        } catch (_: Exception) {
        }

        // Apply audible Tone (speechRate & pitch) cleanly clamped within Android TTS safe bounds
        val genderPitchOffset = if (voice.category == VoiceCategory.FEMALE) 0.04f else -0.04f
        ttsEngine.setSpeechRate(tone.ttsSpeechRate.coerceIn(0.65f, 1.5f))
        ttsEngine.setPitch((tone.ttsPitch + genderPitchOffset).coerceIn(0.7f, 1.4f))
        return langResult
    }

    /**
     * Plays a real live sample with the selected Spark voice, tone, and language on the existing
     * Android TextToSpeech engine.
     */
    fun previewVoiceSample(
        context: Context,
        voice: VoiceOption,
        tone: VoiceToneOption,
        language: VoiceLanguageOption,
        onFinished: () -> Unit,
        onError: (String) -> Unit
    ) {
        val appContext = context.applicationContext
        stopPreviewSample()
        stopPlayback()

        val sampleText = when (language.id.lowercase(Locale.US)) {
            "hi" -> if (voice.category == VoiceCategory.FEMALE) {
                "नमस्ते! मैं ${voice.displayName} हूँ, आपकी स्पार्क असिस्टेंट। आज मैं आपकी क्या मदद कर सकती हूँ?"
            } else {
                "नमस्ते! मैं ${voice.displayName} हूँ, आपका स्पार्क असिस्टेंट। आज मैं आपकी क्या मदद कर सकता हूँ?"
            }
            "hinglish" -> if (voice.category == VoiceCategory.FEMALE) {
                "Namaste! Main ${voice.displayName} hoon, aapki Spark assistant. Aaj main aapki kya help kar sakti hoon?"
            } else {
                "Namaste! Main ${voice.displayName} hoon, aapka Spark assistant. Aaj main aapki kya help kar sakta hoon?"
            }
            else -> voice.previewPrompt
        }

        initTts(appContext) {
            val ttsEngine = tts
            if (ttsEngine == null) {
                mainHandler.post { onError("Text-to-speech engine is unavailable on this device.") }
                return@initTts
            }
            mainHandler.post {
                try {
                    val targetLocale = resolvePreferredLocale(sampleText, language.id)
                    val langResult = applyVoicePreferencesToEngine(ttsEngine, voice, tone, targetLocale)
                    if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        onError("Speech language data is missing on this device.")
                        return@post
                    }
                    val uttId = "spark_voice_preview_${System.currentTimeMillis()}"
                    ttsEngine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == uttId) {
                                mainHandler.post { onFinished() }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId == uttId) {
                                mainHandler.post { onError("Unable to play voice preview.") }
                            }
                        }
                    })
                    val res = ttsEngine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, null, uttId)
                    if (res == TextToSpeech.ERROR) {
                        onError("Unable to start voice preview.")
                    }
                } catch (e: Exception) {
                    onError(e.localizedMessage ?: "Unable to play voice preview.")
                }
            }
        }
    }

    fun stopPreviewSample() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    /**
     * PART C: After the answer completes, generate the audio in the background with default Android
     * TextToSpeech (synthesizeToFile, chunked and merged into one WAV file, cached per message with
     * a 50MB LRU) at low priority, ONLY for answers up to 2500 characters; longer answers stay in
     * "Listen" (Ready) and prepare on the first tap with a short "Preparing" state before playing.
     * Never auto-plays audio!
     */
    fun prepareAudioInBackground(
        context: Context,
        messageId: String,
        fullText: String
    ) {
        if (messageId.isBlank() || fullText.isBlank()) return
        // Longer answers (> 2500 chars) stay in "Listen" and prepare only on first tap
        if (fullText.length > MAX_AUTO_PREPARE_CHARS) return

        val appContext = context.applicationContext
        val ttsDir = File(appContext.cacheDir, "tts").apply { mkdirs() }
        val targetWav = buildCacheFile(appContext, ttsDir, messageId)
        if (targetWav.exists() && targetWav.length() > 100L) {
            targetWav.setLastModified(System.currentTimeMillis())
            return
        }

        // Cancel any previous background synthesis that isn't actively playing
        activeBgSynthesisJob?.cancel()
        bgSynthesizingMessageId = messageId

        activeBgSynthesisJob = bgScope.launch {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            } catch (_: Exception) {
            }
            enforceLruCache(ttsDir, MAX_CACHE_BYTES)
            initTts(appContext) {
                bgScope.launch {
                    try {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                    } catch (_: Exception) {
                    }
                    synthesizeToWavInternal(
                        context = appContext,
                        messageId = messageId,
                        fullText = fullText,
                        targetWav = targetWav,
                        autoPlayWhenDone = false
                    )
                }
            }
        }
    }

    /**
     * Cancels any in-flight background TTS synthesis and stops playback when the overlay closes.
     */
    fun cancelBackgroundWork() {
        try {
            activeBgSynthesisJob?.cancel()
        } catch (_: Exception) {
        }
        activeBgSynthesisJob = null
        bgSynthesizingMessageId = null
        playWhenBgReadyMessageId = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        try {
            val temps = ArrayList(activeTempChunkFiles)
            activeTempChunkFiles.clear()
            temps.forEach { try { it.delete() } catch (_: Exception) {} }
        } catch (_: Exception) {
        }
        stopPlayback()
        _playerState.value = _playerState.value.copy(
            isPreparing = false,
            hasError = false,
            errorMessageId = null,
            isVisible = false
        )
    }

    /**
     * Called when the user taps the Listen pill on an AI answer.
     * - If already active for this messageId and playing/paused, toggles Play / Pause.
     * - If cached WAV exists, plays immediately.
     * - If background synthesis for this messageId is already running, transitions UI to Preparing
     *   and plays as soon as synthesis finishes.
     * - Otherwise starts synthesis with Preparing state and plays when ready.
     */
    fun speakMessage(context: Context, messageId: String, fullText: String) {
        val currentState = _playerState.value

        // If this message is already loaded in mediaPlayer, toggle play/pause
        if (currentState.activeMessageId == messageId && mediaPlayer != null && !currentState.isPreparing && !currentState.hasError) {
            togglePlayPause()
            return
        }

        // If already preparing this message, tapping again cancels preparing
        if (currentState.activeMessageId == messageId && currentState.isPreparing) {
            playWhenBgReadyMessageId = null
            _playerState.value = currentState.copy(
                isPreparing = false,
                activeMessageId = null
            )
            return
        }

        stopPlayback()

        val appContext = context.applicationContext
        val ttsDir = File(appContext.cacheDir, "tts").apply { mkdirs() }
        val targetWav = buildCacheFile(appContext, ttsDir, messageId)
        val snippet = fullText.replace(Regex("\\s+"), " ").trim().take(45)

        // 1. If WAV already exists in cache, update LRU timestamp and play immediately
        if (targetWav.exists() && targetWav.length() > 100L) {
            targetWav.setLastModified(System.currentTimeMillis())
            playWavFile(targetWav, messageId, snippet)
            return
        }

        // 2. If background synthesis is currently running for this messageId, attach to it
        if (bgSynthesizingMessageId == messageId) {
            playWhenBgReadyMessageId = messageId
            _playerState.value = _playerState.value.copy(
                isPreparing = true,
                prepProgress = 35,
                activeMessageId = messageId,
                activeSnippet = snippet,
                hasError = false,
                errorMessageId = null,
                isVisible = false
            )
            return
        }

        // 3. Otherwise show Preparing state and synthesize now
        playWhenBgReadyMessageId = messageId
        _playerState.value = _playerState.value.copy(
            isPreparing = true,
            prepProgress = 15,
            activeMessageId = messageId,
            activeSnippet = snippet,
            hasError = false,
            errorMessageId = null,
            isVisible = false
        )

        initTts(appContext) {
            bgScope.launch {
                try {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                } catch (_: Exception) {
                }
                synthesizeToWavInternal(
                    context = appContext,
                    messageId = messageId,
                    fullText = fullText,
                    targetWav = targetWav,
                    autoPlayWhenDone = true
                )
            }
        }
    }

    private fun synthesizeToWavInternal(
        context: Context,
        messageId: String,
        fullText: String,
        targetWav: File,
        autoPlayWhenDone: Boolean
    ) {
        val snippet = fullText.replace(Regex("\\s+"), " ").trim().take(45)
        val ttsEngine = tts ?: run {
            mainHandler.post {
                if (_playerState.value.activeMessageId == messageId) {
                    _playerState.value = _playerState.value.copy(
                        isPreparing = false,
                        hasError = true,
                        errorMessageId = messageId
                    )
                }
            }
            return
        }

        val cleaned = cleanTextForSpeech(fullText)
        if (cleaned.isBlank()) {
            mainHandler.post {
                if (_playerState.value.activeMessageId == messageId) {
                    _playerState.value = _playerState.value.copy(isPreparing = false)
                }
            }
            return
        }

        VoicePreferences.init(context.applicationContext)
        val vs = VoicePreferences.state.value
        val targetLocale = resolvePreferredLocale(cleaned, vs.selectedLanguageId)
        val langResult = applyVoicePreferencesToEngine(
            ttsEngine = ttsEngine,
            voice = vs.selectedVoice,
            tone = vs.selectedTone,
            targetLocale = targetLocale
        )
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            mainHandler.post {
                if (_playerState.value.activeMessageId == messageId || autoPlayWhenDone) {
                    _playerState.value = _playerState.value.copy(
                        isPreparing = false,
                        hasError = true,
                        errorMessageId = messageId,
                        showMissingDataDialog = true
                    )
                }
            }
            return
        }

        val maxLength = try {
            TextToSpeech.getMaxSpeechInputLength().coerceIn(500, 3500)
        } catch (_: Exception) {
            1800
        }

        val chunks = splitTextIntoChunks(cleaned, maxLength)
        val tempFiles = mutableListOf<File>()
        activeTempChunkFiles = tempFiles

        fun synthesizeNextChunk(index: Int) {
            if (index >= chunks.size) {
                val finalFile = if (tempFiles.size == 1) {
                    tempFiles[0].copyTo(targetWav, overwrite = true)
                    tempFiles[0].delete()
                    targetWav
                } else {
                    mergeWavFiles(tempFiles, targetWav)
                }
                finalFile.setLastModified(System.currentTimeMillis())
                enforceLruCache(finalFile.parentFile ?: File(context.cacheDir, "tts"), MAX_CACHE_BYTES)

                val shouldPlayNow = autoPlayWhenDone || playWhenBgReadyMessageId == messageId
                bgSynthesizingMessageId = null
                if (playWhenBgReadyMessageId == messageId) {
                    playWhenBgReadyMessageId = null
                }

                mainHandler.post {
                    if (shouldPlayNow) {
                        _playerState.value = _playerState.value.copy(
                            isPreparing = false,
                            prepProgress = 100,
                            hasError = false,
                            errorMessageId = null
                        )
                        playWavFile(finalFile, messageId, snippet)
                    }
                }
                return
            }

            val chunkFile = File(context.cacheDir, "tts/temp_${UUID.randomUUID()}.wav")
            tempFiles.add(chunkFile)
            val utteranceId = "chunk_${messageId}_${index}_${System.currentTimeMillis()}"

            val progressPct = 30 + ((index.toFloat() / chunks.size) * 60).toInt()
            mainHandler.post {
                if (_playerState.value.activeMessageId == messageId) {
                    _playerState.value = _playerState.value.copy(prepProgress = progressPct)
                }
            }

            ttsEngine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(uttId: String?) {}
                override fun onDone(uttId: String?) {
                    if (uttId == utteranceId) {
                        synthesizeNextChunk(index + 1)
                    }
                }

                override fun onError(uttId: String?) {
                    bgSynthesizingMessageId = null
                    mainHandler.post {
                        if (_playerState.value.activeMessageId == messageId || autoPlayWhenDone) {
                            _playerState.value = _playerState.value.copy(
                                isPreparing = false,
                                hasError = true,
                                errorMessageId = messageId
                            )
                        }
                    }
                }
            })

            val res = ttsEngine.synthesizeToFile(chunks[index], null, chunkFile, utteranceId)
            if (res == TextToSpeech.ERROR) {
                bgSynthesizingMessageId = null
                mainHandler.post {
                    if (_playerState.value.activeMessageId == messageId || autoPlayWhenDone) {
                        _playerState.value = _playerState.value.copy(
                            isPreparing = false,
                            hasError = true,
                            errorMessageId = messageId
                        )
                    }
                }
            }
        }

        synthesizeNextChunk(0)
    }

    private fun splitTextIntoChunks(text: String, maxLen: Int): List<String> {
        if (text.length <= maxLen) return listOf(text)

        val chunks = mutableListOf<String>()
        val sentences = text.split(Regex("(?<=[.!?\\n])\\s+"))
        var currentChunk = StringBuilder()

        for (sentence in sentences) {
            if (currentChunk.length + sentence.length > maxLen) {
                if (currentChunk.isNotEmpty()) {
                    chunks.add(currentChunk.toString().trim())
                    currentChunk = StringBuilder()
                }
                if (sentence.length > maxLen) {
                    var remaining = sentence
                    while (remaining.length > maxLen) {
                        val sub = remaining.take(maxLen)
                        chunks.add(sub)
                        remaining = remaining.substring(maxLen)
                    }
                    if (remaining.isNotEmpty()) currentChunk.append(remaining)
                } else {
                    currentChunk.append(sentence)
                }
            } else {
                if (currentChunk.isNotEmpty()) currentChunk.append(" ")
                currentChunk.append(sentence)
            }
        }
        if (currentChunk.isNotEmpty()) {
            chunks.add(currentChunk.toString().trim())
        }
        return chunks
    }

    /**
     * Merges multiple WAV files into a single WAV file with updated RIFF/data chunk headers.
     */
    private fun mergeWavFiles(inputs: List<File>, output: File): File {
        if (inputs.isEmpty()) return output
        if (inputs.size == 1) {
            inputs[0].copyTo(output, overwrite = true)
            inputs[0].delete()
            return output
        }

        try {
            FileOutputStream(output).use { fos ->
                var isFirst = true
                var totalAudioDataBytes = 0L

                for (inputFile in inputs) {
                    if (!inputFile.exists() || inputFile.length() <= 44) continue
                    FileInputStream(inputFile).use { fis ->
                        val buffer = ByteArray(4096)
                        if (isFirst) {
                            var read: Int
                            while (fis.read(buffer).also { read = it } != -1) {
                                fos.write(buffer, 0, read)
                            }
                            totalAudioDataBytes += (inputFile.length() - 44)
                            isFirst = false
                        } else {
                            fis.skip(44)
                            var read: Int
                            while (fis.read(buffer).also { read = it } != -1) {
                                fos.write(buffer, 0, read)
                                totalAudioDataBytes += read
                            }
                        }
                    }
                }

                RandomAccessFile(output, "rw").use { raf ->
                    raf.seek(4)
                    val chunkSize = (36 + totalAudioDataBytes).toInt()
                    raf.write(intToByteArrayLE(chunkSize))
                    raf.seek(40)
                    raf.write(intToByteArrayLE(totalAudioDataBytes.toInt()))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error merging WAV files", e)
            if (inputs.isNotEmpty() && inputs[0].exists()) {
                inputs[0].copyTo(output, overwrite = true)
            }
        } finally {
            inputs.forEach { try { it.delete() } catch (_: Exception) {} }
        }
        return output
    }

    private fun intToByteArrayLE(value: Int): ByteArray {
        return byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte(),
            ((value shr 24) and 0xFF).toByte()
        )
    }

    private fun playWavFile(wavFile: File, messageId: String, snippet: String) {
        try {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(wavFile.absolutePath)
                prepare()
                val currentSpeed = _playerState.value.playbackSpeed
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = PlaybackParams().apply { speed = currentSpeed }
                }
                start()
                com.example.data.account.AccountUsageRepository.markTtsPlaybackStarted()
                setOnCompletionListener {
                    com.example.data.account.AccountUsageRepository.markTtsPlaybackEnded(cachedAppContext)
                    _playerState.value = _playerState.value.copy(
                        isPlaying = false,
                        currentPositionMs = 0L
                    )
                    mainHandler.removeCallbacks(progressUpdater)
                }
                setOnErrorListener { _, _, _ ->
                    com.example.data.account.AccountUsageRepository.markTtsPlaybackEnded(cachedAppContext)
                    _playerState.value = _playerState.value.copy(
                        isPlaying = false,
                        hasError = true,
                        errorMessageId = messageId
                    )
                    mainHandler.removeCallbacks(progressUpdater)
                    true
                }
            }

            _playerState.value = _playerState.value.copy(
                isPreparing = false,
                activeMessageId = messageId,
                activeSnippet = snippet,
                isPlaying = true,
                hasError = false,
                errorMessageId = null,
                currentPositionMs = 0L,
                durationMs = mediaPlayer?.duration?.toLong()?.coerceAtLeast(1000L) ?: 1000L,
                isVisible = true
            )

            mainHandler.post(progressUpdater)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start media player", e)
            _playerState.value = _playerState.value.copy(
                isPreparing = false,
                isPlaying = false,
                hasError = true,
                errorMessageId = messageId
            )
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        try {
            if (mp.isPlaying) {
                mp.pause()
                com.example.data.account.AccountUsageRepository.markTtsPlaybackEnded(cachedAppContext)
                _playerState.value = _playerState.value.copy(isPlaying = false)
                mainHandler.removeCallbacks(progressUpdater)
            } else {
                val speed = _playerState.value.playbackSpeed
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    mp.playbackParams = PlaybackParams().apply { this.speed = speed }
                }
                mp.start()
                com.example.data.account.AccountUsageRepository.markTtsPlaybackStarted()
                _playerState.value = _playerState.value.copy(isPlaying = true)
                mainHandler.post(progressUpdater)
            }
        } catch (e: Exception) {
            Log.e(TAG, "togglePlayPause failed", e)
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, _playerState.value.durationMs)
        try {
            mp.seekTo(clamped.toInt())
            _playerState.value = _playerState.value.copy(currentPositionMs = clamped)
        } catch (_: Exception) {
        }
    }

    fun skipBy(deltaMs: Long) {
        val current = _playerState.value.currentPositionMs
        seekTo(current + deltaMs)
    }

    /**
     * PART C: Long-press on the Listen pill cycles speed: 1x, 1.25x, 1.5x.
     */
    fun cycleListenPillSpeed(): Float {
        val speeds = listOf(1.0f, 1.25f, 1.5f)
        val currentIndex = speeds.indexOfFirst { kotlin.math.abs(it - _playerState.value.playbackSpeed) < 0.05f }
        val nextIndex = if (currentIndex in speeds.indices) (currentIndex + 1) % speeds.size else 0
        val newSpeed = speeds[nextIndex]

        _playerState.value = _playerState.value.copy(playbackSpeed = newSpeed)
        val mp = mediaPlayer
        if (mp != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                if (mp.isPlaying) {
                    mp.playbackParams = PlaybackParams().apply { speed = newSpeed }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to set playback speed", e)
            }
        }
        return newSpeed
    }

    fun cycleSpeed(): Float = cycleListenPillSpeed()

    fun dismissPlayer() {
        stopPlayback()
        _playerState.value = _playerState.value.copy(
            isVisible = false,
            activeMessageId = null,
            hasError = false,
            errorMessageId = null
        )
    }

    fun stopPlayback() {
        com.example.data.account.AccountUsageRepository.markTtsPlaybackEnded(cachedAppContext)
        mainHandler.removeCallbacks(progressUpdater)
        mediaPlayer?.let {
            try {
                if (it.isPlaying) {
                    it.stop()
                }
            } catch (_: Exception) {
            }
            try {
                it.release()
            } catch (_: Exception) {
            }
        }
        mediaPlayer = null
        _playerState.value = _playerState.value.copy(
            isPlaying = false,
            currentPositionMs = 0L
        )
    }

    fun dismissMissingDataDialog() {
        _playerState.value = _playerState.value.copy(showMissingDataDialog = false)
    }

    fun formatDurationMmSs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    fun formatSpeedLabel(speed: Float): String {
        return when {
            kotlin.math.abs(speed - 1.25f) < 0.04f -> "1.25x"
            kotlin.math.abs(speed - 1.5f) < 0.04f -> "1.5x"
            else -> "1x"
        }
    }

    /**
     * Saves the current WAV file to the user's Downloads/SparkAI directory via MediaStore.
     */
    fun saveToDownloads(context: Context, messageId: String): Result<Uri> {
        val ttsDir = File(context.cacheDir, "tts")
        val preferred = buildCacheFile(context, ttsDir, messageId)
        val sourceFile = when {
            preferred.exists() -> preferred
            File(ttsDir, "$messageId.wav").exists() -> File(ttsDir, "$messageId.wav")
            else -> ttsDir.listFiles { f ->
                f.isFile && f.name.startsWith("${messageId}_") && f.name.endsWith(".wav")
            }?.maxByOrNull { it.lastModified() }
        } ?: return Result.failure(Exception("Voice file not found. Please play the voice first."))
        if (!sourceFile.exists()) {
            return Result.failure(Exception("Voice file not found. Please play the voice first."))
        }

        return try {
            val fileName = "SparkAI_Voice_${System.currentTimeMillis()}.wav"
            val resolver = context.contentResolver

            val contentValues = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SparkAI")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val uri = resolver.insert(collection, contentValues)
                ?: return Result.failure(Exception("Failed to create download record"))

            resolver.openOutputStream(uri)?.use { outputStream ->
                FileInputStream(sourceFile).use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }

            Result.success(uri)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save voice to downloads", e)
            Result.failure(e)
        }
    }
}
