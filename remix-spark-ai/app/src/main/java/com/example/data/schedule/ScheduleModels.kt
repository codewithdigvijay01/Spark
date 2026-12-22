package com.example.data.schedule

import com.example.data.local.ScheduledTaskEntity
import com.example.data.local.TaskExecutionHistoryEntity
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Execution state machine for scheduled tasks and multi-step autonomous workflows.
 */
enum class TaskExecutionStatus(val label: String, val isTerminal: Boolean) {
    DRAFT("Draft", false),
    AWAITING_CONFIRMATION("Awaiting Confirmation", false),
    SCHEDULED("Scheduled", false),
    QUEUED("Queued", false),
    RUNNING("Running", false),
    AWAITING_PERMISSION("Permission Required", false),
    AWAITING_USER_APPROVAL("Approval Required", false),
    RETRYING("Retrying", false),
    COMPLETED("Completed", true),
    FAILED("Failed", false),
    CANCELLED("Cancelled", true),
    PAUSED("Paused", false);

    companion object {
        fun fromString(raw: String?): TaskExecutionStatus {
            if (raw.isNullOrBlank()) return SCHEDULED
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: SCHEDULED
        }
    }
}

enum class ScheduleType(val displayLabel: String) {
    ONE_TIME("One-time"),
    RECURRING("Recurring"),
    CONDITIONAL("Conditional"),
    MULTI_STEP_WORKFLOW("Multi-step Workflow");

    companion object {
        fun fromString(raw: String?): ScheduleType {
            if (raw.isNullOrBlank()) return ONE_TIME
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: ONE_TIME
        }
    }
}

enum class RecurrenceFrequency(val label: String) {
    NONE("Never"),
    DAILY("Every day"),
    WEEKLY("Every week"),
    SELECTED_WEEKDAYS("Selected weekdays"),
    MONTHLY("Every month"),
    YEARLY("Every year"),
    CUSTOM_INTERVAL("Custom interval");

    companion object {
        fun fromString(raw: String?): RecurrenceFrequency {
            if (raw.isNullOrBlank()) return NONE
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: NONE
        }
    }
}

data class RecurrenceSpec(
    val frequency: RecurrenceFrequency = RecurrenceFrequency.NONE,
    val daysOfWeek: List<Int> = emptyList(), // 1 (Mon) .. 7 (Sun) per ISO-8601
    val intervalValue: Int = 1,
    val intervalUnit: String = "HOURS", // MINUTES, HOURS, DAYS
    val endDateMillis: Long = 0L
) {
    fun toSummaryLabel(): String {
        val base = when (frequency) {
            RecurrenceFrequency.NONE -> "One-time"
            RecurrenceFrequency.DAILY -> "Every day"
            RecurrenceFrequency.WEEKLY -> {
                if (daysOfWeek.size == 1) {
                    val dayName = fullDayName(daysOfWeek.first())
                    if (dayName != null) "Every $dayName" else "Every week"
                } else {
                    "Every week"
                }
            }
            RecurrenceFrequency.SELECTED_WEEKDAYS -> {
                if (daysOfWeek.isEmpty()) "Selected weekdays"
                else if (daysOfWeek.sorted() == listOf(1, 2, 3, 4, 5)) "Every weekday"
                else {
                    val names = daysOfWeek.sorted().mapNotNull { shortDayName(it) }
                    "Every ${names.joinToString(", ")}"
                }
            }
            RecurrenceFrequency.MONTHLY -> "Every month"
            RecurrenceFrequency.YEARLY -> "Every year"
            RecurrenceFrequency.CUSTOM_INTERVAL -> {
                val unitLower = intervalUnit.lowercase(Locale.US).removeSuffix("s")
                if (intervalValue <= 1) "Every $unitLower" else "Every $intervalValue ${unitLower}s"
            }
        }
        return if (endDateMillis > 0L && frequency != RecurrenceFrequency.NONE) {
            "$base · Until ${ScheduleTimeCalculator.formatShortDate(endDateMillis, null)}"
        } else {
            base
        }
    }

    fun toInlineRepeatsLabel(): String {
        val summary = toSummaryLabel()
        return if (frequency == RecurrenceFrequency.NONE) {
            "One-time schedule"
        } else if (summary.startsWith("Every ", ignoreCase = true)) {
            "Repeats ${summary.replaceFirstChar { it.lowercase(Locale.US) }}"
        } else {
            "Repeats: $summary"
        }
    }

    private fun shortDayName(day: Int): String? = when (day) {
        1 -> "Mon"
        2 -> "Tue"
        3 -> "Wed"
        4 -> "Thu"
        5 -> "Fri"
        6 -> "Sat"
        7 -> "Sun"
        else -> null
    }

    private fun fullDayName(day: Int): String? = when (day) {
        1 -> "Monday"
        2 -> "Tuesday"
        3 -> "Wednesday"
        4 -> "Thursday"
        5 -> "Friday"
        6 -> "Saturday"
        7 -> "Sunday"
        else -> null
    }

    fun toJsonString(): String {
        if (frequency == RecurrenceFrequency.NONE && endDateMillis <= 0L) return "NONE"
        val obj = JSONObject()
        obj.put("frequency", frequency.name)
        val daysArr = JSONArray()
        daysOfWeek.forEach { daysArr.put(it) }
        obj.put("daysOfWeek", daysArr)
        obj.put("intervalValue", intervalValue.coerceAtLeast(1))
        obj.put("intervalUnit", intervalUnit)
        obj.put("endDateMillis", endDateMillis)
        return obj.toString()
    }

    companion object {
        fun fromRawString(raw: String?): RecurrenceSpec {
            if (raw.isNullOrBlank() || raw.equals("NONE", ignoreCase = true)) {
                return RecurrenceSpec(RecurrenceFrequency.NONE)
            }
            if (!raw.trim().startsWith("{")) {
                return RecurrenceSpec(RecurrenceFrequency.fromString(raw))
            }
            return try {
                val obj = JSONObject(raw)
                val freq = RecurrenceFrequency.fromString(obj.optString("frequency", "NONE"))
                val daysArr = obj.optJSONArray("daysOfWeek") ?: JSONArray()
                val days = mutableListOf<Int>()
                for (i in 0 until daysArr.length()) {
                    val d = daysArr.optInt(i, -1)
                    if (d in 1..7) days.add(d)
                }
                RecurrenceSpec(
                    frequency = freq,
                    daysOfWeek = days,
                    intervalValue = obj.optInt("intervalValue", 1).coerceAtLeast(1),
                    intervalUnit = obj.optString("intervalUnit", "HOURS").ifBlank { "HOURS" },
                    endDateMillis = obj.optLong("endDateMillis", 0L)
                )
            } catch (_: Exception) {
                RecurrenceSpec(RecurrenceFrequency.NONE)
            }
        }
    }
}

enum class WorkflowExecutionMode {
    SEQUENTIAL,
    PARALLEL
}

data class WorkflowStepSpec(
    val id: String,
    val title: String,
    val toolId: String,
    val inputQuery: String = "",
    val executionMode: WorkflowExecutionMode = WorkflowExecutionMode.SEQUENTIAL,
    val status: TaskExecutionStatus = TaskExecutionStatus.SCHEDULED,
    val outputSummary: String = "",
    val errorMessage: String = "",
    val startedAt: Long = 0L,
    val completedAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("toolId", toolId)
        put("inputQuery", inputQuery)
        put("executionMode", executionMode.name)
        put("status", status.name)
        put("outputSummary", outputSummary)
        put("errorMessage", errorMessage)
        put("startedAt", startedAt)
        put("completedAt", completedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): WorkflowStepSpec {
            return WorkflowStepSpec(
                id = obj.optString("id", "step_1"),
                title = obj.optString("title", "Execute task"),
                toolId = obj.optString("toolId", "device_notification"),
                inputQuery = obj.optString("inputQuery", ""),
                executionMode = try {
                    WorkflowExecutionMode.valueOf(obj.optString("executionMode", "SEQUENTIAL"))
                } catch (_: Exception) {
                    WorkflowExecutionMode.SEQUENTIAL
                },
                status = TaskExecutionStatus.fromString(obj.optString("status", "SCHEDULED")),
                outputSummary = obj.optString("outputSummary", ""),
                errorMessage = obj.optString("errorMessage", ""),
                startedAt = obj.optLong("startedAt", 0L),
                completedAt = obj.optLong("completedAt", 0L)
            )
        }
    }
}

enum class ConditionalTriggerType(val label: String) {
    NONE("Time-based"),
    WEBSITE_CHANGE("When website changes"),
    SERVICE_EVENT("When connected service reports event"),
    MONITORED_CONDITION("When monitored condition is met")
}

data class ConditionalTriggerSpec(
    val type: ConditionalTriggerType = ConditionalTriggerType.NONE,
    val targetUrlOrService: String = "",
    val conditionExpression: String = "",
    val lastObservedHash: String = "",
    val checkIntervalMinutes: Int = 30
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type.name)
        put("targetUrlOrService", targetUrlOrService)
        put("conditionExpression", conditionExpression)
        put("lastObservedHash", lastObservedHash)
        put("checkIntervalMinutes", checkIntervalMinutes)
    }

    companion object {
        fun fromJson(obj: JSONObject?): ConditionalTriggerSpec? {
            if (obj == null) return null
            val type = try {
                ConditionalTriggerType.valueOf(obj.optString("type", "NONE"))
            } catch (_: Exception) {
                ConditionalTriggerType.NONE
            }
            if (type == ConditionalTriggerType.NONE) return null
            return ConditionalTriggerSpec(
                type = type,
                targetUrlOrService = obj.optString("targetUrlOrService", ""),
                conditionExpression = obj.optString("conditionExpression", ""),
                lastObservedHash = obj.optString("lastObservedHash", ""),
                checkIntervalMinutes = obj.optInt("checkIntervalMinutes", 30).coerceAtLeast(5)
            )
        }
    }
}

data class TaskActionPlan(
    val objective: String,
    val primaryToolId: String = "device_notification",
    val steps: List<WorkflowStepSpec> = emptyList(),
    val conditionalTrigger: ConditionalTriggerSpec? = null,
    val requiresUserApprovalBeforeSend: Boolean = false,
    val recipientLabel: String = "",
    val preparedContent: String = "",
    val requiredPermissions: List<String> = emptyList(),
    val iconKey: String = "bell"
) {
    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("objective", objective)
        obj.put("primaryToolId", primaryToolId)
        val stepsArr = JSONArray()
        steps.forEach { stepsArr.put(it.toJson()) }
        obj.put("steps", stepsArr)
        if (conditionalTrigger != null) {
            obj.put("conditionalTrigger", conditionalTrigger.toJson())
        }
        obj.put("requiresUserApprovalBeforeSend", requiresUserApprovalBeforeSend)
        obj.put("recipientLabel", recipientLabel)
        obj.put("preparedContent", preparedContent)
        val permsArr = JSONArray()
        requiredPermissions.forEach { permsArr.put(it) }
        obj.put("requiredPermissions", permsArr)
        obj.put("iconKey", iconKey)
        return obj.toString()
    }

    companion object {
        fun fromJsonString(raw: String?): TaskActionPlan {
            if (raw.isNullOrBlank()) {
                return TaskActionPlan(objective = "Scheduled reminder")
            }
            return try {
                val obj = JSONObject(raw)
                val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                val steps = mutableListOf<WorkflowStepSpec>()
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.optJSONObject(i)
                    if (s != null) steps.add(WorkflowStepSpec.fromJson(s))
                }
                val permsArr = obj.optJSONArray("requiredPermissions") ?: JSONArray()
                val perms = mutableListOf<String>()
                for (i in 0 until permsArr.length()) {
                    val p = permsArr.optString(i)
                    if (p.isNotBlank()) perms.add(p)
                }
                TaskActionPlan(
                    objective = obj.optString("objective", "Scheduled reminder"),
                    primaryToolId = obj.optString("primaryToolId", "device_notification"),
                    steps = steps,
                    conditionalTrigger = ConditionalTriggerSpec.fromJson(obj.optJSONObject("conditionalTrigger")),
                    requiresUserApprovalBeforeSend = obj.optBoolean("requiresUserApprovalBeforeSend", false),
                    recipientLabel = obj.optString("recipientLabel", ""),
                    preparedContent = obj.optString("preparedContent", ""),
                    requiredPermissions = perms,
                    iconKey = obj.optString("iconKey", "bell")
                )
            } catch (_: Exception) {
                TaskActionPlan(objective = raw)
            }
        }
    }
}

data class NotificationPreferencesSpec(
    val notifyUpcoming: Boolean = true,
    val notifyStarted: Boolean = false,
    val notifyCompleted: Boolean = true,
    val notifyFailed: Boolean = true,
    val notifyPermissionOrApproval: Boolean = true,
    val soundId: String = ScheduleSoundEngine.SOUND_DEFAULT,
    val soundEnabled: Boolean = true,
    val customAudioUri: String = "",
    val customAudioName: String = "",
    val customAudioDurationMs: Long = 0L
) {
    fun soundDisplayLabel(): String = ScheduleSoundEngine.resolveDisplayName(this)

    fun toJsonString(): String = JSONObject().apply {
        put("notifyUpcoming", notifyUpcoming)
        put("notifyStarted", notifyStarted)
        put("notifyCompleted", notifyCompleted)
        put("notifyFailed", notifyFailed)
        put("notifyPermissionOrApproval", notifyPermissionOrApproval)
        put("soundId", soundId)
        put("soundEnabled", soundEnabled)
        put("customAudioUri", customAudioUri)
        put("customAudioName", customAudioName)
        put("customAudioDurationMs", customAudioDurationMs)
    }.toString()

    companion object {
        fun fromJsonString(raw: String?): NotificationPreferencesSpec {
            if (raw.isNullOrBlank()) return NotificationPreferencesSpec()
            return try {
                val obj = JSONObject(raw)
                val soundId = obj.optString("soundId", ScheduleSoundEngine.SOUND_DEFAULT)
                    .ifBlank { ScheduleSoundEngine.SOUND_DEFAULT }
                val soundEnabled = obj.optBoolean("soundEnabled", soundId != ScheduleSoundEngine.SOUND_SILENT)
                NotificationPreferencesSpec(
                    notifyUpcoming = obj.optBoolean("notifyUpcoming", true),
                    notifyStarted = obj.optBoolean("notifyStarted", false),
                    notifyCompleted = obj.optBoolean("notifyCompleted", true),
                    notifyFailed = obj.optBoolean("notifyFailed", true),
                    notifyPermissionOrApproval = obj.optBoolean("notifyPermissionOrApproval", true),
                    soundId = soundId,
                    soundEnabled = soundEnabled,
                    customAudioUri = obj.optString("customAudioUri", ""),
                    customAudioName = obj.optString("customAudioName", ""),
                    customAudioDurationMs = obj.optLong("customAudioDurationMs", 0L)
                )
            } catch (_: Exception) {
                NotificationPreferencesSpec()
            }
        }
    }
}

data class ScheduledTaskItem(
    val taskId: String,
    val ownerId: String,
    val title: String,
    val description: String,
    val actionPlan: TaskActionPlan,
    val scheduleType: ScheduleType,
    val scheduledAt: Long,
    val timezone: String,
    val recurrence: RecurrenceSpec,
    val executionStatus: TaskExecutionStatus,
    val requiredIntegrations: List<String>,
    val approvalStatus: String = "APPROVED",
    val notificationPreferences: NotificationPreferencesSpec = NotificationPreferencesSpec(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastExecutedAt: Long = 0L,
    val nextExecutionAt: Long = scheduledAt,
    val idempotencyKey: String = generateIdempotencyKey(taskId, scheduledAt),
    val lastResultSummary: String = "",
    val lastErrorReason: String = "",
    val retryCount: Int = 0
) {
    val isActiveTabTask: Boolean
        get() = executionStatus in setOf(
            TaskExecutionStatus.SCHEDULED,
            TaskExecutionStatus.QUEUED,
            TaskExecutionStatus.RUNNING,
            TaskExecutionStatus.RETRYING,
            TaskExecutionStatus.AWAITING_PERMISSION,
            TaskExecutionStatus.AWAITING_USER_APPROVAL,
            TaskExecutionStatus.AWAITING_CONFIRMATION
        )

    val isPausedTabTask: Boolean
        get() = executionStatus == TaskExecutionStatus.PAUSED

    val isCompletedTabTask: Boolean
        get() = executionStatus in setOf(
            TaskExecutionStatus.COMPLETED,
            TaskExecutionStatus.FAILED,
            TaskExecutionStatus.CANCELLED
        ) || lastExecutedAt > 0L

    fun formattedScheduleDate(nowMillis: Long = System.currentTimeMillis()): String {
        val targetMillis = if (nextExecutionAt > 0L) nextExecutionAt else scheduledAt
        return ScheduleTimeCalculator.formatRelativeDate(targetMillis, timezone, nowMillis)
    }

    fun formattedLocalTime(): String {
        val targetMillis = if (nextExecutionAt > 0L) nextExecutionAt else scheduledAt
        return ScheduleTimeCalculator.formatLocalTime(targetMillis, timezone)
    }

    fun toEntity(syncState: String = "pending"): ScheduledTaskEntity {
        val integrationsArr = JSONArray()
        requiredIntegrations.forEach { integrationsArr.put(it) }
        return ScheduledTaskEntity(
            taskId = taskId,
            ownerId = ownerId,
            title = title,
            description = description,
            actionPlan = actionPlan.toJsonString(),
            scheduleType = scheduleType.name,
            scheduledAt = scheduledAt,
            timezone = timezone,
            recurrence = recurrence.toJsonString(),
            executionStatus = executionStatus.name,
            requiredIntegrationsJson = integrationsArr.toString(),
            approvalStatus = approvalStatus,
            notificationPreferences = notificationPreferences.toJsonString(),
            createdAt = createdAt,
            updatedAt = updatedAt,
            lastExecutedAt = lastExecutedAt,
            nextExecutionAt = nextExecutionAt,
            idempotencyKey = idempotencyKey.ifBlank { generateIdempotencyKey(taskId, nextExecutionAt) },
            lastResultSummary = lastResultSummary,
            lastErrorReason = lastErrorReason,
            retryCount = retryCount,
            syncState = syncState
        )
    }

    fun toFirestoreMap(): Map<String, Any> {
        return mapOf(
            "taskId" to taskId,
            "ownerId" to ownerId,
            "title" to title.take(200),
            "description" to description.take(2000),
            "actionPlan" to actionPlan.toJsonString().take(50000),
            "scheduleType" to scheduleType.name,
            "scheduledAt" to scheduledAt,
            "timezone" to timezone.take(80),
            "recurrence" to recurrence.toJsonString().take(1000),
            "executionStatus" to executionStatus.name,
            "requiredIntegrations" to requiredIntegrations.take(20),
            "approvalStatus" to approvalStatus.take(40),
            "notificationPreferences" to notificationPreferences.toJsonString().take(2000),
            "createdAt" to createdAt,
            "updatedAt" to updatedAt,
            "lastExecutedAt" to lastExecutedAt,
            "nextExecutionAt" to nextExecutionAt,
            "idempotencyKey" to idempotencyKey.take(128),
            "lastResultSummary" to lastResultSummary.take(10000),
            "lastErrorReason" to lastErrorReason.take(2000),
            "retryCount" to retryCount.coerceIn(0, 10)
        )
    }

    companion object {
        fun generateIdempotencyKey(taskId: String, slotEpochMillis: Long, stepId: String = "root"): String {
            val raw = "$taskId:$slotEpochMillis:$stepId"
            return try {
                val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
                "idem_" + digest.take(16).joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                "idem_${taskId}_${slotEpochMillis}_$stepId".take(120)
            }
        }

        fun fromEntity(entity: ScheduledTaskEntity): ScheduledTaskItem {
            val integrations = mutableListOf<String>()
            try {
                val arr = JSONArray(entity.requiredIntegrationsJson)
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i)
                    if (item.isNotBlank()) integrations.add(item)
                }
            } catch (_: Exception) {
            }
            return ScheduledTaskItem(
                taskId = entity.taskId,
                ownerId = entity.ownerId,
                title = entity.title,
                description = entity.description,
                actionPlan = TaskActionPlan.fromJsonString(entity.actionPlan),
                scheduleType = ScheduleType.fromString(entity.scheduleType),
                scheduledAt = entity.scheduledAt,
                timezone = entity.timezone,
                recurrence = RecurrenceSpec.fromRawString(entity.recurrence),
                executionStatus = TaskExecutionStatus.fromString(entity.executionStatus),
                requiredIntegrations = integrations,
                approvalStatus = entity.approvalStatus,
                notificationPreferences = NotificationPreferencesSpec.fromJsonString(entity.notificationPreferences),
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
                lastExecutedAt = entity.lastExecutedAt,
                nextExecutionAt = entity.nextExecutionAt,
                idempotencyKey = entity.idempotencyKey,
                lastResultSummary = entity.lastResultSummary,
                lastErrorReason = entity.lastErrorReason,
                retryCount = entity.retryCount
            )
        }
    }
}

data class ExecutionTimelineEntry(
    val timestampMillis: Long,
    val label: String,
    val detail: String = "",
    val isError: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("timestampMillis", timestampMillis)
        put("label", label)
        put("detail", detail)
        put("isError", isError)
    }

    companion object {
        fun fromJson(obj: JSONObject): ExecutionTimelineEntry {
            return ExecutionTimelineEntry(
                timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis()),
                label = obj.optString("label", "Step completed"),
                detail = obj.optString("detail", ""),
                isError = obj.optBoolean("isError", false)
            )
        }
    }
}

data class TaskExecutionHistoryItem(
    val executionId: String,
    val taskId: String,
    val ownerId: String,
    val taskTitle: String,
    val status: TaskExecutionStatus,
    val idempotencyKey: String,
    val timeline: List<ExecutionTimelineEntry>,
    val resultSummary: String = "",
    val errorMessage: String = "",
    val startedAt: Long,
    val completedAt: Long
) {
    fun toEntity(syncState: String = "pending"): TaskExecutionHistoryEntity {
        val arr = JSONArray()
        timeline.forEach { arr.put(it.toJson()) }
        return TaskExecutionHistoryEntity(
            executionId = executionId,
            taskId = taskId,
            ownerId = ownerId,
            taskTitle = taskTitle,
            status = status.name,
            idempotencyKey = idempotencyKey,
            timelineJson = arr.toString(),
            resultSummary = resultSummary,
            errorMessage = errorMessage,
            startedAt = startedAt,
            completedAt = completedAt,
            syncState = syncState
        )
    }

    fun toFirestoreMap(): Map<String, Any> {
        val arr = JSONArray()
        timeline.forEach { arr.put(it.toJson()) }
        return mapOf(
            "executionId" to executionId,
            "taskId" to taskId,
            "ownerId" to ownerId,
            "taskTitle" to taskTitle.take(200),
            "status" to status.name,
            "idempotencyKey" to idempotencyKey.take(128),
            "timelineJson" to arr.toString().take(50000),
            "resultSummary" to resultSummary.take(20000),
            "errorMessage" to errorMessage.take(2000),
            "startedAt" to startedAt,
            "completedAt" to completedAt
        )
    }

    companion object {
        fun fromEntity(entity: TaskExecutionHistoryEntity): TaskExecutionHistoryItem {
            val entries = mutableListOf<ExecutionTimelineEntry>()
            try {
                val arr = JSONArray(entity.timelineJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) entries.add(ExecutionTimelineEntry.fromJson(obj))
                }
            } catch (_: Exception) {
            }
            return TaskExecutionHistoryItem(
                executionId = entity.executionId,
                taskId = entity.taskId,
                ownerId = entity.ownerId,
                taskTitle = entity.taskTitle,
                status = TaskExecutionStatus.fromString(entity.status),
                idempotencyKey = entity.idempotencyKey,
                timeline = entries,
                resultSummary = entity.resultSummary,
                errorMessage = entity.errorMessage,
                startedAt = entity.startedAt,
                completedAt = entity.completedAt
            )
        }
    }
}

/**
 * Configurable Free-Tier and Guest Mode quota configuration.
 */
data class ScheduleQuotaConfig(
    val maxActiveTasksGuest: Int = 5,
    val maxActiveTasksSignedInFree: Int = 20,
    val maxDailyExecutionsFree: Int = 30,
    val minRecurringIntervalMinutes: Int = 15
)

data class ScheduleQuotaUsage(
    val isGuest: Boolean,
    val activeTaskCount: Int,
    val maxActiveTasks: Int,
    val todayExecutionsCount: Int,
    val maxDailyExecutions: Int
) {
    val remainingActiveTasks: Int
        get() = (maxActiveTasks - activeTaskCount).coerceAtLeast(0)

    val isActiveTaskLimitReached: Boolean
        get() = activeTaskCount >= maxActiveTasks
}

/**
 * Timezone-aware schedule calculator using IANA ZoneId and ZonedDateTime (handles DST transitions safely).
 */
object ScheduleTimeCalculator {

    private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val dateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val fullDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val fullDayFormatter = DateTimeFormatter.ofPattern("EEEE", Locale.US)

    fun resolveZoneId(timezoneId: String?): ZoneId {
        if (timezoneId.isNullOrBlank()) return ZoneId.systemDefault()
        return try {
            ZoneId.of(timezoneId)
        } catch (_: Exception) {
            ZoneId.systemDefault()
        }
    }

    fun formatLocalTime(epochMillis: Long, timezoneId: String?): String {
        if (epochMillis <= 0L) return "Not scheduled"
        val zone = resolveZoneId(timezoneId)
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return zdt.format(timeFormatter)
    }

    fun formatShortDate(epochMillis: Long, timezoneId: String?): String {
        if (epochMillis <= 0L) return "Unscheduled"
        val zone = resolveZoneId(timezoneId)
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return zdt.format(shortDateFormatter)
    }

    fun formatDayHeadline(
        epochMillis: Long,
        recurrence: RecurrenceSpec,
        timezoneId: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (epochMillis <= 0L) return "Unscheduled"
        val zone = resolveZoneId(timezoneId)
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zone)
        if (recurrence.frequency == RecurrenceFrequency.WEEKLY) {
            return zdt.format(fullDayFormatter)
        }
        return formatRelativeDate(epochMillis, timezoneId, nowMillis)
    }

    fun formatRelativeDate(
        epochMillis: Long,
        timezoneId: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (epochMillis <= 0L) return "Unscheduled"
        val zone = resolveZoneId(timezoneId)
        val targetDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return when (targetDate) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> {
                if (targetDate.year == today.year) {
                    targetDate.format(dateFormatter)
                } else {
                    targetDate.format(fullDateFormatter)
                }
            }
        }
    }

    /**
     * Computes the next execution epoch millis in UTC while preserving wall-clock time
     * in the user's IANA timezone across DST changes.
     */
    fun computeNextExecutionEpochMillis(
        baseEpochMillis: Long,
        recurrence: RecurrenceSpec,
        timezoneId: String?,
        afterEpochMillis: Long = System.currentTimeMillis()
    ): Long? {
        if (recurrence.frequency == RecurrenceFrequency.NONE) {
            return null
        }
        val zone = resolveZoneId(timezoneId)
        var current = Instant.ofEpochMilli(baseEpochMillis.coerceAtLeast(1000L)).atZone(zone)
        val reference = Instant.ofEpochMilli(afterEpochMillis).atZone(zone)

        var safetyCounter = 0
        while (!current.isAfter(reference) && safetyCounter < 500) {
            safetyCounter++
            current = when (recurrence.frequency) {
                RecurrenceFrequency.NONE -> return null
                RecurrenceFrequency.DAILY -> current.plusDays(1)
                RecurrenceFrequency.WEEKLY -> current.plusWeeks(1)
                RecurrenceFrequency.SELECTED_WEEKDAYS -> {
                    val allowed = recurrence.daysOfWeek.ifEmpty { listOf(current.dayOfWeek.value) }.toSet()
                    var nextCandidate = current.plusDays(1)
                    var dayTries = 0
                    while (nextCandidate.dayOfWeek.value !in allowed && dayTries < 8) {
                        nextCandidate = nextCandidate.plusDays(1)
                        dayTries++
                    }
                    nextCandidate
                }
                RecurrenceFrequency.MONTHLY -> current.plusMonths(1)
                RecurrenceFrequency.YEARLY -> current.plusYears(1)
                RecurrenceFrequency.CUSTOM_INTERVAL -> {
                    val value = recurrence.intervalValue.coerceAtLeast(1).toLong()
                    when (recurrence.intervalUnit.uppercase(Locale.US)) {
                        "MINUTES", "MINUTE" -> current.plusMinutes(value)
                        "DAYS", "DAY" -> current.plusDays(value)
                        else -> current.plusHours(value)
                    }
                }
            }
        }
        val nextMillis = current.toInstant().toEpochMilli()
        if (recurrence.endDateMillis > 0L && nextMillis > recurrence.endDateMillis) {
            return null
        }
        return nextMillis
    }
}
