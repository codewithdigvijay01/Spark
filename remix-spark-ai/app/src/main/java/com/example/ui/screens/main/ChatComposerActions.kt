package com.example.ui.screens.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.components.SparkComposerSendControl
import com.example.ui.theme.InterFont
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import kotlin.math.roundToInt

@Composable
internal fun ComposerExpandedActions(
    chatColorTokens: SparkChatColorTokens,
    reduceMotion: Boolean,
    isExpandedCard: Boolean,
    isLongPrompt: Boolean,
    selectedModel: SparkAiModel,
    reasoningIntensity: ReasoningIntensity,
    onModelChipClick: (IntRect) -> Unit,
    onToggleThinkHarder: () -> Unit,
    onCollapseComposer: () -> Unit,
    onExpandEditor: () -> Unit
) {
    val modeContext = LocalContext.current
    var modelChipBounds by remember { mutableStateOf(IntRect.Zero) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isExpandedCard) {
            val modelInteraction = remember { MutableInteractionSource() }
            val modelPressed by modelInteraction.collectIsPressedAsState()
            val modelScale by animateFloatAsState(
                targetValue = if (modelPressed && !reduceMotion) 0.94f else 1f,
                animationSpec = SparkChatMotion.microSpec(
                    SparkChatMotion.PRESS_MS,
                    reduceMotion
                ),
                label = "composer_model_chip_scale"
            )
            // Compact model selector chip (opens the same shared model picker popover as the header)
            Row(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .graphicsLayer {
                        scaleX = modelScale
                        scaleY = modelScale
                    }
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = coords.boundsInWindow()
                            modelChipBounds = IntRect(
                                left = b.left.roundToInt(),
                                top = b.top.roundToInt(),
                                right = b.right.roundToInt(),
                                bottom = b.bottom.roundToInt()
                            )
                        }
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(chatColorTokens.surfaceTint)
                    .border(0.75.dp, chatColorTokens.hairline, RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = modelInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClick = { onModelChipClick(modelChipBounds) }
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("chat_composer_model_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = selectedModel.displayName,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = chatColorTokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = SfChatIcons.ChevronDown,
                    contentDescription = "Choose model",
                    tint = chatColorTokens.textSecondary,
                    modifier = Modifier.size(10.dp)
                )
            }

            if (reasoningIntensity == ReasoningIntensity.HIGH) {
                val thinkInteraction = remember { MutableInteractionSource() }
                val thinkPressed by thinkInteraction.collectIsPressedAsState()
                val thinkScale by animateFloatAsState(
                    targetValue = if (thinkPressed && !reduceMotion) 0.94f else 1f,
                    animationSpec = SparkChatMotion.microSpec(
                        SparkChatMotion.PRESS_MS,
                        reduceMotion
                    ),
                    label = "composer_think_tag_scale"
                )
                Row(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .graphicsLayer {
                            scaleX = thinkScale
                            scaleY = thinkScale
                        }
                        .clip(RoundedCornerShape(999.dp))
                        .background(chatColorTokens.surfaceTintActive)
                        .border(0.75.dp, chatColorTokens.composerFocusBorder, RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = thinkInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = onToggleThinkHarder
                        )
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("chat_composer_think_active_tag"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Think",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = chatColorTokens.textPrimary
                    )
                    Icon(
                        imageVector = SfChatIcons.Xmark,
                        contentDescription = "Turn off Think",
                        tint = chatColorTokens.textSecondary,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }

        if (isExpandedCard) {
            val collapseInteraction = remember { MutableInteractionSource() }
            val collapsePressed by collapseInteraction.collectIsPressedAsState()
            val collapseScale by animateFloatAsState(
                targetValue = if (collapsePressed && !reduceMotion) 0.91f else 1f,
                animationSpec = SparkChatMotion.microSpec(
                    SparkChatMotion.PRESS_MS,
                    reduceMotion
                ),
                label = "composer_collapse_scale"
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer {
                        scaleX = collapseScale
                        scaleY = collapseScale
                    }
                    .clip(CircleShape)
                    .background(chatColorTokens.surfaceTint)
                    .border(0.75.dp, chatColorTokens.composerBorder, CircleShape)
                    .clickable(
                        interactionSource = collapseInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClick = {
                            SparkHaptics.tick(modeContext)
                            onCollapseComposer()
                        }
                    )
                    .testTag("chat_minimize_composer_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Collapse composer",
                    tint = chatColorTokens.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (isExpandedCard && isLongPrompt) {
            val fullInteraction = remember { MutableInteractionSource() }
            val fullPressed by fullInteraction.collectIsPressedAsState()
            val fullScale by animateFloatAsState(
                targetValue = if (fullPressed && !reduceMotion) 0.91f else 1f,
                animationSpec = SparkChatMotion.microSpec(
                    SparkChatMotion.PRESS_MS,
                    reduceMotion
                ),
                label = "composer_fullscreen_scale"
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer {
                        scaleX = fullScale
                        scaleY = fullScale
                    }
                    .clip(CircleShape)
                    .background(chatColorTokens.surfaceTint)
                    .border(0.75.dp, chatColorTokens.composerBorder, CircleShape)
                    .clickable(
                        interactionSource = fullInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClick = {
                            SparkHaptics.tick(modeContext)
                            onExpandEditor()
                        }
                    )
                    .testTag("chat_expand_fullscreen_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = SfChatIcons.ExpandFullScreen,
                    contentDescription = "Expand prompt to full screen",
                    tint = chatColorTokens.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
internal fun ComposerTrailingActions(
    tokens: SparkTokens,
    reduceMotion: Boolean,
    isMiniState: Boolean,
    activeControlSize: Dp,
    isListening: Boolean,
    canSend: Boolean,
    isGenerating: Boolean,
    hasActiveInlineCodingTask: Boolean,
    isSubmitting: Boolean,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit,
    onVoiceModeClick: () -> Unit
) {
    val palette = remember(tokens.isDark) {
        SparkChatSurfacePalette.forTheme(tokens.isDark)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isMiniState) 4.dp else 6.dp)
    ) {
        val micInteraction = remember { MutableInteractionSource() }
        val micPressed by micInteraction.collectIsPressedAsState()
        val micScale by animateFloatAsState(
            targetValue = if (micPressed && !reduceMotion) 0.91f else 1f,
            animationSpec = SparkChatMotion.microSpec(
                SparkChatMotion.PRESS_MS,
                reduceMotion
            ),
            label = "composer_mic_scale"
        )
        Box(
            modifier = Modifier
                .size(activeControlSize)
                .graphicsLayer {
                    scaleX = micScale
                    scaleY = micScale
                }
                .clip(CircleShape)
                .background(
                    if (isListening) tokens.danger.copy(alpha = 0.14f) else Color.Transparent
                )
                .clickable(
                    interactionSource = micInteraction,
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClick = onMicClick
                )
                .testTag("chat_mic_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isListening) SfChatIcons.StopBoldCute else SfChatIcons.MicBoldCute,
                contentDescription = if (isListening) "Stop listening" else "Voice input",
                tint = if (isListening) tokens.danger else palette.iconMuted,
                modifier = Modifier.size(if (isMiniState) 16.dp else 17.dp)
            )
        }

        SparkComposerSendControl(
            canSend = canSend,
            isGenerating = isGenerating,
            hasActiveInlineCodingTask = hasActiveInlineCodingTask,
            isSubmitting = isSubmitting,
            isDark = tokens.isDark,
            reduceMotion = reduceMotion,
            onSendClick = onSendClick,
            onStopClick = onStopClick,
            onVoiceModeClick = onVoiceModeClick,
            controlSize = activeControlSize
        )
    }
}
