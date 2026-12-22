package com.example.util.update

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Coordinates Firebase Remote Config app update detection, Remote Feature Release
 * Announcements, and Google Play In-App Updates API.
 */
object SparkAppUpdateController {
    private const val TAG = "SparkAppUpdate"
    private const val PREFS_NAME = "spark_remote_update_prefs"
    private const val KEY_DISMISSED_OPTIONAL_VERSION = "dismissed_optional_version"
    private const val KEY_ANNOUNCEMENT_SEEN_PREFIX = "announcement_seen_"
    private const val KEY_ANNOUNCEMENT_DISMISSED_PREFIX = "announcement_dismissed_"
    private const val IN_APP_UPDATE_REQUEST_CODE = 9402

    // Use default FirebaseApp provisioned via google-services.json (no hardcoded API keys in client code)
    private const val REMOTE_CONFIG_APP_NAME = "spark-remote-config"

    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _activeUpdateDialog = MutableStateFlow<AppUpdateUiModel?>(null)
    val activeUpdateDialog: StateFlow<AppUpdateUiModel?> = _activeUpdateDialog.asStateFlow()

    private val _activeAnnouncementDialog = MutableStateFlow<FeatureAnnouncementUiModel?>(null)
    val activeAnnouncementDialog: StateFlow<FeatureAnnouncementUiModel?> = _activeAnnouncementDialog.asStateFlow()

    private val _activeShortAdDialog = MutableStateFlow<ShortAdUiModel?>(null)
    val activeShortAdDialog: StateFlow<ShortAdUiModel?> = _activeShortAdDialog.asStateFlow()

    private val _adIntervalMillis = MutableStateFlow(5L * 60L * 1000L) // Default: 5 minutes
    val adIntervalMillis: StateFlow<Long> = _adIntervalMillis.asStateFlow()

    // Tracks whether an optional update popup has already been presented during this app process session
    @Volatile
    private var hasShownOptionalUpdateThisSession: Boolean = false

    @Volatile
    private var hasShownAppOpenAdThisSession: Boolean = false

    @Volatile
    private var adRotationIndex: Int = 0

    @Volatile
    private var cachedAdsEnabled: Boolean = true

    @Volatile
    private var cachedAdShowOnOpen: Boolean = true

    @Volatile
    private var cachedAdSkipSeconds: Int = 3

    @Volatile
    private var cachedAdTitle: String = ""

    @Volatile
    private var cachedAdMessage: String = ""

    @Volatile
    private var cachedAdButtonText: String = "Learn More"

    @Volatile
    private var cachedAdClickUrl: String = ""

    @Volatile
    private var hasCheckedRemoteConfigThisSession: Boolean = false

    @Volatile
    private var isConfigListenerRegistered: Boolean = false

    @Volatile
    private var cachedPlayUpdateInfo: AppUpdateInfo? = null

    private fun getPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Resolves the FirebaseRemoteConfig instance from the provisioned default FirebaseApp
     * without embedding hardcoded API keys in client source code.
     */
    private fun getOrCreateRemoteConfig(appContext: Context): FirebaseRemoteConfig {
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }

        val defaultApp = try {
            FirebaseApp.getInstance()
        } catch (_: Exception) {
            null
        }

        return if (defaultApp != null) {
            FirebaseRemoteConfig.getInstance(defaultApp)
        } else {
            Firebase.remoteConfig
        }
    }

    /**
     * Triggers an asynchronous Remote Config + Play Store update check.
     * Safe to call on app launch and on Activity resume:
     * - Never blocks the UI thread.
     * - Never crashes if offline or Firebase is unavailable.
     * - Mandatory updates are re-asserted on resume until the user updates.
     * - Optional updates are shown at most once per app session.
     */
    fun checkForUpdates(context: Context, forceNetworkFetch: Boolean = false) {
        val appContext = context.applicationContext
        controllerScope.launch {
            withContext(Dispatchers.IO) {
                // 1. Query Google Play In-App Update availability in parallel (best-effort)
                refreshPlayStoreInAppUpdateInfo(appContext)

                // 2. Fetch & evaluate Firebase Remote Config
                fetchAndEvaluateRemoteConfig(appContext, forceNetworkFetch)
            }
        }
    }

    private fun refreshPlayStoreInAppUpdateInfo(appContext: Context) {
        try {
            val playUpdateManager = AppUpdateManagerFactory.create(appContext)
            playUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    cachedPlayUpdateInfo = info
                    Log.d(
                        TAG,
                        "Play Store updateAvailability=${info.updateAvailability()}, " +
                            "availableVersionCode=${info.availableVersionCode()}"
                    )
                }
                .addOnFailureListener { e ->
                    // Normal when running debug builds or sideloaded APKs not installed from Play Store
                    Log.d(TAG, "Play In-App Update info unavailable (fallback to Remote Config): ${e.message}")
                }
        } catch (e: Exception) {
            Log.d(TAG, "Play In-App Update check skipped: ${e.message}")
        }
    }

    private suspend fun fetchAndEvaluateRemoteConfig(
        appContext: Context,
        forceNetworkFetch: Boolean
    ) {
        val installedVersionCode = AppUpdateConfig.getInstalledVersionCode(appContext)
        try {
            val remoteConfig = getOrCreateRemoteConfig(appContext)
            val fetchIntervalSeconds = if (BuildConfig.DEBUG || forceNetworkFetch) 0L else 900L

            val settings = remoteConfigSettings {
                minimumFetchIntervalInSeconds = fetchIntervalSeconds
                fetchTimeoutInSeconds = 15L
            }
            remoteConfig.setConfigSettingsAsync(settings).await()

            // Load both XML defaults and programmatic defaults so no key is ever missing
            try {
                remoteConfig.setDefaultsAsync(R.xml.remote_config_defaults).await()
            } catch (_: Exception) {
                remoteConfig.setDefaultsAsync(AppUpdateConfig.buildDefaultConfigMap(installedVersionCode)).await()
            }

            registerRealTimeConfigListener(appContext, remoteConfig)

            if (!hasCheckedRemoteConfigThisSession || forceNetworkFetch) {
                try {
                    val activated = remoteConfig.fetchAndActivate().await()
                    hasCheckedRemoteConfigThisSession = true
                    Log.d(TAG, "Firebase Remote Config fetched & activated (changed=$activated)")
                } catch (fetchError: Exception) {
                    // Offline or network timeout: gracefully evaluate using cached/default values
                    Log.w(TAG, "Remote Config fetch failed; using cached/default values: ${fetchError.message}")
                }
            }

            evaluateCurrentRemoteConfig(appContext, remoteConfig, installedVersionCode)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to evaluate Firebase Remote Config: ${e.message}")
            // Even if Firebase Remote Config had an exception, still allow first-open ad if enabled
            maybeShowFirstOpenAd()
        }
    }

    private fun registerRealTimeConfigListener(
        appContext: Context,
        remoteConfig: FirebaseRemoteConfig
    ) {
        if (isConfigListenerRegistered) return
        isConfigListenerRegistered = true
        try {
            remoteConfig.addOnConfigUpdateListener(object : ConfigUpdateListener {
                override fun onUpdate(configUpdate: ConfigUpdate) {
                    Log.d(TAG, "Real-time Remote Config update received: ${configUpdate.updatedKeys}")
                    remoteConfig.activate().addOnCompleteListener {
                        controllerScope.launch(Dispatchers.IO) {
                            val installedVersion = AppUpdateConfig.getInstalledVersionCode(appContext)
                            evaluateCurrentRemoteConfig(appContext, remoteConfig, installedVersion)
                        }
                    }
                }

                override fun onError(error: FirebaseRemoteConfigException) {
                    Log.w(TAG, "Real-time Remote Config listener error: ${error.message}")
                }
            })
        } catch (e: Exception) {
            Log.d(TAG, "Real-time config listener registration skipped: ${e.message}")
        }
    }

    private fun evaluateCurrentRemoteConfig(
        appContext: Context,
        remoteConfig: FirebaseRemoteConfig,
        installedVersionCode: Long
    ) {
        // Cache Ad settings from Remote Config
        cachedAdsEnabled = if (remoteConfig.getValue(AppUpdateConfig.KEY_ADS_ENABLED).source == FirebaseRemoteConfig.VALUE_SOURCE_STATIC) {
            true
        } else {
            remoteConfig.getBoolean(AppUpdateConfig.KEY_ADS_ENABLED)
        }
        cachedAdShowOnOpen = if (remoteConfig.getValue(AppUpdateConfig.KEY_AD_SHOW_ON_OPEN).source == FirebaseRemoteConfig.VALUE_SOURCE_STATIC) {
            true
        } else {
            remoteConfig.getBoolean(AppUpdateConfig.KEY_AD_SHOW_ON_OPEN)
        }
        val intervalMinutes = remoteConfig.getLong(AppUpdateConfig.KEY_AD_INTERVAL_MINUTES).let {
            if (it <= 0L) 5L else it
        }
        _adIntervalMillis.value = intervalMinutes * 60_000L
        cachedAdSkipSeconds = remoteConfig.getLong(AppUpdateConfig.KEY_AD_SKIP_SECONDS).toInt().let {
            if (it <= 0) 3 else it.coerceIn(1, 5)
        }
        cachedAdTitle = remoteConfig.getString(AppUpdateConfig.KEY_AD_TITLE)
        cachedAdMessage = remoteConfig.getString(AppUpdateConfig.KEY_AD_MESSAGE)
        cachedAdButtonText = remoteConfig.getString(AppUpdateConfig.KEY_AD_BUTTON_TEXT).ifBlank { "Learn More" }
        cachedAdClickUrl = remoteConfig.getString(AppUpdateConfig.KEY_AD_CLICK_URL)

        val rawUpdateUrl = remoteConfig.getString(AppUpdateConfig.KEY_UPDATE_URL).ifBlank {
            remoteConfig.getString("play_store_url")
        }
        val updatePayload = RemoteUpdatePayload(
            latestVersionCode = remoteConfig.getLong(AppUpdateConfig.KEY_LATEST_VERSION_CODE)
                .coerceAtLeast(1L),
            minimumSupportedVersionCode = remoteConfig.getLong(AppUpdateConfig.KEY_MINIMUM_SUPPORTED_VERSION_CODE)
                .coerceAtLeast(1L),
            updateAvailable = remoteConfig.getBoolean(AppUpdateConfig.KEY_UPDATE_AVAILABLE),
            updateTitle = remoteConfig.getString(AppUpdateConfig.KEY_UPDATE_TITLE),
            updateMessage = remoteConfig.getString(AppUpdateConfig.KEY_UPDATE_MESSAGE),
            updateButtonText = remoteConfig.getString(AppUpdateConfig.KEY_UPDATE_BUTTON_TEXT),
            updateUrl = rawUpdateUrl,
            releaseNotes = remoteConfig.getString(AppUpdateConfig.KEY_RELEASE_NOTES),
            forceUpdate = remoteConfig.getBoolean(AppUpdateConfig.KEY_FORCE_UPDATE)
        )

        val decision = AppUpdateConfig.evaluateUpdateDecision(
            installedVersionCode = installedVersionCode,
            payload = updatePayload,
            packageName = appContext.packageName
        )

        when (decision) {
            is UpdateDecision.MandatoryUpdate -> {
                // Mandatory updates always take priority and cannot be dismissed
                _activeAnnouncementDialog.value = null
                _activeShortAdDialog.value = null
                _activeUpdateDialog.value = decision.model
                return
            }

            is UpdateDecision.OptionalUpdate -> {
                if (!hasShownOptionalUpdateThisSession) {
                    hasShownOptionalUpdateThisSession = true
                    _activeAnnouncementDialog.value = null
                    _activeShortAdDialog.value = null
                    _activeUpdateDialog.value = decision.model
                    return
                }
            }

            UpdateDecision.UpToDate -> {
                _activeUpdateDialog.value = null
            }
        }

        // If no update dialog is active, check for a Remote Feature Release Announcement
        if (_activeUpdateDialog.value == null) {
            evaluateAnnouncementConfig(appContext, remoteConfig, installedVersionCode)
        }

        // If neither update nor announcement dialog is active, show the First App Open Ad once
        if (_activeUpdateDialog.value == null && _activeAnnouncementDialog.value == null) {
            maybeShowFirstOpenAd()
        }
    }

    private fun maybeShowFirstOpenAd() {
        if (hasShownAppOpenAdThisSession) return
        if (!cachedAdsEnabled || !cachedAdShowOnOpen) return
        if (_activeUpdateDialog.value != null || _activeAnnouncementDialog.value != null) return

        hasShownAppOpenAdThisSession = true
        val adIndex = adRotationIndex++
        _activeShortAdDialog.value = ShortAdPresets.buildAdModel(
            index = adIndex,
            isAppOpenAd = true,
            remoteTitle = cachedAdTitle,
            remoteMessage = cachedAdMessage,
            remoteButtonText = cachedAdButtonText,
            remoteClickUrl = cachedAdClickUrl,
            skipSeconds = cachedAdSkipSeconds
        )
    }

    /**
     * Triggered every 5 minutes (or configured `ad_interval_minutes`) while the app is open.
     */
    fun triggerPeriodicShortAd() {
        if (!cachedAdsEnabled) return
        if (_activeUpdateDialog.value != null ||
            _activeAnnouncementDialog.value != null ||
            _activeShortAdDialog.value != null
        ) {
            return
        }

        val adIndex = adRotationIndex++
        _activeShortAdDialog.value = ShortAdPresets.buildAdModel(
            index = adIndex,
            isAppOpenAd = false,
            remoteTitle = cachedAdTitle,
            remoteMessage = cachedAdMessage,
            remoteButtonText = cachedAdButtonText,
            remoteClickUrl = cachedAdClickUrl,
            skipSeconds = cachedAdSkipSeconds
        )
    }

    fun dismissShortAd() {
        _activeShortAdDialog.value = null
    }

    fun onShortAdPrimaryClicked(activity: Activity, model: ShortAdUiModel) {
        _activeShortAdDialog.value = null
        if (!model.clickUrl.isNullOrBlank()) {
            AppUpdateConfig.openAnnouncementDestination(activity, model.clickUrl)
        }
    }

    private fun evaluateAnnouncementConfig(
        appContext: Context,
        remoteConfig: FirebaseRemoteConfig,
        installedVersionCode: Long
    ) {
        val isAnnouncementEnabled = remoteConfig.getBoolean(AppUpdateConfig.KEY_ANNOUNCEMENT_ENABLED) ||
            remoteConfig.getBoolean("show_announcement")
        val announcementPayload = RemoteAnnouncementPayload(
            enabled = isAnnouncementEnabled,
            id = remoteConfig.getString(AppUpdateConfig.KEY_ANNOUNCEMENT_ID),
            title = remoteConfig.getString(AppUpdateConfig.KEY_ANNOUNCEMENT_TITLE),
            message = remoteConfig.getString(AppUpdateConfig.KEY_ANNOUNCEMENT_MESSAGE),
            releaseNotes = remoteConfig.getString(AppUpdateConfig.KEY_ANNOUNCEMENT_RELEASE_NOTES),
            targetVersionCode = remoteConfig.getLong(AppUpdateConfig.KEY_ANNOUNCEMENT_TARGET_VERSION_CODE),
            showOnce = remoteConfig.getBoolean(AppUpdateConfig.KEY_ANNOUNCEMENT_SHOW_ONCE),
            buttonText = remoteConfig.getString(AppUpdateConfig.KEY_ANNOUNCEMENT_BUTTON_TEXT),
            destinationUrl = remoteConfig.getString(AppUpdateConfig.KEY_ANNOUNCEMENT_DESTINATION_URL)
        )

        val prefs = getPrefs(appContext)
        val storageKey = AppUpdateConfig.buildAnnouncementStorageKey(announcementPayload)
        val alreadyBlocked = if (announcementPayload.showOnce) {
            prefs.getBoolean("$KEY_ANNOUNCEMENT_SEEN_PREFIX$storageKey", false) ||
                prefs.getBoolean("$KEY_ANNOUNCEMENT_DISMISSED_PREFIX$storageKey", false)
        } else {
            prefs.getBoolean("$KEY_ANNOUNCEMENT_DISMISSED_PREFIX$storageKey", false)
        }

        val announcementModel = AppUpdateConfig.evaluateAnnouncement(
            installedVersionCode = installedVersionCode,
            payload = announcementPayload,
            alreadyDismissedOrSeen = alreadyBlocked
        )

        if (announcementModel != null) {
            if (announcementModel.showOnce) {
                prefs.edit()
                    .putBoolean("$KEY_ANNOUNCEMENT_SEEN_PREFIX${announcementModel.storageKey}", true)
                    .apply()
            }
            _activeAnnouncementDialog.value = announcementModel
        } else {
            _activeAnnouncementDialog.value = null
        }
    }

    /**
     * Called when the user taps "Later" on an optional update popup.
     * Note: Ignored if the active update is mandatory.
     */
    fun dismissOptionalUpdate(context: Context) {
        val current = _activeUpdateDialog.value ?: return
        if (current.isMandatory) return

        hasShownOptionalUpdateThisSession = true
        getPrefs(context)
            .edit()
            .putLong(KEY_DISMISSED_OPTIONAL_VERSION, current.targetVersionCode)
            .apply()
        _activeUpdateDialog.value = null

        if (!hasShownAppOpenAdThisSession) {
            controllerScope.launch {
                kotlinx.coroutines.delay(2_000L)
                maybeShowFirstOpenAd()
            }
        }
    }

    /**
     * Called when the user taps the action button on the Update Popup ("Update Now").
     * Attempts Google Play In-App Update flow first if available from Play Store,
     * and falls back cleanly to opening the Google Play Store app or validated HTTPS update URL.
     */
    fun onUpdateNowClicked(activity: Activity, model: AppUpdateUiModel) {
        val playInfo = cachedPlayUpdateInfo
        val desiredType = if (model.isMandatory) AppUpdateType.IMMEDIATE else AppUpdateType.FLEXIBLE

        val canUsePlayInAppUpdate = playInfo != null &&
            (playInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE ||
                playInfo.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) &&
            playInfo.isUpdateTypeAllowed(desiredType)

        if (canUsePlayInAppUpdate && playInfo != null) {
            try {
                val playUpdateManager = AppUpdateManagerFactory.create(activity)
                val started = playUpdateManager.startUpdateFlowForResult(
                    playInfo,
                    activity,
                    AppUpdateOptions.newBuilder(desiredType).build(),
                    IN_APP_UPDATE_REQUEST_CODE
                )
                if (started) {
                    if (!model.isMandatory) {
                        _activeUpdateDialog.value = null
                    }
                    return
                }
            } catch (e: Exception) {
                Log.w(TAG, "Play In-App Update flow failed; opening Play Store directly", e)
            }
        }

        // Open Play Store or validated HTTPS update link
        AppUpdateConfig.openUpdateDestination(activity, model.updateUrl)
        if (!model.isMandatory) {
            _activeUpdateDialog.value = null
        }
    }

    /**
     * Called when the user dismisses or clicks the primary action on a Feature Release Announcement.
     */
    fun onAnnouncementActionClicked(activity: Activity, model: FeatureAnnouncementUiModel) {
        getPrefs(activity)
            .edit()
            .putBoolean("$KEY_ANNOUNCEMENT_DISMISSED_PREFIX${model.storageKey}", true)
            .putBoolean("$KEY_ANNOUNCEMENT_SEEN_PREFIX${model.storageKey}", true)
            .apply()
        _activeAnnouncementDialog.value = null

        if (!model.destinationUrl.isNullOrBlank()) {
            AppUpdateConfig.openAnnouncementDestination(activity, model.destinationUrl)
        }
    }

    fun dismissAnnouncement(context: Context, model: FeatureAnnouncementUiModel) {
        getPrefs(context)
            .edit()
            .putBoolean("$KEY_ANNOUNCEMENT_DISMISSED_PREFIX${model.storageKey}", true)
            .putBoolean("$KEY_ANNOUNCEMENT_SEEN_PREFIX${model.storageKey}", true)
            .apply()
        _activeAnnouncementDialog.value = null
    }

    /**
     * Resets session state for testing purposes.
     */
    internal fun resetSessionStateForTesting() {
        hasShownOptionalUpdateThisSession = false
        hasShownAppOpenAdThisSession = false
        hasCheckedRemoteConfigThisSession = false
        _activeUpdateDialog.value = null
        _activeAnnouncementDialog.value = null
        _activeShortAdDialog.value = null
    }
}

