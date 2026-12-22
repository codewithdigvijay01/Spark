package com.example.data.plugins

import android.content.Context
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Safety classification for plugin tool actions.
 * - READ: Reading emails, searching messages, viewing calendar events.
 * - WRITE: Creating drafts, modifying events, editing content.
 * - DESTRUCTIVE: Sending emails, deleting messages, deleting drafts, removing calendar events.
 */
enum class PluginActionSafetyLevel(val label: String) {
    READ("Read"),
    WRITE("Write"),
    DESTRUCTIVE("Destructive · Confirmation Required")
}

/**
 * Verified Gmail Draft item returned from Gmail API (`drafts.create` + `drafts.get` verification).
 * Creating a draft NEVER automatically sends it.
 */
data class GmailDraftRecord(
    val draftId: String,
    val messageId: String = "",
    val ownerId: String,
    val accountEmail: String,
    val recipient: String,
    val subject: String,
    val body: String,
    val replyToMessageId: String? = null,
    val status: String = "SAVED_IN_DRAFTS",
    val revision: Int = 1,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val gmailWebUrl: String = "https://mail.google.com/mail/u/0/#drafts"
)

/**
 * Verified Gmail Message item returned from Gmail REST API via Firebase Cloud Functions.
 */
data class GmailMessageRecord(
    val messageId: String,
    val threadId: String,
    val accountEmail: String,
    val senderName: String,
    val senderEmail: String,
    val recipientEmail: String,
    val subject: String,
    val dateHeader: String = "",
    val snippet: String,
    val bodyText: String,
    val isUnread: Boolean,
    val isImportant: Boolean,
    val attachmentNames: List<String> = emptyList(),
    val timestampEpochMs: Long
)

/**
 * Verified Google Calendar Event item returned from Google Calendar v3 API via Cloud Functions.
 */
data class CalendarEventRecord(
    val eventId: String,
    val ownerId: String,
    val accountEmail: String,
    val title: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMinutes: Int,
    val timeZoneId: String,
    val description: String,
    val attendees: List<String> = emptyList(),
    val recurrenceRule: String? = null,
    val status: String = "CONFIRMED",
    val linkedScheduleTaskId: String? = null,
    val calendarWebUrl: String = "https://calendar.google.com/calendar/u/0/r",
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Real Google Workspace client facade backed exclusively by [GoogleWorkspaceBackendClient]
 * (Firebase Cloud Functions -> Gmail v1 & Calendar v3 REST APIs).
 *
 * Contains NO seeded mock emails, NO fake drafts, NO fake events, and NO client-held Bearer tokens.
 */
object AutonomousWorkspaceStore {

    private const val PREFS_NAME = "spark_workspace_idempotency_v2"
    private const val KEY_IDEMPOTENCY_SET = "executed_idempotency_keys"

    private val _draftsFlow = MutableStateFlow<List<GmailDraftRecord>>(emptyList())
    val draftsFlow: StateFlow<List<GmailDraftRecord>> = _draftsFlow.asStateFlow()

    private val _eventsFlow = MutableStateFlow<List<CalendarEventRecord>>(emptyList())
    val eventsFlow: StateFlow<List<CalendarEventRecord>> = _eventsFlow.asStateFlow()

    @Suppress("UNUSED_PARAMETER")
    fun ensureInitialized(context: Context, accountEmail: String = "") {
        // Legacy no-op: no mock data or SharedPreferences inbox seeding is permitted.
    }

    fun clearSessionCaches() {
        _draftsFlow.value = emptyList()
        _eventsFlow.value = emptyList()
    }

    fun checkAndRecordIdempotencyKey(context: Context, key: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_IDEMPOTENCY_SET, emptySet()).orEmpty().toMutableSet()
        if (existing.contains(key)) return false
        if (existing.size > 200) {
            val trimmed = existing.toList().takeLast(120).toMutableSet()
            trimmed.add(key)
            prefs.edit().putStringSet(KEY_IDEMPOTENCY_SET, trimmed).apply()
        } else {
            existing.add(key)
            prefs.edit().putStringSet(KEY_IDEMPOTENCY_SET, existing).apply()
        }
        return true
    }

    // =========================================================================
    // REAL GMAIL OPERATIONS (Server-side Gmail v1 REST API via Cloud Functions)
    // =========================================================================

    suspend fun searchEmails(
        context: Context,
        ownerId: String,
        accountEmail: String,
        query: String
    ): List<GmailMessageRecord> = withContext(Dispatchers.IO) {
        val cleaned = query
            .replace(Regex("(?i)@gmail|\\b(gmail|email|emails|mail|search|check|find|latest)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val (_, results) = GoogleWorkspaceBackendClient.searchMessages(
            context = context,
            query = cleaned.ifBlank { "in:inbox" },
            maxResults = 6
        )
        com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.GMAIL,
                featureId = "gmail_read",
                title = "Read Gmail messages",
                summary = "Searched inbox for \"${cleaned.ifBlank { "in:inbox" }}\"",
                verifiedResult = "${results.size} thread(s)",
                isSuccess = true,
                reversibility = com.example.data.customize.ActionReversibility.CANNOT_UNDO,
                cannotUndoReason = "Read-only action"
            )
        )
        results
    }

    suspend fun summarizeLatestEmails(
        context: Context,
        ownerId: String,
        accountEmail: String,
        limit: Int = 5
    ): List<GmailMessageRecord> = withContext(Dispatchers.IO) {
        val (_, results) = GoogleWorkspaceBackendClient.summarizeInbox(
            context = context,
            query = "in:inbox",
            maxResults = limit
        )
        com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.GMAIL,
                featureId = "gmail_read",
                title = "Summarized Gmail inbox",
                summary = "Fetched latest $limit inbox messages",
                verifiedResult = "${results.size} message(s)",
                isSuccess = true,
                reversibility = com.example.data.customize.ActionReversibility.CANNOT_UNDO,
                cannotUndoReason = "Read-only action"
            )
        )
        results
    }

    suspend fun readEmailDetails(
        context: Context,
        ownerId: String,
        accountEmail: String,
        queryOrMessageId: String
    ): GmailMessageRecord? = withContext(Dispatchers.IO) {
        val trimmed = queryOrMessageId.trim()
        val looksLikeId = trimmed.matches(Regex("^[a-fA-F0-9]{10,32}$"))
        val msg = GoogleWorkspaceBackendClient.readMessage(
            context = context,
            messageId = if (looksLikeId) trimmed else null,
            query = if (!looksLikeId) trimmed.ifBlank { "in:inbox" } else null
        )
        com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.GMAIL,
                featureId = "gmail_read",
                title = "Read Gmail message",
                summary = msg.subject.ifBlank { "Message ${msg.messageId}" },
                verifiedResult = "Verified (${msg.senderEmail})",
                isSuccess = true,
                reversibility = com.example.data.customize.ActionReversibility.CANNOT_UNDO,
                cannotUndoReason = "Read-only action"
            )
        )
        msg
    }

    suspend fun createGmailDraft(
        context: Context,
        ownerId: String,
        accountEmail: String,
        recipient: String,
        subject: String,
        body: String,
        replyToMessageId: String? = null
    ): GmailDraftRecord = withContext(Dispatchers.IO) {
        val verified = GoogleWorkspaceBackendClient.createDraft(
            context = context,
            ownerId = ownerId,
            recipient = recipient,
            subject = subject,
            body = body,
            replyToMessageId = replyToMessageId
        )
        cacheVerifiedDraft(verified)
        if (verified.draftId.isNotBlank()) {
            com.example.data.customize.SparkActivityLogManager.recordEntry(
                context = context,
                entry = com.example.data.customize.SparkActivityLogEntry(
                    category = com.example.data.customize.ActivityLogCategory.GMAIL,
                    featureId = "gmail_draft",
                    title = "Created Gmail draft",
                    summary = "To ${verified.recipient.ifBlank { recipient }} · \"${verified.subject.ifBlank { subject }}\"",
                    verifiedResult = "Draft ${verified.draftId.take(10)}",
                    isSuccess = true,
                    reversibility = com.example.data.customize.ActionReversibility.REVERSIBLE,
                    undoPayloadJson = org.json.JSONObject().apply {
                        put("type", "gmail_draft")
                        put("draftId", verified.draftId)
                        put("accountEmail", verified.accountEmail.ifBlank { accountEmail })
                    }.toString()
                )
            )
        }
        verified
    }

    suspend fun fetchVerifiedDraft(
        context: Context,
        ownerId: String,
        draftId: String?
    ): GmailDraftRecord = withContext(Dispatchers.IO) {
        val verified = GoogleWorkspaceBackendClient.getDraft(
            context = context,
            ownerId = ownerId,
            draftId = draftId
        )
        cacheVerifiedDraft(verified)
        verified
    }

    suspend fun modifyGmailDraft(
        context: Context,
        ownerId: String,
        accountEmail: String,
        targetDraftId: String?,
        newRecipient: String,
        newSubject: String,
        newBody: String
    ): GmailDraftRecord = withContext(Dispatchers.IO) {
        val resolvedDraftId = targetDraftId?.takeIf { it.isNotBlank() }
            ?: getLatestActiveDraft(context)?.draftId
            ?: GoogleWorkspaceBackendClient.getDraft(context, ownerId, null).draftId
        val previousRevision = getDraftById(context, resolvedDraftId)?.revision ?: 1
        val updated = GoogleWorkspaceBackendClient.updateDraft(
            context = context,
            ownerId = ownerId,
            draftId = resolvedDraftId,
            recipient = newRecipient,
            subject = newSubject,
            body = newBody
        ).copy(revision = previousRevision + 1)
        cacheVerifiedDraft(updated)
        com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.GMAIL,
                featureId = "gmail_draft",
                title = "Updated Gmail draft",
                summary = "To $newRecipient · \"$newSubject\"",
                verifiedResult = "Draft ${updated.draftId.take(10)} (r${updated.revision})",
                isSuccess = true,
                reversibility = com.example.data.customize.ActionReversibility.REVERSIBLE,
                undoPayloadJson = org.json.JSONObject().apply {
                    put("type", "gmail_draft")
                    put("draftId", updated.draftId)
                    put("accountEmail", updated.accountEmail.ifBlank { accountEmail })
                }.toString()
            )
        )
        updated
    }

    suspend fun sendGmailDraftOrEmail(
        context: Context,
        ownerId: String,
        accountEmail: String,
        targetDraftId: String? = null,
        recipientOverride: String? = null,
        subjectOverride: String? = null,
        bodyOverride: String? = null
    ): GmailDraftRecord = withContext(Dispatchers.IO) {
        val cachedDraft = targetDraftId?.let { getDraftById(context, it) } ?: getLatestActiveDraft(context)
        val resp = GoogleWorkspaceBackendClient.sendDraftOrEmail(
            context = context,
            draftId = cachedDraft?.draftId,
            recipient = recipientOverride ?: cachedDraft?.recipient,
            subject = subjectOverride ?: cachedDraft?.subject,
            body = bodyOverride ?: cachedDraft?.body
        )
        val sentId = resp.optString("sentMessageId").ifBlank { cachedDraft?.draftId.orEmpty() }
        val sentRecord = (cachedDraft ?: GmailDraftRecord(
            draftId = sentId,
            messageId = sentId,
            ownerId = ownerId,
            accountEmail = resp.optString("accountEmail", accountEmail),
            recipient = recipientOverride.orEmpty(),
            subject = subjectOverride ?: "Email",
            body = bodyOverride.orEmpty()
        )).copy(
            draftId = cachedDraft?.draftId ?: sentId,
            messageId = sentId,
            status = "SENT",
            updatedAtEpochMs = System.currentTimeMillis()
        )
        _draftsFlow.value = _draftsFlow.value.filterNot { it.draftId == sentRecord.draftId }
        com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.GMAIL,
                featureId = "gmail_send",
                title = "Sent Gmail message",
                summary = "To ${sentRecord.recipient} · \"${sentRecord.subject}\"",
                verifiedResult = "Sent (${sentId.take(10)})",
                isSuccess = true,
                reversibility = com.example.data.customize.ActionReversibility.CANNOT_UNDO,
                cannotUndoReason = "Sent mail can't be undone"
            )
        )
        sentRecord
    }

    suspend fun deleteGmailDraft(
        context: Context,
        targetDraftId: String? = null
    ): GmailDraftRecord = withContext(Dispatchers.IO) {
        val existing = targetDraftId?.let { getDraftById(context, it) }
            ?: getLatestActiveDraft(context)
            ?: throw GoogleApiException(404, "DRAFT_NOT_FOUND", "No saved Gmail draft found to delete.")
        GoogleWorkspaceBackendClient.deleteDraft(context, existing.draftId)
        _draftsFlow.value = _draftsFlow.value.filterNot { it.draftId == existing.draftId }
        existing.copy(status = "DELETED", updatedAtEpochMs = System.currentTimeMillis())
    }

    @Suppress("UNUSED_PARAMETER")
    fun removeGmailDraftLocally(context: Context, draftId: String) {
        _draftsFlow.value = _draftsFlow.value.filterNot { it.draftId == draftId }
    }

    @Suppress("UNUSED_PARAMETER")
    fun removeCalendarEventLocally(context: Context, eventId: String) {
        _eventsFlow.value = _eventsFlow.value.filterNot { it.eventId == eventId }
    }

    suspend fun deleteGmailMessage(
        context: Context,
        ownerId: String,
        accountEmail: String,
        queryOrMessageId: String
    ): GmailMessageRecord = withContext(Dispatchers.IO) {
        val matched = readEmailDetails(context, ownerId, accountEmail, queryOrMessageId)
            ?: throw GoogleApiException(404, "MESSAGE_NOT_FOUND", "No matching Gmail message found.")
        GoogleWorkspaceBackendClient.deleteMessage(context, matched.messageId)
        matched
    }

    @Suppress("UNUSED_PARAMETER")
    fun getLatestActiveDraft(context: Context): GmailDraftRecord? {
        return _draftsFlow.value.firstOrNull { it.status == "SAVED_IN_DRAFTS" }
    }

    @Suppress("UNUSED_PARAMETER")
    fun getDraftById(context: Context, draftId: String): GmailDraftRecord? {
        return _draftsFlow.value.firstOrNull { it.draftId == draftId }
    }

    private fun cacheVerifiedDraft(record: GmailDraftRecord) {
        val updated = listOf(record) + _draftsFlow.value.filterNot { it.draftId == record.draftId }
        _draftsFlow.value = updated.take(25)
    }

    // =========================================================================
    // REAL GOOGLE CALENDAR OPERATIONS (Server-side Calendar v3 via Cloud Functions)
    // =========================================================================

    suspend fun listCalendarEvents(
        context: Context,
        ownerId: String,
        accountEmail: String
    ): List<CalendarEventRecord> = withContext(Dispatchers.IO) {
        val (_, events) = GoogleWorkspaceBackendClient.listCalendarEvents(
            context = context,
            ownerId = ownerId,
            maxResults = 10
        )
        _eventsFlow.value = events
        events
    }

    suspend fun searchCalendarEvents(
        context: Context,
        ownerId: String,
        accountEmail: String,
        query: String
    ): List<CalendarEventRecord> = withContext(Dispatchers.IO) {
        val cleaned = query
            .replace(Regex("(?i)@google\\s*calendar|@calendar|google calendar|calendar|search|find|events?"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val (_, events) = GoogleWorkspaceBackendClient.searchCalendarEvents(
            context = context,
            ownerId = ownerId,
            query = cleaned,
            maxResults = 10
        )
        events
    }

    suspend fun checkCalendarAvailability(
        context: Context,
        ownerId: String,
        accountEmail: String,
        proposedStartEpochMs: Long,
        durationMinutes: Int = 45
    ): Pair<Boolean, List<CalendarEventRecord>> = withContext(Dispatchers.IO) {
        val proposedEnd = proposedStartEpochMs + durationMinutes * 60_000L
        val upcoming = listCalendarEvents(context, ownerId, accountEmail)
        val conflicts = upcoming.filter { ev ->
            ev.startEpochMs < proposedEnd && ev.endEpochMs > proposedStartEpochMs
        }
        (conflicts.isEmpty()) to conflicts
    }

    suspend fun createCalendarEvent(
        context: Context,
        ownerId: String,
        accountEmail: String,
        title: String,
        startEpochMs: Long,
        durationMinutes: Int = 45,
        description: String = "",
        attendees: List<String> = emptyList(),
        recurrenceRule: String? = null
    ): CalendarEventRecord = withContext(Dispatchers.IO) {
        val created = GoogleWorkspaceBackendClient.createCalendarEvent(
            context = context,
            ownerId = ownerId,
            title = title,
            startEpochMs = startEpochMs,
            durationMinutes = durationMinutes,
            description = description,
            attendees = attendees,
            recurrenceRule = recurrenceRule
        )
        _eventsFlow.value = listOf(created) + _eventsFlow.value.filterNot { it.eventId == created.eventId }
        if (created.eventId.isNotBlank()) {
            com.example.data.customize.SparkActivityLogManager.recordEntry(
                context = context,
                entry = com.example.data.customize.SparkActivityLogEntry(
                    category = com.example.data.customize.ActivityLogCategory.CALENDAR,
                    featureId = "calendar_event",
                    title = "Created Calendar event",
                    summary = "${created.title} (${durationMinutes}m)",
                    verifiedResult = "Confirmed",
                    isSuccess = true,
                    reversibility = com.example.data.customize.ActionReversibility.REVERSIBLE,
                    undoPayloadJson = org.json.JSONObject().apply {
                        put("type", "calendar_event")
                        put("eventId", created.eventId)
                    }.toString()
                )
            )
        }
        created
    }

    suspend fun modifyCalendarEvent(
        context: Context,
        ownerId: String,
        accountEmail: String,
        targetQueryOrEventId: String,
        newTitle: String? = null,
        newStartEpochMs: Long? = null,
        newDurationMinutes: Int? = null,
        newDescription: String? = null
    ): CalendarEventRecord = withContext(Dispatchers.IO) {
        val existing = _eventsFlow.value.firstOrNull {
            it.eventId.equals(targetQueryOrEventId.trim(), ignoreCase = true) ||
                it.title.contains(targetQueryOrEventId.trim(), ignoreCase = true)
        } ?: searchCalendarEvents(context, ownerId, accountEmail, targetQueryOrEventId).firstOrNull()
            ?: listCalendarEvents(context, ownerId, accountEmail).firstOrNull()
            ?: throw GoogleApiException(404, "EVENT_NOT_FOUND", "No Google Calendar event found matching '$targetQueryOrEventId'.")

        val updated = GoogleWorkspaceBackendClient.updateCalendarEvent(
            context = context,
            ownerId = ownerId,
            eventId = existing.eventId,
            title = newTitle,
            startEpochMs = newStartEpochMs,
            durationMinutes = newDurationMinutes,
            description = newDescription
        )
        _eventsFlow.value = listOf(updated) + _eventsFlow.value.filterNot { it.eventId == updated.eventId }
        com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.CALENDAR,
                featureId = "calendar_event",
                title = "Updated Calendar event",
                summary = updated.title,
                verifiedResult = "Updated",
                isSuccess = true,
                reversibility = com.example.data.customize.ActionReversibility.CANNOT_UNDO,
                cannotUndoReason = "Event update"
            )
        )
        updated
    }

    suspend fun deleteCalendarEvent(
        context: Context,
        ownerId: String,
        accountEmail: String,
        targetQueryOrEventId: String
    ): CalendarEventRecord = withContext(Dispatchers.IO) {
        val existing = _eventsFlow.value.firstOrNull {
            it.eventId.equals(targetQueryOrEventId.trim(), ignoreCase = true) ||
                it.title.contains(targetQueryOrEventId.trim(), ignoreCase = true)
        } ?: searchCalendarEvents(context, ownerId, accountEmail, targetQueryOrEventId).firstOrNull()
            ?: listCalendarEvents(context, ownerId, accountEmail).firstOrNull()
            ?: throw GoogleApiException(404, "EVENT_NOT_FOUND", "No active Google Calendar event found matching '$targetQueryOrEventId'.")

        GoogleWorkspaceBackendClient.deleteCalendarEvent(context, existing.eventId)
        _eventsFlow.value = _eventsFlow.value.filterNot { it.eventId == existing.eventId }
        com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.CALENDAR,
                featureId = "calendar_event",
                title = "Deleted Calendar event",
                summary = existing.title,
                verifiedResult = "Deleted",
                isSuccess = true,
                reversibility = com.example.data.customize.ActionReversibility.CANNOT_UNDO,
                cannotUndoReason = "Deleted event can't be undone"
            )
        )
        existing.copy(status = "CANCELLED", updatedAtEpochMs = System.currentTimeMillis())
    }

    // =========================================================================
    // REAL GOOGLE DRIVE OPERATIONS (Drive v3 REST API)
    // =========================================================================

    suspend fun searchDriveFiles(
        context: Context,
        query: String,
        maxResults: Int = 10
    ): Pair<String, List<DriveFileRecord>> = withContext(Dispatchers.IO) {
        val cleaned = query
            .replace(Regex("(?i)@drive|@google\\s*drive|google drive|drive|search|find|files?|my"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        GoogleWorkspaceBackendClient.searchDriveFiles(
            context = context,
            query = cleaned,
            maxResults = maxResults
        )
    }

    // =========================================================================
    // Natural Date/Time Parser for Hindi / Hinglish / English Conversations
    // =========================================================================

    fun parseNaturalDateTimeEpochMs(query: String): Pair<Long?, Boolean> {
        val lower = query.lowercase(Locale.US)
        val cal = Calendar.getInstance()
        val nowMs = cal.timeInMillis

        val hasTomorrow = lower.contains("tomorrow") || lower.contains("kal")
        val hasToday = lower.contains("today") || lower.contains("aaj")
        val hasDayAfter = lower.contains("parso") || lower.contains("day after tomorrow")

        val timeRegex = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje|bje)?\b""")
        val matches = timeRegex.findAll(lower).toList()
        var matchedHour: Int? = null
        var matchedMinute = 0
        var explicitMeridiem: String? = null

        for (m in matches) {
            val num = m.groupValues[1].toIntOrNull() ?: continue
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val mer = m.groupValues[3]
            if (mer.isNotBlank() || m.groupValues[2].isNotBlank() || lower.contains("subah") || lower.contains("shaam") || lower.contains("dopahar")) {
                if (num in 1..23) {
                    matchedHour = num
                    matchedMinute = min.coerceIn(0, 59)
                    explicitMeridiem = mer
                    break
                }
            }
        }

        if (matchedHour == null && !hasTomorrow && !hasToday && !hasDayAfter) {
            return null to false
        }

        if (hasDayAfter) {
            cal.add(Calendar.DAY_OF_YEAR, 2)
        } else if (hasTomorrow) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val hour24 = when {
            matchedHour == null -> 10
            explicitMeridiem == "pm" && matchedHour in 1..11 -> matchedHour + 12
            explicitMeridiem == "am" && matchedHour == 12 -> 0
            (lower.contains("shaam") || lower.contains("evening") || lower.contains("afternoon") || lower.contains("dopahar")) && matchedHour in 1..7 -> matchedHour + 12
            else -> matchedHour
        }

        cal.set(Calendar.HOUR_OF_DAY, hour24.coerceIn(0, 23))
        cal.set(Calendar.MINUTE, matchedMinute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        if (cal.timeInMillis <= nowMs && !hasTomorrow && !hasDayAfter) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        return cal.timeInMillis to (matchedHour != null)
    }

    fun computeTomorrowAtHourEpochMs(hour24: Int, minute: Int): Long {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, 1)
        cal.set(Calendar.HOUR_OF_DAY, hour24)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
