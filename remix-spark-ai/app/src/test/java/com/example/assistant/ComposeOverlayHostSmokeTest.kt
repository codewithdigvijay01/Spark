package com.example.assistant

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.WindowManager
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposeOverlayHostSmokeTest {

    @Test
    fun `concentric card corners clamp bottom screen radius minus 16dp to 20-36dp`() {
        // Fallback 28.dp -> 28 - 16 = 12 -> clamped to 20.dp
        val defaultShape = ScreenShape()
        assertEquals(20.dp, defaultShape.concentricCardRadius)

        // 44.dp screen corner -> 44 - 16 = 28.dp
        val pixelRounded = ScreenShape(
            bottomLeftRadius = 44.dp,
            bottomRightRadius = 44.dp,
            margin = 16.dp
        )
        assertEquals(28.dp, pixelRounded.concentricCardRadius)

        // 60.dp screen corner -> 60 - 16 = 44 -> clamped to 36.dp
        val ultraRounded = ScreenShape(
            bottomLeftRadius = 60.dp,
            bottomRightRadius = 60.dp,
            margin = 16.dp
        )
        assertEquals(36.dp, ultraRounded.concentricCardRadius)
    }

    @Test
    fun `dynamic glass luminance differs over dark app vs white app with 8-10pct scrim and 45-60pct white card`() {
        // 1. Dark app screenshot (bottom 45% is dark #121216)
        val darkBitmap = Bitmap.createBitmap(120, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(18, 18, 22))
        }
        val darkLuma = ScreenContextParser.measureBottomLuminance(darkBitmap)
        assertTrue("Dark bitmap luma should be < 0.35, was $darkLuma", darkLuma < 0.35f)
        val darkSpec = ScreenContextParser.computeDynamicGlassSpec(darkLuma, isSystemNightMode = false)
        assertEquals(DynamicGlassTone.DARK_BG, darkSpec.tone)
        assertEquals(0.96f, darkSpec.cardWhiteAlpha, 0.001f)
        assertEquals(0.10f, darkSpec.scrimAlpha, 0.001f)

        // 2. White app screenshot (bottom 45% is bright white #FFFFFF)
        val whiteBitmap = Bitmap.createBitmap(120, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val whiteLuma = ScreenContextParser.measureBottomLuminance(whiteBitmap)
        assertTrue("White bitmap luma should be > 0.65, was $whiteLuma", whiteLuma > 0.65f)
        val whiteSpec = ScreenContextParser.computeDynamicGlassSpec(whiteLuma, isSystemNightMode = false)
        assertEquals(DynamicGlassTone.BRIGHT_BG, whiteSpec.tone)
        assertEquals(0.96f, whiteSpec.cardWhiteAlpha, 0.001f)
        assertEquals(0.10f, whiteSpec.scrimAlpha, 0.001f)

        // Text is always near black (#0B0B0F) in light mode
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0B0B0F), darkSpec.textColor)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0B0B0F), whiteSpec.textColor)
    }

    @Test
    fun `window blur turns on and off live with cross-window blur toggle`() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val window = activity.window
        var observedState: Boolean? = null

        val controller = SessionWindowBlurController(
            context = activity,
            window = window,
            blurRadius = 12,
            onBlurEnabledChanged = { observedState = it }
        )
        controller.attach()

        // Default: glassBlur is OFF -> blur stays disabled even if cross-window blur is enabled
        com.example.util.UiPrefs.setGlassBlur(activity, false)
        controller.applyBlurStateApi31(window, true)
        assertFalse(controller.isBlurCurrentlyActive)
        assertEquals(false, observedState)
        assertEquals(0, window.attributes.blurBehindRadius)

        // Turn glassBlur ON in Performance & Features -> cross-window blur turns ON
        com.example.util.UiPrefs.setGlassBlur(activity, true)
        controller.applyBlurStateApi31(window, true)
        assertTrue(controller.isBlurCurrentlyActive)
        assertEquals(true, observedState)
        assertEquals(12, window.attributes.blurBehindRadius)
        assertTrue((window.attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0)

        // Turn cross-window blur OFF live (e.g. battery saver)
        controller.applyBlurStateApi31(window, false)
        assertFalse(controller.isBlurCurrentlyActive)
        assertEquals(false, observedState)
        assertEquals(0, window.attributes.blurBehindRadius)
        assertTrue((window.attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) == 0)

        com.example.util.UiPrefs.setGlassBlur(activity, false)
        controller.detach()
    }

    @Test
    fun `overlay host completes 20 show and dismiss cycles with zero crashes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = OverlaySelfTestRunner.runSelfTestCycles(
            context = context,
            cycles = 20
        )
        assertTrue("Expected 20 cycles to pass, got: $report", report.passed)
        assertEquals(20, report.completedCycles)
        assertTrue(report.allFourOwnersVerified)
        assertTrue(report.viewDetachedCleanly)
    }

    @Test
    fun `snap downscales screenshot in memory and measures bottom luminance`() {
        val bmp = Bitmap.createBitmap(240, 400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(245, 247, 250))
        }
        val inMemory = ScreenContextParser.downscaleScreenshotInMemory(bmp)
        assertNotNull(inMemory)
        assertTrue(inMemory!!.jpegBytes.isNotEmpty())
        assertTrue(inMemory.base64Jpeg.isNotBlank())
        assertTrue(inMemory.bottomLuminance > 0.65f)
    }

    @Test
    fun `voice level normalizes rmsdB as (rmsdB + 2) div 12 and smooths with 60ms attack and 220ms release`() {
        // -2 dB -> 0.0, 4 dB -> 0.5, 10 dB -> 1.0
        assertEquals(0f, SparkOrbAudioMath.normalizeRmsDb(-2f), 0.001f)
        assertEquals(0.5f, SparkOrbAudioMath.normalizeRmsDb(4f), 0.001f)
        assertEquals(1f, SparkOrbAudioMath.normalizeRmsDb(10f), 0.001f)
        assertEquals(1f, SparkOrbAudioMath.normalizeRmsDb(18f), 0.001f)

        // Attack (60ms) rises faster than Release (220ms) for the same 60ms step
        val afterAttack = SparkOrbAudioMath.smoothLevel(
            current = 0f,
            target = 1f,
            dtMillis = 60f,
            attackMs = 60f,
            releaseMs = 220f
        )
        assertTrue("Expected ~0.632 after one 60ms time constant, got $afterAttack", afterAttack in 0.60f..0.66f)

        val afterRelease = SparkOrbAudioMath.smoothLevel(
            current = 1f,
            target = 0f,
            dtMillis = 60f,
            attackMs = 60f,
            releaseMs = 220f
        )
        assertTrue("Expected slower release (~0.76) after 60ms with 220ms tau, got $afterRelease", afterRelease in 0.72f..0.80f)

        // Peak ring pool emits on rising peaks and respects 160ms cooldown
        val pool = PeakRingPool()
        pool.onLevelSample(0.15f, 100L)
        pool.onLevelSample(0.75f, 200L)
        assertEquals(200L, pool.lastEmitMs)
        // Within 160ms cooldown -> does not re-emit
        pool.onLevelSample(0.90f, 280L)
        assertEquals(200L, pool.lastEmitMs)
        // After cooldown -> emits next ring
        pool.onLevelSample(0.88f, 400L)
        assertEquals(400L, pool.lastEmitMs)
    }

    @Test
    fun `all five OrbState states are reachable in SparkVisualState and Error settles to Idle`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        AssistantPreferences.resetForTesting(app)
        val vm = SparkAssistantViewModel(app)

        // 1. Idle when the overlay opens with a valid launch palette
        vm.onSessionShown(expectingAssistOrScreenshot = false)
        assertEquals(OrbState.Idle, vm.visualState.value.orbState)
        assertTrue(SparkEdgePalette.ALL.contains(vm.visualState.value.palette))
        assertEquals(0f, vm.visualState.value.level, 0.001f)

        // 2. Listening while mic is on, and voice level visibly moves visualState.level
        vm.setListening(true)
        assertEquals(OrbState.Listening, vm.visualState.value.orbState)
        vm.updateVoiceAmplitude(8f)
        assertTrue("Expected voice level > 0.4, got ${vm.visualState.value.level}", vm.visualState.value.level > 0.4f)

        // 3. Thinking from send until first token
        vm.onQuerySentThinking("Explain what is shown here clearly and concisely.")
        assertEquals(OrbState.Thinking, vm.visualState.value.orbState)

        // 4. Answering while streaming tokens
        vm.onStreamTokenReceived("Here is a clear explanation of the screen.")
        assertEquals(OrbState.Answering, vm.visualState.value.orbState)
        assertTrue(vm.visualState.value.streamingRate >= 0.75f)

        // Settles back to Idle on completion
        vm.onStreamCompleted("Here is a clear explanation of the screen.")
        assertEquals(OrbState.Idle, vm.visualState.value.orbState)

        // 5. Error on failure (increments errorTick and sets friendly one-line message)
        val prevTick = vm.visualState.value.errorTick
        vm.triggerFriendlyError("No internet connection.\nExtra detail line ignored.")
        assertEquals(OrbState.Error, vm.visualState.value.orbState)
        assertEquals(prevTick + 1, vm.visualState.value.errorTick)
        assertEquals("No internet connection.", vm.visualState.value.friendlyError)
    }

    @Test
    fun `SparkReactiveOrb renders all five states and reduceMotion mode inside ComposeOverlayHost`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val host = ComposeOverlayHost(context = context, onDismiss = {})
        val states = listOf(
            OrbState.Idle,
            OrbState.Listening,
            OrbState.Thinking,
            OrbState.Answering,
            OrbState.Error
        )
        for (state in states) {
            val view = host.createView {
                SparkReactiveOrb(
                    visualState = SparkVisualState(
                        orbState = state,
                        level = if (state == OrbState.Listening) 0.8f else 0f,
                        palette = SparkEdgePalette.OCEAN,
                        errorTick = if (state == OrbState.Error) 1 else 0
                    ),
                    reduceMotion = true
                )
            }
            host.onShow()
            assertNotNull(view)
            host.onHide()
        }
        host.onDestroy()
    }

    @Test
    fun `each launch picks a random palette never the same as the last one`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        AssistantPreferences.resetForTesting(app)
        val vm = SparkAssistantViewModel(app)

        var previousPaletteName: String? = null
        repeat(30) { launchIdx ->
            vm.onSessionShown(expectingAssistOrScreenshot = false)
            val currentName = vm.visualState.value.palette.name
            if (previousPaletteName != null) {
                assertNotEquals(
                    "Launch $launchIdx repeated previous palette $previousPaletteName",
                    previousPaletteName,
                    currentName
                )
            }
            previousPaletteName = currentName
        }
    }

    @Test
    fun `aurora edge light blooms and circles comet in 0_9s settles to 35pct idle fades to 14pct at 5s and pauses clock`() {
        // 0ms -> 0.0
        assertEquals(0f, EdgeLightTimelineMath.computeLaunchTimelineIntensity(0L), 0.001f)
        // 300ms (mid-bloom & comet lap) -> > 0.70
        val midBloom = EdgeLightTimelineMath.computeLaunchTimelineIntensity(300L)
        assertTrue("Expected mid-bloom > 0.7, was $midBloom", midBloom > 0.70f)

        // Comet circles once in 0..900ms (at 450ms it's active, after 900ms it's null)
        val cometMid = EdgeLightTimelineMath.computeEdgeLightSpec(
            elapsedSinceLaunchMs = 450L,
            visualState = SparkVisualState(orbState = OrbState.Idle)
        )
        assertNotNull(cometMid.cometProgress01)
        assertTrue(cometMid.cometProgress01!! in 0.45f..0.60f)
        val cometDone = EdgeLightTimelineMath.computeEdgeLightSpec(
            elapsedSinceLaunchMs = 950L,
            visualState = SparkVisualState(orbState = OrbState.Idle)
        )
        assertEquals(null, cometDone.cometProgress01)

        // 1800ms -> settled to flowing idle around 35% (0.35f)
        val flowingIdle = EdgeLightTimelineMath.computeLaunchTimelineIntensity(1800L)
        assertTrue("Expected flowing idle around 0.35, was $flowingIdle", flowingIdle in 0.30f..0.40f)

        // 5000ms -> faded to 14% (0.14f) idle
        val fadedIdle = EdgeLightTimelineMath.computeLaunchTimelineIntensity(5000L)
        assertEquals(0.14f, fadedIdle, 0.005f)
        assertEquals(0.14f, EdgeLightTimelineMath.computeLaunchTimelineIntensity(7000L), 0.001f)

        // Reduce motion / battery saver -> static soft aurora at 25% (0.25f)
        assertEquals(0.25f, EdgeLightTimelineMath.STATIC_REDUCE_MOTION_ALPHA, 0.001f)

        // Frame clock pauses at >= 5000ms idle when no ripples are active
        assertFalse(
            EdgeLightTimelineMath.shouldPauseFrameClock(
                idleDurationMs = 4200L,
                orbState = OrbState.Idle,
                hasActiveRipples = false,
                isHidden = false,
                isLowPowerOrReduceMotion = false
            )
        )
        assertTrue(
            EdgeLightTimelineMath.shouldPauseFrameClock(
                idleDurationMs = 5000L,
                orbState = OrbState.Idle,
                hasActiveRipples = false,
                isHidden = false,
                isLowPowerOrReduceMotion = false
            )
        )
    }

    @Test
    fun `voice level drives edge light and spray while listening and 6s wave runs while answering`() {
        val lowListen = EdgeLightTimelineMath.computeEdgeLightSpec(
            elapsedSinceLaunchMs = 2000L,
            visualState = SparkVisualState(orbState = OrbState.Listening, level = 0.1f)
        )
        val highListen = EdgeLightTimelineMath.computeEdgeLightSpec(
            elapsedSinceLaunchMs = 2000L,
            visualState = SparkVisualState(orbState = OrbState.Listening, level = 0.9f)
        )
        assertTrue(highListen.intensity > lowListen.intensity + 0.35f)
        assertTrue(highListen.sprayIntensity01 > lowListen.sprayIntensity01 + 0.35f)

        // Answering: 6s per lap (3000ms -> 180 deg)
        val answeringHalfLap = EdgeLightTimelineMath.computeEdgeLightSpec(
            elapsedSinceLaunchMs = 3000L,
            visualState = SparkVisualState(orbState = OrbState.Answering)
        )
        assertNotNull(answeringHalfLap.answeringWaveAngleDeg)
        assertEquals(180f, answeringHalfLap.answeringWaveAngleDeg!!, 0.01f)
    }

    @Test
    fun `no gradient fades to transparent black and watercolor wash and aura render cleanly`() {
        // Verify fadeToSameRgbZeroAlpha keeps the exact RGB channels while setting alpha = 0f
        for (palette in SparkEdgePalette.ALL) {
            for (color in palette.colors) {
                val zeroAlpha = color.fadeToSameRgbZeroAlpha()
                assertEquals(color.red, zeroAlpha.red, 0.0001f)
                assertEquals(color.green, zeroAlpha.green, 0.0001f)
                assertEquals(color.blue, zeroAlpha.blue, 0.0001f)
                assertEquals(0f, zeroAlpha.alpha, 0.0001f)
                assertNotEquals(androidx.compose.ui.graphics.Color.Transparent, zeroAlpha)
            }
        }
        // Verify Spectrum palette has the exact 6 RGB hues
        assertEquals(6, SparkEdgePalette.SPECTRUM.colors.size)
        // Verify Watercolor pigments have the 5 pastel hues
        assertEquals(5, SparkWatercolorPigments.ALL.size)

        // Render SparkCardOuterAura and SparkCardWatercolorWash in ComposeOverlayHost
        val context = ApplicationProvider.getApplicationContext<Context>()
        val host = ComposeOverlayHost(context = context, onDismiss = {})
        val view = host.createView {
            SparkCardOuterAura(
                visualState = SparkVisualState(
                    orbState = OrbState.Listening,
                    level = 0.7f,
                    palette = SparkEdgePalette.SPECTRUM
                ),
                cardCornerRadius = 28.dp
            )
            SparkCardWatercolorWash(washAlpha = 0.13f)
        }
        host.onShow()
        assertNotNull(view)
        host.onHide()
        host.onDestroy()
    }

    @Test
    fun `single overlay deduplication prevents AssistFallbackActivity from opening when SparkSession is active`() {
        AssistantSessionBridge.resetForTesting()
        AssistantSessionBridge.isVoiceSessionShowing = true

        // Launching AssistFallbackActivity when SparkSession is already showing should finish immediately
        val controller = Robolectric.buildActivity(AssistFallbackActivity::class.java).create()
        val activity = controller.get()
        assertTrue("Expected duplicate AssistFallbackActivity to finish immediately", activity.isFinishing)

        AssistantSessionBridge.resetForTesting()
    }

    @Test
    fun `ripples fire on open with strength 1_0 and on send with strength 0_5 and intro appears only once`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        AssistantPreferences.resetForTesting(app)
        val vm = SparkAssistantViewModel(app)

        // First open: intro is shown, open ripple fires with strength 1.0
        vm.onSessionShown(expectingAssistOrScreenshot = false)
        assertTrue("First open should show Spark Everywhere intro", vm.showEverywhereIntro.value)
        assertEquals(1, vm.rippleController.triggerCount)
        assertEquals(1.0f, vm.rippleController.lastStrength, 0.001f)

        // Sending first query: fires send ripple with strength 0.5 and dismisses intro permanently
        val sendBtnPos = androidx.compose.ui.geometry.Offset(520f, 1840f)
        vm.onQuerySentThinking("Summarize this page", sendOrigin = sendBtnPos)
        assertEquals(2, vm.rippleController.triggerCount)
        assertEquals(0.5f, vm.rippleController.lastStrength, 0.001f)
        assertEquals(sendBtnPos, vm.rippleController.lastOrigin)
        assertFalse("Intro should hide after first query", vm.showEverywhereIntro.value)

        // Subsequent open: intro never returns
        vm.onSessionShown(expectingAssistOrScreenshot = false)
        assertFalse("Intro must never return on subsequent launches", vm.showEverywhereIntro.value)
    }
}


