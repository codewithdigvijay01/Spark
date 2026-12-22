package com.example.data.schedule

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
import com.example.MainActivity
import com.example.R

enum class ScheduleNotificationCategory(
    val channelId: String,
    val channelName: String,
    val description: String,
    val importance: Int
) {
    UPCOMING_TASK(
        channelId = "spark_schedule_upcoming",
        channelName = "Upcoming Scheduled Tasks",
        description = "Reminders shortly before a scheduled task runs.",
        importance = NotificationManager.IMPORTANCE_DEFAULT
    ),
    TASK_STARTED(
        channelId = "spark_schedule_started",
        channelName = "Task Execution Progress",
        description = "Status updates when an autonomous task starts running.",
        importance = NotificationManager.IMPORTANCE_LOW
    ),
    TASK_COMPLETED(
        channelId = "spark_schedule_completed",
        channelName = "Completed Tasks & Reports",
        description = "Notifications when scheduled tasks and reports are ready.",
        importance = NotificationManager.IMPORTANCE_HIGH
    ),
    TASK_FAILED(
        channelId = "spark_schedule_failed",
        channelName = "Failed Task Alerts",
        description = "Alerts when a scheduled task encounters an error and needs retry.",
        importance = NotificationManager.IMPORTANCE_HIGH
    ),
    PERMISSION_REQUIRED(
        channelId = "spark_schedule_permission",
        channelName = "Task Permission Requests",
        description = "Alerts when a task requires device permission to continue.",
        importance = NotificationManager.IMPORTANCE_HIGH
    ),
    CONNECTION_EXPIRED(
        channelId = "spark_schedule_connection",
        channelName = "Integration Connection Status",
        description = "Alerts when a connected service session expires and needs reconnection.",
        importance = NotificationManager.IMPORTANCE_DEFAULT
    ),
    APPROVAL_REQUIRED(
        channelId = "spark_schedule_approval",
        channelName = "External Action Approval",
        description = "Confirmation requests before sending external messages or emails.",
        importance = NotificationManager.IMPORTANCE_HIGH
    ),
    FAMILY_SUPERVISION(
        channelId = "spark_family_supervision",
        channelName = "Family & Parental Controls",
        description = "Family link invitations, parental restriction updates, and quiet hours alerts.",
        importance = NotificationManager.IMPORTANCE_HIGH
    )
}

object ScheduleNotificationHelper {

    const val EXTRA_OPEN_SCHEDULE_TASK_ID = "extra_open_schedule_task_id"
    const val EXTRA_RETRY_SCHEDULE_TASK_ID = "extra_retry_schedule_task_id"
    const val EXTRA_OPEN_PARENTAL_CONTROLS = "extra_open_parental_controls"
    const val ACTION_RETRY_TASK = "com.example.schedule.ACTION_RETRY_TASK"
    const val ACTION_DISMISS_NOTIFICATION = "com.example.schedule.ACTION_DISMISS_NOTIFICATION"

    fun ensureChannelsCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ScheduleNotificationCategory.entries.forEach { cat ->
            val channel = NotificationChannel(cat.channelId, cat.channelName, cat.importance).apply {
                description = cat.description
            }
            nm.createNotificationChannel(channel)
        }
    }

    /**
     * Posts a verified task completion notification with [View Result] and [Dismiss] actions.
     * Never called for unverified actions.
     */
    fun notifyTaskCompleted(
        context: Context,
        task: ScheduledTaskItem,
        resultHeadline: String
    ): Boolean {
        if (!task.notificationPreferences.notifyCompleted) return false
        val body = "\"${resultHeadline.ifBlank { "${task.title} is ready." }}\""
        val posted = com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.SPARK_AGENT,
            eventKey = "${task.taskId}_completed",
            title = "Your scheduled task has completed.",
            body = body,
            deepLinkUri = "spark://schedule/task?id=${Uri.encode(task.taskId)}",
            extraActionLabel = "View Result"
        )
        if (posted) {
            ScheduleSoundEngine.playTaskNotificationSound(context, task.notificationPreferences)
        }
        return posted
    }

    /**
     * Posts a task failure notification with [View Details] and [Retry] actions.
     */
    fun notifyTaskFailed(
        context: Context,
        task: ScheduledTaskItem,
        reason: String
    ): Boolean {
        if (!task.notificationPreferences.notifyFailed) return false
        val body = reason.ifBlank { "${task.title} encountered an issue." }
        val posted = com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.SPARK_AGENT,
            eventKey = "${task.taskId}_failed",
            title = "Your scheduled task could not be completed.",
            body = body,
            deepLinkUri = "spark://schedule/task?id=${Uri.encode(task.taskId)}",
            extraActionLabel = "View Details"
        )
        if (posted) {
            ScheduleSoundEngine.playTaskNotificationSound(context, task.notificationPreferences)
        }
        return posted
    }

    fun notifyUpcomingTask(
        context: Context,
        task: ScheduledTaskItem
    ): Boolean {
        if (!task.notificationPreferences.notifyUpcoming) return false
        val posted = com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.SCHEDULES,
            eventKey = "${task.taskId}_upcoming",
            title = "Upcoming scheduled task",
            body = "\"${task.title}\" is scheduled for ${task.formattedLocalTime()}.",
            deepLinkUri = "spark://schedule/task?id=${Uri.encode(task.taskId)}",
            extraActionLabel = "View Details"
        )
        if (posted) {
            ScheduleSoundEngine.playTaskNotificationSound(context, task.notificationPreferences)
        }
        return posted
    }

    fun notifyTaskStarted(
        context: Context,
        task: ScheduledTaskItem
    ): Boolean {
        if (!task.notificationPreferences.notifyStarted) return false
        return com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.SCHEDULES,
            eventKey = "${task.taskId}_started",
            title = "Spark AI is running your task",
            body = "\"${task.title}\" execution has started.",
            deepLinkUri = "spark://schedule/task?id=${Uri.encode(task.taskId)}",
            extraActionLabel = "View Progress"
        )
    }

    fun notifyPermissionOrApprovalRequired(
        context: Context,
        task: ScheduledTaskItem,
        isApproval: Boolean,
        explanation: String
    ): Boolean {
        if (!task.notificationPreferences.notifyPermissionOrApproval) return false
        val title = if (isApproval) {
            "Approval required for scheduled task"
        } else {
            "Permission required for scheduled task"
        }
        return com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.SPARK_AGENT,
            eventKey = "${task.taskId}_${if (isApproval) "approval" else "permission"}",
            title = title,
            body = explanation.ifBlank { "\"${task.title}\" requires your confirmation to proceed." },
            deepLinkUri = "spark://schedule/task?id=${Uri.encode(task.taskId)}",
            extraActionLabel = if (isApproval) "Review & Approve" else "Grant Permission"
        )
    }

    fun notifyConnectionExpired(
        context: Context,
        task: ScheduledTaskItem,
        serviceName: String
    ): Boolean {
        return com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.SPARK_AGENT,
            eventKey = "${task.taskId}_expired",
            title = "$serviceName connection expired",
            body = "Reconnect $serviceName in Integrations to run \"${task.title}\".",
            deepLinkUri = "spark://schedule/task?id=${Uri.encode(task.taskId)}",
            extraActionLabel = "Reconnect"
        )
    }

    /**
     * Posts a high-priority notification when a Google plugin needs interactive re-consent
     * during background execution (`7-day Testing expiry` or `401/403` from Play Services),
     * deep-linking directly to the plugin detail screen (`spark://plugins/reconnect`).
     */
    fun notifyTapToReconnectGooglePlugin(
        context: Context,
        pluginId: String,
        serviceName: String,
        taskId: String? = null
    ): Boolean {
        val deepLinkUri = Uri.Builder()
            .scheme("spark")
            .authority("plugins")
            .appendPath("reconnect")
            .appendQueryParameter("pluginId", pluginId)
            .apply {
                if (!taskId.isNullOrBlank()) {
                    appendQueryParameter("taskId", taskId)
                }
            }
            .build()
            .toString()

        return com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.SPARK_AGENT,
            eventKey = "${taskId ?: pluginId}_google_reconnect_$pluginId",
            title = "Tap to reconnect $serviceName",
            body = "Your $serviceName authorization expired or needs permission to continue.",
            deepLinkUri = deepLinkUri,
            extraActionLabel = "Reconnect $serviceName"
        )
    }

    /**
     * Posts a Family & Parental Controls notification that deep-links directly to
     * Parental Controls (`spark://family/controls`).
     */
    fun notifyFamilyEvent(
        context: Context,
        eventKey: String,
        title: String,
        body: String,
        actionLabel: String = "Open Parental Controls"
    ): Boolean {
        return com.example.data.notifications.SparkNotificationCenter.dispatch(
            context = context,
            category = com.example.data.notifications.SparkNotificationCategory.USAGE,
            eventKey = eventKey,
            title = title,
            body = body,
            deepLinkUri = "spark://family/controls",
            extraActionLabel = actionLabel
        )
    }

    private fun postNotification(
        context: Context,
        category: ScheduleNotificationCategory,
        notificationId: Int,
        title: String,
        body: String,
        taskId: String,
        primaryActionLabel: String,
        includeRetryAction: Boolean
    ): Boolean {
        if (!SchedulePermissionManager.isNotificationPermissionGranted(context)) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return try {
            ensureChannelsCreated(context)

            val viewIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("spark://schedule/task?id=$taskId")
                putExtra(EXTRA_OPEN_SCHEDULE_TASK_ID, taskId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val viewPendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val dismissIntent = Intent(context, ScheduledTaskAlarmReceiver::class.java).apply {
                action = ACTION_DISMISS_NOTIFICATION
                putExtra("extra_notification_id", notificationId)
            }
            val dismissPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 10000,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, category.channelId)
                .setSmallIcon(R.drawable.ic_widget_sparkle)
                .setSubText("SPARK AI")
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(viewPendingIntent)
                .addAction(0, primaryActionLabel, viewPendingIntent)

            if (includeRetryAction) {
                val retryIntent = Intent(context, ScheduledTaskAlarmReceiver::class.java).apply {
                    action = ACTION_RETRY_TASK
                    putExtra(EXTRA_RETRY_SCHEDULE_TASK_ID, taskId)
                    putExtra("extra_notification_id", notificationId)
                }
                val retryPendingIntent = PendingIntent.getBroadcast(
                    context,
                    notificationId + 20000,
                    retryIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "Retry", retryPendingIntent)
            } else {
                builder.addAction(0, "Dismiss", dismissPendingIntent)
            }

            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun notificationIdFor(taskId: String, tag: String): Int {
        return ((taskId.hashCode() * 31) + tag.hashCode()) and 0x0FFFFFFF
    }
}
