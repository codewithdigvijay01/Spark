package com.example.data.account

import android.content.Context
import android.content.SharedPreferences
import com.example.data.imagegen.ImageGalleryRepository
import com.example.data.local.SparkDatabase
import com.example.data.schedule.ScheduleQuotaUsage
import com.example.data.schedule.ScheduleRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Snapshot of today's real usage metrics (resets at local midnight).
 * No invented limits: [enforcedTaskQuota] is populated ONLY from real [ScheduleRepository] enforcement.
 */
data class AccountDailyUsageSnapshot(
    val messagesToday: Int = 0,
    val imagesGeneratedToday: Int = 0,
    val voiceActiveSecondsToday: Long = 0L,
    val pluginActionsToday: Int = 0,
    val resetsLabel: String = "Resets at midnight",
    val enforcedTaskQuota: ScheduleQuotaUsage? = null
) {
    val voiceMinutesToday: Int
        get() = (voiceActiveSecondsToday / 60L).toInt()

    val voiceDisplayValue: String
        get() = when {
            voiceActiveSecondsToday <= 0L -> "0 min"
            voiceActiveSecondsToday < 60L -> "< 1 min"
            else -> "$voiceMinutesToday min"
        }
}

/**
 * Tracks real per-day usage counters (resetting cleanly at local midnight) and combines them
 * with real Room / gallery records so Usage & limits never displays fake metrics or invented caps.
 */
object AccountUsageRepository {
    private const val PREFS_NAME = "spark_account_daily_usage_v1"
    private const val KEY_DAY_EPOCH_PREFIX = "day_epoch_"
    private const val KEY_MESSAGES_PREFIX = "msg_count_"
    private const val KEY_IMAGES_PREFIX = "img_count_"
    private const val KEY_VOICE_MS_PREFIX = "voice_ms_"
    private const val KEY_PLUGIN_ACTIONS_PREFIX = "plugin_count_"

    private val _snapshot = MutableStateFlow(AccountDailyUsageSnapshot())
    val snapshot: StateFlow<AccountDailyUsageSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var voiceSessionStartMs: Long = 0L

    @Volatile
    private var ttsPlaybackStartMs: Long = 0L

    private fun resolveOwnerKey(overrideUid: String? = null): String {
        if (!overrideUid.isNullOrBlank()) return overrideUid
        return try {
            val u = Firebase.auth.currentUser
            if (u != null && !u.isAnonymous && u.uid.isNotBlank()) {
                u.uid
            } else {
                ScheduleRepository.GUEST_OWNER_ID
            }
        } catch (_: Exception) {
            ScheduleRepository.GUEST_OWNER_ID
        }
    }

    private fun resolveRoomChatUid(ownerKey: String): String {
        return if (ownerKey == ScheduleRepository.GUEST_OWNER_ID) "local_user" else ownerKey
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun startOfTodayMillis(zoneId: ZoneId = ZoneId.systemDefault()): Long {
        return LocalDate.now(zoneId).atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    fun todayEpochDay(zoneId: ZoneId = ZoneId.systemDefault()): Long {
        return LocalDate.now(zoneId).toEpochDay()
    }

    @Synchronized
    private fun ensureCurrentDay(
        context: Context,
        ownerKey: String,
        todayDay: Long = todayEpochDay()
    ): SharedPreferences {
        val p = prefs(context)
        val savedDay = p.getLong("$KEY_DAY_EPOCH_PREFIX$ownerKey", -1L)
        if (savedDay != todayDay) {
            p.edit()
                .putLong("$KEY_DAY_EPOCH_PREFIX$ownerKey", todayDay)
                .putInt("$KEY_MESSAGES_PREFIX$ownerKey", 0)
                .putInt("$KEY_IMAGES_PREFIX$ownerKey", 0)
                .putLong("$KEY_VOICE_MS_PREFIX$ownerKey", 0L)
                .putInt("$KEY_PLUGIN_ACTIONS_PREFIX$ownerKey", 0)
                .apply()
        }
        return p
    }

    @Synchronized
    fun recordUserMessageSent(
        context: Context,
        overrideUid: String? = null,
        todayDay: Long = todayEpochDay()
    ) {
        val ownerKey = resolveOwnerKey(overrideUid)
        val p = ensureCurrentDay(context, ownerKey, todayDay)
        val next = p.getInt("$KEY_MESSAGES_PREFIX$ownerKey", 0) + 1
        p.edit().putInt("$KEY_MESSAGES_PREFIX$ownerKey", next).apply()
        _snapshot.value = _snapshot.value.copy(
            messagesToday = maxOf(_snapshot.value.messagesToday, next)
        )
    }

    @Synchronized
    fun recordImageGenerated(
        context: Context,
        overrideUid: String? = null,
        todayDay: Long = todayEpochDay()
    ) {
        val ownerKey = resolveOwnerKey(overrideUid)
        val p = ensureCurrentDay(context, ownerKey, todayDay)
        val next = p.getInt("$KEY_IMAGES_PREFIX$ownerKey", 0) + 1
        p.edit().putInt("$KEY_IMAGES_PREFIX$ownerKey", next).apply()
        _snapshot.value = _snapshot.value.copy(
            imagesGeneratedToday = maxOf(_snapshot.value.imagesGeneratedToday, next)
        )
    }

    @Synchronized
    fun recordPluginAction(
        context: Context,
        overrideUid: String? = null,
        todayDay: Long = todayEpochDay()
    ) {
        val ownerKey = resolveOwnerKey(overrideUid)
        val p = ensureCurrentDay(context, ownerKey, todayDay)
        val next = p.getInt("$KEY_PLUGIN_ACTIONS_PREFIX$ownerKey", 0) + 1
        p.edit().putInt("$KEY_PLUGIN_ACTIONS_PREFIX$ownerKey", next).apply()
        _snapshot.value = _snapshot.value.copy(
            pluginActionsToday = maxOf(_snapshot.value.pluginActionsToday, next)
        )
    }

    @Synchronized
    fun markVoiceSessionStarted(nowMs: Long = System.currentTimeMillis()) {
        if (voiceSessionStartMs == 0L) {
            voiceSessionStartMs = nowMs
        }
    }

    @Synchronized
    fun markVoiceSessionEnded(context: Context?, nowMs: Long = System.currentTimeMillis()) {
        val started = voiceSessionStartMs
        voiceSessionStartMs = 0L
        if (started > 0L && context != null) {
            recordVoiceElapsedMs(context, (nowMs - started).coerceAtLeast(0L))
        }
    }

    @Synchronized
    fun markTtsPlaybackStarted(nowMs: Long = System.currentTimeMillis()) {
        if (ttsPlaybackStartMs == 0L) {
            ttsPlaybackStartMs = nowMs
        }
    }

    @Synchronized
    fun markTtsPlaybackEnded(context: Context?, nowMs: Long = System.currentTimeMillis()) {
        val started = ttsPlaybackStartMs
        ttsPlaybackStartMs = 0L
        if (started > 0L && context != null) {
            recordVoiceElapsedMs(context, (nowMs - started).coerceAtLeast(0L))
        }
    }

    @Synchronized
    fun recordVoiceElapsedMs(
        context: Context,
        elapsedMs: Long,
        overrideUid: String? = null,
        todayDay: Long = todayEpochDay()
    ) {
        if (elapsedMs <= 0L) return
        // Cap single delta to 6 hours as a clock-jump safeguard
        val boundedMs = elapsedMs.coerceAtMost(6L * 60L * 60L * 1000L)
        val ownerKey = resolveOwnerKey(overrideUid)
        val p = ensureCurrentDay(context, ownerKey, todayDay)
        val nextMs = p.getLong("$KEY_VOICE_MS_PREFIX$ownerKey", 0L) + boundedMs
        p.edit().putLong("$KEY_VOICE_MS_PREFIX$ownerKey", nextMs).apply()
        _snapshot.value = _snapshot.value.copy(
            voiceActiveSecondsToday = nextMs / 1000L
        )
    }

    /**
     * Reads combined real usage data from Room, gallery, daily trackers, and enforced task quotas.
     */
    suspend fun refreshSnapshot(
        context: Context,
        overrideUid: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AccountDailyUsageSnapshot = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val ownerKey = resolveOwnerKey(overrideUid)
        val roomChatUid = resolveRoomChatUid(ownerKey)
        val todayStart = startOfTodayMillis(zoneId)
        val todayDay = todayEpochDay(zoneId)
        val p = ensureCurrentDay(appContext, ownerKey, todayDay)

        val prefMessages = p.getInt("$KEY_MESSAGES_PREFIX$ownerKey", 0)
        val prefImages = p.getInt("$KEY_IMAGES_PREFIX$ownerKey", 0)
        val prefVoiceMs = p.getLong("$KEY_VOICE_MS_PREFIX$ownerKey", 0L)
        val prefPluginActions = p.getInt("$KEY_PLUGIN_ACTIONS_PREFIX$ownerKey", 0)

        // Add any currently in-flight voice/TTS active time so opened Usage screen stays live
        val nowMs = System.currentTimeMillis()
        val liveVoiceExtraMs = (if (voiceSessionStartMs > 0L) (nowMs - voiceSessionStartMs).coerceAtLeast(0L) else 0L) +
            (if (ttsPlaybackStartMs > 0L) (nowMs - ttsPlaybackStartMs).coerceAtLeast(0L) else 0L)

        val db = SparkDatabase.getInstance(appContext)
        val roomMessagesToday = runCatching {
            db.chatDao().getUserMessageCountSince(roomChatUid, todayStart)
        }.getOrDefault(0)

        val galleryImagesToday = runCatching {
            ImageGalleryRepository(appContext).gallery.value.count { it.createdAt >= todayStart }
        }.getOrDefault(0)

        val roomPluginActionsToday = runCatching {
            db.pluginDao().getPluginExecutionCountSince(ownerKey, todayStart)
        }.getOrDefault(0)

        val enforcedQuota = runCatching {
            ScheduleRepository(appContext).getQuotaUsage(ownerKey)
        }.getOrNull()

        val result = AccountDailyUsageSnapshot(
            messagesToday = maxOf(roomMessagesToday, prefMessages),
            imagesGeneratedToday = maxOf(galleryImagesToday, prefImages),
            voiceActiveSecondsToday = (prefVoiceMs + liveVoiceExtraMs) / 1000L,
            pluginActionsToday = maxOf(roomPluginActionsToday, prefPluginActions),
            resetsLabel = "Resets at midnight",
            enforcedTaskQuota = enforcedQuota
        )
        _snapshot.value = result
        result
    }
}
