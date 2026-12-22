package com.example.ui.screens.plugins

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.plugins.ConnectedProviderAccount
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.plugins.GooglePluginConnectionUiStatus
import com.example.data.plugins.GooglePluginUiConnectionState
import com.example.data.plugins.IntegrationConnectionEvent
import com.example.data.plugins.PluginExecutionLogItem
import com.example.data.plugins.PluginInstallationStatus
import com.example.data.plugins.PluginOAuthManager
import com.example.data.plugins.PluginRegistry
import com.example.data.plugins.PluginRuntimeState
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.ui.theme.LocalSparkTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val PluginPureWhite: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
internal val PluginSecondarySurface: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF141417) else Color(0xFFF5F5F7)
internal val PluginCardSurface: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF1B1B20) else Color(0xFFF8F9FB)
internal val PluginPrimaryInk: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFFF5F5F7) else Color(0xFF111111)
internal val PluginSecondaryInk: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF9E9EA7) else Color(0xFF737780)
internal val PluginHairlineBorder: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF2A2A30) else Color(0xFFE5E5EA)
internal val PluginSuccessGreen = Color(0xFF16A34A)
internal val PluginWarningAmber = Color(0xFFD97706)
internal val PluginDangerRed = Color(0xFFDC2626)
internal val PluginSparkBlue = Color(0xFF0A84FF)

/**
 * Pure Light iOS-inspired Full-Screen Plugin Detail Page.
 * Matches ChatGPT Plugins detail layout:
 * - Circular <- back & gear settings button
 * - Large brand icon, title, "By Spark DK"
 * - Connected account card with (...) menu ("Change account", "Disconnect")
 * - Subtle blue gradient showcase card with 3 clickable @Handle prompt cards
 * - Hairline Information table (Capabilities, Developer, Website, real Version, Privacy Policy, Terms)
 * - Floating black bottom half-pill CTA ("Add Gmail" / "Add calendar" when disconnected, "Try in chat" when ready)
 */
@Composable
fun PluginDetailFullScreen(
    state: PluginRuntimeState,
    connectedAccounts: List<ConnectedProviderAccount>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
    onConnectAccount: () -> Unit,
    onDisconnectIntegration: () -> Unit,
    onSwitchPrimaryAccount: (String) -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenIntegrations: () -> Unit,
    onOpenExecutionLogs: () -> Unit,
    onUseInChat: () -> Unit,
    onTryShowcasePrompt: (String) -> Unit,
    googleConnectionState: GooglePluginUiConnectionState? = null,
    onGrantCapability: (String) -> Unit = {},
    onChangeAccount: () -> Unit = onConnectAccount,
    onRetryConnection: () -> Unit = onConnectAccount,
    onCopyErrorDetails: (String) -> Unit = {}
) {
    BackHandler(onBack = onDismiss)

    val spec = state.spec
    val isGooglePlugin = GooglePluginAuthManager.isGooglePlugin(spec.pluginId)
    val hasConnectors = spec.connectorDependencies.isNotEmpty()
    val googleStatus = googleConnectionState?.status
    val isGoogleConnecting = isGooglePlugin && googleStatus == GooglePluginConnectionUiStatus.CONNECTING
    val isGoogleConnected = isGooglePlugin && googleStatus == GooglePluginConnectionUiStatus.CONNECTED
    val isGoogleReconnectNeeded = isGooglePlugin && googleStatus == GooglePluginConnectionUiStatus.RECONNECT_NEEDED
    val isGoogleError = isGooglePlugin && googleStatus == GooglePluginConnectionUiStatus.ERROR
    val isConnectedOrInstalled = if (isGooglePlugin) {
        isGoogleConnected || state.isConnectedIntegrationReady
    } else {
        state.isConnectedIntegrationReady || state.installedVersion != null
    }
    val isReadyForChat = if (isGooglePlugin) {
        isGoogleConnected || (state.isConnectedIntegrationReady && !isGoogleReconnectNeeded && !isGoogleError)
    } else {
        state.isFullyInstalledAndReady || state.isConnectedIntegrationReady
    }
    val effectiveBusy = isBusy || isGoogleConnecting

    var showSettingsMenu by remember { mutableStateOf(false) }
    var showAccountOverflowMenu by remember { mutableStateOf(false) }
    var infoDialogTitle by remember { mutableStateOf<String?>(null) }
    var infoDialogBody by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PluginPureWhite)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("plugin_detail_sheet_${spec.pluginId}")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: Circular Back | Centered Title | Circular Gear Settings
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 16.dp)
            ) {
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = PluginPureWhite,
                    border = BorderStroke(0.75.dp, PluginHairlineBorder),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(48.dp)
                        .testTag("plugin_detail_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = PluginPrimaryInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = spec.name,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PluginPrimaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center)
                )

                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                    Surface(
                        onClick = { showSettingsMenu = true },
                        shape = CircleShape,
                        color = PluginPureWhite,
                        border = BorderStroke(0.75.dp, PluginHairlineBorder),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("plugin_detail_settings_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Plugin settings",
                                tint = PluginPrimaryInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showSettingsMenu,
                        onDismissRequest = { showSettingsMenu = false },
                        modifier = Modifier.background(PluginPureWhite)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Activity & OAuth logs", color = PluginPrimaryInk, fontSize = 14.sp) },
                            onClick = {
                                showSettingsMenu = false
                                onOpenExecutionLogs()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Manage Integrations", color = PluginPrimaryInk, fontSize = 14.sp) },
                            onClick = {
                                showSettingsMenu = false
                                onOpenIntegrations()
                            }
                        )
                        if (hasConnectors && isReadyForChat) {
                            DropdownMenuItem(
                                text = { Text("Change account", color = PluginPrimaryInk, fontSize = 14.sp) },
                                onClick = {
                                    showSettingsMenu = false
                                    if (isGooglePlugin) onChangeAccount() else onConnectAccount()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Disconnect", color = PluginDangerRed, fontSize = 14.sp) },
                                onClick = {
                                    showSettingsMenu = false
                                    onDisconnectIntegration()
                                }
                            )
                        } else if (!hasConnectors && state.installedVersion != null) {
                            DropdownMenuItem(
                                text = { Text("Uninstall plugin", color = PluginDangerRed, fontSize = 14.sp) },
                                onClick = {
                                    showSettingsMenu = false
                                    onUninstall()
                                }
                            )
                        }
                    }
                }
            }

            // Scrollable Detail Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Hero: Icon, Bold Name, "By Spark DK"
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AuthenticPluginBrandIcon(
                        iconKey = spec.icon,
                        size = 64.dp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = spec.name,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = PluginPrimaryInk
                        )
                        Text(
                            text = "By ${spec.developer.name}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            color = PluginSecondaryInk
                        )
                    }
                }

                // Google 5-State Banners & Status Cards (Step 4C)
                if (isGoogleError && googleConnectionState != null) {
                    val userErrMsg = googleConnectionState.errorMessage
                        ?.takeIf { it.isNotBlank() }
                        ?: "Could not connect ${spec.name}."
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFFFEF2F2),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plugin_error_banner_${spec.pluginId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = "Connection error",
                                    tint = PluginDangerRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = userErrMsg,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PluginDangerRed,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = onRetryConnection,
                                    enabled = !effectiveBusy,
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PluginPrimaryInk,
                                        contentColor = PluginPureWhite
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("plugin_retry_button_${spec.pluginId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                val details = googleConnectionState.copyableErrorDetails
                                if (!details.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = { onCopyErrorDetails(details) },
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, Color(0xFFFCA5A5)),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .height(36.dp)
                                            .testTag("plugin_copy_error_details_btn_${spec.pluginId}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = null,
                                            tint = PluginDangerRed,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Copy error details",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = PluginDangerRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (isGoogleReconnectNeeded) {
                    val reason = googleConnectionState?.errorMessage
                        ?.takeIf { it.isNotBlank() }
                        ?: "Session expired — Reconnect needed"
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFFFFFBEB),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plugin_reconnect_banner_${spec.pluginId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Reconnect needed",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PluginWarningAmber
                                )
                                Text(
                                    text = reason,
                                    fontSize = 12.5.sp,
                                    color = PluginPrimaryInk
                                )
                            }
                            Button(
                                onClick = onRetryConnection,
                                enabled = !effectiveBusy,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PluginPrimaryInk,
                                    contentColor = PluginPureWhite
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("plugin_reconnect_button_${spec.pluginId}")
                            ) {
                                Text("Reconnect", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else if (!state.statusDetailMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFFFFBEB),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.statusDetailMessage,
                            fontSize = 13.sp,
                            color = PluginPrimaryInk,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // Dedicated Connected Account Card (especially for Calendar, Gmail, Drive)
                val activeAccountEmail = googleConnectionState?.accountEmail?.takeIf { it.isNotBlank() }
                    ?: connectedAccounts.firstOrNull { it.isPrimary }?.accountEmail
                    ?: state.connectedAccountEmail
                val showConnectedCard = if (isGooglePlugin) {
                    isGoogleConnected && !activeAccountEmail.isNullOrBlank()
                } else {
                    hasConnectors && (connectedAccounts.isNotEmpty() || activeAccountEmail != null)
                }
                if (showConnectedCard) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = PluginSecondarySurface,
                        border = BorderStroke(0.75.dp, PluginHairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plugin_connected_account_card_${spec.pluginId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(PluginSuccessGreen)
                                    )
                                    Column {
                                        Text(
                                            text = "Connected",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PluginSuccessGreen
                                        )
                                        Text(
                                            text = activeAccountEmail ?: "Authorized account",
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PluginPrimaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Box {
                                    IconButton(
                                        onClick = { showAccountOverflowMenu = true },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("plugin_account_menu_${spec.pluginId}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.MoreHoriz,
                                            contentDescription = "Account options",
                                            tint = PluginPrimaryInk
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = showAccountOverflowMenu,
                                        onDismissRequest = { showAccountOverflowMenu = false },
                                        modifier = Modifier.background(PluginPureWhite)
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Change account",
                                                    fontSize = 14.sp,
                                                    color = PluginPrimaryInk
                                                )
                                            },
                                            onClick = {
                                                showAccountOverflowMenu = false
                                                if (isGooglePlugin) onChangeAccount() else onConnectAccount()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Disconnect",
                                                    fontSize = 14.sp,
                                                    color = PluginDangerRed
                                                )
                                            },
                                            onClick = {
                                                showAccountOverflowMenu = false
                                                onDisconnectIntegration()
                                            }
                                        )
                                    }
                                }
                            }

                            if (connectedAccounts.size > 1) {
                                HorizontalDivider(color = PluginHairlineBorder, thickness = 0.75.dp)
                                connectedAccounts.forEach { acc ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(PluginPureWhite)
                                            .clickable { onSwitchPrimaryAccount(acc.accountId) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = acc.accountEmail,
                                            fontSize = 13.sp,
                                            fontWeight = if (acc.isPrimary) FontWeight.SemiBold else FontWeight.Normal,
                                            color = PluginPrimaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (acc.isPrimary) "Active" else "Switch",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (acc.isPrimary) PluginSparkBlue else PluginSecondaryInk
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Per-Capability Grant Status List (Step 4C-PATCH)
                val capabilitiesList = remember(spec.pluginId, googleConnectionState?.grantedScopes) {
                    GooglePluginAuthManager.capabilityDefinitionsForPlugin(spec.pluginId)
                }
                if (isGooglePlugin && capabilitiesList.isNotEmpty()) {
                    val grantedSet = googleConnectionState?.grantedScopes ?: emptySet()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Permissions",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PluginPrimaryInk
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = PluginPureWhite,
                            border = BorderStroke(0.75.dp, PluginHairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("plugin_capabilities_card_${spec.pluginId}")
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                capabilitiesList.forEachIndexed { idx, cap ->
                                    val isGranted = GooglePluginAuthManager.SCOPE_GMAIL_MODIFY in grantedSet &&
                                        (cap.scope == GooglePluginAuthManager.SCOPE_GMAIL_READONLY ||
                                            cap.scope == GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE) ||
                                        cap.scope in grantedSet
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                            .testTag("plugin_capability_row_${cap.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isGranted) Icons.Outlined.CheckCircle else Icons.Outlined.Cancel,
                                            contentDescription = if (isGranted) "${cap.label} granted" else "${cap.label} not granted",
                                            tint = if (isGranted) PluginSuccessGreen else PluginSecondaryInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = cap.label,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PluginPrimaryInk
                                            )
                                            Text(
                                                text = cap.description,
                                                fontSize = 12.sp,
                                                color = PluginSecondaryInk,
                                                lineHeight = 16.sp
                                            )
                                        }
                                        if (!isGranted) {
                                            OutlinedButton(
                                                onClick = { onGrantCapability(cap.scope) },
                                                enabled = !effectiveBusy,
                                                shape = RoundedCornerShape(999.dp),
                                                border = BorderStroke(0.75.dp, PluginPrimaryInk),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .height(34.dp)
                                                    .testTag("plugin_capability_grant_btn_${cap.id}")
                                            ) {
                                                Text(
                                                    text = "Grant",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = PluginPrimaryInk
                                                )
                                            }
                                        }
                                    }
                                    if (idx < capabilitiesList.lastIndex) {
                                        HorizontalDivider(
                                            color = PluginHairlineBorder,
                                            thickness = 0.75.dp,
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Blue Gradient Showcase Card with 3 Clickable Prompts (Prefills Chat)
                if (spec.showcasePrompts.isNotEmpty()) {
                    PluginShowcaseGradientCard(
                        mentionHandle = spec.mentionHandle.ifBlank { "@${spec.name}" },
                        prompts = spec.showcasePrompts.take(3),
                        onClickPrompt = { examplePrompt ->
                            val fullPrompt = if (spec.mentionHandle.isNotBlank() && !examplePrompt.startsWith("@")) {
                                "${spec.mentionHandle} $examplePrompt"
                            } else {
                                examplePrompt
                            }
                            onTryShowcasePrompt(fullPrompt)
                        }
                    )
                }

                // Enable / Disable switch if installed locally and ready
                if (state.installedVersion != null && state.missingConnectors.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = PluginSecondarySurface,
                        border = BorderStroke(0.75.dp, PluginHairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enabled in Chat",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PluginPrimaryInk
                                )
                                Text(
                                    text = "Allow Spark AI to use ${spec.name} tools automatically",
                                    fontSize = 12.sp,
                                    color = PluginSecondaryInk
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PluginPureWhite,
                                    checkedTrackColor = PluginPrimaryInk
                                ),
                                modifier = Modifier.testTag("plugin_enable_switch_${spec.pluginId}")
                            )
                        }
                    }
                }

                if (state.hasUpdateAvailable) {
                    Button(
                        onClick = onUpdate,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PluginSparkBlue,
                            contentColor = PluginPureWhite
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("plugin_update_button_${spec.pluginId}")
                    ) {
                        Text(
                            text = "Update to v${spec.latestAvailableVersion}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }

                // Information Table (Capabilities, Developer, Website, real Version, Privacy Policy, Terms)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Information",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PluginPrimaryInk
                    )

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = PluginPureWhite,
                        border = BorderStroke(0.75.dp, PluginHairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            PluginInformationRow(
                                label = "Capabilities",
                                value = spec.capabilities.firstOrNull() ?: spec.description,
                                showDivider = true
                            )
                            PluginInformationRow(
                                label = "Developer",
                                value = spec.developer.name,
                                showDivider = true
                            )
                            PluginInformationRow(
                                label = "Website",
                                value = spec.developer.website.removePrefix("https://"),
                                showDivider = true
                            )
                            PluginInformationRow(
                                label = "Version",
                                value = BuildConfig.VERSION_NAME,
                                showDivider = true
                            )
                            PluginInformationRow(
                                label = "Privacy Policy",
                                value = "View details",
                                valueColor = PluginSparkBlue,
                                showDivider = true,
                                onClick = {
                                    infoDialogTitle = "${spec.name} Privacy Policy"
                                    infoDialogBody = buildString {
                                        appendLine(spec.privacyInfo.summary)
                                        appendLine()
                                        appendLine("Data accessed: ${spec.privacyInfo.dataAccessed.joinToString(", ")}")
                                        appendLine("Retention: ${spec.privacyInfo.dataRetentionPolicy}")
                                        if (spec.privacyInfo.externalEndpoints.isNotEmpty()) {
                                            appendLine("Endpoints: ${spec.privacyInfo.externalEndpoints.joinToString(", ")}")
                                        }
                                    }.trim()
                                }
                            )
                            PluginInformationRow(
                                label = "Terms",
                                value = "View terms",
                                valueColor = PluginSparkBlue,
                                showDivider = false,
                                onClick = {
                                    infoDialogTitle = "${spec.name} Terms of Service"
                                    infoDialogBody = spec.termsOfServiceSummary
                                }
                            )
                        }
                    }
                }
            }
        }

        // Bottom Floating CTA Capsule
        val bottomCtaText: String
        val bottomCtaTestTag: String
        val bottomCtaAction: () -> Unit

        when {
            isGoogleReconnectNeeded -> {
                bottomCtaText = "Reconnect ${spec.name}"
                bottomCtaTestTag = "plugin_reconnect_cta_${spec.pluginId}"
                bottomCtaAction = onRetryConnection
            }
            isGoogleError -> {
                bottomCtaText = "Retry ${spec.name}"
                bottomCtaTestTag = "plugin_retry_cta_${spec.pluginId}"
                bottomCtaAction = onRetryConnection
            }
            hasConnectors && !isReadyForChat -> {
                bottomCtaText = when (spec.pluginId) {
                    PluginRegistry.ID_GMAIL_PLUGIN -> "Add Gmail"
                    PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> "Add calendar"
                    PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN -> "Add Drive"
                    else -> "Add ${spec.name}"
                }
                bottomCtaTestTag = "plugin_install_button_${spec.pluginId}"
                bottomCtaAction = onConnectAccount
            }
            !isConnectedOrInstalled -> {
                bottomCtaText = "Install ${spec.name}"
                bottomCtaTestTag = "plugin_install_button_${spec.pluginId}"
                bottomCtaAction = onInstall
            }
            state.effectiveStatus == PluginInstallationStatus.AWAITING_AUTHORIZATION -> {
                bottomCtaText = "Authorize ${spec.name}"
                bottomCtaTestTag = "plugin_authorize_button_${spec.pluginId}"
                bottomCtaAction = onConnectAccount
            }
            else -> {
                bottomCtaText = "Try in chat"
                bottomCtaTestTag = "plugin_use_in_chat_${spec.pluginId}"
                bottomCtaAction = onUseInChat
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            PluginPureWhite.copy(alpha = 0.88f),
                            PluginPureWhite
                        )
                    )
                )
                .padding(horizontal = 24.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = bottomCtaAction,
                enabled = !effectiveBusy,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PluginPrimaryInk,
                    contentColor = PluginPureWhite,
                    disabledContainerColor = PluginPrimaryInk.copy(alpha = 0.65f),
                    disabledContentColor = PluginPureWhite
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .shadow(8.dp, RoundedCornerShape(999.dp), ambientColor = Color.Black.copy(alpha = 0.14f))
                    .testTag(bottomCtaTestTag)
            ) {
                if (effectiveBusy) {
                    CircularProgressIndicator(
                        color = PluginPureWhite,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                    text = if (effectiveBusy) "Connecting..." else bottomCtaText,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (infoDialogTitle != null) {
        AlertDialog(
            onDismissRequest = { infoDialogTitle = null },
            containerColor = PluginPureWhite,
            title = {
                Text(
                    text = infoDialogTitle.orEmpty(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PluginPrimaryInk
                )
            },
            text = {
                Text(
                    text = infoDialogBody,
                    fontSize = 13.5.sp,
                    color = PluginSecondaryInk,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { infoDialogTitle = null }) {
                    Text("Close", color = PluginPrimaryInk, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun PluginShowcaseGradientCard(
    mentionHandle: String,
    prompts: List<String>,
    onClickPrompt: (String) -> Unit
) {
    val brush = Brush.verticalGradient(
        colors = listOf(Color(0xFFEAF4FF), Color(0xFFBBE3FA))
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(brush)
            .padding(16.dp)
            .testTag("plugin_visual_showcase_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            prompts.forEachIndexed { idx, prompt ->
                val cleanBody = prompt.removePrefix(mentionHandle).trim()
                Surface(
                    onClick = { onClickPrompt(prompt) },
                    shape = RoundedCornerShape(18.dp),
                    color = PluginPureWhite.copy(alpha = 0.96f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plugin_showcase_prompt_$idx")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = PluginPrimaryInk)) {
                                    append(mentionHandle)
                                }
                                append(" ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = PluginPrimaryInk)) {
                                    append(cleanBody)
                                }
                            },
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(PluginPureWhite)
                                .border(0.75.dp, PluginHairlineBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Prefill prompt in Chat",
                                tint = PluginPrimaryInk,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginInformationRow(
    label: String,
    value: String,
    valueColor: Color = PluginSecondaryInk,
    showDivider: Boolean,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = PluginPrimaryInk,
                modifier = Modifier.padding(end = 16.dp)
            )
            Text(
                text = value,
                fontSize = 13.5.sp,
                color = valueColor,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (showDivider) {
            HorizontalDivider(
                color = PluginHairlineBorder,
                thickness = 0.75.dp,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

/**
 * Per-Permission Tick Sheet for connecting Gmail, Google Calendar, or external OAuth apps.
 * Never fabricates placeholder emails or bypasses Chrome Custom Tab OAuth for Google services.
 * Send Mail (gmail.send) is strictly OFF by default.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginOAuthConnectSheet(
    plugin: PluginRuntimeState,
    defaultAccountEmail: String,
    existingAccounts: List<ConnectedProviderAccount>,
    onDismiss: () -> Unit,
    onAuthorizeAccount: (
        accountEmail: String,
        authMethod: String,
        launchBrowser: Boolean,
        selectedScopes: List<String>,
        forceAccountPicker: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spec = plugin.spec
    val depId = spec.connectorDependencies.firstOrNull() ?: ""
    val isGoogleService = PluginOAuthManager.isGoogleIntegration(depId)

    val reusableGoogle = remember(existingAccounts) {
        PluginOAuthManager.findReusableGoogleAccount(context)
    }

    // Gmail granular scopes — gmail.send is strictly OFF by default!
    var gmailReadMail by remember(depId) { mutableStateOf(true) }
    var gmailCreateDrafts by remember(depId) { mutableStateOf(true) }
    var gmailSendMail by remember(depId) { mutableStateOf(false) }

    // Calendar granular scope
    var calendarEvents by remember(depId) { mutableStateOf(true) }

    // Drive granular scope
    var driveReadFiles by remember(depId) { mutableStateOf(true) }

    var accountInput by remember(defaultAccountEmail, reusableGoogle) {
        mutableStateOf(reusableGoogle?.accountEmail ?: defaultAccountEmail)
    }

    val computedScopes = remember(
        depId,
        gmailReadMail,
        gmailCreateDrafts,
        gmailSendMail,
        calendarEvents,
        driveReadFiles
    ) {
        when (depId) {
            IntegrationRegistry.ID_GMAIL -> PluginOAuthManager.resolveGoogleScopesForOptions(
                integrationId = depId,
                gmailPermissions = PluginOAuthManager.GmailPermissionOptions(
                    readMail = gmailReadMail,
                    createDrafts = gmailCreateDrafts,
                    sendMail = gmailSendMail
                )
            )
            IntegrationRegistry.ID_GOOGLE_CALENDAR -> if (calendarEvents) {
                listOf(GooglePluginAuthManager.SCOPE_CALENDAR_EVENTS)
            } else {
                emptyList()
            }
            IntegrationRegistry.ID_GOOGLE_DRIVE -> if (driveReadFiles) {
                listOf(GooglePluginAuthManager.SCOPE_DRIVE_READONLY)
            } else {
                emptyList()
            }
            else -> PluginOAuthManager.resolveGoogleScopesForOptions(depId)
        }
    }

    val atLeastOnePermissionSelected = when (depId) {
        IntegrationRegistry.ID_GMAIL -> gmailReadMail || gmailCreateDrafts || gmailSendMail
        IntegrationRegistry.ID_GOOGLE_CALENDAR -> calendarEvents
        IntegrationRegistry.ID_GOOGLE_DRIVE -> driveReadFiles
        else -> true
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PluginPureWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("plugin_oauth_connect_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AuthenticPluginBrandIcon(iconKey = spec.icon, size = 50.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Allow ${spec.name} access",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = PluginPrimaryInk
                    )
                    Text(
                        text = if (isGoogleService) {
                            "Choose what ${spec.name} can do, then confirm with Google"
                        } else {
                            "OAuth 2.0 + PKCE connection"
                        },
                        fontSize = 12.5.sp,
                        color = PluginSecondaryInk
                    )
                }
            }

            // Granular Per-Permission Tick List (plain words, one tick per permission)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = PluginSecondarySurface,
                border = BorderStroke(0.75.dp, PluginHairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "PERMISSIONS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = PluginSecondaryInk,
                        letterSpacing = 0.5.sp
                    )

                    when (depId) {
                        IntegrationRegistry.ID_GMAIL -> {
                            PermissionTickRow(
                                title = "Read mail",
                                subtitle = "Read and summarize your emails when you ask.",
                                checked = gmailReadMail,
                                onCheckedChange = { gmailReadMail = it },
                                testTag = "gmail_scope_readonly"
                            )
                            PermissionTickRow(
                                title = "Create drafts",
                                subtitle = "Save email drafts in Gmail without sending them.",
                                checked = gmailCreateDrafts,
                                onCheckedChange = { gmailCreateDrafts = it },
                                testTag = "gmail_scope_compose"
                            )
                            PermissionTickRow(
                                title = "Send mail",
                                subtitle = "Off by default — send emails only when you confirm.",
                                checked = gmailSendMail,
                                onCheckedChange = { gmailSendMail = it },
                                testTag = "gmail_scope_send"
                            )
                        }
                        IntegrationRegistry.ID_GOOGLE_CALENDAR -> {
                            PermissionTickRow(
                                title = "Calendar events",
                                subtitle = "View your schedule and create, update, or remove events.",
                                checked = calendarEvents,
                                onCheckedChange = { calendarEvents = it },
                                testTag = "calendar_scope_events"
                            )
                        }
                        IntegrationRegistry.ID_GOOGLE_DRIVE -> {
                            PermissionTickRow(
                                title = "Drive files",
                                subtitle = "Find and read your Google Drive files when you ask.",
                                checked = driveReadFiles,
                                onCheckedChange = { driveReadFiles = it },
                                testTag = "drive_scope_readonly"
                            )
                        }
                        else -> {
                            spec.plainLanguagePermissions.forEach { (title, desc) ->
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = PluginSparkBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column {
                                        Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = PluginPrimaryInk)
                                        Text(desc, fontSize = 12.sp, color = PluginSecondaryInk)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!isGoogleService) {
                OutlinedTextField(
                    value = accountInput,
                    onValueChange = { accountInput = it },
                    singleLine = true,
                    label = { Text("${spec.name} account email or handle") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plugin_oauth_account_input")
                )
            }

            Button(
                onClick = {
                    onAuthorizeAccount(
                        accountInput.trim(),
                        if (isGoogleService) "Google Identity Authorization API" else "${spec.name} OAuth 2.0",
                        !isGoogleService,
                        computedScopes,
                        true
                    )
                },
                enabled = atLeastOnePermissionSelected,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PluginPrimaryInk,
                    contentColor = PluginPureWhite
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("plugin_oauth_continue_button")
            ) {
                Text(
                    text = if (isGoogleService) "Continue to Google" else "Authorize ${spec.name}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = if (isGoogleService) {
                    "Permissions are granted natively via Google on this device. Access tokens stay in memory only and are never saved to disk or cloud."
                } else {
                    "Tokens are encrypted via AndroidKeyStore AES-GCM and can be revoked anytime."
                },
                fontSize = 11.5.sp,
                color = PluginSecondaryInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun PermissionTickRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PluginPureWhite)
            .border(0.75.dp, PluginHairlineBorder, RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = PluginPrimaryInk,
                uncheckedColor = PluginSecondaryInk,
                checkmarkColor = PluginPureWhite
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PluginPrimaryInk
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = PluginSecondaryInk,
                lineHeight = 15.sp
            )
        }
    }
}

/**
 * Activity & OAuth Audit History Bottom Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginExecutionLogsSheet(
    logs: List<PluginExecutionLogItem>,
    connectionEvents: List<IntegrationConnectionEvent>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { SimpleDateFormat("MMM d, h:mm:ss a", Locale.US) }
    var selectedTab by remember { mutableStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PluginPureWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("plugin_execution_logs_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Plugin & Connection Activity",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = PluginPrimaryInk
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PluginSecondarySurface)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Tool Calls (${logs.size})", "OAuth Events (${connectionEvents.size})").forEachIndexed { idx, title ->
                    val active = selectedTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) PluginPureWhite else Color.Transparent)
                            .clickable { selectedTab = idx },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) PluginPrimaryInk else PluginSecondaryInk
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                if (logs.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PluginSecondarySurface,
                        border = BorderStroke(0.75.dp, PluginHairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No plugin tool executions recorded yet.",
                            fontSize = 13.sp,
                            color = PluginSecondaryInk,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(logs, key = { it.logId }) { log ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PluginCardSurface,
                                border = BorderStroke(0.75.dp, PluginHairlineBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${log.pluginName} · ${log.toolName}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PluginPrimaryInk
                                        )
                                        Text(
                                            text = log.status,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (log.status == "COMPLETED") PluginSuccessGreen else PluginWarningAmber
                                        )
                                    }
                                    Text(
                                        text = fmt.format(Date(log.executedAt)),
                                        fontSize = 11.sp,
                                        color = PluginSecondaryInk
                                    )
                                    if (log.outputSummary.isNotBlank()) {
                                        Text(
                                            text = log.outputSummary,
                                            fontSize = 12.sp,
                                            color = PluginPrimaryInk,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (connectionEvents.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PluginSecondarySurface,
                        border = BorderStroke(0.75.dp, PluginHairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No OAuth connection events recorded yet.",
                            fontSize = 13.sp,
                            color = PluginSecondaryInk,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(connectionEvents, key = { it.id }) { ev ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PluginCardSurface,
                                border = BorderStroke(0.75.dp, PluginHairlineBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${ev.providerName} · ${ev.eventType}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PluginPrimaryInk
                                        )
                                        Text(
                                            text = ev.status,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (ev.status == "SUCCESS") PluginSuccessGreen else PluginWarningAmber
                                        )
                                    }
                                    Text(
                                        text = "${ev.accountLabel.ifBlank { "Account" }} · ${fmt.format(Date(ev.timestampEpochMs))}",
                                        fontSize = 11.sp,
                                        color = PluginSecondaryInk
                                    )
                                    Text(
                                        text = ev.summary,
                                        fontSize = 12.sp,
                                        color = PluginPrimaryInk
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
