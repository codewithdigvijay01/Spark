package com.example.ui.screens.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GoogleLogo
import com.example.ui.components.SparkBrandLogo
import com.example.ui.components.SparkCircleAction
import com.example.ui.components.TopChrome
import com.example.ui.theme.*

@Composable
fun LoginScreen(
    onNavigateToSignUp: () -> Unit, onLoginSuccess: () -> Unit, onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) = EmailScreen(false, onNavigateToSignUp, onLoginSuccess, onNavigateBack, modifier)

@Composable
internal fun EmailScreen(
    signup: Boolean, switch: () -> Unit, success: () -> Unit, back: () -> Unit, modifier: Modifier
) {
    val policy = remember { AuthPolicy.current() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tag = if (signup) "signup" else "login"
    var email by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var resetting by rememberSaveable { mutableStateOf(false) }
    var sent by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var google by remember { mutableStateOf(false) }
    val ready = !sending && !google
    fun leave() {
        if (resetting) {
            resetting = false
            sent = false
            error = null
        } else back()
    }
    BackHandler(enabled = resetting || !ready) { if (ready) leave() }
    fun fail(reason: String) { sending = false; error = reason }
    AuthPage(tag, modifier, if (resetting) "Recovery" else "Spark", { if (ready) leave() }) {
        Spacer(Modifier.weight(.45f))
        when {
            !policy.email || policy.maintenance -> AuthMessage(AuthIssue.DISABLED.explanation)
            sent -> {
                AuthHeading("Check your inbox", "If this address is eligible, a password reset link will arrive at " +
                    maskIdentity(email.trim()) + ". Check your spam folder too.")
                AuthButton("Back to sign in", "return_login") { leave() }
            }
            else -> {
                when {
                    resetting -> AuthHeading("Reset password", "Enter the email you use with Spark.")
                    signup -> AuthHeading("Create an account", "Keep your work in sync across devices.")
                    else -> AuthHeading("Welcome back", "Sign in with your email and password.")
                }
                if (signup) AuthField("Name (optional)", name, "signup_name_input", ready) { name = it.take(80) }
                AuthField("Email", email, if (resetting) "forgot_password_email_input" else "${tag}_email_input",
                    ready, KeyboardType.Email) { email = it.take(254); error = null }
                if (!resetting) AuthField("Password", password, "${tag}_password_input", ready, KeyboardType.Password) {
                    password = it
                    error = null
                }
                if (!signup && !resetting) AuthLink("Forgot password?", "login_forgot_password_btn", ready) {
                    resetting = true
                    error = null
                    password = ""
                }
                AuthMessage(error)
                Spacer(Modifier.height(12.dp))
                AuthButton(when { resetting -> "Send reset link"; signup -> "Create account"; else -> "Sign in" },
                    if (resetting) "send_reset_button" else "${tag}_submit", ready, sending) {
                    if (sending || google) return@AuthButton
                    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
                        fail("Enter a valid email address.")
                        return@AuthButton
                    }
                    error = null
                    sending = true
                    when {
                        resetting -> performPasswordReset(email, scope, { sending = false; sent = true }, ::fail)
                        signup -> performEmailSignUp(name, email, password, scope, success, ::fail, context)
                        else -> performEmailSignIn(email, password, scope, success, ::fail, context)
                    }
                }
                if (!resetting) {
                    if (policy.google) GoogleAction("${tag}_google_button", ready, google, { google = it }, { error = it }, success)
                    AuthLink(if (signup) "Already have an account? Sign in" else "Create an account",
                        if (signup) "signup_goto_login" else "login_goto_signup", ready, switch)
                }
            }
        }
        Spacer(Modifier.weight(.8f))
        AuthHelp(policy.support)
    }
}
