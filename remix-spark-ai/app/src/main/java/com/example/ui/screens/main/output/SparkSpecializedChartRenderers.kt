package com.example.ui.screens.main.output

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.chat.output.SparkBoxStat
import com.example.data.chat.output.SparkChartMath
import com.example.data.chat.output.SparkChartPayload
import com.example.data.chat.output.SparkChartSeries
import com.example.data.chat.output.SparkChartType
import com.example.data.chat.output.SparkHeatmapData
import com.example.data.chat.output.SparkOhlcBar
import com.example.data.chat.output.SparkTreemapNode
import com.example.ui.theme.InterFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal val PROFIT_GREEN = Color(0xFF10B981)
internal val LOSS_RED = Color(0xFFEF4444)

@Composable
internal fun PieOrDonutChartView(
    labels: List<String>,
    values: List<Double>,
    isDonut: Boolean,
    unit: String,
    palette: List<Color>,
    progress: Float,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    val total = values.sumOf { abs(it) }.coerceAtLeast(1e-9)
    Row(
        modifier = modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Canvas(
            modifier = Modifier
                .size(164.dp)
                .pointerInput(values) {
                    detectTapGestures { pos ->
                        val dx = pos.x - size.width / 2f
                        val dy = pos.y - size.height / 2f
                        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                        if (deg < 0f) deg += 360f
                        var acc = 0f
                        values.forEachIndexed { idx, v ->
                            val sweep = (abs(v) / total * 360.0).toFloat()
                            if (deg in acc..(acc + sweep)) onSelectIndex(idx)
                            acc += sweep
                        }
                    }
                }
        ) {
            val strokeW = 28.dp.toPx()
            val d = min(size.width, size.height) - (if (isDonut) strokeW else 8.dp.toPx())
            val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            var startAngle = -90f
            values.forEachIndexed { idx, v ->
                val sweep = (abs(v) / total * 360.0).toFloat() * progress
                val isSel = idx == selectedIndex
                if (isDonut) {
                    drawArc(
                        color = palette[idx % palette.size],
                        startAngle = startAngle,
                        sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = Size(d, d),
                        style = Stroke(width = if (isSel) strokeW + 6.dp.toPx() else strokeW, cap = StrokeCap.Butt)
                    )
                } else {
                    val pad = if (isSel) 0f else 4.dp.toPx()
                    drawArc(
                        color = palette[idx % palette.size],
                        startAngle = startAngle,
                        sweepAngle = (sweep - 1.2f).coerceAtLeast(1f),
                        useCenter = true,
                        topLeft = Offset(topLeft.x + pad, topLeft.y + pad),
                        size = Size((d - pad * 2f).coerceAtLeast(1f), (d - pad * 2f).coerceAtLeast(1f))
                    )
                }
                startAngle += sweep
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            labels.take(5).forEachIndexed { idx, lbl ->
                val v = values.getOrElse(idx) { 0.0 }
                val pct = ((abs(v) / total) * 100.0).roundToInt()
                val c = palette[idx % palette.size]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (idx == selectedIndex) c.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelectIndex(idx) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(c))
                        Text(
                            text = lbl,
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "$pct% (${SparkChartMath.formatValue(v, unit)})",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = c,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun HorizontalBarChartView(
    labels: List<String>,
    values: List<Double>,
    isProfitLoss: Boolean,
    unit: String,
    palette: List<Color>,
    gridColor: Color,
    textColor: Color,
    progress: Float,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxAbs = values.maxOfOrNull { abs(it) }?.coerceAtLeast(1e-9) ?: 1.0
    val hasNeg = values.any { it < 0.0 }
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        labels.take(6).forEachIndexed { idx, lbl ->
            val v = values.getOrElse(idx) { 0.0 }
            val frac = (abs(v) / maxAbs).toFloat().coerceIn(0.03f, 1f) * progress
            val barColor = when {
                isProfitLoss || hasNeg -> if (v >= 0.0) PROFIT_GREEN else LOSS_RED
                else -> palette[idx % palette.size]
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (idx == selectedIndex) barColor.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { onSelectIndex(idx) }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = lbl,
                        fontFamily = InterFont,
                        fontWeight = if (idx == selectedIndex) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = SparkChartMath.formatValue(v, unit),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = barColor
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(gridColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }
}

@Composable
internal fun GaugeChartView(
    payload: SparkChartPayload,
    progress: Float,
    primaryText: Color,
    secondaryText: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    val rawVal = payload.series.firstOrNull()?.values?.lastOrNull() ?: 0.0
    val minV = payload.gaugeMin
    val maxV = payload.gaugeMax.takeIf { it > minV } ?: (minV + 100.0)
    val frac = ((rawVal - minV) / (maxV - minV)).toFloat().coerceIn(0f, 1f) * progress
    val gaugeColor = when {
        frac >= 0.7f -> PROFIT_GREEN
        frac >= 0.4f -> Color(0xFFF59E0B)
        else -> LOSS_RED
    }
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
            val d = min(size.width, size.height * 1.5f)
            val strokeW = 22.dp.toPx()
            val topLeft = Offset((size.width - d) / 2f, (size.height - d * 0.55f) / 2f)
            drawArc(
                color = gridColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = Size(d, d),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            drawArc(
                color = gaugeColor,
                startAngle = 180f,
                sweepAngle = 180f * frac,
                useCenter = false,
                topLeft = topLeft,
                size = Size(d, d),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            // Optional target tick
            payload.targetValue?.let { target ->
                val tFrac = ((target - minV) / (maxV - minV)).toFloat().coerceIn(0f, 1f)
                val angleRad = Math.toRadians(180.0 + 180.0 * tFrac)
                val cx = topLeft.x + d / 2f
                val cy = topLeft.y + d / 2f
                val rIn = d / 2f - strokeW * 0.7f
                val rOut = d / 2f + strokeW * 0.7f
                drawLine(
                    color = primaryText,
                    start = Offset(cx + (rIn * cos(angleRad)).toFloat(), cy + (rIn * sin(angleRad)).toFloat()),
                    end = Offset(cx + (rOut * cos(angleRad)).toFloat(), cy + (rOut * sin(angleRad)).toFloat()),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 42.dp)) {
            Text(
                text = SparkChartMath.formatValue(rawVal, payload.unit),
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = primaryText
            )
            Text(
                text = "Range ${SparkChartMath.formatValue(minV, payload.unit)} – ${SparkChartMath.formatValue(maxV, payload.unit)}",
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                color = secondaryText
            )
        }
    }
}

@Composable
internal fun FunnelChartView(
    labels: List<String>,
    values: List<Double>,
    unit: String,
    palette: List<Color>,
    progress: Float,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val maxVal = values.maxOfOrNull { abs(it) }?.coerceAtLeast(1e-9) ?: 1.0
    val firstVal = abs(values.firstOrNull() ?: maxVal).coerceAtLeast(1e-9)
    Column(
        modifier = modifier.fillMaxSize().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val visibleCount = labels.size.coerceAtMost(6)
        for (idx in 0 until visibleCount) {
            val v = values.getOrElse(idx) { 0.0 }
            val widthFrac = ((abs(v) / maxVal).toFloat().coerceIn(0.18f, 1f)) * progress
            val convPct = ((abs(v) / firstVal) * 100.0).roundToInt()
            val c = palette[idx % palette.size]
            Box(
                modifier = Modifier
                    .fillMaxWidth(widthFrac)
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (idx == selectedIndex) c else c.copy(alpha = 0.82f))
                    .clickable { onSelectIndex(idx) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = labels.getOrElse(idx) { "" },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${SparkChartMath.formatValue(v, unit)} ($convPct%)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
internal fun TreemapChartView(
    payload: SparkChartPayload,
    palette: List<Color>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val nodes = remember(payload) {
        if (payload.treemapNodes.isNotEmpty()) {
            payload.treemapNodes.sortedByDescending { it.value }
        } else {
            val vals = payload.series.firstOrNull()?.values.orEmpty()
            payload.labels.mapIndexed { idx, lbl ->
                SparkTreemapNode(lbl, abs(vals.getOrElse(idx) { 0.0 }))
            }.sortedByDescending { it.value }
        }
    }
    val total = nodes.sumOf { it.value }.coerceAtLeast(1e-9)
    val row1 = nodes.take(2)
    val row2 = nodes.drop(2).take(4)

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (row1.isNotEmpty()) {
            val row1Sum = row1.sumOf { it.value }.coerceAtLeast(1e-9)
            val row1Weight = (row1Sum / total).toFloat().coerceIn(0.35f, 0.72f)
            Row(
                modifier = Modifier.fillMaxWidth().weight(row1Weight),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row1.forEachIndexed { idx, node ->
                    val w = (node.value / row1Sum).toFloat().coerceAtLeast(0.15f)
                    val c = palette[idx % palette.size]
                    val pct = ((node.value / total) * 100.0).roundToInt()
                    Box(
                        modifier = Modifier
                            .weight(w)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (idx == selectedIndex) c else c.copy(alpha = 0.86f))
                            .clickable { onSelectIndex(idx) }
                            .padding(8.dp)
                    ) {
                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            Text(node.label, fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${SparkChartMath.formatValue(node.value, payload.unit)} · $pct%", fontFamily = InterFont, fontSize = 11.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 1)
                        }
                    }
                }
            }
        }
        if (row2.isNotEmpty()) {
            val row2Sum = row2.sumOf { it.value }.coerceAtLeast(1e-9)
            Row(
                modifier = Modifier.fillMaxWidth().weight(0.4f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row2.forEachIndexed { subIdx, node ->
                    val idx = subIdx + row1.size
                    val w = (node.value / row2Sum).toFloat().coerceAtLeast(0.12f)
                    val c = palette[idx % palette.size]
                    val pct = ((node.value / total) * 100.0).roundToInt()
                    Box(
                        modifier = Modifier
                            .weight(w)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (idx == selectedIndex) c else c.copy(alpha = 0.82f))
                            .clickable { onSelectIndex(idx) }
                            .padding(6.dp)
                    ) {
                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            Text(node.label, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$pct%", fontFamily = InterFont, fontSize = 10.sp, color = Color.White.copy(alpha = 0.9f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HeatmapChartView(
    heatmap: SparkHeatmapData,
    palette: List<Color>,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val allVals = remember(heatmap) { heatmap.matrix.flatten() }
    val minV = allVals.minOrNull() ?: 0.0
    val maxV = allVals.maxOrNull() ?: 1.0
    val span = (maxV - minV).coerceAtLeast(1e-9)
    val baseColor = palette.first()

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (heatmap.xLabels.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().padding(start = 52.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                heatmap.xLabels.forEach { xLbl ->
                    Text(
                        text = xLbl,
                        fontFamily = InterFont,
                        fontSize = 10.sp,
                        color = secondaryText,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        heatmap.matrix.forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = heatmap.yLabels.getOrElse(rIdx) { "${rIdx + 1}" },
                    fontFamily = InterFont,
                    fontSize = 10.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(49.dp)
                )
                row.forEach { cellVal ->
                    val norm = ((cellVal - minV) / span).toFloat().coerceIn(0.08f, 1f)
                    val cellColor = if (minV < 0.0 && maxV > 0.0) {
                        if (cellVal >= 0) PROFIT_GREEN.copy(alpha = (0.18f + 0.72f * (cellVal / maxV).toFloat()).coerceIn(0.15f, 0.92f))
                        else LOSS_RED.copy(alpha = (0.18f + 0.72f * (cellVal / minV).toFloat()).coerceIn(0.15f, 0.92f))
                    } else {
                        baseColor.copy(alpha = (0.12f + 0.8f * norm).coerceIn(0.12f, 0.94f))
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(cellColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = SparkChartMath.formatValue(cellVal),
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = if (norm > 0.55f) Color.White else primaryText,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RadarChartView(
    labels: List<String>,
    series: List<SparkChartSeries>,
    palette: List<Color>,
    gridColor: Color,
    textColor: Color,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val axisCount = labels.size.coerceAtLeast(3)
    val maxVal = series.flatMap { it.values }.maxOfOrNull { abs(it) }?.coerceAtLeast(1e-9) ?: 1.0
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize().padding(22.dp)) {
            val radius = min(size.width, size.height) / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f

            // Concentric rings (4)
            for (ring in 1..4) {
                val r = radius * (ring / 4f)
                val ringPath = Path()
                for (i in 0 until axisCount) {
                    val angle = -PI / 2.0 + (2.0 * PI * i / axisCount)
                    val px = cx + (r * cos(angle)).toFloat()
                    val py = cy + (r * sin(angle)).toFloat()
                    if (i == 0) ringPath.moveTo(px, py) else ringPath.lineTo(px, py)
                }
                ringPath.close()
                drawPath(ringPath, color = gridColor, style = Stroke(width = 1.dp.toPx()))
            }

            // Spokes
            for (i in 0 until axisCount) {
                val angle = -PI / 2.0 + (2.0 * PI * i / axisCount)
                drawLine(
                    color = gridColor,
                    start = Offset(cx, cy),
                    end = Offset(cx + (radius * cos(angle)).toFloat(), cy + (radius * sin(angle)).toFloat()),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Series polygons
            series.forEachIndexed { sIdx, s ->
                val c = palette[sIdx % palette.size]
                val poly = Path()
                for (i in 0 until axisCount) {
                    val v = abs(s.values.getOrElse(i) { 0.0 })
                    val r = radius * (v / maxVal).toFloat().coerceIn(0f, 1f) * progress
                    val angle = -PI / 2.0 + (2.0 * PI * i / axisCount)
                    val px = cx + (r * cos(angle)).toFloat()
                    val py = cy + (r * sin(angle)).toFloat()
                    if (i == 0) poly.moveTo(px, py) else poly.lineTo(px, py)
                }
                poly.close()
                drawPath(poly, color = c.copy(alpha = 0.18f))
                drawPath(poly, color = c, style = Stroke(width = 2.2.dp.toPx(), join = StrokeJoin.Round))
            }
        }
        // Compact axis badges on bottom edge
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            labels.take(6).forEach { lbl ->
                Text(lbl, fontFamily = InterFont, fontSize = 10.sp, color = textColor, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun KpiSparklineCardsView(
    labels: List<String>,
    series: List<SparkChartSeries>,
    unit: String,
    palette: List<Color>,
    subSurface: Color,
    primaryText: Color,
    secondaryText: Color,
    progress: Float,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        series.take(3).forEachIndexed { sIdx, s ->
            val c = palette[sIdx % palette.size]
            val delta = SparkChartMath.computeDelta(s.values, unit)
            val latest = s.values.lastOrNull() ?: 0.0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(subSurface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.name, fontFamily = InterFont, fontSize = 11.5.sp, color = secondaryText, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(SparkChartMath.formatValue(latest, unit), fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = primaryText)
                        if (delta != null) {
                            val dCol = if (delta.isPositive) PROFIT_GREEN else LOSS_RED
                            Text(delta.formattedBadge, fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = dCol)
                        }
                    }
                    Text(labels.lastOrNull().orEmpty(), fontFamily = InterFont, fontSize = 10.sp, color = secondaryText)
                }
                Canvas(modifier = Modifier.width(108.dp).height(42.dp)) {
                    val minV = s.values.minOrNull() ?: 0.0
                    val maxV = s.values.maxOrNull() ?: 1.0
                    val span = (maxV - minV).coerceAtLeast(1e-9)
                    val path = Path()
                    val count = s.values.size.coerceAtLeast(1)
                    val visCount = ((count - 1) * progress).roundToInt().coerceIn(0, s.values.lastIndex)
                    s.values.forEachIndexed { idx, v ->
                        if (idx > visCount && progress < 0.99f) return@forEachIndexed
                        val x = if (count <= 1) size.width / 2f else (idx.toFloat() / (count - 1)) * size.width
                        val y = size.height * (1f - ((v - minV) / span).toFloat())
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = c, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}
