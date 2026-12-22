package com.example.ui.screens.main.output

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.chat.output.SparkComparePayload
import com.example.data.chat.output.SparkImageServiceClient
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics

/**
 * F5 — Side-by-Side Compare Block (`chat_output_v1`):
 * - 2–4 items, <=10 rows grouped by category, optional resolved header photos,
 *   winner highlight + "Best for" chips, numeric mini-bars, "Only differences" toggle,
 *   verdict card, >3 items swipeable cards, and Copy Markdown.
 */
@Composable
fun SparkCompareBlock(
    payload: SparkComparePayload,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    var onlyDifferences by remember(payload) { mutableStateOf(false) }

    val resolvedThumbs = remember(payload) { mutableStateMapOf<Int, String>() }
    LaunchedEffect(payload) {
        SparkOutputAnalytics.log("block_rendered", "type" to "compare", "items" to payload.items.size.toString())
        payload.items.forEachIndexed { idx, item ->
            val q = item.imageQuery
            if (!q.isNullOrBlank()) {
                val first = SparkImageServiceClient.searchSingleQuery(q, count = 1).firstOrNull()
                if (first != null) resolvedThumbs[idx] = first.thumbUrl
            }
        }
    }

    val cardBg = if (tokens.isDark) Color(0xFF0E0E11) else Color(0xFFFFFFFF)
    val subBg = if (tokens.isDark) Color(0xFF16161C) else Color(0xFFF6F7FA)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)
    val winGreen = Color(0xFF10B981)

    val displayedRows = remember(payload.rows, onlyDifferences) {
        if (!onlyDifferences) payload.rows
        else payload.rows.filter { r -> r.values.map { it.trim().lowercase() }.distinct().size > 1 }
    }
    val groupedRows = remember(displayedRows) { displayedRows.groupBy { it.category } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("spark_compare_block"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + "Only differences" toggle + Copy Markdown
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = payload.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = primaryText,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (onlyDifferences) accentBlue.copy(alpha = 0.16f) else subBg)
                        .border(
                            0.75.dp,
                            if (onlyDifferences) accentBlue else borderColor,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable {
                            SparkHaptics.tick(context)
                            onlyDifferences = !onlyDifferences
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("compare_only_diff_toggle")
                ) {
                    Text(
                        text = "Only diff",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = if (onlyDifferences) accentBlue else secondaryText
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(subBg)
                        .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            val headers = listOf("Metric") + payload.items.map { it.name }
                            val rows = payload.rows.map { r -> listOf(r.metric) + r.values }
                            SparkMediaExportUtil.copyPlainText(
                                context,
                                SparkMediaExportUtil.tableToMarkdown(headers, rows),
                                "Comparison Markdown"
                            )
                            onToast("Comparison copied as Markdown")
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy Markdown", tint = primaryText, modifier = Modifier.size(14.dp))
                }
            }
        }

        // Item header cards (side-by-side for 2-3 items, horizontally swipeable cards for 4 items)
        val useScrollableCards = payload.items.size > 3
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (useScrollableCards) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            payload.items.forEachIndexed { idx, item ->
                val itemModifier = if (useScrollableCards) Modifier.width(156.dp) else Modifier.weight(1f)
                Column(
                    modifier = itemModifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (item.isWinner) winGreen.copy(alpha = if (tokens.isDark) 0.14f else 0.08f) else subBg)
                        .border(
                            width = if (item.isWinner) 1.25.dp else 0.75.dp,
                            color = if (item.isWinner) winGreen.copy(alpha = 0.65f) else borderColor,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    resolvedThumbs[idx]?.let { thumbUrl ->
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                                .clip(RoundedCornerShape(9.dp))
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (item.isWinner) {
                            Icon(Icons.Outlined.EmojiEvents, contentDescription = "Winner", tint = winGreen, modifier = Modifier.size(14.dp))
                        }
                        Text(
                            text = item.name,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!item.bestFor.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accentBlue.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Best for ${item.bestFor}",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp,
                                color = accentBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Grouped comparison rows with numeric mini-bars and winner highlights
        groupedRows.forEach { (category, catRows) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = category.uppercase(),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = secondaryText
                )
                catRows.forEach { row ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(subBg)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = row.metric,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = primaryText
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (useScrollableCards) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.values.forEachIndexed { idx, valueText ->
                                val isRowWinner = row.winnerIndex == idx
                                val score = row.scores?.getOrNull(idx)
                                val cellMod = if (useScrollableCards) Modifier.width(142.dp) else Modifier.weight(1f)
                                Column(
                                    modifier = cellMod,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = valueText,
                                        fontFamily = InterFont,
                                        fontWeight = if (isRowWinner) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        color = if (isRowWinner) winGreen else primaryText
                                    )
                                    if (score != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(borderColor)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth((score / 100f).coerceIn(0.05f, 1f))
                                                    .height(5.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (isRowWinner) winGreen else accentBlue)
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

        // Verdict card
        if (!payload.verdict.isNullOrBlank()) {
            HorizontalDivider(color = borderColor, thickness = 0.75.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(winGreen.copy(alpha = if (tokens.isDark) 0.14f else 0.08f))
                    .padding(11.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Outlined.EmojiEvents, contentDescription = "Verdict", tint = winGreen, modifier = Modifier.size(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Verdict", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = winGreen)
                    Text(payload.verdict, fontFamily = InterFont, fontSize = 13.5.sp, lineHeight = 19.sp, color = primaryText)
                }
            }
        }
    }
}
