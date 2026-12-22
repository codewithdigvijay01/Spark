package com.example.ui.screens.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.LocalSparkTypography
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlinx.coroutines.launch

data class SparkPromptTemplate(
    val id: String,
    val category: String,
    val title: String,
    val prompt: String
)

private val DEFAULT_PROMPT_LIBRARY = listOf(
    SparkPromptTemplate(
        id = "brief_decision",
        category = "Productivity",
        title = "Decision Brief",
        prompt = "Compare these options in a concise decision matrix with trade-offs and a clear recommendation:"
    ),
    SparkPromptTemplate(
        id = "code_review",
        category = "Engineering",
        title = "Production Code Review",
        prompt = "Review the following code for edge cases, performance bottlenecks, concurrency bugs, and clean refactoring suggestions:"
    ),
    SparkPromptTemplate(
        id = "study_explain",
        category = "Learning",
        title = "Explain Clearly + Examples",
        prompt = "Explain this concept in simple structured steps with a real-world analogy and 3 quick practice questions:"
    ),
    SparkPromptTemplate(
        id = "hindi_summary",
        category = "Bilingual",
        title = "Hinglish / Hindi Summary",
        prompt = "Summarize the key points clearly in Hinglish with actionable bullet takeaways:"
    ),
    SparkPromptTemplate(
        id = "meeting_notes",
        category = "Work",
        title = "Action Items from Notes",
        prompt = "Extract owners, deadlines, decisions, and open risks from these meeting notes:"
    )
)

@Composable
fun PromptLibraryScreen(
    onBack: () -> Unit,
    onUsePrompt: (String) -> Unit,
    tokens: SparkTokens = LocalSparkTokens.current,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val typo = LocalSparkTypography.current
    val bgColor = if (tokens.isDark) Color(0xFF000000) else Color(0xFFF6F7F9)
    val cardColor = if (tokens.isDark) Color(0xFF141417) else Color(0xFFFFFFFF)
    val borderColor = if (tokens.isDark) Color(0xFF26262E) else Color(0xFFE5E7EE)
    val accentColor = accent.fillColor(tokens.isDark)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .testTag("prompt_library_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                SparkHaptics.tick(context)
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = tokens.text)
            }
            Column {
                Text("Prompt Library", style = typo.sectionHeading, color = tokens.text)
                Text("Tap any template to start in Chat", style = typo.uiSecondary, color = tokens.secondary)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(DEFAULT_PROMPT_LIBRARY, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            onUsePrompt(item.prompt)
                        }
                        .padding(14.dp)
                        .testTag("prompt_template_${item.id}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.title, style = typo.uiBody, fontWeight = FontWeight.SemiBold, color = tokens.text)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentColor.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(item.category, style = typo.uiLabel, color = accentColor)
                        }
                    }
                    Text(item.prompt, style = typo.uiSecondary, color = tokens.secondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun SavedSnippetsScreen(
    onBack: () -> Unit,
    onInsertIntoChat: (String) -> Unit,
    tokens: SparkTokens = LocalSparkTokens.current,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val accent = LocalSparkAccent.current
    val typo = LocalSparkTypography.current
    val bookmarks by UiPrefs.bookmarksFlow.collectAsState()

    val bgColor = if (tokens.isDark) Color(0xFF000000) else Color(0xFFF6F7F9)
    val cardColor = if (tokens.isDark) Color(0xFF141417) else Color(0xFFFFFFFF)
    val borderColor = if (tokens.isDark) Color(0xFF26262E) else Color(0xFFE5E7EE)
    val accentColor = accent.fillColor(tokens.isDark)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .testTag("saved_snippets_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                SparkHaptics.tick(context)
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = tokens.text)
            }
            Column {
                Text("Saved Snippets", style = typo.sectionHeading, color = tokens.text)
                Text("${bookmarks.size} saved responses", style = typo.uiSecondary, color = tokens.secondary)
            }
        }

        if (bookmarks.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardColor)
                    .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, tint = tokens.tertiary, modifier = Modifier.size(30.dp))
                Text("No saved snippets yet", style = typo.subHeading, color = tokens.text)
                Text("Bookmark any AI response in Chat to keep reusable snippets here.", style = typo.uiSecondary, color = tokens.secondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(bookmarks, key = { it.messageId }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardColor)
                            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.text,
                            style = typo.aiResponseBody,
                            color = tokens.text,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accentColor.copy(alpha = 0.14f))
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        onInsertIntoChat(item.text)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = "Use in chat", tint = accentColor, modifier = Modifier.size(14.dp))
                                Text("Use in Chat", style = typo.uiLabel, color = accentColor)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (tokens.isDark) Color(0xFF1F2026) else Color(0xFFF1F2F6))
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        clipboard.setText(AnnotatedString(item.text))
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", tint = tokens.text, modifier = Modifier.size(14.dp))
                                Text("Copy", style = typo.uiLabel, color = tokens.text)
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove snippet",
                                tint = tokens.secondary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        scope.launch { UiPrefs.removeBookmark(context, item.messageId) }
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}
