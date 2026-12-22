package com.example.device

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.lang.ref.WeakReference
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Minimal-scope Accessibility Service for explicit, user-requested device controls ONLY:
 * - Toggling Quick Settings tiles (Wi-Fi, Bluetooth, Mobile Data, Airplane Mode, Hotspot, Location,
 *   NFC, Dark Mode, Battery Saver, Auto-Sync)
 * - Global actions (Lock screen, Screenshot) on API 28+
 *
 * PRIVACY GUARANTEE:
 * - Passive events are ignored cleanly: this service NEVER reads, stores, or logs screen content.
 * - Node inspection happens strictly during an active, user-initiated Quick Settings toggle
 *   and is scoped solely to `com.android.systemui` / System Settings Internet panel controls.
 */
class SparkDeviceControlAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally no-op: Spark NEVER passively reads, stores, or logs screen content.
    }

    override fun onInterrupt() {
        // No continuous state held
    }

    override fun onDestroy() {
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        super.onDestroy()
    }

    suspend fun toggleQuickSettingsControl(
        tileKeywords: List<String>,
        subPanelKeywords: List<String> = emptyList(),
        desiredState: Boolean?,
        stateReader: (() -> Boolean?)? = null
    ): QuickSettingToggleOutcome {
        if (desiredState != null && stateReader != null) {
            val current = runCatching { stateReader() }.getOrNull()
            if (current == desiredState) {
                return QuickSettingToggleOutcome(
                    clicked = true,
                    alreadyInDesiredState = true,
                    verifiedState = current
                )
            }
        }

        val opened = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        if (!opened) {
            return QuickSettingToggleOutcome(clicked = false, message = "Could not open Quick Settings shade.")
        }

        var foundNode = false
        for (attempt in 0 until 8) {
            delay(180L)
            val node = findMatchingSystemUiClickable(tileKeywords)
            if (node != null) {
                foundNode = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (foundNode) break
            }
        }

        if (!foundNode) {
            dismissQuickSettings()
            return QuickSettingToggleOutcome(
                clicked = false,
                message = "Quick Settings tile (${tileKeywords.firstOrNull().orEmpty()}) not found on your device's shade."
            )
        }

        // Wait briefly for toggle or Android 12+ Internet panel expansion
        delay(420L)

        if (subPanelKeywords.isNotEmpty()) {
            // Check if a sub-panel (such as Android 12+ Internet dialog) appeared with matching switch/row
            val subSwitch = findMatchingSubPanelSwitch(subPanelKeywords)
            if (subSwitch != null) {
                val currentSubChecked = if (subSwitch.isCheckable) subSwitch.isChecked else null
                if (desiredState == null || currentSubChecked == null || currentSubChecked != desiredState) {
                    subSwitch.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    delay(380L)
                }
                val doneBtn = findMatchingSystemUiClickable(listOf("done", "close"))
                doneBtn?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                delay(180L)
            }
        }

        dismissQuickSettings()
        delay(350L)

        val verified = stateReader?.let { runCatching { it() }.getOrNull() }
        return QuickSettingToggleOutcome(
            clicked = true,
            alreadyInDesiredState = false,
            verifiedState = verified
        )
    }

    private fun dismissQuickSettings() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)) {
                    return
                }
            }
            performGlobalAction(GLOBAL_ACTION_BACK)
        } catch (_: Exception) {
        }
    }

    private fun findMatchingSystemUiClickable(keywords: List<String>): AccessibilityNodeInfo? {
        val candidateRoots = buildList {
            rootInActiveWindow?.let { add(it) }
            try {
                windows?.forEach { w -> w.root?.let { add(it) } }
            } catch (_: Exception) {
            }
        }.filter { root ->
            val pkg = root.packageName?.toString().orEmpty()
            pkg == "com.android.systemui" || pkg == "com.android.settings"
        }

        for (root in candidateRoots) {
            val match = dfsFindClickable(root, keywords)
            if (match != null) return match
        }
        return null
    }

    private fun findMatchingSubPanelSwitch(keywords: List<String>): AccessibilityNodeInfo? {
        val candidateRoots = buildList {
            rootInActiveWindow?.let { add(it) }
            try {
                windows?.forEach { w -> w.root?.let { add(it) } }
            } catch (_: Exception) {
            }
        }.filter { root ->
            val pkg = root.packageName?.toString().orEmpty()
            pkg == "com.android.systemui" || pkg == "com.android.settings"
        }

        for (root in candidateRoots) {
            val row = dfsFindNodeWithText(root, keywords) ?: continue
            // Search inside row or its parent container for a checkable switch first
            val switchInside = dfsFindCheckable(row) ?: row.parent?.let { dfsFindCheckable(it) }
            if (switchInside != null && switchInside.isClickable) return switchInside
            val clickableRow = climbToClickable(row)
            if (clickableRow != null) return clickableRow
        }
        return null
    }

    private fun dfsFindClickable(
        node: AccessibilityNodeInfo?,
        keywords: List<String>
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        val text = node.text?.toString().orEmpty().lowercase(Locale.US)
        val desc = node.contentDescription?.toString().orEmpty().lowercase(Locale.US)
        if (keywords.any { kw -> text.contains(kw.lowercase(Locale.US)) || desc.contains(kw.lowercase(Locale.US)) }) {
            val clickable = climbToClickable(node)
            if (clickable != null) return clickable
        }
        for (i in 0 until node.childCount) {
            val found = dfsFindClickable(node.getChild(i), keywords)
            if (found != null) return found
        }
        return null
    }

    private fun dfsFindNodeWithText(
        node: AccessibilityNodeInfo?,
        keywords: List<String>
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        val text = node.text?.toString().orEmpty().lowercase(Locale.US)
        val desc = node.contentDescription?.toString().orEmpty().lowercase(Locale.US)
        if (keywords.any { kw -> text.contains(kw.lowercase(Locale.US)) || desc.contains(kw.lowercase(Locale.US)) }) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = dfsFindNodeWithText(node.getChild(i), keywords)
            if (found != null) return found
        }
        return null
    }

    private fun dfsFindCheckable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isCheckable && node.isClickable) return node
        for (i in 0 until node.childCount) {
            val found = dfsFindCheckable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun climbToClickable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < 4) {
            if (cur.isClickable && cur.isEnabled) return cur
            cur = cur.parent
            hops++
        }
        return null
    }

    data class QuickSettingToggleOutcome(
        val clicked: Boolean,
        val alreadyInDesiredState: Boolean = false,
        val verifiedState: Boolean? = null,
        val message: String? = null
    )

    companion object {
        @Volatile
        private var serviceRef: WeakReference<SparkDeviceControlAccessibilityService>? = null

        fun activeService(): SparkDeviceControlAccessibilityService? = serviceRef?.get()

        fun isServiceEnabled(context: Context): Boolean {
            if (activeService() != null) return true
            return try {
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ).orEmpty()
                val pkg = context.packageName
                val full = "$pkg/${SparkDeviceControlAccessibilityService::class.java.name}"
                val short = "$pkg/.device.SparkDeviceControlAccessibilityService"
                enabledServices.split(':').any { entry ->
                    entry.equals(full, ignoreCase = true) || entry.equals(short, ignoreCase = true)
                }
            } catch (_: Exception) {
                false
            }
        }

        fun performScreenshot(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return activeService()?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) == true
        }

        fun performLockScreen(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return activeService()?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true
        }
    }
}
