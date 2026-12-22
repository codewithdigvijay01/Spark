package com.example.data.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 8. DATA ANALYSIS ENGINE (`DataAnalysisService`)
 * Implements deterministic data extraction and mathematical/statistical calculations:
 * - Screenshot / text metric extraction
 * - Numerical data extraction
 * - Statistical calculations (sum, mean, median, min, max, standard deviation)
 * - Growth percentage calculations: ((current - previous) / previous) * 100
 * - Trend analysis (UPWARD, DOWNWARD, STABLE, INSUFFICIENT_DATA)
 * - Missing data detection (explicitly flags missing fields instead of inventing numbers)
 * - Dedicated YouTube Channel Analytics extractor (Subscribers, Views, Watch time, Impressions, CTR, Growth %)
 */
object DataAnalysisService {

    data class StatisticalSummary(
        val count: Int,
        val sum: Double,
        val mean: Double,
        val median: Double,
        val min: Double,
        val max: Double,
        val standardDeviation: Double,
        val overallGrowthPercent: Double?,
        val trend: TrendDirection
    )

    /**
     * Calculates exact growth percentage from [previous] to [current].
     * Returns null if [previous] is zero or negative/invalid to avoid division by zero.
     */
    fun calculateGrowthPercent(previous: Double?, current: Double?): Double? {
        if (previous == null || current == null || abs(previous) < 1e-9) return null
        val raw = ((current - previous) / abs(previous)) * 100.0
        return (raw * 100.0).roundToInt() / 100.0
    }

    /**
     * Infers trend direction from a growth percentage or sequence of values.
     */
    fun inferTrend(growthPercent: Double?): TrendDirection {
        if (growthPercent == null) return TrendDirection.INSUFFICIENT_DATA
        return when {
            growthPercent > 0.5 -> TrendDirection.UPWARD
            growthPercent < -0.5 -> TrendDirection.DOWNWARD
            else -> TrendDirection.STABLE
        }
    }

    /**
     * Performs deterministic statistical analysis on a list of numbers.
     */
    fun calculateStatistics(values: List<Double>): StatisticalSummary? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val count = values.size
        val sum = values.sum()
        val mean = sum / count
        val median = if (count % 2 == 1) {
            sorted[count / 2]
        } else {
            (sorted[(count / 2) - 1] + sorted[count / 2]) / 2.0
        }
        val min = sorted.first()
        val max = sorted.last()
        val variance = values.sumOf { (it - mean) * (it - mean) } / count
        val stdDev = sqrt(variance)
        val growth = if (values.size >= 2) {
            calculateGrowthPercent(values.first(), values.last())
        } else {
            null
        }
        return StatisticalSummary(
            count = count,
            sum = round2(sum),
            mean = round2(mean),
            median = round2(median),
            min = round2(min),
            max = round2(max),
            standardDeviation = round2(stdDev),
            overallGrowthPercent = growth,
            trend = inferTrend(growth)
        )
    }

    /**
     * Extracts YouTube channel analytics from supplied text or OCR transcript.
     * Supports:
     * - Subscribers
     * - Views
     * - Watch time (hours)
     * - Impressions
     * - CTR (%)
     * - Growth percentages
     * Never invents missing statistics—any metric not present in [rawText] is marked `isMissing = true`.
     */
    fun analyzeYouTubeMetrics(
        rawText: String,
        conversationId: String = "",
        researchTaskId: String = ""
    ): YouTubeAnalyticsReport {
        if (researchTaskId.isNotBlank()) {
            ActivityEventEngine.recordEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                agentName = "DataAnalysisService",
                toolName = "extract_metrics",
                operation = "Extracting YouTube & numerical metrics from input",
                status = ExecutionStatus.RUNNING
            )
        }

        val subscribers = extractMetricWithOptionalPrevious(
            text = rawText,
            key = "subscribers",
            label = "Subscribers",
            unit = "",
            labelPatterns = listOf("subscribers?", "subs")
        )

        val views = extractMetricWithOptionalPrevious(
            text = rawText,
            key = "views",
            label = "Total views",
            unit = "",
            labelPatterns = listOf("total\\s+views", "channel\\s+views", "views?")
        )

        val watchTime = extractMetricWithOptionalPrevious(
            text = rawText,
            key = "watch_time_hours",
            label = "Watch Time",
            unit = "hrs",
            labelPatterns = listOf("watch\\s*time(?:\\s*\\(hours\\))?", "watch\\s*hours")
        )

        val impressions = extractMetricWithOptionalPrevious(
            text = rawText,
            key = "impressions",
            label = "Impressions",
            unit = "",
            labelPatterns = listOf("thumbnail\\s+impressions?", "impressions?")
        )

        val ctr = extractMetricWithOptionalPrevious(
            text = rawText,
            key = "ctr",
            label = "Click-Through Rate (CTR)",
            unit = "%",
            labelPatterns = listOf("click[-\\s]*through[-\\s]*rate", "impressions\\s+click[-\\s]*through\\s+rate", "ctr")
        )

        val audienceRetention = extractMetricWithOptionalPrevious(
            text = rawText,
            key = "audience_retention",
            label = "Audience retention",
            unit = "%",
            labelPatterns = listOf("audience\\s+retention", "retention\\s+rate", "average\\s+percentage\\s+viewed", "retention")
        )

        val avgViewDuration = extractAverageViewDurationMetric(rawText)
        val trafficSources = extractTrafficSourceMetrics(rawText)

        val additional = mutableListOf<ExtractedMetric>()
        if (!audienceRetention.isMissing) additional.add(audienceRetention)
        if (!avgViewDuration.isMissing) additional.add(avgViewDuration)
        additional.addAll(trafficSources)

        val insights = mutableListOf<String>()
        val missingFields = mutableListOf<String>()

        listOf(subscribers, views, watchTime, impressions, ctr).forEach { metric ->
            if (metric.isMissing) {
                missingFields.add(metric.label)
            } else {
                val growthStr = metric.growthPercent?.let { g ->
                    val sign = if (g >= 0) "+" else ""
                    " ($sign$g%)"
                }.orEmpty()
                insights.add("${metric.label}: ${metric.formattedValue}${if (metric.unit.isNotBlank() && !metric.formattedValue.endsWith(metric.unit)) " ${metric.unit}" else ""}$growthStr")
            }
        }

        additional.forEach { metric ->
            if (!metric.isMissing) {
                insights.add("${metric.label}: ${metric.formattedValue}")
            }
        }

        if (views.value != null && subscribers.value != null && subscribers.value > 0) {
            val viewsPerSub = round2(views.value / subscribers.value)
            insights.add("Views-to-Subscriber Ratio: ${viewsPerSub}x")
        }

        if (watchTime.value != null && views.value != null && views.value > 0) {
            val avgMinutesPerView = round2((watchTime.value * 60.0) / views.value)
            insights.add("Average Watch Duration per View: $avgMinutesPerView min")
        }

        if (missingFields.isNotEmpty()) {
            insights.add("Missing metrics not supplied in input: ${missingFields.joinToString(", ")} (not estimated).")
        }

        if (researchTaskId.isNotBlank()) {
            val foundCount = (5 - missingFields.size) + additional.size
            ActivityEventEngine.recordEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                agentName = "DataAnalysisService",
                toolName = "calculate_statistics",
                operation = "Analyzed $foundCount YouTube metric(s), flagged ${missingFields.size} missing field(s)",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf(
                    "foundMetrics" to foundCount.toString(),
                    "missingMetrics" to missingFields.joinToString(",")
                )
            )
        }

        return YouTubeAnalyticsReport(
            subscribers = subscribers,
            views = views,
            watchTimeHours = watchTime,
            impressions = impressions,
            ctrPercent = ctr,
            additionalMetrics = additional,
            missingFields = missingFields,
            calculatedInsights = insights
        )
    }

    private fun extractAverageViewDurationMetric(text: String): ExtractedMetric {
        // Match mm:ss like "Average view duration: 0:30" or "0:30 Average view duration"
        val timeColonRegex = Regex(
            "(?i)(?:average\\s+view\\s+duration|avg\\.?\\s+view\\s+duration|average\\s+duration)\\s*[:=-]?\\s*([0-9]{1,2}):([0-9]{2})|" +
                "\\b([0-9]{1,2}):([0-9]{2})\\s*(?:average\\s+view\\s+duration|avg\\.?\\s+view\\s+duration)"
        )
        val colonMatch = timeColonRegex.find(text)
        if (colonMatch != null) {
            val minStr = colonMatch.groupValues[1].ifBlank { colonMatch.groupValues[3] }
            val secStr = colonMatch.groupValues[2].ifBlank { colonMatch.groupValues[4] }
            val mins = minStr.toIntOrNull() ?: 0
            val secs = secStr.toIntOrNull() ?: 0
            val totalSec = (mins * 60 + secs).toDouble()
            val formatted = if (mins == 0) "${secs} sec" else "$mins:${secStr.padStart(2, '0')}"
            return ExtractedMetric(
                key = "avg_view_duration_sec",
                label = "Average view duration",
                value = totalSec,
                formattedValue = formatted,
                unit = "sec",
                isMissing = false
            )
        }

        // Match seconds like "Average view duration: 30 sec" or "30 seconds average duration"
        val secRegex = Regex(
            "(?i)(?:average\\s+view\\s+duration|avg\\.?\\s+view\\s+duration|average\\s+duration)\\s*[:=-]?\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(?:sec|seconds|s)\\b|" +
                "\\b([0-9]+(?:\\.[0-9]+)?)\\s*(?:sec|seconds)\\s+(?:average\\s+view\\s+duration|average\\s+watch\\s+duration|average\\s+duration)"
        )
        val secMatch = secRegex.find(text)
        if (secMatch != null) {
            val secVal = (secMatch.groupValues[1].ifBlank { secMatch.groupValues[2] }).toDoubleOrNull()
            if (secVal != null) {
                return ExtractedMetric(
                    key = "avg_view_duration_sec",
                    label = "Average view duration",
                    value = secVal,
                    formattedValue = "${secVal.toInt()} sec",
                    unit = "sec",
                    isMissing = false
                )
            }
        }

        return ExtractedMetric(
            key = "avg_view_duration_sec",
            label = "Average view duration",
            value = null,
            formattedValue = "Not provided",
            unit = "sec",
            isMissing = true
        )
    }

    private fun extractTrafficSourceMetrics(text: String): List<ExtractedMetric> {
        val sources = listOf(
            "traffic_youtube_search" to ("YouTube Search" to "youtube\\s+search"),
            "traffic_channel_pages" to ("Channel Pages" to "channel\\s+pages?"),
            "traffic_browse_features" to ("Browse Features" to "browse\\s+features?"),
            "traffic_suggested_videos" to ("Suggested Videos" to "suggested\\s+videos?"),
            "traffic_shorts_feed" to ("Shorts Feed" to "shorts\\s+feed"),
            "traffic_external" to ("External" to "external(?:\\s+traffic)?"),
            "traffic_direct" to ("Direct or unknown" to "direct\\s+or\\s+unknown")
        )
        val extracted = mutableListOf<ExtractedMetric>()
        for ((key, pair) in sources) {
            val (label, pattern) = pair
            val regex = Regex(
                "(?i)\\b$pattern\\s*[:=-]?\\s*([0-9]{1,3}(?:\\.[0-9]{1,2})?)\\s*%|" +
                    "\\b([0-9]{1,3}(?:\\.[0-9]{1,2})?)\\s*%\\s+$pattern"
            )
            val m = regex.find(text)
            if (m != null) {
                val numStr = m.groupValues[1].ifBlank { m.groupValues[2] }
                val pct = numStr.toDoubleOrNull()
                if (pct != null && pct in 0.0..100.0) {
                    extracted.add(
                        ExtractedMetric(
                            key = key,
                            label = label,
                            value = pct,
                            formattedValue = "${round2(pct)}%",
                            unit = "%",
                            isMissing = false
                        )
                    )
                }
            }
        }
        return extracted.sortedByDescending { it.value ?: 0.0 }
    }

    private fun extractMetricWithOptionalPrevious(
        text: String,
        key: String,
        label: String,
        unit: String,
        labelPatterns: List<String>
    ): ExtractedMetric {
        val patternGroup = labelPatterns.joinToString("|")

        // Pattern 1: "Subscribers: 10,000 -> 12,500" or "Subscribers from 10k to 12.5k"
        val rangeRegex = Regex(
            "(?i)\\b(?:$patternGroup)\\s*(?:[:=-]|from)?\\s*([0-9][0-9,.]*\\s*[kKmMbB]?)%?\\s*(?:->|to|vs\\.?|→)\\s*([0-9][0-9,.]*\\s*[kKmMbB]?)%?"
        )
        val rangeMatch = rangeRegex.find(text)
        if (rangeMatch != null) {
            val prevVal = parseHumanNumber(rangeMatch.groupValues[1])
            val currVal = parseHumanNumber(rangeMatch.groupValues[2])
            if (currVal != null) {
                val growth = calculateGrowthPercent(prevVal, currVal)
                return ExtractedMetric(
                    key = key,
                    label = label,
                    value = currVal,
                    formattedValue = formatHumanNumber(currVal, unit),
                    unit = unit,
                    previousValue = prevVal,
                    growthPercent = growth,
                    trend = inferTrend(growth),
                    isMissing = false
                )
            }
        }

        // Pattern 2: "Subscribers: 12,500 (+25%)" or "| Impressions | 110 |" or "12.5K subscribers (+15.4%)"
        val labelFirstRegex = Regex(
            "(?i)\\b(?:$patternGroup)\\s*(?:\\*\\*)?\\s*[:=|-]+\\s*(?:\\*\\*)?\\s*([0-9][0-9,.]*\\s*[kKmMbB]?)(?:\\s*%|\\s*hours|\\s*hrs)?(?:\\s*\\(([+-]?[0-9]+(?:\\.[0-9]+)?)%\\))?"
        )
        val labelSpaceRegex = Regex(
            "(?i)\\b(?:$patternGroup)\\s+([0-9][0-9,.]*\\s*[kKmMbB]?)(?:\\s*%|\\s*hours|\\s*hrs)?(?:\\s*\\(([+-]?[0-9]+(?:\\.[0-9]+)?)%\\))?"
        )
        val numberFirstRegex = Regex(
            "(?i)\\b([0-9][0-9,.]*\\s*[kKmMbB]?)\\s*(?:%|hours|hrs)?\\s+(?:$patternGroup)(?:\\s*\\(([+-]?[0-9]+(?:\\.[0-9]+)?)%\\))?"
        )

        val match = labelFirstRegex.find(text) ?: numberFirstRegex.find(text) ?: labelSpaceRegex.find(text)
        if (match != null) {
            val rawValueStr = match.groupValues[1]
            val parsedValue = parseHumanNumber(rawValueStr)
            val explicitGrowth = match.groupValues.getOrNull(2)?.toDoubleOrNull()
            if (parsedValue != null) {
                return ExtractedMetric(
                    key = key,
                    label = label,
                    value = parsedValue,
                    formattedValue = formatHumanNumber(parsedValue, unit),
                    unit = unit,
                    growthPercent = explicitGrowth,
                    trend = inferTrend(explicitGrowth),
                    isMissing = false
                )
            }
        }

        return ExtractedMetric(
            key = key,
            label = label,
            value = null,
            formattedValue = "Not provided",
            unit = unit,
            isMissing = true
        )
    }

    fun parseHumanNumber(raw: String): Double? {
        val cleaned = raw.trim().replace(",", "").lowercase(Locale.US)
        if (cleaned.isEmpty()) return null
        val multiplier = when {
            cleaned.endsWith("k") -> 1_000.0
            cleaned.endsWith("m") -> 1_000_000.0
            cleaned.endsWith("b") -> 1_000_000_000.0
            else -> 1.0
        }
        val numPart = cleaned.trimEnd('k', 'm', 'b', '%', ' ')
        val base = numPart.toDoubleOrNull() ?: return null
        return base * multiplier
    }

    fun formatHumanNumber(value: Double, unit: String = ""): String {
        if (unit == "%") {
            return "${round2(value)}%"
        }
        return when {
            abs(value) >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", value / 1_000_000_000.0)
            abs(value) >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", value / 1_000_000.0)
            abs(value) >= 10_000.0 -> String.format(Locale.US, "%.1fK", value / 1_000.0)
            value == value.toLong().toDouble() -> value.toLong().toString()
            else -> round2(value).toString()
        }
    }

    fun buildDataAnalysisPromptContext(report: YouTubeAnalyticsReport): String {
        return buildString {
            appendLine("[DETERMINISTIC DATA ANALYSIS ENGINE OUTPUT]")
            appendLine("STRICT DATA INTEGRITY RULE: Use ONLY the extracted and calculated numbers below. Do NOT invent or guess any missing metrics.")
            val allMetrics = listOf(
                report.subscribers,
                report.views,
                report.watchTimeHours,
                report.impressions,
                report.ctrPercent
            ) + report.additionalMetrics

            for (m in allMetrics) {
                if (m.isMissing) {
                    appendLine("- ${m.label}: MISSING (Not provided by user — state clearly that this metric was not supplied)")
                } else {
                    val growthNote = m.growthPercent?.let { " | Growth: ${if (it >= 0) "+" else ""}$it% (${m.trend})" }.orEmpty()
                    appendLine("- ${m.label}: ${m.formattedValue}${if (m.unit.isNotBlank() && !m.formattedValue.endsWith(m.unit)) " ${m.unit}" else ""}$growthNote")
                }
            }
            if (report.calculatedInsights.isNotEmpty()) {
                appendLine("Calculated Insights:")
                report.calculatedInsights.forEach { appendLine("• $it") }
            }
        }
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
