package com.example.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.notifications.NotificationDeliveryMode
import com.example.data.notifications.NotificationPreferencesRepository
import com.example.data.notifications.NotificationSettings
import com.example.data.notifications.SparkNotificationCategory
import com.example.data.notifications.SparkNotificationCenter
import com.example.ui.components.GlassPopover
import com.example.ui.components.GlassSheet
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefsState
import com.example.util.glassPress
import kotlin.math.roundToInt

/**
 * Step 11: ChatGPT-style Notifications settings screen with real NotificationChannels,
 * anchored glass popups per category (Push + in-app / In-app only / Off), Mute all,
 * Quiet hours range picker, Personalized tip time picker, Android 13+ permission explainer,
 * and debug-only per-category "Send test" triggers.
 */
@Composable
internal fun NotificationsSettingsContent(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = LocalSparkAccent.current

    LaunchedEffect(context) {
        NotificationPreferencesRepository.initializeIfNeeded(context)
        SparkNotificationCenter.ensureAllChannels(context)
    }

    val syncState by NotificationPreferencesRepository.syncState.collectAsStateWithLifecycle()
    val settings = syncState.settings

    var permissionRefreshTick by remember { mutableIntStateOf(0) }
    var isPushGranted by remember(permissionRefreshTick) {
        mutableStateOf(SparkNotificationCenter.isPostNotificationsGranted(context))
    }
    var userDeniedPermission by remember { mutableStateOf(false) }
    var showPermissionExplainer by remember { mutableStateOf(false) }
    var showQuietHoursSheet by remember { mutableStateOf(false) }
    var showDailyTipTimeSheet by remember { mutableStateOf(false) }

    var activePopoverCategory by remember { mutableStateOf<SparkNotificationCategory?>(null) }
    val rowBoundsByCategory = remember { mutableStateMapOf<SparkNotificationCategory, IntRect>() }

    // Re-sync OS notification & channel state whenever returning from Android System Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isPushGranted = SparkNotificationCenter.isPostNotificationsGranted(context)
                if (isPushGranted) {
                    userDeniedPermission = false
                }
                permissionRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        isPushGranted = granted || SparkNotificationCenter.isPostNotificationsGranted(context)
        userDeniedPermission = !isPushGranted
        permissionRefreshTick++
    }

    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val chevronColor = if (tokens.isDark) tokens.tertiary else SettingsPalette.LightChevron
    val accentColor = accent.linkColor(tokens.isDark)

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_notifications"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Notifications",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(14.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                // Android 13+ / OS Push Permission Banner
                AnimatedVisibility(
                    visible = !isPushGranted,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(180))
                ) {
                    Column {
                        NotificationPermissionBannerCard(
                            tokens = tokens,
                            isDenied = userDeniedPermission,
                            onRequestClick = {
                                SparkHaptics.tick(context)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !userDeniedPermission) {
                                    showPermissionExplainer = true
                                } else {
                                    openAppNotificationSettings(context)
                                }
                            },
                            onOpenSettingsClick = {
                                SparkHaptics.tick(context)
                                openAppNotificationSettings(context)
                            }
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }

                // Top controls card: Mute all + Quiet hours
                SettingsSectionCaption("CONTROLS", tokens)
                SettingsCard(tokens) {
                    SettingsToggleRow(
                        icon = Icons.Outlined.NotificationsOff,
                        title = "Mute all",
                        subtitle = if (settings.muteAll) "All push and in-app alerts paused" else "Silence all Spark notifications",
                        checked = settings.muteAll,
                        onCheckedChange = { muted ->
                            NotificationPreferencesRepository.updateAsync(context) { cur ->
                                cur.copy(muteAll = muted)
                            }
                        },
                        tokens = tokens,
                        rowKey = "notif_master",
                        highlightedRowKey = highlightedRowKey,
                        rowTestTag = "notif_mute_all_row",
                        switchTestTag = "switch_notif_mute_all"
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Bedtime,
                        title = "Quiet hours",
                        valueText = settings.quietHoursSummary(),
                        subtitle = if (settings.quietHoursEnabled) {
                            "Notifications pause during this window"
                        } else {
                            "Silence alerts overnight or while resting"
                        },
                        tokens = tokens,
                        rowKey = "notif_quiet_hours",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "notif_quiet_hours_row",
                        onClick = { showQuietHoursSheet = true }
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                // ChatGPT-style single rounded card for all real notification categories
                SettingsSectionCaption("CATEGORIES", tokens)
                SettingsCard(
                    tokens = tokens,
                    modifier = Modifier.alpha(if (settings.muteAll) 0.56f else 1f)
                ) {
                    SparkNotificationCategory.entries.forEachIndexed { index, category ->
                        val mode = settings.modeFor(category)
                        val systemBlocked = remember(permissionRefreshTick, category) {
                            SparkNotificationCenter.isSystemChannelBlocked(context, category)
                        }
                        val effectiveValue = when {
                            settings.muteAll -> "Muted"
                            systemBlocked && mode.allowsPush -> "Muted in OS"
                            else -> mode.label
                        }
                        val subtitleText = when (category) {
                            SparkNotificationCategory.PERSONALIZED_TIPS -> {
                                if (!uiPrefs.memoryEnabled) {
                                    "Skipped while Spark Memory is off"
                                } else {
                                    "Daily at ${settings.dailyTipTimeLabel()} · requires Memory"
                                }
                            }
                            else -> category.subtitle
                        }
                        val isHighlighted = highlightedRowKey == "notif_cat_${category.firestoreField}"
                        val highlightBg by animateColorAsState(
                            targetValue = if (isHighlighted) accent.softFill(tokens.isDark) else Color.Transparent,
                            animationSpec = tween(260),
                            label = "notif_cat_highlight"
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .background(highlightBg)
                                .onGloballyPositioned { coords ->
                                    val r = coords.boundsInWindow()
                                    rowBoundsByCategory[category] = IntRect(
                                        left = r.left.roundToInt(),
                                        top = r.top.roundToInt(),
                                        right = r.right.roundToInt(),
                                        bottom = r.bottom.roundToInt()
                                    )
                                }
                                .glassPress(
                                    pressedScale = 0.985f,
                                    onClick = {
                                        SparkHaptics.tick(context)
                                        activePopoverCategory = category
                                    }
                                )
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    contentDescription = "${category.title}, $effectiveValue"
                                }
                                .testTag("notif_category_row_${category.firestoreField}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = categoryIcon(category),
                                contentDescription = null,
                                tint = primaryText,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = category.title,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 16.sp,
                                    lineHeight = 20.sp,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleText,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    color = secondaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = effectiveValue,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 14.sp,
                                color = if (systemBlocked && mode.allowsPush) SettingsPalette.DangerRed else secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = chevronColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (index < SparkNotificationCategory.entries.lastIndex) {
                            SettingsHairlineDivider(tokens)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Sync note & OS notification settings shortcut
                Text(
                    text = "Push notifications sync with Android system channels. When Spark is open, enabled alerts appear as a top banner.",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = secondaryText,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )

                if (isPushGranted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Manage system notification channels",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = accentColor,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                openAppNotificationSettings(context)
                            }
                            .padding(vertical = 4.dp)
                            .testTag("notif_open_system_channels")
                    )
                }

                syncState.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = err,
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = SettingsPalette.DangerRed,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(110.dp))
        }
    }

    // Anchored glass popup springing from the tapped category row
    val currentPopoverCat = activePopoverCategory
    if (currentPopoverCat != null) {
        val currentMode = settings.modeFor(currentPopoverCat)
        val channelBlocked = SparkNotificationCenter.isSystemChannelBlocked(context, currentPopoverCat)
        NotificationCategoryDeliveryPopover(
            visible = true,
            category = currentPopoverCat,
            anchorBounds = rowBoundsByCategory[currentPopoverCat],
            currentMode = currentMode,
            dailyTipTimeLabel = settings.dailyTipTimeLabel(),
            isSystemChannelBlocked = channelBlocked,
            isDark = tokens.isDark,
            onSelectMode = { chosen ->
                NotificationPreferencesRepository.updateAsync(context) { cur ->
                    cur.withCategoryMode(currentPopoverCat, chosen)
                }
                if (chosen.allowsPush && !isPushGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    showPermissionExplainer = true
                }
            },
            onPickTipTime = {
                activePopoverCategory = null
                showDailyTipTimeSheet = true
            },
            onOpenSystemChannel = {
                activePopoverCategory = null
                openChannelNotificationSettings(context, currentPopoverCat.channelId)
            },
            onSendDebugBannerTest = {
                SparkNotificationCenter.sendDebugTestNotification(
                    context = context,
                    category = currentPopoverCat,
                    asSystemPush = false
                )
            },
            onSendDebugPushTest = {
                SparkNotificationCenter.sendDebugTestNotification(
                    context = context,
                    category = currentPopoverCat,
                    asSystemPush = true
                )
            },
            onDismiss = { activePopoverCategory = null }
        )
    }

    // Android 13+ POST_NOTIFICATIONS Explainer Sheet (always shown BEFORE system request)
    if (showPermissionExplainer) {
        NotificationPermissionExplainerSheet(
            tokens = tokens,
            onDismiss = { showPermissionExplainer = false },
            onContinue = {
                showPermissionExplainer = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openAppNotificationSettings(context)
                }
            }
        )
    }

    // Quiet Hours Time Range Picker Sheet
    if (showQuietHoursSheet) {
        QuietHoursRangeSheet(
            tokens = tokens,
            initialEnabled = settings.quietHoursEnabled,
            initialStartMinute = settings.quietStartMinute,
            initialEndMinute = settings.quietEndMinute,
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

    // Daily Personalized Tip Time Picker Sheet
    if (showDailyTipTimeSheet) {
        DailyTipTimeSheet(
            tokens = tokens,
            initialMinuteOfDay = settings.dailyTipMinute,
            memoryEnabled = uiPrefs.memoryEnabled,
            onDismiss = { showDailyTipTimeSheet = false },
            onSave = { chosenMin ->
                NotificationPreferencesRepository.updateAsync(context) { cur ->
                    cur.copy(dailyTipMinute = chosenMin)
                }
                showDailyTipTimeSheet = false
            }
        )
    }
}

private fun categoryIcon(category: SparkNotificationCategory): ImageVector = when (category) {
    SparkNotificationCategory.SCHEDULES -> Icons.Outlined.Schedule
    SparkNotificationCategory.SPARK_AGENT -> Icons.Outlined.SmartToy
    SparkNotificationCategory.RESPONSES -> Icons.Outlined.ChatBubbleOutline
    SparkNotificationCategory.TASKS -> Icons.Outlined.Timer
    SparkNotificationCategory.PERSONALIZED_TIPS -> Icons.Outlined.Lightbulb
    SparkNotificationCategory.USAGE -> Icons.Outlined.Insights
    SparkNotificationCategory.PROJECTS -> Icons.Outlined.FolderOpen
}

@Composable
private fun NotificationPermissionBannerCard(
    tokens: SparkTokens,
    isDenied: Boolean,
    onRequestClick: () -> Unit,
    onOpenSettingsClick: () -> Unit
) {
    val accent = LocalSparkAccent.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.linkColor(tokens.isDark)

    SettingsCard(tokens = tokens, modifier = Modifier.testTag("notif_permission_banner")) {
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
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.softFill(tokens.isDark)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isDenied) "Push notifications are off" else "Turn on push notifications",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = primaryText
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isDenied) {
                            "Permission was denied. Open system settings to allow background alerts."
                        } else {
                            "Get notified when scheduled tasks finish or long replies complete in the background."
                        },
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = secondaryText
                    )
                }
            }

            Button(
                onClick = if (isDenied) onOpenSettingsClick else onRequestClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.swatchColor(tokens.isDark),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag(if (isDenied) "notif_open_settings_btn" else "notif_enable_push_btn")
            ) {
                Text(
                    text = if (isDenied) "Open settings" else "Enable notifications",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun NotificationCategoryDeliveryPopover(
    visible: Boolean,
    category: SparkNotificationCategory,
    anchorBounds: IntRect?,
    currentMode: NotificationDeliveryMode,
    dailyTipTimeLabel: String,
    isSystemChannelBlocked: Boolean,
    isDark: Boolean,
    onSelectMode: (NotificationDeliveryMode) -> Unit,
    onPickTipTime: () -> Unit,
    onOpenSystemChannel: () -> Unit,
    onSendDebugBannerTest: () -> Unit,
    onSendDebugPushTest: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val primaryText = if (isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (isDark) Color.White.copy(alpha = 0.68f) else SettingsPalette.LightSecondary
    val checkColor = accent.linkColor(isDark)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else SettingsPalette.LightBorder

    GlassPopover(
        visible = visible,
        onDismiss = onDismiss,
        popoverId = "notif_category_popover_${category.firestoreField}",
        anchorBounds = anchorBounds,
        preferAbove = false,
        width = 248.dp,
        isLightTheme = !isDark,
        testTag = "notif_category_popover_${category.firestoreField}"
    ) {
        NotificationDeliveryMode.entries.forEachIndexed { idx, option ->
            val selected = option == currentMode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onSelectMode(option)
                        onDismiss()
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp)
                    .testTag("notif_mode_${option.wireId}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = option.label,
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
                        tint = checkColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (idx < NotificationDeliveryMode.entries.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            }
        }

        if (category == SparkNotificationCategory.PERSONALIZED_TIPS) {
            HorizontalDivider(thickness = 0.75.dp, color = dividerColor)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onPickTipTime()
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp)
                    .testTag("notif_pick_tip_time_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Tip time",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = primaryText,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = dailyTipTimeLabel,
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    color = checkColor
                )
            }
        }

        if (isSystemChannelBlocked) {
            HorizontalDivider(thickness = 0.75.dp, color = dividerColor)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onOpenSystemChannel()
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp)
                    .testTag("notif_open_channel_settings_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = SettingsPalette.DangerRed,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Unmute in Android settings",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = SettingsPalette.DangerRed
                )
            }
        }

        // Debug-build-only "Send test" action per category (never rendered in release builds)
        if (BuildConfig.DEBUG) {
            HorizontalDivider(thickness = 0.75.dp, color = dividerColor)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onDismiss()
                        onSendDebugBannerTest()
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("notif_debug_test_banner_${category.firestoreField}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = checkColor,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Send test (in-app)",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = checkColor
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onDismiss()
                        onSendDebugPushTest()
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("notif_debug_test_push_${category.firestoreField}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Send test (system push)",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = secondaryText
                )
            }
        }
    }
}

@Composable
private fun NotificationPermissionExplainerSheet(
    tokens: SparkTokens,
    onDismiss: () -> Unit,
    onContinue: () -> Unit
) {
    val accent = LocalSparkAccent.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.linkColor(tokens.isDark)

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 16.dp)
                .navigationBarsPadding()
                .testTag("notif_permission_explainer_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accent.softFill(tokens.isDark)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "Allow Spark notifications?",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = primaryText
            )
            Text(
                text = "Spark uses notifications only for real events you choose: schedule reminders, completed background responses, Spark Agent approvals, Modes timers, usage limits, and optional daily tips.",
                fontFamily = InterFont,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = secondaryText
            )
            Text(
                text = "No marketing alerts. You can control every category individually at any time.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onContinue,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.swatchColor(tokens.isDark),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .testTag("notif_explainer_continue_btn")
            ) {
                Text(
                    text = "Continue",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (tokens.isDark) Color.White.copy(alpha = 0.16f) else SettingsPalette.LightBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("notif_explainer_not_now_btn")
            ) {
                Text(
                    text = "Not now",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = primaryText
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuietHoursRangeSheet(
    tokens: SparkTokens,
    initialEnabled: Boolean,
    initialStartMinute: Int,
    initialEndMinute: Int,
    onDismiss: () -> Unit,
    onSave: (Boolean, Int, Int) -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.linkColor(tokens.isDark)

    var enabled by remember { mutableStateOf(initialEnabled) }
    var startMinute by remember { mutableIntStateOf(initialStartMinute) }
    var endMinute by remember { mutableIntStateOf(initialEndMinute) }

    val presets = remember {
        listOf(
            Triple("10 PM – 7 AM", 22 * 60, 7 * 60),
            Triple("11 PM – 7 AM", 23 * 60, 7 * 60),
            Triple("9 PM – 6:30 AM", 21 * 60, 6 * 60 + 30)
        )
    }

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 16.dp)
                .navigationBarsPadding()
                .testTag("notif_quiet_hours_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Quiet hours",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = primaryText
            )
            Text(
                text = "Pause both push notifications and in-app banners during your chosen window.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryText
            )

            SettingsCard(tokens) {
                SettingsToggleRow(
                    icon = Icons.Outlined.Bedtime,
                    title = "Enable quiet hours",
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    tokens = tokens,
                    switchTestTag = "switch_quiet_hours_enabled"
                )
            }

            if (enabled) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (label, pStart, pEnd) ->
                        val selected = startMinute == pStart && endMinute == pEnd
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) accent.softFill(tokens.isDark) else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (selected) accentColor else if (tokens.isDark) Color.White.copy(alpha = 0.16f) else SettingsPalette.LightBorder
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    startMinute = pStart
                                    endMinute = pEnd
                                }
                        ) {
                            Text(
                                text = label,
                                fontFamily = InterFont,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.sp,
                                color = if (selected) accentColor else primaryText,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                MinuteStepperRow(
                    label = "Starts",
                    minuteOfDay = startMinute,
                    tokens = tokens,
                    onChange = { startMinute = it },
                    testTagPrefix = "quiet_start"
                )
                MinuteStepperRow(
                    label = "Ends",
                    minuteOfDay = endMinute,
                    tokens = tokens,
                    onChange = { endMinute = it },
                    testTagPrefix = "quiet_end"
                )
            }

            Button(
                onClick = {
                    SparkHaptics.tick(context)
                    onSave(enabled, startMinute, endMinute)
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.swatchColor(tokens.isDark),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .testTag("notif_quiet_hours_save_btn")
            ) {
                Text(
                    text = "Save",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyTipTimeSheet(
    tokens: SparkTokens,
    initialMinuteOfDay: Int,
    memoryEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.linkColor(tokens.isDark)

    var selectedMinute by remember { mutableIntStateOf(initialMinuteOfDay) }
    val presets = remember {
        listOf(
            "8:00 AM" to 8 * 60,
            "9:00 AM" to 9 * 60,
            "12:30 PM" to 12 * 60 + 30,
            "6:00 PM" to 18 * 60
        )
    }

    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 16.dp)
                .navigationBarsPadding()
                .testTag("notif_daily_tip_time_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Daily personalized tip time",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = primaryText
            )
            Text(
                text = if (memoryEnabled) {
                    "Spark writes one short AI tip each day based on your saved memories."
                } else {
                    "Spark Memory is currently off — daily tips will be skipped until you re-enable Memory."
                },
                fontFamily = InterFont,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryText
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (label, min) ->
                    val selected = selectedMinute == min
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) accent.softFill(tokens.isDark) else Color.Transparent,
                        border = BorderStroke(
                            1.dp,
                            if (selected) accentColor else if (tokens.isDark) Color.White.copy(alpha = 0.16f) else SettingsPalette.LightBorder
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                selectedMinute = min
                            }
                    ) {
                        Text(
                            text = label,
                            fontFamily = InterFont,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 13.sp,
                            color = if (selected) accentColor else primaryText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            MinuteStepperRow(
                label = "Delivery time",
                minuteOfDay = selectedMinute,
                tokens = tokens,
                onChange = { selectedMinute = it },
                testTagPrefix = "daily_tip_time"
            )

            Button(
                onClick = {
                    SparkHaptics.tick(context)
                    onSave(selectedMinute)
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.swatchColor(tokens.isDark),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .testTag("notif_daily_tip_save_btn")
            ) {
                Text(
                    text = "Save time",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun MinuteStepperRow(
    label: String,
    minuteOfDay: Int,
    tokens: SparkTokens,
    onChange: (Int) -> Unit,
    testTagPrefix: String
) {
    val context = LocalContext.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val cardBg = if (tokens.isDark) Color(0xFF141417) else Color(0xFFF5F5F7)
    val borderColor = if (tokens.isDark) Color(0xFF242428) else SettingsPalette.LightBorder

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            color = primaryText,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable {
                    SparkHaptics.tick(context)
                    onChange((minuteOfDay - 30 + 1440) % 1440)
                }
                .testTag("${testTagPrefix}_minus"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = "Earlier by 30 minutes",
                tint = primaryText,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = NotificationSettings.formatMinuteOfDay(minuteOfDay),
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = primaryText,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable {
                    SparkHaptics.tick(context)
                    onChange((minuteOfDay + 30) % 1440)
                }
                .testTag("${testTagPrefix}_plus"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Later by 30 minutes",
                tint = primaryText,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun openAppNotificationSettings(context: Context) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

private fun openChannelNotificationSettings(context: Context, channelId: String) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
        openAppNotificationSettings(context)
    }
}
