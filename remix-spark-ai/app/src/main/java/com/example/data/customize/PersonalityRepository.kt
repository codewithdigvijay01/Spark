package com.example.data.customize

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.repository.OperationType
import com.example.data.repository.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class PersonalitySyncState(
    val settings: PersonalitySettings = PersonalitySettings.defaults(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSignedIn: Boolean = false,
    val errorMessage: String? = null,
    val lastSavedAtMs: Long = 0L
)

/**
 * Repository persisting Spark AI Personality preferences to Firestore at
 * `users/{uid}/settings/personality` with per-UID SharedPreferences cache for offline/prompt readiness.
 *
 * Accepts [FirebaseFirestore] directly for testability against the local Firestore emulator,
 * while resolving the named database (`R.string.firestore_database_id`) in its Context constructor.
 */
class PersonalityRepository(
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
            FirebaseAuth.getInstance(db.app)
        } catch (_: Exception) {
            null
        }

    private fun currentSignedInUid(): String? {
        val user = auth?.currentUser ?: return null
        return user.uid.takeIf { it.isNotBlank() && !user.isAnonymous }
    }

    suspend fun loadPersonalitySettings(targetUid: String? = null): Result<PersonalitySettings> {
        val uid = targetUid ?: currentSignedInUid()
            ?: return Result.failure(IllegalStateException("User must be signed in to load cloud personality settings."))
        val path = "users/$uid/settings/${PersonalitySettings.DOC_ID_PERSONALITY}"
        return try {
            val snap = db.collection("users")
                .document(uid)
                .collection("settings")
                .document(PersonalitySettings.DOC_ID_PERSONALITY)
                .get()
                .await()

            val loaded = if (snap.exists()) {
                (snap.toObject(PersonalitySettings::class.java) ?: PersonalitySettings.defaults(uid))
                    .normalized(uid)
            } else {
                PersonalitySettings.defaults(uid)
            }
            cacheForUid(appContext, uid, loaded)
            Result.success(loaded)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun savePersonalitySettings(
        settings: PersonalitySettings,
        targetUid: String? = null
    ): Result<PersonalitySettings> {
        val uid = targetUid ?: currentSignedInUid()
            ?: return Result.failure(IllegalStateException("Sign in with Google to save Personality settings to your account."))
        val path = "users/$uid/settings/${PersonalitySettings.DOC_ID_PERSONALITY}"
        val clean = settings.normalized(uid)

        return try {
            val payload = hashMapOf<String, Any>(
                "userId" to uid,
                "styleTone" to clean.styleTone,
                "warmth" to clean.warmth,
                "enthusiasm" to clean.enthusiasm,
                "headersAndLists" to clean.headersAndLists,
                "emoji" to clean.emoji,
                "customInstructions" to clean.customInstructions,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users")
                .document(uid)
                .collection("settings")
                .document(PersonalitySettings.DOC_ID_PERSONALITY)
                .set(payload, SetOptions.merge())
                .await()

            cacheForUid(appContext, uid, clean)
            Result.success(clean)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "PersonalityRepository"
        private const val PREFS_NAME = "spark_personality_settings_v1"

        private val _syncState = MutableStateFlow(PersonalitySyncState())
        val syncState: StateFlow<PersonalitySyncState> = _syncState.asStateFlow()

        private var activeUid: String? = null
        private var activeListener: ListenerRegistration? = null
        private var authListenerRegistered = false

        @Synchronized
        fun initializeIfNeeded(context: Context) {
            val appCtx = context.applicationContext ?: context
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

        @Synchronized
        private fun attachForUid(appContext: Context, uid: String?) {
            if (uid == activeUid && (uid == null || activeListener != null)) {
                return
            }

            activeListener?.remove()
            activeListener = null
            activeUid = uid

            if (uid == null) {
                val guestCached = loadCachedForUid(appContext, "guest")
                _syncState.value = PersonalitySyncState(
                    settings = guestCached,
                    isLoading = false,
                    isSaving = false,
                    isSignedIn = false,
                    errorMessage = null
                )
                return
            }

            val cached = loadCachedForUid(appContext, uid)
            _syncState.value = _syncState.value.copy(
                settings = cached,
                isLoading = true,
                isSignedIn = true,
                errorMessage = null
            )

            try {
                val db = FirebaseFirestore.getInstance(
                    appContext.getString(R.string.firestore_database_id)
                )
                val path = "users/$uid/settings/${PersonalitySettings.DOC_ID_PERSONALITY}"
                activeListener = db.collection("users")
                    .document(uid)
                    .collection("settings")
                    .document(PersonalitySettings.DOC_ID_PERSONALITY)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            handleFirestoreError(error, OperationType.GET, path)
                            val friendlyError = if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                "Permission denied loading Personality settings."
                            } else {
                                error.localizedMessage ?: "Unable to sync Personality settings."
                            }
                            _syncState.value = _syncState.value.copy(
                                isLoading = false,
                                isSignedIn = true,
                                errorMessage = friendlyError
                            )
                            return@addSnapshotListener
                        }

                        val remote = if (snapshot != null && snapshot.exists()) {
                            (snapshot.toObject(PersonalitySettings::class.java)
                                ?: PersonalitySettings.defaults(uid)).normalized(uid)
                        } else {
                            PersonalitySettings.defaults(uid)
                        }
                        cacheForUid(appContext, uid, remote)
                        _syncState.value = _syncState.value.copy(
                            settings = remote,
                            isLoading = false,
                            isSignedIn = true,
                            errorMessage = null
                        )
                    }
            } catch (e: Exception) {
                Log.w(TAG, "Failed attaching Personality snapshot listener", e)
                _syncState.value = _syncState.value.copy(
                    isLoading = false,
                    isSignedIn = true,
                    errorMessage = e.localizedMessage
                )
            }
        }

        fun getCurrentSettings(context: Context): PersonalitySettings {
            initializeIfNeeded(context)
            return _syncState.value.settings
        }

        fun buildCurrentPromptBlock(
            context: Context,
            isSpokenVoiceMode: Boolean = false
        ): String {
            val settings = getCurrentSettings(context)
            return PersonalityPromptBuilder.buildSystemPromptBlock(
                settings = settings,
                isSpokenVoiceMode = isSpokenVoiceMode
            )
        }

        suspend fun saveFromUi(
            context: Context,
            updated: PersonalitySettings
        ): Result<PersonalitySettings> {
            val appCtx = context.applicationContext ?: context
            initializeIfNeeded(appCtx)
            val uid = try {
                Firebase.auth.currentUser
                    ?.takeIf { !it.isAnonymous && it.uid.isNotBlank() }
                    ?.uid
            } catch (_: Exception) {
                null
            }

            if (uid == null) {
                return Result.failure(
                    IllegalStateException("Sign in with Google to save Personality to your cloud profile.")
                )
            }

            _syncState.value = _syncState.value.copy(isSaving = true, errorMessage = null)
            val result = PersonalityRepository(appCtx).savePersonalitySettings(updated, uid)
            result.onSuccess { saved ->
                cacheForUid(appCtx, uid, saved)
                _syncState.value = _syncState.value.copy(
                    settings = saved,
                    isSaving = false,
                    isSignedIn = true,
                    errorMessage = null,
                    lastSavedAtMs = System.currentTimeMillis()
                )
            }.onFailure { err ->
                _syncState.value = _syncState.value.copy(
                    isSaving = false,
                    errorMessage = err.localizedMessage ?: "Failed to save Personality settings."
                )
            }
            return result
        }

        fun saveGuestLocalSettings(context: Context, updated: PersonalitySettings): PersonalitySettings {
            val appCtx = context.applicationContext ?: context
            val clean = updated.normalized("guest")
            cacheForUid(appCtx, "guest", clean)
            _syncState.value = _syncState.value.copy(
                settings = clean,
                isSaving = false,
                errorMessage = null,
                lastSavedAtMs = System.currentTimeMillis()
            )
            return clean
        }

        private fun cacheForUid(context: Context?, uid: String, settings: PersonalitySettings) {
            val ctx = context ?: return
            try {
                val json = JSONObject().apply {
                    put("userId", uid)
                    put("styleTone", settings.styleTone)
                    put("warmth", settings.warmth)
                    put("enthusiasm", settings.enthusiasm)
                    put("headersAndLists", settings.headersAndLists)
                    put("emoji", settings.emoji)
                    put("customInstructions", settings.customInstructions)
                }.toString()
                ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("cache_$uid", json)
                    .apply()
            } catch (e: Exception) {
                Log.w(TAG, "Failed caching personality settings locally", e)
            }
        }

        private fun loadCachedForUid(context: Context, uid: String): PersonalitySettings {
            return try {
                val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString("cache_$uid", null)
                    ?: return PersonalitySettings.defaults(if (uid == "guest") "" else uid)
                val obj = JSONObject(raw)
                PersonalitySettings(
                    userId = if (uid == "guest") "" else uid,
                    styleTone = obj.optString("styleTone", PersonalityStyle.DEFAULT.id),
                    warmth = obj.optInt("warmth", 1),
                    enthusiasm = obj.optInt("enthusiasm", 1),
                    headersAndLists = obj.optInt("headersAndLists", 1),
                    emoji = obj.optInt("emoji", 1),
                    customInstructions = obj.optString("customInstructions", "")
                ).normalized(if (uid == "guest") "" else uid)
            } catch (_: Exception) {
                PersonalitySettings.defaults(if (uid == "guest") "" else uid)
            }
        }
    }
}
