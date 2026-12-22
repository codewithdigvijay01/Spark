package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/** Error reporting must also work if Firebase initialization failed.
 * Never include account attributes, database paths or raw exception messages. */
fun handleFirestoreError(exception: Exception, operationType: OperationType, path: String?): String {
    val firestoreCode = generateSequence<Throwable>(exception) { it.cause }
        .take(5).filterIsInstance<com.google.firebase.firestore.FirebaseFirestoreException>()
        .firstOrNull()?.code?.name ?: "UNAVAILABLE"
    val area = when (path?.substringBefore('/')) {
        "users" -> "user"
        "projects" -> "project"
        else -> "document"
    }
    val message = "Firestore $area " + operationType.value + " failed ($firestoreCode)"
    Log.w("FirestoreError", message)
    return message
}

@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val exploreLaunchNotify: Boolean = false,
    val notifyBuildWithSpark: Boolean = false,
    val notifyWriteBook: Boolean = false,
    val ageGroup: String? = null,
    val ageSource: String? = null,
    val ageVerifiedAt: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class UserRepository(
    private val db: FirebaseFirestore,
    private val appContext: Context? = null
) {

    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        appContext = context.applicationContext
    )

    companion object {
        private const val PROFILE_CACHE_PREFS = "spark_user_profile_sync_cache"
        private const val PROFILE_SYNC_TTL_MS = 7L * 24L * 60L * 60L * 1000L // 7 days
    }

    private val auth: FirebaseAuth
        get() = FirebaseAuth.getInstance(db.app)

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    suspend fun saveUserProfile(
        email: String,
        displayName: String,
        photoUrl: String = "",
        expectedUid: String? = null
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }

        if (expectedUid != null && expectedUid != uid) {
            return Result.failure(IllegalStateException("Session changed before profile sync"))
        }
        val docRef = db.collection("users").document(uid)
        val safeEmail = email.trim().ifBlank { "user@spark.ai" }.take(254)
        val safeDisplayName = displayName.trim().ifBlank { "Spark Explorer" }.take(100)
        val safePhotoUrl = photoUrl.trim().take(1024)
        val profileSignature = java.security.MessageDigest.getInstance("SHA-256")
            .digest("$safeEmail|$safeDisplayName|$safePhotoUrl".toByteArray())
            .joinToString("") { "%02x".format(it) }

        // Free-tier quota optimization: skip redundant Firestore read + write if unchanged within 7 days
        val prefs = appContext?.getSharedPreferences(PROFILE_CACHE_PREFS, Context.MODE_PRIVATE)
        if (prefs != null) {
            val cachedSig = prefs.getString("sig_$uid", null)
            val cachedTime = prefs.getLong("ts_$uid", 0L)
            val now = System.currentTimeMillis()
            if (cachedSig == profileSignature && (now - cachedTime) in 0..PROFILE_SYNC_TTL_MS) {
                return Result.success(uid)
            }
        }

        return try {
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val existingDisplayName = existingSnap.getString("displayName")?.trim().orEmpty()
                val updatePayload = mutableMapOf<String, Any>(
                    "email" to safeEmail,
                    "displayName" to (existingDisplayName.ifBlank { safeDisplayName }),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhotoUrl.isNotEmpty()) {
                    updatePayload["photoUrl"] = safePhotoUrl
                }
                docRef.set(updatePayload, SetOptions.merge()).await()
            } else {
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeDisplayName,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhotoUrl.isNotEmpty()) {
                    createPayload["photoUrl"] = safePhotoUrl
                }
                docRef.set(createPayload).await()
            }
            prefs?.edit()
                ?.putString("sig_$uid", profileSignature)
                ?.putLong("ts_$uid", System.currentTimeMillis())
                ?.apply()
            Result.success(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Persists a user-edited display name to `/users/{uid}` in Firestore and updates Firebase Auth profile metadata.
     */
    suspend fun updateDisplayName(newDisplayName: String): Result<String> {
        val currentUser = auth.currentUser
        if (currentUser == null || currentUser.isAnonymous) {
            return Result.failure(IllegalStateException("Sign in with Google to save profile name to cloud."))
        }
        val uid = currentUser.uid
        val safeName = newDisplayName.trim().ifBlank {
            currentUser.displayName?.trim()?.takeIf { it.isNotBlank() } ?: "Spark Explorer"
        }.take(100)
        val safeEmail = currentUser.email?.trim().orEmpty().ifBlank { "user@spark.ai" }.take(254)
        val safePhotoUrl = currentUser.photoUrl?.toString()?.trim().orEmpty().take(1024)
        val docRef = db.collection("users").document(uid)

        return try {
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhotoUrl.isNotEmpty()) {
                    createPayload["photoUrl"] = safePhotoUrl
                }
                docRef.set(createPayload).await()
            }

            runCatching {
                val req = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                    .setDisplayName(safeName)
                    .build()
                currentUser.updateProfile(req).await()
            }

            appContext?.getSharedPreferences(PROFILE_CACHE_PREFS, Context.MODE_PRIVATE)
                ?.edit()
                ?.putString("sig_$uid", "$safeEmail|$safeName|$safePhotoUrl")
                ?.putLong("ts_$uid", System.currentTimeMillis())
                ?.apply()
            Result.success(safeName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Stores ONLY coarse age verification metadata (`ageGroup`, `ageSource`, `ageVerifiedAt`) in `/users/{uid}`.
     * Exact date of birth is NEVER accepted, stored, or logged.
     */
    suspend fun updateAgeVerification(
        ageGroupWire: String,
        ageSourceWire: String,
        verifiedAt: Long
    ): Result<Unit> {
        val currentUser = auth.currentUser
        if (currentUser == null || currentUser.isAnonymous) {
            return Result.failure(IllegalStateException("Guest account cannot sync age verification to cloud."))
        }
        val uid = currentUser.uid
        val docRef = db.collection("users").document(uid)
        val safeEmail = currentUser.email?.trim().orEmpty().ifBlank { "user@spark.ai" }.take(254)
        val safeDisplayName = currentUser.displayName?.trim().orEmpty().ifBlank { "Spark Explorer" }.take(100)
        val safePhotoUrl = currentUser.photoUrl?.toString()?.trim().orEmpty().take(1024)
        val safeTs = verifiedAt.coerceAtLeast(1L)

        return try {
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "ageGroup" to ageGroupWire,
                        "ageSource" to ageSourceWire,
                        "ageVerifiedAt" to safeTs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeDisplayName,
                    "ageGroup" to ageGroupWire,
                    "ageSource" to ageSourceWire,
                    "ageVerifiedAt" to safeTs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhotoUrl.isNotEmpty()) {
                    createPayload["photoUrl"] = safePhotoUrl
                }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateExploreNotificationFlag(
        cardField: String,
        enabled: Boolean,
        anySubscribed: Boolean
    ): Result<Unit> {
        val currentUser = auth.currentUser
        if (currentUser == null || currentUser.isAnonymous) {
            return Result.failure(IllegalStateException("Guest user cannot write to Firestore"))
        }
        val uid = currentUser.uid
        val docRef = db.collection("users").document(uid)
        val safeEmail = currentUser.email?.trim().orEmpty().ifBlank { "user@spark.ai" }.take(254)
        val safeDisplayName = currentUser.displayName?.trim().orEmpty().ifBlank { "Spark Explorer" }.take(100)
        val safePhotoUrl = currentUser.photoUrl?.toString()?.trim().orEmpty().take(1024)

        return try {
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = mutableMapOf<String, Any>(
                    cardField to enabled,
                    "exploreLaunchNotify" to anySubscribed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(updatePayload, SetOptions.merge()).await()
            } else {
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeDisplayName,
                    cardField to enabled,
                    "exploreLaunchNotify" to anySubscribed,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhotoUrl.isNotEmpty()) {
                    createPayload["photoUrl"] = safePhotoUrl
                }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun getUserProfileById(targetUserId: String): Result<UserProfile?> {
        val docRef = db.collection("users").document(targetUserId)
        return try {
            val snapshot = docRef.get().await()
            val profile = snapshot.toObject(
                UserProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(targetUserId: String = auth.currentUser?.uid.orEmpty()): Flow<UserProfile?> = flow {
        val resolvedUid = targetUserId.ifBlank { "unauthenticated" }
        val docRef = db.collection("users").document(resolvedUid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    if (error is Exception) {
                        handleFirestoreError(error, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    /**
     * Fetches `/users/{uid}` once and hydrates coarse age verification metadata + customized displayName locally.
     */
    suspend fun syncCloudProfileToLocalState(context: Context, uid: String) {
        if (uid.isBlank()) return
        val appCtx = context.applicationContext
        val profile = getUserProfileById(uid).getOrNull() ?: return
        val cloudName = profile.displayName.trim()
        if (cloudName.isNotBlank() && cloudName != "Spark Explorer") {
            com.example.util.UiPrefs.setDisplayNameOverride(appCtx, cloudName)
        }
        if (!profile.ageGroup.isNullOrBlank()) {
            com.example.data.account.AgeGroupProvider.applyCloudAgeMetadata(
                context = appCtx,
                uid = uid,
                ageGroupWire = profile.ageGroup,
                ageSourceWire = profile.ageSource,
                ageVerifiedAt = profile.ageVerifiedAt
            )
        }
    }
}
