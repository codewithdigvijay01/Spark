package com.example.ui.screens.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkTokens
import com.example.ui.theme.surface
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun ProjectChatTopHeaderBar(
    projectName: String,
    isHeaderVisible: Boolean,
    showLockOption: Boolean = false,
    isChatLocked: Boolean = false,
    onBackToProjectHome: () -> Unit,
    onExitProjectToMainChat: () -> Unit = {},
    onOpenProjectInstructions: () -> Unit,
    onOpenProjectFiles: () -> Unit,
    onToggleLockChat: () -> Unit = {},
    onArchiveChat: () -> Unit,
    onDeleteChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val isDark = tokens.isDark
    val headerBg = if (isDark) Color(0xFF000000) else Color.White
    val pillBg = if (isDark) Color(0xFF141417) else Color.White
    val pillBorder = if (isDark) Color(0xFF28282E) else Color(0xFFE5E5EA)
    val inkPrimary = if (isDark) Color(0xFFF4F4F6) else Color(0xFF111111)
    val density = LocalDensity.current
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var menuExpanded by remember { mutableStateOf(false) }

    val controlsAlpha by animateFloatAsState(
        targetValue = if (isHeaderVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "project_header_alpha"
    )
    val controlsTranslateYPx by animateFloatAsState(
        targetValue = if (isHeaderVisible) 0f else with(density) { (-52).dp.toPx() },
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "project_header_translate_y"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("project_chat_top_bar")
    ) {
        // Solid opaque scrim behind status bar + project header + clean 24dp fade (E6 fix)
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTopDp + 56.dp)
                    .background(headerBg)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(headerBg, Color.Transparent)
                        )
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .graphicsLayer {
                    alpha = controlsAlpha
                    translationY = controlsTranslateYPx
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Back button returning to Project Overview
            Surface(
                onClick = onBackToProjectHome,
                shape = CircleShape,
                color = pillBg,
                border = BorderStroke(1.dp, pillBorder),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("project_chat_back_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Project Overview",
                        tint = inkPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Centre: Project icon + Project Name (tappable to return to Project Overview)
            Surface(
                onClick = onBackToProjectHome,
                shape = RoundedCornerShape(999.dp),
                color = pillBg,
                border = BorderStroke(1.dp, pillBorder),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .testTag("project_chat_header_title")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = inkPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = projectName,
                        color = inkPrimary,
                        fontFamily = InterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right: Close Project (Main Chat) + three-dot menu
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = onExitProjectToMainChat,
                    shape = CircleShape,
                    color = pillBg,
                    border = BorderStroke(1.dp, pillBorder),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("project_chat_exit_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Exit project to Main Chat",
                            tint = inkPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Box {
                    Surface(
                        onClick = { menuExpanded = true },
                        shape = CircleShape,
                        color = pillBg,
                        border = BorderStroke(1.dp, pillBorder),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("project_chat_more_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.MoreHoriz,
                                contentDescription = "Project chat options",
                                tint = inkPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier
                            .background(pillBg)
                            .border(1.dp, pillBorder, RoundedCornerShape(16.dp))
                    ) {
                        DropdownMenuItem(
                            text = { Text("Exit to Main Chat", color = inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(Icons.Default.Close, contentDescription = null, tint = inkPrimary, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onExitProjectToMainChat()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Project instructions", color = inkPrimary, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Outlined.Tune, contentDescription = null, tint = inkPrimary, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenProjectInstructions()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Project files", color = inkPrimary, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.Description, contentDescription = null, tint = inkPrimary, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenProjectFiles()
                            }
                        )
                        HorizontalDivider(color = pillBorder, thickness = 0.5.dp)
                        if (showLockOption) {
                            DropdownMenuItem(
                                text = { Text(if (isChatLocked) "Unlock chat" else "Lock chat", color = inkPrimary, fontSize = 14.sp) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isChatLocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = inkPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleLockChat()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Archive chat", color = inkPrimary, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Outlined.Archive, contentDescription = null, tint = inkPrimary, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onArchiveChat()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete chat", color = Color(0xFFFF3B30), fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = Color(0xFFFF3B30), modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteChat()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatTopHeaderBar(
    tokens: SparkTokens,
    selectedModelName: String,
    activePersonaName: String? = null,
    activeToolName: String? = null,
    showPersonaChip: Boolean = false,
    showNewChatButton: Boolean = false,
    drawerProgress: () -> Float = { 0f },
    reduceMotion: Boolean = false,
    isTitlePopoverOpen: Boolean,
    isMoreOptionsOpen: Boolean = false,
    onBackClick: () -> Unit,
    onMenuClick: () -> Unit,
    onNewChatClick: () -> Unit = {},
    onTitleClick: (IntRect) -> Unit,
    onPersonaChipClick: () -> Unit = {},
    onMoreOptionsClick: (IntRect) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val chatPalette = remember(tokens.isDark) {
        com.example.ui.components.SparkChatColorTokens.resolve(tokens.isDark)
    }

    val cleanHeaderTitle = remember(selectedModelName) {
        selectedModelName.ifBlank { "Spark Pro" }
    }

    val activeSubtitle = remember(activePersonaName, activeToolName, showPersonaChip) {
        val customTool = activeToolName?.trim()?.takeIf { it.isNotEmpty() }
        val nonDefaultPersona = activePersonaName?.trim()?.takeIf {
            showPersonaChip && it.isNotEmpty() && !it.equals("Default", ignoreCase = true)
        }
        customTool ?: nonDefaultPersona
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (isTitlePopoverOpen) 180f else 0f,
        animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
            com.example.ui.components.SparkChatMotion.ICON_MORPH_MS,
            reduceMotion
        ),
        label = "title_chevron_rotation"
    )

    val pillFillTint = chatPalette.surface
    val headerBorderColor = chatPalette.composerBorder
    val headerShadowColor = chatPalette.composerShadow
    val headerIconTint = chatPalette.iconPrimary

    var titleBounds by remember { mutableStateOf(IntRect.Zero) }
    var moreOptionsBounds by remember { mutableStateOf(IntRect.Zero) }

    // Quick subtle pencil nudge animation on New Chat tap
    val newChatNudge = remember { Animatable(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_top_bar")
    ) {
        // Phase 1.1 & 1.2: Seamless bg-app top scrim fading to transparent (zero hard divider line)
        com.example.ui.components.SparkHeaderTopScrim(
            bgApp = chatPalette.bgApp,
            statusBarTopDp = statusBarTopDp,
            headerHeightDp = 52.dp,
            fadeExtensionDp = 12.dp
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                com.example.ui.components.SparkSidebarMenuButton(
                    isDark = tokens.isDark,
                    drawerProgress = drawerProgress,
                    reduceMotion = reduceMotion,
                    enabled = true,
                    testTag = "chat_sidebar_menu_button",
                    contentDescription = "Open menu",
                    onClick = onMenuClick
                )

                Spacer(modifier = Modifier.width(6.dp))

                // Locked borderless Model Selector with 150ms title crossfade + press micro-motion
                val pillInteractionSource = remember { MutableInteractionSource() }
                val isPillPressed by pillInteractionSource.collectIsPressedAsState()
                val pillScale by animateFloatAsState(
                    targetValue = if (isPillPressed) 0.94f else 1f,
                    animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
                        com.example.ui.components.SparkChatMotion.PRESS_MS,
                        reduceMotion
                    ),
                    label = "header_pill_scale"
                )
                val pillTintAlpha by animateFloatAsState(
                    targetValue = if (isPillPressed) 0.65f else 0f,
                    animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
                        com.example.ui.components.SparkChatMotion.PRESS_MS,
                        reduceMotion
                    ),
                    label = "header_pill_tint"
                )

                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                val b = coords.boundsInWindow()
                                titleBounds = IntRect(
                                    left = b.left.roundToInt(),
                                    top = b.top.roundToInt(),
                                    right = b.right.roundToInt(),
                                    bottom = b.bottom.roundToInt()
                                )
                            }
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .background(chatPalette.surfaceTint.copy(alpha = pillTintAlpha))
                        .clickable(
                            interactionSource = pillInteractionSource,
                            indication = androidx.compose.material3.ripple(bounded = true),
                            enabled = true,
                            onClick = { onTitleClick(titleBounds) }
                        )
                        .padding(horizontal = 8.dp)
                        .testTag("chat_header_title"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Column(
                        modifier = Modifier.graphicsLayer {
                            scaleX = pillScale
                            scaleY = pillScale
                        },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start
                    ) {
                        androidx.compose.animation.AnimatedContent(
                            targetState = cleanHeaderTitle,
                            transitionSpec = {
                                fadeIn(
                                    com.example.ui.components.SparkChatMotion.microSpec(
                                        com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS,
                                        reduceMotion
                                    )
                                ) togetherWith fadeOut(
                                    com.example.ui.components.SparkChatMotion.microSpec(
                                        com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS,
                                        reduceMotion
                                    )
                                )
                            },
                            label = "header_title_crossfade"
                        ) { titleText ->
                            val spaceIdx = titleText.indexOf(' ')
                            val brandPart = if (spaceIdx > 0) titleText.substring(0, spaceIdx) else titleText
                            val tierPart = if (spaceIdx > 0) titleText.substring(spaceIdx + 1).trim() else ""
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = brandPart,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.5.sp,
                                    lineHeight = 18.sp,
                                    letterSpacing = (-0.25).sp,
                                    color = chatPalette.textPrimary,
                                    maxLines = 1
                                )
                                if (tierPart.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = tierPart,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 15.sp,
                                        lineHeight = 18.sp,
                                        letterSpacing = (-0.2).sp,
                                        color = chatPalette.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(3.dp))
                                Icon(
                                    imageVector = SfChatIcons.ChevronDown,
                                    contentDescription = "Select model",
                                    tint = chatPalette.textSecondary,
                                    modifier = Modifier
                                        .size(11.dp)
                                        .graphicsLayer { rotationZ = chevronRotation }
                                )
                            }
                        }
                        if (activeSubtitle != null) {
                            Text(
                                text = activeSubtitle,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                color = chatPalette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Right unified floating capsule: New Chat (dimmed when empty, NEVER removed) + More (...)
            val newChatInteraction = remember { MutableInteractionSource() }
            val isNewChatPressed by newChatInteraction.collectIsPressedAsState()
            val newChatScale by animateFloatAsState(
                targetValue = if (isNewChatPressed && showNewChatButton) 0.92f else 1f,
                animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
                    com.example.ui.components.SparkChatMotion.PRESS_MS,
                    reduceMotion
                ),
                label = "header_new_chat_scale"
            )
            val newChatTintAlpha by animateFloatAsState(
                targetValue = if (isNewChatPressed && showNewChatButton) 1f else 0f,
                animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
                    com.example.ui.components.SparkChatMotion.PRESS_MS,
                    reduceMotion
                ),
                label = "header_new_chat_tint"
            )
            val newChatVisualAlpha by animateFloatAsState(
                targetValue = if (showNewChatButton) 1f else 0.36f,
                animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
                    com.example.ui.components.SparkChatMotion.TITLE_CROSSFADE_MS,
                    reduceMotion
                ),
                label = "header_new_chat_enabled_alpha"
            )

            val moreInteraction = remember { MutableInteractionSource() }
            val isMorePressed by moreInteraction.collectIsPressedAsState()
            val moreScale by animateFloatAsState(
                targetValue = if (isMorePressed) 0.92f else 1f,
                animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
                    com.example.ui.components.SparkChatMotion.PRESS_MS,
                    reduceMotion
                ),
                label = "header_more_scale"
            )
            val moreTintAlpha by animateFloatAsState(
                targetValue = if (isMorePressed) 1f else 0f,
                animationSpec = com.example.ui.components.SparkChatMotion.microSpec(
                    com.example.ui.components.SparkChatMotion.PRESS_MS,
                    reduceMotion
                ),
                label = "header_more_tint"
            )

            Box(
                modifier = Modifier
                    .height(48.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = coords.boundsInWindow()
                            moreOptionsBounds = IntRect(
                                left = b.left.roundToInt(),
                                top = b.top.roundToInt(),
                                right = b.right.roundToInt(),
                                bottom = b.bottom.roundToInt()
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .height(38.dp)
                        .surface(
                            shape = CircleShape,
                            fill = pillFillTint,
                            border = BorderStroke(1.dp, headerBorderColor),
                            shadowElevation = if (tokens.isDark) 0.dp else 2.dp,
                            shadowColor = headerShadowColor
                        )
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // New Chat icon: dimmed when empty, NEVER removed; subtle pencil nudge on tap
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 36.dp)
                            .clip(CircleShape)
                            .background(chatPalette.surfaceTint.copy(alpha = newChatTintAlpha))
                            .clickable(
                                interactionSource = newChatInteraction,
                                indication = androidx.compose.material3.ripple(bounded = true, radius = 18.dp),
                                enabled = showNewChatButton,
                                role = Role.Button,
                                onClick = {
                                    if (!reduceMotion) {
                                        coroutineScope.launch {
                                            newChatNudge.snapTo(0f)
                                            newChatNudge.animateTo(
                                                1f,
                                                tween(70, easing = com.example.ui.components.SparkChatMotion.EmphasizedDecelerate)
                                            )
                                            newChatNudge.animateTo(
                                                0f,
                                                tween(90, easing = com.example.ui.components.SparkChatMotion.StandardEasing)
                                            )
                                        }
                                    }
                                    onNewChatClick()
                                }
                            )
                            .graphicsLayer {
                                alpha = newChatVisualAlpha
                                scaleX = newChatScale
                                scaleY = newChatScale
                                translationY = -newChatNudge.value * 2.5.dp.toPx()
                                rotationZ = newChatNudge.value * -8f
                            }
                            .testTag("chat_header_new_chat_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SfChatIcons.ComposeNewChat,
                            contentDescription = "New chat",
                            tint = headerIconTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // More Options (...) icon
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 36.dp)
                            .clip(CircleShape)
                            .background(chatPalette.surfaceTint.copy(alpha = moreTintAlpha))
                            .clickable(
                                interactionSource = moreInteraction,
                                indication = androidx.compose.material3.ripple(bounded = true, radius = 18.dp),
                                enabled = true,
                                role = Role.Button,
                                onClick = { onMoreOptionsClick(moreOptionsBounds) }
                            )
                            .graphicsLayer {
                                scaleX = moreScale
                                scaleY = moreScale
                            }
                            .testTag("chat_new_session_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SfChatIcons.MoreHorizBoldOutline,
                            contentDescription = "Chat menu",
                            tint = headerIconTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatHeaderBackdrop(visible: Boolean, onDismiss: () -> Unit) {
    val headerPopoverBackdropAlpha by animateFloatAsState(
        targetValue = if (visible) 0.08f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "header_popover_backdrop_alpha"
    )
    if (headerPopoverBackdropAlpha > 0.005f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = headerPopoverBackdropAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        )
    }
}
