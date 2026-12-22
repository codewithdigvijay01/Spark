package com.example.ui.screens.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.repository.UserRepository
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

private val authBgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun syncUserProfileInBackground(
    context: Context,
    user: FirebaseUser,
    preferredDisplayName: String? = null
) {
    val appContext = context.applicationContext
    authBgScope.launch {
        try {
            if (Firebase.auth.currentUser?.uid != user.uid) return@launch
            if (!preferredDisplayName.isNullOrBlank()) {
                withTimeoutOrNull(6_000L) {
                    val profileUpdates = UserProfileChangeRequest.Builder()
                        .setDisplayName(preferredDisplayName.trim())
                        .build()
                    user.updateProfile(profileUpdates).await()
                }
            }
            val resolvedName = preferredDisplayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: user.displayName
                ?: "Spark Explorer"
            withTimeoutOrNull(8_000L) {
                UserRepository(appContext).saveUserProfile(
                    expectedUid = user.uid,
                    email = user.email.orEmpty(),
                    displayName = resolvedName,
                    photoUrl = user.photoUrl?.toString().orEmpty()
                )
            }
        } catch (e: Exception) {
        }
    }
}

private suspend fun getGoogleCredentialWithFallback(
    hostContext: Context,
    credentialManager: CredentialManager,
    clientId: String
): GetCredentialResponse {
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
    return try {
        credentialManager.getCredential(hostContext, primaryRequest)
    } catch (cancel: GetCredentialCancellationException) {
        throw cancel
    } catch (primaryErr: NoCredentialException) {
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .build()
        val fallbackRequest = GetCredentialRequest.Builder().addCredentialOption(fallbackOption).build()
        try {
            credentialManager.getCredential(hostContext, fallbackRequest)
        } catch (cancel: GetCredentialCancellationException) {
            throw cancel
        } catch (_: NoCredentialException) {
            throw primaryErr
        }
    }
}

/**
 * Performs interactive Google Sign-In using Credential Manager (GetSignInWithGoogleOption)
 * and syncs the user profile to Cloud Firestore asynchronously so UI navigation never hangs.
 */
fun performGoogleSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    onCancelled: () -> Unit = {},
    preferredDisplayName: String? = null
) {
    val policy = AuthPolicy.current()
    if (policy.maintenance || !policy.google) return onError(AuthIssue.DISABLED.display())
    val client = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
    if (client.isNullOrBlank()) return onError(AuthIssue.CONFIG.display())
    scope.launch {
        try {
            val result = getGoogleCredentialWithFallback(context.findActivity() ?: context, credentialManager, client)
            val credential = result.credential
            if (credential !is CustomCredential || credential.type != TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                onError(AuthIssue.CONFIG.display())
                return@launch
            }
            val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val auth = GoogleAuthProvider.getCredential(token, null)
            finishSignIn(context, Firebase.auth.signInWithCredential(auth).await().user, preferredDisplayName)
        } catch (_: GetCredentialCancellationException) {
            onCancelled()
            return@launch
        } catch (e: Exception) {
            onError(mapAuthErrorMessage(e))
            return@launch
        }
        onSuccess()
    }
}

internal fun finishSignIn(context: Context?, user: FirebaseUser?, name: String? = null) {
    check(user != null && matchingSession(user.uid, Firebase.auth.currentUser?.uid, user.isAnonymous))
    if (context != null) syncUserProfileInBackground(context, user, name)
}

@Suppress("UNUSED_PARAMETER")
fun performEmailSignIn(
    email: String, password: String, scope: CoroutineScope, onSuccess: () -> Unit,
    onError: (String) -> Unit, context: Context? = null, credentialManager: CredentialManager? = null
) = emailRequest(email, password, null, scope, onSuccess, onError, context)

@Suppress("UNUSED_PARAMETER")
fun performEmailSignUp(
    name: String, email: String, password: String, scope: CoroutineScope, onSuccess: () -> Unit,
    onError: (String) -> Unit, context: Context? = null, credentialManager: CredentialManager? = null
) = emailRequest(email, password, name.trim(), scope, onSuccess, onError, context)

private fun emailRequest(
    email: String, password: String, name: String?, scope: CoroutineScope, onSuccess: () -> Unit,
    onError: (String) -> Unit, context: Context?
) {
    val policy = AuthPolicy.current()
    if (!policy.email || policy.maintenance) return onError(AuthIssue.DISABLED.display())
    if (email.isBlank() || password.isEmpty()) return onError("Enter an email and password.")
    if (name != null && password.length < 6) return onError(AuthIssue.WEAK.explanation)
    scope.launch {
        try {
            val result = if (name == null) Firebase.auth.signInWithEmailAndPassword(email.trim(), password)
                else Firebase.auth.createUserWithEmailAndPassword(email.trim(), password)
            finishSignIn(context, result.await().user, name)
        } catch (e: Exception) {
            onError(mapAuthErrorMessage(e))
            return@launch
        }
        onSuccess()
    }
}

fun performPasswordReset(
    email: String, scope: CoroutineScope, onSuccess: () -> Unit, onError: (String) -> Unit
) {
    val policy = AuthPolicy.current()
    if (!policy.email || policy.maintenance) return onError(AuthIssue.DISABLED.display())
    if (email.isBlank()) return onError("Enter your email address.")
    scope.launch {
        try {
            withTimeout(20_000) { Firebase.auth.sendPasswordResetEmail(email.trim()).await() }
        } catch (e: Exception) {
            if ((e as? FirebaseAuthException)?.errorCode != "ERROR_USER_NOT_FOUND") {
                onError(mapAuthErrorMessage(e))
                return@launch
            }
        }
        onSuccess()
    }
}

fun performSignOut(
    credentialManager: CredentialManager? = null,
    scope: CoroutineScope? = null,
    onSignOutComplete: () -> Unit = {}
) {
    Firebase.auth.signOut()
    if (credentialManager != null && scope != null) {
        scope.launch {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (_: androidx.credentials.exceptions.ClearCredentialException) {
                // The local Firebase session has already ended.
            } finally {
                onSignOutComplete()
            }
        }
    } else onSignOutComplete()
}

internal fun mapAuthErrorMessage(e: Exception): String = when {
    e is TimeoutCancellationException -> AuthIssue.TIMEOUT
    e is CancellationException -> throw e
    e is FirebaseNetworkException || e is java.io.IOException -> AuthIssue.NETWORK
    e is FirebaseTooManyRequestsException -> AuthIssue.THROTTLED
    e.message.orEmpty().contains("BILLING_NOT_ENABLED", true) -> AuthIssue.BILLING
    e is FirebaseAuthException -> authIssue(e.errorCode)
    e is NoCredentialException -> AuthIssue.NO_ACCOUNT
    e.message.orEmpty().contains("DEVELOPER_ERROR", true) ||
        e.message.orEmpty().contains("[10]") -> AuthIssue.CONFIG
    else -> AuthIssue.UNKNOWN
}.display()
