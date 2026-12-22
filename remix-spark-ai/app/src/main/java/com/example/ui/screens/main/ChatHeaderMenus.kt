package com.example.ui.screens.main

import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.ui.theme.InterFont
import com.example.ui.theme.SparkTokens
import com.example.util.ResponseLength
import com.example.ui.theme.SparkStyle
import com.example.util.glassPress
import kotlin.math.max

@Composable
internal fun ChatTitlePopoverContent(
    tokens: SparkTokens,
    selectedModel: SparkAiModel = SparkAiModel.SPARK_PRO,
    reasoningIntensity: ReasoningIntensity = ReasoningIntensity.MEDIUM,
    isThinkHarderActive: Boolean = false,
    responseLength: ResponseLength = ResponseLength.BALANCED,
    showPersonaSection: Boolean = true,
    activePersonaName: String = "Default",
    activePersonaIconName: String = "spark",
    onSelectModel: (SparkAiModel) -> Unit = {},
    onSelectReasoningIntensity: (ReasoningIntensity) -> Unit = {},
    onSelectResponseLength: (ResponseLength) -> Unit = {},
    onOpenPersonaSheet: () -> Unit = {}
) {
    val reduced = com.example.util.UiPrefs.reduceMotionFlow.collectAsState().value
    // Compact Pure Light / Pure OLED Dark iOS glass popover palette
    val textPrimary = if (tokens.isDark) SparkStyle.Snow else SparkStyle.Ink
    val textSecondary = if (tokens.isDark) SparkStyle.Mist else SparkStyle.Muted
    val borderColor = if (tokens.isDark) SparkStyle.NightLine else SparkStyle.Line
    val secondaryBg = if (tokens.isDark) SparkStyle.NightTint else SparkStyle.Ivory
    val subtleSurface = if (tokens.isDark) SparkStyle.NightLine else SparkStyle.Tint
    val activeAccent = if (tokens.isDark) SparkStyle.Apricot else SparkStyle.CoralText

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 3.dp, vertical = 1.dp)
    ) {
        // A. COMPACT MODEL SECTION
        Text(
            text = "MODEL",
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.6.sp,
            color = textSecondary,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(secondaryBg)
                .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
        ) {
            SparkAiModel.entries.forEachIndexed { index, model ->
                val isSelected = model == selectedModel
                val fill = animateColorAsState(if (isSelected) subtleSurface else Color.Transparent,
                    if (reduced) snap() else tween(160), label = "Model selection")
                val modelSubtitle = when (model) {
                    SparkAiModel.SPARK_PRO -> "Detailed answers and analysis"
                    SparkAiModel.SPARK_CORE -> "Everyday questions"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .background(fill.value)
                        .semantics { selected = isSelected }
                        .glassPress(
                            pressedScale = 0.98f,
                            onClick = { onSelectModel(model) }
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("model_option_${model.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = model.displayName,
                            fontFamily = InterFont,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 13.sp,
                            color = textPrimary
                        )
                        Text(
                            text = modelSubtitle,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            color = textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (isSelected) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected model",
                            tint = activeAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                if (index < SparkAiModel.entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = borderColor,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // B. COMPACT REASONING SECTION (Low / Medium / High)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "REASONING",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
                color = textSecondary
            )
            Text(
                text = if (isThinkHarderActive) "THINK HARDER" else reasoningIntensity.label,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.5.sp,
                color = if (isThinkHarderActive) activeAccent else textPrimary
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(subtleSurface)
                .border(0.75.dp, borderColor, RoundedCornerShape(9.dp))
                .padding(2.dp)
                .testTag("reasoning_intensity_slider")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReasoningIntensity.entries.forEach { level ->
                    val isSelected = level == reasoningIntensity
                    val pillBg = if (isSelected) {
                        if (tokens.isDark) Color(0xFF141417) else Color(0xFFFFFFFF)
                    } else {
                        Color.Transparent
                    }
                    val pillBorder = if (isSelected) borderColor else Color.Transparent

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(27.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(pillBg)
                            .border(0.75.dp, pillBorder, RoundedCornerShape(7.dp))
                            .glassPress(
                                pressedScale = 0.96f,
                                onClick = { onSelectReasoningIntensity(level) }
                            )
                            .testTag("reasoning_level_${level.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = level.label,
                            fontFamily = InterFont,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = if (isSelected) textPrimary else textSecondary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // C. COMPACT RESPONSE LENGTH SECTION (Short / Balanced / Detailed)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "LENGTH",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
                color = textSecondary
            )
            Text(
                text = responseLength.label,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.5.sp,
                color = textPrimary
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(subtleSurface)
                .border(0.75.dp, borderColor, RoundedCornerShape(9.dp))
                .padding(2.dp)
                .testTag("response_length_selector")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ResponseLength.entries.forEach { lengthOption ->
                    val isSelected = lengthOption == responseLength
                    val pillBg = if (isSelected) {
                        if (tokens.isDark) Color(0xFF141417) else Color(0xFFFFFFFF)
                    } else {
                        Color.Transparent
                    }
                    val pillBorder = if (isSelected) borderColor else Color.Transparent

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(27.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(pillBg)
                            .border(0.75.dp, pillBorder, RoundedCornerShape(7.dp))
                            .glassPress(
                                pressedScale = 0.96f,
                                onClick = { onSelectResponseLength(lengthOption) }
                            )
                            .testTag("response_length_${lengthOption.storageKey}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lengthOption.label,
                            fontFamily = InterFont,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = if (isSelected) textPrimary else textSecondary
                        )
                    }
                }
            }
        }

        // D. COMPACT PERSONA SECTION
        if (showPersonaSection) {
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(secondaryBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                    .glassPress(
                        pressedScale = 0.98f,
                        onClick = onOpenPersonaSheet
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp)
                    .testTag("model_selector_persona_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = com.example.ui.components.personaIconForName(activePersonaIconName),
                        contentDescription = activePersonaName,
                        tint = textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = activePersonaName,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "Persona ›",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = textSecondary
                )
            }
        }
    }
}

@Composable
internal fun ChatTopOptionsPopoverContent(
    tokens: SparkTokens,
    showLockOption: Boolean = false,
    isChatLocked: Boolean = false,
    showPinOption: Boolean = false,
    isChatPinned: Boolean = false,
    onNewChat: () -> Unit,
    onPrivateSession: () -> Unit = {},
    onOpenWorkspaceHub: () -> Unit = {},
    onOpenPersonalizeHome: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onToggleLock: () -> Unit = {},
    onOpenArtifactsLibrary: () -> Unit = {},
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val textPrimary = if (tokens.isDark) SparkStyle.Snow else SparkStyle.Ink
    val iconMuted = if (tokens.isDark) Color(0xFF9A9AA3) else Color(0xFF52525B)
    val dividerColor = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFEAEAEF)
    val dangerRed = Color(0xFFDC2626)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        ChatPopoverRow(
            label = "New Chat",
            icon = SfChatIcons.Plus,
            textColor = textPrimary,
            iconTint = iconMuted,
            testTag = "top_options_new_chat",
            onClick = onNewChat
        )
        ChatPopoverRow(
            label = "Private Session",
            icon = Icons.Outlined.Lock,
            textColor = textPrimary,
            iconTint = iconMuted,
            testTag = "top_options_private_session",
            customIcon = {
                com.example.ui.components.SparkIncognitoIcon(
                    tint = iconMuted,
                    size = 17.dp
                )
            },
            onClick = onPrivateSession
        )
        ChatPopoverRow(
            label = "Workspace Hub",
            icon = Icons.Outlined.GridView,
            textColor = textPrimary,
            iconTint = iconMuted,
            testTag = "top_options_workspace_hub",
            onClick = onOpenWorkspaceHub
        )
        ChatPopoverRow(
            label = "Personalize Home",
            icon = Icons.Outlined.Tune,
            textColor = textPrimary,
            iconTint = iconMuted,
            testTag = "top_options_personalize_home",
            onClick = onOpenPersonalizeHome
        )
        if (showPinOption) {
            ChatPopoverRow(
                label = if (isChatPinned) "Unpin chat" else "Pin chat",
                icon = if (isChatPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                textColor = textPrimary,
                iconTint = if (isChatPinned) Color(0xFFF59E0B) else iconMuted,
                testTag = "top_options_toggle_pin",
                onClick = onTogglePin
            )
        }
        ChatPopoverRow(
            label = "Artifacts Library",
            icon = SfChatIcons.Doc,
            textColor = textPrimary,
            iconTint = iconMuted,
            testTag = "top_options_artifacts_library",
            onClick = onOpenArtifactsLibrary
        )
        if (showLockOption) {
            ChatPopoverRow(
                label = if (isChatLocked) "Unlock chat" else "Lock chat",
                icon = if (isChatLocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                textColor = textPrimary,
                iconTint = iconMuted,
                testTag = "top_options_toggle_lock",
                onClick = onToggleLock
            )
        }
        ChatPopoverRow(
            label = "Export",
            icon = SfChatIcons.Share,
            textColor = textPrimary,
            iconTint = iconMuted,
            testTag = "title_popover_export",
            onClick = onExport
        )
        HorizontalDivider(
            thickness = 0.5.dp,
            color = dividerColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
        ChatPopoverRow(
            label = "Delete",
            icon = SfChatIcons.Trash,
            textColor = dangerRed,
            iconTint = dangerRed,
            testTag = "title_popover_delete",
            onClick = onDelete
        )
    }
}

@Composable
internal fun ChatPopoverRow(
    label: String,
    icon: ImageVector,
    textColor: Color,
    iconTint: Color,
    testTag: String,
    iconContainerColor: Color = Color.Transparent,
    customIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .clip(RoundedCornerShape(13.dp))
            .glassPress(pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(iconContainerColor),
            contentAlignment = Alignment.Center
        ) {
            if (customIcon != null) {
                customIcon()
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
