package com.example.ui.screens.customize

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.customize.PersonalityRepository
import com.example.data.customize.SparkActivityLogManager
import com.example.data.customize.SparkContactsResolver
import com.example.data.customize.SparkLocationManager
import com.example.data.customize.SparkModesManager
import com.example.data.customize.VoiceSettingsRepository
import com.example.data.memory.SparkMemoryEngine
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.data.security.PasswordVaultManager
import com.example.device.DeviceCapabilityRegistry
import com.example.ui.screens.plugins.PluginViewModel
import com.example.ui.screens.schedule.ScheduleViewModel
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.voice.VoicePreferences
import kotlinx.coroutines.delay

/**
 * Pure Light iOS-inspired "Customize" hub screen.
 * Displays grouped rounded cards for Plugins, Personalization, Modes, Assistant Voice,
 * Connected Services, Device access, Activity & privacy, and Motion.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeHubScreen(
    pluginViewModel: PluginViewModel,
    scheduleViewModel: ScheduleViewModel,
    isGuest: Boolean,
    onBack: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenMemory: () -> Unit = {},
    onOpenPersonality: () -> Unit = {},
    onOpenModes: () -> Unit = {},
    onOpenEmailCalendar: () -> Unit = {},
    onOpenContacts: () -> Unit = {},
    onOpenPasswords: () -> Unit = {},
    onOpenLocation: () -> Unit = {},
    onOpenPhoneControl: () -> Unit = {},
    onOpenActivityPrivacy: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    CustomizeFrameMonitorEffect()

    val pluginState by pluginViewModel.uiState.collectAsStateWithLifecycle()
    val scheduleState by scheduleViewModel.uiState.collectAsStateWithLifecycle()
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val memories by SparkMemoryEngine.memories.collectAsStateWithLifecycle()
    val isMemoryPaused by SparkMemoryEngine.isMemoryPaused.collectAsStateWithLifecycle()
    val vaultEntryCount by PasswordVaultManager.entryCount.collectAsStateWithLifecycle()
    val personalitySyncState by PersonalityRepository.syncState.collectAsStateWithLifecycle()
    val locationState by SparkLocationManager.state.collectAsStateWithLifecycle()
    val contactsState by SparkContactsResolver.state.collectAsStateWithLifecycle()
    val voiceState by VoicePreferences.state.collectAsStateWithLifecycle()
    val phoneControlEnabled by DeviceCapabilityRegistry.phoneControlEnabled.collectAsStateWithLifecycle()
    val modesList by SparkModesManager.modes.collectAsStateWithLifecycle()
    val activeModeState by SparkModesManager.activeState.collectAsStateWithLifecycle()
    val activityEntries by SparkActivityLogManager.entries.collectAsStateWithLifecycle()
    val selectedMotionMode by CustomizeMotionManager.selectedMode.collectAsStateWithLifecycle()
    val resolvedMotionTier = rememberResolvedCustomizeMotionTier()

    LaunchedEffect(context) {
        CustomizeMotionManager.init(context)
        PersonalityRepository.initializeIfNeeded(context)
        VoiceSettingsRepository.initializeIfNeeded(context)
        SparkModesManager.initializeIfNeeded(context)
        SparkActivityLogManager.initializeIfNeeded(context)
        DeviceCapabilityRegistry.ensureInitialized(context)
        SparkLocationManager.refreshState(context)
        SparkContactsResolver.refreshState(context)
        PasswordVaultManager.refreshMetadataCount(context)
        // Mark hub entry played after stagger finishes so returning from sub-screens doesn't re-bounce
        delay(320L)
        CustomizeMotionManager.markHubEntryPlayed()
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                SparkLocationManager.refreshState(context)
                SparkContactsResolver.refreshState(context)
                PasswordVaultManager.refreshMetadataCount(context)
                DeviceCapabilityRegistry.refreshAll(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showWalletSheet by remember { mutableStateOf(false) }
    var showAssistantVoiceSheet by remember { mutableStateOf(false) }
    var showMotionSettingsSheet by remember { mutableStateOf(false) }

    // Real readouts computed directly from Spark engines / Customize repositories
    val pluginsAddedCount = pluginState.installedPlugins.size
    val pluginsCountText = "$pluginsAddedCount added"

    val currentPersonalityStyle = personalitySyncState.settings.resolvedStyle().label

    val modesValueText = remember(activeModeState.activeMode, modesList.size) {
        val active = activeModeState.activeMode
        if (active != null) "${active.name} active" else "${modesList.size} modes"
    }

    val activityValueText = remember(activityEntries.size) {
        if (activityEntries.isEmpty()) "Local log" else "${activityEntries.size} logged"
    }

    val motionValueText = remember(selectedMotionMode, resolvedMotionTier) {
        if (selectedMotionMode == CustomizeMotionMode.AUTO) {
            "Auto (${resolvedMotionTier.label})"
        } else {
            selectedMotionMode.label
        }
    }

    val isEmailCalendarConnected = remember(
        scheduleState.integrations,
        pluginState.plugins,
        pluginState.connectedAccounts
    ) {
        scheduleState.integrations.any { state ->
            (state.spec.id == IntegrationRegistry.ID_GMAIL ||
                state.spec.id == IntegrationRegistry.ID_GOOGLE_CALENDAR) &&
                state.status == IntegrationConnectionStatus.CONNECTED
        } || pluginState.connectedAccounts.any { acc ->
            (acc.integrationId == IntegrationRegistry.ID_GMAIL ||
                acc.integrationId == IntegrationRegistry.ID_GOOGLE_CALENDAR) &&
                acc.healthStatus == com.example.data.plugins.ConnectionHealthStatus.CONNECTED
        } || pluginState.plugins.any { plugin ->
            (plugin.pluginId == com.example.data.plugins.PluginRegistry.ID_GMAIL_PLUGIN ||
                plugin.pluginId == com.example.data.plugins.PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN) &&
                plugin.isConnectedIntegrationReady
        }
    }

    val scrollState = rememberScrollState()
    var prevScrollPx by remember { mutableStateOf(0) }
    var scrollDeltaPx by remember { mutableStateOf(0f) }
    LaunchedEffect(scrollState.value) {
        val current = scrollState.value
        scrollDeltaPx = (current - prevScrollPx).toFloat()
        prevScrollPx = current
        delay(45L)
        scrollDeltaPx = 0f
    }
    val collapseFraction by remember {
        derivedStateOf {
            (scrollState.value / 130f).coerceIn(0f, 1f)
        }
    }

    CustomizePredictiveBackWrapper(onBack = onBack, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(CustomizeColors.GroupedBg)
                .navigationBarsPadding()
                .testTag("customize_hub_screen")
        ) {
            // Top Header: Collapsible large-title bar (small centered "Customize" fades in on scroll)
            CustomizeCollapsibleLargeTitleBar(
                title = "Customize",
                collapseFractionProvider = { collapseFraction },
                onBack = onBack
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Large iOS-style "Customize" title that collapses into the top bar on scroll
                CustomizeLargeTitleHeaderItem(
                    title = "Customize",
                    collapseFractionProvider = { collapseFraction }
                )

                // Card 1: Plugins, Memory, Personality, Modes
                val card1Rows: List<(@Composable () -> Unit)?> = listOf(
                    if (CustomizeFeatureFlags.ENABLE_PLUGINS) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.Extension,
                                iconTint = CustomizeColors.IconPlugins,
                                title = "Plugins",
                                valueText = pluginsCountText,
                                onClick = onOpenPlugins,
                                staggerIndex = 0,
                                testTag = "customize_row_plugins"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_MEMORY) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.Psychology,
                                iconTint = CustomizeColors.IconMemory,
                                title = "Memory",
                                valueText = if (uiPrefs.memoryEnabled && !isMemoryPaused) "${memories.size} saved" else "Off",
                                onClick = onOpenMemory,
                                staggerIndex = 1,
                                testTag = "customize_row_memory"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_PERSONALITY) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.AutoAwesome,
                                iconTint = CustomizeColors.IconPersonality,
                                title = "Personality",
                                valueText = currentPersonalityStyle,
                                onClick = onOpenPersonality,
                                staggerIndex = 2,
                                testTag = "customize_row_personality"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_MODES) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.Bolt,
                                iconTint = CustomizeColors.IconModes,
                                title = "Modes",
                                valueText = modesValueText,
                                valueColor = if (activeModeState.isActive) {
                                    CustomizeColors.SparkBlue
                                } else {
                                    CustomizeColors.SecondaryText
                                },
                                onClick = onOpenModes,
                                staggerIndex = 3,
                                testTag = "customize_row_modes"
                            )
                        }
                    } else null
                )

                if (card1Rows.any { it != null }) {
                    CustomizeCard(
                        modifier = Modifier
                            .customizeStaggeredEntry(index = 0)
                            .customizeUltraJellyScroll(index = 0, scrollDeltaPxProvider = { scrollDeltaPx })
                            .testTag("customize_card_1"),
                        rows = card1Rows
                    )
                }

                // Standalone Assistant Voice Card (1 row: "Assistant voice", current Spark voice name, chevron)
                if (CustomizeFeatureFlags.ENABLE_ASSISTANT_VOICE) {
                    CustomizeCard(
                        modifier = Modifier
                            .customizeStaggeredEntry(index = 1)
                            .customizeUltraJellyScroll(index = 1, scrollDeltaPxProvider = { scrollDeltaPx })
                            .testTag("customize_card_voice"),
                        rows = listOf {
                            CustomizeRow(
                                icon = Icons.Rounded.RecordVoiceOver,
                                iconTint = CustomizeColors.IconVoice,
                                title = "Assistant voice",
                                valueText = voiceState.selectedVoice.displayName,
                                onClick = { showAssistantVoiceSheet = true },
                                staggerIndex = 3,
                                testTag = "customize_row_assistant_voice"
                            )
                        }
                    )
                }

                // Card 2: Email and Calendar, Contacts, Wallet, Passwords
                val card2Rows: List<(@Composable () -> Unit)?> = listOf(
                    if (CustomizeFeatureFlags.ENABLE_EMAIL_CALENDAR) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.Mail,
                                iconTint = CustomizeColors.IconEmailCalendar,
                                title = "Email and Calendar",
                                valueText = if (isEmailCalendarConnected) "Connected" else "Set up",
                                valueColor = if (isEmailCalendarConnected) {
                                    CustomizeColors.SecondaryText
                                } else {
                                    CustomizeColors.SparkBlue
                                },
                                onClick = onOpenEmailCalendar,
                                staggerIndex = 4,
                                testTag = "customize_row_email_calendar"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_CONTACTS) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.Contacts,
                                iconTint = CustomizeColors.IconContacts,
                                title = "Contacts",
                                valueText = if (contactsState.isConnected) "Connected" else "Set up",
                                valueColor = if (contactsState.isConnected) {
                                    CustomizeColors.SecondaryText
                                } else {
                                    CustomizeColors.SparkBlue
                                },
                                onClick = onOpenContacts,
                                staggerIndex = 5,
                                testTag = "customize_row_contacts"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_WALLET) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.AccountBalanceWallet,
                                iconTint = CustomizeColors.IconWallet,
                                title = "Wallet",
                                valueText = "Coming soon",
                                onClick = { showWalletSheet = true },
                                staggerIndex = 6,
                                testTag = "customize_row_wallet"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_PASSWORDS) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.Key,
                                iconTint = CustomizeColors.IconPasswords,
                                title = "Passwords",
                                valueText = if (vaultEntryCount > 0) "$vaultEntryCount saved" else "Locked",
                                onClick = onOpenPasswords,
                                staggerIndex = 6,
                                testTag = "customize_row_passwords"
                            )
                        }
                    } else null
                )

                if (card2Rows.any { it != null }) {
                    CustomizeCard(
                        modifier = Modifier
                            .customizeStaggeredEntry(index = 2)
                            .customizeUltraJellyScroll(index = 2, scrollDeltaPxProvider = { scrollDeltaPx })
                            .testTag("customize_card_2"),
                        rows = card2Rows
                    )
                }

                // Card 3: Location (On/Off) + Phone control (On/Off) + Activity & privacy + Motion
                val card3Rows: List<(@Composable () -> Unit)?> = listOf(
                    if (CustomizeFeatureFlags.ENABLE_LOCATION) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.LocationOn,
                                iconTint = CustomizeColors.IconLocation,
                                title = "Location",
                                valueText = if (locationState.isActiveForHub) "On" else "Off",
                                onClick = onOpenLocation,
                                staggerIndex = 6,
                                testTag = "customize_row_location"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_PHONE_CONTROL) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.PhoneAndroid,
                                iconTint = CustomizeColors.IconPhoneControl,
                                title = "Phone control",
                                valueText = if (phoneControlEnabled) "On" else "Off",
                                onClick = onOpenPhoneControl,
                                staggerIndex = 7,
                                testTag = "customize_row_phone_control"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_ACTIVITY_PRIVACY) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.History,
                                iconTint = CustomizeColors.IconActivityPrivacy,
                                title = "Activity & privacy",
                                valueText = activityValueText,
                                onClick = onOpenActivityPrivacy,
                                staggerIndex = 7,
                                testTag = "customize_row_activity_privacy"
                            )
                        }
                    } else null,
                    if (CustomizeFeatureFlags.ENABLE_MOTION) {
                        {
                            CustomizeRow(
                                icon = Icons.Rounded.Animation,
                                iconTint = CustomizeColors.IconMotion,
                                title = "Motion",
                                valueText = motionValueText,
                                onClick = { showMotionSettingsSheet = true },
                                staggerIndex = 7,
                                testTag = "customize_row_motion"
                            )
                        }
                    } else null
                )

                if (card3Rows.any { it != null }) {
                    CustomizeCard(
                        modifier = Modifier
                            .customizeStaggeredEntry(index = 3)
                            .customizeUltraJellyScroll(index = 3, scrollDeltaPxProvider = { scrollDeltaPx })
                            .testTag("customize_card_3"),
                        rows = card3Rows
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showAssistantVoiceSheet) {
        AssistantVoiceBottomSheet(
            onDismiss = { showAssistantVoiceSheet = false }
        )
    }

    if (showMotionSettingsSheet) {
        CustomizeMotionSettingsSheet(
            onDismiss = { showMotionSettingsSheet = false }
        )
    }

    if (showWalletSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showWalletSheet = false },
            sheetState = sheetState,
            containerColor = CustomizeColors.MainBg,
            contentColor = CustomizeColors.PrimaryText,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = null
        ) {
            VelocityRubberBandSheetContent(onDismissRequest = { showWalletSheet = false }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DetailHeaderCard(
                        icon = Icons.Rounded.AccountBalanceWallet,
                        iconTint = CustomizeColors.IconWallet,
                        title = "Spark Wallet",
                        statusLabel = "Coming soon",
                        statusTint = CustomizeColors.IconWallet,
                        description = "Save loyalty passes, receipts, and payment preferences in one encrypted place. We will notify you as soon as Wallet is ready."
                    )

                    Button(
                        onClick = {
                            SparkHaptics.tick(context)
                            showWalletSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("wallet_coming_soon_dismiss")
                    ) {
                        Text(
                            text = "Got it",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                        )
                    }
                }
            }
        }
    }
}
