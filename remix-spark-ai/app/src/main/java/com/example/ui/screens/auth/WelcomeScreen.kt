package com.example.ui.screens.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkStyle
import com.example.ui.theme.accentInk

@Composable
fun WelcomeScreen(
    onNavigateToSignUp: () -> Unit, onNavigateToLogin: () -> Unit,
    onContinueToMain: () -> Unit, modifier: Modifier = Modifier
) {
    val policy = remember { AuthPolicy.current() }
    WelcomeContent(policy, onNavigateToSignUp, onNavigateToLogin, onContinueToMain, modifier)
}

@Composable
internal fun WelcomeContent(
    policy: AuthPolicy, signup: () -> Unit, login: () -> Unit, enter: () -> Unit, modifier: Modifier = Modifier
) {
    var phone by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    if (policy.phone && !policy.maintenance && phone) {
        PhoneSignIn({ phone = false }, enter)
        return
    }
    val clock = rememberWelcomeClock(policy.animatedIntro, busy)
    val t = LocalSparkTokens.current
    BoxWithConstraints(modifier.fillMaxSize().background(if (t.isDark) t.iosBackground else androidx.compose.ui.graphics.Color(0xFFFBF8F5))
        .safeDrawingPadding().imePadding().testTag("welcome_screen_root"),
        contentAlignment = Alignment.TopCenter) {
        val viewport = maxHeight
        val wide = maxWidth >= 620.dp && maxWidth > maxHeight
        Layout(
            modifier = Modifier.widthIn(max = if (wide) 1024.dp else 520.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).heightIn(min = viewport),
            content = {
                WelcomeHeader(clock)
                WelcomeHero(clock)
                WelcomeCopy(clock)
                Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AuthMessage(error)
                    if (policy.maintenance || !(policy.email || policy.google || policy.phone)) {
                        AuthMessage(if (policy.updateRequired) "Update Spark to sign in."
                            else "Sign-in is unavailable right now. You can still explore as a guest.")
                    } else {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            // Match both heights even when just the Google label wraps at large font scales.
                            val measure = rememberTextMeasurer()
                            val height = with(LocalDensity.current) {
                                val width = (constraints.maxWidth - 78.dp.roundToPx()).coerceAtLeast(1)
                                val label = measure.measure("Continue with Google", SparkStyle.row,
                                    constraints = Constraints(maxWidth = width))
                                maxOf(54.dp, label.size.height.toDp() + 18.dp)
                            }
                            Column {
                                if (policy.google) GoogleAction("welcome_google_button", !busy, busy,
                                    { busy = it }, { error = it }, enter, height)
                                if (policy.phone) AuthButton("Continue with phone number", "welcome_phone_button", !busy,
                                    welcomeHeight = height) { phone = true }
                                if (policy.email) {
                                    if (!policy.phone) AuthButton("Continue with email", "welcome_login_button",
                                        !busy, welcomeHeight = height, click = login)
                                    else AuthLink("Sign in with email", "welcome_login_button", !busy, login)
                                }
                            }
                        }
                        if (policy.email) {
                            val invitation = buildAnnotatedString {
                                append("New to Spark?  ")
                                withStyle(SpanStyle(color = t.accentInk, fontWeight = FontWeight.SemiBold)) {
                                    append("Create\u00a0an\u00a0account")
                                }
                            }
                            WelcomeLink(Modifier.testTag("welcome_create_account_button"), !busy, signup) {
                                Text(invitation, fontSize = 15.sp, lineHeight = 21.sp,
                                    color = t.iosSecondaryText, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    WelcomeLink(Modifier.testTag("welcome_guest_button"), !busy, enter) {
                        Text("Continue as guest", style = SparkStyle.row, color = t.iosPrimaryText,
                            textAlign = TextAlign.Center)
                    }
                }
                Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    HorizontalDivider(Modifier.padding(top = 10.dp), thickness = .7.dp, color = t.iosBorders)
                    AuthHelp(policy.support, welcome = true)
                    Spacer(Modifier.height(5.dp))
                }
            }
        ) { children, constraints ->
            // Reserve the actual measured controls first. Overflow scrolls as a single page.
            val w = constraints.maxWidth
            val h = constraints.minHeight
            val left = if (wide) w / 2 else w
            val right = if (wide) w - left else w
            val header = children[0].measure(Constraints.fixedWidth(w))
            val copy = children[2].measure(Constraints.fixedWidth(left))
            val actions = children[3].measure(Constraints.fixedWidth(right))
            val footer = children[4].measure(Constraints.fixedWidth(right))
            val fixed = actions.height + footer.height
            val minimum = if (wide) 175.dp.roundToPx() else 192.dp.roundToPx()
            val gap = if (wide) 0 else ((h - header.height - fixed - copy.height - minimum) / 3)
                .coerceIn(12.dp.roundToPx(), 66.dp.roundToPx())
            val body = maxOf(h - header.height, if (wide) maxOf(copy.height + minimum, fixed)
                else minimum + copy.height + gap + fixed)
            val heroHeight = body - copy.height - gap - if (wide) 0 else fixed
            val hero = children[1].measure(Constraints.fixed(left, heroHeight))
            layout(w, header.height + body) {
                header.place(0, 0)
                hero.place(0, header.height)
                copy.place(0, header.height + heroHeight)
                val controlsY = header.height + if (wide) (body - fixed) / 2 else body - fixed
                actions.place(w - right, controlsY)
                footer.place(w - right, if (wide) controlsY + actions.height else header.height + body - footer.height)
            }
        }
    }
}

@Composable
private fun WelcomeLink(modifier: Modifier, enabled: Boolean, click: () -> Unit, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(enabled = enabled, role = Role.Button, onClick = click)
        .padding(vertical = 6.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun WelcomeCopy(clock: WelcomeClock) {
    val t = LocalSparkTokens.current
    val feature by remember(clock) { derivedStateOf { clock.centered >= .31f } }
    BoxWithConstraints(Modifier.padding(horizontal = 24.dp, vertical = 10.dp).testTag("welcome_title")
        .semantics { heading() }) {
        for (second in listOf(false, true)) {
            // Both captions reserve space so the buttons never jump between scenes.
            Column(Modifier.graphicsLayer {
                // Fade through the canvas, keeping both captions from occupying the same pixels.
                alpha = if (second) ease((clock.centered - .31f) / .58f)
                    else 1f - ease(clock.centered / .31f)
                translationY = (if (second) 1 - clock.centered else -clock.centered) * 6.dp.toPx()
            }.then(if (second != feature) Modifier.clearAndSetSemantics { } else Modifier)) {
                val size = (this@BoxWithConstraints.maxWidth.value / (if (second) 13.1f else 11.0f)).coerceIn(22f, 32f)
                Text(if (second) "Make room for what’s next." else "A new space for ideas.",
                    fontSize = size.sp, lineHeight = (size * 1.16f).sp, fontWeight = FontWeight.Bold,
                    fontFamily = welcomeHeadingFont, letterSpacing = (-.45).sp, color = t.iosPrimaryText)
                Spacer(Modifier.height(7.dp))
                Text(if (second) "Your ideas, tools and conversations together." else "Think, create and build with Spark.",
                    fontSize = 16.sp, lineHeight = 21.sp, color = t.iosSecondaryText)
            }
        }
    }
}
