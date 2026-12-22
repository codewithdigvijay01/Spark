package com.example.data.chat.output

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SPARK AI — Chat Output Update v1 / v1.1 (`chat_output_v1`, `blocks_v11`) Block Models & Telemetry.
 */
enum class SparkBlockType(val wireName: String, val loadingLabel: String, val ttsLabel: String) {
    ASK("ask", "Preparing quick questions…", "Quick questions card"),
    FORK("fork", "Preparing options to choose from…", "Choice options card"),
    IMAGES("images", "Fetching visual references…", "Image gallery"),
    CHART("chart", "Building interactive chart…", "Interactive chart"),
    COMPARE("compare", "Building comparison table…", "Comparison card"),
    FILETREE("filetree", "Mapping project roadmap…", "Project file roadmap"),
    UI("ui", "Building preview…", "Interactive UI preview"),
    LINKS("links", "Collecting verified links…", "Verified links"),
    SUGGEST("suggest", "", "Suggested follow-ups"),
    UNKNOWN("unknown", "Loading block…", "Structured block");

    companion object {
        /**
         * SH3 Alias Map — resolves canonical block types AND common model alias mistakes
         * (e.g., `type="line"` -> CHART with variant LINE; `type="pie"` -> CHART with variant PIE).
         */
        fun fromWireWithVariant(raw: String?): Pair<SparkBlockType, SparkChartType?> {
            val clean = raw?.trim()?.lowercase()?.replace("-", "_")?.replace(" ", "_").orEmpty()
            return when (clean) {
                "chart", "graph", "plot", "chart_data" -> CHART to null
                "line", "line_chart", "linechart" -> CHART to SparkChartType.LINE
                "multi_line", "multiline", "multi_line_chart" -> CHART to SparkChartType.MULTI_LINE
                "bar", "bar_chart", "barchart" -> CHART to SparkChartType.BAR
                "grouped_bar", "grouped_barchart" -> CHART to SparkChartType.GROUPED_BAR
                "stacked_bar", "stacked_barchart" -> CHART to SparkChartType.STACKED_BAR
                "stacked_100_bar", "stacked_100", "percent_bar" -> CHART to SparkChartType.STACKED_100_BAR
                "combo", "combo_chart", "dual_axis" -> CHART to SparkChartType.COMBO
                "hbar", "horizontal_bar", "hbar_chart" -> CHART to SparkChartType.HBAR
                "area", "area_chart", "areachart" -> CHART to SparkChartType.AREA
                "stacked_area", "stacked_areachart" -> CHART to SparkChartType.STACKED_AREA
                "pie", "pie_chart", "piechart" -> CHART to SparkChartType.PIE
                "donut", "donut_chart", "doughnut" -> CHART to SparkChartType.DONUT
                "scatter", "scatter_plot", "scatterplot" -> CHART to SparkChartType.SCATTER
                "bubble", "bubble_chart" -> CHART to SparkChartType.BUBBLE
                "histogram", "hist" -> CHART to SparkChartType.HISTOGRAM
                "box_plot", "boxplot", "whisker" -> CHART to SparkChartType.BOX_PLOT
                "heatmap", "heat_map" -> CHART to SparkChartType.HEATMAP
                "radar", "spider", "radar_chart" -> CHART to SparkChartType.RADAR
                "waterfall", "waterfall_chart" -> CHART to SparkChartType.WATERFALL
                "candlestick", "ohlc", "kline", "k_line" -> CHART to SparkChartType.CANDLESTICK
                "gauge", "gauge_chart", "meter" -> CHART to SparkChartType.GAUGE
                "funnel", "funnel_chart" -> CHART to SparkChartType.FUNNEL
                "treemap", "tree_map" -> CHART to SparkChartType.TREEMAP
                "kpi", "sparkline", "kpi_sparkline" -> CHART to SparkChartType.KPI_SPARKLINE

                "images", "image", "photos", "photo", "pictures", "picture", "gallery" -> IMAGES to null
                "compare", "table", "comparison", "versus", "vs" -> COMPARE to null
                "filetree", "file_tree", "files", "tree", "roadmap" -> FILETREE to null
                "ask", "question", "questions", "form", "clarify" -> ASK to null
                "ui", "preview", "app", "screen", "html", "webpage", "mockup", "prototype" -> UI to null
                "fork", "options", "choice", "choices" -> FORK to null
                "links", "link", "resources", "citations" -> LINKS to null
                "suggest", "suggestions", "followup", "followups", "next_steps" -> SUGGEST to null
                else -> (entries.firstOrNull { it.wireName == clean } ?: UNKNOWN) to null
            }
        }

        fun fromWire(raw: String?): SparkBlockType = fromWireWithVariant(raw).first
    }
}

sealed interface SparkContentSegment {
    data class Markdown(val text: String) : SparkContentSegment

    data class StreamingSkeleton(
        val type: SparkBlockType,
        val title: String? = null
    ) : SparkContentSegment

    data class RenderedBlock(
        val blockId: String,
        val payload: SparkBlockPayload,
        val wasRecovered: Boolean = false
    ) : SparkContentSegment

    data class MalformedBlock(
        val rawType: String,
        val rawPayload: String,
        val reason: String,
        val resolvedType: SparkBlockType = SparkBlockType.fromWire(rawType)
    ) : SparkContentSegment
}

sealed interface SparkBlockPayload {
    val blockType: SparkBlockType
    val title: String
}

// ---------- F7: Ask Card ----------
enum class AskGroupType { SINGLE, MULTI, PILLS, TEXT }

data class AskQuestionGroup(
    val key: String,
    val label: String,
    val type: AskGroupType = AskGroupType.SINGLE,
    val required: Boolean = true,
    val recommended: String? = null,
    val allowOther: Boolean = true,
    val multiline: Boolean = false,
    val placeholder: String? = null,
    val options: List<String> = emptyList(),
    val optionHints: Map<String, String> = emptyMap(),
    val optionIds: Map<String, String> = emptyMap()
)

data class SparkAskPayload(
    val id: String,
    override val title: String,
    val subtitle: String? = null,
    val groups: List<AskQuestionGroup>,
    val submitLabel: String = "Continue",
    val skipLabel: String = "Skip — Spark decide kare"
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.ASK
}

// ---------- F8: Fork Card ----------
data class ForkOption(
    val id: String,
    val title: String,
    val summary: String,
    val preview: String? = null,
    val why: String? = null,
    val badge: String? = null
)

data class SparkForkPayload(
    val id: String,
    override val title: String,
    val options: List<ForkOption>,
    val allowBoth: Boolean = true,
    val allowOther: Boolean = true
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.FORK
}

// ---------- F3: Images Block ----------
enum class ImageBlockLayout { MOSAIC, HERO, PAIR, THUMBS, CAROUSEL }

data class ImageQueryItem(
    val query: String,
    val title: String? = null,
    val caption: String? = null,
    val intent: String = "general",
    val directUrl: String? = null
)

data class SparkImagesPayload(
    override val title: String,
    val layout: ImageBlockLayout,
    val query: String,
    val items: List<ImageQueryItem>,
    val maxCount: Int = 6
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.IMAGES
}

// ---------- F4: Interactive Chart Block ----------
enum class SparkChartType(val wire: String, val label: String) {
    LINE("line", "Line"),
    MULTI_LINE("multi_line", "Multi-Line"),
    AREA("area", "Area"),
    STACKED_AREA("stacked_area", "Stacked Area"),
    BAR("bar", "Bar"),
    HBAR("hbar", "Horizontal Bar"),
    GROUPED_BAR("grouped_bar", "Grouped Bar"),
    STACKED_BAR("stacked_bar", "Stacked Bar"),
    STACKED_100_BAR("stacked_100_bar", "100% Stacked"),
    COMBO("combo", "Combo"),
    PIE("pie", "Pie"),
    DONUT("donut", "Donut"),
    SCATTER("scatter", "Scatter"),
    BUBBLE("bubble", "Bubble"),
    HISTOGRAM("histogram", "Histogram"),
    BOX_PLOT("box_plot", "Box Plot"),
    HEATMAP("heatmap", "Heatmap"),
    RADAR("radar", "Radar"),
    WATERFALL("waterfall", "Waterfall"),
    CANDLESTICK("candlestick", "Candlestick"),
    GAUGE("gauge", "Gauge"),
    FUNNEL("funnel", "Funnel"),
    TREEMAP("treemap", "Treemap"),
    KPI_SPARKLINE("kpi_sparkline", "KPI Cards");

    companion object {
        fun fromWire(raw: String?): SparkChartType {
            val clean = raw?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_').orEmpty()
            return when (clean) {
                "horizontal_bar" -> HBAR
                "doughnut" -> DONUT
                "ohlc", "kline", "k_line" -> CANDLESTICK
                "boxplot" -> BOX_PLOT
                "heat_map" -> HEATMAP
                "spider" -> RADAR
                "tree_map" -> TREEMAP
                "kpi", "sparkline" -> KPI_SPARKLINE
                "hist" -> HISTOGRAM
                "stacked_100", "percent_bar" -> STACKED_100_BAR
                "multiline" -> MULTI_LINE
                "dual_axis" -> COMBO
                else -> entries.firstOrNull { it.wire.equals(clean, ignoreCase = true) } ?: LINE
            }
        }

        fun compatibleVariantsFor(payload: SparkChartPayload): List<SparkChartType> {
            val current = payload.chartType
            return when {
                current == CANDLESTICK || payload.ohlcBars.isNotEmpty() ->
                    listOf(CANDLESTICK, LINE, AREA, BAR)
                current == HEATMAP || payload.heatmap != null ->
                    listOf(HEATMAP, BAR)
                current == BOX_PLOT || payload.boxStats.isNotEmpty() ->
                    listOf(BOX_PLOT, BAR)
                current == GAUGE ->
                    listOf(GAUGE, BAR)
                current == FUNNEL ->
                    listOf(FUNNEL, HBAR, BAR)
                current == TREEMAP || payload.treemapNodes.isNotEmpty() ->
                    listOf(TREEMAP, DONUT, PIE, HBAR)
                current == RADAR ->
                    listOf(RADAR, MULTI_LINE, GROUPED_BAR)
                current == PIE || current == DONUT ->
                    listOf(DONUT, PIE, HBAR, BAR, TREEMAP)
                current == SCATTER || current == BUBBLE ->
                    listOf(current, LINE, BAR)
                current == HISTOGRAM ->
                    listOf(HISTOGRAM, BAR, LINE)
                payload.series.size > 1 ->
                    listOf(MULTI_LINE, GROUPED_BAR, STACKED_BAR, STACKED_100_BAR, STACKED_AREA, COMBO, RADAR)
                        .distinct()
                else ->
                    listOf(LINE, AREA, BAR, HBAR, WATERFALL, KPI_SPARKLINE)
            }
        }
    }
}

data class SparkOhlcBar(
    val label: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double? = null
)

data class SparkBoxStat(
    val label: String,
    val min: Double,
    val q1: Double,
    val median: Double,
    val q3: Double,
    val max: Double
)

data class SparkHeatmapData(
    val xLabels: List<String>,
    val yLabels: List<String>,
    val matrix: List<List<Double>>
)

data class SparkTreemapNode(
    val label: String,
    val value: Double,
    val colorHex: String? = null
)

data class SparkChartAnnotation(
    val label: String,
    val index: Int? = null,
    val yValue: Double? = null
)

data class SparkChartSeries(
    val name: String,
    val values: List<Double>,
    val projectedFromIndex: Int? = null,
    val colorHex: String? = null,
    val secondaryValues: List<Double> = emptyList(),
    val bubbleSizes: List<Double> = emptyList(),
    val xValues: List<Double> = emptyList()
)

data class SparkChartPayload(
    val id: String,
    override val title: String,
    val chartType: SparkChartType,
    val xLabel: String = "",
    val yLabel: String = "",
    val unit: String = "",
    val isSampleData: Boolean = false,
    val source: String? = null,
    val stacked: Boolean = false,
    val labels: List<String>,
    val series: List<SparkChartSeries>,
    val subtitle: String? = null,
    val isProfitLoss: Boolean = false,
    val secondaryYLabel: String = "",
    val secondaryUnit: String = "",
    val ohlcBars: List<SparkOhlcBar> = emptyList(),
    val boxStats: List<SparkBoxStat> = emptyList(),
    val heatmap: SparkHeatmapData? = null,
    val treemapNodes: List<SparkTreemapNode> = emptyList(),
    val annotations: List<SparkChartAnnotation> = emptyList(),
    val gaugeMin: Double = 0.0,
    val gaugeMax: Double = 100.0,
    val targetValue: Double? = null
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.CHART
}

// ---------- F5: Compare Block ----------
data class CompareItemHeader(
    val name: String,
    val imageQuery: String? = null,
    val subtitle: String? = null,
    val bestFor: String? = null,
    val isWinner: Boolean = false
)

data class CompareMetricRow(
    val category: String,
    val metric: String,
    val values: List<String>,
    val scores: List<Float>? = null, // 0..100 for mini-bars
    val winnerIndex: Int? = null
)

data class SparkComparePayload(
    override val title: String,
    val verdict: String? = null,
    val items: List<CompareItemHeader>,
    val rows: List<CompareMetricRow>
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.COMPARE
}

// ---------- F6: File Roadmap Block ----------
enum class FileChangeAction(val badge: String) {
    NEW("NEW"),
    EDIT("EDIT"),
    DELETE("DELETE"),
    INFO("INFO");

    companion object {
        fun fromWire(raw: String?): FileChangeAction {
            return when (raw?.trim()?.uppercase()) {
                "NEW", "ADD", "CREATE" -> NEW
                "EDIT", "MODIFY", "UPDATE" -> EDIT
                "DELETE", "REMOVE", "DEL" -> DELETE
                else -> INFO
            }
        }
    }
}

data class FileRoadmapEntry(
    val path: String,
    val action: FileChangeAction = FileChangeAction.NEW,
    val note: String = "",
    val starterCode: String? = null
)

data class FileRoadmapPhase(
    val name: String,
    val items: List<FileRoadmapEntry>
)

data class SparkFileTreePayload(
    override val title: String,
    val phases: List<FileRoadmapPhase>
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.FILETREE
}

// ---------- F9: Sandboxed Live UI Preview Block ----------
data class SparkUiPreviewPayload(
    val id: String,
    override val title: String,
    val html: String,
    val version: Int = 1,
    val note: String = "Concept UI · Illustrative data"
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.UI
}

// ---------- §5 S5: Verified Rich Links Block ----------
data class SparkLinkItem(
    val url: String,
    val title: String? = null,
    val why: String? = null
)

data class SparkLinksPayload(
    override val title: String = "Recommended Links",
    val items: List<SparkLinkItem>
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.LINKS
}

// ---------- §7 N4: Follow-up Suggestions Block ----------
data class SparkSuggestPayload(
    override val title: String = "Follow-up suggestions",
    val items: List<String>
) : SparkBlockPayload {
    override val blockType: SparkBlockType = SparkBlockType.SUGGEST
}

// ---------- Structured Reply Codec (Hidden Protocol Tags) ----------
object SparkStructuredReplyCodec {
    private val HIDDEN_TAG_REGEX = Regex(
        """\n?\[(ask_answer|fork_choice|ui_edit|chart_edit|block_repair)\s+[^\]]+\]""",
        RegexOption.IGNORE_CASE
    )

    fun buildAskReply(
        askId: String,
        answers: Map<String, String>,
        skipped: Boolean = false
    ): Pair<String, String> {
        val visible = if (skipped) {
            "Skip — Spark decide kare"
        } else {
            answers.entries.joinToString(" · ") { (k, v) -> "$k: $v" }
        }
        val kv = if (skipped) {
            "skipped=true"
        } else {
            answers.entries.joinToString("; ") { (k, v) ->
                "${sanitizeToken(k)}=${sanitizeToken(v)}"
            }
        }
        val wire = "$visible\n[ask_answer id=${sanitizeToken(askId)} $kv]"
        return visible to wire
    }

    fun buildForkReply(
        forkId: String,
        choiceLabel: String,
        choiceId: String,
        customOtherText: String? = null
    ): Pair<String, String> {
        val visible = choiceLabel.trim()
        val extraText = customOtherText?.trim()?.takeIf { it.isNotBlank() }?.let { " text=${sanitizeToken(it)}" }.orEmpty()
        val wire = "$visible\n[fork_choice id=${sanitizeToken(forkId)} option=${sanitizeToken(choiceId)}$extraText]"
        return visible to wire
    }

    fun buildUiEditReply(
        uiId: String,
        instruction: String,
        currentTokensSummary: String? = null
    ): Pair<String, String> {
        val visible = instruction.trim()
        val tok = currentTokensSummary?.takeIf { it.isNotBlank() }?.let { " tokens=${sanitizeToken(it)}" }.orEmpty()
        val wire = "$visible\n[ui_edit id=${sanitizeToken(uiId)}$tok]"
        return visible to wire
    }

    fun buildChartEditReply(
        chartId: String,
        instruction: String
    ): Pair<String, String> {
        val visible = instruction.trim()
        val wire = "$visible\n[chart_edit id=${sanitizeToken(chartId)}]"
        return visible to wire
    }

    fun buildBlockRepairPrompt(
        blockType: String,
        reason: String,
        rawSnippet: String = ""
    ): String {
        val cleanType = sanitizeToken(blockType.ifBlank { "chart" })
        val cleanReason = sanitizeToken(reason.ifBlank { "invalid_payload" })
        val snippetPart = rawSnippet.trim().take(240).takeIf { it.isNotBlank() }
            ?.let { "\nBroken snippet: $it" }.orEmpty()
        return "[block_repair type=$cleanType reason=$cleanReason] Return ONLY the single repaired <spark-block type=\"$cleanType\">…</spark-block> with valid JSON/HTML and zero extra prose.$snippetPart"
    }

    /** Strips hidden structured protocol tags before displaying a user bubble in UI. */
    fun stripHiddenTagsForDisplay(text: String): String {
        if (!text.contains("[")) return text
        return text.replace(HIDDEN_TAG_REGEX, "").trim()
    }

    private fun sanitizeToken(raw: String): String {
        return raw.replace("]", "").replace("[", "").replace("\n", " ").trim().take(180)
    }
}

// ---------- §9 Analytics & Telemetry Event Bus ----------
data class SparkOutputMetricEvent(
    val name: String,
    val props: Map<String, String> = emptyMap(),
    val timestampMs: Long = System.currentTimeMillis()
)

object SparkOutputAnalytics {
    private const val TAG = "SparkOutputV11"
    private val _recentEvents = MutableStateFlow<List<SparkOutputMetricEvent>>(emptyList())
    val recentEvents: StateFlow<List<SparkOutputMetricEvent>> = _recentEvents.asStateFlow()

    private val recentBlockOutcomes = ArrayDeque<Boolean>(64)

    fun log(name: String, vararg pairs: Pair<String, String>) {
        val props = pairs.toMap()
        try {
            Log.d(TAG, "event=$name props=$props")
        } catch (_: Throwable) {
            // Safe under JVM unit tests where android.util.Log isn't mocked
        }
        val next = (_recentEvents.value + SparkOutputMetricEvent(name, props)).takeLast(60)
        _recentEvents.value = next
    }

    fun recordBlockOutcome(succeeded: Boolean, type: String, reason: String? = null) {
        synchronized(recentBlockOutcomes) {
            if (recentBlockOutcomes.size >= 50) recentBlockOutcomes.removeFirst()
            recentBlockOutcomes.addLast(succeeded)
            if (!succeeded) {
                log("block_parse_fail", "type" to type, "reason" to (reason ?: "unknown"))
            }
            if (recentBlockOutcomes.size >= 10) {
                val failRate = recentBlockOutcomes.count { !it }.toDouble() / recentBlockOutcomes.size
                if (failRate > 0.02) {
                    try {
                        Log.w(TAG, "ALERT: block_parse_fail rolling rate=${"%.1f".format(failRate * 100)}% (>2%)")
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    fun logBlockRepaired(type: String, via: String) {
        log("block_repaired", "type" to type, "via" to via)
    }

    fun logBlockFallbackUsed(type: String, fallbackKind: String) {
        log("block_fallback_used", "type" to type, "fallback" to fallbackKind)
    }

    fun logImageEmpty(query: String, tiersTried: String = "T1-T4") {
        log("image_empty", "query" to query.take(80), "tiers" to tiersTried)
    }
}
