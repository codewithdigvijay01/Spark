package com.example.ui.screens.plugins

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.plugins.GooglePluginConnectionUiStatus
import com.example.data.plugins.GooglePluginUiConnectionState
import com.example.data.plugins.PluginCategory
import com.example.data.plugins.PluginInstallationStatus
import com.example.data.plugins.PluginPricingTier
import com.example.data.plugins.PluginRegistry
import com.example.data.plugins.PluginRuntimeState
import com.example.data.plugins.SigningCertificateReadout
import com.example.util.rememberIsReduceMotion
import java.util.Locale

@Composable
fun PluginMarketplaceScreen(
    viewModel: PluginViewModel,
    initialPluginId: String? = null,
    onBack: () -> Unit,
    onOpenIntegrations: () -> Unit,
    onUsePluginInChat: (PluginRuntimeState) -> Unit,
    onTryPromptInChat: ((PluginRuntimeState, String) -> Unit)? = null
) {
    BackHandler(onBack = onBack)

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val reduceMotion = rememberIsReduceMotion()
    var showHeaderDropdown by remember { mutableStateOf(false) }
    var debugSigningReadout by remember { mutableStateOf<SigningCertificateReadout?>(null) }

    val googleAuthResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleGoogleResolutionResult(result.resultCode, result.data)
    }

    LaunchedEffect(Unit) {
        GooglePluginAuthManager.logDebugSigningReadoutIfNeeded(context)
    }

    LaunchedEffect(state.pendingGoogleAuthResolution) {
        val pending = state.pendingGoogleAuthResolution ?: return@LaunchedEffect
        runCatching {
            googleAuthResolutionLauncher.launch(pending.intentSenderRequest)
        }.onFailure {
            viewModel.handleGoogleResolutionResult(Activity.RESULT_CANCELED, null)
        }
    }

    LaunchedEffect(initialPluginId) {
        if (!initialPluginId.isNullOrBlank()) {
            val match = viewModel.uiState.value.plugins.firstOrNull { it.pluginId == initialPluginId }
            if (match != null) {
                viewModel.openPluginDetail(match)
            }
        } else {
            viewModel.openPluginDetail(null)
        }
    }

    val popularPriorityOrder = remember {
        listOf(
            PluginRegistry.ID_GMAIL_PLUGIN,
            PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN,
            PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN,
            PluginRegistry.ID_GITHUB_PLUGIN,
            PluginRegistry.ID_GOOGLE_DOCS_PLUGIN,
            PluginRegistry.ID_NOTION_PLUGIN
        )
    }

    val popularPlugins = remember(state.plugins) {
        val byId = state.plugins.associateBy { it.pluginId }
        val prioritized = popularPriorityOrder.mapNotNull { byId[it] }
        val remainingFeatured = state.plugins.filter {
            it.pluginId !in popularPriorityOrder && it.spec.isFeatured
        }
        (prioritized + remainingFeatured).distinctBy { it.pluginId }.take(6)
    }

    val noteworthyPlugins = remember(state.plugins, popularPlugins) {
        val popIds = popularPlugins.map { it.pluginId }.toSet()
        state.plugins.filter { it.pluginId !in popIds }
    }

    val isDefaultEditorialMode = state.selectedSection == PluginMarketplaceSection.DISCOVER &&
        state.selectedCategory == PluginCategory.ALL &&
        state.searchQuery.isBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PluginPureWhite)
            .testTag("plugin_marketplace_screen")
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = PluginPureWhite,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PluginPureWhite)
                        .statusBarsPadding()
                ) {
                    // Top Bar: Circular <- Back | Centered "Plugins v" Dropdown
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .padding(horizontal = 16.dp)
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = PluginPureWhite,
                            border = BorderStroke(0.75.dp, PluginHairlineBorder),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(48.dp)
                                .testTag("plugins_back_button")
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

                        Box(modifier = Modifier.align(Alignment.Center)) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { showHeaderDropdown = true }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .testTag("plugins_screen_title"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (state.selectedSection == PluginMarketplaceSection.DISCOVER) {
                                        "Plugins"
                                    } else {
                                        state.selectedSection.label
                                    },
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PluginPrimaryInk
                                )
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = "Filter plugins",
                                    tint = PluginPrimaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showHeaderDropdown,
                                onDismissRequest = { showHeaderDropdown = false },
                                modifier = Modifier.background(PluginPureWhite)
                            ) {
                                PluginMarketplaceSection.entries.forEach { section ->
                                    DropdownMenuItem(
                                        text = {
                                            val suffix = if (section == PluginMarketplaceSection.INSTALLED &&
                                                state.connectedAndInstalledPlugins.isNotEmpty()
                                            ) {
                                                " (${state.connectedAndInstalledPlugins.size})"
                                            } else ""
                                            Text(
                                                text = "${section.label}$suffix",
                                                fontSize = 14.sp,
                                                fontWeight = if (state.selectedSection == section) FontWeight.SemiBold else FontWeight.Normal,
                                                color = PluginPrimaryInk
                                            )
                                        },
                                        onClick = {
                                            viewModel.selectSection(section)
                                            showHeaderDropdown = false
                                        }
                                    )
                                }
                                HorizontalDivider(color = PluginHairlineBorder, thickness = 0.75.dp)
                                DropdownMenuItem(
                                    text = { Text("Activity & OAuth logs", fontSize = 14.sp, color = PluginPrimaryInk) },
                                    onClick = {
                                        showHeaderDropdown = false
                                        viewModel.setShowExecutionLogsSheet(true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Manage Integrations", fontSize = 14.sp, color = PluginPrimaryInk) },
                                    onClick = {
                                        showHeaderDropdown = false
                                        onOpenIntegrations()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Google OAuth Diagnostics (SHA-1 / 403)",
                                            fontSize = 13.5.sp,
                                            color = PluginSecondaryInk
                                        )
                                    },
                                    onClick = {
                                        showHeaderDropdown = false
                                        debugSigningReadout = GooglePluginAuthManager.getSigningSignatureReadout(context)
                                    }
                                )
                            }
                        }
                    }

                    // Category filter pills when viewing Categories section
                    AnimatedVisibility(visible = state.selectedSection == PluginMarketplaceSection.CATEGORIES) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PluginCategory.entries.filter { it.showInFilterBar }.forEach { category ->
                                val selected = state.selectedCategory == category
                                Surface(
                                    onClick = { viewModel.selectCategory(category) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) PluginPrimaryInk else PluginSecondarySurface,
                                    border = BorderStroke(0.75.dp, if (selected) PluginPrimaryInk else PluginHairlineBorder),
                                    modifier = Modifier.testTag("plugin_category_${category.name}")
                                ) {
                                    Text(
                                        text = category.label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (selected) PluginPureWhite else PluginPrimaryInk,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Actionable Non-Looping Google OAuth 403 / Verification Diagnostic Card
                    val blockedGooglePlugin = remember(state.googlePluginStates) {
                        state.googlePluginStates.values.firstOrNull {
                            GooglePluginAuthManager.isOAuthVerificationOrTestUserError(it)
                        }
                    }
                    AnimatedVisibility(visible = blockedGooglePlugin != null) {
                        val blocked = blockedGooglePlugin ?: return@AnimatedVisibility
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("google_oauth_403_diagnostic_card"),
                            shape = RoundedCornerShape(16.dp),
                            color = PluginCardSurface,
                            border = BorderStroke(1.dp, PluginWarningAmber.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Security,
                                        contentDescription = null,
                                        tint = PluginWarningAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Google OAuth Access Blocked (403 / Testing Mode)",
                                        color = PluginPrimaryInk,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = blocked.errorMessage ?: "Google blocked sign-in while this app is in External Testing or awaiting Google verification.",
                                    color = PluginSecondaryInk,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                                Text(
                                    text = "How to fix in Google Cloud Console: Open Google Auth Platform → Audience → Test users and add your Google account, or submit restricted Gmail/Calendar scopes for Google OAuth verification.",
                                    color = PluginSecondaryInk,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            val details = blocked.copyableErrorDetails
                                                ?: GooglePluginAuthManager.getSigningSignatureReadout(context).let {
                                                    "Package=${it.packageName} | SHA1=${it.sha1ColonHex}"
                                                }
                                            clipboardManager.setText(AnnotatedString(details))
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Copy Diagnostics", color = PluginSparkBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    TextButton(
                                        onClick = {
                                            debugSigningReadout = GooglePluginAuthManager.getSigningSignatureReadout(context)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("View SHA-1", color = PluginPrimaryInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }

                    // Status or Error Banner
                    AnimatedVisibility(visible = state.statusBannerMessage != null || state.errorBannerMessage != null) {
                        val isErr = state.errorBannerMessage != null
                        val msg = state.errorBannerMessage ?: state.statusBannerMessage.orEmpty()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isErr) PluginDangerRed.copy(alpha = 0.12f) else PluginSecondarySurface)
                                .border(
                                    0.75.dp,
                                    if (isErr) PluginDangerRed.copy(alpha = 0.35f) else PluginHairlineBorder,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = msg,
                                fontSize = 12.5.sp,
                                color = if (isErr) PluginDangerRed else PluginPrimaryInk,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { viewModel.clearBanners() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("Dismiss", fontSize = 12.sp, color = PluginSecondaryInk)
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("plugin_marketplace_list"),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 108.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isDefaultEditorialMode) {
                        // 1. Installed Horizontal Icon Strip
                        if (state.connectedAndInstalledPlugins.isNotEmpty()) {
                            item(key = "section_installed_header") {
                                PluginSectionHeaderRow(
                                    title = "Installed",
                                    onClick = { viewModel.selectSection(PluginMarketplaceSection.INSTALLED) }
                                )
                            }
                            item(key = "connected_integrations_strip") {
                                LazyRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                        .testTag("connected_integrations_bar"),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(state.connectedAndInstalledPlugins, key = { "inst_${it.pluginId}" }) { plugin ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable { viewModel.openPluginDetail(plugin) }
                                        ) {
                                            AuthenticPluginBrandIcon(
                                                iconKey = plugin.spec.icon,
                                                size = 58.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. Popular Section (Gmail, Google Calendar, Google Drive, GitHub, ...)
                        item(key = "section_popular_header") {
                            PluginSectionHeaderRow(
                                title = "Popular",
                                onClick = { viewModel.selectSection(PluginMarketplaceSection.FEATURED) }
                            )
                        }
                        items(popularPlugins, key = { "pop_${it.pluginId}" }) { pluginState ->
                            PluginCompactRow(
                                state = pluginState,
                                googleConnectionState = state.googlePluginStates[pluginState.pluginId],
                                onOpenDetail = { viewModel.openPluginDetail(pluginState) },
                                onActionClick = {
                                    handlePluginRowAction(pluginState, viewModel, onOpenIntegrations)
                                }
                            )
                        }

                        // 3. New & Noteworthy Section
                        if (noteworthyPlugins.isNotEmpty()) {
                            item(key = "section_noteworthy_header") {
                                Spacer(modifier = Modifier.height(8.dp))
                                PluginSectionHeaderRow(
                                    title = "New & Noteworthy",
                                    onClick = { viewModel.selectSection(PluginMarketplaceSection.CATEGORIES) }
                                )
                            }
                            items(noteworthyPlugins, key = { "new_${it.pluginId}" }) { pluginState ->
                                PluginCompactRow(
                                    state = pluginState,
                                    googleConnectionState = state.googlePluginStates[pluginState.pluginId],
                                    onOpenDetail = { viewModel.openPluginDetail(pluginState) },
                                    onActionClick = {
                                        handlePluginRowAction(pluginState, viewModel, onOpenIntegrations)
                                    }
                                )
                            }
                        }
                    } else {
                        val filtered = state.filteredPlugins
                        if (filtered.isEmpty()) {
                            item(key = "empty_plugins") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = PluginSecondarySurface,
                                    border = BorderStroke(0.75.dp, PluginHairlineBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Extension,
                                            contentDescription = null,
                                            tint = PluginSecondaryInk,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text(
                                            text = if (state.selectedSection == PluginMarketplaceSection.INSTALLED) {
                                                "No plugins connected yet"
                                            } else {
                                                "No matching plugins"
                                            },
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PluginPrimaryInk
                                        )
                                        Text(
                                            text = if (state.selectedSection == PluginMarketplaceSection.INSTALLED) {
                                                "Connect Gmail, Google Calendar, or other tools from Discover."
                                            } else {
                                                "Try clearing your search or choosing another filter."
                                            },
                                            fontSize = 13.sp,
                                            color = PluginSecondaryInk,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        } else {
                            items(filtered, key = { "filt_${it.pluginId}" }) { pluginState ->
                                PluginCompactRow(
                                    state = pluginState,
                                    googleConnectionState = state.googlePluginStates[pluginState.pluginId],
                                    onOpenDetail = { viewModel.openPluginDetail(pluginState) },
                                    onActionClick = {
                                        handlePluginRowAction(pluginState, viewModel, onOpenIntegrations)
                                    }
                                )
                            }
                        }
                    }
                }

                // Bottom Floating Search Pill
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    PluginPureWhite.copy(alpha = 0.90f),
                                    PluginPureWhite
                                )
                            )
                        )
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = PluginPureWhite,
                        border = BorderStroke(0.75.dp, PluginHairlineBorder),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Search plugins",
                                tint = PluginSecondaryInk,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (state.searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search plugins",
                                        fontSize = 15.sp,
                                        color = PluginSecondaryInk
                                    )
                                }
                                BasicTextField(
                                    value = state.searchQuery,
                                    onValueChange = viewModel::updateSearchQuery,
                                    singleLine = true,
                                    textStyle = TextStyle(color = PluginPrimaryInk, fontSize = 15.sp),
                                    cursorBrush = SolidColor(PluginPrimaryInk),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("plugin_search_input")
                                )
                            }
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { viewModel.updateSearchQuery("") },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear search",
                                        tint = PluginSecondaryInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Slide-in Full-Screen Plugin Detail Page
        val detailPlugin = state.selectedPluginDetail
        val detailAnimDuration = if (reduceMotion) 0 else 240
        AnimatedVisibility(
            visible = detailPlugin != null,
            enter = slideInHorizontally(
                animationSpec = tween(detailAnimDuration, easing = FastOutSlowInEasing),
                initialOffsetX = { it }
            ) + fadeIn(tween(detailAnimDuration)),
            exit = slideOutHorizontally(
                animationSpec = tween(detailAnimDuration, easing = FastOutSlowInEasing),
                targetOffsetX = { it }
            ) + fadeOut(tween(detailAnimDuration))
        ) {
            if (detailPlugin != null) {
                val depId = detailPlugin.spec.connectorDependencies.firstOrNull()
                val accountsForPlugin = if (depId != null) {
                    state.connectedAccounts.filter { it.integrationId == depId }
                } else {
                    emptyList()
                }
                PluginDetailFullScreen(
                    state = detailPlugin,
                    connectedAccounts = accountsForPlugin,
                    isBusy = state.isBusy,
                    onDismiss = {
                        if (!initialPluginId.isNullOrBlank()) {
                            viewModel.openPluginDetail(null)
                            onBack()
                        } else {
                            viewModel.openPluginDetail(null)
                        }
                    },
                    onInstall = {
                        val installInitial = detailPlugin.pluginId == PluginRegistry.ID_STUDY_ARCHITECT &&
                            detailPlugin.installedVersion == null
                        viewModel.installPlugin(detailPlugin.pluginId, installInitial)
                    },
                    onConnectAccount = {
                        viewModel.openConnectSheet(detailPlugin)
                    },
                    onDisconnectIntegration = {
                        viewModel.disconnectPluginIntegration(detailPlugin.pluginId)
                    },
                    onSwitchPrimaryAccount = { accountId ->
                        if (depId != null) {
                            viewModel.switchPrimaryAccount(depId, accountId)
                        }
                    },
                    onUpdate = { viewModel.updatePlugin(detailPlugin.pluginId) },
                    onUninstall = { viewModel.uninstallPlugin(detailPlugin.pluginId) },
                    onToggleEnabled = { enabled -> viewModel.togglePluginEnabled(detailPlugin.pluginId, enabled) },
                    onOpenIntegrations = {
                        viewModel.openPluginDetail(null)
                        onOpenIntegrations()
                    },
                    onOpenExecutionLogs = { viewModel.setShowExecutionLogsSheet(true) },
                    onUseInChat = {
                        viewModel.openPluginDetail(null)
                        onUsePluginInChat(detailPlugin)
                    },
                    onTryShowcasePrompt = { promptText ->
                        viewModel.openPluginDetail(null)
                        if (onTryPromptInChat != null) {
                            onTryPromptInChat(detailPlugin, promptText)
                        } else {
                            onUsePluginInChat(detailPlugin)
                        }
                    },
                    googleConnectionState = state.googlePluginStates[detailPlugin.pluginId],
                    onGrantCapability = { scope ->
                        viewModel.grantSingleCapabilityScope(detailPlugin.pluginId, scope)
                    },
                    onChangeAccount = {
                        viewModel.changeGooglePluginAccount(detailPlugin.pluginId)
                    },
                    onRetryConnection = {
                        viewModel.retryGooglePluginConnection(detailPlugin.pluginId)
                    },
                    onCopyErrorDetails = { details ->
                        clipboardManager.setText(AnnotatedString(details))
                        viewModel.setStatusBannerMessage("Error details copied to clipboard.")
                    }
                )
            }
        }
    }

    // Per-Permission Tick & Google Identity Authorization Sheet
    val connectTarget = state.connectSheetTarget
    if (connectTarget != null) {
        PluginOAuthConnectSheet(
            plugin = connectTarget,
            defaultAccountEmail = state.signedInEmail,
            existingAccounts = state.connectedAccounts,
            onDismiss = { viewModel.openConnectSheet(null) },
            onAuthorizeAccount = { email, authMethod, launchBrowser, selectedScopes, forcePicker ->
                viewModel.authorizeAndConnectPlugin(
                    pluginId = connectTarget.pluginId,
                    accountEmail = email,
                    authMethod = authMethod,
                    launchBrowserIfClientConfigured = launchBrowser,
                    requestedScopesOverride = selectedScopes,
                    forceAccountPicker = forcePicker
                )
            }
        )
    }

    // Connection & Tool Execution Logs Sheet
    if (state.showExecutionLogsSheet) {
        PluginExecutionLogsSheet(
            logs = state.executionLogs,
            connectionEvents = state.connectionHistory,
            onDismiss = { viewModel.setShowExecutionLogsSheet(false) }
        )
    }

    // Debug-Only Signing SHA-1 & Android OAuth Readout Dialog (No tokens shown)
    if (BuildConfig.DEBUG && debugSigningReadout != null) {
        val readout = debugSigningReadout!!
        val summaryText = buildString {
            appendLine("Package Name: ${readout.packageName}")
            appendLine("Application ID: ${readout.applicationId}")
            appendLine("Signing SHA-1: ${readout.sha1ColonHex}")
            appendLine("Signing SHA-256: ${readout.sha256ColonHex}")
            appendLine("Auth Flow: Play Services AuthorizationClient (Android OAuth client matched by package + SHA-1; no web client ID in code)")
        }.trim()
        AlertDialog(
            onDismissRequest = { debugSigningReadout = null },
            containerColor = PluginPureWhite,
            title = {
                Text(
                    text = "Signing & OAuth Diagnostics",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PluginPrimaryInk
                )
            },
            text = {
                Text(
                    text = summaryText,
                    fontSize = 12.5.sp,
                    color = PluginSecondaryInk,
                    lineHeight = 18.sp
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    clipboardManager.setText(AnnotatedString(summaryText))
                    debugSigningReadout = null
                    viewModel.setStatusBannerMessage("Signing diagnostics copied.")
                }) {
                    Text("Copy", color = PluginSparkBlue, fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = {
                TextButton(onClick = { debugSigningReadout = null }) {
                    Text("Close", color = PluginPrimaryInk, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

private fun handlePluginRowAction(
    pluginState: PluginRuntimeState,
    viewModel: PluginViewModel,
    onOpenIntegrations: () -> Unit
) {
    val isConnectedOrInstalled = pluginState.isFullyInstalledAndReady || pluginState.isConnectedIntegrationReady
    when {
        isConnectedOrInstalled -> viewModel.openPluginDetail(pluginState)
        pluginState.spec.connectorDependencies.isNotEmpty() -> {
            if (pluginState.missingConnectors.isEmpty() || pluginState.missingConnectors.all { it.spec.isBackendConfigured }) {
                viewModel.openConnectSheet(pluginState)
            } else {
                viewModel.openPluginDetail(pluginState)
            }
        }
        pluginState.effectiveStatus == PluginInstallationStatus.AWAITING_AUTHORIZATION -> onOpenIntegrations()
        else -> {
            val installInitial = pluginState.pluginId == PluginRegistry.ID_STUDY_ARCHITECT &&
                pluginState.installedVersion == null
            viewModel.installPlugin(pluginState.pluginId, installInitial)
        }
    }
}

@Composable
private fun PluginSectionHeaderRow(
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = PluginSecondaryInk
        )
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = PluginSecondaryInk,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun PluginCompactRow(
    state: PluginRuntimeState,
    googleConnectionState: GooglePluginUiConnectionState? = null,
    onOpenDetail: () -> Unit,
    onActionClick: () -> Unit
) {
    val spec = state.spec
    val isGoogle = GooglePluginAuthManager.isGooglePlugin(spec.pluginId)
    val googleStatus = googleConnectionState?.status
    val isConnectedOrInstalled = if (isGoogle && googleStatus != null) {
        googleStatus == GooglePluginConnectionUiStatus.CONNECTED
    } else {
        state.isFullyInstalledAndReady || state.isConnectedIntegrationReady
    }
    val isLockedOrUnavailable = spec.pricingTier == PluginPricingTier.PREMIUM_PAID_SERVICE &&
        !isConnectedOrInstalled &&
        state.missingConnectors.any { !it.spec.isBackendConfigured }

    val subtitle = when (spec.pluginId) {
        PluginRegistry.ID_GMAIL_PLUGIN -> "Read and manage Gmail"
        PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN -> "Events, schedules, and invites"
        PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN -> "Drive, Docs, Sheets or Slides"
        PluginRegistry.ID_GITHUB_PLUGIN -> "Triage PRs, issues, CI, and publish"
        else -> spec.description
    }

    val statusText: String
    val statusColor: Color
    when {
        isGoogle && googleStatus == GooglePluginConnectionUiStatus.CONNECTING -> {
            statusText = "Connecting..."
            statusColor = PluginSparkBlue
        }
        isGoogle && googleStatus == GooglePluginConnectionUiStatus.RECONNECT_NEEDED -> {
            statusText = "Reconnect needed"
            statusColor = PluginWarningAmber
        }
        isGoogle && googleStatus == GooglePluginConnectionUiStatus.ERROR -> {
            statusText = googleConnectionState.errorMessage ?: "Connection error"
            statusColor = PluginDangerRed
        }
        isConnectedOrInstalled -> {
            val emailLabel = googleConnectionState?.accountEmail?.takeIf { it.isNotBlank() }
                ?: state.connectedAccountEmail
            if (!emailLabel.isNullOrBlank()) {
                statusText = "Connected · $emailLabel"
                statusColor = PluginSuccessGreen
            } else {
                statusText = subtitle
                statusColor = PluginSecondaryInk
            }
        }
        else -> {
            statusText = subtitle
            statusColor = PluginSecondaryInk
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenDetail)
            .padding(vertical = 8.dp)
            .testTag("plugin_card_${spec.pluginId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AuthenticPluginBrandIcon(
            iconKey = spec.icon,
            size = 50.dp
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = spec.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = PluginPrimaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = statusText,
                fontSize = 13.5.sp,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onActionClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(
                    if (isConnectedOrInstalled) "plugin_card_manage_${spec.pluginId}"
                    else "plugin_card_install_${spec.pluginId}"
                )
        ) {
            when {
                isConnectedOrInstalled -> Icon(
                    imageVector = Icons.Outlined.MoreHoriz,
                    contentDescription = "Manage ${spec.name}",
                    tint = PluginSecondaryInk,
                    modifier = Modifier.size(22.dp)
                )
                isLockedOrUnavailable -> Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "${spec.name} requires account configuration",
                    tint = PluginSecondaryInk,
                    modifier = Modifier.size(20.dp)
                )
                else -> Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Add ${spec.name}",
                    tint = PluginSecondaryInk,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Authentic Multi-Color Brand Icon Renderer (App Store Style Rounded Tile)
// -----------------------------------------------------------------------------

@Composable
fun AuthenticPluginBrandIcon(
    iconKey: String,
    size: Dp = 48.dp
) {
    val key = iconKey.lowercase(Locale.US)
    val corner = size * 0.26f

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(PluginPureWhite)
            .border(1.dp, PluginHairlineBorder, RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center
    ) {
        when (key) {
            "gmail", "mail" -> {
                Canvas(modifier = Modifier.size(size * 0.58f)) {
                    val w = this.size.width
                    val h = this.size.height
                    val stroke = w * 0.16f
                    drawLine(
                        color = Color(0xFFEA4335),
                        start = Offset(stroke / 2, h * 0.2f),
                        end = Offset(stroke / 2, h * 0.85f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0xFF4285F4),
                        start = Offset(w - stroke / 2, h * 0.2f),
                        end = Offset(w - stroke / 2, h * 0.85f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0xFF34A853),
                        start = Offset(w - stroke / 2, h * 0.65f),
                        end = Offset(w - stroke / 2, h * 0.85f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    val path = Path().apply {
                        moveTo(stroke / 2, h * 0.22f)
                        lineTo(w * 0.5f, h * 0.58f)
                        lineTo(w - stroke / 2, h * 0.22f)
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFFEA4335),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }

            "gcalendar", "calendar" -> {
                Box(
                    modifier = Modifier
                        .size(size * 0.72f)
                        .clip(RoundedCornerShape(size * 0.16f))
                        .background(Color(0xFF4285F4)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(size * 0.16f)
                                .background(Color(0xFF1967D2))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(PluginPureWhite),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "31",
                                fontSize = (size.value * 0.28f).sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1A73E8)
                            )
                        }
                    }
                }
            }

            "gdrive", "drive" -> {
                Canvas(modifier = Modifier.size(size * 0.58f)) {
                    val w = this.size.width
                    val h = this.size.height
                    val stroke = w * 0.18f
                    drawLine(
                        color = Color(0xFF34A853),
                        start = Offset(w * 0.5f, h * 0.14f),
                        end = Offset(w * 0.14f, h * 0.78f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0xFFFBBC04),
                        start = Offset(w * 0.5f, h * 0.14f),
                        end = Offset(w * 0.86f, h * 0.78f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0xFF4285F4),
                        start = Offset(w * 0.18f, h * 0.82f),
                        end = Offset(w * 0.82f, h * 0.82f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }

            "gdocs", "docs" -> {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = Color(0xFF4285F4),
                    modifier = Modifier.size(size * 0.54f)
                )
            }

            "github" -> {
                Box(
                    modifier = Modifier
                        .size(size * 0.74f)
                        .clip(CircleShape)
                        .background(Color(0xFF24292F)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Code,
                        contentDescription = null,
                        tint = PluginPureWhite,
                        modifier = Modifier.size(size * 0.42f)
                    )
                }
            }

            "notion" -> {
                Box(
                    modifier = Modifier
                        .size(size * 0.72f)
                        .clip(RoundedCornerShape(size * 0.14f))
                        .background(PluginPureWhite)
                        .border(1.5.dp, PluginPrimaryInk, RoundedCornerShape(size * 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "N",
                        fontSize = (size.value * 0.36f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Serif,
                        color = PluginPrimaryInk
                    )
                }
            }

            "slack" -> {
                Canvas(modifier = Modifier.size(size * 0.56f)) {
                    val w = this.size.width
                    val h = this.size.height
                    val r = w * 0.11f
                    drawRoundRect(
                        color = Color(0xFF36C5F0),
                        topLeft = Offset(w * 0.1f, h * 0.25f),
                        size = Size(w * 0.38f, r * 2),
                        cornerRadius = CornerRadius(r, r)
                    )
                    drawRoundRect(
                        color = Color(0xFF2EB67D),
                        topLeft = Offset(w * 0.56f, h * 0.1f),
                        size = Size(r * 2, h * 0.38f),
                        cornerRadius = CornerRadius(r, r)
                    )
                    drawRoundRect(
                        color = Color(0xFFE01E5A),
                        topLeft = Offset(w * 0.22f, h * 0.52f),
                        size = Size(r * 2, h * 0.38f),
                        cornerRadius = CornerRadius(r, r)
                    )
                    drawRoundRect(
                        color = Color(0xFFECB22E),
                        topLeft = Offset(w * 0.52f, h * 0.56f),
                        size = Size(w * 0.38f, r * 2),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
            }

            "dropbox" -> {
                Icon(
                    imageVector = Icons.Outlined.CloudQueue,
                    contentDescription = null,
                    tint = Color(0xFF0061FF),
                    modifier = Modifier.size(size * 0.56f)
                )
            }

            "outlook" -> {
                Box(
                    modifier = Modifier
                        .size(size * 0.72f)
                        .clip(RoundedCornerShape(size * 0.16f))
                        .background(Color(0xFF0078D4)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = null,
                        tint = PluginPureWhite,
                        modifier = Modifier.size(size * 0.42f)
                    )
                }
            }

            "video", "youtube" -> {
                Box(
                    modifier = Modifier
                        .size(size * 0.72f)
                        .clip(RoundedCornerShape(size * 0.18f))
                        .background(Color(0xFFFF0000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VideoLibrary,
                        contentDescription = null,
                        tint = PluginPureWhite,
                        modifier = Modifier.size(size * 0.4f)
                    )
                }
            }

            "workspace" -> {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = Color(0xFF1A73E8),
                    modifier = Modifier.size(size * 0.54f)
                )
            }

            "globe" -> {
                Icon(
                    imageVector = Icons.Outlined.Language,
                    contentDescription = null,
                    tint = Color(0xFF0284C7),
                    modifier = Modifier.size(size * 0.54f)
                )
            }

            "book" -> {
                Icon(
                    imageVector = Icons.Outlined.Book,
                    contentDescription = null,
                    tint = Color(0xFF7C3AED),
                    modifier = Modifier.size(size * 0.54f)
                )
            }

            "radar", "monitor" -> {
                Icon(
                    imageVector = Icons.Outlined.TrackChanges,
                    contentDescription = null,
                    tint = Color(0xFF0D9488),
                    modifier = Modifier.size(size * 0.54f)
                )
            }

            "message" -> {
                Icon(
                    imageVector = Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    tint = Color(0xFF25D366),
                    modifier = Modifier.size(size * 0.54f)
                )
            }

            "security" -> {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = null,
                    tint = PluginPrimaryInk,
                    modifier = Modifier.size(size * 0.52f)
                )
            }

            "lock" -> {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = PluginPrimaryInk,
                    modifier = Modifier.size(size * 0.52f)
                )
            }

            "spark" -> {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = PluginSparkBlue,
                    modifier = Modifier.size(size * 0.54f)
                )
            }

            else -> {
                Icon(
                    imageVector = Icons.Outlined.Extension,
                    contentDescription = null,
                    tint = PluginPrimaryInk,
                    modifier = Modifier.size(size * 0.52f)
                )
            }
        }
    }
}
