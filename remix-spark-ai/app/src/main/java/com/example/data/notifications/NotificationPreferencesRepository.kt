package com.example.data.notifications

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.repository.OperationType
import com.example.data.repository.handleFirestoreError
import com.example.util.UiPrefs
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class NotificationPreferencesSyncState(
    val settings: NotificationSettings = NotificationSettings(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSignedIn: Boolean = false,
    val errorMessage: String? = null,
    val lastSyncedAtMs: Long = 0L
)

/**
 * Persists per-user notification preferences to Firestore at `users/{uid}/settings/notifications`
 * with a synchronous per-UID SharedPreferences cache so background workers and offline sessions
 * always evaluate the user's latest settings.
 */
class NotificationPreferencesRepository(
    private val db: FirebaseFirestore,
    private val appContext: Context? = null
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        appContext = context.applicationContext
    )

    private val auth: FirebaseAuth?
        get() = try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }

    private fun currentSignedInUid(): String? {
        val user = auth?.currentUser ?: return null
        return user.uid.takeIf { it.isNotBlank() && !user.isAnonymous }
    }

    suspend fun saveSettings(
        next: NotificationSettings,
        targetUid: String? = null
    ): Result<NotificationSettings> {
        val uid = targetUid ?: currentSignedInUid()
        val clean = next.normalized(uid.orEmpty())

        appContext?.let { ctx ->
            cacheForUid(ctx, uid ?: GUEST_BUCKET, clean)
            applySideEffects(ctx, clean)
        }
        _syncState.value = _syncState.value.copy(
            settings = clean,
            errorMessage = null,
            lastSyncedAtMs = System.currentTimeMillis()
        )

        if (uid.isNullOrBlank()) {
            return Result.success(clean)
        }

        val path = "users/$uid/settings/$DOC_ID_NOTIFICATIONS"
        return try {
            _syncState.value = _syncState.value.copy(isSaving = true, errorMessage = null)
            db.collection("users")
                .document(uid)
                .collection("settings")
                .document(DOC_ID_NOTIFICATIONS)
                .set(clean.toFirestoreMap(uid), SetOptions.merge())
                .await()

            _syncState.value = _syncState.value.copy(
                settings = clean,
                isSaving = false,
                isSignedIn = true,
                errorMessage = null,
                lastSyncedAtMs = System.currentTimeMillis()
            )
            Result.success(clean)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            _syncState.value = _syncState.value.copy(
                isSaving = false,
                errorMessage = "Saved locally; cloud sync will retry."
            )
            Result.failure(e)
        }
    }

    companion object {
        const val DOC_ID_NOTIFICATIONS = "notifications"
        private const val TAG = "NotifPrefsRepo"
        private const val PREFS_NAME = "spark_notification_settings_v1"
        private const val GUEST_BUCKET = "guest"
        private const val KEY_ACTIVE_BUCKET = "active_bucket"
        private const val KEY_SETTINGS_PREFIX = "notif_settings_"

        private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val _syncState = MutableStateFlow(NotificationPreferencesSyncState())
        val syncState: StateFlow<NotificationPreferencesSyncState> = _syncState.asStateFlow()

        private var activeUid: String? = null
        private var activeListener: ListenerRegistration? = null
        private var authListenerRegistered = false

        @Synchronized
        fun initializeIfNeeded(context: Context) {
            val appCtx = context.applicationContext ?: context
            SparkNotificationCenter.ensureAllChannels(appCtx)

            val authInstance = try {
                Firebase.auth
            } catch (_: Exception) {
                null
            }

            if (!authListenerRegistered && authInstance != null) {
                authListenerRegistered = true
                authInstance.addAuthStateListener { firebaseAuth ->
                    val user = firebaseAuth.currentUser
                    val uid = user?.uid?.takeIf { it.isNotBlank() && !user.isAnonymous }
                    attachForUid(appCtx, uid)
                }
            }

            val currentUid = authInstance?.currentUser
                ?.takeIf { !it.isAnonymous && it.uid.isNotBlank() }
                ?.uid
            attachForUid(appCtx, currentUid)
        }

        /**
         * Reads the latest locally cached settings synchronously (safe for WorkManager / BroadcastReceivers).
         */
        fun currentSettings(context: Context? = null): NotificationSettings {
            val inMemory = _syncState.value.settings
            if (context == null) return inMemory
            if (activeUid != null || _syncState.value.lastSyncedAtMs > 0L) {
                return inMemory
            }
            val appCtx = context.applicationContext ?: context
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val bucket = prefs.getString(KEY_ACTIVE_BUCKET, GUEST_BUCKET) ?: GUEST_BUCKET
            return loadCachedForUid(appCtx, bucket) ?: migrateFromLegacyUiPrefs(appCtx, "")
        }

        fun updateAsync(
            context: Context,
            transform: (NotificationSettings) -> NotificationSettings
        ) {
            val appCtx = context.applicationContext ?: context
            val updated = transform(currentSettings(appCtx))
            _syncState.value = _syncState.value.copy(settings = updated)
            val bucket = activeUid ?: GUEST_BUCKET
            cacheForUid(appCtx, bucket, updated)
            applySideEffects(appCtx, updated)

            repoScope.launch {
                try {
                    NotificationPreferencesRepository(appCtx).saveSettings(updated, activeUid)
                } catch (e: Exception) {
                    Log.w(TAG, "Background notification settings save failed: ${e.message}")
                }
            }
        }

        @Synchronized
        private fun attachForUid(appCtx: Context, uid: String?) {
            if (uid == activeUid && (uid == null || activeListener != null) && _syncState.value.lastSyncedAtMs > 0L) {
                return
            }
            activeListener?.remove()
            activeListener = null
            activeUid = uid

            val bucket = uid ?: GUEST_BUCKET
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ACTIVE_BUCKET, bucket)
                .apply()

            val cached = loadCachedForUid(appCtx, bucket) ?: migrateFromLegacyUiPrefs(appCtx, uid.orEmpty())
            _syncState.value = NotificationPreferencesSyncState(
                settings = cached,
                isLoading = uid != null,
                isSignedIn = uid != null,
                lastSyncedAtMs = System.currentTimeMillis()
            )
            applySideEffects(appCtx, cached)

            if (uid == null) return

            val db = try {
                FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
            } catch (e: Exception) {
                Log.w(TAG, "Firestore unavailable for notification settings: ${e.message}")
                return
            }

            val docRef = db.collection("users")
                .document(uid)
                .collection("settings")
                .document(DOC_ID_NOTIFICATIONS)

            activeListener = docRef.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.GET, "users/$uid/settings/$DOC_ID_NOTIFICATIONS")
                    _syncState.value = _syncState.value.copy(isLoading = false)
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    val data = snapshot.data.orEmpty()
                    val remote = NotificationSettings.fromFirestoreMap(data, uid)
                    cacheForUid(appCtx, uid, remote)
                    applySideEffects(appCtx, remote)
                    _syncState.value = _syncState.value.copy(
                        settings = remote,
                        isLoading = false,
                        isSignedIn = true,
                        errorMessage = null,
                        lastSyncedAtMs = System.currentTimeMillis()
                    )
                } else {
                    _syncState.value = _syncState.value.copy(isLoading = false, isSignedIn = true)
                }
            }
        }

        private fun migrateFromLegacyUiPrefs(appCtx: Context, uid: String): NotificationSettings {
            val legacy = UiPrefs.stateFlow.value
            return NotificationSettings(
                userId = uid,
                muteAll = !legacy.notificationsEnabled,
                responses = if (legacy.notifResponses) {
                    NotificationDeliveryMode.PUSH_AND_IN_APP
                } else {
                    NotificationDeliveryMode.OFF
                },
                schedules = if (legacy.notifTasks) {
                    NotificationDeliveryMode.PUSH_AND_IN_APP
                } else {
                    NotificationDeliveryMode.OFF
                },
                sparkAgent = if (legacy.notifTasks) {
                    NotificationDeliveryMode.PUSH_AND_IN_APP
                } else {
                    NotificationDeliveryMode.OFF
                }
            ).normalized(uid)
        }

        private fun applySideEffects(appCtx: Context, settings: NotificationSettings) {
            try {
                if (UiPrefs.stateFlow.value.notificationsEnabled == settings.muteAll) {
                    UiPrefs.setNotificationsEnabled(appCtx, !settings.muteAll)
                }
            } catch (_: Exception) {
            }
            try {
                PersonalizedTipScheduler.syncSchedule(appCtx, settings)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to sync personalized tip schedule: ${e.message}")
            }
        }

        internal fun cacheForUid(context: Context?, bucket: String, settings: NotificationSettings) {
            if (context == null) return
            try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("$KEY_SETTINGS_PREFIX$bucket", settings.toJson().toString())
                    .apply()
            } catch (_: Exception) {
            }
        }

        internal fun loadCachedForUid(context: Context?, bucket: String): NotificationSettings? {
            if (context == null) return null
            return try {
                val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString("$KEY_SETTINGS_PREFIX$bucket", null) ?: return null
                NotificationSettings.fromJson(JSONObject(raw), if (bucket == GUEST_BUCKET) "" else bucket)
            } catch (_: Exception) {
                null
            }
        }
    }
}
