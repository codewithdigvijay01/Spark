package com.example.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import java.util.ArrayDeque
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Central notification engine for Spark AI (Step 11).
 *
 * - Maintains real Android NotificationChannels 1:1 with [SparkNotificationCategory] so OS settings stay in sync.
 * - Tracks live foreground state so events inside the app slide down an iOS-style translucent glass banner
 *   (strictly queued so banners never stack), while background events post normal system notifications.
 * - The exact same [NotificationSettings] governs both foreground banners and background push alerts.
 */
object SparkNotificationCenter {

    const val AUTO_DISMISS_MS = 4_000L

    private val _isAppInForeground = MutableStateFlow(false)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val queueLock = Any()
    private val pendingBanners = ArrayDeque<InAppNotificationBannerItem>()

    private val _activeBanner = MutableStateFlow<InAppNotificationBannerItem?>(null)
    val activeBanner: StateFlow<InAppNotificationBannerItem?> = _activeBanner.asStateFlow()

    fun setAppInForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
    }

    fun ensureAllChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        SparkNotificationCategory.entries.forEach { cat ->
            val existing = nm.getNotificationChannel(cat.channelId)
            if (existing == null) {
                val channel = NotificationChannel(cat.channelId, cat.title, cat.defaultImportance).apply {
                    description = cat.channelDescription
                }
                nm.createNotificationChannel(channel)
            } else {
                // Keep localized title/description synced without overwriting user's OS importance choice
                existing.name = cat.title
                existing.description = cat.channelDescription
                nm.createNotificationChannel(existing)
            }
        }
    }

    fun isPostNotificationsGranted(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(appCtx).areNotificationsEnabled()
    }

    fun isSystemChannelBlocked(context: Context, category: SparkNotificationCategory): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        val channel = nm.getNotificationChannel(category.channelId) ?: return false
        return channel.importance == NotificationManager.IMPORTANCE_NONE
    }

    /**
     * Dispatches a real notification event through the unified preference gate.
     *
     * @return true if either an in-app glass banner was queued or a system notification was posted.
     */
    fun dispatch(
        context: Context,
        category: SparkNotificationCategory,
        eventKey: String,
        title: String,
        body: String,
        deepLinkUri: String? = null,
        extraActionLabel: String? = null,
        forceSystemPush: Boolean = false,
        bypassMuteAndQuietForDebug: Boolean = false,
        minuteOfDayOverride: Int? = null
    ): Boolean {
        val appCtx = context.applicationContext ?: context
        val settings = NotificationPreferencesRepository.currentSettings(appCtx)
        val mode = settings.modeFor(category)

        if (!bypassMuteAndQuietForDebug) {
            if (settings.muteAll) return false
            if (mode == NotificationDeliveryMode.OFF) return false
            val nowMin = minuteOfDayOverride ?: NotificationSettings.currentLocalMinuteOfDay()
            if (settings.isInQuietHours(nowMin)) return false
        }

        val inForeground = _isAppInForeground.value && !forceSystemPush
        if (inForeground) {
            if (!mode.allowsInApp && !bypassMuteAndQuietForDebug) return false
            enqueueInAppBanner(
                InAppNotificationBannerItem(
                    category = category,
                    title = title,
                    body = body,
                    deepLinkUri = deepLinkUri
                )
            )
            return true
        }

        // Background (or explicit debug system push test)
        if (!mode.allowsPush && !bypassMuteAndQuietForDebug) return false
        if (!isPostNotificationsGranted(appCtx)) return false
        if (isSystemChannelBlocked(appCtx, category)) return false

        return postSystemNotification(
            context = appCtx,
            category = category,
            eventKey = eventKey,
            title = title,
            body = body,
            deepLinkUri = deepLinkUri,
            extraActionLabel = extraActionLabel
        )
    }

    fun enqueueInAppBanner(item: InAppNotificationBannerItem) {
        synchronized(queueLock) {
            if (_activeBanner.value == null) {
                _activeBanner.value = item
            } else {
                // Prevent unbounded queue growth while guaranteeing banners never stack
                if (pendingBanners.size >= 8) {
                    pendingBanners.removeFirst()
                }
                pendingBanners.addLast(item)
            }
        }
    }

    fun dismissActiveBanner(bannerId: String? = null) {
        synchronized(queueLock) {
            val current = _activeBanner.value
            if (bannerId != null && current != null && current.id != bannerId) {
                return
            }
            _activeBanner.value = if (pendingBanners.isNotEmpty()) {
                pendingBanners.removeFirst()
            } else {
                null
            }
        }
    }

    fun clearBannerQueue() {
        synchronized(queueLock) {
            pendingBanners.clear()
            _activeBanner.value = null
        }
    }

    /**
     * Debug-build-only test notification trigger per category (no-op in release builds).
     */
    fun sendDebugTestNotification(
        context: Context,
        category: SparkNotificationCategory,
        asSystemPush: Boolean = false
    ): Boolean {
        if (!BuildConfig.DEBUG) return false
        val (title, body, uri) = when (category) {
            SparkNotificationCategory.SCHEDULES -> Triple(
                "Upcoming schedule",
                "Daily briefing starts in 5 minutes.",
                "spark://schedule/task"
            )
            SparkNotificationCategory.SPARK_AGENT -> Triple(
                "Spark Agent finished",
                "Your background task completed and is ready to review.",
                "spark://schedule/task"
            )
            SparkNotificationCategory.RESPONSES -> Triple(
                "Response ready",
                "Your in-depth Spark reply finished while you were away.",
                "spark://chat/new"
            )
            SparkNotificationCategory.TASKS -> Triple(
                "Focus Mode timer complete",
                "Your 25-minute Study Mode session has finished.",
                "spark://modes"
            )
            SparkNotificationCategory.PERSONALIZED_TIPS -> Triple(
                "Today's Spark tip",
                "Try pinning your active study chats so you can jump back in with one tap.",
                "spark://notifications/tip?prompt=Give%20me%20a%20quick%20productivity%20tip"
            )
            SparkNotificationCategory.USAGE -> Triple(
                "Time for a quick break",
                "You've been active for 45 minutes — stretch and rest your eyes.",
                "spark://family/controls"
            )
            SparkNotificationCategory.PROJECTS -> Triple(
                "Project file ready",
                "Indexed and ready to reference in your Projects workspace.",
                "spark://projects/open"
            )
        }

        return dispatch(
            context = context,
            category = category,
            eventKey = "debug_test_${category.firestoreField}_${System.currentTimeMillis()}",
            title = title,
            body = body,
            deepLinkUri = uri,
            forceSystemPush = asSystemPush,
            bypassMuteAndQuietForDebug = true
        )
    }

    private fun postSystemNotification(
        context: Context,
        category: SparkNotificationCategory,
        eventKey: String,
        title: String,
        body: String,
        deepLinkUri: String?,
        extraActionLabel: String?
    ): Boolean {
        return try {
            ensureAllChannels(context)
            val notifId = abs("${category.channelId}:$eventKey".hashCode())
                .coerceAtLeast(2000)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                if (!deepLinkUri.isNullOrBlank()) {
                    data = Uri.parse(deepLinkUri)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val priority = if (category.defaultImportance >= NotificationManager.IMPORTANCE_HIGH) {
                NotificationCompat.PRIORITY_HIGH
            } else {
                NotificationCompat.PRIORITY_DEFAULT
            }

            val builder = NotificationCompat.Builder(context, category.channelId)
                .setSmallIcon(R.drawable.ic_widget_sparkle)
                .setSubText(category.title)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(priority)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            if (!extraActionLabel.isNullOrBlank()) {
                builder.addAction(0, extraActionLabel, pendingIntent)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) return false
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
            true
        } catch (_: SecurityException) {
            // Permission can change while the notification is being built.
            false
        } catch (_: Exception) {
            false
        }
    }
}
