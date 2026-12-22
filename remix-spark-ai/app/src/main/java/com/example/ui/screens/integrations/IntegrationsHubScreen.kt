package com.example.ui.screens.integrations

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.plugins.ConnectedProviderAccount
import com.example.data.plugins.IntegrationConnectionEvent
import com.example.data.plugins.PluginOAuthManager
import com.example.data.schedule.IntegrationCategory
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationServiceState
import com.example.ui.screens.plugins.AuthenticPluginBrandIcon
import com.example.ui.screens.schedule.ScheduleViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PureWhite = Color(0xFFFFFFFF)
private val SecondarySurface = Color(0xFFF5F5F7)
private val CardSurface = Color(0xFFF8F9FB)
private val PrimaryInk = Color(0xFF111111)
private val SecondaryInk = Color(0xFF6E6E73)
private val HairlineBorder = Color(0xFFE5E5EA)
private val SuccessGreen = Color(0xFF16A34A)
private val WarningAmber = Color(0xFFD97706)
private val DangerRed = Color(0xFFDC2626)
private val SparkBlue = Color(0xFF007AFF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntegrationsHubScreen(
    viewModel: ScheduleViewModel,
    onBack: () -> Unit,
    onRequestGoogleSignInIfNeeded: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        PluginOAuthManager.ensureInitialized(context)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val googleResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleGoogleResolutionResult(result.resultCode, result.data)
    }
    LaunchedEffect(state.pendingGoogleAuthResolution) {
        val pending = state.pendingGoogleAuthResolution ?: return@LaunchedEffect
        runCatching {
            googleResolutionLauncher.launch(pending.intentSenderRequest)
        }.onFailure {
            viewModel.handleGoogleResolutionResult(Activity.RESULT_CANCELED, null)
        }
    }
    val connectedAccounts by PluginOAuthManager.connectedAccountsFlow.collectAsStateWithLifecycle()
    val connectionEvents by PluginOAuthManager.connectionHistoryFlow.collectAsStateWithLifecycle()
    var showConnectionHistorySheet by remember { mutableStateOf(false) }

    val connectedList = state.connectedIntegrations
    val needsAttentionList = state.needsAttentionIntegrations
    val availableList = state.availableIntegrations

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(PureWhite)
            .testTag("integrations_hub_screen"),
        containerColor = PureWhite,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PureWhite)
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(48.dp)
                            .testTag("integrations_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = PrimaryInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Text(
                        text = "Integrations",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .testTag("integrations_screen_title")
                    )

                    IconButton(
                        onClick = { showConnectionHistorySheet = true },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(44.dp)
                            .testTag("integrations_open_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = "Connection history",
                            tint = PrimaryInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Search bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SecondarySurface)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search integrations",
                            tint = SecondaryInk,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.integrationSearchQuery.isEmpty()) {
                                Text(
                                    text = "Search Gmail, Calendar, Drive, GitHub, Notion...",
                                    fontSize = 13.5.sp,
                                    color = SecondaryInk
                                )
                            }
                            BasicTextField(
                                value = state.integrationSearchQuery,
                                onValueChange = viewModel::updateIntegrationSearchQuery,
                                singleLine = true,
                                textStyle = TextStyle(color = PrimaryInk, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(PrimaryInk),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("integrations_search_input")
                            )
                        }
                        if (state.integrationSearchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.updateIntegrationSearchQuery("") },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear search",
                                    tint = SecondaryInk,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // Category Filters
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val allSelected = state.selectedIntegrationCategory == null
                    Surface(
                        onClick = { viewModel.selectIntegrationCategory(null) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (allSelected) PrimaryInk else CardSurface,
                        border = BorderStroke(1.dp, if (allSelected) PrimaryInk else HairlineBorder),
                        modifier = Modifier.testTag("integration_category_ALL")
                    ) {
                        Text(
                            text = "All",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (allSelected) PureWhite else PrimaryInk,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                        )
                    }

                    IntegrationCategory.entries.filter { it != IntegrationCategory.ALL }.forEach { category ->
                        val selected = state.selectedIntegrationCategory == category
                        Surface(
                            onClick = { viewModel.selectIntegrationCategory(category) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) PrimaryInk else CardSurface,
                            border = BorderStroke(1.dp, if (selected) PrimaryInk else HairlineBorder),
                            modifier = Modifier.testTag("integration_category_${category.name}")
                        ) {
                            Text(
                                text = category.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) PureWhite else PrimaryInk,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = state.statusBannerMessage != null || state.errorBannerMessage != null) {
                    val isErr = state.errorBannerMessage != null
                    val msg = state.errorBannerMessage ?: state.statusBannerMessage.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isErr) Color(0xFFFEF2F2) else SecondarySurface)
                            .border(1.dp, if (isErr) Color(0xFFFECACA) else HairlineBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = if (isErr) DangerRed else PrimaryInk,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { viewModel.clearBannerMessages() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Dismiss", fontSize = 12.sp, color = SecondaryInk)
                        }
                    }
                }

                HorizontalDivider(color = HairlineBorder, thickness = 0.8.dp)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .testTag("integrations_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 1: NEEDS ATTENTION
            if (needsAttentionList.isNotEmpty()) {
                item(key = "header_needs_attention") {
                    SectionHeaderLabel(
                        title = "NEEDS ATTENTION · REAUTH REQUIRED",
                        count = needsAttentionList.size
                    )
                }
                items(needsAttentionList, key = { "attn_${it.spec.id}" }) { itemState ->
                    val primaryAcc = connectedAccounts.firstOrNull { it.integrationId == itemState.spec.id && it.isPrimary }
                    IntegrationServiceCard(
                        state = itemState,
                        primaryAccount = primaryAcc,
                        onOpenDetail = { viewModel.openIntegrationDetail(itemState) },
                        onPrimaryAction = {
                            viewModel.connectOrReconnectIntegration(
                                integrationId = itemState.spec.id,
                                accountLabelOverride = itemState.connectedAccountLabel.takeIf { it.contains("@") }
                            )
                        }
                    )
                }
            }

            // Section 2: CONNECTED
            item(key = "header_connected") {
                SectionHeaderLabel(
                    title = "CONNECTED APPS & ACCOUNTS",
                    count = connectedList.size
                )
            }
            if (connectedList.isEmpty()) {
                item(key = "empty_connected") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CardSurface,
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No external services connected yet. Connect Gmail, Google Calendar, Google Drive, or GitHub below to enable @Mentions in Chat and autonomous Schedule actions.",
                            fontSize = 13.sp,
                            color = SecondaryInk,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(connectedList, key = { "conn_${it.spec.id}" }) { itemState ->
                    val primaryAcc = connectedAccounts.firstOrNull { it.integrationId == itemState.spec.id && it.isPrimary }
                    IntegrationServiceCard(
                        state = itemState,
                        primaryAccount = primaryAcc,
                        onOpenDetail = { viewModel.openIntegrationDetail(itemState) },
                        onPrimaryAction = { viewModel.openIntegrationDetail(itemState) }
                    )
                }
            }

            // Section 3: AVAILABLE
            item(key = "header_available") {
                SectionHeaderLabel(
                    title = "AVAILABLE INTEGRATIONS",
                    count = availableList.size
                )
            }
            items(availableList, key = { "avail_${it.spec.id}" }) { itemState ->
                val primaryAcc = connectedAccounts.firstOrNull { it.integrationId == itemState.spec.id && it.isPrimary }
                IntegrationServiceCard(
                    state = itemState,
                    primaryAccount = primaryAcc,
                    onOpenDetail = { viewModel.openIntegrationDetail(itemState) },
                    onPrimaryAction = {
                        if (itemState.spec.isBackendConfigured) {
                            val reusable = PluginOAuthManager.findReusableGoogleAccount(context)?.accountEmail
                            viewModel.connectOrReconnectIntegration(
                                integrationId = itemState.spec.id,
                                accountLabelOverride = reusable
                            )
                        } else {
                            viewModel.openIntegrationDetail(itemState)
                        }
                    }
                )
            }
        }
    }

    // Dedicated Integration Detail Bottom Sheet
    val detailState = state.selectedIntegrationDetail
    if (detailState != null) {
        val accountsForIntegration = connectedAccounts.filter { it.integrationId == detailState.spec.id }
        IntegrationDetailSheet(
            state = detailState,
            accounts = accountsForIntegration,
            onDismiss = { viewModel.openIntegrationDetail(null) },
            onConnectOrReconnect = {
                val email = detailState.connectedAccountLabel.takeIf { it.contains("@") }
                    ?: PluginOAuthManager.findReusableGoogleAccount(context)?.accountEmail
                viewModel.connectOrReconnectIntegration(
                    integrationId = detailState.spec.id,
                    accountLabelOverride = email
                )
            },
            onDisconnect = {
                viewModel.disconnectIntegration(detailState.spec.id)
            },
            onSwitchPrimaryAccount = { accountId ->
                PluginOAuthManager.switchPrimaryAccount(context, detailState.spec.id, accountId)
            },
            onRequestGoogleSignIn = onRequestGoogleSignInIfNeeded
        )
    }

    if (showConnectionHistorySheet) {
        ConnectionHistorySheet(
            events = connectionEvents,
            onDismiss = { showConnectionHistorySheet = false }
        )
    }
}

@Composable
private fun SectionHeaderLabel(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = SecondaryInk,
            letterSpacing = 0.6.sp
        )
        Text(
            text = "$count",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = SecondaryInk
        )
    }
}

@Composable
private fun IntegrationServiceCard(
    state: IntegrationServiceState,
    primaryAccount: ConnectedProviderAccount?,
    onOpenDetail: () -> Unit,
    onPrimaryAction: () -> Unit
) {
    val spec = state.spec
    val status = state.status
    val fmt = remember { SimpleDateFormat("MMM d · h:mm a", Locale.US) }

    Surface(
        onClick = onOpenDetail,
        shape = RoundedCornerShape(18.dp),
        color = CardSurface,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("integration_card_${spec.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AuthenticPluginBrandIcon(
                    iconKey = spec.iconKey,
                    size = 46.dp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = spec.title,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        if (spec.isVerifiedProvider) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = "Verified Provider",
                                tint = SparkBlue,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = SecondarySurface
                        ) {
                            Text(
                                text = spec.category.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SecondaryInk,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = spec.shortDescription,
                        fontSize = 13.sp,
                        color = SecondaryInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 18.sp
                    )

                    if (status == IntegrationConnectionStatus.CONNECTED && primaryAccount != null) {
                        Text(
                            text = "Last used: ${fmt.format(Date(primaryAccount.lastUsedAtEpochMs))} · ${primaryAccount.grantedScopes.size} scope(s)",
                            fontSize = 11.sp,
                            color = SecondaryInk
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IntegrationStatusPill(
                    status = status,
                    connectedAccountLabel = primaryAccount?.accountEmail?.ifBlank { state.connectedAccountLabel }
                        ?: state.connectedAccountLabel
                )

                when (status) {
                    IntegrationConnectionStatus.CONNECTED -> {
                        OutlinedButton(
                            onClick = onOpenDetail,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("manage_integration_${spec.id}")
                        ) {
                            Text("Manage", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                        }
                    }

                    IntegrationConnectionStatus.EXPIRED_OR_REAUTH_REQUIRED,
                    IntegrationConnectionStatus.EXPIRED,
                    IntegrationConnectionStatus.NEEDS_ATTENTION -> {
                        Button(
                            onClick = onPrimaryAction,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryInk, contentColor = PureWhite),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("reconnect_integration_${spec.id}")
                        ) {
                            Text("Reconnect", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    IntegrationConnectionStatus.UNAVAILABLE_BACKEND -> {
                        OutlinedButton(
                            onClick = onOpenDetail,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("unavailable_integration_${spec.id}")
                        ) {
                            Text("Unavailable", fontSize = 12.sp, color = SecondaryInk)
                        }
                    }

                    IntegrationConnectionStatus.DISCONNECTED,
                    IntegrationConnectionStatus.AVAILABLE -> {
                        Button(
                            onClick = onPrimaryAction,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryInk, contentColor = PureWhite),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("connect_integration_${spec.id}")
                        ) {
                            Text("Connect", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IntegrationStatusPill(
    status: IntegrationConnectionStatus,
    connectedAccountLabel: String
) {
    val (bg, fg, label) = when (status) {
        IntegrationConnectionStatus.CONNECTED -> Triple(
            Color(0xFFF0FDF4),
            SuccessGreen,
            if (connectedAccountLabel.isNotBlank()) "Connected · $connectedAccountLabel" else "Connected"
        )
        IntegrationConnectionStatus.EXPIRED_OR_REAUTH_REQUIRED,
        IntegrationConnectionStatus.EXPIRED,
        IntegrationConnectionStatus.NEEDS_ATTENTION -> Triple(
            Color(0xFFFFFBEB),
            WarningAmber,
            "Reauthorization required"
        )
        IntegrationConnectionStatus.UNAVAILABLE_BACKEND -> Triple(
            SecondarySurface,
            SecondaryInk,
            "Provider unavailable"
        )
        IntegrationConnectionStatus.DISCONNECTED,
        IntegrationConnectionStatus.AVAILABLE -> Triple(
            SecondarySurface,
            SecondaryInk,
            "Disconnected"
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntegrationDetailSheet(
    state: IntegrationServiceState,
    accounts: List<ConnectedProviderAccount>,
    onDismiss: () -> Unit,
    onConnectOrReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSwitchPrimaryAccount: (String) -> Unit,
    onRequestGoogleSignIn: (() -> Unit)?
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spec = state.spec
    val fmt = remember { SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("integration_detail_sheet_${spec.id}"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AuthenticPluginBrandIcon(
                    iconKey = spec.iconKey,
                    size = 52.dp
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = spec.title,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk
                        )
                        if (spec.isVerifiedProvider) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = "Verified Provider",
                                tint = SparkBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    Text(
                        text = "${spec.developerPublisher} · v${spec.version} · Released ${spec.releaseDate}",
                        fontSize = 12.sp,
                        color = SecondaryInk
                    )
                }

                IntegrationStatusPill(
                    status = state.status,
                    connectedAccountLabel = ""
                )
            }

            // Connected Accounts & Health Section
            if (state.status == IntegrationConnectionStatus.CONNECTED || accounts.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardSurface,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "CONNECTED ACCOUNT & HEALTH STATUS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SecondaryInk
                        )
                        if (accounts.isNotEmpty()) {
                            accounts.forEach { acc ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(PureWhite)
                                        .border(
                                            1.dp,
                                            if (acc.isPrimary) SparkBlue else HairlineBorder,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable { onSwitchPrimaryAccount(acc.accountId) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AccountCircle,
                                            contentDescription = null,
                                            tint = if (acc.isPrimary) SparkBlue else SecondaryInk,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column {
                                            Text(
                                                text = acc.accountEmail,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PrimaryInk
                                            )
                                            Text(
                                                text = "Last used: ${fmt.format(Date(acc.lastUsedAtEpochMs))}",
                                                fontSize = 11.sp,
                                                color = SecondaryInk
                                            )
                                        }
                                    }
                                    Text(
                                        text = acc.healthStatus.label,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SuccessGreen
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Account: ${state.connectedAccountLabel.ifBlank { "Verified Account" }}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = PrimaryInk
                            )
                        }
                        Text(
                            text = "Credential Ref: ${state.credentialReferenceId.take(24)} (Encrypted in AndroidKeyStore AES-GCM)",
                            fontSize = 11.5.sp,
                            color = SecondaryInk
                        )
                    }
                }
            }

            // Plain-Language Permissions
            if (spec.plainLanguagePermissions.isNotEmpty()) {
                DetailBlock(
                    heading = "GRANTED PERMISSIONS (PLAIN LANGUAGE)",
                    items = spec.plainLanguagePermissions.map { "${it.first}: ${it.second}" }
                )
            }

            // 1. What the connection enables
            DetailBlock(
                heading = "WHAT THIS CONNECTION ENABLES",
                items = spec.whatItEnables
            )

            // 2. What information is accessed
            DetailBlock(
                heading = "INFORMATION ACCESSED",
                items = spec.accessedInformation
            )

            // 3. What actions Spark AI can perform
            DetailBlock(
                heading = "SUPPORTED SPARK AI ACTIONS",
                items = spec.supportedActions
            )

            // 4. Least-privilege OAuth Scopes
            if (spec.leastPrivilegeScopes.isNotEmpty()) {
                DetailBlock(
                    heading = "LEAST-PRIVILEGE OAUTH SCOPES",
                    items = spec.leastPrivilegeScopes
                )
            }

            // Unavailable backend notice if applicable
            if (!spec.isBackendConfigured) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFFFBEB),
                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Provider Unavailable (External Paid Credentials Required)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WarningAmber
                        )
                        Text(
                            text = spec.unavailableReason,
                            fontSize = 12.sp,
                            color = PrimaryInk
                        )
                    }
                }
            }

            // How to disconnect or revoke access
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CardSurface,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "PRIVACY, TERMS & REVOCATION",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SecondaryInk
                    )
                    Text(
                        text = spec.disconnectInstructions,
                        fontSize = 12.sp,
                        color = SecondaryInk
                    )
                    Text(
                        text = "Privacy Policy: ${spec.privacyPolicyUrl} · Terms: ${spec.termsOfServiceUrl}",
                        fontSize = 11.sp,
                        color = SecondaryInk
                    )
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (state.status) {
                    IntegrationConnectionStatus.CONNECTED -> {
                        OutlinedButton(
                            onClick = onConnectOrReconnect,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = PrimaryInk, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Verify / Refresh", color = PrimaryInk)
                        }

                        Button(
                            onClick = onDisconnect,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = PureWhite),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sheet_disconnect_button_${spec.id}")
                        ) {
                            Icon(Icons.Outlined.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Disconnect")
                        }
                    }

                    IntegrationConnectionStatus.EXPIRED_OR_REAUTH_REQUIRED,
                    IntegrationConnectionStatus.EXPIRED,
                    IntegrationConnectionStatus.NEEDS_ATTENTION -> {
                        Button(
                            onClick = onConnectOrReconnect,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryInk, contentColor = PureWhite),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sheet_reconnect_button_${spec.id}")
                        ) {
                            Text("Reconnect ${spec.title}")
                        }
                    }

                    IntegrationConnectionStatus.DISCONNECTED,
                    IntegrationConnectionStatus.AVAILABLE -> {
                        if (spec.isBackendConfigured) {
                            Button(
                                onClick = onConnectOrReconnect,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryInk, contentColor = PureWhite),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sheet_connect_button_${spec.id}")
                            ) {
                                Text("Connect ${spec.title}")
                            }
                        } else {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Close", color = PrimaryInk)
                            }
                        }
                    }

                    IntegrationConnectionStatus.UNAVAILABLE_BACKEND -> {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Close", color = PrimaryInk)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectionHistorySheet(
    events: List<IntegrationConnectionEvent>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { SimpleDateFormat("MMM d, h:mm:ss a", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Integration & OAuth Connection History",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = PrimaryInk
            )
            Text(
                text = "Real-time audit log of OAuth 2.0 authorizations, scope upgrades, API invocations, and revocations.",
                fontSize = 12.5.sp,
                color = SecondaryInk
            )

            if (events.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardSurface,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No connection activity recorded yet.",
                        fontSize = 13.sp,
                        color = SecondaryInk,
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
                    items(events, key = { it.id }) { ev ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardSurface,
                            border = BorderStroke(1.dp, HairlineBorder),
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
                                        color = PrimaryInk
                                    )
                                    Text(
                                        text = ev.status,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (ev.status == "SUCCESS") SuccessGreen else WarningAmber
                                    )
                                }
                                Text(
                                    text = "${ev.accountLabel} · ${fmt.format(Date(ev.timestampEpochMs))}",
                                    fontSize = 11.sp,
                                    color = SecondaryInk
                                )
                                Text(
                                    text = ev.summary,
                                    fontSize = 12.sp,
                                    color = PrimaryInk
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun DetailBlock(
    heading: String,
    items: List<String>
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardSurface,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = heading,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = SecondaryInk,
                letterSpacing = 0.5.sp
            )
            items.forEach { line ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("•", fontSize = 13.sp, color = PrimaryInk)
                    Text(
                        text = line,
                        fontSize = 13.sp,
                        color = PrimaryInk,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}
