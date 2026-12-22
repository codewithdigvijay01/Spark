package com.example.util.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig

/**
 * Remote Config parameter keys and configurable constants for the
 * Firebase Remote App Update Detection & Release Announcement System.
 */
object AppUpdateConfig {
    private const val TAG = "AppUpdateConfig"

    // =========================================================================
    // USER-CONFIGURABLE PLAY STORE & PACKAGE IDENTIFIERS
    // Change PLAY_STORE_PACKAGE_ID if your published Play Store applicationId
    // differs from BuildConfig.APPLICATION_ID.
    // =========================================================================
    val DEFAULT_PACKAGE_ID: String = BuildConfig.APPLICATION_ID

    fun buildPlayStoreMarketUri(packageName: String = DEFAULT_PACKAGE_ID): String =
        "market://details?id=$packageName"

    fun buildPlayStoreWebUrl(packageName: String = DEFAULT_PACKAGE_ID): String =
        "https://play.google.com/store/apps/details?id=$packageName"

    // =========================================================================
    // FIREBASE REMOTE CONFIG PARAMETER KEYS (App Update Detection)
    // =========================================================================
    const val KEY_LATEST_VERSION_CODE = "latest_version_code"
    const val KEY_MINIMUM_SUPPORTED_VERSION_CODE = "minimum_supported_version_code"
    const val KEY_UPDATE_AVAILABLE = "update_available"
    const val KEY_UPDATE_TITLE = "update_title"
    const val KEY_UPDATE_MESSAGE = "update_message"
    const val KEY_UPDATE_BUTTON_TEXT = "update_button_text"
    const val KEY_UPDATE_URL = "update_url"
    const val KEY_RELEASE_NOTES = "release_notes"
    const val KEY_FORCE_UPDATE = "force_update"

    // =========================================================================
    // FIREBASE REMOTE CONFIG PARAMETER KEYS (Feature Release Announcements)
    // =========================================================================
    const val KEY_ANNOUNCEMENT_ENABLED = "announcement_enabled"
    const val KEY_ANNOUNCEMENT_ID = "announcement_id"
    const val KEY_ANNOUNCEMENT_TITLE = "announcement_title"
    const val KEY_ANNOUNCEMENT_MESSAGE = "announcement_message"
    const val KEY_ANNOUNCEMENT_RELEASE_NOTES = "announcement_release_notes"
    const val KEY_ANNOUNCEMENT_TARGET_VERSION_CODE = "announcement_target_version_code"
    const val KEY_ANNOUNCEMENT_SHOW_ONCE = "announcement_show_once"
    const val KEY_ANNOUNCEMENT_BUTTON_TEXT = "announcement_button_text"
    const val KEY_ANNOUNCEMENT_DESTINATION_URL = "announcement_destination_url"

    // =========================================================================
    // FIREBASE REMOTE CONFIG PARAMETER KEYS (Short App Open & 5-Min Ads)
    // =========================================================================
    const val KEY_ADS_ENABLED = "ads_enabled"
    const val KEY_AD_SHOW_ON_OPEN = "ad_show_on_open"
    const val KEY_AD_INTERVAL_MINUTES = "ad_interval_minutes"
    const val KEY_AD_SKIP_SECONDS = "ad_skip_seconds"
    const val KEY_AD_TITLE = "ad_title"
    const val KEY_AD_MESSAGE = "ad_message"
    const val KEY_AD_BUTTON_TEXT = "ad_button_text"
    const val KEY_AD_CLICK_URL = "ad_click_url"

    // =========================================================================
    // SAFE DEFAULT VALUES
    // =========================================================================
    const val DEFAULT_UPDATE_TITLE = "Update Available"
    const val DEFAULT_MANDATORY_UPDATE_TITLE = "Update Required"
    const val DEFAULT_UPDATE_MESSAGE =
        "A new version of Spark AI is ready to install."
    const val DEFAULT_MANDATORY_UPDATE_MESSAGE =
        "Please update Spark AI to the latest version to continue."
    const val DEFAULT_UPDATE_BUTTON_TEXT = "Update Now"
    const val DEFAULT_RELEASE_NOTES =
        "• Faster AI responses & smoother performance\n• Bug fixes and stability improvements"

    const val DEFAULT_ANNOUNCEMENT_TITLE = "What's New in Spark AI"
    const val DEFAULT_ANNOUNCEMENT_MESSAGE =
        "Explore the latest capabilities and refinements included in this release."
    const val DEFAULT_ANNOUNCEMENT_BUTTON_TEXT = "Got It"

    fun buildDefaultConfigMap(installedVersionCode: Long): Map<String, Any> = mapOf(
        KEY_LATEST_VERSION_CODE to installedVersionCode,
        KEY_MINIMUM_SUPPORTED_VERSION_CODE to 1L,
        KEY_UPDATE_AVAILABLE to false,
        KEY_UPDATE_TITLE to DEFAULT_UPDATE_TITLE,
        KEY_UPDATE_MESSAGE to DEFAULT_UPDATE_MESSAGE,
        KEY_UPDATE_BUTTON_TEXT to DEFAULT_UPDATE_BUTTON_TEXT,
        KEY_UPDATE_URL to buildPlayStoreWebUrl(),
        KEY_RELEASE_NOTES to DEFAULT_RELEASE_NOTES,
        KEY_FORCE_UPDATE to false,
        KEY_ANNOUNCEMENT_ENABLED to false,
        KEY_ANNOUNCEMENT_ID to "spark_release_v$installedVersionCode",
        KEY_ANNOUNCEMENT_TITLE to DEFAULT_ANNOUNCEMENT_TITLE,
        KEY_ANNOUNCEMENT_MESSAGE to DEFAULT_ANNOUNCEMENT_MESSAGE,
        KEY_ANNOUNCEMENT_RELEASE_NOTES to "",
        KEY_ANNOUNCEMENT_TARGET_VERSION_CODE to installedVersionCode,
        KEY_ANNOUNCEMENT_SHOW_ONCE to true,
        KEY_ANNOUNCEMENT_BUTTON_TEXT to DEFAULT_ANNOUNCEMENT_BUTTON_TEXT,
        KEY_ANNOUNCEMENT_DESTINATION_URL to "",
        KEY_ADS_ENABLED to true,
        KEY_AD_SHOW_ON_OPEN to true,
        KEY_AD_INTERVAL_MINUTES to 5L,
        KEY_AD_SKIP_SECONDS to 3L,
        KEY_AD_TITLE to "",
        KEY_AD_MESSAGE to "",
        KEY_AD_BUTTON_TEXT to "Learn More",
        KEY_AD_CLICK_URL to ""
    )

    /**
     * Reads the currently installed Android versionCode using PackageInfoCompat,
     * falling back safely to BuildConfig.VERSION_CODE.
     */
    fun getInstalledVersionCode(context: Context): Long {
        return try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            PackageInfoCompat.getLongVersionCode(packageInfo)
        } catch (e: Exception) {
            Log.w(TAG, "Fallback to BuildConfig.VERSION_CODE", e)
            BuildConfig.VERSION_CODE.toLong()
        }
    }

    fun getInstalledVersionName(context: Context): String {
        return try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            packageInfo.versionName ?: BuildConfig.VERSION_NAME
        } catch (_: Exception) {
            BuildConfig.VERSION_NAME
        }
    }

    /**
     * Strictly validates an update or announcement URL.
     * Only allows:
     * 1) `https://` URLs with a non-blank host
     * 2) `market://details?id=...` Play Store URIs
     * 3) Internal `spark://` deep links (for feature announcements)
     * Rejects `http://`, `javascript:`, `file://`, `content://`, or malformed links.
     */
    fun isValidUpdateUrl(rawUrl: String?, allowInternalDeepLink: Boolean = false): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty() || !trimmed.contains("://")) return false
        return try {
            val scheme = trimmed.substringBefore("://").lowercase()
            when (scheme) {
                "https" -> {
                    val afterScheme = trimmed.removePrefix("https://")
                    val host = afterScheme.substringBefore("/").substringBefore("?").lowercase()
                    host.isNotBlank() && host.contains(".") && !trimmed.contains(" ")
                }
                "market" -> {
                    trimmed.startsWith("market://details?") && trimmed.contains("id=")
                }
                "spark" -> {
                    allowInternalDeepLink && trimmed.removePrefix("spark://").isNotBlank()
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Resolves the safe update URL to use, falling back to the official Google Play Store URL
     * for this app's package name if the remote URL is empty or invalid.
     */
    fun resolveSafeUpdateUrl(remoteUrl: String?, packageName: String = DEFAULT_PACKAGE_ID): String {
        val trimmed = remoteUrl?.trim().orEmpty()
        return if (isValidUpdateUrl(trimmed, allowInternalDeepLink = false)) {
            trimmed
        } else {
            buildPlayStoreWebUrl(packageName)
        }
    }

    /**
     * Evaluates the Remote Config payload against the installed versionCode.
     *
     * Rules:
     * 1. Never show an update popup if the user already has the latest version
     *    (`installedVersionCode >= latestVersionCode` AND `installedVersionCode >= minimumSupportedVersionCode`).
     * 2. If `installedVersionCode < minimumSupportedVersionCode`:
     *    -> Mandatory (force) update required immediately.
     * 3. Else if `installedVersionCode < latestVersionCode && updateAvailable`:
     *    -> Mandatory update if `forceUpdate == true`, otherwise Optional update.
     * 4. Otherwise -> UpToDate.
     */
    fun evaluateUpdateDecision(
        installedVersionCode: Long,
        payload: RemoteUpdatePayload,
        packageName: String = DEFAULT_PACKAGE_ID
    ): UpdateDecision {
        val belowMinSupported = installedVersionCode < payload.minimumSupportedVersionCode
        val behindLatest = installedVersionCode < payload.latestVersionCode && payload.updateAvailable

        if (!belowMinSupported && !behindLatest) {
            return UpdateDecision.UpToDate
        }

        val isMandatory = belowMinSupported || payload.forceUpdate
        val targetVersionCode = maxOf(payload.latestVersionCode, payload.minimumSupportedVersionCode)

        val resolvedTitle = payload.updateTitle.trim().ifEmpty {
            if (isMandatory) DEFAULT_MANDATORY_UPDATE_TITLE else DEFAULT_UPDATE_TITLE
        }
        val resolvedMessage = payload.updateMessage.trim().ifEmpty {
            if (isMandatory) DEFAULT_MANDATORY_UPDATE_MESSAGE else DEFAULT_UPDATE_MESSAGE
        }
        val resolvedButtonText = payload.updateButtonText.trim().ifEmpty {
            DEFAULT_UPDATE_BUTTON_TEXT
        }
        val resolvedReleaseNotes = payload.releaseNotes.trim()
        val resolvedUrl = resolveSafeUpdateUrl(payload.updateUrl, packageName)

        val uiModel = AppUpdateUiModel(
            installedVersionCode = installedVersionCode,
            targetVersionCode = targetVersionCode,
            title = resolvedTitle,
            message = resolvedMessage,
            releaseNotes = resolvedReleaseNotes,
            buttonText = resolvedButtonText,
            updateUrl = resolvedUrl,
            isMandatory = isMandatory
        )

        return if (isMandatory) {
            UpdateDecision.MandatoryUpdate(uiModel)
        } else {
            UpdateDecision.OptionalUpdate(uiModel)
        }
    }

    /**
     * Evaluates whether a Remote Feature Release Announcement should be displayed.
     */
    fun evaluateAnnouncement(
        installedVersionCode: Long,
        payload: RemoteAnnouncementPayload,
        alreadyDismissedOrSeen: Boolean
    ): FeatureAnnouncementUiModel? {
        if (!payload.enabled) return null
        if (alreadyDismissedOrSeen) return null

        // If targetVersionCode > 0, only show when the user is on that version (or newer)
        if (payload.targetVersionCode > 0L && installedVersionCode < payload.targetVersionCode) {
            return null
        }

        val title = payload.title.trim().ifEmpty { DEFAULT_ANNOUNCEMENT_TITLE }
        val message = payload.message.trim().ifEmpty { DEFAULT_ANNOUNCEMENT_MESSAGE }
        val buttonText = payload.buttonText.trim().ifEmpty { DEFAULT_ANNOUNCEMENT_BUTTON_TEXT }
        val safeDestination = payload.destinationUrl.trim().takeIf {
            isValidUpdateUrl(it, allowInternalDeepLink = true)
        }

        val uniqueKey = buildAnnouncementStorageKey(payload)

        return FeatureAnnouncementUiModel(
            storageKey = uniqueKey,
            title = title,
            message = message,
            releaseNotes = payload.releaseNotes.trim(),
            targetVersionCode = payload.targetVersionCode.takeIf { it > 0L } ?: installedVersionCode,
            buttonText = buttonText,
            destinationUrl = safeDestination,
            showOnce = payload.showOnce
        )
    }

    fun buildAnnouncementStorageKey(payload: RemoteAnnouncementPayload): String {
        val baseId = payload.id.trim().ifEmpty { "announcement" }
        return "${baseId}_v${payload.targetVersionCode}_${payload.title.trim().hashCode()}"
    }

    /**
     * Opens the update destination safely:
     * - If the URL points to Google Play (or uses the default package ID), prefers opening the
     *   native Google Play Store app (`market://details?id=...` via `com.android.vending`) first,
     *   then falls back to the HTTPS Play Store page or custom validated HTTPS URL in the browser.
     */
    fun openUpdateDestination(context: Context, rawUpdateUrl: String?) {
        val packageName = context.packageName.ifBlank { DEFAULT_PACKAGE_ID }
        val safeUrl = resolveSafeUpdateUrl(rawUpdateUrl, packageName)
        val uri = Uri.parse(safeUrl)
        val isPlayStoreUrl = uri.scheme == "market" ||
            (uri.host?.contains("play.google.com", ignoreCase = true) == true &&
                uri.path?.contains("/store/apps/details") == true)

        val targetPackageId = if (isPlayStoreUrl) {
            uri.getQueryParameter("id")?.takeIf { it.isNotBlank() } ?: packageName
        } else {
            null
        }

        if (targetPackageId != null) {
            // 1. Try opening directly in the official Google Play Store app
            val marketUri = Uri.parse(buildPlayStoreMarketUri(targetPackageId))
            val playStoreIntent = Intent(Intent.ACTION_VIEW, marketUri).apply {
                setPackage("com.android.vending")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(playStoreIntent)
                return
            } catch (_: ActivityNotFoundException) {
                // Play Store app not installed; try generic market:// handler next
            } catch (e: Exception) {
                Log.w(TAG, "Direct Play Store launch failed, falling back", e)
            }

            // 2. Try generic market:// intent (any app store handler)
            try {
                val genericMarketIntent = Intent(Intent.ACTION_VIEW, marketUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(genericMarketIntent)
                return
            } catch (_: ActivityNotFoundException) {
                // Fall back to HTTPS Play Store web page
            } catch (_: Exception) {
                // Fall back to HTTPS Play Store web page
            }

            // 3. Fallback to official HTTPS Play Store URL in browser
            val webPlayStoreUri = Uri.parse(buildPlayStoreWebUrl(targetPackageId))
            launchBrowserIntent(context, webPlayStoreUri)
            return
        }

        // Custom validated HTTPS update URL
        launchBrowserIntent(context, uri)
    }

    fun openAnnouncementDestination(activity: Activity, destinationUrl: String?) {
        val safeUrl = destinationUrl?.trim().orEmpty()
        if (!isValidUpdateUrl(safeUrl, allowInternalDeepLink = true)) return

        val uri = Uri.parse(safeUrl)
        if (uri.scheme.equals("spark", ignoreCase = true)) {
            val deepLinkIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(activity.packageName)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            try {
                activity.startActivity(deepLinkIntent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to open internal deep link: $safeUrl", e)
            }
        } else {
            openUpdateDestination(activity, safeUrl)
        }
    }

    private fun launchBrowserIntent(context: Context, uri: Uri) {
        try {
            val webIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to open browser intent for URI: $uri", e)
        }
    }
}

/**
 * Raw update parameters fetched from Firebase Remote Config.
 */
data class RemoteUpdatePayload(
    val latestVersionCode: Long,
    val minimumSupportedVersionCode: Long,
    val updateAvailable: Boolean,
    val updateTitle: String,
    val updateMessage: String,
    val updateButtonText: String,
    val updateUrl: String,
    val releaseNotes: String,
    val forceUpdate: Boolean
)

/**
 * Raw feature release announcement parameters fetched from Firebase Remote Config.
 */
data class RemoteAnnouncementPayload(
    val enabled: Boolean,
    val id: String,
    val title: String,
    val message: String,
    val releaseNotes: String,
    val targetVersionCode: Long,
    val showOnce: Boolean,
    val buttonText: String,
    val destinationUrl: String
)

/**
 * UI model rendered by the iOS-inspired AppUpdateDialog.
 */
data class AppUpdateUiModel(
    val installedVersionCode: Long,
    val targetVersionCode: Long,
    val title: String,
    val message: String,
    val releaseNotes: String,
    val buttonText: String,
    val updateUrl: String,
    val isMandatory: Boolean
)

/**
 * UI model rendered for a Remote Feature Release Announcement.
 */
data class FeatureAnnouncementUiModel(
    val storageKey: String,
    val title: String,
    val message: String,
    val releaseNotes: String,
    val targetVersionCode: Long,
    val buttonText: String,
    val destinationUrl: String?,
    val showOnce: Boolean
)

/**
 * Evaluated update state.
 */
sealed interface UpdateDecision {
    data object UpToDate : UpdateDecision
    data class OptionalUpdate(val model: AppUpdateUiModel) : UpdateDecision
    data class MandatoryUpdate(val model: AppUpdateUiModel) : UpdateDecision
}

/**
 * UI model for the Short App Open Ad & 5-Minute Periodic Ad.
 */
data class ShortAdUiModel(
    val id: String,
    val badgeText: String,
    val title: String,
    val descriptionBullets: String,
    val buttonText: String,
    val clickUrl: String?,
    val skipSeconds: Int = 3
)

object ShortAdPresets {
    private val defaultAds = listOf(
        ShortAdUiModel(
            id = "spark_pro_turbo",
            badgeText = "APP OPEN AD • SPONSORED",
            title = "Spark AI Turbo",
            descriptionBullets = "• 3x faster AI chat & image creation\n• Live web preview in Spark Builder\n• Instant voice assistant anywhere",
            buttonText = "Try Now",
            clickUrl = null,
            skipSeconds = 3
        ),
        ShortAdUiModel(
            id = "spark_builder_cloud",
            badgeText = "SPONSORED • APP AD",
            title = "Spark Builder Studio",
            descriptionBullets = "• Build full web & app UIs in seconds\n• Ready-to-use E-commerce & AI templates\n• Export clean TypeScript & CSS code",
            buttonText = "Explore",
            clickUrl = "spark://explore",
            skipSeconds = 3
        ),
        ShortAdUiModel(
            id = "spark_quick_ask",
            badgeText = "FEATURED • SHORT AD",
            title = "Ask Spark Anywhere",
            descriptionBullets = "• Select any text to summarize or translate\n• Instant screenshot AI assistant\n• One-tap floating glass sheet",
            buttonText = "Got It",
            clickUrl = null,
            skipSeconds = 3
        )
    )

    fun buildAdModel(
        index: Int,
        isAppOpenAd: Boolean,
        remoteTitle: String,
        remoteMessage: String,
        remoteButtonText: String,
        remoteClickUrl: String,
        skipSeconds: Int
    ): ShortAdUiModel {
        val safeSkip = skipSeconds.coerceIn(1, 5)
        if (remoteTitle.isNotBlank() || remoteMessage.isNotBlank()) {
            return ShortAdUiModel(
                id = "remote_ad_$index",
                badgeText = if (isAppOpenAd) "APP OPEN AD" else "SHORT AD",
                title = remoteTitle.trim().ifEmpty { "Featured App" },
                descriptionBullets = remoteMessage.trim().ifEmpty {
                    "• Fast & smart AI assistant\n• Built for speed and productivity"
                },
                buttonText = remoteButtonText.trim().ifEmpty { "Open" },
                clickUrl = remoteClickUrl.trim().takeIf { it.isNotEmpty() },
                skipSeconds = safeSkip
            )
        }
        val preset = defaultAds[index.mod(defaultAds.size)]
        return preset.copy(
            badgeText = if (isAppOpenAd) "APP OPEN AD" else "SHORT AD",
            skipSeconds = safeSkip
        )
    }
}

