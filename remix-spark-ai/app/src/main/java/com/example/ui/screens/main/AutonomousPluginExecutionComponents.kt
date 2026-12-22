package com.example.ui.screens.main

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.plugins.AutonomousCardUiStage
import com.example.data.plugins.AutonomousExecutionCardState
import com.example.data.plugins.AutonomousTimelineStep
import com.example.data.plugins.AutonomousWorkspaceStore
import com.example.data.plugins.GmailDraftRecord
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.plugins.PluginActionSafetyLevel
import com.example.data.plugins.PluginOAuthManager
import com.example.data.plugins.PluginRegistry
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.ScheduleRepository
import com.example.ui.screens.plugins.AuthenticPluginBrandIcon
import com.example.ui.theme.InterFont
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CardWhite = Color(0xFFFFFFFF)
private val CardSecondarySurface = Color(0xFFF5F5F7)
private val CardTextPrimary = Color(0xFF171717)
private val CardTextSecondary = Color(0xFF8E8E93)
private val CardHairlineBorder = Color(0xFFE5E5EA)
private val CardSuccessGreen = Color(0xFF16A34A)
private val CardWarningAmber = Color(0xFFD97706)
private val CardDangerRed = Color(0xFFDC2626)
private val CardAccentBlue = Color(0xFF2563EB)

/**
 * Clean Apple iOS Light Action & Approval Card for Spark AI Plugins.
 * All step-by-step plugin activity is rendered via the unified Claude-style Collapsed Row + Summary Sheet.
 * This inline card appears ONLY when an explicit user action or approval is available:
 * - Connecting / authorizing an account
 * - Confirming a sensitive/destructive action (sending email, deleting item/event)
 * - Inspecting or opening a created Gmail draft
 * - Retrying a failed operation
 */
@Composable
fun AutonomousPluginExecutionCard(
    cardState: AutonomousExecutionCardState,
    onConnectAccountClick: (AutonomousExecutionCardState) -> Unit,
    onConfirmActionClick: (String) -> Unit,
    onInspectDraftClick: (String) -> Unit,
    onRetryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onGrantMissingScopeClick: ((AutonomousExecutionCardState) -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = cardState.primaryActivity ?: return
    val stage = activity.uiStage
    val draftId = activity.createdDraftId

    val hasInlineAction = stage == AutonomousCardUiStage.AUTHENTICATION_REQUIRED ||
        stage == AutonomousCardUiStage.CONFIRMATION_REQUIRED ||
        !draftId.isNullOrBlank() ||
        stage == AutonomousCardUiStage.FAILED

    // When no approval, auth, draft inspection, or retry action is needed, plugin steps live exclusively
    // in the unified Collapsed Activity Row + Summary Sheet above the message.
    if (!hasInlineAction) return

    val subtitleText = when {
        stage == AutonomousCardUiStage.COMPLETED && activity.completedSummaryText.isNotBlank() ->
            activity.completedSummaryText
        else -> activity.currentOperationText
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = RoundedCornerShape(16.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.05f)
            )
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, CardHairlineBorder, RoundedCornerShape(16.dp))
            .testTag("autonomous_plugin_execution_card_${activity.pluginId}"),
        color = CardWhite,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("autonomous_plugin_card_header_${activity.pluginId}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AuthenticPluginBrandIcon(
                    iconKey = activity.pluginIcon,
                    size = 32.dp
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activity.pluginName,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = CardTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitleText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitleText,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.5.sp,
                            color = CardTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (stage == AutonomousCardUiStage.AUTHENTICATION_REQUIRED) {
                    if (!activity.missingScope.isNullOrBlank()) {
                        val capName = activity.missingCapabilityLabel
                            ?: GooglePluginAuthManager.capabilityLabelForScope(activity.missingScope)
                        Button(
                            onClick = {
                                if (onGrantMissingScopeClick != null) {
                                    onGrantMissingScopeClick.invoke(cardState)
                                } else {
                                    onConnectAccountClick(cardState)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardTextPrimary,
                                contentColor = CardWhite
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(38.dp)
                                .testTag("plugin_card_grant_scope_btn_${activity.pluginId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Security,
                                contentDescription = "Grant $capName",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Grant $capName",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            )
                        }
                    } else {
                        Button(
                            onClick = { onConnectAccountClick(cardState) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardTextPrimary,
                                contentColor = CardWhite
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(38.dp)
                                .testTag("plugin_card_connect_btn_${activity.pluginId}")
                        ) {
                            Icon(
                                imageVector = if (activity.reconnectNeeded) Icons.Outlined.Refresh else Icons.Filled.Lock,
                                contentDescription = if (activity.reconnectNeeded) "Reconnect Account" else "Connect Account",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (activity.reconnectNeeded) {
                                    "Reconnect ${activity.pluginName}"
                                } else {
                                    "Connect ${activity.pluginName}"
                                },
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }

                if (stage == AutonomousCardUiStage.CONFIRMATION_REQUIRED &&
                    activity.pendingUserPrompt.isNotBlank()
                ) {
                    Button(
                        onClick = {
                            onConfirmActionClick("Confirm and execute: ${activity.pendingUserPrompt}")
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CardTextPrimary,
                            contentColor = CardWhite
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("plugin_card_confirm_destructive_btn_${activity.pluginId}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = "Confirm Action",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Confirm & Execute",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        )
                    }
                }

                if (!draftId.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onInspectDraftClick(draftId) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardSecondarySurface,
                            contentColor = CardTextPrimary
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("plugin_card_inspect_draft_btn_$draftId")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Inspect or Edit Gmail Draft",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Inspect / Edit Draft",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val draft = AutonomousWorkspaceStore.getDraftById(context, draftId)
                                ?: AutonomousWorkspaceStore.getLatestActiveDraft(context)
                            val targetUrl = draft?.gmailWebUrl?.takeIf { it.startsWith("https://") }
                                ?: "https://mail.google.com/mail/u/0/#drafts"
                            val webUri = Uri.parse(targetUrl)
                            runCatching {
                                androidx.browser.customtabs.CustomTabsIntent.Builder()
                                    .setShowTitle(true)
                                    .build()
                                    .launchUrl(context, webUri)
                            }.onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, webUri).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardWhite,
                            contentColor = CardTextPrimary
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("plugin_card_open_gmail_btn_$draftId")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "Open in Gmail",
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Open in Gmail",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    }
                }

                if (stage == AutonomousCardUiStage.FAILED &&
                    activity.pendingUserPrompt.isNotBlank()
                ) {
                    OutlinedButton(
                        onClick = { onRetryClick(activity.pendingUserPrompt) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardSecondarySurface,
                            contentColor = CardTextPrimary
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("plugin_card_retry_btn_${activity.pluginId}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Retry Plugin Operation",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Retry",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean Apple iOS-style In-Chat Permission & OAuth Connection Sheet.
 * Lets the user authorize a required plugin right inside the conversation without losing context,
 * reuses their signed-in Google account when applicable, and automatically resumes the pending task.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InChatPluginPermissionSheet(
    cardState: AutonomousExecutionCardState,
    onDismiss: () -> Unit,
    onAuthorizeAndResume: (taskId: String, pluginId: String, accountEmail: String, launchBrowser: Boolean, selectedScopes: List<String>) -> Unit
) {
    val context = LocalContext.current
    val activity = cardState.primaryActivity ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spec = remember(activity.pluginId) {
        PluginRegistry.catalog.firstOrNull { it.pluginId == activity.pluginId }
    }
    val firebaseUserEmail = remember {
        try {
            FirebaseAuth.getInstance().currentUser?.email?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
    val reusableGoogleAccount = remember {
        PluginOAuthManager.findReusableGoogleAccount(context)
    }
    var accountEmail by remember(activity.pluginId) {
        mutableStateOf(
            reusableGoogleAccount?.accountEmail
                ?: firebaseUserEmail
                ?: ""
        )
    }

    val depId = activity.requiredConnectorId.orEmpty()
    val isGoogleConnector = remember(depId, activity.pluginId) {
        GooglePluginAuthManager.isGooglePlugin(activity.pluginId) ||
            depId.startsWith("google_") ||
            activity.pluginId == PluginRegistry.ID_GOOGLE_DOCS_PLUGIN
    }
    val isGmail = activity.pluginId == PluginRegistry.ID_GMAIL_PLUGIN || depId == IntegrationRegistry.ID_GMAIL
    val isCalendar = activity.pluginId == PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN || depId == IntegrationRegistry.ID_GOOGLE_CALENDAR
    val isDrive = activity.pluginId == PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN || depId == IntegrationRegistry.ID_GOOGLE_DRIVE

    var gmailReadEnabled by remember { mutableStateOf(true) }
    var gmailComposeEnabled by remember { mutableStateOf(true) }
    var gmailSendEnabled by remember { mutableStateOf(false) } // OFF by default
    var calendarEventsEnabled by remember { mutableStateOf(true) }
    var driveFilesEnabled by remember { mutableStateOf(true) }

    val selectedScopes = remember(
        isGmail,
        isCalendar,
        isDrive,
        gmailReadEnabled,
        gmailComposeEnabled,
        gmailSendEnabled,
        calendarEventsEnabled,
        driveFilesEnabled,
        activity.pluginId
    ) {
        when {
            isGmail -> PluginOAuthManager.GmailPermissionOptions(
                readMail = gmailReadEnabled,
                createDrafts = gmailComposeEnabled,
                sendMail = gmailSendEnabled
            ).toGoogleScopes()
            isCalendar -> PluginOAuthManager.resolveGoogleScopesForOptions(
                integrationId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
                includeCalendarEvents = calendarEventsEnabled
            )
            isDrive -> PluginOAuthManager.resolveGoogleScopesForOptions(
                integrationId = IntegrationRegistry.ID_GOOGLE_DRIVE,
                includeDriveReadonly = driveFilesEnabled
            )
            isGoogleConnector -> PluginOAuthManager.resolveGoogleScopesForOptions(depId)
            else -> activity.requestedScopes.ifEmpty { spec?.security?.scopedPermissions.orEmpty() }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardWhite,
        contentColor = CardTextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AuthenticPluginBrandIcon(
                    iconKey = activity.pluginIcon,
                    size = 46.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Connect ${activity.pluginName}",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = CardTextPrimary
                        )
                        Icon(
                            imageVector = Icons.Filled.Verified,
                            contentDescription = "Verified Plugin",
                            tint = CardAccentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = activity.developerName.ifBlank { "Spark DK" },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.5.sp,
                        color = CardTextSecondary
                    )
                }
            }

            // Pending Task Banner
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSecondarySurface)
                    .border(1.dp, CardHairlineBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "PAUSED CONVERSATION TASK",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    color = CardTextSecondary
                )
                Text(
                    text = activity.currentOperationText,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CardTextPrimary
                )
                if (activity.pendingUserPrompt.isNotBlank()) {
                    Text(
                        text = "\"${activity.pendingUserPrompt.take(120)}\"",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = CardTextSecondary
                    )
                }
            }

            // Plain-word permission explainer ticks (Step 4C-PATCH)
            if (isGmail) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSecondarySurface)
                        .border(1.dp, CardHairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "CHOOSE WHAT GMAIL CAN ACCESS",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.5.sp,
                        color = CardTextSecondary
                    )
                    PermissionTickRow(
                        title = "Read mail",
                        subtitle = "Read and summarize your emails when you ask.",
                        checked = gmailReadEnabled,
                        onCheckedChange = { gmailReadEnabled = it }
                    )
                    PermissionTickRow(
                        title = "Create drafts",
                        subtitle = "Save email drafts in Gmail without sending them.",
                        checked = gmailComposeEnabled,
                        onCheckedChange = { gmailComposeEnabled = it }
                    )
                    PermissionTickRow(
                        title = "Send mail",
                        subtitle = "Send emails when you confirm. Off by default.",
                        checked = gmailSendEnabled,
                        onCheckedChange = { gmailSendEnabled = it }
                    )
                }
            } else if (isCalendar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSecondarySurface)
                        .border(1.dp, CardHairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "CHOOSE WHAT CALENDAR CAN ACCESS",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.5.sp,
                        color = CardTextSecondary
                    )
                    PermissionTickRow(
                        title = "Calendar events",
                        subtitle = "View your schedule and create, update, or remove events.",
                        checked = calendarEventsEnabled,
                        onCheckedChange = { calendarEventsEnabled = it }
                    )
                }
            } else if (isDrive) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSecondarySurface)
                        .border(1.dp, CardHairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "CHOOSE WHAT DRIVE CAN ACCESS",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.5.sp,
                        color = CardTextSecondary
                    )
                    PermissionTickRow(
                        title = "Drive files",
                        subtitle = "Find and read your Google Drive files when you ask.",
                        checked = driveFilesEnabled,
                        onCheckedChange = { driveFilesEnabled = it }
                    )
                }
            }

            if (!isGoogleConnector) {
                OutlinedTextField(
                    value = accountEmail,
                    onValueChange = { accountEmail = it },
                    label = { Text("Account to authorize") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = CardTextPrimary,
                        unfocusedTextColor = CardTextPrimary,
                        focusedContainerColor = CardSecondarySurface,
                        unfocusedContainerColor = CardSecondarySurface,
                        focusedBorderColor = CardTextPrimary,
                        unfocusedBorderColor = CardHairlineBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("in_chat_permission_account_input")
                )
            }

            val hasAtLeastOneTick = when {
                isGmail -> gmailReadEnabled || gmailComposeEnabled || gmailSendEnabled
                isCalendar -> calendarEventsEnabled
                isDrive -> driveFilesEnabled
                else -> true
            }

            // Primary CTA: Uses Android Authorization API (Play Services) directly for Google plugins
            Button(
                onClick = {
                    onAuthorizeAndResume(
                        cardState.taskId,
                        activity.pluginId,
                        accountEmail.trim(),
                        !isGoogleConnector,
                        selectedScopes
                    )
                },
                enabled = hasAtLeastOneTick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CardTextPrimary,
                    contentColor = CardWhite
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("in_chat_browser_oauth_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Continue to Google",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isGoogleConnector) "Continue to Google" else "Authorize & Resume Task",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }

            Text(
                text = if (isGoogleConnector) {
                    "Google access tokens stay strictly in memory and expire automatically. Revoke access anytime in Plugins."
                } else {
                    "OAuth credentials are encrypted via AndroidKeyStore. Revoke access anytime from Plugins."
                },
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                color = CardTextSecondary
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
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = CardTextPrimary,
                checkmarkColor = CardWhite,
                uncheckedColor = CardTextSecondary
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = CardTextPrimary
            )
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 11.5.sp,
                color = CardTextSecondary
            )
        }
    }
}

/**
 * Native Apple iOS-style Gmail Draft Inspector & Live Editor Bottom Sheet.
 * Allows inspecting, editing, opening in the Gmail app, or sending a draft created by Spark AI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InChatGmailDraftInspectorSheet(
    draftId: String,
    onDismiss: () -> Unit,
    onRequestSendConfirmation: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var draftRecord by remember(draftId) {
        mutableStateOf<GmailDraftRecord?>(
            AutonomousWorkspaceStore.getDraftById(context, draftId)
                ?: AutonomousWorkspaceStore.getLatestActiveDraft(context)
        )
    }
    var recipientEmail by remember(draftRecord?.draftId) {
        mutableStateOf(draftRecord?.recipient.orEmpty())
    }
    var subject by remember(draftRecord?.draftId) {
        mutableStateOf(draftRecord?.subject.orEmpty())
    }
    var body by remember(draftRecord?.draftId) {
        mutableStateOf(draftRecord?.body.orEmpty())
    }
    var saveFeedback by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(draftId) {
        val uid = try {
            FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
                ?: ScheduleRepository.GUEST_OWNER_ID
        } catch (_: Exception) {
            ScheduleRepository.GUEST_OWNER_ID
        }
        runCatching {
            AutonomousWorkspaceStore.fetchVerifiedDraft(context, uid, draftId)
        }.onSuccess { live ->
            draftRecord = live
            recipientEmail = live.recipient
            subject = live.subject
            body = live.body
        }.onFailure { err ->
            if (draftRecord == null) {
                saveError = err.message ?: "Unable to load draft from Gmail."
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardWhite,
        contentColor = CardTextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AuthenticPluginBrandIcon(
                        iconKey = "gmail",
                        size = 38.dp
                    )
                    Column {
                        Text(
                            text = "Gmail Draft Inspector",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = CardTextPrimary
                        )
                        Text(
                            text = "Draft ID: ${draftRecord?.draftId ?: draftId} · Rev #${draftRecord?.revision ?: 1} · ${draftRecord?.status ?: "SAVED_IN_DRAFTS"}",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            color = CardTextSecondary
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close Draft Inspector",
                    tint = CardTextSecondary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onDismiss() }
                )
            }

            OutlinedTextField(
                value = recipientEmail,
                onValueChange = { recipientEmail = it },
                label = { Text("To") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CardTextPrimary,
                    unfocusedTextColor = CardTextPrimary,
                    focusedContainerColor = CardSecondarySurface,
                    unfocusedContainerColor = CardSecondarySurface,
                    focusedBorderColor = CardTextPrimary,
                    unfocusedBorderColor = CardHairlineBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it },
                label = { Text("Subject") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CardTextPrimary,
                    unfocusedTextColor = CardTextPrimary,
                    focusedContainerColor = CardSecondarySurface,
                    unfocusedContainerColor = CardSecondarySurface,
                    focusedBorderColor = CardTextPrimary,
                    unfocusedBorderColor = CardHairlineBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Draft Body") },
                minLines = 6,
                maxLines = 12,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CardTextPrimary,
                    unfocusedTextColor = CardTextPrimary,
                    focusedContainerColor = CardSecondarySurface,
                    unfocusedContainerColor = CardSecondarySurface,
                    focusedBorderColor = CardTextPrimary,
                    unfocusedBorderColor = CardHairlineBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (!saveError.isNullOrBlank()) {
                Text(
                    text = saveError!!,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CardDangerRed
                )
            } else if (!saveFeedback.isNullOrBlank()) {
                Text(
                    text = saveFeedback!!,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CardSuccessGreen
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    enabled = !isSaving,
                    onClick = {
                        scope.launch {
                            isSaving = true
                            saveError = null
                            saveFeedback = null
                            val currentOwnerId = try {
                                FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
                                    ?: ScheduleRepository.GUEST_OWNER_ID
                            } catch (_: Exception) {
                                ScheduleRepository.GUEST_OWNER_ID
                            }
                            runCatching {
                                AutonomousWorkspaceStore.modifyGmailDraft(
                                    context = context,
                                    ownerId = currentOwnerId,
                                    accountEmail = draftRecord?.accountEmail.orEmpty(),
                                    targetDraftId = draftRecord?.draftId ?: draftId,
                                    newRecipient = recipientEmail,
                                    newSubject = subject,
                                    newBody = body
                                )
                            }.onSuccess { updated ->
                                draftRecord = updated
                                saveFeedback = "Saved revision #${updated.revision} to Gmail drafts"
                            }.onFailure { err ->
                                saveError = err.message ?: "Failed to update Gmail draft."
                            }
                            isSaving = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CardTextPrimary,
                        contentColor = CardWhite
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("gmail_draft_save_changes_btn")
                ) {
                    Text(
                        text = if (isSaving) "Saving..." else "Save Draft Changes",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onRequestSendConfirmation(
                            "Confirm and send Gmail draft ${draftRecord?.draftId ?: draftId} to $recipientEmail"
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CardDangerRed.copy(alpha = 0.4f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CardWhite,
                        contentColor = CardDangerRed
                    ),
                    modifier = Modifier
                        .height(46.dp)
                        .testTag("gmail_draft_send_now_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Send Draft",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Send",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
