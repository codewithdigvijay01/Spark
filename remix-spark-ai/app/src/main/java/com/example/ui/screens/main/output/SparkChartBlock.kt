package com.example.ui.screens.main.output

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.chat.output.NiceAxisSpec
import com.example.data.chat.output.SparkBoxStat
import com.example.data.chat.output.SparkChartMath
import com.example.data.chat.output.SparkChartPayload
import com.example.data.chat.output.SparkChartSeries
import com.example.data.chat.output.SparkChartType
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.data.chat.output.SparkStructuredReplyCodec
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Color-blind-safe Okabe-Ito inspired palettes
private val CHART_PALETTES = mapOf(
    "Ocean" to listOf(Color(0xFF0072B2), Color(0xFF009E73), Color(0xFFE69F00), Color(0xFFCC79A7), Color(0xFF56B4E9), Color(0xFFD55E00)),
    "Sunset" to listOf(Color(0xFFD55E00), Color(0xFFCC79A7), Color(0xFF0072B2), Color(0xFFE69F00), Color(0xFF009E73)),
    "Emerald" to listOf(Color(0xFF059669), Color(0xFF2563EB), Color(0xFFF59E0B), Color(0xFF7C3AED), Color(0xFFDB2777)),
    "Mono" to listOf(Color(0xFF111216), Color(0xFF6B7280), Color(0xFF9CA3AF), Color(0xFF374151))
)

/**
 * Prompt 3 — Native Compose Canvas Interactive Chart Block.
 * Supports 24 chart types, 1-2-5 nice Y-axis ticks, explicit zero baseline & profit/loss green/red coloring,
 * deterministic app-computed stats, session-persisted UI state (survives LazyColumn recycling),
 * pinch-zoom/pan for dense series, fullscreen view, Table toggle, CSV & PNG export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkChartBlock(
    payload: SparkChartPayload,
    onToast: (String) -> Unit,
    onSendStructuredReply: ((visible: String, wire: String) -> Unit)? = null,
    messageId: String = "",
    blockIndex: Int = 0,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = UiPrefs.stateFlow.collectAsState().value.reduceMotion
    val uiStore = LocalSparkRichBlockUiStateStore.current
    val storeKey = remember(messageId, blockIndex, payload.id) {
        uiStore?.chartKey(messageId, "${blockIndex}_${payload.id}") ?: "${blockIndex}_${payload.id}"
    }
    var localState by remember(payload.id) { mutableStateOf(SparkChartUiState()) }
    val chartState = if (uiStore != null) uiStore.getChartState(storeKey) else localState
    fun updateChartState(transform: (SparkChartUiState) -> SparkChartUiState) {
        if (uiStore != null) {
            uiStore.updateChartState(storeKey, transform)
        } else {
            localState = transform(localState)
        }
    }

    val activeTitle = chartState.editedTitle ?: payload.title
    val activeChartType = chartState.selectedType ?: payload.chartType
    val showAsTable = chartState.showAsTable
    val paletteName = chartState.paletteName
    val zoomFactor = chartState.zoomFactor.coerceIn(1f, 4f)
    val panOffsetRatio = chartState.panOffsetRatio.coerceIn(0f, 1f)
    var showFullscreen by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }

    val pointCount = payload.labels.size.coerceAtLeast(1)
    val selectedIndex = if (chartState.selectedIndex in 0 until pointCount) {
        chartState.selectedIndex
    } else {
        (pointCount - 1).coerceAtLeast(0)
    }

    val visibleSeries = remember(payload.series, chartState.hiddenSeriesIndices) {
        payload.series.filterIndexed { i, _ -> i !in chartState.hiddenSeriesIndices }
            .ifEmpty { payload.series.take(1) }
    }

    val palette = remember(paletteName, tokens.isDark) {
        val base = CHART_PALETTES[paletteName] ?: CHART_PALETTES["Ocean"]!!
        if (paletteName == "Mono" && tokens.isDark) {
            listOf(Color(0xFFF5F6FA), Color(0xFF9CA3AF), Color(0xFF6B7280), Color(0xFFD1D5DB))
        } else {
            base
        }
    }

    val primarySeries = visibleSeries.firstOrNull() ?: payload.series.first()
    val computedDelta = remember(primarySeries, payload.unit) {
        SparkChartMath.computeDelta(primarySeries.values, payload.unit)
    }
    val computedInsights = remember(payload.labels, primarySeries.values) {
        SparkChartMath.computeChartInsights(payload.labels, primarySeries.values)
    }

    val drawProgress = remember(payload.id, activeChartType) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(payload.id, activeChartType, reduceMotion) {
        if (reduceMotion) {
            drawProgress.snapTo(1f)
        } else {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(payload.id) {
        SparkOutputAnalytics.log("block_rendered", "type" to "chart", "chartType" to payload.chartType.wire)
    }

    val cardBg = if (tokens.isDark) Color(0xFF0E0E11) else Color(0xFFFFFFFF)
    val subSurface = if (tokens.isDark) Color(0xFF17171D) else Color(0xFFF5F6F9)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    val talkBackSummary = remember(activeTitle, primarySeries, payload.labels, payload.unit, computedDelta, computedInsights) {
        val firstVal = primarySeries.values.firstOrNull()?.let { SparkChartMath.formatValue(it, payload.unit) }.orEmpty()
        val lastVal = primarySeries.values.lastOrNull()?.let { SparkChartMath.formatValue(it, payload.unit) }.orEmpty()
        val deltaText = computedDelta?.formattedBadge ?: ""
        val totalText = computedInsights?.let { "Total ${SparkChartMath.formatValue(it.total, payload.unit)}" }.orEmpty()
        "$activeTitle ${activeChartType.label} chart, ${payload.labels.firstOrNull().orEmpty()} $firstVal to ${payload.labels.lastOrNull().orEmpty()} $lastVal $deltaText $totalText"
    }

    val compatibleVariants = remember(payload) { SparkChartType.compatibleVariantsFor(payload) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .semantics { contentDescription = talkBackSummary }
            .padding(14.dp)
            .testTag("spark_chart_block"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row with title, subtitle, value + app-computed delta, and accessible 48dp controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = activeTitle,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!payload.subtitle.isNullOrBlank()) {
                    Text(
                        text = payload.subtitle,
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeVal = primarySeries.values.getOrElse(selectedIndex) {
                        primarySeries.values.lastOrNull() ?: 0.0
                    }
                    Text(
                        text = SparkChartMath.formatValue(activeVal, payload.unit),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = if (payload.isProfitLoss) {
                            if (activeVal >= 0.0) PROFIT_GREEN else LOSS_RED
                        } else primaryText
                    )
                    if (computedDelta != null && activeChartType != SparkChartType.DONUT && activeChartType != SparkChartType.PIE) {
                        val deltaColor = if (computedDelta.isPositive) PROFIT_GREEN else LOSS_RED
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(deltaColor.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = computedDelta.formattedBadge,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = deltaColor
                            )
                        }
                    }
                    Text(
                        text = payload.labels.getOrElse(selectedIndex) { "" },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                ChartIconPill(
                    icon = if (showAsTable) Icons.Outlined.ShowChart else Icons.Outlined.TableChart,
                    contentDescription = if (showAsTable) "Show chart" else "Show data table",
                    tint = primaryText,
                    bg = subSurface,
                    onClick = {
                        SparkHaptics.tick(context)
                        updateChartState { it.copy(showAsTable = !it.showAsTable) }
                    }
                )
                ChartIconPill(
                    icon = Icons.Outlined.Edit,
                    contentDescription = "Edit chart",
                    tint = secondaryText,
                    bg = subSurface,
                    onClick = {
                        SparkHaptics.tick(context)
                        showEditSheet = true
                    }
                )
                ChartIconPill(
                    icon = Icons.Outlined.OpenInFull,
                    contentDescription = "Expand chart",
                    tint = secondaryText,
                    bg = subSurface,
                    onClick = {
                        SparkHaptics.tick(context)
                        showFullscreen = true
                    }
                )
            }
        }

        // Inline compatible chart type switcher chips (e.g. Line | Area | Bar | Waterfall)
        if (compatibleVariants.size > 1 && !showAsTable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                compatibleVariants.forEach { variant ->
                    val selected = activeChartType == variant
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) accentBlue.copy(alpha = 0.14f) else subSurface)
                            .border(
                                1.dp,
                                if (selected) accentBlue.copy(alpha = 0.5f) else Color.Transparent,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                updateChartState { it.copy(selectedType = variant, showAsTable = false) }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = variant.label,
                            fontFamily = InterFont,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 11.sp,
                            color = if (selected) accentBlue else secondaryText
                        )
                    }
                }
                if (zoomFactor > 1.05f) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .background(subSurface)
                            .clickable {
                                SparkHaptics.tick(context)
                                updateChartState { it.copy(zoomFactor = 1f, panOffsetRatio = 0f) }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Reset zoom", fontFamily = InterFont, fontSize = 11.sp, color = accentBlue)
                    }
                }
            }
        }

        // Toggleable Legend Chips (when > 1 series)
        if (payload.series.size > 1 && !showAsTable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                payload.series.forEachIndexed { idx, s ->
                    val isOn = idx !in chartState.hiddenSeriesIndices
                    val c = palette[idx % palette.size]
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isOn) c.copy(alpha = 0.14f) else subSurface)
                            .border(
                                1.dp,
                                if (isOn) c.copy(alpha = 0.55f) else borderColor,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                updateChartState { st ->
                                    val nextHidden = st.hiddenSeriesIndices.toMutableSet()
                                    if (isOn) {
                                        if (payload.series.size - nextHidden.size > 1) nextHidden.add(idx)
                                    } else {
                                        nextHidden.remove(idx)
                                    }
                                    st.copy(hiddenSeriesIndices = nextHidden)
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isOn) c else secondaryText.copy(alpha = 0.4f))
                        )
                        Text(
                            text = s.name,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = if (isOn) primaryText else secondaryText
                        )
                    }
                }
            }
        }

        // Chart Canvas OR Data Table
        if (showAsTable) {
            val tableHeaders = listOf(payload.xLabel.ifBlank { "Point" }) + payload.series.map { it.name }
            val tableRows = payload.labels.mapIndexed { idx, lbl ->
                listOf(lbl) + payload.series.map { s ->
                    s.values.getOrNull(idx)?.let { SparkChartMath.formatValue(it, payload.unit) } ?: "—"
                }
            }
            SparkTableBlockV1(
                headers = tableHeaders,
                rows = tableRows,
                isLightTheme = !tokens.isDark,
                onToast = onToast
            )
        } else {
            InteractiveSparkChartCanvas(
                payload = payload.copy(chartType = activeChartType),
                labels = payload.labels,
                series = visibleSeries,
                chartType = activeChartType,
                unit = payload.unit,
                xLabel = payload.xLabel,
                yLabel = payload.yLabel,
                stacked = payload.stacked || activeChartType == SparkChartType.STACKED_BAR || activeChartType == SparkChartType.STACKED_AREA || activeChartType == SparkChartType.STACKED_100_BAR,
                palette = palette,
                progress = drawProgress.value,
                selectedIndex = selectedIndex,
                zoomFactor = zoomFactor,
                panOffsetRatio = panOffsetRatio,
                onZoomPanChange = { z, p ->
                    updateChartState { it.copy(zoomFactor = z.coerceIn(1f, 4f), panOffsetRatio = p.coerceIn(0f, 1f)) }
                },
                onSelectIndex = { nextIdx ->
                    if (nextIdx != selectedIndex) {
                        updateChartState { it.copy(selectedIndex = nextIdx) }
                        SparkHaptics.tick(context)
                        SparkOutputAnalytics.log("chart_scrubbed", "id" to payload.id, "index" to nextIdx.toString())
                    }
                },
                isDark = tokens.isDark,
                subSurface = subSurface,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(242.dp)
            )
        }

        // Deterministic App-Computed Stats Summary Strip
        if (computedInsights != null && primarySeries.values.size >= 2 &&
            activeChartType !in setOf(SparkChartType.GAUGE, SparkChartType.KPI_SPARKLINE)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip(
                    label = if (payload.isProfitLoss) "Net P&L" else "Total",
                    value = SparkChartMath.formatValue(computedInsights.total, payload.unit),
                    valueColor = if (payload.isProfitLoss) {
                        if (computedInsights.total >= 0) PROFIT_GREEN else LOSS_RED
                    } else primaryText,
                    bg = subSurface,
                    labelColor = secondaryText
                )
                computedInsights.winRatePercent?.let { winPct ->
                    StatChip(
                        label = "Win rate",
                        value = "${winPct.roundToInt()}%",
                        valueColor = if (winPct >= 50.0) PROFIT_GREEN else LOSS_RED,
                        bg = subSurface,
                        labelColor = secondaryText
                    )
                }
                StatChip(
                    label = "Best",
                    value = "${computedInsights.bestLabel} (${SparkChartMath.formatValue(computedInsights.max, payload.unit)})",
                    valueColor = primaryText,
                    bg = subSurface,
                    labelColor = secondaryText
                )
                StatChip(
                    label = "Worst",
                    value = "${computedInsights.worstLabel} (${SparkChartMath.formatValue(computedInsights.min, payload.unit)})",
                    valueColor = primaryText,
                    bg = subSurface,
                    labelColor = secondaryText
                )
                if (payload.isProfitLoss && computedInsights.maxDrawdown > 0.0) {
                    StatChip(
                        label = "Max DD",
                        value = "-${SparkChartMath.formatValue(computedInsights.maxDrawdown, payload.unit)}",
                        valueColor = LOSS_RED,
                        bg = subSurface,
                        labelColor = secondaryText
                    )
                }
            }
        }

        // Footer: Sample data / Source badge + Copy CSV + Save PNG
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val footerTag = when {
                payload.isSampleData -> "Sample data"
                !payload.source.isNullOrBlank() -> "Source: ${payload.source}"
                else -> "Interactive · Drag to inspect"
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (payload.isSampleData) accentBlue.copy(alpha = 0.12f) else subSurface)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = footerTag,
                    fontFamily = InterFont,
                    fontWeight = if (payload.isSampleData) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 11.sp,
                    color = if (payload.isSampleData) accentBlue else secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(subSurface)
                        .clickable {
                            SparkHaptics.tick(context)
                            val headers = listOf(payload.xLabel.ifBlank { "Label" }) + payload.series.map { it.name }
                            val rows = payload.labels.mapIndexed { i, lbl ->
                                listOf(lbl) + payload.series.map { it.values.getOrNull(i)?.toString().orEmpty() }
                            }
                            SparkMediaExportUtil.copyPlainText(
                                context,
                                SparkMediaExportUtil.tableToCsv(headers, rows),
                                "Chart CSV"
                            )
                            onToast("Copied chart CSV")
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy CSV", tint = secondaryText, modifier = Modifier.size(13.dp))
                    Text("CSV", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = primaryText)
                }

                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(subSurface)
                        .clickable {
                            SparkHaptics.tick(context)
                            scope.launch {
                                val bmp = renderChartToPngBitmap(
                                    title = activeTitle,
                                    labels = payload.labels,
                                    series = visibleSeries,
                                    unit = payload.unit,
                                    palette = palette,
                                    isDark = tokens.isDark,
                                    isProfitLoss = payload.isProfitLoss
                                )
                                val r = SparkMediaExportUtil.saveBitmapAsPng(context, bmp, "spark_chart")
                                bmp.recycle()
                                onToast(if (r.isSuccess) "Saved chart PNG to Photos" else "Could not save PNG")
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = "Save PNG", tint = secondaryText, modifier = Modifier.size(13.dp))
                    Text("PNG", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = primaryText)
                }
            }
        }
    }

    // Fullscreen Chart Dialog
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
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(activeTitle, fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = primaryText, modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clickable { showFullscreen = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(subSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close fullscreen chart", tint = primaryText, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                InteractiveSparkChartCanvas(
                    payload = payload.copy(chartType = activeChartType),
                    labels = payload.labels,
                    series = visibleSeries,
                    chartType = activeChartType,
                    unit = payload.unit,
                    xLabel = payload.xLabel,
                    yLabel = payload.yLabel,
                    stacked = payload.stacked || activeChartType == SparkChartType.STACKED_BAR || activeChartType == SparkChartType.STACKED_AREA || activeChartType == SparkChartType.STACKED_100_BAR,
                    palette = palette,
                    progress = 1f,
                    selectedIndex = selectedIndex,
                    zoomFactor = zoomFactor,
                    panOffsetRatio = panOffsetRatio,
                    onZoomPanChange = { z, p ->
                        updateChartState { it.copy(zoomFactor = z.coerceIn(1f, 4f), panOffsetRatio = p.coerceIn(0f, 1f)) }
                    },
                    onSelectIndex = { nextIdx ->
                        if (nextIdx != selectedIndex) {
                            updateChartState { it.copy(selectedIndex = nextIdx) }
                            SparkHaptics.tick(context)
                        }
                    },
                    isDark = tokens.isDark,
                    subSurface = subSurface,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }

    // Quick Edit Sheet
    if (showEditSheet) {
        var draftTitle by remember(activeTitle) { mutableStateOf(activeTitle) }
        var askPrompt by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showEditSheet = false }, containerColor = cardBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Edit Chart", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = primaryText)
                Text("Title", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = secondaryText)
                BasicTextField(
                    value = draftTitle,
                    onValueChange = { nextTitle ->
                        draftTitle = nextTitle
                        updateChartState { it.copy(editedTitle = nextTitle) }
                    },
                    textStyle = TextStyle(fontFamily = InterFont, fontSize = 14.sp, color = primaryText),
                    cursorBrush = SolidColor(accentBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(subSurface)
                        .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                )

                Text("Chart Type", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = secondaryText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    compatibleVariants.forEach { t ->
                        val sel = activeChartType == t && !showAsTable
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) accentBlue else subSurface)
                                .clickable {
                                    updateChartState { it.copy(showAsTable = false, selectedType = t) }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(t.label, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = if (sel) Color.White else primaryText)
                        }
                    }
                }

                Text("Colors", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = secondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CHART_PALETTES.keys.forEach { pName ->
                        val sel = paletteName == pName
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) accentBlue else subSurface)
                                .clickable { updateChartState { it.copy(paletteName = pName) } }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(pName, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = if (sel) Color.White else primaryText)
                        }
                    }
                }

                if (onSendStructuredReply != null) {
                    HorizontalDivider(color = borderColor)
                    Text("Ask Spark to update data", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = secondaryText)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = askPrompt,
                            onValueChange = { askPrompt = it },
                            textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.5.sp, color = primaryText),
                            cursorBrush = SolidColor(accentBlue),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(subSurface)
                                .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(accentBlue)
                                .clickable {
                                    if (askPrompt.isNotBlank()) {
                                        val (vis, wire) = SparkStructuredReplyCodec.buildChartEditReply(payload.id, askPrompt)
                                        showEditSheet = false
                                        onSendStructuredReply(vis, wire)
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Text("Send", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color.White)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    valueColor: Color,
    bg: Color,
    labelColor: Color
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(label, fontFamily = InterFont, fontSize = 11.sp, color = labelColor)
        Text(value, fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = valueColor)
    }
}

@Composable
private fun InteractiveSparkChartCanvas(
    payload: SparkChartPayload,
    labels: List<String>,
    series: List<SparkChartSeries>,
    chartType: SparkChartType,
    unit: String,
    xLabel: String,
    yLabel: String,
    stacked: Boolean,
    palette: List<Color>,
    progress: Float,
    selectedIndex: Int,
    zoomFactor: Float,
    panOffsetRatio: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    onSelectIndex: (Int) -> Unit,
    isDark: Boolean,
    subSurface: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val gridColor = if (isDark) Color(0xFF23232B) else Color(0xFFECEEF3)
    val zeroLineColor = if (isDark) Color(0xFF525262) else Color(0xFF9CA3AF)
    val textColor = secondaryText
    val tooltipBg = if (isDark) Color(0xFF1C1C22) else Color(0xFF111216)

    val nonCartesianHandled = when (chartType) {
        SparkChartType.PIE, SparkChartType.DONUT -> {
            PieOrDonutChartView(
                labels = labels,
                values = series.first().values,
                isDonut = chartType == SparkChartType.DONUT,
                unit = unit,
                palette = palette,
                progress = progress,
                selectedIndex = selectedIndex,
                onSelectIndex = onSelectIndex,
                textColor = textColor,
                modifier = modifier
            )
            true
        }
        SparkChartType.HBAR -> {
            HorizontalBarChartView(
                labels = labels,
                values = series.first().values,
                isProfitLoss = payload.isProfitLoss,
                unit = unit,
                palette = palette,
                gridColor = gridColor,
                textColor = textColor,
                progress = progress,
                selectedIndex = selectedIndex,
                onSelectIndex = onSelectIndex,
                modifier = modifier
            )
            true
        }
        SparkChartType.GAUGE -> {
            GaugeChartView(payload, progress, primaryText, secondaryText, gridColor, modifier)
            true
        }
        SparkChartType.FUNNEL -> {
            FunnelChartView(labels, series.first().values, unit, palette, progress, selectedIndex, onSelectIndex, primaryText, secondaryText, modifier)
            true
        }
        SparkChartType.TREEMAP -> {
            TreemapChartView(payload, palette, selectedIndex, onSelectIndex, modifier)
            true
        }
        SparkChartType.HEATMAP -> {
            val hm = payload.heatmap
            if (hm != null) {
                HeatmapChartView(hm, palette, primaryText, secondaryText, modifier)
                true
            } else false
        }
        SparkChartType.RADAR -> {
            RadarChartView(labels, series, palette, gridColor, textColor, progress, modifier)
            true
        }
        SparkChartType.KPI_SPARKLINE -> {
            KpiSparklineCardsView(labels, series, unit, palette, subSurface, primaryText, secondaryText, progress, modifier)
            true
        }
        else -> false
    }
    if (nonCartesianHandled) return

    // Apply pinch-zoom window slicing for dense Cartesian datasets (count > 8)
    val rawCount = when {
        chartType == SparkChartType.CANDLESTICK && payload.ohlcBars.isNotEmpty() -> payload.ohlcBars.size
        chartType == SparkChartType.BOX_PLOT && payload.boxStats.isNotEmpty() -> payload.boxStats.size
        else -> labels.size.coerceAtLeast(1)
    }
    val visibleCount = if (rawCount > 8 && zoomFactor > 1.02f) {
        (rawCount / zoomFactor).roundToInt().coerceIn(5, rawCount)
    } else {
        rawCount
    }
    val maxStart = (rawCount - visibleCount).coerceAtLeast(0)
    val startIdx = (panOffsetRatio * maxStart).roundToInt().coerceIn(0, maxStart)
    val endIdx = (startIdx + visibleCount).coerceAtMost(rawCount)

    val viewLabels = remember(labels, startIdx, endIdx) {
        if (startIdx == 0 && endIdx >= labels.size) labels else labels.subList(startIdx, min(endIdx, labels.size))
    }
    val viewSeries = remember(series, startIdx, endIdx) {
        if (startIdx == 0 && endIdx >= (series.firstOrNull()?.values?.size ?: 0)) {
            series
        } else {
            series.map { s ->
                val sliceEnd = min(endIdx, s.values.size)
                val sliceStart = min(startIdx, sliceEnd)
                s.copy(
                    values = s.values.subList(sliceStart, sliceEnd),
                    bubbleSizes = if (s.bubbleSizes.size >= sliceEnd) s.bubbleSizes.subList(sliceStart, sliceEnd) else s.bubbleSizes,
                    secondaryValues = if (s.secondaryValues.size >= sliceEnd) s.secondaryValues.subList(sliceStart, sliceEnd) else s.secondaryValues
                )
            }
        }
    }
    val viewOhlc = remember(payload.ohlcBars, startIdx, endIdx) {
        if (payload.ohlcBars.isEmpty()) emptyList()
        else payload.ohlcBars.subList(startIdx.coerceAtMost(payload.ohlcBars.lastIndex), min(endIdx, payload.ohlcBars.size))
    }

    val count = viewLabels.size.coerceAtLeast(1)
    val localSelectedIndex = (selectedIndex - startIdx).coerceIn(0, count - 1)

    // Compute histogram bins when HISTOGRAM selected
    val histBins = remember(chartType, viewSeries) {
        if (chartType != SparkChartType.HISTOGRAM) null
        else buildHistogramBins(viewSeries.firstOrNull()?.values.orEmpty())
    }

    // Compute waterfall cumulative levels
    val waterfallBars = remember(chartType, viewSeries) {
        if (chartType != SparkChartType.WATERFALL) null
        else buildWaterfallBars(viewSeries.firstOrNull()?.values.orEmpty())
    }

    val axisSpec: NiceAxisSpec = remember(chartType, viewSeries, viewOhlc, payload.boxStats, stacked, histBins, waterfallBars) {
        val rawVals: List<Double> = when {
            chartType == SparkChartType.CANDLESTICK && viewOhlc.isNotEmpty() ->
                viewOhlc.flatMap { listOf(it.low, it.high) }
            chartType == SparkChartType.BOX_PLOT && payload.boxStats.isNotEmpty() ->
                payload.boxStats.flatMap { listOf(it.min, it.max) }
            chartType == SparkChartType.HISTOGRAM && histBins != null ->
                histBins.map { it.second.toDouble() }
            chartType == SparkChartType.WATERFALL && waterfallBars != null ->
                waterfallBars.flatMap { listOf(it.start, it.end) }
            chartType == SparkChartType.STACKED_100_BAR -> listOf(0.0, 100.0)
            stacked -> List(count) { i -> viewSeries.sumOf { it.values.getOrElse(i) { 0.0 } } }
            else -> viewSeries.flatMap { it.values }
        }
        val minVal = rawVals.minOrNull() ?: 0.0
        val maxVal = rawVals.maxOrNull() ?: 10.0
        val forceZero = chartType in setOf(
            SparkChartType.BAR, SparkChartType.GROUPED_BAR, SparkChartType.STACKED_BAR,
            SparkChartType.STACKED_100_BAR, SparkChartType.AREA, SparkChartType.STACKED_AREA,
            SparkChartType.HISTOGRAM, SparkChartType.WATERFALL, SparkChartType.COMBO
        ) || payload.isProfitLoss || (minVal < 0.0 && maxVal > 0.0)
        SparkChartMath.computeNiceAxis(
            minVal = minVal,
            maxVal = maxVal,
            desiredTickCount = 5,
            forceIncludeZero = forceZero
        )
    }

    val visibleTickIndices = remember(count) {
        if (count <= 6) (0 until count).toList()
        else {
            val step = (count - 1) / 5.0
            (0..5).map { (it * step).roundToInt().coerceIn(0, count - 1) }.distinct()
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (yLabel.isNotBlank()) {
            Text(yLabel, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = textColor)
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(count, startIdx) {
                        detectTapGestures { offset ->
                            val padLeft = 52.dp.toPx()
                            val plotW = (size.width - padLeft - 14.dp.toPx()).coerceAtLeast(1f)
                            val frac = ((offset.x - padLeft) / plotW).coerceIn(0f, 1f)
                            val idx = (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
                            onSelectIndex(startIdx + idx)
                        }
                    }
                    .pointerInput(count, startIdx) {
                        detectHorizontalDragGestures { change, _ ->
                            val padLeft = 52.dp.toPx()
                            val plotW = (size.width - padLeft - 14.dp.toPx()).coerceAtLeast(1f)
                            val frac = ((change.position.x - padLeft) / plotW).coerceIn(0f, 1f)
                            val idx = (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
                            onSelectIndex(startIdx + idx)
                        }
                    }
                    .then(
                        if (rawCount > 8) {
                            Modifier.pointerInput(rawCount, zoomFactor, panOffsetRatio) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    if (abs(zoom - 1f) > 0.02f || zoomFactor > 1.05f) {
                                        val nextZoom = (zoomFactor * zoom).coerceIn(1f, 4f)
                                        val panDelta = if (size.width > 0f && nextZoom > 1.05f) -pan.x / size.width else 0f
                                        onZoomPanChange(nextZoom, (panOffsetRatio + panDelta).coerceIn(0f, 1f))
                                    }
                                }
                            }
                        } else Modifier
                    )
            ) {
                val padLeft = 52.dp.toPx()
                val padRight = 14.dp.toPx()
                val padTop = 14.dp.toPx()
                val padBottom = 10.dp.toPx()
                val plotW = (size.width - padLeft - padRight).coerceAtLeast(1f)
                val plotH = (size.height - padTop - padBottom).coerceAtLeast(1f)

                val effCount = when {
                    chartType == SparkChartType.HISTOGRAM && histBins != null -> histBins.size.coerceAtLeast(1)
                    chartType == SparkChartType.BOX_PLOT && payload.boxStats.isNotEmpty() -> payload.boxStats.size.coerceAtLeast(1)
                    else -> count
                }
                fun xFor(i: Int): Float = if (effCount <= 1) padLeft + plotW / 2f else padLeft + (i.toFloat() / (effCount - 1)) * plotW
                fun yFor(v: Double): Float = padTop + plotH * (1f - ((v - axisSpec.min) / axisSpec.range).toFloat().coerceIn(0f, 1f))

                // Horizontal gridlines matching exact 1-2-5 Nice Ticks
                axisSpec.ticks.forEach { tick ->
                    val y = yFor(tick)
                    val isZero = abs(tick) < axisSpec.step * 1e-6
                    drawLine(
                        color = if (isZero) zeroLineColor else gridColor,
                        start = Offset(padLeft, y),
                        end = Offset(size.width - padRight, y),
                        strokeWidth = if (isZero) 1.5.dp.toPx() else 1.dp.toPx()
                    )
                }

                // Projected future band
                val projIdx = viewSeries.firstNotNullOfOrNull { it.projectedFromIndex }
                if (projIdx != null && projIdx in 1 until effCount) {
                    val projX = xFor(projIdx)
                    drawRect(
                        color = palette.first().copy(alpha = if (isDark) 0.10f else 0.06f),
                        topLeft = Offset(projX, padTop),
                        size = Size((size.width - padRight - projX).coerceAtLeast(0f), plotH)
                    )
                }

                when (chartType) {
                    SparkChartType.CANDLESTICK -> {
                        val bars = viewOhlc
                        val slot = plotW / bars.size.coerceAtLeast(1)
                        val bodyW = (slot * 0.56f).coerceIn(5.dp.toPx(), 24.dp.toPx())
                        val maxVol = bars.mapNotNull { it.volume }.maxOrNull()?.coerceAtLeast(1.0)
                        bars.forEachIndexed { i, bar ->
                            val cx = padLeft + (i + 0.5f) * slot
                            val isUp = bar.close >= bar.open
                            val col = if (isUp) PROFIT_GREEN else LOSS_RED
                            val yHigh = yFor(bar.high)
                            val yLow = yFor(bar.low)
                            val yOpen = yFor(bar.open)
                            val yClose = yFor(bar.close)
                            drawLine(col, Offset(cx, yHigh), Offset(cx, yLow), strokeWidth = 1.6.dp.toPx())
                            val topY = min(yOpen, yClose)
                            val h = (abs(yClose - yOpen) * progress).coerceAtLeast(2.dp.toPx())
                            drawRoundRect(col, Offset(cx - bodyW / 2f, topY), Size(bodyW, h), CornerRadius(2.dp.toPx()))
                            if (maxVol != null && bar.volume != null) {
                                val vH = ((bar.volume / maxVol).toFloat() * (plotH * 0.18f) * progress)
                                drawRect(col.copy(alpha = 0.28f), Offset(cx - bodyW / 2f, padTop + plotH - vH), Size(bodyW, vH))
                            }
                        }
                    }

                    SparkChartType.WATERFALL -> {
                        val bars = waterfallBars.orEmpty()
                        val slot = plotW / bars.size.coerceAtLeast(1)
                        val barW = (slot * 0.62f).coerceAtMost(42.dp.toPx())
                        bars.forEachIndexed { i, wf ->
                            val cx = padLeft + (i + 0.5f) * slot
                            val yStart = yFor(wf.start)
                            val yEnd = yFor(wf.end)
                            val topY = min(yStart, yEnd)
                            val h = (abs(yEnd - yStart) * progress).coerceAtLeast(2.dp.toPx())
                            val col = when {
                                wf.isTotal -> palette.first()
                                wf.delta >= 0.0 -> PROFIT_GREEN
                                else -> LOSS_RED
                            }
                            drawRoundRect(col.copy(alpha = if (i == localSelectedIndex) 1f else 0.85f), Offset(cx - barW / 2f, topY), Size(barW, h), CornerRadius(4.dp.toPx()))
                            if (i < bars.lastIndex) {
                                val nextCx = padLeft + (i + 1.5f) * slot
                                drawLine(
                                    color = zeroLineColor.copy(alpha = 0.55f),
                                    start = Offset(cx + barW / 2f, yEnd),
                                    end = Offset(nextCx - barW / 2f, yEnd),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                                )
                            }
                        }
                    }

                    SparkChartType.BOX_PLOT -> {
                        val boxes = payload.boxStats
                        val slot = plotW / boxes.size.coerceAtLeast(1)
                        val boxW = (slot * 0.45f).coerceIn(10.dp.toPx(), 36.dp.toPx())
                        boxes.forEachIndexed { i, b: SparkBoxStat ->
                            val cx = padLeft + (i + 0.5f) * slot
                            val col = palette[i % palette.size]
                            val yMin = yFor(b.min)
                            val yMax = yFor(b.max)
                            val yQ1 = yFor(b.q1)
                            val yQ3 = yFor(b.q3)
                            val yMed = yFor(b.median)
                            drawLine(col, Offset(cx, yMax), Offset(cx, yMin), strokeWidth = 1.8.dp.toPx())
                            drawLine(col, Offset(cx - boxW * 0.35f, yMax), Offset(cx + boxW * 0.35f, yMax), strokeWidth = 2.dp.toPx())
                            drawLine(col, Offset(cx - boxW * 0.35f, yMin), Offset(cx + boxW * 0.35f, yMin), strokeWidth = 2.dp.toPx())
                            drawRoundRect(col.copy(alpha = 0.25f), Offset(cx - boxW / 2f, yQ3), Size(boxW, (yQ1 - yQ3).coerceAtLeast(2f)), CornerRadius(4.dp.toPx()))
                            drawRoundRect(col, Offset(cx - boxW / 2f, yQ3), Size(boxW, (yQ1 - yQ3).coerceAtLeast(2f)), CornerRadius(4.dp.toPx()), style = Stroke(width = 1.8.dp.toPx()))
                            drawLine(Color.White, Offset(cx - boxW / 2f, yMed), Offset(cx + boxW / 2f, yMed), strokeWidth = 2.4.dp.toPx())
                        }
                    }

                    SparkChartType.HISTOGRAM -> {
                        val bins = histBins.orEmpty()
                        val slot = plotW / bins.size.coerceAtLeast(1)
                        val yZero = yFor(0.0)
                        bins.forEachIndexed { i, (_, freq) ->
                            val x = padLeft + i * slot + 1.dp.toPx()
                            val yTop = yFor(freq.toDouble())
                            val h = ((yZero - yTop) * progress).coerceAtLeast(2f)
                            drawRoundRect(palette.first().copy(alpha = 0.85f), Offset(x, yZero - h), Size((slot - 2.dp.toPx()).coerceAtLeast(3f), h), CornerRadius(3.dp.toPx()))
                        }
                    }

                    SparkChartType.BAR, SparkChartType.GROUPED_BAR, SparkChartType.STACKED_BAR, SparkChartType.STACKED_100_BAR -> {
                        val groupSlot = plotW / effCount.coerceAtLeast(1)
                        val groupW = (groupSlot * 0.66f).coerceAtMost(48.dp.toPx())
                        val is100 = chartType == SparkChartType.STACKED_100_BAR
                        val isStacked = chartType == SparkChartType.STACKED_BAR || is100 || (chartType == SparkChartType.BAR && stacked)
                        val yZero = yFor(0.0)
                        if (isStacked && viewSeries.size > 1) {
                            for (i in 0 until effCount) {
                                val cx = padLeft + (i + 0.5f) * groupSlot
                                val colTotal = if (is100) viewSeries.sumOf { abs(it.values.getOrElse(i) { 0.0 }) }.coerceAtLeast(1e-9) else 1.0
                                var accPos = 0.0
                                viewSeries.forEachIndexed { sIdx, s ->
                                    val rawV = s.values.getOrElse(i) { 0.0 }
                                    val v = if (is100) (abs(rawV) / colTotal) * 100.0 else rawV
                                    val yBottom = yFor(accPos)
                                    accPos += v
                                    val yTop = yFor(accPos)
                                    val h = (abs(yBottom - yTop) * progress).coerceAtLeast(2f)
                                    drawRoundRect(
                                        color = palette[sIdx % palette.size].copy(alpha = if (i == localSelectedIndex) 1f else 0.84f),
                                        topLeft = Offset(cx - groupW / 2f, min(yBottom, yTop)),
                                        size = Size(groupW, h),
                                        cornerRadius = CornerRadius(3.dp.toPx())
                                    )
                                }
                            }
                        } else {
                            val singleBarW = (groupW / viewSeries.size.coerceAtLeast(1)).coerceAtLeast(6.dp.toPx())
                            for (i in 0 until effCount) {
                                val startX = padLeft + (i + 0.5f) * groupSlot - groupW / 2f
                                viewSeries.forEachIndexed { sIdx, s ->
                                    val v = s.values.getOrElse(i) { 0.0 }
                                    val yVal = yFor(v)
                                    val barTop = if (v >= 0.0) yZero - (yZero - yVal) * progress else yZero
                                    val barH = (abs(yZero - yVal) * progress).coerceAtLeast(2f)
                                    val barCol = if (payload.isProfitLoss || (axisSpec.min < 0 && viewSeries.size == 1)) {
                                        if (v >= 0.0) PROFIT_GREEN else LOSS_RED
                                    } else {
                                        palette[sIdx % palette.size]
                                    }
                                    drawRoundRect(
                                        color = barCol.copy(alpha = if (i == localSelectedIndex) 1f else 0.84f),
                                        topLeft = Offset(startX + sIdx * singleBarW + 1.dp.toPx(), barTop),
                                        size = Size((singleBarW - 2.dp.toPx()).coerceAtLeast(3f), barH),
                                        cornerRadius = CornerRadius(4.dp.toPx())
                                    )
                                }
                            }
                        }
                    }

                    SparkChartType.COMBO -> {
                        val barSeries = viewSeries.first()
                        val lineSeries = viewSeries.getOrNull(1)
                        val groupSlot = plotW / effCount.coerceAtLeast(1)
                        val barW = (groupSlot * 0.54f).coerceAtMost(36.dp.toPx())
                        val yZero = yFor(0.0)
                        for (i in 0 until effCount) {
                            val cx = padLeft + (i + 0.5f) * groupSlot
                            val v = barSeries.values.getOrElse(i) { 0.0 }
                            val yVal = yFor(v)
                            val barTop = if (v >= 0.0) yZero - (yZero - yVal) * progress else yZero
                            val barH = (abs(yZero - yVal) * progress).coerceAtLeast(2f)
                            drawRoundRect(
                                color = palette.first().copy(alpha = 0.78f),
                                topLeft = Offset(cx - barW / 2f, barTop),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(4.dp.toPx())
                            )
                        }
                        if (lineSeries != null && lineSeries.values.isNotEmpty()) {
                            val secAxis = SparkChartMath.computeNiceAxis(
                                lineSeries.values.minOrNull() ?: 0.0,
                                lineSeries.values.maxOrNull() ?: 10.0,
                                desiredTickCount = 5,
                                forceIncludeZero = false
                            )
                            val linePath = Path()
                            lineSeries.values.forEachIndexed { i, v ->
                                val cx = padLeft + (i + 0.5f) * groupSlot
                                val cy = padTop + plotH * (1f - ((v - secAxis.min) / secAxis.range).toFloat().coerceIn(0f, 1f))
                                if (i == 0) linePath.moveTo(cx, cy) else linePath.lineTo(cx, cy)
                            }
                            drawPath(linePath, color = palette.getOrElse(1) { PROFIT_GREEN }, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }

                    SparkChartType.SCATTER, SparkChartType.BUBBLE -> {
                        val allBubbles = viewSeries.flatMap { it.bubbleSizes }
                        val maxB = allBubbles.maxOrNull()?.coerceAtLeast(1.0) ?: 10.0
                        viewSeries.forEachIndexed { sIdx, s ->
                            val c = palette[sIdx % palette.size]
                            s.values.forEachIndexed { i, v ->
                                val cx = xFor(i)
                                val cy = yFor(v)
                                val rPx = if (chartType == SparkChartType.BUBBLE) {
                                    val bVal = s.bubbleSizes.getOrElse(i) { 5.0 }
                                    (5.dp.toPx() + 14.dp.toPx() * (bVal / maxB).toFloat().coerceIn(0f, 1f)) * progress
                                } else {
                                    (if (i == localSelectedIndex) 7.dp.toPx() else 5.dp.toPx()) * progress
                                }
                                drawCircle(
                                    color = c.copy(alpha = if (i == localSelectedIndex) 0.95f else 0.72f),
                                    radius = rPx,
                                    center = Offset(cx, cy)
                                )
                                if (chartType == SparkChartType.BUBBLE) {
                                    drawCircle(color = c, radius = rPx, center = Offset(cx, cy), style = Stroke(width = 1.5.dp.toPx()))
                                }
                            }
                        }
                    }

                    else -> {
                        // LINE / MULTI_LINE / AREA / STACKED_AREA
                        val isArea = chartType == SparkChartType.AREA || chartType == SparkChartType.STACKED_AREA
                        val yZero = yFor(0.0)
                        viewSeries.forEachIndexed { sIdx, s ->
                            val c = palette[sIdx % palette.size]
                            if (s.values.isEmpty()) return@forEachIndexed
                            val linePath = Path()
                            val areaPath = Path()
                            val visIdx = ((s.values.size - 1) * progress).roundToInt().coerceIn(0, s.values.lastIndex)
                            s.values.forEachIndexed { i, v ->
                                if (i > visIdx && progress < 0.99f) return@forEachIndexed
                                val x = xFor(i)
                                val y = yFor(v)
                                if (i == 0) {
                                    linePath.moveTo(x, y)
                                    areaPath.moveTo(x, yZero)
                                    areaPath.lineTo(x, y)
                                } else {
                                    linePath.lineTo(x, y)
                                    areaPath.lineTo(x, y)
                                }
                                if (i == visIdx || i == s.values.lastIndex) {
                                    areaPath.lineTo(x, yZero)
                                    areaPath.close()
                                }
                            }
                            if (isArea || (sIdx == 0 && viewSeries.size == 1)) {
                                if (payload.isProfitLoss && axisSpec.min < 0 && axisSpec.max > 0) {
                                    val zeroStop = ((yZero - padTop) / plotH).coerceIn(0.05f, 0.95f)
                                    drawPath(
                                        path = areaPath,
                                        brush = Brush.verticalGradient(
                                            0.0f to PROFIT_GREEN.copy(alpha = 0.28f),
                                            zeroStop to PROFIT_GREEN.copy(alpha = 0.04f),
                                            zeroStop to LOSS_RED.copy(alpha = 0.04f),
                                            1.0f to LOSS_RED.copy(alpha = 0.28f),
                                            startY = padTop,
                                            endY = padTop + plotH
                                        )
                                    )
                                } else {
                                    drawPath(
                                        path = areaPath,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(c.copy(alpha = if (isArea) 0.26f else 0.14f), Color.Transparent),
                                            startY = padTop,
                                            endY = padTop + plotH
                                        )
                                    )
                                }
                            }
                            val dashPattern = when (sIdx) {
                                1 -> PathEffect.dashPathEffect(floatArrayOf(12f, 6f))
                                2 -> PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                                else -> null
                            }
                            val lineCol = if (payload.isProfitLoss && viewSeries.size == 1) {
                                if ((s.values.lastOrNull() ?: 0.0) >= 0.0) PROFIT_GREEN else LOSS_RED
                            } else c
                            drawPath(
                                path = linePath,
                                color = lineCol,
                                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (viewSeries.size > 1) dashPattern else null)
                            )
                        }
                    }
                }

                // Optional annotations marker
                payload.annotations.forEach { ann ->
                    val idx = ann.index?.let { it - startIdx }
                    if (idx != null && idx in 0 until effCount) {
                        val ax = xFor(idx)
                        drawLine(
                            color = palette.last().copy(alpha = 0.55f),
                            start = Offset(ax, padTop),
                            end = Offset(ax, padTop + plotH),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                        )
                    }
                }

                // Active scrubber vertical rule + marker dots
                val selX = if (chartType in setOf(SparkChartType.BAR, SparkChartType.GROUPED_BAR, SparkChartType.STACKED_BAR, SparkChartType.STACKED_100_BAR, SparkChartType.WATERFALL, SparkChartType.CANDLESTICK, SparkChartType.COMBO)) {
                    val slot = plotW / effCount.coerceAtLeast(1)
                    padLeft + (localSelectedIndex + 0.5f) * slot
                } else {
                    xFor(localSelectedIndex)
                }
                drawLine(
                    color = textColor.copy(alpha = 0.45f),
                    start = Offset(selX, padTop),
                    end = Offset(selX, padTop + plotH),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
                if (chartType !in setOf(SparkChartType.HISTOGRAM, SparkChartType.BOX_PLOT, SparkChartType.WATERFALL, SparkChartType.CANDLESTICK)) {
                    viewSeries.forEachIndexed { sIdx, s ->
                        val v = s.values.getOrNull(localSelectedIndex) ?: return@forEachIndexed
                        val cy = yFor(v)
                        val c = if (payload.isProfitLoss && viewSeries.size == 1) {
                            if (v >= 0.0) PROFIT_GREEN else LOSS_RED
                        } else palette[sIdx % palette.size]
                        drawCircle(color = c.copy(alpha = 0.24f), radius = 8.5.dp.toPx(), center = Offset(selX, cy))
                        drawCircle(color = c, radius = 4.5.dp.toPx(), center = Offset(selX, cy))
                        drawCircle(color = Color.White, radius = 2.dp.toPx(), center = Offset(selX, cy))
                    }
                }
            }

            // Y-axis tick labels matching exact 1-2-5 Nice Ticks (top = max, bottom = min)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(50.dp)
                    .fillMaxSize()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                axisSpec.ticks.reversed().forEach { tick ->
                    Text(
                        text = SparkChartMath.formatValue(tick, if (chartType == SparkChartType.STACKED_100_BAR) "%" else unit),
                        fontFamily = InterFont,
                        fontSize = 10.sp,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }

            // Smart floating tooltip on opposite side of scrubbed index
            val alignTooltipStart = localSelectedIndex >= (count / 2)
            Box(
                modifier = Modifier
                    .align(if (alignTooltipStart) Alignment.TopStart else Alignment.TopEnd)
                    .padding(start = if (alignTooltipStart) 54.dp else 8.dp, end = 8.dp, top = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tooltipBg.copy(alpha = 0.92f))
                    .padding(horizontal = 9.dp, vertical = 6.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = viewLabels.getOrElse(localSelectedIndex) { "" },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color.White
                    )
                    if (chartType == SparkChartType.CANDLESTICK && viewOhlc.getOrNull(localSelectedIndex) != null) {
                        val b = viewOhlc[localSelectedIndex]
                        Text(
                            text = "O:${SparkChartMath.formatValue(b.open, unit)} H:${SparkChartMath.formatValue(b.high, unit)} L:${SparkChartMath.formatValue(b.low, unit)} C:${SparkChartMath.formatValue(b.close, unit)}",
                            fontFamily = InterFont,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.92f)
                        )
                    } else {
                        viewSeries.forEachIndexed { sIdx, s ->
                            val v = s.values.getOrNull(localSelectedIndex) ?: return@forEachIndexed
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(palette[sIdx % palette.size]))
                                Text(
                                    text = "${s.name}: ${SparkChartMath.formatValue(v, unit)}",
                                    fontFamily = InterFont,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // X-axis tick row (<= 6 ticks)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 52.dp, end = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            visibleTickIndices.forEach { idx ->
                Text(
                    text = viewLabels.getOrElse(idx) { "" },
                    fontFamily = InterFont,
                    fontWeight = if (idx == localSelectedIndex) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 10.5.sp,
                    color = if (idx == localSelectedIndex) palette.first() else textColor,
                    maxLines = 1
                )
            }
        }
        if (xLabel.isNotBlank()) {
            Text(
                text = xLabel,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = textColor,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

private data class WaterfallEntry(val start: Double, val end: Double, val delta: Double, val isTotal: Boolean)

private fun buildWaterfallBars(values: List<Double>): List<WaterfallEntry> {
    if (values.isEmpty()) return emptyList()
    var running = 0.0
    val out = mutableListOf<WaterfallEntry>()
    values.forEach { d ->
        val next = running + d
        out.add(WaterfallEntry(running, next, d, false))
        running = next
    }
    out.add(WaterfallEntry(0.0, running, running, true))
    return out
}

private fun buildHistogramBins(values: List<Double>, binCount: Int = 6): List<Pair<String, Int>> {
    if (values.isEmpty()) return emptyList()
    val minV = values.minOrNull() ?: 0.0
    val maxV = values.maxOrNull() ?: 1.0
    val span = (maxV - minV).coerceAtLeast(1e-6)
    val n = binCount.coerceIn(3, 8)
    val step = span / n
    val counts = IntArray(n)
    values.forEach { v ->
        val bin = ((v - minV) / step).toInt().coerceIn(0, n - 1)
        counts[bin]++
    }
    return (0 until n).map { i ->
        val start = minV + i * step
        SparkChartMath.formatValue(start) to counts[i]
    }
}

@Composable
private fun ChartIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    bg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(16.dp))
        }
    }
}

private fun renderChartToPngBitmap(
    title: String,
    labels: List<String>,
    series: List<SparkChartSeries>,
    unit: String,
    palette: List<Color>,
    isDark: Boolean,
    isProfitLoss: Boolean = false
): Bitmap {
    val w = 1200
    val h = 720
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    canvas.drawColor(if (isDark) AndroidColor.parseColor("#0E0E11") else AndroidColor.WHITE)

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (isDark) AndroidColor.WHITE else AndroidColor.parseColor("#111216")
        textSize = 40f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    canvas.drawText(title.take(48), 56f, 82f, titlePaint)

    val padL = 126f
    val padR = 56f
    val padT = 140f
    val padB = 96f
    val plotW = w - padL - padR
    val plotH = h - padT - padB

    val vals = series.flatMap { it.values }
    val minRaw = vals.minOrNull() ?: 0.0
    val maxRaw = vals.maxOrNull() ?: 10.0
    val axis = SparkChartMath.computeNiceAxis(minRaw, maxRaw, desiredTickCount = 5, forceIncludeZero = isProfitLoss || (minRaw < 0 && maxRaw > 0))

    val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (isDark) AndroidColor.parseColor("#26262F") else AndroidColor.parseColor("#E5E7EC")
        strokeWidth = 2f
    }
    val zeroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (isDark) AndroidColor.parseColor("#525262") else AndroidColor.parseColor("#9CA3AF")
        strokeWidth = 3f
    }
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (isDark) AndroidColor.parseColor("#9CA3AF") else AndroidColor.parseColor("#5F636E")
        textSize = 24f
    }
    axis.ticks.forEach { tick ->
        val y = padT + plotH * (1f - ((tick - axis.min) / axis.range).toFloat().coerceIn(0f, 1f))
        val isZero = abs(tick) < axis.step * 1e-6
        canvas.drawLine(padL, y, w - padR, y, if (isZero) zeroPaint else gridPaint)
        canvas.drawText(SparkChartMath.formatValue(tick, unit), 24f, y + 8f, labelPaint)
    }

    val count = labels.size.coerceAtLeast(2)
    series.forEachIndexed { sIdx, s ->
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette[sIdx % palette.size].toArgb()
            strokeWidth = 7f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val path = android.graphics.Path()
        s.values.forEachIndexed { i, v ->
            val x = padL + (i.toFloat() / (count - 1)) * plotW
            val y = padT + plotH * (1f - ((v - axis.min) / axis.range).toFloat().coerceIn(0f, 1f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)
    }
    return bmp
}
