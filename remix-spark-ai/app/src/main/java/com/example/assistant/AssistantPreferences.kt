package com.example.assistant

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.random.Random

private val Context.sparkAssistantDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "spark_assistant_datastore"
)

object AssistantPreferences {
    private const val PREFS_NAME = "spark_assistant_prefs"
    private const val KEY_HOME_CARD_DISMISSED = "home_assistant_card_dismissed"
    private const val KEY_START_WITH_MIC = "start_with_mic_enabled"
    private const val KEY_STEP_2_POWER_BUTTON_DONE = "step_2_power_button_done"
    private const val KEY_STEP_3_SCREEN_CONTEXT_DONE = "step_3_screen_context_done"
    private const val KEY_SEEN_MIC_RATIONALE = "seen_mic_rationale"
    private const val KEY_EVERYWHERE_INTRO_SEEN = "everywhere_intro_seen"
    private const val KEY_LAST_EDGE_PALETTE_INDEX = "last_edge_palette_index"
    private const val KEY_SPEAK_ANSWERS_ENABLED = "speak_answers_enabled"

    val DS_LAST_EDGE_PALETTE_INDEX = intPreferencesKey(KEY_LAST_EDGE_PALETTE_INDEX)
    val DS_EVERYWHERE_INTRO_SEEN = booleanPreferencesKey(KEY_EVERYWHERE_INTRO_SEEN)

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // In-memory cache synced with DataStore & SharedPreferences for zero-latency launch reads
    @Volatile
    private var cachedLastPaletteIndex: Int? = null

    @Volatile
    private var cachedIntroSeen: Boolean? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Checks if Spark AI is currently the phone's default Digital Assistant.
     * Uses RoleManager.isRoleHeld(ROLE_ASSISTANT) on Android 10+ (API 29+),
     * with fallback check on Settings.Secure "assistant" / "voice_interaction_service".
     */
    fun isAssistantRoleHeld(context: Context): Boolean {
        val appContext = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val roleManager = appContext.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                    if (roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                        return true
                    }
                }
            } catch (_: Exception) {
            }
        }

        return try {
            val pkg = appContext.packageName
            val voiceService = Settings.Secure.getString(
                appContext.contentResolver,
                "voice_interaction_service"
            ).orEmpty()
            val assistantApp = Settings.Secure.getString(
                appContext.contentResolver,
                "assistant"
            ).orEmpty()
            voiceService.contains(pkg, ignoreCase = true) ||
                assistantApp.contains(pkg, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    fun isHomeCardDismissed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HOME_CARD_DISMISSED, false)

    fun setHomeCardDismissed(context: Context, dismissed: Boolean) {
        prefs(context).edit().putBoolean(KEY_HOME_CARD_DISMISSED, dismissed).apply()
    }

    fun isStartWithMicEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_START_WITH_MIC, false)

    fun setStartWithMicEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_START_WITH_MIC, enabled).apply()
    }

    fun isStep2PowerButtonDone(context: Context): Boolean =
        prefs(context).getBoolean(KEY_STEP_2_POWER_BUTTON_DONE, false)

    fun setStep2PowerButtonDone(context: Context, done: Boolean) {
        prefs(context).edit().putBoolean(KEY_STEP_2_POWER_BUTTON_DONE, done).apply()
    }

    fun isStep3ScreenContextDone(context: Context): Boolean =
        prefs(context).getBoolean(KEY_STEP_3_SCREEN_CONTEXT_DONE, false)

    fun setStep3ScreenContextDone(context: Context, done: Boolean) {
        prefs(context).edit().putBoolean(KEY_STEP_3_SCREEN_CONTEXT_DONE, done).apply()
    }

    fun hasSeenMicRationale(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SEEN_MIC_RATIONALE, false)

    fun setHasSeenMicRationale(context: Context, seen: Boolean) {
        prefs(context).edit().putBoolean(KEY_SEEN_MIC_RATIONALE, seen).apply()
    }

    /**
     * PART E: Checks whether the First-Run "Spark Everywhere" intro card has been seen.
     * Backed by Jetpack DataStore + SharedPreferences mirror.
     */
    fun isEverywhereIntroSeen(context: Context): Boolean {
        cachedIntroSeen?.let { return it }
        val seen = prefs(context).getBoolean(KEY_EVERYWHERE_INTRO_SEEN, false)
        cachedIntroSeen = seen
        return seen
    }

    fun everywhereIntroSeenFlow(context: Context): Flow<Boolean> {
        val appContext = context.applicationContext
        return appContext.sparkAssistantDataStore.data.map { preferences ->
            val dsValue = preferences[DS_EVERYWHERE_INTRO_SEEN]
            val resolved = dsValue ?: prefs(appContext).getBoolean(KEY_EVERYWHERE_INTRO_SEEN, false)
            cachedIntroSeen = resolved
            resolved
        }
    }

    fun setEverywhereIntroSeen(context: Context, seen: Boolean) {
        val appContext = context.applicationContext
        cachedIntroSeen = seen
        prefs(appContext).edit().putBoolean(KEY_EVERYWHERE_INTRO_SEEN, seen).commit()
        ioScope.launch {
            try {
                appContext.sparkAssistantDataStore.edit { preferences ->
                    preferences[DS_EVERYWHERE_INTRO_SEEN] = seen
                }
            } catch (_: Exception) {
            }
        }
    }

    suspend fun setEverywhereIntroSeenSuspend(context: Context, seen: Boolean) {
        val appContext = context.applicationContext
        cachedIntroSeen = seen
        prefs(appContext).edit().putBoolean(KEY_EVERYWHERE_INTRO_SEEN, seen).commit()
        try {
            appContext.sparkAssistantDataStore.edit { preferences ->
                preferences[DS_EVERYWHERE_INTRO_SEEN] = seen
            }
        } catch (_: Exception) {
        }
    }

    fun isSpeakAnswersEnabled(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false

    fun setSpeakAnswersEnabled(context: Context, @Suppress("UNUSED_PARAMETER") enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SPEAK_ANSWERS_ENABLED, false).apply()
    }

    /**
     * PART A: Picks a palette randomly on each launch, NEVER the same as the last one.
     * Saves the last index in Jetpack DataStore (and mirrors to SharedPreferences/memory
     * so rapid consecutive launches are guaranteed never to repeat).
     */
    @Synchronized
    fun getNextEdgePalette(context: Context, random: Random = Random.Default): SparkEdgePalette {
        val appContext = context.applicationContext
        val p = prefs(appContext)
        val lastIndex = cachedLastPaletteIndex ?: p.getInt(KEY_LAST_EDGE_PALETTE_INDEX, -1)
        val all = SparkEdgePalette.ALL
        val candidates = all.indices.filter { it != lastIndex }
        val newIndex = if (candidates.isNotEmpty()) {
            candidates[random.nextInt(candidates.size)]
        } else {
            0
        }

        cachedLastPaletteIndex = newIndex
        p.edit().putInt(KEY_LAST_EDGE_PALETTE_INDEX, newIndex).commit()
        ioScope.launch {
            try {
                appContext.sparkAssistantDataStore.edit { preferences ->
                    preferences[DS_LAST_EDGE_PALETTE_INDEX] = newIndex
                }
            } catch (_: Exception) {
            }
        }
        return all[newIndex]
    }

    /**
     * Suspend variant that reads and writes `last_edge_palette_index` directly through Jetpack DataStore.
     */
    suspend fun pickNextEdgePaletteDataStore(
        context: Context,
        random: Random = Random.Default
    ): SparkEdgePalette {
        val appContext = context.applicationContext
        val all = SparkEdgePalette.ALL
        val dsLast = try {
            appContext.sparkAssistantDataStore.data.first()[DS_LAST_EDGE_PALETTE_INDEX]
        } catch (_: Exception) {
            null
        }
        val lastIndex = dsLast ?: cachedLastPaletteIndex ?: prefs(appContext).getInt(KEY_LAST_EDGE_PALETTE_INDEX, -1)
        val candidates = all.indices.filter { it != lastIndex }
        val newIndex = if (candidates.isNotEmpty()) {
            candidates[random.nextInt(candidates.size)]
        } else {
            0
        }
        cachedLastPaletteIndex = newIndex
        prefs(appContext).edit().putInt(KEY_LAST_EDGE_PALETTE_INDEX, newIndex).commit()
        try {
            appContext.sparkAssistantDataStore.edit { preferences ->
                preferences[DS_LAST_EDGE_PALETTE_INDEX] = newIndex
            }
        } catch (_: Exception) {
        }
        return all[newIndex]
    }

    @Synchronized
    fun resetForTesting(context: Context) {
        cachedLastPaletteIndex = null
        cachedIntroSeen = null
        prefs(context).edit().clear().commit()
    }

    /**
     * Opens system Digital Assistant / Voice Input settings, falling back to
     * Default Apps settings or main Settings if the device OEM customized the action.
     */
    fun openVoiceInteractionSettings(context: Context) {
        val actions = listOf(
            Settings.ACTION_VOICE_INPUT_SETTINGS,
            Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
            Settings.ACTION_SETTINGS
        )
        for (action in actions) {
            try {
                val intent = Intent(action).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Opens system Settings for configuring power-button long-press behavior.
     */
    fun openSystemSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}

data class SparkEdgePalette(
    val name: String,
    val colors: List<androidx.compose.ui.graphics.Color>
) {
    companion object {
        val SPECTRUM = SparkEdgePalette(
            name = "Spectrum",
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFFFF4D4D),
                androidx.compose.ui.graphics.Color(0xFFFF9F43),
                androidx.compose.ui.graphics.Color(0xFFFF5EDF),
                androidx.compose.ui.graphics.Color(0xFF8F6BFF),
                androidx.compose.ui.graphics.Color(0xFF3B82F6),
                androidx.compose.ui.graphics.Color(0xFF36D1FF)
            )
        )

        val OCEAN = SparkEdgePalette(
            name = "Ocean",
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFF36D1FF),
                androidx.compose.ui.graphics.Color(0xFF00C6FF),
                androidx.compose.ui.graphics.Color(0xFF3B82F6),
                androidx.compose.ui.graphics.Color(0xFF6366F1),
                androidx.compose.ui.graphics.Color(0xFF8F6BFF)
            )
        )

        val SUNSET = SparkEdgePalette(
            name = "Sunset",
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFFFF4D4D),
                androidx.compose.ui.graphics.Color(0xFFFF7A33),
                androidx.compose.ui.graphics.Color(0xFFFF9F43),
                androidx.compose.ui.graphics.Color(0xFFFF3D77),
                androidx.compose.ui.graphics.Color(0xFFA83CFF)
            )
        )

        val AURORA = SparkEdgePalette(
            name = "Aurora",
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFF00F5A0),
                androidx.compose.ui.graphics.Color(0xFF00D9F5),
                androidx.compose.ui.graphics.Color(0xFF36D1FF),
                androidx.compose.ui.graphics.Color(0xFF3B82F6),
                androidx.compose.ui.graphics.Color(0xFF8F6BFF)
            )
        )

        val CANDY = SparkEdgePalette(
            name = "Candy",
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFFFF5EDF),
                androidx.compose.ui.graphics.Color(0xFFFF85E8),
                androidx.compose.ui.graphics.Color(0xFFB86BFF),
                androidx.compose.ui.graphics.Color(0xFF8F6BFF),
                androidx.compose.ui.graphics.Color(0xFF36D1FF)
            )
        )

        val GOLD = SparkEdgePalette(
            name = "Gold",
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFFFFE066),
                androidx.compose.ui.graphics.Color(0xFFFFD36B),
                androidx.compose.ui.graphics.Color(0xFFFF9F43),
                androidx.compose.ui.graphics.Color(0xFFFF5E62)
            )
        )

        val LIME = SparkEdgePalette(
            name = "Lime",
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFFB6F500),
                androidx.compose.ui.graphics.Color(0xFF52F262),
                androidx.compose.ui.graphics.Color(0xFF00E0A4),
                androidx.compose.ui.graphics.Color(0xFF36D1FF)
            )
        )

        val ALL = listOf(
            SPECTRUM,
            OCEAN,
            SUNSET,
            AURORA,
            CANDY,
            GOLD,
            LIME
        )
    }
}
