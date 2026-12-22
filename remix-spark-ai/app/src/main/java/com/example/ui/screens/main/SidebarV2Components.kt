package com.example.ui.screens.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.ui.zIndex
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.automations.AutomationRunStatus
import com.example.data.automations.LiveAutomationExecution
import com.example.data.automations.SidebarAutomationSummary
import com.example.data.automations.SparkAutomation
import com.example.data.local.ProjectEntity
import com.example.data.repository.FirestoreChatSession
import com.example.ui.screens.settings.SettingsSearchEntry
import com.example.ui.screens.settings.SettingsSearchRegistry
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.LocalSparkTypography
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exact 5 primary Sidebar 2.0 destinations (Explore permanently excluded).
 */
enum class SidebarMainFeature(
    val id: String,
    val label: String,
    val keywords: List<String>,
    val icon: ImageVector,
    val testTag: String
) {
    SCHEDULE(
        id = "schedule",
        label = "Schedule",
        keywords = listOf("schedule", "reminders", "tasks", "upcoming", "calendar"),
        icon = Icons.Outlined.Schedule,
        testTag = "sidebar_nav_schedule"
    ),
    PROJECTS(
        id = "projects",
        label = "Projects",
        keywords = listOf("projects", "workspace", "folders", "files", "documents"),
        icon = Icons.Outlined.FolderOpen,
        testTag = "sidebar_nav_projects"
    ),
    PLUGINS(
        id = "plugins",
        label = "Plugins",
        keywords = listOf("plugins", "extensions", "gmail", "drive", "connectors"),
        icon = Icons.Outlined.Extension,
        testTag = "sidebar_nav_plugins"
    ),
    AUTOMATIONS(
        id = "automations",
        label = "Automations",
        keywords = listOf("automations", "workflows", "mission control", "running", "triggers"),
        icon = Icons.Outlined.Bolt,
        testTag = "sidebar_nav_automations"
    ),
    ACTIVITY_CENTER(
        id = "activity_center",
        label = "Activity Center",
        keywords = listOf("activity", "history", "logs", "audit", "center"),
        icon = Icons.Outlined.History,
        testTag = "sidebar_nav_activity_center"
    )
}

/**
 * Collapsible MY TOOLS destinations in Sidebar 2.0 (Explore permanently excluded).
 */
enum class SidebarMyTool(
    val id: String,
    val label: String,
    val keywords: List<String>,
    val icon: ImageVector,
    val testTag: String
) {
    ACTION_INBOX(
        id = "action_inbox",
        label = "Action Inbox",
        keywords = listOf("inbox", "action", "pending", "failed", "review", "alerts"),
        icon = Icons.Outlined.Inbox,
        testTag = "sidebar_tool_action_inbox"
    ),
    APPROVALS(
        id = "approvals",
        label = "Approvals",
        keywords = listOf("approvals", "approve", "sensitive", "permissions", "review"),
        icon = Icons.Outlined.VerifiedUser,
        testTag = "sidebar_nav_approvals"
    ),
    CUSTOMIZE(
        id = "customize",
        label = "Customize",
        keywords = listOf("customize", "persona", "memory", "instructions", "style"),
        icon = Icons.Outlined.Tune,
        testTag = "sidebar_nav_customize"
    ),
    IMAGINE(
        id = "imagine",
        label = "Imagine",
        keywords = listOf("imagine", "image", "generate", "art", "studio", "photo"),
        icon = Icons.Outlined.AutoFixHigh,
        testTag = "sidebar_nav_imagine"
    ),
    PROMPT_LIBRARY(
        id = "prompt_library",
        label = "Prompt Library",
        keywords = listOf("prompt", "library", "templates", "starters", "ideas"),
        icon = Icons.Outlined.LibraryBooks,
        testTag = "sidebar_tool_prompt_library"
    ),
    SAVED_SNIPPETS(
        id = "saved_snippets",
        label = "Saved Snippets",
        keywords = listOf("saved", "snippets", "bookmarks", "notes", "clips"),
        icon = Icons.Outlined.BookmarkBorder,
        testTag = "sidebar_tool_saved_snippets"
    ),
    FONT_TYPOGRAPHY(
        id = "font_typography",
        label = "Font & Typography",
        keywords = listOf("font", "spark sans", "typography", "text size", "hindi"),
        icon = Icons.Outlined.TextFields,
        testTag = "sidebar_tool_font_typography"
    ),
    INTEGRATIONS(
        id = "integrations",
        label = "Integrations",
        keywords = listOf("integrations", "accounts", "oauth", "google", "services"),
        icon = Icons.Outlined.Hub,
        testTag = "sidebar_tool_integrations"
    )
}

data class SidebarUnifiedSearchResults(
    val features: List<SidebarMainFeature> = emptyList(),
    val tools: List<SidebarMyTool> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val settings: List<SettingsSearchEntry> = emptyList(),
    val sessions: List<FirestoreChatSession> = emptyList()
) {
    val isEmpty: Boolean
        get() = features.isEmpty() && tools.isEmpty() && projects.isEmpty() && settings.isEmpty() && sessions.isEmpty()
}

/**
 * Unified Sidebar Search Engine covering Conversations, Main Features, My Tools, Projects, and Settings.
 * Guarantees Explore is never indexed or returned.
 */
object SidebarSearchEngine {
    fun search(
        query: String,
        sessions: List<FirestoreChatSession>,
        projects: List<ProjectEntity>
    ): SidebarUnifiedSearchResults {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return SidebarUnifiedSearchResults()

        val matchedFeatures = SidebarMainFeature.entries.filter { f ->
            f.label.lowercase(Locale.US).contains(q) || f.keywords.any { it.contains(q) }
        }
        val matchedTools = SidebarMyTool.entries.filter { t ->
            t.label.lowercase(Locale.US).contains(q) || t.keywords.any { it.contains(q) }
        }
        val matchedProjects = projects.filter { p ->
            !p.isArchived && (
                p.name.lowercase(Locale.US).contains(q) ||
                    p.description.lowercase(Locale.US).contains(q)
                )
        }.take(6)
        val matchedSettings = SettingsSearchRegistry.entries.filter { s ->
            s.title.lowercase(Locale.US).contains(q) ||
                s.sectionLabel.lowercase(Locale.US).contains(q) ||
                s.keywords.any { it.lowercase(Locale.US).contains(q) }
        }.take(5)
        val matchedSessions = sessions.filter { s ->
            s.title.lowercase(Locale.US).contains(q) ||
                s.lastMessagePreview.lowercase(Locale.US).contains(q)
        }.take(12)

        return SidebarUnifiedSearchResults(
            features = matchedFeatures,
            tools = matchedTools,
            projects = matchedProjects,
            settings = matchedSettings,
            sessions = matchedSessions
        )
    }
}

/**
 * Part 4 — Full-width rounded Search Capsule header (NO top-right back/arrow button).
 */
@Composable
fun SidebarV2SearchCapsuleHeader(
    query: String,
    isDark: Boolean,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    var isFocused by remember { mutableStateOf(false) }

    val capsuleBg = if (isDark) Color(0xFF15161A) else Color(0xFFF3F4F7)
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> accent.fillColor(isDark).copy(alpha = 0.65f)
            isDark -> Color.White.copy(alpha = 0.10f)
            else -> Color(0xFFE3E5EC)
        },
        animationSpec = tween(180),
        label = "sidebar_search_border"
    )
    val primaryText = if (isDark) Color(0xFFF5F5F7) else Color(0xFF111216)
    val placeholderColor = if (isDark) Color(0xFF8E9099) else Color(0xFF6B6F7A)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .defaultMinSize(minHeight = 46.dp)
            .clip(RoundedCornerShape(100.dp))
            .background(capsuleBg)
            .border(1.dp, borderColor, RoundedCornerShape(100.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("sidebar_v2_search_capsule"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = "Search",
            tint = if (isFocused) accent.fillColor(isDark) else placeholderColor,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search",
                    style = typo.uiBody,
                    color = placeholderColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = typo.uiBody.copy(color = primaryText),
                cursorBrush = SolidColor(accent.fillColor(isDark)),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {}),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused }
                    .testTag("sidebar_v2_search_input")
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE4E6EE))
                    .clickable(onClick = onClear)
                    .testTag("sidebar_v2_search_clear"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear search",
                    tint = primaryText,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Clean minimal Sidebar 2.0 navigation row with consistent icons and 48dp accessible touch height.
 */
@Composable
fun SidebarV2NavRow(
    title: String,
    icon: ImageVector,
    isDark: Boolean,
    badgeText: String? = null,
    badgeHighlight: Boolean = false,
    compact: Boolean = false,
    testTagName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    val primaryText = if (isDark) Color(0xFFF3F4F6) else Color(0xFF14151A)
    val secondaryText = if (isDark) Color(0xFF9A9CA6) else Color(0xFF6B6F7A)
    val accentColor = accent.fillColor(isDark)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = if (compact) 1.dp else 2.dp)
            .defaultMinSize(minHeight = if (compact) 44.dp else 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = if (compact) 8.dp else 10.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (compact) secondaryText else primaryText.copy(alpha = 0.88f),
            modifier = Modifier.size(if (compact) 19.dp else 21.dp)
        )
        Text(
            text = title,
            style = if (compact) typo.uiSecondary else typo.uiBody,
            fontWeight = if (compact) FontWeight.Medium else FontWeight.Medium,
            color = primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(
                        if (badgeHighlight) accentColor.copy(alpha = if (isDark) 0.22f else 0.12f)
                        else if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFECEEF3)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    style = typo.uiLabel,
                    fontSize = 11.sp,
                    color = if (badgeHighlight) accentColor else secondaryText
                )
            }
        }
    }
}

/**
 * Part 8 — Live Automation Status row + expandable inline live control drawer inside Sidebar 2.0.
 * Displays strictly genuine execution state from SparkAutomationsEngine.
 */
@Composable
fun SidebarV2AutomationsLiveRow(
    isDark: Boolean,
    summary: SidebarAutomationSummary,
    automations: List<SparkAutomation>,
    liveExecutions: Map<String, LiveAutomationExecution>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenAutomations: () -> Unit,
    onOpenMissionControl: () -> Unit,
    onPauseAutomation: (String) -> Unit,
    onResumeAutomation: (String) -> Unit,
    onCancelRunning: (String) -> Unit,
    onRetryAutomation: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    val tokens = LocalSparkTokens.current
    val primaryText = if (isDark) Color(0xFFF3F4F6) else Color(0xFF14151A)
    val secondaryText = if (isDark) Color(0xFF9A9CA6) else Color(0xFF6B6F7A)
    val accentColor = accent.fillColor(isDark)
    val cardBg = if (isDark) Color(0xFF131419) else Color(0xFFF6F7FA)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE6E8F0)

    val hasExpandableItems = liveExecutions.isNotEmpty() || automations.isNotEmpty()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(180),
        label = "auto_live_chevron"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp)
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(13.dp))
                .clickable(onClick = onOpenAutomations)
                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                .testTag("sidebar_nav_automations"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Bolt,
                    contentDescription = "Automations",
                    tint = if (summary.runningCount > 0) accentColor else primaryText.copy(alpha = 0.88f),
                    modifier = Modifier.size(21.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (summary.badgeText != null) "Automations · ${summary.badgeText}" else "Automations",
                    style = typo.uiBody,
                    fontWeight = FontWeight.Medium,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("sidebar_automations_summary_text")
                )
            }

            if (hasExpandableItems) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleExpand)
                        .testTag("sidebar_automations_expand_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse live automations" else "Expand live automations",
                        tint = secondaryText,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded && hasExpandableItems,
            enter = fadeIn(tween(150)) + expandVertically(tween(180)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 14.dp, top = 4.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
                    .padding(10.dp)
                    .testTag("sidebar_automations_live_panel"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Live running tasks first
                liveExecutions.values.forEach { live ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sidebar_live_exec_${live.automationId}"),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 1.8.dp,
                                color = accentColor
                            )
                            Text(
                                text = live.automationName,
                                style = typo.uiSecondary,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = "${live.stepText} · ${live.stageLabel}",
                            style = typo.uiLabel,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SidebarMiniActionPill(
                                label = "Cancel",
                                icon = Icons.Outlined.Cancel,
                                tint = tokens.danger,
                                bg = tokens.danger.copy(alpha = 0.12f),
                                tag = "sidebar_live_cancel_${live.automationId}",
                                onClick = { onCancelRunning(live.automationId) }
                            )
                            SidebarMiniActionPill(
                                label = "Details",
                                icon = Icons.Outlined.OpenInNew,
                                tint = primaryText,
                                bg = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE9EBF2),
                                tag = "sidebar_live_details_${live.automationId}",
                                onClick = onOpenMissionControl
                            )
                        }
                    }
                }

                // Non-running recent / paused / failed automations (up to 3)
                val listed = automations
                    .filter { it.id !in liveExecutions.keys }
                    .sortedWith(
                        compareBy<SparkAutomation> {
                            when {
                                it.lastRunStatus == AutomationRunStatus.FAILED -> 0
                                it.lastRunStatus == AutomationRunStatus.AWAITING_APPROVAL -> 1
                                it.isActive -> 2
                                else -> 3
                            }
                        }.thenByDescending { it.lastRunAtMillis }
                    )
                    .take(3)

                listed.forEach { auto ->
                    val statusLabel = when {
                        !auto.isActive -> "Paused"
                        auto.lastRunStatus == AutomationRunStatus.FAILED -> "Failed"
                        auto.lastRunStatus == AutomationRunStatus.AWAITING_APPROVAL -> "Waiting for approval"
                        auto.lastRunStatus == AutomationRunStatus.RECONNECT_REQUIRED -> "Needs connection"
                        auto.lastRunAtMillis > 0L -> "Updated ${formatSidebarShortTime(auto.lastRunAtMillis)}"
                        else -> "Active"
                    }
                    val statusTint = when {
                        auto.lastRunStatus == AutomationRunStatus.FAILED -> tokens.danger
                        auto.lastRunStatus == AutomationRunStatus.AWAITING_APPROVAL -> accentColor
                        !auto.isActive -> secondaryText
                        else -> Color(0xFF22C55E)
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = auto.name,
                                style = typo.uiSecondary,
                                fontWeight = FontWeight.Medium,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusLabel,
                                style = typo.uiLabel,
                                fontSize = 11.sp,
                                color = statusTint
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (auto.lastRunStatus == AutomationRunStatus.FAILED) {
                                SidebarMiniActionPill(
                                    label = "Retry",
                                    icon = Icons.Outlined.Refresh,
                                    tint = accentColor,
                                    bg = accentColor.copy(alpha = 0.14f),
                                    tag = "sidebar_auto_retry_${auto.id}",
                                    onClick = { onRetryAutomation(auto.id) }
                                )
                            }
                            SidebarMiniActionPill(
                                label = if (auto.isActive) "Pause" else "Resume",
                                icon = if (auto.isActive) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                tint = primaryText,
                                bg = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE9EBF2),
                                tag = "sidebar_auto_toggle_${auto.id}",
                                onClick = {
                                    if (auto.isActive) onPauseAutomation(auto.id) else onResumeAutomation(auto.id)
                                }
                            )
                        }
                    }
                }

                // Mission Control shortcut
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = if (isDark) 0.16f else 0.10f))
                        .clickable(onClick = onOpenMissionControl)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .testTag("sidebar_open_mission_control_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Open Mission Control",
                        style = typo.uiLabel,
                        color = accentColor
                    )
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = "Open Mission Control",
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarMiniActionPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    bg: Color,
    tag: String,
    onClick: () -> Unit
) {
    val typo = LocalSparkTypography.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            style = typo.uiLabel,
            fontSize = 11.sp,
            color = tint
        )
    }
}

/**
 * Collapsible MY TOOLS header row.
 */
@Composable
fun SidebarV2MyToolsHeader(
    isDark: Boolean,
    expanded: Boolean,
    badgeCount: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    val secondaryText = if (isDark) Color(0xFF8E909A) else Color(0xFF6B6F7A)
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(180),
        label = "my_tools_chevron"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("sidebar_my_tools_toggle"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "MY TOOLS",
                style = typo.sectionLabel,
                color = secondaryText
            )
            if (badgeCount > 0 && !expanded) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.fillColor(isDark).copy(alpha = 0.18f))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = typo.uiLabel,
                        fontSize = 10.5.sp,
                        color = accent.fillColor(isDark)
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.Outlined.ExpandMore,
            contentDescription = if (expanded) "Collapse My Tools" else "Expand My Tools",
            tint = secondaryText,
            modifier = Modifier
                .size(18.dp)
                .rotate(rotation)
        )
    }
}

/**
 * Part 6 — Lightweight Floating Account & New Chat Footer:
 * No heavy boxed bottom bar; softly separated with a vertical surface fade, subtle ambient
 * highlight on New Chat, independent 48dp touch targets, and proper gesture navigation insets.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SidebarV2FloatingFooter(
    isDark: Boolean,
    isGuest: Boolean,
    userDisplayName: String,
    userPhotoUrl: String?,
    userInitial: String,
    onAccountClick: () -> Unit,
    onNewChatClick: () -> Unit,
    onNewChatLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    val accentColor = accent.fillColor(isDark)
    val panelColor = if (isDark) com.example.ui.components.SparkDesignTokens2.DarkCanvas else com.example.ui.components.SparkDesignTokens2.LightCanvas
    val dividerColor = if (isDark) com.example.ui.components.SparkDesignTokens2.DarkDivider else com.example.ui.components.SparkDesignTokens2.LightDivider
    val primaryText = if (isDark) com.example.ui.components.SparkDesignTokens2.DarkTextPrimary else com.example.ui.components.SparkDesignTokens2.LightTextPrimary
    val pillBg = if (isDark) com.example.ui.components.SparkDesignTokens2.DarkElevatedSurface else com.example.ui.components.SparkDesignTokens2.LightElevatedSurface
    val pillBorder = if (isDark) com.example.ui.components.SparkDesignTokens2.DarkBorderSubtle else com.example.ui.components.SparkDesignTokens2.LightBorderSubtle
    val newChatBg = if (isDark) com.example.ui.components.SparkDesignTokens2.DarkTextPrimary else com.example.ui.components.SparkDesignTokens2.LightTextPrimary
    val newChatFg = if (isDark) com.example.ui.components.SparkDesignTokens2.DarkCanvas else com.example.ui.components.SparkDesignTokens2.LightElevatedSurface

    Box(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(4f)
            .background(panelColor)
            .navigationBarsPadding()
            .testTag("sidebar_v2_floating_footer")
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(0.65.dp)
                .background(dividerColor)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Account (Avatar + Name)
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(pillBg)
                    .border(0.85.dp, pillBorder, RoundedCornerShape(100.dp))
                    .clickable(onClick = onAccountClick)
                    .padding(start = 7.dp, end = 14.dp, top = 6.dp, bottom = 6.dp)
                    .testTag("sidebar_footer_account_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = if (isDark) 0.22f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!userPhotoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = userPhotoUrl,
                            contentDescription = "Account profile photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = userInitial.take(1).uppercase(Locale.US),
                            style = typo.uiLabel,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }
                Text(
                    text = if (isGuest) "Sign in" else userDisplayName.ifBlank { "Account" },
                    style = typo.uiBody,
                    fontWeight = FontWeight.Medium,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Right: New Chat (Crisp high-contrast floating pill strictly above bottom layer)
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(newChatBg)
                    .combinedClickable(
                        onClick = onNewChatClick,
                        onLongClick = onNewChatLongPress
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("sidebar_footer_new_chat_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "New Chat",
                    tint = newChatFg,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "New Chat",
                    style = typo.uiLabel,
                    fontWeight = FontWeight.SemiBold,
                    color = newChatFg
                )
            }
        }
    }
}

private fun formatSidebarShortTime(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))
}

private fun formatSidebarRelativeDate(millis: Long): String {
    if (millis <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - millis).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 2L -> "Now"
        mins < 60L -> "${mins}m"
        hours < 24L -> "${hours}h"
        days < 7L -> "${days}d"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
    }
}

/**
 * Full-width Recent Chat row inside Sidebar 2.0's unified scrolling LazyColumn.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SidebarV2RecentChatRow(
    session: FirestoreChatSession,
    isActive: Boolean,
    isPinned: Boolean,
    isLocked: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    onLongPress: (androidx.compose.ui.unit.IntRect) -> Unit,
    modifier: Modifier = Modifier
) {
    val typo = LocalSparkTypography.current
    val accent = LocalSparkAccent.current
    val primaryText = if (isDark) Color(0xFFF3F4F6) else Color(0xFF14151A)
    val secondaryText = if (isDark) Color(0xFF8E909A) else Color(0xFF6B6F7A)
    val activeBg = if (isDark) Color(0xFF1A1C22) else Color(0xFFF1F2F6)
    var rowBounds by remember { mutableStateOf(androidx.compose.ui.unit.IntRect.Zero) }

    val displayTitle = remember(session.title) {
        session.title.trim()
            .removePrefix("Quick:")
            .trim()
            .ifBlank { "Untitled Chat" }
    }
    val tsMillis = remember(session.updatedAt, session.createdAt) {
        (session.updatedAt ?: session.createdAt)?.toDate()?.time ?: 0L
    }
    val timeLabel = remember(tsMillis) { formatSidebarRelativeDate(tsMillis) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .defaultMinSize(minHeight = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) activeBg else Color.Transparent)
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                rowBounds = androidx.compose.ui.unit.IntRect(
                    b.left.toInt(),
                    b.top.toInt(),
                    b.right.toInt(),
                    b.bottom.toInt()
                )
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = { onLongPress(rowBounds) }
            )
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("sidebar_recent_chat_${session.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = displayTitle,
            style = typo.uiBody,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isActive) primaryText else primaryText.copy(alpha = 0.90f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isPinned) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent.fillColor(isDark))
            )
        }
        if (isLocked) {
            Text(
                text = "Locked",
                style = typo.uiLabel,
                fontSize = 10.sp,
                color = secondaryText
            )
        }
        if (timeLabel.isNotBlank()) {
            Text(
                text = timeLabel,
                style = typo.uiLabel,
                fontSize = 11.sp,
                color = secondaryText
            )
        }
    }
}
