package com.example.data.gemini

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.Calendar
import kotlinx.coroutines.flow.first

private val Context.geminiKeyDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "spark_gemini_key_manager"
)

data class GeminiApiKeySlot(
    val index: Int,
    val apiKey: String
)

class GeminiKeyManager(
    private val dataStore: DataStore<Preferences>,
    // Production uses Firebase AI Logic or the authenticated server. Only tests inject slots.
    private val keyProvider: () -> List<String> = { emptyList() },
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(context.applicationContext.geminiKeyDataStore)

    companion object {
        private val ROTATING_INDEX_KEY = intPreferencesKey("rotating_start_index")
        private fun cooldownUntilKey(index: Int) = longPreferencesKey("cooldown_until_key_$index")
        private fun invalidFlagKey(index: Int) = booleanPreferencesKey("invalid_flag_key_$index")
        private fun keyFingerprintKey(index: Int) = intPreferencesKey("fingerprint_key_$index")

        fun isConfiguredRealKey(rawKey: String): Boolean {
            val trimmed = rawKey.trim()
            if (trimmed.isEmpty()) return false
            if (trimmed.startsWith("MY_GEMINI_KEY", ignoreCase = true)) return false
            if (trimmed.equals("null", ignoreCase = true)) return false
            return true
        }
    }

    fun hasAnyConfiguredRestKey(): Boolean {
        return keyProvider().any { isConfiguredRealKey(it) }
    }

    /**
     * Returns available (non-invalid, non-cooling-down) keys starting from a rotating index
     * to spread load across GEMINI_KEY_1, GEMINI_KEY_2, GEMINI_KEY_3.
     */
    suspend fun getOrderedAvailableKeys(ignoreCooldowns: Boolean = false): List<GeminiApiKeySlot> {
        val rawKeys = keyProvider()
        if (rawKeys.isEmpty()) return emptyList()

        val now = clockMillis()
        var startIndex = 0

        dataStore.edit { prefs ->
            // Reset invalid/cooldown state if the underlying BuildConfig key changed
            rawKeys.forEachIndexed { idx, raw ->
                val fp = raw.trim().hashCode()
                val oldFp = prefs[keyFingerprintKey(idx)]
                if (oldFp != null && oldFp != fp) {
                    prefs.remove(invalidFlagKey(idx))
                    prefs.remove(cooldownUntilKey(idx))
                }
                prefs[keyFingerprintKey(idx)] = fp
            }

            val currentRot = prefs[ROTATING_INDEX_KEY] ?: 0
            startIndex = currentRot.mod(rawKeys.size)
            prefs[ROTATING_INDEX_KEY] = (startIndex + 1).mod(rawKeys.size)
        }

        val prefs = dataStore.data.first()
        val result = mutableListOf<GeminiApiKeySlot>()

        for (offset in rawKeys.indices) {
            val idx = (startIndex + offset).mod(rawKeys.size)
            val key = rawKeys[idx].trim()
            if (!isConfiguredRealKey(key)) continue

            val isInvalid = prefs[invalidFlagKey(idx)] ?: false
            if (isInvalid) continue

            val cooldownUntil = prefs[cooldownUntilKey(idx)] ?: 0L
            if (!ignoreCooldowns && cooldownUntil > now) continue

            result.add(GeminiApiKeySlot(index = idx, apiKey = key))
        }

        return result
    }

    /**
     * On HTTP 429 / RESOURCE_EXHAUSTED or 500 / 503:
     * Marks the key cooling down for 60s (per-minute limit) or until next local midnight (daily quota).
     */
    suspend fun markKeyCoolingDown(keyIndex: Int, isDailyQuota: Boolean) {
        val now = clockMillis()
        val cooldownUntil = if (isDailyQuota) {
            computeNextDayMidnightMillis(now)
        } else {
            now + GeminiConstants.PER_MINUTE_COOLDOWN_MS
        }
        dataStore.edit { prefs ->
            prefs[cooldownUntilKey(keyIndex)] = cooldownUntil
        }
    }

    /**
     * On HTTP 400 / 401 / 403:
     * Marks the key invalid and skips it on subsequent requests.
     */
    suspend fun markKeyInvalid(keyIndex: Int) {
        dataStore.edit { prefs ->
            prefs[invalidFlagKey(keyIndex)] = true
        }
    }

    private fun computeNextDayMidnightMillis(nowMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
