package com.example.device

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import com.example.data.customize.SparkContactsResolver
import com.example.data.engine.CallCandidateItem
import com.example.data.engine.StructuredCard
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DeviceExecutionResult(
    val toolName: String,
    val featureId: String,
    val featureTitle: String,
    val action: String,
    val success: Boolean,
    val didStateChange: Boolean = false,
    val verifiedStateText: String = "",
    val message: String,
    val missingPermission: MissingPermissionType = MissingPermissionType.NONE,
    val originalCommand: String = "",
    val needsUninstallConfirm: Boolean = false,
    val uninstallPackageName: String = "",
    val uninstallAppName: String = "",
    val contactCandidates: List<CallCandidateItem> = emptyList(),
    val directCallPhone: String = "",
    val directCallName: String = "",
    val statusSnapshot: Map<String, String> = emptyMap(),
    val activityEntryId: String = "",
    val canUndo: Boolean = false,
    val cannotUndoReason: String = ""
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("tool", toolName)
            put("feature", featureId)
            put("title", featureTitle)
            put("action", action)
            put("success", success)
            put("did_state_change", didStateChange)
            put("verified_state", verifiedStateText)
            put("message", message)
            if (activityEntryId.isNotBlank()) {
                put("activity_entry_id", activityEntryId)
                put("can_undo", canUndo)
            }
            if (cannotUndoReason.isNotBlank()) {
                put("cannot_undo_reason", cannotUndoReason)
            }
            if (missingPermission != MissingPermissionType.NONE) {
                put("missing_permission", missingPermission.wireId)
                put("permission_label", missingPermission.grantLabel)
            }
            if (needsUninstallConfirm) {
                put("needs_user_confirmation", true)
                put("package_name", uninstallPackageName)
                put("app_name", uninstallAppName)
            }
            if (contactCandidates.isNotEmpty()) {
                put("contact_candidates", JSONArray().apply {
                    contactCandidates.forEach { c ->
                        put(JSONObject().apply {
                            put("name", c.displayName)
                            put("phone", c.phoneNumber)
                        })
                    }
                })
            }
            if (directCallPhone.isNotBlank()) {
                put("call_target_name", directCallName)
                put("call_phone", directCallPhone)
            }
            if (statusSnapshot.isNotEmpty()) {
                put("statuses", JSONObject().apply {
                    statusSnapshot.forEach { (k, v) -> put(k, v) }
                })
            }
        }
    }

    fun toStructuredCardOrNull(): StructuredCard.DeviceControlCard? {
        val shouldShow = !success ||
            missingPermission != MissingPermissionType.NONE ||
            needsUninstallConfirm ||
            contactCandidates.isNotEmpty() ||
            didStateChange ||
            directCallPhone.isNotBlank()
        if (!shouldShow) return null

        return StructuredCard.DeviceControlCard(
            featureId = featureId,
            title = featureTitle.ifBlank { "Device Control" },
            actionSummary = message,
            verifiedStateText = verifiedStateText,
            isSuccess = success,
            missingPermissionWireId = missingPermission.wireId,
            permissionButtonLabel = missingPermission.grantLabel,
            originalCommand = originalCommand,
            needsUninstallConfirm = needsUninstallConfirm,
            uninstallPackageName = uninstallPackageName,
            uninstallAppName = uninstallAppName,
            contactCandidates = contactCandidates,
            activityEntryId = activityEntryId,
            canUndo = canUndo,
            cannotUndoReason = cannotUndoReason
        )
    }
}

/**
 * Real Android device action executor invoked strictly from Gemini function calls.
 * Always checks live permissions and verifies resulting OS state via [DeviceCapabilityRegistry].
 * Never fabricates success when an OS API fails or lacks access.
 */
object DeviceControlExecutor {

    suspend fun executeFunctionCall(
        context: Context,
        name: String,
        args: JSONObject,
        originalPrompt: String
    ): DeviceExecutionResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        if (!com.example.data.family.ParentalControlsManager.isPhoneControlAllowed(appCtx)) {
            return@withContext DeviceExecutionResult(
                toolName = name,
                featureId = "parental_controls",
                featureTitle = "Phone Control Restricted",
                action = name,
                success = false,
                didStateChange = false,
                verifiedStateText = "Blocked by parental controls",
                message = com.example.data.family.ParentalControlsManager.PHONE_CONTROL_RESTRICTED_MESSAGE,
                originalCommand = originalPrompt
            )
        }
        DeviceCapabilityRegistry.ensureInitialized(appCtx)

        if (!DeviceCapabilityRegistry.isPhoneControlEnabled(appCtx)) {
            return@withContext DeviceExecutionResult(
                toolName = name,
                featureId = args.optString("feature", "phone_control"),
                featureTitle = "Phone control",
                action = "disabled",
                success = false,
                message = "Phone control is turned off in Customize -> Phone control.",
                originalCommand = originalPrompt
            )
        }

        when (name.trim().lowercase(Locale.US)) {
            "device_status" -> executeDeviceStatus(appCtx, args.optString("feature", ""), originalPrompt)
            "device_action" -> executeDeviceAction(appCtx, args, originalPrompt)
            else -> DeviceExecutionResult(
                toolName = name,
                featureId = name,
                featureTitle = "Phone control",
                action = "unknown",
                success = false,
                message = "Unsupported device tool '$name'.",
                originalCommand = originalPrompt
            )
        }
    }

    private fun executeDeviceStatus(
        context: Context,
        rawFeature: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        val statuses = DeviceCapabilityRegistry.refreshAll(context)
        val norm = rawFeature.trim()
        if (norm.isNotBlank() && !norm.equals("all", ignoreCase = true)) {
            val resolvedId = DeviceCapabilityRegistry.normalizeFeatureId(norm)
            val match = statuses.firstOrNull { it.spec.id == resolvedId }
            if (match == null) {
                return DeviceExecutionResult(
                    toolName = "device_status",
                    featureId = resolvedId,
                    featureTitle = norm,
                    action = "read",
                    success = false,
                    message = "Device feature '$norm' is not supported in this registry.",
                    originalCommand = originalPrompt
                )
            }
            return DeviceExecutionResult(
                toolName = "device_status",
                featureId = match.spec.id,
                featureTitle = match.spec.title,
                action = "read",
                success = match.isSupported,
                verifiedStateText = match.verifiedState.summaryText,
                message = "${match.spec.title}: ${match.verifiedState.summaryText}",
                originalCommand = originalPrompt,
                statusSnapshot = mapOf(match.spec.id to match.verifiedState.summaryText)
            )
        }

        val snapshot = linkedMapOf<String, String>()
        statuses.forEach { st ->
            if (st.isSupported) {
                snapshot[st.spec.id] = st.verifiedState.summaryText
            }
        }
        val conciseSummary = snapshot.entries.take(10).joinToString(", ") { "${it.key}: ${it.value}" }
        return DeviceExecutionResult(
            toolName = "device_status",
            featureId = "all",
            featureTitle = "Device Status",
            action = "read",
            success = true,
            verifiedStateText = "${snapshot.size} checks verified",
            message = conciseSummary.ifBlank { "Device status checked." },
            originalCommand = originalPrompt,
            statusSnapshot = snapshot
        )
    }

    private suspend fun executeDeviceAction(
        context: Context,
        args: JSONObject,
        originalPrompt: String
    ): DeviceExecutionResult {
        val rawFeature = args.optString("feature", "").trim()
        val featureId = DeviceCapabilityRegistry.normalizeFeatureId(rawFeature)
        val action = args.optString("action", "toggle").trim().lowercase(Locale.US)
        val target = args.optString("target", "").trim()
        val value = args.optString("value", "").trim()
        val hours = if (args.has("hours")) args.optInt("hours", -1) else -1
        val minutes = if (args.has("minutes")) args.optInt("minutes", -1) else -1
        val seconds = if (args.has("seconds")) args.optInt("seconds", -1) else -1
        val confirmed = args.optBoolean("confirmed", false)

        val spec = DeviceCapabilityRegistry.findCapability(featureId)
        if (spec == null) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = featureId,
                featureTitle = rawFeature.ifBlank { "Device Action" },
                action = action,
                success = false,
                message = "Unsupported device feature '$rawFeature'.",
                originalCommand = originalPrompt
            )
        }

        if (!spec.checkSupported(context)) {
            val verified = spec.verify(context)
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = verified.summaryText,
                message = "${spec.title} is not supported on this device (${verified.summaryText}).",
                originalCommand = originalPrompt
            )
        }

        val skipActivityLog = args.optBoolean("_skipActivityLog", false)
        val preUndoPayload = if (!skipActivityLog) {
            capturePreActionUndoPayload(context, spec, target, originalPrompt)
        } else {
            ""
        }

        val rawResult = when (spec.id) {
            "torch" -> handleTorch(context, spec, action, originalPrompt)
            "open_app" -> handleOpenApp(context, spec, target.ifBlank { value }, originalPrompt)
            "open_settings" -> handleOpenSettings(context, spec, target.ifBlank { value }, originalPrompt)
            "alarm" -> handleAlarm(context, spec, action, hours, minutes, target.ifBlank { value }, originalPrompt)
            "timer" -> handleTimer(context, spec, action, hours, minutes, seconds, value, target, originalPrompt)
            "auto_sync" -> handleAutoSync(context, spec, action, originalPrompt)
            "volume" -> handleVolume(context, spec, action, target, value, originalPrompt)
            "ringer" -> handleRinger(context, spec, action, value.ifBlank { target }, originalPrompt)
            "brightness" -> handleBrightness(context, spec, action, value.ifBlank { target }, originalPrompt)
            "auto_rotate" -> handleAutoRotate(context, spec, action, originalPrompt)
            "dnd" -> handleDnd(context, spec, action, originalPrompt)
            "call" -> handleCall(context, spec, target.ifBlank { value }, originalPrompt)
            "uninstall_app" -> handleUninstallApp(context, spec, target.ifBlank { value }, confirmed, originalPrompt)
            "wifi" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("wi-fi", "wifi", "internet"),
                subPanelKeywords = listOf("wi-fi", "wifi"),
                originalPrompt = originalPrompt
            )
            "bluetooth" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("bluetooth"),
                subPanelKeywords = listOf("bluetooth"),
                originalPrompt = originalPrompt
            )
            "mobile_data" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("mobile data", "cellular", "internet", "data"),
                subPanelKeywords = listOf("mobile data", "cellular", "sim"),
                originalPrompt = originalPrompt
            )
            "airplane_mode" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("airplane", "flight"),
                subPanelKeywords = emptyList(),
                originalPrompt = originalPrompt
            )
            "hotspot" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("hotspot", "tethering"),
                subPanelKeywords = listOf("hotspot"),
                originalPrompt = originalPrompt
            )
            "location_toggle" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("location", "gps"),
                subPanelKeywords = emptyList(),
                originalPrompt = originalPrompt
            )
            "nfc" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("nfc"),
                subPanelKeywords = emptyList(),
                originalPrompt = originalPrompt
            )
            "dark_mode" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("dark theme", "dark mode", "night mode"),
                subPanelKeywords = emptyList(),
                originalPrompt = originalPrompt
            )
            "battery_saver" -> handleQuickSettingTile(
                context = context,
                spec = spec,
                action = action,
                tileKeywords = listOf("battery saver", "power saving", "power saver"),
                subPanelKeywords = emptyList(),
                originalPrompt = originalPrompt
            )
            "screenshot" -> handleGlobalAccessibilityAction(context, spec, isLock = false, originalPrompt = originalPrompt)
            "lock_screen" -> handleGlobalAccessibilityAction(context, spec, isLock = true, originalPrompt = originalPrompt)
            else -> DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                message = "Action handler not implemented for '${spec.id}'.",
                originalCommand = originalPrompt
            )
        }

        DeviceCapabilityRegistry.refreshAll(context)
        if (rawResult.success && rawResult.missingPermission == MissingPermissionType.NONE) {
            DeviceCapabilityRegistry.clearPendingRetry()
        }

        if (skipActivityLog || rawResult.needsUninstallConfirm || rawResult.action == "disambiguate") {
            return rawResult
        }

        val reversibility = when {
            !rawResult.success || !rawResult.didStateChange ->
                com.example.data.customize.ActionReversibility.CANNOT_UNDO
            preUndoPayload.isNotBlank() ->
                com.example.data.customize.ActionReversibility.REVERSIBLE
            else ->
                com.example.data.customize.ActionReversibility.CANNOT_UNDO
        }
        val cannotUndoReason = when (spec.id) {
            "call" -> "Calls can't be undone"
            "uninstall_app" -> "Uninstalls can't be undone"
            "screenshot" -> "Screenshots can't be undone"
            "lock_screen" -> "Screen lock can't be undone"
            "open_app", "open_settings", "alarm", "timer" -> "App launch can't be undone"
            else -> if (!rawResult.didStateChange) "State unchanged" else ""
        }

        val logged = com.example.data.customize.SparkActivityLogManager.recordEntry(
            context = context,
            entry = com.example.data.customize.SparkActivityLogEntry(
                category = com.example.data.customize.ActivityLogCategory.PHONE_CONTROL,
                featureId = spec.id,
                title = rawResult.featureTitle.ifBlank { spec.title },
                summary = rawResult.message,
                verifiedResult = rawResult.verifiedStateText.ifBlank { if (rawResult.success) "Verified" else "Blocked" },
                isSuccess = rawResult.success,
                reversibility = reversibility,
                cannotUndoReason = cannotUndoReason,
                undoPayloadJson = if (reversibility == com.example.data.customize.ActionReversibility.REVERSIBLE) {
                    preUndoPayload
                } else {
                    ""
                }
            )
        )

        return rawResult.copy(
            activityEntryId = logged.id,
            canUndo = logged.canUndoNow,
            cannotUndoReason = cannotUndoReason
        )
    }

    private fun capturePreActionUndoPayload(
        context: Context,
        spec: DeviceCapabilitySpec,
        target: String,
        originalPrompt: String
    ): String {
        return try {
            when (spec.id) {
                "torch" -> {
                    val prevOn = spec.verify(context).enabledOrActive ?: false
                    JSONObject().apply {
                        put("type", "torch")
                        put("prevOn", prevOn)
                    }.toString()
                }
                "volume" -> {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return ""
                    val streamLabel: String
                    val streamType = when {
                        target.contains("ring", true) || originalPrompt.contains("ringtone", true) -> {
                            streamLabel = "Ring"
                            AudioManager.STREAM_RING
                        }
                        target.contains("alarm", true) || originalPrompt.contains("alarm volume", true) -> {
                            streamLabel = "Alarm"
                            AudioManager.STREAM_ALARM
                        }
                        else -> {
                            streamLabel = "Media"
                            AudioManager.STREAM_MUSIC
                        }
                    }
                    val prevVol = am.getStreamVolume(streamType)
                    JSONObject().apply {
                        put("type", "volume")
                        put("streamType", streamType)
                        put("streamLabel", streamLabel)
                        put("prevVol", prevVol)
                    }.toString()
                }
                "brightness" -> {
                    val prevMode = runCatching {
                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
                    }.getOrDefault(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    val prevLevel = runCatching {
                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                    }.getOrDefault(128)
                    JSONObject().apply {
                        put("type", "brightness")
                        put("prevMode", prevMode)
                        put("prevLevel", prevLevel)
                    }.toString()
                }
                "dnd" -> {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    val prevFilter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
                    val prevEnabled = spec.verify(context).enabledOrActive ?: false
                    JSONObject().apply {
                        put("type", "dnd")
                        put("prevFilter", prevFilter)
                        put("prevEnabled", prevEnabled)
                    }.toString()
                }
                "ringer" -> {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return ""
                    JSONObject().apply {
                        put("type", "ringer")
                        put("prevMode", am.ringerMode)
                    }.toString()
                }
                "auto_rotate" -> {
                    val prevOn = spec.verify(context).enabledOrActive ?: true
                    JSONObject().apply {
                        put("type", "auto_rotate")
                        put("prevOn", prevOn)
                    }.toString()
                }
                "auto_sync" -> {
                    val prevOn = runCatching { ContentResolver.getMasterSyncAutomatically() }.getOrDefault(true)
                    JSONObject().apply {
                        put("type", "auto_sync")
                        put("prevOn", prevOn)
                    }.toString()
                }
                "wifi", "bluetooth", "dark_mode", "battery_saver", "hotspot", "nfc", "location_toggle" -> {
                    val prevOn = spec.verify(context).enabledOrActive ?: return ""
                    JSONObject().apply {
                        put("type", "quick_tile")
                        put("featureId", spec.id)
                        put("prevOn", prevOn)
                    }.toString()
                }
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseDesiredBool(action: String, current: Boolean?): Boolean? {
        return when (action.trim().lowercase(Locale.US)) {
            "on", "enable", "enabled", "start", "open", "true", "activate" -> true
            "off", "disable", "disabled", "stop", "close", "false", "deactivate" -> false
            "toggle" -> if (current != null) !current else true
            else -> null
        }
    }

    private fun handleTorch(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val camId = DeviceCapabilityRegistry.findFlashCameraId(context)
        if (cm == null || camId == null) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                message = "No camera flashlight found on this device.",
                originalCommand = originalPrompt
            )
        }
        val before = spec.verify(context).enabledOrActive
        val desired = parseDesiredBool(action, before) ?: !(before ?: false)
        return try {
            cm.setTorchMode(camId, desired)
            DeviceCapabilityRegistry.updateObservedTorchState(desired)
            val after = spec.verify(context)
            val changed = before != desired || after.enabledOrActive == desired
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = if (desired) "on" else "off",
                success = true,
                didStateChange = changed && (before != desired),
                verifiedStateText = after.summaryText,
                message = if (before == desired) {
                    "Flashlight is already ${if (desired) "on" else "off"}."
                } else {
                    "Flashlight turned ${if (desired) "on" else "off"}."
                },
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Could not toggle flashlight (${e.localizedMessage ?: "Camera unavailable"}).",
                originalCommand = originalPrompt
            )
        }
    }

    private fun resolveLaunchableApp(
        context: Context,
        query: String,
        userAppsOnly: Boolean = false
    ): ResolvedAppEntry? {
        val clean = query.trim().lowercase(Locale.US)
        if (clean.isBlank()) return null
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())

        val candidates = activities.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val appInfo = ri.activityInfo?.applicationInfo
            val isSystem = appInfo != null &&
                ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) &&
                ((appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0)
            if (userAppsOnly && isSystem) return@mapNotNull null
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isBlank()) return@mapNotNull null
            val lowerLabel = label.lowercase(Locale.US)
            val lowerPkg = pkg.lowercase(Locale.US)
            val score = when {
                lowerLabel == clean -> 100
                lowerLabel.startsWith(clean) -> 80
                clean.startsWith(lowerLabel) -> 70
                lowerLabel.contains(clean) -> 60
                lowerPkg.contains(clean) -> 40
                else -> 0
            }
            if (score <= 0) null else ResolvedAppEntry(label, pkg, score)
        }
        return candidates.maxByOrNull { it.score }
    }

    private data class ResolvedAppEntry(
        val appName: String,
        val packageName: String,
        val score: Int
    )

    private fun handleOpenApp(
        context: Context,
        spec: DeviceCapabilitySpec,
        appQuery: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (appQuery.isBlank()) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "open",
                success = false,
                message = "Please specify which app to open.",
                originalCommand = originalPrompt
            )
        }
        val matched = resolveLaunchableApp(context, appQuery, userAppsOnly = false)
            ?: return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "open",
                success = false,
                message = "Could not find an installed app matching \"$appQuery\".",
                originalCommand = originalPrompt
            )
        val launchIntent = context.packageManager.getLaunchIntentForPackage(matched.packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            ?: return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "open",
                success = false,
                message = "${matched.appName} doesn't have an openable launch screen.",
                originalCommand = originalPrompt
            )
        return try {
            context.startActivity(launchIntent)
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "open",
                success = true,
                didStateChange = true,
                verifiedStateText = "Opened ${matched.appName}",
                message = "Opened ${matched.appName}.",
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "open",
                success = false,
                message = "Failed to open ${matched.appName}: ${e.localizedMessage ?: "error"}.",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleOpenSettings(
        context: Context,
        spec: DeviceCapabilitySpec,
        target: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        val lower = target.lowercase(Locale.US)
        val (label, actionStr) = when {
            lower.contains("wifi") || lower.contains("wi-fi") -> "Wi-Fi Settings" to Settings.ACTION_WIFI_SETTINGS
            lower.contains("bluetooth") -> "Bluetooth Settings" to Settings.ACTION_BLUETOOTH_SETTINGS
            lower.contains("display") || lower.contains("brightness") -> "Display Settings" to Settings.ACTION_DISPLAY_SETTINGS
            lower.contains("sound") || lower.contains("volume") -> "Sound Settings" to Settings.ACTION_SOUND_SETTINGS
            lower.contains("battery") || lower.contains("power") -> "Battery Settings" to Intent.ACTION_POWER_USAGE_SUMMARY
            lower.contains("location") || lower.contains("gps") -> "Location Settings" to Settings.ACTION_LOCATION_SOURCE_SETTINGS
            lower.contains("security") -> "Security Settings" to Settings.ACTION_SECURITY_SETTINGS
            lower.contains("privacy") -> "Privacy Settings" to Settings.ACTION_PRIVACY_SETTINGS
            lower.contains("app") -> "Apps Settings" to Settings.ACTION_APPLICATION_SETTINGS
            lower.contains("accessibility") -> "Accessibility Settings" to Settings.ACTION_ACCESSIBILITY_SETTINGS
            lower.contains("notification") -> "Notification Settings" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS
            } else {
                Settings.ACTION_SETTINGS
            }
            lower.contains("storage") -> "Storage Settings" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            lower.contains("network") || lower.contains("data") || lower.contains("mobile") -> "Network Settings" to Settings.ACTION_WIRELESS_SETTINGS
            lower.contains("date") || lower.contains("time") -> "Date & Time Settings" to Settings.ACTION_DATE_SETTINGS
            lower.contains("language") -> "Language Settings" to Settings.ACTION_LOCALE_SETTINGS
            lower.contains("nfc") -> "NFC Settings" to Settings.ACTION_NFC_SETTINGS
            else -> "Android Settings" to Settings.ACTION_SETTINGS
        }
        val intent = Intent(actionStr).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
            } else {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "open",
                success = true,
                didStateChange = true,
                verifiedStateText = "Opened $label",
                message = "Opened $label.",
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "open",
                success = false,
                message = "Could not open $label: ${e.localizedMessage ?: "unavailable"}.",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleAlarm(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        hours: Int,
        minutes: Int,
        label: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        val intent = if (hours in 0..23) {
            val safeMin = if (minutes in 0..59) minutes else 0
            Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hours)
                putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
                if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceExecutionResult(
                    toolName = "device_action",
                    featureId = spec.id,
                    featureTitle = spec.title,
                    action = action,
                    success = false,
                    message = "No Clock app was found to handle alarms on this device.",
                    originalCommand = originalPrompt
                )
            }
            context.startActivity(intent)
            val timeDesc = if (hours in 0..23) {
                val safeMin = if (minutes in 0..59) minutes else 0
                String.format(Locale.US, "%02d:%02d", hours, safeMin)
            } else {
                "Alarms list"
            }
            if (hours in 0..23) {
                com.example.data.notifications.SparkNotificationCenter.dispatch(
                    context = context,
                    category = com.example.data.notifications.SparkNotificationCategory.TASKS,
                    eventKey = "alarm_${hours}_${minutes}_${System.currentTimeMillis() / 1000L}",
                    title = "Alarm set for $timeDesc",
                    body = "Clock opened to confirm your $timeDesc alarm.",
                    deepLinkUri = "spark://chat/new"
                )
            }
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "set",
                success = true,
                didStateChange = true,
                verifiedStateText = "Opened $timeDesc",
                message = if (hours in 0..23) "Opened Clock to set an alarm for $timeDesc." else "Opened Clock alarms.",
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                message = "Could not set alarm (${e.localizedMessage ?: "error"}).",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleTimer(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        hours: Int,
        minutes: Int,
        seconds: Int,
        value: String,
        label: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        var totalSeconds = 0
        if (hours > 0) totalSeconds += hours * 3600
        if (minutes > 0) totalSeconds += minutes * 60
        if (seconds > 0) totalSeconds += seconds
        if (totalSeconds <= 0 && value.isNotBlank()) {
            totalSeconds = parseDurationSeconds(value)
        }

        val intent = if (totalSeconds > 0) {
            Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, totalSeconds)
                if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            val showAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AlarmClock.ACTION_SHOW_TIMERS
            } else {
                AlarmClock.ACTION_SET_TIMER
            }
            Intent(showAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }

        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceExecutionResult(
                    toolName = "device_action",
                    featureId = spec.id,
                    featureTitle = spec.title,
                    action = action,
                    success = false,
                    message = "No Clock app was found to handle timers on this device.",
                    originalCommand = originalPrompt
                )
            }
            context.startActivity(intent)
            val labelSummary = if (totalSeconds > 0) formatDuration(totalSeconds) else "Timers"
            if (totalSeconds > 0) {
                com.example.data.notifications.SparkNotificationCenter.dispatch(
                    context = context,
                    category = com.example.data.notifications.SparkNotificationCategory.TASKS,
                    eventKey = "timer_${totalSeconds}_${System.currentTimeMillis() / 1000L}",
                    title = "Timer started ($labelSummary)",
                    body = "Clock timer is running for $labelSummary.",
                    deepLinkUri = "spark://chat/new"
                )
            }
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "set",
                success = true,
                didStateChange = true,
                verifiedStateText = if (totalSeconds > 0) "$labelSummary timer" else "Opened Timers",
                message = if (totalSeconds > 0) "Started a $labelSummary timer in Clock." else "Opened Clock timers.",
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                message = "Could not start timer (${e.localizedMessage ?: "error"}).",
                originalCommand = originalPrompt
            )
        }
    }

    private fun parseDurationSeconds(text: String): Int {
        val lower = text.lowercase(Locale.US)
        val num = Regex("""\d+""").find(lower)?.value?.toIntOrNull() ?: return 0
        return when {
            lower.contains("hour") || lower.contains("hr") -> num * 3600
            lower.contains("sec") -> num
            else -> num * 60
        }
    }

    private fun formatDuration(totalSec: Int): String {
        val hrs = totalSec / 3600
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        return buildList {
            if (hrs > 0) add("${hrs}h")
            if (mins > 0) add("${mins}m")
            if (secs > 0 || isEmpty()) add("${secs}s")
        }.joinToString(" ")
    }

    private fun handleAutoSync(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        val before = runCatching { ContentResolver.getMasterSyncAutomatically() }.getOrNull()
        val desired = parseDesiredBool(action, before) ?: !(before ?: false)
        return try {
            ContentResolver.setMasterSyncAutomatically(desired)
            val after = spec.verify(context)
            val actualOn = after.enabledOrActive
            if (actualOn == desired) {
                DeviceExecutionResult(
                    toolName = "device_action",
                    featureId = spec.id,
                    featureTitle = spec.title,
                    action = if (desired) "on" else "off",
                    success = true,
                    didStateChange = before != desired,
                    verifiedStateText = after.summaryText,
                    message = "Auto-Sync turned ${if (desired) "on" else "off"}.",
                    originalCommand = originalPrompt
                )
            } else {
                DeviceExecutionResult(
                    toolName = "device_action",
                    featureId = spec.id,
                    featureTitle = spec.title,
                    action = action,
                    success = false,
                    verifiedStateText = after.summaryText,
                    message = "Android blocked changing master Auto-Sync (still ${after.summaryText}).",
                    originalCommand = originalPrompt
                )
            }
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Could not change Auto-Sync: ${e.localizedMessage ?: "permission error"}.",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleVolume(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        target: String,
        value: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                message = "Audio service unavailable on this device.",
                originalCommand = originalPrompt
            )

        val streamLabel: String
        val streamType = when {
            target.contains("ring", true) || originalPrompt.contains("ringtone", true) -> {
                streamLabel = "Ring"
                AudioManager.STREAM_RING
            }
            target.contains("alarm", true) || originalPrompt.contains("alarm volume", true) -> {
                streamLabel = "Alarm"
                AudioManager.STREAM_ALARM
            }
            else -> {
                streamLabel = "Media"
                AudioManager.STREAM_MUSIC
            }
        }

        val maxVol = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val beforeVol = am.getStreamVolume(streamType)
        val numericPct = Regex("""\d+""").find(value.ifBlank { target })?.value?.toIntOrNull()

        return try {
            val targetVol = when {
                numericPct != null -> {
                    val clamped = numericPct.coerceIn(0, 100)
                    kotlin.math.round(clamped * maxVol / 100f).toInt().coerceIn(0, maxVol)
                }
                action in listOf("mute", "off", "zero") -> 0
                action in listOf("unmute", "on") -> if (beforeVol == 0) (maxVol * 0.5f).toInt().coerceAtLeast(1) else beforeVol
                action in listOf("up", "increase", "raise", "higher", "louder") ->
                    (beforeVol + (maxVol / 7).coerceAtLeast(1)).coerceAtMost(maxVol)
                action in listOf("down", "decrease", "lower", "quieter") ->
                    (beforeVol - (maxVol / 7).coerceAtLeast(1)).coerceAtLeast(0)
                action == "max" || value.equals("max", true) -> maxVol
                else -> beforeVol
            }

            am.setStreamVolume(streamType, targetVol, AudioManager.FLAG_SHOW_UI)
            val afterVol = am.getStreamVolume(streamType)
            val afterPct = kotlin.math.round(afterVol * 100f / maxVol).toInt().coerceIn(0, 100)
            val changed = afterVol != beforeVol
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = true,
                didStateChange = changed,
                verifiedStateText = "$streamLabel $afterPct%",
                message = "$streamLabel volume is now $afterPct% ($afterVol/$maxVol).",
                originalCommand = originalPrompt
            )
        } catch (se: SecurityException) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.NOTIFICATION_POLICY)
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Android blocked changing $streamLabel volume because Do Not Disturb access is needed.",
                missingPermission = MissingPermissionType.NOTIFICATION_POLICY,
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Failed to change volume: ${e.localizedMessage ?: "error"}.",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleRinger(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        modeRaw: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                message = "Audio service unavailable.",
                originalCommand = originalPrompt
            )

        val beforeMode = am.ringerMode
        val combined = "$action $modeRaw $originalPrompt".lowercase(Locale.US)
        val desiredMode = when {
            combined.contains("vibrate") -> AudioManager.RINGER_MODE_VIBRATE
            combined.contains("silent") || combined.contains("mute ring") -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }

        if (desiredMode == AudioManager.RINGER_MODE_SILENT && !DeviceCapabilityRegistry.hasNotificationPolicyAccess(context)) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.NOTIFICATION_POLICY)
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "silent",
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Silent ringer mode requires Do Not Disturb access on Android. Tap Grant below to allow it.",
                missingPermission = MissingPermissionType.NOTIFICATION_POLICY,
                originalCommand = originalPrompt
            )
        }

        return try {
            am.ringerMode = desiredMode
            val after = spec.verify(context)
            val modeChanged = beforeMode != am.ringerMode
            val matchedTarget = am.ringerMode == desiredMode
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = matchedTarget,
                didStateChange = modeChanged,
                verifiedStateText = after.summaryText,
                message = if (matchedTarget) {
                    "Ringer mode set to ${after.summaryText}."
                } else {
                    "Ringer mode is still ${after.summaryText} (system prevented change)."
                },
                originalCommand = originalPrompt
            )
        } catch (se: SecurityException) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.NOTIFICATION_POLICY)
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Needs Do Not Disturb access to change ringer mode to Silent.",
                missingPermission = MissingPermissionType.NOTIFICATION_POLICY,
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleBrightness(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        value: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (!DeviceCapabilityRegistry.canWriteSystemSettings(context)) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.WRITE_SETTINGS)
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Screen brightness control needs Modify System Settings permission.",
                missingPermission = MissingPermissionType.WRITE_SETTINGS,
                originalCommand = originalPrompt
            )
        }

        val combined = "$action $value $originalPrompt".lowercase(Locale.US)
        val beforeMode = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        }.getOrDefault(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        val beforeLevel = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)

        return try {
            if (combined.contains("auto")) {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                )
            } else {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                val explicitPct = Regex("""\d+""").find(value)?.value?.toIntOrNull()
                val newVal = when {
                    explicitPct != null -> kotlin.math.round(explicitPct.coerceIn(1, 100) * 255f / 100f).toInt().coerceIn(5, 255)
                    action in listOf("up", "increase", "higher", "brighter") -> (beforeLevel + 45).coerceAtMost(255)
                    action in listOf("down", "decrease", "lower", "dim", "dimmer") -> (beforeLevel - 45).coerceAtLeast(10)
                    action == "max" -> 255
                    action == "min" -> 15
                    else -> beforeLevel
                }
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, newVal)
            }

            val after = spec.verify(context)
            val afterMode = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
            }.getOrDefault(beforeMode)
            val afterLevel = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrDefault(beforeLevel)
            val changed = beforeMode != afterMode || beforeLevel != afterLevel

            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = true,
                didStateChange = changed,
                verifiedStateText = after.summaryText,
                message = "Brightness updated to ${after.summaryText}.",
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Failed to update brightness: ${e.localizedMessage ?: "error"}.",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleAutoRotate(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (!DeviceCapabilityRegistry.canWriteSystemSettings(context)) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.WRITE_SETTINGS)
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Auto-Rotate control needs Modify System Settings permission.",
                missingPermission = MissingPermissionType.WRITE_SETTINGS,
                originalCommand = originalPrompt
            )
        }
        val before = spec.verify(context).enabledOrActive
        val desired = parseDesiredBool(action, before) ?: !(before ?: false)
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (desired) 1 else 0
            )
            val after = spec.verify(context)
            val ok = after.enabledOrActive == desired
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = if (desired) "on" else "off",
                success = ok,
                didStateChange = ok && before != desired,
                verifiedStateText = after.summaryText,
                message = if (ok) {
                    "Auto-Rotate turned ${if (desired) "on" else "off"}."
                } else {
                    "Auto-Rotate is still ${after.summaryText}."
                },
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Failed to change Auto-Rotate: ${e.localizedMessage ?: "error"}.",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleDnd(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (!DeviceCapabilityRegistry.hasNotificationPolicyAccess(context)) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.NOTIFICATION_POLICY)
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Do Not Disturb control needs Notification Policy access.",
                missingPermission = MissingPermissionType.NOTIFICATION_POLICY,
                originalCommand = originalPrompt
            )
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                message = "NotificationManager unavailable.",
                originalCommand = originalPrompt
            )

        val before = spec.verify(context).enabledOrActive
        val desired = parseDesiredBool(action, before) ?: !(before ?: false)
        return try {
            nm.setInterruptionFilter(
                if (desired) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
            val after = spec.verify(context)
            val ok = after.enabledOrActive == desired
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = if (desired) "on" else "off",
                success = ok,
                didStateChange = ok && before != desired,
                verifiedStateText = after.summaryText,
                message = if (ok) {
                    "Do Not Disturb turned ${if (desired) "on" else "off"}."
                } else {
                    "Do Not Disturb remained ${after.summaryText}."
                },
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Could not toggle Do Not Disturb: ${e.localizedMessage ?: "error"}.",
                originalCommand = originalPrompt
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleCall(
        context: Context,
        spec: DeviceCapabilitySpec,
        target: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (!DeviceCapabilityRegistry.hasPermission(context, Manifest.permission.CALL_PHONE)) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.CALL_PHONE)
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "call",
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Direct calling requires Phone Call permission.",
                missingPermission = MissingPermissionType.CALL_PHONE,
                originalCommand = originalPrompt
            )
        }

        val cleanTarget = target.trim()
        if (cleanTarget.isBlank()) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "call",
                success = false,
                message = "Please specify a contact name or phone number to call.",
                originalCommand = originalPrompt
            )
        }

        val digitCount = cleanTarget.count { it.isDigit() }
        if (digitCount >= 3 && cleanTarget.all { it.isDigit() || it in setOf('+', '-', ' ', '(', ')') }) {
            val number = SparkContactsResolver.sanitizeDialNumber(cleanTarget)
            return launchDirectPhoneCall(context, spec, number, number, originalPrompt)
        }

        if (!DeviceCapabilityRegistry.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            DeviceCapabilityRegistry.recordPendingRetry(originalPrompt, spec.id, MissingPermissionType.READ_CONTACTS)
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "call",
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Looking up \"$cleanTarget\" in your contacts requires Contacts permission.",
                missingPermission = MissingPermissionType.READ_CONTACTS,
                originalCommand = originalPrompt
            )
        }

        val matches = SparkContactsResolver.queryPhoneContactsByName(context, cleanTarget)
        if (matches.isEmpty()) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "call",
                success = false,
                message = "No saved contact with a phone number matched \"$cleanTarget\".",
                originalCommand = originalPrompt
            )
        }

        val exact = matches.filter { it.displayName.equals(cleanTarget, ignoreCase = true) }
        val resolvedSingle = when {
            matches.size == 1 -> matches.first()
            exact.size == 1 -> exact.first()
            else -> null
        }

        if (resolvedSingle != null && !resolvedSingle.phoneNumber.isNullOrBlank()) {
            val num = SparkContactsResolver.sanitizeDialNumber(resolvedSingle.phoneNumber)
            return launchDirectPhoneCall(context, spec, resolvedSingle.displayName, num, originalPrompt)
        }

        val candidateItems = matches.mapNotNull { m ->
            val phone = m.phoneNumber ?: return@mapNotNull null
            CallCandidateItem(displayName = m.displayName, phoneNumber = phone)
        }
        return DeviceExecutionResult(
            toolName = "device_action",
            featureId = spec.id,
            featureTitle = "Choose contact to call",
            action = "disambiguate",
            success = false,
            message = "Multiple contacts matched \"$cleanTarget\". Pick one below to place the call.",
            contactCandidates = candidateItems,
            originalCommand = originalPrompt
        )
    }

    @SuppressLint("MissingPermission")
    private fun launchDirectPhoneCall(
        context: Context,
        spec: DeviceCapabilitySpec,
        displayName: String,
        sanitizedPhone: String,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (sanitizedPhone.length < 3) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "call",
                success = false,
                message = "Phone number for $displayName is invalid.",
                originalCommand = originalPrompt
            )
        }
        return try {
            val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$sanitizedPhone")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(callIntent)
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "call",
                success = true,
                didStateChange = true,
                verifiedStateText = "Calling $displayName",
                message = "Placing call to $displayName ($sanitizedPhone).",
                directCallName = displayName,
                directCallPhone = sanitizedPhone,
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "call",
                success = false,
                message = "Could not start phone call (${e.localizedMessage ?: "error"}).",
                originalCommand = originalPrompt
            )
        }
    }

    private fun handleUninstallApp(
        context: Context,
        spec: DeviceCapabilitySpec,
        appQuery: String,
        confirmed: Boolean,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (appQuery.isBlank()) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "uninstall",
                success = false,
                message = "Please specify the name of the app to uninstall.",
                originalCommand = originalPrompt
            )
        }

        val matched = resolveLaunchableApp(context, appQuery, userAppsOnly = true)
            ?: resolveLaunchableApp(context, appQuery, userAppsOnly = false)
            ?: return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "uninstall",
                success = false,
                message = "No removable app matched \"$appQuery\".",
                originalCommand = originalPrompt
            )

        // Strict safeguard: MUST ask the user to confirm in chat BEFORE launching Android's uninstall dialog.
        if (!confirmed) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = "Confirm Uninstall",
                action = "confirm_required",
                success = false,
                didStateChange = false,
                verifiedStateText = "Confirmation needed",
                message = "Please confirm that you want to uninstall ${matched.appName} (${matched.packageName}).",
                needsUninstallConfirm = true,
                uninstallPackageName = matched.packageName,
                uninstallAppName = matched.appName,
                originalCommand = originalPrompt
            )
        }

        return try {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${matched.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "uninstall",
                success = true,
                didStateChange = true,
                verifiedStateText = "Uninstall prompt opened",
                message = "Opened Android's uninstall confirmation dialog for ${matched.appName}.",
                uninstallPackageName = matched.packageName,
                uninstallAppName = matched.appName,
                originalCommand = originalPrompt
            )
        } catch (e: Exception) {
            DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "uninstall",
                success = false,
                message = "Could not open uninstall dialog for ${matched.appName}: ${e.localizedMessage ?: "error"}.",
                originalCommand = originalPrompt
            )
        }
    }

    private suspend fun handleQuickSettingTile(
        context: Context,
        spec: DeviceCapabilitySpec,
        action: String,
        tileKeywords: List<String>,
        subPanelKeywords: List<String>,
        originalPrompt: String
    ): DeviceExecutionResult {
        val service = SparkDeviceControlAccessibilityService.activeService()
        if (service == null || !SparkDeviceControlAccessibilityService.isServiceEnabled(context)) {
            DeviceCapabilityRegistry.recordPendingRetry(
                commandText = originalPrompt,
                capabilityId = spec.id,
                missing = MissingPermissionType.ACCESSIBILITY_SERVICE
            )
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "Controlling ${spec.title} requires the Spark Device Control Accessibility Service. Tap Enable below to review and turn it on.",
                missingPermission = MissingPermissionType.ACCESSIBILITY_SERVICE,
                originalCommand = originalPrompt
            )
        }

        val beforeState = spec.verify(context).enabledOrActive
        val desired = parseDesiredBool(action, beforeState)
        if (desired != null && beforeState == desired) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = if (desired) "on" else "off",
                success = true,
                didStateChange = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "${spec.title} is already ${if (desired) "on" else "off"}.",
                originalCommand = originalPrompt
            )
        }

        val outcome = service.toggleQuickSettingsControl(
            tileKeywords = tileKeywords,
            subPanelKeywords = subPanelKeywords,
            desiredState = desired,
            stateReader = { spec.verify(context).enabledOrActive }
        )

        delay(220L)
        val after = spec.verify(context)

        if (!outcome.clicked) {
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = action,
                success = false,
                didStateChange = false,
                verifiedStateText = after.summaryText,
                message = outcome.message ?: "Could not locate ${spec.title} tile in Quick Settings.",
                originalCommand = originalPrompt
            )
        }

        val changed = when {
            beforeState != null && after.enabledOrActive != null -> beforeState != after.enabledOrActive
            else -> true
        }
        val satisfiedDesired = desired == null || after.enabledOrActive == null || after.enabledOrActive == desired

        return DeviceExecutionResult(
            toolName = "device_action",
            featureId = spec.id,
            featureTitle = spec.title,
            action = action,
            success = satisfiedDesired,
            didStateChange = changed,
            verifiedStateText = after.summaryText,
            message = if (satisfiedDesired) {
                "${spec.title} updated (${after.summaryText})."
            } else {
                "Tapped Quick Settings for ${spec.title}, but verified state is still ${after.summaryText}."
            },
            originalCommand = originalPrompt
        )
    }

    private fun handleGlobalAccessibilityAction(
        context: Context,
        spec: DeviceCapabilitySpec,
        isLock: Boolean,
        originalPrompt: String
    ): DeviceExecutionResult {
        if (!SparkDeviceControlAccessibilityService.isServiceEnabled(context) ||
            SparkDeviceControlAccessibilityService.activeService() == null
        ) {
            DeviceCapabilityRegistry.recordPendingRetry(
                commandText = originalPrompt,
                capabilityId = spec.id,
                missing = MissingPermissionType.ACCESSIBILITY_SERVICE
            )
            return DeviceExecutionResult(
                toolName = "device_action",
                featureId = spec.id,
                featureTitle = spec.title,
                action = "trigger",
                success = false,
                verifiedStateText = spec.verify(context).summaryText,
                message = "${spec.title} requires the Spark Device Control Accessibility Service.",
                missingPermission = MissingPermissionType.ACCESSIBILITY_SERVICE,
                originalCommand = originalPrompt
            )
        }

        val ok = if (isLock) {
            SparkDeviceControlAccessibilityService.performLockScreen()
        } else {
            SparkDeviceControlAccessibilityService.performScreenshot()
        }

        return DeviceExecutionResult(
            toolName = "device_action",
            featureId = spec.id,
            featureTitle = spec.title,
            action = "trigger",
            success = ok,
            didStateChange = ok,
            verifiedStateText = if (ok) "Completed" else "Failed",
            message = if (ok) {
                if (isLock) "Locked the screen." else "Took a screenshot."
            } else {
                "Android prevented performing ${spec.title} (requires Android 9+ with Accessibility enabled)."
            },
            originalCommand = originalPrompt
        )
    }
}
