package com.example.data.schedule

import com.example.data.gemini.GeminiRestClient
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID

/**
 * Draft task preview generated during the New Task AI Conversation.
 * The user can inspect, edit, or confirm this draft (or confirm a batch of drafts).
 */
data class TaskPreviewDraft(
    val draftId: String = "draft_" + UUID.randomUUID().toString().replace("-", "").take(12),
    val title: String,
    val description: String,
    val scheduleType: ScheduleType,
    val scheduledAtMillis: Long,
    val timezone: String,
    val recurrence: RecurrenceSpec,
    val actionPlan: TaskActionPlan,
    val requiredIntegrations: List<String>,
    val requiredPermissions: List<String>,
    val requiresSignInForCloudExecution: Boolean = false,
    val isConfirmed: Boolean = false,
    val notificationPreferences: NotificationPreferencesSpec = NotificationPreferencesSpec(),
    val editingExistingTaskId: String? = null
) {
    val primaryIntegrationTitle: String
        get() {
            val firstId = requiredIntegrations.firstOrNull() ?: return "Spark AI Local"
            return IntegrationRegistry.getServiceById(firstId)?.title ?: firstId
        }

    val requiredPermissionLabels: List<String>
        get() = buildList {
            if ("POST_NOTIFICATIONS" in requiredPermissions) add("Notifications")
            if ("SCHEDULE_EXACT_ALARM" in requiredPermissions) add("Background Execution")
            requiredIntegrations.forEach { intId ->
                val spec = IntegrationRegistry.getServiceById(intId)
                if (spec != null && spec.requiresAccountConnection) {
                    add("${spec.title} Access")
                }
            }
            if (isEmpty()) add("Notifications")
        }.distinct()

    fun dayHeadline(nowMillis: Long = System.currentTimeMillis()): String {
        return ScheduleTimeCalculator.formatDayHeadline(
            epochMillis = scheduledAtMillis,
            recurrence = recurrence,
            timezoneId = timezone,
            nowMillis = nowMillis
        )
    }

    fun soundDisplayLabel(): String = notificationPreferences.soundDisplayLabel()
}

sealed class NewTaskParseOutcome {
    data class ClarificationRequired(
        val pendingObjective: String,
        val missingFields: List<String>,
        val assistantQuestion: String,
        val suggestedQuickReplies: List<String>
    ) : NewTaskParseOutcome()

    data class DraftsReady(
        val assistantSummary: String,
        val drafts: List<TaskPreviewDraft>
    ) : NewTaskParseOutcome()
}

/**
 * Natural-language AI task parser for Spark AI Schedule.
 *
 * - Identifies task objective, date, time, timezone, repeat frequency, end date, notification sound,
 *   required service/account/permissions/tools, and whether user confirmation is required before external actions.
 * - Supports multi-turn conversational modifications ("Change the time to 9 PM", "Make it every Saturday",
 *   "Stop this task after December", "Change the notification sound to Aurora") while preserving full context.
 * - Never creates or updates a schedule until the user explicitly confirms.
 */
object NewTaskAiParser {

    suspend fun parseUserScheduleRequest(
        userMessage: String,
        pendingObjectiveFromEarlierTurn: String? = null,
        activeDraftForModification: TaskPreviewDraft? = null,
        nowMillis: Long = System.currentTimeMillis(),
        timezoneId: String = ZoneId.systemDefault().id,
        geminiClient: GeminiRestClient? = null
    ): NewTaskParseOutcome {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty()) {
            return NewTaskParseOutcome.ClarificationRequired(
                pendingObjective = pendingObjectiveFromEarlierTurn ?: "",
                missingFields = listOf("task objective", "schedule time"),
                assistantQuestion = "What would you like me to take care of? Tell me naturally what you want me to do and when.",
                suggestedQuickReplies = listOf(
                    "Remind me every Sunday at 8 PM to review my weekly progress",
                    "Every morning at 9 AM prepare my daily project summary",
                    "Remind me tomorrow at 10 AM to upload my YouTube video"
                )
            )
        }

        // 1. Check if the user is modifying an existing active draft in conversation
        if (activeDraftForModification != null && isConversationalModification(trimmed)) {
            return applyConversationalModification(
                currentDraft = activeDraftForModification,
                userMessage = trimmed,
                nowMillis = nowMillis
            )
        }

        // 2. Combine with pending objective if user is answering a time clarification
        val effectiveInput = if (
            !pendingObjectiveFromEarlierTurn.isNullOrBlank() &&
            !containsExplicitObjectiveVerb(trimmed) &&
            hasExplicitTimeOrRecurrenceSignal(trimmed)
        ) {
            "$pendingObjectiveFromEarlierTurn — $trimmed"
        } else {
            trimmed
        }

        // 3. Check if multiple independent tasks were requested in one message
        val splitClauses = splitMultiTaskClauses(effectiveInput)
        if (splitClauses.size > 1) {
            val drafts = splitClauses.mapNotNull { clause ->
                parseSingleTaskClause(
                    clause = clause,
                    nowMillis = nowMillis,
                    timezoneId = timezoneId,
                    fallbackTimeFromSiblingMillis = null
                )
            }
            if (drafts.size > 1) {
                return NewTaskParseOutcome.DraftsReady(
                    assistantSummary = "I've prepared ${drafts.size} separate schedules from your request. Review each card below — you can adjust any detail or confirm them when ready.",
                    drafts = drafts
                )
            }
        }

        // 4. Single task (or multi-step workflow / conditional task)
        val hasTimeOrCondition = hasExplicitTimeOrRecurrenceSignal(effectiveInput) ||
            hasConditionalTriggerSignal(effectiveInput)

        if (!hasTimeOrCondition) {
            val extractedObjective = cleanObjectiveTitle(effectiveInput)
            return NewTaskParseOutcome.ClarificationRequired(
                pendingObjective = extractedObjective,
                missingFields = listOf("date or time"),
                assistantQuestion = "Got it — \"$extractedObjective\". When would you like me to run this, and should it repeat?",
                suggestedQuickReplies = listOf(
                    "Today at 8:00 PM",
                    "Tomorrow at 9:00 AM",
                    "Every day at 9:00 AM",
                    "Every Sunday at 8:00 PM"
                )
            )
        }

        var draft = parseSingleTaskClause(
            clause = effectiveInput,
            nowMillis = nowMillis,
            timezoneId = timezoneId,
            fallbackTimeFromSiblingMillis = null
        ) ?: return NewTaskParseOutcome.ClarificationRequired(
            pendingObjective = cleanObjectiveTitle(effectiveInput),
            missingFields = listOf("schedule time"),
            assistantQuestion = "Could you clarify the time for this schedule? For example: \"Tomorrow at 10 AM\" or \"Every Sunday at 8 PM\".",
            suggestedQuickReplies = listOf("In 30 minutes", "Tomorrow at 10:00 AM", "Every Sunday at 8:00 PM")
        )

        // Preserve editingExistingTaskId if user typed a full replacement while editing an existing task
        if (activeDraftForModification?.editingExistingTaskId != null) {
            draft = draft.copy(
                draftId = activeDraftForModification.draftId,
                editingExistingTaskId = activeDraftForModification.editingExistingTaskId
            )
        }

        // Optionally enrich objective / description with Gemini if online
        if (geminiClient != null) {
            draft = tryEnrichDraftWithGemini(draft, effectiveInput, geminiClient)
        }

        val summary = buildString {
            append("I'll ")
            append(draft.title.replaceFirstChar { it.lowercase(Locale.US) })
            append(" ")
            when (draft.scheduleType) {
                ScheduleType.RECURRING -> {
                    append(draft.recurrence.toSummaryLabel().lowercase(Locale.US))
                    append(" at ")
                    append(ScheduleTimeCalculator.formatLocalTime(draft.scheduledAtMillis, draft.timezone))
                }
                ScheduleType.CONDITIONAL -> {
                    append("whenever your monitored condition is met")
                }
                else -> {
                    append("on ")
                    append(ScheduleTimeCalculator.formatRelativeDate(draft.scheduledAtMillis, draft.timezone, nowMillis))
                    append(" at ")
                    append(ScheduleTimeCalculator.formatLocalTime(draft.scheduledAtMillis, draft.timezone))
                }
            }
            append(". Review the schedule card below and confirm when ready.")
        }

        return NewTaskParseOutcome.DraftsReady(
            assistantSummary = summary,
            drafts = listOf(draft)
        )
    }

    /**
     * Detects whether a follow-up message in the conversation is a modification to the active draft
     * (e.g., "Change the time to 9 PM", "Make it every Saturday", "Stop this task after December",
     * "Change the notification sound to Aurora").
     */
    fun isConversationalModification(userMessage: String): Boolean {
        val lower = userMessage.trim().lowercase(Locale.US)
        val modificationSignals = listOf(
            "change ", "update ", "make it ", "set it ", "move it ", "switch ",
            "instead", "stop this", "stop after", "until ", "end after", "end in ",
            "notification sound", "ringtone", "sound to ", "use aurora", "use soft chime",
            "use glass", "use classic bell", "use gentle pulse", "use digital reminder",
            "silent", "mute sound", "rename ", "title to ", "timezone", "time to ",
            "at 1", "at 2", "at 3", "at 4", "at 5", "at 6", "at 7", "at 8", "at 9", "at 10", "at 11", "at 12",
            "every monday", "every tuesday", "every wednesday", "every thursday",
            "every friday", "every saturday", "every sunday", "every day", "daily", "weekly", "monthly", "one-time", "once"
        )
        if (modificationSignals.any { lower.contains(it) }) return true
        // Also treat short time-only or day-only replies as modifications when an active draft exists
        if (lower.split(Regex("\\s+")).size <= 6 && hasExplicitTimeOrRecurrenceSignal(lower)) {
            return true
        }
        return false
    }

    /**
     * Applies partial conversational modifications to [currentDraft] while preserving all other fields.
     */
    fun applyConversationalModification(
        currentDraft: TaskPreviewDraft,
        userMessage: String,
        nowMillis: Long = System.currentTimeMillis()
    ): NewTaskParseOutcome.DraftsReady {
        val lower = userMessage.trim().lowercase(Locale.US)
        val changesMade = mutableListOf<String>()

        var updatedTitle = currentDraft.title
        var updatedTimezone = detectTimezoneOverride(userMessage, currentDraft.timezone)
        if (updatedTimezone != currentDraft.timezone) {
            changesMade.add("timezone to $updatedTimezone")
        }

        val zone = ScheduleTimeCalculator.resolveZoneId(updatedTimezone)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        var currentZdt = Instant.ofEpochMilli(currentDraft.scheduledAtMillis).atZone(zone)

        var updatedRecurrence = currentDraft.recurrence
        var updatedScheduleType = currentDraft.scheduleType
        var updatedNotificationPrefs = currentDraft.notificationPreferences

        // 1. Check sound modification ("Change the notification sound to Aurora", "make it silent", etc.)
        val matchedSound = parseSoundPreference(lower)
        if (matchedSound != null) {
            updatedNotificationPrefs = if (matchedSound == ScheduleSoundEngine.SOUND_SILENT) {
                updatedNotificationPrefs.copy(
                    soundId = ScheduleSoundEngine.SOUND_SILENT,
                    soundEnabled = false
                )
            } else {
                updatedNotificationPrefs.copy(
                    soundId = matchedSound,
                    soundEnabled = true
                )
            }
            changesMade.add("notification sound to ${updatedNotificationPrefs.soundDisplayLabel()}")
        }

        // 2. Check end date modification ("Stop this task after December", "until December", "stop after Jan 15")
        val parsedEndDateMillis = parseEndDateMillis(lower, nowZdt)
        if (parsedEndDateMillis != null) {
            updatedRecurrence = updatedRecurrence.copy(endDateMillis = parsedEndDateMillis)
            changesMade.add("end date to ${ScheduleTimeCalculator.formatShortDate(parsedEndDateMillis, updatedTimezone)}")
        } else if (lower.contains("no end date") || lower.contains("repeat forever") || lower.contains("never stop")) {
            updatedRecurrence = updatedRecurrence.copy(endDateMillis = 0L)
            changesMade.add("removed end date limit")
        }

        // 3. Check recurrence modification ("Make it every Saturday", "make it daily", "make it one-time")
        if (lower.contains("one-time") || lower.contains("one time") || lower.contains("only once") || lower.contains("do not repeat") || lower.contains("don't repeat")) {
            updatedRecurrence = RecurrenceSpec(RecurrenceFrequency.NONE)
            updatedScheduleType = ScheduleType.ONE_TIME
            changesMade.add("frequency to one-time")
        } else {
            val candidateRecurrence = parseRecurrence(lower, nowZdt)
            if (candidateRecurrence.frequency != RecurrenceFrequency.NONE) {
                updatedRecurrence = candidateRecurrence.copy(
                    endDateMillis = if (candidateRecurrence.endDateMillis > 0L) {
                        candidateRecurrence.endDateMillis
                    } else {
                        updatedRecurrence.endDateMillis
                    }
                )
                updatedScheduleType = ScheduleType.RECURRING
                changesMade.add("recurrence to ${updatedRecurrence.toSummaryLabel()}")
            }
        }

        // 4. Check day-of-week or date change
        val dayPairs = mapOf(
            DayOfWeek.MONDAY to Regex("\\b(monday|mon)\\b"),
            DayOfWeek.TUESDAY to Regex("\\b(tuesday|tue|tues)\\b"),
            DayOfWeek.WEDNESDAY to Regex("\\b(wednesday|wed)\\b"),
            DayOfWeek.THURSDAY to Regex("\\b(thursday|thu|thurs)\\b"),
            DayOfWeek.FRIDAY to Regex("\\b(friday|fri)\\b"),
            DayOfWeek.SATURDAY to Regex("\\b(saturday|sat)\\b"),
            DayOfWeek.SUNDAY to Regex("\\b(sunday|sun)\\b")
        )
        val matchedDay = dayPairs.entries.firstOrNull { it.value.containsMatchIn(lower) }?.key
        when {
            lower.contains("tomorrow") -> {
                val newDate = nowZdt.toLocalDate().plusDays(1)
                currentZdt = ZonedDateTime.of(newDate, currentZdt.toLocalTime(), zone)
                changesMade.add("date to Tomorrow")
            }
            lower.contains("today") || lower.contains("tonight") -> {
                val newDate = nowZdt.toLocalDate()
                currentZdt = ZonedDateTime.of(newDate, currentZdt.toLocalTime(), zone)
                changesMade.add("date to Today")
            }
            matchedDay != null -> {
                val candidateDate = nowZdt.toLocalDate().with(TemporalAdjusters.nextOrSame(matchedDay))
                currentZdt = ZonedDateTime.of(candidateDate, currentZdt.toLocalTime(), zone)
                if (!currentZdt.isAfter(nowZdt)) {
                    currentZdt = currentZdt.plusWeeks(1)
                }
                if (updatedRecurrence.frequency == RecurrenceFrequency.WEEKLY) {
                    updatedRecurrence = updatedRecurrence.copy(daysOfWeek = listOf(matchedDay.value))
                }
            }
        }

        // 5. Check time-of-day change ("Change the time to 9 PM", "at 10:30 AM", "in 2 hours")
        val timeChange = extractClockOrRelativeTimeUpdate(lower, nowZdt, currentZdt)
        if (timeChange != null) {
            currentZdt = timeChange
            if (!currentZdt.isAfter(nowZdt)) {
                currentZdt = if (updatedRecurrence.frequency == RecurrenceFrequency.WEEKLY) {
                    currentZdt.plusWeeks(1)
                } else {
                    currentZdt.plusDays(1)
                }
            }
            changesMade.add("time to ${ScheduleTimeCalculator.formatLocalTime(currentZdt.toInstant().toEpochMilli(), updatedTimezone)}")
        }

        // 6. Check title rename ("rename to ...", "change title to ...")
        val renameMatch = Regex("(?:rename(?:\\s+it|\\s+task)?\\s+to|change\\s+(?:the\\s+)?title\\s+to|call\\s+it)\\s+[\"']?([^\"'.]+)[\"']?", RegexOption.IGNORE_CASE)
            .find(userMessage)
        if (renameMatch != null) {
            val candidateTitle = renameMatch.groupValues[1].trim()
            if (candidateTitle.isNotBlank()) {
                updatedTitle = candidateTitle.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                }
                changesMade.add("title to \"$updatedTitle\"")
            }
        }

        val updatedMillis = currentZdt.toInstant().toEpochMilli()
        val updatedDescription = buildHumanDescription(
            cleanTitle = updatedTitle,
            scheduleType = updatedScheduleType,
            recurrence = updatedRecurrence,
            actionPlan = currentDraft.actionPlan.copy(objective = updatedTitle),
            conditionalTrigger = currentDraft.actionPlan.conditionalTrigger
        )

        val updatedDraft = currentDraft.copy(
            title = updatedTitle,
            description = updatedDescription,
            scheduleType = updatedScheduleType,
            scheduledAtMillis = updatedMillis,
            timezone = updatedTimezone,
            recurrence = updatedRecurrence,
            actionPlan = currentDraft.actionPlan.copy(objective = updatedTitle),
            notificationPreferences = updatedNotificationPrefs,
            isConfirmed = false
        )

        val summaryText = if (changesMade.isNotEmpty()) {
            "Updated ${changesMade.distinct().joinToString(", ")}. Review the updated schedule below and tap Confirm Schedule when ready."
        } else {
            "I've updated your schedule preview for ${ScheduleTimeCalculator.formatRelativeDate(updatedMillis, updatedTimezone, nowMillis)} at ${ScheduleTimeCalculator.formatLocalTime(updatedMillis, updatedTimezone)}. Tap Confirm Schedule when ready."
        }

        return NewTaskParseOutcome.DraftsReady(
            assistantSummary = summaryText,
            drafts = listOf(updatedDraft)
        )
    }

    private suspend fun tryEnrichDraftWithGemini(
        draft: TaskPreviewDraft,
        rawRequest: String,
        geminiClient: GeminiRestClient
    ): TaskPreviewDraft {
        return try {
            val generated = geminiClient.generateTitleAndCategory(
                userPrompt = rawRequest,
                aiReply = draft.description
            )
            val refinedTitle = generated.title.trim()
            if (refinedTitle.length in 4..80 && !refinedTitle.equals("New Chat", ignoreCase = true)) {
                draft.copy(title = refinedTitle)
            } else {
                draft
            }
        } catch (_: Exception) {
            draft
        }
    }

    internal fun parseSingleTaskClause(
        clause: String,
        nowMillis: Long,
        timezoneId: String,
        fallbackTimeFromSiblingMillis: Long?
    ): TaskPreviewDraft? {
        val resolvedTimezoneId = detectTimezoneOverride(clause, timezoneId)
        val zone = ScheduleTimeCalculator.resolveZoneId(resolvedTimezoneId)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val lower = clause.lowercase(Locale.US)

        // 1. Detect Recurrence (including optional endDateMillis)
        val recurrence = parseRecurrence(lower, nowZdt)

        // 2. Detect Conditional Trigger
        val conditionalTrigger = parseConditionalTrigger(clause, lower)

        // 3. Detect Target Scheduled Time
        val scheduledAtMillis = parseTargetEpochMillis(
            lower = lower,
            nowZdt = nowZdt,
            recurrence = recurrence,
            hasConditional = conditionalTrigger != null,
            fallbackMillis = fallbackTimeFromSiblingMillis
        )

        // 4. Detect Tools, Integrations & Workflow Steps
        val toolAndSteps = buildActionPlanAndIntegrations(clause, lower, conditionalTrigger)

        // 5. Detect Notification Sound preference
        val parsedSoundId = parseSoundPreference(lower) ?: ScheduleSoundEngine.SOUND_DEFAULT
        val notificationPrefs = NotificationPreferencesSpec(
            soundId = parsedSoundId,
            soundEnabled = parsedSoundId != ScheduleSoundEngine.SOUND_SILENT
        )

        val scheduleType = when {
            conditionalTrigger != null -> ScheduleType.CONDITIONAL
            toolAndSteps.actionPlan.steps.size > 1 -> ScheduleType.MULTI_STEP_WORKFLOW
            recurrence.frequency != RecurrenceFrequency.NONE -> ScheduleType.RECURRING
            else -> ScheduleType.ONE_TIME
        }

        val cleanTitle = cleanObjectiveTitle(clause)
        val description = buildHumanDescription(
            cleanTitle = cleanTitle,
            scheduleType = scheduleType,
            recurrence = recurrence,
            actionPlan = toolAndSteps.actionPlan,
            conditionalTrigger = conditionalTrigger
        )

        val externalAuthRequired = toolAndSteps.requiredIntegrations.any { id ->
            IntegrationRegistry.getServiceById(id)?.requiresAccountConnection == true
        }

        return TaskPreviewDraft(
            title = cleanTitle,
            description = description,
            scheduleType = scheduleType,
            scheduledAtMillis = scheduledAtMillis,
            timezone = zone.id,
            recurrence = recurrence,
            actionPlan = toolAndSteps.actionPlan,
            requiredIntegrations = toolAndSteps.requiredIntegrations,
            requiredPermissions = toolAndSteps.actionPlan.requiredPermissions,
            requiresSignInForCloudExecution = externalAuthRequired,
            notificationPreferences = notificationPrefs
        )
    }

    private fun detectTimezoneOverride(rawText: String, defaultTimezoneId: String): String {
        val lower = rawText.lowercase(Locale.US)
        return when {
            lower.contains("asia/kolkata") || lower.contains("ist") || lower.contains("india time") -> "Asia/Kolkata"
            lower.contains("america/new_york") || lower.contains("est") || lower.contains("edt") -> "America/New_York"
            lower.contains("america/los_angeles") || lower.contains("pst") || lower.contains("pdt") -> "America/Los_Angeles"
            lower.contains("europe/london") || lower.contains("gmt") || lower.contains("bst") -> "Europe/London"
            lower.contains("utc") -> "UTC"
            else -> {
                val ianaMatch = Regex("\\b([A-Za-z]+/[A-Za-z_]+)\\b").find(rawText)
                if (ianaMatch != null) {
                    val candidate = ianaMatch.groupValues[1]
                    try {
                        ZoneId.of(candidate).id
                    } catch (_: Exception) {
                        defaultTimezoneId
                    }
                } else {
                    defaultTimezoneId
                }
            }
        }
    }

    private fun parseSoundPreference(lower: String): String? {
        return when {
            lower.contains("aurora") -> ScheduleSoundEngine.SOUND_AURORA
            lower.contains("soft chime") || lower.contains("chime") -> ScheduleSoundEngine.SOUND_SOFT_CHIME
            lower.contains("glass") -> ScheduleSoundEngine.SOUND_GLASS
            lower.contains("classic bell") || lower.contains("bell sound") -> ScheduleSoundEngine.SOUND_CLASSIC_BELL
            lower.contains("gentle pulse") || lower.contains("pulse sound") -> ScheduleSoundEngine.SOUND_GENTLE_PULSE
            lower.contains("digital reminder") || lower.contains("digital sound") -> ScheduleSoundEngine.SOUND_DIGITAL_REMINDER
            lower.contains("silent") || lower.contains("no sound") || lower.contains("mute") -> ScheduleSoundEngine.SOUND_SILENT
            lower.contains("default sound") || lower.contains("sound to default") -> ScheduleSoundEngine.SOUND_DEFAULT
            else -> null
        }
    }

    private fun parseEndDateMillis(lower: String, nowZdt: ZonedDateTime): Long? {
        if (!lower.contains("after ") && !lower.contains("until ") && !lower.contains("through ") && !lower.contains("end in ") && !lower.contains("stop in ")) {
            return null
        }
        val monthMap = mapOf(
            "january" to Month.JANUARY, "jan" to Month.JANUARY,
            "february" to Month.FEBRUARY, "feb" to Month.FEBRUARY,
            "march" to Month.MARCH, "mar" to Month.MARCH,
            "april" to Month.APRIL, "apr" to Month.APRIL,
            "may" to Month.MAY,
            "june" to Month.JUNE, "jun" to Month.JUNE,
            "july" to Month.JULY, "jul" to Month.JULY,
            "august" to Month.AUGUST, "aug" to Month.AUGUST,
            "september" to Month.SEPTEMBER, "sep" to Month.SEPTEMBER, "sept" to Month.SEPTEMBER,
            "october" to Month.OCTOBER, "oct" to Month.OCTOBER,
            "november" to Month.NOVEMBER, "nov" to Month.NOVEMBER,
            "december" to Month.DECEMBER, "dec" to Month.DECEMBER
        )
        for ((name, month) in monthMap) {
            val regex = Regex("\\b(?:after|until|through|end\\s+in|stop\\s+after)\\s+$name(?:\\s+(\\d{1,2}))?(?:,?\\s*(\\d{4}))?\\b")
            val match = regex.find(lower)
            if (match != null) {
                val dayOrNull = match.groupValues[1].toIntOrNull()
                val yearOrNull = match.groupValues[2].toIntOrNull()
                var year = yearOrNull ?: nowZdt.year
                val ym = YearMonth.of(year, month)
                val day = dayOrNull?.coerceIn(1, ym.lengthOfMonth()) ?: ym.lengthOfMonth()
                var endZdt = ZonedDateTime.of(LocalDate.of(year, month, day), LocalTime.of(23, 59, 59), nowZdt.zone)
                if (!endZdt.isAfter(nowZdt) && yearOrNull == null) {
                    year += 1
                    val nextYm = YearMonth.of(year, month)
                    val nextDay = dayOrNull?.coerceIn(1, nextYm.lengthOfMonth()) ?: nextYm.lengthOfMonth()
                    endZdt = ZonedDateTime.of(LocalDate.of(year, month, nextDay), LocalTime.of(23, 59, 59), nowZdt.zone)
                }
                return endZdt.toInstant().toEpochMilli()
            }
        }
        return null
    }

    private fun extractClockOrRelativeTimeUpdate(
        lower: String,
        nowZdt: ZonedDateTime,
        baseZdt: ZonedDateTime
    ): ZonedDateTime? {
        val relativeMatch = Regex("\\b(?:in|after)\\s+(\\d+|one|two|three|four|five|ten|fifteen|thirty)\\s*(sec|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|day|days)\\b").find(lower)
        if (relativeMatch != null) {
            val numWord = relativeMatch.groupValues[1]
            val amount = when (numWord) {
                "one" -> 1L
                "two" -> 2L
                "three" -> 3L
                "four" -> 4L
                "five" -> 5L
                "ten" -> 10L
                "fifteen" -> 15L
                "thirty" -> 30L
                else -> numWord.toLongOrNull() ?: 1L
            }
            val unit = relativeMatch.groupValues[2]
            return when {
                unit.startsWith("sec") -> nowZdt.plusSeconds(amount.coerceAtLeast(5L))
                unit.startsWith("min") -> nowZdt.plusMinutes(amount)
                unit.startsWith("hr") || unit.startsWith("hour") -> nowZdt.plusHours(amount)
                unit.startsWith("day") -> nowZdt.plusDays(amount)
                else -> nowZdt.plusMinutes(amount)
            }
        }

        val amPmMatch = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b").find(lower)
        if (amPmMatch != null) {
            val rawHour = amPmMatch.groupValues[1].toIntOrNull() ?: 9
            val minute = amPmMatch.groupValues[2].toIntOrNull() ?: 0
            val meridiem = amPmMatch.groupValues[3]
            val hour = when {
                meridiem == "am" && rawHour == 12 -> 0
                meridiem == "pm" && rawHour < 12 -> rawHour + 12
                else -> rawHour.coerceIn(0, 23)
            }
            return ZonedDateTime.of(baseZdt.toLocalDate(), LocalTime.of(hour, minute), baseZdt.zone)
        }

        val twentyFourMatch = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b").find(lower)
        if (twentyFourMatch != null) {
            val hour = twentyFourMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 9
            val minute = twentyFourMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
            return ZonedDateTime.of(baseZdt.toLocalDate(), LocalTime.of(hour, minute), baseZdt.zone)
        }

        val bajeMatch = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*baje\\b").find(lower)
        if (bajeMatch != null) {
            var hour = bajeMatch.groupValues[1].toIntOrNull() ?: 9
            val minute = bajeMatch.groupValues[2].toIntOrNull() ?: 0
            hour = when {
                (lower.contains("shaam") || lower.contains("sham") || lower.contains("raat") || lower.contains("evening") || lower.contains("night")) && hour in 1..11 -> hour + 12
                (lower.contains("dopahar") || lower.contains("afternoon")) && hour in 1..6 -> hour + 12
                else -> hour.coerceIn(0, 23)
            }
            return ZonedDateTime.of(baseZdt.toLocalDate(), LocalTime.of(hour, minute), baseZdt.zone)
        }

        val hinglishRelative = Regex("\\b(\\d+)\\s*(min|mins|minute|minutes|ghante|ghanta|hr|hrs|hour|hours|din)\\s*(baad|mein|me)\\b").find(lower)
        if (hinglishRelative != null) {
            val amount = hinglishRelative.groupValues[1].toLongOrNull() ?: 1L
            val unit = hinglishRelative.groupValues[2]
            return when {
                unit.startsWith("min") -> nowZdt.plusMinutes(amount)
                unit.startsWith("ghant") || unit.startsWith("hr") || unit.startsWith("hour") -> nowZdt.plusHours(amount)
                unit.startsWith("din") -> nowZdt.plusDays(amount)
                else -> nowZdt.plusMinutes(amount)
            }
        }

        return when {
            lower.contains("morning") || lower.contains("subah") || lower.contains("savere") -> ZonedDateTime.of(baseZdt.toLocalDate(), LocalTime.of(9, 0), baseZdt.zone)
            lower.contains("afternoon") || lower.contains("dopahar") -> ZonedDateTime.of(baseZdt.toLocalDate(), LocalTime.of(14, 0), baseZdt.zone)
            lower.contains("evening") || lower.contains("shaam") || lower.contains("sham") -> ZonedDateTime.of(baseZdt.toLocalDate(), LocalTime.of(18, 0), baseZdt.zone)
            lower.contains("tonight") || lower.contains("night") || lower.contains("raat") -> ZonedDateTime.of(baseZdt.toLocalDate(), LocalTime.of(20, 0), baseZdt.zone)
            else -> null
        }
    }

    internal fun hasExplicitTimeOrRecurrenceSignal(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        val patterns = listOf(
            Regex("\\b(in|after)\\s+(\\d+|one|two|three|four|five|ten|fifteen|thirty)\\s*(sec|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|day|days)\\b"),
            Regex("\\b\\d+\\s*(min|mins|minute|minutes|ghante|ghanta|hr|hrs|hour|hours|din)\\s*(baad|mein|me)\\b"),
            Regex("\\b(\\d{1,2})(:\\d{2})?\\s*(am|pm|baje)\\b"),
            Regex("\\b([01]?\\d|2[0-3]):[0-5]\\d\\b"),
            Regex("\\b(today|tonight|tomorrow|aaj|kal|parso|subah|dopahar|shaam|sham|raat|this morning|this afternoon|this evening|next week|next month)\\b"),
            Regex("\\b(every|daily|weekly|monthly|yearly|each|har|roz|rozana)\\s+(day|week|month|year|morning|evening|night|din|hafte|mahine|subah|shaam|sham|raat|monday|tuesday|wednesday|thursday|friday|saturday|sunday|hour|minute|weekday)\\b"),
            Regex("\\b(daily|weekly|monthly|yearly|roz|rozana|pratidin)\\b"),
            Regex("\\b(on|every|har)\\s+(mon|tue|wed|thu|fri|sat|sun|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b")
        )
        return patterns.any { it.containsMatchIn(lower) }
    }

    internal fun hasConditionalTriggerSignal(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        return (lower.contains("when ") || lower.contains("monitor ") || lower.contains("check if ")) && (
            lower.contains("http://") ||
                lower.contains("https://") ||
                lower.contains(".com") ||
                lower.contains(".org") ||
                lower.contains(".io") ||
                lower.contains("website") ||
                lower.contains("page changes") ||
                lower.contains("status changes") ||
                lower.contains("condition") ||
                lower.contains("availability")
            )
    }

    private fun containsExplicitObjectiveVerb(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        val verbs = listOf(
            "remind", "prepare", "create", "send", "upload", "check", "research",
            "summarize", "draft", "email", "schedule", "notify", "monitor", "write", "generate", "review", "plan",
            "yaad", "bata", "bhej", "likh", "karna", "karo"
        )
        return verbs.any { lower.contains(it) }
    }

    private fun splitMultiTaskClauses(input: String): List<String> {
        val normalized = input.trim()
        val newlineParts = normalized.lines()
            .map { it.trim().removePrefix("-").removePrefix("•").trim() }
            .filter { it.length > 6 }
        if (newlineParts.size in 2..5 && newlineParts.all { hasExplicitTimeOrRecurrenceSignal(it) }) {
            return newlineParts
        }

        val multiConjunctionRegex = Regex("\\s+(?:and also|and then at|;\\s*also|;)\\s+", RegexOption.IGNORE_CASE)
        val parts = normalized.split(multiConjunctionRegex).map { it.trim() }.filter { it.length > 6 }
        if (parts.size in 2..5 && parts.count { hasExplicitTimeOrRecurrenceSignal(it) } >= 2) {
            return parts
        }
        return listOf(normalized)
    }

    private fun parseRecurrence(lower: String, nowZdt: ZonedDateTime = ZonedDateTime.now()): RecurrenceSpec {
        val endDateMillis = parseEndDateMillis(lower, nowZdt) ?: 0L

        // Custom interval: "every 2 hours", "every 30 minutes", "every 3 days"
        val customIntervalMatch = Regex("\\bevery\\s+(\\d+)\\s*(minute|minutes|min|mins|hour|hours|hr|hrs|day|days)\\b").find(lower)
        if (customIntervalMatch != null) {
            val value = customIntervalMatch.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
            val rawUnit = customIntervalMatch.groupValues[2]
            val unit = when {
                rawUnit.startsWith("min") -> "MINUTES"
                rawUnit.startsWith("day") -> "DAYS"
                else -> "HOURS"
            }
            return RecurrenceSpec(
                frequency = RecurrenceFrequency.CUSTOM_INTERVAL,
                intervalValue = value,
                intervalUnit = unit,
                endDateMillis = endDateMillis
            )
        }

        // Selected weekdays: e.g., "every monday, wednesday, friday" or "every saturday"
        val dayPairs = listOf(
            1 to Regex("\\b(monday|mon)\\b"),
            2 to Regex("\\b(tuesday|tue|tues)\\b"),
            3 to Regex("\\b(wednesday|wed)\\b"),
            4 to Regex("\\b(thursday|thu|thurs)\\b"),
            5 to Regex("\\b(friday|fri)\\b"),
            6 to Regex("\\b(saturday|sat)\\b"),
            7 to Regex("\\b(sunday|sun)\\b")
        )
        if (lower.contains("every ") || lower.contains("each ") || lower.contains("weekly") || lower.contains("make it ") || lower.contains("har ")) {
            val matchedDays = dayPairs.filter { (_, regex) -> regex.containsMatchIn(lower) }.map { it.first }
            if (matchedDays.size > 1) {
                return RecurrenceSpec(
                    frequency = RecurrenceFrequency.SELECTED_WEEKDAYS,
                    daysOfWeek = matchedDays,
                    endDateMillis = endDateMillis
                )
            } else if (matchedDays.size == 1 && (lower.contains("every ") || lower.contains("each ") || lower.contains("weekly") || lower.contains("har ") || lower.startsWith("make it "))) {
                return RecurrenceSpec(
                    frequency = RecurrenceFrequency.WEEKLY,
                    daysOfWeek = matchedDays,
                    endDateMillis = endDateMillis
                )
            }
        }

        if (lower.contains("every weekday") || lower.contains("monday to friday")) {
            return RecurrenceSpec(
                frequency = RecurrenceFrequency.SELECTED_WEEKDAYS,
                daysOfWeek = listOf(1, 2, 3, 4, 5),
                endDateMillis = endDateMillis
            )
        }

        return when {
            lower.contains("every day") || lower.contains("daily") ||
                lower.contains("every morning") || lower.contains("every evening") ||
                lower.contains("every night") || lower.contains("har din") ||
                lower.contains("har subah") || lower.contains("har shaam") ||
                lower.contains("har sham") || lower.contains("har raat") ||
                Regex("\\b(roz|rozana|pratidin)\\b").containsMatchIn(lower) ->
                RecurrenceSpec(RecurrenceFrequency.DAILY, endDateMillis = endDateMillis)
            lower.contains("every week") || lower.contains("weekly") || lower.contains("har hafte") ->
                RecurrenceSpec(RecurrenceFrequency.WEEKLY, endDateMillis = endDateMillis)
            lower.contains("every month") || lower.contains("monthly") || lower.contains("har mahine") ->
                RecurrenceSpec(RecurrenceFrequency.MONTHLY, endDateMillis = endDateMillis)
            lower.contains("every year") || lower.contains("yearly") || lower.contains("annually") || lower.contains("har saal") ->
                RecurrenceSpec(RecurrenceFrequency.YEARLY, endDateMillis = endDateMillis)
            else -> RecurrenceSpec(RecurrenceFrequency.NONE, endDateMillis = endDateMillis)
        }
    }

    private fun parseConditionalTrigger(raw: String, lower: String): ConditionalTriggerSpec? {
        if (!hasConditionalTriggerSignal(raw)) return null
        val urlMatch = Regex("(https?://[^\\s,]+|[a-zA-Z0-9.-]+\\.(?:com|org|io|net|dev)(?:/[^\\s,]*)?)").find(raw)
        val url = urlMatch?.value?.let {
            if (it.startsWith("http")) it else "https://$it"
        } ?: "https://example.com"
        return ConditionalTriggerSpec(
            type = ConditionalTriggerType.WEBSITE_CHANGE,
            targetUrlOrService = url,
            conditionExpression = "Content hash change on $url",
            checkIntervalMinutes = 30
        )
    }

    private fun parseTargetEpochMillis(
        lower: String,
        nowZdt: ZonedDateTime,
        recurrence: RecurrenceSpec,
        hasConditional: Boolean,
        fallbackMillis: Long?
    ): Long {
        val relativeMatch = Regex("\\b(?:in|after)\\s+(\\d+|one|two|three|four|five|ten|fifteen|thirty)\\s*(sec|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|day|days)\\b").find(lower)
        if (relativeMatch != null) {
            val numWord = relativeMatch.groupValues[1]
            val amount = when (numWord) {
                "one" -> 1L
                "two" -> 2L
                "three" -> 3L
                "four" -> 4L
                "five" -> 5L
                "ten" -> 10L
                "fifteen" -> 15L
                "thirty" -> 30L
                else -> numWord.toLongOrNull() ?: 1L
            }
            val unit = relativeMatch.groupValues[2]
            val targetZdt = when {
                unit.startsWith("sec") -> nowZdt.plusSeconds(amount.coerceAtLeast(5L))
                unit.startsWith("min") -> nowZdt.plusMinutes(amount)
                unit.startsWith("hr") || unit.startsWith("hour") -> nowZdt.plusHours(amount)
                unit.startsWith("day") -> nowZdt.plusDays(amount)
                else -> nowZdt.plusMinutes(amount)
            }
            return targetZdt.toInstant().toEpochMilli()
        }

        val hinglishRelative = Regex("\\b(\\d+)\\s*(min|mins|minute|minutes|ghante|ghanta|hr|hrs|hour|hours|din)\\s*(baad|mein|me)\\b").find(lower)
        if (hinglishRelative != null) {
            val amount = hinglishRelative.groupValues[1].toLongOrNull() ?: 1L
            val unit = hinglishRelative.groupValues[2]
            val targetZdt = when {
                unit.startsWith("min") -> nowZdt.plusMinutes(amount)
                unit.startsWith("ghant") || unit.startsWith("hr") || unit.startsWith("hour") -> nowZdt.plusHours(amount)
                unit.startsWith("din") -> nowZdt.plusDays(amount)
                else -> nowZdt.plusMinutes(amount)
            }
            return targetZdt.toInstant().toEpochMilli()
        }

        var hour = 9
        var minute = 0
        var hasExplicitClock = false

        val amPmMatch = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b").find(lower)
        val bajeMatch = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*baje\\b").find(lower)
        val twentyFourMatch = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b").find(lower)

        if (amPmMatch != null) {
            hasExplicitClock = true
            val rawHour = amPmMatch.groupValues[1].toIntOrNull() ?: 9
            minute = amPmMatch.groupValues[2].toIntOrNull() ?: 0
            val meridiem = amPmMatch.groupValues[3]
            hour = when {
                meridiem == "am" && rawHour == 12 -> 0
                meridiem == "pm" && rawHour < 12 -> rawHour + 12
                else -> rawHour.coerceIn(0, 23)
            }
        } else if (bajeMatch != null) {
            hasExplicitClock = true
            val rawHour = bajeMatch.groupValues[1].toIntOrNull() ?: 9
            minute = bajeMatch.groupValues[2].toIntOrNull() ?: 0
            hour = when {
                (lower.contains("shaam") || lower.contains("sham") || lower.contains("raat") || lower.contains("evening") || lower.contains("night")) && rawHour in 1..11 -> rawHour + 12
                (lower.contains("dopahar") || lower.contains("afternoon")) && rawHour in 1..6 -> rawHour + 12
                else -> rawHour.coerceIn(0, 23)
            }
        } else if (twentyFourMatch != null) {
            hasExplicitClock = true
            hour = twentyFourMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 9
            minute = twentyFourMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
        } else {
            when {
                lower.contains("morning") || lower.contains("subah") || lower.contains("savere") -> {
                    hour = 9; minute = 0; hasExplicitClock = true
                }
                lower.contains("afternoon") || lower.contains("dopahar") -> {
                    hour = 14; minute = 0; hasExplicitClock = true
                }
                lower.contains("evening") || lower.contains("shaam") || lower.contains("sham") -> {
                    hour = 18; minute = 0; hasExplicitClock = true
                }
                lower.contains("tonight") || lower.contains("night") || lower.contains("raat") -> {
                    hour = 20; minute = 0; hasExplicitClock = true
                }
            }
        }

        var targetDate: LocalDate = nowZdt.toLocalDate()
        val dayPairs = mapOf(
            DayOfWeek.MONDAY to Regex("\\b(monday|mon)\\b"),
            DayOfWeek.TUESDAY to Regex("\\b(tuesday|tue|tues)\\b"),
            DayOfWeek.WEDNESDAY to Regex("\\b(wednesday|wed)\\b"),
            DayOfWeek.THURSDAY to Regex("\\b(thursday|thu|thurs)\\b"),
            DayOfWeek.FRIDAY to Regex("\\b(friday|fri)\\b"),
            DayOfWeek.SATURDAY to Regex("\\b(saturday|sat)\\b"),
            DayOfWeek.SUNDAY to Regex("\\b(sunday|sun)\\b")
        )
        val matchedDayOfWeek = dayPairs.entries.firstOrNull { it.value.containsMatchIn(lower) }?.key

        when {
            lower.contains("parso") -> {
                targetDate = targetDate.plusDays(2)
            }
            lower.contains("tomorrow") || Regex("\\bkal\\b").containsMatchIn(lower) -> {
                targetDate = targetDate.plusDays(1)
            }
            matchedDayOfWeek != null -> {
                val candidateSameOrNext = targetDate.with(TemporalAdjusters.nextOrSame(matchedDayOfWeek))
                val candidateDateTime = ZonedDateTime.of(candidateSameOrNext, LocalTime.of(hour, minute), nowZdt.zone)
                targetDate = if (candidateDateTime.isAfter(nowZdt)) {
                    candidateSameOrNext
                } else {
                    targetDate.with(TemporalAdjusters.next(matchedDayOfWeek))
                }
            }
            lower.contains("next week") -> {
                targetDate = targetDate.plusWeeks(1)
            }
            lower.contains("next month") -> {
                targetDate = targetDate.plusMonths(1)
            }
        }

        if (hasConditional && !hasExplicitClock) {
            return nowZdt.plusMinutes(15).toInstant().toEpochMilli()
        }

        if (!hasExplicitClock && fallbackMillis != null) {
            return fallbackMillis
        }

        var candidateZdt = ZonedDateTime.of(targetDate, LocalTime.of(hour, minute), nowZdt.zone)
        if (!candidateZdt.isAfter(nowZdt)) {
            candidateZdt = when (recurrence.frequency) {
                RecurrenceFrequency.WEEKLY -> candidateZdt.plusWeeks(1)
                RecurrenceFrequency.MONTHLY -> candidateZdt.plusMonths(1)
                RecurrenceFrequency.YEARLY -> candidateZdt.plusYears(1)
                else -> candidateZdt.plusDays(1)
            }
        }
        return candidateZdt.toInstant().toEpochMilli()
    }

    private data class PlanBuildResult(
        val actionPlan: TaskActionPlan,
        val requiredIntegrations: List<String>
    )

    private fun buildActionPlanAndIntegrations(
        rawClause: String,
        lower: String,
        conditionalTrigger: ConditionalTriggerSpec?
    ): PlanBuildResult {
        val integrations = mutableListOf<String>()
        val permissions = mutableListOf("POST_NOTIFICATIONS", "SCHEDULE_EXACT_ALARM")
        var primaryToolId = "device_notification"
        var iconKey = "bell"
        var requiresUserApprovalBeforeSend = false
        var recipientLabel = ""

        when {
            conditionalTrigger != null -> {
                primaryToolId = "website_monitor"
                integrations.add(IntegrationRegistry.ID_WEBSITE_MONITOR)
                iconKey = "globe"
            }
            lower.contains("calendar") || lower.contains("meeting") || lower.contains("event") -> {
                primaryToolId = "google_calendar_event"
                integrations.add(IntegrationRegistry.ID_GOOGLE_CALENDAR)
                iconKey = "calendar"
            }
            lower.contains("gmail") || lower.contains("email") || lower.contains("mail") -> {
                val isSend = lower.contains("send ") || lower.contains("email to ")
                primaryToolId = "gmail_composer"
                requiresUserApprovalBeforeSend = isSend
                integrations.add(IntegrationRegistry.ID_GMAIL)
                iconKey = "mail"
                val toMatch = Regex("\\bto\\s+([a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+|\\w+(?:\\s+\\w+)?)").find(rawClause)
                if (toMatch != null) {
                    recipientLabel = toMatch.groupValues[1].trim()
                }
            }
            lower.contains("youtube") || lower.contains("video") || lower.contains("channel") -> {
                if (lower.contains("upload") || lower.contains("analytics") || lower.contains("youtube")) {
                    primaryToolId = "youtube_automation"
                    integrations.add(IntegrationRegistry.ID_YOUTUBE)
                } else {
                    primaryToolId = "document_generator"
                }
                iconKey = "video"
            }
            lower.contains("drive") || lower.contains("google doc") || lower.contains("save report to drive") -> {
                primaryToolId = "google_drive_export"
                integrations.add(IntegrationRegistry.ID_GOOGLE_DRIVE)
                iconKey = "folder"
            }
            lower.contains("whatsapp") -> {
                primaryToolId = "messaging_dispatch"
                integrations.add(IntegrationRegistry.ID_WHATSAPP)
                requiresUserApprovalBeforeSend = true
                iconKey = "message"
            }
            lower.contains("research") || lower.contains("news") || lower.contains("web") -> {
                primaryToolId = "web_research"
                integrations.add(IntegrationRegistry.ID_WEB_RESEARCH)
                iconKey = "globe"
            }
            lower.contains("prepare") || lower.contains("generate") || lower.contains("ideas") ||
                lower.contains("report") || lower.contains("summarize") || lower.contains("draft") ||
                lower.contains("review") || lower.contains("planning") -> {
                primaryToolId = "document_generator"
                iconKey = "sparkles"
            }
            else -> {
                primaryToolId = "device_notification"
                iconKey = "bell"
            }
        }

        val steps = buildWorkflowSteps(rawClause, lower, primaryToolId, conditionalTrigger)
        if (steps.any { it.toolId == "web_research" } && IntegrationRegistry.ID_WEB_RESEARCH !in integrations) {
            integrations.add(IntegrationRegistry.ID_WEB_RESEARCH)
        }
        if (steps.any { it.toolId == "google_drive_export" } && IntegrationRegistry.ID_GOOGLE_DRIVE !in integrations) {
            integrations.add(IntegrationRegistry.ID_GOOGLE_DRIVE)
        }

        val plan = TaskActionPlan(
            objective = cleanObjectiveTitle(rawClause),
            primaryToolId = primaryToolId,
            steps = steps,
            conditionalTrigger = conditionalTrigger,
            requiresUserApprovalBeforeSend = requiresUserApprovalBeforeSend,
            recipientLabel = recipientLabel,
            preparedContent = rawClause.trim(),
            requiredPermissions = permissions.distinct(),
            iconKey = iconKey
        )

        return PlanBuildResult(
            actionPlan = plan,
            requiredIntegrations = integrations.distinct()
        )
    }

    private fun buildWorkflowSteps(
        rawClause: String,
        lower: String,
        primaryToolId: String,
        conditionalTrigger: ConditionalTriggerSpec?
    ): List<WorkflowStepSpec> {
        val objective = cleanObjectiveTitle(rawClause)
        val hasMultiStepSignal = (lower.contains("research") && lower.contains("summarize")) ||
            (lower.contains("save") && lower.contains("notify")) ||
            lower.contains("then ") ||
            lower.contains("step 1") ||
            (lower.contains("prepare") && lower.contains("report"))

        if (conditionalTrigger != null) {
            return listOf(
                WorkflowStepSpec(
                    id = "step_1",
                    title = "Check website: ${conditionalTrigger.targetUrlOrService}",
                    toolId = "website_monitor",
                    inputQuery = conditionalTrigger.targetUrlOrService,
                    executionMode = WorkflowExecutionMode.SEQUENTIAL
                ),
                WorkflowStepSpec(
                    id = "step_2",
                    title = "Summarize detected changes with Spark AI",
                    toolId = "document_generator",
                    inputQuery = objective,
                    executionMode = WorkflowExecutionMode.SEQUENTIAL
                ),
                WorkflowStepSpec(
                    id = "step_3",
                    title = "Deliver notification with summary",
                    toolId = "device_notification",
                    inputQuery = objective,
                    executionMode = WorkflowExecutionMode.SEQUENTIAL
                )
            )
        }

        if (hasMultiStepSignal) {
            val steps = mutableListOf<WorkflowStepSpec>()
            var index = 1
            if (lower.contains("research") || lower.contains("fetch") || lower.contains("news")) {
                steps.add(
                    WorkflowStepSpec(
                        id = "step_${index++}",
                        title = "Research latest information",
                        toolId = "web_research",
                        inputQuery = objective,
                        executionMode = WorkflowExecutionMode.SEQUENTIAL
                    )
                )
            }
            steps.add(
                WorkflowStepSpec(
                    id = "step_${index++}",
                    title = "Generate structured AI summary & output",
                    toolId = "document_generator",
                    inputQuery = objective,
                    executionMode = WorkflowExecutionMode.SEQUENTIAL
                )
            )
            if (lower.contains("save") || lower.contains("note") || lower.contains("report")) {
                steps.add(
                    WorkflowStepSpec(
                        id = "step_${index++}",
                        title = "Save output to Spark AI notes",
                        toolId = "document_generator",
                        inputQuery = objective,
                        executionMode = WorkflowExecutionMode.SEQUENTIAL
                    )
                )
            }
            steps.add(
                WorkflowStepSpec(
                    id = "step_${index}",
                    title = "Notify user on completion",
                    toolId = "device_notification",
                    inputQuery = objective,
                    executionMode = WorkflowExecutionMode.SEQUENTIAL
                )
            )
            return steps
        }

        val toolTitle = IntegrationRegistry.getToolById(primaryToolId)?.title ?: "Execute Scheduled Task"
        return listOf(
            WorkflowStepSpec(
                id = "step_1",
                title = "$toolTitle: $objective",
                toolId = primaryToolId,
                inputQuery = objective,
                executionMode = WorkflowExecutionMode.SEQUENTIAL
            )
        )
    }

    internal fun cleanObjectiveTitle(raw: String): String {
        var cleaned = raw.trim()
        val prefixPatterns = listOf(
            Regex("^(?:please\\s+)?(?:can you\\s+|could you\\s+)?(?:remind me|schedule a task|schedule|set a reminder)\\s+", RegexOption.IGNORE_CASE),
            Regex("^(?:every|each)\\s+(?:day|week|month|year|morning|evening|night|monday|tuesday|wednesday|thursday|friday|saturday|sunday)(?:\\s+(?:morning|afternoon|evening|night))?(?:\\s+at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)?\\s*,?\\s*(?:to\\s+)?", RegexOption.IGNORE_CASE),
            Regex("^(?:tomorrow|today|tonight)\\s+(?:at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?\\s*)?(?:to\\s+)?", RegexOption.IGNORE_CASE),
            Regex("^(?:at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?\\s*)(?:tomorrow|today|tonight)?\\s*,?\\s*(?:to\\s+)?", RegexOption.IGNORE_CASE),
            Regex("^(?:in|after)\\s+(?:\\d+|one|two|three|four|five|ten|fifteen|thirty)\\s*(?:sec|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|day|days)\\s*,?\\s*(?:to\\s+|please\\s+)?", RegexOption.IGNORE_CASE)
        )
        for (regex in prefixPatterns) {
            cleaned = cleaned.replaceFirst(regex, "").trim()
        }
        val trailingTimePatterns = listOf(
            Regex("\\s+(?:every|each)\\s+(?:day|week|month|year|morning|evening|night|monday|tuesday|wednesday|thursday|friday|saturday|sunday)(?:\\s+at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)?\\.?$", RegexOption.IGNORE_CASE),
            Regex("\\s+(?:tomorrow|today|tonight)\\s+at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?\\.?$", RegexOption.IGNORE_CASE),
            Regex("\\s+at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?\\s*(?:tomorrow|today|tonight)?\\.?$", RegexOption.IGNORE_CASE),
            Regex("^to\\s+", RegexOption.IGNORE_CASE)
        )
        for (regex in trailingTimePatterns) {
            cleaned = cleaned.replaceFirst(regex, "").trim()
        }
        cleaned = cleaned.removeSuffix(".").trim()
        if (cleaned.isEmpty()) {
            cleaned = raw.trim().removeSuffix(".")
        }
        return cleaned.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            .take(120)
    }

    private fun buildHumanDescription(
        cleanTitle: String,
        scheduleType: ScheduleType,
        recurrence: RecurrenceSpec,
        actionPlan: TaskActionPlan,
        conditionalTrigger: ConditionalTriggerSpec?
    ): String {
        return when (scheduleType) {
            ScheduleType.CONDITIONAL -> {
                "Monitors ${conditionalTrigger?.targetUrlOrService ?: "target resource"} and summarizes updates automatically."
            }
            ScheduleType.MULTI_STEP_WORKFLOW -> {
                "Autonomous ${actionPlan.steps.size}-step workflow: ${actionPlan.steps.joinToString(" → ") { it.title.substringBefore(":") }}."
            }
            ScheduleType.RECURRING -> {
                "${recurrence.toSummaryLabel()} execution: $cleanTitle"
            }
            ScheduleType.ONE_TIME -> {
                val toolTitle = IntegrationRegistry.getToolById(actionPlan.primaryToolId)?.title ?: "Scheduled task"
                "$toolTitle — $cleanTitle"
            }
        }
    }
}
