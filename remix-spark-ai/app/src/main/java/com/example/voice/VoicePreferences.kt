package com.example.voice

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VoiceCategory(val headerTitle: String) {
    MALE("Spark Male"),
    FEMALE("Spark Female")
}

enum class VoiceToneOption(
    val id: String,
    val label: String,
    val ttsSpeechRate: Float,
    val ttsPitch: Float,
    val liveStyleHint: String
) {
    CALM(
        id = "calm",
        label = "Calm",
        ttsSpeechRate = 0.92f,
        ttsPitch = 0.96f,
        liveStyleHint = "Speak at a measured, calm, reassuring pace with steady, relaxed warmth."
    ),
    FRIENDLY(
        id = "friendly",
        label = "Friendly",
        ttsSpeechRate = 1.0f,
        ttsPitch = 1.02f,
        liveStyleHint = "Speak warmly, naturally, and conversationally with approachable friendliness."
    ),
    ENERGETIC(
        id = "energetic",
        label = "Energetic",
        ttsSpeechRate = 1.12f,
        ttsPitch = 1.08f,
        liveStyleHint = "Speak upbeat, crisp, and energetic with lively conversational momentum."
    );

    companion object {
        fun fromId(id: String?): VoiceToneOption {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: FRIENDLY
        }
    }
}

data class VoiceOption(
    val id: String,
    val displayName: String,
    val category: VoiceCategory,
    val languageBadge: String,
    val description: String,
    val previewPrompt: String
)

enum class AudioOutputRoute(val label: String) {
    SPEAKER("Speaker"),
    PHONE("Phone"),
    BLUETOOTH("Bluetooth")
}

data class VoiceLanguageOption(
    val id: String,
    val label: String,
    val instructionHint: String
)

data class VoiceSettingsState(
    val selectedVoiceId: String = VoiceCatalog.DEFAULT_MALE_VOICE_ID,
    val selectedToneId: String = VoiceToneOption.FRIENDLY.id,
    val selectedLanguageId: String = VoiceCatalog.DEFAULT_LANGUAGE_ID,
    val audioOutputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    val interruptAssistant: Boolean = true,
    val automaticListening: Boolean = true,
    val noiseSuppression: Boolean = true,
    val soundEffectsEnabled: Boolean = true
) {
    val selectedVoice: VoiceOption
        get() = VoiceCatalog.findVoice(selectedVoiceId)

    val selectedTone: VoiceToneOption
        get() = VoiceToneOption.fromId(selectedToneId)

    val selectedLanguage: VoiceLanguageOption
        get() = VoiceCatalog.findLanguage(selectedLanguageId)
}

object VoiceCatalog {
    // Internal voice IDs used strictly for live audio transport; UI displays Spark names only.
    const val DEFAULT_MALE_VOICE_ID = "Orus"
    const val DEFAULT_FEMALE_VOICE_ID = "Sulafat"
    const val DEFAULT_LANGUAGE_ID = "auto"

    val voices: List<VoiceOption> = listOf(
        VoiceOption(
            id = DEFAULT_MALE_VOICE_ID,
            displayName = "Aarav",
            category = VoiceCategory.MALE,
            languageBadge = "Hindi · Hinglish · English",
            description = "Clear, balanced conversational Spark voice",
            previewPrompt = "Namaste! I am Aarav, your Spark assistant. How can I help today?"
        ),
        VoiceOption(
            id = DEFAULT_FEMALE_VOICE_ID,
            displayName = "Kavya",
            category = VoiceCategory.FEMALE,
            languageBadge = "Hindi · Hinglish · English",
            description = "Warm, expressive conversational Spark voice",
            previewPrompt = "Namaste! I am Kavya, your Spark assistant. Ask me anything anytime."
        )
    )

    val languages: List<VoiceLanguageOption> = listOf(
        VoiceLanguageOption(
            id = "auto",
            label = "Auto-detect",
            instructionHint = "Automatically detect whether the user is speaking Hindi, Hinglish, English, or any other language and reply in the same natural language."
        ),
        VoiceLanguageOption(
            id = "hi",
            label = "Hindi",
            instructionHint = "Respond primarily in natural, clear conversational Hindi."
        ),
        VoiceLanguageOption(
            id = "hinglish",
            label = "Hinglish",
            instructionHint = "Respond in natural everyday Hinglish—conversational Hindi mixed with everyday English words."
        ),
        VoiceLanguageOption(
            id = "en-IN",
            label = "English",
            instructionHint = "Respond in clear, natural conversational English."
        ),
        VoiceLanguageOption(
            id = "ar",
            label = "Arabic",
            instructionHint = "Respond naturally in Arabic."
        ),
        VoiceLanguageOption(
            id = "bn",
            label = "Bengali",
            instructionHint = "Respond naturally in Bengali."
        ),
        VoiceLanguageOption(
            id = "fr",
            label = "French",
            instructionHint = "Respond naturally in French."
        ),
        VoiceLanguageOption(
            id = "de",
            label = "German",
            instructionHint = "Respond naturally in German."
        ),
        VoiceLanguageOption(
            id = "gu",
            label = "Gujarati",
            instructionHint = "Respond naturally in Gujarati."
        ),
        VoiceLanguageOption(
            id = "ja",
            label = "Japanese",
            instructionHint = "Respond naturally in Japanese."
        ),
        VoiceLanguageOption(
            id = "mr",
            label = "Marathi",
            instructionHint = "Respond naturally in Marathi."
        ),
        VoiceLanguageOption(
            id = "es",
            label = "Spanish",
            instructionHint = "Respond naturally in Spanish."
        ),
        VoiceLanguageOption(
            id = "ta",
            label = "Tamil",
            instructionHint = "Respond naturally in Tamil."
        ),
        VoiceLanguageOption(
            id = "te",
            label = "Telugu",
            instructionHint = "Respond naturally in Telugu."
        )
    )

    val assistantSheetLanguages: List<VoiceLanguageOption>
        get() = listOf("hi", "hinglish", "en-IN", "auto").map { findLanguage(it) }

    fun findVoice(id: String): VoiceOption =
        voices.firstOrNull {
            it.id.equals(id, ignoreCase = true) || it.displayName.equals(id, ignoreCase = true)
        } ?: voices.first()

    fun findLanguage(id: String): VoiceLanguageOption =
        languages.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: languages.first()
}

object VoicePreferences {
    private const val PREFS_NAME = "spark_advanced_voice_prefs"
    private const val KEY_VOICE_ID = "selected_voice_id"
    private const val KEY_TONE_ID = "selected_tone_id"
    private const val KEY_LANGUAGE_ID = "selected_language_id"
    private const val KEY_AUDIO_ROUTE = "audio_output_route"
    private const val KEY_INTERRUPT = "interrupt_assistant"
    private const val KEY_AUTO_LISTEN = "automatic_listening"
    private const val KEY_NOISE_SUPPRESSION = "noise_suppression"
    private const val KEY_SOUND_EFFECTS = "sound_effects_enabled"

    private val _state = MutableStateFlow(VoiceSettingsState())
    val state: StateFlow<VoiceSettingsState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedVoiceId = prefs.getString(KEY_VOICE_ID, VoiceCatalog.DEFAULT_MALE_VOICE_ID)
                ?: VoiceCatalog.DEFAULT_MALE_VOICE_ID
            val savedToneId = prefs.getString(KEY_TONE_ID, VoiceToneOption.FRIENDLY.id)
                ?: VoiceToneOption.FRIENDLY.id
            val savedLangId = prefs.getString(KEY_LANGUAGE_ID, VoiceCatalog.DEFAULT_LANGUAGE_ID)
                ?: VoiceCatalog.DEFAULT_LANGUAGE_ID
            val savedRouteName = prefs.getString(KEY_AUDIO_ROUTE, AudioOutputRoute.SPEAKER.name)
            val route = AudioOutputRoute.entries.firstOrNull { it.name == savedRouteName }
                ?: AudioOutputRoute.SPEAKER

            _state.value = VoiceSettingsState(
                selectedVoiceId = VoiceCatalog.findVoice(savedVoiceId).id,
                selectedToneId = VoiceToneOption.fromId(savedToneId).id,
                selectedLanguageId = VoiceCatalog.findLanguage(savedLangId).id,
                audioOutputRoute = route,
                interruptAssistant = prefs.getBoolean(KEY_INTERRUPT, true),
                automaticListening = prefs.getBoolean(KEY_AUTO_LISTEN, true),
                noiseSuppression = prefs.getBoolean(KEY_NOISE_SUPPRESSION, true),
                soundEffectsEnabled = prefs.getBoolean(KEY_SOUND_EFFECTS, true)
            )
            initialized = true
        }
    }

    fun applySyncedVoiceSettings(
        context: Context,
        voiceId: String,
        toneId: String,
        languageId: String
    ) {
        init(context)
        val validVoice = VoiceCatalog.findVoice(voiceId).id
        val validTone = VoiceToneOption.fromId(toneId).id
        val validLang = VoiceCatalog.findLanguage(languageId).id
        _state.value = _state.value.copy(
            selectedVoiceId = validVoice,
            selectedToneId = validTone,
            selectedLanguageId = validLang
        )
        prefs(context).edit()
            .putString(KEY_VOICE_ID, validVoice)
            .putString(KEY_TONE_ID, validTone)
            .putString(KEY_LANGUAGE_ID, validLang)
            .apply()
    }

    fun setVoice(context: Context, voiceId: String) {
        init(context)
        val valid = VoiceCatalog.findVoice(voiceId).id
        _state.value = _state.value.copy(selectedVoiceId = valid)
        prefs(context).edit().putString(KEY_VOICE_ID, valid).apply()
    }

    fun setTone(context: Context, toneId: String) {
        init(context)
        val valid = VoiceToneOption.fromId(toneId).id
        _state.value = _state.value.copy(selectedToneId = valid)
        prefs(context).edit().putString(KEY_TONE_ID, valid).apply()
    }

    fun setLanguage(context: Context, languageId: String) {
        init(context)
        val valid = VoiceCatalog.findLanguage(languageId).id
        _state.value = _state.value.copy(selectedLanguageId = valid)
        prefs(context).edit().putString(KEY_LANGUAGE_ID, valid).apply()
    }

    fun setAudioOutputRoute(context: Context, route: AudioOutputRoute) {
        init(context)
        _state.value = _state.value.copy(audioOutputRoute = route)
        prefs(context).edit().putString(KEY_AUDIO_ROUTE, route.name).apply()
    }

    fun setInterruptAssistant(context: Context, enabled: Boolean) {
        init(context)
        _state.value = _state.value.copy(interruptAssistant = enabled)
        prefs(context).edit().putBoolean(KEY_INTERRUPT, enabled).apply()
    }

    fun setAutomaticListening(context: Context, enabled: Boolean) {
        init(context)
        _state.value = _state.value.copy(automaticListening = enabled)
        prefs(context).edit().putBoolean(KEY_AUTO_LISTEN, enabled).apply()
    }

    fun setNoiseSuppression(context: Context, enabled: Boolean) {
        init(context)
        _state.value = _state.value.copy(noiseSuppression = enabled)
        prefs(context).edit().putBoolean(KEY_NOISE_SUPPRESSION, enabled).apply()
    }

    fun setSoundEffectsEnabled(context: Context, enabled: Boolean) {
        init(context)
        _state.value = _state.value.copy(soundEffectsEnabled = enabled)
        prefs(context).edit().putBoolean(KEY_SOUND_EFFECTS, enabled).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
