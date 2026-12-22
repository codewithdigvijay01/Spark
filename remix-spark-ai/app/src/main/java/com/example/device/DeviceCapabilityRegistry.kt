package com.example.device

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PermissionTier(val label: String) {
    NONE("Ready · No special permission"),
    RUNTIME_OR_SPECIAL("Runtime or special permission"),
    ACCESSIBILITY("Accessibility permission")
}

enum class ExecutionMethod(val label: String) {
    DIRECT_API("Direct system API"),
    SETTINGS_INTENT("Android system intent"),
    SPECIAL_ACCESS("Special permission API"),
    ACCESSIBILITY_QUICK_SETTINGS("Quick Settings / global action")
}

enum class MissingPermissionType(val wireId: String, val grantLabel: String) {
    NONE("none", ""),
    CALL_PHONE("call_phone", "Grant Call access"),
    READ_CONTACTS("read_contacts", "Grant Contacts"),
    WRITE_SETTINGS("write_settings", "Grant Modify Settings"),
    NOTIFICATION_POLICY("notification_policy", "Grant Do Not Disturb"),
    ACCESSIBILITY_SERVICE("accessibility_service", "Enable Accessibility")
}

data class VerifiedFeatureState(
    val featureId: String,
    val supported: Boolean,
    val enabledOrActive: Boolean? = null,
    val summaryText: String
)

data class DeviceCapabilitySpec(
    val id: String,
    val title: String,
    val description: String,
    val tier: PermissionTier,
    val executionMethod: ExecutionMethod,
    val permissionType: MissingPermissionType,
    val checkSupported: (Context) -> Boolean = { true },
    val checkReady: (Context) -> Boolean = { true },
    val verify: (Context) -> VerifiedFeatureState
)

data class CapabilityRuntimeStatus(
    val spec: DeviceCapabilitySpec,
    val isSupported: Boolean,
    val isReady: Boolean,
    val verifiedState: VerifiedFeatureState
)

data class PendingDeviceRetry(
    val commandText: String,
    val capabilityId: String,
    val missingPermission: MissingPermissionType,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Central registry separating all device capabilities by permission tier, execution method,
 * live readiness check, and live OS verification (`verify()`). Never fabricates state.
 */
object DeviceCapabilityRegistry {

    private const val PREFS_NAME = "spark_phone_control_prefs_v1"
    private const val KEY_PHONE_CONTROL_ENABLED = "phone_control_enabled"

    private val _phoneControlEnabled = MutableStateFlow(true)
    val phoneControlEnabled: StateFlow<Boolean> = _phoneControlEnabled.asStateFlow()

    private val _statuses = MutableStateFlow<List<CapabilityRuntimeStatus>>(emptyList())
    val statuses: StateFlow<List<CapabilityRuntimeStatus>> = _statuses.asStateFlow()

    private val _pendingRetry = MutableStateFlow<PendingDeviceRetry?>(null)
    val pendingRetry: StateFlow<PendingDeviceRetry?> = _pendingRetry.asStateFlow()

    @Volatile
    private var torchKnownState: Boolean? = null

    @Volatile
    private var torchCallbackRegistered = false

    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_PHONE_CONTROL_ENABLED)) {
            prefs.edit().putBoolean(KEY_PHONE_CONTROL_ENABLED, true).apply()
        }
        _phoneControlEnabled.value = prefs.getBoolean(KEY_PHONE_CONTROL_ENABLED, true)
        registerTorchMonitor(appCtx)
        refreshAll(appCtx)
    }

    fun isPhoneControlEnabled(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_PHONE_CONTROL_ENABLED, true)
        _phoneControlEnabled.value = enabled
        return enabled
    }

    fun setPhoneControlEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PHONE_CONTROL_ENABLED, enabled)
            .apply()
        _phoneControlEnabled.value = enabled
        refreshAll(appCtx)
    }

    fun recordPendingRetry(commandText: String, capabilityId: String, missing: MissingPermissionType) {
        if (commandText.isBlank() || missing == MissingPermissionType.NONE) return
        _pendingRetry.value = PendingDeviceRetry(
            commandText = commandText.trim(),
            capabilityId = capabilityId,
            missingPermission = missing
        )
    }

    fun clearPendingRetry() {
        _pendingRetry.value = null
    }

    fun isPendingRetryNowReady(context: Context): Boolean {
        val pending = _pendingRetry.value ?: return false
        return when (pending.missingPermission) {
            MissingPermissionType.NONE -> false
            MissingPermissionType.CALL_PHONE -> hasPermission(context, Manifest.permission.CALL_PHONE)
            MissingPermissionType.READ_CONTACTS -> hasPermission(context, Manifest.permission.READ_CONTACTS)
            MissingPermissionType.WRITE_SETTINGS -> canWriteSystemSettings(context)
            MissingPermissionType.NOTIFICATION_POLICY -> hasNotificationPolicyAccess(context)
            MissingPermissionType.ACCESSIBILITY_SERVICE -> SparkDeviceControlAccessibilityService.isServiceEnabled(context)
        }
    }

    fun refreshAll(context: Context): List<CapabilityRuntimeStatus> {
        val appCtx = context.applicationContext ?: context
        registerTorchMonitor(appCtx)
        val next = capabilities.map { spec ->
            val supported = runCatching { spec.checkSupported(appCtx) }.getOrDefault(false)
            val ready = supported && runCatching { spec.checkReady(appCtx) }.getOrDefault(false)
            val verified = runCatching { spec.verify(appCtx) }.getOrElse {
                VerifiedFeatureState(spec.id, supported, null, "Status unavailable")
            }
            CapabilityRuntimeStatus(
                spec = spec,
                isSupported = supported,
                isReady = ready,
                verifiedState = verified
            )
        }
        _statuses.value = next
        return next
    }

    fun findCapability(featureId: String): DeviceCapabilitySpec? {
        val norm = normalizeFeatureId(featureId)
        return capabilities.firstOrNull { it.id == norm }
    }

    fun normalizeFeatureId(raw: String): String {
        return when (raw.trim().lowercase().replace('-', '_').replace(' ', '_')) {
            "flashlight", "flash", "torch_light" -> "torch"
            "launch_app", "app", "open" -> "open_app"
            "settings", "open_setting", "device_settings" -> "open_settings"
            "set_alarm", "alarms" -> "alarm"
            "set_timer", "timers" -> "timer"
            "phone_call", "dial", "make_call" -> "call"
            "media_volume", "ring_volume", "sound", "audio" -> "volume"
            "ring_mode", "silent_mode", "vibrate_mode" -> "ringer"
            "screen_brightness", "display_brightness" -> "brightness"
            "rotation", "autorotate", "screen_rotation" -> "auto_rotate"
            "do_not_disturb", "silent" -> "dnd"
            "uninstall", "remove_app", "delete_app" -> "uninstall_app"
            "wi_fi", "wlan" -> "wifi"
            "bt" -> "bluetooth"
            "cellular", "data", "cellular_data", "mobiledata" -> "mobile_data"
            "flight_mode", "airplane" -> "airplane_mode"
            "tethering", "wifi_hotspot" -> "hotspot"
            "gps", "location", "location_service" -> "location_toggle"
            "night_mode", "dark_theme", "theme" -> "dark_mode"
            "power_saver", "power_save" -> "battery_saver"
            "sync" -> "auto_sync"
            "take_screenshot", "screen_shot" -> "screenshot"
            "lock", "sleep_screen", "turn_off_screen" -> "lock_screen"
            else -> raw.trim().lowercase().replace('-', '_').replace(' ', '_')
        }
    }

    fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun canWriteSystemSettings(context: Context): Boolean = Settings.System.canWrite(context)

    fun hasNotificationPolicyAccess(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    fun openWriteSettingsScreen(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }

    fun openNotificationPolicySettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun findFlashCameraId(context: Context): String? {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    private fun registerTorchMonitor(context: Context) {
        if (torchCallbackRegistered) return
        synchronized(this) {
            if (torchCallbackRegistered) return
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            try {
                cm.registerTorchCallback(
                    object : CameraManager.TorchCallback() {
                        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                            if (cameraId == findFlashCameraId(context) || torchKnownState == null) {
                                torchKnownState = enabled
                            }
                        }

                        override fun onTorchModeUnavailable(cameraId: String) {
                            // keep last known
                        }
                    },
                    null
                )
                torchCallbackRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    fun updateObservedTorchState(enabled: Boolean) {
        torchKnownState = enabled
    }

    fun isWifiEnabled(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
        val wmEnabled = runCatching { wm?.isWifiEnabled }.getOrNull()
        if (wmEnabled != null) return wmEnabled
        val active = cm?.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun isBluetoothEnabled(context: Context): Boolean? {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return null
        val adapter = bm.adapter ?: return null
        return runCatching { adapter.isEnabled }.getOrNull()
    }

    fun isMobileDataEnabled(context: Context): Boolean? {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
        // The optional telephony capability must never request a broad phone permission.
        // A denied read and a device without a data radio both have unknown status.
        return try {
            tm.isDataEnabled
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    fun isAirplaneModeOn(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        }.getOrDefault(false)
    }

    fun isLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { lm.isLocationEnabled }.getOrDefault(false)
        } else {
            runCatching {
                Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.LOCATION_MODE,
                    Settings.Secure.LOCATION_MODE_OFF
                ) != Settings.Secure.LOCATION_MODE_OFF
            }.getOrDefault(false)
        }
    }

    fun isNfcEnabled(context: Context): Boolean? {
        val adapter = runCatching { NfcAdapter.getDefaultAdapter(context) }.getOrNull() ?: return null
        return runCatching { adapter.isEnabled }.getOrNull()
    }

    fun isDarkModeEnabled(context: Context): Boolean {
        val uiFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiFlags == Configuration.UI_MODE_NIGHT_YES
    }

    fun isBatterySaverEnabled(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isPowerSaveMode }.getOrDefault(false)
    }

    val capabilities: List<DeviceCapabilitySpec> = listOf(
        // ---------------- Tier 1: No Special Permission ----------------
        DeviceCapabilitySpec(
            id = "torch",
            title = "Flashlight / Torch",
            description = "Turn the rear camera flashlight on or off.",
            tier = PermissionTier.NONE,
            executionMethod = ExecutionMethod.DIRECT_API,
            permissionType = MissingPermissionType.NONE,
            checkSupported = { findFlashCameraId(it) != null },
            checkReady = { findFlashCameraId(it) != null },
            verify = { ctx ->
                val supported = findFlashCameraId(ctx) != null
                val state = torchKnownState
                VerifiedFeatureState(
                    featureId = "torch",
                    supported = supported,
                    enabledOrActive = state,
                    summaryText = when {
                        !supported -> "No flash hardware detected"
                        state == true -> "On"
                        state == false -> "Off"
                        else -> "Ready"
                    }
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "open_app",
            title = "Open Apps",
            description = "Launch installed apps by name using Android launcher intents.",
            tier = PermissionTier.NONE,
            executionMethod = ExecutionMethod.SETTINGS_INTENT,
            permissionType = MissingPermissionType.NONE,
            verify = {
                VerifiedFeatureState("open_app", true, true, "Ready")
            }
        ),
        DeviceCapabilitySpec(
            id = "open_settings",
            title = "Open Settings Pages",
            description = "Jump directly to Wi-Fi, Bluetooth, Display, Battery, or App Settings.",
            tier = PermissionTier.NONE,
            executionMethod = ExecutionMethod.SETTINGS_INTENT,
            permissionType = MissingPermissionType.NONE,
            verify = {
                VerifiedFeatureState("open_settings", true, true, "Ready")
            }
        ),
        DeviceCapabilitySpec(
            id = "alarm",
            title = "Alarms",
            description = "Create or view alarms via Android's Clock app.",
            tier = PermissionTier.NONE,
            executionMethod = ExecutionMethod.SETTINGS_INTENT,
            permissionType = MissingPermissionType.NONE,
            verify = {
                VerifiedFeatureState("alarm", true, true, "Ready")
            }
        ),
        DeviceCapabilitySpec(
            id = "timer",
            title = "Timers",
            description = "Start countdown timers via Android's Clock app.",
            tier = PermissionTier.NONE,
            executionMethod = ExecutionMethod.SETTINGS_INTENT,
            permissionType = MissingPermissionType.NONE,
            verify = {
                VerifiedFeatureState("timer", true, true, "Ready")
            }
        ),

        // ---------------- Tier 2: Runtime / Special Access ----------------
        DeviceCapabilitySpec(
            id = "call",
            title = "Direct Phone Calls",
            description = "Look up a contact and place a direct phone call when granted.",
            tier = PermissionTier.RUNTIME_OR_SPECIAL,
            executionMethod = ExecutionMethod.SPECIAL_ACCESS,
            permissionType = MissingPermissionType.CALL_PHONE,
            checkReady = { ctx ->
                hasPermission(ctx, Manifest.permission.CALL_PHONE) &&
                    hasPermission(ctx, Manifest.permission.READ_CONTACTS)
            },
            verify = { ctx ->
                val hasCall = hasPermission(ctx, Manifest.permission.CALL_PHONE)
                val hasContacts = hasPermission(ctx, Manifest.permission.READ_CONTACTS)
                VerifiedFeatureState(
                    featureId = "call",
                    supported = true,
                    enabledOrActive = hasCall && hasContacts,
                    summaryText = when {
                        hasCall && hasContacts -> "Call & Contacts ready"
                        hasCall -> "Call ready (Contacts needed for names)"
                        else -> "Needs Phone permission"
                    }
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "volume",
            title = "Volume Controls",
            description = "Read and adjust Media, Ring, or Alarm volume directly.",
            tier = PermissionTier.RUNTIME_OR_SPECIAL,
            executionMethod = ExecutionMethod.DIRECT_API,
            permissionType = MissingPermissionType.NONE,
            verify = { ctx ->
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am == null) {
                    VerifiedFeatureState("volume", false, null, "Unavailable")
                } else {
                    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val pct = ((cur * 100f) / max).toInt()
                    VerifiedFeatureState("volume", true, cur > 0, "Media $pct%")
                }
            }
        ),
        DeviceCapabilitySpec(
            id = "ringer",
            title = "Ringer Mode",
            description = "Switch between Normal and Vibrate directly (Silent uses Do Not Disturb access).",
            tier = PermissionTier.RUNTIME_OR_SPECIAL,
            executionMethod = ExecutionMethod.DIRECT_API,
            permissionType = MissingPermissionType.NOTIFICATION_POLICY,
            checkReady = { true },
            verify = { ctx ->
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val modeStr = when (am?.ringerMode) {
                    AudioManager.RINGER_MODE_SILENT -> "Silent"
                    AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                    AudioManager.RINGER_MODE_NORMAL -> "Normal"
                    else -> "Unknown"
                }
                VerifiedFeatureState("ringer", am != null, am != null, modeStr)
            }
        ),
        DeviceCapabilitySpec(
            id = "brightness",
            title = "Screen Brightness",
            description = "Adjust system brightness level or toggle adaptive brightness.",
            tier = PermissionTier.RUNTIME_OR_SPECIAL,
            executionMethod = ExecutionMethod.SPECIAL_ACCESS,
            permissionType = MissingPermissionType.WRITE_SETTINGS,
            checkReady = { canWriteSystemSettings(it) },
            verify = { ctx ->
                val raw = runCatching {
                    Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                }.getOrNull()
                val pct = raw?.let { ((it * 100f) / 255f).toInt().coerceIn(0, 100) }
                val autoMode = runCatching {
                    Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) ==
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                }.getOrDefault(false)
                VerifiedFeatureState(
                    featureId = "brightness",
                    supported = true,
                    enabledOrActive = canWriteSystemSettings(ctx),
                    summaryText = when {
                        pct != null && autoMode -> "Auto ($pct%)"
                        pct != null -> "$pct%"
                        else -> if (canWriteSystemSettings(ctx)) "Ready" else "Needs Modify Settings"
                    }
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "auto_rotate",
            title = "Auto-Rotate Screen",
            description = "Turn automatic screen rotation on or off.",
            tier = PermissionTier.RUNTIME_OR_SPECIAL,
            executionMethod = ExecutionMethod.SPECIAL_ACCESS,
            permissionType = MissingPermissionType.WRITE_SETTINGS,
            checkReady = { canWriteSystemSettings(it) },
            verify = { ctx ->
                val on = runCatching {
                    Settings.System.getInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                }.getOrNull()
                VerifiedFeatureState(
                    featureId = "auto_rotate",
                    supported = true,
                    enabledOrActive = on,
                    summaryText = when (on) {
                        true -> "On"
                        false -> "Off"
                        null -> "Unknown"
                    }
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "dnd",
            title = "Do Not Disturb",
            description = "Toggle Do Not Disturb mode directly.",
            tier = PermissionTier.RUNTIME_OR_SPECIAL,
            executionMethod = ExecutionMethod.SPECIAL_ACCESS,
            permissionType = MissingPermissionType.NOTIFICATION_POLICY,
            checkReady = { hasNotificationPolicyAccess(it) },
            verify = { ctx ->
                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val active = nm != null && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                VerifiedFeatureState(
                    featureId = "dnd",
                    supported = nm != null,
                    enabledOrActive = active,
                    summaryText = if (active) "On" else "Off"
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "uninstall_app",
            title = "Uninstall App",
            description = "Asks your confirmation in chat first, then opens Android's uninstall dialog.",
            tier = PermissionTier.RUNTIME_OR_SPECIAL,
            executionMethod = ExecutionMethod.SETTINGS_INTENT,
            permissionType = MissingPermissionType.NONE,
            verify = {
                VerifiedFeatureState("uninstall_app", true, true, "Confirms first")
            }
        ),

        // ---------------- Tier 3: Accessibility Quick Settings & Global Actions ----------------
        DeviceCapabilitySpec(
            id = "wifi",
            title = "Wi-Fi Toggle",
            description = "Toggle Wi-Fi via Quick Settings or open Wi-Fi panel.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = { ctx ->
                val on = isWifiEnabled(ctx)
                VerifiedFeatureState("wifi", true, on, if (on) "On" else "Off")
            }
        ),
        DeviceCapabilitySpec(
            id = "bluetooth",
            title = "Bluetooth Toggle",
            description = "Toggle Bluetooth via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkSupported = {
                val bm = it.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                bm?.adapter != null
            },
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = { ctx ->
                val on = isBluetoothEnabled(ctx)
                VerifiedFeatureState(
                    featureId = "bluetooth",
                    supported = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null,
                    enabledOrActive = on,
                    summaryText = when (on) {
                        true -> "On"
                        false -> "Off"
                        null -> "State restricted (grant nearby/Bluetooth permission)"
                    }
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "mobile_data",
            title = "Mobile Data Toggle",
            description = "Toggle Cellular / Mobile Data via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = { ctx ->
                val on = isMobileDataEnabled(ctx)
                VerifiedFeatureState(
                    featureId = "mobile_data",
                    supported = true,
                    enabledOrActive = on,
                    summaryText = when (on) {
                        true -> "On"
                        false -> "Off"
                        null -> "Unknown"
                    }
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "airplane_mode",
            title = "Airplane Mode",
            description = "Toggle Airplane Mode via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = { ctx ->
                val on = isAirplaneModeOn(ctx)
                VerifiedFeatureState("airplane_mode", true, on, if (on) "On" else "Off")
            }
        ),
        DeviceCapabilitySpec(
            id = "hotspot",
            title = "Wi-Fi Hotspot",
            description = "Toggle Personal Hotspot via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = {
                VerifiedFeatureState("hotspot", true, null, "Controlled via Quick Settings")
            }
        ),
        DeviceCapabilitySpec(
            id = "location_toggle",
            title = "Device GPS / Location",
            description = "Toggle system Location Services via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = { ctx ->
                val on = isLocationEnabled(ctx)
                VerifiedFeatureState("location_toggle", true, on, if (on) "On" else "Off")
            }
        ),
        DeviceCapabilitySpec(
            id = "nfc",
            title = "NFC Toggle",
            description = "Toggle NFC via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkSupported = { runCatching { NfcAdapter.getDefaultAdapter(it) != null }.getOrDefault(false) },
            checkReady = {
                runCatching { NfcAdapter.getDefaultAdapter(it) != null }.getOrDefault(false) &&
                    SparkDeviceControlAccessibilityService.isServiceEnabled(it)
            },
            verify = { ctx ->
                val on = isNfcEnabled(ctx)
                VerifiedFeatureState(
                    featureId = "nfc",
                    supported = on != null,
                    enabledOrActive = on,
                    summaryText = when (on) {
                        true -> "On"
                        false -> "Off"
                        null -> "No NFC hardware"
                    }
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "dark_mode",
            title = "System Dark Mode",
            description = "Toggle Dark Theme via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = { ctx ->
                val on = isDarkModeEnabled(ctx)
                VerifiedFeatureState("dark_mode", true, on, if (on) "Dark" else "Light")
            }
        ),
        DeviceCapabilitySpec(
            id = "battery_saver",
            title = "Battery Saver",
            description = "Toggle Battery Saver mode via Quick Settings.",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkReady = { SparkDeviceControlAccessibilityService.isServiceEnabled(it) },
            verify = { ctx ->
                val on = isBatterySaverEnabled(ctx)
                VerifiedFeatureState("battery_saver", true, on, if (on) "On" else "Off")
            }
        ),
        DeviceCapabilitySpec(
            id = "auto_sync",
            title = "Auto-Sync",
            description = "Read or toggle Android master background data sync.",
            tier = PermissionTier.NONE,
            executionMethod = ExecutionMethod.DIRECT_API,
            permissionType = MissingPermissionType.NONE,
            verify = {
                val on = runCatching { ContentResolver.getMasterSyncAutomatically() }.getOrNull()
                VerifiedFeatureState(
                    featureId = "auto_sync",
                    supported = on != null,
                    enabledOrActive = on,
                    summaryText = if (on == true) "On" else "Off"
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "screenshot",
            title = "Take Screenshot",
            description = "Capture a system screenshot (Android 9+).",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkSupported = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P },
            checkReady = {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    SparkDeviceControlAccessibilityService.isServiceEnabled(it)
            },
            verify = {
                VerifiedFeatureState(
                    featureId = "screenshot",
                    supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
                    enabledOrActive = SparkDeviceControlAccessibilityService.isServiceEnabled(it),
                    summaryText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) "Ready" else "Requires Android 9+"
                )
            }
        ),
        DeviceCapabilitySpec(
            id = "lock_screen",
            title = "Lock Screen",
            description = "Lock your device display immediately (Android 9+).",
            tier = PermissionTier.ACCESSIBILITY,
            executionMethod = ExecutionMethod.ACCESSIBILITY_QUICK_SETTINGS,
            permissionType = MissingPermissionType.ACCESSIBILITY_SERVICE,
            checkSupported = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P },
            checkReady = {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    SparkDeviceControlAccessibilityService.isServiceEnabled(it)
            },
            verify = {
                VerifiedFeatureState(
                    featureId = "lock_screen",
                    supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
                    enabledOrActive = SparkDeviceControlAccessibilityService.isServiceEnabled(it),
                    summaryText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) "Ready" else "Requires Android 9+"
                )
            }
        )
    )
}
