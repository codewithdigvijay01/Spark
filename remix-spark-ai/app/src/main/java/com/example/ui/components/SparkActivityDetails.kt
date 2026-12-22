package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SparkStyle

/** A single scrollable, full-width record of the current run. No model-generated narration. */
@Composable
internal fun SparkActivityPlanSheetContent(
    presentation: SparkActivityPresentation,
    palette: SparkChatColorTokens,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = if (palette.isDark) SparkStyle.Apricot else SparkStyle.CoralText
    @Composable
    fun heading(title: String) {
        Text(title, style = SparkStyle.row, fontWeight = FontWeight.SemiBold, color = palette.textPrimary,
            modifier = Modifier.padding(top = 16.dp, bottom = 3.dp).semantics { heading() })
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().testTag("spark_activity_timeline_expanded")) {
        Row(Modifier.padding(start = 21.dp, end = 10.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (presentation.hasWebEvidence) "Web activity" else "Response activity",
                    style = SparkStyle.title, color = palette.textPrimary)
                Text(if (presentation.isRunning) presentation.liveActionLabel else presentation.collapsedSummaryLabel,
                    style = SparkStyle.hint, color = palette.textSecondary)
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close activity", tint = palette.textPrimary) }
        }
        HorizontalDivider(color = palette.hairline)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (presentation.queries.isNotEmpty()) {
                item { heading("Searches") }
                itemsIndexed(presentation.queries, key = { index, _ -> "query$index" }) { index, query ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Search, null, tint = accent, modifier = Modifier.size(20.dp))
                        Text(query, style = SparkStyle.row, color = palette.textPrimary, modifier = Modifier.testTag("search_query_$index"))
                    }
                }
            }
            if (presentation.steps.isNotEmpty()) {
                item { heading("Activity") }
                itemsIndexed(presentation.steps, key = { index, _ -> "activity$index" }) { _, step ->
                    val icon = when {
                        step.isCompleted -> Icons.Outlined.CheckCircle
                        step.isFailed -> Icons.Outlined.ErrorOutline
                        step.isActive -> Icons.Outlined.Timelapse
                        else -> Icons.Outlined.Circle
                    }
                    val status = when {
                        step.isCompleted -> "Completed"
                        step.isFailed -> "Failed"
                        step.isActive -> "In progress"
                        else -> "Unconfirmed"
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(icon, status, tint = when {
                            step.isFailed -> MaterialTheme.colorScheme.error
                            step.isActive -> accent
                            else -> palette.iconMuted
                        }, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(step.narration, style = SparkStyle.row, color = palette.textPrimary)
                            step.detail?.let { Text(it, style = SparkStyle.hint, color = palette.textSecondary) }
                        }
                    }
                }
            }
            if (presentation.sources.isNotEmpty()) {
                item {
                    heading("Sources")
                    val readCount = presentation.sources.count { it.pageRead }
                    Text("$readCount of ${presentation.sources.size} pages read by Spark. Other links came from search or the model provider.",
                        style = SparkStyle.hint, color = palette.textSecondary)
                }
                itemsIndexed(presentation.sources, key = { index, _ -> "source$index" }) { index, source ->
                    Row(Modifier.fillMaxWidth().clip(SparkStyle.panel).background(palette.surface)
                        .clickable(role = Role.Button, onClickLabel = "Open ${source.domain}") { onOpenUrl(source.uri) }
                        .padding(15.dp).testTag("search_source_$index"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(25.dp).background(palette.surfaceTint, CircleShape), contentAlignment = Alignment.Center) {
                            Text((index + 1).toString(), style = SparkStyle.hint, color = palette.textPrimary)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(source.domain, style = SparkStyle.hint, color = accent)
                            Text(source.title, style = SparkStyle.row, color = palette.textPrimary)
                            if (source.snippet.isNotBlank()) Text(source.snippet, style = SparkStyle.hint, color = palette.textSecondary)
                            Text(if (source.pageRead) "Page read" else "Link only · Page unconfirmed",
                                style = SparkStyle.hint, color = palette.textSecondary)
                        }
                        Icon(Icons.Outlined.OpenInNew, null, tint = palette.iconMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
            if (presentation.isSearchFailedOffline || presentation.unavailable > 0) {
                item {
                    Text(if (presentation.isSearchFailedOffline) "Unable to verify this answer on the web."
                        else "Pages that could not be read · ${presentation.unavailable}",
                        style = SparkStyle.row, color = accent, modifier = Modifier.padding(vertical = 14.dp))
                }
            }
        }
    }
}
