package com.example.data.aera

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * Typed, allowlisted capability registry shared by Aera chat and active voice calls.
 * Strict truthfulness rules:
 * - No unrestricted shell, root, hidden API, or Accessibility click automation.
 * - Reports actual hardware/permission/intent results only.
 * - External messages (WhatsApp) open an official draft only after explicit confirmation; user taps Send.
 */
class AeraCapabilityRegistry(
    private val context: Context,
    private val repository: AeraRepository,
    private val scope: CoroutineScope
) {
    private val cameraManager: CameraManager? =
        context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    @Volatile
    private var torchEnabledState: Boolean = false

    private var torchBlinkJob: Job? = null
    private var torchTimerJob: Job? = null

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            torchEnabledState = enabled
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            torchEnabledState = false
        }
    }

    init {
        runCatching { cameraManager?.registerTorchCallback(torchCallback, null) }
    }

    fun release() {
        cancelTorchJobs()
        runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
    }

    fun cancelTorchJobs() {
        torchBlinkJob?.cancel()
        torchBlinkJob = null
        torchTimerJob?.cancel()
        torchTimerJob = null
    }

    private fun findFlashCameraId(): String? {
        val manager = cameraManager ?: return null
        return runCatching {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    fun setTorch(enable: Boolean, autoOffSeconds: Int? = null): AeraCapabilityResult {
        cancelTorchJobs()
        val manager = cameraManager
            ?: return AeraCapabilityResult("torch", false, true, "Torch service unavailable on this device.")
        val camId = findFlashCameraId()
            ?: return AeraCapabilityResult("torch", false, true, "No camera flash hardware found on this device.")
        return runCatching {
            manager.setTorchMode(camId, enable)
            torchEnabledState = enable
            if (enable && autoOffSeconds != null && autoOffSeconds > 0) {
                torchTimerJob = scope.launch {
                    delay(autoOffSeconds * 1000L)
                    runCatching { manager.setTorchMode(camId, false) }
                }
            }
            val batteryNote = readBatteryLowNote()
            val msg = if (enable) {
                val timed = if (autoOffSeconds != null && autoOffSeconds > 0) " for ${autoOffSeconds}s" else ""
                "Torch turned ON$timed.$batteryNote"
            } else {
                "Torch turned OFF."
            }
            AeraCapabilityResult("torch", true, true, msg)
        }.getOrElse { err ->
            AeraCapabilityResult(
                "torch",
                false,
                true,
                "Couldn't change torch (camera may be busy or restricted): ${err.message ?: "unknown error"}"
            )
        }
    }

    fun startEmergencyBlink(cycles: Int = 12): AeraCapabilityResult {
        cancelTorchJobs()
        val manager = cameraManager
            ?: return AeraCapabilityResult("torch_blink", false, true, "Torch service unavailable on this device.")
        val camId = findFlashCameraId()
            ?: return AeraCapabilityResult("torch_blink", false, true, "No flash hardware available for blink.")
        torchBlinkJob = scope.launch {
            var on = false
            repeat(cycles.coerceIn(1, 30) * 2) {
                on = !on
                runCatching { manager.setTorchMode(camId, on) }
                delay(350L)
            }
            runCatching { manager.setTorchMode(camId, false) }
        }
        return AeraCapabilityResult(
            "torch_blink",
            true,
            true,
            "Started safety blink pattern (stops automatically). No emergency service was contacted."
        )
    }

    private fun readBatteryLowNote(): String {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return ""
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (pct in 1..15) " Note: battery is low ($pct%)." else ""
    }

    fun openInstalledApp(packageName: String, label: String): AeraCapabilityResult {
        val pm = context.packageManager
        val intent = runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return AeraCapabilityResult("open_app", false, true, "$label is not installed on this device.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            AeraCapabilityResult("open_app", true, true, "Opened $label. Return to Aera anytime.")
        }.getOrElse {
            AeraCapabilityResult("open_app", false, true, "Could not launch $label.")
        }
    }

    /**
     * Opens official WhatsApp chat with prefilled draft text ONLY.
     * User must tap Send in WhatsApp; never claims a message was sent.
     */
    fun openWhatsAppDraft(phoneDigitsWithCountryCode: String, draftText: String): AeraCapabilityResult {
        val digits = phoneDigitsWithCountryCode.filter { it.isDigit() }
        val encoded = runCatching { URLEncoder.encode(draftText, "UTF-8") }.getOrDefault("")
        val uri = if (digits.isNotBlank()) {
            Uri.parse("https://wa.me/$digits?text=$encoded")
        } else {
            Uri.parse("https://api.whatsapp.com/send?text=$encoded")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            AeraCapabilityResult(
                action = "whatsapp_draft",
                succeeded = true,
                verified = true,
                message = "Opened WhatsApp draft (not sent yet). Review and tap Send in WhatsApp.",
                requiresUserAction = true
            )
        }.getOrElse {
            AeraCapabilityResult("whatsapp_draft", false, true, "WhatsApp is not available to open this draft.")
        }
    }

    fun openHotspotSettings(): AeraCapabilityResult {
        val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            AeraCapabilityResult(
                action = "hotspot_settings",
                succeeded = true,
                verified = true,
                message = "Opened network settings. Android requires toggling Hotspot manually.",
                requiresUserAction = true
            )
        }.getOrElse {
            AeraCapabilityResult("hotspot_settings", false, true, "Couldn't open Hotspot settings on this device.")
        }
    }

    fun openClockAlarm(hour: Int? = null, minute: Int? = null, message: String = "Aera alarm"): AeraCapabilityResult {
        val intent = if (hour != null && minute != null) {
            Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
        } else {
            Intent(AlarmClock.ACTION_SHOW_ALARMS)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            val msg = if (hour != null && minute != null) {
                "Opened Clock to confirm alarm for %02d:%02d.".format(hour, minute)
            } else {
                "Opened Clock alarms."
            }
            AeraCapabilityResult("alarm", true, true, msg, requiresUserAction = true)
        }.getOrElse {
            AeraCapabilityResult("alarm", false, true, "No Clock app handled the alarm intent.")
        }
    }

    fun readProjectStatusSummary(): AeraCapabilityResult {
        val status = repository.readActiveProjectStatus()
        val time = AeraRepository.formatShortTime(status.lastCheckedMs)
        val apkLine = status.apkLink ?: "No APK artifact link verified yet (build in Android Studio)."
        return AeraCapabilityResult(
            action = "project_status",
            succeeded = true,
            verified = true,
            message = "${status.name} — ${status.buildStatus}\nCurrent step: ${status.currentStep}\nAPK: $apkLine\nChecked: $time (${if (status.isOfflineCached) "local cache" else "live"})"
        )
    }

    fun handleNaturalCommand(input: String): AeraCapabilityResult? {
        val q = input.trim().lowercase()
        return when {
            q.contains("torch off") || q.contains("flashlight off") || q.contains("light band") ->
                setTorch(false)
            q.contains("blink") && (q.contains("torch") || q.contains("light")) ->
                startEmergencyBlink()
            q.contains("torch on") || q.contains("flashlight on") || q.contains("torch jala") ->
                setTorch(true)
            q.contains("hotspot") ->
                openHotspotSettings()
            q.contains("alarm") ->
                openClockAlarm()
            q.contains("apk kahan") || q.contains("last build") || q.contains("kya kaam ho raha") || q.contains("project status") ->
                readProjectStatusSummary()
            q.contains("open youtube") ->
                openInstalledApp("com.google.android.youtube", "YouTube")
            q.contains("open whatsapp") ->
                openInstalledApp("com.whatsapp", "WhatsApp")
            else -> null
        }
    }

    fun isInstalled(packageName: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        true
    }.getOrDefault(false)
}
