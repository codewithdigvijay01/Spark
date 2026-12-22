package com.example.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SupervisorAccount
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.family.ChildDailyUsageSummary
import com.example.data.family.ContentSafetyLevel
import com.example.data.family.FamilyInviteItem
import com.example.data.family.FamilyInviteRelation
import com.example.data.family.FamilyLinkItem
import com.example.data.family.FamilyOverviewState
import com.example.data.family.InviteMethod
import com.example.data.family.ParentalAppGateState
import com.example.data.family.ParentalControlsManager
import com.example.data.family.ParentalRestrictionConfig
import com.example.ui.components.GlassSheet
import com.example.ui.screens.customize.DrawOnCheckmarkBadge
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.ui.screens.customize.rememberResolvedCustomizeMotionTier
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.SparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.UiPrefs
import com.example.util.UiPrefsState
import com.example.util.glassPress
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

private enum class ParentalSubPage {
    HOME,
    INVITE,
    CHILD_DASHBOARD
}

@Composable
internal fun ManagedByParentBanner(
    parentName: String,
    subtitle: String? = null,
    tokens: SparkTokens,
    accent: SparkAccent = LocalSparkAccent.current,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accentColor = accent.fillColor(tokens.isDark)
    val bg = if (tokens.isDark) Color(0xFF171A21) else Color.White
    val border = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E5EA)
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 3.dp,
                shape = RoundedCornerShape(22.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.05f)
            )
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(22.dp))
            .let { base -> if (onClick != null) base.glassPress(onClick = onClick) else base }
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("managed_by_parent_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.FamilyRestroom,
                contentDescription = "Managed by parent",
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Managed by $parentName",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = primaryText
                )
                StatusPillBadge(
                    label = "Active",
                    color = Color(0xFF16A34A),
                    isDark = tokens.isDark
                )
            }
            Text(
                text = subtitle ?: "Supervision settings apply in real time. Your chats remain private.",
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = secondaryText,
                lineHeight = 16.sp
            )
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Open supervision details",
                tint = secondaryText,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun StatusPillBadge(
    label: String,
    color: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = if (isDark) 0.20f else 0.12f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = color
        )
    }
}

@Composable
internal fun ParentalControlsRootScreen(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    isGuest: Boolean = false,
    onSignInClick: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = LocalSparkAccent.current
    val familyState by ParentalControlsManager.state.collectAsState()

    LaunchedEffect(Unit) {
        ParentalControlsManager.ensureSubscribedForCurrentUser(context)
    }

    var currentSubPage by rememberSaveable { mutableStateOf(ParentalSubPage.HOME) }
    var selectedChildUid by rememberSaveable { mutableStateOf<String?>(null) }
    var statusBannerText by remember { mutableStateOf<String?>(null) }
    var showEnterCodeSheet by remember { mutableStateOf(false) }
    var selectedOutgoingInvite by remember { mutableStateOf<FamilyInviteItem?>(null) }
    var linkToUnlinkConfirm by remember { mutableStateOf<FamilyLinkItem?>(null) }

    BackHandler(enabled = currentSubPage != ParentalSubPage.HOME) {
        currentSubPage = ParentalSubPage.HOME
    }

    val tier = rememberResolvedCustomizeMotionTier()

    AnimatedContent(
        targetState = currentSubPage,
        transitionSpec = {
            if (tier == ResolvedMotionTier.OFF) {
                fadeIn(tween(90)) togetherWith fadeOut(tween(90))
            } else {
                val enter = fadeIn(tween(210, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(240, easing = FastOutSlowInEasing)) { fullH -> fullH / 18 }
                val exit = fadeOut(tween(150)) +
                    slideOutVertically(tween(180)) { fullH -> -fullH / 28 }
                enter togetherWith exit
            }
        },
        label = "parental_controls_sub_nav"
    ) { page ->
        when (page) {
            ParentalSubPage.HOME -> {
                ParentalControlsHomeContent(
                    tokens = tokens,
                    uiPrefs = uiPrefs,
                    accent = accent,
                    familyState = familyState,
                    highlightedRowKey = highlightedRowKey,
                    isGuest = isGuest,
                    statusBannerText = statusBannerText,
                    onDismissBanner = { statusBannerText = null },
                    onSignInClick = onSignInClick,
                    onBack = onBack,
                    onOpenInviteScreen = {
                        statusBannerText = null
                        currentSubPage = ParentalSubPage.INVITE
                    },
                    onOpenEnterCodeSheet = {
                        statusBannerText = null
                        showEnterCodeSheet = true
                    },
                    onAcceptIncomingInvite = { invite ->
                        scope.launch {
                            val res = ParentalControlsManager.acceptInviteItem(context, invite)
                            statusBannerText = res.fold(
                                onSuccess = { "Family link with ${invite.fromName} is now active." },
                                onFailure = { it.localizedMessage ?: "Could not accept invitation." }
                            )
                        }
                    },
                    onDeclineIncomingInvite = { invite ->
                        scope.launch {
                            val res = ParentalControlsManager.declineInvite(context, invite)
                            statusBannerText = res.fold(
                                onSuccess = { "Invitation from ${invite.fromName} declined." },
                                onFailure = { it.localizedMessage ?: "Could not decline invitation." }
                            )
                        }
                    },
                    onOpenChildDashboard = { childLink ->
                        selectedChildUid = childLink.childUid
                        currentSubPage = ParentalSubPage.CHILD_DASHBOARD
                    },
                    onRequestUnlink = { link ->
                        linkToUnlinkConfirm = link
                    },
                    onSelectOutgoingInvite = { invite ->
                        selectedOutgoingInvite = invite
                    }
                )
            }

            ParentalSubPage.INVITE -> {
                InviteFamilyMemberSubScreen(
                    tokens = tokens,
                    accent = accent,
                    isAlreadySupervisedChild = familyState.isSupervisedChild,
                    onBack = { currentSubPage = ParentalSubPage.HOME },
                    onInviteCreated = { created ->
                        statusBannerText = "Invitation ${created.code} created and ready to share."
                    }
                )
            }

            ParentalSubPage.CHILD_DASHBOARD -> {
                val activeLink = familyState.linkedChildren.firstOrNull { it.childUid == selectedChildUid }
                if (activeLink == null) {
                    LaunchedEffect(Unit) {
                        currentSubPage = ParentalSubPage.HOME
                    }
                } else {
                    val rules = familyState.childRestrictionsByUid[activeLink.childUid]
                        ?: ParentalRestrictionConfig.defaultForChild(
                            childUid = activeLink.childUid,
                            parentUid = activeLink.parentUid,
                            parentName = activeLink.parentName
                        )
                    val usage = familyState.childUsageByUid[activeLink.childUid]
                        ?: ChildDailyUsageSummary(
                            childUid = activeLink.childUid,
                            parentUid = activeLink.parentUid
                        )
                    ParentChildDashboardSubScreen(
                        tokens = tokens,
                        accent = accent,
                        childLink = activeLink,
                        restrictions = rules,
                        usageSummary = usage,
                        onBack = { currentSubPage = ParentalSubPage.HOME },
                        onSaveRestrictions = { updated, onResult ->
                            scope.launch {
                                val res = ParentalControlsManager.updateChildRestrictions(context, updated)
                                onResult(res)
                            }
                        },
                        onRequestUnlink = {
                            linkToUnlinkConfirm = activeLink
                        }
                    )
                }
            }
        }
    }

    // Enter 8-character Invitation Code Sheet
    EnterInvitationCodeSheet(
        visible = showEnterCodeSheet,
        tokens = tokens,
        accent = accent,
        onDismiss = { showEnterCodeSheet = false },
        onCodeAccepted = { link ->
            showEnterCodeSheet = false
            val otherName = link.otherMemberName(familyState.currentUid.orEmpty())
            statusBannerText = "Connected with $otherName."
        }
    )

    // Outgoing Pending Invite Detail / Share / Cancel Sheet
    OutgoingInviteDetailSheet(
        invite = selectedOutgoingInvite,
        tokens = tokens,
        accent = accent,
        onDismiss = { selectedOutgoingInvite = null },
        onCancelInvite = { invite ->
            scope.launch {
                ParentalControlsManager.cancelOutgoingInvite(context, invite)
                selectedOutgoingInvite = null
                statusBannerText = "Pending invitation cancelled."
            }
        }
    )

    // Unlink Confirmation Sheet
    UnlinkFamilyConfirmationSheet(
        link = linkToUnlinkConfirm,
        viewerUid = familyState.currentUid.orEmpty(),
        tokens = tokens,
        onDismiss = { linkToUnlinkConfirm = null },
        onConfirmUnlink = { link ->
            scope.launch {
                val otherName = link.otherMemberName(familyState.currentUid.orEmpty())
                val res = ParentalControlsManager.unlinkFamilyMember(context, link)
                linkToUnlinkConfirm = null
                currentSubPage = ParentalSubPage.HOME
                statusBannerText = res.fold(
                    onSuccess = { "$otherName was unlinked from your family group." },
                    onFailure = { it.localizedMessage ?: "Could not unlink family member." }
                )
            }
        }
    )
}

// ============================================================================
// SCREEN A: PARENTAL CONTROLS HOME
// ============================================================================

@Composable
private fun ParentalControlsHomeContent(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    accent: SparkAccent,
    familyState: FamilyOverviewState,
    highlightedRowKey: String?,
    isGuest: Boolean,
    statusBannerText: String?,
    onDismissBanner: () -> Unit,
    onSignInClick: () -> Unit,
    onBack: () -> Unit,
    onOpenInviteScreen: () -> Unit,
    onOpenEnterCodeSheet: () -> Unit,
    onAcceptIncomingInvite: (FamilyInviteItem) -> Unit,
    onDeclineIncomingInvite: (FamilyInviteItem) -> Unit,
    onOpenChildDashboard: (FamilyLinkItem) -> Unit,
    onRequestUnlink: (FamilyLinkItem) -> Unit,
    onSelectOutgoingInvite: (FamilyInviteItem) -> Unit
) {
    val context = LocalContext.current
    val accentColor = accent.fillColor(tokens.isDark)
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    val hasAnyFamilyItems = familyState.isSupervisedChild ||
        familyState.linkedChildren.isNotEmpty() ||
        familyState.outgoingPendingInvites.isNotEmpty() ||
        familyState.incomingPendingInvites.isNotEmpty()

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_parental"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Parental Controls",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Link parent and child accounts to manage daily screen time, quiet hours, feature permissions, and content safety.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = secondaryText,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 24.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Status feedback banner
                AnimatedVisibility(
                    visible = !statusBannerText.isNullOrBlank(),
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 3 },
                    exit = fadeOut(tween(140))
                ) {
                    Surface(
                        color = accentColor.copy(alpha = if (tokens.isDark) 0.18f else 0.10f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPress(onClick = onDismissBanner)
                            .testTag("parental_status_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VerifiedUser,
                                contentDescription = "Status",
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = statusBannerText.orEmpty(),
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = primaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 1. Managed by [Parent Name] banner when user is a supervised child
                val managedBy = familyState.managedByParentName
                if (managedBy != null) {
                    val rules = familyState.activeChildRestrictions
                    val summaryParts = buildList {
                        if (rules?.dailyLimitEnabled == true) {
                            val rem = familyState.remainingDailyMinutesSelf ?: rules.dailyLimitMinutes
                            add("${rem}m left today (${rules.dailyLimitMinutes}m limit)")
                        }
                        if (rules?.quietHoursEnabled == true) {
                            add("Quiet hours ${rules.formattedQuietHoursRange()}")
                        }
                        if (rules != null) {
                            add("${rules.contentSafetyMode.title} safety")
                        }
                    }
                    ManagedByParentBanner(
                        parentName = managedBy,
                        subtitle = if (summaryParts.isNotEmpty()) {
                            summaryParts.joinToString(" • ")
                        } else {
                            "Supervision is active for your account. Your chats remain private."
                        },
                        tokens = tokens,
                        accent = accent
                    )
                }

                // 2. Guest sign-in gate
                if (isGuest) {
                    SettingsCard(tokens) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Sign in to link family accounts",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = primaryText
                            )
                            Text(
                                text = "Family invitations and real-time parent supervision require a verified Google account.",
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                color = secondaryText,
                                lineHeight = 18.sp
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(accentColor)
                                    .glassPress(onClick = onSignInClick)
                                    .testTag("parental_guest_signin_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Sign in with Google",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = accent.onFillColor(tokens.isDark)
                                )
                            }
                        }
                    }
                } else {
                    // 3. Incoming Pending Invitations
                    if (familyState.incomingPendingInvites.isNotEmpty()) {
                        Column {
                            SettingsSectionCaption("PENDING INVITATIONS FOR YOU", tokens)
                            SettingsCard(tokens) {
                                familyState.incomingPendingInvites.forEachIndexed { index, invite ->
                                    if (index > 0) SettingsHairlineDivider(tokens)
                                    IncomingInviteCardRow(
                                        invite = invite,
                                        tokens = tokens,
                                        accent = accent,
                                        onAccept = { onAcceptIncomingInvite(invite) },
                                        onDecline = { onDeclineIncomingInvite(invite) }
                                    )
                                }
                            }
                        }
                    }

                    // 4. Main Action Card: Add family member + Enter invitation code
                    Column {
                        SettingsSectionCaption("FAMILY CONNECTION", tokens)
                        SettingsCard(tokens) {
                            SettingsNavRow(
                                icon = Icons.Outlined.PersonAddAlt1,
                                title = "Add family member",
                                subtitle = "Connect with a parent, guardian, or child",
                                rowKey = "parental_add_member",
                                highlightedRowKey = highlightedRowKey,
                                testTag = "parental_add_family_member_button",
                                tokens = tokens,
                                onClick = onOpenInviteScreen
                            )
                            SettingsHairlineDivider(tokens)
                            SettingsNavRow(
                                icon = Icons.Outlined.Key,
                                title = "Enter invitation code",
                                subtitle = "Accept an 8-character code shared via WhatsApp, SMS, or email",
                                testTag = "parental_enter_code_button",
                                tokens = tokens,
                                onClick = onOpenEnterCodeSheet
                            )
                        }
                    }

                    // 5. Linked Family Members / Empty State
                    Column {
                        SettingsSectionCaption("LINKED FAMILY MEMBERS", tokens)
                        if (!hasAnyFamilyItems) {
                            ParentalEmptyFamilyCard(
                                tokens = tokens,
                                accent = accent,
                                onAddMemberClick = onOpenInviteScreen
                            )
                        } else {
                            SettingsCard(tokens) {
                                var renderedRows = 0

                                // Active parent link (when current user is the child)
                                familyState.activeParentLink?.let { parentLink ->
                                    if (renderedRows > 0) SettingsHairlineDivider(tokens)
                                    renderedRows++
                                    LinkedFamilyMemberRow(
                                        displayName = parentLink.parentName,
                                        email = parentLink.parentEmail,
                                        relationshipLabel = "Parent / Guardian",
                                        statusLabel = "Active",
                                        statusColor = Color(0xFF16A34A),
                                        tokens = tokens,
                                        accentColor = accentColor,
                                        testTag = "family_member_row_parent_${parentLink.parentUid}",
                                        onClick = { onRequestUnlink(parentLink) }
                                    )
                                }

                                // Active linked children (when current user is the parent)
                                familyState.linkedChildren.forEach { childLink ->
                                    if (renderedRows > 0) SettingsHairlineDivider(tokens)
                                    renderedRows++
                                    val childUsage = familyState.childUsageByUid[childLink.childUid]
                                    val usageSnippet = if (childUsage != null && childUsage.usedMinutesToday > 0) {
                                        "Child • ${childUsage.usedMinutesToday}m today"
                                    } else {
                                        "Child • Tap to manage supervision"
                                    }
                                    LinkedFamilyMemberRow(
                                        displayName = childLink.childName,
                                        email = childLink.childEmail,
                                        relationshipLabel = usageSnippet,
                                        statusLabel = "Active",
                                        statusColor = Color(0xFF16A34A),
                                        tokens = tokens,
                                        accentColor = accentColor,
                                        testTag = "family_member_row_child_${childLink.childUid}",
                                        onClick = { onOpenChildDashboard(childLink) }
                                    )
                                }

                                // Outgoing pending invitations
                                familyState.outgoingPendingInvites.forEach { invite ->
                                    if (renderedRows > 0) SettingsHairlineDivider(tokens)
                                    renderedRows++
                                    val targetLabel = if (invite.inviteMethod == InviteMethod.EMAIL) {
                                        invite.toEmail
                                    } else {
                                        "Phone invite • Code ${invite.code}"
                                    }
                                    val roleName = if (invite.relation == FamilyInviteRelation.MY_PARENT_OR_GUARDIAN) {
                                        "Parent / Guardian"
                                    } else {
                                        "Child"
                                    }
                                    LinkedFamilyMemberRow(
                                        displayName = targetLabel.ifBlank { "Code ${invite.code}" },
                                        email = "Code: ${invite.code}",
                                        relationshipLabel = "$roleName • Tap to share or cancel",
                                        statusLabel = "Pending",
                                        statusColor = Color(0xFFD97706),
                                        tokens = tokens,
                                        accentColor = accentColor,
                                        testTag = "family_invite_row_${invite.inviteId}",
                                        onClick = { onSelectOutgoingInvite(invite) }
                                    )
                                }
                            }
                        }
                    }

                    // 6. If current user is a supervised child, show read-only summary of parent's rules
                    if (familyState.isSupervisedChild && familyState.activeChildRestrictions != null) {
                        SupervisedChildReadOnlyRulesCard(
                            rules = familyState.activeChildRestrictions,
                            usedMinutesToday = familyState.usedMinutesTodaySelf,
                            tokens = tokens,
                            onUnlinkClick = {
                                familyState.activeParentLink?.let { onRequestUnlink(it) }
                            }
                        )
                    }
                }

                // 7. Self-managed guardrails (preserves existing preference keys & testTags)
                val lockedByParent = familyState.isSupervisedChild
                val enforcedStrict = familyState.activeChildRestrictions?.contentSafetyMode == ContentSafetyLevel.STRICT
                Column {
                    SettingsSectionCaption("ACCOUNT SAFETY GUARDRAILS", tokens)
                    SettingsCard(tokens) {
                        SettingsToggleRow(
                            icon = Icons.Outlined.SupervisorAccount,
                            title = "Enable parental controls",
                            subtitle = if (lockedByParent) {
                                "Managed by ${familyState.managedByParentName}"
                            } else {
                                "Apply age-appropriate response guidance & safety limits"
                            },
                            checked = if (lockedByParent) true else uiPrefs.parentalControlsEnabled,
                            enabled = !lockedByParent,
                            onCheckedChange = { UiPrefs.setParentalControlsEnabled(context, it) },
                            tokens = tokens,
                            rowKey = "parental_master",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "parental_master_row",
                            switchTestTag = "parental_master_switch"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Shield,
                            title = "Safe content filter",
                            subtitle = if (lockedByParent) {
                                "Managed by ${familyState.managedByParentName} (${familyState.activeChildRestrictions?.contentSafetyMode?.title ?: "Strict"})"
                            } else {
                                "Keep image, web search & study answers teen-safe"
                            },
                            checked = if (lockedByParent) enforcedStrict else uiPrefs.parentalSafeMode,
                            enabled = !lockedByParent && uiPrefs.parentalControlsEnabled,
                            onCheckedChange = { UiPrefs.setParentalSafeMode(context, it) },
                            tokens = tokens,
                            rowTestTag = "parental_safe_mode_row",
                            switchTestTag = "parental_safe_mode_switch"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

@Composable
private fun ParentalEmptyFamilyCard(
    tokens: SparkTokens,
    accent: SparkAccent,
    onAddMemberClick: () -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.fillColor(tokens.isDark)

    SettingsCard(tokens) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 26.dp)
                .testTag("parental_empty_state"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (tokens.isDark) Color.White.copy(alpha = 0.07f) else Color(0xFFF2F2F7)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FamilyRestroom,
                    contentDescription = "No family members linked",
                    tint = primaryText,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "No family members linked yet",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = primaryText
            )
            Text(
                text = "Invite a parent, guardian, or child to manage supervision settings across devices.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = secondaryText,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(accentColor)
                    .glassPress(onClick = onAddMemberClick)
                    .padding(horizontal = 20.dp)
                    .testTag("parental_empty_add_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Add family member",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = accent.onFillColor(tokens.isDark)
                )
            }
        }
    }
}

@Composable
private fun LinkedFamilyMemberRow(
    displayName: String,
    email: String,
    relationshipLabel: String,
    statusLabel: String,
    statusColor: Color,
    tokens: SparkTokens,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val initials = remember(displayName) {
        displayName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "F" }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPress(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = accentColor
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = relationshipLabel,
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (email.isNotBlank()) {
                Text(
                    text = email,
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    color = secondaryText.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        StatusPillBadge(
            label = statusLabel,
            color = statusColor,
            isDark = tokens.isDark
        )
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = "Details",
            tint = secondaryText,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun IncomingInviteCardRow(
    invite: FamilyInviteItem,
    tokens: SparkTokens,
    accent: SparkAccent,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.fillColor(tokens.isDark)

    val description = if (invite.relation == FamilyInviteRelation.MY_PARENT_OR_GUARDIAN) {
        "${invite.fromName} invited you to supervise their Spark account as their Parent / Guardian."
    } else {
        "${invite.fromName} invited you to link your Spark account as their supervised child."
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("incoming_invite_${invite.inviteId}"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FamilyRestroom,
                    contentDescription = "Family Invitation",
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = invite.fromName,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = primaryText
                )
                if (invite.fromEmail.isNotBlank()) {
                    Text(
                        text = invite.fromEmail,
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = secondaryText
                    )
                }
            }
            StatusPillBadge(
                label = "Pending",
                color = Color(0xFFD97706),
                isDark = tokens.isDark
            )
        }

        Text(
            text = description,
            fontFamily = InterFont,
            fontSize = 13.sp,
            color = secondaryText,
            lineHeight = 18.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F2F7))
                    .glassPress(onClick = onDecline)
                    .testTag("incoming_invite_decline_${invite.inviteId}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Decline",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = primaryText
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(accentColor)
                    .glassPress(onClick = onAccept)
                    .testTag("incoming_invite_accept_${invite.inviteId}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Accept",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = accent.onFillColor(tokens.isDark)
                )
            }
        }
    }
}

@Composable
private fun SupervisedChildReadOnlyRulesCard(
    rules: ParentalRestrictionConfig,
    usedMinutesToday: Int,
    tokens: SparkTokens,
    onUnlinkClick: () -> Unit
) {
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val remaining = (rules.dailyLimitMinutes - usedMinutesToday).coerceAtLeast(0)

    Column {
        SettingsSectionCaption("ACTIVE SUPERVISION SETTINGS", tokens)
        SettingsCard(tokens) {
            SettingsNavRow(
                icon = Icons.Outlined.AccessTime,
                title = "Daily time limit",
                valueText = if (rules.dailyLimitEnabled) "${rules.dailyLimitMinutes}m (${remaining}m left)" else "Off",
                showChevron = false,
                tokens = tokens
            )
            SettingsHairlineDivider(tokens)
            SettingsNavRow(
                icon = Icons.Outlined.Bedtime,
                title = "Quiet hours",
                valueText = if (rules.quietHoursEnabled) rules.formattedQuietHoursRange() else "Off",
                showChevron = false,
                tokens = tokens
            )
            SettingsHairlineDivider(tokens)
            SettingsNavRow(
                icon = Icons.Outlined.Shield,
                title = "Content safety",
                valueText = rules.contentSafetyMode.title,
                showChevron = false,
                tokens = tokens
            )
            SettingsHairlineDivider(tokens)
            val disabledFeatures = buildList {
                if (!rules.imageGenAllowed) add("Image Generation")
                if (!rules.webSearchAllowed) add("Web Search")
                if (!rules.pluginsAllowed) add("Plugins")
                if (!rules.phoneControlAllowed) add("Phone Control")
                if (!rules.voiceAllowed) add("Voice")
            }
            SettingsNavRow(
                icon = Icons.Outlined.Lock,
                title = "Restricted features",
                valueText = if (disabledFeatures.isEmpty()) "None" else "${disabledFeatures.size} disabled",
                subtitle = if (disabledFeatures.isEmpty()) {
                    "All Spark features are currently enabled"
                } else {
                    "Disabled by parent: ${disabledFeatures.joinToString(", ")}"
                },
                showChevron = false,
                tokens = tokens
            )
            SettingsHairlineDivider(tokens)
            SettingsNavRow(
                icon = Icons.Outlined.LinkOff,
                title = "Unlink from ${rules.parentName}",
                subtitle = "Stop family supervision on this account",
                showChevron = true,
                testTag = "child_unlink_parent_row",
                tokens = tokens,
                onClick = onUnlinkClick
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Only ${rules.parentName} can modify these supervision settings. Your chat messages and conversations are never shared.",
            fontFamily = InterFont,
            fontSize = 12.sp,
            color = secondaryText,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

// ============================================================================
// SCREEN B: INVITE FAMILY MEMBER
// ============================================================================

@Composable
private fun InviteFamilyMemberSubScreen(
    tokens: SparkTokens,
    accent: SparkAccent,
    isAlreadySupervisedChild: Boolean,
    onBack: () -> Unit,
    onInviteCreated: (FamilyInviteItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.fillColor(tokens.isDark)

    var selectedMethod by rememberSaveable { mutableStateOf(InviteMethod.EMAIL) }
    var selectedRelation by rememberSaveable {
        mutableStateOf(
            if (isAlreadySupervisedChild) FamilyInviteRelation.MY_CHILD else FamilyInviteRelation.MY_PARENT_OR_GUARDIAN
        )
    }
    var rawInput by rememberSaveable { mutableStateOf("") }
    var inlineError by remember { mutableStateOf<String?>(null) }
    var isSending by remember { mutableStateOf(false) }
    var createdInvite by remember { mutableStateOf<FamilyInviteItem?>(null) }
    var copiedFeedback by remember { mutableStateOf(false) }
    var checkTriggerKey by remember { mutableLongStateOf(0L) }

    val isInputValid = remember(selectedMethod, rawInput) {
        when (selectedMethod) {
            InviteMethod.EMAIL -> ParentalControlsManager.isValidEmail(rawInput)
            InviteMethod.PHONE -> ParentalControlsManager.isValidPhone(rawInput)
        }
    }

    val canSend = isInputValid && !isSending && createdInvite == null

    fun triggerSend() {
        if (!canSend) {
            inlineError = when (selectedMethod) {
                InviteMethod.EMAIL -> "Enter a valid email address (for example, name@gmail.com)."
                InviteMethod.PHONE -> "Enter a valid phone number (7–15 digits)."
            }
            return
        }
        inlineError = null
        isSending = true
        scope.launch {
            val res = ParentalControlsManager.sendInvite(
                context = context,
                method = selectedMethod,
                rawInput = rawInput,
                relation = selectedRelation
            )
            isSending = false
            res.fold(
                onSuccess = { item ->
                    createdInvite = item
                    checkTriggerKey = System.currentTimeMillis()
                    onInviteCreated(item)
                },
                onFailure = { err ->
                    inlineError = err.localizedMessage ?: "Could not create family invitation."
                }
            )
        }
    }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_invite_family"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Header with Back button, centered title, and top-right "Send" action
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(44.dp)
                        .shadow(
                            elevation = if (tokens.isDark) 0.dp else 4.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = 0.05f),
                            spotColor = Color.Black.copy(alpha = 0.07f)
                        )
                        .clip(CircleShape)
                        .background(if (tokens.isDark) Color(0xFF171A21) else Color.White)
                        .border(
                            1.dp,
                            if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E5EA),
                            CircleShape
                        )
                        .glassPress(onClick = onBack)
                        .testTag("invite_family_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Text(
                    text = "Invite family member",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = primaryText,
                    modifier = Modifier.align(Alignment.Center)
                )

                val sendTextColor by animateColorAsState(
                    targetValue = if (canSend) accentColor else secondaryText.copy(alpha = 0.45f),
                    animationSpec = tween(180),
                    label = "top_send_color"
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(18.dp))
                        .glassPress(enabled = canSend, onClick = ::triggerSend)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("invite_family_top_send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (createdInvite != null) "Sent" else "Send",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = sendTextColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 1. Invite Method (Email / Phone)
                Column {
                    SettingsSectionCaption("INVITE METHOD", tokens)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SpringMethodRadioCard(
                            icon = Icons.Outlined.MailOutline,
                            label = "Email",
                            selected = selectedMethod == InviteMethod.EMAIL,
                            tokens = tokens,
                            accentColor = accentColor,
                            testTag = "invite_method_email",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (createdInvite == null) {
                                    selectedMethod = InviteMethod.EMAIL
                                    inlineError = null
                                }
                            }
                        )
                        SpringMethodRadioCard(
                            icon = Icons.Outlined.PhoneAndroid,
                            label = "Phone",
                            selected = selectedMethod == InviteMethod.PHONE,
                            tokens = tokens,
                            accentColor = accentColor,
                            testTag = "invite_method_phone",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (createdInvite == null) {
                                    selectedMethod = InviteMethod.PHONE
                                    inlineError = null
                                }
                            }
                        )
                    }
                }

                // 2. Input Field Card
                SettingsCard(tokens) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (selectedMethod == InviteMethod.EMAIL) "Email address" else "Phone number",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = primaryText
                        )
                        OutlinedTextField(
                            value = rawInput,
                            onValueChange = {
                                if (createdInvite == null) {
                                    rawInput = it
                                    inlineError = null
                                }
                            },
                            enabled = createdInvite == null && !isSending,
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = if (selectedMethod == InviteMethod.EMAIL) {
                                        "family.member@gmail.com"
                                    } else {
                                        "+1 415 555 0192"
                                    },
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    color = secondaryText.copy(alpha = 0.6f)
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (selectedMethod == InviteMethod.EMAIL) {
                                    KeyboardType.Email
                                } else {
                                    KeyboardType.Phone
                                },
                                imeAction = ImeAction.Done
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE5E5EA),
                                focusedTextColor = primaryText,
                                unfocusedTextColor = primaryText,
                                cursorColor = accentColor
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("invite_recipient_input")
                        )
                        Text(
                            text = if (selectedMethod == InviteMethod.EMAIL) {
                                "If they sign in with this Google email, your invitation will appear automatically in their Parental Controls."
                            } else {
                                "Phone numbers are hashed on-device with SHA-256 and never stored in plain text. Share the 8-character code after sending."
                            },
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            color = secondaryText,
                            lineHeight = 16.sp
                        )
                        if (!inlineError.isNullOrBlank()) {
                            Text(
                                text = inlineError.orEmpty(),
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = Color(0xFFDC2626),
                                modifier = Modifier.testTag("invite_inline_error")
                            )
                        }
                    }
                }

                // 3. Relationship Selector ("My parent or guardian" / "My child")
                Column {
                    SettingsSectionCaption("RELATIONSHIP", tokens)
                    SettingsCard(tokens) {
                        FamilyInviteRelation.entries.forEachIndexed { index, relation ->
                            if (index > 0) SettingsHairlineDivider(tokens)
                            SpringRelationOptionRow(
                                relation = relation,
                                selected = selectedRelation == relation,
                                enabled = createdInvite == null && !isSending,
                                tokens = tokens,
                                accentColor = accentColor,
                                testTag = if (relation == FamilyInviteRelation.MY_PARENT_OR_GUARDIAN) {
                                    "invite_relation_parent"
                                } else {
                                    "invite_relation_child"
                                },
                                onClick = { selectedRelation = relation }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = selectedRelation.permissionSummary,
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = secondaryText,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }

                // 4. Primary Send Button (morphs into a draw-on checkmark on Firestore success)
                val sendButtonBg by animateColorAsState(
                    targetValue = when {
                        createdInvite != null -> Color(0xFF16A34A)
                        canSend -> accentColor
                        else -> if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E5EA)
                    },
                    animationSpec = tween(220),
                    label = "send_btn_bg"
                )
                val sendButtonContentColor = when {
                    createdInvite != null -> Color.White
                    canSend -> accent.onFillColor(tokens.isDark)
                    else -> secondaryText
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(27.dp))
                        .background(sendButtonBg)
                        .glassPress(enabled = canSend, onClick = ::triggerSend)
                        .testTag("invite_family_send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = Triple(isSending, createdInvite != null, canSend),
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)))
                                .togetherWith(fadeOut(tween(120)))
                        },
                        label = "send_button_morph"
                    ) { (loading, succeeded, _) ->
                        when {
                            loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = sendButtonContentColor,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Creating invitation…",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = sendButtonContentColor
                                    )
                                }
                            }
                            succeeded -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.testTag("invite_send_success_state")
                                ) {
                                    DrawOnCheckmarkBadge(
                                        triggerKey = checkTriggerKey,
                                        tint = Color.White,
                                        size = 22.dp
                                    )
                                    Text(
                                        text = "Invitation created",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = Color.White
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = "Send invitation",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = sendButtonContentColor
                                )
                            }
                        }
                    }
                }

                // 5. Post-Send Share & Code Card
                AnimatedVisibility(
                    visible = createdInvite != null,
                    enter = fadeIn(tween(220)) + slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 4 },
                    exit = fadeOut(tween(150))
                ) {
                    createdInvite?.let { invite ->
                        SettingsCard(tokens) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 20.dp)
                                    .testTag("invite_success_card"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text(
                                    text = "INVITATION CODE",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    color = secondaryText,
                                    letterSpacing = 1.sp
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF5F5F7))
                                        .border(
                                            1.dp,
                                            if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA),
                                            RoundedCornerShape(16.dp)
                                        )
                                        .padding(horizontal = 24.dp, vertical = 12.dp)
                                        .testTag("invite_generated_code_text")
                                ) {
                                    Text(
                                        text = invite.code,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 22.sp,
                                        letterSpacing = 2.sp,
                                        color = primaryText
                                    )
                                }
                                Text(
                                    text = "Share this 8-character code with your family member via WhatsApp, SMS, or email. Expires in 7 days.",
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
                                    color = secondaryText,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 18.sp
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(23.dp))
                                            .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F2F7))
                                            .glassPress {
                                                copyToClipboard(context, "Spark Family Code", invite.code)
                                                copiedFeedback = true
                                            }
                                            .testTag("invite_copy_code_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (copiedFeedback) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                                contentDescription = "Copy code",
                                                tint = primaryText,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Text(
                                                text = if (copiedFeedback) "Copied" else "Copy code",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = primaryText
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(23.dp))
                                            .background(accentColor)
                                            .glassPress {
                                                shareFamilyInvite(context, invite)
                                            }
                                            .testTag("invite_share_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Share,
                                                contentDescription = "Share invite",
                                                tint = accent.onFillColor(tokens.isDark),
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Text(
                                                text = "Share invite",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = accent.onFillColor(tokens.isDark)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

@Composable
private fun SpringMethodRadioCard(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    tokens: SparkTokens,
    accentColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.985f,
        animationSpec = if (tier == ResolvedMotionTier.OFF) {
            tween(90)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "method_radio_scale_$label"
    )
    val bg = if (tokens.isDark) Color(0xFF171A21) else Color.White
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor else if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E5EA),
        animationSpec = tween(180),
        label = "method_radio_border_$label"
    )
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle

    Row(
        modifier = modifier
            .scale(scale)
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 3.dp,
                shape = RoundedCornerShape(22.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.05f)
            )
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(22.dp))
            .glassPress(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) accentColor else primaryText,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 15.sp,
            color = primaryText,
            modifier = Modifier.weight(1f)
        )
        SpringRadioIndicator(
            selected = selected,
            accentColor = accentColor,
            isDark = tokens.isDark
        )
    }
}

@Composable
private fun SpringRelationOptionRow(
    relation: FamilyInviteRelation,
    selected: Boolean,
    enabled: Boolean,
    tokens: SparkTokens,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPress(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = relation.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = primaryText
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = relation.subtitle,
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = secondaryText,
                lineHeight = 16.sp
            )
        }
        SpringRadioIndicator(
            selected = selected,
            accentColor = accentColor,
            isDark = tokens.isDark
        )
    }
}

@Composable
private fun SpringRadioIndicator(
    selected: Boolean,
    accentColor: Color,
    isDark: Boolean
) {
    val tier = rememberResolvedCustomizeMotionTier()
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (tier == ResolvedMotionTier.OFF) {
            tween(80)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "spring_radio_dot"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor else if (isDark) Color.White.copy(alpha = 0.28f) else Color(0xFFC7C7CC),
        animationSpec = tween(160),
        label = "spring_radio_border"
    )

    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .border(2.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (dotScale > 0.01f) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .scale(dotScale)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }
    }
}

// ============================================================================
// SCREEN C: PARENT DASHBOARD FOR LINKED CHILD
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParentChildDashboardSubScreen(
    tokens: SparkTokens,
    accent: SparkAccent,
    childLink: FamilyLinkItem,
    restrictions: ParentalRestrictionConfig,
    usageSummary: ChildDailyUsageSummary,
    onBack: () -> Unit,
    onSaveRestrictions: (ParentalRestrictionConfig, (Result<ParentalRestrictionConfig>) -> Unit) -> Unit,
    onRequestUnlink: () -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.fillColor(tokens.isDark)

    var draft by remember(restrictions) { mutableStateOf(restrictions) }
    var saveFeedback by remember { mutableStateOf<String?>(null) }

    fun pushUpdate(mutator: (ParentalRestrictionConfig) -> ParentalRestrictionConfig) {
        val next = mutator(draft)
        draft = next
        onSaveRestrictions(next) { res ->
            saveFeedback = res.fold(
                onSuccess = { "Synced with ${childLink.childName}'s account" },
                onFailure = { it.localizedMessage ?: "Failed to sync setting" }
            )
        }
    }

    val lastSyncFormatted = remember(draft.updatedAt) {
        SimpleDateFormat("h:mm a", Locale.US).format(Date(draft.updatedAt))
    }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_parent_dashboard"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = childLink.childName,
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Child Header Summary Card
                SettingsCard(tokens) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = childLink.childName.take(1).uppercase(),
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = accentColor
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = childLink.childName,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                    color = primaryText
                                )
                                StatusPillBadge(
                                    label = "Active",
                                    color = Color(0xFF16A34A),
                                    isDark = tokens.isDark
                                )
                            }
                            if (childLink.childEmail.isNotBlank()) {
                                Text(
                                    text = childLink.childEmail,
                                    fontFamily = InterFont,
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                            }
                            Text(
                                text = saveFeedback ?: "Last synced at $lastSyncFormatted",
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                color = accentColor
                            )
                        }
                    }
                }

                // Daily & Weekly Usage Summary Card (privacy-preserving: total minutes only)
                Column {
                    SettingsSectionCaption("DAILY USAGE SUMMARY", tokens)
                    SettingsCard(tokens) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val usedToday = usageSummary.usedMinutesToday
                            val limitText = if (draft.dailyLimitEnabled) {
                                "of ${draft.dailyLimitMinutes}m daily limit"
                            } else {
                                "used today • No daily limit set"
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Column {
                                    Text(
                                        text = "${usedToday}m",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 26.sp,
                                        color = primaryText
                                    )
                                    Text(
                                        text = limitText,
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        color = secondaryText
                                    )
                                }
                                if (draft.dailyLimitEnabled) {
                                    val rem = (draft.dailyLimitMinutes - usedToday).coerceAtLeast(0)
                                    StatusPillBadge(
                                        label = "${rem}m remaining",
                                        color = if (rem == 0) Color(0xFFDC2626) else accentColor,
                                        isDark = tokens.isDark
                                    )
                                }
                            }

                            // 7-day usage bars
                            WeeklyUsageMiniChart(
                                weeklyMap = usageSummary.weeklyMinutesMap,
                                todayMinutes = usedToday,
                                dailyLimitMinutes = if (draft.dailyLimitEnabled) draft.dailyLimitMinutes else 120,
                                accentColor = accentColor,
                                tokens = tokens
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = "Private chats",
                                    tint = secondaryText,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Only total usage minutes are shown. Chat contents and private conversations are never visible.",
                                    fontFamily = InterFont,
                                    fontSize = 11.sp,
                                    color = secondaryText,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }

                // A. Daily Time Limit & B. Quiet Hours
                Column {
                    SettingsSectionCaption("SCREEN TIME & SCHEDULE", tokens)
                    SettingsCard(tokens) {
                        SettingsToggleRow(
                            icon = Icons.Outlined.AccessTime,
                            title = "Daily time limit",
                            subtitle = if (draft.dailyLimitEnabled) {
                                "${draft.dailyLimitMinutes} minutes per day"
                            } else {
                                "Set a daily usage cap for Spark"
                            },
                            checked = draft.dailyLimitEnabled,
                            onCheckedChange = { enabled ->
                                pushUpdate { it.copy(dailyLimitEnabled = enabled) }
                            },
                            tokens = tokens,
                            rowTestTag = "parent_dashboard_daily_limit_row",
                            switchTestTag = "parent_dashboard_daily_limit_switch"
                        )

                        AnimatedVisibility(visible = draft.dailyLimitEnabled) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val presets = listOf(30, 60, 90, 120, 180, 240)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    presets.forEach { mins ->
                                        val selected = draft.dailyLimitMinutes == mins
                                        SelectableChipPill(
                                            label = if (mins < 60) "${mins}m" else "${mins / 60}h" + if (mins % 60 != 0) " ${mins % 60}m" else "",
                                            selected = selected,
                                            accentColor = accentColor,
                                            tokens = tokens,
                                            testTag = "daily_limit_chip_$mins",
                                            onClick = {
                                                pushUpdate { it.copy(dailyLimitMinutes = mins) }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        SettingsHairlineDivider(tokens)

                        SettingsToggleRow(
                            icon = Icons.Outlined.Bedtime,
                            title = "Quiet hours",
                            subtitle = if (draft.quietHoursEnabled) {
                                "${draft.formattedQuietHoursRange()} (${draft.timezoneId})"
                            } else {
                                "Pause Spark during bedtime or study hours"
                            },
                            checked = draft.quietHoursEnabled,
                            onCheckedChange = { enabled ->
                                pushUpdate { it.copy(quietHoursEnabled = enabled) }
                            },
                            tokens = tokens,
                            rowTestTag = "parent_dashboard_quiet_hours_row",
                            switchTestTag = "parent_dashboard_quiet_hours_switch"
                        )

                        AnimatedVisibility(visible = draft.quietHoursEnabled) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Start time",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                                val startPresets = listOf(20 * 60, 21 * 60, 21 * 60 + 30, 22 * 60, 22 * 60 + 30, 23 * 60)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    startPresets.forEach { minute ->
                                        SelectableChipPill(
                                            label = ParentalRestrictionConfig.formatMinuteOfDay(minute),
                                            selected = draft.quietStartMinuteOfDay == minute,
                                            accentColor = accentColor,
                                            tokens = tokens,
                                            onClick = {
                                                pushUpdate { it.copy(quietStartMinuteOfDay = minute) }
                                            }
                                        )
                                    }
                                }

                                Text(
                                    text = "End time",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                                val endPresets = listOf(6 * 60, 6 * 60 + 30, 7 * 60, 7 * 60 + 30, 8 * 60, 9 * 60)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    endPresets.forEach { minute ->
                                        SelectableChipPill(
                                            label = ParentalRestrictionConfig.formatMinuteOfDay(minute),
                                            selected = draft.quietEndMinuteOfDay == minute,
                                            accentColor = accentColor,
                                            tokens = tokens,
                                            onClick = {
                                                pushUpdate { it.copy(quietEndMinuteOfDay = minute) }
                                            }
                                        )
                                    }
                                }

                                Text(
                                    text = "Active days",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    DayOfWeek.entries.forEach { dow ->
                                        val enabledDay = ParentalRestrictionConfig.isDayEnabledInMask(draft.quietDaysMask, dow)
                                        val shortDay = dow.getDisplayName(TextStyle.NARROW, Locale.US)
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (enabledDay) accentColor
                                                    else if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                                                    else Color(0xFFF2F2F7)
                                                )
                                                .glassPress {
                                                    val nextMask = ParentalRestrictionConfig.toggleDayInMask(draft.quietDaysMask, dow)
                                                    pushUpdate { it.copy(quietDaysMask = nextMask) }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = shortDay,
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = if (enabledDay) accent.onFillColor(tokens.isDark) else primaryText
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // C–G. Feature Permissions
                Column {
                    SettingsSectionCaption("FEATURE PERMISSIONS", tokens)
                    SettingsCard(tokens) {
                        SettingsToggleRow(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "Image Generation",
                            subtitle = "Allow creating AI images in chat and Image Studio",
                            checked = draft.imageGenAllowed,
                            onCheckedChange = { allowed ->
                                pushUpdate { it.copy(imageGenAllowed = allowed) }
                            },
                            tokens = tokens,
                            rowTestTag = "parent_dashboard_image_gen_row",
                            switchTestTag = "parent_dashboard_image_gen_switch"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Public,
                            title = "Web Search",
                            subtitle = "Allow live web search and grounded citations",
                            checked = draft.webSearchAllowed,
                            onCheckedChange = { allowed ->
                                pushUpdate { it.copy(webSearchAllowed = allowed) }
                            },
                            tokens = tokens,
                            rowTestTag = "parent_dashboard_web_search_row",
                            switchTestTag = "parent_dashboard_web_search_switch"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Extension,
                            title = "Plugins",
                            subtitle = "Allow installing and running external plugins & workspace tools",
                            checked = draft.pluginsAllowed,
                            onCheckedChange = { allowed ->
                                pushUpdate { it.copy(pluginsAllowed = allowed) }
                            },
                            tokens = tokens,
                            rowTestTag = "parent_dashboard_plugins_row",
                            switchTestTag = "parent_dashboard_plugins_switch"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Smartphone,
                            title = "Phone Control",
                            subtitle = "Allow Spark to set alarms, toggles, or open device apps",
                            checked = draft.phoneControlAllowed,
                            onCheckedChange = { allowed ->
                                pushUpdate { it.copy(phoneControlAllowed = allowed) }
                            },
                            tokens = tokens,
                            rowTestTag = "parent_dashboard_phone_control_row",
                            switchTestTag = "parent_dashboard_phone_control_switch"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.GraphicEq,
                            title = "Voice",
                            subtitle = "Allow live voice mode and microphone conversations",
                            checked = draft.voiceAllowed,
                            onCheckedChange = { allowed ->
                                pushUpdate { it.copy(voiceAllowed = allowed) }
                            },
                            tokens = tokens,
                            rowTestTag = "parent_dashboard_voice_row",
                            switchTestTag = "parent_dashboard_voice_switch"
                        )
                    }
                }

                // H. Content Safety Mode (Standard vs Strict)
                Column {
                    SettingsSectionCaption("CONTENT SAFETY", tokens)
                    SettingsCard(tokens) {
                        ContentSafetyLevel.entries.forEachIndexed { idx, level ->
                            if (idx > 0) SettingsHairlineDivider(tokens)
                            val selected = draft.contentSafetyMode == level
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .glassPress {
                                        pushUpdate { it.copy(contentSafetyMode = level) }
                                    }
                                    .padding(horizontal = 18.dp, vertical = 15.dp)
                                    .testTag("parent_dashboard_safety_${level.firestoreKey}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = level.title,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = primaryText
                                    )
                                    Text(
                                        text = level.description,
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        color = secondaryText,
                                        lineHeight = 16.sp
                                    )
                                }
                                SpringRadioIndicator(
                                    selected = selected,
                                    accentColor = accentColor,
                                    isDark = tokens.isDark
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Strict mode applies stronger safety thresholds across responses and prompts. Automated filters help reduce inappropriate content but cannot guarantee 100% absolute protection.",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = secondaryText,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }

                // Unlink Family Member
                SettingsCard(tokens) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPress(onClick = onRequestUnlink)
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .testTag("parent_dashboard_unlink_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LinkOff,
                            contentDescription = "Unlink family member",
                            tint = Color(0xFFDC2626),
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Unlink ${childLink.childName}",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = Color(0xFFDC2626)
                            )
                            Text(
                                text = "Stop supervision and remove family link",
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = secondaryText
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

@Composable
private fun SelectableChipPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    tokens: SparkTokens,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(
                if (selected) accentColor
                else if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                else Color(0xFFF2F2F7)
            )
            .glassPress(onClick = onClick)
            .padding(horizontal = 14.dp)
            .let { m -> if (testTag != null) m.testTag(testTag) else m },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = if (selected) Color.White else primaryText
        )
    }
}

@Composable
private fun WeeklyUsageMiniChart(
    weeklyMap: Map<String, Int>,
    todayMinutes: Int,
    dailyLimitMinutes: Int,
    accentColor: Color,
    tokens: SparkTokens
) {
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val trackColor = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF0F1F5)
    val today = remember { LocalDate.now() }
    val days = remember(today, weeklyMap, todayMinutes) {
        (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val key = date.toString()
            val mins = if (offset == 0) todayMinutes else (weeklyMap[key] ?: 0)
            val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US).take(3)
            Triple(label, mins, offset == 0)
        }
    }
    val maxRef = remember(days, dailyLimitMinutes) {
        maxOf(dailyLimitMinutes, days.maxOfOrNull { it.second } ?: 60, 30).toFloat()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        days.forEach { (dayLabel, mins, isToday) ->
            val fraction = (mins.toFloat() / maxRef).coerceIn(0f, 1f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(trackColor),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (mins > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fraction.coerceAtLeast(0.10f))
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isToday) accentColor else accentColor.copy(alpha = 0.45f)
                                )
                        )
                    }
                }
                Text(
                    text = dayLabel,
                    fontFamily = InterFont,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 10.sp,
                    color = if (isToday) accentColor else secondaryText
                )
            }
        }
    }
}

// ============================================================================
// LIGHTWEIGHT GLASS MODAL SHEETS (ENTER CODE, OUTGOING INVITE, UNLINK CONFIRM)
// ============================================================================

@Composable
private fun EnterInvitationCodeSheet(
    visible: Boolean,
    tokens: SparkTokens,
    accent: SparkAccent,
    onDismiss: () -> Unit,
    onCodeAccepted: (FamilyLinkItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.fillColor(tokens.isDark)

    var codeInput by rememberSaveable(visible) { mutableStateOf("") }
    var isVerifying by remember(visible) { mutableStateOf(false) }
    var errorText by remember(visible) { mutableStateOf<String?>(null) }

    GlassSheet(
        visible = visible,
        onDismiss = onDismiss,
        sheetId = "enter_family_invite_code_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "enter_family_invite_code_sheet"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Enter invitation code",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = primaryText
            )
            Text(
                text = "Enter the 8-character family invitation code shared by your parent, guardian, or child.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = secondaryText,
                lineHeight = 18.sp
            )

            OutlinedTextField(
                value = codeInput,
                onValueChange = {
                    codeInput = it.uppercase(Locale.US).filter { ch -> ch.isLetterOrDigit() }.take(8)
                    errorText = null
                },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "8-CHAR CODE",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        color = secondaryText.copy(alpha = 0.5f)
                    )
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Done
                ),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentColor,
                    unfocusedBorderColor = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE5E5EA),
                    focusedTextColor = primaryText,
                    unfocusedTextColor = primaryText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("enter_invite_code_input")
            )

            if (!errorText.isNullOrBlank()) {
                Text(
                    text = errorText.orEmpty(),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = Color(0xFFDC2626)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F2F7))
                        .glassPress(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = primaryText
                    )
                }

                val canVerify = codeInput.trim().length == 8 && !isVerifying
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (canVerify) accentColor else accentColor.copy(alpha = 0.4f))
                        .glassPress(
                            enabled = canVerify,
                            onClick = {
                                isVerifying = true
                                errorText = null
                                scope.launch {
                                    val res = ParentalControlsManager.acceptInviteByCode(context, codeInput)
                                    isVerifying = false
                                    res.fold(
                                        onSuccess = { link -> onCodeAccepted(link) },
                                        onFailure = { err ->
                                            errorText = err.localizedMessage ?: "Invalid or expired invitation code."
                                        }
                                    )
                                }
                            }
                        )
                        .testTag("verify_invite_code_submit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isVerifying) {
                        CircularProgressIndicator(
                            color = accent.onFillColor(tokens.isDark),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text(
                            text = "Accept & Link",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutgoingInviteDetailSheet(
    invite: FamilyInviteItem?,
    tokens: SparkTokens,
    accent: SparkAccent,
    onDismiss: () -> Unit,
    onCancelInvite: (FamilyInviteItem) -> Unit
) {
    val context = LocalContext.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.fillColor(tokens.isDark)

    GlassSheet(
        visible = invite != null,
        onDismiss = onDismiss,
        sheetId = "outgoing_family_invite_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "outgoing_family_invite_sheet"
    ) {
        val currentInvite = invite ?: return@GlassSheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Pending family invitation",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = primaryText
                )
                StatusPillBadge(
                    label = "Pending",
                    color = Color(0xFFD97706),
                    isDark = tokens.isDark
                )
            }

            Text(
                text = "Code: ${currentInvite.code} • Share this code with your family member so they can accept it in Spark → Settings → Parental Controls.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = secondaryText,
                lineHeight = 18.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F2F7))
                        .glassPress {
                            copyToClipboard(context, "Spark Family Code", currentInvite.code)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Copy code",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = primaryText
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(accentColor)
                        .glassPress {
                            shareFamilyInvite(context, currentInvite)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Share invite",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = accent.onFillColor(tokens.isDark)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFFDC2626).copy(alpha = 0.10f))
                    .glassPress { onCancelInvite(currentInvite) }
                    .testTag("cancel_outgoing_invite_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel invitation",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = Color(0xFFDC2626)
                )
            }
        }
    }
}

@Composable
private fun UnlinkFamilyConfirmationSheet(
    link: FamilyLinkItem?,
    viewerUid: String,
    tokens: SparkTokens,
    onDismiss: () -> Unit,
    onConfirmUnlink: (FamilyLinkItem) -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    GlassSheet(
        visible = link != null,
        onDismiss = onDismiss,
        sheetId = "unlink_family_confirm_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "unlink_family_confirm_sheet"
    ) {
        val currentLink = link ?: return@GlassSheet
        val otherName = currentLink.otherMemberName(viewerUid)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Unlink $otherName?",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = primaryText
            )
            Text(
                text = "Unlinking will immediately stop daily time limits, quiet hours, feature permissions, and parent supervision between ${currentLink.parentName} and ${currentLink.childName}. Both accounts will be notified.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = secondaryText,
                lineHeight = 18.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F2F7))
                        .glassPress(onClick = onDismiss)
                        .testTag("unlink_cancel_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Keep linked",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = primaryText
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFFDC2626))
                        .glassPress { onConfirmUnlink(currentLink) }
                        .testTag("unlink_confirm_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Unlink",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

// ============================================================================
// CALM FULL-SCREEN GATE FOR QUIET HOURS & DAILY TIME LIMIT
// ============================================================================

@Composable
fun ParentalQuietOrLimitOverlay(
    gateState: ParentalAppGateState,
    tokens: SparkTokens,
    accent: SparkAccent = LocalSparkAccent.current,
    onOpenParentalControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (gateState is ParentalAppGateState.Allowed) return

    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val accentColor = accent.fillColor(tokens.isDark)
    val pageBg = if (tokens.isDark) Color(0xFF0E1015) else Color.White
    val cardBg = if (tokens.isDark) Color(0xFF171A21) else Color(0xFFF9F9FB)
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E5EA)

    val isQuietHours = gateState is ParentalAppGateState.QuietHoursActive
    val parentName = when (gateState) {
        is ParentalAppGateState.QuietHoursActive -> gateState.parentName
        is ParentalAppGateState.DailyLimitReached -> gateState.parentName
        ParentalAppGateState.Allowed -> "Parent / Guardian"
    }
    val headline = if (isQuietHours) "Spark is resting" else "Daily Spark time complete"
    val bodyMessage = when (gateState) {
        is ParentalAppGateState.QuietHoursActive -> gateState.message
        is ParentalAppGateState.DailyLimitReached -> gateState.message
        ParentalAppGateState.Allowed -> ""
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .testTag("parental_calm_gate_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .shadow(
                    elevation = if (tokens.isDark) 0.dp else 6.dp,
                    shape = RoundedCornerShape(26.dp),
                    ambientColor = Color.Black.copy(alpha = 0.05f),
                    spotColor = Color.Black.copy(alpha = 0.07f)
                )
                .clip(RoundedCornerShape(26.dp))
                .background(cardBg)
                .border(1.dp, borderColor, RoundedCornerShape(26.dp))
                .padding(horizontal = 26.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isQuietHours) Icons.Outlined.Bedtime else Icons.Outlined.Schedule,
                    contentDescription = headline,
                    tint = accentColor,
                    modifier = Modifier.size(28.dp)
                )
            }

            StatusPillBadge(
                label = "Managed by $parentName",
                color = accentColor,
                isDark = tokens.isDark
            )

            Text(
                text = headline,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                color = primaryText,
                textAlign = TextAlign.Center
            )

            Text(
                text = bodyMessage,
                fontFamily = InterFont,
                fontSize = 14.sp,
                color = secondaryText,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
                modifier = Modifier.testTag("parental_calm_gate_message")
            )

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFEFEFF4))
                    .glassPress(onClick = onOpenParentalControls)
                    .testTag("parental_calm_gate_open_settings"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "View Parental Controls",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = primaryText
                )
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareFamilyInvite(context: Context, invite: FamilyInviteItem) {
    val roleDesc = if (invite.relation == FamilyInviteRelation.MY_PARENT_OR_GUARDIAN) {
        "supervise my Spark AI account as my parent or guardian"
    } else {
        "link our Spark AI accounts for family supervision"
    }
    val message = buildString {
        appendLine("${invite.fromName} invited you to $roleDesc.")
        appendLine()
        appendLine("Invitation Code: ${invite.code}")
        appendLine()
        appendLine("How to accept in Spark AI:")
        appendLine("1. Open Spark AI and sign in with Google.")
        appendLine("2. Go to Settings → Parental Controls.")
        appendLine("3. Tap 'Enter invitation code' and enter ${invite.code}.")
    }
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Spark AI Family Invitation (${invite.code})")
        putExtra(Intent.EXTRA_TEXT, message)
    }
    val chooser = Intent.createChooser(sendIntent, "Share family invitation").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}
