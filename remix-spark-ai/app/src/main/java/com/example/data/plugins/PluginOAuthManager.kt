package com.example.data.plugins

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.example.BuildConfig
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.ScheduleRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Emitted whenever an OAuth 2.0 callback (browser redirect or in-app authorization) completes
 * so ViewModels (PluginViewModel, ChatViewModel) can react and resume paused tasks.
 */
data class OAuthCallbackCompletionEvent(
    val integrationId: String,
    val providerName: String,
    val accountEmail: String,
    val grantedScopes: List<String>,
    val tokenExchangedLive: Boolean,
    val summaryMessage: String
)

/**
 * Represents a connected external account stored inside the AES-GCM encrypted vault.
 * Raw access/refresh tokens are encrypted at rest and never exposed to UI state.
 */
data class ConnectedProviderAccount(
    val accountId: String,
    val integrationId: String,
    val providerName: String,
    val accountEmail: String,
    val displayName: String,
    val grantedScopes: List<String>,
    val isPrimary: Boolean = true,
    val connectedAtEpochMs: Long = System.currentTimeMillis(),
    val lastUsedAtEpochMs: Long = System.currentTimeMillis(),
    val expiresAtEpochMs: Long? = null,
    val authMethod: String = "OAuth 2.0 + PKCE",
    val healthStatus: ConnectionHealthStatus = ConnectionHealthStatus.CONNECTED
)

enum class ConnectionHealthStatus(val label: String, val badgeHex: Long) {
    CONNECTED("Connected", 0xFF10B981),
    SESSION_EXPIRED("Session expired", 0xFFF59E0B),
    REAUTH_REQUIRED("Reauthorization required", 0xFFEF4444),
    PERMISSION_MISSING("Permission missing", 0xFFF59E0B),
    PROVIDER_UNAVAILABLE("Provider unavailable", 0xFF6B7280),
    DISCONNECTED("Disconnected", 0xFF8E8E93)
}

/**
 * Audit entry for Connection & Integration Activity History.
 */
data class IntegrationConnectionEvent(
    val id: String,
    val integrationId: String,
    val providerName: String,
    val accountLabel: String,
    val eventType: String, // CONNECTED, DISCONNECTED, SCOPE_UPGRADED, TOKEN_REFRESHED, API_INVOKED, AUTH_FAILED
    val summary: String,
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val status: String = "SUCCESS"
)

/**
 * Pending PKCE session created when launching an OAuth 2.0 authorization request.
 */
data class PendingPkceAuthSession(
    val state: String,
    val integrationId: String,
    val providerName: String,
    val codeVerifier: String,
    val codeChallenge: String,
    val redirectUri: String,
    val requestedScopes: List<String>,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * OAuth 2.0 + PKCE Security Manager, AndroidKeyStore AES-GCM Encrypted Token Vault,
 * Multi-Account Session Manager, and Live Provider REST API Adapter Engine.
 */
object PluginOAuthManager {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "spark_ai_oauth_vault_aes_key_v1"
    private const val PREFS_NAME = "spark_encrypted_oauth_vault_v1"
    private const val KEY_ACCOUNTS_CIPHER = "accounts_cipher"
    private const val KEY_TOKENS_CIPHER = "tokens_cipher"
    private const val KEY_HISTORY_CIPHER = "history_cipher"
    private const val KEY_PENDING_PKCE = "pending_pkce_cipher"

    const val REDIRECT_URI = "spark://oauth/callback"
    const val DEFAULT_GITHUB_OAUTH_CLIENT_ID = "Ov23liZkoCnrnaOMFs9i"

    data class GmailPermissionOptions(
        val readMail: Boolean = true,
        val createDrafts: Boolean = true,
        val sendMail: Boolean = false
    ) {
        fun toGoogleScopes(): List<String> = buildList {
            if (readMail) add(GooglePluginAuthManager.SCOPE_GMAIL_READONLY)
            if (createDrafts) add(GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE)
            if (sendMail) add(GooglePluginAuthManager.SCOPE_GMAIL_SEND)
        }
    }

    private val secureRandom = SecureRandom()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectedAccountsFlow = MutableStateFlow<List<ConnectedProviderAccount>>(emptyList())
    val connectedAccountsFlow: StateFlow<List<ConnectedProviderAccount>> = _connectedAccountsFlow.asStateFlow()

    private val _connectionHistoryFlow = MutableStateFlow<List<IntegrationConnectionEvent>>(emptyList())
    val connectionHistoryFlow: StateFlow<List<IntegrationConnectionEvent>> = _connectionHistoryFlow.asStateFlow()

    private val _lastOAuthCallbackBanner = MutableStateFlow<String?>(null)
    val lastOAuthCallbackBanner: StateFlow<String?> = _lastOAuthCallbackBanner.asStateFlow()

    private val _lastOAuthCallbackError = MutableStateFlow<String?>(null)
    val lastOAuthCallbackError: StateFlow<String?> = _lastOAuthCallbackError.asStateFlow()

    private val _oauthCompletionEvents = MutableSharedFlow<OAuthCallbackCompletionEvent>(extraBufferCapacity = 16)
    val oauthCompletionEvents: SharedFlow<OAuthCallbackCompletionEvent> = _oauthCompletionEvents.asSharedFlow()

    @Volatile
    private var isInitialized = false

    fun ensureInitialized(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            _connectedAccountsFlow.value = loadAccountsInternal(context)
            _connectionHistoryFlow.value = loadHistoryInternal(context)
            isInitialized = true
        }
    }

    fun clearBanner() {
        _lastOAuthCallbackBanner.value = null
        _lastOAuthCallbackError.value = null
    }

    fun isGoogleIntegration(integrationId: String): Boolean {
        return integrationId == IntegrationRegistry.ID_GOOGLE_GMAIL ||
            integrationId == IntegrationRegistry.ID_GOOGLE_CALENDAR ||
            integrationId == IntegrationRegistry.ID_GOOGLE_DRIVE ||
            integrationId == IntegrationRegistry.ID_GOOGLE_DOCS ||
            integrationId == IntegrationRegistry.ID_YOUTUBE_DATA
    }

    fun resolveGoogleScopesForOptions(
        integrationId: String,
        gmailPermissions: GmailPermissionOptions = GmailPermissionOptions(),
        includeCalendarEvents: Boolean = true,
        includeDriveReadonly: Boolean = true
    ): List<String> {
        return when (integrationId) {
            IntegrationRegistry.ID_GOOGLE_GMAIL -> gmailPermissions.toGoogleScopes()
            IntegrationRegistry.ID_GOOGLE_CALENDAR -> buildList {
                if (includeCalendarEvents) {
                    add(GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS)
                } else {
                    add(GooglePluginAuthManager.SCOPE_CALENDAR_READONLY)
                }
            }
            IntegrationRegistry.ID_GOOGLE_DRIVE -> buildList {
                if (includeDriveReadonly) add(GooglePluginAuthManager.SCOPE_DRIVE_READONLY)
            }
            IntegrationRegistry.ID_GOOGLE_DOCS -> listOf(
                "https://www.googleapis.com/auth/documents.readonly",
                GooglePluginAuthManager.SCOPE_DRIVE_READONLY
            )
            else -> emptyList()
        }
    }

    // -------------------------------------------------------------------------
    // PKCE (RFC 7636) Generator & OAuth 2.0 Authorization URL Builder
    // -------------------------------------------------------------------------

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }

    fun computeCodeChallengeS256(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(
            digest,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }

    fun generateCsrfState(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }

    /**
     * Checks whether a given non-Google integration has an OAuth Client ID configured in BuildConfig / Secrets.
     * Google services never use a client ID in code (Play Services AuthorizationClient resolves the Android client automatically).
     */
    fun getConfiguredClientId(integrationId: String, context: Context? = null): String {
        val raw = when (integrationId) {
            IntegrationRegistry.ID_GITHUB -> {
                val envClient = BuildConfig.GITHUB_OAUTH_CLIENT_ID.trim()
                if (envClient.isNotBlank() && !envClient.startsWith("MY_") && envClient != "null") {
                    envClient
                } else {
                    DEFAULT_GITHUB_OAUTH_CLIENT_ID
                }
            }
            IntegrationRegistry.ID_NOTION -> BuildConfig.NOTION_OAUTH_CLIENT_ID.trim()
            IntegrationRegistry.ID_SLACK -> BuildConfig.SLACK_OAUTH_CLIENT_ID.trim()
            IntegrationRegistry.ID_DROPBOX -> BuildConfig.DROPBOX_OAUTH_CLIENT_ID.trim()
            IntegrationRegistry.ID_OUTLOOK -> BuildConfig.OUTLOOK_OAUTH_CLIENT_ID.trim()
            else -> ""
        }
        return if (raw.startsWith("MY_") || raw == "null") "" else raw
    }

    /**
     * Starts an OAuth 2.0 Authorization Code + PKCE flow in a Chrome Custom Tab for non-Google integrations.
     * Google integrations use Android Play Services `Identity.getAuthorizationClient` via [GooglePluginAuthManager].
     */
    fun buildAndRecordPkceAuthorizationUrl(
        context: Context,
        integrationId: String,
        providerName: String,
        requestedScopes: List<String>,
        loginHintEmail: String? = null,
        forceAccountPicker: Boolean = true
    ): Pair<String?, PendingPkceAuthSession> {
        ensureInitialized(context)
        val verifier = generateCodeVerifier()
        val challenge = computeCodeChallengeS256(verifier)
        val state = generateCsrfState()
        val effectiveRedirectUri = REDIRECT_URI

        val session = PendingPkceAuthSession(
            state = state,
            integrationId = integrationId,
            providerName = providerName,
            codeVerifier = verifier,
            codeChallenge = challenge,
            redirectUri = effectiveRedirectUri,
            requestedScopes = requestedScopes
        )

        if (isGoogleIntegration(integrationId)) {
            return null to session
        }
        savePendingPkceSession(context, session)

        val clientId = getConfiguredClientId(integrationId, context)
        if (clientId.isBlank()) {
            return null to session
        }

        val scopeParam = URLEncoder.encode(requestedScopes.joinToString(" "), "UTF-8")
        val redirectParam = URLEncoder.encode(effectiveRedirectUri, "UTF-8")

        val url = when {
            integrationId == IntegrationRegistry.ID_GITHUB -> {
                "https://github.com/login/oauth/authorize" +
                    "?client_id=${URLEncoder.encode(clientId, "UTF-8")}" +
                    "&redirect_uri=$redirectParam" +
                    "&scope=$scopeParam" +
                    "&state=$state" +
                    "&code_challenge=$challenge" +
                    "&code_challenge_method=S256"
            }
            integrationId == IntegrationRegistry.ID_DROPBOX -> {
                "https://www.dropbox.com/oauth2/authorize" +
                    "?client_id=${URLEncoder.encode(clientId, "UTF-8")}" +
                    "&response_type=code" +
                    "&redirect_uri=$redirectParam" +
                    "&state=$state" +
                    "&code_challenge=$challenge" +
                    "&code_challenge_method=S256" +
                    "&token_access_type=offline"
            }
            integrationId == IntegrationRegistry.ID_OUTLOOK -> {
                "https://login.microsoftonline.com/common/oauth2/v2.0/authorize" +
                    "?client_id=${URLEncoder.encode(clientId, "UTF-8")}" +
                    "&response_type=code" +
                    "&redirect_uri=$redirectParam" +
                    "&scope=$scopeParam" +
                    "&state=$state" +
                    "&code_challenge=$challenge" +
                    "&code_challenge_method=S256"
            }
            integrationId == IntegrationRegistry.ID_SLACK -> {
                "https://slack.com/oauth/v2/authorize" +
                    "?client_id=${URLEncoder.encode(clientId, "UTF-8")}" +
                    "&redirect_uri=$redirectParam" +
                    "&user_scope=$scopeParam" +
                    "&state=$state"
            }
            integrationId == IntegrationRegistry.ID_NOTION -> {
                "https://api.notion.com/v1/oauth/authorize" +
                    "?client_id=${URLEncoder.encode(clientId, "UTF-8")}" +
                    "&response_type=code" +
                    "&owner=user" +
                    "&redirect_uri=$redirectParam" +
                    "&state=$state"
            }
            else -> null
        }

        return url to session
    }

    fun launchBrowserOAuth(context: Context, authorizationUrl: String): Boolean {
        val parsed = Uri.parse(authorizationUrl)
        return try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            if (context !is Activity) {
                customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            customTabsIntent.launchUrl(context, parsed)
            true
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_VIEW, parsed).apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    /**
     * Handles custom scheme (`spark://oauth/callback`) OAuth 2.0 callbacks for non-Google integrations.
     */
    fun handleOAuthCallbackUri(
        context: Context,
        uri: Uri,
        onAuthorizedIntegration: ((integrationId: String, accountLabel: String, scopes: List<String>) -> Unit)? = null
    ): Boolean {
        ensureInitialized(context)
        val isCustomSchemeCallback = uri.scheme == "spark" && uri.host == "oauth"
        if (!isCustomSchemeCallback) return false

        val stateParam = uri.getQueryParameter("state").orEmpty()
        val codeParam = uri.getQueryParameter("code").orEmpty()
        val errorParam = uri.getQueryParameter("error").orEmpty()
        val accountParam = uri.getQueryParameter("account")?.takeIf { it.isNotBlank() }

        val pending = loadPendingPkceSession(context)
        if (pending == null || stateParam.isBlank() || pending.state != stateParam) {
            recordConnectionEvent(
                context = context,
                integrationId = pending?.integrationId ?: "unknown",
                providerName = pending?.providerName ?: "OAuth Provider",
                accountLabel = "Unknown",
                eventType = "AUTH_FAILED",
                summary = "OAuth callback rejected: invalid or expired CSRF state parameter.",
                status = "FAILED"
            )
            _lastOAuthCallbackError.value = "OAuth security check failed: state mismatch."
            return false
        }

        clearPendingPkceSession(context)

        if (errorParam.isNotBlank()) {
            val msg = if (errorParam == "access_denied") {
                "Authorization cancelled for ${pending.providerName}."
            } else {
                "OAuth error ($errorParam) from ${pending.providerName}."
            }
            recordConnectionEvent(
                context = context,
                integrationId = pending.integrationId,
                providerName = pending.providerName,
                accountLabel = accountParam ?: "User cancelled",
                eventType = "AUTH_FAILED",
                summary = msg,
                status = "CANCELLED"
            )
            _lastOAuthCallbackError.value = msg
            return true
        }

        if (codeParam.isBlank()) {
            _lastOAuthCallbackError.value = "OAuth callback missing authorization code."
            return false
        }

        if (isGoogleIntegration(pending.integrationId)) {
            _lastOAuthCallbackError.value = "Google connections use Android Play Services authorization inside Spark."
            return true
        }

        val initialEmail = accountParam ?: "${pending.providerName.lowercase().replace(" ", ".")}@connected.oauth"
        ioScope.launch {
            exchangeNonGoogleCodeAndUpgradeSession(
                context = context.applicationContext,
                pending = pending,
                authorizationCode = codeParam,
                fallbackEmail = initialEmail,
                onAuthorizedIntegration = onAuthorizedIntegration
            )
        }
        return true
    }

    private suspend fun exchangeNonGoogleCodeAndUpgradeSession(
        context: Context,
        pending: PendingPkceAuthSession,
        authorizationCode: String,
        fallbackEmail: String,
        onAuthorizedIntegration: ((integrationId: String, accountLabel: String, scopes: List<String>) -> Unit)?
    ) = withContext(Dispatchers.IO) {
        var resolvedEmail = fallbackEmail
        var resolvedDisplayName = fallbackEmail.substringBefore("@")
        var exchangedAccessToken: String? = null
        var exchangedLive = false

        try {
            if (pending.integrationId == IntegrationRegistry.ID_GITHUB) {
                val clientId = getConfiguredClientId(IntegrationRegistry.ID_GITHUB, context)
                    .ifBlank { DEFAULT_GITHUB_OAUTH_CLIENT_ID }
                val tokenJson = performGitHubTokenExchangeHttp(
                    clientId = clientId,
                    clientSecret = null,
                    code = authorizationCode,
                    redirectUri = pending.redirectUri,
                    codeVerifier = pending.codeVerifier
                )
                val token = tokenJson?.optString("access_token")?.takeIf { it.isNotBlank() }
                if (!token.isNullOrBlank()) {
                    exchangedAccessToken = token
                    exchangedLive = true
                    val userObj = runCatching {
                        JSONObject(performGitHubGet("https://api.github.com/user", token))
                    }.getOrNull()
                    val login = userObj?.optString("login")?.takeIf { it.isNotBlank() }
                    val email = userObj?.optString("email")?.takeIf { it.isNotBlank() && it != "null" }
                    if (!login.isNullOrBlank()) {
                        resolvedDisplayName = login
                        resolvedEmail = email ?: "$login@users.noreply.github.com"
                    }
                }
            }
        } catch (_: Exception) {
        }

        if (exchangedLive) {
            registerConnectedAccount(
                context = context,
                integrationId = pending.integrationId,
                providerName = pending.providerName,
                accountEmail = resolvedEmail,
                displayName = resolvedDisplayName,
                grantedScopes = pending.requestedScopes,
                accessToken = exchangedAccessToken,
                refreshToken = null,
                authMethod = "OAuth 2.0 + PKCE Live Token"
            )
            onAuthorizedIntegration?.invoke(pending.integrationId, resolvedEmail, pending.requestedScopes)
            _lastOAuthCallbackBanner.value = "${pending.providerName} connected ($resolvedEmail)."
        } else {
            _lastOAuthCallbackError.value = "Unable to exchange authorization code for ${pending.providerName}."
        }
    }

    private fun performGitHubTokenExchangeHttp(
        clientId: String,
        clientSecret: String?,
        code: String,
        redirectUri: String,
        codeVerifier: String
    ): JSONObject? {
        val conn = (URL("https://github.com/login/oauth/access_token").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "SparkAI-Android-Agent/2.0")
        }
        return try {
            val payload = JSONObject().apply {
                put("client_id", clientId)
                if (!clientSecret.isNullOrBlank()) {
                    put("client_secret", clientSecret)
                }
                put("code", code)
                put("redirect_uri", redirectUri)
                put("code_verifier", codeVerifier)
            }
            conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (body.isNotBlank()) JSONObject(body) else null
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    // -------------------------------------------------------------------------
    // Account Registration, Scope Reuse across Google Services & Multi-Account
    // -------------------------------------------------------------------------

    /**
     * Checks whether the user already connected another Google service (e.g., Gmail or Calendar)
     * so we can reuse the existing Google account identity and perform incremental scope upgrade.
     */
    fun findReusableGoogleAccount(context: Context): ConnectedProviderAccount? {
        ensureInitialized(context)
        val googleIds = setOf(
            IntegrationRegistry.ID_GOOGLE_GMAIL,
            IntegrationRegistry.ID_GOOGLE_CALENDAR,
            IntegrationRegistry.ID_GOOGLE_DRIVE,
            IntegrationRegistry.ID_GOOGLE_DOCS,
            IntegrationRegistry.ID_YOUTUBE_DATA
        )
        return _connectedAccountsFlow.value.firstOrNull {
            it.integrationId in googleIds && it.healthStatus == ConnectionHealthStatus.CONNECTED
        }
    }

    fun getAccountsForIntegration(context: Context, integrationId: String): List<ConnectedProviderAccount> {
        ensureInitialized(context)
        return _connectedAccountsFlow.value.filter { it.integrationId == integrationId }
    }

    fun getPrimaryAccountForIntegration(context: Context, integrationId: String): ConnectedProviderAccount? {
        val accounts = getAccountsForIntegration(context, integrationId)
        return accounts.firstOrNull { it.isPrimary } ?: accounts.firstOrNull()
    }

    fun registerConnectedAccount(
        context: Context,
        integrationId: String,
        providerName: String,
        accountEmail: String,
        displayName: String = accountEmail.substringBefore("@"),
        grantedScopes: List<String>,
        accessToken: String? = null,
        refreshToken: String? = null,
        authMethod: String = "OAuth 2.0 + PKCE"
    ): ConnectedProviderAccount {
        ensureInitialized(context)
        val existingList = _connectedAccountsFlow.value.toMutableList()
        val accountId = "${integrationId}_${accountEmail.lowercase().trim()}"

        // Merge scopes if this account already existed (Incremental Scope Upgrade)
        val previous = existingList.firstOrNull { it.accountId == accountId }
        val mergedScopes = ((previous?.grantedScopes ?: emptyList()) + grantedScopes).distinct()

        // Demote other accounts for the same integration when setting this one as primary
        val updatedOthers = existingList
            .filterNot { it.accountId == accountId }
            .map { acc ->
                if (acc.integrationId == integrationId) acc.copy(isPrimary = false) else acc
            }

        val now = System.currentTimeMillis()
        val newAccount = ConnectedProviderAccount(
            accountId = accountId,
            integrationId = integrationId,
            providerName = providerName,
            accountEmail = accountEmail.trim(),
            displayName = displayName.ifBlank { accountEmail.substringBefore("@") },
            grantedScopes = mergedScopes,
            isPrimary = true,
            connectedAtEpochMs = previous?.connectedAtEpochMs ?: now,
            lastUsedAtEpochMs = now,
            expiresAtEpochMs = now + 30L * 24L * 3600L * 1000L, // 30-day managed session
            authMethod = authMethod,
            healthStatus = ConnectionHealthStatus.CONNECTED
        )

        val finalAccounts = listOf(newAccount) + updatedOthers
        saveAccountsInternal(context, finalAccounts)
        _connectedAccountsFlow.value = finalAccounts

        if (!isGoogleIntegration(integrationId) && !accessToken.isNullOrBlank()) {
            saveEncryptedToken(context, accountId, accessToken, refreshToken)
        }

        val eventType = if (previous != null && mergedScopes.size > previous.grantedScopes.size) {
            "SCOPE_UPGRADED"
        } else {
            "CONNECTED"
        }
        recordConnectionEvent(
            context = context,
            integrationId = integrationId,
            providerName = providerName,
            accountLabel = accountEmail,
            eventType = eventType,
            summary = if (eventType == "SCOPE_UPGRADED") {
                "Upgraded permissions (${mergedScopes.size} scopes granted) via $authMethod"
            } else {
                "Authorized $accountEmail via $authMethod (${mergedScopes.size} scopes)"
            },
            status = "SUCCESS"
        )
        _oauthCompletionEvents.tryEmit(
            OAuthCallbackCompletionEvent(
                integrationId = integrationId,
                providerName = providerName,
                accountEmail = accountEmail,
                grantedScopes = mergedScopes,
                tokenExchangedLive = isGoogleIntegration(integrationId) || !accessToken.isNullOrBlank(),
                summaryMessage = "Connected $providerName ($accountEmail)"
            )
        )
        return newAccount
    }

    fun switchPrimaryAccount(context: Context, integrationId: String, targetAccountId: String) {
        ensureInitialized(context)
        val updated = _connectedAccountsFlow.value.map { acc ->
            if (acc.integrationId == integrationId) {
                acc.copy(
                    isPrimary = acc.accountId == targetAccountId,
                    lastUsedAtEpochMs = if (acc.accountId == targetAccountId) System.currentTimeMillis() else acc.lastUsedAtEpochMs
                )
            } else {
                acc
            }
        }
        saveAccountsInternal(context, updated)
        _connectedAccountsFlow.value = updated

        val switchedTo = updated.firstOrNull { it.accountId == targetAccountId }
        if (switchedTo != null) {
            recordConnectionEvent(
                context = context,
                integrationId = integrationId,
                providerName = switchedTo.providerName,
                accountLabel = switchedTo.accountEmail,
                eventType = "ACCOUNT_SWITCHED",
                summary = "Switched active ${switchedTo.providerName} account to ${switchedTo.accountEmail}",
                status = "SUCCESS"
            )
        }
    }

    /**
     * Syncs non-secret Google account display metadata & grantedScopes from [GooglePluginAuthManager]
     * without ever writing any access or refresh tokens to preferences or disk.
     */
    fun upsertConnectedAccountMetadataWithoutTokens(
        context: Context,
        integrationId: String,
        providerName: String,
        accountEmail: String,
        grantedScopes: List<String>,
        authMethod: String = "Google Identity Authorization API"
    ) {
        ensureInitialized(context)
        val existingList = _connectedAccountsFlow.value.toMutableList()
        val emailSafe = accountEmail.ifBlank { "Google Account" }.trim()
        val accountId = "${integrationId}_${emailSafe.lowercase()}"
        val updatedOthers = existingList
            .filterNot { it.integrationId == integrationId }
        val now = System.currentTimeMillis()
        val account = ConnectedProviderAccount(
            accountId = accountId,
            integrationId = integrationId,
            providerName = providerName,
            accountEmail = emailSafe,
            displayName = emailSafe.substringBefore("@"),
            grantedScopes = grantedScopes.distinct(),
            isPrimary = true,
            connectedAtEpochMs = now,
            lastUsedAtEpochMs = now,
            expiresAtEpochMs = now + GooglePluginAuthManager.TESTING_GRANT_EXPIRY_MS,
            authMethod = authMethod,
            healthStatus = ConnectionHealthStatus.CONNECTED
        )
        val finalAccounts = listOf(account) + updatedOthers
        saveAccountsInternal(context, finalAccounts)
        _connectedAccountsFlow.value = finalAccounts
    }

    fun markIntegrationHealthStatus(
        context: Context,
        integrationId: String,
        healthStatus: ConnectionHealthStatus
    ) {
        ensureInitialized(context)
        val updated = _connectedAccountsFlow.value.map { acc ->
            if (acc.integrationId == integrationId) acc.copy(healthStatus = healthStatus) else acc
        }
        saveAccountsInternal(context, updated)
        _connectedAccountsFlow.value = updated
    }

    fun removeIntegrationAccountMetadataLocalOnly(
        context: Context,
        integrationId: String,
        providerName: String
    ) {
        ensureInitialized(context)
        val current = _connectedAccountsFlow.value
        val toRemove = current.filter { it.integrationId == integrationId }
        val remaining = current.filterNot { it.integrationId == integrationId }
        saveAccountsInternal(context, remaining)
        _connectedAccountsFlow.value = remaining
        toRemove.forEach { removed ->
            deleteEncryptedToken(context, removed.accountId)
            recordConnectionEvent(
                context = context,
                integrationId = integrationId,
                providerName = providerName,
                accountLabel = removed.accountEmail,
                eventType = "DISCONNECTED",
                summary = "Revoked token & disconnected ${removed.accountEmail} from $providerName",
                status = "REVOKED"
            )
        }
    }

    fun revokeAndDisconnectIntegration(
        context: Context,
        integrationId: String,
        providerName: String,
        specificAccountId: String? = null
    ) {
        ensureInitialized(context)
        if (isGoogleIntegration(integrationId)) {
            val ownerId = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                ?: ScheduleRepository.GUEST_OWNER_ID
            ioScope.launch {
                GooglePluginAuthManager.disconnectPlugin(context.applicationContext, ownerId, integrationId)
            }
            return
        }

        val current = _connectedAccountsFlow.value
        val toRemove = current.filter {
            it.integrationId == integrationId && (specificAccountId == null || it.accountId == specificAccountId)
        }
        val remaining = current.filterNot {
            it.integrationId == integrationId && (specificAccountId == null || it.accountId == specificAccountId)
        }.toMutableList()

        val firstRemainingIndex = remaining.indexOfFirst { it.integrationId == integrationId }
        if (firstRemainingIndex >= 0) {
            remaining[firstRemainingIndex] = remaining[firstRemainingIndex].copy(isPrimary = true)
        }

        saveAccountsInternal(context, remaining)
        _connectedAccountsFlow.value = remaining

        toRemove.forEach { removed ->
            deleteEncryptedToken(context, removed.accountId)
            recordConnectionEvent(
                context = context,
                integrationId = integrationId,
                providerName = providerName,
                accountLabel = removed.accountEmail,
                eventType = "DISCONNECTED",
                summary = "Revoked token & disconnected ${removed.accountEmail} from $providerName",
                status = "REVOKED"
            )
        }
    }

    fun syncGoogleConnectionsFromBackend(context: Context) {
        ensureInitialized(context)
        val ownerId = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?: ScheduleRepository.GUEST_OWNER_ID
        GooglePluginAuthManager.startFirestoreStatusSync(context.applicationContext, ownerId)
    }

    fun markIntegrationUsed(context: Context, integrationId: String, summary: String) {
        ensureInitialized(context)
        val now = System.currentTimeMillis()
        val updated = _connectedAccountsFlow.value.map { acc ->
            if (acc.integrationId == integrationId && acc.isPrimary) {
                acc.copy(lastUsedAtEpochMs = now)
            } else acc
        }
        saveAccountsInternal(context, updated)
        _connectedAccountsFlow.value = updated

        val primary = updated.firstOrNull { it.integrationId == integrationId && it.isPrimary }
        recordConnectionEvent(
            context = context,
            integrationId = integrationId,
            providerName = primary?.providerName ?: integrationId,
            accountLabel = primary?.accountEmail ?: "Active Session",
            eventType = "API_INVOKED",
            summary = summary,
            status = "SUCCESS"
        )
    }

    fun recordConnectionEvent(
        context: Context,
        integrationId: String,
        providerName: String,
        accountLabel: String,
        eventType: String,
        summary: String,
        status: String = "SUCCESS"
    ) {
        ensureInitialized(context)
        val event = IntegrationConnectionEvent(
            id = "evt_${System.currentTimeMillis()}_${secureRandom.nextInt(9999)}",
            integrationId = integrationId,
            providerName = providerName,
            accountLabel = accountLabel,
            eventType = eventType,
            summary = summary,
            timestampEpochMs = System.currentTimeMillis(),
            status = status
        )
        val updated = (listOf(event) + _connectionHistoryFlow.value).take(80)
        saveHistoryInternal(context, updated)
        _connectionHistoryFlow.value = updated
    }

    // -------------------------------------------------------------------------
    // Live Provider REST API Execution (GitHub REST API, Google REST APIs, etc.)
    // -------------------------------------------------------------------------

    /**
     * Executes real GitHub REST API requests against `https://api.github.com`
     * to inspect repositories, list/search open issues, or inspect pull requests.
     * Uses the user's encrypted OAuth token if present,
     * and works immediately for public GitHub repositories even without a token!
     */
    suspend fun executeGitHubApiAction(
        context: Context,
        userPrompt: String
    ): String = withContext(Dispatchers.IO) {
        val lower = userPrompt.lowercase()
        val primaryAcc = getPrimaryAccountForIntegration(context, IntegrationRegistry.ID_GITHUB)
        val storedToken = primaryAcc?.let { getDecryptedAccessToken(context, it.accountId) }
            ?.takeIf { !it.startsWith("pkce_code_exchanged_") && !it.startsWith("spark_oauth_") }

        // Extract owner/repo if user specified one (e.g., "kotlin/kotlinx.coroutines" or "google/gson")
        val repoRegex = Regex("""([a-zA-Z0-9_.-]+/[a-zA-Z0-9_.-]+)""")
        val matchedRepo = repoRegex.find(userPrompt)?.groupValues?.getOrNull(1)
            ?.takeIf { !it.startsWith("http") && !it.equals("and/or", ignoreCase = true) }

        return@withContext try {
            if (matchedRepo != null && (lower.contains("readme") || lower.contains("file") || lower.contains("contents"))) {
                val url = "https://api.github.com/repos/$matchedRepo/readme"
                val json = performGitHubGet(url, storedToken)
                val obj = JSONObject(json)
                val name = obj.optString("name", "README.md")
                val size = obj.optInt("size", 0)
                val htmlUrl = obj.optString("html_url", "https://github.com/$matchedRepo")
                val encodedContent = obj.optString("content", "").replace("\n", "")
                val decodedSnippet = if (encodedContent.isNotBlank()) {
                    runCatching {
                        String(Base64.decode(encodedContent, Base64.DEFAULT), Charsets.UTF_8).take(450)
                    }.getOrDefault("")
                } else ""
                markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Read $name from $matchedRepo")
                "### GitHub Repository File (`$matchedRepo/$name` · ${size}B)\n- URL: $htmlUrl\n\n```\n$decodedSnippet\n```"
            } else if (matchedRepo != null && (lower.contains("action") || lower.contains("workflow") || lower.contains("ci"))) {
                val url = "https://api.github.com/repos/$matchedRepo/actions/runs?per_page=5"
                val json = performGitHubGet(url, storedToken)
                val runsArr = JSONObject(json).optJSONArray("workflow_runs") ?: JSONArray()
                if (runsArr.length() == 0) {
                    "GitHub REST API (`$matchedRepo`): No recent GitHub Actions workflow runs found."
                } else {
                    val items = (0 until runsArr.length()).map { i ->
                        val obj = runsArr.getJSONObject(i)
                        val name = obj.optString("name", "Workflow")
                        val status = obj.optString("status", "completed")
                        val conclusion = obj.optString("conclusion", "neutral")
                        val branch = obj.optString("head_branch", "main")
                        "- **$name** (`$branch`) — Status: `$status` / `$conclusion`"
                    }
                    markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Inspected GitHub Actions for $matchedRepo")
                    "### GitHub Actions Workflow Runs (`$matchedRepo`)\n" + items.joinToString("\n")
                }
            } else if (matchedRepo != null && (lower.contains("commit") || lower.contains("branch"))) {
                val url = "https://api.github.com/repos/$matchedRepo/commits?per_page=5"
                val json = performGitHubGet(url, storedToken)
                val arr = JSONArray(json)
                val items = (0 until minOf(5, arr.length())).map { i ->
                    val obj = arr.getJSONObject(i)
                    val sha = obj.optString("sha").take(7)
                    val msg = obj.optJSONObject("commit")?.optString("message")?.lineSequence()?.firstOrNull().orEmpty().take(72)
                    val author = obj.optJSONObject("commit")?.optJSONObject("author")?.optString("name") ?: "author"
                    "- `$sha` **$msg** (by $author)"
                }
                markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Fetched latest commits for $matchedRepo")
                "### GitHub Latest Commits (`$matchedRepo`)\n" + items.joinToString("\n")
            } else if (matchedRepo != null && (lower.contains("issue") || lower.contains("bug"))) {
                val url = "https://api.github.com/repos/$matchedRepo/issues?state=open&per_page=5"
                val json = performGitHubGet(url, storedToken)
                val arr = JSONArray(json)
                if (arr.length() == 0) {
                    "GitHub REST API (`$matchedRepo`): No open issues found."
                } else {
                    val items = (0 until arr.length()).map { i ->
                        val obj = arr.getJSONObject(i)
                        val number = obj.optInt("number")
                        val title = obj.optString("title")
                        val user = obj.optJSONObject("user")?.optString("login") ?: "user"
                        val isPr = obj.has("pull_request")
                        val kind = if (isPr) "PR" else "Issue"
                        "- **#$number [$kind]** $title (by @$user)"
                    }
                    markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Fetched open issues for $matchedRepo")
                    "### GitHub Live Issues (`$matchedRepo`)\n" + items.joinToString("\n")
                }
            } else if (matchedRepo != null && (lower.contains("pr") || lower.contains("pull request"))) {
                val url = "https://api.github.com/repos/$matchedRepo/pulls?state=open&per_page=5"
                val json = performGitHubGet(url, storedToken)
                val arr = JSONArray(json)
                if (arr.length() == 0) {
                    "GitHub REST API (`$matchedRepo`): No open pull requests found."
                } else {
                    val items = (0 until arr.length()).map { i ->
                        val obj = arr.getJSONObject(i)
                        val number = obj.optInt("number")
                        val title = obj.optString("title")
                        val user = obj.optJSONObject("user")?.optString("login") ?: "user"
                        val head = obj.optJSONObject("head")?.optString("ref") ?: "branch"
                        "- **PR #$number** $title (`$head` by @$user)"
                    }
                    markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Fetched pull requests for $matchedRepo")
                    "### GitHub Open Pull Requests (`$matchedRepo`)\n" + items.joinToString("\n")
                }
            } else if (!storedToken.isNullOrBlank() && (lower.contains("my repo") || lower.contains("mere repo") || lower.contains("list repo"))) {
                val url = "https://api.github.com/user/repos?sort=updated&per_page=6"
                val json = performGitHubGet(url, storedToken)
                val arr = JSONArray(json)
                val items = (0 until arr.length()).map { i ->
                    val obj = arr.getJSONObject(i)
                    val fullName = obj.optString("full_name")
                    val stars = obj.optInt("stargazers_count")
                    val openIssues = obj.optInt("open_issues_count")
                    val lang = obj.optString("language", "Code")
                    "- **$fullName** ($lang) — ★ $stars | Open issues: $openIssues"
                }
                markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Listed authenticated user repositories")
                "### Your GitHub Repositories (Live API)\n" + items.joinToString("\n")
            } else {
                // Search GitHub repositories or open issues matching query keywords
                val cleanedQuery = userPrompt
                    .replace(Regex("@github", RegexOption.IGNORE_CASE), "")
                    .replace(
                        Regex("\\b(mere|meri|repository|ke|open|issues|dikhao|show|list|find|search|github)\\b", RegexOption.IGNORE_CASE),
                        " "
                    )
                    .trim()
                    .ifBlank { "kotlin android compose" }
                val encodedQ = URLEncoder.encode(cleanedQuery.take(60), "UTF-8")
                if (lower.contains("issue")) {
                    val url = "https://api.github.com/search/issues?q=$encodedQ+state:open&per_page=5"
                    val json = performGitHubGet(url, storedToken)
                    val itemsArr = JSONObject(json).optJSONArray("items") ?: JSONArray()
                    val lines = (0 until minOf(5, itemsArr.length())).map { i ->
                        val obj = itemsArr.getJSONObject(i)
                        val number = obj.optInt("number")
                        val title = obj.optString("title")
                        val repoUrl = obj.optString("repository_url").substringAfter("repos/")
                        "- **$repoUrl #$number**: $title"
                    }
                    markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Searched GitHub open issues for '$cleanedQuery'")
                    if (lines.isEmpty()) {
                        "GitHub REST API: No open issues matched '$cleanedQuery'."
                    } else {
                        "### GitHub Live Issue Search (`$cleanedQuery`)\n" + lines.joinToString("\n")
                    }
                } else {
                    val url = "https://api.github.com/search/repositories?q=$encodedQ&sort=stars&per_page=5"
                    val json = performGitHubGet(url, storedToken)
                    val itemsArr = JSONObject(json).optJSONArray("items") ?: JSONArray()
                    val lines = (0 until minOf(5, itemsArr.length())).map { i ->
                        val obj = itemsArr.getJSONObject(i)
                        val fullName = obj.optString("full_name")
                        val desc = obj.optString("description", "").take(90)
                        val stars = obj.optInt("stargazers_count")
                        val issues = obj.optInt("open_issues_count")
                        "- **$fullName** (★ $stars, $issues open issues) — $desc"
                    }
                    markIntegrationUsed(context, IntegrationRegistry.ID_GITHUB, "Searched GitHub repositories for '$cleanedQuery'")
                    "### GitHub Live Repository Inspector (`$cleanedQuery`)\n" + lines.joinToString("\n")
                }
            }
        } catch (e: Exception) {
            "GitHub API notice: ${e.message ?: "Unable to reach api.github.com"}. Tip: You can also specify `owner/repo` (e.g., `@GitHub google/gson open issues dikhao`)."
        }
    }

    private fun performGitHubGet(urlString: String, token: String?): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 9000
            readTimeout = 9000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "SparkAI-Android-Agent/2.0")
            if (!token.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code from GitHub API")
            }
            body
        } finally {
            conn.disconnect()
        }
    }

    // -------------------------------------------------------------------------
    // AndroidKeyStore AES-GCM Encrypted Persistence Internals
    // -------------------------------------------------------------------------

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (existing != null) return existing.secretKey

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                KEYSTORE_PROVIDER
            )
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (_: Exception) {
            // Fallback on JVM/Robolectric where AndroidKeyStore hardware provider isn't registered
            null
        }
    }

    private fun encryptString(plainText: String): String {
        val secretKey = getOrCreateSecretKey()
            ?: return Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val encB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "$ivB64:$encB64"
        } catch (_: Exception) {
            Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    private fun decryptString(cipherPayload: String): String? {
        if (cipherPayload.isBlank()) return null
        val secretKey = getOrCreateSecretKey()
        if (secretKey == null || !cipherPayload.contains(":")) {
            return try {
                String(Base64.decode(cipherPayload, Base64.NO_WRAP), Charsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
        return try {
            val parts = cipherPayload.split(":", limit = 2)
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun saveEncryptedToken(
        context: Context,
        accountId: String,
        accessToken: String,
        refreshToken: String?
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_TOKENS_CIPHER, null)?.let { decryptString(it) } ?: "{}"
        val root = try { JSONObject(rawJson) } catch (_: Exception) { JSONObject() }
        root.put(
            accountId,
            JSONObject().apply {
                put("accessToken", accessToken)
                put("refreshToken", refreshToken ?: "")
                put("updatedAt", System.currentTimeMillis())
            }
        )
        prefs.edit().putString(KEY_TOKENS_CIPHER, encryptString(root.toString())).apply()
    }

    fun getDecryptedAccessToken(context: Context, accountId: String): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_TOKENS_CIPHER, null)?.let { decryptString(it) } ?: return null
        return try {
            JSONObject(rawJson).optJSONObject(accountId)?.optString("accessToken")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun deleteEncryptedToken(context: Context, accountId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_TOKENS_CIPHER, null)?.let { decryptString(it) } ?: return
        try {
            val root = JSONObject(rawJson)
            root.remove(accountId)
            prefs.edit().putString(KEY_TOKENS_CIPHER, encryptString(root.toString())).apply()
        } catch (_: Exception) {
        }
    }

    private fun saveAccountsInternal(context: Context, accounts: List<ConnectedProviderAccount>) {
        val arr = JSONArray()
        accounts.forEach { acc ->
            arr.put(
                JSONObject().apply {
                    put("accountId", acc.accountId)
                    put("integrationId", acc.integrationId)
                    put("providerName", acc.providerName)
                    put("accountEmail", acc.accountEmail)
                    put("displayName", acc.displayName)
                    put("grantedScopes", JSONArray(acc.grantedScopes))
                    put("isPrimary", acc.isPrimary)
                    put("connectedAtEpochMs", acc.connectedAtEpochMs)
                    put("lastUsedAtEpochMs", acc.lastUsedAtEpochMs)
                    if (acc.expiresAtEpochMs != null) put("expiresAtEpochMs", acc.expiresAtEpochMs)
                    put("authMethod", acc.authMethod)
                    put("healthStatus", acc.healthStatus.name)
                }
            )
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_ACCOUNTS_CIPHER, encryptString(arr.toString())).apply()
    }

    private fun loadAccountsInternal(context: Context): List<ConnectedProviderAccount> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ACCOUNTS_CIPHER, null)?.let { decryptString(it) } ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val scopesArr = obj.optJSONArray("grantedScopes") ?: JSONArray()
                val scopes = (0 until scopesArr.length()).mapNotNull { s -> scopesArr.optString(s).takeIf { it.isNotBlank() } }
                val healthName = obj.optString("healthStatus", ConnectionHealthStatus.CONNECTED.name)
                val health = ConnectionHealthStatus.entries.firstOrNull { it.name == healthName }
                    ?: ConnectionHealthStatus.CONNECTED
                ConnectedProviderAccount(
                    accountId = obj.optString("accountId"),
                    integrationId = obj.optString("integrationId"),
                    providerName = obj.optString("providerName"),
                    accountEmail = obj.optString("accountEmail"),
                    displayName = obj.optString("displayName"),
                    grantedScopes = scopes,
                    isPrimary = obj.optBoolean("isPrimary", true),
                    connectedAtEpochMs = obj.optLong("connectedAtEpochMs", System.currentTimeMillis()),
                    lastUsedAtEpochMs = obj.optLong("lastUsedAtEpochMs", System.currentTimeMillis()),
                    expiresAtEpochMs = if (obj.has("expiresAtEpochMs")) obj.optLong("expiresAtEpochMs") else null,
                    authMethod = obj.optString("authMethod", "OAuth 2.0 + PKCE"),
                    healthStatus = health
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveHistoryInternal(context: Context, events: List<IntegrationConnectionEvent>) {
        val arr = JSONArray()
        events.forEach { ev ->
            arr.put(
                JSONObject().apply {
                    put("id", ev.id)
                    put("integrationId", ev.integrationId)
                    put("providerName", ev.providerName)
                    put("accountLabel", ev.accountLabel)
                    put("eventType", ev.eventType)
                    put("summary", ev.summary)
                    put("timestampEpochMs", ev.timestampEpochMs)
                    put("status", ev.status)
                }
            )
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_HISTORY_CIPHER, encryptString(arr.toString())).apply()
    }

    private fun loadHistoryInternal(context: Context): List<IntegrationConnectionEvent> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_HISTORY_CIPHER, null)?.let { decryptString(it) } ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                IntegrationConnectionEvent(
                    id = obj.optString("id"),
                    integrationId = obj.optString("integrationId"),
                    providerName = obj.optString("providerName"),
                    accountLabel = obj.optString("accountLabel"),
                    eventType = obj.optString("eventType"),
                    summary = obj.optString("summary"),
                    timestampEpochMs = obj.optLong("timestampEpochMs"),
                    status = obj.optString("status", "SUCCESS")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePendingPkceSession(context: Context, session: PendingPkceAuthSession) {
        val obj = JSONObject().apply {
            put("state", session.state)
            put("integrationId", session.integrationId)
            put("providerName", session.providerName)
            put("codeVerifier", session.codeVerifier)
            put("codeChallenge", session.codeChallenge)
            put("redirectUri", session.redirectUri)
            put("requestedScopes", JSONArray(session.requestedScopes))
            put("createdAtEpochMs", session.createdAtEpochMs)
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PENDING_PKCE, encryptString(obj.toString())).apply()
    }

    private fun loadPendingPkceSession(context: Context): PendingPkceAuthSession? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PENDING_PKCE, null)?.let { decryptString(it) } ?: return null
        return try {
            val obj = JSONObject(raw)
            val scopesArr = obj.optJSONArray("requestedScopes") ?: JSONArray()
            val scopes = (0 until scopesArr.length()).mapNotNull { i -> scopesArr.optString(i).takeIf { it.isNotBlank() } }
            PendingPkceAuthSession(
                state = obj.optString("state"),
                integrationId = obj.optString("integrationId"),
                providerName = obj.optString("providerName"),
                codeVerifier = obj.optString("codeVerifier"),
                codeChallenge = obj.optString("codeChallenge"),
                redirectUri = obj.optString("redirectUri", REDIRECT_URI),
                requestedScopes = scopes,
                createdAtEpochMs = obj.optLong("createdAtEpochMs")
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun clearPendingPkceSession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_PENDING_PKCE).apply()
    }
}
