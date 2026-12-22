package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.ui.theme.InterFont

data class SparkProviderCapabilities(
    val supportsThinkHarder: Boolean,
    val supportsWebSearch: Boolean,
    val unavailableReason: String? = null
)

/**
 * Capability registry controlling when inline composer controls (Think Harder, Web Search)
 * are available based on the selected model and privacy boundary.
 */
object SparkProviderCapabilityRegistry {
    fun resolve(model: SparkAiModel, isPrivateSession: Boolean): SparkProviderCapabilities {
        if (isPrivateSession) {
            return SparkProviderCapabilities(
                supportsThinkHarder = false,
                supportsWebSearch = false,
                unavailableReason = "Disabled in Local-Only Private Session"
            )
        }
        return SparkProviderCapabilities(
            supportsThinkHarder = model.supportsReasoningControl,
            supportsWebSearch = true,
            unavailableReason = if (!model.supportsReasoningControl) {
                "${model.displayName} uses fast fixed reasoning"
            } else {
                null
            }
        )
    }
}

enum class SparkComposerModeVisualState {
    IDLE,
    THINK_HARDER,
    WEB_SEARCH,
    COMBINED
}

fun resolveComposerModeVisualState(
    isThinkHarderActive: Boolean,
    isWebSearchActive: Boolean
): SparkComposerModeVisualState = when {
    isThinkHarderActive && isWebSearchActive -> SparkComposerModeVisualState.COMBINED
    isThinkHarderActive -> SparkComposerModeVisualState.THINK_HARDER
    isWebSearchActive -> SparkComposerModeVisualState.WEB_SEARCH
    else -> SparkComposerModeVisualState.IDLE
}

/**
 * Inline Think Harder + Web Search controls living directly inside the Spark composer.
 *
 * - Never renders floating bars above the composer or layout-shifting toasts.
 * - Uses a restrained animated warm-coral / slate-indigo gradient outline when active.
 * - When BOTH Think Harder and Web Search are active simultaneously, shares a single
 *   synchronized phase (`SparkComposerModeVisualState.COMBINED`) for coherent motion with
 *   zero clashing animations.
 */
@Composable
fun SparkComposerInlineModeControls(
    selectedModel: SparkAiModel,
    reasoningIntensity: ReasoningIntensity,
    isWebSearchEnabled: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean = false,
    isPrivateSession: Boolean = false,
    onToggleThinkHarder: () -> Unit,
    onToggleWebSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val capabilities = SparkProviderCapabilityRegistry.resolve(selectedModel, isPrivateSession)
    val isThinkHarderActive = capabilities.supportsThinkHarder &&
        reasoningIntensity == ReasoningIntensity.HIGH
    val isWebActive = capabilities.supportsWebSearch && isWebSearchEnabled
    val visualState = resolveComposerModeVisualState(isThinkHarderActive, isWebActive)

    val phase = if (visualState != SparkComposerModeVisualState.IDLE && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "composer_inline_mode_phase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "composer_inline_mode_shift"
        ).value
    } else {
        0.5f
    }

    val subtleBg = SparkDesignTokens2.subtle(isDark)
    val inactiveBorder = SparkDesignTokens2.border(isDark)
    val inactiveInk = SparkDesignTokens2.textSecondary(isDark)

    val warmCoral = if (isDark) Color(0xFFE38B6A) else Color(0xFFC86442)
    val warmAmber = if (isDark) Color(0xFFD9A66C) else Color(0xFFB5783B)
    val slateIndigo = if (isDark) Color(0xFF8EA4F8) else Color(0xFF3E5CB8)
    val tealSlate = if (isDark) Color(0xFF6BC2B4) else Color(0xFF287F74)

    fun buildRestrainedBrush(colors: List<Color>): Brush {
        val startX = 120f * phase
        return Brush.linearGradient(
            colors = colors,
            start = Offset(startX, 0f),
            end = Offset(startX + 180f, 60f)
        )
    }

    val combinedBrush = buildRestrainedBrush(listOf(warmCoral, slateIndigo, tealSlate))
    val thinkBrush = if (visualState == SparkComposerModeVisualState.COMBINED) {
        combinedBrush
    } else {
        buildRestrainedBrush(listOf(warmCoral, warmAmber, warmCoral))
    }
    val webBrush = if (visualState == SparkComposerModeVisualState.COMBINED) {
        combinedBrush
    } else {
        buildRestrainedBrush(listOf(slateIndigo, tealSlate, slateIndigo))
    }

    Row(
        modifier = modifier.testTag("composer_inline_mode_controls"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (capabilities.supportsThinkHarder) {
            val activeTint = if (isThinkHarderActive) warmCoral else inactiveInk
            val chipBg = if (isThinkHarderActive) warmCoral.copy(alpha = if (isDark) 0.14f else 0.10f) else subtleBg
            val borderBrush: Brush = if (isThinkHarderActive) thinkBrush else SolidColor(inactiveBorder)

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(role = Role.Switch, onClick = onToggleThinkHarder)
                    .testTag("composer_inline_think_harder"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(chipBg)
                        .border(
                            width = if (isThinkHarderActive) 1.1.dp else 0.75.dp,
                            brush = borderBrush,
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Psychology,
                        contentDescription = "Think Harder",
                        tint = activeTint,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isThinkHarderActive) "Think Harder" else "Think",
                        fontFamily = InterFont,
                        fontWeight = if (isThinkHarderActive) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = activeTint
                    )
                }
            }
        }

        if (capabilities.supportsWebSearch) {
            val activeTint = if (isWebActive) slateIndigo else inactiveInk
            val chipBg = if (isWebActive) slateIndigo.copy(alpha = if (isDark) 0.14f else 0.10f) else subtleBg
            val borderBrush: Brush = if (isWebActive) webBrush else SolidColor(inactiveBorder)

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(role = Role.Switch, onClick = onToggleWebSearch)
                    .testTag("composer_inline_web_search"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(chipBg)
                        .border(
                            width = if (isWebActive) 1.1.dp else 0.75.dp,
                            brush = borderBrush,
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = "Web Search",
                        tint = activeTint,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Search",
                        fontFamily = InterFont,
                        fontWeight = if (isWebActive) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = activeTint
                    )
                }
            }
        }
    }
}
