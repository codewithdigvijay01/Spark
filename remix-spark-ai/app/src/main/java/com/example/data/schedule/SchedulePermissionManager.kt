package com.example.data.schedule

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

enum class SchedulePermissionType(
    val id: String,
    val title: String,
    val description: String,
    val primaryActionLabel: String,
    val fallbackNote: String
) {
    POST_NOTIFICATIONS(
        id = "post_notifications",
        title = "NOTIFICATION ACCESS",
        description = "Allow Spark AI to notify you when your scheduled tasks are completed.",
        primaryActionLabel = "Allow Notifications",
        fallbackNote = "Without notifications, task results will still be saved in your Schedule history."
    ),
    EXACT_ALARM(
        id = "schedule_exact_alarm",
        title = "PRECISE REMINDER ACCESS",
        description = "Enable precise reminders so Spark AI can trigger supported time-sensitive notifications.",
        primaryActionLabel = "Open Settings",
        fallbackNote = "Without exact alarm access, Spark AI will use standard background scheduling (WorkManager)."
    ),
    RECORD_AUDIO(
        id = "record_audio",
        title = "VOICE INPUT ACCESS",
        description = "Allow microphone access to dictate scheduled tasks by voice.",
        primaryActionLabel = "Allow Microphone",
        fallbackNote = "You can continue typing your scheduled tasks at any time."
    ),
    GOOGLE_SIGN_IN(
        id = "google_account",
        title = "GOOGLE ACCOUNT REQUIRED",
        description = "Connect your Google account to continue with cloud sync and external integrations.",
        primaryActionLabel = "Connect Google",
        fallbackNote = "Local reminders and on-device tasks work in Guest Mode without signing in."
    )
}

enum class PermissionGrantStatus(val label: String) {
    GRANTED("Granted"),
    NOT_REQUESTED("Required"),
    DENIED("Not Granted"),
    REQUIRES_SETTINGS("Open Settings")
}

data class PermissionCardModel(
    val type: SchedulePermissionType,
    val status: PermissionGrantStatus,
    val isGranted: Boolean,
    val requiresSettingsRedirect: Boolean
) {
    val permissionKey: String
        get() = when (type) {
            SchedulePermissionType.POST_NOTIFICATIONS -> SchedulePermissionManager.PERM_NOTIFICATIONS
            SchedulePermissionType.EXACT_ALARM -> SchedulePermissionManager.PERM_EXACT_ALARM
            SchedulePermissionType.RECORD_AUDIO -> SchedulePermissionManager.PERM_RECORD_AUDIO
            SchedulePermissionType.GOOGLE_SIGN_IN -> SchedulePermissionManager.PERM_GOOGLE_SIGN_IN
        }
    val title: String get() = type.title
    val explanation: String get() = type.description
    val rationale: String get() = type.description
    val actionLabel: String get() = type.primaryActionLabel
    val actionButtonLabel: String get() = type.primaryActionLabel
}

typealias PermissionStatusSnapshot = PermissionCardModel

object SchedulePermissionManager {

    const val PERM_NOTIFICATIONS = "POST_NOTIFICATIONS"
    const val PERM_EXACT_ALARM = "SCHEDULE_EXACT_ALARM"
    const val PERM_RECORD_AUDIO = "RECORD_AUDIO"
    const val PERM_GOOGLE_SIGN_IN = "GOOGLE_SIGN_IN"

    /**
     * Verifies real Android OS permission status for notifications.
     * Never returns true unless the OS confirms notifications are enabled.
     */
    fun isNotificationPermissionGranted(context: Context): Boolean {
        return try {
            val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            val channelEnabled = try {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            } catch (_: Exception) {
                true
            }
            runtimeGranted && channelEnabled
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Verifies real Android OS exact alarm capability on Android 12+ (API 31+).
     */
    fun canScheduleExactAlarms(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                alarmManager?.canScheduleExactAlarms() == true
            } else {
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isMicrophonePermissionGranted(context: Context): Boolean {
        return try {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun hasMicrophonePermission(context: Context): Boolean = isMicrophonePermissionGranted(context)

    fun isGoogleSignedIn(): Boolean {
        return try {
            val user = Firebase.auth.currentUser
            user != null && !user.isAnonymous
        } catch (_: Exception) {
            false
        }
    }

    fun inspectAllSchedulePermissions(context: Context): List<PermissionCardModel> {
        return listOf(
            evaluatePermissionCard(context, SchedulePermissionType.POST_NOTIFICATIONS),
            evaluatePermissionCard(context, SchedulePermissionType.EXACT_ALARM),
            evaluatePermissionCard(context, SchedulePermissionType.RECORD_AUDIO),
            evaluatePermissionCard(context, SchedulePermissionType.GOOGLE_SIGN_IN)
        )
    }

    fun evaluatePermissionCard(
        context: Context,
        type: SchedulePermissionType,
        wasPreviouslyDenied: Boolean = false
    ): PermissionCardModel {
        return when (type) {
            SchedulePermissionType.POST_NOTIFICATIONS -> {
                val granted = isNotificationPermissionGranted(context)
                PermissionCardModel(
                    type = type,
                    status = when {
                        granted -> PermissionGrantStatus.GRANTED
                        wasPreviouslyDenied -> PermissionGrantStatus.DENIED
                        else -> PermissionGrantStatus.NOT_REQUESTED
                    },
                    isGranted = granted,
                    requiresSettingsRedirect = wasPreviouslyDenied || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                )
            }
            SchedulePermissionType.EXACT_ALARM -> {
                val granted = canScheduleExactAlarms(context)
                PermissionCardModel(
                    type = type,
                    status = if (granted) PermissionGrantStatus.GRANTED else PermissionGrantStatus.REQUIRES_SETTINGS,
                    isGranted = granted,
                    requiresSettingsRedirect = !granted
                )
            }
            SchedulePermissionType.RECORD_AUDIO -> {
                val granted = isMicrophonePermissionGranted(context)
                PermissionCardModel(
                    type = type,
                    status = when {
                        granted -> PermissionGrantStatus.GRANTED
                        wasPreviouslyDenied -> PermissionGrantStatus.DENIED
                        else -> PermissionGrantStatus.NOT_REQUESTED
                    },
                    isGranted = granted,
                    requiresSettingsRedirect = wasPreviouslyDenied
                )
            }
            SchedulePermissionType.GOOGLE_SIGN_IN -> {
                val signedIn = isGoogleSignedIn()
                PermissionCardModel(
                    type = type,
                    status = if (signedIn) PermissionGrantStatus.GRANTED else PermissionGrantStatus.NOT_REQUESTED,
                    isGranted = signedIn,
                    requiresSettingsRedirect = false
                )
            }
        }
    }

    fun buildExactAlarmSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            buildNotificationSettingsIntent(context)
        }
    }

    fun buildNotificationSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openNotificationSettingsIntent(context: Context): Intent = buildNotificationSettingsIntent(context)

    fun openExactAlarmSettingsIntent(context: Context): Intent = buildExactAlarmSettingsIntent(context)

    fun openAppDetailsSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openExactAlarmSettings(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.startActivity(buildExactAlarmSettingsIntent(context))
                return
            }
        } catch (_: Exception) {
        }
        openAppNotificationSettings(context)
    }

    fun openAppNotificationSettings(context: Context) {
        try {
            context.startActivity(buildNotificationSettingsIntent(context))
        } catch (_: Exception) {
            try {
                context.startActivity(openAppDetailsSettingsIntent(context))
            } catch (_: Exception) {
            }
        }
    }
}
