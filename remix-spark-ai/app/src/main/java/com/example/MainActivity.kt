package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import com.example.data.security.SparkSecurityLockManager
import com.example.ui.navigation.SparkNavGraph
import com.example.ui.screens.main.DeepLinkAction
import com.example.ui.screens.main.DeepLinkType
import com.example.ui.screens.main.SharedAppViewModel
import com.example.ui.screens.splash.LocalSparkAnimatedVisibilityScope
import com.example.ui.screens.splash.LocalSparkSharedTransitionScope
import com.example.ui.screens.splash.SplashScreen
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkTheme
import com.example.util.AppStartPreferences
import com.example.util.LocalSparkStrings
import com.example.util.ScreenshotDetectionManager
import com.example.util.SparkHaptics
import com.example.util.SparkLocaleManager
import com.example.util.SparkStrings
import com.example.util.UiPrefs
import com.example.util.glassPress

class MainActivity : FragmentActivity() {

    private var screenCaptureCallback: Activity.ScreenCaptureCallback? = null
    private val sharedAppViewModel: SharedAppViewModel by lazy {
        ViewModelProvider(this)[SharedAppViewModel::class.java]
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SparkLocaleManager.wrapContext(newBase))
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.assistant.live.SparkLiveDiag.logMainActivityLifecycle("onCreate", intent)
        com.example.data.security.SparkReliabilityMonitor.initializeOnStartup(this)
        AppStartPreferences.init(this)
        UiPrefs.init(this)
        SparkLocaleManager.init(this)
        SparkSecurityLockManager.ensureLoaded(this)
        com.example.util.LiquidGlassSettings.init(this)
        com.example.data.notifications.NotificationPreferencesRepository.initializeIfNeeded(this)
        com.example.util.configureAppCheck(this, intent)
        handleDeepLinkIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val appLanguage by SparkLocaleManager.languageFlow.collectAsState()
            val uiPrefs by UiPrefs.stateFlow.collectAsState()
            val isAppLocked by SparkSecurityLockManager.isAppLockedNow.collectAsState()
            val privateSessionState by com.example.data.privacy.SparkPrivateSessionManager.state.collectAsState()
            val isDebuggableApp = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

            LaunchedEffect(uiPrefs.hideRecentsPreview, uiPrefs.hidePrivateSessionInRecents, privateSessionState.isActive) {
                val shouldSecure = uiPrefs.hideRecentsPreview ||
                    (privateSessionState.isActive && uiPrefs.hidePrivateSessionInRecents && !isDebuggableApp)
                if (shouldSecure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            CompositionLocalProvider(
                LocalSparkStrings provides SparkStrings.forLanguage(appLanguage)
            ) {
                SparkTheme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = LocalSparkTokens.current.bg
                    ) {
                        val hasDeepLink = intent?.data != null || intent?.hasExtra("extra_quick_ask_prompt") == true
                        var showSplash by rememberSaveable { mutableStateOf(!hasDeepLink) }

                        Box(modifier = Modifier.fillMaxSize()) {
                            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                                CompositionLocalProvider(
                                    LocalSparkSharedTransitionScope provides this
                                ) {
                                    AnimatedContent(
                                        targetState = showSplash,
                                        transitionSpec = {
                                            fadeIn(animationSpec = tween(durationMillis = 160)) togetherWith
                                                fadeOut(animationSpec = tween(durationMillis = 120))
                                        },
                                        label = "splash_to_main_transition"
                                    ) { isSplash ->
                                        CompositionLocalProvider(
                                            LocalSparkAnimatedVisibilityScope provides this
                                        ) {
                                            if (isSplash) {
                                                SplashScreen(
                                                    onSplashFinished = { showSplash = false }
                                                )
                                            } else {
                                                SparkNavGraph()
                                            }
                                        }
                                    }
                                }
                            }

                            if (!showSplash) {
                                com.example.util.update.SparkRemoteUpdateHost(
                                    activity = this@MainActivity
                                )
                            }

                            // Step 13: Full-screen BiometricPrompt / Passcode App Lock Gate
                            if (!showSplash && isAppLocked) {
                                SparkAppLockGateOverlay(activity = this@MainActivity)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        com.example.assistant.live.SparkLiveDiag.logMainActivityLifecycle("onNewIntent", intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data?.takeIf { it.isHierarchical }
        val uriString = data?.toString() ?: ""
        val scheduleTaskId = intent.getStringExtra("extra_open_schedule_task_id")
            ?: if (uriString.startsWith("spark://schedule/task")) data?.getQueryParameter("id") else null
        val sessionId = intent.getStringExtra("extra_quick_ask_session_id")
            ?: intent.getStringExtra("extra_open_chat_session_id")
            ?: if (!uriString.startsWith("spark://schedule/task")) data?.getQueryParameter("id") else null
        val prompt = intent.getStringExtra("extra_quick_ask_prompt")
        val answer = intent.getStringExtra("extra_quick_ask_answer")

        val reconnectPluginId = intent.getStringExtra("extra_reconnect_plugin_id")
            ?: if (uriString.startsWith("spark://plugins/reconnect")) data?.getQueryParameter("pluginId") else null
        val openParentalControls = intent.getBooleanExtra(
            com.example.data.schedule.ScheduleNotificationHelper.EXTRA_OPEN_PARENTAL_CONTROLS,
            false
        ) || uriString.startsWith("spark://family/controls")

        when {
            (uriString.startsWith("https://gen-lang-client-0432929933.web.app/oauth/callback") ||
                uriString.startsWith("spark://oauth/callback")) && data != null -> {
                com.example.data.plugins.PluginOAuthManager.handleOAuthCallbackUri(
                    context = applicationContext,
                    uri = data
                )
            }
            openParentalControls -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.OPEN_PARENTAL_CONTROLS
                    )
                )
            }
            uriString.startsWith("spark://plugins/reconnect") || !reconnectPluginId.isNullOrBlank() -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.OPEN_PLUGIN_MARKETPLACE,
                        pluginId = reconnectPluginId
                    )
                )
            }
            uriString.startsWith("spark://schedule/task") || !scheduleTaskId.isNullOrBlank() -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.OPEN_SCHEDULE_TASK,
                        sessionId = scheduleTaskId
                    )
                )
            }
            uriString.startsWith("spark://chat/session") || !sessionId.isNullOrBlank() -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.OPEN_SESSION,
                        sessionId = sessionId,
                        prompt = prompt,
                        answer = answer
                    )
                )
            }
            uriString == "spark://chat/new" -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.NEW_CHAT,
                        prompt = prompt,
                        answer = answer
                    )
                )
            }
            uriString == "spark://voice" -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(type = DeepLinkType.VOICE_INPUT)
                )
            }
            uriString == "spark://camera" -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(type = DeepLinkType.CAMERA_INPUT)
                )
            }
            uriString.startsWith("spark://modes") -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(type = DeepLinkType.OPEN_MODES)
                )
            }
            uriString.startsWith("spark://projects/open") -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.OPEN_PROJECTS,
                        sessionId = data?.getQueryParameter("id")
                    )
                )
            }
            uriString.startsWith("spark://notifications/tip") -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.NEW_CHAT,
                        prompt = data?.getQueryParameter("prompt")
                    )
                )
            }
            uriString.startsWith("spark://tool") -> {
                sharedAppViewModel.postDeepLink(
                    DeepLinkAction(
                        type = DeepLinkType.IMPORT_TOOL,
                        toolPayload = uriString
                    )
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        com.example.data.notifications.SparkNotificationCenter.setAppInForeground(true)
        SparkSecurityLockManager.onAppForegrounded(this)
        ScreenshotDetectionManager.startObserving(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val callback = Activity.ScreenCaptureCallback {
                ScreenshotDetectionManager.onScreenCaptureTriggered()
            }
            runCatching { registerScreenCaptureCallback(mainExecutor, callback) }
                .onSuccess { screenCaptureCallback = callback }
        }
    }

    override fun onStop() {
        super.onStop()
        com.example.data.notifications.SparkNotificationCenter.setAppInForeground(false)
        SparkSecurityLockManager.onAppBackgrounded(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            screenCaptureCallback?.let { callback -> runCatching { unregisterScreenCaptureCallback(callback) } }
            screenCaptureCallback = null
        }
        ScreenshotDetectionManager.stopObserving()
    }
}

@Composable
private fun SparkAppLockGateOverlay(activity: FragmentActivity) {
    val tokens = LocalSparkTokens.current
    val accent = LocalSparkAccent.current
    val hasPassword by SparkSecurityLockManager.hasSparkPassword.collectAsState()
    val biometricReady = remember { SparkSecurityLockManager.canUseBiometricOrDeviceLock(activity) }

    var passwordInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val primaryText = if (tokens.isDark) Color.White else Color(0xFF111114)
    val secondaryText = if (tokens.isDark) tokens.secondary else Color(0xFF737780)
    val surfaceBg = if (tokens.isDark) Color(0xFF071226) else Color(0xFFF5F5F7)

    fun triggerBiometric() {
        errorMessage = null
        SparkSecurityLockManager.launchBiometricOrDeviceUnlock(
            activity = activity,
            title = "Unlock Spark AI",
            subtitle = "Confirm your identity to continue",
            onSuccess = {
                SparkSecurityLockManager.markAppUnlocked()
            },
            onError = { msg ->
                if (msg.isNotBlank()) errorMessage = msg
            }
        )
    }

    LaunchedEffect(biometricReady) {
        if (biometricReady) {
            triggerBiometric()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceBg)
            .padding(horizontal = 24.dp)
            .testTag("spark_app_lock_gate"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(accent.softFill(tokens.isDark)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (biometricReady) Icons.Outlined.Fingerprint else Icons.Outlined.Lock,
                    contentDescription = "Spark Locked",
                    tint = accent.linkColor(tokens.isDark),
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = "Spark is locked",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = primaryText
            )
            Text(
                text = "Verify with biometrics or your Spark lock password to continue.",
                fontFamily = InterFont,
                fontSize = 14.sp,
                color = secondaryText,
                textAlign = TextAlign.Center
            )

            if (biometricReady) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent.fillColor(tokens.isDark))
                        .glassPress {
                            SparkHaptics.tick(activity)
                            triggerBiometric()
                        }
                        .testTag("app_lock_unlock_biometric_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Unlock with Biometrics",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = accent.onFillColor(tokens.isDark)
                    )
                }
            }

            if (hasPassword) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color.White)
                        .border(
                            1.dp,
                            if (tokens.isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE5E5EA),
                            RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    if (passwordInput.isEmpty()) {
                        Text(
                            text = "Enter Spark lock password",
                            fontFamily = InterFont,
                            fontSize = 14.5.sp,
                            color = secondaryText
                        )
                    }
                    BasicTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it.take(32)
                            errorMessage = null
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        textStyle = TextStyle(fontFamily = InterFont, fontSize = 15.sp, color = primaryText),
                        cursorBrush = SolidColor(accent.linkColor(tokens.isDark)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_password_input")
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color.White
                        )
                        .border(
                            1.dp,
                            if (tokens.isDark) Color.White.copy(alpha = 0.16f) else Color(0xFFE5E5EA),
                            RoundedCornerShape(14.dp)
                        )
                        .glassPress {
                            if (SparkSecurityLockManager.verifySparkPassword(activity, passwordInput)) {
                                SparkHaptics.tick(activity)
                                SparkSecurityLockManager.markAppUnlocked()
                            } else {
                                SparkHaptics.warning(activity)
                                errorMessage = "Incorrect Spark lock password."
                            }
                        }
                        .testTag("app_lock_password_submit"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Unlock with password",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = primaryText
                    )
                }
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    color = Color(0xFFFF3B30),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
