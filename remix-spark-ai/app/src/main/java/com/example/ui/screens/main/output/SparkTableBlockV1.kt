package com.example.ui.screens.main.output

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import com.example.data.chat.output.SparkChartFromTableUtil
import com.example.data.chat.output.SparkChartPayload
import com.example.data.chat.output.SparkChartSeries
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import kotlinx.coroutines.launch

/**
 * F1 / B1 / §7 N3 — Full-bleed Production Table Component (`chat_output_v1` + `blocks_v11`):
 * - Clean row dividers only (no vertical grid clutter), pure Light / OLED Dark palette.
 * - Sticky first column + horizontal scroll for additional columns with edge scroll shadows.
 * - One-time "swipe →" hint pill that fades once the user scrolls horizontally.
 * - Auto column widths (96–200dp) wrapping cell text without clipping or ellipsis loss.
 * - Offline `"Chart it"` pill (0 LLM calls) whenever ≥3 rows & ≥1 numeric column exist, opening an
 *   interactive chart + live Data Editor sheet.
 * - Actions: Expand fullscreen, Copy (Markdown / CSV), Save PNG, and Cards view for ≥5 cols.
 */
@Composable
fun SparkTableBlockV1(
    headers: List<String>,
    rows: List<List<String>>,
    isLightTheme: Boolean,
    modifier: Modifier = Modifier,
    onToast: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val columnCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
    val safeHeaders = remember(headers, columnCount) {
        List(columnCount) { idx -> headers.getOrElse(idx) { "Col ${idx + 1}" }.trim() }
    }
    val safeRows = remember(rows, columnCount) {
        rows.map { r -> List(columnCount) { idx -> r.getOrElse(idx) { "—" }.trim() } }
    }

    val offlineChartPayload = remember(safeHeaders, safeRows) {
        SparkChartFromTableUtil.buildChartPayload(safeHeaders, safeRows, title = safeHeaders.firstOrNull().orEmpty().ifBlank { "Table Chart" })
    }

    var isCardsView by remember(columnCount) { mutableStateOf(false) }
    var showFullscreen by remember { mutableStateOf(false) }
    var showChartItDialog by remember { mutableStateOf(false) }
    var showCopyMenu by remember { mutableStateOf(false) }
    var hasScrolledOnce by remember { mutableStateOf(false) }
    var statusLabel by remember { mutableStateOf<String?>(null) }

    val cardBg = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF0E0E11)
    val headerBg = if (isLightTheme) Color(0xFFF6F7F9) else Color(0xFF16161B)
    val stickyColBg = if (isLightTheme) Color(0xFFFAFAFC) else Color(0xFF121216)
    val borderColor = if (isLightTheme) Color(0xFFE6E8EC) else Color(0xFF26262D)
    val rowDividerColor = if (isLightTheme) Color(0xFFECEEF2) else Color(0xFF1E1E24)
    val primaryText = if (isLightTheme) Color(0xFF111216) else Color(0xFFF5F6FA)
    val secondaryText = if (isLightTheme) Color(0xFF5A5E6B) else Color(0xFFA0A4B0)
    val accentBlue = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF5AC8FA)

    // Auto column width heuristic (96..200dp) so cells wrap naturally without right-edge clipping
    val colWidths: List<Dp> = remember(safeHeaders, safeRows) {
        List(columnCount) { col ->
            val maxChars = maxOf(
                safeHeaders[col].length,
                safeRows.maxOfOrNull { it[col].length } ?: 0
            )
            when {
                col == 0 -> (maxChars * 7.8f + 26f).coerceIn(104f, 156f).dp
                maxChars <= 10 -> 96.dp
                maxChars <= 22 -> 132.dp
                maxChars <= 40 -> 168.dp
                else -> 200.dp
            }
        }
    }

    LaunchedEffect(Unit) {
        SparkOutputAnalytics.log("block_rendered", "type" to "table", "cols" to columnCount.toString())
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .testTag("spark_table_block_v1")
    ) {
        // Table action header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = statusLabel ?: "${safeRows.size} rows · $columnCount cols",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = secondaryText
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (offlineChartPayload != null) {
                    TableActionChip(
                        label = "Chart it",
                        icon = Icons.Outlined.ShowChart,
                        tint = accentBlue,
                        bg = accentBlue.copy(alpha = 0.14f),
                        testTag = "table_chart_it_btn",
                        onClick = {
                            SparkHaptics.tick(context)
                            SparkOutputAnalytics.log("table_chart_it_opened", "rows" to safeRows.size.toString())
                            showChartItDialog = true
                        }
                    )
                }

                if (columnCount >= 5) {
                    TableActionChip(
                        label = if (isCardsView) "Table" else "Cards",
                        icon = if (isCardsView) Icons.Outlined.TableChart else Icons.Outlined.ViewAgenda,
                        tint = accentBlue,
                        bg = accentBlue.copy(alpha = 0.12f),
                        testTag = "table_toggle_cards_btn",
                        onClick = {
                            SparkHaptics.tick(context)
                            isCardsView = !isCardsView
                        }
                    )
                }

                Box {
                    TableActionChip(
                        label = "Copy",
                        icon = Icons.Outlined.ContentCopy,
                        tint = primaryText,
                        bg = if (isLightTheme) Color.Black.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.08f),
                        testTag = "table_copy_btn",
                        onClick = { showCopyMenu = true }
                    )
                    DropdownMenu(
                        expanded = showCopyMenu,
                        onDismissRequest = { showCopyMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Copy Markdown", fontFamily = InterFont, fontSize = 13.sp) },
                            onClick = {
                                showCopyMenu = false
                                SparkHaptics.tick(context)
                                SparkMediaExportUtil.copyPlainText(
                                    context,
                                    SparkMediaExportUtil.tableToMarkdown(safeHeaders, safeRows),
                                    "Table Markdown"
                                )
                                statusLabel = "Copied Markdown"
                                onToast?.invoke("Table copied as Markdown")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy CSV", fontFamily = InterFont, fontSize = 13.sp) },
                            onClick = {
                                showCopyMenu = false
                                SparkHaptics.tick(context)
                                SparkMediaExportUtil.copyPlainText(
                                    context,
                                    SparkMediaExportUtil.tableToCsv(safeHeaders, safeRows),
                                    "Table CSV"
                                )
                                statusLabel = "Copied CSV"
                                onToast?.invoke("Table copied as CSV")
                            }
                        )
                    }
                }

                TableIconActionBtn(
                    icon = Icons.Outlined.Download,
                    contentDescription = "Save table as PNG",
                    tint = secondaryText,
                    testTag = "table_save_png_btn",
                    onClick = {
                        SparkHaptics.tick(context)
                        scope.launch {
                            val bmp = SparkMediaExportUtil.renderTableToBitmap(
                                headers = safeHeaders,
                                rows = safeRows,
                                isDark = !isLightTheme
                            )
                            val saved = SparkMediaExportUtil.saveBitmapAsPng(context, bmp, "spark_table")
                            bmp.recycle()
                            val msg = if (saved.isSuccess) "Saved table PNG to Photos" else "Could not save PNG"
                            statusLabel = if (saved.isSuccess) "Saved PNG" else "Save failed"
                            onToast?.invoke(msg)
                        }
                    }
                )

                TableIconActionBtn(
                    icon = Icons.Outlined.OpenInFull,
                    contentDescription = "Expand table fullscreen",
                    tint = secondaryText,
                    testTag = "table_expand_btn",
                    onClick = {
                        SparkHaptics.tick(context)
                        showFullscreen = true
                    }
                )
            }
        }

        HorizontalDivider(color = borderColor, thickness = 0.75.dp)

        if (isCardsView && columnCount >= 5) {
            // Cards view for wide tables (≥5 columns)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                safeRows.forEachIndexed { rIdx, row ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(headerBg)
                            .border(0.75.dp, rowDividerColor, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = row.firstOrNull().orEmpty(),
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = primaryText
                        )
                        HorizontalDivider(color = rowDividerColor, thickness = 0.75.dp)
                        for (c in 1 until columnCount) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = safeHeaders[c],
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = secondaryText,
                                    modifier = Modifier.weight(0.42f)
                                )
                                Text(
                                    text = row[c],
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.sp,
                                    color = primaryText,
                                    modifier = Modifier.weight(0.58f)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            StickyFirstColumnTableBody(
                headers = safeHeaders,
                rows = safeRows,
                colWidths = colWidths,
                headerBg = headerBg,
                stickyColBg = stickyColBg,
                cardBg = cardBg,
                rowDividerColor = rowDividerColor,
                borderColor = borderColor,
                primaryText = primaryText,
                secondaryText = secondaryText,
                accentBlue = accentBlue,
                isLightTheme = isLightTheme,
                showSwipeHint = !hasScrolledOnce && columnCount >= 3,
                onHorizontalScrolled = { hasScrolledOnce = true },
                maxBodyHeight = if (safeRows.size > 10) 420.dp else Dp.Unspecified
            )
        }
    }

    if (showFullscreen) {
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cardBg)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerBg)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Table (${safeRows.size} × $columnCount)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = primaryText
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (isLightTheme) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f))
                            .clickable { showFullscreen = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close fullscreen table",
                            tint = primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HorizontalDivider(color = borderColor, thickness = 0.75.dp)
                StickyFirstColumnTableBody(
                    headers = safeHeaders,
                    rows = safeRows,
                    colWidths = colWidths,
                    headerBg = headerBg,
                    stickyColBg = stickyColBg,
                    cardBg = cardBg,
                    rowDividerColor = rowDividerColor,
                    borderColor = borderColor,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    accentBlue = accentBlue,
                    isLightTheme = isLightTheme,
                    showSwipeHint = false,
                    onHorizontalScrolled = {},
                    maxBodyHeight = Dp.Unspecified,
                    enableVerticalScroll = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showChartItDialog && offlineChartPayload != null) {
        SparkOfflineChartItDialog(
            initialPayload = offlineChartPayload,
            isLightTheme = isLightTheme,
            onDismiss = { showChartItDialog = false },
            onToast = { msg -> onToast?.invoke(msg) }
        )
    }
}

/**
 * §7 N3 — Offline "Chart it" Interactive Chart + Live Data Editor Dialog (0 LLM calls).
 * Used from both Markdown tables and pasted CSV/TSV in the composer.
 */
@Composable
fun SparkOfflineChartItDialog(
    initialPayload: SparkChartPayload,
    isLightTheme: Boolean,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit
) {
    var currentPayload by remember(initialPayload) { mutableStateOf(initialPayload) }
    var showDataEditor by remember { mutableStateOf(false) }

    val cardBg = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF0E0E12)
    val subBg = if (isLightTheme) Color(0xFFF4F6FA) else Color(0xFF171820)
    val borderColor = if (isLightTheme) Color(0xFFE3E6EE) else Color(0xFF282B36)
    val primaryText = if (isLightTheme) Color(0xFF111216) else Color(0xFFF5F6FA)
    val secondaryText = if (isLightTheme) Color(0xFF5A5E6B) else Color(0xFF9CA3AF)
    val accentBlue = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF5AC8FA)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(cardBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("spark_chart_it_dialog")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(subBg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentPayload.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Instant offline chart · Tap Edit Data to adjust values live",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = secondaryText,
                        maxLines = 1
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (showDataEditor) accentBlue else cardBg)
                            .border(0.75.dp, if (showDataEditor) accentBlue else borderColor, RoundedCornerShape(999.dp))
                            .clickable { showDataEditor = !showDataEditor }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (showDataEditor) "Done" else "Edit Data",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (showDataEditor) Color.White else primaryText
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(cardBg)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close chart", tint = primaryText, modifier = Modifier.size(18.dp))
                    }
                }
            }
            HorizontalDivider(color = borderColor, thickness = 0.75.dp)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SparkChartBlock(
                    payload = currentPayload,
                    onToast = onToast
                )

                if (showDataEditor) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(subBg)
                            .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Live Data Editor (changes redraw instantly)",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = primaryText
                        )
                        currentPayload.labels.forEachIndexed { xIdx, label ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = label,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = secondaryText
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    currentPayload.series.forEachIndexed { sIdx, series ->
                                        val currentVal = series.values.getOrNull(xIdx) ?: 0.0
                                        var draft by remember(xIdx, sIdx, currentPayload.labels.size) {
                                            mutableStateOf(
                                                if (currentVal == currentVal.toLong().toDouble()) currentVal.toLong().toString()
                                                else currentVal.toString()
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = series.name,
                                                fontFamily = InterFont,
                                                fontSize = 10.5.sp,
                                                color = secondaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            BasicTextField(
                                                value = draft,
                                                onValueChange = { nextText ->
                                                    draft = nextText
                                                    val parsedNum = SparkChartFromTableUtil.parseNumericCell(nextText)
                                                    if (parsedNum != null) {
                                                        val updatedSeries = currentPayload.series.mapIndexed { idx, s ->
                                                            if (idx != sIdx) s
                                                            else {
                                                                val nextVals = s.values.toMutableList()
                                                                if (xIdx < nextVals.size) nextVals[xIdx] = parsedNum
                                                                SparkChartSeries(s.name, nextVals)
                                                            }
                                                        }
                                                        currentPayload = currentPayload.copy(series = updatedSeries)
                                                    }
                                                },
                                                singleLine = true,
                                                textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.sp, color = primaryText),
                                                cursorBrush = SolidColor(accentBlue),
                                                decorationBox = { inner ->
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(cardBg)
                                                            .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                                    ) { inner() }
                                                }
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
}

@Composable
private fun StickyFirstColumnTableBody(
    headers: List<String>,
    rows: List<List<String>>,
    colWidths: List<Dp>,
    headerBg: Color,
    stickyColBg: Color,
    cardBg: Color,
    rowDividerColor: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    accentBlue: Color,
    isLightTheme: Boolean,
    showSwipeHint: Boolean,
    onHorizontalScrolled: () -> Unit,
    maxBodyHeight: Dp,
    enableVerticalScroll: Boolean = maxBodyHeight != Dp.Unspecified,
    modifier: Modifier = Modifier
) {
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val canScrollRight = hScroll.maxValue > 4 && hScroll.value < hScroll.maxValue - 4
    val canScrollLeft = hScroll.value > 4

    LaunchedEffect(hScroll.value) {
        if (hScroll.value > 12) onHorizontalScrolled()
    }

    val stickyColW = colWidths.first()
    val shadowEdgeColor = if (isLightTheme) Color(0x22000000) else Color(0x88000000)

    Column(modifier = modifier.fillMaxWidth()) {
        // Sticky Header Row (first column pinned, remaining columns horizontally synchronized)
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .background(headerBg)
            ) {
                // Sticky column 0 header
                Box(
                    modifier = Modifier
                        .width(stickyColW)
                        .fillMaxHeight()
                        .background(headerBg)
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = headers.firstOrNull().orEmpty(),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = primaryText
                    )
                }

                // Scrollable header columns 1..N
                if (headers.size > 1) {
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(hScroll)
                        ) {
                            for (c in 1 until headers.size) {
                                Box(
                                    modifier = Modifier
                                        .width(colWidths[c])
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = headers[c],
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = primaryText
                                    )
                                }
                            }
                        }
                        if (canScrollLeft) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(12.dp)
                                    .fillMaxHeight()
                                    .background(Brush.horizontalGradient(listOf(shadowEdgeColor, Color.Transparent)))
                            )
                        }
                        if (canScrollRight) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(18.dp)
                                    .fillMaxHeight()
                                    .background(Brush.horizontalGradient(listOf(Color.Transparent, shadowEdgeColor)))
                            )
                        }
                    }
                }
            }

            // One-time subtle "swipe →" hint pill when horizontally scrollable
            androidx.compose.animation.AnimatedVisibility(
                visible = showSwipeHint && canScrollRight,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentBlue.copy(alpha = 0.92f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "swipe →",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = Color.White
                    )
                }
            }
        }

        HorizontalDivider(color = borderColor, thickness = 0.75.dp)

        // Data Rows (with optional vertical scroll + sticky header above)
        val bodyModifier = Modifier
            .fillMaxWidth()
            .then(if (maxBodyHeight != Dp.Unspecified) Modifier.heightIn(max = maxBodyHeight) else Modifier)
            .then(if (enableVerticalScroll) Modifier.verticalScroll(vScroll) else Modifier)

        Column(modifier = bodyModifier) {
            rows.forEachIndexed { rIdx, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(cardBg)
                ) {
                    // Sticky first column cell
                    Box(
                        modifier = Modifier
                            .width(stickyColW)
                            .fillMaxHeight()
                            .background(stickyColBg)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        TableCellContent(
                            rawCell = row.firstOrNull().orEmpty(),
                            isPrimaryCol = true,
                            primaryText = primaryText,
                            secondaryText = secondaryText
                        )
                    }

                    if (row.size > 1) {
                        Box(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(hScroll)
                            ) {
                                for (c in 1 until row.size) {
                                    Box(
                                        modifier = Modifier
                                            .width(colWidths[c])
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        TableCellContent(
                                            rawCell = row[c],
                                            isPrimaryCol = false,
                                            primaryText = primaryText,
                                            secondaryText = secondaryText
                                        )
                                    }
                                }
                            }
                            if (canScrollLeft) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .width(10.dp)
                                        .fillMaxHeight()
                                        .background(Brush.horizontalGradient(listOf(shadowEdgeColor, Color.Transparent)))
                                )
                            }
                            if (canScrollRight) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .width(16.dp)
                                        .fillMaxHeight()
                                        .background(Brush.horizontalGradient(listOf(Color.Transparent, shadowEdgeColor)))
                                )
                            }
                        }
                    }
                }
                if (rIdx < rows.lastIndex) {
                    HorizontalDivider(color = rowDividerColor, thickness = 0.75.dp)
                }
            }
        }
    }
}

@Composable
private fun TableCellContent(
    rawCell: String,
    isPrimaryCol: Boolean,
    primaryText: Color,
    secondaryText: Color
) {
    // Support optional 40dp table micro-thumbnail via markdown image ![alt](https://...)
    val imgMatch = remember(rawCell) {
        Regex("""!\[([^]]*)]\((https://[^)\s]+)\)""").find(rawCell)
    }
    if (imgMatch != null) {
        val url = imgMatch.groupValues[2]
        val remainingText = rawCell.replace(imgMatch.value, "").trim()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AsyncImage(
                model = url,
                contentDescription = imgMatch.groupValues[1].ifBlank { "Thumbnail" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            if (remainingText.isNotEmpty()) {
                Text(
                    text = remainingText,
                    fontFamily = InterFont,
                    fontWeight = if (isPrimaryCol) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = primaryText
                )
            }
        }
    } else {
        Text(
            text = rawCell.replace("**", ""),
            fontFamily = InterFont,
            fontWeight = if (isPrimaryCol || rawCell.startsWith("**")) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = if (rawCell == "—" || rawCell == "-") secondaryText else primaryText
        )
    }
}

@Composable
private fun TableActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    bg: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(13.dp))
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TableIconActionBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(16.dp))
    }
}
