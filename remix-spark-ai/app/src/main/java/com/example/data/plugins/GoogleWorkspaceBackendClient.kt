package com.example.data.plugins

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import com.example.data.schedule.ScheduledTaskItem
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class GoogleApiException(
    val httpStatus: Int,
    val errorCode: String,
    override val message: String,
    val missingScope: String? = null
) : IOException(message) {
    val requiresReauth: Boolean
        get() = httpStatus == 401 ||
            errorCode == "REAUTH_REQUIRED" ||
            errorCode == "RECONNECT_NEEDED" ||
            errorCode == "NOT_CONNECTED"

    val isInsufficientScope: Boolean
        get() = httpStatus == 403 || errorCode == "INSUFFICIENT_SCOPE"

    val isRateLimited: Boolean
        get() = httpStatus == 429 || errorCode == "RATE_LIMITED"

    val isOfflineOrNetworkError: Boolean
        get() = errorCode == "OFFLINE" || errorCode == "NETWORK_ERROR"
}

data class RemoteGoogleConnectionStatus(
    val integrationId: String,
    val email: String,
    val displayName: String,
    val grantedScopes: List<String>,
    val connected: Boolean,
    val healthStatus: String,
    val updatedAt: Long
)

data class DriveFileRecord(
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedTime: String,
    val webViewLink: String,
    val sizeBytes: Long
)

/**
 * Direct HTTPS REST client for Gmail, Google Calendar, Google Drive, and OAuth revocation.
 *
 * Uses short-lived in-memory OAuth access tokens obtained exclusively via Play Services
 * `Identity.getAuthorizationClient` (`GooglePluginAuthManager`), never touching any backend
 * proxy or Cloud Functions and never storing or logging tokens.
 */
object GoogleWorkspaceBackendClient {

    private const val GMAIL_BASE = "https://gmail.googleapis.com/gmail/v1/users/me"
    private const val CALENDAR_BASE = "https://www.googleapis.com/calendar/v3"
    private const val DRIVE_BASE = "https://www.googleapis.com/drive/v3"
    private const val OAUTH_REVOKE_URL = "https://oauth2.googleapis.com/revoke"
    private const val OAUTH_TOKENINFO_URL = "https://www.googleapis.com/oauth2/v3/tokeninfo"
    private const val TIMEOUT_MS = 18_000

    internal data class RawHttpResponse(
        val statusCode: Int,
        val body: String
    )

    internal interface HttpTransport {
        fun execute(
            method: String,
            url: String,
            bearerToken: String?,
            jsonBody: String? = null,
            contentType: String = "application/json; charset=UTF-8"
        ): RawHttpResponse
    }

    private val defaultHttpTransport = object : HttpTransport {
        override fun execute(
            method: String,
            url: String,
            bearerToken: String?,
            jsonBody: String?,
            contentType: String
        ): RawHttpResponse {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (!bearerToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
                if (jsonBody != null || method == "POST" || method == "PUT" || method == "PATCH") {
                    doOutput = true
                    setRequestProperty("Content-Type", contentType)
                }
            }
            return try {
                if (jsonBody != null) {
                    conn.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        writer.write(jsonBody)
                    }
                } else if (method == "POST" && url.startsWith(OAUTH_REVOKE_URL)) {
                    conn.outputStream.use { /* empty POST body */ }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                RawHttpResponse(code, raw)
            } finally {
                conn.disconnect()
            }
        }
    }

    @Volatile
    internal var httpTransportOverride: HttpTransport? = null

    @Volatile
    internal var networkOnlineOverride: Boolean? = null

    private fun transport(): HttpTransport = httpTransportOverride ?: defaultHttpTransport

    fun isNetworkOnline(context: Context): Boolean {
        networkOnlineOverride?.let { return it }
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    // -------------------------------------------------------------------------
    // Real Post-Consent Verification & Token Revocation
    // -------------------------------------------------------------------------

    /**
     * Calls a real Google API verification endpoint BEFORE the UI ever marks a plugin Connected:
     * - Gmail: `users.getProfile` (or `tokeninfo` if only `gmail.send` was granted)
     * - Calendar: `calendarList.list`
     * - Drive: `about.get?fields=user,storageQuota`
     */
    suspend fun verifyPluginConnectionWithToken(
        context: Context,
        pluginId: String,
        accessToken: String,
        grantedScopes: Set<String>
    ): String = withContext(Dispatchers.IO) {
        if (!isNetworkOnline(context)) {
            throw GoogleApiException(0, "OFFLINE", "No internet connection. Connect and try again.")
        }

        val canonical = GooglePluginAuthManager.canonicalPluginId(pluginId)
        val normalizedScopes = grantedScopes.map(GooglePluginAuthManager::normalizeScope).toSet()
        val rawResp = when (canonical) {
            PluginRegistry.ID_GMAIL_PLUGIN -> {
                val canCallProfile = GooglePluginAuthManager.SCOPE_GMAIL_READONLY in normalizedScopes ||
                    GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE in normalizedScopes ||
                    GooglePluginAuthManager.SCOPE_GMAIL_MODIFY in normalizedScopes ||
                    normalizedScopes.isEmpty()
                if (canCallProfile) {
                    val res = transport().execute("GET", "$GMAIL_BASE/profile", accessToken)
                    if (res.statusCode !in 200..299) {
                        throw mapHttpFailure(res.statusCode, res.body, normalizedScopes.firstOrNull())
                    }
                    JSONObject(res.body).optString("emailAddress")
                } else {
                    val encoded = URLEncoder.encode(accessToken, "UTF-8")
                    val res = transport().execute("GET", "$OAUTH_TOKENINFO_URL?access_token=$encoded", null)
                    if (res.statusCode !in 200..299) {
                        throw mapHttpFailure(res.statusCode, res.body, normalizedScopes.firstOrNull())
                    }
                    JSONObject(res.body).optString("email")
                }
            }
            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> {
                val res = transport().execute("GET", "$CALENDAR_BASE/users/me/calendarList?maxResults=10", accessToken)
                if (res.statusCode !in 200..299) {
                    throw mapHttpFailure(res.statusCode, res.body, GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS)
                }
                val json = runCatching { JSONObject(res.body) }.getOrElse { JSONObject() }
                val items = json.optJSONArray("items") ?: JSONArray()
                var emailCandidate = ""
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (obj.optBoolean("primary", false) && id.contains("@")) {
                        emailCandidate = id
                        break
                    }
                    if (emailCandidate.isBlank() && id.contains("@") && !id.contains("group.calendar.google.com")) {
                        emailCandidate = id
                    }
                }
                emailCandidate
            }
            PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN -> {
                val res = transport().execute(
                    "GET",
                    "$DRIVE_BASE/about?fields=${URLEncoder.encode("user,storageQuota", "UTF-8")}",
                    accessToken
                )
                if (res.statusCode !in 200..299) {
                    throw mapHttpFailure(res.statusCode, res.body, GooglePluginAuthManager.SCOPE_DRIVE_READONLY)
                }
                val json = runCatching { JSONObject(res.body) }.getOrElse { JSONObject() }
                json.optJSONObject("user")?.optString("emailAddress").orEmpty()
            }
            else -> ""
        }

        rawResp.ifBlank {
            runCatching { Firebase.auth.currentUser?.email }.getOrNull().orEmpty()
        }
    }

    suspend fun revokeAccessToken(context: Context, accessToken: String) = withContext(Dispatchers.IO) {
        if (!isNetworkOnline(context) || accessToken.isBlank()) return@withContext
        val encoded = URLEncoder.encode(accessToken, "UTF-8")
        runCatching {
            transport().execute(
                method = "POST",
                url = "$OAUTH_REVOKE_URL?token=$encoded",
                bearerToken = null,
                jsonBody = null,
                contentType = "application/x-www-form-urlencoded"
            )
        }
    }

    // -------------------------------------------------------------------------
    // Authorized Google REST Executor (401 retry once, 403 scope, 429 backoff)
    // -------------------------------------------------------------------------

    private suspend fun executeAuthorizedGoogleRequest(
        context: Context,
        pluginId: String,
        requiredScope: String,
        method: String,
        url: String,
        jsonBody: JSONObject? = null,
        fromBackground: Boolean = false,
        backgroundTask: ScheduledTaskItem? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        if (!isNetworkOnline(context)) {
            throw GoogleApiException(
                httpStatus = 0,
                errorCode = "OFFLINE",
                message = "You appear to be offline. Connect to the internet and try again."
            )
        }

        var token = GooglePluginAuthManager.getValidAccessToken(
            context = context,
            pluginOrIntegrationId = pluginId,
            requiredScope = requiredScope,
            forceSilentRefresh = false,
            fromBackground = fromBackground,
            backgroundTask = backgroundTask
        )

        var response = executeRawSafe(method, url, token, jsonBody)

        // 401 -> re-authorize silently once and retry
        if (response.statusCode == 401) {
            GooglePluginAuthManager.invalidateInMemoryToken(pluginId)
            token = GooglePluginAuthManager.getValidAccessToken(
                context = context,
                pluginOrIntegrationId = pluginId,
                requiredScope = requiredScope,
                forceSilentRefresh = true,
                fromBackground = fromBackground,
                backgroundTask = backgroundTask
            )
            response = executeRawSafe(method, url, token, jsonBody)
            if (response.statusCode == 401) {
                GooglePluginAuthManager.markReconnectNeeded(pluginId)
                throw GoogleApiException(
                    httpStatus = 401,
                    errorCode = "RECONNECT_NEEDED",
                    message = "Google authorization expired. Please reconnect."
                )
            }
        }

        // 429 -> back off and retry once
        if (response.statusCode == 429) {
            delay(1_200L)
            response = executeRawSafe(method, url, token, jsonBody)
            if (response.statusCode == 429) {
                throw GoogleApiException(
                    httpStatus = 429,
                    errorCode = "RATE_LIMITED",
                    message = "Google API rate limit reached. Please wait a moment and try again."
                )
            }
        }

        if (response.statusCode !in 200..299) {
            throw mapHttpFailure(response.statusCode, response.body, requiredScope)
        }

        if (response.body.isBlank()) {
            JSONObject()
        } else {
            runCatching { JSONObject(response.body) }.getOrElse { JSONObject() }
        }
    }

    private fun executeRawSafe(
        method: String,
        url: String,
        token: String,
        jsonBody: JSONObject?
    ): RawHttpResponse {
        return try {
            transport().execute(
                method = method,
                url = url,
                bearerToken = token,
                jsonBody = jsonBody?.toString()
            )
        } catch (e: IOException) {
            throw GoogleApiException(
                httpStatus = 0,
                errorCode = "NETWORK_ERROR",
                message = "Network error communicating with Google API: ${e.localizedMessage ?: "connection failed"}"
            )
        }
    }

    private fun mapHttpFailure(statusCode: Int, rawBody: String, requiredScope: String?): GoogleApiException {
        val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
        val errObj = parsed?.optJSONObject("error")
        val apiMessage = errObj?.optString("message").orEmpty()
        val statusStr = errObj?.optString("status").orEmpty()
        val errorsArr = errObj?.optJSONArray("errors")
        val firstReason = errorsArr?.optJSONObject(0)?.optString("reason").orEmpty()

        if (statusCode == 403 && (
                firstReason.contains("insufficient", ignoreCase = true) ||
                    statusStr == "PERMISSION_DENIED" ||
                    apiMessage.contains("insufficient authentication scopes", ignoreCase = true) ||
                    apiMessage.contains("scope", ignoreCase = true)
                )
        ) {
            val scopeName = requiredScope?.let { GooglePluginAuthManager.capabilityLabelForScope(it) } ?: "Google permission"
            return GoogleApiException(
                httpStatus = 403,
                errorCode = "INSUFFICIENT_SCOPE",
                message = "Missing \"$scopeName\" permission. Tap Grant to allow this capability.",
                missingScope = requiredScope
            )
        }

        val cleanMessage = when (statusCode) {
            401 -> "Google authorization expired or missing. Please reconnect your account."
            403 -> "Permission denied by Google API. Please check your granted permissions."
            404 -> "Requested Google item could not be found."
            429 -> "Google API rate limit reached. Please wait a moment and try again."
            else -> apiMessage.takeIf { it.isNotBlank() && !it.startsWith("{") }
                ?: "Google service returned an error (HTTP $statusCode)."
        }

        return GoogleApiException(
            httpStatus = statusCode,
            errorCode = when (statusCode) {
                401 -> "RECONNECT_NEEDED"
                403 -> "INSUFFICIENT_SCOPE"
                404 -> "NOT_FOUND"
                429 -> "RATE_LIMITED"
                else -> "HTTP_$statusCode"
            },
            message = cleanMessage,
            missingScope = if (statusCode == 403) requiredScope else null
        )
    }

    private fun activeEmailFor(pluginId: String): String {
        return GooglePluginAuthManager.uiStates.value[pluginId]?.accountEmail
            ?.takeIf { it.isNotBlank() }
            ?: runCatching { Firebase.auth.currentUser?.email }.getOrNull().orEmpty()
    }

    // -------------------------------------------------------------------------
    // Real Gmail REST API (`gmail.googleapis.com/gmail/v1/users/me/...`)
    // -------------------------------------------------------------------------

    suspend fun summarizeInbox(
        context: Context,
        query: String = "in:inbox",
        maxResults: Int = 5,
        fromBackground: Boolean = false,
        backgroundTask: ScheduledTaskItem? = null
    ): Pair<String, List<GmailMessageRecord>> = searchMessages(
        context = context,
        query = query,
        maxResults = maxResults,
        fromBackground = fromBackground,
        backgroundTask = backgroundTask
    )

    suspend fun searchMessages(
        context: Context,
        query: String,
        maxResults: Int = 6,
        fromBackground: Boolean = false,
        backgroundTask: ScheduledTaskItem? = null
    ): Pair<String, List<GmailMessageRecord>> {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GMAIL_PLUGIN)
        val encodedQ = URLEncoder.encode(query.ifBlank { "in:inbox" }, "UTF-8")
        val listUrl = "$GMAIL_BASE/messages?q=$encodedQ&maxResults=${maxResults.coerceIn(1, 15)}"
        val listResp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
            method = "GET",
            url = listUrl,
            fromBackground = fromBackground,
            backgroundTask = backgroundTask
        )
        val msgStubs = listResp.optJSONArray("messages") ?: JSONArray()
        val detailed = mutableListOf<GmailMessageRecord>()
        for (i in 0 until msgStubs.length()) {
            val id = msgStubs.optJSONObject(i)?.optString("id").orEmpty()
            if (id.isBlank()) continue
            val msgJson = executeAuthorizedGoogleRequest(
                context = context,
                pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
                requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                method = "GET",
                url = "$GMAIL_BASE/messages/$id?format=full",
                fromBackground = fromBackground,
                backgroundTask = backgroundTask
            )
            detailed += parseGmailApiMessage(msgJson, accountEmail)
        }
        return accountEmail to detailed
    }

    suspend fun readMessage(
        context: Context,
        messageId: String? = null,
        query: String? = null
    ): GmailMessageRecord {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GMAIL_PLUGIN)
        val resolvedId = if (!messageId.isNullOrBlank()) {
            messageId
        } else {
            val encodedQ = URLEncoder.encode(query?.ifBlank { "in:inbox" } ?: "in:inbox", "UTF-8")
            val listResp = executeAuthorizedGoogleRequest(
                context = context,
                pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
                requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                method = "GET",
                url = "$GMAIL_BASE/messages?q=$encodedQ&maxResults=1"
            )
            val firstId = listResp.optJSONArray("messages")?.optJSONObject(0)?.optString("id").orEmpty()
            if (firstId.isBlank()) {
                throw GoogleApiException(404, "MESSAGE_NOT_FOUND", "No matching Gmail message found.")
            }
            firstId
        }

        val fullJson = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
            method = "GET",
            url = "$GMAIL_BASE/messages/$resolvedId?format=full"
        )
        return parseGmailApiMessage(fullJson, accountEmail)
    }

    suspend fun createDraft(
        context: Context,
        ownerId: String,
        recipient: String,
        subject: String,
        body: String,
        replyToMessageId: String? = null
    ): GmailDraftRecord {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GMAIL_PLUGIN)
        val rawMime = buildRfc2822RawBase64Url(
            recipient = recipient,
            subject = subject,
            body = body,
            replyToMessageId = replyToMessageId
        )
        val payload = JSONObject().apply {
            put("message", JSONObject().apply { put("raw", rawMime) })
        }
        val createResp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE,
            method = "POST",
            url = "$GMAIL_BASE/drafts",
            jsonBody = payload
        )
        val draftId = createResp.optString("id").ifBlank {
            throw GoogleApiException(502, "DRAFT_CREATE_FAILED", "Gmail did not return a draft ID.")
        }

        // Verify created draft via drafts.get
        val verifiedJson = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE,
            method = "GET",
            url = "$GMAIL_BASE/drafts/$draftId?format=full"
        )
        return parseGmailApiDraft(
            obj = verifiedJson,
            ownerId = ownerId,
            fallbackAccountEmail = accountEmail,
            fallbackRecipient = recipient,
            fallbackSubject = subject,
            fallbackBody = body
        )
    }

    suspend fun getDraft(
        context: Context,
        ownerId: String,
        draftId: String? = null
    ): GmailDraftRecord {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GMAIL_PLUGIN)
        val targetId = if (!draftId.isNullOrBlank()) {
            draftId
        } else {
            val listResp = executeAuthorizedGoogleRequest(
                context = context,
                pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
                requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                method = "GET",
                url = "$GMAIL_BASE/drafts?maxResults=1"
            )
            val firstId = listResp.optJSONArray("drafts")?.optJSONObject(0)?.optString("id").orEmpty()
            if (firstId.isBlank()) {
                throw GoogleApiException(404, "DRAFT_NOT_FOUND", "No saved Gmail draft found.")
            }
            firstId
        }
        val resp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
            method = "GET",
            url = "$GMAIL_BASE/drafts/$targetId?format=full"
        )
        return parseGmailApiDraft(resp, ownerId, accountEmail)
    }

    suspend fun updateDraft(
        context: Context,
        ownerId: String,
        draftId: String,
        recipient: String,
        subject: String,
        body: String
    ): GmailDraftRecord {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GMAIL_PLUGIN)
        val rawMime = buildRfc2822RawBase64Url(recipient = recipient, subject = subject, body = body)
        val payload = JSONObject().apply {
            put("message", JSONObject().apply { put("raw", rawMime) })
        }
        executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE,
            method = "PUT",
            url = "$GMAIL_BASE/drafts/$draftId",
            jsonBody = payload
        )
        val verifiedJson = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE,
            method = "GET",
            url = "$GMAIL_BASE/drafts/$draftId?format=full"
        )
        return parseGmailApiDraft(verifiedJson, ownerId, accountEmail, recipient, subject, body)
    }

    suspend fun sendDraftOrEmail(
        context: Context,
        draftId: String? = null,
        recipient: String? = null,
        subject: String? = null,
        body: String? = null
    ): JSONObject {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GMAIL_PLUGIN)
        val resp = if (!draftId.isNullOrBlank() && recipient.isNullOrBlank() && body.isNullOrBlank()) {
            val payload = JSONObject().apply { put("id", draftId) }
            executeAuthorizedGoogleRequest(
                context = context,
                pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
                requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_SEND,
                method = "POST",
                url = "$GMAIL_BASE/drafts/send",
                jsonBody = payload
            )
        } else {
            val rawMime = buildRfc2822RawBase64Url(
                recipient = recipient.orEmpty(),
                subject = subject ?: "Message from Spark AI",
                body = body.orEmpty()
            )
            val payload = JSONObject().apply { put("raw", rawMime) }
            executeAuthorizedGoogleRequest(
                context = context,
                pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
                requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_SEND,
                method = "POST",
                url = "$GMAIL_BASE/messages/send",
                jsonBody = payload
            )
        }
        return JSONObject().apply {
            put("sentMessageId", resp.optString("id"))
            put("accountEmail", accountEmail)
        }
    }

    suspend fun deleteDraft(context: Context, draftId: String) {
        executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_MODIFY,
            method = "DELETE",
            url = "$GMAIL_BASE/drafts/$draftId"
        )
    }

    suspend fun deleteMessage(context: Context, messageId: String) {
        executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_GMAIL_MODIFY,
            method = "POST",
            url = "$GMAIL_BASE/messages/$messageId/trash"
        )
    }

    // -------------------------------------------------------------------------
    // Real Google Calendar v3 REST API (`www.googleapis.com/calendar/v3/...`)
    // -------------------------------------------------------------------------

    suspend fun listCalendarEvents(
        context: Context,
        ownerId: String,
        timeMinIso: String? = null,
        timeMaxIso: String? = null,
        maxResults: Int = 10,
        fromBackground: Boolean = false,
        backgroundTask: ScheduledTaskItem? = null
    ): Pair<String, List<CalendarEventRecord>> {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN)
        val effectiveMin = timeMinIso ?: formatIso8601(System.currentTimeMillis() - 3_600_000L)
        val urlBuilder = StringBuilder("$CALENDAR_BASE/calendars/primary/events")
            .append("?singleEvents=true&orderBy=startTime")
            .append("&maxResults=").append(maxResults.coerceIn(1, 25))
            .append("&timeMin=").append(URLEncoder.encode(effectiveMin, "UTF-8"))
        if (!timeMaxIso.isNullOrBlank()) {
            urlBuilder.append("&timeMax=").append(URLEncoder.encode(timeMaxIso, "UTF-8"))
        }

        val resp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS,
            method = "GET",
            url = urlBuilder.toString(),
            fromBackground = fromBackground,
            backgroundTask = backgroundTask
        )
        return accountEmail to parseCalendarItems(resp.optJSONArray("items"), ownerId, accountEmail)
    }

    suspend fun searchCalendarEvents(
        context: Context,
        ownerId: String,
        query: String,
        maxResults: Int = 10
    ): Pair<String, List<CalendarEventRecord>> {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN)
        val urlBuilder = StringBuilder("$CALENDAR_BASE/calendars/primary/events")
            .append("?singleEvents=true&orderBy=startTime")
            .append("&maxResults=").append(maxResults.coerceIn(1, 25))
        if (query.isNotBlank()) {
            urlBuilder.append("&q=").append(URLEncoder.encode(query, "UTF-8"))
        }
        val resp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS,
            method = "GET",
            url = urlBuilder.toString()
        )
        return accountEmail to parseCalendarItems(resp.optJSONArray("items"), ownerId, accountEmail)
    }

    suspend fun createCalendarEvent(
        context: Context,
        ownerId: String,
        title: String,
        startEpochMs: Long,
        durationMinutes: Int,
        description: String,
        attendees: List<String> = emptyList(),
        recurrenceRule: String? = null
    ): CalendarEventRecord {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN)
        val tz = TimeZone.getDefault().id
        val endEpochMs = startEpochMs + durationMinutes.coerceAtLeast(5) * 60_000L
        val payload = JSONObject().apply {
            put("summary", title)
            if (description.isNotBlank()) put("description", description)
            put("start", JSONObject().apply {
                put("dateTime", formatIso8601(startEpochMs))
                put("timeZone", tz)
            })
            put("end", JSONObject().apply {
                put("dateTime", formatIso8601(endEpochMs))
                put("timeZone", tz)
            })
            if (attendees.isNotEmpty()) {
                put("attendees", JSONArray().apply {
                    attendees.forEach { email -> put(JSONObject().apply { put("email", email) }) }
                })
            }
            if (!recurrenceRule.isNullOrBlank()) {
                put("recurrence", JSONArray().apply { put(recurrenceRule) })
            }
        }
        val resp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS,
            method = "POST",
            url = "$CALENDAR_BASE/calendars/primary/events",
            jsonBody = payload
        )
        return parseCalendarEventObject(resp, ownerId, accountEmail)
    }

    suspend fun updateCalendarEvent(
        context: Context,
        ownerId: String,
        eventId: String,
        title: String? = null,
        startEpochMs: Long? = null,
        durationMinutes: Int? = null,
        description: String? = null
    ): CalendarEventRecord {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN)
        val tz = TimeZone.getDefault().id
        val payload = JSONObject().apply {
            if (!title.isNullOrBlank()) put("summary", title)
            if (!description.isNullOrBlank()) put("description", description)
            if (startEpochMs != null) {
                val mins = (durationMinutes ?: 45).coerceAtLeast(5)
                put("start", JSONObject().apply {
                    put("dateTime", formatIso8601(startEpochMs))
                    put("timeZone", tz)
                })
                put("end", JSONObject().apply {
                    put("dateTime", formatIso8601(startEpochMs + mins * 60_000L))
                    put("timeZone", tz)
                })
            }
        }
        val resp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS,
            method = "PATCH",
            url = "$CALENDAR_BASE/calendars/primary/events/$eventId",
            jsonBody = payload
        )
        return parseCalendarEventObject(resp, ownerId, accountEmail)
    }

    suspend fun deleteCalendarEvent(context: Context, eventId: String) {
        executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS,
            method = "DELETE",
            url = "$CALENDAR_BASE/calendars/primary/events/$eventId"
        )
    }

    // -------------------------------------------------------------------------
    // Real Google Drive v3 REST API (`www.googleapis.com/drive/v3/files`)
    // -------------------------------------------------------------------------

    suspend fun searchDriveFiles(
        context: Context,
        query: String,
        maxResults: Int = 10
    ): Pair<String, List<DriveFileRecord>> {
        val accountEmail = activeEmailFor(PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN)
        val sanitized = query.replace("'", "\\'").trim()
        val qFilter = buildString {
            append("trashed = false")
            if (sanitized.isNotBlank()) {
                append(" and name contains '").append(sanitized).append("'")
            }
        }
        val fields = URLEncoder.encode("files(id,name,mimeType,modifiedTime,webViewLink,size)", "UTF-8")
        val url = "$DRIVE_BASE/files?fields=$fields&orderBy=modifiedTime%20desc" +
            "&pageSize=${maxResults.coerceIn(1, 20)}&q=${URLEncoder.encode(qFilter, "UTF-8")}"

        val resp = executeAuthorizedGoogleRequest(
            context = context,
            pluginId = PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN,
            requiredScope = GooglePluginAuthManager.SCOPE_DRIVE_READONLY,
            method = "GET",
            url = url
        )
        val arr = resp.optJSONArray("files") ?: JSONArray()
        val records = (0 until arr.length()).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            DriveFileRecord(
                id = obj.optString("id"),
                name = obj.optString("name", "Untitled"),
                mimeType = obj.optString("mimeType", "application/octet-stream"),
                modifiedTime = obj.optString("modifiedTime"),
                webViewLink = obj.optString("webViewLink").ifBlank {
                    "https://drive.google.com/file/d/${obj.optString("id")}/view"
                },
                sizeBytes = obj.optString("size").toLongOrNull() ?: 0L
            )
        }
        return accountEmail to records
    }

    // -------------------------------------------------------------------------
    // RFC 2822 + MIME Parsing Helpers
    // -------------------------------------------------------------------------

    private fun buildRfc2822RawBase64Url(
        recipient: String,
        subject: String,
        body: String,
        replyToMessageId: String? = null
    ): String {
        val sb = StringBuilder()
        if (recipient.isNotBlank()) sb.append("To: ").append(recipient.trim()).append("\r\n")
        sb.append("Subject: ").append(subject.replace("\r", "").replace("\n", " ")).append("\r\n")
        if (!replyToMessageId.isNullOrBlank()) {
            sb.append("In-Reply-To: <").append(replyToMessageId).append(">\r\n")
            sb.append("References: <").append(replyToMessageId).append(">\r\n")
        }
        sb.append("MIME-Version: 1.0\r\n")
        sb.append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
        sb.append(body)
        return Base64.encodeToString(
            sb.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    private fun decodeBase64Url(encoded: String): String {
        if (encoded.isBlank()) return ""
        return try {
            val normalized = encoded.replace('-', '+').replace('_', '/')
            String(Base64.decode(normalized, Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractHeadersMap(payload: JSONObject?): Map<String, String> {
        val headers = payload?.optJSONArray("headers") ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        for (i in 0 until headers.length()) {
            val h = headers.optJSONObject(i) ?: continue
            val name = h.optString("name").lowercase(Locale.US)
            if (name.isNotBlank()) map[name] = h.optString("value")
        }
        return map
    }

    private fun extractBodyAndAttachments(
        part: JSONObject?,
        attachmentsOut: MutableList<String>
    ): String {
        if (part == null) return ""
        val filename = part.optString("filename")
        if (filename.isNotBlank()) {
            attachmentsOut += filename
        }
        val mime = part.optString("mimeType").lowercase(Locale.US)
        val bodyData = part.optJSONObject("body")?.optString("data").orEmpty()

        val parts = part.optJSONArray("parts")
        if (parts != null && parts.length() > 0) {
            var plainText = ""
            var htmlText = ""
            for (i in 0 until parts.length()) {
                val child = parts.optJSONObject(i) ?: continue
                val childMime = child.optString("mimeType").lowercase(Locale.US)
                val extracted = extractBodyAndAttachments(child, attachmentsOut)
                if (extracted.isNotBlank()) {
                    if (childMime.startsWith("text/plain") && plainText.isBlank()) {
                        plainText = extracted
                    } else if (childMime.startsWith("text/html") && htmlText.isBlank()) {
                        htmlText = extracted
                    } else if (plainText.isBlank()) {
                        plainText = extracted
                    }
                }
            }
            return plainText.ifBlank { stripHtml(htmlText) }
        }

        if (bodyData.isNotBlank()) {
            val decoded = decodeBase64Url(bodyData)
            return if (mime.contains("html")) stripHtml(decoded) else decoded
        }
        return ""
    }

    private fun stripHtml(raw: String): String {
        return raw.replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun parseSender(fromHeader: String): Pair<String, String> {
        val match = Regex("""^(.*?)<([^>]+)>$""").find(fromHeader.trim())
        return if (match != null) {
            val name = match.groupValues[1].trim().trim('"')
            val email = match.groupValues[2].trim()
            name.ifBlank { email } to email
        } else {
            val trimmed = fromHeader.trim()
            trimmed to trimmed
        }
    }

    private fun parseGmailApiMessage(obj: JSONObject, accountEmail: String): GmailMessageRecord {
        val payload = obj.optJSONObject("payload")
        val headers = extractHeadersMap(payload)
        val (senderName, senderEmail) = parseSender(headers["from"].orEmpty())
        val attachments = mutableListOf<String>()
        val bodyText = extractBodyAndAttachments(payload, attachments)
        val labelsArr = obj.optJSONArray("labelIds") ?: JSONArray()
        val labels = (0 until labelsArr.length()).map { labelsArr.optString(it) }.toSet()
        val snippet = obj.optString("snippet")
        return GmailMessageRecord(
            messageId = obj.optString("id"),
            threadId = obj.optString("threadId"),
            accountEmail = accountEmail,
            senderName = senderName.ifBlank { "Unknown" },
            senderEmail = senderEmail,
            recipientEmail = headers["to"].orEmpty(),
            subject = headers["subject"].orEmpty().ifBlank { "(No subject)" },
            dateHeader = headers["date"].orEmpty(),
            snippet = snippet,
            bodyText = bodyText.ifBlank { snippet },
            isUnread = "UNREAD" in labels,
            isImportant = "IMPORTANT" in labels || "STARRED" in labels,
            attachmentNames = attachments.distinct(),
            timestampEpochMs = obj.optString("internalDate").toLongOrNull() ?: System.currentTimeMillis()
        )
    }

    private fun parseGmailApiDraft(
        obj: JSONObject,
        ownerId: String,
        fallbackAccountEmail: String,
        fallbackRecipient: String = "",
        fallbackSubject: String = "",
        fallbackBody: String = ""
    ): GmailDraftRecord {
        val draftId = obj.optString("id")
        val msg = obj.optJSONObject("message")
        val msgId = msg?.optString("id").orEmpty()
        val payload = msg?.optJSONObject("payload")
        val headers = extractHeadersMap(payload)
        val attachments = mutableListOf<String>()
        val extractedBody = extractBodyAndAttachments(payload, attachments)
        val deepLinkAnchor = msgId.ifBlank { draftId }
        return GmailDraftRecord(
            draftId = draftId,
            messageId = msgId,
            ownerId = ownerId,
            accountEmail = fallbackAccountEmail,
            recipient = headers["to"].orEmpty().ifBlank { fallbackRecipient },
            subject = headers["subject"].orEmpty().ifBlank { fallbackSubject },
            body = extractedBody.ifBlank { msg?.optString("snippet").orEmpty() }.ifBlank { fallbackBody },
            status = "SAVED_IN_DRAFTS",
            revision = 1,
            createdAtEpochMs = System.currentTimeMillis(),
            updatedAtEpochMs = System.currentTimeMillis(),
            gmailWebUrl = if (deepLinkAnchor.isNotBlank()) {
                "https://mail.google.com/mail/u/0/#drafts/$deepLinkAnchor"
            } else {
                "https://mail.google.com/mail/u/0/#drafts"
            }
        )
    }

    private fun parseCalendarItems(
        items: JSONArray?,
        ownerId: String,
        accountEmail: String
    ): List<CalendarEventRecord> {
        if (items == null) return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            items.optJSONObject(i)?.let { parseCalendarEventObject(it, ownerId, accountEmail) }
        }
    }

    private fun parseCalendarEventObject(
        obj: JSONObject,
        ownerId: String,
        accountEmail: String
    ): CalendarEventRecord {
        val startObj = obj.optJSONObject("start")
        val endObj = obj.optJSONObject("end")
        val startMs = parseIso8601(startObj?.optString("dateTime")?.ifBlank { startObj.optString("date") })
            ?: System.currentTimeMillis()
        val endMs = parseIso8601(endObj?.optString("dateTime")?.ifBlank { endObj.optString("date") })
            ?: (startMs + 45 * 60_000L)
        val duration = ((endMs - startMs) / 60_000L).toInt().coerceAtLeast(15)
        val attendeesArr = obj.optJSONArray("attendees") ?: JSONArray()
        val attendees = (0 until attendeesArr.length()).mapNotNull { i ->
            attendeesArr.optJSONObject(i)?.optString("email")?.takeIf { it.isNotBlank() }
        }
        return CalendarEventRecord(
            eventId = obj.optString("id"),
            ownerId = ownerId,
            accountEmail = accountEmail,
            title = obj.optString("summary", "Calendar Event"),
            startEpochMs = startMs,
            endEpochMs = endMs,
            durationMinutes = duration,
            timeZoneId = startObj?.optString("timeZone").orEmpty().ifBlank { TimeZone.getDefault().id },
            description = obj.optString("description"),
            attendees = attendees,
            status = obj.optString("status", "CONFIRMED").uppercase(Locale.US),
            calendarWebUrl = obj.optString("htmlLink", "https://calendar.google.com/calendar/u/0/r")
        )
    }

    private fun formatIso8601(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    private fun parseIso8601(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                if (pattern.endsWith("'Z'")) sdf.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = sdf.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }
}
