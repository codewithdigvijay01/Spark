package com.example.util

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.screenshotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "spark_screenshot_prefs"
)

object ScreenshotAssistantPreferences {

    val SCREENSHOT_ASSISTANT_KEY = stringPreferencesKey("screenshot_assistant")
    private const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L

    suspend fun getChoice(context: Context): String? {
        return runCatching {
            val prefs = context.screenshotDataStore.data.first()
            prefs[SCREENSHOT_ASSISTANT_KEY]
        }.getOrNull()
    }

    suspend fun setAllowed(context: Context) {
        runCatching {
            context.screenshotDataStore.edit { preferences ->
                preferences[SCREENSHOT_ASSISTANT_KEY] = "allowed"
            }
        }
    }

    suspend fun setNotNow(context: Context) {
        runCatching {
            val timestamp = System.currentTimeMillis()
            context.screenshotDataStore.edit { preferences ->
                preferences[SCREENSHOT_ASSISTANT_KEY] = "not_now_$timestamp"
            }
        }
    }

    suspend fun shouldShowPermissionSheet(context: Context): Boolean {
        val choice = getChoice(context) ?: return true
        if (choice == "allowed") return false
        if (choice.startsWith("not_now_")) {
            val timestampStr = choice.removePrefix("not_now_")
            val timestamp = timestampStr.toLongOrNull() ?: return true
            val elapsed = System.currentTimeMillis() - timestamp
            return elapsed >= SEVEN_DAYS_MS
        }
        return true
    }
}
