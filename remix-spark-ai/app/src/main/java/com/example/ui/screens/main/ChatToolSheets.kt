package com.example.ui.screens.main

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gemini.GeminiConstants
import com.example.data.study.StudyDeckModel
import com.example.data.study.StudyNoteModel
import com.example.ui.components.FlashcardDeckSheet
import com.example.ui.components.GlassSheet
import com.example.ui.components.HomeworkSolverSheet
import com.example.ui.components.PromptWandSheet
import com.example.ui.components.QuizRunnerSheet
import com.example.ui.components.StudyNoteViewerSheet
import com.example.ui.components.VoiceNoteRecorderSheet
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics

@Stable
internal class ChatToolState {
    var showPromptWandSheet by mutableStateOf(false)
    var showVoiceNoteSheet by mutableStateOf(false)
    var showHomeworkSolverSheet by mutableStateOf(false)
    var showPluginPickerSheet by mutableStateOf(false)
    var installedPluginsForComposer by mutableStateOf<List<com.example.data.plugins.PluginRuntimeState>>(emptyList())
    var activeFlashcardDeck by mutableStateOf<StudyDeckModel?>(null)
    var activeQuizDeck by mutableStateOf<StudyDeckModel?>(null)
    var activeStudyNote by mutableStateOf<StudyNoteModel?>(null)
    var showNewFeaturesSheet by mutableStateOf(false)
    var showThinkHarderSheet by mutableStateOf(false)
    var showDeviceContextSheet by mutableStateOf(false)
    var availableProjectsForDeviceContext by mutableStateOf<List<com.example.data.local.ProjectEntity>>(emptyList())
}

@Composable
internal fun ChatToolState.ToolSheets(
    inputText: String,
    onInsertDraft: (String) -> Unit,
    onFocusComposer: () -> Unit,
    chatViewModel: ChatViewModel
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val selectedModel by chatViewModel.selectedModel.collectAsState()
    val thinkHarderState by com.example.data.context.SparkThinkHarderStore.state.collectAsState()
    val deviceContextState by com.example.data.context.DeviceContextManager.state.collectAsState()
    LaunchedEffect(showDeviceContextSheet) {
        if (showDeviceContextSheet) {
            availableProjectsForDeviceContext = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val uid = try {
                        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
                            ?: com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                    } catch (_: Exception) {
                        com.example.data.schedule.ScheduleRepository.GUEST_OWNER_ID
                    }
                    com.example.data.local.SparkDatabase.getInstance(context)
                        .projectsDao()
                        .getAllProjectsForUserOnce(uid)
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
    }
    if (showNewFeaturesSheet) {
        GlassSheet(
            visible = true,
            onDismiss = { showNewFeaturesSheet = false },
            isLightTheme = !tokens.isDark,
            sheetId = "chat_new_features_sheet",
            testTag = "chat_new_features_sheet"
        ) {
            SparkNewFeaturesSheetContent(
                tokens = tokens,
                hasDraftText = inputText.isNotBlank(),
                isThinkHarderEnabled = thinkHarderState.enabled,
                deviceContextCount = deviceContextState.items.size,
                onImprovePromptClick = {
                    SparkHaptics.tick(context)
                    showNewFeaturesSheet = false
                    showPromptWandSheet = true
                },
                onThinkHarderClick = {
                    SparkHaptics.tick(context)
                    showNewFeaturesSheet = false
                    showThinkHarderSheet = true
                },
                onCodingWorkspaceClick = {
                    SparkHaptics.tick(context)
                    showNewFeaturesSheet = false
                    onInsertDraft(inputText.ifBlank { "Build a " })
                    onFocusComposer()
                },
                onDeviceContextClick = {
                    SparkHaptics.tick(context)
                    showNewFeaturesSheet = false
                    showDeviceContextSheet = true
                },
                onHomeworkSolverClick = {
                    SparkHaptics.tick(context)
                    showNewFeaturesSheet = false
                    showHomeworkSolverSheet = true
                },
                onSelectSparkTool = { tool ->
                    SparkHaptics.tick(context)
                    showNewFeaturesSheet = false
                    chatViewModel.selectTool(tool)
                }
            )
        }
    }

    if (showThinkHarderSheet) {
        GlassSheet(
            visible = true,
            onDismiss = { showThinkHarderSheet = false },
            isLightTheme = !tokens.isDark,
            sheetId = "chat_think_harder_sheet",
            testTag = "chat_think_harder_sheet"
        ) {
            ThinkHarderConfigSheetContent(
                selectedModel = selectedModel,
                onDone = { showThinkHarderSheet = false },
                tokens = tokens
            )
        }
    }

    if (showDeviceContextSheet) {
        GlassSheet(
            visible = true,
            onDismiss = { showDeviceContextSheet = false },
            isLightTheme = !tokens.isDark,
            sheetId = "chat_device_context_sheet",
            testTag = "chat_device_context_sheet"
        ) {
            DeviceContextPermissionSheetContent(
                availableProjects = availableProjectsForDeviceContext,
                onDone = { showDeviceContextSheet = false },
                tokens = tokens
            )
        }
    }

    if (showPluginPickerSheet && com.example.ui.navigation.LocalSparkAccess.current.allows(com.example.data.navigation.SparkPlace.PLUGINS)) {
        GlassSheet(
            visible = true,
            onDismiss = { showPluginPickerSheet = false },
            isLightTheme = !tokens.isDark,
            sheetId = "chat_plugin_picker_sheet",
            testTag = "chat_plugin_picker_sheet"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Select Plugin for Chat",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = tokens.text
                )
                Text(
                    text = "Select an installed plugin or type @PluginName in the composer to invoke its skills and MCP tools.",
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = tokens.secondary
                )
                val readyList = installedPluginsForComposer.filter { it.isFullyInstalledAndReady }
                if (readyList.isEmpty()) {
                    Text(
                        text = "No active plugins installed yet. Open Plugins from the sidebar to install Skill, Tool, or Connected App plugins.",
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = tokens.secondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    readyList.forEach { pluginState ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF5F5F7))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    chatViewModel.selectTool(
                                        SelectedTool(
                                            id = "${com.example.data.plugins.PluginAgentBridge.TOOL_PREFIX_PLUGIN}${pluginState.pluginId}",
                                            label = "@${pluginState.name}",
                                            prompt = pluginState.spec.skills.firstOrNull()?.samplePrompt
                                                ?: "Use @${pluginState.name}"
                                        )
                                    )
                                    showPluginPickerSheet = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("composer_select_plugin_${pluginState.pluginId}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pluginState.name,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = tokens.text
                                )
                                Text(
                                    text = "${pluginState.registeredToolIds.size} tool(s) · v${pluginState.installedVersion ?: pluginState.spec.version}",
                                    fontFamily = InterFont,
                                    fontSize = 11.5.sp,
                                    color = tokens.secondary
                                )
                            }
                            Text(
                                text = "Use",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = tokens.accentStart
                            )
                        }
                    }
                }
            }
        }
    }
    if (showPromptWandSheet) {
        PromptWandSheet(
            originalDraft = inputText,
            onDismiss = { showPromptWandSheet = false },
            onApplyPrompt = { improved ->
                showPromptWandSheet = false
                onInsertDraft(improved)
            }
        )
    }

    // Suite 1 Part D: Voice Note Recorder Sheet
    if (showVoiceNoteSheet) {
        VoiceNoteRecorderSheet(
            onDismiss = { showVoiceNoteSheet = false },
            onVoiceNoteProcessed = { userLabel, aiResp, _ ->
                showVoiceNoteSheet = false
                chatViewModel.recordVoiceNoteResult(userLabel, aiResp, context)
            }
        )
    }

    // Suite 2 Part A: Step Reveal Homework Solver Sheet
    if (showHomeworkSolverSheet) {
        HomeworkSolverSheet(
            onDismiss = { showHomeworkSolverSheet = false },
            onSolutionReady = { userPrompt, payload ->
                showHomeworkSolverSheet = false
                chatViewModel.recordHomeworkSolution(userPrompt, payload, context)
            }
        )
    }

    // Suite 2 Part B: Flashcards Deck Sheet
    activeFlashcardDeck?.let { deck ->
        FlashcardDeckSheet(
            deck = deck,
            onDismiss = { activeFlashcardDeck = null },
            onDeckUpdated = { updated -> activeFlashcardDeck = updated }
        )
    }

    // Suite 2 Part B: Quiz Runner Sheet
    activeQuizDeck?.let { deck ->
        QuizRunnerSheet(
            deck = deck,
            onDismiss = { activeQuizDeck = null }
        )
    }

    // Suite 2 Part C: Structured Study Note Viewer Sheet
    activeStudyNote?.let { note ->
        StudyNoteViewerSheet(
            note = note,
            onDismiss = { activeStudyNote = null },
            onSavedToNotes = { saved ->
                activeStudyNote = saved
                chatViewModel.showStatusMessage("Saved to Study Notes")
            },
            onStatusToast = { msg -> chatViewModel.showStatusMessage(msg) }
        )
    }
}

@Composable
private fun SparkNewFeaturesSheetContent(
    tokens: SparkTokens,
    hasDraftText: Boolean,
    isThinkHarderEnabled: Boolean = false,
    deviceContextCount: Int = 0,
    onImprovePromptClick: () -> Unit,
    onThinkHarderClick: () -> Unit = {},
    onCodingWorkspaceClick: () -> Unit = {},
    onDeviceContextClick: () -> Unit = {},
    onHomeworkSolverClick: () -> Unit,
    onSelectSparkTool: (SelectedTool) -> Unit
) {
    val isDark = tokens.isDark
    val cardBg = if (isDark) Color.White.copy(alpha = 0.055f) else Color(0xFFF6F7FA)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE6E8F0)
    val violet = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
    val peach = if (isDark) Color(0xFFFDBA8C) else Color(0xFFEA580C)
    val cyan = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val emerald = if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "New Features",
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            color = tokens.text
        )
        Text(
            text = "Focused power tools for deeper reasoning, scoped device context, and live coding.",
            fontFamily = InterFont,
            fontSize = 12.5.sp,
            color = tokens.secondary
        )

        // 1. Improve Prompt
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(violet.copy(alpha = if (isDark) 0.14f else 0.09f))
                .border(0.9.dp, violet.copy(alpha = if (isDark) 0.34f else 0.24f), RoundedCornerShape(16.dp))
                .clickable(onClick = onImprovePromptClick)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("new_features_improve_prompt_item"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(violet.copy(alpha = if (isDark) 0.24f else 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = "Improve Prompt",
                    tint = violet,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Improve Prompt",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = tokens.text
                )
                Text(
                    text = if (hasDraftText) "Enhance your current draft for clearer, sharper results" else "Rewrite & sharpen any prompt before sending",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = tokens.secondary
                )
            }
        }

        // 2. Think Harder (Part 9)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isThinkHarderEnabled) violet.copy(alpha = if (isDark) 0.16f else 0.10f) else cardBg)
                .border(
                    0.85.dp,
                    if (isThinkHarderEnabled) violet.copy(alpha = 0.45f) else cardBorder,
                    RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onThinkHarderClick)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("new_features_think_harder_item"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(violet.copy(alpha = if (isDark) 0.20f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Psychology,
                    contentDescription = "Think Harder",
                    tint = violet,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Think Harder",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = tokens.text
                )
                Text(
                    text = "Deeper structured reasoning • Persistent or single-message",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = tokens.secondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isThinkHarderEnabled) violet else cardBorder)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (isThinkHarderEnabled) "Active" else "Off",
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isThinkHarderEnabled) Color.White else tokens.secondary
                )
            }
        }

        // 3. Coding Workspace (Part 11 & 12)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(0.85.dp, cardBorder, RoundedCornerShape(16.dp))
                .clickable(onClick = onCodingWorkspaceClick)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("new_features_coding_workspace_item"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(emerald.copy(alpha = if (isDark) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = "Coding Workspace",
                    tint = emerald,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Inline Vibe Coding",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = tokens.text
                )
                Text(
                    text = "Auto-detected directly inside Chat with live preview & ZIP export",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = tokens.secondary
                )
            }
        }

        // 4. Device Context (Part 10)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (deviceContextCount > 0) cyan.copy(alpha = if (isDark) 0.14f else 0.09f) else cardBg)
                .border(
                    0.85.dp,
                    if (deviceContextCount > 0) cyan.copy(alpha = 0.42f) else cardBorder,
                    RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onDeviceContextClick)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("new_features_device_context_item"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(cyan.copy(alpha = if (isDark) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhoneAndroid,
                    contentDescription = "Device Context",
                    tint = cyan,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Device Context",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = tokens.text
                )
                Text(
                    text = if (deviceContextCount > 0) {
                        "$deviceContextCount explicitly shared source${if (deviceContextCount == 1) "" else "s"} • Independent from Web Search"
                    } else {
                        "Explicitly share selected files, photos, projects or contacts"
                    },
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = tokens.secondary
                )
            }
            if (deviceContextCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(cyan)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "$deviceContextCount",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // Additional working Spark tools
        val secondaryTools = remember(isDark) {
            listOf(
                Triple(
                    "Homework Solver",
                    "Step-by-step explanations with formulas & checks",
                    peach
                ),
                Triple(
                    "Truth Check",
                    "Verify claims with live multi-source evidence",
                    emerald
                ),
                Triple(
                    "Deep Research",
                    "Comprehensive web-backed brief with citations",
                    cyan
                )
            )
        }
        val allowResearch = com.example.ui.navigation.LocalSparkAccess.current.allows(com.example.data.navigation.SparkPlace.RESEARCH)
        secondaryTools.forEachIndexed { idx, (title, subtitle, accent) ->
            if (idx > 0 && !allowResearch) return@forEachIndexed
            val icon = when (idx) {
                0 -> Icons.Outlined.Lightbulb
                1 -> Icons.Outlined.VerifiedUser
                else -> Icons.Outlined.Language
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(cardBg)
                    .border(0.75.dp, cardBorder, RoundedCornerShape(15.dp))
                    .clickable {
                        when (idx) {
                            0 -> onHomeworkSolverClick()
                            1 -> onSelectSparkTool(
                                SelectedTool(
                                    id = com.example.data.gemini.GeminiConstants.TOOL_ID_TRUTH_CHECK,
                                    label = "Truth Check",
                                    prompt = "Verify claims using reliable sources and provide a clear verdict."
                                )
                            )
                            else -> onSelectSparkTool(
                                SelectedTool(
                                    id = "deep_research",
                                    label = "Deep Research",
                                    prompt = "Run deep web-backed research with structured findings and citations."
                                )
                            )
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp)
                    .testTag("new_features_tool_$idx"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = if (isDark) 0.16f else 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = tokens.text
                    )
                    Text(
                        text = subtitle,
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = tokens.secondary
                    )
                }
            }
        }
    }
}
