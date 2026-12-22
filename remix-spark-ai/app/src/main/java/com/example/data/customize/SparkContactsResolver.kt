package com.example.data.customize

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.gemini.ConversationTurn
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class ContactsAccessState(
    val isOptedIn: Boolean = false,
    val hasPermission: Boolean = false,
    val permissionDeniedNeedsSettings: Boolean = false
) {
    val isConnected: Boolean
        get() = isOptedIn && hasPermission
}

data class MatchedContactEntry(
    val contactId: String,
    val displayName: String,
    val email: String? = null,
    val phoneNumber: String? = null
)

sealed interface EmailContactLookupResult {
    data object NotConnected : EmailContactLookupResult
    data object NoTargetNameInQuery : EmailContactLookupResult
    data class SingleMatch(val contact: MatchedContactEntry) : EmailContactLookupResult
    data class MultipleMatches(
        val queryName: String,
        val candidates: List<MatchedContactEntry>
    ) : EmailContactLookupResult
    data class NotFound(val queryName: String) : EmailContactLookupResult
}

sealed interface CallCommandResolution {
    data object NotACallCommand : CallCommandResolution
    data object ContactsNotConnected : CallCommandResolution
    data class MissingPronounReferent(val pronounUsed: String) : CallCommandResolution
    data class ReadyToDial(val contact: MatchedContactEntry) : CallCommandResolution
    data class DirectNumberDial(val rawNumber: String) : CallCommandResolution
    data class MultipleMatches(
        val targetName: String,
        val candidates: List<MatchedContactEntry>
    ) : CallCommandResolution
    data class NotFound(val targetName: String) : CallCommandResolution
}

/**
 * Privacy-first Contacts helper for Spark AI:
 * - Never bulk-reads or uploads the user's contacts list.
 * - Executes parameterized on-device `ContactsContract` queries filtered strictly by target name
 *   and returns ONLY the matched entry's `(displayName, email, phoneNumber)`.
 * - Supports `"mail <Name>"` email recipient lookup and Jarvis-style `"call <Name>"` / `"call him"`
 *   actions via safe `Intent.ACTION_DIAL` (no `CALL_PHONE` permission).
 */
object SparkContactsResolver {

    private const val TAG = "SparkContactsResolver"
    private const val PREFS_NAME = "spark_customize_contacts_v1"
    private const val KEY_OPTED_IN = "contacts_access_enabled"
    private const val KEY_DENIED_NEEDS_SETTINGS = "contacts_denied_needs_settings"
    private const val MAX_RETURNED_CANDIDATES = 5

    private val _state = MutableStateFlow(ContactsAccessState())
    val state: StateFlow<ContactsAccessState> = _state.asStateFlow()

    fun hasReadContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshState(context: Context): ContactsAccessState {
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasPerm = hasReadContactsPermission(appCtx)
        // If user just granted permission after requesting, opt-in flag stays true;
        // if permission was revoked externally, clear connected state.
        val optedIn = prefs.getBoolean(KEY_OPTED_IN, false) && hasPerm
        if (prefs.getBoolean(KEY_OPTED_IN, false) && !hasPerm) {
            prefs.edit().putBoolean(KEY_OPTED_IN, false).apply()
        }
        val deniedSettings = prefs.getBoolean(KEY_DENIED_NEEDS_SETTINGS, false) && !hasPerm
        val next = ContactsAccessState(
            isOptedIn = optedIn,
            hasPermission = hasPerm,
            permissionDeniedNeedsSettings = deniedSettings
        )
        _state.value = next
        return next
    }

    fun markConnected(context: Context) {
        val appCtx = context.applicationContext ?: context
        val hasPerm = hasReadContactsPermission(appCtx)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OPTED_IN, hasPerm)
            .apply {
                if (hasPerm) putBoolean(KEY_DENIED_NEEDS_SETTINGS, false)
            }
            .apply()
        refreshState(appCtx)
    }

    fun disconnect(context: Context) {
        val appCtx = context.applicationContext ?: context
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OPTED_IN, false)
            .apply()
        refreshState(appCtx)
    }

    fun markPermissionDenied(context: Context, needsSettingsHint: Boolean) {
        val appCtx = context.applicationContext ?: context
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OPTED_IN, false)
            .putBoolean(KEY_DENIED_NEEDS_SETTINGS, needsSettingsHint)
            .apply()
        refreshState(appCtx)
    }

    /**
     * Extracts a recipient name from commands such as:
     * - "mail Rahul"
     * - "send an email to Priya Sharma about tomorrow"
     * - "Rahul ko mail karo"
     */
    fun extractTargetNameForMailCommand(rawQuery: String): String? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null

        val patterns = listOf(
            Regex("""(?i)\b(?:e-?mail|mail|draft(?:\s+an?)?\s+(?:e-?mail|mail))\s+(?:to\s+)?([a-zA-Z][a-zA-Z .'-]{1,40}?)(?=\s+(?:about|regarding|for|ki|ka|ke|ko|saying|that|with|subject|on|at)\b|$|[.,!?])"""),
            Regex("""(?i)\bsend\s+(?:an?\s+)?(?:e-?mail|mail)\s+to\s+([a-zA-Z][a-zA-Z .'-]{1,40}?)(?=\s+(?:about|regarding|for|saying|that|with|subject|on|at)\b|$|[.,!?])"""),
            Regex("""(?i)\b([a-zA-Z][a-zA-Z .'-]{1,35}?)\s+ko\s+(?:e-?mail|mail)\s+(?:bhej|kar|likh|send|draft)""")
        )

        val stopWords = setOf(
            "me", "my", "you", "your", "inbox", "draft", "drafts", "message", "messages",
            "him", "her", "them", "someone", "anyone", "team", "it", "this", "that", "latest",
            "unread", "important", "reply", "summary", "check", "read", "gmail"
        )

        for (pattern in patterns) {
            val match = pattern.find(trimmed) ?: continue
            val candidate = match.groupValues.getOrNull(1)
                ?.trim()
                ?.replace(Regex("""^(?:to|mr|mrs|ms|dr)\s+""", RegexOption.IGNORE_CASE), "")
                ?.trim()
                ?: continue
            val firstWordLower = candidate.substringBefore(" ").lowercase(Locale.US)
            if (candidate.length >= 2 && firstWordLower !in stopWords && !candidate.contains("@")) {
                return candidate
            }
        }
        return null
    }

    /**
     * Resolves email recipient(s) strictly by filtering `ContactsContract` on [rawQuery]'s named person.
     */
    suspend fun lookupEmailForMailCommand(
        context: Context,
        rawQuery: String,
        historyTurns: List<ConversationTurn> = emptyList()
    ): EmailContactLookupResult = withContext(Dispatchers.IO) {
        val pronounResolvedName = if (Regex("""(?i)\b(?:mail|email)\s+(?:him|her|them)\b""").containsMatchIn(rawQuery)) {
            resolveRecentPersonFromHistory(historyTurns)
        } else {
            null
        }
        val targetName = pronounResolvedName ?: extractTargetNameForMailCommand(rawQuery)
            ?: return@withContext EmailContactLookupResult.NoTargetNameInQuery

        if (!refreshState(context).isConnected) {
            return@withContext EmailContactLookupResult.NotConnected
        }

        val matches = queryMatchedContacts(
            context = context,
            nameQuery = targetName,
            requireEmail = true,
            requirePhone = false
        )

        when {
            matches.isEmpty() -> EmailContactLookupResult.NotFound(targetName)
            matches.size == 1 -> EmailContactLookupResult.SingleMatch(matches.first())
            else -> {
                val exact = matches.filter { it.displayName.equals(targetName, ignoreCase = true) }
                if (exact.size == 1) {
                    EmailContactLookupResult.SingleMatch(exact.first())
                } else {
                    EmailContactLookupResult.MultipleMatches(targetName, matches)
                }
            }
        }
    }

    /**
     * Parses Jarvis-style call commands ("call Rahul", "call him", "dial Mom", "Rahul ko call karo")
     * while avoiding false positives on programming/general English phrases ("what is a function call").
     */
    fun extractCallTargetPhrase(rawQuery: String): String? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)

        // Guard against technical / idiomatic false positives
        val nonPhonePhrases = listOf(
            "function call",
            "method call",
            "api call",
            "system call",
            "call stack",
            "call back",
            "callback",
            "so-called",
            "so called",
            "call center",
            "call it ",
            "what do you call",
            "how to call"
        )
        if (nonPhonePhrases.any { lower.contains(it) }) return null

        val patterns = listOf(
            // "call Rahul", "please call Rahul Sharma", "jarvis call him", "dial +919876543210", "ring Mom"
            Regex("""(?i)^(?:hey\s+spark[,\s]+|spark[,\s]+|jarvis[,\s]+|ok\s+spark[,\s]+|please\s+|can\s+you\s+|could\s+you\s+)?(?:place\s+a\s+call\s+to|make\s+a\s+call\s+to|give\s+a\s+call\s+to|call|dial|ring|phone)\s+([+\d][+\d\s()-]{5,20}|[a-zA-Z][a-zA-Z .'-]{1,40}?)(?:\s+(?:now|please|right\s+now|quickly|on\s+phone|ko))?[.!?]*$"""),
            // Hinglish: "Rahul ko call karo", "usko call lagao", "Mom ko phone karo"
            Regex("""(?i)\b([a-zA-Z][a-zA-Z .'-]{1,35}?)\s+(?:ko|ke\s+paas)\s+(?:call|phone|ring|dial)\s+(?:karo|kar|kar\s+do|laga|lagao|lagaa|kijiye)\b"""),
            // Inline command: "can you call Rahul now", "go ahead and call him"
            Regex("""(?i)\b(?:call|dial|ring)\s+(him|her|them|[A-Z][a-zA-Z.'-]+(?:\s+[A-Z][a-zA-Z.'-]+){0,2})\b(?:\s+(?:now|please|right\s+now))?""")
        )

        val blockedTargets = setOf(
            "me", "you", "it", "this", "that", "today", "tomorrow", "back", "attention",
            "action", "order", "meeting", "home", "help", "support", "service"
        )

        for (pattern in patterns) {
            val match = pattern.find(trimmed) ?: continue
            val captured = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (captured.isBlank()) continue
            val lowerCap = captured.lowercase(Locale.US)
            if (lowerCap in blockedTargets) continue
            return captured
        }
        return null
    }

    suspend fun resolveCallCommand(
        context: Context,
        userQuery: String,
        historyTurns: List<ConversationTurn>
    ): CallCommandResolution = withContext(Dispatchers.IO) {
        val rawTarget = extractCallTargetPhrase(userQuery) ?: return@withContext CallCommandResolution.NotACallCommand

        // Direct phone number dialed explicitly (e.g., "call +91 9876543210")
        val digitsCount = rawTarget.count { it.isDigit() }
        if (digitsCount >= 6 && rawTarget.all { it.isDigit() || it in setOf('+', '-', ' ', '(', ')') }) {
            return@withContext CallCommandResolution.DirectNumberDial(sanitizeDialNumber(rawTarget))
        }

        val lowerTarget = rawTarget.lowercase(Locale.US)
        val isPronoun = lowerTarget in setOf("him", "her", "them", "usko", "use", "unhe", "inko")
        val resolvedName = if (isPronoun) {
            resolveRecentPersonFromHistory(historyTurns)
                ?: return@withContext CallCommandResolution.MissingPronounReferent(rawTarget)
        } else {
            rawTarget
        }

        if (!refreshState(context).isConnected) {
            return@withContext CallCommandResolution.ContactsNotConnected
        }

        val matches = queryMatchedContacts(
            context = context,
            nameQuery = resolvedName,
            requireEmail = false,
            requirePhone = true
        )

        when {
            matches.isEmpty() -> CallCommandResolution.NotFound(resolvedName)
            matches.size == 1 -> CallCommandResolution.ReadyToDial(matches.first())
            else -> {
                val exact = matches.filter { it.displayName.equals(resolvedName, ignoreCase = true) }
                if (exact.size == 1) {
                    CallCommandResolution.ReadyToDial(exact.first())
                } else {
                    CallCommandResolution.MultipleMatches(resolvedName, matches)
                }
            }
        }
    }

    /**
     * Extracts the most recently referenced person name from prior chat turns so `"call him"` / `"call her"`
     * resolves naturally to the contact discussed in the conversation (e.g., `"mail Rahul"` -> `"call him"`).
     */
    fun resolveRecentPersonFromHistory(historyTurns: List<ConversationTurn>): String? {
        val recentWithoutCurrent = if (historyTurns.size > 1) historyTurns.dropLast(1).takeLast(6) else emptyList()
        for (turn in recentWithoutCurrent.asReversed()) {
            val text = turn.text
            if (text.isBlank()) continue

            // Check prior mail/call commands first
            extractTargetNameForMailCommand(text)?.let { return it }
            extractCallTargetPhrase(text)?.let { candidate ->
                if (candidate.lowercase(Locale.US) !in setOf("him", "her", "them")) {
                    return candidate
                }
            }

            // Look for structured name cues like "To: Rahul Sharma", "From: Priya", "Dialing Rahul", "contact Rahul"
            val structuredCue = Regex(
                """(?i)(?:to|from|contact|dialing|calling|reached out to|regarding)\s*:?\s*([A-Z][a-zA-Z.'-]+(?:\s+[A-Z][a-zA-Z.'-]+)?)"""
            ).find(text)?.groupValues?.getOrNull(1)?.trim()
            if (!structuredCue.isNullOrBlank() && structuredCue.lowercase(Locale.US) !in setOf("spark", "gmail", "team", "user")) {
                return structuredCue
            }

            // Look for capitalized person-like names in conversational sentences ("Who is Rahul?", "Tell me about Neha")
            val nonPersonWords = setOf(
                "Spark", "Google", "Gmail", "Android", "Calendar", "Draft", "Subject", "Best", "Hello", "Please",
                "Yes", "No", "Sure", "Okay", "What", "Who", "When", "Where", "Why", "How", "The", "This", "That",
                "Friday", "Monday", "Tuesday", "Wednesday", "Thursday", "Saturday", "Sunday", "Today", "Tomorrow"
            )
            val capitalizedMatch = Regex("""\b([A-Z][a-z]{2,20}(?:\s+[A-Z][a-z]{2,20})?)\b""")
                .findAll(text)
                .map { it.groupValues[1] }
                .firstOrNull { candidate ->
                    candidate.split(" ").all { word -> word !in nonPersonWords }
                }
            if (!capitalizedMatch.isNullOrBlank()) {
                return capitalizedMatch
            }
        }
        return null
    }

    /**
     * Public filtered lookup used by AI phone-control calls (`CALL_PHONE` + `READ_CONTACTS`).
     * Never bulk-reads contacts; filters strictly by [nameQuery] on-device.
     */
    fun queryPhoneContactsByName(
        context: Context,
        nameQuery: String
    ): List<MatchedContactEntry> = queryMatchedContacts(
        context = context,
        nameQuery = nameQuery,
        requireEmail = false,
        requirePhone = true
    )

    /**
     * Queries `ContactsContract` strictly filtered by [nameQuery] using parameterized SQL LIKE args.
     * Returns only up to [MAX_RETURNED_CANDIDATES] entries with matching name / email / phone.
     * Never reads or uploads the entire contacts list.
     */
    private fun queryMatchedContacts(
        context: Context,
        nameQuery: String,
        requireEmail: Boolean,
        requirePhone: Boolean
    ): List<MatchedContactEntry> {
        val cleanName = nameQuery.trim()
        if (cleanName.length < 2 || !hasReadContactsPermission(context)) return emptyList()

        val resolver = context.contentResolver
        val likeArg = "%$cleanName%"
        val byContactId = LinkedHashMap<String, MatchedContactEntry>()

        if (!requirePhone) {
            // Query matching Email rows first
            try {
                val projection = arrayOf(
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Email.ADDRESS
                )
                val selection = "${ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY} LIKE ?"
                resolver.query(
                    ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    projection,
                    selection,
                    arrayOf(likeArg),
                    "${ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY} ASC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY)
                    val emailIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
                    while (cursor.moveToNext() && byContactId.size < MAX_RETURNED_CANDIDATES) {
                        val cid = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                        val email = if (emailIdx >= 0) cursor.getString(emailIdx)?.trim().orEmpty() else ""
                        if (cid.isNotBlank() && name.isNotBlank() && email.contains("@")) {
                            val existing = byContactId[cid]
                            byContactId[cid] = existing?.copy(email = existing.email ?: email)
                                ?: MatchedContactEntry(contactId = cid, displayName = name, email = email)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Filtered email contact query failed", e)
            }
        }

        if (!requireEmail) {
            // Query matching Phone rows
            try {
                val projection = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                )
                val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} LIKE ?"
                resolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    selection,
                    arrayOf(likeArg),
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                    val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (cursor.moveToNext() && byContactId.size < MAX_RETURNED_CANDIDATES) {
                        val cid = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                        val phone = if (phoneIdx >= 0) cursor.getString(phoneIdx)?.trim().orEmpty() else ""
                        val sanitized = sanitizeDialNumber(phone)
                        if (cid.isNotBlank() && name.isNotBlank() && sanitized.length >= 3) {
                            val existing = byContactId[cid]
                            byContactId[cid] = existing?.copy(phoneNumber = existing.phoneNumber ?: phone)
                                ?: MatchedContactEntry(contactId = cid, displayName = name, phoneNumber = phone)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Filtered phone contact query failed", e)
            }
        }

        return byContactId.values
            .filter { entry ->
                (!requireEmail || !entry.email.isNullOrBlank()) &&
                    (!requirePhone || !entry.phoneNumber.isNullOrBlank())
            }
            .sortedByDescending { entry ->
                when {
                    entry.displayName.equals(cleanName, ignoreCase = true) -> 3
                    entry.displayName.startsWith(cleanName, ignoreCase = true) -> 2
                    else -> 1
                }
            }
            .take(MAX_RETURNED_CANDIDATES)
    }

    fun sanitizeDialNumber(raw: String): String {
        val cleaned = buildString {
            raw.trim().forEachIndexed { index, ch ->
                if (ch.isDigit() || (ch == '+' && index == 0)) {
                    append(ch)
                }
            }
        }
        return cleaned
    }

    fun buildDialIntent(phoneNumber: String): Intent {
        val clean = sanitizeDialNumber(phoneNumber)
        return Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchDialer(context: Context, phoneNumber: String): Boolean {
        val clean = sanitizeDialNumber(phoneNumber)
        if (clean.length < 3) return false
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to launch phone dialer", e)
            false
        }
    }
}
