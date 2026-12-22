package com.example.device

import android.content.Context
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Provides Gemini function-calling declarations (`device_action` & `device_status`)
 * for both Gemini REST API JSON requests and Firebase AI Logic / Gemini Live SDK,
 * plus fast intent heuristics and honesty-enforcing system instructions.
 */
object GeminiDeviceToolBridge {

    private val PHONE_CONTROL_FEATURE_REGEX = Regex(
        """(?i)\b(flashlight|torch|wi-?fi|wifi|bluetooth|mobile\s+data|cellular\s+data|airplane\s+mode|flight\s+mode|hotspot|tethering|location|gps|nfc|dark\s+mode|dark\s+theme|battery\s+saver|power\s+saver|auto-?sync|sync|brightness|auto-?rotate|rotation|do\s+not\s+disturb|dnd|ringer|silent\s+mode|vibrate\s+mode|ringtone\s+mode|volume|media\s+volume|alarm|timer|screenshot|lock\s+screen|device\s+status|phone\s+status|uninstall|delete\s+app|remove\s+app)\b"""
    )

    private val PHONE_CONTROL_VERB_REGEX = Regex(
        """(?i)\b(turn\s+on|turn\s+off|switch\s+on|switch\s+off|toggle|enable|disable|set|increase|decrease|raise|lower|mute|unmute|open|launch|take\s+a?\s*screenshot|lock\s+(?:the|my)?\s*screen|call|dial|ring|uninstall|remove|chalu|band|on\s+kar|off\s+kar|badhao|kam\s+karo|kholo|lagao)\b"""
    )

    private val CALL_OR_APP_OPEN_REGEX = Regex(
        """(?i)^(?:hey\s+spark[,\s]+|spark[,\s]+|jarvis[,\s]+|please\s+|can\s+you\s+)?(?:call|dial|ring|open|launch|uninstall|remove)\s+[a-zA-Z0-9+@._ -]{2,45}$"""
    )

    private val EXCLUDED_WEB_OPEN_REGEX = Regex(
        """(?i)\b(official|website|url|http|https|documentation|article|link|browser\s+search)\b"""
    )

    fun looksLikePhoneControlIntent(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false
        if (EXCLUDED_WEB_OPEN_REGEX.containsMatchIn(trimmed)) return false
        if (CALL_OR_APP_OPEN_REGEX.containsMatchIn(trimmed)) return true
        val hasFeature = PHONE_CONTROL_FEATURE_REGEX.containsMatchIn(trimmed)
        val hasVerb = PHONE_CONTROL_VERB_REGEX.containsMatchIn(trimmed)
        if (hasFeature && (hasVerb || trimmed.length <= 60)) return true
        if (trimmed.contains("settings", ignoreCase = true) && hasVerb) return true
        return false
    }

    fun buildPhoneControlSystemPrompt(context: Context): String {
        if (!DeviceCapabilityRegistry.isPhoneControlEnabled(context)) return ""
        return """
[PHONE CONTROL TOOLS ENABLED]
You can control real Android device settings and inspect live device status using `device_action` and `device_status`.
Supported `feature` values for `device_action`:
- `torch`, `open_app`, `open_settings`, `alarm`, `timer`, `auto_sync`
- `call`, `volume`, `ringer`, `brightness`, `auto_rotate`, `dnd`, `uninstall_app`
- `wifi`, `bluetooth`, `mobile_data`, `airplane_mode`, `hotspot`, `location_toggle`, `nfc`, `dark_mode`, `battery_saver`, `screenshot`, `lock_screen`

STRICT HONESTY & SAFETY RULES:
1. Whenever the user asks to perform a device action (e.g. turn on Wi-Fi/flashlight, change brightness/volume, open an app, call someone, take a screenshot, lock screen, set alarm/timer, uninstall an app) OR asks to check phone status, you MUST call `device_action` or `device_status` first.
2. NEVER pretend an action succeeded if the tool returned `success: false` or `missing_permission`. State clearly why it could not run (for example, missing permission or disabled Accessibility Service) and tell the user they can tap the Grant/Enable button shown on the card below.
3. For `uninstall_app`: NEVER set `confirmed = true` on an initial request. First call `device_action(feature="uninstall_app", action="uninstall", target="<app>")` without `confirmed=true`, ask the user clearly in chat if they confirm uninstalling that app, and only pass `confirmed=true` when the user explicitly replies confirming or taps the confirmation action.
4. Keep confirmation replies crisp, natural, and factual using only verified values returned by the tool.
        """.trimIndent()
    }

    /**
     * Gemini REST API `tools` JSON array (`[{"functionDeclarations": [...]}]`).
     */
    fun buildRestToolsArray(): JSONArray {
        val deviceActionDecl = JSONObject().apply {
            put("name", "device_action")
            put(
                "description",
                "Execute a verified real Android device control action (flashlight, apps, settings, alarms, timers, calls, volume, ringer, brightness, rotation, DND, Quick Settings toggles, screenshot, lock screen, uninstall app)."
            )
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("feature", JSONObject().apply {
                        put("type", "STRING")
                        put(
                            "description",
                            "Capability ID: torch, open_app, open_settings, alarm, timer, auto_sync, call, volume, ringer, brightness, auto_rotate, dnd, uninstall_app, wifi, bluetooth, mobile_data, airplane_mode, hotspot, location_toggle, nfc, dark_mode, battery_saver, screenshot, lock_screen."
                        )
                    })
                    put("action", JSONObject().apply {
                        put("type", "STRING")
                        put(
                            "description",
                            "Operation to perform: on, off, toggle, open, set, up, down, mute, unmute, normal, vibrate, silent, call, uninstall, trigger."
                        )
                    })
                    put("target", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "Optional app name, settings page, contact name/number, alarm/timer label, or audio stream (media/ring/alarm).")
                    })
                    put("value", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "Optional numeric/mode value such as '50%' brightness/volume, 'auto', '5m', or ringer mode.")
                    })
                    put("hours", JSONObject().apply {
                        put("type", "INTEGER")
                        put("description", "Optional 24-hour clock hour (0-23) for alarm or timer duration hours.")
                    })
                    put("minutes", JSONObject().apply {
                        put("type", "INTEGER")
                        put("description", "Optional minutes (0-59) for alarm or timer duration minutes.")
                    })
                    put("seconds", JSONObject().apply {
                        put("type", "INTEGER")
                        put("description", "Optional seconds for timer duration.")
                    })
                    put("confirmed", JSONObject().apply {
                        put("type", "BOOLEAN")
                        put("description", "Set true ONLY after user explicitly confirmed a destructive action like uninstall_app.")
                    })
                })
                put("required", JSONArray().apply {
                    put("feature")
                    put("action")
                })
            })
        }

        val deviceStatusDecl = JSONObject().apply {
            put("name", "device_status")
            put(
                "description",
                "Read-only check returning real verified Android OS state for a specific feature (e.g. wifi, bluetooth, volume, brightness, ringer, dnd, battery_saver, location_toggle) or 'all'."
            )
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("feature", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "Optional feature ID to check, or 'all' / empty for a full readiness & state snapshot.")
                    })
                })
            })
        }

        val fnArray = JSONArray().apply {
            put(deviceActionDecl)
            put(deviceStatusDecl)
        }
        return JSONArray().apply {
            put(JSONObject().put("functionDeclarations", fnArray))
        }
    }

    /**
     * Firebase AI SDK [Tool] for Gemini Live (`liveModel(tools = ...)`).
     */
    fun buildFirebaseLiveTool(): Tool {
        val deviceActionDecl = FunctionDeclaration(
            name = "device_action",
            description = "Execute a real Android device action (torch, open_app, open_settings, alarm, timer, auto_sync, call, volume, ringer, brightness, auto_rotate, dnd, uninstall_app, wifi, bluetooth, mobile_data, airplane_mode, hotspot, location_toggle, nfc, dark_mode, battery_saver, screenshot, lock_screen).",
            parameters = mapOf(
                "feature" to Schema.string("Capability ID (torch, wifi, bluetooth, call, open_app, volume, brightness, ringer, dnd, alarm, timer, screenshot, lock_screen, etc.)"),
                "action" to Schema.string("Action verb (on, off, toggle, open, set, up, down, mute, unmute, vibrate, silent, normal, call, uninstall, trigger)"),
                "target" to Schema.string("Optional app name, contact name/number, settings page, label, or audio stream"),
                "value" to Schema.string("Optional percentage/mode/duration value"),
                "hours" to Schema.integer("Optional hours integer"),
                "minutes" to Schema.integer("Optional minutes integer"),
                "seconds" to Schema.integer("Optional seconds integer"),
                "confirmed" to Schema.boolean("True only after user explicitly confirms destructive uninstall")
            ),
            optionalParameters = listOf("target", "value", "hours", "minutes", "seconds", "confirmed")
        )

        val deviceStatusDecl = FunctionDeclaration(
            name = "device_status",
            description = "Read-only check returning real verified Android state for a specific feature or 'all'.",
            parameters = mapOf(
                "feature" to Schema.string("Optional capability ID or 'all'")
            ),
            optionalParameters = listOf("feature")
        )

        return Tool.functionDeclarations(listOf(deviceActionDecl, deviceStatusDecl))
    }

    /**
     * Parses a natural-language or spoken phone-control utterance into a `(toolName, argsJson)` pair
     * using `org.json.JSONObject` (used by Live Voice tool execution and fallback when REST keys are exhausted).
     */
    fun parseNaturalPhoneCommand(
        rawQuery: String,
        preferredToolName: String? = null
    ): Pair<String, JSONObject>? {
        val q = rawQuery.trim()
        if (q.isEmpty()) return null
        val lower = q.lowercase(Locale.US)

        if (preferredToolName == "device_status" ||
            lower.contains("device status") ||
            lower.contains("phone status") ||
            Regex("""(?i)\b(?:is|check|status\s+of|what\s+is)\b.*\b(wifi|wi-fi|bluetooth|flashlight|torch|volume|brightness|dnd|do\s+not\s+disturb|battery\s+saver|location|gps|nfc|dark\s+mode|auto\s*rotate|hotspot|airplane)\b""").containsMatchIn(lower)
        ) {
            val feature = detectFeatureFromText(lower) ?: "all"
            return "device_status" to JSONObject().put("feature", feature)
        }

        // Confirm uninstall prompt
        val confirmUninstallMatch = Regex("""(?i)\bconfirm\s+uninstall\s+(.+?)\s*\(([a-zA-Z0-9_.]+)\)""").find(q)
        if (confirmUninstallMatch != null) {
            val pkg = confirmUninstallMatch.groupValues[2].trim()
            return "device_action" to JSONObject().apply {
                put("feature", "uninstall_app")
                put("action", "uninstall")
                put("target", pkg)
                put("confirmed", true)
            }
        }

        // Uninstall app
        val uninstallMatch = Regex("""(?i)\b(?:uninstall|remove\s+app|delete\s+app)\s+([a-zA-Z0-9 ._-]{2,40})""").find(q)
        if (uninstallMatch != null) {
            val appTarget = uninstallMatch.groupValues[1].trim()
            return "device_action" to JSONObject().apply {
                put("feature", "uninstall_app")
                put("action", "uninstall")
                put("target", appTarget)
                put("confirmed", false)
            }
        }

        // Call contact / number
        val callTarget = com.example.data.customize.SparkContactsResolver.extractCallTargetPhrase(q)
        if (!callTarget.isNullOrBlank()) {
            return "device_action" to JSONObject().apply {
                put("feature", "call")
                put("action", "call")
                put("target", callTarget)
            }
        }

        val feature = detectFeatureFromText(lower)
        if (feature != null) {
            val action = when {
                lower.contains("off") || lower.contains("disable") || lower.contains("band") -> "off"
                lower.contains("on") || lower.contains("enable") || lower.contains("chalu") -> "on"
                lower.contains("mute") -> "mute"
                lower.contains("unmute") -> "unmute"
                lower.contains("vibrate") -> "vibrate"
                lower.contains("silent") -> "silent"
                lower.contains("normal") -> "normal"
                lower.contains("increase") || lower.contains("raise") || lower.contains("up") || lower.contains("badhao") -> "up"
                lower.contains("decrease") || lower.contains("lower") || lower.contains("down") || lower.contains("kam") -> "down"
                lower.contains("set") -> "set"
                else -> "toggle"
            }
            val pctMatch = Regex("""(\d{1,3})\s*%?""").find(lower)
            val args = JSONObject().apply {
                put("feature", feature)
                put("action", action)
                if (pctMatch != null && (feature == "brightness" || feature == "volume" || feature == "timer" || feature == "alarm")) {
                    put("value", pctMatch.groupValues[1])
                }
            }
            return "device_action" to args
        }

        // Open app
        val openMatch = Regex("""(?i)\b(?:open|launch)\s+([a-zA-Z0-9 ._-]{2,35})$""").find(q)
        if (openMatch != null) {
            val target = openMatch.groupValues[1].trim()
            return if (target.contains("settings", ignoreCase = true)) {
                "device_action" to JSONObject().apply {
                    put("feature", "open_settings")
                    put("action", "open")
                    put("target", target)
                }
            } else {
                "device_action" to JSONObject().apply {
                    put("feature", "open_app")
                    put("action", "open")
                    put("target", target)
                }
            }
        }

        return null
    }

    private fun detectFeatureFromText(lower: String): String? {
        return when {
            lower.contains("flashlight") || lower.contains("torch") -> "torch"
            lower.contains("wi-fi") || lower.contains("wifi") -> "wifi"
            lower.contains("bluetooth") -> "bluetooth"
            lower.contains("mobile data") || lower.contains("cellular data") -> "mobile_data"
            lower.contains("airplane") || lower.contains("flight mode") -> "airplane_mode"
            lower.contains("hotspot") || lower.contains("tethering") -> "hotspot"
            lower.contains("nfc") -> "nfc"
            lower.contains("dark mode") || lower.contains("dark theme") -> "dark_mode"
            lower.contains("battery saver") || lower.contains("power saver") -> "battery_saver"
            lower.contains("auto-sync") || lower.contains("auto sync") -> "auto_sync"
            lower.contains("auto-rotate") || lower.contains("auto rotate") || lower.contains("rotation") -> "auto_rotate"
            lower.contains("brightness") -> "brightness"
            lower.contains("do not disturb") || lower.contains("dnd") -> "dnd"
            lower.contains("ringer") || lower.contains("vibrate mode") || lower.contains("silent mode") -> "ringer"
            lower.contains("volume") -> "volume"
            lower.contains("screenshot") -> "screenshot"
            lower.contains("lock screen") || lower.contains("lock the screen") -> "lock_screen"
            lower.contains("alarm") -> "alarm"
            lower.contains("timer") -> "timer"
            lower.contains("location") || lower.contains("gps") -> "location_toggle"
            else -> null
        }
    }
}
