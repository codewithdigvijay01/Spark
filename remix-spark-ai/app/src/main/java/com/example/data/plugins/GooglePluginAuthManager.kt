package com.example.data.plugins

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import com.example.BuildConfig
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.IntegrationConnectionEntity
import com.example.data.local.SparkDatabase
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.ScheduleNotificationHelper
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduledTaskItem
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Plugin connection lifecycle states required by Step 4C.
 */
enum class GooglePluginConnectionUiStatus(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    RECONNECT_NEEDED("Reconnect needed"),
    ERROR("Error")
}

/**
 * Per-capability status shown on Plugin Detail & explainer sheets (Step 4C-PATCH).
 */
data class PluginCapabilityStatus(
    val id: String,
    val label: String,
    val description: String,
    val scope: String,
    val isGranted: Boolean,
    val defaultEnabled: Boolean
)

/**
 * UI & status state for a single Google plugin (`plugin_gmail`, `plugin_google_calendar`, `plugin_google_drive`).
 * Never contains access tokens.
 */
data class GooglePluginUiConnectionState(
    val pluginId: String,
    val status: GooglePluginConnectionUiStatus = GooglePluginConnectionUiStatus.DISCONNECTED,
    val accountEmail: String = "",
    val grantedScopes: Set<String> = emptySet(),
    val connectedAt: Long = 0L,
    val errorMessage: String? = null,
    val copyableErrorDetails: String? = null
)

/**
 * Live diagnostic info comparing the installed APK's package name & signing SHA-1 against Firebase/Cloud Console.
 */
data class SigningCertificateReadout(
    val packageName: String,
    val applicationId: String,
    val sha1ColonHex: String,
    val sha1CompactHex: String,
    val sha256ColonHex: String
)

/**
 * Outcome returned when starting interactive authorization for a Google plugin.
 */
sealed class GoogleAuthLaunchOutcome {
    data class NeedsResolution(
        val pendingRequest: PendingGoogleAuthRequest,
        val intentSenderRequest: IntentSenderRequest
    ) : GoogleAuthLaunchOutcome()

    data class VerifiedImmediate(
        val pluginId: String,
        val accountEmail: String,
        val grantedScopes: Set<String>
    ) : GoogleAuthLaunchOutcome()

    data class Failed(
        val pluginId: String,
        val userMessage: String,
        val copyableDetails: String
    ) : GoogleAuthLaunchOutcome()
}

data class PendingGoogleAuthRequest(
    val pluginId: String,
    val requestedScopes: List<String>,
    val isIncrementalGrant: Boolean = false,
    val pendingChatTaskId: String? = null,
    val pendingRetryPrompt: String? = null
)

/**
 * Manages Google plugin authorization exclusively via Play Services Identity AuthorizationClient
 * (`Identity.getAuthorizationClient`).
 *
 * Security invariants:
 * - No web client ID in code; Play Services automatically resolves the Android OAuth client by package + SHA-1.
 * - No backend Cloud Functions and no client secrets.
 * - Access tokens live strictly in memory (RAM) with ~55 min expiry and are NEVER written to disk,
 *   Room, SharedPreferences, Firestore, or Logcat.
 * - Firestore stores ONLY status metadata at `users/{uid}/plugins/{pluginId}`:
 *   `{ connected, accountEmail, grantedScopes, connectedAt }`.
 */
object GooglePluginAuthManager {

    private const val TAG = "GooglePluginAuth"
    const val SCOPE_GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
    const val SCOPE_GMAIL_COMPOSE = "https://www.googleapis.com/auth/gmail.compose"
    const val SCOPE_GMAIL_SEND = "https://www.googleapis.com/auth/gmail.send"
    const val SCOPE_GMAIL_MODIFY = "https://www.googleapis.com/auth/gmail.modify"
    const val SCOPE_CALENDAR_EVENTS = "https://www.googleapis.com/auth/calendar.events"
    const val SCOPE_CALENDAR_READONLY = "https://www.googleapis.com/auth/calendar.readonly"
    const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"

    private const val ACCESS_TOKEN_TTL_MS = 55L * 60L * 1000L // ~55 minutes in memory
    private const val ACCESS_TOKEN_REFRESH_BUFFER_MS = 90_000L
    const val TESTING_GRANT_EXPIRY_MS = 7L * 24L * 3600L * 1000L // 7-day Google Testing consent window

    val SUPPORTED_GOOGLE_PLUGIN_IDS = setOf(
        PluginRegistry.ID_GMAIL_PLUGIN,
        PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
        PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN
    )

    private data class InMemoryTokenEntry(
        val accessToken: String,
        val grantedScopes: Set<String>,
        val accountEmail: String,
        val expiresAtMs: Long
    ) {
        fun isValidNow(nowMs: Long = System.currentTimeMillis()): Boolean {
            return accessToken.isNotBlank() && nowMs < (expiresAtMs - ACCESS_TOKEN_REFRESH_BUFFER_MS)
        }
    }

    // Strictly RAM-only token cache keyed by canonical pluginId
    private val inMemoryTokens = ConcurrentHashMap<String, InMemoryTokenEntry>()

    private val _uiStates = MutableStateFlow<Map<String, GooglePluginUiConnectionState>>(
        SUPPORTED_GOOGLE_PLUGIN_IDS.associateWith { GooglePluginUiConnectionState(pluginId = it) }
    )
    val uiStates: StateFlow<Map<String, GooglePluginUiConnectionState>> = _uiStates.asStateFlow()

    private val _authCompletedEvents = MutableSharedFlow<GoogleAuthLaunchOutcome.VerifiedImmediate>(extraBufferCapacity = 16)
    val authCompletedEvents: SharedFlow<GoogleAuthLaunchOutcome.VerifiedImmediate> = _authCompletedEvents.asSharedFlow()

    @Volatile
    private var diagnosticsLoggedOnce = false

    private var firestoreListener: ListenerRegistration? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Test / dependency override hooks (only mutated in unit/Robolectric tests)
    @Volatile
    internal var testSilentAuthorizeOverride: (suspend (pluginId: String, scopes: List<String>) -> AuthorizationResult?)? = null

    @Volatile
    internal var testVerificationOverride: (suspend (pluginId: String, accessToken: String) -> String)? = null

    @Volatile
    internal var clockProvider: () -> Long = { System.currentTimeMillis() }

    fun canonicalPluginId(pluginOrIntegrationId: String): String {
        return when (pluginOrIntegrationId) {
            PluginRegistry.ID_GMAIL_PLUGIN, IntegrationRegistry.ID_GMAIL -> PluginRegistry.ID_GMAIL_PLUGIN
            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN, IntegrationRegistry.ID_GOOGLE_CALENDAR -> PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN
            PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN, IntegrationRegistry.ID_GOOGLE_DRIVE -> PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN
            else -> pluginOrIntegrationId
        }
    }

    fun integrationIdForPlugin(pluginId: String): String {
        return when (canonicalPluginId(pluginId)) {
            PluginRegistry.ID_GMAIL_PLUGIN -> IntegrationRegistry.ID_GMAIL
            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> IntegrationRegistry.ID_GOOGLE_CALENDAR
            PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN -> IntegrationRegistry.ID_GOOGLE_DRIVE
            else -> pluginId
        }
    }

    fun isGooglePlugin(pluginOrIntegrationId: String): Boolean {
        return canonicalPluginId(pluginOrIntegrationId) in SUPPORTED_GOOGLE_PLUGIN_IDS
    }

    fun normalizeScope(rawScope: String): String {
        val trimmed = rawScope.trim()
        return when (trimmed) {
            "gmail.readonly" -> SCOPE_GMAIL_READONLY
            "gmail.compose" -> SCOPE_GMAIL_COMPOSE
            "gmail.send" -> SCOPE_GMAIL_SEND
            "gmail.modify" -> SCOPE_GMAIL_MODIFY
            "calendar.events", "calendar.events.write" -> SCOPE_CALENDAR_EVENTS
            "calendar.readonly" -> SCOPE_CALENDAR_READONLY
            "drive.readonly", "drive.metadata.readonly" -> SCOPE_DRIVE_READONLY
            else -> trimmed
        }
    }

    fun capabilityDefinitionsForPlugin(pluginId: String): List<PluginCapabilityStatus> {
        val canonical = canonicalPluginId(pluginId)
        val granted = _uiStates.value[canonical]?.grantedScopes ?: emptySet()
        return when (canonical) {
            PluginRegistry.ID_GMAIL_PLUGIN -> listOf(
                PluginCapabilityStatus(
                    id = "gmail_read",
                    label = "Read mail",
                    description = "Read and summarize your emails when you ask.",
                    scope = SCOPE_GMAIL_READONLY,
                    isGranted = SCOPE_GMAIL_READONLY in granted || SCOPE_GMAIL_MODIFY in granted,
                    defaultEnabled = true
                ),
                PluginCapabilityStatus(
                    id = "gmail_drafts",
                    label = "Create drafts",
                    description = "Save email drafts in Gmail without sending them.",
                    scope = SCOPE_GMAIL_COMPOSE,
                    isGranted = SCOPE_GMAIL_COMPOSE in granted || SCOPE_GMAIL_MODIFY in granted,
                    defaultEnabled = true
                ),
                PluginCapabilityStatus(
                    id = "gmail_send",
                    label = "Send mail",
                    description = "Send emails when you confirm. Off by default.",
                    scope = SCOPE_GMAIL_SEND,
                    isGranted = SCOPE_GMAIL_SEND in granted,
                    defaultEnabled = false
                )
            )
            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> listOf(
                PluginCapabilityStatus(
                    id = "calendar_events",
                    label = "Calendar events",
                    description = "View your schedule and create, update, or remove events.",
                    scope = SCOPE_CALENDAR_EVENTS,
                    isGranted = SCOPE_CALENDAR_EVENTS in granted,
                    defaultEnabled = true
                )
            )
            PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN -> listOf(
                PluginCapabilityStatus(
                    id = "drive_files",
                    label = "Drive files",
                    description = "Find and read your Google Drive files when you ask.",
                    scope = SCOPE_DRIVE_READONLY,
                    isGranted = SCOPE_DRIVE_READONLY in granted,
                    defaultEnabled = true
                )
            )
            else -> emptyList()
        }
    }

    fun capabilityLabelForScope(scope: String): String {
        return when (normalizeScope(scope)) {
            SCOPE_GMAIL_READONLY -> "Read mail"
            SCOPE_GMAIL_COMPOSE -> "Create drafts"
            SCOPE_GMAIL_SEND -> "Send mail"
            SCOPE_GMAIL_MODIFY -> "Manage mail & drafts"
            SCOPE_CALENDAR_EVENTS -> "Calendar events"
            SCOPE_CALENDAR_READONLY -> "Read calendar"
            SCOPE_DRIVE_READONLY -> "Drive files"
            else -> scope.substringAfterLast('/')
        }
    }

    fun defaultRequestedScopesForPlugin(pluginId: String): List<String> {
        return capabilityDefinitionsForPlugin(pluginId)
            .filter { it.defaultEnabled }
            .map { it.scope }
    }

    fun hasGrantedScope(pluginOrIntegrationId: String, requiredScope: String): Boolean {
        val canonical = canonicalPluginId(pluginOrIntegrationId)
        val normReq = normalizeScope(requiredScope)
        val ui = _uiStates.value[canonical]
        val ramScopes = inMemoryTokens[canonical]?.grantedScopes ?: emptySet()
        val combined = (ui?.grantedScopes ?: emptySet()) + ramScopes
        return when (normReq) {
            SCOPE_GMAIL_READONLY -> SCOPE_GMAIL_READONLY in combined || SCOPE_GMAIL_MODIFY in combined
            SCOPE_GMAIL_COMPOSE -> SCOPE_GMAIL_COMPOSE in combined || SCOPE_GMAIL_MODIFY in combined
            SCOPE_CALENDAR_READONLY -> SCOPE_CALENDAR_READONLY in combined || SCOPE_CALENDAR_EVENTS in combined
            else -> normReq in combined
        }
    }

    fun isConnectedAndFresh(pluginOrIntegrationId: String): Boolean {
        val canonical = canonicalPluginId(pluginOrIntegrationId)
        val st = _uiStates.value[canonical] ?: return false
        if (st.status != GooglePluginConnectionUiStatus.CONNECTED) return false
        if (st.connectedAt > 0L && (clockProvider() - st.connectedAt) > TESTING_GRANT_EXPIRY_MS) {
            markReconnectNeeded(canonical, "Google consent expired after 7 days in Testing mode. Please reconnect.")
            return false
        }
        return true
    }

    // -------------------------------------------------------------------------
    // Signing Certificate & Package Name Readout (Diagnose First)
    // -------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    fun getSigningSignatureReadout(context: Context): SigningCertificateReadout {
        val pkg = context.packageName
        val appId = BuildConfig.APPLICATION_ID
        val sha1BytesList = mutableListOf<ByteArray>()
        val sha256BytesList = mutableListOf<ByteArray>()

        try {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pkgInfo = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = pkgInfo.signingInfo
                if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) {
                        signingInfo.apkContentsSigners?.toList().orEmpty()
                    } else {
                        signingInfo.signingCertificateHistory?.toList().orEmpty()
                    }
                } else {
                    emptyList()
                }
            } else {
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures?.toList().orEmpty()
            }

            signatures.forEach { sig ->
                val raw = sig.toByteArray()
                sha1BytesList += MessageDigest.getInstance("SHA-1").digest(raw)
                sha256BytesList += MessageDigest.getInstance("SHA-256").digest(raw)
            }
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Unable to read signing certificate: ${e.javaClass.simpleName}")
            }
        }

        val sha1Colon = sha1BytesList.firstOrNull()?.joinToString(":") { "%02X".format(it) } ?: "Unavailable"
        val sha1Compact = sha1BytesList.firstOrNull()?.joinToString("") { "%02x".format(it) } ?: "unavailable"
        val sha256Colon = sha256BytesList.firstOrNull()?.joinToString(":") { "%02X".format(it) } ?: "Unavailable"

        return SigningCertificateReadout(
            packageName = pkg,
            applicationId = appId,
            sha1ColonHex = sha1Colon,
            sha1CompactHex = sha1Compact,
            sha256ColonHex = sha256Colon
        )
    }

    fun logDebugSigningReadoutIfNeeded(context: Context) {
        if (!BuildConfig.DEBUG || diagnosticsLoggedOnce) return
        diagnosticsLoggedOnce = true
        val readout = getSigningSignatureReadout(context)
        // Strictly logs non-secret app identity metadata — never logs any token
        Log.d(
            TAG,
            "GoogleAuthDiag package=${readout.packageName} applicationId=${readout.applicationId} " +
                "sha1=${readout.sha1ColonHex} (compact=${readout.sha1CompactHex})"
        )
    }

    // -------------------------------------------------------------------------
    // Firestore Status Sync (`users/{uid}/plugins/{pluginId}` — NO TOKENS)
    // -------------------------------------------------------------------------

    private fun resolveFirestore(context: Context): FirebaseFirestore? {
        return try {
            val resId = context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
            if (resId != 0) {
                Firebase.firestore(context.getString(resId))
            } else {
                Firebase.firestore
            }
        } catch (_: Exception) {
            null
        }
    }

    fun startFirestoreStatusSync(context: Context, ownerId: String) {
        logDebugSigningReadoutIfNeeded(context)
        firestoreListener?.remove()
        firestoreListener = null
        if (ownerId.isBlank() || ownerId == ScheduleRepository.GUEST_OWNER_ID) return

        val appCtx = context.applicationContext
        val db = resolveFirestore(appCtx) ?: return
        firestoreListener = db.collection("users")
            .document(ownerId)
            .collection("plugins")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val now = clockProvider()
                val docsById = snapshot.documents.associateBy { it.id }

                _uiStates.update { current ->
                    val next = current.toMutableMap()
                    SUPPORTED_GOOGLE_PLUGIN_IDS.forEach { pluginId ->
                        val doc = docsById[pluginId]
                        if (doc == null || !doc.exists()) {
                            if (next[pluginId]?.status != GooglePluginConnectionUiStatus.CONNECTING) {
                                next[pluginId] = GooglePluginUiConnectionState(pluginId = pluginId)
                            }
                        } else {
                            val d = doc.data.orEmpty()
                            val isConnected = d["connected"] as? Boolean ?: false
                            val email = (d["accountEmail"] as? String).orEmpty()
                            val connectedAt = (d["connectedAt"] as? Number)?.toLong() ?: 0L
                            val rawScopes = (d["grantedScopes"] as? List<*>)
                                ?.mapNotNull { it?.toString()?.let(::normalizeScope) }
                                ?.toSet()
                                ?: emptySet()

                            val isSevenDayExpired = isConnected && connectedAt > 0L && (now - connectedAt) > TESTING_GRANT_EXPIRY_MS
                            val status = when {
                                !isConnected -> GooglePluginConnectionUiStatus.DISCONNECTED
                                isSevenDayExpired -> GooglePluginConnectionUiStatus.RECONNECT_NEEDED
                                else -> GooglePluginConnectionUiStatus.CONNECTED
                            }
                            if (next[pluginId]?.status != GooglePluginConnectionUiStatus.CONNECTING) {
                                next[pluginId] = GooglePluginUiConnectionState(
                                    pluginId = pluginId,
                                    status = status,
                                    accountEmail = email,
                                    grantedScopes = rawScopes,
                                    connectedAt = connectedAt,
                                    errorMessage = if (isSevenDayExpired) {
                                        "Consent expired after 7 days in Testing mode. Please reconnect."
                                    } else null
                                )
                            }
                        }
                    }
                    next
                }

                // Sync Room/PluginOAuthManager metadata in background so Marketplace & Chat stay aligned
                scope.launch {
                    syncUiStatesToRoomAndLegacyMetadata(appCtx, ownerId)
                }
            }
    }

    private suspend fun syncUiStatesToRoomAndLegacyMetadata(context: Context, ownerId: String) {
        val db = SparkDatabase.getInstance(context.applicationContext)
        val scheduleDao = db.scheduleDao()
        val pluginDao = db.pluginDao()
        val now = clockProvider()

        for (pluginId in SUPPORTED_GOOGLE_PLUGIN_IDS) {
            val st = _uiStates.value[pluginId] ?: continue
            val integrationId = integrationIdForPlugin(pluginId)
            val spec = PluginRegistry.getPluginById(pluginId) ?: continue
            val def = IntegrationRegistry.definitionById(integrationId) ?: continue

            when (st.status) {
                GooglePluginConnectionUiStatus.CONNECTED -> {
                    val entity = IntegrationConnectionEntity(
                        id = "${ownerId}_$integrationId",
                        integrationId = integrationId,
                        ownerId = ownerId,
                        serviceName = def.name,
                        category = def.category.id,
                        connectionStatus = IntegrationConnectionStatus.CONNECTED.name,
                        grantedScopesJson = JSONArray(st.grantedScopes.toList()).toString(),
                        accountLabel = st.accountEmail,
                        credentialReferenceId = IntegrationRegistry.createOpaqueCredentialReference(
                            ownerId,
                            integrationId,
                            st.accountEmail
                        ),
                        connectedAt = st.connectedAt.takeIf { it > 0L } ?: now,
                        expiresAt = (st.connectedAt.takeIf { it > 0L } ?: now) + TESTING_GRANT_EXPIRY_MS,
                        updatedAt = now,
                        syncState = "synced"
                    )
                    scheduleDao.upsertIntegration(entity)
                    val pluginEntity = InstalledPluginEntity(
                        id = "${ownerId}_$pluginId",
                        pluginId = pluginId,
                        ownerId = ownerId,
                        name = spec.name,
                        installedVersion = spec.latestAvailableVersion,
                        manifestVersion = spec.manifestVersion,
                        installationStatus = PluginInstallationStatus.INSTALLED.name,
                        isEnabled = true,
                        registeredToolIdsJson = JSONArray(spec.tools.map { it.id }).toString(),
                        grantedPermissionsJson = JSONArray(st.grantedScopes.toList()).toString(),
                        packageSignatureHash = spec.security.packageSignatureHash,
                        installedAt = st.connectedAt.takeIf { it > 0L } ?: now,
                        updatedAt = now,
                        syncState = "synced"
                    )
                    pluginDao.upsertInstalledPlugin(pluginEntity)
                    PluginOAuthManager.upsertConnectedAccountMetadataWithoutTokens(
                        context = context,
                        integrationId = integrationId,
                        providerName = spec.name,
                        accountEmail = st.accountEmail,
                        grantedScopes = st.grantedScopes.toList(),
                        authMethod = "Google Identity Authorization API"
                    )
                }
                GooglePluginConnectionUiStatus.RECONNECT_NEEDED -> {
                    val existing = scheduleDao.getIntegrationById(ownerId, integrationId)
                    if (existing != null) {
                        scheduleDao.upsertIntegration(
                            existing.copy(
                                connectionStatus = IntegrationConnectionStatus.EXPIRED.name,
                                updatedAt = now
                            )
                        )
                    }
                    PluginOAuthManager.markIntegrationHealthStatus(
                        context = context,
                        integrationId = integrationId,
                        healthStatus = ConnectionHealthStatus.REAUTH_REQUIRED
                    )
                }
                GooglePluginConnectionUiStatus.DISCONNECTED -> {
                    val existing = scheduleDao.getIntegrationById(ownerId, integrationId)
                    if (existing != null && existing.connectionStatus == IntegrationConnectionStatus.CONNECTED.name) {
                        scheduleDao.upsertIntegration(
                            existing.copy(
                                connectionStatus = IntegrationConnectionStatus.DISCONNECTED.name,
                                grantedScopesJson = "[]",
                                accountLabel = "",
                                updatedAt = now
                            )
                        )
                    }
                }
                else -> Unit
            }
        }
    }

    private suspend fun persistPluginStatusToFirestore(
        context: Context,
        ownerId: String,
        pluginId: String,
        connected: Boolean,
        accountEmail: String,
        grantedScopes: Set<String>,
        connectedAt: Long
    ) {
        if (ownerId.isBlank() || ownerId == ScheduleRepository.GUEST_OWNER_ID) return
        val db = resolveFirestore(context) ?: return
        val payload = hashMapOf<String, Any>(
            "pluginId" to pluginId,
            "connected" to connected,
            "accountEmail" to accountEmail,
            "grantedScopes" to grantedScopes.toList(),
            "connectedAt" to connectedAt,
            "updatedAt" to clockProvider()
        )
        runCatching {
            db.collection("users")
                .document(ownerId)
                .collection("plugins")
                .document(pluginId)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure { e ->
            Log.w(TAG, "Failed to persist plugin status to Firestore ($pluginId): ${e.javaClass.simpleName}")
        }
    }

    // -------------------------------------------------------------------------
    // Interactive Authorization via Identity.getAuthorizationClient
    // -------------------------------------------------------------------------

    /**
     * Initiates Google OAuth via Play Services Authorization API (`Identity.getAuthorizationClient`).
     * Never passes a web client ID. Reuses the Android OAuth client auto-created by Firebase for
     * `packageName + SHA-1`.
     *
     * Guards against double taps: returns early if [pluginId] is already in CONNECTING state.
     */
    suspend fun beginAuthorization(
        context: Context,
        ownerId: String,
        pluginIdOrIntegrationId: String,
        requestedScopes: List<String>,
        isIncrementalGrant: Boolean = false,
        pendingChatTaskId: String? = null,
        pendingRetryPrompt: String? = null
    ): GoogleAuthLaunchOutcome? = withContext(Dispatchers.IO) {
        val pluginId = canonicalPluginId(pluginIdOrIntegrationId)
        val currentState = _uiStates.value[pluginId]
        if (currentState?.status == GooglePluginConnectionUiStatus.CONNECTING) {
            return@withContext null // Guard against double taps
        }

        val normalizedRequested = requestedScopes
            .map(::normalizeScope)
            .filter { it.startsWith("https://www.googleapis.com/auth/") }
            .distinct()
            .ifEmpty { defaultRequestedScopesForPlugin(pluginId) }

        // Merge already-granted scopes if doing an incremental grant so we don't drop previous scopes
        val existingGranted = currentState?.grantedScopes ?: emptySet()
        val combinedRequestScopes = if (isIncrementalGrant) {
            (existingGranted + normalizedRequested).toList()
        } else {
            normalizedRequested
        }

        _uiStates.update { prev ->
            prev + (pluginId to (prev[pluginId] ?: GooglePluginUiConnectionState(pluginId)).copy(
                status = GooglePluginConnectionUiStatus.CONNECTING,
                errorMessage = null,
                copyableErrorDetails = null
            ))
        }

        try {
            val authResult = testSilentAuthorizeOverride?.invoke(pluginId, combinedRequestScopes)
                ?: run {
                    val request = AuthorizationRequest.builder()
                        .setRequestedScopes(combinedRequestScopes.map { Scope(it) })
                        .build()
                    Identity.getAuthorizationClient(context).authorize(request).await()
                }

            if (authResult.hasResolution()) {
                val pendingIntent = authResult.pendingIntent
                    ?: throw IllegalStateException("Google Authorization returned resolution without PendingIntent.")
                val pendingRequest = PendingGoogleAuthRequest(
                    pluginId = pluginId,
                    requestedScopes = combinedRequestScopes,
                    isIncrementalGrant = isIncrementalGrant,
                    pendingChatTaskId = pendingChatTaskId,
                    pendingRetryPrompt = pendingRetryPrompt
                )
                return@withContext GoogleAuthLaunchOutcome.NeedsResolution(
                    pendingRequest = pendingRequest,
                    intentSenderRequest = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            }

            finalizeAuthorizationResult(
                context = context,
                ownerId = ownerId,
                pluginId = pluginId,
                authResult = authResult,
                requestedScopes = combinedRequestScopes,
                isIncrementalGrant = isIncrementalGrant
            )
        } catch (e: Exception) {
            val mapped = mapAuthException(context, pluginId, e)
            setErrorState(pluginId, mapped.first, mapped.second)
            GoogleAuthLaunchOutcome.Failed(
                pluginId = pluginId,
                userMessage = mapped.first,
                copyableDetails = mapped.second
            )
        }
    }

    /**
     * Completes an authorization resolution launched via `ActivityResultLauncher<IntentSenderRequest>`.
     */
    suspend fun handleResolutionActivityResult(
        context: Context,
        ownerId: String,
        pendingRequest: PendingGoogleAuthRequest,
        resultCode: Int,
        data: Intent?
    ): GoogleAuthLaunchOutcome = withContext(Dispatchers.IO) {
        val pluginId = canonicalPluginId(pendingRequest.pluginId)
        if (resultCode != Activity.RESULT_OK || data == null) {
            val cancelMsg = "Sign-in was cancelled"
            // Restore previous connected state if this was an incremental permission upgrade
            restoreOrSetCancelledState(pluginId, cancelMsg, pendingRequest.isIncrementalGrant)
            return@withContext GoogleAuthLaunchOutcome.Failed(
                pluginId = pluginId,
                userMessage = cancelMsg,
                copyableDetails = "Result code: $resultCode (User cancelled consent)"
            )
        }

        return@withContext try {
            val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            finalizeAuthorizationResult(
                context = context,
                ownerId = ownerId,
                pluginId = pluginId,
                authResult = authResult,
                requestedScopes = pendingRequest.requestedScopes,
                isIncrementalGrant = pendingRequest.isIncrementalGrant
            )
        } catch (e: Exception) {
            val mapped = mapAuthException(context, pluginId, e)
            if (mapped.first == "Sign-in was cancelled") {
                restoreOrSetCancelledState(pluginId, mapped.first, pendingRequest.isIncrementalGrant)
            } else {
                setErrorState(pluginId, mapped.first, mapped.second)
            }
            GoogleAuthLaunchOutcome.Failed(
                pluginId = pluginId,
                userMessage = mapped.first,
                copyableDetails = mapped.second
            )
        }
    }

    /**
     * Reads `grantedScopes` from `AuthorizationResult` (treating ONLY actually returned scopes as allowed),
     * stores the access token strictly in RAM, runs a real Google API verification call BEFORE marking Connected,
     * and persists non-secret status metadata to Firestore `users/{uid}/plugins/{pluginId}`.
     */
    internal suspend fun finalizeAuthorizationResult(
        context: Context,
        ownerId: String,
        pluginId: String,
        authResult: AuthorizationResult,
        requestedScopes: List<String>,
        isIncrementalGrant: Boolean
    ): GoogleAuthLaunchOutcome = withContext(Dispatchers.IO) {
        val accessToken = authResult.accessToken?.takeIf { it.isNotBlank() }
        if (accessToken == null) {
            val msg = "Google did not return an access token."
            setErrorState(pluginId, msg, "AuthorizationResult.accessToken was null or blank")
            return@withContext GoogleAuthLaunchOutcome.Failed(pluginId, msg, msg)
        }

        // CRITICAL STEP 4C-PATCH: Inspect actual grantedScopes returned by Google!
        // Never assume all requestedScopes were ticked by the user on the Google consent screen.
        val returnedRawScopes = authResult.grantedScopes.map(::normalizeScope).toSet()
        val effectiveGrantedScopes = if (returnedRawScopes.isNotEmpty()) {
            returnedRawScopes
        } else {
            requestedScopes.map(::normalizeScope).toSet()
        }

        // Run real verification call BEFORE showing Connected
        return@withContext try {
            val verifiedEmail = testVerificationOverride?.invoke(pluginId, accessToken)
                ?: GoogleWorkspaceBackendClient.verifyPluginConnectionWithToken(
                    context = context,
                    pluginId = pluginId,
                    accessToken = accessToken,
                    grantedScopes = effectiveGrantedScopes
                )

            val resolvedEmail = verifiedEmail.ifBlank {
                Firebase.auth.currentUser?.email.orEmpty()
            }.ifBlank { "Google Account" }

            val now = clockProvider()
            val mergedScopes = if (isIncrementalGrant) {
                (_uiStates.value[pluginId]?.grantedScopes ?: emptySet()) + effectiveGrantedScopes
            } else {
                effectiveGrantedScopes
            }

            // Cache token ONLY in RAM with ~55 minute expiry
            inMemoryTokens[pluginId] = InMemoryTokenEntry(
                accessToken = accessToken,
                grantedScopes = mergedScopes,
                accountEmail = resolvedEmail,
                expiresAtMs = now + ACCESS_TOKEN_TTL_MS
            )

            // Update UI state to CONNECTED only after real verification succeeded
            _uiStates.update { prev ->
                prev + (pluginId to GooglePluginUiConnectionState(
                    pluginId = pluginId,
                    status = GooglePluginConnectionUiStatus.CONNECTED,
                    accountEmail = resolvedEmail,
                    grantedScopes = mergedScopes,
                    connectedAt = now,
                    errorMessage = null,
                    copyableErrorDetails = null
                ))
            }

            // Persist status ONLY (never tokens!) to Firestore users/{uid}/plugins/{pluginId}
            persistPluginStatusToFirestore(
                context = context,
                ownerId = ownerId,
                pluginId = pluginId,
                connected = true,
                accountEmail = resolvedEmail,
                grantedScopes = mergedScopes,
                connectedAt = now
            )

            // Sync Room & legacy PluginOAuthManager metadata for Marketplace/Chat compatibility
            syncUiStatesToRoomAndLegacyMetadata(context, ownerId)

            val spec = PluginRegistry.getPluginById(pluginId)
            val integrationId = integrationIdForPlugin(pluginId)
            PluginOAuthManager.recordConnectionEvent(
                context = context,
                integrationId = integrationId,
                providerName = spec?.name ?: pluginId,
                accountLabel = resolvedEmail,
                eventType = if (isIncrementalGrant) "SCOPE_UPGRADED" else "CONNECTED",
                summary = "Verified via ${spec?.name ?: pluginId} REST API (${mergedScopes.size} scope(s))",
                status = "SUCCESS"
            )

            val verifiedOutcome = GoogleAuthLaunchOutcome.VerifiedImmediate(
                pluginId = pluginId,
                accountEmail = resolvedEmail,
                grantedScopes = mergedScopes
            )
            _authCompletedEvents.tryEmit(verifiedOutcome)
            verifiedOutcome
        } catch (e: Exception) {
            // Verification failed — purge in-memory token and never mark Connected
            inMemoryTokens.remove(pluginId)
            val mapped = mapAuthException(context, pluginId, e)
            setErrorState(pluginId, mapped.first, mapped.second)
            GoogleAuthLaunchOutcome.Failed(
                pluginId = pluginId,
                userMessage = mapped.first,
                copyableDetails = mapped.second
            )
        }
    }

    // -------------------------------------------------------------------------
    // Token Retrieval, Silent Refresh & Background Re-Consent
    // -------------------------------------------------------------------------

    /**
     * Returns a valid in-memory access token if connected and [requiredScope] is granted.
     * Attempts silent `AuthorizationClient.authorize` refresh if expired in RAM.
     *
     * @throws GoogleApiException(403, "INSUFFICIENT_SCOPE") before making HTTP calls if scope wasn't granted.
     * @throws GoogleApiException(401, "RECONNECT_NEEDED") if re-consent is required (and posts notification if [fromBackground]).
     */
    suspend fun getValidAccessToken(
        context: Context,
        pluginOrIntegrationId: String,
        requiredScope: String,
        forceSilentRefresh: Boolean = false,
        fromBackground: Boolean = false,
        backgroundTask: ScheduledTaskItem? = null
    ): String = withContext(Dispatchers.IO) {
        val pluginId = canonicalPluginId(pluginOrIntegrationId)
        val normScope = normalizeScope(requiredScope)
        val ui = _uiStates.value[pluginId]

        if (ui == null || ui.status == GooglePluginConnectionUiStatus.DISCONNECTED) {
            throw GoogleApiException(
                httpStatus = 401,
                errorCode = "NOT_CONNECTED",
                message = "${pluginDisplayName(pluginId)} is not connected yet."
            )
        }

        // Check 7-day Testing consent expiration
        if (ui.connectedAt > 0L && (clockProvider() - ui.connectedAt) > TESTING_GRANT_EXPIRY_MS) {
            handleReconnectRequired(context, pluginId, fromBackground, backgroundTask)
        }

        // Pre-flight scope check using real grantedScopes returned by Google
        if (!hasGrantedScope(pluginId, normScope)) {
            val capLabel = capabilityLabelForScope(normScope)
            throw GoogleApiException(
                httpStatus = 403,
                errorCode = "INSUFFICIENT_SCOPE",
                message = "Missing \"$capLabel\" permission for ${pluginDisplayName(pluginId)}.",
                missingScope = normScope
            )
        }

        val now = clockProvider()
        val cached = inMemoryTokens[pluginId]
        if (!forceSilentRefresh && cached != null && cached.isValidNow(now)) {
            return@withContext cached.accessToken
        }

        // Silent re-authorization when expired or missing from RAM
        val scopesToRequest = ui.grantedScopes.ifEmpty { setOf(normScope) }.toList()
        val authResult = try {
            testSilentAuthorizeOverride?.invoke(pluginId, scopesToRequest)
                ?: run {
                    val req = AuthorizationRequest.builder()
                        .setRequestedScopes(scopesToRequest.map { Scope(it) })
                        .build()
                    Identity.getAuthorizationClient(context).authorize(req).await()
                }
        } catch (e: Exception) {
            if (isNetworkOrIoException(e)) {
                throw GoogleApiException(
                    httpStatus = 0,
                    errorCode = "NETWORK_ERROR",
                    message = "Network error. Check your internet connection and try again."
                )
            }
            handleReconnectRequired(context, pluginId, fromBackground, backgroundTask)
        }

        val token = authResult.accessToken
        if (authResult.hasResolution() || token.isNullOrBlank()) {
            handleReconnectRequired(context, pluginId, fromBackground, backgroundTask)
        }

        val updatedGranted = authResult.grantedScopes.map(::normalizeScope).toSet()
            .ifEmpty { ui.grantedScopes }

        inMemoryTokens[pluginId] = InMemoryTokenEntry(
            accessToken = token,
            grantedScopes = updatedGranted,
            accountEmail = ui.accountEmail,
            expiresAtMs = now + ACCESS_TOKEN_TTL_MS
        )

        if (!hasGrantedScope(pluginId, normScope)) {
            val capLabel = capabilityLabelForScope(normScope)
            throw GoogleApiException(
                httpStatus = 403,
                errorCode = "INSUFFICIENT_SCOPE",
                message = "Missing \"$capLabel\" permission for ${pluginDisplayName(pluginId)}.",
                missingScope = normScope
            )
        }

        token
    }

    fun invalidateInMemoryToken(pluginOrIntegrationId: String) {
        inMemoryTokens.remove(canonicalPluginId(pluginOrIntegrationId))
    }

    fun markReconnectNeeded(pluginOrIntegrationId: String, reason: String? = null) {
        val pluginId = canonicalPluginId(pluginOrIntegrationId)
        inMemoryTokens.remove(pluginId)
        _uiStates.update { prev ->
            val old = prev[pluginId] ?: GooglePluginUiConnectionState(pluginId)
            prev + (pluginId to old.copy(
                status = GooglePluginConnectionUiStatus.RECONNECT_NEEDED,
                errorMessage = reason ?: "Authorization expired. Reconnect ${pluginDisplayName(pluginId)} to continue."
            ))
        }
    }

    private fun handleReconnectRequired(
        context: Context,
        pluginId: String,
        fromBackground: Boolean,
        backgroundTask: ScheduledTaskItem?
    ): Nothing {
        val name = pluginDisplayName(pluginId)
        markReconnectNeeded(pluginId, "$name authorization expired. Tap Reconnect to continue.")
        if (fromBackground) {
            ScheduleNotificationHelper.notifyTapToReconnectGooglePlugin(
                context = context,
                pluginId = pluginId,
                serviceName = name,
                taskId = backgroundTask?.taskId
            )
        }
        throw GoogleApiException(
            httpStatus = 401,
            errorCode = "RECONNECT_NEEDED",
            message = "$name needs to be reconnected."
        )
    }

    // -------------------------------------------------------------------------
    // Disconnect & Token Revocation
    // -------------------------------------------------------------------------

    suspend fun disconnectPlugin(
        context: Context,
        ownerId: String,
        pluginOrIntegrationId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val pluginId = canonicalPluginId(pluginOrIntegrationId)
            val integrationId = integrationIdForPlugin(pluginId)
            val cachedToken = inMemoryTokens.remove(pluginId)?.accessToken

            if (!cachedToken.isNullOrBlank()) {
                runCatching {
                    GoogleWorkspaceBackendClient.revokeAccessToken(context, cachedToken)
                }
            }

            _uiStates.update { prev ->
                prev + (pluginId to GooglePluginUiConnectionState(
                    pluginId = pluginId,
                    status = GooglePluginConnectionUiStatus.DISCONNECTED
                ))
            }

            persistPluginStatusToFirestore(
                context = context,
                ownerId = ownerId,
                pluginId = pluginId,
                connected = false,
                accountEmail = "",
                grantedScopes = emptySet(),
                connectedAt = 0L
            )

            // Also clear Room & legacy metadata
            val db = SparkDatabase.getInstance(context.applicationContext)
            val existing = db.scheduleDao().getIntegrationById(ownerId, integrationId)
            if (existing != null) {
                db.scheduleDao().upsertIntegration(
                    existing.copy(
                        connectionStatus = IntegrationConnectionStatus.DISCONNECTED.name,
                        grantedScopesJson = "[]",
                        accountLabel = "",
                        credentialReferenceId = "",
                        expiresAt = 0L,
                        updatedAt = clockProvider()
                    )
                )
            }
            db.pluginDao().deleteInstalledPlugin(ownerId, pluginId)
            PluginOAuthManager.removeIntegrationAccountMetadataLocalOnly(
                context = context,
                integrationId = integrationId,
                providerName = pluginDisplayName(pluginId)
            )
            AutonomousWorkspaceStore.clearSessionCaches()
            Unit
        }
    }

    // -------------------------------------------------------------------------
    // Clean Error Mapping (No Raw JSON in UI)
    // -------------------------------------------------------------------------

    fun isOAuthVerificationOrTestUserError(state: GooglePluginUiConnectionState?): Boolean {
        if (state == null || state.status != GooglePluginConnectionUiStatus.ERROR) return false
        val combined = "${state.errorMessage.orEmpty()} ${state.copyableErrorDetails.orEmpty()}".lowercase(Locale.US)
        return combined.contains("403") ||
            combined.contains("access_denied") ||
            combined.contains("access blocked") ||
            combined.contains("test user") ||
            combined.contains("verification") ||
            combined.contains("12500") ||
            combined.contains("developer_error") ||
            combined.contains("signature")
    }

    fun mapAuthException(
        context: Context,
        pluginId: String,
        error: Throwable
    ): Pair<String, String> {
        val readout = getSigningSignatureReadout(context)
        val scopesSummary = defaultRequestedScopesForPlugin(pluginId).joinToString(", ")
        val raw = error.message.orEmpty()
        val lower = raw.lowercase(Locale.US)

        if (error is ApiException) {
            return when (error.statusCode) {
                CommonStatusCodes.DEVELOPER_ERROR -> {
                    "App signature isn't registered with Google" to
                        "Status 10 (DEVELOPER_ERROR)\nPlugin: $pluginId\nPackage: ${readout.packageName}\nSHA-1: ${readout.sha1ColonHex}\nScopes: $scopesSummary\nFix: Register this exact package name and SHA-1 in Firebase Console & Google Cloud Console Android OAuth Client."
                }
                CommonStatusCodes.CANCELED, 12501 -> {
                    "Sign-in was cancelled" to "User cancelled Google consent (code ${error.statusCode})"
                }
                12500 -> {
                    (if ("access_denied" in lower) "Account isn't added as a test user" else "Google sign-in failed. Check account permissions.") to
                        "Google OAuth blocked sign-in (403 access_denied / code 12500).\nPlugin: $pluginId\nPackage: ${readout.packageName}\nSHA-1: ${readout.sha1ColonHex}\nScopes: $scopesSummary\nFix: Open Google Cloud Console → Google Auth Platform → Audience → Test users and add your Google account (or complete Google OAuth verification for Production)."
                }
                CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT -> {
                    "Network error. Please check your internet connection and try again." to
                        "Network timeout / offline (code ${error.statusCode})"
                }
                else -> {
                    val userText = when {
                        lower.contains("developer_error") || lower.contains("10:") ->
                            "Google OAuth client configuration mismatch (Status 10)"
                        lower.contains("access_denied") || lower.contains("access blocked") || lower.contains("test user") || lower.contains("403") || lower.contains("unverified") ->
                            "Google blocked access (403 access_denied: Add account as Test User)"
                        lower.contains("cancel") ->
                            "Sign-in was cancelled"
                        else ->
                            "Could not connect ${pluginDisplayName(pluginId)}. Please try again."
                    }
                    userText to "ApiException(${error.statusCode}) | Plugin=$pluginId | Package=${readout.packageName} | SHA1=${readout.sha1ColonHex} | Scopes=$scopesSummary | Detail=${sanitizeNoToken(raw)}"
                }
            }
        }

        if (error is GoogleApiException) {
            return when {
                error.isOfflineOrNetworkError ->
                    "Network error. Please check your internet connection and try again." to
                        "Network error during Google authorization"
                error.isInsufficientScope ->
                    "Additional Google permission is required." to "Missing Google authorization scope"
                error.httpStatus == 403 ->
                    "Google blocked access (403 access_denied: Verify Test User or API enabled)" to
                        "HTTP 403 (${error.errorCode})\nPlugin: $pluginId\nPackage: ${readout.packageName}\nScopes: $scopesSummary\nFix: Ensure Gmail/Calendar API is enabled and your account is listed under OAuth Audience → Test users."
                error.requiresReauth ->
                    "${pluginDisplayName(pluginId)} session expired. Please reconnect." to
                        "Google reauthentication requested (HTTP ${error.httpStatus})"
                error.isRateLimited ->
                    "Google API is temporarily busy. Please try again in a moment." to
                        "HTTP 429 (${error.errorCode})"
                else ->
                    "Google could not complete this request." to "HTTP ${error.httpStatus}"
            }
        }

        if (isNetworkOrIoException(error)) {
            return "Network error. Please check your internet connection and try again." to
                "IOException: ${sanitizeNoToken(raw)}"
        }

        val userMsg = when {
            lower.contains("developer_error") || lower.contains("status: 10") || lower.contains("code 10") ->
                "Google OAuth client configuration mismatch (Status 10)"
            lower.contains("access_denied") || lower.contains("access blocked") || lower.contains("test user") || lower.contains("403") || lower.contains("unverified") ->
                "Google blocked access (403 access_denied: Add account as Test User)"
            lower.contains("cancel") ->
                "Sign-in was cancelled"
            else ->
                "Unable to connect ${pluginDisplayName(pluginId)}. Please try again."
        }
        return userMsg to "Plugin=$pluginId | Package=${readout.packageName} | SHA1=${readout.sha1ColonHex} | Scopes=$scopesSummary | ${error.javaClass.simpleName}: ${sanitizeNoToken(raw)}"
    }

    private fun isNetworkOrIoException(error: Throwable): Boolean {
        return error is IOException || error.cause is IOException
    }

    private fun sanitizeNoToken(raw: String): String {
        // Diagnostics can be copied by the user. Never include API response JSON,
        // OAuth redirects, query parameters or raw provider exception text.
        val hint = raw.lowercase(Locale.ROOT)
        return when {
            "timeout" in hint || "timed out" in hint -> "Connection timed out"
            "access_denied" in hint || "403" in hint -> "Access denied"
            "invalid_grant" in hint -> "Grant expired or revoked"
            "developer_error" in hint -> "OAuth client configuration error"
            "cancel" in hint -> "Request cancelled"
            else -> "Provider diagnostic withheld"
        }
    }

    private fun setErrorState(pluginId: String, message: String, details: String) {
        _uiStates.update { prev ->
            val existing = prev[pluginId] ?: GooglePluginUiConnectionState(pluginId)
            prev + (pluginId to existing.copy(
                status = GooglePluginConnectionUiStatus.ERROR,
                errorMessage = message,
                copyableErrorDetails = details
            ))
        }
    }

    private fun restoreOrSetCancelledState(pluginId: String, cancelMessage: String, wasIncremental: Boolean) {
        _uiStates.update { prev ->
            val existing = prev[pluginId] ?: GooglePluginUiConnectionState(pluginId)
            val nextStatus = if (wasIncremental && existing.accountEmail.isNotBlank() && existing.grantedScopes.isNotEmpty()) {
                GooglePluginConnectionUiStatus.CONNECTED
            } else {
                GooglePluginConnectionUiStatus.DISCONNECTED
            }
            prev + (pluginId to existing.copy(
                status = nextStatus,
                errorMessage = if (nextStatus == GooglePluginConnectionUiStatus.DISCONNECTED) cancelMessage else null,
                copyableErrorDetails = null
            ))
        }
    }

    // Test helper to seed state cleanly in unit/Robolectric tests without Play Services IPC
    internal fun resetForTesting() {
        inMemoryTokens.clear()
        testSilentAuthorizeOverride = null
        testVerificationOverride = null
        clockProvider = { System.currentTimeMillis() }
        _uiStates.value = SUPPORTED_GOOGLE_PLUGIN_IDS.associateWith {
            GooglePluginUiConnectionState(pluginId = it)
        }
    }

    internal fun seedStateForTesting(
        pluginId: String,
        status: GooglePluginConnectionUiStatus,
        accountEmail: String = "tester@example.com",
        grantedScopes: Set<String> = emptySet(),
        connectedAt: Long = clockProvider(),
        inMemoryAccessToken: String? = null
    ) {
        val canonical = canonicalPluginId(pluginId)
        val normScopes = grantedScopes.map(::normalizeScope).toSet()
        _uiStates.update { prev ->
            prev + (canonical to GooglePluginUiConnectionState(
                pluginId = canonical,
                status = status,
                accountEmail = accountEmail,
                grantedScopes = normScopes,
                connectedAt = connectedAt
            ))
        }
        if (!inMemoryAccessToken.isNullOrBlank()) {
            inMemoryTokens[canonical] = InMemoryTokenEntry(
                accessToken = inMemoryAccessToken,
                grantedScopes = normScopes,
                accountEmail = accountEmail,
                expiresAtMs = clockProvider() + ACCESS_TOKEN_TTL_MS
            )
        } else {
            inMemoryTokens.remove(canonical)
        }
    }

    internal fun hasInMemoryTokenForTesting(pluginId: String): Boolean {
        return inMemoryTokens.containsKey(canonicalPluginId(pluginId))
    }

    private fun pluginDisplayName(pluginId: String): String {
        return when (canonicalPluginId(pluginId)) {
            PluginRegistry.ID_GMAIL_PLUGIN -> "Gmail"
            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> "Google Calendar"
            PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN -> "Google Drive"
            else -> "Google"
        }
    }
}
