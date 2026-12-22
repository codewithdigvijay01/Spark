package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.screens.auth.*
import com.example.ui.theme.SparkTokens
import com.example.ui.theme.LocalSparkTokens
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SparkTheme
import com.example.util.UiPrefs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SparkSignInTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun draw(label: String) {
        val destination = System.getProperty("studio.screenshots")?.let(::File) ?: return
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                destination.mkdirs()
                File(destination,"$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally { bitmap.recycle() }
        }
    }

    private fun screen(dark: Boolean = false, scale: Float = 1f, body: @Composable () -> Unit) {
        compose.setContent {
            SparkTheme(darkTheme = dark) {
                CompositionLocalProvider(
                    LocalSparkTokens provides if (dark) SparkTokens.DarkBlack else SparkTokens.Light,
                    LocalDensity provides Density(LocalDensity.current.density, scale)
                ) { body() }
            }
        }
    }

    @Test fun welcomeOnlyShowsEnabledProvidersAndGuestCanEnter() {
        var entered = 0
        var login = 0
        var signup = 0
        screen { WelcomeContent(AuthPolicy(), { signup++ }, { login++ }, { entered++ }) }
        compose.onNodeWithTag("welcome_google_button").assertIsEnabled()
        compose.onNodeWithTag("welcome_phone_button").assertDoesNotExist()
        compose.onNodeWithTag("welcome_login_button").assertIsDisplayed()
        draw("welcome-light")
        compose.onNodeWithTag("privacy_policy_link").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("welcome_login_button").performClick()
        compose.onNodeWithTag("welcome_create_account_button").performClick()
        assertButtonsMatch()
        compose.onNodeWithTag("welcome_guest_button").performClick()
        compose.runOnIdle { assertEquals(1, entered); assertEquals(1, login); assertEquals(1, signup) }
    }

    @Test fun welcomeDarkAndMaintenanceKeepGuestAvailable() {
        var policy by mutableStateOf(AuthPolicy())
        screen(dark = true) { WelcomeContent(policy, {}, {}, {}) }
        compose.onNodeWithText("A new space for ideas.").assertIsDisplayed()
        draw("welcome-dark")
        compose.runOnIdle { policy = AuthPolicy(maintenance = true, phone = true) }
        compose.onNodeWithTag("welcome_google_button").assertDoesNotExist()
        compose.onNodeWithTag("welcome_phone_button").assertDoesNotExist()
        compose.onNodeWithTag("welcome_guest_button").assertIsEnabled()
        compose.onNodeWithTag("auth_error").assertIsDisplayed()
    }

    @Test fun smallScreenLargeTextAllActionsReachable() {
        screen(scale = 1.5f) {
            Box(Modifier.size(320.dp, 520.dp)) {
                WelcomeContent(AuthPolicy(), {}, {}, {})
            }
        }
        listOf("welcome_title", "welcome_google_button", "welcome_login_button",
            "welcome_create_account_button", "welcome_guest_button", "auth_help").forEach {
            compose.onNodeWithTag(it).performScrollTo().assertIsDisplayed()
        }
        draw("welcome-small")
        compose.onNodeWithTag("welcome_google_button").performScrollTo().assertIsDisplayed()
        assertButtonsMatch()
    }

    @Test fun emailValidationAndRecoveryBackPreserveEmailOnly() {
        var entered = 0
        screen { LoginScreen({}, { entered++ }, {}) }
        compose.onNodeWithTag("login_email_input").performTextInput("bad")
        compose.onNodeWithTag("login_submit").performClick()
        compose.onNodeWithText("Enter a valid email address.").assertIsDisplayed()
        draw("login-error")
        compose.onNodeWithTag("login_password_input").performTextInput("test")
        compose.onNodeWithTag("login_forgot_password_btn").performClick()
        compose.onNodeWithTag("login_password_input").assertDoesNotExist()
        compose.onNodeWithTag("forgot_password_email_input").assertTextContains("bad")
        compose.onNodeWithTag("send_reset_button").performClick()
        compose.onNodeWithTag("auth_error").assertIsDisplayed()
        compose.onNodeWithTag("forgot_password_email_input").performTextClearance()
        draw("recovery")
        compose.onNodeWithTag("login_back_button").performClick()
        compose.onNodeWithTag("login_password_input").assertTextContains("")
        compose.runOnIdle { assertEquals(0,entered) }
    }

    @Test fun shortPasswordRejectedWithoutCallingProvider() {
        screen { SignUpScreen({}, { fail("Unexpected login") }, {}) }
        draw("signup")
        compose.onNodeWithTag("signup_email_input").performTextInput("test@example.org")
        compose.onNodeWithTag("signup_password_input").performTextInput("x")
        compose.onNodeWithTag("signup_submit").performClick()
        compose.onNodeWithText(AuthIssue.WEAK.explanation).assertIsDisplayed()
    }

    @Test fun oneAccessibleInputForCodePaste() {
        var value by mutableStateOf("")
        screen {
            CodeInput(value, true) { value = it }
        }
        compose.onNodeWithTag("otp").performTextInput("12 34-56")
        compose.runOnIdle { assertEquals("123456", value) }
    }

    @Test fun countryListCanBeSearchedAndProductionDeliveryIsGated() {
        screen { PhoneSignIn({}, { fail("No SMS authorization") }) }
        compose.waitUntil(15000) {
            compose.onAllNodes(hasTestTag("choose_region") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("choose_region").performClick()
        compose.onNodeWithTag("country_search").performTextInput("India")
        compose.onNodeWithText("+91").assertIsDisplayed()
        draw("country-search")
        compose.onNode(hasText("India") and hasText("+91")).performClick()
        compose.onNodeWithTag("phone_send").performClick()
        compose.onNodeWithTag("auth_error").assertTextContains(AuthIssue.DISABLED.explanation, substring = true)
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun assertButtonsMatch() {
        val google = bounds("welcome_google_button")
        val email = bounds("welcome_login_button")
        assertEquals(google.width, email.width, 1f)
        assertEquals(google.height, email.height, 1f)
        assertEquals(google.left, email.left, 1f)
        assertTrue(google.bottom <= email.top)
        assertEquals(google.center.x, bounds("welcome_google_text").center.x, 1f)
        assertEquals(email.center.x, bounds("welcome_login_text").center.x, 1f)
    }

    @Test fun dotSequenceSlidesAndLoopsWithoutMovingButtons() {
        compose.runOnIdle {
            UiPrefs.init(compose.activity)
            UiPrefs.setBatteryFriendlyMode(compose.activity, false)
            UiPrefs.setReduceMotion(compose.activity, false)
        }
        assertEquals(68, welcomeDotCount)
        compose.mainClock.autoAdvance = false
        try {
            screen { WelcomeContent(AuthPolicy(), {}, {}, {}) }
            compose.mainClock.advanceTimeBy(100)
            val y = bounds("welcome_google_button").top
            val left = bounds("welcome_wordmark").center.x
            assertButtonsMatch()
            draw("01-drift")
            compose.mainClock.advanceTimeBy(2500)
            draw("02-gather")
            compose.mainClock.advanceTimeBy(1400)
            draw("03-word")
            compose.mainClock.advanceTimeBy(1190)
            draw("04-slide")
            compose.mainClock.advanceTimeBy(1110)
            listOf("Projects", "Spark Code", "Spark Chat", "Spark Hub", "Share card").forEachIndexed { i, label ->
                compose.onNodeWithContentDescription(label, substring = true).assertIsDisplayed()
                assertEquals(bounds("welcome_screen_root").center.x, bounds("welcome_wordmark").center.x, 1f)
                assertEquals(y, bounds("welcome_google_button").top, 1f)
                draw("0${i+5}-" + label.lowercase().replace(" ", "-"))
                compose.mainClock.advanceTimeBy(SCENE_MS.toLong())
            }
            assertEquals(left, bounds("welcome_wordmark").center.x, 1f)
            assertEquals(y, bounds("welcome_google_button").top, 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun clockPausesWhileAuthIsBusyAndActivityIsBackgrounded() {
        compose.runOnIdle {
            UiPrefs.init(compose.activity)
            UiPrefs.setBatteryFriendlyMode(compose.activity, false)
            UiPrefs.setReduceMotion(compose.activity, false)
        }
        lateinit var play: WelcomeClock
        var busy by mutableStateOf(false)
        val owner = compose.runOnIdle {
            object : LifecycleOwner {
                val events = LifecycleRegistry(this)
                override val lifecycle: Lifecycle get() = events
            }.also { it.events.currentState = Lifecycle.State.RESUMED }
        }
        compose.mainClock.autoAdvance = false
        try {
            screen {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    play = rememberWelcomeClock(true, busy)
                }
            }
            compose.mainClock.advanceTimeBy(200)
            val start = compose.runOnIdle {
                owner.events.currentState = Lifecycle.State.STARTED
                play.elapsed
            }
            assertTrue(start > 0)
            compose.mainClock.advanceTimeBy(1200)
            assertEquals(start, play.elapsed, .01f)
            compose.runOnIdle { owner.events.currentState = Lifecycle.State.RESUMED }
            compose.mainClock.advanceTimeBy(200)
            assertTrue("Resume moved from $start to ${play.elapsed}", play.elapsed - start in 1f..216f)
            compose.runOnIdle { busy = true }
            compose.mainClock.advanceTimeBy(64)
            val frozen = play.elapsed
            compose.mainClock.advanceTimeBy(700)
            assertEquals(frozen, play.elapsed, .01f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun landscapeFitsWithoutCoveringControls() {
        screen { WelcomeContent(AuthPolicy(animatedIntro = false), {}, {}, {}) }
        compose.onNodeWithTag("welcome_guest_button").performScrollTo().assertIsDisplayed()
        assertTrue(bounds("welcome_hero").right <= bounds("welcome_login_button").left)
        assertButtonsMatch()
        draw("landscape")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun reducedMotionHoldsAssembledWordAndShortViewportScrolls() {
        compose.runOnIdle {
            UiPrefs.init(compose.activity)
            UiPrefs.setReduceMotion(compose.activity, true)
        }
        var short by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        try {
            screen {
                Box(Modifier.fillMaxWidth().height(if (short) 310.dp else 800.dp)) {
                    WelcomeContent(AuthPolicy(), {}, {}, {})
                }
            }
            compose.mainClock.advanceTimeBy(100)
            draw("still")
            val x = bounds("welcome_wordmark").center.x
            compose.mainClock.advanceTimeBy(6500)
            assertEquals(x, bounds("welcome_wordmark").center.x, .01f)
            draw("still-later")
            compose.runOnIdle { short = true }
            compose.mainClock.advanceTimeBy(100)
        } finally { compose.mainClock.autoAdvance = true }
        compose.onNodeWithTag("auth_help").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("welcome_login_button").performScrollTo().assertIsDisplayed()
    }
}
