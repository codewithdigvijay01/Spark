package com.example.ui.screens.main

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import kotlinx.coroutines.flow.distinctUntilChanged

private data class ResearchStarterItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val prompt: String,
    val icon: ImageVector,
    val accent: Color,
    val tool: SelectedTool? = null
)

/**
 * Dedicated Research destination (Tab 3 of the 4-tab floating navigation):
 * Connects directly to Spark's live web search, deep research sandbox, fact-check, and recent chat sessions.
 */
@Composable
fun SparkResearchTab(
    sessions: List<com.example.data.repository.FirestoreChatSession>,
    isActive: Boolean,
    onOpenSidebar: () -> Unit,
    onStartResearch: (prompt: String, tool: SelectedTool?) -> Unit,
    onOpenSession: (String) -> Unit,
    onScrollDirectionChanged: (Boolean) -> Unit,
    bottomNavClearanceDp: androidx.compose.ui.unit.Dp = 0.dp,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = onBack != null) {
        onBack?.invoke()
    }
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val isDark = tokens.isDark

    val bg = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    val surface = if (isDark) Color(0xFF141418) else Color(0xFFF6F7FA)
    val elevatedSurface = if (isDark) Color(0xFF1B1C22) else Color(0xFFFFFFFF)
    val border = if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE5E7EE)
    val primaryText = if (isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (isDark) Color(0xFF9498A6) else Color(0xFF666B78)

    var queryText by rememberSaveable { mutableStateOf("") }
    var deepModeEnabled by rememberSaveable { mutableStateOf(true) }

    val listState = rememberLazyListState()
    var prevIndex by remember { mutableIntStateOf(0) }
    var prevOffset by remember { mutableIntStateOf(0) }

    LaunchedEffect(listState, isActive) {
        if (!isActive) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (idx, off) ->
                val scrollingDown = idx > prevIndex || (idx == prevIndex && off > prevOffset + 12)
                val scrollingUp = idx < prevIndex || (idx == prevIndex && off < prevOffset - 12)
                if (scrollingDown && (idx > 0 || off > 24)) {
                    onScrollDirectionChanged(true)
                } else if (scrollingUp || (idx == 0 && off <= 8)) {
                    onScrollDirectionChanged(false)
                }
                prevIndex = idx
                prevOffset = off
            }
    }

    val starters = remember(isDark) {
        listOf(
            ResearchStarterItem(
                id = "deep_brief",
                title = "Deep web research",
                subtitle = "Multi-source brief with verified citations",
                prompt = "Research and compare the latest flagship smartphones in India under ₹60,000 with specs and verdict",
                icon = Icons.Outlined.Public,
                accent = if (isDark) Color(0xFF7DD3E8) else Color(0xFF0284C7),
                tool = SelectedTool(
                    id = "deep_research",
                    label = "Deep Research",
                    prompt = "Perform comprehensive web-backed research with structured takeaways and verified sources."
                )
            ),
            ResearchStarterItem(
                id = "compare",
                title = "Side-by-side comparison",
                subtitle = "Structured pros, cons and objective winner",
                prompt = "Compare MacBook Air M4 vs ThinkPad X1 Carbon for software development with pros, cons and prices",
                icon = Icons.Outlined.Balance,
                accent = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED),
                tool = SelectedTool(
                    id = "deep_research",
                    label = "Deep Research",
                    prompt = "Compare options objectively with clear criteria, trade-offs, and a clear recommendation."
                )
            ),
            ResearchStarterItem(
                id = "fact_check",
                title = "Truth & claim check",
                subtitle = "Verify claims directly against live sources",
                prompt = "Fact check the latest claims about solid-state EV batteries launching in 2026",
                icon = Icons.Outlined.FactCheck,
                accent = if (isDark) Color(0xFF6EE7B7) else Color(0xFF059669),
                tool = SelectedTool(
                    id = com.example.data.gemini.GeminiConstants.TOOL_ID_TRUTH_CHECK,
                    label = "Truth Check",
                    prompt = "Verify the claim using reliable live sources and state verdict clearly."
                )
            ),
            ResearchStarterItem(
                id = "summarize",
                title = "Summarize & synthesize",
                subtitle = "Key takeaways, numbers and clear TL;DR",
                prompt = "Summarize the key trends in AI mobile apps and on-device models this year",
                icon = Icons.Outlined.Summarize,
                accent = if (isDark) Color(0xFFFDBA8C) else Color(0xFFEA580C),
                tool = SelectedTool(
                    id = com.example.data.gemini.GeminiConstants.TOOL_ID_SUMMARIZE,
                    label = "Summarize",
                    prompt = "Synthesize the key points clearly with concise takeaways."
                )
            )
        )
    }

    val recentResearchSessions = remember(sessions) {
        sessions.take(6)
    }

    val submitResearch: () -> Unit = {
        val clean = queryText.trim()
        if (clean.isNotEmpty()) {
            SparkHaptics.tick(context)
            queryText = ""
            onStartResearch(
                clean,
                if (deepModeEnabled) {
                    SelectedTool(
                        id = "deep_research",
                        label = "Deep Research",
                        prompt = "Perform comprehensive web-backed research with structured takeaways and verified sources."
                    )
                } else {
                    null
                }
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .testTag("research_tab_screen")
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 12.dp,
                bottom = 36.dp + bottomNavClearanceDp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            item(key = "research_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(surface)
                                .border(0.85.dp, border, CircleShape)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    if (onBack != null) onBack() else onOpenSidebar()
                                }
                                .testTag(if (onBack != null) "research_back_button" else "research_sidebar_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (onBack != null) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Menu,
                                contentDescription = if (onBack != null) "Back" else "Open menu",
                                tint = primaryText,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Research",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 22.sp,
                                letterSpacing = (-0.4).sp,
                                color = primaryText
                            )
                            Text(
                                text = "Live web search with verified citations",
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryText
                            )
                        }
                    }

                    // Toggle between Deep Research and Quick Web Search
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (deepModeEnabled) {
                                    if (isDark) Color(0xFF1F2230) else Color(0xFFEEEBFA)
                                } else {
                                    surface
                                }
                            )
                            .border(
                                width = 0.85.dp,
                                color = if (deepModeEnabled) Color(0xFFA78BFA).copy(alpha = 0.45f) else border,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                deepModeEnabled = !deepModeEnabled
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("research_depth_toggle")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = if (deepModeEnabled) Color(0xFFA78BFA) else secondaryText,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (deepModeEnabled) "Deep" else "Quick",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = if (deepModeEnabled) primaryText else secondaryText
                            )
                        }
                    }
                }
            }

            // Direct Research Query Bar
            item(key = "research_search_bar") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (isDark) {
                                Brush.linearGradient(
                                    listOf(Color(0xFF16171E), Color(0xFF121319))
                                )
                            } else {
                                Brush.linearGradient(
                                    listOf(Color(0xFFFFFFFF), Color(0xFFF7F8FC))
                                )
                            }
                        )
                        .border(1.dp, border, RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("research_query_box")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 32.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (queryText.isEmpty()) {
                                Text(
                                    text = "Ask a topic to research across the web…",
                                    fontFamily = InterFont,
                                    fontSize = 15.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = queryText,
                                onValueChange = { queryText = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = InterFont,
                                    fontSize = 15.sp,
                                    color = primaryText
                                ),
                                cursorBrush = SolidColor(primaryText),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submitResearch() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("research_query_input")
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (queryText.isNotBlank()) {
                                        if (isDark) Color.White else Color(0xFF111216)
                                    } else {
                                        surface
                                    }
                                )
                                .clickable(enabled = queryText.isNotBlank(), onClick = submitResearch)
                                .testTag("research_submit_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Start research",
                                tint = if (queryText.isNotBlank()) {
                                    if (isDark) Color(0xFF111216) else Color.White
                                } else {
                                    secondaryText
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Research workflows
            item(key = "research_workflows_title") {
                Text(
                    text = "RESEARCH WORKFLOWS",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.8.sp,
                    color = secondaryText
                )
            }

            items(starters, key = { it.id }) { starter ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(elevatedSurface)
                        .border(0.85.dp, border, RoundedCornerShape(18.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            onStartResearch(starter.prompt, starter.tool)
                        }
                        .padding(horizontal = 14.dp, vertical = 13.dp)
                        .testTag("research_starter_${starter.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(starter.accent.copy(alpha = if (isDark) 0.16f else 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = starter.icon,
                            contentDescription = null,
                            tint = starter.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = starter.title,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = starter.subtitle,
                            fontFamily = InterFont,
                            fontSize = 12.5.sp,
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = secondaryText.copy(alpha = 0.75f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (recentResearchSessions.isNotEmpty()) {
                item(key = "research_recent_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "RECENT THREADS",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        letterSpacing = 0.8.sp,
                        color = secondaryText
                    )
                }
                items(recentResearchSessions, key = { "res_${it.id}" }) { session ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(surface)
                            .border(0.75.dp, border, RoundedCornerShape(16.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                onOpenSession(session.id)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("research_recent_${session.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = secondaryText,
                            modifier = Modifier.size(17.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.title.ifBlank { "Untitled thread" },
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (session.lastMessagePreview.isNotBlank()) {
                                Text(
                                    text = session.lastMessagePreview,
                                    fontFamily = InterFont,
                                    fontSize = 12.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
