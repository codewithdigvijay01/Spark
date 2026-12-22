package com.example.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Unified Haptic Feedback engine for Spark AI.
 * Reads UiPrefs.hapticsFlow live so toggling Haptics off immediately silences all feedback.
 */
object SparkHaptics {

    private var streamingJob: Job? = null

    private fun canVibrate(context: Context): Boolean {
        UiPrefs.init(context)
        val systemHapticsEnabled = try {
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        } catch (_: Exception) {
            true
        }
        return systemHapticsEnabled && UiPrefs.hapticsFlow.value && !LiquidGlassSettings.isReduceMotionEnabled(context)
    }

    private fun getVibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Context click haptic (HapticFeedbackConstants.CONTEXT_CLICK) for iOS-style press interactions.
     */
    fun contextClick(view: android.view.View?, context: Context) {
        if (!canVibrate(context)) return
        val performed = try {
            view?.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK) == true
        } catch (_: Exception) {
            false
        }
        if (!performed) {
            tick(context)
        }
    }

    /**
     * Confirm haptic (HapticFeedbackConstants.CONFIRM on API 30+) for send action.
     */
    fun confirm(view: android.view.View?, context: Context) {
        if (!canVibrate(context)) return
        val performed = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                view?.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM) == true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
        if (!performed) {
            soft(context)
        }
    }

    /**
     * Light subtle tick for tabs, chips, toggles, and list items.
     */
    fun tick(context: Context) {
        if (!canVibrate(context)) return
        val vibrator = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(12L)
            }
        } catch (_: Exception) {}
    }

    /**
     * Soft haptic for primary send actions, sheet opens.
     */
    fun soft(context: Context) {
        if (!canVibrate(context)) return
        val vibrator = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(22L)
            }
        } catch (_: Exception) {}
    }

    /**
     * Double light pulse when copy, bookmark, or download succeeds.
     */
    fun success(context: Context) {
        if (!canVibrate(context)) return
        val vibrator = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val timings = longArrayOf(0, 18, 50, 22)
                val amplitudes = intArrayOf(0, 140, 0, 200)
                vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 20, 50, 25), -1)
            }
        } catch (_: Exception) {}
    }

    /**
     * Warning haptic on error, failover, or cancellation.
     */
    fun warning(context: Context) {
        if (!canVibrate(context)) return
        val vibrator = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 35, 60, 45), -1)
            }
        } catch (_: Exception) {}
    }

    /**
     * Part J: Avoid repeating haptics while streaming or animating.
     * Kept as a single subtle tick no-loop safeguard for call-site compatibility.
     */
    fun startStreamingPulse(context: Context, coroutineScope: CoroutineScope) {
        stopStreamingPulse()
    }

    /**
     * Stops the active streaming pulse.
     */
    fun stopStreamingPulse() {
        streamingJob?.cancel()
        streamingJob = null
    }
}
