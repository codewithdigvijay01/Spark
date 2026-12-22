package com.example.ui.screens.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.SparkChartFromTableUtil
import com.example.data.chat.output.SparkChartPayload
import com.example.data.customize.SparkModesManager
import com.example.ui.components.SparkChatColorTokens
import com.example.ui.components.SparkChatMotion
import com.example.ui.screens.main.output.SparkOfflineChartItDialog
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val imageRatios = listOf("1:1", "3:4", "4:3", "9:16", "16:9")

internal val SelectedTool.isComposerImageTool: Boolean
    get() = id == "image_generator" || label.contains("Image", ignoreCase = true)

internal val SelectedTool.composerImageRatio: String
    get() = prompt.takeIf { it in imageRatios } ?: "1:1"

@Composable
internal fun ComposerActiveMode(chatColorTokens: SparkChatColorTokens) {
    val modeContext = LocalContext.current
    val modeScope = rememberCoroutineScope()
    LaunchedEffect(modeContext) {
        SparkModesManager.initializeIfNeeded(modeContext)
    }
    val activeModeState by SparkModesManager.activeState.collectAsState()
    val activeMode = activeModeState.activeMode
    if (activeMode != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val timerStr = activeModeState.formattedRemainingTimer()
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (chatColorTokens.isDark) Color(0xFF18181C) else Color(0xFFF0F6FF))
                    .border(
                        width = 1.dp,
                        color = chatColorTokens.accent.copy(alpha = 0.42f),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                    .testTag("chat_active_mode_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF16A34A))
                )
                Text(
                    text = buildString {
                        append("${activeMode.name} Mode")
                        if (timerStr != null) append(" · $timerStr")
                    },
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = chatColorTokens.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (chatColorTokens.isDark) Color.White else Color(0xFF0A0A0D))
                        .clickable {
                            SparkHaptics.tick(modeContext)
                            modeScope.launch {
                                SparkModesManager.endActiveMode(modeContext)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("chat_end_active_mode_button")
                ) {
                    Text(
                        text = "End mode",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = if (chatColorTokens.isDark) Color(0xFF0A0A0D) else Color.White
                    )
                }
            }
        }
    }
}

@Composable
internal fun ComposerOfflineChart(inputText: String, chatColorTokens: SparkChatColorTokens) {
    val modeContext = LocalContext.current
    // Key each result to its draft so a previous chart cannot appear while a new paste is parsed.
    val pastedCsvChart = if (
        inputText.length >= 16 && inputText.contains('\n') &&
        (inputText.contains(',') || inputText.contains('\t'))
    ) {
        val chart = remember(inputText) { mutableStateOf<SparkChartPayload?>(null) }
        LaunchedEffect(inputText) {
            chart.value = withContext(Dispatchers.Default) {
                SparkChartFromTableUtil.parseCsvToChart(inputText)
            }
        }
        chart.value
    } else null
    var openOfflineCsvChart by remember { mutableStateOf<SparkChartPayload?>(null) }
    if (pastedCsvChart != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Start
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(chatColorTokens.accent.copy(alpha = 0.14f))
                    .border(0.75.dp, chatColorTokens.accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                    .clickable {
                        SparkHaptics.tick(modeContext)
                        openOfflineCsvChart = pastedCsvChart
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("composer_csv_chart_it_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = chatColorTokens.accent,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Chart it (offline · ${pastedCsvChart.labels.size} rows)",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = chatColorTokens.accent
                )
            }
        }
    }
    openOfflineCsvChart?.let { csvPayload ->
        SparkOfflineChartItDialog(
            initialPayload = csvPayload,
            isLightTheme = !chatColorTokens.isDark,
            onDismiss = { openOfflineCsvChart = null },
            onToast = {}
        )
    }
}

@Composable
internal fun ColumnScope.ComposerModeTag(
    chatColorTokens: SparkChatColorTokens,
    isWebSearchEnabled: Boolean,
    isSparkProModeTagActive: Boolean,
    reduceMotion: Boolean,
    onToggleWebSearch: () -> Unit,
    onClearSparkProModeTag: () -> Unit
) {
    val activeHomeModeTag = when {
        isWebSearchEnabled -> "Web Search"
        isSparkProModeTagActive -> "Spark Pro"
        else -> null
    }
    AnimatedVisibility(
        visible = activeHomeModeTag != null,
        enter = expandVertically(
            SparkChatMotion.entranceSpec(
                SparkChatMotion.MODE_TAG_SLIDE_MS,
                reduceMotion
            )
        ) + fadeIn(
            SparkChatMotion.microSpec(
                SparkChatMotion.TITLE_CROSSFADE_MS,
                reduceMotion
            )
        ),
        exit = shrinkVertically(
            SparkChatMotion.moveSpec(
                SparkChatMotion.POPUP_EXIT_MS,
                reduceMotion
            )
        ) + fadeOut(
            SparkChatMotion.microSpec(
                SparkChatMotion.POPUP_EXIT_MS,
                reduceMotion
            )
        )
    ) {
        activeHomeModeTag?.let { tagLabel ->
            Row(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(chatColorTokens.surfaceTint)
                    .border(0.75.dp, chatColorTokens.hairline, RoundedCornerShape(999.dp))
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            if (tagLabel == "Web Search") onToggleWebSearch()
                            else onClearSparkProModeTag()
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("chat_composer_active_mode_tag"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = tagLabel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = chatColorTokens.textPrimary
                )
                Icon(
                    imageVector = SfChatIcons.Xmark,
                    contentDescription = "Clear $tagLabel mode",
                    tint = chatColorTokens.textSecondary,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
internal fun ComposerEditingBanner(chatColorTokens: SparkChatColorTokens, onCancelEditing: () -> Unit) {
    val innerChipShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(innerChipShape)
            .background(if (chatColorTokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF5F5F7))
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag("editing_message_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = SfChatIcons.Pencil,
                contentDescription = null,
                tint = chatColorTokens.textPrimary,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Editing message",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = chatColorTokens.textPrimary
            )
        }
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .clickable(onClick = onCancelEditing)
                .testTag("cancel_edit_message_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SfChatIcons.Xmark,
                contentDescription = "Cancel editing",
                tint = chatColorTokens.textSecondary,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
internal fun ComposerLinkChip(chatColorTokens: SparkChatColorTokens, onReadLinkClick: () -> Unit) {
    val innerChipShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .clip(innerChipShape)
            .background(if (chatColorTokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFF5F5F7))
            .border(1.dp, chatColorTokens.composerBorder, innerChipShape)
            .clickable(onClick = onReadLinkClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag("read_this_link_chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = SfChatIcons.GlobeFilled,
            contentDescription = "Read this link",
            tint = chatColorTokens.textPrimary,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "Read this link",
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = chatColorTokens.textPrimary
        )
    }
}

@Composable
internal fun ComposerToolChips(
    tool: SelectedTool,
    chatColorTokens: SparkChatColorTokens,
    onClearTool: () -> Unit,
    onUpdateTool: (SelectedTool) -> Unit
) {
    val innerChipShape = RoundedCornerShape(14.dp)
    val isImageTool = tool.isComposerImageTool
    Row(
        modifier = Modifier
            .clip(innerChipShape)
            .background(
                if (chatColorTokens.isDark) Color.White.copy(alpha = 0.10f)
                else Color(0xFFF5F5F7)
            )
            .border(
                1.dp,
                chatColorTokens.composerBorder,
                innerChipShape
            )
            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            .testTag("chat_selected_tool_chip"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isImageTool) {
            Icon(
                imageVector = SfChatIcons.Photo,
                contentDescription = null,
                tint = chatColorTokens.textPrimary,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
            text = tool.label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = chatColorTokens.textPrimary
        )
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .clickable(onClick = onClearTool)
                .testTag("chat_clear_tool_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SfChatIcons.Xmark,
                contentDescription = "Clear tool",
                tint = chatColorTokens.textSecondary,
                modifier = Modifier.size(12.dp)
            )
        }
    }

    // Format (Aspect Ratio) selector pills right beside Create Image chip
    if (isImageTool) {
        val currentRatio = tool.composerImageRatio
        imageRatios.forEach { ratio ->
            val isSelectedRatio = ratio == currentRatio
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSelectedRatio) chatColorTokens.textPrimary
                        else if (chatColorTokens.isDark) Color.White.copy(alpha = 0.08f)
                        else Color(0xFFF5F5F7)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isSelectedRatio) chatColorTokens.textPrimary else chatColorTokens.composerBorder,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        onUpdateTool(tool.copy(prompt = ratio))
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
                    .testTag("chat_create_image_format_$ratio"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ratio,
                    fontFamily = InterFont,
                    fontWeight = if (isSelectedRatio) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = if (isSelectedRatio) chatColorTokens.surface else chatColorTokens.textSecondary
                )
            }
        }
    }
}
