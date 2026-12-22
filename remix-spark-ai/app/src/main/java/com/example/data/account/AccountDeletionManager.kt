package com.example.data.account

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.local.SparkDatabase
import com.example.data.memory.SparkMemoryEngine
import com.example.data.security.SparkSecurityLockManager
import com.example.util.UiPrefs
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Step 13: Real Google re-authentication and complete local + Firestore + Auth account deletion,
 * plus standalone real chat history wipe for History & Data.
 */
object AccountDeletionManager {
    private const val TAG = "AccountDeletionManager"

    sealed interface DeletionResult {
        data object Success : DeletionResult
        data object Cancelled : DeletionResult
        data class Error(val message: String) : DeletionResult
    }

    /**
     * Permanently deletes all chats and messages for the user from local Room, Space Search index,
     * and Cloud Firestore (`users/{uid}/sessions` and their `messages` subcollections).
     */
    suspend fun clearAllChatHistory(context: Context, uid: String?): Int = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        val db = SparkDatabase.getInstance(appCtx)
        val effectiveUid = uid?.takeIf { it.isNotBlank() } ?: "local_spark_user"
        val localChats = db.chatDao().getAllChatsForUserOnce(effectiveUid)
        val cloudCount = if (!uid.isNullOrBlank()) {
            check(Firebase.auth.currentUser?.uid == uid) { "Account changed" }
            val firestore = Firebase.firestore(appCtx.getString(R.string.firestore_database_id))
            com.example.data.sync.removeUserSessions(firestore, uid)
        } else 0
        db.chatDao().deleteAllMessagesForUser(effectiveUid)
        db.chatDao().deleteAllChatsForUser(effectiveUid)
        db.spaceSearchDao().deleteByKind(effectiveUid, "chat")
        db.spaceSearchDao().deleteByKind(effectiveUid, "image")
        maxOf(localChats.size, cloudCount)
    }

    /**
     * Step 13: Re-authenticates the signed-in Google user via Jetpack CredentialManager, then
     * deletes all local Room tables, Space Search index, Memory Vault, avatar, age record,
     * Firestore user subcollections + `/users/{uid}`, and finally the Firebase Auth user.
     */
    suspend fun reauthenticateAndDeleteAccount(context: Context): DeletionResult {
        val appCtx = context.applicationContext ?: context
        val auth = try {
            Firebase.auth
        } catch (e: Exception) {
            return DeletionResult.Error(e.message ?: "Firebase Auth is unavailable.")
        }
        val user = auth.currentUser
            ?: return DeletionResult.Error("No signed-in account found.")

        val uid = user.uid
        val isGoogleProvider = user.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }

        if (isGoogleProvider) {
            val clientId = try {
                appCtx.getString(R.string.default_web_client_id)
            } catch (_: Exception) {
                return DeletionResult.Error("Google Sign-In configuration missing (default_web_client_id).")
            }
            val hostContext = findActivityContext(context) ?: context
            val credentialManager = CredentialManager.create(hostContext)

            val idToken = try {
                val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
                val primaryReq = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
                val response = try {
                    credentialManager.getCredential(hostContext, primaryReq)
                } catch (cancel: GetCredentialCancellationException) {
                    return DeletionResult.Cancelled
                } catch (_: Exception) {
                    val fallbackOpt = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(true)
                        .setServerClientId(clientId)
                        .setAutoSelectEnabled(false)
                        .build()
                    val fallbackReq = GetCredentialRequest.Builder().addCredentialOption(fallbackOpt).build()
                    try {
                        credentialManager.getCredential(hostContext, fallbackReq)
                    } catch (cancel: GetCredentialCancellationException) {
                        return DeletionResult.Cancelled
                    } catch (_: NoCredentialException) {
                        return DeletionResult.Error("Please confirm with your Google account to delete your account.")
                    }
                }
                val cred = response.credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    GoogleIdTokenCredential.createFrom(cred.data).idToken
                } else {
                    return DeletionResult.Error("Unexpected credential returned during Google re-authentication.")
                }
            } catch (e: Exception) {
                return DeletionResult.Error(e.message ?: "Google re-authentication failed.")
            }

            try {
                val googleCred = GoogleAuthProvider.getCredential(idToken, null)
                withTimeout(15_000L) {
                    user.reauthenticate(googleCred).await()
                }
            } catch (e: Exception) {
                return DeletionResult.Error(
                    e.message ?: "Re-authentication failed. Please select the same Google account."
                )
            }
        }

        // Wipe Firestore user-scoped collections + root doc BEFORE deleting Auth token
        try {
            withContext(Dispatchers.IO) {
                check(auth.currentUser?.uid == uid)
                wipeFirestoreUserData(appCtx, uid)
                wipeAllLocalUserData(appCtx, uid)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return DeletionResult.Error("Cloud data removal was interrupted. Your sign-in is still available. Reconnect and try again.")
        }

        // Delete Firebase Auth account
        return try {
            withTimeout(15_000L) {
                user.delete().await()
            }
            runCatching { auth.signOut() }
            runCatching { SparkSecurityLockManager.onAccountChanged(appCtx) }
            DeletionResult.Success
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            DeletionResult.Error("Recent Google sign-in is required before deleting your account. Please try again.")
        } catch (e: Exception) {
            DeletionResult.Error(e.message ?: "Failed to delete Firebase Auth account.")
        }
    }

    private suspend fun wipeFirestoreUserData(context: Context, uid: String) {
        val firestore = Firebase.firestore(context.getString(R.string.firestore_database_id))
        val userRef = firestore.collection("users").document(uid)
        com.example.data.sync.removeUserSessions(firestore, uid)

        // Restrict the client wipe to owner-deletable data. Server-managed
        // credentials, provider records and family policies stay server-controlled.
        val subcollections = listOf(
            "memories", "personas", "settings", "projects", "scheduledTasks",
            "executionHistory", "integrations", "installedPlugins", "pluginExecutionLogs",
            "decks", "notes", "tools", "modes", "automations", "spark_memory",
            "spark_images", "memory_summary", "plugins", "taskPermissions", "action_approvals"
        )
        for (sub in subcollections) {
            val snap = userRef.collection(sub).get(com.google.firebase.firestore.Source.SERVER).await()
            val refs = snap.documents.filter { sub != "action_approvals" || it.id.startsWith("apr_") }
            deleteDocumentsInChunks(firestore, refs.map { it.reference })
        }
        userRef.delete().await()
    }

    private suspend fun deleteDocumentsInChunks(
        firestore: com.google.firebase.firestore.FirebaseFirestore,
        refs: List<com.google.firebase.firestore.DocumentReference>
    ) {
        refs.chunked(400).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { batch.delete(it) }
            batch.commit().await()
        }
    }

    private suspend fun wipeAllLocalUserData(appCtx: Context, uid: String) {
        runCatching {
            val db = SparkDatabase.getInstance(appCtx)
            db.chatDao().deleteAllMessagesForUser(uid)
            db.chatDao().deleteAllChatsForUser(uid)
            db.chatDao().deleteAllStudyDecksForUser(uid)
            db.chatDao().deleteAllStudyNotesForUser(uid)
            db.chatDao().deleteAllCustomToolsForUser(uid)
            db.scheduleDao().deleteAllTasksForOwner(uid)
            db.scheduleDao().deleteAllHistoryForOwner(uid)
            db.scheduleDao().deleteAllIntegrationsForOwner(uid)
            db.scheduleDao().deleteAllPermissionsForOwner(uid)
            db.pluginDao().deleteAllInstalledPluginsForOwner(uid)
            db.pluginDao().deleteAllPluginLogsForOwner(uid)
            db.projectsDao().deleteAllProjectMemoryForUser(uid)
            db.projectsDao().deleteAllProjectFilesForUser(uid)
            db.projectsDao().deleteAllProjectChatsForUser(uid)
            db.projectsDao().deleteAllProjectsForUser(uid)
            db.spaceSearchDao().deleteAllForUser(uid)
        }
        runCatching { SparkMemoryEngine.wipeAllUserData(appCtx, uid) }
        runCatching { ProfilePhotoStorage.clearCustomAvatar(appCtx, uid) }
        runCatching { AgeGroupProvider.clearForUid(appCtx, uid) }
        runCatching {
            UiPrefs.setDisplayNameOverride(appCtx, "")
            UiPrefs.setNickname(appCtx, "")
            UiPrefs.setShareExactAge(appCtx, false)
            UiPrefs.setExactAgeYears(appCtx, null)
        }
        runCatching {
            appCtx.cacheDir?.listFiles()?.forEach { child ->
                runCatching { child.deleteRecursively() }
            }
        }
    }

    private tailrec fun findActivityContext(context: Context): Context? = when (context) {
        is android.app.Activity -> context
        is ContextWrapper -> findActivityContext(context.baseContext)
        else -> null
    }
}
