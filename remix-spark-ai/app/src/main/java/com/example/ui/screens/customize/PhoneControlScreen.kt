package com.example.ui.screens.customize

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.customize.SparkContactsResolver
import com.example.device.CapabilityRuntimeStatus
import com.example.device.DeviceCapabilityRegistry
import com.example.device.MissingPermissionType
import com.example.device.PermissionTier
import com.example.device.SparkDeviceControlAccessibilityService
import com.example.ui.components.SparkBackButton
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics

/**
 * Pure Light iOS-inspired Customize -> Phone control screen.
 * Displays the master Phone Control switch and categorized real Android device capabilities
 * with live verified readiness / OS state readouts and working Grant/Enable actions.
 */
@Composable
fun PhoneControlScreen(
    onBack: () -> Unit,
    onOpenActivityPrivacy: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    CustomizeFrameMonitorEffect()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val phoneControlEnabled by DeviceCapabilityRegistry.phoneControlEnabled.collectAsStateWithLifecycle()
    val statuses by DeviceCapabilityRegistry.statuses.collectAsStateWithLifecycle()

    var showAccessibilityDisclosure by remember { mutableStateOf(false) }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        DeviceCapabilityRegistry.refreshAll(context)
        SparkContactsResolver.refreshState(context)
    }

    LaunchedEffect(context) {
        DeviceCapabilityRegistry.ensureInitialized(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                DeviceCapabilityRegistry.refreshAll(context)
                SparkContactsResolver.refreshState(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readyNowCount = remember(statuses) { statuses.count { it.isSupported && it.isReady } }
    val supportedCount = remember(statuses) { statuses.count { it.isSupported } }
    val accessibilityActive = remember(statuses) {
        SparkDeviceControlAccessibilityService.isServiceEnabled(context)
    }

    val tier1Items = remember(statuses) {
        statuses.filter { it.spec.tier == PermissionTier.NONE }
    }
    val tier2Items = remember(statuses) {
        statuses.filter { it.spec.tier == PermissionTier.RUNTIME_OR_SPECIAL }
    }
    val tier3Items = remember(statuses) {
        statuses.filter { it.spec.tier == PermissionTier.ACCESSIBILITY }
    }

    fun handleGrantAction(status: CapabilityRuntimeStatus) {
        SparkHaptics.tick(context)
        when (status.spec.id) {
            "call" -> {
                runtimePermissionLauncher.launch(
                    arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
                )
            }
            "ringer" -> {
                if (!DeviceCapabilityRegistry.hasNotificationPolicyAccess(context)) {
                    DeviceCapabilityRegistry.openNotificationPolicySettings(context)
                } else {
                    DeviceCapabilityRegistry.refreshAll(context)
                }
            }
            else -> when (status.spec.permissionType) {
                MissingPermissionType.CALL_PHONE -> {
                    runtimePermissionLauncher.launch(
                        arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
                    )
                }
                MissingPermissionType.READ_CONTACTS -> {
                    runtimePermissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                }
                MissingPermissionType.WRITE_SETTINGS -> {
                    DeviceCapabilityRegistry.openWriteSettingsScreen(context)
                }
                MissingPermissionType.NOTIFICATION_POLICY -> {
                    DeviceCapabilityRegistry.openNotificationPolicySettings(context)
                }
                MissingPermissionType.ACCESSIBILITY_SERVICE -> {
                    showAccessibilityDisclosure = true
                }
                MissingPermissionType.NONE -> {
                    DeviceCapabilityRegistry.refreshAll(context)
                }
            }
        }
    }

    CustomizePredictiveBackWrapper(onBack = onBack, modifier = modifier) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CustomizeColors.GroupedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("phone_control_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 10.dp)
        ) {
            SparkBackButton(
                onClick = onBack,
                contentDescription = "Back",
                testTag = "phone_control_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )

            Text(
                text = "Phone control",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    letterSpacing = (-0.25).sp,
                    color = CustomizeColors.PrimaryText
                ),
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("phone_control_title")
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "header") {
                DetailHeaderCard(
                    icon = Icons.Rounded.PhoneAndroid,
                    iconTint = CustomizeColors.IconPhoneControl,
                    title = "AI Phone Control",
                    statusLabel = if (phoneControlEnabled) {
                        "$readyNowCount of $supportedCount ready"
                    } else {
                        "Paused"
                    },
                    statusTint = if (phoneControlEnabled) {
                        CustomizeColors.IconPhoneControl
                    } else {
                        CustomizeColors.SecondaryText
                    },
                    description = "Let Spark control real device settings, launch apps, place calls, and check hardware state from typed chat, Live Voice, and Spark Everywhere."
                )
            }

            item(key = "master_switch") {
                CustomizeCard(
                    rows = listOf(
                        {
                            SparkSwitchRow(
                                title = "Allow phone control",
                                subtitle = if (phoneControlEnabled) {
                                    "Active across chat, Live voice, and Spark Everywhere"
                                } else {
                                    "Turn on to allow device control tools"
                                },
                                checked = phoneControlEnabled,
                                onCheckedChange = { enabled ->
                                    DeviceCapabilityRegistry.setPhoneControlEnabled(context, enabled)
                                },
                                icon = Icons.Rounded.PhoneAndroid,
                                iconTint = CustomizeColors.IconPhoneControl,
                                testTag = "phone_control_master_switch"
                            )
                        },
                        {
                            CustomizeRow(
                                icon = androidx.compose.material.icons.Icons.Rounded.History,
                                iconTint = CustomizeColors.IconActivityPrivacy,
                                title = "Activity & privacy",
                                valueText = "Log & Undo",
                                onClick = onOpenActivityPrivacy,
                                testTag = "phone_control_activity_privacy_row"
                            )
                        }
                    )
                )
            }

            if (tier1Items.isNotEmpty()) {
                item(key = "tier1_header") {
                    CapabilitySectionHeader(
                        title = "Ready now · No extra permission",
                        subtitle = "Direct Android APIs and system intents"
                    )
                }
                item(key = "tier1_card") {
                    CapabilityGroupCard(
                        items = tier1Items,
                        masterEnabled = phoneControlEnabled,
                        onGrantClick = ::handleGrantAction,
                        cardTestTag = "phone_control_tier1_card"
                    )
                }
            }

            if (tier2Items.isNotEmpty()) {
                item(key = "tier2_header") {
                    CapabilitySectionHeader(
                        title = "Runtime & special permissions",
                        subtitle = "Calls, brightness, rotation, sound, and Do Not Disturb"
                    )
                }
                item(key = "tier2_card") {
                    CapabilityGroupCard(
                        items = tier2Items,
                        masterEnabled = phoneControlEnabled,
                        onGrantClick = ::handleGrantAction,
                        cardTestTag = "phone_control_tier2_card"
                    )
                }
            }

            if (tier3Items.isNotEmpty()) {
                item(key = "tier3_header") {
                    CapabilitySectionHeader(
                        title = "Quick Settings & screen",
                        subtitle = if (accessibilityActive) {
                            "Accessibility Service is active"
                        } else {
                            "Requires optional Accessibility Service"
                        }
                    )
                }
                if (!accessibilityActive) {
                    item(key = "tier3_enable_banner") {
                        AccessibilityQuickBanner(
                            enabled = phoneControlEnabled,
                            onEnableClick = {
                                SparkHaptics.tick(context)
                                showAccessibilityDisclosure = true
                            },
                            onAppInfoClick = {
                                SparkHaptics.tick(context)
                                openAppInfoSettings(context)
                            }
                        )
                    }
                }
                item(key = "tier3_card") {
                    CapabilityGroupCard(
                        items = tier3Items,
                        masterEnabled = phoneControlEnabled,
                        onGrantClick = ::handleGrantAction,
                        cardTestTag = "phone_control_tier3_card"
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
    }

    if (showAccessibilityDisclosure) {
        AccessibilityDisclosureDialog(
            onDismiss = { showAccessibilityDisclosure = false },
            onContinueToSettings = {
                showAccessibilityDisclosure = false
                DeviceCapabilityRegistry.openAccessibilitySettings(context)
            }
        )
    }
}

@Composable
private fun CapabilitySectionHeader(
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier.padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = CustomizeColors.PrimaryText
            )
        )
        Text(
            text = subtitle,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 12.5.sp,
                color = CustomizeColors.SecondaryText
            )
        )
    }
}

@Composable
private fun AccessibilityQuickBanner(
    enabled: Boolean,
    onEnableClick: () -> Unit,
    onAppInfoClick: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .shadow(
                elevation = 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(CustomizeColors.CardBg, shape)
            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CustomizeColors.SparkBlue.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccessibilityNew,
                    contentDescription = null,
                    tint = CustomizeColors.SparkBlue,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Quick Settings & Global Screen Actions",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = CustomizeColors.PrimaryText
                    )
                )
                Text(
                    text = "Only toggles the tiles you ask for and triggers screenshot/lock screen. Never reads screen content.",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = CustomizeColors.SecondaryText
                    )
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onEnableClick,
                enabled = enabled,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CustomizeColors.PrimaryText,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("phone_control_enable_accessibility_button")
            ) {
                Text(
                    text = "Enable Accessibility",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp
                    )
                )
            }

            Button(
                onClick = onAppInfoClick,
                enabled = enabled,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CustomizeColors.GroupedBg,
                    contentColor = CustomizeColors.PrimaryText
                ),
                border = BorderStroke(0.75.dp, CustomizeColors.HairlineBorder),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("phone_control_app_info_button")
            ) {
                Text(
                    text = "App info",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun CapabilityGroupCard(
    items: List<CapabilityRuntimeStatus>,
    masterEnabled: Boolean,
    onGrantClick: (CapabilityRuntimeStatus) -> Unit,
    cardTestTag: String
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (masterEnabled) 1f else 0.52f }
            .shadow(
                elevation = 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(CustomizeColors.CardBg, shape)
            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
            .testTag(cardTestTag)
    ) {
        items.forEachIndexed { index, status ->
            CapabilityStatusRow(
                status = status,
                masterEnabled = masterEnabled,
                onGrantClick = { onGrantClick(status) }
            )
            if (index < items.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                    thickness = 0.75.dp,
                    color = CustomizeColors.HairlineBorder
                )
            }
        }
    }
}

@Composable
private fun CapabilityStatusRow(
    status: CapabilityRuntimeStatus,
    masterEnabled: Boolean,
    onGrantClick: () -> Unit
) {
    val (icon, iconTint) = capabilityIconAndTint(status.spec.id)
    val needsGrant = status.isSupported &&
        !status.isReady &&
        status.spec.permissionType != MissingPermissionType.NONE

    val badgeText = when {
        !status.isSupported -> "Unsupported"
        needsGrant -> status.verifiedState.summaryText.takeIf { it.isNotBlank() && it != "Off" } ?: "Permission needed"
        else -> {
            val verified = status.verifiedState.summaryText.trim()
            if (verified.isNotEmpty() && !verified.equals("Ready", ignoreCase = true)) {
                "✓ $verified"
            } else {
                "✓ Ready"
            }
        }
    }

    val badgeBg = when {
        !status.isSupported -> CustomizeColors.GroupedBg
        needsGrant -> CustomizeColors.SparkBlue.copy(alpha = 0.11f)
        else -> Color(0xFF34C759).copy(alpha = 0.12f)
    }

    val badgeFg = when {
        !status.isSupported -> CustomizeColors.SecondaryText
        needsGrant -> CustomizeColors.SparkBlue
        else -> Color(0xFF1F9D48)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("phone_control_row_${status.spec.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = status.spec.title,
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    color = CustomizeColors.PrimaryText
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = status.spec.description,
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.5.sp,
                    lineHeight = 16.5.sp,
                    color = CustomizeColors.SecondaryText
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (needsGrant) {
            Button(
                onClick = onGrantClick,
                enabled = masterEnabled,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CustomizeColors.PrimaryText,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minWidth = 68.dp, minHeight = 40.dp)
                    .testTag("phone_control_grant_${status.spec.id}")
            ) {
                Text(
                    text = "Grant",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    )
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = badgeText,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = badgeFg
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun openAppInfoSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    context.startActivity(intent)
}

private fun capabilityIconAndTint(id: String): Pair<ImageVector, Color> {
    return when (id) {
        "torch" -> Icons.Rounded.FlashlightOn to Color(0xFFFF9500)
        "open_app" -> Icons.Rounded.Apps to Color(0xFF5856D6)
        "open_settings" -> Icons.Rounded.Settings to Color(0xFF636366)
        "alarm" -> Icons.Rounded.Alarm to Color(0xFFFF3B30)
        "timer" -> Icons.Rounded.Timer to Color(0xFFFF9500)
        "call" -> Icons.Rounded.Call to Color(0xFF34C759)
        "volume" -> Icons.Rounded.VolumeUp to Color(0xFF007AFF)
        "ringer" -> Icons.Rounded.NotificationsActive to Color(0xFFFF2D55)
        "brightness" -> Icons.Rounded.BrightnessMedium to Color(0xFFFFCC00)
        "auto_rotate" -> Icons.Rounded.ScreenRotation to Color(0xFF30B0C7)
        "dnd" -> Icons.Rounded.DoNotDisturbOn to Color(0xFF5E5CE6)
        "uninstall_app" -> Icons.Rounded.DeleteOutline to Color(0xFFFF3B30)
        "wifi" -> Icons.Rounded.Wifi to Color(0xFF007AFF)
        "bluetooth" -> Icons.Rounded.Bluetooth to Color(0xFF007AFF)
        "mobile_data" -> Icons.Rounded.SignalCellularAlt to Color(0xFF34C759)
        "airplane_mode" -> Icons.Rounded.Flight to Color(0xFFFF9500)
        "hotspot" -> Icons.Rounded.WifiTethering to Color(0xFF34C759)
        "location_toggle" -> Icons.Rounded.LocationOn to Color(0xFF00C7BE)
        "nfc" -> Icons.Rounded.Nfc to Color(0xFF5856D6)
        "dark_mode" -> Icons.Rounded.DarkMode to Color(0xFF1C1C1E)
        "battery_saver" -> Icons.Rounded.BatterySaver to Color(0xFF34C759)
        "auto_sync" -> Icons.Rounded.Sync to Color(0xFF007AFF)
        "screenshot" -> Icons.Rounded.Screenshot to Color(0xFF30B0C7)
        "lock_screen" -> Icons.Rounded.Lock to Color(0xFF5E5CE6)
        else -> Icons.Rounded.PhoneAndroid to Color(0xFF111111)
    }
}
