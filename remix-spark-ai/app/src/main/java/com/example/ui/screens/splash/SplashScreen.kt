package com.example.ui.screens.splash

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.SparkBrandLogo
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.brand
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal fun invalidateSession(code: String?, expected: String, current: String?) =
    expected == current && code in setOf("ERROR_USER_DISABLED", "ERROR_USER_NOT_FOUND",
        "ERROR_USER_TOKEN_EXPIRED", "ERROR_INVALID_USER_TOKEN")

internal suspend fun restoreSession() {
    val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull() ?: return
    val user = auth.currentUser ?: return
    try {
        // Firebase returns an unexpired token from cache. Connectivity is not proof of revocation.
        withTimeoutOrNull(3500L) { user.getIdToken(false).await() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthException) {
        if (invalidateSession(e.errorCode, user.uid, auth.currentUser?.uid)) auth.signOut()
    } catch (_: Exception) {
        // Keep offline access. Authenticated services must still validate every request.
    }
}

@Composable
fun SplashScreen(modifier: Modifier = Modifier, onSplashFinished: () -> Unit) {
    val t = LocalSparkTokens.current
    val complete by rememberUpdatedState(onSplashFinished)
    LaunchedEffect(Unit) {
        restoreSession()
        complete()
    }
    Column(modifier.fillMaxSize().background(t.iosBackground).testTag("splash_screen"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        SparkBrandLogo(size = 72.dp, tint = t.brand)
        Spacer(Modifier.height(22.dp))
        LinearProgressIndicator(modifier = Modifier.width(72.dp).height(2.dp), color = t.brand)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSparkSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalSparkAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }
