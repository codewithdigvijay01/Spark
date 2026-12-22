package com.example.ui.screens.customize

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.memory.MemoryCategory
import com.example.data.memory.MemorySummaryManager
import com.example.data.memory.SparkMemory
import com.example.data.memory.SparkMemoryEngine
import com.example.ui.components.SparkBackButton
import com.example.ui.components.SparkIconButton
import com.example.ui.components.SparkSwitch
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.rememberIsReduceMotion
import kotlinx.coroutines.launch

@Composable
fun MemoryScreen(
    isGuest: Boolean,
    onBack: () -> Unit,
    onRequestGoogleSignIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberIsReduceMotion()

    val memories by SparkMemoryEngine.memories.collectAsStateWithLifecycle()
    val isPaused by SparkMemoryEngine.isMemoryPaused.collectAsStateWithLifecycle()
    val uiPrefs by UiPrefs.stateFlow.collectAsStateWithLifecycle()
    val summaryState by MemorySummaryManager.uiState.collectAsStateWithLifecycle()

    var showManageMemories by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var showAddOrEditDialog by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<SparkMemory?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    BackHandler {
        if (showManageMemories) {
            showManageMemories = false
        } else {
            onBack()
        }
    }

    LaunchedEffect(context, isGuest) {
        SparkMemoryEngine.ensureInitialized(context)
        if (!isGuest) {
            MemorySummaryManager.startObserving(context)
        }
    }

    LaunchedEffect(memories, isGuest) {
        if (!isGuest) {
            MemorySummaryManager.ensureSummaryUpToDate(
                context = context,
                memories = memories,
                forceRefresh = false
            )
        }
    }

    val isMemoryActive = uiPrefs.memoryEnabled && !isPaused
    val subtitleText = remember(memories.size, isMemoryActive, summaryState.summary?.updatedAt, summaryState.isRefreshing) {
        when {
            summaryState.isRefreshing -> "Refreshing summary..."
            !isMemoryActive -> "Memory is turned off"
            memories.isEmpty() -> "No memories yet"
            summaryState.summary != null -> MemorySummaryManager.formatRelativeUpdatedLabel(summaryState.summary?.updatedAt)
            else -> "${memories.size} saved"
        }
    }

    CustomizeFrameMonitorEffect()

    CustomizePredictiveBackWrapper(
        onBack = {
            if (showManageMemories) {
                showManageMemories = false
            } else {
                onBack()
            }
        }
    ) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CustomizeColors.GroupedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("memory_screen")
    ) {
        // Header bar: Back left, Bold title + subtitle center, ⋮ menu right
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            SparkBackButton(
                onClick = {
                    SparkHaptics.tick(context)
                    if (showManageMemories) {
                        showManageMemories = false
                    } else {
                        onBack()
                    }
                },
                contentDescription = if (showManageMemories) "Back to Memory" else "Back",
                testTag = "memory_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (showManageMemories) "Manage memories" else "Memory",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                        letterSpacing = (-0.25).sp,
                        color = CustomizeColors.PrimaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("memory_screen_title")
                )
                Text(
                    text = if (showManageMemories) {
                        "${memories.size} saved item${if (memories.size == 1) "" else "s"}"
                    } else {
                        subtitleText
                    },
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        color = CustomizeColors.SecondaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (showManageMemories) {
                SparkIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Add memory",
                    onClick = {
                        SparkHaptics.tick(context)
                        editingMemory = null
                        showAddOrEditDialog = true
                    },
                    enabled = !isGuest,
                    testTag = "memory_add_button",
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            } else {
                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                    SparkIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "Memory options",
                        onClick = {
                            SparkHaptics.tick(context)
                            showOverflowMenu = true
                        },
                        testTag = "memory_more_button"
                    )

                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        modifier = Modifier
                            .background(CustomizeColors.CardBg)
                            .border(0.75.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(16.dp))
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Refresh summary",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    color = if (memories.isNotEmpty() && !isGuest) {
                                        CustomizeColors.PrimaryText
                                    } else {
                                        CustomizeColors.SecondaryText
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    tint = CustomizeColors.PrimaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = memories.isNotEmpty() && !isGuest && !summaryState.isRefreshing,
                            onClick = {
                                showOverflowMenu = false
                                SparkHaptics.tick(context)
                                scope.launch {
                                    MemorySummaryManager.regenerateSummaryNow(context, memories)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Manage memories",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    color = CustomizeColors.PrimaryText
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Tune,
                                    contentDescription = null,
                                    tint = CustomizeColors.PrimaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                SparkHaptics.tick(context)
                                showManageMemories = true
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (isMemoryActive) "Turn off memory" else "Turn on memory",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    color = CustomizeColors.PrimaryText
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    if (isMemoryActive) Icons.Outlined.PauseCircle else Icons.Outlined.PlayCircle,
                                    contentDescription = null,
                                    tint = CustomizeColors.PrimaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                SparkHaptics.tick(context)
                                val nextActive = !isMemoryActive
                                UiPrefs.setMemoryEnabled(context, nextActive)
                                SparkMemoryEngine.setMemoryPaused(context, !nextActive)
                                statusBanner = if (nextActive) "Memory turned on" else "Memory turned off"
                            }
                        )
                        HorizontalDivider(color = CustomizeColors.HairlineBorder, thickness = 0.75.dp)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Delete all",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = if (memories.isNotEmpty() && !isGuest) Color(0xFFFF3B30) else CustomizeColors.SecondaryText
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFFF3B30),
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = memories.isNotEmpty() && !isGuest,
                            onClick = {
                                showOverflowMenu = false
                                SparkHaptics.warning(context)
                                showDeleteAllConfirm = true
                            }
                        )
                    }
                }
            }
        }

        AnimatedContent(
            targetState = showManageMemories,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                }
            },
            label = "memory_screen_mode_switch"
        ) { manageMode ->
            if (!manageMode) {
                MemorySummaryBody(
                    isGuest = isGuest,
                    isMemoryActive = isMemoryActive,
                    memories = memories,
                    summaryState = summaryState,
                    statusBanner = statusBanner,
                    onDismissStatus = { statusBanner = null },
                    onToggleMemory = { nextActive ->
                        SparkHaptics.tick(context)
                        UiPrefs.setMemoryEnabled(context, nextActive)
                        SparkMemoryEngine.setMemoryPaused(context, !nextActive)
                        statusBanner = if (nextActive) "Memory turned on" else "Memory turned off"
                    },
                    onTurnOnMemory = {
                        SparkHaptics.tick(context)
                        UiPrefs.setMemoryEnabled(context, true)
                        SparkMemoryEngine.setMemoryPaused(context, false)
                    },
                    onOpenManage = {
                        SparkHaptics.tick(context)
                        showManageMemories = true
                    },
                    onAddMemory = {
                        SparkHaptics.tick(context)
                        editingMemory = null
                        showAddOrEditDialog = true
                    },
                    onRequestGoogleSignIn = onRequestGoogleSignIn
                )
            } else {
                ManageMemoriesBody(
                    isGuest = isGuest,
                    memories = memories,
                    onEdit = { mem ->
                        editingMemory = mem
                        showAddOrEditDialog = true
                    },
                    onToggleActive = { mem ->
                        SparkHaptics.tick(context)
                        SparkMemoryEngine.toggleMemoryActive(context, mem.id)
                    },
                    onDelete = { mem ->
                        SparkHaptics.warning(context)
                        SparkMemoryEngine.deleteMemory(context, mem.id)
                    },
                    onAddNew = {
                        editingMemory = null
                        showAddOrEditDialog = true
                    },
                    onRequestGoogleSignIn = onRequestGoogleSignIn
                )
            }
        }
    }
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            containerColor = CustomizeColors.CardBg,
            title = {
                Text(
                    text = "Delete all memories?",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CustomizeColors.PrimaryText
                )
            },
            text = {
                Text(
                    text = "All saved facts and your memory summary will be permanently deleted from your account.",
                    fontFamily = InterFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = CustomizeColors.SecondaryText
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        SparkHaptics.warning(context)
                        SparkMemoryEngine.clearAllMemories(context)
                        statusBanner = "All memories deleted"
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFF3B30),
                        contentColor = Color.White
                    ),
                    shape = CircleShape,
                    modifier = Modifier.testTag("memory_delete_all_confirm")
                ) {
                    Text("Delete all", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text("Cancel", fontFamily = InterFont, color = CustomizeColors.PrimaryText)
                }
            }
        )
    }

    if (showAddOrEditDialog) {
        AddOrEditMemoryDialog(
            existing = editingMemory,
            onDismiss = { showAddOrEditDialog = false },
            onSave = { content, category ->
                if (editingMemory != null) {
                    SparkMemoryEngine.editMemory(context, editingMemory!!.id, content)
                } else {
                    val res = SparkMemoryEngine.addMemoryChecked(
                        context = context,
                        content = content,
                        category = category.displayName,
                        sourceChatTitle = "Added manually"
                    )
                    if (res.wasNewlySaved) {
                        statusBanner = "Added to memory"
                    }
                }
                showAddOrEditDialog = false
            }
        )
    }
}

@Composable
private fun MemorySummaryBody(
    isGuest: Boolean,
    isMemoryActive: Boolean,
    memories: List<SparkMemory>,
    summaryState: com.example.data.memory.MemorySummaryUiState,
    statusBanner: String?,
    onDismissStatus: () -> Unit,
    onToggleMemory: (Boolean) -> Unit,
    onTurnOnMemory: () -> Unit,
    onOpenManage: () -> Unit,
    onAddMemory: () -> Unit,
    onRequestGoogleSignIn: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!statusBanner.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CustomizeColors.CardBg)
                    .border(0.75.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusBanner,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    color = CustomizeColors.PrimaryText,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismissStatus, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = CustomizeColors.SecondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (isGuest) {
            MemorySurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Sign in to enable Memory",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = CustomizeColors.PrimaryText
                    )
                    Text(
                        text = "Your preferences, projects, and summary stay isolated to your Google account and follow you across devices.",
                        fontFamily = InterFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = CustomizeColors.SecondaryText
                    )
                    Button(
                        onClick = onRequestGoogleSignIn,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Sign in with Google", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            return@Column
        }

        CustomizeCard(
            rows = listOf {
                SparkSwitchRow(
                    title = "Spark Memory",
                    subtitle = if (isMemoryActive) {
                        "Remembers helpful facts across conversations"
                    } else {
                        "Off — zero memory extraction or recall"
                    },
                    checked = isMemoryActive,
                    onCheckedChange = onToggleMemory,
                    icon = Icons.Rounded.Psychology,
                    iconTint = CustomizeColors.IconMemory,
                    testTag = "memory_master_switch_row"
                )
            }
        )

        if (!isMemoryActive) {
            MemorySurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Memory is paused",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp,
                            color = CustomizeColors.PrimaryText
                        )
                        Text(
                            text = "Spark will not learn or use saved facts until you turn Memory back on.",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = CustomizeColors.SecondaryText
                        )
                    }
                    Button(
                        onClick = onTurnOnMemory,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Turn on", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    }
                }
            }
        }

        if (memories.isEmpty()) {
            // Clean empty state when nothing is saved yet
            MemorySurfaceCard(modifier = Modifier.testTag("memory_empty_state")) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(CustomizeColors.IconMemory.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = CustomizeColors.IconMemory,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = "No memories saved yet",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = CustomizeColors.PrimaryText
                    )
                    Text(
                        text = "As you chat, Spark naturally remembers your language style, preferences, interests, and ongoing projects. Passwords and secrets are never saved.",
                        fontFamily = InterFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = CustomizeColors.SecondaryText
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Button(
                        onClick = onAddMemory,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("memory_empty_add_button")
                    ) {
                        Text("Add a memory", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            var paragraphsRevealedOnce by remember { mutableStateOf(false) }
            LaunchedEffect(summaryState.summary) {
                if (summaryState.summary != null) {
                    kotlinx.coroutines.delay(550L)
                    paragraphsRevealedOnce = true
                }
            }

            if (summaryState.isLoading && summaryState.summary == null) {
                SlowNetworkSkeletonCard(
                    isLoading = true,
                    lineCount = 3
                )
                MemorySurfaceCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = CustomizeColors.PrimaryText
                        )
                        Text(
                            text = "Summarizing your memories…",
                            fontFamily = InterFont,
                            fontSize = 14.5.sp,
                            color = CustomizeColors.SecondaryText
                        )
                    }
                }
            }

            val summary = summaryState.summary
            // Bold "Overview" section (paragraph reveal 0)
            Text(
                text = "Overview",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    color = CustomizeColors.PrimaryText
                ),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .customizeParagraphRevealOnce(0, paragraphsRevealedOnce)
            )

            MemorySurfaceCard(
                modifier = Modifier
                    .customizeParagraphRevealOnce(0, paragraphsRevealedOnce)
                    .testTag("memory_overview_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = summary?.overview ?: "Spark currently stores ${memories.size} saved facts to tailor responses to your workflow.",
                        fontFamily = InterFont,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = CustomizeColors.PrimaryText
                    )
                    HorizontalDivider(color = CustomizeColors.HairlineBorder, thickness = 0.75.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenManage)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Manage ${memories.size} saved memories",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = CustomizeColors.SparkBlue
                        )
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            tint = CustomizeColors.SparkBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Topic sections generated from real saved memories (paragraphs reveal one by one, once)
            val sections = summary?.sections.orEmpty()
            sections.forEachIndexed { sectionIdx, section ->
                val revealIndex = (sectionIdx + 1).coerceAtMost(CustomizeMotionSpec.MAX_STAGGER_ITEMS - 1)
                Text(
                    text = section.title,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        lineHeight = 21.sp,
                        color = CustomizeColors.PrimaryText
                    ),
                    modifier = Modifier
                        .padding(start = 4.dp, top = 2.dp)
                        .customizeParagraphRevealOnce(revealIndex, paragraphsRevealedOnce)
                )

                MemorySurfaceCard(
                    modifier = Modifier.customizeParagraphRevealOnce(revealIndex, paragraphsRevealedOnce)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        section.bullets.forEach { bullet ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 8.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(CustomizeColors.PrimaryText)
                                )
                                Text(
                                    text = bullet,
                                    fontFamily = InterFont,
                                    fontSize = 14.5.sp,
                                    lineHeight = 21.sp,
                                    color = CustomizeColors.PrimaryText,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun ManageMemoriesBody(
    isGuest: Boolean,
    memories: List<SparkMemory>,
    onEdit: (SparkMemory) -> Unit,
    onToggleActive: (SparkMemory) -> Unit,
    onDelete: (SparkMemory) -> Unit,
    onAddNew: () -> Unit,
    onRequestGoogleSignIn: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(memories, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) memories
        else memories.filter {
            it.content.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true)
        }
    }

    if (isGuest) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
            MemorySurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Sign in to manage memories",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = CustomizeColors.PrimaryText
                    )
                    Button(
                        onClick = onRequestGoogleSignIn,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Sign in with Google", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text("Search memories", fontFamily = InterFont, fontSize = 14.sp, color = CustomizeColors.SecondaryText)
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = CustomizeColors.SecondaryText)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = CustomizeColors.SecondaryText)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = CustomizeColors.CardBg,
                unfocusedContainerColor = CustomizeColors.CardBg,
                focusedBorderColor = CustomizeColors.PrimaryText,
                unfocusedBorderColor = CustomizeColors.HairlineBorder,
                focusedTextColor = CustomizeColors.PrimaryText,
                unfocusedTextColor = CustomizeColors.PrimaryText
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 12.dp)
                .testTag("manage_memories_search")
        )

        if (filtered.isEmpty()) {
            MemorySurfaceCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (memories.isEmpty()) "No saved memories yet" else "No matching memories",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = CustomizeColors.PrimaryText
                    )
                    if (memories.isEmpty()) {
                        OutlinedButton(
                            onClick = onAddNew,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Add first memory", fontFamily = InterFont, color = CustomizeColors.PrimaryText)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.id }) { mem ->
                    MemorySurfaceCard(modifier = Modifier.testTag("memory_item_${mem.id}")) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(CustomizeColors.GroupedBg)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = mem.category,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 11.5.sp,
                                        color = CustomizeColors.SecondaryText
                                    )
                                }

                                SparkSwitch(
                                    checked = mem.isActive,
                                    onCheckedChange = { onToggleActive(mem) },
                                    contentDescription = if (mem.isActive) "Disable memory" else "Enable memory"
                                )
                            }

                            Text(
                                text = mem.content,
                                fontFamily = InterFont,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                color = if (mem.isActive) CustomizeColors.PrimaryText else CustomizeColors.SecondaryText
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = mem.sourceChatTitle.ifBlank { "Chat" },
                                    fontFamily = InterFont,
                                    fontSize = 12.sp,
                                    color = CustomizeColors.SecondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Row {
                                    IconButton(
                                        onClick = { onEdit(mem) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Edit,
                                            contentDescription = "Edit memory",
                                            tint = CustomizeColors.PrimaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDelete(mem) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete memory",
                                            tint = Color(0xFFFF3B30),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddOrEditMemoryDialog(
    existing: SparkMemory?,
    onDismiss: () -> Unit,
    onSave: (String, MemoryCategory) -> Unit
) {
    var content by remember { mutableStateOf(existing?.content.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CustomizeColors.CardBg,
        title = {
            Text(
                text = if (existing == null) "Add memory" else "Edit memory",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = CustomizeColors.PrimaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = content,
                    onValueChange = {
                        content = it.take(300)
                        errorText = null
                    },
                    placeholder = {
                        Text(
                            "e.g. Prefers concise bullet points in Hinglish",
                            fontFamily = InterFont,
                            fontSize = 13.5.sp,
                            color = CustomizeColors.SecondaryText
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CustomizeColors.GroupedBg,
                        unfocusedContainerColor = CustomizeColors.GroupedBg,
                        focusedBorderColor = CustomizeColors.PrimaryText,
                        unfocusedBorderColor = CustomizeColors.HairlineBorder,
                        focusedTextColor = CustomizeColors.PrimaryText,
                        unfocusedTextColor = CustomizeColors.PrimaryText
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText!!,
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = Color(0xFFFF3B30)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = content.trim()
                    when {
                        trimmed.length < 4 -> errorText = "Please enter a clear memory fact."
                        SparkMemoryEngine.isSensitiveMemoryTopic(trimmed) -> {
                            errorText = "Passwords, card numbers, PINs, and sensitive topics cannot be stored in Memory."
                        }
                        else -> onSave(trimmed, MemoryCategory.PREFERENCE)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CustomizeColors.PrimaryText,
                    contentColor = Color.White
                ),
                shape = CircleShape
            ) {
                Text("Save", fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", fontFamily = InterFont, color = CustomizeColors.PrimaryText)
            }
        }
    )
}

@Composable
private fun MemorySurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(CustomizeColors.CardBg, shape)
            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
            .padding(18.dp)
    ) {
        content()
    }
}
