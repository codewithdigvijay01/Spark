package com.example.data.notifications

import android.app.NotificationManager
import com.google.firebase.firestore.FieldValue
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

/**
 * Delivery mode chosen per notification category in the anchored glass popup.
 */
enum class NotificationDeliveryMode(
    val wireId: String,
    val label: String
) {
    PUSH_AND_IN_APP("push_and_in_app", "Push + in-app"),
    IN_APP_ONLY("in_app_only", "In-app only"),
    OFF("off", "Off");

    val allowsPush: Boolean
        get() = this == PUSH_AND_IN_APP

    val allowsInApp: Boolean
        get() = this == PUSH_AND_IN_APP || this == IN_APP_ONLY

    companion object {
        fun fromWireId(raw: String?): NotificationDeliveryMode {
            return entries.firstOrNull { it.wireId.equals(raw?.trim(), ignoreCase = true) }
                ?: PUSH_AND_IN_APP
        }
    }
}

/**
 * Real notification categories wired to genuine Spark AI features.
 * Each category corresponds 1:1 to an Android NotificationChannel so OS settings stay in sync.
 * No unused or fictional categories (no Group chats, Codex, Library, Health, or Marketing).
 */
enum class SparkNotificationCategory(
    val firestoreField: String,
    val channelId: String,
    val title: String,
    val subtitle: String,
    val channelDescription: String,
    val defaultImportance: Int,
    val defaultMode: NotificationDeliveryMode
) {
    SCHEDULES(
        firestoreField = "schedules",
        channelId = "spark_notif_schedules",
        title = "Schedules",
        subtitle = "Schedule reminders",
        channelDescription = "Reminders and updates for your scheduled tasks.",
        defaultImportance = NotificationManager.IMPORTANCE_HIGH,
        defaultMode = NotificationDeliveryMode.PUSH_AND_IN_APP
    ),
    SPARK_AGENT(
        firestoreField = "sparkAgent",
        channelId = "spark_notif_agent",
        title = "Spark Agent",
        subtitle = "Task finished or needs approval",
        channelDescription = "Alerts when Spark Agent finishes a task, fails, or requires your approval.",
        defaultImportance = NotificationManager.IMPORTANCE_HIGH,
        defaultMode = NotificationDeliveryMode.PUSH_AND_IN_APP
    ),
    RESPONSES(
        firestoreField = "responses",
        channelId = "spark_notif_responses",
        title = "Responses",
        subtitle = "Long replies finished in background",
        channelDescription = "Notifies you when a long AI response finishes while Spark is in the background.",
        defaultImportance = NotificationManager.IMPORTANCE_DEFAULT,
        defaultMode = NotificationDeliveryMode.PUSH_AND_IN_APP
    ),
    TASKS(
        firestoreField = "tasks",
        channelId = "spark_notif_tasks",
        title = "Tasks",
        subtitle = "Timers, alarms and Modes",
        channelDescription = "Updates for device timers, alarms, and Spark Modes.",
        defaultImportance = NotificationManager.IMPORTANCE_DEFAULT,
        defaultMode = NotificationDeliveryMode.PUSH_AND_IN_APP
    ),
    PERSONALIZED_TIPS(
        firestoreField = "personalizedTips",
        channelId = "spark_notif_tips",
        title = "Personalized tips",
        subtitle = "One daily AI tip at your chosen time",
        channelDescription = "One short daily AI-written tip grounded in your Spark Memory (skipped when memory is off).",
        defaultImportance = NotificationManager.IMPORTANCE_DEFAULT,
        defaultMode = NotificationDeliveryMode.PUSH_AND_IN_APP
    ),
    USAGE(
        firestoreField = "usage",
        channelId = "spark_notif_usage",
        title = "Usage",
        subtitle = "Break reminders & parental time limits",
        channelDescription = "Healthy break reminders, parental time-limit warnings, and family supervision alerts.",
        defaultImportance = NotificationManager.IMPORTANCE_HIGH,
        defaultMode = NotificationDeliveryMode.PUSH_AND_IN_APP
    ),
    PROJECTS(
        firestoreField = "projects",
        channelId = "spark_notif_projects",
        title = "Projects",
        subtitle = "File indexing & workspace replies",
        channelDescription = "Updates when project files finish indexing or project workspace replies complete.",
        defaultImportance = NotificationManager.IMPORTANCE_DEFAULT,
        defaultMode = NotificationDeliveryMode.IN_APP_ONLY
    );

    companion object {
        fun fromField(field: String?): SparkNotificationCategory? {
            return entries.firstOrNull { it.firestoreField.equals(field?.trim(), ignoreCase = true) }
        }
    }
}

/**
 * Complete notification configuration persisted to Firestore `users/{uid}/settings/notifications`
 * and mirrored in per-UID SharedPreferences cache.
 */
data class NotificationSettings(
    val userId: String = "",
    val muteAll: Boolean = false,
    val quietHoursEnabled: Boolean = false,
    val quietStartMinute: Int = DEFAULT_QUIET_START_MINUTE,
    val quietEndMinute: Int = DEFAULT_QUIET_END_MINUTE,
    val dailyTipMinute: Int = DEFAULT_DAILY_TIP_MINUTE,
    val schedules: NotificationDeliveryMode = SparkNotificationCategory.SCHEDULES.defaultMode,
    val sparkAgent: NotificationDeliveryMode = SparkNotificationCategory.SPARK_AGENT.defaultMode,
    val responses: NotificationDeliveryMode = SparkNotificationCategory.RESPONSES.defaultMode,
    val tasks: NotificationDeliveryMode = SparkNotificationCategory.TASKS.defaultMode,
    val personalizedTips: NotificationDeliveryMode = SparkNotificationCategory.PERSONALIZED_TIPS.defaultMode,
    val usage: NotificationDeliveryMode = SparkNotificationCategory.USAGE.defaultMode,
    val projects: NotificationDeliveryMode = SparkNotificationCategory.PROJECTS.defaultMode
) {
    fun modeFor(category: SparkNotificationCategory): NotificationDeliveryMode = when (category) {
        SparkNotificationCategory.SCHEDULES -> schedules
        SparkNotificationCategory.SPARK_AGENT -> sparkAgent
        SparkNotificationCategory.RESPONSES -> responses
        SparkNotificationCategory.TASKS -> tasks
        SparkNotificationCategory.PERSONALIZED_TIPS -> personalizedTips
        SparkNotificationCategory.USAGE -> usage
        SparkNotificationCategory.PROJECTS -> projects
    }

    fun withCategoryMode(
        category: SparkNotificationCategory,
        mode: NotificationDeliveryMode
    ): NotificationSettings = when (category) {
        SparkNotificationCategory.SCHEDULES -> copy(schedules = mode)
        SparkNotificationCategory.SPARK_AGENT -> copy(sparkAgent = mode)
        SparkNotificationCategory.RESPONSES -> copy(responses = mode)
        SparkNotificationCategory.TASKS -> copy(tasks = mode)
        SparkNotificationCategory.PERSONALIZED_TIPS -> copy(personalizedTips = mode)
        SparkNotificationCategory.USAGE -> copy(usage = mode)
        SparkNotificationCategory.PROJECTS -> copy(projects = mode)
    }

    fun normalized(uid: String = userId): NotificationSettings = copy(
        userId = uid,
        quietStartMinute = quietStartMinute.coerceIn(0, 1439),
        quietEndMinute = quietEndMinute.coerceIn(0, 1439),
        dailyTipMinute = dailyTipMinute.coerceIn(0, 1439)
    )

    /**
     * Evaluates whether [minuteOfDay] (0..1439) falls inside the configured quiet hours window.
     * Supports both overnight windows (e.g., 22:00 -> 07:00) and same-day windows (e.g., 13:00 -> 15:00).
     */
    fun isInQuietHours(minuteOfDay: Int = currentLocalMinuteOfDay()): Boolean {
        if (!quietHoursEnabled) return false
        val current = minuteOfDay.coerceIn(0, 1439)
        val start = quietStartMinute.coerceIn(0, 1439)
        val end = quietEndMinute.coerceIn(0, 1439)
        if (start == end) return false
        return if (start < end) {
            current in start until end
        } else {
            current >= start || current < end
        }
    }

    fun quietHoursSummary(): String {
        return if (!quietHoursEnabled) {
            "Off"
        } else {
            "${formatMinuteOfDay(quietStartMinute)} – ${formatMinuteOfDay(quietEndMinute)}"
        }
    }

    fun dailyTipTimeLabel(): String = formatMinuteOfDay(dailyTipMinute)

    fun summaryForSettingsRow(): String {
        if (muteAll) return "Muted"
        val enabledCount = SparkNotificationCategory.entries.count { modeFor(it) != NotificationDeliveryMode.OFF }
        return when {
            enabledCount == 0 -> "Off"
            quietHoursEnabled -> "Quiet hours"
            else -> "On"
        }
    }

    fun toFirestoreMap(uid: String): HashMap<String, Any> {
        val clean = normalized(uid)
        return hashMapOf(
            "userId" to uid,
            "muteAll" to clean.muteAll,
            "quietHoursEnabled" to clean.quietHoursEnabled,
            "quietStartMinute" to clean.quietStartMinute,
            "quietEndMinute" to clean.quietEndMinute,
            "dailyTipMinute" to clean.dailyTipMinute,
            "schedules" to clean.schedules.wireId,
            "sparkAgent" to clean.sparkAgent.wireId,
            "responses" to clean.responses.wireId,
            "tasks" to clean.tasks.wireId,
            "personalizedTips" to clean.personalizedTips.wireId,
            "usage" to clean.usage.wireId,
            "projects" to clean.projects.wireId,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("userId", userId)
        put("muteAll", muteAll)
        put("quietHoursEnabled", quietHoursEnabled)
        put("quietStartMinute", quietStartMinute)
        put("quietEndMinute", quietEndMinute)
        put("dailyTipMinute", dailyTipMinute)
        put("schedules", schedules.wireId)
        put("sparkAgent", sparkAgent.wireId)
        put("responses", responses.wireId)
        put("tasks", tasks.wireId)
        put("personalizedTips", personalizedTips.wireId)
        put("usage", usage.wireId)
        put("projects", projects.wireId)
    }

    companion object {
        const val DEFAULT_QUIET_START_MINUTE = 22 * 60 // 10:00 PM
        const val DEFAULT_QUIET_END_MINUTE = 7 * 60    // 7:00 AM
        const val DEFAULT_DAILY_TIP_MINUTE = 9 * 60    // 9:00 AM

        fun currentLocalMinuteOfDay(): Int {
            val cal = Calendar.getInstance()
            return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        }

        fun formatMinuteOfDay(minuteOfDay: Int): String {
            val clamped = minuteOfDay.coerceIn(0, 1439)
            val h24 = clamped / 60
            val m = clamped % 60
            val suffix = if (h24 < 12) "AM" else "PM"
            val h12 = when {
                h24 == 0 -> 12
                h24 > 12 -> h24 - 12
                else -> h24
            }
            return String.format(Locale.US, "%d:%02d %s", h12, m, suffix)
        }

        fun fromJson(obj: JSONObject, uidFallback: String = ""): NotificationSettings {
            return NotificationSettings(
                userId = obj.optString("userId", uidFallback).ifBlank { uidFallback },
                muteAll = obj.optBoolean("muteAll", false),
                quietHoursEnabled = obj.optBoolean("quietHoursEnabled", false),
                quietStartMinute = obj.optInt("quietStartMinute", DEFAULT_QUIET_START_MINUTE),
                quietEndMinute = obj.optInt("quietEndMinute", DEFAULT_QUIET_END_MINUTE),
                dailyTipMinute = obj.optInt("dailyTipMinute", DEFAULT_DAILY_TIP_MINUTE),
                schedules = NotificationDeliveryMode.fromWireId(obj.optString("schedules")),
                sparkAgent = NotificationDeliveryMode.fromWireId(obj.optString("sparkAgent")),
                responses = NotificationDeliveryMode.fromWireId(obj.optString("responses")),
                tasks = NotificationDeliveryMode.fromWireId(obj.optString("tasks")),
                personalizedTips = NotificationDeliveryMode.fromWireId(obj.optString("personalizedTips")),
                usage = NotificationDeliveryMode.fromWireId(obj.optString("usage")),
                projects = NotificationDeliveryMode.fromWireId(obj.optString("projects"))
            ).normalized(uidFallback)
        }

        fun fromFirestoreMap(data: Map<String, Any?>, uid: String): NotificationSettings {
            return NotificationSettings(
                userId = uid,
                muteAll = data["muteAll"] as? Boolean ?: false,
                quietHoursEnabled = data["quietHoursEnabled"] as? Boolean ?: false,
                quietStartMinute = (data["quietStartMinute"] as? Number)?.toInt() ?: DEFAULT_QUIET_START_MINUTE,
                quietEndMinute = (data["quietEndMinute"] as? Number)?.toInt() ?: DEFAULT_QUIET_END_MINUTE,
                dailyTipMinute = (data["dailyTipMinute"] as? Number)?.toInt() ?: DEFAULT_DAILY_TIP_MINUTE,
                schedules = NotificationDeliveryMode.fromWireId(data["schedules"] as? String),
                sparkAgent = NotificationDeliveryMode.fromWireId(data["sparkAgent"] as? String),
                responses = NotificationDeliveryMode.fromWireId(data["responses"] as? String),
                tasks = NotificationDeliveryMode.fromWireId(data["tasks"] as? String),
                personalizedTips = NotificationDeliveryMode.fromWireId(data["personalizedTips"] as? String),
                usage = NotificationDeliveryMode.fromWireId(data["usage"] as? String),
                projects = NotificationDeliveryMode.fromWireId(data["projects"] as? String)
            ).normalized(uid)
        }
    }
}

/**
 * Banner model queued for the foreground iOS-style translucent glass slide-down toast.
 */
data class InAppNotificationBannerItem(
    val id: String = UUID.randomUUID().toString(),
    val category: SparkNotificationCategory,
    val title: String,
    val body: String,
    val deepLinkUri: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)
