package com.example.data.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.SparkDatabase
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * WorkManager + AlarmManager + Boot Restoration coordinator for Spark AI Schedule.
 */
object ScheduleWorkAndAlarmScheduler {

    const val KEY_TASK_ID = "spark_scheduled_task_id"
    const val ACTION_EXECUTE_ALARM_TASK = "com.example.schedule.ACTION_EXECUTE_ALARM_TASK"

    fun uniqueWorkName(taskId: String): String = "spark_scheduled_task_$taskId"

    fun scheduleTask(context: Context, task: ScheduledTaskItem) {
        val appCtx = context.applicationContext
        if (task.executionStatus != TaskExecutionStatus.SCHEDULED &&
            task.executionStatus != TaskExecutionStatus.QUEUED &&
            task.executionStatus != TaskExecutionStatus.RETRYING
        ) {
            cancelScheduledTask(appCtx, task.taskId)
            return
        }

        val now = System.currentTimeMillis()
        val targetMillis = (task.nextExecutionAt.takeIf { it > 0L } ?: task.scheduledAt).coerceAtLeast(now + 1_000L)
        val delayMillis = (targetMillis - now).coerceAtLeast(1_000L)

        // 1. Enqueue persistent WorkManager OneTimeWorkRequest
        try {
            val inputData = Data.Builder()
                .putString(KEY_TASK_ID, task.taskId)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<ScheduledTaskWorker>()
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .setInputData(inputData)
                .addTag(uniqueWorkName(task.taskId))
                .build()

            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                uniqueWorkName(task.taskId),
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
        } catch (_: Exception) {
        }

        // 2. Schedule AlarmManager backup for precise local reminder / time-sensitive execution
        try {
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pendingIntent = buildAlarmPendingIntent(appCtx, task.taskId)
            if (SchedulePermissionManager.canScheduleExactAlarms(appCtx)) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    targetMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    targetMillis,
                    pendingIntent
                )
            }
        } catch (_: Exception) {
        }
    }

    fun cancelScheduledTask(context: Context, taskId: String) {
        val appCtx = context.applicationContext
        try {
            WorkManager.getInstance(appCtx).cancelUniqueWork(uniqueWorkName(taskId))
        } catch (_: Exception) {
        }
        try {
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val pendingIntent = buildAlarmPendingIntent(appCtx, taskId)
            alarmManager?.cancel(pendingIntent)
        } catch (_: Exception) {
        }
    }

    suspend fun restoreAllEligibleSchedules(context: Context) {
        val appCtx = context.applicationContext
        val dao = SparkDatabase.getInstance(appCtx).scheduleDao()
        val eligibleEntities = dao.getAllEligibleScheduledTasksOnce()
        val now = System.currentTimeMillis()
        eligibleEntities.forEach { entity ->
            val item = ScheduledTaskItem.fromEntity(entity)
            if (item.nextExecutionAt in 1..now) {
                // Overdue while device was off — execute immediately
                TaskExecutionEngine.executeTask(appCtx, item)
            } else {
                scheduleTask(appCtx, item)
            }
        }
    }

    private fun buildAlarmPendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, ScheduledTaskAlarmReceiver::class.java).apply {
            action = ACTION_EXECUTE_ALARM_TASK
            putExtra(KEY_TASK_ID, taskId)
        }
        val reqCode = (taskId.hashCode() and 0x0FFFFFFF)
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class ScheduledTaskWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(ScheduleWorkAndAlarmScheduler.KEY_TASK_ID)
            ?: return Result.failure()
        val dao = SparkDatabase.getInstance(applicationContext).scheduleDao()
        val entity = dao.getTaskById(taskId) ?: return Result.success()
        val task = ScheduledTaskItem.fromEntity(entity)
        if (task.executionStatus == TaskExecutionStatus.PAUSED ||
            task.executionStatus == TaskExecutionStatus.CANCELLED
        ) {
            return Result.success()
        }
        val outcome = TaskExecutionEngine.executeTask(applicationContext, task)
        // Sync updated task and history to Firestore if owner is signed in
        ScheduleRepository(applicationContext).syncTaskAndHistoryToCloudIfSignedIn(
            outcome.updatedTask,
            outcome.historyRecord
        )
        return Result.success()
    }
}

class ScheduledTaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val appCtx = context.applicationContext
        when (intent.action) {
            ScheduleNotificationHelper.ACTION_DISMISS_NOTIFICATION -> {
                val notifId = intent.getIntExtra("extra_notification_id", -1)
                if (notifId != -1) {
                    try {
                        NotificationManagerCompat.from(appCtx).cancel(notifId)
                    } catch (_: Exception) {
                    }
                }
            }

            ScheduleNotificationHelper.ACTION_RETRY_TASK -> {
                val notifId = intent.getIntExtra("extra_notification_id", -1)
                if (notifId != -1) {
                    try {
                        NotificationManagerCompat.from(appCtx).cancel(notifId)
                    } catch (_: Exception) {
                    }
                }
                val taskId = intent.getStringExtra(ScheduleNotificationHelper.EXTRA_RETRY_SCHEDULE_TASK_ID)
                    ?: return
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val repo = ScheduleRepository(appCtx)
                        repo.runTaskNow(taskId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ScheduleWorkAndAlarmScheduler.ACTION_EXECUTE_ALARM_TASK -> {
                val taskId = intent.getStringExtra(ScheduleWorkAndAlarmScheduler.KEY_TASK_ID)
                    ?: return
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val dao = SparkDatabase.getInstance(appCtx).scheduleDao()
                        val entity = dao.getTaskById(taskId)
                        if (entity != null) {
                            val item = ScheduledTaskItem.fromEntity(entity)
                            if (item.executionStatus == TaskExecutionStatus.SCHEDULED ||
                                item.executionStatus == TaskExecutionStatus.QUEUED ||
                                item.executionStatus == TaskExecutionStatus.RETRYING
                            ) {
                                val outcome = TaskExecutionEngine.executeTask(appCtx, item)
                                ScheduleRepository(appCtx).syncTaskAndHistoryToCloudIfSignedIn(
                                    outcome.updatedTask,
                                    outcome.historyRecord
                                )
                            }
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}

class ScheduleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val appCtx = context.applicationContext
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    ScheduleWorkAndAlarmScheduler.restoreAllEligibleSchedules(appCtx)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
