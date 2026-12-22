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
import androidx.compose.ui.unit.Dp
import com.example.ui.components.SparkCircleAction
import com.example.ui.components.TopChrome
import com.example.ui.theme.*

import androidx.credentials.CredentialManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import com.example.util.UiPrefs

@Composable
private fun reduceAuthMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { UiPrefs.shouldReduceMotionOrBatterySaver(context) }
}

@Composable
internal fun AuthPage(
    tag: String, modifier: Modifier = Modifier, title: String = "", back: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = LocalSparkTokens.current
    val reduce = reduceAuthMotion()
    val entry = remember(tag) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(tag, reduce) {
        if (reduce) entry.snapTo(1f) else entry.animateTo(1f, tween(275))
    }
    Column(modifier.fillMaxSize().background(t.iosBackground).safeDrawingPadding().imePadding()
        .testTag("${tag}_screen_root"), horizontalAlignment = Alignment.CenterHorizontally) {
        if (back != null) TopChrome(title, leading = {
            SparkCircleAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back",
                Modifier.testTag("${tag}_back_button"), onClick = back)
        })
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = 480.dp).fillMaxWidth()) {
            val available = maxHeight
            Column(Modifier.graphicsLayer { translationY = (1f - entry.value) * 14.dp.toPx() }
                .verticalScroll(rememberScrollState()).heightIn(min = available)
                .fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }
    }
}

@Composable
internal fun AuthHeading(title: String, detail: String, tag: String = "auth_title") {
    val t = LocalSparkTokens.current
    Text(title, color = t.iosPrimaryText, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-1).sp,
        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.testTag(tag).semantics { heading() })
    Spacer(Modifier.height(9.dp))
    Text(detail, style = SparkStyle.row.copy(fontWeight = FontWeight.Normal), textAlign = TextAlign.Center,
        color = t.iosSecondaryText)
    Spacer(Modifier.height(28.dp))
}

@Composable
internal fun AuthButton(
    text: String, tag: String, enabled: Boolean = true, loading: Boolean = false,
    google: Boolean = false, secondary: Boolean = false, welcomeHeight: Dp? = null, click: () -> Unit
) {
    val t = LocalSparkTokens.current
    val light = google || secondary
    val ink = if (light) t.iosPrimaryText else t.iosBackground
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (welcomeHeight == null && !reduceAuthMotion() && pressed) .975f else 1f,
        animationSpec = tween(if (pressed) 85 else 165), label = "Sign-in press")
    Button(onClick = click, interactionSource = source, enabled = enabled && !loading, shape = SparkStyle.pill,
        modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale }.fillMaxWidth().heightIn(min = welcomeHeight ?: 56.dp).testTag(tag),
        contentPadding = if (welcomeHeight == null) ButtonDefaults.ContentPadding else PaddingValues(10.dp, 8.dp),
        border = if (light) BorderStroke(1.dp,t.iosBorders) else null,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (light) t.iosInputBackground else t.iosPrimaryText, contentColor = ink
        )) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = "Working" },
                strokeWidth = 2.dp)
        } else {
            val balanced = welcomeHeight != null && google
            if (google) {
                GoogleLogo(size = 20.dp)
                Spacer(Modifier.width(if (balanced) 9.dp else 12.dp))
            }
            Text(text, style = SparkStyle.row, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false).testTag(tag.removeSuffix("_button") + "_text"))
            if (balanced) Spacer(Modifier.width(29.dp))
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
internal fun AuthLink(text: String, tag: String, enabled: Boolean = true, click: () -> Unit) {
    TextButton(onClick = click, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp).testTag(tag),
        colors = ButtonDefaults.textButtonColors(contentColor = LocalSparkTokens.current.iosSecondaryText)) {
        Text(text, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun AuthMessage(message: String?) {
    if (message != null) Text(message, color = LocalSparkTokens.current.accentInk, style = SparkStyle.hint,
        textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp).testTag("auth_error")
            .semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun AuthField(
    label: String, value: String, tag: String, enabled: Boolean, type: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier, change: (String) -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    val password = type == KeyboardType.Password
    val t = LocalSparkTokens.current
    OutlinedTextField(value, change, label = { Text(label) }, enabled = enabled, singleLine = true,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth().padding(bottom = 10.dp).testTag(tag),
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = t.accentInk,
            focusedLabelColor = t.accentInk, cursorColor = t.accentInk),
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (!password) null else ({
            IconButton({ visible = !visible }, enabled = enabled) {
                Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    if (visible) "Hide password" else "Show password")
            }
        }))
}

@Composable
internal fun GoogleAction(
    tag: String, enabled: Boolean, busy: Boolean, onBusy: (Boolean) -> Unit,
    error: (String?) -> Unit, success: () -> Unit, welcomeHeight: Dp? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    AuthButton("Continue with Google", tag, enabled, busy, google = true, welcomeHeight = welcomeHeight) {
        if (busy) return@AuthButton
        error(null)
        onBusy(true)
        try {
            performGoogleSignIn(context, CredentialManager.create(context), scope, success,
                onError = { onBusy(false); error(it) }, onCancelled = { onBusy(false) })
        } catch (e: Exception) {
            onBusy(false)
            error(mapAuthErrorMessage(e))
        }
    }
}

@Composable
internal fun AuthHelp(support: Boolean, welcome: Boolean = false) {
    var page by rememberSaveable { mutableStateOf("") }
    @Composable
    fun item(title: String, tag: String, destination: String = title) {
        if (welcome) {
            Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(role = Role.Button) { page = destination }.testTag(tag),
                contentAlignment = Alignment.Center) {
                Text(title, fontSize = 14.sp, color = LocalSparkTokens.current.iosSecondaryText)
            }
        } else AuthLink(title, tag) { page = destination }
    }
    @Composable
    fun links() {
        item("Privacy", "privacy_policy_link")
        item("Terms", "terms_of_service_link")
        if (support) item("Help", "auth_help", "Sign-in help")
    }
    if (welcome) {
        BoxWithConstraints(Modifier.widthIn(max = 312.dp).fillMaxWidth()) {
            if (maxWidth.value < 134f * androidx.compose.ui.platform.LocalDensity.current.fontScale) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { links() }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) { links() }
            }
        }
    } else Row(horizontalArrangement = Arrangement.Center) { links() }
    if (page.isNotEmpty()) AlertDialog(onDismissRequest = { page = "" }, title = { Text(page) },
        text = { Text(when (page) {
            "Privacy" -> "Spark uses Firebase to sign you in and store your profile. Signed-in chats and projects may sync to your account. Requests can be processed by AI providers. Manage data in Settings → Privacy."
            "Terms" -> "Use Spark responsibly. Respect intellectual property, follow applicable provider policies and review generated answers before relying on them."
            else -> "Choose your original sign-in method. For email accounts, use Forgot password to request a reset link. For Google, check Play services and your connection. You can open Settings as a guest to send feedback with the error reference. Never include a password or code."
        }, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton({ page = "" }) { Text("Done") } })
}

