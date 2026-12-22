package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.screens.main.SfChatIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Formal four-state adaptive composer architecture for Spark Chat Experience 2.0:
 *   MINI       -> Default ultra-compact idle pill maximizing viewport space.
 *   COMPACT    -> Active single-line editing state with keyboard & bottom nav hidden.
 *   EXPANDED   -> Multiline content-driven writing state with max height & internal scroll.
 *   COLLAPSING -> Transitional state coordinating keyboard dismissal, draft preservation,
 *                 height/shape collapse, and bottom nav restoration back into MINI.
 */
enum class SparkComposerState {
    MINI,
    COMPACT,
    EXPANDED,
    COLLAPSING
}

/**
 * Configurable trigger controlling when the composer transitions from State B (focused single-line)
 * to State C (expanded multiline + action row).
 * Default: [FIRST_INPUT] (morphs on first typed character, newline, attachment, or active mode).
 * Can be switched to [FOCUS] via [SparkComposerConfig.EXPAND_TRIGGER] to expand immediately on focus.
 */
enum class ComposerExpandTrigger {
    FIRST_INPUT,
    FOCUS
}

object SparkComposerConfig {
    /** Single flag to toggle between expanding on first typed character vs immediately on focus. */
    @Volatile
    var EXPAND_TRIGGER: ComposerExpandTrigger = ComposerExpandTrigger.FIRST_INPUT
}

/**
 * Authoritative layout metrics guaranteeing visibly distinct sizing across
 * State A (MINI idle pill) -> State B (COMPACT focused bar) -> State C (EXPANDED card)
 * without layout thrash or clipping.
 */
object SparkComposerMetrics {
    val MINI_MIN_HEIGHT = BottomInputDock.height
    val COMPACT_MIN_HEIGHT = 52.dp
    val EXPANDED_MIN_HEIGHT = 96.dp

    // Pill (~26dp) morphs smoothly to ~24dp rounded container when expanded
    val MINI_CORNER_RADIUS = BottomInputDock.radius
    val COMPACT_CORNER_RADIUS = 26.dp
    val EXPANDED_CORNER_RADIUS = 24.dp

    val MINI_CONTROL_SIZE = 36.dp
    val ACTIVE_CONTROL_SIZE = 38.dp

    val MINI_INPUT_MIN_HEIGHT = 30.dp
    val COMPACT_INPUT_MIN_HEIGHT = 36.dp
    val EXPANDED_INPUT_MIN_HEIGHT = 44.dp
    // ~6 lines of 23sp body text (~144dp) then internal scroll
    val EXPANDED_INPUT_MAX_HEIGHT = 148.dp
    val MAX_COMPOSER_HEIGHT = 320.dp
}

/**
 * Single authoritative state machine controlling the three user-visible composer states
 * (State A: MINI idle, State B: COMPACT focused, State C: EXPANDED multiline) plus the
 * internal COLLAPSING transition state.
 *
 * Guarantees:
 * - State A (MINI): slim bar `[+] [Ask anything…] [mic] [voice/send]`.
 * - State B (COMPACT): focused, keeps single-line size as it rises smoothly with the keyboard.
 * - State C (EXPANDED): morphs on first typed character (when [EXPAND_TRIGGER] == FIRST_INPUT)
 *   or on focus (when [EXPAND_TRIGGER] == FOCUS), or when attachments/tool/Think are active.
 * - Returns to State A when blurred AND empty; stays EXPANDED if a draft exists.
 * - Draft text is NEVER cleared during collapse, tab switch, or failed submission.
 */
@Stable
class SparkComposerStateController(
    initialState: SparkComposerState = SparkComposerState.MINI,
    private val collapseDurationMs: Long = DEFAULT_COLLAPSE_MS
) {
    var state by mutableStateOf(initialState)
        private set

    var isSubmitting by mutableStateOf(false)
        private set

    var lastMeasuredLineCount by mutableStateOf(1)
        private set

    private var collapseJob: Job? = null

    /**
     * Phase 1 bottom navigation coordination:
     * Bottom navigation hides ONLY while actively editing in COMPACT or EXPANDED,
     * and restores cleanly as soon as COLLAPSING or MINI is entered.
     */
    val shouldHideBottomNavigation: Boolean
        get() = state == SparkComposerState.COMPACT || state == SparkComposerState.EXPANDED

    val isExpandedSurface: Boolean
        get() = state == SparkComposerState.EXPANDED

    val isInteractiveEditing: Boolean
        get() = state == SparkComposerState.COMPACT || state == SparkComposerState.EXPANDED

    val isMiniIdle: Boolean
        get() = state == SparkComposerState.MINI

    /**
     * Activates editing from MINI (or interrupts an in-flight COLLAPSING).
     * Respects [SparkComposerConfig.EXPAND_TRIGGER]:
     * - FIRST_INPUT: enters COMPACT on focus if empty, EXPANDED if text/attachments/tool exist.
     * - FOCUS: enters EXPANDED immediately on focus.
     */
    fun activateFromMini(
        hasMultilineOrAttachments: Boolean = false,
        hasTypedText: Boolean = false,
        expandTrigger: ComposerExpandTrigger = SparkComposerConfig.EXPAND_TRIGGER
    ): Boolean {
        if (state == SparkComposerState.COMPACT || state == SparkComposerState.EXPANDED) {
            if (state == SparkComposerState.COMPACT &&
                (hasMultilineOrAttachments || (expandTrigger == ComposerExpandTrigger.FIRST_INPUT && hasTypedText) || expandTrigger == ComposerExpandTrigger.FOCUS)
            ) {
                state = SparkComposerState.EXPANDED
            }
            return false
        }
        collapseJob?.cancel()
        collapseJob = null
        val shouldExpandNow = expandTrigger == ComposerExpandTrigger.FOCUS ||
            hasMultilineOrAttachments ||
            (expandTrigger == ComposerExpandTrigger.FIRST_INPUT && hasTypedText)
        state = if (shouldExpandNow) {
            SparkComposerState.EXPANDED
        } else {
            SparkComposerState.COMPACT
        }
        return true
    }

    /**
     * Content-driven COMPACT <-> EXPANDED transitions based on actual text & layout metrics.
     * - Under [ComposerExpandTrigger.FIRST_INPUT], typing the first character morphs COMPACT -> EXPANDED;
     *   clearing back to empty returns EXPANDED -> COMPACT while focused (or MINI on blur).
     * - Under [ComposerExpandTrigger.FOCUS], stays EXPANDED while focused.
     */
    fun onContentMetricsChanged(
        lineCount: Int,
        hasNewline: Boolean,
        hasAttachmentsOrTool: Boolean,
        hasTypedText: Boolean = false,
        expandTrigger: ComposerExpandTrigger = SparkComposerConfig.EXPAND_TRIGGER
    ) {
        val safeLines = lineCount.coerceAtLeast(1)
        lastMeasuredLineCount = safeLines
        val needsExpanded = when (expandTrigger) {
            ComposerExpandTrigger.FOCUS -> true
            ComposerExpandTrigger.FIRST_INPUT ->
                hasTypedText || safeLines >= 2 || hasNewline || hasAttachmentsOrTool
        }

        when (state) {
            SparkComposerState.COMPACT -> {
                if (needsExpanded) {
                    state = SparkComposerState.EXPANDED
                }
            }
            SparkComposerState.EXPANDED -> {
                if (!needsExpanded && expandTrigger == ComposerExpandTrigger.FIRST_INPUT) {
                    state = SparkComposerState.COMPACT
                }
            }
            SparkComposerState.MINI, SparkComposerState.COLLAPSING -> {
                // Do not auto-expand while idle in MINI or intentionally COLLAPSING
            }
        }
    }

    /**
     * Triggers formal COLLAPSING -> MINI sequence while preserving unsent draft text.
     */
    fun beginCollapse(
        scope: CoroutineScope? = null,
        reduceMotion: Boolean = false,
        onHideKeyboard: () -> Unit = {},
        onSettledToMini: () -> Unit = {}
    ) {
        if (state == SparkComposerState.MINI) return

        collapseJob?.cancel()
        collapseJob = null

        onHideKeyboard()

        if (reduceMotion || scope == null || collapseDurationMs <= 0L) {
            state = SparkComposerState.MINI
            onSettledToMini()
            return
        }

        state = SparkComposerState.COLLAPSING
        collapseJob = scope.launch {
            delay(collapseDurationMs)
            if (state == SparkComposerState.COLLAPSING) {
                state = SparkComposerState.MINI
                onSettledToMini()
            }
        }
    }

    /**
     * Synchronizes with external focus loss (tap outside or IME Back).
     * Returns to State A (MINI) when blurred AND empty; stays EXPANDED if a draft exists.
     */
    fun onFocusLost(
        hasDraftOrAttachments: Boolean,
        scope: CoroutineScope? = null,
        reduceMotion: Boolean = false
    ) {
        if (state == SparkComposerState.COMPACT || state == SparkComposerState.EXPANDED) {
            if (!hasDraftOrAttachments) {
                beginCollapse(scope = scope, reduceMotion = reduceMotion)
            } else {
                // Preserve expanded card when draft text/attachments remain
                state = SparkComposerState.EXPANDED
            }
        }
    }

    /**
     * Guards against rapid double-send submissions.
     */
    fun tryBeginSubmit(canSubmit: Boolean): Boolean {
        if (!canSubmit || isSubmitting) return false
        isSubmitting = true
        return true
    }

    /**
     * Completes a submission attempt. Only collapses to MINI if [accepted] is true;
     * if [accepted] is false (network/validation failure), preserves draft and editing state!
     */
    fun finishSubmit(
        accepted: Boolean,
        scope: CoroutineScope? = null,
        reduceMotion: Boolean = false,
        onHideKeyboard: () -> Unit = {}
    ) {
        isSubmitting = false
        if (accepted) {
            beginCollapse(
                scope = scope,
                reduceMotion = reduceMotion,
                onHideKeyboard = onHideKeyboard
            )
        }
    }

    fun cancelPendingTransitions() {
        collapseJob?.cancel()
        collapseJob = null
    }

    companion object {
        const val DEFAULT_COLLAPSE_MS: Long = 210L

        val Saver: Saver<SparkComposerStateController, String> = Saver(
            save = { ctrl ->
                val stable = if (ctrl.state == SparkComposerState.COLLAPSING) {
                    SparkComposerState.MINI
                } else {
                    ctrl.state
                }
                stable.name
            },
            restore = { saved ->
                val parsed = runCatching { SparkComposerState.valueOf(saved) }
                    .getOrDefault(SparkComposerState.MINI)
                SparkComposerStateController(initialState = parsed)
            }
        )
    }
}

@Composable
fun rememberSparkComposerStateController(
    initialState: SparkComposerState = SparkComposerState.MINI
): SparkComposerStateController {
    return rememberSaveable(saver = SparkComposerStateController.Saver) {
        SparkComposerStateController(initialState = initialState)
    }
}

/**
 * Restrained neutral primary Send / Stop / Voice control for Spark Chat Experience 2.0.
 *
 * - Empty state: clean neutral Voice waveform circle + separate Mic dictation button.
 * - Non-empty state: smooth transition into restrained dark/light neutral Send circle
 *   (no colorful/neon send button, no competing duplicate controls).
 * - Generating state: crisp Stop square control.
 */
@Composable
fun SparkComposerSendControl(
    canSend: Boolean,
    isGenerating: Boolean,
    hasActiveInlineCodingTask: Boolean,
    isSubmitting: Boolean,
    isDark: Boolean,
    reduceMotion: Boolean,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit,
    onVoiceModeClick: () -> Unit,
    controlSize: androidx.compose.ui.unit.Dp = SparkComposerMetrics.ACTIVE_CONTROL_SIZE,
    modifier: Modifier = Modifier
) {
    val palette = remember(isDark) { SparkChatSurfacePalette.forTheme(isDark) }
    val showStop = isGenerating && !(canSend && hasActiveInlineCodingTask)
    val showSend = canSend && !showStop
    val isPrimaryActive = showSend || showStop

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val containerBg by animateColorAsState(
        targetValue = if (isPrimaryActive) palette.sendButtonBg else palette.controlSurface,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.ICON_MORPH_MS, reduceMotion),
        label = "composer_send_bg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isPrimaryActive) palette.sendButtonContent else palette.primaryText,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.ICON_MORPH_MS, reduceMotion),
        label = "composer_send_tint"
    )
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed && !reduceMotion -> 0.91f
            isPrimaryActive -> 1.0f
            else -> 0.98f
        },
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.PRESS_MS, reduceMotion),
        label = "composer_send_scale"
    )
    val sendMorphFraction by animateFloatAsState(
        targetValue = if (isPrimaryActive) 1f else 0f,
        animationSpec = SparkChatMotion.entranceSpec(SparkChatMotion.ICON_MORPH_MS, reduceMotion),
        label = "composer_voice_to_send_morph"
    )

    val label = when {
        showStop -> "Stop generating"
        showSend -> if (isSubmitting) "Sending message" else "Send message"
        else -> "Start voice conversation"
    }
    val tag = if (showStop) "chat_stop_button" else "chat_send_button"

    Box(
        modifier = modifier
            .size(controlSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (isSubmitting && showSend) 0.72f else 1f
            }
            .clip(CircleShape)
            .background(containerBg)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(
                enabled = !isSubmitting || showStop,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = {
                    when {
                        showStop -> onStopClick()
                        showSend -> onSendClick()
                        else -> onVoiceModeClick()
                    }
                }
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        when {
            showStop -> {
                Icon(
                    imageVector = SfChatIcons.StopBoldCute,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(14.dp)
                )
            }
            showSend -> {
                Icon(
                    imageVector = SfChatIcons.SendUpBoldCute,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier
                        .size(17.dp)
                        .graphicsLayer {
                            val p = sendMorphFraction.coerceIn(0f, 1f)
                            scaleX = 0.72f + 0.28f * p
                            scaleY = 0.72f + 0.28f * p
                            alpha = p
                        }
                )
            }
            else -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.graphicsLayer {
                        val p = (1f - sendMorphFraction).coerceIn(0f, 1f)
                        scaleX = 0.72f + 0.28f * p
                        scaleY = 0.72f + 0.28f * p
                        alpha = p
                    }
                ) {
                    listOf(5.dp, 11.dp, 14.dp, 9.dp, 5.dp).forEach { barHeight ->
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(barHeight)
                                .clip(CircleShape)
                                .background(iconTint)
                        )
                    }
                }
            }
        }
    }
}
