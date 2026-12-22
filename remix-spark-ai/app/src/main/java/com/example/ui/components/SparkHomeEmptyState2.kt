package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectEntity
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Mode keys for the Phase 2.1 Home Empty State mode chips.
 */
enum class SparkHomeQuickMode(
    val label: String,
    val composerPlaceholder: String
) {
    LEARN("Learn", "What do you want to learn?"),
    SPARK_PRO("Spark Pro", "Ask anything"),
    WEB_SEARCH("Web Search", "Search the web…")
}

@Immutable
data class SparkSlidingIndicatorTarget(
    val leftPx: Float,
    val widthPx: Float,
    val visible: Boolean
)

/**
 * Pure helper for Phase 2.1 greeting + placeholder + indicator geometry (unit-testable).
 */
object SparkHomeEmptyStatePolicy {
    const val SHOW_SUGGESTIONS: Boolean = true

    val defaultStarters: List<String> = listOf(
        "Summarize today’s top tech news",
        "Explain a tricky concept simply",
        "Draft a clear email reply"
    )

    fun timeOfDayGreeting(hourOfDay: Int, firstName: String): String {
        val cleanName = firstName.trim().takeIf { it.isNotEmpty() && !it.equals("Guest", ignoreCase = true) }
            ?: return "Hi"
        val salutation = when (hourOfDay) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            else -> "Good night"
        }
        return "$salutation, $cleanName"
    }

    fun resolveComposerPlaceholder(
        isLearnActive: Boolean,
        isWebSearchActive: Boolean,
        isSparkProExplicitlySelected: Boolean
    ): String = when {
        isLearnActive -> SparkHomeQuickMode.LEARN.composerPlaceholder
        isWebSearchActive -> SparkHomeQuickMode.WEB_SEARCH.composerPlaceholder
        isSparkProExplicitlySelected -> SparkHomeQuickMode.SPARK_PRO.composerPlaceholder
        else -> "Ask anything"
    }

    fun resolveActiveMode(
        isLearnActive: Boolean,
        isWebSearchActive: Boolean,
        isSparkProExplicitlySelected: Boolean
    ): SparkHomeQuickMode? = when {
        isLearnActive -> SparkHomeQuickMode.LEARN
        isWebSearchActive -> SparkHomeQuickMode.WEB_SEARCH
        isSparkProExplicitlySelected -> SparkHomeQuickMode.SPARK_PRO
        else -> null
    }
}

/** Quiet landing screen. Keep modes, pinned projects and starters in the Ideas sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkHomeEmptyState2(
    firstName: String,
    activeProjectName: String?,
    pinnedHomeProjects: List<ProjectEntity>,
    onOpenPinnedProject: (ProjectEntity) -> Unit,
    isDark: Boolean,
    isKeyboardOpen: Boolean,
    reduceMotion: Boolean,
    bottomNavClearanceDp: Dp,
    isLearnActive: Boolean,
    isSparkProActive: Boolean,
    isWebSearchActive: Boolean,
    onLearnClick: () -> Unit,
    onSparkProClick: () -> Unit,
    onWebSearchClick: () -> Unit,
    isExitingToConversation: Boolean = false,
    hasPlayedEntrance: Boolean = false,
    onMarkEntrancePlayed: () -> Unit = {},
    hasTypedText: Boolean = false,
    onSuggestionClick: (String) -> Unit = {},
    onEnterPrivateSession: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var ideasOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val palette = remember(isDark) { SparkChatColorTokens.resolve(isDark) }
    val greeting = remember(firstName) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        SparkHomeEmptyStatePolicy.timeOfDayGreeting(hour, firstName)
    }

    // One-shot staggered entrance (40 ms between greeting, headline, shortcuts); ZERO looping or tab-switch replay
    val skipEntrance = reduceMotion || hasPlayedEntrance
    val greetingAnim = remember { Animatable(if (skipEntrance) 1f else 0f) }
    val headlineAnim = remember { Animatable(if (skipEntrance) 1f else 0f) }
    val chipsAnim = remember { Animatable(if (skipEntrance) 1f else 0f) }

    // Smooth Home -> Conversation exit (greeting, headline and shortcuts fade + gently rise away while query flies)
    val exitProgress = remember { Animatable(if (isExitingToConversation) 1f else 0f) }
    LaunchedEffect(isExitingToConversation, reduceMotion) {
        if (isExitingToConversation) {
            if (reduceMotion) {
                exitProgress.snapTo(1f)
            } else {
                exitProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = SparkChatMotion.moveSpec(
                        durationMs = SparkChatMotion.WELCOME_EXIT_MS,
                        reduceMotion = false
                    )
                )
            }
        } else {
            exitProgress.snapTo(0f)
        }
    }

    LaunchedEffect(reduceMotion, hasPlayedEntrance) {
        if (reduceMotion || hasPlayedEntrance) {
            greetingAnim.snapTo(1f)
            headlineAnim.snapTo(1f)
            chipsAnim.snapTo(1f)
            if (!hasPlayedEntrance) {
                onMarkEntrancePlayed()
            }
        } else {
            val spec = SparkChatMotion.entranceSpec<Float>(240, reduceMotion = false)
            launch { greetingAnim.animateTo(1f, spec) }
            launch {
                delay(40L)
                headlineAnim.animateTo(1f, spec)
            }
            launch {
                delay(80L)
                chipsAnim.animateTo(1f, spec)
            }
            onMarkEntrancePlayed()
        }
    }

    val activeMode = SparkHomeEmptyStatePolicy.resolveActiveMode(
        isLearnActive = isLearnActive,
        isWebSearchActive = isWebSearchActive,
        isSparkProExplicitlySelected = isSparkProActive
    )

    // Smooth GPU-only keyboard lift (up to -24 dp) while keeping headline & primary greeting legible
    // and smoothly fading secondary suggestions/shortcuts when the keyboard is open or user starts typing.
    val showSecondaryContent = !isKeyboardOpen && !hasTypedText && !isExitingToConversation
    val keyboardLiftFraction by animateFloatAsState(
        targetValue = if (isKeyboardOpen) 1f else 0f,
        animationSpec = SparkChatMotion.moveSpec(SparkChatMotion.COMPOSER_MORPH_MS, reduceMotion),
        label = "home_keyboard_lift"
    )
    val secondaryAlpha by animateFloatAsState(
        targetValue = if (showSecondaryContent) 1f else 0f,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion),
        label = "home_secondary_alpha"
    )

    LaunchedEffect(showSecondaryContent) {
        if (!showSecondaryContent) ideasOpen = false
    }
    val bottomOpticalPadding = if (isKeyboardOpen) 70.dp else 80.dp + bottomNavClearanceDp

    Column(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val ex = exitProgress.value.coerceIn(0f, 1f)
                alpha = 1f - ex
                translationY = (-14.dp.toPx() * ex) - (24.dp.toPx() * keyboardLiftFraction)
                val s = 1f - 0.02f * ex
                scaleX = s
                scaleY = s
            }
            .padding(top = 64.dp, bottom = bottomOpticalPadding)
            .testTag("chat_home_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
            // 1. Muted time-based greeting (or active project context)
            Text(
                text = activeProjectName?.takeIf { it.isNotBlank() } ?: greeting,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 22.sp,
                lineHeight = 29.sp,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .graphicsLayer {
                        val p = greetingAnim.value.coerceIn(0f, 1f)
                        alpha = p
                        translationY = (1f - p) * 10.dp.toPx()
                    }
                    .testTag("chat_home_greeting")
            )

            Spacer(modifier = Modifier.height(6.dp))

            // 2. Crisp heading (FontWeight.Medium for calm editorial polish)
            Text(
                text = "What can I help with?",
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 20.sp,
                lineHeight = 27.sp,
                letterSpacing = (-0.5).sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .graphicsLayer {
                        val p = headlineAnim.value.coerceIn(0f, 1f)
                        alpha = p
                        translationY = (1f - p) * 10.dp.toPx()
                    }
                    .testTag("chat_home_heading")
            )

            if (showSecondaryContent && activeProjectName.isNullOrBlank()) {
                pinnedHomeProjects.firstOrNull()?.let { project ->
                    Spacer(Modifier.height(26.dp))
                    val shape = RoundedCornerShape(23.dp)
                    Box(Modifier.fillMaxWidth().graphicsLayer { alpha = chipsAnim.value }) {
                        for (layer in 2 downTo 1) {
                            Box(Modifier.padding(horizontal = (layer * 6).dp).fillMaxWidth()
                                .height((66 + layer * 5).dp).clip(shape).background(palette.surface)
                                .border(.8.dp, palette.hairline, shape))
                        }
                        Row(Modifier.fillMaxWidth().clip(shape).background(palette.surface)
                            .border(.8.dp, palette.hairline, shape)
                            .clickable { onOpenPinnedProject(project) }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                            Icon(com.example.ui.screens.projects.SparkProjectIconHelper.resolveVector(project.iconName),
                                null, Modifier.size(29.dp), tint = palette.accent)
                            Column {
                                Text(project.name, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(project.description.ifBlank { "Open pinned project" }, color = palette.textSecondary,
                                    fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            }
        }
        if (secondaryAlpha > 0.01f) {
            Row(
                modifier = Modifier
                    .padding(bottom = 5.dp)
                    .graphicsLayer {
                        val progress = chipsAnim.value
                        alpha = secondaryAlpha * progress
                        translationY = (1f - progress) * 8.dp.toPx()
                    }
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(Modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(22.dp))
                    .clickable(enabled = showSecondaryContent, role = Role.Button) {
                        SparkHaptics.tick(context)
                        ideasOpen = true
                    }
                    .padding(horizontal = 12.dp).testTag("chat_home_ideas"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Outlined.Lightbulb, null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                    Text("Ideas", fontFamily = InterFont, fontSize = 13.sp,
                        fontWeight = FontWeight.Medium, color = palette.textSecondary)
                }
                if (onEnterPrivateSession != null) {
                    Spacer(Modifier.size(width = 1.dp, height = 13.dp).background(palette.hairline))
                    Row(Modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(22.dp))
                        .clickable(enabled = showSecondaryContent, role = Role.Button) {
                            SparkHaptics.soft(context)
                            onEnterPrivateSession()
                        }
                        .padding(horizontal = 12.dp).testTag("home_private_session_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        SparkIncognitoIcon(tint = palette.textSecondary, size = 15.dp)
                        Text("Private Session", fontFamily = InterFont, fontSize = 13.sp,
                            fontWeight = FontWeight.Medium, color = palette.textSecondary)
                    }
                }
            }
        }
    }

    if (ideasOpen && showSecondaryContent) {
        ModalBottomSheet(
            onDismissRequest = { ideasOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.surface, contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Ideas", fontFamily = InterFont, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary)
                Spacer(Modifier.height(18.dp))
                SparkSlidingModeChipsRow(
                    activeMode = activeMode,
                    palette = palette,
                    reduceMotion = reduceMotion,
                    onSelectMode = { mode ->
                        SparkHaptics.tick(context)
                        when (mode) {
                            SparkHomeQuickMode.LEARN -> onLearnClick()
                            SparkHomeQuickMode.SPARK_PRO -> onSparkProClick()
                            SparkHomeQuickMode.WEB_SEARCH -> onWebSearchClick()
                        }
                    },
                    modifier = Modifier
                        .graphicsLayer {
                            val p = chipsAnim.value.coerceIn(0f, 1f)
                            alpha = p
                            translationY = (1f - p) * 10.dp.toPx()
                        }
                )
    
    
                if (SparkHomeEmptyStatePolicy.SHOW_SUGGESTIONS && secondaryAlpha > 0.01f) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .graphicsLayer { alpha = secondaryAlpha * chipsAnim.value.coerceIn(0f, 1f) }
                            .testTag("chat_home_suggestions_column"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SparkHomeEmptyStatePolicy.defaultStarters.forEachIndexed { idx, starter ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surface.copy(alpha = 0.85f))
                                    .border(0.75.dp, palette.hairline, RoundedCornerShape(14.dp))
                                    .clickable(
                                        enabled = showSecondaryContent,
                                        role = Role.Button,
                                        onClick = {
                                            SparkHaptics.tick(context)
                                            ideasOpen = false
                                            onSuggestionClick(starter)
                                        }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                                    .testTag("chat_home_starter_$idx"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Start
                            ) {
                                Text(
                                    text = starter,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 14.sp,
                                    color = palette.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
    
    
                if (pinnedHomeProjects.isNotEmpty() && secondaryAlpha > 0.01f) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .graphicsLayer { alpha = secondaryAlpha }
                            .horizontalAlphaEdgeFade(leftEdge = 12.dp, rightEdge = 20.dp)
                            .horizontalScroll(rememberScrollState())
                            .testTag("chat_home_pinned_projects_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pinnedHomeProjects.take(4).forEach { project ->
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.surfaceTint.copy(alpha = 0.72f))
                                    .border(0.75.dp, palette.hairline, RoundedCornerShape(999.dp))
                                    .clickable(
                                        enabled = showSecondaryContent,
                                        role = Role.Button,
                                        onClick = { ideasOpen = false; onOpenPinnedProject(project) }
                                    )
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = palette.iconMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = project.name,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    color = palette.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 128.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SparkSlidingModeChipsRow(
    activeMode: SparkHomeQuickMode?,
    palette: SparkChatColorTokens,
    reduceMotion: Boolean,
    onSelectMode: (SparkHomeQuickMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val chipBoundsPx = remember { mutableStateMapOf<SparkHomeQuickMode, Triple<Float, Float, Float>>() }
    val scrollState = rememberScrollState()

    val selectedBounds = activeMode?.let { chipBoundsPx[it] }
    val hasValidTarget = selectedBounds != null && selectedBounds.second > 0f

    // Snap cleanly on first appearance (null -> selected) so pill never flies in from x=0,
    // then glide smoothly across chips on subsequent mode switches over 280 ms emphasized-decelerate.
    val indicatorXAnim = remember { Animatable(0f) }
    val indicatorWAnim = remember { Animatable(0f) }
    var hadVisibleSelection by remember { mutableStateOf(false) }

    LaunchedEffect(activeMode, selectedBounds, reduceMotion) {
        if (selectedBounds != null && selectedBounds.second > 0f) {
            if (!hadVisibleSelection || reduceMotion) {
                indicatorXAnim.snapTo(selectedBounds.first)
                indicatorWAnim.snapTo(selectedBounds.second)
            } else {
                val spec = SparkChatMotion.entranceSpec<Float>(SparkChatMotion.CHIP_INDICATOR_MS, reduceMotion = false)
                launch { indicatorXAnim.animateTo(selectedBounds.first, spec) }
                launch { indicatorWAnim.animateTo(selectedBounds.second, spec) }
            }
            hadVisibleSelection = true
        } else {
            hadVisibleSelection = false
        }
    }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (hasValidTarget) 1f else 0f,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion),
        label = "home_chip_indicator_alpha"
    )
    val indicatorHeightDp = with(density) {
        (selectedBounds?.third ?: 0f).toDp().coerceAtLeast(40.dp)
    }

    val allowResearch = com.example.ui.navigation.LocalSparkAccess.current.allows(com.example.data.navigation.SparkPlace.RESEARCH)
    val chipItems = remember(allowResearch) {
        listOf(
            Triple(SparkHomeQuickMode.LEARN, Icons.Outlined.School, "home_mode_chip_learn"),
            Triple(SparkHomeQuickMode.SPARK_PRO, Icons.Outlined.AutoAwesome, "home_mode_chip_spark_pro"),
            Triple(SparkHomeQuickMode.WEB_SEARCH, Icons.Outlined.Language, "home_mode_chip_web_search")
        ).filter { allowResearch || it.first != SparkHomeQuickMode.WEB_SEARCH }
    }

    Box(
        modifier = modifier
            .horizontalAlphaEdgeFade(leftEdge = 12.dp, rightEdge = 16.dp)
            .horizontalScroll(scrollState)
            .testTag("chat_home_mode_chips_row"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.surfaceTint.copy(alpha = 0.62f))
                .border(0.75.dp, palette.hairline, RoundedCornerShape(999.dp))
                .padding(4.dp)
        ) {
            // Single shared-element sliding selection pill (slides X + width over 280 ms emphasized-decelerate, zero overshoot)
            val widthDp = with(density) { indicatorWAnim.value.toDp() }
            if (indicatorAlpha > 0.01f && widthDp > 0.dp) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(indicatorXAnim.value.roundToInt(), 0) }
                        .width(widthDp)
                        .height(indicatorHeightDp)
                        .graphicsLayer { alpha = indicatorAlpha }
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surface)
                        .border(0.85.dp, palette.composerBorder, RoundedCornerShape(999.dp))
                        .testTag("chat_home_sliding_indicator")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                chipItems.forEach { (mode, icon, tag) ->
                    val isSelected = activeMode == mode
                    SparkHomeModeChip(
                        label = mode.label,
                        icon = icon,
                        isSelected = isSelected,
                        palette = palette,
                        reduceMotion = reduceMotion,
                        testTag = tag,
                        onMeasured = { leftPx, widthPx, heightPx ->
                            val existing = chipBoundsPx[mode]
                            if (existing == null || existing.first != leftPx || existing.second != widthPx || existing.third != heightPx) {
                                chipBoundsPx[mode] = Triple(leftPx, widthPx, heightPx)
                            }
                        },
                        onClick = { onSelectMode(mode) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SparkHomeModeChip(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    palette: SparkChatColorTokens,
    reduceMotion: Boolean,
    testTag: String,
    onMeasured: (leftPx: Float, widthPx: Float, heightPx: Float) -> Unit,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.PRESS_MS, reduceMotion),
        label = "home_chip_press_$label"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) palette.textPrimary else palette.textSecondary,
        animationSpec = SparkChatMotion.microSpec(SparkChatMotion.TITLE_CROSSFADE_MS, reduceMotion),
        label = "home_chip_color_$label"
    )

    Row(
        modifier = Modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    onMeasured(
                        coords.positionInParent().x,
                        coords.size.width.toFloat(),
                        coords.size.height.toFloat()
                    )
                }
            }
            .heightIn(min = 40.dp)
            .defaultMinSize(minWidth = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Tab,
                onClick = onClick
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics { selected = isSelected }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 13.5.sp,
            color = contentColor,
            maxLines = 1
        )
    }
}
