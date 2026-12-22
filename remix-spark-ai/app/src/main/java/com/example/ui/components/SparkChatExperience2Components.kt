package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.main.ChatMessage
import com.example.ui.theme.InterFont
import java.util.Calendar

/**
 * Restrained natural neutral surface tokens for Spark Chat Experience 2.0.
 *
 * - Light mode: soft natural neutral-white canvas (#F8F8FA), clean elevated composer (#FFFFFF),
 *   restrained neutral controls (#EFEFF3) — never harsh pure-white everywhere, never yellowish,
 *   zero colorful gradients, zero neon accents.
 * - Dark mode: calm obsidian canvas (#0A0B0D), subtle neutral composer (#15171C), crisp contrast.
 */
@Immutable
data class SparkChatSurfacePalette(
    val canvasBackground: Color,
    val composerSurface: Color,
    val composerExpandedSurface: Color,
    val controlSurface: Color,
    val controlActiveSurface: Color,
    val hairlineBorder: Color,
    val focusedBorder: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val iconMuted: Color,
    val sendButtonBg: Color,
    val sendButtonContent: Color
) {
    companion object {
        fun forTheme(isDark: Boolean): SparkChatSurfacePalette {
            val ct = SparkChatColorTokens.resolve(isDark)
            return if (isDark) {
                SparkChatSurfacePalette(
                    canvasBackground = ct.bgApp,
                    composerSurface = ct.surface,
                    composerExpandedSurface = ct.surface,
                    controlSurface = ct.surfaceTint,
                    controlActiveSurface = ct.surfaceTintActive,
                    hairlineBorder = ct.composerBorder,
                    focusedBorder = ct.composerFocusBorder,
                    primaryText = ct.textPrimary,
                    secondaryText = ct.textSecondary,
                    iconMuted = ct.iconMuted,
                    sendButtonBg = Color(0xFFF3F4F7),
                    sendButtonContent = Color(0xFF141416)
                )
            } else {
                SparkChatSurfacePalette(
                    canvasBackground = ct.bgApp,
                    composerSurface = ct.surface,
                    composerExpandedSurface = ct.surface,
                    controlSurface = ct.surfaceTint,
                    controlActiveSurface = ct.surfaceTintActive,
                    hairlineBorder = ct.composerBorder,
                    focusedBorder = ct.composerFocusBorder,
                    primaryText = ct.textPrimary,
                    secondaryText = ct.textSecondary,
                    iconMuted = ct.iconMuted,
                    sendButtonBg = Color(0xFF141416),
                    sendButtonContent = Color(0xFFFFFFFF)
                )
            }
        }
    }
}

/**
 * Computes time-aware greeting using real local device clock and real account display name.
 * Cleanly omits placeholder "Guest" or empty names instead of printing awkward fallback labels.
 */
object SparkChatHomeGreetingHelper {
    fun buildGreeting(
        displayName: String?,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
        morningLabel: String = "Good morning",
        afternoonLabel: String = "Good afternoon",
        eveningLabel: String = "Good evening",
        fallbackLabel: String = "Hello"
    ): String {
        val salutation = when (hourOfDay) {
            in 5..11 -> morningLabel
            in 12..16 -> afternoonLabel
            in 17..21 -> eveningLabel
            else -> fallbackLabel
        }
        val cleanName = displayName?.trim().orEmpty()
        val isMissingOrGuest = cleanName.isBlank() ||
            cleanName.equals("Guest", ignoreCase = true) ||
            cleanName.equals("User", ignoreCase = true) ||
            cleanName.equals("Friend", ignoreCase = true)
        return if (isMissingOrGuest) {
            salutation
        } else {
            "$salutation, $cleanName"
        }
    }
}

/**
 * Strictly locked three minimal Chat Home quick actions for Phase 2.
 */
enum class SparkHomeQuickAction(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
) {
    LEARN(
        id = "learn",
        label = "Learn",
        icon = Icons.Outlined.School,
        testTag = "home_quick_action_learn"
    ),
    SPARK_PRO(
        id = "spark_pro",
        label = "Spark Pro",
        icon = Icons.Outlined.AutoAwesome,
        testTag = "home_quick_action_spark_pro"
    ),
    WEB_SEARCH(
        id = "web_search",
        label = "Web Search",
        icon = Icons.Outlined.Language,
        testTag = "home_quick_action_web_search"
    )
}

/**
 * Minimal, text-first horizontal row of up to three Chat Home quick actions:
 * Learn, Spark Pro, and Web Search.
 *
 * - Never renders cards, decorative tiles, or additional prompt groups.
 * - Independent visibility flags completely collapse disabled items without leaving gaps.
 * - Renders nothing when all three actions are disabled so the welcome orb remains balanced.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SparkHomeQuickActionsRow(
    learnEnabled: Boolean,
    sparkProEnabled: Boolean,
    webSearchEnabled: Boolean,
    isLearnActive: Boolean,
    isSparkProActive: Boolean,
    isWebSearchActive: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean,
    onLearnClick: () -> Unit,
    onSparkProClick: () -> Unit,
    onWebSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleActions = remember(learnEnabled, sparkProEnabled, webSearchEnabled) {
        buildList {
            if (learnEnabled) add(SparkHomeQuickAction.LEARN)
            if (sparkProEnabled) add(SparkHomeQuickAction.SPARK_PRO)
            if (webSearchEnabled) add(SparkHomeQuickAction.WEB_SEARCH)
        }
    }
    if (visibleActions.isEmpty()) return

    val palette = remember(isDark) { SparkChatSurfacePalette.forTheme(isDark) }

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_home_quick_actions_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        visibleActions.forEach { action ->
            val isActive = when (action) {
                SparkHomeQuickAction.LEARN -> isLearnActive
                SparkHomeQuickAction.SPARK_PRO -> isSparkProActive
                SparkHomeQuickAction.WEB_SEARCH -> isWebSearchActive
            }
            val onClick = when (action) {
                SparkHomeQuickAction.LEARN -> onLearnClick
                SparkHomeQuickAction.SPARK_PRO -> onSparkProClick
                SparkHomeQuickAction.WEB_SEARCH -> onWebSearchClick
            }
            SparkHomeQuickActionChip(
                action = action,
                isActive = isActive,
                palette = palette,
                reduceMotion = reduceMotion,
                onClick = onClick
            )
        }
    }
}

@Composable
private fun SparkHomeQuickActionChip(
    action: SparkHomeQuickAction,
    isActive: Boolean,
    palette: SparkChatSurfacePalette,
    reduceMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember(action) { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) 0.96f else 1f,
        animationSpec = tween(if (reduceMotion) 0 else 95, easing = FastOutSlowInEasing),
        label = "quick_action_scale_${action.id}"
    )

    val chipBg by animateColorAsState(
        targetValue = when {
            isActive -> palette.controlActiveSurface
            isPressed -> palette.controlSurface
            else -> Color.Transparent
        },
        animationSpec = tween(if (reduceMotion) 0 else 150),
        label = "quick_action_bg_${action.id}"
    )

    val contentColor = if (isActive) palette.primaryText else palette.secondaryText
    val iconColor = if (isActive) palette.primaryText else palette.iconMuted
    val shape = RoundedCornerShape(999.dp)

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                selected = isActive
                contentDescription = if (isActive) "${action.label}, active" else action.label
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(action.testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(shape)
                .background(chipBg)
                .border(
                    width = 0.75.dp,
                    color = if (isActive) palette.focusedBorder else palette.hairlineBorder.copy(alpha = 0.85f),
                    shape = shape
                )
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = action.label,
                fontFamily = InterFont,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Single authoritative generation status for an active AI message.
 * Strictly separates search engine, page reading, tool execution, model generation,
 * completion, and truthful failure so contradictory statuses can never coexist.
 */
sealed interface ChatGenerationStatus {
    val label: String

    data object Preparing : ChatGenerationStatus {
        override val label: String = "Preparing"
    }

    data class Searching(val detail: String = "Searching the web") : ChatGenerationStatus {
        override val label: String = detail
    }

    data class ReadingPages(val detail: String = "Reading pages") : ChatGenerationStatus {
        override val label: String = detail
    }

    data class DeepThinking(val detail: String = "Thinking deeply") : ChatGenerationStatus {
        override val label: String = detail
    }

    data class VisualInspection(val detail: String = "Inspecting visuals") : ChatGenerationStatus {
        override val label: String = detail
    }

    data class ToolExecution(val detail: String = "Running tool") : ChatGenerationStatus {
        override val label: String = detail
    }

    data object Generating : ChatGenerationStatus {
        override val label: String = "Generating"
    }

    data object Completed : ChatGenerationStatus {
        override val label: String = "Spark"
    }

    data class Failed(val errorMessage: String) : ChatGenerationStatus {
        override val label: String = "Response failed"
    }
}

/**
 * Resolves exactly one authoritative [ChatGenerationStatus] from a [ChatMessage].
 * Guarantees:
 * - Searching is ONLY reported while a real search provider call is active.
 * - ReadingPages is ONLY reported while real page retrieval/inspection is active.
 * - DeepThinking is ONLY reported while real extended reasoning is active.
 * - VisualInspection is ONLY reported while real screenshot/visual analysis is active.
 * - Failed is ALWAYS authoritative when an error occurred (never masked as Completed or Searching).
 */
fun resolveAuthoritativeGenerationStatus(message: ChatMessage): ChatGenerationStatus {
    val err = message.errorText?.trim()
    if (!err.isNullOrBlank()) {
        return ChatGenerationStatus.Failed(err)
    }

    if (message.status == "failed") {
        return ChatGenerationStatus.Failed("Response failed")
    }

    if (!message.isStreaming && !message.isSearchingWeb) {
        return ChatGenerationStatus.Completed
    }

    val runningEvent = message.activityEvents.lastOrNull {
        it.status == com.example.data.engine.ExecutionStatus.RUNNING
    }
    val runningTool = runningEvent?.toolName.orEmpty().lowercase()
    val stageText = message.thinkingStageText?.trim().orEmpty()

    if (runningTool in setOf("visual_analysis", "browser_screenshot", "page_visual_capture", "webview_screenshot")) {
        val cleanDetail = runningEvent?.operation?.takeIf { it.isNotBlank() }
            ?: stageText.takeIf { it.isNotBlank() }
            ?: "Inspecting visuals"
        return ChatGenerationStatus.VisualInspection(cleanDetail)
    }

    if (runningTool in setOf("browser_inspect", "page_read", "read_page")) {
        val cleanDetail = runningEvent?.operation?.takeIf { it.isNotBlank() }
            ?: stageText.takeIf { it.isNotBlank() }
            ?: "Reading pages"
        return ChatGenerationStatus.ReadingPages(cleanDetail)
    }

    if (message.isSearchingWeb || runningTool in setOf("web_search", "product_extraction", "product_comparison", "deep_research_search")) {
        val cleanDetail = stageText.takeIf { it.isNotBlank() }
            ?: runningEvent?.operation?.takeIf { it.isNotBlank() }
            ?: "Searching the web"
        return ChatGenerationStatus.Searching(cleanDetail)
    }

    if (runningTool == "deep_thinking") {
        val cleanDetail = runningEvent?.operation?.takeIf { it.isNotBlank() }
            ?: stageText.takeIf { it.isNotBlank() }
            ?: "Thinking deeply"
        return ChatGenerationStatus.DeepThinking(cleanDetail)
    }

    if (runningEvent != null && runningTool.isNotBlank() && runningTool != "model_generate") {
        val cleanDetail = runningEvent.operation.takeIf { it.isNotBlank() }
            ?: stageText.takeIf { it.isNotBlank() }
            ?: "Running tool"
        return ChatGenerationStatus.ToolExecution(cleanDetail)
    }

    if (message.text.isNotBlank()) {
        return ChatGenerationStatus.Generating
    }

    return ChatGenerationStatus.Preparing
}
