package com.example.ui.screens.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SupervisorAccount
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.account.AccountUsageRepository
import com.example.data.repository.UserRepository
import com.example.data.schedule.ScheduleQuotaConfig
import com.example.ui.components.GlassSheet
import com.example.ui.components.SparkBrandLogo
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.DeveloperProfile
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.UiPrefsState
import com.example.util.glassPress
import kotlinx.coroutines.launch

@Composable
internal fun AccountUsageLimitsScreen(
    tokens: SparkTokens,
    isGuest: Boolean,
    chatCount: Int,
    memoriesCount: Int,
    highlightedRowKey: String?,
    onBack: () -> Unit,
    onSignInClick: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val refreshScope = rememberCoroutineScope()
    val accent = LocalSparkAccent.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val usage by AccountUsageRepository.snapshot.collectAsState()

    LaunchedEffect(context, isGuest) {
        AccountUsageRepository.refreshSnapshot(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshScope.launch {
                    AccountUsageRepository.refreshSnapshot(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val peakActivityRef = maxOf(
        1,
        usage.messagesToday,
        usage.imagesGeneratedToday,
        usage.voiceMinutesToday.coerceAtLeast(if (usage.voiceActiveSecondsToday > 0L) 1 else 0),
        usage.pluginActionsToday
    ).toFloat()

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_usage_limits"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Usage and limits",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsSectionCaption("TODAY'S ACTIVITY", tokens)
                    Text(
                        text = usage.resetsLabel,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = secondaryText,
                        modifier = Modifier
                            .padding(end = 6.dp, bottom = 6.dp)
                            .testTag("usage_resets_midnight_label")
                    )
                }

                SettingsCard(tokens) {
                    UsageActivityBarRow(
                        label = "Messages today",
                        valueText = "${usage.messagesToday}",
                        fraction = (usage.messagesToday / peakActivityRef).coerceIn(0f, 1f),
                        accentColor = accent.fillColor(tokens.isDark),
                        tokens = tokens,
                        testTag = "usage_bar_messages"
                    )
                    SettingsHairlineDivider(tokens, indentStartDp = 18)
                    UsageActivityBarRow(
                        label = "Images generated",
                        valueText = "${usage.imagesGeneratedToday}",
                        fraction = (usage.imagesGeneratedToday / peakActivityRef).coerceIn(0f, 1f),
                        accentColor = accent.fillColor(tokens.isDark),
                        tokens = tokens,
                        testTag = "usage_bar_images"
                    )
                    SettingsHairlineDivider(tokens, indentStartDp = 18)
                    val voiceNumerator = if (usage.voiceActiveSecondsToday in 1L..59L) 1f else usage.voiceMinutesToday.toFloat()
                    UsageActivityBarRow(
                        label = "Voice minutes",
                        valueText = usage.voiceDisplayValue,
                        fraction = (voiceNumerator / peakActivityRef).coerceIn(0f, 1f),
                        accentColor = accent.fillColor(tokens.isDark),
                        tokens = tokens,
                        testTag = "usage_bar_voice"
                    )
                    SettingsHairlineDivider(tokens, indentStartDp = 18)
                    UsageActivityBarRow(
                        label = "Plugin actions",
                        valueText = "${usage.pluginActionsToday}",
                        fraction = (usage.pluginActionsToday / peakActivityRef).coerceIn(0f, 1f),
                        accentColor = accent.fillColor(tokens.isDark),
                        tokens = tokens,
                        testTag = "usage_bar_plugins"
                    )
                }

                val taskQuota = usage.enforcedTaskQuota
                if (taskQuota != null) {
                    Spacer(modifier = Modifier.height(18.dp))
                    SettingsSectionCaption("ENFORCED LIMITS", tokens)
                    SettingsCard(tokens) {
                        UsageActivityBarRow(
                            label = "Active scheduled tasks",
                            valueText = "${taskQuota.activeTaskCount} / ${taskQuota.maxActiveTasks}",
                            fraction = (taskQuota.activeTaskCount.toFloat() / taskQuota.maxActiveTasks.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
                            accentColor = accent.fillColor(tokens.isDark),
                            tokens = tokens,
                            subtitle = if (taskQuota.isGuest) {
                                "Guest limit • Sign in for ${ScheduleQuotaConfig().maxActiveTasksSignedInFree} active tasks"
                            } else {
                                "Maximum active scheduled tasks"
                            },
                            testTag = "usage_bar_enforced_tasks"
                        )
                        if (taskQuota.maxDailyExecutions > 0) {
                            SettingsHairlineDivider(tokens, indentStartDp = 18)
                            UsageActivityBarRow(
                                label = "Daily scheduled runs",
                                valueText = "${taskQuota.todayExecutionsCount} / ${taskQuota.maxDailyExecutions}",
                                fraction = (taskQuota.todayExecutionsCount.toFloat() / taskQuota.maxDailyExecutions.toFloat()).coerceIn(0f, 1f),
                                accentColor = accent.fillColor(tokens.isDark),
                                tokens = tokens,
                                subtitle = "Enforced daily limit for automated task runs",
                                testTag = "usage_bar_enforced_task_runs"
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                SettingsSectionCaption("PLAN & TOTALS", tokens)
                SettingsCard(tokens) {
                    SettingsNavRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "Active tier",
                        valueText = if (isGuest) "Guest Preview" else "Spark Core",
                        subtitle = if (isGuest) {
                            "Sign in with Google to sync memory & full history"
                        } else {
                            "Standard access to fast responses, web research & tools"
                        },
                        showChevron = isGuest,
                        rowKey = "usage_plan",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "usage_row_tier",
                        tokens = tokens,
                        onClick = { if (isGuest) onSignInClick() }
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        title = "Saved conversations",
                        valueText = "$chatCount",
                        showChevron = false,
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = "Saved memories",
                        valueText = if (isGuest) "Sign in" else "$memoriesCount",
                        showChevron = false,
                        tokens = tokens
                    )
                }

                if (isGuest) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(accent.fillColor(tokens.isDark))
                            .glassPress(onClick = onSignInClick)
                            .testTag("usage_signin_cta"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sign in with Google",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Counters reflect your real activity today and reset at midnight. Messages, images, voice, and plugin runs aren't capped.",
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = secondaryText,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

@Composable
private fun UsageActivityBarRow(
    label: String,
    valueText: String,
    fraction: Float,
    accentColor: Color,
    tokens: SparkTokens,
    subtitle: String? = null,
    testTag: String
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val trackColor = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFEAECEF)
    val animatedFraction by animateFloatAsState(
        targetValue = if (fraction <= 0f) 0f else fraction.coerceAtLeast(0.06f),
        animationSpec = tween(
            durationMillis = 360,
            easing = FastOutSlowInEasing
        ),
        label = "usage_bar_fill_$testTag"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = primaryText
            )
            Text(
                text = valueText,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = primaryText
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(trackColor)
        ) {
            if (animatedFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(accentColor)
                )
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = secondaryText
            )
        }
    }
}

@Composable
internal fun AccountParentalControlsScreen(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    isGuest: Boolean = false,
    onSignInClick: () -> Unit = {},
    onBack: () -> Unit
) {
    ParentalControlsRootScreen(
        tokens = tokens,
        uiPrefs = uiPrefs,
        highlightedRowKey = highlightedRowKey,
        isGuest = isGuest,
        onSignInClick = onSignInClick,
        onBack = onBack
    )
}

@Composable
internal fun AboutSparkScreen(
    tokens: SparkTokens,
    highlightedRowKey: String?,
    onBack: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit
) {
    var showBlockPlayground by remember { mutableStateOf(false) }

    if (showBlockPlayground) {
        BlockPlaygroundDialog(onDismiss = { showBlockPlayground = false })
    }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_about_spark"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "About Spark",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                SettingsCard(tokens) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SparkBrandLogo(
                            size = 40.dp,
                            tint = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Spark AI",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
                            )
                            Text(
                                text = "Fast multimodal assistant, tools & voice built for Android",
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                color = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
                            )
                        }
                    }
                    SettingsHairlineDivider(tokens, indentStartDp = 18)
                    SettingsNavRow(
                        icon = Icons.Outlined.Info,
                        title = "Version",
                        valueText = com.example.BuildConfig.VERSION_NAME,
                        showChevron = false,
                        rowKey = "about_version",
                        highlightedRowKey = highlightedRowKey,
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        title = "Send Feedback",
                        subtitle = "Share ideas or report an issue",
                        tokens = tokens,
                        testTag = "about_feedback_row",
                        onClick = onOpenFeedback
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.PrivacyTip,
                        title = "Privacy Policy",
                        tokens = tokens,
                        testTag = "about_privacy_row",
                        onClick = onOpenPrivacy
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Description,
                        title = "Terms of Service",
                        tokens = tokens,
                        testTag = "about_terms_row",
                        onClick = onOpenTerms
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "Block Playground",
                        subtitle = "Developer · Test chat_output_v1 blocks & streaming",
                        tokens = tokens,
                        testTag = "about_block_playground_row",
                        onClick = { showBlockPlayground = true }
                    )
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

/**
 * Root "Meet the developer" card.
 * PRIVACY RULE: Never renders DeveloperProfile.contactEmail in visible UI text.
 * Optional fields (`age`, `city`) remain hidden while empty.
 */
@Composable
internal fun MeetDeveloperCard(
    tokens: SparkTokens,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val isDark = tokens.isDark

    Column(modifier = modifier.fillMaxWidth()) {
        SettingsSectionCaption("MEET THE DEVELOPER", tokens)

        SettingsCard(
            tokens = tokens,
            modifier = Modifier.testTag("meet_developer_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isHighlighted) accent.softFill(isDark) else Color.Transparent)
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Stylised developer avatar emblem
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = if (accent == SparkAccentFallback.BLACK) {
                                        listOf(Color(0xFF1E293B), Color(0xFF0F172A))
                                    } else {
                                        listOf(
                                            accent.fillColor(isDark),
                                            accent.fillColor(isDark).copy(alpha = 0.72f)
                                        )
                                    }
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.08f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "DK",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = if (accent == SparkAccentFallback.BLACK) Color.White else accent.onFillColor(isDark)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = DeveloperProfile.name,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.5.sp,
                            color = primaryText,
                            modifier = Modifier.testTag("developer_name_text")
                        )
                        Text(
                            text = DeveloperProfile.role,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.5.sp,
                            color = secondaryText,
                            modifier = Modifier.testTag("developer_role_text")
                        )
                        Text(
                            text = DeveloperProfile.bio,
                            fontFamily = InterFont,
                            fontSize = 12.5.sp,
                            color = secondaryText,
                            modifier = Modifier.testTag("developer_bio_text")
                        )
                    }
                }

                // Render optional fields ONLY when non-blank
                val optionalParts = buildList {
                    if (DeveloperProfile.age.isNotBlank()) add("Age ${DeveloperProfile.age}")
                    if (DeveloperProfile.city.isNotBlank()) add(DeveloperProfile.city)
                    if (DeveloperProfile.funFact.isNotBlank()) add(DeveloperProfile.funFact)
                }
                if (optionalParts.isNotEmpty()) {
                    Text(
                        text = optionalParts.joinToString(" • "),
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = secondaryText
                    )
                }

                // Contact button (launches email intent; never displays email address)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isDark) Color.White.copy(alpha = 0.12f) else SettingsPalette.LightPageBg
                        )
                        .border(
                            width = 1.dp,
                            color = if (isDark) Color.White.copy(alpha = 0.16f) else SettingsPalette.LightBorder,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .glassPress(
                            pressedScale = 0.98f,
                            onClick = {
                                SparkHaptics.tick(context)
                                DeveloperProfile.launchContactEmail(context)
                            }
                        )
                        .testTag("developer_contact_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MailOutline,
                            contentDescription = null,
                            tint = primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Contact",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = primaryText
                        )
                    }
                }
            }
        }
    }
}

private typealias SparkAccentFallback = com.example.ui.theme.SparkAccent

@Composable
internal fun EditProfileNameSheet(
    visible: Boolean,
    currentName: String,
    isGuest: Boolean,
    hasCustomPhoto: Boolean,
    tokens: SparkTokens,
    onPickPhotoClick: () -> Unit,
    onRemoveCustomPhotoClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val coroutineScope = rememberCoroutineScope()
    var draftName by remember(visible, currentName) { mutableStateOf(currentName) }
    var isSaving by remember(visible) { mutableStateOf(false) }
    var errorMessage by remember(visible) { mutableStateOf<String?>(null) }

    GlassSheet(
        visible = visible,
        onDismiss = { if (!isSaving) onDismiss() },
        sheetId = "edit_profile_name_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "edit_profile_name_sheet"
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val secondaryColor = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
        val cardSurface = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg
        val borderStroke = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder

        Text(
            text = "Edit profile",
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = textColor
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isGuest) {
                "Customize how your name & photo appear on this device"
            } else {
                "Your display name syncs to your Spark profile"
            },
            fontFamily = InterFont,
            fontSize = 13.sp,
            color = secondaryColor
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardSurface)
                .border(1.dp, borderStroke, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            BasicTextField(
                value = draftName,
                onValueChange = {
                    draftName = it.take(40)
                    errorMessage = null
                },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = InterFont,
                    fontSize = 15.sp,
                    color = textColor
                ),
                cursorBrush = SolidColor(accent.linkColor(tokens.isDark)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_name_input")
            )
        }

        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMessage.orEmpty(),
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = SettingsPalette.DangerRed,
                modifier = Modifier.testTag("edit_profile_name_error")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardSurface)
                    .border(1.dp, borderStroke, RoundedCornerShape(14.dp))
                    .glassPress(enabled = !isSaving) {
                        SparkHaptics.tick(context)
                        onPickPhotoClick()
                    }
                    .testTag("edit_profile_change_photo_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Choose photo",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    color = textColor
                )
            }
            if (hasCustomPhoto) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardSurface)
                        .border(1.dp, borderStroke, RoundedCornerShape(14.dp))
                        .glassPress(enabled = !isSaving) {
                            SparkHaptics.tick(context)
                            onRemoveCustomPhotoClick()
                        }
                        .testTag("edit_profile_remove_photo_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Use Google photo",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = secondaryColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accent.fillColor(tokens.isDark))
                .glassPress(enabled = !isSaving) {
                    val clean = draftName.trim()
                    if (clean.isEmpty()) {
                        errorMessage = "Enter a display name."
                        return@glassPress
                    }
                    SparkHaptics.tick(context)
                    if (isGuest) {
                        UiPrefs.setDisplayNameOverride(context, clean)
                        onDismiss()
                    } else {
                        isSaving = true
                        errorMessage = null
                        coroutineScope.launch {
                            val result = UserRepository(context)
                                .updateDisplayName(clean)
                            isSaving = false
                            if (result.isSuccess) {
                                UiPrefs.setDisplayNameOverride(context, result.getOrDefault(clean))
                                onDismiss()
                            } else {
                                errorMessage = result.exceptionOrNull()?.localizedMessage
                                    ?: "Couldn't save profile name right now. Check connection and try again."
                            }
                        }
                    }
                }
                .testTag("edit_profile_name_save"),
            contentAlignment = Alignment.Center
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = accent.onFillColor(tokens.isDark)
                )
            } else {
                Text(
                    text = "Save",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = accent.onFillColor(tokens.isDark)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
internal fun AccountEmailDetailSheet(
    visible: Boolean,
    isGuest: Boolean,
    userEmail: String,
    tokens: SparkTokens,
    onSignInClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalSparkAccent.current
    GlassSheet(
        visible = visible,
        onDismiss = onDismiss,
        sheetId = "account_email_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "account_email_sheet"
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val secondaryColor = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Email,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = "Account email",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = textColor
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (isGuest) {
                "You are browsing as a guest. Sign in with Google to link your email and sync across devices."
            } else {
                userEmail.ifBlank { "Managed via Google Sign-In" }
            },
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            color = textColor,
            modifier = Modifier.testTag("email_sheet_value")
        )
        if (!isGuest) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Read-only • Managed by your signed-in Google account",
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = secondaryColor,
                modifier = Modifier.testTag("email_sheet_readonly_note")
            )
        }
        if (isGuest) {
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.fillColor(tokens.isDark))
                    .glassPress {
                        onDismiss()
                        onSignInClick()
                    }
                    .testTag("email_sheet_signin"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Sign in with Google",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = accent.onFillColor(tokens.isDark)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}
