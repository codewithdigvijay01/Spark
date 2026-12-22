package com.example.ui.screens.main

import android.Manifest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.ViewCarousel
import com.example.ui.theme.SparkStyle
import com.example.ui.navigation.LocalSparkAccess
import com.example.data.navigation.SparkPlace
import com.example.util.SparkAppLanguage
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SupervisorAccount
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.assistant.AssistantPreferences
import com.example.data.account.AgeGroupProvider
import com.example.data.account.ProfilePhotoStorage
import com.example.data.family.ParentalControlsManager
import com.example.data.memory.SparkMemoryEngine
import com.example.ui.components.GlassSheet
import com.example.ui.components.GoogleLogo
import com.example.ui.screens.customize.AssistantVoiceBottomSheet
import com.example.ui.screens.customize.CustomizeMotionManager
import com.example.ui.screens.customize.CustomizeMotionMode
import com.example.ui.screens.customize.rememberActiveCustomizeMotionTier
import com.example.ui.screens.settings.AboutSparkScreen
import com.example.ui.screens.settings.AccentColourPopover
import com.example.ui.screens.settings.AccountAgeScreen
import com.example.ui.screens.settings.AccountEmailDetailSheet
import com.example.ui.screens.settings.AccountParentalControlsScreen
import com.example.ui.screens.settings.AccountUsageLimitsScreen
import com.example.ui.screens.settings.AgeVerifyModalSheet
import com.example.ui.screens.settings.AnimationsAndGlassSettingsScreen
import com.example.ui.screens.settings.AppearancePopover
import com.example.ui.screens.settings.AssistantPermissionsScreen
import com.example.ui.screens.settings.EditProfileNameSheet
import com.example.ui.screens.settings.FloatingSearchSettingsOverlay
import com.example.ui.screens.settings.GeneralSettingsScreen
import com.example.ui.screens.settings.HistoryAndDataScreen
import com.example.ui.screens.settings.ManagedByParentBanner
import com.example.ui.screens.settings.MeetDeveloperCard
import com.example.ui.screens.settings.NotificationsSettingsScreen
import com.example.ui.screens.settings.PrivacyCenterScreen
import com.example.ui.screens.settings.SafetyWellbeingScreen
import com.example.ui.screens.settings.SecurityAndLoginScreen
import com.example.ui.screens.settings.SettingsCard
import com.example.ui.screens.settings.SettingsDestination
import com.example.ui.screens.settings.SettingsHairlineDivider
import com.example.ui.screens.settings.SettingsNavRow
import com.example.ui.screens.settings.SettingsPalette
import com.example.ui.screens.settings.SettingsSearchAction
import com.example.ui.screens.settings.SettingsSearchRegistry
import com.example.ui.screens.settings.SettingsSectionCaption
import com.example.ui.screens.settings.StorageSettingsScreen
import com.example.ui.screens.settings.VoiceSettingsScreen
import com.example.ui.screens.settings.settingsPageModifier
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.ScreenshotAssistantPreferences
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.UiPrefsState
import com.example.util.glassPress
import com.example.util.sparkStrings
import com.google.firebase.auth.FirebaseUser
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Upgrades Google profile photo URLs ending in "=s96-c" to "=s192-c" for crisp Retina/3x sharpness.
 */
fun upgradeGooglePhotoUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val trimmed = url.trim()
    return if (trimmed.endsWith("=s96-c")) {
        trimmed.removeSuffix("=s96-c") + "=s192-c"
    } else {
        trimmed
    }
}

/**
 * Resolves the user's full display name for the Account profile header.
 */
fun resolveUserFullName(user: FirebaseUser?): String {
    if (user == null || user.isAnonymous) return "Guest"
    val display = user.displayName?.trim()
    if (!display.isNullOrEmpty()) return display
    val emailPrefix = user.email?.substringBefore("@")?.trim()
    if (!emailPrefix.isNullOrEmpty()) {
        return emailPrefix.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
    return "Spark User"
}

private enum class AccountInfoSheetType {
    FEEDBACK,
    PRIVACY,
    TERMS
}

/**
 * Spark settings with searchable destinations and account-scoped navigation.
 */
@Composable
fun AccountTab(
    isGuest: Boolean,
    fullName: String,
    firstName: String,
    userEmail: String,
    photoUrl: String?,
    initialLetter: String,
    isAccountTabActive: Boolean = true,
    onSignInClick: () -> Unit = {},
    onSignOutClick: () -> Unit = {},
    onScrollDirectionChanged: (Boolean) -> Unit = {},
    onSheetVisibilityChanged: (Boolean) -> Unit = {},
    onOpenCustomize: () -> Unit = {},
    onOpenIntegrations: () -> Unit = {},
    onOpenPlugins: () -> Unit = {},
    onOpenActivityPrivacy: () -> Unit = {},
    onEditTabs: (() -> Unit)? = null,
    openParentalControlsTrigger: Int = 0,
    chatViewModel: ChatViewModel? = null,
    onBack: (() -> Unit)? = null,
    settingsRail: (@Composable () -> Unit)? = null,
    savedQuery: androidx.compose.runtime.MutableState<String>? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tokens = LocalSparkTokens.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    val access = LocalSparkAccess.current
    val family by ParentalControlsManager.state.collectAsState()
    val allowConnections = remember(access, family) {
        access.allows(SparkPlace.PLUGINS) && ParentalControlsManager.isPluginsAllowed(context)
    }
    var showCaptures by rememberSaveable { mutableStateOf(false) }
    var showModels by rememberSaveable { mutableStateOf(false) }
    var activeDestination by rememberSaveable { mutableStateOf(SettingsDestination.HOME) }
    var highlightedRowKey by remember { mutableStateOf<String?>(null) }
    val fallbackQuery = rememberSaveable { mutableStateOf("") }
    val queryState: androidx.compose.runtime.MutableState<String> = savedQuery ?: fallbackQuery
    var searchQuery by queryState

    LaunchedEffect(openParentalControlsTrigger) {
        if (openParentalControlsTrigger > 0) {
            activeDestination = SettingsDestination.ACCOUNT_PARENTAL
        }
    }

    BackHandler(enabled = activeDestination != SettingsDestination.HOME || searchQuery.isNotBlank() || onBack != null) {
        SparkHaptics.tick(context)
        if (searchQuery.isNotBlank()) {
            searchQuery = ""
        } else if (activeDestination != SettingsDestination.HOME) {
            activeDestination = SettingsDestination.HOME
        } else {
            onBack?.invoke()
        }
    }

    LaunchedEffect(highlightedRowKey) {
        if (highlightedRowKey != null) {
            delay(1800L)
            highlightedRowKey = null
        }
    }

    var showSignOutConfirmSheet by remember { mutableStateOf(false) }
    var showEditProfileSheet by remember { mutableStateOf(false) }
    var showEmailSheet by remember { mutableStateOf(false) }
    var showAgeVerifySheet by remember { mutableStateOf(false) }
    var showVoiceBottomSheet by remember { mutableStateOf(false) }
    var showAppearancePopover by remember { mutableStateOf(false) }
    var showAccentPopover by remember { mutableStateOf(false) }
    var activeInfoSheet by remember { mutableStateOf<AccountInfoSheetType?>(null) }

    val ageState by AgeGroupProvider.state.collectAsState()
    val customAvatarPath by ProfilePhotoStorage.customAvatarPath.collectAsState()
    val memories by SparkMemoryEngine.memories.collectAsState()
    val bookmarks by UiPrefs.bookmarksFlow.collectAsState()
    val chatCount = chatViewModel?.inspectorChatCount?.collectAsState()?.value ?: 0

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        if (pickedUri != null) {
            coroutineScope.launch {
                val res = ProfilePhotoStorage.savePickedAvatar(context, pickedUri)
                if (res.isFailure) {
                    chatViewModel?.showStatusMessage("Couldn't save profile photo.")
                }
            }
        }
    }

    LaunchedEffect(context) {
        SparkMemoryEngine.initializeIfNeeded(context)
        AgeGroupProvider.refreshForCurrentUser(context)
        ProfilePhotoStorage.refreshForCurrentUser(context)
        ParentalControlsManager.ensureSubscribedForCurrentUser(context)
    }

    var isAssistantReady by remember {
        mutableStateOf(AssistantPreferences.isAssistantRoleHeld(context))
    }
    var isScreenContextEnabled by remember {
        mutableStateOf(AssistantPreferences.isStep3ScreenContextDone(context))
    }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val screenshotPermName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasScreenshotPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, screenshotPermName) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
    }

    val screenshotPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasScreenshotPermission = ContextCompat.checkSelfPermission(
            context,
            screenshotPermName
        ) == PackageManager.PERMISSION_GRANTED
        if (hasScreenshotPermission) {
            coroutineScope.launch {
                ScreenshotAssistantPreferences.setAllowed(context)
            }
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAssistantReady = AssistantPreferences.isAssistantRoleHeld(context)
                isScreenContextEnabled = AssistantPreferences.isStep3ScreenContextDone(context)
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasScreenshotPermission = ContextCompat.checkSelfPermission(
                    context,
                    screenshotPermName
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val anySheetOpen = showModels || showSignOutConfirmSheet ||
        showEditProfileSheet ||
        showEmailSheet ||
        showAgeVerifySheet ||
        showVoiceBottomSheet ||
        activeInfoSheet != null
    LaunchedEffect(anySheetOpen) {
        onSheetVisibilityChanged(anySheetOpen)
    }

    val upgradedPhotoUrl = remember(photoUrl) { upgradeGooglePhotoUrl(photoUrl) }
    val avatarModel: Any? = remember(customAvatarPath, upgradedPhotoUrl) {
        customAvatarPath?.takeIf { File(it).exists() }?.let(::File) ?: upgradedPhotoUrl
    }
    val resolvedDisplayName = remember(fullName, uiPrefs.displayNameOverride) {
        uiPrefs.displayNameOverride.ifBlank { fullName }
    }

    var appearanceAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    var accentAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    var scrollToDeveloperTrigger by remember { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(settingsPageModifier(tokens))
            .testTag("account_tab_root")
    ) {
        AnimatedContent(
            targetState = activeDestination,
            transitionSpec = {
                if (uiPrefs.reduceMotion || uiPrefs.animationIntensity == "off") {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                } else {
                    val forward = targetState.order > initialState.order
                    val slideIn = slideInHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> if (forward) fullWidth / 4 else -fullWidth / 4 }
                    ) + fadeIn(tween(220))
                    val slideOut = slideOutHorizontally(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> if (forward) -fullWidth / 5 else fullWidth / 5 }
                    ) + fadeOut(tween(180))
                    slideIn togetherWith slideOut
                }
            },
            label = "settings_navigation_transition",
            modifier = Modifier.fillMaxSize()
        ) { destination ->
            when (destination) {
                SettingsDestination.HOME -> {
                    SettingsRootScreen(
                        railHeight = if (settingsRail == null) 0.dp else com.example.ui.navigation.SparkBottomNavMetrics.BarContentHeight,
                        onCaptures = { showCaptures = true },
                        tokens = tokens,
                        uiPrefs = uiPrefs,
                        isGuest = isGuest,
                        displayName = resolvedDisplayName,
                        userEmail = userEmail,
                        avatarModel = avatarModel,
                        initialLetter = initialLetter,
                        ageSummary = ageState.ageGroup.displayLabel,
                        isAccountTabActive = isAccountTabActive,
                        highlightedRowKey = highlightedRowKey,
                        scrollToDeveloperTrigger = scrollToDeveloperTrigger,
                        selectedModel = chatViewModel?.selectedModel?.collectAsState()?.value?.displayName,
                        onOpenModels = { showModels = true },
                        onEditTabs = onEditTabs,
                        onOpenConnections = if (allowConnections) onOpenIntegrations else null,
                        onScrollDirectionChanged = onScrollDirectionChanged,
                        onEditProfile = { showEditProfileSheet = true },
                        onPickAvatar = {
                            SparkHaptics.tick(context)
                            avatarPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onSignInClick = {
                            SparkHaptics.tick(context)
                            onSignInClick()
                        },
                        onOpenDestination = { target ->
                            SparkHaptics.tick(context)
                            if (target == SettingsDestination.VOICE) {
                                showVoiceBottomSheet = true
                            } else {
                                activeDestination = target
                            }
                        },
                        onOpenEmailSheet = { showEmailSheet = true },
                        onOpenAgeScreen = {
                            SparkHaptics.tick(context)
                            activeDestination = SettingsDestination.ACCOUNT_AGE
                        },
                        onAppearanceAnchor = { appearanceAnchorBounds = it },
                        onOpenAppearance = { showAppearancePopover = true },
                        onAccentAnchor = { accentAnchorBounds = it },
                        onOpenAccent = { showAccentPopover = true },
                        onOpenCustomize = {
                            SparkHaptics.tick(context)
                            onOpenCustomize()
                        },
                        onOpenFeedback = { activeInfoSheet = AccountInfoSheetType.FEEDBACK },
                        onOpenSignOutConfirm = {
                            SparkHaptics.tick(context)
                            showSignOutConfirmSheet = true
                        },
                        onBack = onBack
                    )
                }

                SettingsDestination.ACCOUNT_USAGE -> {
                    AccountUsageLimitsScreen(
                        tokens = tokens,
                        isGuest = isGuest,
                        chatCount = chatCount,
                        memoriesCount = memories.size,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME },
                        onSignInClick = onSignInClick
                    )
                }

                SettingsDestination.ACCOUNT_PARENTAL -> {
                    AccountParentalControlsScreen(
                        tokens = tokens,
                        uiPrefs = uiPrefs,
                        highlightedRowKey = highlightedRowKey,
                        isGuest = isGuest,
                        onSignInClick = onSignInClick,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.ACCOUNT_AGE -> {
                    AccountAgeScreen(
                        tokens = tokens,
                        isGuest = isGuest,
                        userEmail = userEmail,
                        ageState = ageState,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME },
                        onOpenVerifySheet = {
                            SparkHaptics.tick(context)
                            showAgeVerifySheet = true
                        }
                    )
                }

                SettingsDestination.FONT_TYPOGRAPHY -> {
                    com.example.ui.screens.settings.FontSettingsScreen(
                        tokens = tokens,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.GENERAL -> {
                    GeneralSettingsScreen(
                        tokens = tokens,
                        uiPrefs = uiPrefs,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.NOTIFICATIONS -> {
                    NotificationsSettingsScreen(
                        tokens = tokens,
                        uiPrefs = uiPrefs,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.VOICE -> {
                    VoiceSettingsScreen(
                        tokens = tokens,
                        uiPrefs = uiPrefs,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.ANIMATIONS_GLASS -> {
                    AnimationsAndGlassSettingsScreen(
                        tokens = tokens,
                        uiPrefs = uiPrefs,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.ASSISTANT_PERMISSIONS -> {
                    AssistantPermissionsScreen(
                        tokens = tokens,
                        isAssistantReady = isAssistantReady,
                        isScreenContextEnabled = isScreenContextEnabled,
                        hasMicPermission = hasMicPermission,
                        hasScreenshotPermission = hasScreenshotPermission,
                        highlightedRowKey = highlightedRowKey,
                        onRequestMicPermission = {
                            SparkHaptics.tick(context)
                            if (!hasMicPermission) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                openAppDetailsSettings(context)
                            }
                        },
                        onRequestScreenContext = {
                            SparkHaptics.tick(context)
                            AssistantPreferences.setStep3ScreenContextDone(context, true)
                            isScreenContextEnabled = true
                            AssistantPreferences.openVoiceInteractionSettings(context)
                        },
                        onRequestScreenshotPermission = {
                            SparkHaptics.tick(context)
                            if (!hasScreenshotPermission) {
                                val perms = buildList {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        add(Manifest.permission.READ_MEDIA_IMAGES)
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        add(Manifest.permission.READ_EXTERNAL_STORAGE)
                                    }
                                }.toTypedArray()
                                screenshotPermissionLauncher.launch(perms)
                            } else {
                                openAppDetailsSettings(context)
                            }
                        },
                        onOpenCallAssistant = {
                            SparkHaptics.tick(context)
                            activeDestination = SettingsDestination.CALL_ASSISTANT
                        },
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.CALL_ASSISTANT -> {
                    com.example.ui.screens.settings.CallAssistantSettingsScreen(
                        tokens = tokens,
                        ownerDisplayName = firstName.ifBlank { fullName },
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.ASSISTANT_PERMISSIONS }
                    )
                }

                SettingsDestination.SAFETY_WELLBEING -> {
                    SafetyWellbeingScreen(
                        tokens = tokens,
                        uiPrefs = uiPrefs,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.SECURITY_LOGIN -> {
                    SecurityAndLoginScreen(
                        tokens = tokens,
                        isGuest = isGuest,
                        userEmail = userEmail,
                        highlightedRowKey = highlightedRowKey,
                        onSignInClick = onSignInClick,
                        onBack = { activeDestination = SettingsDestination.HOME },
                        uiPrefs = uiPrefs,
                        onSignOutClick = { showSignOutConfirmSheet = true },
                        onAccountDeleted = {
                            activeDestination = SettingsDestination.HOME
                            onSignOutClick()
                        }
                    )
                }

                SettingsDestination.STORAGE -> {
                    StorageSettingsScreen(
                        tokens = tokens,
                        chatViewModel = chatViewModel,
                        memoriesCount = memories.size,
                        bookmarksCount = bookmarks.size,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME }
                    )
                }

                SettingsDestination.PRIVACY_CENTER -> {
                    PrivacyCenterScreen(
                        tokens = tokens,
                        highlightedRowKey = highlightedRowKey,
                        onOpenPrivacy = { activeInfoSheet = AccountInfoSheetType.PRIVACY },
                        onOpenTerms = { activeInfoSheet = AccountInfoSheetType.TERMS },
                        onBack = { activeDestination = SettingsDestination.HOME },
                        uiPrefs = uiPrefs,
                        onOpenAssistantPermissions = {
                            activeDestination = SettingsDestination.ASSISTANT_PERMISSIONS
                        },
                        onOpenActivityPrivacy = onOpenActivityPrivacy,
                        onOpenHistoryAndData = {
                            activeDestination = SettingsDestination.HISTORY_DATA
                        }
                    )
                }

                SettingsDestination.HISTORY_DATA -> {
                    HistoryAndDataScreen(
                        tokens = tokens,
                        isGuest = isGuest,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME },
                        chatViewModel = chatViewModel
                    )
                }

                SettingsDestination.ABOUT_SPARK -> {
                    AboutSparkScreen(
                        tokens = tokens,
                        highlightedRowKey = highlightedRowKey,
                        onBack = { activeDestination = SettingsDestination.HOME },
                        onOpenFeedback = { activeInfoSheet = AccountInfoSheetType.FEEDBACK },
                        onOpenPrivacy = { activeInfoSheet = AccountInfoSheetType.PRIVACY },
                        onOpenTerms = { activeInfoSheet = AccountInfoSheetType.TERMS }
                    )
                }
            }
        }

        if (showCaptures && access.allows(SparkPlace.SHARE)) com.example.ui.sharing.CapturePreference {
            showCaptures = false
        }

        // Floating "Search settings" pill docked above bottom bar on root screen
        if (activeDestination == SettingsDestination.HOME) {
            val searchResults = remember(searchQuery, access, allowConnections, onEditTabs != null, chatViewModel) {
                SettingsSearchRegistry.search(searchQuery).filter { entry ->
                    when (entry.action) {
                        SettingsSearchAction.OPEN_CUSTOMIZE_HUB -> access.allows(SparkPlace.CUSTOMIZE)
                        SettingsSearchAction.OPEN_CONNECTIONS -> allowConnections
                        SettingsSearchAction.OPEN_MODELS -> chatViewModel != null
                        SettingsSearchAction.SCREENSHOT_PROMPTS -> access.allows(SparkPlace.SHARE)
                        SettingsSearchAction.EDIT_TABS -> onEditTabs != null
                        else -> true
                    }
                }
            }
            if (settingsRail != null) Box(Modifier.align(Alignment.BottomCenter)) { settingsRail() }
            FloatingSearchSettingsOverlay(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                results = searchResults,
                tokens = tokens,
                onSelectResult = { entry ->
                    searchQuery = ""
                    highlightedRowKey = entry.rowKey
                    when (entry.action) {
                        SettingsSearchAction.OPEN_MODELS -> showModels = true
                        SettingsSearchAction.OPEN_CONNECTIONS -> if (allowConnections) onOpenIntegrations()
                        SettingsSearchAction.SCREENSHOT_PROMPTS -> showCaptures = true
                        SettingsSearchAction.EDIT_TABS -> onEditTabs?.invoke()
                        SettingsSearchAction.OPEN_DESTINATION -> {
                            if (entry.destination == SettingsDestination.VOICE) {
                                showVoiceBottomSheet = true
                            } else {
                                activeDestination = entry.destination
                            }
                        }
                        SettingsSearchAction.OPEN_CUSTOMIZE_HUB -> {
                            onOpenCustomize()
                        }
                        SettingsSearchAction.OPEN_APPEARANCE_POPOVER -> {
                            showAppearancePopover = true
                        }
                        SettingsSearchAction.OPEN_ACCENT_POPOVER -> {
                            showAccentPopover = true
                        }
                        SettingsSearchAction.OPEN_EMAIL_SHEET -> {
                            showEmailSheet = true
                        }
                        SettingsSearchAction.OPEN_AGE_SHEET -> {
                            activeDestination = SettingsDestination.ACCOUNT_AGE
                            showAgeVerifySheet = true
                        }
                        SettingsSearchAction.OPEN_FEEDBACK_SHEET -> {
                            activeInfoSheet = AccountInfoSheetType.FEEDBACK
                        }
                        SettingsSearchAction.SCROLL_TO_DEVELOPER -> {
                            scrollToDeveloperTrigger++
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = com.example.ui.components.BottomInputDock.gap +
                        if (settingsRail != null) com.example.ui.navigation.SparkBottomNavMetrics.BarContentHeight else 0.dp)
            )
        }

        // Anchored Appearance Popover (System | Light | Dark)
        AppearancePopover(
            visible = showAppearancePopover,
            anchorBounds = appearanceAnchorBounds,
            currentMode = uiPrefs.themeMode,
            isDark = tokens.isDark,
            onSelect = { mode ->
                UiPrefs.setThemeMode(context, mode)
            },
            onDismiss = { showAppearancePopover = false }
        )

        // Anchored Accent Colour Popover (10 SparkAccent colours)
        AccentColourPopover(
            visible = showAccentPopover,
            anchorBounds = accentAnchorBounds,
            currentAccent = LocalSparkAccent.current,
            isDark = tokens.isDark,
            onSelect = { chosen ->
                UiPrefs.setAccentStyle(context, chosen.storageKey)
            },
            onDismiss = { showAccentPopover = false }
        )

        // Edit Profile Name Sheet
        EditProfileNameSheet(
            visible = showEditProfileSheet,
            currentName = resolvedDisplayName,
            isGuest = isGuest,
            hasCustomPhoto = !customAvatarPath.isNullOrBlank(),
            tokens = tokens,
            onPickPhotoClick = {
                avatarPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onRemoveCustomPhotoClick = {
                ProfilePhotoStorage.clearCustomAvatar(context)
            },
            onDismiss = { showEditProfileSheet = false }
        )

        // Account Email Detail Sheet (read-only Firebase Auth email)
        AccountEmailDetailSheet(
            visible = showEmailSheet,
            isGuest = isGuest,
            userEmail = userEmail,
            tokens = tokens,
            onSignInClick = onSignInClick,
            onDismiss = { showEmailSheet = false }
        )

        // Account Age Verification Sheet (Google People API + Self-Declared Month/Year)
        AgeVerifyModalSheet(
            visible = showAgeVerifySheet,
            isGuest = isGuest,
            userEmail = userEmail,
            tokens = tokens,
            onDismiss = { showAgeVerifySheet = false }
        )

        // Sign Out Confirmation Sheet
        GlassSheet(
            visible = showSignOutConfirmSheet,
            onDismiss = { showSignOutConfirmSheet = false },
            sheetId = "account_sign_out_confirm_sheet",
            isLightTheme = !tokens.isDark,
            testTag = "account_sign_out_confirm_sheet"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Sign out of Spark?",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Your synced conversations and builds remain safely stored in your Google account.",
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    color = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (tokens.isDark) Color.White.copy(alpha = 0.10f)
                                else SettingsPalette.LightPageBg
                            )
                            .glassPress(onClick = { showSignOutConfirmSheet = false })
                            .testTag("account_cancel_sign_out_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SettingsPalette.DangerRed)
                            .glassPress(
                                onClick = {
                                    showSignOutConfirmSheet = false
                                    SparkHaptics.tick(context)
                                    onSignOutClick()
                                }
                            )
                            .testTag("account_confirm_sign_out_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sign out",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Feedback / Privacy Policy / Terms Sheet
        AccountInfoModalSheet(
            sheetType = activeInfoSheet,
            tokens = tokens,
            onDismiss = { activeInfoSheet = null }
        )

        // Step 13: Voice opens the Step 5 AssistantVoiceBottomSheet (voice, tone, language)
        if (showModels && chatViewModel != null) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showModels = false },
                containerColor = if (tokens.isDark) SparkStyle.Charcoal else SparkStyle.Paper,
                title = { Text("Chat models", style = SparkStyle.title, color = if (tokens.isDark) SparkStyle.Snow else SparkStyle.Ink) },
                text = {
                    ChatTitlePopoverContent(
                        tokens = tokens,
                        selectedModel = chatViewModel.selectedModel.collectAsState().value,
                        reasoningIntensity = chatViewModel.reasoningIntensity.collectAsState().value,
                        responseLength = uiPrefs.responseLength,
                        showPersonaSection = false,
                        onSelectModel = { chatViewModel.selectModel(it, context) },
                        onSelectReasoningIntensity = { chatViewModel.setReasoningIntensity(it, context) },
                        onSelectResponseLength = { UiPrefs.setResponseLength(context, it) }
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showModels = false }) { Text("Done") }
                }
            )
        }
        if (showVoiceBottomSheet) {
            AssistantVoiceBottomSheet(
                onDismiss = { showVoiceBottomSheet = false }
            )
        }
    }
}

@Composable
private fun SettingsRootScreen(
    railHeight: androidx.compose.ui.unit.Dp,
    onCaptures: () -> Unit,
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    isGuest: Boolean,
    displayName: String,
    userEmail: String,
    avatarModel: Any?,
    initialLetter: String,
    ageSummary: String,
    isAccountTabActive: Boolean,
    highlightedRowKey: String?,
    scrollToDeveloperTrigger: Int,
    selectedModel: String?,
    onEditTabs: (() -> Unit)?,
    onOpenModels: () -> Unit,
    onOpenConnections: (() -> Unit)?,
    onScrollDirectionChanged: (Boolean) -> Unit,
    onEditProfile: () -> Unit,
    onPickAvatar: () -> Unit,
    onSignInClick: () -> Unit,
    onOpenDestination: (SettingsDestination) -> Unit,
    onOpenEmailSheet: () -> Unit,
    onOpenAgeScreen: () -> Unit,
    onAppearanceAnchor: (IntRect) -> Unit,
    onOpenAppearance: () -> Unit,
    onAccentAnchor: (IntRect) -> Unit,
    onOpenAccent: () -> Unit,
    onOpenCustomize: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenSignOutConfirm: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val scrollState = rememberScrollState()
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    val scrollListener by androidx.compose.runtime.rememberUpdatedState(onScrollDirectionChanged)
    LaunchedEffect(scrollState, isAccountTabActive) {
        if (!isAccountTabActive) return@LaunchedEffect
        var previous = scrollState.value
        snapshotFlow { scrollState.value }.collect { position ->
            when {
                position <= 12 -> scrollListener(false)
                position - previous > 10 -> scrollListener(true)
                position - previous < -10 -> scrollListener(false)
            }
            previous = position
        }
    }

    LaunchedEffect(scrollToDeveloperTrigger) {
        if (scrollToDeveloperTrigger > 0) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val selectedMotionMode by CustomizeMotionManager.selectedMode.collectAsState()
    val resolvedMotionTier = rememberActiveCustomizeMotionTier()
    val animSummary = remember(selectedMotionMode, resolvedMotionTier, uiPrefs.glassSurfaceLevel) {
        val motionText = if (selectedMotionMode == CustomizeMotionMode.AUTO) {
            "Auto (${resolvedMotionTier.label})"
        } else {
            selectedMotionMode.label
        }
        "$motionText · ${uiPrefs.glassSurfaceLevel.label}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = railHeight + com.example.ui.components.BottomInputDock.height +
                com.example.ui.components.BottomInputDock.gap * 2)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
        ) {
            if (onBack != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (tokens.isDark) SparkStyle.Charcoal else SparkStyle.Paper)
                            .clickable {
                                SparkHaptics.tick(context)
                                onBack()
                            }
                            .testTag("settings_back_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = primaryText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = "Settings",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp,
                        letterSpacing = (-0.35).sp,
                        color = primaryText
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(22.dp))
            }

            // 1. Centered Avatar with Edit Pencil Badge + Bold Name
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_centered_profile_header"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(92.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(
                                if (tokens.isDark) Color(0xFF484F92) else Color(0xFF626FC1)
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (tokens.isDark) Color.White.copy(alpha = 0.25f) else SettingsPalette.LightBorder,
                                shape = CircleShape
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                onEditProfile()
                            }
                            .testTag("account_profile_photo"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarModel != null) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(avatarModel)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                loading = {
                                    ProfileInitialFallbackText(initialLetter = initialLetter, fontSizeSp = 28f)
                                },
                                error = {
                                    ProfileInitialFallbackText(initialLetter = initialLetter, fontSizeSp = 28f)
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            ProfileInitialFallbackText(initialLetter = initialLetter, fontSizeSp = 28f)
                        }
                    }

                    // Edit pencil badge (48dp touch target opening the Photo Picker)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { onPickAvatar() }
                            .testTag("settings_edit_profile_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .shadow(3.dp, CircleShape)
                                .clip(CircleShape)
                                .background(if (tokens.isDark) Color(0xFF1C1C20) else Color.White)
                                .border(
                                    1.dp,
                                    if (tokens.isDark) Color.White.copy(alpha = 0.22f) else SettingsPalette.LightBorder,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Choose profile photo",
                                tint = primaryText,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = displayName,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    letterSpacing = (-0.3).sp,
                    color = primaryText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            onEditProfile()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("account_profile_name")
                )

                if (isGuest) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accent.fillColor(tokens.isDark))
                            .glassPress(onClick = onSignInClick)
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                            .testTag("account_guest_signin_card"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GoogleLogo(size = 15.dp)
                        Text(
                            text = "Sign in with Google",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                } else if (userEmail.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = userEmail,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = secondaryText,
                        modifier = Modifier.testTag("account_profile_email")
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            val familyState by ParentalControlsManager.state.collectAsState()
            val managedByName = familyState.managedByParentName
            if (managedByName != null) {
                ManagedByParentBanner(
                    parentName = managedByName,
                    tokens = tokens,
                    accent = accent,
                    onClick = { onOpenDestination(SettingsDestination.ACCOUNT_PARENTAL) }
                )
                Spacer(modifier = Modifier.height(18.dp))
            }

            val strings = sparkStrings()

            val hindi = strings.language == SparkAppLanguage.HINDI
            // 2. "Account" card
            SettingsSectionCaption(strings.accountSection, tokens)
            SettingsCard(tokens) {
                SettingsNavRow(
                    icon = Icons.Outlined.DataUsage,
                    title = strings.usageAndLimits,
                    valueText = if (isGuest) strings.guestName else "Spark Core",
                    rowKey = "usage_plan",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "settings_row_usage_limits",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.ACCOUNT_USAGE) }
                )
                SettingsHairlineDivider(tokens)
                val parentalValueText = when {
                    familyState.isSupervisedChild -> "Managed"
                    familyState.incomingPendingInvites.isNotEmpty() -> "${familyState.incomingPendingInvites.size} invite"
                    familyState.linkedChildren.isNotEmpty() -> "${familyState.linkedChildren.size} linked"
                    familyState.outgoingPendingInvites.isNotEmpty() -> "Pending"
                    uiPrefs.parentalControlsEnabled -> strings.onLabel
                    else -> strings.offLabel
                }
                SettingsNavRow(
                    icon = Icons.Outlined.SupervisorAccount,
                    title = strings.parentalControls,
                    valueText = parentalValueText,
                    rowKey = "parental_master",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "settings_row_parental_controls",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.ACCOUNT_PARENTAL) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.Email,
                    title = strings.email,
                    valueText = if (isGuest) strings.guestName else userEmail.ifBlank { "Google" },
                    rowKey = "account_email",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "settings_row_email",
                    tokens = tokens,
                    onClick = onOpenEmailSheet
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.Cake,
                    title = strings.age,
                    valueText = ageSummary,
                    rowKey = "account_age",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "settings_row_age",
                    tokens = tokens,
                    onClick = onOpenAgeScreen
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            SettingsSectionCaption(if (hindi) "दिखावट और नेविगेशन" else "Appearance and navigation", tokens)
            SettingsCard(tokens) {
                SettingsNavRow(
                    icon = Icons.Outlined.DarkMode,
                    title = strings.appearance,
                    valueText = uiPrefs.themeMode.label,
                    rowKey = "appearance",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "account_row_appearance",
                    tokens = tokens,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInWindow()
                        onAppearanceAnchor(
                            IntRect(
                                b.left.roundToInt(),
                                b.top.roundToInt(),
                                b.right.roundToInt(),
                                b.bottom.roundToInt()
                            )
                        )
                    },
                    onClick = onOpenAppearance
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.Palette,
                    title = strings.accentColour,
                    valueText = accent.label,
                    trailingSwatch = accent.swatchColor(tokens.isDark),
                    rowKey = "accent_colour",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "account_row_accent_style",
                    tokens = tokens,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInWindow()
                        onAccentAnchor(
                            IntRect(
                                b.left.roundToInt(),
                                b.top.roundToInt(),
                                b.right.roundToInt(),
                                b.bottom.roundToInt()
                            )
                        )
                    },
                    onClick = onOpenAccent
                )
                SettingsHairlineDivider(tokens)
                val activeFontConfig = com.example.ui.theme.LocalSparkTypography.current
                SettingsNavRow(
                    icon = Icons.Outlined.TextFields,
                    title = "Font",
                    valueText = activeFontConfig.fontChoice.displayName,
                    rowKey = "font_typography",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "settings_row_font_typography",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.FONT_TYPOGRAPHY) }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (LocalSparkAccess.current.allows(SparkPlace.CUSTOMIZE)) SettingsCard(tokens) {
                SettingsNavRow(
                    icon = Icons.Outlined.Tune,
                    title = strings.customizeSpark,
                    subtitle = strings.customizeSubtitle,
                    rowKey = "customize_spark",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "settings_row_customize_spark",
                    tokens = tokens,
                    onClick = onOpenCustomize
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (selectedModel != null || onOpenConnections != null || onEditTabs != null) {
                SettingsSectionCaption(if (hindi) "चैट और टूल" else "Chat and tools", tokens)
                SettingsCard(tokens) {
                    if (selectedModel != null) {
                        SettingsNavRow(Icons.Outlined.AutoAwesome, if (hindi) "चैट मॉडल" else "Chat models", tokens,
                            valueText = selectedModel, rowKey = "models", highlightedRowKey = highlightedRowKey,
                            testTag = "settings_models", onClick = onOpenModels)
                    }
                    if (onOpenConnections != null) {
                        if (selectedModel != null) SettingsHairlineDivider(tokens)
                        SettingsNavRow(Icons.Outlined.Extension, if (hindi) "कनेक्ट किए गए टूल" else "Connected tools", tokens,
                            subtitle = if (hindi) "ऐप और कनेक्शन मैनेज करें" else "Manage apps and connections",
                            rowKey = "connections", highlightedRowKey = highlightedRowKey,
                            testTag = "settings_connections", onClick = onOpenConnections)
                    }
                    if (onEditTabs != null) {
                        if (selectedModel != null || onOpenConnections != null) SettingsHairlineDivider(tokens)
                        SettingsNavRow(Icons.Outlined.ViewCarousel, if (hindi) "टैब बार" else "Tab bar", tokens,
                            subtitle = if (hindi) "टैब चुनें या उनका क्रम बदलें" else "Pin and reorder up to five tabs",
                            rowKey = "tabs", highlightedRowKey = highlightedRowKey,
                            testTag = "settings_tabs", onClick = onEditTabs)
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            SettingsSectionCaption(if (hindi) "ऐप की सेटिंग्स" else "Preferences", tokens)
            SettingsCard(tokens) {
                SettingsNavRow(
                    icon = Icons.Outlined.Settings,
                    title = strings.general,
                    testTag = "settings_row_general",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.GENERAL) }
                )
                SettingsHairlineDivider(tokens)
                val notifSyncState by com.example.data.notifications.NotificationPreferencesRepository.syncState.collectAsState()
                SettingsNavRow(
                    icon = Icons.Outlined.Notifications,
                    title = strings.notifications,
                    valueText = notifSyncState.settings.summaryForSettingsRow(),
                    testTag = "settings_row_notifications",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.NOTIFICATIONS) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = strings.voice,
                    testTag = "settings_row_voice",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.VOICE) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.Animation,
                    title = strings.animationsAndGlass,
                    valueText = animSummary,
                    testTag = "settings_card_animations",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.ANIMATIONS_GLASS) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = strings.assistantAndPermissions,
                    testTag = "settings_row_assistant_permissions",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.ASSISTANT_PERMISSIONS) }
                )
            }
            Spacer(Modifier.height(18.dp))
            SettingsSectionCaption(if (hindi) "सुरक्षा और डेटा" else "Safety and data", tokens)
            SettingsCard(tokens) {
                SettingsNavRow(
                    icon = Icons.Outlined.Shield,
                    title = strings.safetyAndWellbeing,
                    testTag = "settings_row_safety_wellbeing",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.SAFETY_WELLBEING) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.Security,
                    title = strings.securityAndLogin,
                    testTag = "settings_row_security_login",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.SECURITY_LOGIN) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.FolderOpen,
                    title = strings.storage,
                    testTag = "settings_row_storage",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.STORAGE) }
                )
                SettingsHairlineDivider(tokens)
                if (LocalSparkAccess.current.allows(SparkPlace.SHARE)) {
                    SettingsNavRow(icon = Icons.Outlined.VerifiedUser, title = "Screenshot reminders",
                        rowKey = "capture", highlightedRowKey = highlightedRowKey,
                        testTag = "settings_row_capture", tokens = tokens, onClick = onCaptures)
                    SettingsHairlineDivider(tokens)
                }
                SettingsNavRow(
                    icon = Icons.Outlined.PrivacyTip,
                    title = strings.privacyCenter,
                    testTag = "settings_row_privacy_center",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.PRIVACY_CENTER) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.History,
                    title = strings.historyAndData,
                    testTag = "settings_row_history_data",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.HISTORY_DATA) }
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            SettingsSectionCaption(strings.aboutSpark, tokens)
            SettingsCard(tokens) {
                SettingsNavRow(
                    icon = Icons.Outlined.Info,
                    title = strings.aboutSpark,
                    testTag = "settings_row_about_spark",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.ABOUT_SPARK) }
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    title = strings.sendFeedback,
                    rowKey = "about_feedback",
                    highlightedRowKey = highlightedRowKey,
                    testTag = "account_row_feedback",
                    tokens = tokens,
                    onClick = onOpenFeedback
                )
                SettingsHairlineDivider(tokens)
                SettingsNavRow(
                    icon = Icons.Outlined.VerifiedUser,
                    title = strings.version,
                    valueText = com.example.BuildConfig.VERSION_NAME,
                    showChevron = false,
                    testTag = "account_row_version",
                    tokens = tokens,
                    onClick = { onOpenDestination(SettingsDestination.ABOUT_SPARK) }
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 7. "Meet the developer" card
            MeetDeveloperCard(
                tokens = tokens,
                isHighlighted = highlightedRowKey == "meet_developer"
            )

            // 8. Red "Sign out"
            if (!isGuest) {
                Spacer(modifier = Modifier.height(22.dp))
                SettingsCard(tokens) {
                    SettingsNavRow(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        title = strings.signOut,
                        iconTint = SettingsPalette.DangerRed,
                        titleColor = SettingsPalette.DangerRed,
                        showChevron = false,
                        testTag = "account_row_sign_out",
                        tokens = tokens,
                        onClick = onOpenSignOutConfirm
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun openAppDetailsSettings(context: android.content.Context) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

@Composable
internal fun ProfileInitialFallbackText(
    initialLetter: String,
    fontSizeSp: Float = 18f
) {
    Text(
        text = initialLetter.take(1).uppercase().ifBlank { "S" },
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = fontSizeSp.sp,
        color = Color.White
    )
}

@Composable
private fun AccountInfoModalSheet(
    sheetType: AccountInfoSheetType?,
    tokens: SparkTokens,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    var feedbackText by remember(sheetType) { mutableStateOf("") }
    var feedbackSubmitted by remember(sheetType) { mutableStateOf(false) }

    GlassSheet(
        visible = sheetType != null,
        onDismiss = onDismiss,
        sheetId = "account_info_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "account_info_sheet"
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val secondaryColor = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

        when (sheetType) {
            AccountInfoSheetType.FEEDBACK -> {
                Text(
                    text = "Send Feedback",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = textColor
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tell us what you love or what we can improve in Spark AI.",
                    fontFamily = InterFont,
                    fontSize = 13.5.sp,
                    color = secondaryColor
                )
                Spacer(modifier = Modifier.height(14.dp))

                if (feedbackSubmitted) {
                    val accentColor = accent.linkColor(tokens.isDark)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(accentColor.copy(alpha = 0.12f))
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Thank you! Your feedback has been recorded.",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = textColor
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                                else SettingsPalette.LightPageBg
                            )
                            .border(
                                1.dp,
                                if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder,
                                RoundedCornerShape(16.dp)
                            )
                            .padding(14.dp)
                    ) {
                        if (feedbackText.isEmpty()) {
                            Text(
                                text = "Write your feedback...",
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                color = secondaryColor
                            )
                        }
                        BasicTextField(
                            value = feedbackText,
                            onValueChange = { feedbackText = it },
                            textStyle = TextStyle(
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                color = textColor
                            ),
                            cursorBrush = SolidColor(accent.linkColor(tokens.isDark)),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("account_feedback_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.fillColor(tokens.isDark))
                            .glassPress(
                                onClick = {
                                    SparkHaptics.tick(context)
                                    feedbackSubmitted = true
                                }
                            )
                            .testTag("account_feedback_submit"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Submit Feedback",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                }
            }

            AccountInfoSheetType.PRIVACY -> {
                Text(
                    text = "Privacy Policy",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = textColor
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Spark AI processes your prompts, voice input, and optional screen captures solely to fulfill your requests. Signed-in chat sessions and Builder projects are stored securely in your private account with strict per-user access controls. You can delete individual chats or sign out at any time.",
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = secondaryColor
                )
                Spacer(modifier = Modifier.height(18.dp))
            }

            AccountInfoSheetType.TERMS -> {
                Text(
                    text = "Terms of Service",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = textColor
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "By using Spark AI, you agree to use AI-generated responses and web builds responsibly. Generated content is provided as-is and should be verified for critical decisions. You retain ownership of the prompts and projects you create in Spark Builder.",
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = secondaryColor
                )
                Spacer(modifier = Modifier.height(18.dp))
            }

            null -> Unit
        }
    }
}
