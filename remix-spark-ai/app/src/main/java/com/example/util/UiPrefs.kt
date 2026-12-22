package com.example.util

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.uiPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "spark_ui_theme_datastore"
)

enum class SidebarSort(val storageKey: String, val label: String) {
    RECENT("recent", "Recent"),
    PINNED_FIRST("pinned_first", "Pinned first"),
    A_TO_Z("a_to_z", "A to Z");

    companion object {
        fun fromKey(key: String?): SidebarSort =
            entries.firstOrNull { it.storageKey == key } ?: RECENT
    }
}

enum class SidebarDensity(val storageKey: String, val label: String, val rowHeightDp: Int) {
    COMFORTABLE("comfortable", "Comfortable", 52),
    COMPACT("compact", "Compact", 40);

    companion object {
        fun fromKey(key: String?): SidebarDensity =
            entries.firstOrNull { it.storageKey == key } ?: COMFORTABLE
    }
}

enum class SidebarFilter(val storageKey: String, val label: String) {
    ALL("all", "All"),
    PINNED("pinned", "Pinned"),
    WEB_SEARCH("web_search", "Web search"),
    QUICK("quick", "Quick");

    companion object {
        fun fromKey(key: String?): SidebarFilter =
            entries.firstOrNull { it.storageKey == key } ?: ALL
    }
}

enum class ResponseLength(val storageKey: String, val label: String, val description: String) {
    SHORT("short", "Short", "Crisp 1–3 sentence answers"),
    BALANCED("balanced", "Balanced", "Clear explanation with key points"),
    DETAILED("detailed", "Detailed", "Deep structured breakdown & examples");

    companion object {
        fun fromKey(key: String?): ResponseLength =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: BALANCED
    }
}

enum class GlassSurfaceLevel(
    val storageKey: String,
    val label: String,
    val description: String
) {
    OFF("off", "Off", "Opaque surfaces with crisp 1dp borders"),
    LIGHT("light", "Light", "Translucent glass surfaces and specular rims"),
    FULL("full", "Full", "Layered translucent glass with specular rims and transient motion blur");

    companion object {
        fun fromKey(key: String?): GlassSurfaceLevel =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: LIGHT
    }
}

enum class VisualAnswersMode(val storageKey: String, val label: String) {
    DEFAULT("default", "Default"),
    MINIMAL("minimal", "Minimal"),
    RICH("rich", "Rich");

    companion object {
        fun fromKey(key: String?): VisualAnswersMode =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: DEFAULT
    }
}

enum class BreakReminderInterval(val storageKey: String, val minutes: Int, val label: String) {
    OFF("off", 0, "Off"),
    THIRTY_MIN("30", 30, "Every 30 min"),
    SIXTY_MIN("60", 60, "Every 60 min");

    companion object {
        fun fromKey(key: String?): BreakReminderInterval =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: OFF
    }
}

enum class AppLockTimeout(val storageKey: String, val timeoutMs: Long, val label: String) {
    IMMEDIATELY("immediately", 0L, "Immediately"),
    ONE_MIN("1m", 60_000L, "After 1 minute"),
    FIVE_MIN("5m", 300_000L, "After 5 minutes"),
    FIFTEEN_MIN("15m", 900_000L, "After 15 minutes");

    companion object {
        fun fromKey(key: String?): AppLockTimeout =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: IMMEDIATELY
    }
}

data class SavedBookmarkItem(
    val messageId: String,
    val sessionId: String,
    val sessionTitle: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class SidebarPrefsState(
    val sort: SidebarSort = SidebarSort.RECENT,
    val showPreviews: Boolean = true,
    val density: SidebarDensity = SidebarDensity.COMFORTABLE,
    val filter: SidebarFilter = SidebarFilter.ALL
)

data class UiPrefsState(
    val reduceMotion: Boolean = false,
    val liteGlass: Boolean = false,
    val glassMode: Boolean = true,
    val translucentBackground: Boolean = true,
    val glassBlur: Boolean = false,
    val glassSurfaceLevel: GlassSurfaceLevel = GlassSurfaceLevel.LIGHT,
    val edgeLightingEnabled: Boolean = false,
    val edgeLightPreset: String = "light",
    val animationIntensity: String = "standard",
    val accentStyle: String = "black",
    val voiceType: String = "system",
    val animatedBackground: Boolean = false,
    val haptics: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val sidebarPrefs: SidebarPrefsState = SidebarPrefsState(),
    val automaticWebResearch: Boolean = true,
    val showResearchActivity: Boolean = true,
    val visualResponsesEnabled: Boolean = true,
    val enhancedResponseAnimation: Boolean = false,
    val batteryFriendlyMode: Boolean = false,
    val responseLength: ResponseLength = ResponseLength.BALANCED,
    val memoryEnabled: Boolean = true,
    val personasEnabled: Boolean = true,
    val customInstructionsEnabled: Boolean = true,
    val memoryAndPersonasEnabled: Boolean = true,
    val smartInputToolsEnabled: Boolean = true,
    val studyToolsEnabled: Boolean = true,
    val customToolsEnabled: Boolean = true,
    val displayNameOverride: String = "",
    val notificationsEnabled: Boolean = true,
    val notifResponses: Boolean = true,
    val notifTasks: Boolean = true,
    val notifSecurity: Boolean = true,
    val parentalControlsEnabled: Boolean = false,
    val parentalSafeMode: Boolean = true,
    val userAge: String = "",
    val safetyBreakReminders: Boolean = false,
    // Step 12: General settings & OwnerContext
    val nickname: String = "",
    val appLanguage: String = "en",
    val visualAnswersMode: VisualAnswersMode = VisualAnswersMode.DEFAULT,
    val fastAnswersEnabled: Boolean = true,
    val homepageSuggestionsEnabled: Boolean = true,
    val homeQuickActionLearnEnabled: Boolean = true,
    val homeQuickActionSparkProEnabled: Boolean = true,
    val homeQuickActionWebSearchEnabled: Boolean = true,
    val deepResearchEnabled: Boolean = false,
    val spaceSearchEnabled: Boolean = true,
    val shareExactAge: Boolean = false,
    val exactAgeYears: Int? = null,
    // Step 13: Safety & Security
    val teenSafeguardsManual: Boolean = false,
    val breakReminderInterval: BreakReminderInterval = BreakReminderInterval.OFF,
    val hideRecentsPreview: Boolean = false,
    val hidePrivateSessionInRecents: Boolean = true,
    val chatOutputV1Enabled: Boolean = true,
    val blocksV11Enabled: Boolean = true,
    val autoOpenUiPreviews: Boolean = true
)

object UiPrefs {
    private const val PREFS_NAME = "spark_ui_prefs"
    private const val KEY_REDUCE_MOTION = "reduce_motion"
    private const val KEY_LITE_GLASS = "lite_glass"
    private const val KEY_GLASS_MODE = "glass_mode_unified"
    private const val KEY_TRANSLUCENT_BACKGROUND = "translucent_background"
    private const val KEY_GLASS_BLUR = "glass_blur"
    private const val KEY_EDGE_LIGHTING_ENABLED = "edge_lighting_enabled"
    private const val KEY_EDGE_LIGHT_PRESET = "edge_light_preset"
    private const val KEY_ANIMATION_INTENSITY = "animation_intensity"
    private const val KEY_ACCENT_STYLE = "accent_style"
    private const val KEY_VOICE_TYPE = "voice_type"
    private const val KEY_ANIMATED_BACKGROUND = "animated_background"
    private const val KEY_HAPTICS = "haptics"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_SIDEBAR_SORT = "sidebar_sort"
    private const val KEY_SIDEBAR_SHOW_PREVIEWS = "sidebar_show_previews"
    private const val KEY_SIDEBAR_DENSITY = "sidebar_density"
    private const val KEY_SIDEBAR_FILTER = "sidebar_filter"
    private const val KEY_AUTO_WEB_RESEARCH = "automatic_web_research"
    private const val KEY_SHOW_RESEARCH_ACTIVITY = "show_research_activity"
    private const val KEY_VISUAL_RESPONSES = "visual_responses_enabled"
    private const val KEY_ENHANCED_RESPONSE_ANIMATION = "enhanced_response_animation"
    private const val KEY_BATTERY_FRIENDLY_MODE = "battery_friendly_mode"
    private const val KEY_RESPONSE_LENGTH = "response_length"
    private const val KEY_MEMORY_ENABLED = "memory_enabled_independent"
    private const val KEY_PERSONAS_ENABLED = "personas_enabled_independent"
    private const val KEY_CUSTOM_INSTRUCTIONS_ENABLED = "custom_instructions_enabled_independent"
    private const val KEY_MEMORY_AND_PERSONAS_ENABLED = "memory_and_personas_enabled"
    private const val KEY_SMART_INPUT_TOOLS_ENABLED = "smart_input_tools_enabled"
    private const val KEY_STUDY_TOOLS_ENABLED = "study_tools_enabled"
    private const val KEY_CUSTOM_TOOLS_ENABLED = "custom_tools_enabled"
    private const val KEY_SAVED_BOOKMARKS_JSON = "saved_bookmarks_json"
    private const val KEY_GLASS_SURFACE_LEVEL = "glass_surface_level_v2"
    private const val KEY_DISPLAY_NAME_OVERRIDE = "display_name_override"
    private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
    private const val KEY_NOTIF_RESPONSES = "notif_responses"
    private const val KEY_NOTIF_TASKS = "notif_tasks"
    private const val KEY_NOTIF_SECURITY = "notif_security"
    private const val KEY_PARENTAL_CONTROLS_ENABLED = "parental_controls_enabled"
    private const val KEY_PARENTAL_SAFE_MODE = "parental_safe_mode"
    private const val KEY_USER_AGE = "user_age"
    private const val KEY_SAFETY_BREAK_REMINDERS = "safety_break_reminders"
    private const val KEY_NICKNAME = "owner_nickname_v1"
    private const val KEY_APP_LANGUAGE = "app_language_tag_v1"
    private const val KEY_VISUAL_ANSWERS_MODE = "visual_answers_mode_v1"
    private const val KEY_FAST_ANSWERS_ENABLED = "fast_answers_enabled_v1"
    private const val KEY_HOMEPAGE_SUGGESTIONS_ENABLED = "homepage_suggestions_enabled_v1"
    private const val KEY_HOME_QUICK_LEARN = "home_quick_action_learn_v1"
    private const val KEY_HOME_QUICK_SPARK_PRO = "home_quick_action_spark_pro_v1"
    private const val KEY_HOME_QUICK_WEB_SEARCH = "home_quick_action_web_search_v1"
    private const val KEY_DEEP_RESEARCH_ENABLED = "deep_research_enabled_v1"
    private const val KEY_SPACE_SEARCH_ENABLED = "space_search_enabled_v1"
    private const val KEY_SHARE_EXACT_AGE = "share_exact_age_v1"
    private const val KEY_EXACT_AGE_YEARS = "exact_age_years_v1"
    private const val KEY_TEEN_SAFEGUARDS_MANUAL = "teen_safeguards_manual_v1"
    private const val KEY_BREAK_REMINDER_INTERVAL = "break_reminder_interval_v1"
    private const val KEY_HIDE_RECENTS_PREVIEW = "hide_recents_preview_v1"
    private const val KEY_HIDE_PRIVATE_RECENTS = "hide_private_session_in_recents_v1"
    private const val KEY_CHAT_OUTPUT_V1 = "chat_output_v1"
    private const val KEY_BLOCKS_V11 = "blocks_v11"
    private const val KEY_AUTO_OPEN_UI_PREVIEWS = "auto_open_ui_previews_v11"

    private val DS_REDUCE_MOTION = booleanPreferencesKey(KEY_REDUCE_MOTION)
    private val DS_LITE_GLASS = booleanPreferencesKey(KEY_LITE_GLASS)
    private val DS_GLASS_MODE = booleanPreferencesKey(KEY_GLASS_MODE)
    private val DS_TRANSLUCENT_BACKGROUND = booleanPreferencesKey(KEY_TRANSLUCENT_BACKGROUND)
    private val DS_GLASS_BLUR = booleanPreferencesKey(KEY_GLASS_BLUR)
    private val DS_GLASS_SURFACE_LEVEL = stringPreferencesKey(KEY_GLASS_SURFACE_LEVEL)
    private val DS_EDGE_LIGHTING_ENABLED = booleanPreferencesKey(KEY_EDGE_LIGHTING_ENABLED)
    private val DS_EDGE_LIGHT_PRESET = stringPreferencesKey(KEY_EDGE_LIGHT_PRESET)
    private val DS_ANIMATION_INTENSITY = stringPreferencesKey(KEY_ANIMATION_INTENSITY)
    private val DS_ACCENT_STYLE = stringPreferencesKey(KEY_ACCENT_STYLE)
    private val DS_VOICE_TYPE = stringPreferencesKey(KEY_VOICE_TYPE)
    private val DS_ANIMATED_BACKGROUND = booleanPreferencesKey(KEY_ANIMATED_BACKGROUND)
    private val DS_HAPTICS = booleanPreferencesKey(KEY_HAPTICS)
    private val DS_THEME_MODE = stringPreferencesKey(KEY_THEME_MODE)
    private val DS_SIDEBAR_SORT = stringPreferencesKey(KEY_SIDEBAR_SORT)
    private val DS_SIDEBAR_SHOW_PREVIEWS = booleanPreferencesKey(KEY_SIDEBAR_SHOW_PREVIEWS)
    private val DS_SIDEBAR_DENSITY = stringPreferencesKey(KEY_SIDEBAR_DENSITY)
    private val DS_SIDEBAR_FILTER = stringPreferencesKey(KEY_SIDEBAR_FILTER)
    private val DS_AUTO_WEB_RESEARCH = booleanPreferencesKey(KEY_AUTO_WEB_RESEARCH)
    private val DS_SHOW_RESEARCH_ACTIVITY = booleanPreferencesKey(KEY_SHOW_RESEARCH_ACTIVITY)
    private val DS_VISUAL_RESPONSES = booleanPreferencesKey(KEY_VISUAL_RESPONSES)
    private val DS_ENHANCED_RESPONSE_ANIMATION = booleanPreferencesKey(KEY_ENHANCED_RESPONSE_ANIMATION)
    private val DS_BATTERY_FRIENDLY_MODE = booleanPreferencesKey(KEY_BATTERY_FRIENDLY_MODE)
    private val DS_RESPONSE_LENGTH = stringPreferencesKey(KEY_RESPONSE_LENGTH)
    private val DS_MEMORY_ENABLED = booleanPreferencesKey(KEY_MEMORY_ENABLED)
    private val DS_PERSONAS_ENABLED = booleanPreferencesKey(KEY_PERSONAS_ENABLED)
    private val DS_CUSTOM_INSTRUCTIONS_ENABLED = booleanPreferencesKey(KEY_CUSTOM_INSTRUCTIONS_ENABLED)
    private val DS_MEMORY_AND_PERSONAS_ENABLED = booleanPreferencesKey(KEY_MEMORY_AND_PERSONAS_ENABLED)
    private val DS_SMART_INPUT_TOOLS_ENABLED = booleanPreferencesKey(KEY_SMART_INPUT_TOOLS_ENABLED)
    private val DS_STUDY_TOOLS_ENABLED = booleanPreferencesKey(KEY_STUDY_TOOLS_ENABLED)
    private val DS_CUSTOM_TOOLS_ENABLED = booleanPreferencesKey(KEY_CUSTOM_TOOLS_ENABLED)
    private val DS_DISPLAY_NAME_OVERRIDE = stringPreferencesKey(KEY_DISPLAY_NAME_OVERRIDE)
    private val DS_NOTIFICATIONS_ENABLED = booleanPreferencesKey(KEY_NOTIFICATIONS_ENABLED)
    private val DS_NOTIF_RESPONSES = booleanPreferencesKey(KEY_NOTIF_RESPONSES)
    private val DS_NOTIF_TASKS = booleanPreferencesKey(KEY_NOTIF_TASKS)
    private val DS_NOTIF_SECURITY = booleanPreferencesKey(KEY_NOTIF_SECURITY)
    private val DS_PARENTAL_CONTROLS_ENABLED = booleanPreferencesKey(KEY_PARENTAL_CONTROLS_ENABLED)
    private val DS_PARENTAL_SAFE_MODE = booleanPreferencesKey(KEY_PARENTAL_SAFE_MODE)
    private val DS_USER_AGE = stringPreferencesKey(KEY_USER_AGE)
    private val DS_SAFETY_BREAK_REMINDERS = booleanPreferencesKey(KEY_SAFETY_BREAK_REMINDERS)
    private val DS_NICKNAME = stringPreferencesKey(KEY_NICKNAME)
    private val DS_APP_LANGUAGE = stringPreferencesKey(KEY_APP_LANGUAGE)
    private val DS_VISUAL_ANSWERS_MODE = stringPreferencesKey(KEY_VISUAL_ANSWERS_MODE)
    private val DS_FAST_ANSWERS_ENABLED = booleanPreferencesKey(KEY_FAST_ANSWERS_ENABLED)
    private val DS_HOMEPAGE_SUGGESTIONS_ENABLED = booleanPreferencesKey(KEY_HOMEPAGE_SUGGESTIONS_ENABLED)
    private val DS_HOME_QUICK_LEARN = booleanPreferencesKey(KEY_HOME_QUICK_LEARN)
    private val DS_HOME_QUICK_SPARK_PRO = booleanPreferencesKey(KEY_HOME_QUICK_SPARK_PRO)
    private val DS_HOME_QUICK_WEB_SEARCH = booleanPreferencesKey(KEY_HOME_QUICK_WEB_SEARCH)
    private val DS_DEEP_RESEARCH_ENABLED = booleanPreferencesKey(KEY_DEEP_RESEARCH_ENABLED)
    private val DS_SPACE_SEARCH_ENABLED = booleanPreferencesKey(KEY_SPACE_SEARCH_ENABLED)
    private val DS_SHARE_EXACT_AGE = booleanPreferencesKey(KEY_SHARE_EXACT_AGE)
    private val DS_EXACT_AGE_YEARS = intPreferencesKey(KEY_EXACT_AGE_YEARS)
    private val DS_TEEN_SAFEGUARDS_MANUAL = booleanPreferencesKey(KEY_TEEN_SAFEGUARDS_MANUAL)
    private val DS_BREAK_REMINDER_INTERVAL = stringPreferencesKey(KEY_BREAK_REMINDER_INTERVAL)
    private val DS_HIDE_RECENTS_PREVIEW = booleanPreferencesKey(KEY_HIDE_RECENTS_PREVIEW)
    private val DS_HIDE_PRIVATE_RECENTS = booleanPreferencesKey(KEY_HIDE_PRIVATE_RECENTS)
    private val DS_CHAT_OUTPUT_V1 = booleanPreferencesKey(KEY_CHAT_OUTPUT_V1)
    private val DS_BLOCKS_V11 = booleanPreferencesKey(KEY_BLOCKS_V11)
    private val DS_AUTO_OPEN_UI_PREVIEWS = booleanPreferencesKey(KEY_AUTO_OPEN_UI_PREVIEWS)

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _reduceMotionFlow = MutableStateFlow(false)
    val reduceMotionFlow: StateFlow<Boolean> = _reduceMotionFlow.asStateFlow()

    private val _liteGlassFlow = MutableStateFlow(false)
    val liteGlassFlow: StateFlow<Boolean> = _liteGlassFlow.asStateFlow()

    private val _glassModeFlow = MutableStateFlow(true)
    val glassModeFlow: StateFlow<Boolean> = _glassModeFlow.asStateFlow()

    private val _translucentBackgroundFlow = MutableStateFlow(true)
    val translucentBackgroundFlow: StateFlow<Boolean> = _translucentBackgroundFlow.asStateFlow()

    private val _glassBlurFlow = MutableStateFlow(false)
    val glassBlurFlow: StateFlow<Boolean> = _glassBlurFlow.asStateFlow()

    private val _glassSurfaceLevelFlow = MutableStateFlow(GlassSurfaceLevel.LIGHT)
    val glassSurfaceLevelFlow: StateFlow<GlassSurfaceLevel> = _glassSurfaceLevelFlow.asStateFlow()

    private val _edgeLightingEnabledFlow = MutableStateFlow(false)
    val edgeLightingEnabledFlow: StateFlow<Boolean> = _edgeLightingEnabledFlow.asStateFlow()

    private val _edgeLightPresetFlow = MutableStateFlow("light")
    val edgeLightPresetFlow: StateFlow<String> = _edgeLightPresetFlow.asStateFlow()

    private val _animationIntensityFlow = MutableStateFlow("standard")
    val animationIntensityFlow: StateFlow<String> = _animationIntensityFlow.asStateFlow()

    private val _accentStyleFlow = MutableStateFlow("black")
    val accentStyleFlow: StateFlow<String> = _accentStyleFlow.asStateFlow()

    private val _voiceTypeFlow = MutableStateFlow("system")
    val voiceTypeFlow: StateFlow<String> = _voiceTypeFlow.asStateFlow()

    private val _animatedBackgroundFlow = MutableStateFlow(false)
    val animatedBackgroundFlow: StateFlow<Boolean> = _animatedBackgroundFlow.asStateFlow()

    private val _hapticsFlow = MutableStateFlow(true)
    val hapticsFlow: StateFlow<Boolean> = _hapticsFlow.asStateFlow()

    private val _themeModeFlow = MutableStateFlow(ThemeMode.LIGHT)
    val themeModeFlow: StateFlow<ThemeMode> = _themeModeFlow.asStateFlow()

    private val _sidebarPrefsFlow = MutableStateFlow(SidebarPrefsState())
    val sidebarPrefsFlow: StateFlow<SidebarPrefsState> = _sidebarPrefsFlow.asStateFlow()

    private val _automaticWebResearchFlow = MutableStateFlow(true)
    val automaticWebResearchFlow: StateFlow<Boolean> = _automaticWebResearchFlow.asStateFlow()

    private val _showResearchActivityFlow = MutableStateFlow(true)
    val showResearchActivityFlow: StateFlow<Boolean> = _showResearchActivityFlow.asStateFlow()

    private val _visualResponsesEnabledFlow = MutableStateFlow(true)
    val visualResponsesEnabledFlow: StateFlow<Boolean> = _visualResponsesEnabledFlow.asStateFlow()

    private val _enhancedResponseAnimationFlow = MutableStateFlow(false)
    val enhancedResponseAnimationFlow: StateFlow<Boolean> = _enhancedResponseAnimationFlow.asStateFlow()

    private val _batteryFriendlyModeFlow = MutableStateFlow(false)
    val batteryFriendlyModeFlow: StateFlow<Boolean> = _batteryFriendlyModeFlow.asStateFlow()

    private val _responseLengthFlow = MutableStateFlow(ResponseLength.BALANCED)
    val responseLengthFlow: StateFlow<ResponseLength> = _responseLengthFlow.asStateFlow()

    private val _memoryEnabledFlow = MutableStateFlow(true)
    val memoryEnabledFlow: StateFlow<Boolean> = _memoryEnabledFlow.asStateFlow()

    private val _personasEnabledFlow = MutableStateFlow(true)
    val personasEnabledFlow: StateFlow<Boolean> = _personasEnabledFlow.asStateFlow()

    private val _customInstructionsEnabledFlow = MutableStateFlow(true)
    val customInstructionsEnabledFlow: StateFlow<Boolean> = _customInstructionsEnabledFlow.asStateFlow()

    private val _memoryAndPersonasEnabledFlow = MutableStateFlow(true)
    val memoryAndPersonasEnabledFlow: StateFlow<Boolean> = _memoryAndPersonasEnabledFlow.asStateFlow()

    private val _smartInputToolsEnabledFlow = MutableStateFlow(true)
    val smartInputToolsEnabledFlow: StateFlow<Boolean> = _smartInputToolsEnabledFlow.asStateFlow()

    private val _studyToolsEnabledFlow = MutableStateFlow(true)
    val studyToolsEnabledFlow: StateFlow<Boolean> = _studyToolsEnabledFlow.asStateFlow()

    private val _customToolsEnabledFlow = MutableStateFlow(true)
    val customToolsEnabledFlow: StateFlow<Boolean> = _customToolsEnabledFlow.asStateFlow()

    private val _bookmarksFlow = MutableStateFlow<List<SavedBookmarkItem>>(emptyList())
    val bookmarksFlow: StateFlow<List<SavedBookmarkItem>> = _bookmarksFlow.asStateFlow()

    private val _stateFlow = MutableStateFlow(UiPrefsState())
    val stateFlow: StateFlow<UiPrefsState> = _stateFlow.asStateFlow()

    private var initialized = false

    fun init(context: Context) {
        val appContext = context.applicationContext ?: context
        try {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val rm = prefs.getBoolean(KEY_REDUCE_MOTION, _reduceMotionFlow.value)
            val lg = prefs.getBoolean(KEY_LITE_GLASS, _liteGlassFlow.value)
            val glassLevel = if (prefs.contains(KEY_GLASS_SURFACE_LEVEL)) {
                GlassSurfaceLevel.fromKey(prefs.getString(KEY_GLASS_SURFACE_LEVEL, GlassSurfaceLevel.LIGHT.storageKey))
            } else {
                val legacyBlur = prefs.getBoolean(KEY_GLASS_BLUR, false)
                val legacyTb = if (prefs.contains(KEY_TRANSLUCENT_BACKGROUND)) {
                    prefs.getBoolean(KEY_TRANSLUCENT_BACKGROUND, true)
                } else {
                    true
                }
                when {
                    legacyBlur -> GlassSurfaceLevel.FULL
                    !legacyTb -> GlassSurfaceLevel.OFF
                    else -> GlassSurfaceLevel.LIGHT
                }
            }
            val gb = glassLevel == GlassSurfaceLevel.FULL
            val tb = glassLevel != GlassSurfaceLevel.OFF
            val gm = glassLevel != GlassSurfaceLevel.OFF
            val ele = prefs.getBoolean(KEY_EDGE_LIGHTING_ENABLED, false)
            val elp = prefs.getString(KEY_EDGE_LIGHT_PRESET, "light") ?: "light"
            val animInt = prefs.getString(KEY_ANIMATION_INTENSITY, "standard") ?: "standard"
            val accStyle = com.example.ui.theme.SparkAccent.fromKey(prefs.getString(KEY_ACCENT_STYLE, "black")).storageKey
            val vt = prefs.getString(KEY_VOICE_TYPE, "system") ?: "system"
            val ab = prefs.getBoolean(KEY_ANIMATED_BACKGROUND, false)
            val hp = prefs.getBoolean(KEY_HAPTICS, _hapticsFlow.value)
            val tm = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, _themeModeFlow.value.storageKey))
            val sbSort = SidebarSort.fromKey(prefs.getString(KEY_SIDEBAR_SORT, _sidebarPrefsFlow.value.sort.storageKey))
            val sbPreviews = prefs.getBoolean(KEY_SIDEBAR_SHOW_PREVIEWS, _sidebarPrefsFlow.value.showPreviews)
            val sbDensity = SidebarDensity.fromKey(prefs.getString(KEY_SIDEBAR_DENSITY, _sidebarPrefsFlow.value.density.storageKey))
            val sbFilter = SidebarFilter.fromKey(prefs.getString(KEY_SIDEBAR_FILTER, _sidebarPrefsFlow.value.filter.storageKey))
            val autoWeb = prefs.getBoolean(KEY_AUTO_WEB_RESEARCH, _automaticWebResearchFlow.value)
            val showResearch = prefs.getBoolean(KEY_SHOW_RESEARCH_ACTIVITY, _showResearchActivityFlow.value)
            val visualResp = prefs.getBoolean(KEY_VISUAL_RESPONSES, _visualResponsesEnabledFlow.value)
            val enhancedAnim = prefs.getBoolean(KEY_ENHANCED_RESPONSE_ANIMATION, false)
            val batteryFriendly = prefs.getBoolean(KEY_BATTERY_FRIENDLY_MODE, _batteryFriendlyModeFlow.value)
            val respLen = ResponseLength.fromKey(prefs.getString(KEY_RESPONSE_LENGTH, _responseLengthFlow.value.storageKey))
            val legacyMemPersonas = prefs.getBoolean(KEY_MEMORY_AND_PERSONAS_ENABLED, true)
            val memEnabled = prefs.getBoolean(KEY_MEMORY_ENABLED, legacyMemPersonas)
            // Normal features (Personas, Custom Instructions) are always enabled by default per Step 8 cleanup.
            val persEnabled = true
            val customInstEnabled = true
            val combinedMemPersonas = true
            val smartInput = prefs.getBoolean(KEY_SMART_INPUT_TOOLS_ENABLED, _smartInputToolsEnabledFlow.value)
            val studyTools = prefs.getBoolean(KEY_STUDY_TOOLS_ENABLED, _studyToolsEnabledFlow.value)
            val customTools = prefs.getBoolean(KEY_CUSTOM_TOOLS_ENABLED, _customToolsEnabledFlow.value)
            val displayNameOverride = prefs.getString(KEY_DISPLAY_NAME_OVERRIDE, "").orEmpty()
            val notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true)
            val notifResponses = prefs.getBoolean(KEY_NOTIF_RESPONSES, true)
            val notifTasks = prefs.getBoolean(KEY_NOTIF_TASKS, true)
            val notifSecurity = prefs.getBoolean(KEY_NOTIF_SECURITY, true)
            val parentalEnabled = prefs.getBoolean(KEY_PARENTAL_CONTROLS_ENABLED, false)
            val parentalSafeMode = prefs.getBoolean(KEY_PARENTAL_SAFE_MODE, true)
            if (prefs.contains(KEY_USER_AGE)) {
                prefs.edit().remove(KEY_USER_AGE).apply()
            }
            val userAge = ""
            val safetyBreaks = prefs.getBoolean(KEY_SAFETY_BREAK_REMINDERS, false)
            val nickname = prefs.getString(KEY_NICKNAME, "").orEmpty()
            val appLanguage = SparkAppLanguage.fromTag(prefs.getString(KEY_APP_LANGUAGE, "en")).tag
            val visualMode = if (prefs.contains(KEY_VISUAL_ANSWERS_MODE)) {
                VisualAnswersMode.fromKey(prefs.getString(KEY_VISUAL_ANSWERS_MODE, VisualAnswersMode.DEFAULT.storageKey))
            } else {
                if (visualResp) VisualAnswersMode.DEFAULT else VisualAnswersMode.MINIMAL
            }
            val effectiveVisualResp = visualMode != VisualAnswersMode.MINIMAL
            val fastAnswers = prefs.getBoolean(KEY_FAST_ANSWERS_ENABLED, true)
            val homepageSuggestions = prefs.getBoolean(KEY_HOMEPAGE_SUGGESTIONS_ENABLED, true)
            val homeQuickLearn = prefs.getBoolean(KEY_HOME_QUICK_LEARN, true)
            val homeQuickSparkPro = prefs.getBoolean(KEY_HOME_QUICK_SPARK_PRO, true)
            val homeQuickWebSearch = prefs.getBoolean(KEY_HOME_QUICK_WEB_SEARCH, true)
            val deepResearch = prefs.getBoolean(KEY_DEEP_RESEARCH_ENABLED, false)
            val spaceSearch = prefs.getBoolean(KEY_SPACE_SEARCH_ENABLED, true)
            val shareExactAge = prefs.getBoolean(KEY_SHARE_EXACT_AGE, false)
            val rawExactAge = prefs.getInt(KEY_EXACT_AGE_YEARS, -1)
            val exactAgeYears = if (shareExactAge && rawExactAge in 13..120) rawExactAge else null
            val teenSafeguardsManual = prefs.getBoolean(KEY_TEEN_SAFEGUARDS_MANUAL, false)
            val breakInterval = if (prefs.contains(KEY_BREAK_REMINDER_INTERVAL)) {
                BreakReminderInterval.fromKey(prefs.getString(KEY_BREAK_REMINDER_INTERVAL, BreakReminderInterval.OFF.storageKey))
            } else {
                if (safetyBreaks) BreakReminderInterval.THIRTY_MIN else BreakReminderInterval.OFF
            }
            val effectiveSafetyBreaks = breakInterval != BreakReminderInterval.OFF
            val hideRecentsPreview = prefs.getBoolean(KEY_HIDE_RECENTS_PREVIEW, false)
            val hidePrivateSessionInRecents = prefs.getBoolean(KEY_HIDE_PRIVATE_RECENTS, true)
            val chatOutputV1Enabled = prefs.getBoolean(KEY_CHAT_OUTPUT_V1, true)
            val blocksV11Enabled = prefs.getBoolean(KEY_BLOCKS_V11, true)
            val autoOpenUiPreviews = prefs.getBoolean(KEY_AUTO_OPEN_UI_PREVIEWS, true)
            val bookmarksRaw = prefs.getString(KEY_SAVED_BOOKMARKS_JSON, null)
            if (bookmarksRaw != null) {
                _bookmarksFlow.value = parseBookmarksJson(bookmarksRaw)
            }

            val sbState = SidebarPrefsState(
                sort = sbSort,
                showPreviews = sbPreviews,
                density = sbDensity,
                filter = sbFilter
            )
            _reduceMotionFlow.value = rm
            _liteGlassFlow.value = lg
            _glassModeFlow.value = gm
            _glassBlurFlow.value = gb
            _translucentBackgroundFlow.value = tb
            _glassSurfaceLevelFlow.value = glassLevel
            _edgeLightingEnabledFlow.value = ele
            _edgeLightPresetFlow.value = elp
            _animationIntensityFlow.value = animInt
            _accentStyleFlow.value = accStyle
            _voiceTypeFlow.value = vt
            _animatedBackgroundFlow.value = ab
            _hapticsFlow.value = hp
            _themeModeFlow.value = tm
            _sidebarPrefsFlow.value = sbState
            _automaticWebResearchFlow.value = autoWeb
            _showResearchActivityFlow.value = showResearch
            _visualResponsesEnabledFlow.value = effectiveVisualResp
            _enhancedResponseAnimationFlow.value = enhancedAnim
            _batteryFriendlyModeFlow.value = batteryFriendly
            _responseLengthFlow.value = respLen
            _memoryEnabledFlow.value = memEnabled
            _personasEnabledFlow.value = persEnabled
            _customInstructionsEnabledFlow.value = customInstEnabled
            _memoryAndPersonasEnabledFlow.value = combinedMemPersonas
            _smartInputToolsEnabledFlow.value = smartInput
            _studyToolsEnabledFlow.value = studyTools
            _customToolsEnabledFlow.value = customTools
            _stateFlow.value = UiPrefsState(
                reduceMotion = rm,
                liteGlass = lg,
                glassMode = gm,
                translucentBackground = tb,
                glassBlur = gb,
                glassSurfaceLevel = glassLevel,
                edgeLightingEnabled = ele,
                edgeLightPreset = elp,
                animationIntensity = animInt,
                accentStyle = accStyle,
                voiceType = vt,
                animatedBackground = ab,
                haptics = hp,
                themeMode = tm,
                sidebarPrefs = sbState,
                automaticWebResearch = autoWeb,
                showResearchActivity = showResearch,
                visualResponsesEnabled = effectiveVisualResp,
                enhancedResponseAnimation = enhancedAnim,
                batteryFriendlyMode = batteryFriendly,
                responseLength = respLen,
                memoryEnabled = memEnabled,
                personasEnabled = persEnabled,
                customInstructionsEnabled = customInstEnabled,
                memoryAndPersonasEnabled = combinedMemPersonas,
                smartInputToolsEnabled = smartInput,
                studyToolsEnabled = studyTools,
                customToolsEnabled = customTools,
                displayNameOverride = displayNameOverride,
                notificationsEnabled = notificationsEnabled,
                notifResponses = notifResponses,
                notifTasks = notifTasks,
                notifSecurity = notifSecurity,
                parentalControlsEnabled = parentalEnabled,
                parentalSafeMode = parentalSafeMode,
                userAge = userAge,
                safetyBreakReminders = effectiveSafetyBreaks,
                nickname = nickname,
                appLanguage = appLanguage,
                visualAnswersMode = visualMode,
                fastAnswersEnabled = fastAnswers,
                homepageSuggestionsEnabled = homepageSuggestions,
                homeQuickActionLearnEnabled = homeQuickLearn,
                homeQuickActionSparkProEnabled = homeQuickSparkPro,
                homeQuickActionWebSearchEnabled = homeQuickWebSearch,
                deepResearchEnabled = deepResearch,
                spaceSearchEnabled = spaceSearch,
                shareExactAge = shareExactAge,
                exactAgeYears = exactAgeYears,
                teenSafeguardsManual = teenSafeguardsManual,
                breakReminderInterval = breakInterval,
                hideRecentsPreview = hideRecentsPreview,
                hidePrivateSessionInRecents = hidePrivateSessionInRecents,
                chatOutputV1Enabled = chatOutputV1Enabled,
                blocksV11Enabled = blocksV11Enabled,
                autoOpenUiPreviews = autoOpenUiPreviews
            )
        } catch (_: Exception) {
        }

        if (!initialized) {
            initialized = true
            ioScope.launch {
                try {
                    val dsPrefs = appContext.uiPrefsDataStore.data.first()
                    val dsThemeKey = dsPrefs[DS_THEME_MODE]
                    if (dsThemeKey != null) {
                        val resolvedMode = ThemeMode.fromKey(dsThemeKey)
                        _themeModeFlow.value = resolvedMode
                        _stateFlow.value = _stateFlow.value.copy(themeMode = resolvedMode)
                        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_THEME_MODE, resolvedMode.storageKey)
                            .apply()
                    }
                    val dsGlassLevel = dsPrefs[DS_GLASS_SURFACE_LEVEL]
                    if (dsGlassLevel != null) {
                        val level = GlassSurfaceLevel.fromKey(dsGlassLevel)
                        val dsGb = level == GlassSurfaceLevel.FULL
                        val dsTb = level != GlassSurfaceLevel.OFF
                        _glassSurfaceLevelFlow.value = level
                        _glassBlurFlow.value = dsGb
                        _translucentBackgroundFlow.value = dsTb
                        _glassModeFlow.value = dsTb
                        _stateFlow.value = _stateFlow.value.copy(
                            glassSurfaceLevel = level,
                            glassBlur = dsGb,
                            translucentBackground = dsTb,
                            glassMode = dsTb
                        )
                    } else {
                        val dsGb = dsPrefs[DS_GLASS_BLUR]
                        val dsTb = dsPrefs[DS_TRANSLUCENT_BACKGROUND]
                        if (dsGb != null || dsTb != null) {
                            val inferredLevel = when {
                                dsGb == true -> GlassSurfaceLevel.FULL
                                dsTb == false -> GlassSurfaceLevel.OFF
                                else -> GlassSurfaceLevel.LIGHT
                            }
                            _glassSurfaceLevelFlow.value = inferredLevel
                            _glassBlurFlow.value = inferredLevel == GlassSurfaceLevel.FULL
                            _translucentBackgroundFlow.value = inferredLevel != GlassSurfaceLevel.OFF
                            _glassModeFlow.value = inferredLevel != GlassSurfaceLevel.OFF
                            _stateFlow.value = _stateFlow.value.copy(
                                glassSurfaceLevel = inferredLevel,
                                glassBlur = inferredLevel == GlassSurfaceLevel.FULL,
                                translucentBackground = inferredLevel != GlassSurfaceLevel.OFF,
                                glassMode = inferredLevel != GlassSurfaceLevel.OFF
                            )
                        }
                    }
                    val dsEle = dsPrefs[DS_EDGE_LIGHTING_ENABLED]
                    if (dsEle != null) {
                        _edgeLightingEnabledFlow.value = dsEle
                        _stateFlow.value = _stateFlow.value.copy(edgeLightingEnabled = dsEle)
                    }
                    val dsElp = dsPrefs[DS_EDGE_LIGHT_PRESET]
                    if (dsElp != null) {
                        _edgeLightPresetFlow.value = dsElp
                        _stateFlow.value = _stateFlow.value.copy(edgeLightPreset = dsElp)
                    }
                    val dsAnimInt = dsPrefs[DS_ANIMATION_INTENSITY]
                    if (dsAnimInt != null) {
                        _animationIntensityFlow.value = dsAnimInt
                        _stateFlow.value = _stateFlow.value.copy(animationIntensity = dsAnimInt)
                    }
                    val dsAccStyle = dsPrefs[DS_ACCENT_STYLE]
                    if (dsAccStyle != null) {
                        val migratedAccent = com.example.ui.theme.SparkAccent.fromKey(dsAccStyle).storageKey
                        _accentStyleFlow.value = migratedAccent
                        _stateFlow.value = _stateFlow.value.copy(accentStyle = migratedAccent)
                    }
                    val dsVt = dsPrefs[DS_VOICE_TYPE]
                    if (dsVt != null) {
                        _voiceTypeFlow.value = dsVt
                        _stateFlow.value = _stateFlow.value.copy(voiceType = dsVt)
                    }
                    val dsAb = dsPrefs[DS_ANIMATED_BACKGROUND]
                    if (dsAb != null) {
                        _animatedBackgroundFlow.value = dsAb
                        _stateFlow.value = _stateFlow.value.copy(animatedBackground = dsAb)
                    }
                    val dsAutoWeb = dsPrefs[DS_AUTO_WEB_RESEARCH]
                    if (dsAutoWeb != null) {
                        _automaticWebResearchFlow.value = dsAutoWeb
                        _stateFlow.value = _stateFlow.value.copy(automaticWebResearch = dsAutoWeb)
                    }
                    val dsShowResearch = dsPrefs[DS_SHOW_RESEARCH_ACTIVITY]
                    if (dsShowResearch != null) {
                        _showResearchActivityFlow.value = dsShowResearch
                        _stateFlow.value = _stateFlow.value.copy(showResearchActivity = dsShowResearch)
                    }
                    val dsVisualResp = dsPrefs[DS_VISUAL_RESPONSES]
                    if (dsVisualResp != null) {
                        _visualResponsesEnabledFlow.value = dsVisualResp
                        _stateFlow.value = _stateFlow.value.copy(visualResponsesEnabled = dsVisualResp)
                    }
                    val dsEnhancedAnim = dsPrefs[DS_ENHANCED_RESPONSE_ANIMATION]
                    if (dsEnhancedAnim != null) {
                        _enhancedResponseAnimationFlow.value = dsEnhancedAnim
                        _stateFlow.value = _stateFlow.value.copy(enhancedResponseAnimation = dsEnhancedAnim)
                    }
                    val dsBatteryFriendly = dsPrefs[DS_BATTERY_FRIENDLY_MODE]
                    if (dsBatteryFriendly != null) {
                        _batteryFriendlyModeFlow.value = dsBatteryFriendly
                        _stateFlow.value = _stateFlow.value.copy(batteryFriendlyMode = dsBatteryFriendly)
                    }
                    val dsMem = dsPrefs[DS_MEMORY_ENABLED]
                    if (dsMem != null) {
                        _memoryEnabledFlow.value = dsMem
                        _stateFlow.value = _stateFlow.value.copy(
                            memoryEnabled = dsMem,
                            memoryAndPersonasEnabled = true
                        )
                    }
                    _personasEnabledFlow.value = true
                    _customInstructionsEnabledFlow.value = true
                    val dsVisualMode = dsPrefs[DS_VISUAL_ANSWERS_MODE]?.let { VisualAnswersMode.fromKey(it) }
                    val dsShareExactAge = dsPrefs[DS_SHARE_EXACT_AGE] ?: _stateFlow.value.shareExactAge
                    val dsExactAge = dsPrefs[DS_EXACT_AGE_YEARS]?.takeIf { dsShareExactAge && it in 13..120 }
                        ?: if (dsShareExactAge) _stateFlow.value.exactAgeYears else null
                    val dsBreakInterval = dsPrefs[DS_BREAK_REMINDER_INTERVAL]?.let { BreakReminderInterval.fromKey(it) }
                        ?: _stateFlow.value.breakReminderInterval
                    _stateFlow.value = _stateFlow.value.copy(
                        personasEnabled = true,
                        customInstructionsEnabled = true,
                        displayNameOverride = dsPrefs[DS_DISPLAY_NAME_OVERRIDE] ?: _stateFlow.value.displayNameOverride,
                        notificationsEnabled = dsPrefs[DS_NOTIFICATIONS_ENABLED] ?: _stateFlow.value.notificationsEnabled,
                        notifResponses = dsPrefs[DS_NOTIF_RESPONSES] ?: _stateFlow.value.notifResponses,
                        notifTasks = dsPrefs[DS_NOTIF_TASKS] ?: _stateFlow.value.notifTasks,
                        notifSecurity = dsPrefs[DS_NOTIF_SECURITY] ?: _stateFlow.value.notifSecurity,
                        parentalControlsEnabled = dsPrefs[DS_PARENTAL_CONTROLS_ENABLED] ?: _stateFlow.value.parentalControlsEnabled,
                        parentalSafeMode = dsPrefs[DS_PARENTAL_SAFE_MODE] ?: _stateFlow.value.parentalSafeMode,
                        userAge = "",
                        safetyBreakReminders = dsBreakInterval != BreakReminderInterval.OFF,
                        nickname = dsPrefs[DS_NICKNAME] ?: _stateFlow.value.nickname,
                        appLanguage = dsPrefs[DS_APP_LANGUAGE]?.let { SparkAppLanguage.fromTag(it).tag }
                            ?: _stateFlow.value.appLanguage,
                        visualAnswersMode = dsVisualMode ?: _stateFlow.value.visualAnswersMode,
                        visualResponsesEnabled = (dsVisualMode ?: _stateFlow.value.visualAnswersMode) != VisualAnswersMode.MINIMAL,
                        fastAnswersEnabled = dsPrefs[DS_FAST_ANSWERS_ENABLED] ?: _stateFlow.value.fastAnswersEnabled,
                        homepageSuggestionsEnabled = dsPrefs[DS_HOMEPAGE_SUGGESTIONS_ENABLED] ?: _stateFlow.value.homepageSuggestionsEnabled,
                        deepResearchEnabled = dsPrefs[DS_DEEP_RESEARCH_ENABLED] ?: _stateFlow.value.deepResearchEnabled,
                        spaceSearchEnabled = dsPrefs[DS_SPACE_SEARCH_ENABLED] ?: _stateFlow.value.spaceSearchEnabled,
                        shareExactAge = dsShareExactAge,
                        exactAgeYears = dsExactAge,
                        teenSafeguardsManual = dsPrefs[DS_TEEN_SAFEGUARDS_MANUAL] ?: _stateFlow.value.teenSafeguardsManual,
                        breakReminderInterval = dsBreakInterval,
                        hideRecentsPreview = dsPrefs[DS_HIDE_RECENTS_PREVIEW] ?: _stateFlow.value.hideRecentsPreview,
                        chatOutputV1Enabled = dsPrefs[DS_CHAT_OUTPUT_V1] ?: _stateFlow.value.chatOutputV1Enabled,
                        blocksV11Enabled = dsPrefs[DS_BLOCKS_V11] ?: _stateFlow.value.blocksV11Enabled,
                        autoOpenUiPreviews = dsPrefs[DS_AUTO_OPEN_UI_PREVIEWS] ?: _stateFlow.value.autoOpenUiPreviews
                    )
                    val dsSort = dsPrefs[DS_SIDEBAR_SORT]?.let { SidebarSort.fromKey(it) }
                    val dsPreviews = dsPrefs[DS_SIDEBAR_SHOW_PREVIEWS]
                    val dsDensity = dsPrefs[DS_SIDEBAR_DENSITY]?.let { SidebarDensity.fromKey(it) }
                    val dsFilter = dsPrefs[DS_SIDEBAR_FILTER]?.let { SidebarFilter.fromKey(it) }
                    if (dsSort != null || dsPreviews != null || dsDensity != null || dsFilter != null) {
                        val updatedSb = _sidebarPrefsFlow.value.copy(
                            sort = dsSort ?: _sidebarPrefsFlow.value.sort,
                            showPreviews = dsPreviews ?: _sidebarPrefsFlow.value.showPreviews,
                            density = dsDensity ?: _sidebarPrefsFlow.value.density,
                            filter = dsFilter ?: _sidebarPrefsFlow.value.filter
                        )
                        _sidebarPrefsFlow.value = updatedSb
                        _stateFlow.value = _stateFlow.value.copy(sidebarPrefs = updatedSb)
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun setSidebarSort(context: Context, sort: SidebarSort) {
        val appContext = context.applicationContext ?: context
        val updated = _sidebarPrefsFlow.value.copy(sort = sort)
        _sidebarPrefsFlow.value = updated
        _stateFlow.value = _stateFlow.value.copy(sidebarPrefs = updated)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SIDEBAR_SORT, sort.storageKey)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SIDEBAR_SORT] = sort.storageKey
                }
            } catch (_: Exception) {}
        }
    }

    fun setSidebarShowPreviews(context: Context, show: Boolean) {
        val appContext = context.applicationContext ?: context
        val updated = _sidebarPrefsFlow.value.copy(showPreviews = show)
        _sidebarPrefsFlow.value = updated
        _stateFlow.value = _stateFlow.value.copy(sidebarPrefs = updated)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SIDEBAR_SHOW_PREVIEWS, show)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SIDEBAR_SHOW_PREVIEWS] = show
                }
            } catch (_: Exception) {}
        }
    }

    fun setSidebarDensity(context: Context, density: SidebarDensity) {
        val appContext = context.applicationContext ?: context
        val updated = _sidebarPrefsFlow.value.copy(density = density)
        _sidebarPrefsFlow.value = updated
        _stateFlow.value = _stateFlow.value.copy(sidebarPrefs = updated)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SIDEBAR_DENSITY, density.storageKey)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SIDEBAR_DENSITY] = density.storageKey
                }
            } catch (_: Exception) {}
        }
    }

    fun setSidebarFilter(context: Context, filter: SidebarFilter) {
        val appContext = context.applicationContext ?: context
        val updated = _sidebarPrefsFlow.value.copy(filter = filter)
        _sidebarPrefsFlow.value = updated
        _stateFlow.value = _stateFlow.value.copy(sidebarPrefs = updated)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SIDEBAR_FILTER, filter.storageKey)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SIDEBAR_FILTER] = filter.storageKey
                }
            } catch (_: Exception) {}
        }
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        val appContext = context.applicationContext ?: context
        _themeModeFlow.value = mode
        _stateFlow.value = _stateFlow.value.copy(themeMode = mode)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THEME_MODE, mode.storageKey)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_THEME_MODE] = mode.storageKey
                }
            } catch (_: Exception) {
            }
        }
    }

    suspend fun getThemeModeFromDataStore(context: Context): ThemeMode {
        val appContext = context.applicationContext ?: context
        return try {
            val dsPrefs = appContext.uiPrefsDataStore.data.first()
            val key = dsPrefs[DS_THEME_MODE]
                ?: appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_THEME_MODE, ThemeMode.LIGHT.storageKey)
            ThemeMode.fromKey(key)
        } catch (_: Exception) {
            _themeModeFlow.value
        }
    }

    fun getThemeMode(context: Context): ThemeMode {
        init(context)
        return _themeModeFlow.value
    }

    /**
     * Simulates a cold process restart in tests by clearing in-memory cached state
     * and reloading directly from persistent storage.
     */
    fun reloadFromDisk(context: Context): ThemeMode {
        initialized = false
        _themeModeFlow.value = ThemeMode.LIGHT
        init(context)
        return _themeModeFlow.value
    }

    fun setReduceMotion(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _reduceMotionFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(reduceMotion = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_REDUCE_MOTION, enabled)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_REDUCE_MOTION] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setLiteGlass(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _liteGlassFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(liteGlass = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_LITE_GLASS, enabled)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_LITE_GLASS] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setGlassSurfaceLevel(context: Context, level: GlassSurfaceLevel) {
        val appContext = context.applicationContext ?: context
        val tb = level != GlassSurfaceLevel.OFF
        val gb = level == GlassSurfaceLevel.FULL
        _glassSurfaceLevelFlow.value = level
        _glassModeFlow.value = tb
        _translucentBackgroundFlow.value = tb
        _glassBlurFlow.value = gb
        _stateFlow.value = _stateFlow.value.copy(
            glassSurfaceLevel = level,
            glassMode = tb,
            translucentBackground = tb,
            glassBlur = gb
        )
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_GLASS_SURFACE_LEVEL, level.storageKey)
                .putBoolean(KEY_GLASS_MODE, tb)
                .putBoolean(KEY_TRANSLUCENT_BACKGROUND, tb)
                .putBoolean(KEY_GLASS_BLUR, gb)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_GLASS_SURFACE_LEVEL] = level.storageKey
                    prefs[DS_GLASS_MODE] = tb
                    prefs[DS_TRANSLUCENT_BACKGROUND] = tb
                    prefs[DS_GLASS_BLUR] = gb
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setGlassMode(context: Context, enabled: Boolean) {
        setGlassSurfaceLevel(context, if (enabled) GlassSurfaceLevel.FULL else GlassSurfaceLevel.OFF)
    }

    fun setTranslucentBackground(context: Context, enabled: Boolean) {
        val nextLevel = when {
            !enabled -> GlassSurfaceLevel.OFF
            _glassBlurFlow.value -> GlassSurfaceLevel.FULL
            else -> GlassSurfaceLevel.LIGHT
        }
        setGlassSurfaceLevel(context, nextLevel)
    }

    fun setGlassBlur(context: Context, enabled: Boolean) {
        val nextLevel = when {
            enabled -> GlassSurfaceLevel.FULL
            _translucentBackgroundFlow.value -> GlassSurfaceLevel.LIGHT
            else -> GlassSurfaceLevel.OFF
        }
        setGlassSurfaceLevel(context, nextLevel)
    }

    fun setEdgeLightingEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _edgeLightingEnabledFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(edgeLightingEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_EDGE_LIGHTING_ENABLED, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_EDGE_LIGHTING_ENABLED] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setAnimationIntensity(context: Context, intensity: String) {
        val normalized = when (intensity.lowercase()) {
            "off" -> "off"
            "dynamic" -> "dynamic"
            else -> "standard"
        }
        val appContext = context.applicationContext ?: context
        _animationIntensityFlow.value = normalized
        val reduceMotion = normalized == "off"
        _reduceMotionFlow.value = reduceMotion
        _stateFlow.value = _stateFlow.value.copy(
            animationIntensity = normalized,
            reduceMotion = reduceMotion
        )
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ANIMATION_INTENSITY, normalized)
                .putBoolean(KEY_REDUCE_MOTION, reduceMotion)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_ANIMATION_INTENSITY] = normalized
                    prefs[DS_REDUCE_MOTION] = reduceMotion
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setAccentStyle(context: Context, style: String) {
        val normalized = com.example.ui.theme.SparkAccent.fromKey(style).storageKey
        val appContext = context.applicationContext ?: context
        _accentStyleFlow.value = normalized
        _stateFlow.value = _stateFlow.value.copy(accentStyle = normalized)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ACCENT_STYLE, normalized)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_ACCENT_STYLE] = normalized
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setDisplayNameOverride(context: Context, name: String) {
        val cleaned = name.trim().take(48)
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(displayNameOverride = cleaned)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DISPLAY_NAME_OVERRIDE, cleaned)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_DISPLAY_NAME_OVERRIDE] = cleaned
                }
            } catch (_: Exception) {}
        }
    }

    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(notificationsEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOTIFICATIONS_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_NOTIFICATIONS_ENABLED] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setNotifResponses(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(notifResponses = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOTIF_RESPONSES, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_NOTIF_RESPONSES] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setNotifTasks(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(notifTasks = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOTIF_TASKS, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_NOTIF_TASKS] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setNotifSecurity(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(notifSecurity = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOTIF_SECURITY, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_NOTIF_SECURITY] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setParentalControlsEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(parentalControlsEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PARENTAL_CONTROLS_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_PARENTAL_CONTROLS_ENABLED] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setParentalSafeMode(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(parentalSafeMode = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PARENTAL_SAFE_MODE, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_PARENTAL_SAFE_MODE] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setUserAge(context: Context, @Suppress("UNUSED_PARAMETER") age: String) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(userAge = "")
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_USER_AGE)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs.remove(DS_USER_AGE)
                }
            } catch (_: Exception) {}
        }
    }

    fun setSafetyBreakReminders(context: Context, enabled: Boolean) {
        setBreakReminderInterval(
            context,
            if (enabled) BreakReminderInterval.THIRTY_MIN else BreakReminderInterval.OFF
        )
    }

    fun setNickname(context: Context, nickname: String) {
        val cleaned = nickname.trim().take(36)
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(nickname = cleaned)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_NICKNAME, cleaned)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_NICKNAME] = cleaned
                }
            } catch (_: Exception) {}
        }
    }

    fun setAppLanguage(context: Context, tag: String) {
        val normalized = SparkAppLanguage.fromTag(tag).tag
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(appLanguage = normalized)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_APP_LANGUAGE, normalized)
                .commit()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_APP_LANGUAGE] = normalized
                }
            } catch (_: Exception) {}
        }
    }

    fun setVisualAnswersMode(context: Context, mode: VisualAnswersMode) {
        val appContext = context.applicationContext ?: context
        val visualOn = mode != VisualAnswersMode.MINIMAL
        _visualResponsesEnabledFlow.value = visualOn
        _stateFlow.value = _stateFlow.value.copy(
            visualAnswersMode = mode,
            visualResponsesEnabled = visualOn
        )
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_VISUAL_ANSWERS_MODE, mode.storageKey)
                .putBoolean(KEY_VISUAL_RESPONSES, visualOn)
                .commit()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_VISUAL_ANSWERS_MODE] = mode.storageKey
                    prefs[DS_VISUAL_RESPONSES] = visualOn
                }
            } catch (_: Exception) {}
        }
    }

    fun setFastAnswersEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(fastAnswersEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FAST_ANSWERS_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_FAST_ANSWERS_ENABLED] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setHomepageSuggestionsEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(homepageSuggestionsEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HOMEPAGE_SUGGESTIONS_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_HOMEPAGE_SUGGESTIONS_ENABLED] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setHomeQuickActionLearnEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(homeQuickActionLearnEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HOME_QUICK_LEARN, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_HOME_QUICK_LEARN] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setHomeQuickActionSparkProEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(homeQuickActionSparkProEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HOME_QUICK_SPARK_PRO, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_HOME_QUICK_SPARK_PRO] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setHomeQuickActionWebSearchEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(homeQuickActionWebSearchEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HOME_QUICK_WEB_SEARCH, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_HOME_QUICK_WEB_SEARCH] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setDeepResearchEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(deepResearchEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_DEEP_RESEARCH_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_DEEP_RESEARCH_ENABLED] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setSpaceSearchEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(spaceSearchEnabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SPACE_SEARCH_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SPACE_SEARCH_ENABLED] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setShareExactAge(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        val retainedAge = if (enabled) _stateFlow.value.exactAgeYears else null
        _stateFlow.value = _stateFlow.value.copy(
            shareExactAge = enabled,
            exactAgeYears = retainedAge
        )
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SHARE_EXACT_AGE, enabled)
                .apply {
                    if (!enabled) remove(KEY_EXACT_AGE_YEARS)
                }
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SHARE_EXACT_AGE] = enabled
                    if (!enabled) prefs.remove(DS_EXACT_AGE_YEARS)
                }
            } catch (_: Exception) {}
        }
    }

    fun setExactAgeYears(context: Context, ageYears: Int?) {
        val validated = ageYears?.takeIf { it in 13..120 }
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(exactAgeYears = validated)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .apply {
                    if (validated != null) putInt(KEY_EXACT_AGE_YEARS, validated)
                    else remove(KEY_EXACT_AGE_YEARS)
                }
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    if (validated != null) prefs[DS_EXACT_AGE_YEARS] = validated
                    else prefs.remove(DS_EXACT_AGE_YEARS)
                }
            } catch (_: Exception) {}
        }
    }

    fun setTeenSafeguardsManual(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(teenSafeguardsManual = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_TEEN_SAFEGUARDS_MANUAL, enabled)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_TEEN_SAFEGUARDS_MANUAL] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setBreakReminderInterval(context: Context, interval: BreakReminderInterval) {
        val appContext = context.applicationContext ?: context
        val isOn = interval != BreakReminderInterval.OFF
        _stateFlow.value = _stateFlow.value.copy(
            breakReminderInterval = interval,
            safetyBreakReminders = isOn
        )
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_BREAK_REMINDER_INTERVAL, interval.storageKey)
                .putBoolean(KEY_SAFETY_BREAK_REMINDERS, isOn)
                .apply()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_BREAK_REMINDER_INTERVAL] = interval.storageKey
                    prefs[DS_SAFETY_BREAK_REMINDERS] = isOn
                }
            } catch (_: Exception) {}
        }
    }

    fun setHideRecentsPreview(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(hideRecentsPreview = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HIDE_RECENTS_PREVIEW, enabled)
                .commit()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_HIDE_RECENTS_PREVIEW] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setHidePrivateSessionInRecents(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(hidePrivateSessionInRecents = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HIDE_PRIVATE_RECENTS, enabled)
                .commit()
        } catch (_: Exception) {}
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_HIDE_PRIVATE_RECENTS] = enabled
                }
            } catch (_: Exception) {}
        }
    }

    fun setEdgeLightPreset(context: Context, preset: String) {
        val normalized = if (preset.equals("full", ignoreCase = true)) "full" else "light"
        val appContext = context.applicationContext ?: context
        _edgeLightPresetFlow.value = normalized
        _stateFlow.value = _stateFlow.value.copy(edgeLightPreset = normalized)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_EDGE_LIGHT_PRESET, normalized)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_EDGE_LIGHT_PRESET] = normalized
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setVoiceType(context: Context, voiceType: String) {
        val normalized = if (voiceType.equals("natural", ignoreCase = true)) "natural" else "system"
        val appContext = context.applicationContext ?: context
        _voiceTypeFlow.value = normalized
        _stateFlow.value = _stateFlow.value.copy(voiceType = normalized)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_VOICE_TYPE, normalized)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_VOICE_TYPE] = normalized
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setAnimatedBackground(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _animatedBackgroundFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(animatedBackground = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ANIMATED_BACKGROUND, enabled)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_ANIMATED_BACKGROUND] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setHaptics(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _hapticsFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(haptics = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAPTICS, enabled)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_HAPTICS] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setAutomaticWebResearch(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _automaticWebResearchFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(automaticWebResearch = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_WEB_RESEARCH, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_AUTO_WEB_RESEARCH] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setShowResearchActivity(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _showResearchActivityFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(showResearchActivity = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SHOW_RESEARCH_ACTIVITY, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SHOW_RESEARCH_ACTIVITY] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setVisualResponsesEnabled(context: Context, enabled: Boolean) {
        setVisualAnswersMode(
            context,
            if (enabled) VisualAnswersMode.DEFAULT else VisualAnswersMode.MINIMAL
        )
    }

    fun setEnhancedResponseAnimation(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _enhancedResponseAnimationFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(enhancedResponseAnimation = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENHANCED_RESPONSE_ANIMATION, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_ENHANCED_RESPONSE_ANIMATION] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setBatteryFriendlyMode(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _batteryFriendlyModeFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(batteryFriendlyMode = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_BATTERY_FRIENDLY_MODE, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_BATTERY_FRIENDLY_MODE] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setResponseLength(context: Context, length: ResponseLength) {
        val appContext = context.applicationContext ?: context
        _responseLengthFlow.value = length
        _stateFlow.value = _stateFlow.value.copy(responseLength = length)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RESPONSE_LENGTH, length.storageKey)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_RESPONSE_LENGTH] = length.storageKey
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setMemoryEnabled(context: Context? = null, enabled: Boolean) {
        _memoryEnabledFlow.value = enabled
        val combined = enabled || _personasEnabledFlow.value
        _memoryAndPersonasEnabledFlow.value = combined
        _stateFlow.value = _stateFlow.value.copy(
            memoryEnabled = enabled,
            memoryAndPersonasEnabled = combined
        )
        if (context == null) return
        val appContext = context.applicationContext ?: context
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MEMORY_ENABLED, enabled)
                .putBoolean(KEY_MEMORY_AND_PERSONAS_ENABLED, combined)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_MEMORY_ENABLED] = enabled
                    prefs[DS_MEMORY_AND_PERSONAS_ENABLED] = combined
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setPersonasEnabled(context: Context? = null, enabled: Boolean) {
        _personasEnabledFlow.value = enabled
        val combined = _memoryEnabledFlow.value || enabled
        _memoryAndPersonasEnabledFlow.value = combined
        _stateFlow.value = _stateFlow.value.copy(
            personasEnabled = enabled,
            memoryAndPersonasEnabled = combined
        )
        if (context == null) return
        val appContext = context.applicationContext ?: context
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PERSONAS_ENABLED, enabled)
                .putBoolean(KEY_MEMORY_AND_PERSONAS_ENABLED, combined)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_PERSONAS_ENABLED] = enabled
                    prefs[DS_MEMORY_AND_PERSONAS_ENABLED] = combined
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setCustomInstructionsEnabled(context: Context? = null, enabled: Boolean) {
        _customInstructionsEnabledFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(customInstructionsEnabled = enabled)
        if (context == null) return
        val appContext = context.applicationContext ?: context
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CUSTOM_INSTRUCTIONS_ENABLED, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_CUSTOM_INSTRUCTIONS_ENABLED] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setMemoryAndPersonasEnabled(context: Context? = null, enabled: Boolean) {
        _memoryEnabledFlow.value = enabled
        _personasEnabledFlow.value = enabled
        _memoryAndPersonasEnabledFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(
            memoryEnabled = enabled,
            personasEnabled = enabled,
            memoryAndPersonasEnabled = enabled
        )
        if (context == null) return
        val appContext = context.applicationContext ?: context
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MEMORY_ENABLED, enabled)
                .putBoolean(KEY_PERSONAS_ENABLED, enabled)
                .putBoolean(KEY_MEMORY_AND_PERSONAS_ENABLED, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_MEMORY_ENABLED] = enabled
                    prefs[DS_PERSONAS_ENABLED] = enabled
                    prefs[DS_MEMORY_AND_PERSONAS_ENABLED] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setSmartInputToolsEnabled(context: Context? = null, enabled: Boolean) {
        _smartInputToolsEnabledFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(smartInputToolsEnabled = enabled)
        if (context == null) return
        val appContext = context.applicationContext ?: context
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SMART_INPUT_TOOLS_ENABLED, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_SMART_INPUT_TOOLS_ENABLED] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setStudyToolsEnabled(context: Context? = null, enabled: Boolean) {
        _studyToolsEnabledFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(studyToolsEnabled = enabled)
        if (context == null) return
        val appContext = context.applicationContext ?: context
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_STUDY_TOOLS_ENABLED, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_STUDY_TOOLS_ENABLED] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setCustomToolsEnabled(context: Context? = null, enabled: Boolean) {
        _customToolsEnabledFlow.value = enabled
        _stateFlow.value = _stateFlow.value.copy(customToolsEnabled = enabled)
        if (context == null) return
        val appContext = context.applicationContext ?: context
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CUSTOM_TOOLS_ENABLED, enabled)
                .commit()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_CUSTOM_TOOLS_ENABLED] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun isMessageBookmarked(messageId: String): Boolean {
        return _bookmarksFlow.value.any { it.messageId == messageId }
    }

    fun toggleBookmark(context: Context, item: SavedBookmarkItem): Boolean {
        val appContext = context.applicationContext ?: context
        val current = _bookmarksFlow.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.messageId == item.messageId }
        val nowBookmarked = if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            false
        } else {
            current.add(0, item)
            true
        }
        _bookmarksFlow.value = current
        persistBookmarks(appContext, current)
        return nowBookmarked
    }

    fun removeBookmark(context: Context, messageId: String) {
        val appContext = context.applicationContext ?: context
        val updated = _bookmarksFlow.value.filterNot { it.messageId == messageId }
        _bookmarksFlow.value = updated
        persistBookmarks(appContext, updated)
    }

    private fun persistBookmarks(context: Context, list: List<SavedBookmarkItem>) {
        try {
            val arr = org.json.JSONArray()
            list.take(100).forEach { b ->
                val obj = org.json.JSONObject().apply {
                    put("messageId", b.messageId)
                    put("sessionId", b.sessionId)
                    put("sessionTitle", b.sessionTitle)
                    put("text", b.text)
                    put("createdAt", b.createdAt)
                }
                arr.put(obj)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SAVED_BOOKMARKS_JSON, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun parseBookmarksJson(raw: String): List<SavedBookmarkItem> {
        return try {
            val arr = org.json.JSONArray(raw)
            val out = mutableListOf<SavedBookmarkItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val msgId = obj.optString("messageId")
                val text = obj.optString("text")
                if (msgId.isNotBlank() && text.isNotBlank()) {
                    out.add(
                        SavedBookmarkItem(
                            messageId = msgId,
                            sessionId = obj.optString("sessionId"),
                            sessionTitle = obj.optString("sessionTitle", "Saved Chat"),
                            text = text,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun isSystemBatterySaver(context: Context): Boolean {
        return try {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }
    }

    fun isLowRamDevice(context: Context): Boolean {
        return try {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.isLowRamDevice == true
        } catch (_: Exception) {
            false
        }
    }

    fun isSystemReduceMotion(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.applicationContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }

    fun setChatOutputV1Enabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(chatOutputV1Enabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CHAT_OUTPUT_V1, enabled)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_CHAT_OUTPUT_V1] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setBlocksV11Enabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(blocksV11Enabled = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_BLOCKS_V11, enabled)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_BLOCKS_V11] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun setAutoOpenUiPreviews(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        _stateFlow.value = _stateFlow.value.copy(autoOpenUiPreviews = enabled)
        try {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_OPEN_UI_PREVIEWS, enabled)
                .apply()
        } catch (_: Exception) {
        }
        ioScope.launch {
            try {
                appContext.uiPrefsDataStore.edit { prefs ->
                    prefs[DS_AUTO_OPEN_UI_PREVIEWS] = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    fun shouldReduceMotionOrBatterySaver(context: Context): Boolean {
        return _reduceMotionFlow.value ||
            _batteryFriendlyModeFlow.value ||
            isSystemReduceMotion(context) ||
            isSystemBatterySaver(context)
    }
}

/**
 * Step 7 Touch & State: Every tappable uses press-scale 0.96–0.97 spring plus a light haptic.
 * Overshoot only on Full and Ultra; Lite = shorter duration, no overshoot; Off = instant.
 */
fun Modifier.glassPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit
): Modifier = composed {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val tier = com.example.ui.screens.customize.rememberActiveCustomizeMotionTier()
    val categorySwitches by com.example.ui.screens.customize.CustomizeMotionManager.categorySwitches.collectAsState()
    val allowPressScale = enabled && tier != com.example.ui.screens.customize.ResolvedMotionTier.OFF && categorySwitches.touchAndHaptics
    var isPressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed && allowPressScale) pressedScale.coerceIn(0.95f, 0.98f) else 1f,
        animationSpec = com.example.ui.screens.customize.CustomizeMotionSpec.snappySpring(
            if (allowPressScale) tier else com.example.ui.screens.customize.ResolvedMotionTier.OFF
        ),
        label = "glassPressScale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled, onClick, categorySwitches.touchAndHaptics) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                isPressed = true
                val up = waitForUpOrCancellation()
                isPressed = false
                if (up != null) {
                    if (categorySwitches.touchAndHaptics) {
                        SparkHaptics.contextClick(view, context)
                    }
                    onClick()
                }
            }
        }
}

