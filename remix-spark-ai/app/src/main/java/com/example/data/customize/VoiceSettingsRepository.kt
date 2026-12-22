package com.example.data.customize

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.repository.OperationType
import com.example.data.repository.handleFirestoreError
import com.example.voice.VoiceCatalog
import com.example.voice.VoicePreferences
import com.example.voice.VoiceToneOption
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

data class CloudVoiceSettings(
    val userId: String = "",
    val voiceId: String = VoiceCatalog.DEFAULT_MALE_VOICE_ID,
    val tone: String = VoiceToneOption.FRIENDLY.id,
    val language: String = VoiceCatalog.DEFAULT_LANGUAGE_ID
) {
    fun normalized(uid: String = userId): CloudVoiceSettings {
        return CloudVoiceSettings(
            userId = uid,
            voiceId = VoiceCatalog.findVoice(voiceId).id,
            tone = VoiceToneOption.fromId(tone).id,
            language = VoiceCatalog.findLanguage(language).id
        )
    }
}

data class VoiceSyncState(
    val settings: CloudVoiceSettings = CloudVoiceSettings(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSignedIn: Boolean = false,
    val errorMessage: String? = null,
    val lastSavedAtMs: Long = 0L
)

/**
 * Persists Assistant Voice preferences (Spark voice, tone, language) to Firestore
 * at `users/{uid}/settings/voice` with per-UID SharedPreferences cache and pushes changes
 * into [VoicePreferences] for TTS answers, Live mode, and Spark Everywhere.
 */
class VoiceSettingsRepository(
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

    suspend fun saveVoiceSettings(
        voiceId: String,
        toneId: String,
        languageId: String,
        targetUid: String? = null
    ): Result<CloudVoiceSettings> {
        val clean = CloudVoiceSettings(
            userId = targetUid ?: currentSignedInUid().orEmpty(),
            voiceId = voiceId,
            tone = toneId,
            language = languageId
        ).normalized(targetUid ?: currentSignedInUid().orEmpty())

        appContext?.let { ctx ->
            VoicePreferences.applySyncedVoiceSettings(
                context = ctx,
                voiceId = clean.voiceId,
                toneId = clean.tone,
                languageId = clean.language
            )
            cacheForUid(ctx, clean.userId.ifBlank { "guest" }, clean)
        }

        val uid = targetUid ?: currentSignedInUid()
            ?: return Result.success(clean) // Applied locally for guest session

        val path = "users/$uid/settings/$DOC_ID_VOICE"
        return try {
            _syncState.value = _syncState.value.copy(isSaving = true, errorMessage = null)
            val payload = hashMapOf<String, Any>(
                "userId" to uid,
                "voiceId" to clean.voiceId,
                "tone" to clean.tone,
                "language" to clean.language,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users")
                .document(uid)
                .collection("settings")
                .document(DOC_ID_VOICE)
                .set(payload, SetOptions.merge())
                .await()

            cacheForUid(appContext, uid, clean)
            _syncState.value = _syncState.value.copy(
                settings = clean,
                isSaving = false,
                isSignedIn = true,
                errorMessage = null,
                lastSavedAtMs = System.currentTimeMillis()
            )
            Result.success(clean)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            _syncState.value = _syncState.value.copy(
                isSaving = false,
                errorMessage = e.localizedMessage ?: "Saved locally; cloud sync failed."
            )
            Result.failure(e)
        }
    }

    companion object {
        const val DOC_ID_VOICE = "voice"
        private const val TAG = "VoiceSettingsRepository"
        private const val PREFS_NAME = "spark_voice_settings_cloud_cache_v1"

        private val _syncState = MutableStateFlow(VoiceSyncState())
        val syncState: StateFlow<VoiceSyncState> = _syncState.asStateFlow()

        private var activeUid: String? = null
        private var activeListener: ListenerRegistration? = null
        private var authListenerRegistered = false

        @Synchronized
        fun initializeIfNeeded(context: Context) {
            val appCtx = context.applicationContext ?: context
            VoicePreferences.init(appCtx)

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
                val cached = loadCachedForUid(appContext, "guest")
                if (cached != null) {
                    VoicePreferences.applySyncedVoiceSettings(
                        appContext,
                        cached.voiceId,
                        cached.tone,
                        cached.language
                    )
                    _syncState.value = VoiceSyncState(settings = cached, isSignedIn = false)
                } else {
                    val cur = VoicePreferences.state.value
                    _syncState.value = VoiceSyncState(
                        settings = CloudVoiceSettings(
                            userId = "",
                            voiceId = cur.selectedVoiceId,
                            tone = cur.selectedToneId,
                            language = cur.selectedLanguageId
                        ),
                        isSignedIn = false
                    )
                }
                return
            }

            val cached = loadCachedForUid(appContext, uid)
            if (cached != null) {
                VoicePreferences.applySyncedVoiceSettings(
                    appContext,
                    cached.voiceId,
                    cached.tone,
                    cached.language
                )
            }
            _syncState.value = _syncState.value.copy(
                settings = cached ?: CloudVoiceSettings(userId = uid),
                isLoading = true,
                isSignedIn = true,
                errorMessage = null
            )

            try {
                val db = FirebaseFirestore.getInstance(
                    appContext.getString(R.string.firestore_database_id)
                )
                val path = "users/$uid/settings/$DOC_ID_VOICE"
                activeListener = db.collection("users")
                    .document(uid)
                    .collection("settings")
                    .document(DOC_ID_VOICE)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            handleFirestoreError(error, OperationType.GET, path)
                            val friendly = if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                "Permission denied loading Voice settings."
                            } else {
                                error.localizedMessage ?: "Unable to sync Voice settings."
                            }
                            _syncState.value = _syncState.value.copy(
                                isLoading = false,
                                isSignedIn = true,
                                errorMessage = friendly
                            )
                            return@addSnapshotListener
                        }

                        if (snapshot != null && snapshot.exists()) {
                            val remote = CloudVoiceSettings(
                                userId = uid,
                                voiceId = snapshot.getString("voiceId") ?: VoiceCatalog.DEFAULT_MALE_VOICE_ID,
                                tone = snapshot.getString("tone") ?: VoiceToneOption.FRIENDLY.id,
                                language = snapshot.getString("language") ?: VoiceCatalog.DEFAULT_LANGUAGE_ID
                            ).normalized(uid)
                            cacheForUid(appContext, uid, remote)
                            VoicePreferences.applySyncedVoiceSettings(
                                appContext,
                                remote.voiceId,
                                remote.tone,
                                remote.language
                            )
                            _syncState.value = _syncState.value.copy(
                                settings = remote,
                                isLoading = false,
                                isSignedIn = true,
                                errorMessage = null
                            )
                        } else {
                            val cur = VoicePreferences.state.value
                            val localFallback = CloudVoiceSettings(
                                userId = uid,
                                voiceId = cur.selectedVoiceId,
                                tone = cur.selectedToneId,
                                language = cur.selectedLanguageId
                            ).normalized(uid)
                            _syncState.value = _syncState.value.copy(
                                settings = localFallback,
                                isLoading = false,
                                isSignedIn = true,
                                errorMessage = null
                            )
                        }
                    }
            } catch (e: Exception) {
                Log.w(TAG, "Failed attaching Voice snapshot listener", e)
                _syncState.value = _syncState.value.copy(
                    isLoading = false,
                    isSignedIn = true,
                    errorMessage = e.localizedMessage
                )
            }
        }

        private fun cacheForUid(context: Context?, uid: String, settings: CloudVoiceSettings) {
            val ctx = context?.applicationContext ?: return
            try {
                val json = JSONObject().apply {
                    put("userId", uid)
                    put("voiceId", settings.voiceId)
                    put("tone", settings.tone)
                    put("language", settings.language)
                }.toString()
                ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("voice_$uid", json)
                    .apply()
            } catch (_: Exception) {
            }
        }

        private fun loadCachedForUid(context: Context, uid: String): CloudVoiceSettings? {
            return try {
                val raw = context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString("voice_$uid", null)
                    ?: return null
                val obj = JSONObject(raw)
                CloudVoiceSettings(
                    userId = uid,
                    voiceId = obj.optString("voiceId", VoiceCatalog.DEFAULT_MALE_VOICE_ID),
                    tone = obj.optString("tone", VoiceToneOption.FRIENDLY.id),
                    language = obj.optString("language", VoiceCatalog.DEFAULT_LANGUAGE_ID)
                ).normalized(uid)
            } catch (_: Exception) {
                null
            }
        }
    }
}
