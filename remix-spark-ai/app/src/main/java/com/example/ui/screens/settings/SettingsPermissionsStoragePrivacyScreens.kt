package com.example.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.assistant.AssistSettingsActivity
import com.example.assistant.AssistantPreferences
import com.example.assistant.OverlaySelfTestReport
import com.example.assistant.OverlaySelfTestRunner
import com.example.data.account.AccountDeletionManager
import com.example.data.account.AgeGroupProvider
import com.example.data.account.OwnerContextProvider
import com.example.data.account.SparkAgeGroup
import com.example.data.memory.SparkMemoryEngine
import com.example.data.notifications.NotificationPreferencesRepository
import com.example.data.security.SparkSecurityLockManager
import com.example.data.space.SpaceSearchEngine
import com.example.device.DeviceCapabilityRegistry
import com.example.device.SparkDeviceControlAccessibilityService
import com.example.ui.components.GlassPopover
import com.example.ui.components.GlassSheet
import com.example.ui.components.SparkSwitch
import com.example.ui.screens.debug.ShapeGalleryScreen
import com.example.ui.screens.main.ChatViewModel
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.AppLockTimeout
import com.example.util.BreakReminderInterval
import com.example.util.SparkAppLanguage
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.UiPrefsState
import com.example.util.glassPress
import com.example.util.sparkStrings
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AssistantPermissionsScreen(
    tokens: SparkTokens,
    isAssistantReady: Boolean,
    isScreenContextEnabled: Boolean,
    hasMicPermission: Boolean,
    hasScreenshotPermission: Boolean,
    highlightedRowKey: String?,
    onRequestMicPermission: () -> Unit,
    onRequestScreenContext: () -> Unit,
    onRequestScreenshotPermission: () -> Unit,
    onOpenCallAssistant: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCallPhone by remember {
        mutableStateOf(DeviceCapabilityRegistry.hasPermission(context, Manifest.permission.CALL_PHONE))
    }
    var hasReadContacts by remember {
        mutableStateOf(DeviceCapabilityRegistry.hasPermission(context, Manifest.permission.READ_CONTACTS))
    }
    var canWriteSettings by remember {
        mutableStateOf(DeviceCapabilityRegistry.canWriteSystemSettings(context))
    }
    var hasNotificationPolicy by remember {
        mutableStateOf(DeviceCapabilityRegistry.hasNotificationPolicyAccess(context))
    }
    var isAccessibilityActive by remember {
        mutableStateOf(SparkDeviceControlAccessibilityService.isServiceEnabled(context))
    }
    val phoneControlEnabled by DeviceCapabilityRegistry.phoneControlEnabled.collectAsState()

    val refreshPhonePerms = {
        hasCallPhone = DeviceCapabilityRegistry.hasPermission(context, Manifest.permission.CALL_PHONE)
        hasReadContacts = DeviceCapabilityRegistry.hasPermission(context, Manifest.permission.READ_CONTACTS)
        canWriteSettings = DeviceCapabilityRegistry.canWriteSystemSettings(context)
        hasNotificationPolicy = DeviceCapabilityRegistry.hasNotificationPolicyAccess(context)
        isAccessibilityActive = SparkDeviceControlAccessibilityService.isServiceEnabled(context)
        DeviceCapabilityRegistry.refreshAll(context)
    }

    LaunchedEffect(Unit) {
        DeviceCapabilityRegistry.ensureInitialized(context)
        com.example.data.callassistant.CallAssistantStore.init(context)
        refreshPhonePerms()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPhonePerms()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val callPhoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { refreshPhonePerms() }

    val contactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { refreshPhonePerms() }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_assistant_permissions"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Assistant & permissions",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                SettingsSectionCaption("ASSISTANT ACCESS", tokens)
                SettingsCard(tokens) {
                    SettingsNavRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "Spark Assistant activation",
                        valueText = if (isAssistantReady) "Active" else "Set default",
                        subtitle = if (isAssistantReady) {
                            "Active default digital assistant"
                        } else {
                            "Set Spark as your default power-button assistant"
                        },
                        rowKey = "perm_assistant",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "account_row_assistant_setup",
                        tokens = tokens,
                        onClick = {
                            try {
                                val intent = Intent(context, AssistSettingsActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                            }
                        }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Mic,
                        title = "Microphone",
                        valueText = if (hasMicPermission) "Allowed" else "Allow",
                        subtitle = "Used for voice queries and Spark Live",
                        rowKey = "perm_mic",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "account_permission_mic",
                        tokens = tokens,
                        onClick = onRequestMicPermission
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Screenshot,
                        title = "Screen context",
                        valueText = if (isScreenContextEnabled && isAssistantReady) "Allowed" else "Allow",
                        subtitle = "Lets Spark Assistant understand what's on screen",
                        rowKey = "perm_screen_context",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "account_permission_screen_context",
                        tokens = tokens,
                        onClick = onRequestScreenContext
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.PhotoLibrary,
                        title = "Screenshot access",
                        valueText = if (hasScreenshotPermission) "Allowed" else "Allow",
                        subtitle = "Detects new screenshots for instant AI actions",
                        testTag = "account_permission_screenshot",
                        tokens = tokens,
                        onClick = onRequestScreenshotPermission
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                SettingsSectionCaption("PHONE CONTROL PERMISSIONS", tokens)
                SettingsCard(tokens) {
                    SettingsToggleRow(
                        icon = Icons.Outlined.Settings,
                        title = "Phone control actions",
                        subtitle = "Allow Spark to perform approved device actions",
                        checked = phoneControlEnabled,
                        onCheckedChange = { DeviceCapabilityRegistry.setPhoneControlEnabled(context, it) },
                        tokens = tokens,
                        rowKey = "perm_phone_control",
                        highlightedRowKey = highlightedRowKey
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Phone,
                        title = "Make phone calls",
                        valueText = if (hasCallPhone) "Allowed" else "Allow",
                        tokens = tokens,
                        onClick = { callPhoneLauncher.launch(Manifest.permission.CALL_PHONE) }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Contacts,
                        title = "Read contacts",
                        valueText = if (hasReadContacts) "Allowed" else "Allow",
                        tokens = tokens,
                        onClick = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Settings,
                        title = "Modify system settings",
                        valueText = if (canWriteSettings) "Allowed" else "Grant",
                        subtitle = "Brightness & auto-rotate",
                        tokens = tokens,
                        onClick = { DeviceCapabilityRegistry.openWriteSettingsScreen(context) }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.DoNotDisturbOn,
                        title = "Do Not Disturb access",
                        valueText = if (hasNotificationPolicy) "Allowed" else "Grant",
                        tokens = tokens,
                        onClick = { DeviceCapabilityRegistry.openNotificationPolicySettings(context) }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.AccessibilityNew,
                        title = "Accessibility service",
                        valueText = if (isAccessibilityActive) "Active" else "Enable",
                        subtitle = "Lock screen & system screenshot actions",
                        tokens = tokens,
                        onClick = { DeviceCapabilityRegistry.openAccessibilitySettings(context) }
                    )
                    SettingsHairlineDivider(tokens)
                    val callAssistantCfg by com.example.data.callassistant.CallAssistantStore.config.collectAsState()
                    SettingsNavRow(
                        icon = Icons.Outlined.Phone,
                        title = "Call Assistant",
                        valueText = if (callAssistantCfg.enabled) "On" else "Off (Optional)",
                        subtitle = "Transparent AI call screening & caller rules",
                        rowKey = "call_assistant_master",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "account_row_call_assistant",
                        tokens = tokens,
                        onClick = onOpenCallAssistant
                    )
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

@Composable
internal fun SafetyWellbeingScreen(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val strings = sparkStrings()
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    LaunchedEffect(context) {
        AgeGroupProvider.refreshForCurrentUser(context)
        NotificationPreferencesRepository.initializeIfNeeded(context)
    }

    val ageState by AgeGroupProvider.state.collectAsState()
    val notifSync by NotificationPreferencesRepository.syncState.collectAsState()
    val notifSettings = notifSync.settings

    val isMinorLocked = ageState.ageGroup == SparkAgeGroup.CHILD_UNDER_13 ||
        ageState.ageGroup == SparkAgeGroup.TEEN_13_17
    val effectiveTeenSafeguards = isMinorLocked || uiPrefs.teenSafeguardsManual

    var showBreakPopover by remember { mutableStateOf(false) }
    var breakAnchor by remember { mutableStateOf<IntRect?>(null) }
    var showQuietHoursSheet by remember { mutableStateOf(false) }

    val breakValueLabel = when (uiPrefs.breakReminderInterval) {
        BreakReminderInterval.OFF -> strings.offLabel
        BreakReminderInterval.THIRTY_MIN -> strings.breakEvery30Min
        BreakReminderInterval.SIXTY_MIN -> strings.breakEvery60Min
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("settings_screen_safety_wellbeing"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSubHeader(
                    title = strings.safetyAndWellbeing,
                    tokens = tokens,
                    onBack = onBack
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    SettingsSectionCaption(
                        if (strings.language == SparkAppLanguage.HINDI) "सुरक्षा और संतुलन" else "SAFEGUARDS & HEALTHY USE",
                        tokens
                    )
                    SettingsCard(tokens) {
                        // Teen safeguards (ON & locked for minors; optional for adults)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("safety_row_teen_safeguards"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isMinorLocked) Icons.Outlined.Lock else Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (isMinorLocked) accent.linkColor(tokens.isDark) else primaryText,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.teenSafeguardsTitle,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 16.sp,
                                    color = primaryText
                                )
                                Text(
                                    text = if (isMinorLocked) strings.teenSafeguardsLockedNotice else strings.teenSafeguardsSubtitle,
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    color = secondaryText
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            SparkSwitch(
                                checked = effectiveTeenSafeguards,
                                enabled = !isMinorLocked,
                                onCheckedChange = { checked ->
                                    if (!isMinorLocked) {
                                        UiPrefs.setTeenSafeguardsManual(context, checked)
                                    }
                                },
                                modifier = Modifier.testTag("switch_teen_safeguards")
                            )
                        }

                        SettingsHairlineDivider(tokens)

                        // Break reminders (Off / Every 30 min / Every 60 min)
                        SettingsNavRow(
                            icon = Icons.Outlined.FavoriteBorder,
                            title = strings.breakRemindersTitle,
                            subtitle = strings.breakRemindersSubtitle,
                            valueText = breakValueLabel,
                            rowKey = "safety_breaks",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "safety_row_breaks",
                            tokens = tokens,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                val b = coords.boundsInWindow()
                                breakAnchor = IntRect(
                                    b.left.roundToInt(),
                                    b.top.roundToInt(),
                                    b.right.roundToInt(),
                                    b.bottom.roundToInt()
                                )
                            },
                            onClick = { showBreakPopover = true }
                        )

                        SettingsHairlineDivider(tokens)

                        // Quiet hours (shared directly with Step 11 Notifications)
                        SettingsNavRow(
                            icon = Icons.Outlined.Bedtime,
                            title = strings.quietHoursTitle,
                            subtitle = strings.quietHoursSharedSubtitle,
                            valueText = notifSettings.quietHoursSummary(),
                            rowKey = "safety_quiet_hours",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "safety_row_quiet_hours",
                            tokens = tokens,
                            onClick = { showQuietHoursSheet = true }
                        )

                        SettingsHairlineDivider(tokens)

                        SettingsNavRow(
                            icon = Icons.Outlined.VerifiedUser,
                            title = if (strings.language == SparkAppLanguage.HINDI) "पैरेंटल सेफ कंटेंट फ़िल्टर" else "Parental Safe Content Filter",
                            valueText = if (uiPrefs.parentalControlsEnabled && uiPrefs.parentalSafeMode) strings.onLabel else "Standard",
                            subtitle = if (strings.language == SparkAppLanguage.HINDI) "खाता → पैरेंटल कंट्रोल से प्रबंधित करें" else "Configure under Account → Parental controls",
                            showChevron = false,
                            tokens = tokens
                        )
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // "Need to talk to someone?" Tele-MANAS 14416 card (ACTION_DIAL only)
                    SettingsSectionCaption(
                        if (strings.language == SparkAppLanguage.HINDI) "सहायता" else "SUPPORT",
                        tokens
                    )
                    SettingsCard(tokens, modifier = Modifier.testTag("safety_telemanas_card")) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SupportAgent,
                                    contentDescription = null,
                                    tint = accent.linkColor(tokens.isDark),
                                    modifier = Modifier.size(24.dp)
                                )
                                Text(
                                    text = strings.needToTalkTitle,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                    color = primaryText
                                )
                            }
                            Text(
                                text = strings.needToTalkBody,
                                fontFamily = InterFont,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                color = secondaryText
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.fillColor(tokens.isDark))
                                    .glassPress {
                                        SparkHaptics.tick(context)
                                        try {
                                            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:14416")).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(dialIntent)
                                        } catch (_: Exception) {
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("safety_telemanas_dial_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Phone,
                                        contentDescription = null,
                                        tint = accent.onFillColor(tokens.isDark),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = strings.callTeleManasButton,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = accent.onFillColor(tokens.isDark)
                                    )
                                }
                            }
                            Text(
                                text = strings.teleManasVerifyNote,
                                fontFamily = InterFont,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = secondaryText
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(110.dp))
            }
        }

        // Break reminder interval anchored popover
        GlassPopover(
            visible = showBreakPopover,
            onDismiss = { showBreakPopover = false },
            popoverId = "safety_break_popover",
            anchorBounds = breakAnchor,
            preferAbove = false,
            width = 210.dp,
            isLightTheme = !tokens.isDark,
            testTag = "safety_break_popover"
        ) {
            BreakReminderInterval.entries.forEachIndexed { idx, interval ->
                val selected = interval == uiPrefs.breakReminderInterval
                val label = when (interval) {
                    BreakReminderInterval.OFF -> strings.offLabel
                    BreakReminderInterval.THIRTY_MIN -> strings.breakEvery30Min
                    BreakReminderInterval.SIXTY_MIN -> strings.breakEvery60Min
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            UiPrefs.setBreakReminderInterval(context, interval)
                            showBreakPopover = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("break_option_${interval.storageKey}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 15.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = accent.linkColor(tokens.isDark),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (idx < BreakReminderInterval.entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else SettingsPalette.LightBorder
                    )
                }
            }
        }

        if (showQuietHoursSheet) {
            QuietHoursRangeSheet(
                tokens = tokens,
                initialEnabled = notifSettings.quietHoursEnabled,
                initialStartMinute = notifSettings.quietStartMinute,
                initialEndMinute = notifSettings.quietEndMinute,
                onDismiss = { showQuietHoursSheet = false },
                onSave = { enabled, startMin, endMin ->
                    NotificationPreferencesRepository.updateAsync(context) { cur ->
                        cur.copy(
                            quietHoursEnabled = enabled,
                            quietStartMinute = startMin,
                            quietEndMinute = endMin
                        )
                    }
                    showQuietHoursSheet = false
                }
            )
        }
    }
}

@Composable
internal fun SecurityAndLoginScreen(
    tokens: SparkTokens,
    isGuest: Boolean,
    userEmail: String,
    highlightedRowKey: String?,
    onSignInClick: () -> Unit,
    onBack: () -> Unit,
    uiPrefs: UiPrefsState = UiPrefs.stateFlow.value,
    onSignOutClick: () -> Unit = {},
    onAccountDeleted: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = LocalSparkAccent.current
    val strings = sparkStrings()
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    LaunchedEffect(context) { SparkSecurityLockManager.ensureLoaded(context) }

    val lockedIds by SparkSecurityLockManager.lockedChatIds.collectAsState()
    val hasPassword by SparkSecurityLockManager.hasSparkPassword.collectAsState()
    val appLockEnabled by SparkSecurityLockManager.appLockEnabled.collectAsState()
    val appLockTimeout by SparkSecurityLockManager.appLockTimeout.collectAsState()
    val biometricReady = remember { SparkSecurityLockManager.canUseBiometricOrDeviceLock(context) }

    var showPasswordSheet by remember { mutableStateOf(false) }
    var showTimeoutPopover by remember { mutableStateOf(false) }
    var timeoutAnchor by remember { mutableStateOf<IntRect?>(null) }
    var appLockNotice by remember { mutableStateOf<String?>(null) }

    var showDeleteAccountSheet by remember { mutableStateOf(false) }
    var deleteConfirmInput by remember(showDeleteAccountSheet) { mutableStateOf("") }
    var isDeletingAccount by remember(showDeleteAccountSheet) { mutableStateOf(false) }
    var deleteAccountError by remember(showDeleteAccountSheet) { mutableStateOf<String?>(null) }

    val timeoutLabel = when (appLockTimeout) {
        AppLockTimeout.IMMEDIATELY -> strings.timeoutImmediately
        AppLockTimeout.ONE_MIN -> strings.timeout1Min
        AppLockTimeout.FIVE_MIN -> strings.timeout5Min
        AppLockTimeout.FIFTEEN_MIN -> strings.timeout15Min
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("settings_screen_security_login"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSubHeader(
                    title = strings.securityAndLogin,
                    tokens = tokens,
                    onBack = onBack
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    SettingsSectionCaption(
                        if (strings.language == SparkAppLanguage.HINDI) "प्रमाणीकरण" else "AUTHENTICATION",
                        tokens
                    )
                    val methods = if (isGuest) emptyList() else runCatching {
                        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.providerData.orEmpty()
                            .mapNotNull { provider ->
                                val method = when (provider.providerId) {
                                    "google.com" -> "Google"
                                    "password" -> "Email"
                                    "phone" -> "Phone"
                                    else -> return@mapNotNull null
                                }
                                val identity = provider.phoneNumber ?: provider.email ?: userEmail
                                method + "  " + com.example.ui.screens.auth.maskIdentity(identity)
                            }.distinct()
                    }.getOrDefault(emptyList())
                    SettingsCard(tokens) {
                        SettingsNavRow(
                            icon = Icons.Outlined.VerifiedUser,
                            title = strings.signedInAccountTitle,
                            valueText = if (isGuest) "Signed out" else "Signed in",
                            subtitle = if (isGuest) "Tap to sign in with Google" else methods.joinToString("\n").ifBlank { com.example.ui.screens.auth.maskIdentity(userEmail) },
                            showChevron = isGuest,
                            tokens = tokens,
                            onClick = { if (isGuest) onSignInClick() }
                        )
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    SettingsSectionCaption(
                        if (strings.language == SparkAppLanguage.HINDI) "ऐप लॉक और गोपनीयता" else "APP LOCK & PRIVACY",
                        tokens
                    )
                    SettingsCard(tokens) {
                        // App lock switch (BiometricPrompt)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Fingerprint,
                            title = strings.appLockTitle,
                            subtitle = if (!biometricReady && !hasPassword) {
                                "Set up device screen lock or a Spark password first"
                            } else {
                                strings.appLockSubtitle
                            },
                            checked = appLockEnabled,
                            onCheckedChange = { wantEnable ->
                                appLockNotice = null
                                if (!wantEnable) {
                                    SparkSecurityLockManager.setAppLockEnabled(context, false)
                                } else {
                                    val activity = context.findFragmentActivity()
                                    if (biometricReady && activity != null) {
                                        SparkSecurityLockManager.launchBiometricOrDeviceUnlock(
                                            activity = activity,
                                            title = "Enable Spark App Lock",
                                            subtitle = "Confirm with fingerprint or device screen lock",
                                            onSuccess = {
                                                SparkSecurityLockManager.setAppLockEnabled(context, true)
                                            },
                                            onError = { msg ->
                                                if (msg.isNotBlank()) appLockNotice = msg
                                            }
                                        )
                                    } else if (hasPassword) {
                                        SparkSecurityLockManager.setAppLockEnabled(context, true)
                                    } else {
                                        appLockNotice = "Set a Spark lock password or enable screen lock in Android Settings."
                                        showPasswordSheet = true
                                    }
                                }
                            },
                            tokens = tokens,
                            rowKey = "security_app_lock",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "security_row_app_lock",
                            switchTestTag = "switch_app_lock"
                        )
                        if (appLockNotice != null) {
                            Text(
                                text = appLockNotice!!,
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = SettingsPalette.DangerRed,
                                modifier = Modifier.padding(start = 56.dp, end = 18.dp, bottom = 10.dp)
                            )
                        }
                        SettingsHairlineDivider(tokens)
                        SettingsNavRow(
                            icon = Icons.Outlined.Timer,
                            title = strings.lockTimeoutTitle,
                            valueText = timeoutLabel,
                            rowKey = "security_lock_timeout",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "security_row_lock_timeout",
                            tokens = tokens,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                val b = coords.boundsInWindow()
                                timeoutAnchor = IntRect(
                                    b.left.roundToInt(),
                                    b.top.roundToInt(),
                                    b.right.roundToInt(),
                                    b.bottom.roundToInt()
                                )
                            },
                            onClick = { showTimeoutPopover = true }
                        )
                        SettingsHairlineDivider(tokens)
                        // Hide previews in recents (FLAG_SECURE)
                        SettingsToggleRow(
                            icon = Icons.Outlined.VisibilityOff,
                            title = strings.hidePreviewsTitle,
                            subtitle = strings.hidePreviewsSubtitle,
                            checked = uiPrefs.hideRecentsPreview,
                            onCheckedChange = { UiPrefs.setHideRecentsPreview(context, it) },
                            tokens = tokens,
                            rowKey = "security_hide_recents",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "security_row_hide_recents",
                            switchTestTag = "switch_hide_recents"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Shield,
                            title = if (strings.language == SparkAppLanguage.HINDI) "रीसेंट्स में निजी सत्र छिपाएं" else "Hide Private Session in recents",
                            subtitle = "Prevent screenshots and app-switcher previews during Private Sessions",
                            checked = uiPrefs.hidePrivateSessionInRecents,
                            onCheckedChange = { UiPrefs.setHidePrivateSessionInRecents(context, it) },
                            tokens = tokens,
                            rowKey = "security_hide_private_recents",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "security_row_hide_private_recents",
                            switchTestTag = "switch_hide_private_recents"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsNavRow(
                            icon = Icons.Outlined.Lock,
                            title = if (strings.language == SparkAppLanguage.HINDI) "Spark लॉक पासवर्ड" else "Spark lock password",
                            valueText = if (hasPassword) "Set" else strings.offLabel,
                            subtitle = "On-device PBKDF2 passcode fallback",
                            rowKey = "security_lock",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "security_password_row",
                            tokens = tokens,
                            onClick = { showPasswordSheet = true }
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsNavRow(
                            icon = Icons.Outlined.VerifiedUser,
                            title = if (strings.language == SparkAppLanguage.HINDI) "लॉक की गई चैट्स" else "Locked chats",
                            valueText = "${lockedIds.size}",
                            subtitle = "Manage individual chat locks from the sidebar menu",
                            showChevron = false,
                            tokens = tokens
                        )
                    }

                    if (!isGuest) {
                        Spacer(modifier = Modifier.height(22.dp))
                        SettingsSectionCaption(
                            if (strings.language == SparkAppLanguage.HINDI) "सत्र और खाता" else "SESSION & ACCOUNT",
                            tokens
                        )
                        SettingsCard(tokens) {
                            SettingsNavRow(
                                icon = Icons.AutoMirrored.Rounded.Logout,
                                title = strings.signOut,
                                showChevron = false,
                                testTag = "security_row_sign_out",
                                tokens = tokens,
                                onClick = onSignOutClick
                            )
                            SettingsHairlineDivider(tokens)
                            SettingsNavRow(
                                icon = Icons.Outlined.DeleteForever,
                                title = strings.deleteAccountTitle,
                                subtitle = strings.deleteAccountSubtitle,
                                iconTint = SettingsPalette.DangerRed,
                                titleColor = SettingsPalette.DangerRed,
                                showChevron = false,
                                rowKey = "security_delete_account",
                                highlightedRowKey = highlightedRowKey,
                                testTag = "security_row_delete_account",
                                tokens = tokens,
                                onClick = { showDeleteAccountSheet = true }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(110.dp))
            }
        }

        // Anchored Lock Timeout Popover
        GlassPopover(
            visible = showTimeoutPopover,
            onDismiss = { showTimeoutPopover = false },
            popoverId = "security_lock_timeout_popover",
            anchorBounds = timeoutAnchor,
            preferAbove = false,
            width = 210.dp,
            isLightTheme = !tokens.isDark,
            testTag = "security_lock_timeout_popover"
        ) {
            AppLockTimeout.entries.forEachIndexed { idx, option ->
                val selected = option == appLockTimeout
                val label = when (option) {
                    AppLockTimeout.IMMEDIATELY -> strings.timeoutImmediately
                    AppLockTimeout.ONE_MIN -> strings.timeout1Min
                    AppLockTimeout.FIVE_MIN -> strings.timeout5Min
                    AppLockTimeout.FIFTEEN_MIN -> strings.timeout15Min
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            SparkSecurityLockManager.setAppLockTimeout(context, option)
                            showTimeoutPopover = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("lock_timeout_option_${option.storageKey}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 15.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = accent.linkColor(tokens.isDark),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (idx < AppLockTimeout.entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else SettingsPalette.LightBorder
                    )
                }
            }
        }

        // Set/clear Spark lock password sheet
        var passwordInput by remember(showPasswordSheet) { mutableStateOf("") }
        var passwordError by remember(showPasswordSheet) { mutableStateOf<String?>(null) }

        GlassSheet(
            visible = showPasswordSheet,
            onDismiss = { showPasswordSheet = false },
            sheetId = "security_password_sheet",
            isLightTheme = !tokens.isDark
        ) {
            Text(
                text = if (hasPassword) "Manage Spark Lock Password" else "Set Spark Lock Password",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = primaryText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Stored securely on this device only using PBKDF2-HMAC-SHA256.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = secondaryText
            )
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg)
                    .border(1.dp, if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                if (passwordInput.isEmpty()) {
                    Text(
                        text = "Minimum 4 characters",
                        fontFamily = InterFont,
                        fontSize = 15.sp,
                        color = secondaryText
                    )
                }
                BasicTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it.take(32)
                        passwordError = null
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 15.sp, color = primaryText),
                    cursorBrush = SolidColor(accent.linkColor(tokens.isDark)),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (passwordError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = passwordError!!,
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = SettingsPalette.DangerRed
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.fillColor(tokens.isDark))
                    .glassPress {
                        if (SparkSecurityLockManager.setSparkPassword(context, passwordInput)) {
                            SparkHaptics.tick(context)
                            showPasswordSheet = false
                        } else {
                            passwordError = "Enter at least 4 characters."
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (hasPassword) "Update password" else "Save password",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = accent.onFillColor(tokens.isDark)
                )
            }
            if (hasPassword) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .glassPress {
                            SparkHaptics.warning(context)
                            SparkSecurityLockManager.clearSparkPassword(context)
                            showPasswordSheet = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Remove lock password",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = SettingsPalette.DangerRed
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Delete Account Confirmation + Real Google Re-auth Sheet
        GlassSheet(
            visible = showDeleteAccountSheet,
            onDismiss = { if (!isDeletingAccount) showDeleteAccountSheet = false },
            sheetId = "delete_account_confirm_sheet",
            isLightTheme = !tokens.isDark,
            testTag = "delete_account_confirm_sheet"
        ) {
            Text(
                text = strings.deleteAccountTitle,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = SettingsPalette.DangerRed
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "This permanently deletes your Spark account, cloud Firestore profile, chats, memories, schedules, and local database after confirming your Google sign-in. This action cannot be undone.",
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = secondaryText
            )
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg)
                    .border(1.dp, if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (deleteConfirmInput.isEmpty()) {
                    Text(
                        text = "Type DELETE to confirm",
                        fontFamily = InterFont,
                        fontSize = 14.5.sp,
                        color = secondaryText
                    )
                }
                BasicTextField(
                    value = deleteConfirmInput,
                    onValueChange = {
                        deleteConfirmInput = it.take(12)
                        deleteAccountError = null
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 14.5.sp, color = primaryText),
                    cursorBrush = SolidColor(SettingsPalette.DangerRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("delete_account_confirm_input")
                )
            }
            if (deleteAccountError != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = deleteAccountError!!,
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = SettingsPalette.DangerRed
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg)
                        .glassPress {
                            if (!isDeletingAccount) showDeleteAccountSheet = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = strings.cancel,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = primaryText
                    )
                }
                val canDelete = deleteConfirmInput.trim().equals("DELETE", ignoreCase = false) && !isDeletingAccount
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (canDelete) SettingsPalette.DangerRed
                            else SettingsPalette.DangerRed.copy(alpha = 0.35f)
                        )
                        .glassPress {
                            if (!canDelete) return@glassPress
                            SparkHaptics.warning(context)
                            isDeletingAccount = true
                            deleteAccountError = null
                            scope.launch {
                                when (val res = AccountDeletionManager.reauthenticateAndDeleteAccount(context)) {
                                    is AccountDeletionManager.DeletionResult.Success -> {
                                        isDeletingAccount = false
                                        showDeleteAccountSheet = false
                                        onAccountDeleted()
                                    }
                                    is AccountDeletionManager.DeletionResult.Cancelled -> {
                                        isDeletingAccount = false
                                        deleteAccountError = "Google re-authentication was cancelled."
                                    }
                                    is AccountDeletionManager.DeletionResult.Error -> {
                                        isDeletingAccount = false
                                        deleteAccountError = res.message
                                    }
                                }
                            }
                        }
                        .testTag("confirm_delete_account_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isDeletingAccount) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = strings.deleteAccountTitle,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun StorageSettingsScreen(
    tokens: SparkTokens,
    chatViewModel: ChatViewModel?,
    memoriesCount: Int,
    bookmarksCount: Int,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = LocalSparkAccent.current
    val strings = sparkStrings()
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    var chatsDbBytes by remember { mutableLongStateOf(0L) }
    var imagesMediaBytes by remember { mutableLongStateOf(0L) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var cacheClearedBanner by remember { mutableStateOf(false) }

    var showShapeGallery by remember { mutableStateOf(false) }
    var selfTestReport by remember { mutableStateOf<OverlaySelfTestReport?>(null) }

    suspend fun refreshBreakdown() {
        val (dbSize, mediaSize, tmpSize) = withContext(Dispatchers.IO) {
            val dbFile = context.getDatabasePath("spark_offline_chats.db")
            val dbTotal = computeFileSize(dbFile) +
                computeFileSize(File("${dbFile.path}-wal")) +
                computeFileSize(File("${dbFile.path}-shm"))
            val mediaTotal = computeDirSizeBytes(context.filesDir)
            val cacheTotal = computeDirSizeBytes(context.cacheDir)
            Triple(dbTotal, mediaTotal, cacheTotal)
        }
        chatsDbBytes = dbSize
        imagesMediaBytes = mediaSize
        cacheBytes = tmpSize
    }

    LaunchedEffect(context) {
        refreshBreakdown()
    }

    val totalBytes = (chatsDbBytes + imagesMediaBytes + cacheBytes).coerceAtLeast(1L)
    val dbFraction = (chatsDbBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.04f, 1f)
    val mediaFraction = (imagesMediaBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.04f, 1f)
    val cacheFraction = (cacheBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.04f, 1f)

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_storage"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = strings.storage,
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                if (cacheClearedBanner) {
                    Text(
                        text = if (strings.language == SparkAppLanguage.HINDI) "अस्थायी कैश साफ़ कर दिया गया है।" else "Temporary cache cleared.",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = accent.linkColor(tokens.isDark),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                SettingsSectionCaption(
                    if (strings.language == SparkAppLanguage.HINDI) "डिवाइस स्टोरेज विवरण" else "ON-DEVICE BREAKDOWN",
                    tokens
                )
                SettingsCard(tokens, modifier = Modifier.testTag("storage_breakdown_card")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (strings.language == SparkAppLanguage.HINDI) "कुल स्थानीय स्टोरेज" else "Total on device",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = primaryText
                            )
                            Text(
                                text = formatReadableBytes(chatsDbBytes + imagesMediaBytes + cacheBytes),
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = accent.linkColor(tokens.isDark),
                                modifier = Modifier.testTag("storage_total_bytes")
                            )
                        }
                        // Proportional 3-segment bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(dbFraction)
                                    .fillMaxSize()
                                    .background(accent.fillColor(tokens.isDark))
                            )
                            Box(
                                modifier = Modifier
                                    .weight(mediaFraction)
                                    .fillMaxSize()
                                    .background(Color(0xFF10B981))
                            )
                            Box(
                                modifier = Modifier
                                    .weight(cacheFraction)
                                    .fillMaxSize()
                                    .background(Color(0xFFF59E0B))
                            )
                        }
                    }

                    SettingsHairlineDivider(tokens, indentStartDp = 18)

                    SettingsNavRow(
                        icon = Icons.Outlined.History,
                        title = strings.storageChatsLabel,
                        valueText = formatReadableBytes(chatsDbBytes),
                        showChevron = false,
                        testTag = "storage_chats_db_row",
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.PhotoLibrary,
                        title = strings.storageImagesLabel,
                        valueText = formatReadableBytes(imagesMediaBytes),
                        showChevron = false,
                        testTag = "storage_images_media_row",
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.FolderOpen,
                        title = strings.clearCacheTitle,
                        valueText = formatReadableBytes(cacheBytes),
                        subtitle = strings.clearCacheSubtitle,
                        rowKey = "storage_cache",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "storage_clear_cache_row",
                        tokens = tokens,
                        onClick = {
                            SparkHaptics.tick(context)
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    clearCacheSubdirs(context)
                                }
                                refreshBreakdown()
                                cacheClearedBanner = true
                            }
                        }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.CleaningServices,
                        title = if (strings.language == SparkAppLanguage.HINDI) "सहेजी गई मेमोरी" else "Saved memories",
                        valueText = "$memoriesCount",
                        showChevron = false,
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Description,
                        title = if (strings.language == SparkAppLanguage.HINDI) "सहेजे गए बुकमार्क" else "Saved bookmarks",
                        valueText = "$bookmarksCount",
                        showChevron = false,
                        tokens = tokens
                    )
                }

                // Debug Storage Inspector strictly BuildConfig.DEBUG-only
                if (BuildConfig.DEBUG && chatViewModel != null) {
                    val chatCount by chatViewModel.inspectorChatCount.collectAsState()
                    val messageCount by chatViewModel.inspectorMessageCount.collectAsState()
                    val pendingCount by chatViewModel.inspectorPendingCount.collectAsState()
                    val lastSyncError by chatViewModel.inspectorLastSyncError.collectAsState()
                    val firestorePath by chatViewModel.inspectorFirestorePath.collectAsState()

                    Spacer(modifier = Modifier.height(22.dp))
                    SettingsSectionCaption("STORAGE INSPECTOR & DEBUG TOOLS (DEBUG)", tokens)
                    SettingsCard(tokens, modifier = Modifier.testTag("storage_inspector_card")) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Sync state",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = primaryText
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.softFill(tokens.isDark))
                                        .glassPress {
                                            SparkHaptics.tick(context)
                                            chatViewModel.forceSync(context)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("force_sync_button")
                                ) {
                                    Text(
                                        text = "Force sync",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = accent.linkColor(tokens.isDark)
                                    )
                                }
                            }
                            Text(
                                text = "Chats: $chatCount  •  Messages: $messageCount  •  Pending: $pendingCount",
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                color = primaryText,
                                modifier = Modifier.testTag("storage_inspector_counts")
                            )
                            Text(
                                text = "Path: $firestorePath",
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = secondaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("storage_inspector_path")
                            )
                            Text(
                                text = "Last error: ${lastSyncError ?: "None"}",
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = if (lastSyncError != null) SettingsPalette.DangerRed else secondaryText,
                                modifier = Modifier.testTag("storage_inspector_error")
                            )
                        }
                        SettingsHairlineDivider(tokens, indentStartDp = 18)
                        SettingsNavRow(
                            icon = Icons.Outlined.Settings,
                            title = "Overlay self-test",
                            valueText = if (selfTestReport?.passed == true) "PASS" else "Run 20x",
                            subtitle = "Show & dismiss ComposeOverlayHost 20 cycles",
                            testTag = "settings_overlay_self_test_row",
                            tokens = tokens,
                            onClick = {
                                selfTestReport = OverlaySelfTestRunner.runSelfTestCycles(
                                    context = context,
                                    cycles = 20,
                                    onCycleProgress = {}
                                )
                            }
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsNavRow(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "Shape Gallery & Inspector",
                            subtitle = "Inspect squircle & corner geometry",
                            testTag = "settings_shape_gallery_row",
                            tokens = tokens,
                            onClick = { showShapeGallery = true }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }

    if (showShapeGallery) {
        Dialog(
            onDismissRequest = { showShapeGallery = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            ShapeGalleryScreen(onDismiss = { showShapeGallery = false })
        }
    }
}

@Composable
internal fun PrivacyCenterScreen(
    tokens: SparkTokens,
    highlightedRowKey: String?,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
    onBack: () -> Unit,
    uiPrefs: UiPrefsState = UiPrefs.stateFlow.value,
    onOpenAssistantPermissions: () -> Unit = {},
    onOpenActivityPrivacy: () -> Unit = {},
    onOpenHistoryAndData: () -> Unit = {}
) {
    val context = LocalContext.current
    val strings = sparkStrings()
    val memoryEnabled by SparkMemoryEngine.isMemoryEnabled.collectAsState()

    val grantedCount = remember(context) {
        var count = 0
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) count++
        if (AssistantPreferences.isAssistantRoleHeld(context)) count++
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) count++
        count
    }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_privacy_center"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = strings.privacyCenter,
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                SettingsSectionCaption(
                    if (strings.language == SparkAppLanguage.HINDI) "नीतियाँ और अनुमतियाँ" else "POLICIES & PERMISSIONS",
                    tokens
                )
                SettingsCard(tokens) {
                    SettingsNavRow(
                        icon = Icons.Outlined.PrivacyTip,
                        title = strings.privacyPolicyTitle,
                        subtitle = "How Spark protects your chats, voice & account data",
                        rowKey = "privacy_policy",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "account_row_privacy",
                        tokens = tokens,
                        onClick = onOpenPrivacy
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Description,
                        title = strings.termsOfServiceTitle,
                        subtitle = "Usage guidelines & ownership",
                        testTag = "account_row_terms",
                        tokens = tokens,
                        onClick = onOpenTerms
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Security,
                        title = strings.permissionOverviewTitle,
                        valueText = "$grantedCount/3 active",
                        subtitle = "Microphone, assistant role, notifications & screen context",
                        rowKey = "privacy_permissions",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "privacy_row_permissions",
                        tokens = tokens,
                        onClick = onOpenAssistantPermissions
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = strings.activityAndPrivacyTitle,
                        subtitle = strings.activityAndPrivacySubtitle,
                        rowKey = "privacy_activity",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "privacy_row_activity_privacy",
                        tokens = tokens,
                        onClick = onOpenActivityPrivacy
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                SettingsSectionCaption(strings.dataControlsSection, tokens)
                SettingsCard(tokens) {
                    SettingsToggleRow(
                        icon = Icons.Outlined.Psychology,
                        title = if (strings.language == SparkAppLanguage.HINDI) "Spark मेमोरी" else "Spark Memory",
                        subtitle = "Remember helpful context across chats",
                        checked = memoryEnabled,
                        onCheckedChange = { SparkMemoryEngine.setMemoryEnabled(context, it) },
                        tokens = tokens,
                        switchTestTag = "privacy_switch_memory"
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsToggleRow(
                        icon = Icons.Outlined.ManageSearch,
                        title = strings.spaceSearchTitle,
                        subtitle = strings.spaceSearchSubtitle,
                        checked = uiPrefs.spaceSearchEnabled,
                        onCheckedChange = { UiPrefs.setSpaceSearchEnabled(context, it) },
                        tokens = tokens,
                        switchTestTag = "privacy_switch_space_search"
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsToggleRow(
                        icon = Icons.Outlined.Cake,
                        title = strings.shareExactAgeTitle,
                        subtitle = strings.shareExactAgeSubtitle,
                        checked = uiPrefs.shareExactAge,
                        onCheckedChange = { UiPrefs.setShareExactAge(context, it) },
                        tokens = tokens,
                        switchTestTag = "privacy_switch_exact_age"
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.History,
                        title = strings.historyAndData,
                        subtitle = "Export your data, clear chats, or wipe saved data",
                        testTag = "privacy_row_history_data",
                        tokens = tokens,
                        onClick = onOpenHistoryAndData
                    )
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

@Composable
internal fun HistoryAndDataScreen(
    tokens: SparkTokens,
    isGuest: Boolean,
    highlightedRowKey: String?,
    onBack: () -> Unit,
    chatViewModel: ChatViewModel? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = sparkStrings()
    var showClearChatsConfirm by remember { mutableStateOf(false) }
    var isClearingChats by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_history_data"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = strings.historyAndData,
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                if (statusBanner != null) {
                    Text(
                        text = statusBanner!!,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = LocalSparkAccent.current.linkColor(tokens.isDark),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                    )
                }

                SettingsSectionCaption(
                    if (strings.language == SparkAppLanguage.HINDI) "एक्सपोर्ट और डेटा नियंत्रण" else "EXPORT & DATA CONTROLS",
                    tokens
                )
                SettingsCard(tokens) {
                    SettingsNavRow(
                        icon = Icons.Outlined.Download,
                        title = strings.downloadMyDataTitle,
                        subtitle = "Export profile context, saved memories, personas & custom instructions",
                        rowKey = "data_export",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "account_row_download_data",
                        tokens = tokens,
                        onClick = {
                            val owner = OwnerContextProvider.build(context)
                            val ownerBlock = OwnerContextProvider.buildReadOnlySummaryRows(owner, false)
                                .joinToString("\n") { (k, v) -> "$k: $v" }
                            val chatCount = chatViewModel?.inspectorChatCount?.value ?: 0
                            val summary = buildString {
                                appendLine("=== Spark AI Account Profile ===")
                                appendLine(ownerBlock)
                                appendLine("Local synced chats: $chatCount")
                                appendLine()
                                append(SparkMemoryEngine.buildExportSummaryText(context))
                            }
                            try {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Spark AI Data Export")
                                    putExtra(Intent.EXTRA_TEXT, summary)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Download / Share my data").apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(chooser)
                            } catch (_: Exception) {
                            }
                        }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.CleaningServices,
                        title = strings.clearChatHistoryTitle,
                        subtitle = strings.clearChatHistorySubtitle,
                        iconTint = SettingsPalette.DangerRed,
                        titleColor = SettingsPalette.DangerRed,
                        showChevron = false,
                        rowKey = "data_clear_chats",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "account_row_clear_chat_history",
                        tokens = tokens,
                        onClick = { showClearChatsConfirm = true }
                    )
                    if (!isGuest) {
                        SettingsHairlineDivider(tokens)
                        SettingsNavRow(
                            icon = Icons.Outlined.DeleteOutline,
                            title = strings.deleteAccountDataTitle,
                            subtitle = strings.deleteAccountDataSubtitle,
                            iconTint = SettingsPalette.DangerRed,
                            titleColor = SettingsPalette.DangerRed,
                            showChevron = false,
                            rowKey = "data_delete",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "account_row_delete_account_data",
                            tokens = tokens,
                            onClick = { showDeleteConfirm = true }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }

    // Confirm Clear Chat History
    GlassSheet(
        visible = showClearChatsConfirm,
        onDismiss = { if (!isClearingChats) showClearChatsConfirm = false },
        sheetId = "clear_chat_history_confirm_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "clear_chat_history_confirm_sheet"
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val secondaryColor = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
        Text(
            text = strings.clearChatHistoryTitle + "?",
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = textColor
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "This permanently deletes all conversations from this device, Space Search index, and your cloud history.",
            fontFamily = InterFont,
            fontSize = 14.sp,
            color = secondaryColor
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg)
                    .glassPress { if (!isClearingChats) showClearChatsConfirm = false },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.cancel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = textColor
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SettingsPalette.DangerRed)
                    .glassPress {
                        if (isClearingChats) return@glassPress
                        SparkHaptics.warning(context)
                        isClearingChats = true
                        scope.launch {
                            val uid = try { Firebase.auth.currentUser?.takeIf { !it.isAnonymous }?.uid } catch (_: Exception) { null }
                            try {
                                AccountDeletionManager.clearAllChatHistory(context, uid)
                                chatViewModel?.resetChat()
                                showClearChatsConfirm = false
                                statusBanner = if (strings.language == SparkAppLanguage.HINDI) {
                                    "सभी चैट इतिहास हटा दिया गया है।"
                                } else "All chat history has been cleared."
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                showClearChatsConfirm = false
                                statusBanner = if (strings.language == SparkAppLanguage.HINDI) {
                                    "सभी चैट नहीं हट सकीं। कनेक्शन जाँचकर फिर कोशिश करें।"
                                } else "Some history could not be cleared. Check your connection and try again."
                            } finally { isClearingChats = false }
                        }
                    }
                    .testTag("confirm_clear_chat_history"),
                contentAlignment = Alignment.Center
            ) {
                if (isClearingChats) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = "Clear all",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = Color.White
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    // Confirm Delete Account Data (memories, personas, instructions, Space Search index)
    GlassSheet(
        visible = showDeleteConfirm,
        onDismiss = { showDeleteConfirm = false },
        sheetId = "delete_account_data_confirm_sheet",
        isLightTheme = !tokens.isDark
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val secondaryColor = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
        Text(
            text = "Delete account data?",
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = textColor
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "This wipes saved memories, custom personas, custom instructions, and Space Search entries from this device and your cloud profile.",
            fontFamily = InterFont,
            fontSize = 14.sp,
            color = secondaryColor
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg)
                    .glassPress { showDeleteConfirm = false },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.cancel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = textColor
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SettingsPalette.DangerRed)
                    .glassPress {
                        SparkHaptics.warning(context)
                        val uid = try { Firebase.auth.currentUser?.uid } catch (_: Exception) { null }
                        SparkMemoryEngine.wipeAllUserData(context, uid)
                        SpaceSearchEngine.clearAllForUserAsync(context, uid ?: "local_spark_user")
                        statusBanner = if (strings.language == SparkAppLanguage.HINDI) {
                            "सहेजी गई मेमोरी, कस्टम पर्सोना और निर्देश हटा दिए गए हैं।"
                        } else {
                            "Saved memories, custom personas & instructions have been cleared."
                        }
                        showDeleteConfirm = false
                    }
                    .testTag("confirm_delete_account_data"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Delete",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = Color.White
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? FragmentActivity
}

private fun computeFileSize(file: File?): Long {
    if (file == null || !file.exists() || !file.isFile) return 0L
    return runCatching { file.length() }.getOrDefault(0L)
}

private fun computeDirSizeBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    if (dir.isFile) return dir.length()
    var sum = 0L
    dir.listFiles()?.forEach { child ->
        sum += computeDirSizeBytes(child)
    }
    return sum
}

private fun clearCacheSubdirs(context: Context) {
    val subdirs = listOf(
        "spark_attachments",
        "camera_captures",
        "screenshots",
        "tts",
        "exports",
        "image_cache",
        "coil_cache",
        "http_cache"
    )
    subdirs.forEach { name ->
        runCatching {
            File(context.cacheDir, name).deleteRecursively()
        }
    }
}

private fun formatReadableBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.1f MB", mb)
}
