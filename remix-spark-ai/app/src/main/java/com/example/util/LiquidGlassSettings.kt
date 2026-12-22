package com.example.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.StateFlow

/**
 * Delegates directly to UiPrefs (DataStore + StateFlow) so all callers read and update
 * the single reactive source of truth without needing an app restart.
 */
object LiquidGlassSettings {

    val reduceMotionFlow: StateFlow<Boolean>
        get() = UiPrefs.reduceMotionFlow

    val liteGlassFlow: StateFlow<Boolean>
        get() = UiPrefs.liteGlassFlow

    val hapticsFlow: StateFlow<Boolean>
        get() = UiPrefs.hapticsFlow

    fun init(context: Context) {
        UiPrefs.init(context)
    }

    fun setReduceMotion(context: Context, enabled: Boolean) {
        UiPrefs.setReduceMotion(context, enabled)
    }

    fun setLiteGlass(context: Context, enabled: Boolean) {
        UiPrefs.setLiteGlass(context, enabled)
    }

    fun setHaptics(context: Context, enabled: Boolean) {
        UiPrefs.setHaptics(context, enabled)
    }

    fun isSystemBatterySaver(context: Context): Boolean = UiPrefs.isSystemBatterySaver(context)

    fun isLowRamDevice(context: Context): Boolean = UiPrefs.isLowRamDevice(context)

    fun isSystemReduceMotion(context: Context): Boolean = UiPrefs.isSystemReduceMotion(context)

    fun isReduceMotionEnabled(context: Context): Boolean {
        UiPrefs.init(context)
        return UiPrefs.reduceMotionFlow.value || UiPrefs.isSystemReduceMotion(context)
    }

    fun isLiteGlassActive(context: Context): Boolean {
        UiPrefs.init(context)
        return UiPrefs.liteGlassFlow.value || UiPrefs.isSystemBatterySaver(context) || UiPrefs.isLowRamDevice(context)
    }

    fun isHapticsEnabled(context: Context): Boolean {
        UiPrefs.init(context)
        return UiPrefs.hapticsFlow.value
    }

    fun shouldAnimate(context: Context): Boolean {
        return !isReduceMotionEnabled(context)
    }
}

@Composable
fun rememberIsLiteGlass(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) {
        UiPrefs.init(context)
    }
    val prefs by UiPrefs.stateFlow.collectAsState()
    return prefs.liteGlass || UiPrefs.isSystemBatterySaver(context) || UiPrefs.isLowRamDevice(context)
}

@Composable
fun rememberIsTranslucentBackground(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) {
        UiPrefs.init(context)
    }
    val prefs by UiPrefs.stateFlow.collectAsState()
    return prefs.translucentBackground &&
        !prefs.liteGlass &&
        !UiPrefs.isSystemBatterySaver(context) &&
        !UiPrefs.isLowRamDevice(context)
}

@Composable
fun rememberIsReduceMotion(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) {
        UiPrefs.init(context)
    }
    val prefs by UiPrefs.stateFlow.collectAsState()
    return prefs.reduceMotion || UiPrefs.isSystemReduceMotion(context)
}

@Composable
fun rememberIsHapticsEnabled(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) {
        UiPrefs.init(context)
    }
    val prefs by UiPrefs.stateFlow.collectAsState()
    return prefs.haptics
}
